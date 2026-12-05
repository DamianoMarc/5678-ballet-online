package it.ballet5678.booking.repo;

import it.ballet5678.booking.model.Lesson;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LessonRepository extends JpaRepository<Lesson, Long> {

    /** Blocca la riga della lezione: le prenotazioni concorrenti sulla stessa lezione vengono serializzate. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Lesson l where l.id = :id")
    Optional<Lesson> findByIdForUpdate(@Param("id") Long id);

    List<Lesson> findByStartAtBetweenOrderByStartAtAsc(Instant from, Instant to);

    /** Solo le lezioni dei corsi indicati (usato per mostrare all'utente solo i corsi a cui e' iscritto). */
    List<Lesson> findByStartAtBetweenAndCourseIdInOrderByStartAtAsc(Instant from, Instant to, Collection<Long> courseIds);

    boolean existsByStatusAndStartAtLessThanAndEndAtGreaterThan(it.ballet5678.booking.model.LessonStatus status, Instant end, Instant start);
}
