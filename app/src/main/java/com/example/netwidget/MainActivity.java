package com.example.netwidget;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String DEFAULT_HOST = "1.1.1.1";
    private LinearLayout rows, more;
    private TextView speedResult;
    private Button speed;
    private ProgressBar progress;
    private String externalIpv6 = "";
    private Button add, ping;
    private TextView pingResult;
    private EditText pingHost;
    private CheckBox notify, beep, status;
    private Spinner server;
    private EditText serverAddress;
    private final List<Servers.Server> servers = new ArrayList<>();
    private boolean pinging;

    private final SharedPreferences.OnSharedPreferenceChangeListener listener =
            (prefs, key) -> fill();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 48, 48, 48);

        TextView pull = text(box, "", 14);
        pull.setGravity(Gravity.CENTER);
        pull.setVisibility(View.GONE);

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);
        more = new LinearLayout(this);
        more.setOrientation(LinearLayout.VERTICAL);
        box.addView(more);

        button(box, R.string.refresh).setOnClickListener(v -> refreshAll());
        button(box, R.string.share).setOnClickListener(v -> share());

        section(box, R.string.section_ping);
        pingResult = value(box, "");
        text(box, getString(R.string.ping_address), 12).setPadding(0, 24, 0, 0);
        pingHost = new EditText(this);
        pingHost.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        pingHost.setText(Info.prefs(this).getString("pingHost", DEFAULT_HOST));
        box.addView(pingHost);
        ping = button(box, R.string.ping_again);
        ping.setOnClickListener(v -> ping());
        section(box, R.string.speed_test);
        text(box, getString(R.string.server), 12);
        server = new Spinner(this);
        box.addView(server);
        serverAddress = new EditText(this);
        serverAddress.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        serverAddress.setHint(R.string.server_hint);
        serverAddress.setText(Info.prefs(this).getString("serverAddress", ""));
        box.addView(serverAddress);
        servers.addAll(Servers.parse(Info.prefs(this).getString("servers", "[]")));
        fillServers();
        server.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                choose(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        loadServers();
        speed = button(box, R.string.speed_test);
        speed.setOnClickListener(v -> speedTest());
        text(box, getString(R.string.traffic_warning, Speed.DOWN_LIMIT_MB + Speed.UP_LIMIT_MB), 12);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setVisibility(View.GONE);
        box.addView(progress);
        speedResult = value(box, "");
        section(box, R.string.section_settings);
        button(box, R.string.history).setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));

        notify = new CheckBox(this);
        notify.setText(R.string.notify_change);
        box.addView(notify);
        notify.setOnClickListener(v -> setNotify(notify.isChecked()));
        beep = new CheckBox(this);
        beep.setText(R.string.beep_change);
        beep.setChecked(Info.prefs(this).getBoolean("beep", false));
        box.addView(beep);
        beep.setOnClickListener(v ->
                Info.prefs(this).edit().putBoolean("beep", beep.isChecked()).apply());
        status = new CheckBox(this);
        status.setText(R.string.status_show);
        box.addView(status);
        status.setOnClickListener(v -> setStatus(status.isChecked()));

        button(box, R.string.hide_watching).setOnClickListener(v -> openWatchingSettings());
        text(box, getString(R.string.hide_watching_hint), 13);

        text(box, getString(R.string.interval), 14).setPadding(0, 24, 0, 0);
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

        divider(box);
        text(box, getString(R.string.help), 13).setPadding(0, 48, 0, 0);

        // Версия берётся из build.gradle
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            TextView footer = text(box, "v" + version, 12);
            footer.setGravity(Gravity.CENTER);
            footer.setPadding(0, 48, 0, 0);
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        ScrollView scroll = new PullScrollView(this, pull, this::refreshAll);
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
        notify.setChecked(Info.prefs(this).getBoolean("notify", false)
                && getSystemService(NotificationManager.class).areNotificationsEnabled());
        status.setChecked(Info.status(this)
                && getSystemService(NotificationManager.class).areNotificationsEnabled());
        fill();
        refresh();
        details();
        ping();
    }

    // Сигнал и DNS читаются сразу, внешний IPv6 приходит следом
    private void details() {
        externalIpv6 = "";
        fillDetails();
        new Thread(() -> {
            String ip = Details.externalIpv6();
            runOnUiThread(() -> {
                externalIpv6 = ip;
                fillDetails();
            });
        }).start();
    }

    private void fillDetails() {
        more.removeAllViews();
        Details d = Details.read(this);
        row(more, R.string.signal, d.signal);
        row(more, R.string.external_ipv6, externalIpv6);
        row(more, R.string.local_ipv6, d.localIpv6);
        row(more, R.string.dns, d.dns);
    }

    private void speedTest() {
        int position = server.getSelectedItemPosition();
        String own = null;
        Speed test = Speed.cloudflare();
        if (position == servers.size() + 1) {
            own = Servers.https(serverAddress.getText().toString());
            if (own == null) {
                serverAddress.setError("https://…");
                return;
            }
            Info.prefs(this).edit()
                    .putString("serverAddress", serverAddress.getText().toString()).apply();
            test = Speed.librespeed(own, "garbage.php", "empty.php");
        } else if (position > 0) {
            Servers.Server s = servers.get(position - 1);
            test = Speed.librespeed(s.base, s.download, s.upload);
        }
        Speed chosen = test;
        String base = own;
        speed.setEnabled(false);
        speedResult.setText(R.string.speed_running);
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            String result;
            try {
                Speed run = chosen;
                double down;
                try {
                    down = run.download(part -> showProgress(part / 2));
                } catch (FileNotFoundException e) {
                    if (base == null) throw e;
                    // у своего сервера файлы могут лежать в папке backend
                    run = Speed.librespeed(base, "backend/garbage.php", "backend/empty.php");
                    down = run.download(part -> showProgress(part / 2));
                }
                double up = run.upload(part -> showProgress(0.5 + part / 2));
                result = getString(R.string.speed_result, down, up);
            } catch (IOException e) {
                result = getString(R.string.speed_failed);
            }
            String done = result;
            runOnUiThread(() -> {
                speedResult.setText(done);
                progress.setVisibility(View.GONE);
                speed.setEnabled(true);
            });
        }).start();
    }

    private void showProgress(double part) {
        int value = (int) (part * 1000);
        progress.post(() -> progress.setProgress(value));
    }

    // Всё, что сейчас видно в окне, одним текстом
    private void share() {
        StringBuilder all = new StringBuilder();
        for (LinearLayout part : new LinearLayout[]{rows, more}) {
            for (int i = 0; i < part.getChildCount(); i++) {
                all.append(((TextView) part.getChildAt(i)).getText()).append('\n');
            }
        }
        all.append(pingResult.getText()).append('\n').append(speedResult.getText());
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, all.toString().trim());
        startActivity(Intent.createChooser(send, getString(R.string.share)));
    }

    // Всё, кроме теста скорости: он только по своей кнопке
    private void refreshAll() {
        refresh();
        details();
        ping();
    }

    // 0 — Cloudflare, дальше серверы LibreSpeed, последний пункт — свой адрес
    private void fillServers() {
        String chosen = Info.prefs(this).getString("server", "");
        List<Object> items = new ArrayList<>();
        items.add(getString(R.string.server_auto));
        items.addAll(servers);
        items.add(getString(R.string.server_custom));
        int position = 0;
        if (chosen.equals("custom")) position = items.size() - 1;
        for (int i = 0; i < servers.size(); i++) {
            if (servers.get(i).base.equals(chosen)) position = i + 1;
        }
        ArrayAdapter<Object> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        server.setAdapter(adapter);
        server.setSelection(position);
        serverAddress.setVisibility(chosen.equals("custom") ? View.VISIBLE : View.GONE);
    }

    private void choose(int position) {
        boolean custom = position == servers.size() + 1;
        String chosen = custom ? "custom" : position == 0 ? "" : servers.get(position - 1).base;
        Info.prefs(this).edit().putString("server", chosen).apply();
        serverAddress.setVisibility(custom ? View.VISIBLE : View.GONE);
    }

    private void loadServers() {
        new Thread(() -> {
            try {
                String json = Servers.load();
                List<Servers.Server> fresh = Servers.parse(json);
                if (fresh.isEmpty()) return;
                runOnUiThread(() -> {
                    Info.prefs(this).edit().putString("servers", json).apply();
                    servers.clear();
                    servers.addAll(fresh);
                    fillServers();
                });
            } catch (IOException ignored) {
                // остаётся прошлый список
            }
        }).start();
    }

    private void setStatus(boolean on) {
        Info.prefs(this).edit().putBoolean("status", on).apply();
        setStatusAllowed(on);
        if (on) askNotifications(2);
    }

    // После ответа на запрос разрешения: показать или убрать уведомление
    private void setStatusAllowed(boolean on) {
        Info.prefs(this).edit().putBoolean("status", on).apply();
        if (NetService.needed(this)) NetService.start(this);
        else stopService(new Intent(this, NetService.class));
    }

    // Системные настройки именно этой категории уведомлений
    private void openWatchingSettings() {
        // Категории может ещё не быть, если служба не запускалась
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("watch", getString(R.string.watching),
                        NotificationManager.IMPORTANCE_MIN));
        try {
            startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, "watch"));
        } catch (ActivityNotFoundException ignored) {
        }
    }

    private void setNotify(boolean on) {
        Info.prefs(this).edit().putBoolean("notify", on).apply();
        if (on) askNotifications(1);
    }

    private void askNotifications(int code) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, code);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length == 0) return;
        boolean granted = results[0] == PackageManager.PERMISSION_GRANTED;
        if (code == 1 && !granted) {
            notify.setChecked(false);
            setNotify(false);
        } else if (code == 2) {
            status.setChecked(granted);
            setStatusAllowed(granted);
        }
    }

    // Короткая проверка: четыре соединения с выбранным адресом
    private void ping() {
        if (pinging) return;
        // Пустое поле возвращает адрес по умолчанию
        String typed = pingHost.getText().toString().trim();
        String host = typed.isEmpty() ? DEFAULT_HOST : typed;
        if (typed.isEmpty()) pingHost.setText(host);
        Info.prefs(this).edit().putString("pingHost", host).apply();
        pinging = true;
        ping.setEnabled(false);
        pingResult.setText(getString(R.string.ping, host, "…"));
        new Thread(() -> {
            long sum = 0, min = Long.MAX_VALUE, max = 0;
            int ok = 0;
            for (int i = 0; i < 4; i++) {
                long ms = Net.pingTime(host, 1500);
                if (ms < 0) continue;
                ok++;
                sum += ms;
                min = Math.min(min, ms);
                max = Math.max(max, ms);
            }
            String result = ok == 0 ? getString(R.string.no_answer)
                    : getString(R.string.ping_result, sum / ok, min, max, 4 - ok);
            runOnUiThread(() -> {
                pingResult.setText(getString(R.string.ping, host, result));
                ping.setEnabled(true);
                pinging = false;
            });
        }).start();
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
        TextView title = text(rows, p.getString("name", "…"), 28);
        String domain = p.getString("domain", "");
        if (Info.validDomain(domain)) link(title, domain);
        row(rows, R.string.provider, p.getString("isp", ""));
        row(rows, R.string.external_ip, p.getString("ip", ""));
        row(rows, R.string.local_ip, p.getString("localIp", ""));
        row(rows, R.string.connection, p.getString("type", ""));
        row(rows, R.string.asn, p.getString("asn", ""));
        row(rows, R.string.place, p.getString("place", ""));
        row(rows, R.string.updated, p.getString("time", ""));
        if ("VPN".equals(p.getString("type", ""))) {
            text(rows, getString(R.string.vpn_hint), 13).setPadding(0, 24, 0, 0);
        }
    }

    // Название провайдера открывает его сайт
    private void link(TextView view, String domain) {
        view.setText(view.getText() + " ↗"); // значок внешней ссылки
        view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        view.setTextColor(view.getLinkTextColors());
        view.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + domain)));
            } catch (ActivityNotFoundException ignored) {
            }
        });
    }

    private void row(LinearLayout parent, int label, String value) {
        if (value.isEmpty()) return;
        text(parent, getString(label), 12).setPadding(0, 24, 0, 0);
        value(parent, value).setTextIsSelectable(true); // чтобы скопировать IP
    }

    // Результаты выделяются цветом и жирным
    private TextView value(LinearLayout parent, String value) {
        TextView view = text(parent, value, 18);
        view.setTextColor(getColor(R.color.accent_value));
        view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private void section(LinearLayout parent, int title) {
        divider(parent);
        TextView view = text(parent, getString(title), 20);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setPadding(0, 0, 0, 16);
    }

    private void divider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(getColor(R.color.divider));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 3);
        size.setMargins(0, 48, 0, 32);
        parent.addView(line, size);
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
