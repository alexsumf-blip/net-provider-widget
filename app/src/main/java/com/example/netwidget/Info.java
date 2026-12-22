package com.example.netwidget;

import android.content.Context;
import android.content.SharedPreferences;

// Последний результат: его показывает окно приложения
class Info {
    String name = "", isp = "", domain = "", asn = "", ip = "", place = "",
            localIp = "", type = "", time = "";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("net", Context.MODE_PRIVATE);
    }

    void save(Context c) {
        prefs(c).edit()
                .putString("name", name).putString("isp", isp).putString("asn", asn)
                .putString("ip", ip).putString("place", place).putString("localIp", localIp)
                .putString("type", type).putString("time", time)
                .apply();
    }

    static void clear(Context c, String message) {
        Info info = new Info();
        info.name = message;
        info.save(c);
    }

    // Через сколько минут после обновления проверять снова, 0 = не проверять
    static int minutes(Context c) {
        return prefs(c).getInt("minutes", 5);
    }
}
