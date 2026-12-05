package it.ballet5678.booking.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** IP di chi chiama, usato per limitare i tentativi. Online c'e' un proxy davanti al programma. */
@Component
public class ClientIp {
    private final String header;

    public ClientIp(@Value("${app.client-ip-header}") String header) { this.header = header; }

    public String of(HttpServletRequest req) {
        if (!header.isBlank()) {
            String v = req.getHeader(header);
            if (v != null && !v.isBlank() && v.length() <= 45) return v.trim();
        }
        return req.getRemoteAddr();
    }
}
