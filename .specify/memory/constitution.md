# AI-Native E-Commerce Constitution
# AI-Native E-Commerce Constitution

## Core Principles
## Core Principles

### I. Project Purpose & Spec-Driven Development
### I. Project Purpose & Spec-Driven Development

Build a scalable, secure AI-powered e-commerce application using modern software engineering
Build a scalable, secure AI-powered e-commerce application using modern software engineering
principles and Spec-Driven Development.

- Every feature MUST have an approved specification in `specs/` before implementation begins.
- Specifications are the source of truth for feature behavior (see Change Management).

**Verification**:
- Each feature branch maps to a directory in `specs/` containing at least `spec.md`.
- Each merged feature has a `plan.md` and `tasks.md` traceable to its `spec.md`.

### II. Technology Stack
- Every feature MUST have an approved specification in `specs/` before implementation begins.
- Specifications are the source of truth for feature behavior (see Change Management).

**Verification**:
- Each feature branch maps to a directory in `specs/` containing at least `spec.md`.
- Each merged feature has a `plan.md` and `tasks.md` traceable to its `spec.md`.

### II. Technology Stack

- Frontend MUST use Next.js, React, TypeScript and Tailwind CSS.
- Backend MUST use Java 21, Spring Boot and REST APIs.
- Database MUST be PostgreSQL.
- Version control MUST use Git, hosted on GitHub.

**Verification**:
- Frontend build manifest declares Next.js, React, TypeScript and Tailwind CSS.
- Backend build file targets Java 21 and declares Spring Boot.
- The only primary datastore configured is PostgreSQL.
- Any technology outside this list requires approval under Ask First.

### III. Architecture Principles
- Frontend MUST use Next.js, React, TypeScript and Tailwind CSS.
- Backend MUST use Java 21, Spring Boot and REST APIs.
- Database MUST be PostgreSQL.
- Version control MUST use Git, hosted on GitHub.

**Verification**:
- Frontend build manifest declares Next.js, React, TypeScript and Tailwind CSS.
- Backend build file targets Java 21 and declares Spring Boot.
- The only primary datastore configured is PostgreSQL.
- Any technology outside this list requires approval under Ask First.

### III. Architecture Principles

- Follow a modular architecture.
- Separate frontend and backend responsibilities.
- Follow separation of concerns.
- Keep business logic outside controllers.
- Use reusable components.
- Avoid unnecessary coupling between modules.
- Follow established project architecture (`docs/architecture.md` and `docs/adr/`).

**Verification**:
- Frontend code contains no direct database connections or database drivers.
- Controllers delegate to services and contain no business rules.
- Backend modules depend on one another only through public service interfaces, not on
  another module's repositories or entities.
- Architecture boundaries are checked by automated architecture tests where available,
  and by code review otherwise.

**Rationale**: Clear boundaries keep the modular monolith maintainable and allow future
extraction of modules without rewrites.
- Follow established project architecture (`docs/architecture.md` and `docs/adr/`).

**Verification**:
- Frontend code contains no direct database connections or database drivers.
- Controllers delegate to services and contain no business rules.
- Backend modules depend on one another only through public service interfaces, not on
  another module's repositories or entities.
- Architecture boundaries are checked by automated architecture tests where available,
  and by code review otherwise.

**Rationale**: Clear boundaries keep the modular monolith maintainable and allow future
extraction of modules without rewrites.

### IV. Coding Standards
### IV. Coding Standards

Frontend:
- MUST use TypeScript.
- SHOULD prefer reusable React components.
- MUST avoid unnecessary duplication.
- MUST use clear and meaningful names.
- MUST use TypeScript.
- SHOULD prefer reusable React components.
- MUST avoid unnecessary duplication.
- MUST use clear and meaningful names.

Backend:
- MUST follow Java naming conventions.
- MUST use controller, service and repository layers.
- MUST use dependency injection.
- MUST keep controllers focused on HTTP responsibilities.
- MUST validate incoming requests.
- MUST follow Java naming conventions.
- MUST use controller, service and repository layers.
- MUST use dependency injection.
- MUST keep controllers focused on HTTP responsibilities.
- MUST validate incoming requests.

**Verification**:
- Frontend source is written in `.ts`/`.tsx`; the TypeScript compiler passes in CI.
- Lint checks run in CI for frontend and backend.
- Backend classes are injected through the container (no manual instantiation of services or
  repositories in application code).
- Request DTOs carry validation constraints, and controllers enforce them.

### V. API Standards
**Verification**:
- Frontend source is written in `.ts`/`.tsx`; the TypeScript compiler passes in CI.
- Lint checks run in CI for frontend and backend.
- Backend classes are injected through the container (no manual instantiation of services or
  repositories in application code).
- Request DTOs carry validation constraints, and controllers enforce them.

### V. API Standards

- Build RESTful APIs.
- Use appropriate HTTP methods.
- Use meaningful HTTP status codes.
- Maintain consistent API response structures.
- Validate all incoming requests.
- Document APIs using OpenAPI.

**Verification**:
- Every public endpoint appears in the generated OpenAPI document.
- Every error response uses the project's shared error response structure.
- Integration tests assert status codes for success and validation-failure cases.
- Endpoints never return database entities directly; responses are DTOs.

### VI. Database Standards
**Verification**:
- Every public endpoint appears in the generated OpenAPI document.
- Every error response uses the project's shared error response structure.
- Integration tests assert status codes for success and validation-failure cases.
- Endpoints never return database entities directly; responses are DTOs.

### VI. Database Standards

- Use PostgreSQL.
- Use proper relational constraints.
- Avoid storing passwords in plain text.
- Use database migrations.
- Use transactions for critical business operations.
  Critical business operations are operations that create or change money
  (payments, refunds, amounts charged), orders, or inventory (stock levels).
  Other operations use transactions where data consistency requires it,
  but are not critical business operations.

**Verification**:
- Every schema change is a versioned migration file under source control; no manual DDL in any
  environment.
- Relationships are enforced with foreign keys, and required fields with NOT NULL or CHECK
  constraints.
- No password column stores plaintext; only salted, adaptive hashes are persisted.
- Critical business operations (as defined above: money, orders or inventory) run within a
  transaction boundary, and tests show they roll back on failure.

### VII. Security Standards

**Verification**:
- Every schema change is a versioned migration file under source control; no manual DDL in any
  environment.
- Relationships are enforced with foreign keys, and required fields with NOT NULL or CHECK
  constraints.
- No password column stores plaintext; only salted, adaptive hashes are persisted.
- Critical business operations (e.g., order placement, payment status updates, stock changes)
  run within a transaction boundary, and tests show they roll back on failure.

### VII. Security Standards

- Enforce authentication and authorization.
- Validate and sanitize inputs.
- Never expose secrets in source code.
- Store secrets in environment-based configuration or approved secret managers.
- Store secrets in environment-based configuration or approved secret managers.
- Use HTTPS in production.
- Follow secure password storage practices.
- Do not store raw payment card details.

**Verification**:
- Protected endpoints return 401 when unauthenticated and 403 when unauthorized; tests cover both.
- Secret scanning finds no credentials in the repository.
- Configuration files reference secrets only through environment variables or a secret manager.
- Production traffic is served over HTTPS only.
- No schema, log, or DTO contains a full card number (PAN) or CVV.
- Logs contain no passwords, tokens, or secrets.

### VIII. Testing Standards
**Verification**:
- Protected endpoints return 401 when unauthenticated and 403 when unauthorized; tests cover both.
- Secret scanning finds no credentials in the repository.
- Configuration files reference secrets only through environment variables or a secret manager.
- Production traffic is served over HTTPS only.
- No schema, log, or DTO contains a full card number (PAN) or CVV.
- Logs contain no passwords, tokens, or secrets.

### VIII. Testing Standards

- Write unit tests for business logic.
- Write integration tests for API and database interactions.
- Write integration tests for API and database interactions.
- Write end-to-end tests for critical user journeys.
- All mandatory CI checks must pass before merging.
- Never claim tests passed without executing them.

**Verification**:
- Every service class with business logic has a corresponding unit test.
- Every API endpoint has at least one integration test.
- Critical user journeys defined in `docs/requirements.md` have end-to-end tests.
- Branch protection on `main` requires mandatory CI checks to pass.
- Reports of test results include the commands executed and their output.

## AI Agent Governance
**Verification**:
- Every service class with business logic has a corresponding unit test.
- Every API endpoint has at least one integration test.
- Critical user journeys defined in `docs/requirements.md` have end-to-end tests.
- Branch protection on `main` requires mandatory CI checks to pass.
- Reports of test results include the commands executed and their output.

## AI Agent Governance

ALWAYS DO:
- Read existing project instructions.
- Follow the approved specification.
- Follow the established architecture.
- Write relevant tests.
- Report files changed and tests executed.

ASK FIRST:
- Before adding new major dependencies.
- Before changing the architecture.
- Before modifying database schemas in ways that affect existing data.
- Before modifying database schemas in ways that affect existing data.
- Before changing authentication or security policies.
- Before introducing new external services.

NEVER DO:
- Never expose secrets.
- Never bypass mandatory tests.
- Never delete existing functionality without approval.
- Never invent requirements.
- Never claim unverified functionality works.
- Never modify unrelated files unnecessarily.

**Verification**:
- Every agent completion report lists files changed, tests executed, and tests not executed.
- Every Ask First item has a recorded human approval (in the PR, the spec, or an ADR) before the
  change is merged.
- PR diffs contain only files related to the stated task.

## Change Management
**Verification**:
- Every agent completion report lists files changed, tests executed, and tests not executed.
- Every Ask First item has a recorded human approval (in the PR, the spec, or an ADR) before the
  change is merged.
- PR diffs contain only files related to the stated task.

## Change Management

- Specifications are the source of truth for feature behavior.
- Specifications are the source of truth for feature behavior.
- Architecture changes must be documented.
- Implementation must remain aligned with approved specifications.
- Implementation must remain aligned with approved specifications.
- Significant changes require human review.

**Verification**:
- Every architecture change has an ADR in `docs/adr/`, or an update to `docs/architecture.md`, in
  the same PR or one merged before it.
- Every PR references the specification it implements.
- Every PR to `main` has at least one human approval before merge.

## Governance

- This constitution supersedes conflicting practices, templates, and agent defaults.
- **Amendments**: proposed by PR that edits this file; MUST state the version bump and rationale,
  and MUST receive human approval before merge.
- **Versioning** (semantic):
  - MAJOR: removal or backward-incompatible redefinition of a principle or rule.
  - MINOR: new principle or section, or materially expanded guidance.
  - PATCH: clarifications, wording, or typo fixes with no semantic change.
- **No weakening without MAJOR**: any change that removes or relaxes an Always Do, Ask First, or
  Never Do rule is a MAJOR change and requires explicit human approval.
- **Compliance review**: every spec, plan, and PR MUST be checked against this constitution;
  deviations MUST be justified in writing and approved.

**Version**: 1.2.0 | **Ratified**: 2026-12-04 | **Last Amended**: 2026-12-04

**Verification**:
- Every architecture change has an ADR in `docs/adr/`, or an update to `docs/architecture.md`, in
  the same PR or one merged before it.
- Every PR references the specification it implements.
- Every PR to `main` has at least one human approval before merge.

## Governance

- This constitution supersedes conflicting practices, templates, and agent defaults.
- **Amendments**: proposed by PR that edits this file; MUST state the version bump and rationale,
  and MUST receive human approval before merge.
- **Versioning** (semantic):
  - MAJOR: removal or backward-incompatible redefinition of a principle or rule.
  - MINOR: new principle or section, or materially expanded guidance.
  - PATCH: clarifications, wording, or typo fixes with no semantic change.
- **No weakening without MAJOR**: any change that removes or relaxes an Always Do, Ask First, or
  Never Do rule is a MAJOR change and requires explicit human approval.
- **Compliance review**: every spec, plan, and PR MUST be checked against this constitution;
  deviations MUST be justified in writing and approved.

**Version**: 1.1.0 | **Ratified**: 2026-12-04 | **Last Amended**: 2026-12-04
