package com.rbs.nossaviagem;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.widget.Toast;
import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    static final String URL = "https://nossa-viagem-rafael-juliana.netlify.app/";
    WebView web;
    ValueCallback<Uri[]> fileCallback;
    boolean unlocked=false, authShowing=false, wasPaused=false;

    public class Bridge {
        @JavascriptInterface public void sync(String json) {
            Scheduler.saveAndSchedule(MainActivity.this, json); // já roda fora da UI
        }
        @JavascriptInterface public int appVersion() { return 14; }
        @JavascriptInterface public String appVersionName() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
            catch (Exception e) { return ""; }
        }
        @JavascriptInterface public boolean saveFile(String base64, String name, String mime) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                String safe = name == null || name.isEmpty() ? "comprovante" : name.replaceAll("[^\\w.\\- ]", "_");
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, safe);
                    cv.put(MediaStore.Downloads.MIME_TYPE, mime == null ? "application/octet-stream" : mime);
                    cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) return false;
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out == null) return false;
                        out.write(bytes);
                    }
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) return false;
                    try (FileOutputStream out = new FileOutputStream(new File(dir, safe))) { out.write(bytes); }
                }
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Salvo em Downloads: " + safe, Toast.LENGTH_LONG).show());
                return true;
            } catch (Exception e) { return false; }
        }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        Scheduler.schedule(this);

        web = new WebView(this);
        web.setVisibility(View.INVISIBLE);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "AndroidViagem");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("https://nossa-viagem-rafael-juliana.netlify.app")
                        || u.contains(".supabase.co")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception ignored) {}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                    FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                Intent i = params.createIntent();
                i.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(i, 42); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture,
                    android.os.Message result) {
                WebView tmp = new WebView(MainActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView vv, WebResourceRequest req) {
                        String u = req.getUrl().toString();
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
                        catch (Exception ignored) {}
                        return true;
                    }
                });
                ((WebView.WebViewTransport) result.obj).setWebView(tmp);
                result.sendToTarget();
                return true;
            }
        });
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) {}
        });
        if (saved != null) web.restoreState(saved); else web.loadUrl(URL);
    }

    void authenticate() {
        if (unlocked || authShowing) return;
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure()) { unlocked = true; web.setVisibility(View.VISIBLE); return; }
        authShowing = true;
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("Nossa Viagem")
                .setSubtitle("Desbloqueie com a digital ou o PIN do celular")
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                    | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build();
            prompt.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                    authShowing = false; unlocked = true; web.setVisibility(View.VISIBLE);
                }
                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    authShowing = false;
                    if (!unlocked) {
                        KeyguardManager km2 = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                        Intent i = km2 == null ? null : km2.createConfirmDeviceCredentialIntent("Nossa Viagem", "Desbloqueie com o PIN do celular");
                        if (i != null) { authShowing = true; startActivityForResult(i, 77); }
                        else { unlocked = true; web.setVisibility(View.VISIBLE); }
                    }
                }
            });
        } else {
            Intent i = km.createConfirmDeviceCredentialIntent("Nossa Viagem", "Desbloqueie com a digital ou o PIN do celular");
            if (i != null) startActivityForResult(i, 77);
            else { authShowing = false; unlocked = true; web.setVisibility(View.VISIBLE); }
        }
    }
    @Override protected void onResume() { super.onResume(); authenticate(); }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 77) { authShowing = false; if (res == RESULT_OK) { unlocked = true; web.setVisibility(View.VISIBLE); } else { Toast.makeText(this,"Desbloqueio cancelado",Toast.LENGTH_SHORT).show(); finish(); } }
        if (req == 42 && fileCallback != null) {
            fileCallback.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override protected void onDestroy() {
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
