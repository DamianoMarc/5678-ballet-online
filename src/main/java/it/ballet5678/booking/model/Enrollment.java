package it.ballet5678.booking.model;

import jakarta.persistence.*;

import java.time.Instant;

/** Iscrizione di un utente a un corso (la gestisce solo l'admin). Chi non e' iscritto non vede ne' prenota le lezioni di quel corso. */
@Entity
@Table(name = "enrollment",
        uniqueConstraints = @UniqueConstraint(name = "uk_enrollment_user_course", columnNames = {"user_id", "course_id"}))
public class Enrollment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id")
    private Course course;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected Enrollment() {}

    public Enrollment(AppUser user, Course course) {
        this.user = user;
        this.course = course;
    }

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public Course getCourse() { return course; }
    public Instant getCreatedAt() { return createdAt; }
}
