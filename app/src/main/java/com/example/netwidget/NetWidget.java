package com.example.netwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Scanner;

public class NetWidget extends AppWidgetProvider {
    private static final String REFRESH = "netwidget.REFRESH";
    private static final String NET = "netwidget.NET";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (REFRESH.equals(a) || NET.equals(a)) update(c, NET.equals(a));
        else super.onReceive(c, i);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        // Обновление при появлении новой сети
        NetworkRequest request = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        c.getSystemService(ConnectivityManager.class)
                .registerNetworkCallback(request, networkIntent(c));
        update(c, false);
    }

    @Override
    public void onDisabled(Context c) {
        // Последний виджет удалён: отписываемся
        try {
            c.getSystemService(ConnectivityManager.class)
                    .unregisterNetworkCallback(networkIntent(c));
        } catch (IllegalArgumentException ignored) {
        }
    }

    private PendingIntent networkIntent(Context c) {
        return PendingIntent.getBroadcast(c, 1,
                new Intent(c, NetWidget.class).setAction(NET),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }

    private void update(Context c, boolean wait) {
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                show(c, "…", "обновляю");
                if (wait) Thread.sleep(2000); // ждём, пока сеть заработает
                ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
                NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (n == null) {
                    show(c, "Нет сети", "");
                    return;
                }
                String type = n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "VPN"
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "Мобильная"
                        : "Сеть";
                String provider = lookup();
                String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
                show(c, provider, type + " · " + time);
            } catch (Exception e) {
                show(c, "Ошибка", "нажмите ещё раз");
            } finally {
                result.finish();
            }
        }).start();
    }

    private String lookup() {
        try {
            return get("https://ipwho.is/").getJSONObject("connection").getString("isp");
        } catch (Exception first) {
            try { // запасной сервис
                return get("https://ipinfo.io/json").getString("org")
                        .replaceFirst("^AS\\d+ ", "");
            } catch (Exception second) {
                return "Не определён";
            }
        }
    }

    private JSONObject get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(2000);
        h.setReadTimeout(2000);
        try (InputStream in = h.getInputStream();
             Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
            return new JSONObject(s.next());
        } finally {
            h.disconnect();
        }
    }

    private void show(Context c, String title, String subtitle) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.provider, title);
        v.setTextViewText(R.id.info, subtitle);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getBroadcast(c, 0,
                new Intent(c, NetWidget.class).setAction(REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c)
                .updateAppWidget(new ComponentName(c, NetWidget.class), v);
    }
}
