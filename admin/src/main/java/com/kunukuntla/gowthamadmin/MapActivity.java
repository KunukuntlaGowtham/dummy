package com.kunukuntla.gowthamadmin;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One map with every phone on it. The phones that have shared a location (passed in as "pts":
 * lat, lon, who, model, when, online) are drawn as pins on an OpenStreetMap - green when online,
 * gold when last seen a while ago - each tappable for who and when. No map key or account is
 * needed: the map tiles come from OpenStreetMap, the rest is drawn in the page.
 */
public class MapActivity extends Activity {

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui ui = new Ui(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0B0E);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        TextView back = ui.text("‹ Back", 16, ui.goldLight, true);
        back.setPadding(0, 0, ui.dp(14), 0);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(ui.text("🗺  Where the phones are", 16, ui.text, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bar);

        WebView web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1));
        setContentView(root);

        String pts = getIntent().getStringExtra("pts");
        if (pts == null || pts.isEmpty()) pts = "[]";
        web.loadDataWithBaseURL("https://map.gowtham.local/", html(pts), "text/html", "utf-8", null);
    }

    /** The map page: OpenStreetMap tiles with a pin per phone (data embedded as {@code pts}). */
    private static String html(String pts) {
        // Nothing in who/model is HTML here - it is escaped in the page before it is shown - but
        // close any "</script>" that might sit inside a value so it can't end the script early.
        String safe = pts.replace("</", "<\\/");
        return "<!doctype html><html><head><meta charset=utf-8>"
                + "<meta name=viewport content=\"width=device-width,initial-scale=1\">"
                + "<link rel=stylesheet href=\"https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css\">"
                + "<style>html,body,#map{height:100%;margin:0;background:#0b0b0e}"
                + ".leaflet-popup-content{font:14px sans-serif}</style></head><body><div id=map></div>"
                + "<script src=\"https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js\"></script>"
                + "<script>\n"
                + "var pts=" + safe + ";\n"
                + "function esc(s){return (s||'').replace(/[&<>]/g,function(x){return {'&':'&amp;','<':'&lt;','>':'&gt;'}[x];});}\n"
                + "var map=L.map('map',{attributionControl:true});\n"
                + "L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,"
                + "attribution:'© OpenStreetMap'}).addTo(map);\n"
                + "var at=[];\n"
                + "pts.forEach(function(p){\n"
                + "  var col=p.online?'#32d74b':'#ffb81c';\n"
                + "  var m=L.circleMarker([p.lat,p.lon],{radius:9,weight:2,color:'#111',fillColor:col,fillOpacity:0.95}).addTo(map);\n"
                + "  var acc=p.acc>0?(' · \\u00b1'+Math.round(p.acc)+' m'):'';\n"
                + "  m.bindPopup('<b>'+esc(p.who)+'</b><br>'+esc(p.model)+'<br>'+esc(p.seen)+acc);\n"
                + "  at.push([p.lat,p.lon]);\n"
                + "});\n"
                + "if(at.length===1){map.setView(at[0],15);}\n"
                + "else if(at.length>1){map.fitBounds(L.latLngBounds(at).pad(0.25));}\n"
                + "else{map.setView([20.5937,78.9629],4);}\n"
                + "</script></body></html>";
    }
}
