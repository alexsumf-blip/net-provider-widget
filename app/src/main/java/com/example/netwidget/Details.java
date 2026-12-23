package com.example.netwidget;

import android.annotation.TargetApi;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.telephony.CellSignalStrength;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

// Подробности о сети для окна приложения: читаются при открытии, виджету не нужны
class Details {
    String signal = "", dns = "", localIpv6 = "";

    static Details read(Context c) {
        Details d = new Details();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        Network network = cm.getActiveNetwork();
        if (network == null) return d;
        NetworkCapabilities n = cm.getNetworkCapabilities(network);
        if (n != null) d.signal = signal(c, n);
        LinkProperties link = cm.getLinkProperties(network);
        if (link == null) return d;
        List<String> servers = new ArrayList<>();
        for (InetAddress server : link.getDnsServers()) servers.add(server.getHostAddress());
        d.dns = String.join("\n", servers);
        List<String> addresses = new ArrayList<>();
        for (LinkAddress a : link.getLinkAddresses()) {
            InetAddress address = a.getAddress();
            if (address instanceof Inet6Address && !address.isLinkLocalAddress()) {
                addresses.add(address.getHostAddress());
            }
        }
        d.localIpv6 = String.join("\n", addresses);
        return d;
    }

    // Уровень сигнала 0…4 для значка на виджете, -1 — неизвестен
    static int level(Context c, NetworkCapabilities n) {
        try {
            if (n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                int rssi = rssi(c);
                return rssi <= -127 || rssi >= 0 ? -1 : wifiLevel(rssi);
            }
            if (n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                SignalStrength strength = cellStrength(c);
                return strength == null ? -1 : strength.getLevel();
            }
        } catch (RuntimeException ignored) {
            // некоторые прошивки не дают читать уровень сигнала
        }
        return -1;
    }

    private static int rssi(Context c) {
        return c.getApplicationContext().getSystemService(WifiManager.class)
                .getConnectionInfo().getRssi();
    }

    // Привычная шкала: -55 дБм и лучше — максимум, -100 и хуже — ноль
    private static int wifiLevel(int rssi) {
        return Math.max(0, Math.min(4, (rssi + 100) * 4 / 45));
    }

    @TargetApi(Build.VERSION_CODES.P)
    private static SignalStrength cellStrength(Context c) {
        TelephonyManager phone = c.getSystemService(TelephonyManager.class);
        if (phone == null) return null;
        int sim = SubscriptionManager.getDefaultDataSubscriptionId();
        if (sim != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            phone = phone.createForSubscriptionId(sim);
        }
        return phone.getSignalStrength();
    }

    // Связь телефона с роутером или вышкой, а не качество канала провайдера
    private static String signal(Context c, NetworkCapabilities n) {
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            int rssi = rssi(c);
            if (rssi <= -127 || rssi >= 0) return "";
            int level = wifiLevel(rssi);
            return c.getString(R.string.signal_value, level, rssi);
        }
        if (!n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "";
        SignalStrength strength = cellStrength(c);
        if (strength == null) return "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            for (CellSignalStrength cell : strength.getCellSignalStrengths()) {
                return c.getString(R.string.signal_value, strength.getLevel(), cell.getDbm());
            }
        }
        return strength.getLevel() + "/4";
    }

    // Сервер доступен только по IPv6, поэтому без IPv6 ответа не будет
    static String externalIpv6() {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://api6.ipify.org").openConnection();
            h.setConnectTimeout(2000);
            h.setReadTimeout(2000);
            try (InputStream in = h.getInputStream();
                 Scanner s = new Scanner(in, "UTF-8")) {
                String ip = s.next();
                return ip.contains(":") ? ip : "";
            } finally {
                h.disconnect();
            }
        } catch (Exception e) {
            return "";
        }
    }
}
