package com.fenexan.anix;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.OutputStream;
import java.util.Collections;

public class MainActivity extends Activity {

    private static final String ORIGIN = "https://appassets.androidplatform.net";

    /** Recreates the tiny `window.claude` API the web app looks for (the web code stays untouched). */
    private static final String SHIM =
        "(function(){if(window.claude)return;var pending={};"
      + "window.__nativeSaveDone=function(id,st){var p=pending[id];if(!p)return;delete pending[id];"
      + "if(st==='ok')p.res({});else p.rej({code:st==='declined'?'declined':'failed'});};"
      + "function b64(blob){return new Promise(function(res,rej){var r=new FileReader();"
      + "r.onload=function(){res(String(r.result).split(',')[1]);};r.onerror=rej;r.readAsDataURL(blob);});}"
      + "var dl={save:function(o){return b64(o.data).then(function(d){return new Promise(function(res,rej){"
      + "var id=String(Date.now())+Math.random();pending[id]={res:res,rej:rej};"
      + "AndroidBridge.save(id,o.filename,o.data.type||'image/jpeg',d);});});}};"
      + "window.claude={use:function(n){return Promise.resolve(n==='downloads'?dl:null);}};})();";

    private WebView web;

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

        web.loadUrl(ORIGIN + "/assets/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    private void report(final String id, final String status) {
        runOnUiThread(() -> web.evaluateJavascript("window.__nativeSaveDone('" + id + "','" + status + "')", null));
    }

    /** Saves a downloaded wallpaper into Pictures/AniX so it shows up in the gallery. */
    private class Bridge {
        @JavascriptInterface
        public void save(String id, String filename, String mime, String b64) {
            try {
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, filename.replace("/", "-"));
                v.put(MediaStore.Images.Media.MIME_TYPE, mime);
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AniX");
                ContentResolver cr = getContentResolver();
                Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) { report(id, "failed"); return; }
                try (OutputStream out = cr.openOutputStream(uri)) { out.write(data); }
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Saved to Pictures/AniX", Toast.LENGTH_SHORT).show());
                report(id, "ok");
            } catch (Exception e) {
                report(id, "failed");
            }
        }
    }
}
