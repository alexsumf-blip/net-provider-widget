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
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

public class NetWidget extends AppWidgetProvider {
    private static final String REFRESH = "netwidget.REFRESH";
    static final String NET = "netwidget.NET";
    // Номер последнего обновления, чтобы старый ответ не затёр новый
    private static final AtomicInteger latest = new AtomicInteger();

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (REFRESH.equals(a) || NET.equals(a)) {
            if (REFRESH.equals(a)) NetService.start(c);
            update(c, NET.equals(a));
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            NetService.start(c);
            if (NetService.hasWidgets(c)) update(c, true);
        }
        else if (Intent.ACTION_LOCALE_CHANGED.equals(a)) {
            // Сменили язык системы: перерисовать, если виджет добавлен
            int[] ids = AppWidgetManager.getInstance(c)
                    .getAppWidgetIds(new ComponentName(c, NetWidget.class));
            if (ids.length > 0) update(c, false);
        } else super.onReceive(c, i);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        NetService.start(c);
        update(c, false);
    }

    @Override
    public void onDisabled(Context c) {
        // Последний виджет удалён: служба не нужна
        c.stopService(new Intent(c, NetService.class));
    }

    private void update(Context c, boolean wait) {
        PendingResult result = goAsync();
        int number = latest.incrementAndGet();
        new Thread(() -> {
            try {
                show(c, "…", c.getString(R.string.updating));
                if (wait) Thread.sleep(1000); // ждём, пока сеть заработает
                ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
                NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (n == null) {
                    show(c, c.getString(R.string.no_network), "");
                    return;
                }
                int type = n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? R.drawable.ic_vpn
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? R.drawable.ic_wifi
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? R.drawable.ic_cell
                        : R.drawable.ic_net;
                String[] provider = lookup(c); // название и домен
                if (number != latest.get()) return; // сеть уже сменилась
                String name = shortName(provider[0], provider[1]);
                String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
                show(c, name, time, type, null); // сначала текст, чтобы не ждать значок
                Bitmap icon = favicon(provider[1]);
                if (icon != null && number == latest.get()) show(c, name, time, type, icon);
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

    // Короткое название: из домена, иначе без юридических форм
    static String shortName(String isp, String domain) {
        String[] p = domain.toLowerCase(Locale.ROOT).split("\\.");
        if (p.length >= 2) {
            int i = p.length - 2;
            if (i > 0 && p[i].matches("com|net|org|co|in|edu|gov")) i--;
            if (!p[i].isEmpty()) return Character.toUpperCase(p[i].charAt(0)) + p[i].substring(1);
        }
        String name = isp.replaceAll("(?i)\\b(private joint[- ]stock company|public joint[- ]stock company"
                        + "|joint[- ]stock company|limited liability company|private enterprise"
                        + "|llc|ltd|limited|inc|pjsc|prjsc|jsc|tov|fop|pe|gmbh)\\b\\.?", "")
                .replaceAll("[\"«»]", "")
                .replaceAll("\\s+", " ")
                .replaceAll("^[\\s,.-]+|[\\s,.-]+$", "");
        return name.isEmpty() ? isp : name;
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
        show(c, title, subtitle, 0, null);
    }

    private void show(Context c, String title, String subtitle, int type, Bitmap icon) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        if (icon != null) v.setImageViewBitmap(R.id.icon, icon);
        v.setTextViewText(R.id.provider, title);
        v.setTextViewText(R.id.info, subtitle);
        if (type != 0) {
            v.setImageViewResource(R.id.type, type);
            v.setViewVisibility(R.id.type, View.VISIBLE);
        }
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getBroadcast(c, 0,
                new Intent(c, NetWidget.class).setAction(REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c)
                .updateAppWidget(new ComponentName(c, NetWidget.class), v);
    }
}
