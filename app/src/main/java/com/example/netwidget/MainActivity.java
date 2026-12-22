package com.example.netwidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private LinearLayout rows;
    private Button add;

    private final SharedPreferences.OnSharedPreferenceChangeListener listener =
            (prefs, key) -> fill();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 48, 48, 48);

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);

        button(box, R.string.refresh).setOnClickListener(v -> refresh());

        text(box, getString(R.string.interval), 14).setPadding(0, 48, 0, 0);
        EditText minutes = new EditText(this);
        minutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutes.setText(String.valueOf(Info.minutes(this)));
        box.addView(minutes);
        button(box, R.string.save).setOnClickListener(v -> {
            try {
                int value = Integer.parseInt(minutes.getText().toString());
                Info.prefs(this).edit().putInt("minutes", Math.min(value, 1440)).apply();
                minutes.setText(String.valueOf(Info.minutes(this)));
                NetService.start(this);
                Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
            } catch (NumberFormatException e) {
                minutes.setError("0–1440");
            }
        });

        add = button(box, R.string.add_widget);
        add.setOnClickListener(v -> getSystemService(AppWidgetManager.class)
                .requestPinAppWidget(new ComponentName(this, NetWidget.class), null, null));

        text(box, getString(R.string.help), 13).setPadding(0, 48, 0, 0);

        // Версия берётся из build.gradle
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            TextView footer = text(box, "v" + version, 12);
            footer.setGravity(Gravity.CENTER);
            footer.setPadding(0, 48, 0, 0);
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Info.prefs(this).registerOnSharedPreferenceChangeListener(listener);
        add.setVisibility(!NetService.hasWidgets(this)
                && getSystemService(AppWidgetManager.class).isRequestPinAppWidgetSupported()
                ? Button.VISIBLE : Button.GONE);
        NetService.start(this);
        fill();
        refresh();
    }

    @Override
    protected void onPause() {
        Info.prefs(this).unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }

    private void refresh() {
        sendBroadcast(new Intent(this, NetWidget.class).setAction(NetWidget.REFRESH));
    }

    private void fill() {
        rows.removeAllViews();
        SharedPreferences p = Info.prefs(this);
        text(rows, p.getString("name", "…"), 28);
        row(R.string.provider, p.getString("isp", ""));
        row(R.string.external_ip, p.getString("ip", ""));
        row(R.string.local_ip, p.getString("localIp", ""));
        row(R.string.connection, p.getString("type", ""));
        row(R.string.asn, p.getString("asn", ""));
        row(R.string.place, p.getString("place", ""));
        row(R.string.updated, p.getString("time", ""));
        if ("VPN".equals(p.getString("type", ""))) {
            text(rows, getString(R.string.vpn_hint), 13).setPadding(0, 24, 0, 0);
        }
    }

    private void row(int label, String value) {
        if (value.isEmpty()) return;
        text(rows, getString(label), 12).setPadding(0, 24, 0, 0);
        text(rows, value, 18).setTextIsSelectable(true); // чтобы скопировать IP
    }

    private TextView text(LinearLayout parent, String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        parent.addView(view);
        return view;
    }

    private Button button(LinearLayout parent, int label) {
        Button view = new Button(this);
        view.setText(label);
        parent.addView(view);
        return view;
    }
}
