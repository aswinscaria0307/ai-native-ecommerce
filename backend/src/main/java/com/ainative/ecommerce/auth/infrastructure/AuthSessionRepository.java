package com.ainative.ecommerce.auth.infrastructure;

import com.ainative.ecommerce.auth.domain.AuthSession;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence for {@link AuthSession}. Internal to the auth module. */
public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {
}
