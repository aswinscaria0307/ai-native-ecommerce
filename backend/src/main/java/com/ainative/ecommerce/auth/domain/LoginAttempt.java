package com.ainative.ecommerce.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.net.InetAddress;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One counted login failure: maps {@code login_attempts} (data-model.md §3; research.md R7).
 *
 * <p>Rows are only ever inserted, marked as reset for their email + IP pair, or deleted by
 * age. The reset is a bulk update in {@code LoginAttemptRepository}, so this class has no
 * mutators. Public so {@code auth.application} and {@code auth.infrastructure} can use it; it
 * never leaves the {@code auth} module (enforced by {@code ArchitectureTest}).
 */
@Entity
@Table(name = "login_attempts")
public class LoginAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false, length = 254, updatable = false)
    private String email;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip_address", nullable = false, updatable = false)
    private InetAddress ipAddress;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private Instant attemptedAt;

    @Column(name = "pair_reset_at")
    private Instant pairResetAt;

    /** For JPA. */
    protected LoginAttempt() {
    }

    /** A new failure for the normalized {@code email} from {@code ipAddress}, not reset. */
    public LoginAttempt(String email, InetAddress ipAddress, Instant attemptedAt) {
        this.email = Objects.requireNonNull(email, "email");
        this.ipAddress = Objects.requireNonNull(ipAddress, "ipAddress");
        this.attemptedAt = Objects.requireNonNull(attemptedAt, "attemptedAt");
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public InetAddress getIpAddress() {
        return ipAddress;
    }

    public Instant getAttemptedAt() {
        return attemptedAt;
    }

    public Instant getPairResetAt() {
        return pairResetAt;
    }
}
