package com.example.netwidget;

import java.io.IOException;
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

    static boolean online() {
        for (String host : HOSTS) {
            if (connectTime(host, 1500) >= 0) return true;
        }
        return false;
    }
}
