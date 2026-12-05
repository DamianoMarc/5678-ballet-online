package it.ballet5678.booking.service;

import it.ballet5678.booking.model.Booking;
import it.ballet5678.booking.model.BookingStatus;
import it.ballet5678.booking.model.Lesson;
import it.ballet5678.booking.repo.BookingRepository;
import it.ballet5678.booking.repo.EnrollmentRepository;
import it.ballet5678.booking.repo.LessonRepository;
import it.ballet5678.booking.web.Dtos.LessonView;
import it.ballet5678.booking.web.Dtos.UserLessonView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class LessonQueryService {
    static final Set<BookingStatus> COUNTED = EnumSet.of(BookingStatus.BOOKED, BookingStatus.ATTENDED, BookingStatus.NO_SHOW);

    private final LessonRepository lessons;
    private final BookingRepository bookings;
    private final BookingRules rules;
    private final EnrollmentRepository enrollments;

    public LessonQueryService(LessonRepository lessons, BookingRepository bookings, BookingRules rules,
                              EnrollmentRepository enrollments) {
        this.lessons = lessons;
        this.bookings = bookings;
        this.rules = rules;
        this.enrollments = enrollments;
    }

    /** userId null = vista admin (senza "la mia prenotazione"). */
    @Transactional(readOnly = true)
    public List<LessonView> range(Instant from, Instant to, Long userId) {
        List<Lesson> ls = lessons.findByStartAtBetweenOrderByStartAtAsc(from, to);
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : bookings.countByLessonInRange(COUNTED, from, to)) {
            counts.put((Long) row[0], ((Long) row[1]).intValue());
        }
        Map<Long, Booking> mine = new HashMap<>();
        if (userId != null) {
            for (Booking b : bookings.findMineFrom(userId, from)) mine.put(b.getLesson().getId(), b);
        }
        return ls.stream().map(l -> toView(l, counts.getOrDefault(l.getId(), 0), mine.get(l.getId()))).toList();
    }

    /**
     * Calendario dell'utente: SOLO le lezioni dei corsi a cui e' iscritto, e senza numeri di posti.
     * Il server non invia mai capienza o posti occupati agli utenti: l'unica informazione e' seatsLeft (1 o 2) o full.
     */
    @Transactional(readOnly = true)
    public List<UserLessonView> rangeForUser(Instant from, Instant to, Long userId) {
        List<Long> courseIds = enrollments.courseIdsByUser(userId);
        if (courseIds.isEmpty()) return List.of();
        List<Lesson> ls = lessons.findByStartAtBetweenAndCourseIdInOrderByStartAtAsc(from, to, courseIds);
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : bookings.countByLessonInRange(COUNTED, from, to)) {
            counts.put((Long) row[0], ((Long) row[1]).intValue());
        }
        Map<Long, Booking> mine = new HashMap<>();
        for (Booking b : bookings.findMineFrom(userId, from)) mine.put(b.getLesson().getId(), b);
        return ls.stream().map(l -> toUserView(l, counts.getOrDefault(l.getId(), 0), mine.get(l.getId()))).toList();
    }

    public UserLessonView toUserView(Lesson l, int booked, Booking mine) {
        boolean active = mine != null && mine.getStatus() == BookingStatus.BOOKED;
        int left = Math.max(0, l.getCapacity() - booked);
        Integer seatsLeft = (left == 1 || left == 2) ? left : null;
        return new UserLessonView(l.getId(), l.getCourse().getId(), l.getCourse().getNome(), l.getCourse().getDescrizione(),
                l.getStartAt(), l.getEndAt(), l.getStatus().name(),
                rules.opensAt(l.getStartAt()), rules.isOpen(l),
                mine == null ? null : mine.getId(), mine == null ? null : mine.getStatus().name(),
                active && rules.canCancel(l), seatsLeft, left == 0);
    }

    public LessonView toView(Lesson l, int booked, Booking mine) {
        boolean active = mine != null && mine.getStatus() == BookingStatus.BOOKED;
        return new LessonView(l.getId(), l.getCourse().getId(), l.getCourse().getNome(), l.getCourse().getDescrizione(),
                l.getStartAt(), l.getEndAt(), l.getCapacity(), booked, l.getStatus().name(),
                rules.opensAt(l.getStartAt()), rules.isOpen(l),
                mine == null ? null : mine.getId(), mine == null ? null : mine.getStatus().name(),
                active && rules.canCancel(l));
    }
}
