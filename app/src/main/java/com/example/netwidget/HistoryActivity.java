package com.example.netwidget;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class HistoryActivity extends Activity {
    private LinearLayout rows;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.history);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 48, 48, 48);

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);

        Button clear = new Button(this);
        clear.setText(R.string.clear_history);
        clear.setOnClickListener(v -> {
            History.clear(this);
            fill();
        });
        box.addView(clear);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
    }

    private void fill() {
        rows.removeAllViews();
        JSONArray list = History.entries(this);
        if (list.length() == 0) text(getString(R.string.history_empty), 16);
        SimpleDateFormat format = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
        for (int i = 0; i < list.length(); i++) {
            JSONObject entry = list.optJSONObject(i);
            if (entry == null) continue;
            text(format.format(new Date(entry.optLong("time"))), 12).setPadding(0, 24, 0, 0);
            text(name(entry.optString("from")) + " → " + name(entry.optString("to")), 18);
        }
    }

    private String name(String value) {
        return value.isEmpty() ? getString(R.string.offline) : value;
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        rows.addView(view);
        return view;
    }
}
