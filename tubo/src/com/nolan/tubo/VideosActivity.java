package com.nolan.tubo;

import android.app.ListActivity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.HashMap;
import org.json.JSONArray;

/** Videos of one channel, with thumbnails. */
public class VideosActivity extends ListActivity {
    private JSONArray vids = new JSONArray();
    private final HashMap<String, Bitmap> thumbs = new HashMap<String, Bitmap>();
    private final HashMap<String, Boolean> loading = new HashMap<String, Boolean>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle(getIntent().getStringExtra("name"));
        setListAdapter(new Adapter());
        new AsyncTask<Void, Void, JSONArray>() {
            protected JSONArray doInBackground(Void... v) {
                try {
                    return Api.getArray(VideosActivity.this, "/videos/" + getIntent().getStringExtra("id"));
                } catch (Exception e) { return null; }
            }
            protected void onPostExecute(JSONArray a) {
                if (a != null) { vids = a; ((BaseAdapter) getListAdapter()).notifyDataSetChanged(); }
                else setTitle("Sem conexao");
            }
        }.execute();
    }

    @Override protected void onListItemClick(ListView l, View v, int pos, long id) {
        try {
            Intent i = new Intent(this, PlayerActivity.class);
            i.putExtra("id", vids.getJSONObject(pos).getString("id"));
            startActivity(i);
        } catch (Exception e) { }
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return vids.length(); }
        public Object getItem(int i) { return null; }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View v, ViewGroup parent) {
            Context c = VideosActivity.this;
            if (v == null) {
                LinearLayout row = new LinearLayout(c);
                row.setPadding(4, 4, 4, 4);
                ImageView img = new ImageView(c);
                img.setId(1);
                img.setLayoutParams(new LinearLayout.LayoutParams(96, 72));
                TextView t = new TextView(c);
                t.setId(2);
                t.setTextSize(14);
                t.setPadding(8, 0, 0, 0);
                row.addView(img);
                row.addView(t);
                v = row;
            }
            try {
                final String id = vids.getJSONObject(pos).getString("id");
                int secs = vids.getJSONObject(pos).getInt("duration");
                ((TextView) v.findViewById(2)).setText(vids.getJSONObject(pos).getString("title")
                    + "\n" + secs / 60 + ":" + (secs % 60 < 10 ? "0" : "") + secs % 60);
                ImageView img = (ImageView) v.findViewById(1);
                Bitmap bm = thumbs.get(id);
                img.setImageBitmap(bm);
                if (bm == null && !loading.containsKey(id)) {
                    loading.put(id, true);
                    new AsyncTask<Void, Void, Bitmap>() {
                        protected Bitmap doInBackground(Void... p) {
                            try { return Api.thumb(VideosActivity.this, id); } catch (Exception e) { return null; }
                        }
                        protected void onPostExecute(Bitmap b) {
                            if (b != null) { thumbs.put(id, b); ((BaseAdapter) getListAdapter()).notifyDataSetChanged(); }
                            else loading.remove(id);
                        }
                    }.execute();
                }
            } catch (Exception e) { }
            return v;
        }
    }
}
