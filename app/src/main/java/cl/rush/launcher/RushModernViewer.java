package cl.rush.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.function.BooleanSupplier;

/** Online reference model: distinct, unprivileged WebView. No Rush bridge, no local content. */
final class RushModernViewer {
    static final String MODEL_PATH="/models/4fbaf5dc051249daa9a6a23384f794c6/embed";
    private final Activity host;
    private final BooleanSupplier allowed;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Dialog dialog;
    private WebView web;
    private final Runnable guard=new Runnable(){
        @Override public void run(){
            if(dialog==null)return;
            if(!safe()){close();return;}
            handler.postDelayed(this,250);
        }
    };
    RushModernViewer(Activity host,BooleanSupplier allowed){this.host=host;this.allowed=allowed;}
    private boolean safe(){return !host.isFinishing()&&!host.isDestroyed()&&allowed.getAsBoolean();}
    static String url(boolean spin){
        return "https://sketchfab.com"+MODEL_PATH+"?autostart=1&autospin="+(spin?"0.2":"0");
    }
    static boolean permitted(Uri u){
        return u!=null&&"https".equalsIgnoreCase(u.getScheme())&&"sketchfab.com".equalsIgnoreCase(u.getHost())
            &&(u.getPort()==-1||u.getPort()==443)&&u.getUserInfo()==null&&MODEL_PATH.equals(u.getPath());
    }
    private void notifyFailure(){
        close();Toast.makeText(host,"Visor 3D no disponible. Se conserva la foto del Rush.",Toast.LENGTH_LONG).show();
    }
    void show(boolean spin){
        if(!safe()||dialog!=null)return;
        try{
            Dialog d=new Dialog(host,android.R.style.Theme_Material_NoActionBar);
            LinearLayout root=new LinearLayout(host);root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(Color.rgb(10,19,31));root.setPadding(12,6,12,6);
            LinearLayout bar=new LinearLayout(host);bar.setOrientation(LinearLayout.HORIZONTAL);
            TextView title=new TextView(host);title.setText("Toyota Rush 3D · Sketchfab");title.setTextColor(Color.WHITE);title.setTextSize(18);
            bar.addView(title,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
            Button closeBtn=new Button(host);closeBtn.setText("Cerrar");closeBtn.setOnClickListener(v->close());bar.addView(closeBtn);
            root.addView(bar);
            TextView credit=new TextView(host);credit.setText("Modelo: Nieve5677 · en línea · gira arrastrando");credit.setTextColor(Color.rgb(177,202,218));credit.setTextSize(13);
            root.addView(credit);
            WebView v=new WebView(host);web=v;dialog=d;
            root.addView(v,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
            WebSettings settings=v.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setAllowFileAccessFromFileURLs(false);
            settings.setAllowUniversalAccessFromFileURLs(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);
            settings.setSupportMultipleWindows(false);
            settings.setMediaPlaybackRequiresUserGesture(true);
            settings.setGeolocationEnabled(false);
            settings.setSafeBrowsingEnabled(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(v,false);
            // This is NOT the privileged main WebView. Never attach JavascriptInterface.
            v.setWebChromeClient(new WebChromeClient(){
                @Override public void onPermissionRequest(android.webkit.PermissionRequest r){r.deny();}
            });
            v.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){
                    return r.isForMainFrame()&&!permitted(r.getUrl());
                }
                @Override public void onReceivedError(WebView view,WebResourceRequest r,WebResourceError e){
                    if(r.isForMainFrame()&&web==view)handler.post(()->{if(web==view)notifyFailure();});
                }
                @Override public void onReceivedHttpError(WebView view,WebResourceRequest r,WebResourceResponse e){
                    if(r.isForMainFrame()&&web==view)handler.post(()->{if(web==view)notifyFailure();});
                }
                @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                    if(web==view)notifyFailure();
                    return true;
                }
            });
            d.setContentView(root);
            d.setOnDismissListener(ignored->{if(dialog==d)release();});
            d.show();
            if(!safe()){close();return;}
            v.loadUrl(url(spin));
            handler.post(guard);
        }catch(RuntimeException ex){notifyFailure();}
    }
    private void release(){
        handler.removeCallbacks(guard);
        dialog=null;
        WebView v=web;web=null;
        if(v==null)return;
        try{v.stopLoading();}catch(RuntimeException ignored){}
        if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
        try{v.destroy();}catch(RuntimeException ignored){}
    }
    void close(){
        Dialog d=dialog;
        release();
        if(d!=null&&d.isShowing())d.dismiss();
    }
}
