package it.ballet5678.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Aggiornamenti in tempo reale per la dashboard admin (Server-Sent Events).
 * EventSource non puo' mandare header Authorization: l'admin ottiene un ticket monouso (60 s) e lo usa nell'URL,
 * cosi' il JWT non finisce mai in un URL o nei log.
 */
@Service
public class RealtimeService {
    private static final Logger log = LoggerFactory.getLogger(RealtimeService.class);
    private static final long TICKET_TTL_MS = 60_000;

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final Map<String, Long> tickets = new ConcurrentHashMap<>();

    public String newTicket() {
        String t = TokenUtil.newToken();
        tickets.put(t, System.currentTimeMillis() + TICKET_TTL_MS);
        return t;
    }

    public boolean consumeTicket(String t) {
        if (t == null) return false;
        Long exp = tickets.remove(t);
        return exp != null && exp > System.currentTimeMillis();
    }

    public SseEmitter subscribe() {
        SseEmitter em = new SseEmitter(30 * 60_000L);
        emitters.add(em);
        em.onCompletion(() -> emitters.remove(em));
        em.onTimeout(() -> emitters.remove(em));
        em.onError(e -> emitters.remove(em));
        try {
            em.send(SseEmitter.event().name("hello").data("{}"));
        } catch (IOException e) {
            emitters.remove(em);
        }
        return em;
    }

    /** Evento minimale: la dashboard ricarica i dati dal server (niente conteggi che arrivano fuori ordine). */
    public void lessonChanged(long lessonId) {
        String json = "{\"lessonId\":" + lessonId + "}";
        for (SseEmitter em : emitters) {
            try {
                em.send(SseEmitter.event().name("lesson").data(json));
            } catch (Exception e) {
                emitters.remove(em);
            }
        }
    }

    @Scheduled(fixedDelay = 25_000)
    void heartbeat() {
        long now = System.currentTimeMillis();
        tickets.values().removeIf(exp -> exp < now);
        for (SseEmitter em : emitters) {
            try {
                em.send(SseEmitter.event().name("ping").data(Instant.now().toString()));
            } catch (Exception e) {
                emitters.remove(em);
            }
        }
    }
}
