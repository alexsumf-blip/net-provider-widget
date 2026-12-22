package com.example.netwidget;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

// Открытый список серверов проекта LibreSpeed
class Servers {
    private static final String LIST = "https://librespeed.org/backend-servers/servers.php";

    static class Server {
        final String name, base, download, upload;

        Server(String name, String base, String download, String upload) {
            this.name = name;
            this.base = base;
            this.download = download;
            this.upload = upload;
        }

        @Override
        public String toString() {
            return name; // так пункт выглядит в списке
        }
    }

    static String load() throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(LIST).openConnection();
        h.setConnectTimeout(5000);
        h.setReadTimeout(5000);
        try (InputStream in = h.getInputStream();
             Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
            return s.hasNext() ? s.next() : "";
        } finally {
            h.disconnect();
        }
    }

    // Берём только https: обычный http Android не разрешает
    static List<Server> parse(String json) {
        List<Server> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                String base = https(o.optString("server"));
                String download = o.optString("dlURL"), upload = o.optString("ulURL");
                if (base == null || download.isEmpty() || upload.isEmpty()) continue;
                list.add(new Server(o.optString("name", base), base, download, upload));
            }
        } catch (Exception ignored) {
        }
        list.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return list;
    }

    // Приводит адрес к виду https://…/, для других схем возвращает null
    static String https(String address) {
        String url = address.trim();
        if (url.isEmpty()) return null;
        if (url.startsWith("//")) url = "https:" + url;
        else if (!url.contains("://")) url = "https://" + url;
        if (!url.startsWith("https://")) return null;
        return url.endsWith("/") ? url : url + "/";
    }
}
