package com.fenexan.anix;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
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
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;

public class MainActivity extends Activity {

    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final int REQ_MEDIA = 41;

    /** Recreates the tiny `window.claude` API the web app looks for (the web code stays untouched). */
    private static final String SHIM =
        "(function(){if(window.claude)return;var pending={};"
      + "window.__nativeSaveDone=function(id,st){var p=pending[id];if(!p)return;delete pending[id];"
      + "if(st==='ok')p.res({});else p.rej({code:st==='declined'?'declined':'failed'});};"
      + "function b64(blob){return new Promise(function(res,rej){var r=new FileReader();"
      + "r.onload=function(){res(String(r.result).split(',')[1]);};r.onerror=rej;r.readAsDataURL(blob);});}"
      + "var dl={save:function(o){return b64(o.data).then(function(d){return new Promise(function(res,rej){"
      + "if(typeof AndroidBridge==='undefined'){rej({code:'failed'});return;}"
      + "var id='s'+Date.now()+Math.floor(Math.random()*1e6);pending[id]={res:res,rej:rej};"
      + "AndroidBridge.save(id,o.filename,o.data.type||'image/jpeg',d);});});}};"
      + "window.claude={use:function(n){return Promise.resolve(n==='downloads'?dl:null);}};})();";

    private WebView web;
    private static final int REQ_FILE = 42;
    private ValueCallback<Uri[]> fileCb;   // waiting for the gallery picker (AniX Editor)

    // the save request that is waiting for the permission answer
    private String pId, pName, pMime;
    private byte[] pData;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#101A22"));
        getWindow().setNavigationBarColor(Color.parseColor("#101A22"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#101A22"));
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // localStorage keeps your settings
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web.addJavascriptInterface(new Bridge(), "AndroidBridge");

        boolean docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (docStart) {
            WebViewCompat.addDocumentStartJavaScript(web, SHIM, Collections.singleton(ORIGIN));
        }
        final boolean needsLateInject = !docStart;

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                if (needsLateInject) v.evaluateJavascript(SHIM, null);
            }
        });

        // lets <input type="file"> (AniX Editor "+") open the phone's gallery
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCb = null;
                    toast("No gallery app found");
                    return false;
                }
                return true;
            }
        });

        web.loadUrl(ORIGIN + "/assets/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE && fileCb != null) {
            fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCb = null;
        }
    }

    private void report(final String id, final String status) {
        runOnUiThread(() -> web.evaluateJavascript("window.__nativeSaveDone('" + id + "','" + status + "')", null));
    }

    private void toast(final String msg) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
    }

    /** Called by the page when you tap Download. */
    private class Bridge {
        @JavascriptInterface
        public void save(final String id, final String filename, final String mime, String b64) {
            try {
                final byte[] data = Base64.decode(b64, Base64.DEFAULT);
                runOnUiThread(() -> beginSave(id, filename, mime, data));
            } catch (Exception e) {
                toast("Could not read the image: " + e.getMessage());
                report(id, "failed");
            }
        }
    }

    private String mediaPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    /** Asks for gallery access the first time, then saves the wallpaper. */
    private void beginSave(String id, String filename, String mime, byte[] data) {
        pId = id; pName = filename; pMime = (mime == null || mime.isEmpty()) ? "image/jpeg" : mime; pData = data;
        String perm = mediaPermission();
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) {
            saveNow();
        } else {
            requestPermissions(new String[]{perm}, REQ_MEDIA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        // On Android 10+ an app may always add its own pictures to the gallery,
        // so the wallpaper is saved whatever the answer was.
        if (code == REQ_MEDIA && pData != null) saveNow();
    }

    /** Saves into Pictures/AniX so the wallpaper shows up in the Gallery / Photos app. */
    private void saveNow() {
        final String id = pId;
        final byte[] data = pData;
        pData = null;
        if (data == null) return;

        ContentResolver cr = getContentResolver();
        Uri uri = null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, pName.replace("/", "-"));
            v.put(MediaStore.Images.Media.MIME_TYPE, pMime);
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AniX");
            v.put(MediaStore.Images.Media.IS_PENDING, 1);
            uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("the gallery refused the new file");
            try (OutputStream out = cr.openOutputStream(uri)) {
                if (out == null) throw new IOException("cannot open the file");
                out.write(data);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            toast("Saved to Gallery (Pictures/AniX)");
            report(id, "ok");
        } catch (Exception e) {
            if (uri != null) { try { cr.delete(uri, null, null); } catch (Exception ignored) { } }
            toast("Could not save: " + e.getMessage());
            report(id, "failed");
        }
    }
}
