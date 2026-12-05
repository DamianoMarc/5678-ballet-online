package it.ballet5678.booking.web;

import it.ballet5678.booking.service.AuthService;
import it.ballet5678.booking.web.Dtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    private final ClientIp ip;

    public AuthController(AuthService auth, ClientIp ip) {
        this.auth = auth;
        this.ip = ip;
    }

    @PostMapping("/register")
    public MessageResponse register(@Valid @RequestBody RegisterRequest r, HttpServletRequest req) {
        return auth.register(r, ip.of(req));
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest r, HttpServletRequest req) {
        return auth.login(r, ip.of(req));
    }


}
