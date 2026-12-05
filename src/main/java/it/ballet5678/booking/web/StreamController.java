package it.ballet5678.booking.web;

import it.ballet5678.booking.service.ApiException;
import it.ballet5678.booking.service.RealtimeService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class StreamController {
    private final RealtimeService realtime;

    public StreamController(RealtimeService realtime) { this.realtime = realtime; }

    /** Il ticket monouso (60 s) viene emesso solo a un admin autenticato da /api/admin/stream-ticket. */
    @GetMapping(path = "/api/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam("ticket") String ticket) {
        if (!realtime.consumeTicket(ticket)) {
            throw new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Ticket non valido.");
        }
        return realtime.subscribe();
    }
}
