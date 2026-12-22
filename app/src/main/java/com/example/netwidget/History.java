package com.example.netwidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.ToneGenerator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// История переключений и уведомление о смене провайдера.
// Пустое название в записи означает «нет связи».
class History {
    private static final int LIMIT = 100;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("history", Context.MODE_PRIVATE);
    }

    static JSONArray entries(Context c) {
        try {
            return new JSONArray(prefs(c).getString("entries", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    static void clear(Context c) {
        prefs(c).edit().remove("entries").apply();
    }

    static synchronized void offline(Context c) {
        SharedPreferences p = prefs(c);
        String last = p.getString("name", "");
        if (last.isEmpty() || p.getBoolean("offline", false)) return;
        add(c, last, "");
        p.edit().putBoolean("offline", true).apply();
    }

    static synchronized void provider(Context c, String name, String asn, boolean vpn) {
        SharedPreferences p = prefs(c);
        String title = vpn ? name + " (VPN)" : name;
        String last = p.getString("name", "");
        String lastAsn = p.getString("asn", "");
        boolean offline = p.getBoolean("offline", false);
        // Запасной сервис может назвать того же провайдера иначе, поэтому сначала сравниваем ASN
        boolean same = !asn.isEmpty() && !lastAsn.isEmpty()
                ? asn.equals(lastAsn) && vpn == p.getBoolean("vpn", false)
                : title.equals(last);
        if (same) title = last;

        if (offline) add(c, "", title);
        else if (!same && !last.isEmpty()) add(c, last, title);
        if (!same && !last.isEmpty()) {
            boolean beep = Info.prefs(c).getBoolean("beep", false);
            if (Info.prefs(c).getBoolean("notify", false)) notifyChange(c, last, title, beep);
            if (beep) beep();
        }

        SharedPreferences.Editor edit = p.edit()
                .putString("name", title).putBoolean("vpn", vpn).putBoolean("offline", false);
        if (!same || !asn.isEmpty()) edit.putString("asn", asn);
        edit.apply();
    }

    private static void add(Context c, String from, String to) {
        JSONArray old = entries(c);
        JSONArray list = new JSONArray();
        try {
            list.put(new JSONObject()
                    .put("time", System.currentTimeMillis()).put("from", from).put("to", to));
            for (int i = 0; i < old.length() && i < LIMIT - 1; i++) list.put(old.get(i));
        } catch (JSONException e) {
            return;
        }
        prefs(c).edit().putString("entries", list.toString()).apply();
    }

    // Звук идёт по громкости уведомлений, в беззвучном режиме его нет
    private static void beep() {
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 300);
            Thread.sleep(400);
            tone.release();
        } catch (RuntimeException ignored) {
            // на некоторых телефонах генератор тона недоступен
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Когда включён свой сигнал, уведомление приходит без второго звука
    private static void notifyChange(Context c, String from, String to, boolean quiet) {
        String channel = quiet ? "changes_quiet" : "changes";
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(channel,
                c.getString(R.string.changes), quiet ? NotificationManager.IMPORTANCE_LOW
                : NotificationManager.IMPORTANCE_DEFAULT));
        manager.notify(2, new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_net)
                .setContentTitle(c.getString(R.string.changes))
                .setContentText(from + " → " + to)
                .setContentIntent(PendingIntent.getActivity(c, 1,
                        new Intent(c, HistoryActivity.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }
}
