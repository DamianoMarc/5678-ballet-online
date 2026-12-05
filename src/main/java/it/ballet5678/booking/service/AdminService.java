package it.ballet5678.booking.service;

import it.ballet5678.booking.model.*;
import it.ballet5678.booking.repo.*;
import it.ballet5678.booking.web.Dtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdminService {
    private final CourseRepository courses;
    private final LessonRepository lessons;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final BookingRules rules;
    private final LessonQueryService queries;
    private final RealtimeService realtime;
    private final PasswordEncoder encoder;
    private final EnrollmentRepository enrollments;
    private final int defaultCapacity;
    private final int noShowMax;
    private final int noShowWindowDays;
    private final int noShowBlockDays;

    public AdminService(CourseRepository courses, LessonRepository lessons, BookingRepository bookings, UserRepository users,
                        BookingRules rules, LessonQueryService queries, RealtimeService realtime, PasswordEncoder encoder,
                        EnrollmentRepository enrollments,
                        @Value("${app.booking.capacity}") int defaultCapacity,
                        @Value("${app.noshow.max}") int noShowMax,
                        @Value("${app.noshow.window-days}") int noShowWindowDays,
                        @Value("${app.noshow.block-days}") int noShowBlockDays) {
        this.enrollments = enrollments;
        this.courses = courses;
        this.lessons = lessons;
        this.bookings = bookings;
        this.users = users;
        this.rules = rules;
        this.queries = queries;
        this.realtime = realtime;
        this.encoder = encoder;
        this.defaultCapacity = defaultCapacity;
        this.noShowMax = noShowMax;
        this.noShowWindowDays = noShowWindowDays;
        this.noShowBlockDays = noShowBlockDays;
    }

    // ---------------- Corsi (solo admin) ----------------

    @Transactional(readOnly = true)
    public List<CourseView> listCourses() {
        return courses.findAllByOrderByNomeAsc().stream().map(AdminService::view).toList();
    }

    @Transactional
    public CourseView createCourse(CourseRequest r) {
        Course c = new Course();
        c.setNome(r.nome().trim());
        c.setDescrizione(r.descrizione() == null ? null : r.descrizione().trim());
        c.setActive(r.active() == null || r.active());
        return view(courses.save(c));
    }

    @Transactional
    public CourseView updateCourse(Long id, CourseRequest r) {
        Course c = courses.findById(id).orElseThrow(() -> ApiException.notFound("Corso non trovato."));
        c.setNome(r.nome().trim());
        c.setDescrizione(r.descrizione() == null ? null : r.descrizione().trim());
        if (r.active() != null) c.setActive(r.active());
        return view(c);
    }

    private static CourseView view(Course c) {
        return new CourseView(c.getId(), c.getNome(), c.getDescrizione(), c.isActive());
    }

    // ---------------- Lezioni ----------------

    /**
     * Crea una lezione (o la stessa lezione per N settimane consecutive, alla stessa ora locale).
     * Regole: tra le 08:00 e le 22:00, nessuna sovrapposizione con altre lezioni (un corso dedicato per fascia oraria).
     * Tutto o niente: se una sola data non e' valida non viene creato nulla.
     */
    @Transactional
    public List<LessonView> createLessons(LessonRequest r) {
        Course course = courses.findById(r.courseId()).orElseThrow(() -> ApiException.notFound("Corso non trovato."));
        if (!course.isActive()) throw ApiException.badRequest("COURSE_INACTIVE", "Il corso e' disattivato.");
        int cap = r.capacity() == null ? defaultCapacity : r.capacity();
        Instant now = rules.now();
        List<Lesson> toSave = new ArrayList<>();
        for (int i = 0; i < r.repeatWeeks(); i++) {
            LocalDateTime s = r.startLocal().plusWeeks(i);
            LocalDateTime e = s.plusMinutes(r.durationMinutes());
            if (s.toLocalTime().isBefore(BookingRules.FIRST_START)
                    || !e.toLocalDate().equals(s.toLocalDate())
                    || e.toLocalTime().isAfter(BookingRules.LAST_END)
                    || e.toLocalTime().equals(LocalTime.MIDNIGHT)) {
                throw ApiException.badRequest("OUT_OF_HOURS", "Le lezioni devono stare tra le 08:00 e le 22:00 (" + s.toLocalDate() + ").");
            }
            Instant si = s.atZone(rules.zone()).toInstant();
            Instant ei = e.atZone(rules.zone()).toInstant();
            if (!si.isAfter(now)) throw ApiException.badRequest("PAST", "La data " + s.toLocalDate() + " e' nel passato.");
            if (lessons.existsByStatusAndStartAtLessThanAndEndAtGreaterThan(LessonStatus.ACTIVE, ei, si)) {
                throw ApiException.conflict("SLOT_TAKEN", "In questo orario c'e' gia' una lezione (" + s.toLocalDate() + " " + s.toLocalTime() + ").");
            }
            Lesson l = new Lesson();
            l.setCourse(course);
            l.setStartAt(si);
            l.setEndAt(ei);
            l.setCapacity(cap);
            toSave.add(l);
        }
        return lessons.saveAll(toSave).stream().map(l -> queries.toView(l, 0, null)).toList();
    }

    @Transactional(readOnly = true)
    public List<LessonView> listLessons(Instant from, Instant to) {
        if (to.isBefore(from) || Duration.between(from, to).toDays() > 62) {
            throw ApiException.badRequest("RANGE", "Intervallo non valido (massimo 62 giorni).");
        }
        return queries.range(from, to, null);
    }

    /** Annulla la lezione e restituisce chi era prenotato, cosi' la scuola puo' avvisarlo. */
    @Transactional
    public List<ContactView> cancelLesson(Long lessonId) {
        Lesson l = lessons.findByIdForUpdate(lessonId).orElseThrow(() -> ApiException.notFound("Lezione non trovata."));
        if (l.getStatus() == LessonStatus.CANCELLED) return List.of();
        Instant now = rules.now();
        if (!now.isBefore(l.getStartAt())) {
            throw ApiException.conflict("LESSON_STARTED", "La lezione e' gia' iniziata: non si puo' annullare.");
        }
        l.setStatus(LessonStatus.CANCELLED);
        List<ContactView> toWarn = new ArrayList<>();
        for (Booking b : bookings.findForLesson(lessonId, EnumSet.of(BookingStatus.BOOKED))) {
            b.setStatus(BookingStatus.CANCELLED);
            b.setCancelledAt(now);
            AppUser u = b.getUser();
            toWarn.add(new ContactView(u.getNome(), u.getCognome(), u.getTelefono(), u.getEmail()));
        }
        TxUtil.afterCommit(() -> realtime.lessonChanged(lessonId));
        return toWarn;
    }

    // ---------------- Elenco prenotati in tempo reale + presenze ----------------

    @Transactional(readOnly = true)
    public LessonAttendees attendees(Long lessonId) {
        Lesson l = lessons.findById(lessonId).orElseThrow(() -> ApiException.notFound("Lezione non trovata."));
        List<Booking> list = bookings.findForLesson(lessonId, LessonQueryService.COUNTED);
        Instant since = rules.now().minus(Duration.ofDays(noShowWindowDays));
        List<AttendeeView> out = list.stream().map(b -> new AttendeeView(
                b.getId(), b.getUser().getId(), b.getUser().getNome(), b.getUser().getCognome(),
                b.getUser().getEmail(), b.getUser().getTelefono(), b.getStatus().name(), b.getCreatedAt(),
                (int) bookings.countByUserIdAndStatusAndAttendanceMarkedAtAfter(b.getUser().getId(), BookingStatus.NO_SHOW, since))).toList();
        return new LessonAttendees(queries.toView(l, list.size(), null), out);
    }

    /** Presente / assente. Dopo N assenze nella finestra l'utente viene sospeso automaticamente (l'admin puo' sempre sbloccare). */
    @Transactional
    public void markAttendance(Long bookingId, String statusRaw) {
        BookingStatus st;
        try {
            st = BookingStatus.valueOf(statusRaw);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("STATUS", "Stato non valido.");
        }
        if (st != BookingStatus.ATTENDED && st != BookingStatus.NO_SHOW) {
            throw ApiException.badRequest("STATUS", "Stato non valido.");
        }
        Booking b = bookings.findWithUserAndLesson(bookingId).orElseThrow(() -> ApiException.notFound("Prenotazione non trovata."));
        if (b.getStatus() == BookingStatus.CANCELLED) throw ApiException.conflict("CANCELLED", "La prenotazione e' stata annullata.");
        Instant now = rules.now();
        if (now.isBefore(b.getLesson().getStartAt())) {
            throw ApiException.conflict("TOO_EARLY", "Puoi segnare le presenze solo dopo l'inizio della lezione.");
        }
        if (b.getStatus() == st) return; // ripetere lo stesso segno non deve far ripartire un blocco
        AppUser u = users.findByIdForUpdate(b.getUser().getId()).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        b.setStatus(st);
        b.setAttendanceMarkedAt(now);
        bookings.saveAndFlush(b);
        long strikes = bookings.countByUserIdAndStatusAndAttendanceMarkedAtAfter(
                u.getId(), BookingStatus.NO_SHOW, now.minus(Duration.ofDays(noShowWindowDays)));
        boolean blocked = u.getBlockedUntil() != null && u.getBlockedUntil().isAfter(now);
        if (st == BookingStatus.NO_SHOW && strikes >= noShowMax && !blocked) {
            u.setBlockedUntil(now.plus(Duration.ofDays(noShowBlockDays)));
            u.setAutoBlocked(true);
        } else if (st == BookingStatus.ATTENDED && strikes < noShowMax && blocked && u.isAutoBlocked()) {
            u.setBlockedUntil(null); // presenza corretta: il blocco automatico non ha piu' motivo
            u.setAutoBlocked(false);
        }
        Long lessonId = b.getLesson().getId();
        TxUtil.afterCommit(() -> realtime.lessonChanged(lessonId));
    }

    // ---------------- Utenti ----------------

    @Transactional(readOnly = true)
    public List<UserView> listUsers() {
        return users.findAllByOrderByCreatedAtDesc().stream().map(AuthService::view).toList();
    }

    @Transactional
    public UserView setApproved(Long userId, boolean approved) {
        AppUser u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        u.setApproved(approved);
        return AuthService.view(u);
    }

    // ---------------- Iscrizioni ai corsi (solo admin) ----------------
    @Transactional(readOnly = true)
    public List<EnrollmentView> listEnrollments() {
        return enrollments.allPairs().stream().map(r -> new EnrollmentView((Long) r[0], (Long) r[1])).toList();
    }

    /**
     * Imposta i corsi dell'utente (sostituisce l'elenco). Se lo tolgo da un corso, le sue prenotazioni future
     * per quel corso vengono annullate (il posto si libera subito).
     */
    @Transactional
    public List<Long> setUserCourses(Long userId, List<Long> courseIds) {
        AppUser u = users.findByIdForUpdate(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        if (u.getRole() == Role.ADMIN) throw ApiException.badRequest("ROLE", "Gli admin non hanno bisogno di iscrizioni.");
        Set<Long> wanted = new HashSet<>(courseIds == null ? List.of() : courseIds);
        wanted.remove(null);
        List<Course> found = courses.findAllById(wanted);
        if (found.size() != wanted.size()) throw ApiException.badRequest("COURSE", "Corso non valido.");

        List<Enrollment> current = enrollments.findByUserId(userId);
        Set<Long> have = current.stream().map(e -> e.getCourse().getId()).collect(Collectors.toSet());
        List<Enrollment> toRemove = current.stream().filter(e -> !wanted.contains(e.getCourse().getId())).toList();
        enrollments.deleteAll(toRemove);
        for (Course c : found) {
            if (!have.contains(c.getId())) enrollments.save(new Enrollment(u, c));
        }

        Set<Long> removed = toRemove.stream().map(e -> e.getCourse().getId()).collect(Collectors.toSet());
        if (!removed.isEmpty()) {
            Instant now = rules.now();
            List<Booking> cancelled = bookings.findFutureBookedForCourses(userId, removed, now);
            for (Booking b : cancelled) {
                b.setStatus(BookingStatus.CANCELLED);
                b.setCancelledAt(now);
            }
            for (Booking b : cancelled) {
                Long lessonId = b.getLesson().getId();
                TxUtil.afterCommit(() -> realtime.lessonChanged(lessonId));
            }
        }
        return wanted.stream().sorted().toList();
    }

    /** days null o <= 0 = sblocca. */
    @Transactional
    public UserView setBlocked(Long userId, Integer days) {
        AppUser u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        if (days == null || days <= 0) {
            u.setBlockedUntil(null);
            u.setAutoBlocked(false);
        } else {
            u.setAutoBlocked(false);
            u.setBlockedUntil(rules.now().plus(Duration.ofDays(Math.min(days, 365))));
        }
        return AuthService.view(u);
    }

    /** Password dimenticata: la scuola ne genera una provvisoria da comunicare a voce. */
    @Transactional
    public TempPasswordResponse resetPassword(Long userId) {
        AppUser u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        if (u.getRole() == Role.ADMIN) throw ApiException.badRequest("ROLE", "La password admin si cambia dal proprio accesso.");
        String pwd = TokenUtil.newToken().substring(0, 12);
        u.setPasswordHash(encoder.encode(pwd));
        u.setMustChangePassword(true);
        u.bumpTokenVersion();
        return new TempPasswordResponse(pwd);
    }

    /** Per scartare le richieste di sconosciuti: si elimina solo chi non e' abilitato e non ha mai prenotato. */
    @Transactional
    public void deletePending(Long userId) {
        AppUser u = users.findByIdForUpdate(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato."));
        if (u.getRole() == Role.ADMIN || u.isApproved() || bookings.existsByUserId(userId)) {
            throw ApiException.conflict("IN_USE", "Si possono eliminare solo richieste non abilitate e senza prenotazioni.");
        }
        enrollments.deleteAll(enrollments.findByUserId(userId));
        users.delete(u);
    }
}
