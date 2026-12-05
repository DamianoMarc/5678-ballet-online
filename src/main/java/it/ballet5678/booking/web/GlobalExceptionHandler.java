package it.ballet5678.booking.web;

import it.ballet5678.booking.service.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static ResponseEntity<Map<String, String>> body(HttpStatus s, String code, String msg) {
        return ResponseEntity.status(s).body(Map.of("error", code, "message", msg));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> api(ApiException e) {
        return body(e.getStatus(), e.getCode(), e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> invalid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream().findFirst()
                .map(f -> f.getDefaultMessage() == null ? "Dati non validi." : f.getDefaultMessage())
                .orElse("Dati non validi.");
        return body(HttpStatus.BAD_REQUEST, "VALIDATION", msg);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, String>> unreadable(Exception e) {
        return body(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Richiesta non valida.");
    }

    /** Rete di sicurezza: se il vincolo UNIQUE del DB scatta (doppia prenotazione) l'utente vede un messaggio chiaro. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> integrity(DataIntegrityViolationException e) {
        log.warn("Vincolo di integrita' violato: {}", e.getMostSpecificCause().getMessage());
        return body(HttpStatus.CONFLICT, "CONFLICT", "Operazione gia' eseguita. Ricarica la pagina.");
    }

    /** Collegamento in tempo reale scaduto o chiuso dal browser: e' normale, non c'e' niente da rispondere. */
    @ExceptionHandler({AsyncRequestTimeoutException.class, AsyncRequestNotUsableException.class})
    void streamClosed() {}

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> other(Exception e) {
        // 404 / 405 / parametro mancante ecc.: Spring li segnala con ErrorResponse, non sono errori del server
        if (e instanceof org.springframework.web.ErrorResponse er) {
            HttpStatus st = HttpStatus.resolve(er.getStatusCode().value());
            if (st != null && st.is4xxClientError()) return body(st, "BAD_REQUEST", "Richiesta non valida.");
        }
        log.error("Errore non gestito", e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR", "Errore interno. Riprova tra poco.");
    }
}
