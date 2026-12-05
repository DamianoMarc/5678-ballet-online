package it.ballet5678.booking.service;

import it.ballet5678.booking.model.Lesson;
import it.ballet5678.booking.model.LessonStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.*;

/**
 * Tutte le regole temporali in un punto solo. Il fuso e' sempre Europe/Rome (gestisce da solo ora legale/solare).
 */
@Component
public class BookingRules {
    public static final LocalTime FIRST_START = LocalTime.of(8, 0);
    public static final LocalTime LAST_END = LocalTime.of(22, 0);

    private final ZoneId zone;
    private final int opensHour;
    private final int cancelMinutes;
    private final Clock clock;

    public BookingRules(@Value("${app.timezone}") String zone,
                        @Value("${app.booking.opens-hour}") int opensHour,
                        @Value("${app.booking.cancel-minutes-before}") int cancelMinutes,
                        Clock clock) {
        this.zone = ZoneId.of(zone);
        this.opensHour = opensHour;
        this.cancelMinutes = cancelMinutes;
        this.clock = clock;
    }

    public ZoneId zone() { return zone; }
    public Instant now() { return clock.instant(); }

    /** Le prenotazioni della lezione del giorno D si aprono alle 18:00 (ora di Roma) del giorno D-1. */
    public Instant opensAt(Instant lessonStart) {
        LocalDate day = lessonStart.atZone(zone).toLocalDate();
        return ZonedDateTime.of(day.minusDays(1), LocalTime.of(opensHour, 0), zone).toInstant();
    }

    public boolean isOpen(Lesson l) {
        Instant now = now();
        return l.getStatus() == LessonStatus.ACTIVE
                && !now.isBefore(opensAt(l.getStartAt()))
                && now.isBefore(l.getStartAt());
    }

    public Instant cancelDeadline(Lesson l) {
        return l.getStartAt().minus(Duration.ofMinutes(cancelMinutes));
    }

    public boolean canCancel(Lesson l) {
        return !now().isAfter(cancelDeadline(l)); // a 2h esatte dall'inizio si puo' ancora annullare
    }

    public int cancelMinutes() { return cancelMinutes; }
    public int opensHour() { return opensHour; }
}
