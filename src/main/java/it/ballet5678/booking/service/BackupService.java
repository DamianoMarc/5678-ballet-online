package it.ballet5678.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/** Copia di sicurezza del database: all'avvio e ogni notte. Tiene le ultime 14 giornate. */
@Service
@ConditionalOnProperty(name = "app.backup.enabled", havingValue = "true")
public class BackupService {
    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final int KEEP = 14;
    private final JdbcTemplate db;
    private final Path dir;

    public BackupService(JdbcTemplate db, @Value("${app.data-dir}") String dataDir) {
        this.db = db;
        this.dir = Path.of(dataDir, "backup");
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 30 3 * * *", zone = "${app.timezone}")
    public void backup() {
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve("ballet-" + LocalDate.now() + ".zip").toAbsolutePath();
            db.execute("BACKUP TO '" + file.toString().replace("'", "''") + "'");
            List<Path> all;
            try (Stream<Path> s = Files.list(dir)) {
                all = s.filter(p -> p.getFileName().toString().matches("ballet-.*\\.zip")).sorted().toList();
            }
            for (int i = 0; i < all.size() - KEEP; i++) Files.delete(all.get(i));
        } catch (IOException | RuntimeException e) {
            log.error("Copia di sicurezza non riuscita: {}", e.toString());
        }
    }
}
