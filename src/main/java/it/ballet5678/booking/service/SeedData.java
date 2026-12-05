package it.ballet5678.booking.service;

import it.ballet5678.booking.model.AppUser;
import it.ballet5678.booking.model.Role;
import it.ballet5678.booking.repo.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Crea l'admin al primo avvio con una password provvisoria scritta in dati/primo-accesso.txt.
 * Password admin dimenticata: creare il file vuoto dati/reimposta-admin e riavviare.
 */
@Component
public class SeedData implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SeedData.class);
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String email;
    private final Path dataDir;
    private final String initialPassword;
    private final boolean requirePassword;
    private final boolean resetRequested;

    public SeedData(UserRepository users, PasswordEncoder encoder,
                    @Value("${app.admin.email}") String email,
                    @Value("${app.data-dir}") String dataDir,
                    @Value("${app.admin.initial-password}") String initialPassword,
                    @Value("${app.admin.require-password}") boolean requirePassword,
                    @Value("${app.admin.reset}") boolean resetRequested) {
        this.initialPassword = initialPassword;
        this.requirePassword = requirePassword;
        this.resetRequested = resetRequested;
        this.users = users;
        this.encoder = encoder;
        this.email = email;
        this.dataDir = Path.of(dataDir);
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        String mail = AuthService.normalizeEmail(email);
        Path resetFlag = dataDir.resolve("reimposta-admin");
        boolean reset = resetRequested || Files.exists(resetFlag);
        AppUser a = users.findByEmail(mail).orElse(null);
        if (a != null && !reset) return;
        if (a == null) {
            a = new AppUser();
            a.setEmail(mail);
            a.setNome("Admin");
            a.setCognome("5.6.7.8 Ballet");
        }
        boolean chosen = !initialPassword.isBlank();
        if (chosen ? initialPassword.length() < 12 : requirePassword) {
            throw new IllegalStateException("Imposta ADMIN_PASSWORD con almeno 12 caratteri");
        }
        String pwd = chosen ? initialPassword : TokenUtil.newToken().substring(0, 12);
        a.setPasswordHash(encoder.encode(pwd));
        a.setRole(Role.ADMIN);
        a.setApproved(true);
        a.setMustChangePassword(true);
        a.bumpTokenVersion();
        users.save(a);
        if (chosen) {
            log.warn("Accesso admin pronto per {} con la password di ADMIN_PASSWORD: va cambiata al primo accesso", mail);
            return;
        }
        Files.createDirectories(dataDir);
        Path note = dataDir.resolve("primo-accesso.txt");
        Files.writeString(note, "Email: " + mail + System.lineSeparator() + "Password provvisoria: " + pwd
                + System.lineSeparator() + "Cambiala al primo accesso, poi cancella questo file." + System.lineSeparator());
        Files.deleteIfExists(resetFlag);
        log.warn("Accesso admin pronto: leggi il file {}", note.toAbsolutePath());
    }
}
