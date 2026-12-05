package it.ballet5678.booking.web;

import it.ballet5678.booking.repo.UserRepository;
import it.ballet5678.booking.security.AuthUser;
import it.ballet5678.booking.service.ApiException;
import it.ballet5678.booking.service.AuthService;
import it.ballet5678.booking.service.BookingService;
import it.ballet5678.booking.service.BookingRules;
import it.ballet5678.booking.web.Dtos.*;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class UserController {
    private final UserRepository users;
    private final BookingService bookings;
    private final AuthService auth;
    private final BookingRules rules;
    private final int capacity;
    private final int noShowWindowDays;

    public UserController(UserRepository users, BookingService bookings, AuthService auth, BookingRules rules,
                          @Value("${app.booking.capacity}") int capacity,
                          @Value("${app.noshow.window-days}") int noShowWindowDays) {
        this.users = users;
        this.bookings = bookings;
        this.auth = auth;
        this.rules = rules;
        this.capacity = capacity;
        this.noShowWindowDays = noShowWindowDays;
    }

    @GetMapping("/health")
    public Map<String, String> health() { return Map.of("status", "ok"); }

    @GetMapping("/config")
    public ConfigResponse config() {
        return new ConfigResponse(rules.opensHour(), rules.cancelMinutes(), capacity, noShowWindowDays);
    }

    @PostMapping("/me/password")
    public LoginResponse password(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody PasswordChangeRequest r) {
        return auth.changePassword(me.id(), r);
    }

    @GetMapping("/me")
    public UserView me(@AuthenticationPrincipal AuthUser me) {
        return users.findById(me.id()).map(AuthService::view).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
    }

    @GetMapping("/lessons")
    public List<UserLessonView> lessons(@AuthenticationPrincipal AuthUser me) {
        return bookings.calendar(me.id());
    }

    @PostMapping("/lessons/{id}/book")
    public BookingView book(@PathVariable Long id, @AuthenticationPrincipal AuthUser me) {
        return bookings.book(me.id(), id);
    }

    @GetMapping("/bookings/mine")
    public List<BookingView> mine(@AuthenticationPrincipal AuthUser me) {
        return bookings.mine(me.id());
    }

    @DeleteMapping("/bookings/{id}")
    public ResponseEntity<Void> cancel(@PathVariable Long id, @AuthenticationPrincipal AuthUser me) {
        bookings.cancel(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}
