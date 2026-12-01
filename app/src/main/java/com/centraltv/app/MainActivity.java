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
import android.webkit.PermissionRequest;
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
        rootLayout.setBackgroundColor(Color.parseColor("#080B12"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#080B12"));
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
        // Aceleração de vídeo por hardware (evita tela preta em vários streams)
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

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

            // Libera DRM (Widevine / Encrypted Media) para canais que ficavam com tela preta e só áudio
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    String[] resources = request.getResources();
                    for (String res : resources) {
                        if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)) {
                            request.grant(new String[]{PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID});
                            return;
                        }
                    }
                    request.deny();
                });
            }
        });
    }

    private class TvBridge {
        @JavascriptInterface
        public void tap(final float xRatio, final float yRatio) {
            runOnUiThread(() -> {
                View target = (customView != null) ? customView : webView;
                if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;

                float cx = Math.max(0f, Math.min(1f, xRatio));
                float cy = Math.max(0f, Math.min(1f, yRatio));
                float x = target.getWidth() * cx;
                float y = target.getHeight() * cy;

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
        return !(host != null && allowedHost != null && host.equalsIgnoreCase(allowedHost));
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

    /* Captura o controle remoto ANTES do iframe para nenhum player travar os comandos */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();

        if (code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN) handleBackPress();
            return true;
        }

        if (customView != null) {
            return super.dispatchKeyEvent(event);
        }

        int jsArrow = 0;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) jsArrow = 37;
        else if (code == KeyEvent.KEYCODE_DPAD_UP) jsArrow = 38;
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) jsArrow = 39;
        else if (code == KeyEvent.KEYCODE_DPAD_DOWN) jsArrow = 40;

        if (jsArrow != 0) {
            if (action == KeyEvent.ACTION_DOWN) {
                final int dir = jsArrow;
                webView.evaluateJavascript("if(window.tvArrow){window.tvArrow(" + dir + ");}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.tvEnter){window.tvEnter();}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.triggerPlayerTap){window.triggerPlayerTap();}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.tvZap){window.tvZap(1);}", null);
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN) {
            if (action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("if(window.tvZap){window.tvZap(-1);}", null);
            }
            return true;
        }

        return super.dispatchKeyEvent(event);
    }

    private void handleBackPress() {
        if (customView != null) {
            exitCustomFullscreen();
            return;
        }

        webView.evaluateJavascript(
                "(function(){" +
                "var p=document.getElementById('player-overlay');" +
                "if(p && p.className.indexOf('hud-hidden')!==-1){" +
                "  document.getElementById('btn-show-hud').click();" +
                "  return 'handled';" +
                "}" +
                "return 'exit';" +
                "})();",
                value -> {
                    if ("\"handled\"".equals(value)) return;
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
        );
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
