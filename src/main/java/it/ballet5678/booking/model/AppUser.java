package it.ballet5678.booking.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "app_user", uniqueConstraints = @UniqueConstraint(name = "uk_user_email", columnNames = "email"))
public class AppUser {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 80)
    private String nome;

    @Column(nullable = false, length = 80)
    private String cognome;

    @Column(length = 30)
    private String telefono;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Role role = Role.USER;

    /** Approvato dall'admin: senza approvazione non si prenota. */
    private boolean approved;

    /** Cambia a ogni modifica della password: i token emessi prima non valgono piu'. */
    private int tokenVersion;
    /** True dopo una password provvisoria: va cambiata al primo accesso. */
    private boolean mustChangePassword;

    /** Blocco prenotazioni per no-show ripetuti. */
    private Instant blockedUntil;
    /** True se il blocco e' scattato in automatico (puo' essere ritirato correggendo le presenze). */
    private boolean autoBlocked;

    private Instant gdprConsentAt;
    @Column(nullable = false) private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public String getCognome() { return cognome; }
    public void setCognome(String cognome) { this.cognome = cognome; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public boolean isApproved() { return approved; }
    public void setApproved(boolean approved) { this.approved = approved; }
    public int getTokenVersion() { return tokenVersion; }
    public void bumpTokenVersion() { tokenVersion++; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public void setMustChangePassword(boolean v) { mustChangePassword = v; }
    public boolean isAutoBlocked() { return autoBlocked; }
    public void setAutoBlocked(boolean v) { autoBlocked = v; }
    public Instant getBlockedUntil() { return blockedUntil; }
    public void setBlockedUntil(Instant blockedUntil) { this.blockedUntil = blockedUntil; }
    public Instant getGdprConsentAt() { return gdprConsentAt; }
    public void setGdprConsentAt(Instant gdprConsentAt) { this.gdprConsentAt = gdprConsentAt; }
    public Instant getCreatedAt() { return createdAt; }
}
