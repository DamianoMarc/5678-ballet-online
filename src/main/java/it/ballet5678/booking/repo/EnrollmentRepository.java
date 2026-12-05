package it.ballet5678.booking.repo;

import it.ballet5678.booking.model.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    boolean existsByUserIdAndCourseId(Long userId, Long courseId);

    List<Enrollment> findByUserId(Long userId);

    @Query("select e.course.id from Enrollment e where e.user.id = :uid")
    List<Long> courseIdsByUser(@Param("uid") Long userId);

    /** Coppie (userId, courseId) di tutte le iscrizioni, per la scheda Utenti dell'admin. */
    @Query("select e.user.id, e.course.id from Enrollment e")
    List<Object[]> allPairs();
}
