package it.ballet5678.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Indirizzi da aprire sui telefoni collegati allo stesso Wi-Fi. */
@Component
public class NetworkInfo {
    private static final Logger log = LoggerFactory.getLogger(NetworkInfo.class);
    private volatile int port = 8080;

    @EventListener
    void started(WebServerInitializedEvent e) {
        port = e.getWebServer().getPort();
        log.warn("APP PRONTA. Su questo PC: http://localhost:{}  Dai telefoni (stesso Wi-Fi): {}", port, addresses());
    }

    public List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isVirtual()) continue;
                for (var a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) out.add("http://" + a.getHostAddress() + ":" + port);
                }
            }
        } catch (SocketException e) {
            log.warn("Indirizzo di rete non rilevato: {}", e.toString());
        }
        return out;
    }
}
