package it.ballet5678.booking.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * Una sola riga per coppia (utente, lezione): il vincolo UNIQUE impedisce i doppioni a livello di database.
 * Se l'utente annulla e poi riprenota, la stessa riga torna BOOKED.
 */
@Entity
@Table(name = "booking",
        uniqueConstraints = @UniqueConstraint(name = "uk_booking_user_lesson", columnNames = {"user_id", "lesson_id"}),
        indexes = @Index(name = "ix_booking_lesson", columnList = "lesson_id, status"))
public class Booking {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lesson_id")
    private Lesson lesson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private BookingStatus status = BookingStatus.BOOKED;

    @Column(nullable = false) private Instant createdAt = Instant.now();
    private Instant cancelledAt;
    private Instant attendanceMarkedAt;

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }
    public Lesson getLesson() { return lesson; }
    public void setLesson(Lesson lesson) { this.lesson = lesson; }
    public BookingStatus getStatus() { return status; }
    public void setStatus(BookingStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
    public Instant getAttendanceMarkedAt() { return attendanceMarkedAt; }
    public void setAttendanceMarkedAt(Instant v) { this.attendanceMarkedAt = v; }
}
