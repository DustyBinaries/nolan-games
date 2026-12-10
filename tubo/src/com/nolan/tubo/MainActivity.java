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
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Toast;
import org.json.JSONArray;

/** Channel list. Menu button changes the server address. */
public class MainActivity extends ListActivity {
    private String[] ids = new String[0];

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
                    String[] names = new String[a.length()];
                    for (int i = 0; i < a.length(); i++) {
                        ids[i] = a.getJSONObject(i).getString("id");
                        names[i] = a.getJSONObject(i).getString("name");
                    }
                    setListAdapter(new ArrayAdapter<String>(MainActivity.this,
                        android.R.layout.simple_list_item_1, names));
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
        i.putExtra("name", ((ArrayAdapter<?>) getListAdapter()).getItem(pos).toString());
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
}
