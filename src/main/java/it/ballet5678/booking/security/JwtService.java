package it.ballet5678.booking.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import it.ballet5678.booking.model.AppUser;
import it.ballet5678.booking.service.TokenUtil;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Service
public class JwtService {
    public record Token(Long userId, int version) {}

    private final String configured;
    private final String dataDir;
    private final long ttlHours;
    private SecretKey key;

    public JwtService(@Value("${app.jwt.secret}") String configured,
                      @Value("${app.data-dir}") String dataDir,
                      @Value("${app.jwt.ttl-hours}") long ttlHours) {
        this.configured = configured;
        this.dataDir = dataDir;
        this.ttlHours = ttlHours;
    }

    /** Ogni installazione ha la sua chiave casuale, salvata nella cartella dati. */
    @PostConstruct
    void init() throws IOException {
        String secret = configured;
        if (secret == null || secret.isBlank()) {
            Path file = Path.of(dataDir, "jwt.secret");
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, TokenUtil.newToken() + TokenUtil.newToken());
            }
            secret = Files.readString(file).trim();
        }
        if (secret.length() < 32) throw new IllegalStateException("La chiave JWT deve avere almeno 32 caratteri");
        key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String issue(AppUser u) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(u.getId()))
                .claim("v", u.getTokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofHours(ttlHours))))
                .signWith(key)
                .compact();
    }

    /** Valido solo se firmato e non scaduto. Il ruolo NON sta nel token: si legge dal DB a ogni richiesta. */
    public Optional<Token> parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return Optional.of(new Token(Long.parseLong(c.getSubject()), c.get("v", Integer.class)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
