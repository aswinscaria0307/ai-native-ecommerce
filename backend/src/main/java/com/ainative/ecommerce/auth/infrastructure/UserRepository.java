package com.ainative.ecommerce.auth.infrastructure;

import com.ainative.ecommerce.auth.domain.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence for {@link User}. Internal to the auth module. */
public interface UserRepository extends JpaRepository<User, Long> {

    /** Looks up an account by its normalized email ({@code EmailNormalizer}); uses the unique index. */
    Optional<User> findByEmail(String email);
}
