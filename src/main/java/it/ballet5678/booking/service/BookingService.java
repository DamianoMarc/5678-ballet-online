package it.ballet5678.booking.service;

import it.ballet5678.booking.model.*;
import it.ballet5678.booking.repo.BookingRepository;
import it.ballet5678.booking.repo.EnrollmentRepository;
import it.ballet5678.booking.repo.LessonRepository;
import it.ballet5678.booking.repo.UserRepository;
import it.ballet5678.booking.web.Dtos.BookingView;
import it.ballet5678.booking.web.Dtos.UserLessonView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

@Service
public class BookingService {
    private final BookingRepository bookings;
    private final LessonRepository lessons;
    private final UserRepository users;
    private final BookingRules rules;
    private final RealtimeService realtime;
    private final RateLimiter limiter;
    private final LessonQueryService queries;
    private final EnrollmentRepository enrollments;

    public BookingService(BookingRepository bookings, LessonRepository lessons, UserRepository users, BookingRules rules,
                          RealtimeService realtime, RateLimiter limiter, LessonQueryService queries,
                          EnrollmentRepository enrollments) {
        this.enrollments = enrollments;
        this.bookings = bookings;
        this.lessons = lessons;
        this.users = users;
        this.rules = rules;
        this.realtime = realtime;
        this.limiter = limiter;
        this.queries = queries;
    }

    /**
     * Prenotazione. Ordine dei controlli e difese:
     * 1) utente verificato, approvato e non bloccato;
     * 2) lock pessimistico sulla riga della lezione => le richieste concorrenti sulla stessa lezione passano una alla volta
     *    (nessuna sovraprenotazione dei 18 posti);
     * 3) finestra di apertura (18:00 del giorno prima) verificata sull'orologio del SERVER;
     * 4) idempotenza: se l'utente e' gia' prenotato la risposta e' la stessa prenotazione, non un doppione;
     * 5) niente due lezioni sovrapposte;
     * 6) UNIQUE(user_id, lesson_id) sul DB come ultima rete di sicurezza.
     */
    @Transactional
    public BookingView book(Long userId, Long lessonId) {
        limiter.check("book:" + userId, 20, Duration.ofMinutes(1));
        AppUser user = users.findByIdForUpdate(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        Instant now = rules.now();
        if (!user.isApproved()) throw ApiException.forbidden("NOT_APPROVED", "Il tuo account e' in attesa di approvazione da parte della scuola.");
        if (user.getBlockedUntil() != null && user.getBlockedUntil().isAfter(now)) {
            throw ApiException.forbidden("BLOCKED", "Prenotazioni sospese fino a " + TxUtil.format(user.getBlockedUntil(), rules.zone())
                    + " per assenze ripetute senza disdetta.");
        }

        Lesson lesson = lessons.findByIdForUpdate(lessonId).orElseThrow(() -> ApiException.notFound("Lezione non trovata."));
        // Solo gli iscritti al corso possono prenotare (controllo lato server, non solo nella pagina).
        if (!enrollments.existsByUserIdAndCourseId(userId, lesson.getCourse().getId())) {
            throw ApiException.forbidden("NOT_ENROLLED", "Non sei iscritto a questo corso: contatta la scuola.");
        }
        if (lesson.getStatus() != LessonStatus.ACTIVE) throw ApiException.conflict("LESSON_CANCELLED", "Questa lezione e' stata annullata.");
        if (!now.isBefore(lesson.getStartAt())) throw ApiException.conflict("LESSON_STARTED", "La lezione e' gia' iniziata.");
        Instant opens = rules.opensAt(lesson.getStartAt());
        if (now.isBefore(opens)) {
            throw ApiException.forbidden("NOT_OPEN", "Le prenotazioni per questa lezione aprono " + TxUtil.format(opens, rules.zone()) + ".");
        }

        Booking existing = bookings.findByUserIdAndLessonId(userId, lessonId).orElse(null);
        if (existing != null && existing.getStatus() == BookingStatus.BOOKED) {
            return view(existing, lesson);
        }
        if (bookings.countOverlapping(userId, lesson.getStartAt(), lesson.getEndAt()) > 0) {
            throw ApiException.conflict("OVERLAP", "Hai gia' una prenotazione in questo orario.");
        }
        long booked = bookings.countByLessonIdAndStatus(lessonId, BookingStatus.BOOKED);
        if (booked >= lesson.getCapacity()) {
            throw ApiException.conflict("FULL", "Lezione al completo.");
        }

        Booking b = existing != null ? existing : new Booking();
        b.setUser(user);
        b.setLesson(lesson);
        b.setStatus(BookingStatus.BOOKED);
        b.setCreatedAt(now);
        b.setCancelledAt(null);
        bookings.save(b);

        TxUtil.afterCommit(() -> realtime.lessonChanged(lessonId));
        return view(b, lesson);
    }

    /** Annullamento libero fino a 2 ore prima dell'inizio. */
    @Transactional
    public void cancel(Long userId, Long bookingId) {
        Long lessonId = bookings.lessonIdOfOwned(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Prenotazione non trovata."));
        // Prima il lock, poi la lettura: lo stato non puo' essere superato da un annullamento concorrente
        Lesson lesson = lessons.findByIdForUpdate(lessonId).orElseThrow(() -> ApiException.notFound("Lezione non trovata."));
        Booking b = bookings.findWithUserAndLesson(bookingId).orElseThrow(() -> ApiException.notFound("Prenotazione non trovata."));
        if (b.getStatus() != BookingStatus.BOOKED) {
            throw ApiException.conflict("NOT_ACTIVE", "Questa prenotazione non e' piu' attiva.");
        }
        if (!rules.canCancel(lesson)) {
            throw ApiException.conflict("TOO_LATE", "Puoi annullare fino a " + rules.cancelMinutes()
                    + " minuti prima della lezione. Ora e' troppo tardi: contatta la scuola.");
        }
        b.setStatus(BookingStatus.CANCELLED);
        b.setCancelledAt(rules.now());
        TxUtil.afterCommit(() -> realtime.lessonChanged(lessonId));
    }

    @Transactional(readOnly = true)
    public List<BookingView> mine(Long userId) {
        Instant from = rules.now().minus(Duration.ofHours(3));
        return bookings.findMineFrom(userId, from).stream()
                .filter(b -> b.getStatus() == BookingStatus.BOOKED && b.getLesson().getEndAt().isAfter(rules.now()))
                .map(b -> view(b, b.getLesson()))
                .toList();
    }

    /** Calendario visibile all'utente: da oggi (00:00 ora di Roma) per i prossimi 8 giorni, solo lezioni non terminate. */
    @Transactional(readOnly = true)
    public List<UserLessonView> calendar(Long userId) {
        ZonedDateTime startOfToday = rules.now().atZone(rules.zone()).with(LocalTime.MIDNIGHT);
        Instant from = startOfToday.toInstant();
        Instant to = startOfToday.plusDays(8).toInstant();
        Instant now = rules.now();
        return queries.rangeForUser(from, to, userId).stream().filter(l -> l.endAt().isAfter(now)).toList();
    }

    private BookingView view(Booking b, Lesson l) {
        return new BookingView(b.getId(), l.getId(), l.getCourse().getNome(), l.getStartAt(), l.getEndAt(),
                b.getStatus().name(), b.getStatus() == BookingStatus.BOOKED && rules.canCancel(l), rules.cancelDeadline(l));
    }
}
