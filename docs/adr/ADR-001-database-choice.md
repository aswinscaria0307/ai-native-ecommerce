
# ADR-001: Choose PostgreSQL as the database

## Status
Accepted

## Context

The application requires persistent storage
for users, products, inventory, carts and orders.

Several entities have relationships and require
transactional consistency.

## Decision

Use PostgreSQL as the primary relational database.

## Reasons

- Supports relational data.
- Provides ACID transactions.
- Supports foreign key constraints.
- Supports indexing and complex queries.
- Integrates well with Spring Boot.

## Consequences

- Developers must understand relational database
  design.
- Database migrations must be managed.
- Schema changes must be reviewed.
