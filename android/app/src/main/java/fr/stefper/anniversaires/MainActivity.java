package fr.stefper.anniversaires;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;

import java.io.File;
import java.io.OutputStream;

import androidx.core.content.FileProvider;

public class MainActivity extends Activity {

    private static final String START_URL = "https://appassets.androidplatform.net/assets/index.html";
    private static final int REQ_FILE = 41;
    private static final int REQ_NOTIF = 42;
    private static final int REQ_CAMERA = 43;
    private Uri cameraUri;

    private WebView webView;
    private PlayBilling billing;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        webView = new WebView(this);
        // Android 15+ affiche l'appli bord à bord : on laisse la place aux barres système et au clavier
        final android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(0xFF7A2E8F);
        root.addView(webView);
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets i = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout()
                        | android.view.WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return android.view.WindowInsets.CONSUMED;
            });
        }

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        billing = new PlayBilling(this, new PlayBilling.Listener() {
            @Override
            public void onPrice(String formattedPrice) {
                callPage("onPlayPrice", formattedPrice, null);
            }

            @Override
            public void onPurchaseState(String state, String message) {
                callPage("onPlayPurchase", state, message);
            }
        });

        webView.addJavascriptInterface(new Bridge(), "AndroidBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                // Les liens externes s'ouvrent dans le navigateur
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    String[] acc = params.getAcceptTypes();
                    boolean img = acc != null && acc.length > 0 && acc[0] != null && acc[0].startsWith("image");
                    if (img && params.isCaptureEnabled()) {
                        // Ouvre directement l'appareil photo
                        try {
                            File dir = new File(getCacheDir(), "photos");
                            dir.mkdirs();
                            File f = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
                            cameraUri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                            Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                            cam.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
                            cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivityForResult(cam, REQ_CAMERA);
                            return true;
                        } catch (Exception e) {
                            cameraUri = null; // pas d'appareil photo : on ouvre la galerie
                        }
                    }
                    i.setType(img ? "image/*" : "*/*");
                    startActivityForResult(Intent.createChooser(i, img ? "Choisir une photo" : "Choisir un fichier"), REQ_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        if (savedInstanceState != null) webView.restoreState(savedInstanceState);
        else webView.loadUrl(START_URL);

        askNotificationPermission();
        ReminderWorker.schedule(this);
    }

    /** Appelle window.<fn>(a, b) dans la page, depuis n'importe quel fil. */
    private void callPage(String fn, String a, String b) {
        final String js = "window." + fn + "&&window." + fn + "(" + org.json.JSONObject.quote(a == null ? "" : a)
                + "," + org.json.JSONObject.quote(b == null ? "" : b) + ")";
        runOnUiThread(() -> { if (webView != null) webView.evaluateJavascript(js, null); });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (billing != null) billing.restorePurchases();
    }

    @Override
    protected void onDestroy() {
        if (billing != null) billing.destroy();
        super.onDestroy();
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAMERA && fileCallback != null) {
            fileCallback.onReceiveValue(resultCode == RESULT_OK && cameraUri != null ? new Uri[]{cameraUri} : null);
            fileCallback = null;
            return;
        }
        if (requestCode == REQ_FILE && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    /** Fonctions appelées depuis la page (window.AndroidBridge). */
    private class Bridge {

        @JavascriptInterface
        public boolean billingAvailable() {
            return billing != null;
        }

        @JavascriptInterface
        public boolean isPremiumOwned() {
            return billing != null && billing.isOwned();
        }

        @JavascriptInterface
        public void buyPremium() {
            runOnUiThread(() -> { if (billing != null) billing.buy(); });
        }

        @JavascriptInterface
        public void syncBirthdays(String json) {
            getSharedPreferences(ReminderWorker.PREFS, Context.MODE_PRIVATE)
                    .edit().putString(ReminderWorker.KEY_LIST, json).apply();
            BirthdayWidget.updateAll(MainActivity.this);
        }

        @JavascriptInterface
        public void copyText(String text) {
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Message", text));
            });
        }

        @JavascriptInterface
        public boolean saveFile(String name, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                ContentResolver cr = getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return false;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os == null) return false;
                    os.write(bytes);
                }
                final boolean isCalendar = mime != null && mime.startsWith("text/calendar");
                runOnUiThread(() -> {
                    if (isCalendar) {
                        // Ouvre directement le fichier dans l'agenda du téléphone
                        try {
                            Intent i = new Intent(Intent.ACTION_VIEW);
                            i.setDataAndType(uri, "text/calendar");
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(i, "Ajouter à l'agenda"));
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Enregistré dans Téléchargements : " + name, Toast.LENGTH_LONG).show();
                        }
                    } else {
                        Toast.makeText(MainActivity.this, "Enregistré dans Téléchargements : " + name, Toast.LENGTH_LONG).show();
                    }
                });
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }
}
