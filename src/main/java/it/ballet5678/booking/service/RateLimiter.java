package it.ballet5678.booking.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/** Rate limit a finestra scorrevole, in memoria (sufficiente per una singola istanza). */
@Component
public class RateLimiter {
    private record Window(Deque<Long> hits, long windowMs) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public void check(String key, int max, Duration window) {
        long now = System.currentTimeMillis();
        long ms = window.toMillis();
        Window w = windows.computeIfAbsent(key, k -> new Window(new ArrayDeque<>(), ms));
        synchronized (w) {
            while (!w.hits.isEmpty() && now - w.hits.peekFirst() > ms) w.hits.pollFirst();
            if (w.hits.size() >= max) {
                throw ApiException.tooMany("Troppe richieste. Riprova tra qualche minuto.");
            }
            w.hits.addLast(now);
        }
    }

    public void reset(String key) { windows.remove(key); }

    @Scheduled(fixedDelay = 600_000)
    void cleanup() {
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(e -> {
            Window w = e.getValue();
            synchronized (w) {
                return w.hits.isEmpty() || now - w.hits.peekLast() > w.windowMs;
            }
        });
    }
}
