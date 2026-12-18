package com.tracker.portfolio;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class MainActivity extends Activity {
    private WebView web;
    private SharedPreferences prefs;
    private final ExecutorService pool = Executors.newFixedThreadPool(10);      // individual quotes
    private final ExecutorService batches = Executors.newCachedThreadPool();   // one task per refresh

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#0B0F19"));
        getWindow().setNavigationBarColor(Color.parseColor("#0B0F19"));
        prefs = getSharedPreferences("portfolio", MODE_PRIVATE);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0F1420"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebChromeClient(new WebChromeClient()); // enables confirm() dialogs
        web.addJavascriptInterface(new Bridge(), "Native");
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
        web.pauseTimers(); // stop the 1-min refresh while the app is in background
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.resumeTimers();
        web.onResume();
        web.evaluateJavascript("window.onAppResume && window.onAppResume()", null);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.onBack ? window.onBack() : false", v -> {
            if (!"true".equals(v)) MainActivity.super.onBackPressed();
        });
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        batches.shutdownNow();
        web.destroy();
        super.onDestroy();
    }

    /** Methods callable from JavaScript as window.Native.* */
    private class Bridge {
        @JavascriptInterface
        public String load() {
            return prefs.getString("data", "");
        }

        @JavascriptInterface
        public void save(String json) {
            prefs.edit().putString("data", json).apply();
        }

        /** Fetch quotes in the background, then call window.__quotesCb(id, json). */
        @JavascriptInterface
        public void fetchQuotes(final String cbId, final String csv) {
            batches.submit(() -> {
                JSONObject out = new JSONObject();
                try {
                    LinkedHashSet<String> syms = new LinkedHashSet<>();
                    for (String sym : csv.split(",")) if (!sym.trim().isEmpty()) syms.add(sym.trim());
                    List<String> keys = new ArrayList<>(syms);
                    List<Future<JSONObject>> futures = new ArrayList<>();
                    for (String sym : keys) futures.add(pool.submit(() -> fetchQuote(sym)));
                    for (int i = 0; i < keys.size(); i++) {
                        try { out.put(keys.get(i), futures.get(i).get()); }
                        catch (Exception e) { out.put(keys.get(i), err(e)); }
                    }
                } catch (Exception ignored) { }
                reply(cbId, out.toString());
            });
        }

        /** Search tickers by company name; replies with Yahoo's raw "quotes" array. */
        @JavascriptInterface
        public void searchSymbols(final String cbId, final String query) {
            batches.submit(() -> {
                String result = "[]";
                try {
                    String body = httpGet("https://query2.finance.yahoo.com/v1/finance/search?q="
                            + URLEncoder.encode(query, "UTF-8") + "&quotesCount=20&newsCount=0");
                    if (body != null) result = new JSONObject(body).optJSONArray("quotes").toString();
                } catch (Exception ignored) { }
                reply(cbId, result);
            });
        }
    }

    private void reply(String cbId, String json) {
        final String js = "window.__nativeCb(" + JSONObject.quote(cbId) + "," + JSONObject.quote(json) + ")";
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    /** Returns the response body, or null on non-200. */
    private static String httpGet(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (c.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject err(Exception e) {
        JSONObject o = new JSONObject();
        try { o.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
        return o;
    }

    /** Yahoo Finance chart API: price, previous close, last trade time, name. */
    private static JSONObject fetchQuote(String symbol) {
        HttpURLConnection c = null;
        try {
            URL url = new URL("https://query1.finance.yahoo.com/v8/finance/chart/"
                    + URLEncoder.encode(symbol, "UTF-8") + "?range=1d&interval=1d");
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (c.getResponseCode() != 200) {
                JSONObject o = new JSONObject();
                o.put("error", "HTTP " + c.getResponseCode());
                return o;
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            JSONObject meta = new JSONObject(sb.toString())
                    .getJSONObject("chart").getJSONArray("result").getJSONObject(0).getJSONObject("meta");
            JSONObject o = new JSONObject();
            if (!meta.has("regularMarketPrice")) { o.put("error", "no price"); return o; }
            double price = meta.getDouble("regularMarketPrice");
            double prev = meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", price));
            o.put("price", price);
            o.put("prevClose", Double.isNaN(prev) ? price : prev);
            o.put("time", meta.optLong("regularMarketTime", 0)); // last trade, epoch seconds
            o.put("currency", meta.optString("currency"));
            o.put("name", meta.optString("shortName", meta.optString("longName", symbol)));
            return o;
        } catch (Exception e) {
            return err(e);
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
