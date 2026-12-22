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
import android.os.SystemClock;

// Следит за активной сетью, пока на экране есть виджет
public class NetService extends Service {
    private ConnectivityManager manager;
    private String last = "";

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

    // Роутер может сменить канал, а телефон останется в той же Wi-Fi сети.
    // Поэтому при включённом экране обновляемся через заданное число минут
    // после последнего обновления.
    private static volatile long lastUpdate;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable timer = new Runnable() {
        @Override
        public void run() {
            long period = Info.minutes(NetService.this) * 60_000L;
            if (period <= 0) return;
            long wait = lastUpdate + period - SystemClock.elapsedRealtime();
            if (wait <= 0) {
                markUpdated();
                sendBroadcast(new Intent(NetService.this, NetWidget.class)
                        .setAction(NetWidget.REFRESH));
                wait = period;
            }
            handler.postDelayed(this, wait);
        }
    };

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) schedule();
            else handler.removeCallbacks(timer);
        }
    };

    static void markUpdated() {
        lastUpdate = SystemClock.elapsedRealtime();
    }

    private void schedule() {
        handler.removeCallbacks(timer);
        if (getSystemService(PowerManager.class).isInteractive()) handler.post(timer);
    }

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
        sendBroadcast(new Intent(this, NetWidget.class).setAction(NetWidget.NET));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        manager = getSystemService(ConnectivityManager.class);
        manager.registerDefaultNetworkCallback(callback);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, filter);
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
        schedule(); // интервал мог измениться
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        manager.unregisterNetworkCallback(callback);
        unregisterReceiver(screen);
        handler.removeCallbacks(timer);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
