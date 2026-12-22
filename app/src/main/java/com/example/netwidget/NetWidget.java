package com.example.netwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
        else if (Intent.ACTION_LOCALE_CHANGED.equals(a)) {
            // Сменили язык системы: перерисовать, если виджет добавлен
            int[] ids = AppWidgetManager.getInstance(c)
                    .getAppWidgetIds(new ComponentName(c, NetWidget.class));
            if (ids.length > 0) update(c, false);
        } else super.onReceive(c, i);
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
                show(c, "…", c.getString(R.string.updating));
                if (wait) Thread.sleep(2000); // ждём, пока сеть заработает
                ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
                NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (n == null) {
                    show(c, c.getString(R.string.no_network), "");
                    return;
                }
                String type = n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "VPN"
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? c.getString(R.string.mobile)
                        : c.getString(R.string.network);
                String[] provider = lookup(c); // название и домен
                String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
                String info = type + " · " + time;
                show(c, provider[0], info); // сначала текст, чтобы не ждать значок
                Bitmap icon = favicon(provider[1]);
                if (icon != null) show(c, provider[0], info, icon);
            } catch (Exception e) {
                show(c, c.getString(R.string.error), c.getString(R.string.tap_again));
            } finally {
                result.finish();
            }
        }).start();
    }

    private String[] lookup(Context c) {
        try {
            JSONObject info = get("https://ipwho.is/").getJSONObject("connection");
            return new String[]{info.getString("isp"), info.optString("domain")};
        } catch (Exception first) {
            try { // запасной сервис, домен не отдаёт
                return new String[]{get("https://ipinfo.io/json").getString("org")
                        .replaceFirst("^AS\\d+ ", ""), ""};
            } catch (Exception second) {
                return new String[]{c.getString(R.string.unknown), ""};
            }
        }
    }

    // Значок сайта провайдера: сервис Google, затем сам сайт
    private Bitmap favicon(String domain) {
        if (!domain.matches("[A-Za-z0-9.-]+\\.[A-Za-z0-9-]+")) return null;
        String[] urls = {
                "https://www.google.com/s2/favicons?sz=64&domain=" + domain,
                "https://" + domain + "/favicon.ico"
        };
        for (String url : urls) {
            try {
                HttpURLConnection h = open(url);
                try (InputStream in = h.getInputStream()) {
                    Bitmap b = BitmapFactory.decodeStream(in);
                    // большие картинки не помещаются в RemoteViews
                    if (b != null) return Bitmap.createScaledBitmap(b, 96, 96, true);
                } finally {
                    h.disconnect();
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(2000);
        h.setReadTimeout(2000);
        return h;
    }

    private JSONObject get(String url) throws Exception {
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream();
             Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
            return new JSONObject(s.next());
        } finally {
            h.disconnect();
        }
    }

    private void show(Context c, String title, String subtitle) {
        show(c, title, subtitle, null);
    }

    private void show(Context c, String title, String subtitle, Bitmap icon) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        if (icon != null) v.setImageViewBitmap(R.id.icon, icon);
        v.setTextViewText(R.id.provider, title);
        v.setTextViewText(R.id.info, subtitle);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getBroadcast(c, 0,
                new Intent(c, NetWidget.class).setAction(REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c)
                .updateAppWidget(new ComponentName(c, NetWidget.class), v);
    }
}
