package it.ballet5678.booking.repo;

import it.ballet5678.booking.model.Course;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CourseRepository extends JpaRepository<Course, Long> {
    List<Course> findAllByOrderByNomeAsc();
}
