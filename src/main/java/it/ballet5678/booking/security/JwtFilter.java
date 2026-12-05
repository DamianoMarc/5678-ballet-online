package it.ballet5678.booking.security;

import it.ballet5678.booking.model.AppUser;
import it.ballet5678.booking.repo.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/** Non e' un @Component di proposito: viene aggiunto solo alla catena di Spring Security (evita la doppia registrazione). */
public class JwtFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserRepository users;

    public JwtFilter(JwtService jwt, UserRepository users) {
        this.jwt = jwt;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String h = req.getHeader("Authorization");
        if (h != null && h.startsWith("Bearer ")) {
            jwt.parse(h.substring(7)).ifPresent(t -> users.findById(t.userId())
                    .filter(u -> u.getTokenVersion() == t.version())
                    .ifPresent(this::authenticate));
        }
        chain.doFilter(req, res);
    }

    private void authenticate(AppUser u) {
        var auth = new UsernamePasswordAuthenticationToken(
                new AuthUser(u.getId(), u.getEmail(), u.getRole()), null,
                // Con la password provvisoria si puo' solo cambiarla: niente permessi di ruolo
                u.isMustChangePassword() ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + u.getRole().name())));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
