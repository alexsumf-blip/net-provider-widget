package com.example.netwidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Следит за активной сетью, пока на экране есть виджет
public class NetService extends Service {
    private ConnectivityManager manager;
    private String last = "";

    // Роутер может сменить канал, а телефон останется в той же Wi-Fi сети.
    // Поэтому при включённом экране раз в минуту проверяем внешний IP.
    private static final long CHECK_MS = 60_000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile String lastIp = "";

    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            NetworkCapabilities n = manager.getNetworkCapabilities(manager.getActiveNetwork());
            if (n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                worker.execute(NetService.this::checkIp);
            }
            handler.postDelayed(this, CHECK_MS);
        }
    };

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            handler.removeCallbacks(check);
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) handler.post(check);
        }
    };

    private void checkIp() {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
            h.setConnectTimeout(3000);
            h.setReadTimeout(3000);
            try (InputStream in = h.getInputStream();
                 Scanner s = new Scanner(in, "UTF-8")) {
                String ip = s.next();
                if (!ip.equals(lastIp)) {
                    lastIp = ip;
                    refresh();
                }
            } finally {
                h.disconnect();
            }
        } catch (Exception ignored) {
            // нет связи: проверим в следующий раз
        }
    }

    private void refresh() {
        sendBroadcast(new Intent(this, NetWidget.class).setAction(NetWidget.NET));
    }

    private final ConnectivityManager.NetworkCallback callback =
            new ConnectivityManager.NetworkCallback() {
                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities n) {
                    changed(network + " "
                            + n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) + " "
                            + n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
                }

                @Override
                public void onLost(Network network) {
                    changed("none");
                }
            };

    static boolean hasWidgets(Context c) {
        return AppWidgetManager.getInstance(c)
                .getAppWidgetIds(new ComponentName(c, NetWidget.class)).length > 0;
    }

    static void start(Context c) {
        if (!hasWidgets(c)) return;
        try {
            c.startForegroundService(new Intent(c, NetService.class));
        } catch (IllegalStateException e) {
            // Android не разрешил запуск из фона: запустится по нажатию на виджет
        }
    }

    private void changed(String state) {
        if (state.equals(last)) return;
        last = state;
        refresh();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        manager = getSystemService(ConnectivityManager.class);
        manager.registerDefaultNetworkCallback(callback);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, filter);
        if (getSystemService(PowerManager.class).isInteractive()) handler.post(check);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("watch", getString(R.string.watching),
                        NotificationManager.IMPORTANCE_MIN));
        Notification note = new Notification.Builder(this, "watch")
                .setSmallIcon(R.drawable.ic_net)
                .setContentTitle(getString(R.string.watching))
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, note);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        manager.unregisterNetworkCallback(callback);
        unregisterReceiver(screen);
        handler.removeCallbacks(check);
        worker.shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
