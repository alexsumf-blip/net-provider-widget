package com.example.netwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

public class NetWidget extends AppWidgetProvider {
    static final String REFRESH = "netwidget.REFRESH";
    static final String NET = "netwidget.NET";
    // Номер последнего обновления, чтобы старый ответ не затёр новый
    private static final AtomicInteger latest = new AtomicInteger();

    // Подписи и значок подключения вместе с копиями для обводки
    private static final int[] TITLE = {R.id.provider_o1, R.id.provider_o2,
            R.id.provider_o3, R.id.provider_o4, R.id.provider};
    private static final int[] SUBTITLE = {R.id.info_o1, R.id.info_o2,
            R.id.info_o3, R.id.info_o4, R.id.info};
    private static final int[] TYPE = {R.id.type_o1, R.id.type_o2,
            R.id.type_o3, R.id.type_o4, R.id.type};
    private static final int[] BARS = {R.id.bars_o1, R.id.bars_o2,
            R.id.bars_o3, R.id.bars_o4, R.id.bars};
    private static final int[] LEVELS = {R.drawable.ic_bars0, R.drawable.ic_bars1,
            R.drawable.ic_bars2, R.drawable.ic_bars3, R.drawable.ic_bars4};
    // Что сейчас нарисовано, чтобы не перерисовывать без изменений
    private static volatile String shownSignal = "";

    // Только палки: сигнал меняется часто, а провайдера заново спрашивать незачем
    static void updateSignal(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (n == null) return;
        int level = Details.level(c, n);
        if (signalKey(n, level).equals(shownSignal)) return;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        signal(v, n, level);
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        manager.partiallyUpdateAppWidget(
                manager.getAppWidgetIds(new ComponentName(c, NetWidget.class)), v);
    }

    // На мобильной сети без VPN палки заменяют значок подключения
    private static boolean barsOnly(NetworkCapabilities n, int level) {
        return level >= 0 && n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                && !n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !n.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    private static String signalKey(NetworkCapabilities n, int level) {
        return level + " " + barsOnly(n, level);
    }

    private static void signal(RemoteViews v, NetworkCapabilities n, int level) {
        for (int id : BARS) {
            if (level >= 0) v.setImageViewResource(id, LEVELS[level]);
            v.setViewVisibility(id, level >= 0 ? View.VISIBLE : View.GONE);
        }
        for (int id : TYPE) v.setViewVisibility(id, barsOnly(n, level) ? View.GONE : View.VISIBLE);
        shownSignal = signalKey(n, level);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (REFRESH.equals(a) || NET.equals(a)) {
            if (REFRESH.equals(a)) NetService.start(c);
            update(c, NET.equals(a));
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            NetService.start(c);
            if (NetService.needed(c)) update(c, true);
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
        // Последний виджет удалён: служба нужна только для уведомления
        if (!Info.status(c)) c.stopService(new Intent(c, NetService.class));
    }

    private void update(Context c, boolean wait) {
        PendingResult result = goAsync();
        int number = latest.incrementAndGet();
        NetService.markUpdated(); // таймер отсчитывается от этого момента
        new Thread(() -> {
            try {
                if (wait) Thread.sleep(1000); // ждём, пока сеть заработает
                ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
                Network network = cm.getActiveNetwork();
                NetworkCapabilities n = cm.getNetworkCapabilities(network);
                if (n == null) {
                    if (number != latest.get()) return;
                    History.offline(c);
                    Info.clear(c, c.getString(R.string.no_network));
                    show(c, c.getString(R.string.no_network), "", 0, null, R.drawable.ic_offline);
                    return;
                }
                int type = R.drawable.ic_net;
                String typeName = c.getString(R.string.network);
                if (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    type = R.drawable.ic_vpn;
                    typeName = "VPN";
                } else if (n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    type = R.drawable.ic_wifi;
                    typeName = "Wi-Fi";
                } else if (n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    type = R.drawable.ic_cell;
                    typeName = c.getString(R.string.mobile);
                }
                Info info = lookup(c);
                // Сервисы не ответили: проверяем, есть ли вообще связь
                boolean offline = info.ip.isEmpty() && !Net.online();
                if (number != latest.get()) return; // сеть уже сменилась
                if (offline) info.isp = "";
                info.name = offline ? c.getString(R.string.offline)
                        : shortName(info.isp, info.domain);
                info.type = typeName;
                info.localIp = localIp(cm.getLinkProperties(network));
                info.time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
                Bitmap icon = favicon(info.domain);
                if (number != latest.get()) return;
                info.save(c);
                if (offline) History.offline(c);
                else if (!info.ip.isEmpty()) {
                    History.provider(c, info.name, info.asn, "VPN".equals(typeName));
                }
                show(c, info.name, info.time, type, icon,
                        offline ? R.drawable.ic_offline : R.drawable.ic_net);
            } catch (Exception e) {
                Info.clear(c, c.getString(R.string.error));
                show(c, c.getString(R.string.error), "", 0, null, R.drawable.ic_net);
            } finally {
                result.finish();
            }
        }).start();
    }

    private static String localIp(LinkProperties link) {
        if (link != null) {
            for (LinkAddress address : link.getLinkAddresses()) {
                if (address.getAddress() instanceof Inet4Address) {
                    return address.getAddress().getHostAddress();
                }
            }
        }
        return "";
    }

    private Info lookup(Context c) {
        Info info = new Info();
        try {
            JSONObject json = get("https://ipwho.is/");
            JSONObject connection = json.getJSONObject("connection");
            info.isp = connection.getString("isp");
            info.domain = connection.optString("domain");
            info.asn = connection.optString("asn");
            info.ip = json.optString("ip");
            info.place = place(json.optString("city"), json.optString("country"));
        } catch (Exception first) {
            try { // запасной сервис, домен не отдаёт
                JSONObject json = get("https://ipinfo.io/json");
                String org = json.getString("org"); // "AS123 Название"
                info.isp = org.replaceFirst("^AS\\d+ ", "");
                info.asn = org.startsWith("AS") ? org.substring(2).split(" ")[0] : "";
                info.ip = json.optString("ip");
                info.place = place(json.optString("city"), json.optString("country"));
            } catch (Exception second) {
                info.isp = c.getString(R.string.unknown);
            }
        }
        return info;
    }

    private static String place(String city, String country) {
        return city.isEmpty() || country.isEmpty() ? city + country : city + ", " + country;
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

    // Значок сайта провайдера: берём самый крупный из доступных
    private Bitmap favicon(String domain) {
        if (!Info.validDomain(domain)) return null;
        String[] urls = {
                "https://www.google.com/s2/favicons?sz=256&domain=" + domain,
                "https://" + domain + "/apple-touch-icon.png",
                "https://" + domain + "/favicon.ico"
        };
        Bitmap best = null;
        for (String url : urls) {
            try {
                HttpURLConnection h = open(url);
                try (InputStream in = h.getInputStream()) {
                    Bitmap b = BitmapFactory.decodeStream(in);
                    if (b != null && (best == null || b.getWidth() > best.getWidth())) best = b;
                } finally {
                    h.disconnect();
                }
            } catch (Exception ignored) {
            }
            if (best != null && best.getWidth() >= 96) break;
        }
        return best == null ? null : fit(best);
    }

    // Крупный значок занимает всю ячейку, мелкий увеличиваем не больше чем
    // вчетверо и ставим по центру, чтобы он не расплывался
    private static Bitmap fit(Bitmap source) {
        int size = 192; // большие картинки не помещаются в RemoteViews
        float scale = Math.min(4f, (float) size / Math.max(source.getWidth(), source.getHeight()));
        float width = source.getWidth() * scale, height = source.getHeight() * scale;
        Bitmap result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        new Canvas(result).drawBitmap(source, null,
                new RectF((size - width) / 2, (size - height) / 2,
                        (size + width) / 2, (size + height) / 2),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        return result;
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

    private void show(Context c, String title, String subtitle, int type, Bitmap icon,
                      int fallback) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        // Значок задаётся всегда: лаунчер может сохранить прежний
        if (icon != null) v.setImageViewBitmap(R.id.icon, icon);
        else v.setImageViewResource(R.id.icon, fallback);
        for (int id : TITLE) v.setTextViewText(id, title);
        for (int id : SUBTITLE) v.setTextViewText(id, subtitle);
        for (int id : TYPE) {
            if (type != 0) v.setImageViewResource(id, type);
            v.setViewVisibility(id, type != 0 ? View.VISIBLE : View.GONE);
        }
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (n != null && type != 0) {
            signal(v, n, Details.level(c, n));
        } else {
            for (int id : BARS) v.setViewVisibility(id, View.GONE);
            shownSignal = "";
        }
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c)
                .updateAppWidget(new ComponentName(c, NetWidget.class), v);
    }
}
