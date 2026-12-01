package com.centraltv.app;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

public class MainActivity extends Activity {

    // MANTENHA AQUI O SEU LINK DO GITHUB PAGES:
    private static final String APP_URL = "https://jmsoldera.github.io/centraltv/";

    private FrameLayout rootLayout;
    private WebView webView;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private String allowedHost;
    private long lastBackPress = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enableImmersiveMode();

        Uri baseUri = Uri.parse(APP_URL);
        allowedHost = baseUri.getHost();

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.parseColor("#080B11"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#080B11"));
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        setContentView(rootLayout);

        configureWebView();
        webView.loadUrl(APP_URL);
        webView.requestFocus();
    }

    private void configureWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setUserAgentString(
                "Mozilla/5.0 (Linux; Android 12; SmartTV) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        );

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        // Ponte nativa para simular toque real no player via controle remoto
        webView.addJavascriptInterface(new TvBridge(), "AndroidTV");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request.isForMainFrame()) {
                    return shouldBlockNavigation(request.getUrl());
                }
                return false;
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return shouldBlockNavigation(Uri.parse(url));
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                webView.setVisibility(View.GONE);
                rootLayout.addView(customView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                ));
                enableImmersiveMode();
            }

            @Override
            public void onHideCustomView() {
                exitCustomFullscreen();
            }
        });
    }

    private class TvBridge {
        @JavascriptInterface
        public void tap(final float xRatio, final float yRatio) {
            runOnUiThread(() -> {
                View target = (customView != null) ? customView : webView;
                if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;

                float clampedX = Math.max(0f, Math.min(1f, xRatio));
                float clampedY = Math.max(0f, Math.min(1f, yRatio));
                float x = target.getWidth() * clampedX;
                float y = target.getHeight() * clampedY;

                long now = SystemClock.uptimeMillis();
                MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
                MotionEvent up = MotionEvent.obtain(now, now + 80, MotionEvent.ACTION_UP, x, y, 0);
                target.dispatchTouchEvent(down);
                target.dispatchTouchEvent(up);
                down.recycle();
                up.recycle();
            });
        }
    }

    private boolean shouldBlockNavigation(Uri uri) {
        String host = uri != null ? uri.getHost() : null;
        if (host != null && allowedHost != null && host.equalsIgnoreCase(allowedHost)) {
            return false;
        }
        return true;
    }

    private void exitCustomFullscreen() {
        if (customView == null) return;
        rootLayout.removeView(customView);
        customView = null;
        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
        webView.setVisibility(View.VISIBLE);
        webView.requestFocus();
        enableImmersiveMode();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Tecla Play/Pause do controle remoto envia toque direto ao centro do player
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) {
            webView.evaluateJavascript("if(window.triggerPlayerTap){window.triggerPlayerTap();}", null);
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (customView != null) {
                exitCustomFullscreen();
                return true;
            }

            webView.evaluateJavascript(
                    "(function(){" +
                    "var m=document.getElementById('config-modal');" +
                    "if(m && m.className.indexOf('open')!==-1){document.getElementById('btn-close-config').click();return 'handled';}" +
                    "var p=document.getElementById('player-overlay');" +
                    "if(p && p.className.indexOf('open')!==-1){" +
                    "  if(p.className.indexOf('hud-hidden')!==-1){document.getElementById('btn-show-hud').click();}" +
                    "  else{document.getElementById('btn-close-player').click();}" +
                    "  return 'handled';" +
                    "}" +
                    "var c=document.getElementById('btn-clear-search');" +
                    "if(c && c.style.display!=='none'){c.click();return 'handled';}" +
                    "return 'exit';" +
                    "})();",
                    value -> {
                        if ("\"handled\"".equals(value)) {
                            return;
                        }
                        if (webView.canGoBack()) {
                            webView.goBack();
                        } else {
                            long now = System.currentTimeMillis();
                            if (now - lastBackPress < 2000) {
                                finish();
                            } else {
                                lastBackPress = now;
                                Toast.makeText(
                                        MainActivity.this,
                                        "Pressione Voltar novamente para sair",
                                        Toast.LENGTH_SHORT
                                ).show();
                            }
                        }
                    }
            );
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void enableImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
        enableImmersiveMode();
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.destroy();
        }
        super.onDestroy();
    }
}
