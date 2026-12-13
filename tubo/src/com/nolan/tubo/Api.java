package com.nolan.tubo;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;

/** Talks to the relay server over plain HTTP. All methods block: call off the UI thread. */
public class Api {
    static final String DEFAULT_SERVER = "http://tube.tunnel.ellotecnologia.com/yDLjI9OMHV8JEMAqRQbjYg";

    static String server(Context c) {
        return c.getSharedPreferences("tubo", 0).getString("server", DEFAULT_SERVER);
    }

    static void setServer(Context c, String url) {
        SharedPreferences.Editor e = c.getSharedPreferences("tubo", 0).edit();
        e.putString("server", url.trim().replaceAll("/+$", ""));
        e.commit();
    }

    static byte[] get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(130000); // channel listing can take a while on first load
        InputStream in = h.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    static JSONArray getArray(Context c, String path) throws Exception {
        return new JSONArray(new String(get(server(c) + path), "UTF-8"));
    }

    static String state(Context c, String prefix, String id) throws Exception {
        String s = new String(get(server(c) + "/" + prefix + "/" + id), "UTF-8");
        return new org.json.JSONObject(s).getString("state");
    }

    static Bitmap chanThumb(Context c, String id) throws Exception {
        byte[] b = get(server(c) + "/chanthumb/" + id);
        return BitmapFactory.decodeByteArray(b, 0, b.length);
    }

    static Bitmap thumb(Context c, String id) throws Exception {
        byte[] b = get(server(c) + "/thumb/" + id);
        return BitmapFactory.decodeByteArray(b, 0, b.length);
    }
}
