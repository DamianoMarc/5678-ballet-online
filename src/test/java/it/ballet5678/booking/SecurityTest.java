package it.ballet5678.booking;

import it.ballet5678.booking.model.*;
import it.ballet5678.booking.repo.*;
import it.ballet5678.booking.security.JwtService;
import it.ballet5678.booking.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Test di sicurezza del backend. Usano un database in memoria: non toccano i dati veri. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sicurezza;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "app.data-dir=target/dati-test",
        "app.backup.enabled=false",
        "app.jwt.secret=chiave-solo-per-i-test-0123456789-abcdefghij"
})
@AutoConfigureMockMvc
class SecurityTest {
    private static final String PASSWORD = "password-di-prova";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired CourseRepository courses;
    @Autowired LessonRepository lessons;
    @Autowired BookingRepository bookings;
    @Autowired EnrollmentRepository enrollments;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtService jwt;
    @Autowired BookingService bookingService;

    private static int slot = 0;

    // ---------------- dati di prova ----------------

    private AppUser user(Role role, boolean approved) {
        AppUser u = new AppUser();
        u.setEmail(UUID.randomUUID() + "@test.it");
        u.setPasswordHash(encoder.encode(PASSWORD));
        u.setNome("Prova");
        u.setCognome("Utente");
        u.setRole(role);
        u.setApproved(approved);
        return users.save(u);
    }

    private Course course() {
        Course c = new Course();
        c.setNome("Corso " + UUID.randomUUID());
        return courses.save(c);
    }

    /** Lezione tra poco (quindi gia' prenotabile), ognuna in un orario diverso. */
    private Lesson lesson(Course c, int capacity) {
        Instant start = Instant.now().plus(Duration.ofMinutes(30 + 5L * slot++));
        Lesson l = new Lesson();
        l.setCourse(c);
        l.setStartAt(start);
        l.setEndAt(start.plus(Duration.ofMinutes(4)));
        l.setCapacity(capacity);
        return lessons.save(l);
    }

    private AppUser enrolled(Course c) {
        AppUser u = user(Role.USER, true);
        enrollments.save(new Enrollment(u, c));
        return u;
    }

    private MockHttpServletRequestBuilder as(AppUser u, MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + jwt.issue(u));
    }

    private static RequestPostProcessor from(String ip) {
        return r -> { r.setRemoteAddr(ip); return r; };
    }

    private static MockHttpServletRequestBuilder login(String email, String password, String ip) {
        return post("/api/auth/login").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    // ---------------- autenticazione e ruoli ----------------

    @Test
    void senzaAccessoNonSiLeggeNulla() throws Exception {
        mvc.perform(get("/api/lessons")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/stream").param("ticket", "inventato")).andExpect(status().isUnauthorized());
    }

    @Test
    void unAllievoNonEntraNellaGestione() throws Exception {
        AppUser u = user(Role.USER, true);
        mvc.perform(as(u, get("/api/admin/users"))).andExpect(status().isForbidden());
        mvc.perform(as(u, post("/api/admin/users/" + u.getId() + "/approval"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(as(u, post("/api/admin/users/" + u.getId() + "/password"))).andExpect(status().isForbidden());
    }

    @Test
    void tokenManomessoRifiutato() throws Exception {
        String t = jwt.issue(user(Role.USER, true));
        int i = t.lastIndexOf('.') + 5;
        String bad = t.substring(0, i) + (t.charAt(i) == 'A' ? 'B' : 'A') + t.substring(i + 1);
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + bad)).andExpect(status().isUnauthorized());
    }

    @Test
    void dopoIlCambioPasswordIlVecchioTokenNonVale() throws Exception {
        AppUser u = user(Role.USER, true);
        String old = "Bearer " + jwt.issue(u);
        mvc.perform(post("/api/me/password").header("Authorization", old).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current\":\"" + PASSWORD + "\",\"next\":\"un-altra-password\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/me").header("Authorization", old)).andExpect(status().isUnauthorized());
    }

    @Test
    void conPasswordProvvisoriaSiPuoSoloCambiarla() throws Exception {
        AppUser a = user(Role.ADMIN, true);
        a.setMustChangePassword(true);
        a = users.save(a);
        mvc.perform(as(a, get("/api/me"))).andExpect(status().isOk());
        mvc.perform(as(a, get("/api/admin/users"))).andExpect(status().isForbidden());
    }

    // ---------------- accesso e registrazione ----------------

    @Test
    void ilLoginNonRivelaChiEIscrittoELimitaITentativi() throws Exception {
        String real = user(Role.USER, true).getEmail();
        for (String email : List.of(real, "nessuno@test.it")) {
            for (int n = 0; n < 5; n++) {
                mvc.perform(login(email, "sbagliata", "10.1.0.1"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value("Email o password non corretti."));
            }
            mvc.perform(login(email, "sbagliata", "10.1.0.1")).andExpect(status().isTooManyRequests());
        }
        // un altro dispositivo non resta bloccato
        mvc.perform(login(real, PASSWORD, "10.1.0.2")).andExpect(status().isOk());
    }

    @Test
    void registrandosiNonSiDiventaAdminNeAbilitati() throws Exception {
        String email = "furbo-" + UUID.randomUUID() + "@test.it";
        mvc.perform(post("/api/auth/register").with(from("10.2.0.1")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password-lunga\",\"nome\":\"A\",\"cognome\":\"B\","
                                + "\"consenso\":true,\"role\":\"ADMIN\",\"approved\":true}"))
                .andExpect(status().isOk());
        AppUser u = users.findByEmail(email).orElseThrow();
        assertEquals(Role.USER, u.getRole());
        assertEquals(false, u.isApproved());
    }

    // ---------------- regole di prenotazione ----------------

    @Test
    void chiNonEAbilitatoOIscrittoNonPrenota() throws Exception {
        Course c = course();
        Lesson l = lesson(c, 18);
        AppUser pending = user(Role.USER, false);
        enrollments.save(new Enrollment(pending, c));
        mvc.perform(as(pending, post("/api/lessons/" + l.getId() + "/book")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("NOT_APPROVED"));
        mvc.perform(as(user(Role.USER, true), post("/api/lessons/" + l.getId() + "/book")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("NOT_ENROLLED"));
    }

    @Test
    void nonSiAnnullaLaPrenotazioneDiUnAltro() throws Exception {
        Course c = course();
        Lesson l = lesson(c, 18);
        AppUser owner = enrolled(c);
        Long id = bookingService.book(owner.getId(), l.getId()).id();
        mvc.perform(as(enrolled(c), delete("/api/bookings/" + id))).andExpect(status().isNotFound());
        assertEquals(BookingStatus.BOOKED, bookings.findById(id).orElseThrow().getStatus());
    }

    @Test
    void lAllievoNonVedeIPosti() throws Exception {
        Course c = course();
        lesson(c, 18);
        mvc.perform(as(enrolled(c), get("/api/lessons")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].courseName").exists())
                .andExpect(jsonPath("$[0].capacity").doesNotExist())
                .andExpect(jsonPath("$[0].booked").doesNotExist());
    }

    @Test
    void prenotazioniContemporaneeNonSuperanoICapienza() throws Exception {
        Course c = course();
        Lesson l = lesson(c, 2);
        List<AppUser> people = new ArrayList<>();
        for (int i = 0; i < 8; i++) people.add(enrolled(c));
        var pool = Executors.newFixedThreadPool(people.size());
        var go = new CountDownLatch(1);
        List<Future<?>> done = new ArrayList<>();
        for (AppUser u : people) {
            done.add(pool.submit(() -> {
                try {
                    go.await();
                    bookingService.book(u.getId(), l.getId());
                } catch (Exception expected) {
                    // "Lezione al completo" per chi arriva dopo
                }
            }));
        }
        go.countDown();
        for (Future<?> f : done) f.get();
        pool.shutdown();
        assertEquals(2, bookings.countByLessonIdAndStatus(l.getId(), BookingStatus.BOOKED));
    }

    // ---------------- intestazioni ----------------

    @Test
    void intestazioniDiSicurezzaPresenti() throws Exception {
        mvc.perform(get("/api/health").secure(true))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("Strict-Transport-Security"));
    }
}
