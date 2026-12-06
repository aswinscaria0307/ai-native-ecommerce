package com.ainative.ecommerce.auth.api;

/**
 * An account's single role (requirements FR-007). Values match the {@code CHECK} on
 * {@code users.role} (data-model.md).
 *
 * <p>Public auth API: other modules read it from {@code AuthenticatedUser} without touching
 * {@code auth.domain}.
 */
public enum Role {
    CUSTOMER,
    ADMIN
}
