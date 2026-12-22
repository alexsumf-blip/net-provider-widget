package com.example.netwidget;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;

// Проверка связи без внешних библиотек: время установки TCP-соединения
class Net {
    private static final String[] HOSTS = {"1.1.1.1", "8.8.8.8"};

    // Миллисекунды или -1, если ответа нет
    static long connectTime(String host, int timeout) {
        long start = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, 443), timeout);
            return (System.nanoTime() - start) / 1_000_000;
        } catch (IOException e) {
            return -1;
        }
    }

    // Адрес для пинга: «имя» или «имя:порт», по умолчанию порт 443.
    // Отказ в соединении тоже ответ: например, у роутера порт закрыт.
    static long pingTime(String target, int timeout) {
        String host = target;
        int port = 443;
        int colon = target.indexOf(':');
        if (colon > 0 && colon == target.lastIndexOf(':')) {
            host = target.substring(0, colon);
            try {
                port = Integer.parseInt(target.substring(colon + 1));
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        if (port < 1 || port > 65535) return -1;
        InetSocketAddress address = new InetSocketAddress(host, port); // DNS вне замера
        if (address.isUnresolved()) return -1;
        long start = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(address, timeout);
        } catch (ConnectException e) {
            if (!String.valueOf(e.getMessage()).contains("ECONNREFUSED")) return -1;
        } catch (IOException e) {
            return -1;
        }
        return (System.nanoTime() - start) / 1_000_000;
    }

    static boolean online() {
        for (String host : HOSTS) {
            if (connectTime(host, 1500) >= 0) return true;
        }
        return false;
    }
}
