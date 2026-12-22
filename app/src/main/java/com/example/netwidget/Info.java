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
                .putString("domain", domain)
                .putString("ip", ip).putString("place", place).putString("localIp", localIp)
                .putString("type", type).putString("time", time)
                .apply();
        if (status(c)) NetService.showStatus(c);
    }

    // Постоянное уведомление с текущим провайдером
    static boolean status(Context c) {
        return prefs(c).getBoolean("status", false);
    }

    static void clear(Context c, String message) {
        Info info = new Info();
        info.name = message;
        info.save(c);
    }

    // Домен приходит от внешнего сервиса, поэтому проверяем его перед использованием
    static boolean validDomain(String domain) {
        return domain.matches("[A-Za-z0-9.-]+\\.[A-Za-z0-9-]+");
    }

    // Через сколько минут после обновления проверять снова, 0 = не проверять
    static int minutes(Context c) {
        return prefs(c).getInt("minutes", 5);
    }
}
