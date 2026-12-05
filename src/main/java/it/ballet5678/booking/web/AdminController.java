package it.ballet5678.booking.web;

import it.ballet5678.booking.service.AdminService;
import it.ballet5678.booking.service.NetworkInfo;
import it.ballet5678.booking.service.RealtimeService;
import it.ballet5678.booking.web.Dtos.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

/** Tutto sotto /api/admin/** richiede ruolo ADMIN (vedi SecurityConfig). Solo l'admin crea corsi e lezioni. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AdminService admin;
    private final RealtimeService realtime;

    private final NetworkInfo net;

    public AdminController(AdminService admin, RealtimeService realtime, NetworkInfo net) {
        this.net = net;
        this.admin = admin;
        this.realtime = realtime;
    }

    @GetMapping("/courses")
    public List<CourseView> courses() { return admin.listCourses(); }

    @PostMapping("/courses")
    public CourseView createCourse(@Valid @RequestBody CourseRequest r) { return admin.createCourse(r); }

    @PutMapping("/courses/{id}")
    public CourseView updateCourse(@PathVariable Long id, @Valid @RequestBody CourseRequest r) { return admin.updateCourse(id, r); }

    @GetMapping("/lessons")
    public List<LessonView> lessons(@RequestParam("from") Instant from, @RequestParam("to") Instant to) {
        return admin.listLessons(from, to);
    }

    @PostMapping("/lessons")
    public List<LessonView> createLessons(@Valid @RequestBody LessonRequest r) { return admin.createLessons(r); }

    @DeleteMapping("/lessons/{id}")
    public List<ContactView> cancelLesson(@PathVariable Long id) { return admin.cancelLesson(id); }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deletePending(@PathVariable Long id) {
        admin.deletePending(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/password")
    public TempPasswordResponse resetPassword(@PathVariable Long id) { return admin.resetPassword(id); }

    @GetMapping("/network")
    public List<String> network() { return net.addresses(); }

    @GetMapping("/lessons/{id}/attendees")
    public LessonAttendees attendees(@PathVariable Long id) { return admin.attendees(id); }

    @PostMapping("/bookings/{id}/attendance")
    public ResponseEntity<Void> attendance(@PathVariable Long id, @Valid @RequestBody AttendanceRequest r) {
        admin.markAttendance(id, r.status());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users")
    public List<UserView> users() { return admin.listUsers(); }

    @PostMapping("/users/{id}/approval")
    public UserView approval(@PathVariable Long id, @RequestBody ApprovalRequest r) { return admin.setApproved(id, r.approved()); }

    @PostMapping("/users/{id}/block")
    public UserView block(@PathVariable Long id, @RequestBody BlockRequest r) { return admin.setBlocked(id, r.days()); }

    /** Tutte le iscrizioni (userId, courseId) per la scheda Utenti. */
    @GetMapping("/enrollments")
    public List<EnrollmentView> enrollments() { return admin.listEnrollments(); }

    /** Sostituisce l'elenco dei corsi a cui l'utente e' iscritto. */
    @PutMapping("/users/{id}/courses")
    public List<Long> setCourses(@PathVariable Long id, @RequestBody CourseIdsRequest r) {
        return admin.setUserCourses(id, r.courseIds());
    }

    @PostMapping("/stream-ticket")
    public TicketResponse ticket() { return new TicketResponse(realtime.newTicket()); }
}
