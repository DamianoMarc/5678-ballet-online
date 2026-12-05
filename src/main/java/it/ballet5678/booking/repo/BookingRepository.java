package it.ballet5678.booking.repo;

import it.ballet5678.booking.model.Booking;
import it.ballet5678.booking.model.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Optional<Booking> findByUserIdAndLessonId(Long userId, Long lessonId);

    boolean existsByUserId(Long userId);

    long countByLessonIdAndStatus(Long lessonId, BookingStatus status);

    long countByUserIdAndStatusAndAttendanceMarkedAtAfter(Long userId, BookingStatus status, Instant after);

    /** Prenotazioni attive dell'utente che si sovrappongono all'intervallo [start, end). */
    @Query("""
           select count(b) from Booking b
           where b.user.id = :uid and b.status = it.ballet5678.booking.model.BookingStatus.BOOKED
             and b.lesson.status = it.ballet5678.booking.model.LessonStatus.ACTIVE
             and b.lesson.startAt < :end and b.lesson.endAt > :start
           """)
    long countOverlapping(@Param("uid") Long userId, @Param("start") Instant start, @Param("end") Instant end);

    @Query("""
           select b from Booking b join fetch b.user
           where b.lesson.id = :lid and b.status in :statuses
           order by b.createdAt asc
           """)
    List<Booking> findForLesson(@Param("lid") Long lessonId, @Param("statuses") Collection<BookingStatus> statuses);

    @Query("""
           select b from Booking b join fetch b.lesson l join fetch l.course
           where b.user.id = :uid and l.startAt >= :from
           order by l.startAt asc
           """)
    List<Booking> findMineFrom(@Param("uid") Long userId, @Param("from") Instant from);

    @Query("""
           select b.lesson.id, count(b) from Booking b
           where b.status in :statuses and b.lesson.startAt between :from and :to
           group by b.lesson.id
           """)
    List<Object[]> countByLessonInRange(@Param("statuses") Collection<BookingStatus> statuses,
                                        @Param("from") Instant from, @Param("to") Instant to);

    /** Prenotazioni future ancora attive dell'utente per i corsi indicati (se l'admin lo toglie dal corso vengono annullate). */
    @Query("""
           select b from Booking b join fetch b.lesson l
           where b.user.id = :uid and b.status = it.ballet5678.booking.model.BookingStatus.BOOKED
             and l.course.id in :cids and l.startAt > :now
           """)
    List<Booking> findFutureBookedForCourses(@Param("uid") Long userId, @Param("cids") Collection<Long> courseIds,
                                             @Param("now") Instant now);

    /** Solo l'id della lezione: cosi' la prenotazione viene letta DOPO aver preso il lock. */
    @Query("select b.lesson.id from Booking b where b.id = :id and b.user.id = :uid")
    Optional<Long> lessonIdOfOwned(@Param("id") Long id, @Param("uid") Long userId);

    @Query("select b from Booking b join fetch b.user join fetch b.lesson where b.id = :id")
    Optional<Booking> findWithUserAndLesson(@Param("id") Long id);
}
