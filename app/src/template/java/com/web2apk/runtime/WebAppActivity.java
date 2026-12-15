package com.web2apk.runtime;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class WebAppActivity extends Activity {

    private static final String VIRTUAL_HOST = "app.local";
    private static final String VIRTUAL_BASE_URL = "https://" + VIRTUAL_HOST + "/";
    private static final int FILE_CHOOSER_REQUEST_CODE = 4101;
    private static final int PERMISSION_REQUEST_CODE = 4102;

    private WebView webView;
    private ProgressBar progressBar;
    private FrameLayout rootLayout;
    private FrameLayout fullscreenContainer;
    private LinearLayout errorOverlay;
    private TextView errorMessageView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private View customView;
    private ValueCallback<Uri[]> filePathCallback;

    private String entryFile = "index.html";
    private boolean enableJavaScript = true;
    private boolean enableDomStorage = true;
    private boolean enableZoom = false;
    private boolean fullscreen = false;
    private boolean showProgressBar = true;
    private boolean enableBackNavigation = true;
    private boolean keepExternalLinksInApp = false;
    private String orientation = "unspecified";
    private String statusBarColorHex = "#0B0F14";
    private String backgroundColorHex = "#0B0F14";
    private String customUserAgent = "";

    private static final Map<String, String> MIME_TYPES = new HashMap<>();
    static {
        MIME_TYPES.put("html", "text/html");
        MIME_TYPES.put("htm", "text/html");
        MIME_TYPES.put("js", "application/javascript");
        MIME_TYPES.put("mjs", "application/javascript");
        MIME_TYPES.put("css", "text/css");
        MIME_TYPES.put("json", "application/json");
        MIME_TYPES.put("svg", "image/svg+xml");
        MIME_TYPES.put("png", "image/png");
        MIME_TYPES.put("jpg", "image/jpeg");
        MIME_TYPES.put("jpeg", "image/jpeg");
        MIME_TYPES.put("gif", "image/gif");
        MIME_TYPES.put("webp", "image/webp");
        MIME_TYPES.put("ico", "image/x-icon");
        MIME_TYPES.put("woff", "font/woff");
        MIME_TYPES.put("woff2", "font/woff2");
        MIME_TYPES.put("ttf", "font/ttf");
        MIME_TYPES.put("otf", "font/otf");
        MIME_TYPES.put("wasm", "application/wasm");
        MIME_TYPES.put("mp3", "audio/mpeg");
        MIME_TYPES.put("wav", "audio/wav");
        MIME_TYPES.put("ogg", "audio/ogg");
        MIME_TYPES.put("mp4", "video/mp4");
        MIME_TYPES.put("webm", "video/webm");
        MIME_TYPES.put("txt", "text/plain");
        MIME_TYPES.put("xml", "application/xml");
        MIME_TYPES.put("pdf", "application/pdf");
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadConfig();
        applyOrientation();
        applyWindowAppearance();

        rootLayout = new FrameLayout(this);
        int bgColor = parseColorSafe(backgroundColorHex, Color.parseColor("#0B0F14"));
        rootLayout.setBackgroundColor(bgColor);

        webView = new WebView(this);
        webView.setBackgroundColor(bgColor);
        webView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        configureWebSettings(webView.getSettings());
        webView.setWebViewClient(createWebViewClient());
        webView.setWebChromeClient(createWebChromeClient());
        webView.setDownloadListener(createDownloadListener());

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpToPx(3)
        );
        progressParams.gravity = Gravity.TOP;
        progressBar.setLayoutParams(progressParams);

        errorOverlay = buildErrorOverlay();
        errorOverlay.setVisibility(View.GONE);

        fullscreenContainer = new FrameLayout(this);
        fullscreenContainer.setBackgroundColor(Color.BLACK);
        fullscreenContainer.setVisibility(View.GONE);

        rootLayout.addView(webView);
        rootLayout.addView(progressBar);
        rootLayout.addView(errorOverlay);
        rootLayout.addView(fullscreenContainer);

        setContentView(rootLayout);

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            String normalizedEntry = entryFile.startsWith("/") ? entryFile.substring(1) : entryFile;
            webView.loadUrl(VIRTUAL_BASE_URL + normalizedEntry);
        }
    }

    private void loadConfig() {
        try (InputStream is = getAssets().open("webapp_config.json")) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] data = new byte[4096];
            int nRead;
            while ((nRead = is.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, nRead);
            }
            String jsonStr = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            JSONObject obj = new JSONObject(jsonStr);
            entryFile = obj.optString("entryFile", "index.html");
            enableJavaScript = obj.optBoolean("enableJavaScript", true);
            enableDomStorage = obj.optBoolean("enableDomStorage", true);
            enableZoom = obj.optBoolean("enableZoom", false);
            fullscreen = obj.optBoolean("fullscreen", false);
            showProgressBar = obj.optBoolean("showProgressBar", true);
            enableBackNavigation = obj.optBoolean("enableBackNavigation", true);
            keepExternalLinksInApp = obj.optBoolean("keepExternalLinksInApp", false);
            orientation = obj.optString("orientation", "unspecified");
            statusBarColorHex = obj.optString("statusBarColor", "#0B0F14");
            backgroundColorHex = obj.optString("backgroundColor", statusBarColorHex);
            customUserAgent = obj.optString("userAgent", "");
        } catch (Exception ignored) {
            // Fall back to safe defaults if config is omitted.
        }
    }

    private void applyOrientation() {
        if ("portrait".equalsIgnoreCase(orientation)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else if ("landscape".equalsIgnoreCase(orientation)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
    }

    @SuppressWarnings("deprecation")
    private void applyWindowAppearance() {
        Window window = getWindow();
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        if (fullscreen) {
            window.setFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
            );
            View decorView = window.getDecorView();
            decorView.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            );
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            int statusColor = parseColorSafe(statusBarColorHex, Color.parseColor("#0B0F14"));
            window.setStatusBarColor(statusColor);
            window.setNavigationBarColor(statusColor);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                boolean isLight = isLightColor(statusColor);
                View decor = window.getDecorView();
                int flags = decor.getSystemUiVisibility();
                if (isLight) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                } else {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                decor.setSystemUiVisibility(flags);
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configureWebSettings(WebSettings settings) {
        settings.setJavaScriptEnabled(enableJavaScript);
        settings.setDomStorageEnabled(enableDomStorage);
        settings.setDatabaseEnabled(enableDomStorage);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(enableZoom);
        settings.setBuiltInZoomControls(enableZoom);
        settings.setDisplayZoomControls(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (customUserAgent != null && !customUserAgent.trim().isEmpty()) {
            settings.setUserAgentString(customUserAgent.trim());
        }
    }

    private WebViewClient createWebViewClient() {
        return new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && VIRTUAL_HOST.equalsIgnoreCase(uri.getHost())) {
                    return serveLocalAsset(uri.getPath());
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) return false;
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                if (VIRTUAL_HOST.equalsIgnoreCase(uri.getHost())) {
                    return false;
                }
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    if (keepExternalLinksInApp) {
                        return false;
                    }
                    openExternalUri(uri);
                    return true;
                }
                openExternalUri(uri);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                progressBar.setVisibility(View.GONE);
                errorOverlay.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    String desc = error != null && error.getDescription() != null
                            ? error.getDescription().toString()
                            : "Unable to load page";
                    errorMessageView.setText(desc);
                    errorOverlay.setVisibility(View.VISIBLE);
                }
            }
        };
    }

    private WebResourceResponse serveLocalAsset(String rawPath) {
        String path = (rawPath == null || rawPath.isEmpty() || "/".equals(rawPath))
                ? entryFile
                : (rawPath.startsWith("/") ? rawPath.substring(1) : rawPath);

        // Prevent directory traversal outside assets/
        while (path.startsWith("../") || path.equals("..")) {
            path = path.startsWith("../") ? path.substring(3) : "";
        }
        if (path.isEmpty()) {
            path = entryFile;
        }

        AssetManager assets = getAssets();
        InputStream stream = null;
        String resolvedPath = path;
        try {
            stream = assets.open(resolvedPath);
        } catch (IOException e) {
            // Try index.html inside subdirectory or fallback for SPA client routing
            if (!path.contains(".")) {
                try {
                    String indexSub = path.endsWith("/") ? path + "index.html" : path + "/index.html";
                    stream = assets.open(indexSub);
                    resolvedPath = indexSub;
                } catch (IOException ignored) {
                    try {
                        stream = assets.open(entryFile);
                        resolvedPath = entryFile;
                    } catch (IOException ignored2) {
                        stream = null;
                    }
                }
            }
        }

        if (stream == null) {
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", null, null);
        }

        String mimeType = guessMimeType(resolvedPath);
        String encoding = isTextMime(mimeType) ? "UTF-8" : null;
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-cache");
        return new WebResourceResponse(mimeType, encoding, 200, "OK", headers, stream);
    }

    private WebChromeClient createWebChromeClient() {
        return new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (!showProgressBar) {
                    progressBar.setVisibility(View.GONE);
                    return;
                }
                if (newProgress < 100) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                } else {
                    progressBar.setVisibility(View.GONE);
                }
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(WebAppActivity.this)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok, (d, w) -> result.confirm())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(WebAppActivity.this)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok, (d, w) -> result.confirm())
                        .setNegativeButton(android.R.string.cancel, (d, w) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, JsPromptResult result) {
                EditText input = new EditText(WebAppActivity.this);
                input.setText(defaultValue);
                new AlertDialog.Builder(WebAppActivity.this)
                        .setMessage(message)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok, (d, w) -> result.confirm(input.getText().toString()))
                        .setNegativeButton(android.R.string.cancel, (d, w) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (WebAppActivity.this.filePathCallback != null) {
                    WebAppActivity.this.filePathCallback.onReceiveValue(null);
                }
                WebAppActivity.this.filePathCallback = filePathCallback;
                try {
                    Intent intent = fileChooserParams.createIntent();
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST_CODE);
                } catch (ActivityNotFoundException e) {
                    WebAppActivity.this.filePathCallback = null;
                    Toast.makeText(WebAppActivity.this, "No file picker available", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false);
                } else {
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, PERMISSION_REQUEST_CODE);
                    callback.invoke(origin, false, false);
                }
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        request.grant(request.getResources());
                    }
                });
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                fullscreenContainer.addView(view);
                fullscreenContainer.setVisibility(View.VISIBLE);
                webView.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                fullscreenContainer.removeView(customView);
                fullscreenContainer.setVisibility(View.GONE);
                webView.setVisibility(View.VISIBLE);
                if (customViewCallback != null) {
                    customViewCallback.onCustomViewHidden();
                }
                customView = null;
                customViewCallback = null;
            }
        };
    }

    private DownloadListener createDownloadListener() {
        return (url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (url != null) {
                openExternalUri(Uri.parse(url));
            }
        };
    }

    private void openExternalUri(Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open link", Toast.LENGTH_SHORT).show();
        }
    }

    private LinearLayout buildErrorOverlay() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(dpToPx(24), dpToPx(24), dpToPx(24), dpToPx(24));
        layout.setBackgroundColor(Color.parseColor("#0B0F14"));

        TextView title = new TextView(this);
        title.setText("Page Load Error");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20f);
        title.setGravity(Gravity.CENTER);

        errorMessageView = new TextView(this);
        errorMessageView.setTextColor(Color.parseColor("#94A3B8"));
        errorMessageView.setTextSize(14f);
        errorMessageView.setGravity(Gravity.CENTER);
        errorMessageView.setPadding(0, dpToPx(8), 0, dpToPx(20));

        Button retry = new Button(this);
        retry.setText("Reload");
        retry.setOnClickListener(v -> {
            errorOverlay.setVisibility(View.GONE);
            webView.reload();
        });

        layout.addView(title);
        layout.addView(errorMessageView);
        layout.addView(retry);
        return layout;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_CHOOSER_REQUEST_CODE) {
            if (filePathCallback == null) return;
            Uri[] results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (customView != null && fullscreenContainer.getVisibility() == View.VISIBLE) {
            webView.getWebChromeClient().onHideCustomView();
            return;
        }
        if (enableBackNavigation && webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private String guessMimeType(String path) {
        int dot = path.lastIndexOf('.');
        if (dot >= 0 && dot < path.length() - 1) {
            String ext = path.substring(dot + 1).toLowerCase(Locale.ROOT);
            String mime = MIME_TYPES.get(ext);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    private boolean isTextMime(String mime) {
        return mime.startsWith("text/")
                || "application/javascript".equals(mime)
                || "application/json".equals(mime)
                || "application/xml".equals(mime)
                || "image/svg+xml".equals(mime);
    }

    private int parseColorSafe(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    private boolean isLightColor(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        double luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return luminance > 0.6;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
