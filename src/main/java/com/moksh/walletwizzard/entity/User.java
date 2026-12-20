package com.moksh.walletwizzard.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

@JsonIgnoreType
@Entity
@Table(name = "users")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User extends Auditable {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.TIME)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "INR";

    /** BCrypt hash. Null for OAuth-only users. */
    @Column(name = "password_hash")
    private String passwordHash;

    /** Proved they own the email (entered the code we sent). */
    @Column(name = "email_verified", nullable = false)
    @Builder.Default
    private boolean emailVerified = false;

    /** Bumped to sign out every device: refresh tokens carry it and stop working when it changes. */
    /** Paused until this moment (null = not blocked); see AccountBlockedException. */
    @Column(name = "blocked_until")
    private java.time.Instant blockedUntil;

    @Column(name = "blocked_reason")
    private String blockedReason;

    public boolean isBlocked() {
        return blockedUntil != null && blockedUntil.isAfter(java.time.Instant.now());
    }

    @Column(name = "session_version", nullable = false)
    @Builder.Default
    private int sessionVersion = 0;

    @Version
    private Long version;
}
