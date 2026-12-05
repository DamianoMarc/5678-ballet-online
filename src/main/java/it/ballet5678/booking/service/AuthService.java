package it.ballet5678.booking.service;

import it.ballet5678.booking.model.AppUser;
import it.ballet5678.booking.model.Role;
import it.ballet5678.booking.repo.UserRepository;
import it.ballet5678.booking.security.JwtService;
import it.ballet5678.booking.web.Dtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final RateLimiter limiter;
    private final BookingRules rules;
    private final boolean requireApproval;
    /** Hash fittizio: il tempo di risposta e' lo stesso anche se l'email non esiste. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt, RateLimiter limiter,
                       BookingRules rules, @Value("${app.require-approval}") boolean requireApproval) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.limiter = limiter;
        this.rules = rules;
        this.requireApproval = requireApproval;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    public static String normalizeEmail(String e) {
        return e == null ? "" : e.trim().toLowerCase(Locale.ROOT);
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("[\\p{Cntrl}]", "").trim();
    }

    /** BCrypt accetta al massimo 72 byte: le lettere accentate ne occupano due. */
    private static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > 72;
    }

    private static void checkPassword(String password) {
        if (tooLong(password)) throw ApiException.badRequest("PASSWORD", "Password troppo lunga: usane una piu' corta.");
    }

    @Transactional
    public MessageResponse register(RegisterRequest r, String ip) {
        limiter.check("register:" + ip, 20, Duration.ofHours(1));
        checkPassword(r.password());
        String email = normalizeEmail(r.email());
        MessageResponse generic = new MessageResponse(requireApproval
                ? "Registrazione ricevuta. Potrai prenotare dopo l'approvazione della scuola."
                : "Registrazione completata. Ora puoi accedere.");
        String hash = encoder.encode(r.password());
        if (users.existsByEmail(email)) return generic; // non riveliamo se l'email e' gia' registrata
        AppUser u = new AppUser();
        u.setEmail(email);
        u.setApproved(!requireApproval);
        u.setPasswordHash(hash);
        u.setNome(clean(r.nome()));
        u.setCognome(clean(r.cognome()));
        u.setTelefono(clean(r.telefono()));
        u.setRole(Role.USER);
        u.setGdprConsentAt(rules.now());
        users.save(u);
        return generic;
    }

    /**
     * I tentativi si contano per coppia email + dispositivo, uguale per email esistenti e non:
     * nessuno scopre chi e' registrato e nessuno puo' bloccare l'account di un altro.
     */
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest r, String ip) {
        String email = normalizeEmail(r.email());
        limiter.check("login-ip:" + ip, 50, Duration.ofMinutes(10));
        String key = "login:" + email + "|" + ip;
        limiter.check(key, 5, Duration.ofMinutes(15));
        AppUser u = users.findByEmail(email).orElse(null);
        boolean ok = !tooLong(r.password())
                && encoder.matches(r.password(), u == null ? dummyHash : u.getPasswordHash());
        if (u == null || !ok) throw ApiException.badRequest("LOGIN", "Email o password non corretti.");
        limiter.reset(key);
        return new LoginResponse(jwt.issue(u), view(u));
    }

    /** Cambia la password e chiude tutte le altre sessioni; restituisce un token nuovo. */
    @Transactional
    public LoginResponse changePassword(Long userId, PasswordChangeRequest r) {
        limiter.check("pwd:" + userId, 10, Duration.ofMinutes(10));
        AppUser u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        if (tooLong(r.current()) || !encoder.matches(r.current(), u.getPasswordHash())) {
            throw ApiException.badRequest("PASSWORD", "La password attuale non e' corretta.");
        }
        checkPassword(r.next());
        if (r.next().equals(r.current())) throw ApiException.badRequest("PASSWORD", "Scegli una password diversa da quella attuale.");
        u.setPasswordHash(encoder.encode(r.next()));
        u.setMustChangePassword(false);
        u.bumpTokenVersion();
        return new LoginResponse(jwt.issue(u), view(u));
    }

    public static UserView view(AppUser u) {
        return new UserView(u.getId(), u.getEmail(), u.getNome(), u.getCognome(), u.getTelefono(), u.getRole().name(),
                u.isApproved(), u.isMustChangePassword(), u.getBlockedUntil(), u.getCreatedAt());
    }
}
