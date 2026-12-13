package com.nolan.tubo;

import android.app.AlertDialog;
import android.app.ListActivity;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.content.Context;
import android.graphics.Bitmap;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Toast;
import org.json.JSONArray;

/** Channel list. Menu button changes the server address. */
public class MainActivity extends ListActivity {
    private String[] ids = new String[0];
    private String[] names = new String[0];
    private final HashMap<String, Bitmap> thumbs = new HashMap<String, Bitmap>();
    private final HashMap<String, Boolean> loading = new HashMap<String, Boolean>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Tubo - Canais");
    }

    @Override protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        new AsyncTask<Void, Void, JSONArray>() {
            protected JSONArray doInBackground(Void... v) {
                try { return Api.getArray(MainActivity.this, "/channels"); } catch (Exception e) { return null; }
            }
            protected void onPostExecute(JSONArray a) {
                if (a == null) {
                    setListAdapter(new ArrayAdapter<String>(MainActivity.this,
                        android.R.layout.simple_list_item_1, new String[] {"Sem conexao. Toque para tentar de novo."}));
                    ids = new String[0];
                    return;
                }
                try {
                    ids = new String[a.length()];
                    names = new String[a.length()];
                    for (int i = 0; i < a.length(); i++) {
                        ids[i] = a.getJSONObject(i).getString("id");
                        names[i] = a.getJSONObject(i).getString("name");
                    }
                    setListAdapter(new Adapter());
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Erro: " + e, Toast.LENGTH_LONG).show();
                }
            }
        }.execute();
    }

    @Override protected void onListItemClick(ListView l, View v, int pos, long id) {
        if (ids.length == 0) { load(); return; }
        Intent i = new Intent(this, VideosActivity.class);
        i.putExtra("id", ids[pos]);
        i.putExtra("name", names[pos]);
        startActivity(i);
    }

    @Override public boolean onCreateOptionsMenu(Menu m) {
        m.add("Servidor");
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        final EditText e = new EditText(this);
        e.setText(Api.server(this));
        new AlertDialog.Builder(this).setTitle("Endereco do servidor").setView(e)
            .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    Api.setServer(MainActivity.this, e.getText().toString());
                    load();
                }
            }).setNegativeButton("Cancelar", null).show();
        return true;
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return ids.length; }
        public Object getItem(int i) { return null; }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View v, ViewGroup parent) {
            Context c = MainActivity.this;
            if (v == null) {
                LinearLayout row = new LinearLayout(c);
                row.setPadding(6, 6, 6, 6);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                ImageView img = new ImageView(c);
                img.setId(1);
                img.setLayoutParams(new LinearLayout.LayoutParams(48, 48));
                img.setScaleType(ImageView.ScaleType.FIT_CENTER);
                TextView t = new TextView(c);
                t.setId(2);
                t.setTextSize(18);
                t.setPadding(10, 0, 0, 0);
                row.addView(img);
                row.addView(t);
                v = row;
            }
            final String id = ids[pos];
            ((TextView) v.findViewById(2)).setText(names[pos]);
            ImageView img = (ImageView) v.findViewById(1);
            Bitmap bm = thumbs.get(id);
            img.setImageBitmap(bm);
            if (bm == null && !loading.containsKey(id)) {
                loading.put(id, true);
                new AsyncTask<Void, Void, Bitmap>() {
                    protected Bitmap doInBackground(Void... p) {
                        try { return Api.chanThumb(MainActivity.this, id); } catch (Exception e) { return null; }
                    }
                    protected void onPostExecute(Bitmap b) {
                        if (b != null) { thumbs.put(id, b); ((BaseAdapter) getListAdapter()).notifyDataSetChanged(); }
                        else loading.remove(id);
                    }
                }.execute();
            }
            return v;
        }
    }
}
