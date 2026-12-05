package it.ballet5678.booking.web;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/** Tutti i DTO di richiesta/risposta in un solo file. */
public final class Dtos {
    private Dtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 10, max = 72, message = "La password deve avere tra 10 e 72 caratteri") String password,
            @NotBlank @Size(max = 80) String nome,
            @NotBlank @Size(max = 80) String cognome,
            @Size(max = 30) String telefono,
            @AssertTrue(message = "Devi accettare l'informativa privacy") boolean consenso) {}

    public record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}

    public record PasswordChangeRequest(@NotBlank @Size(max = 72) String current,
                                        @NotBlank @Size(min = 10, max = 72, message = "La password deve avere tra 10 e 72 caratteri") String next) {}

    public record TempPasswordResponse(String password) {}

    public record ContactView(String nome, String cognome, String telefono, String email) {}

    public record UserView(Long id, String email, String nome, String cognome, String telefono, String role,
                           boolean approved, boolean mustChangePassword, Instant blockedUntil, Instant createdAt) {}

    public record LoginResponse(String token, UserView user) {}

    public record MessageResponse(String message) {}

    public record CourseRequest(@NotBlank @Size(max = 100) String nome, @Size(max = 500) String descrizione, Boolean active) {}

    public record CourseView(Long id, String nome, String descrizione, boolean active) {}

    /** startLocal e' ora di Roma (es. 2026-10-14T18:30). repeatWeeks = quante settimane consecutive creare (1 = solo questa). */
    public record LessonRequest(@NotNull Long courseId,
                                @NotNull LocalDateTime startLocal,
                                @Min(30) @Max(180) int durationMinutes,
                                @Min(1) @Max(52) int repeatWeeks,
                                @Min(1) @Max(100) Integer capacity) {}

    public record LessonView(Long id, Long courseId, String courseName, String courseDescription,
                             Instant startAt, Instant endAt, int capacity, int booked, String status,
                             Instant opensAt, boolean open, Long myBookingId, String myBookingStatus, boolean canCancel) {}

    /**
     * Vista della lezione per l'UTENTE: niente posti occupati ne' capienza (non devono poter vedere i posti liberi).
     * seatsLeft e' valorizzato SOLO quando restano 1 o 2 posti; full = lezione completa.
     */
    public record UserLessonView(Long id, Long courseId, String courseName, String courseDescription,
                                 Instant startAt, Instant endAt, String status,
                                 Instant opensAt, boolean open, Long myBookingId, String myBookingStatus, boolean canCancel,
                                 Integer seatsLeft, boolean full) {}
    public record EnrollmentView(Long userId, Long courseId) {}
    public record CourseIdsRequest(List<Long> courseIds) {}
    public record BookingView(Long id, Long lessonId, String courseName, Instant startAt, Instant endAt,
                              String status, boolean canCancel, Instant cancelDeadline) {}

    public record AttendeeView(Long bookingId, Long userId, String nome, String cognome, String email, String telefono,
                               String status, Instant bookedAt, int noShowStrikes) {}

    public record AttendanceRequest(@NotBlank String status) {}

    public record LessonAttendees(LessonView lesson, List<AttendeeView> attendees) {}

    public record ApprovalRequest(boolean approved) {}

    public record BlockRequest(Integer days) {}

    public record TicketResponse(String ticket) {}

    public record ConfigResponse(int opensHour, int cancelMinutes, int capacity, int noShowWindowDays) {}
}
