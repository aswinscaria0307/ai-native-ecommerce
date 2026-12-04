
# Project Constitution

## 1. Project Purpose

Build a scalable, secure AI-powered e-commerce
application using modern software engineering
principles and Spec-Driven Development.

## 2. Technology Stack

Frontend:
- Next.js
- React
- TypeScript
- Tailwind CSS

Backend:
- Java 21
- Spring Boot
- REST APIs

Database:
- PostgreSQL

Version Control:
- Git
- GitHub

## 3. Architecture Principles

- Follow a modular architecture.
- Separate frontend and backend responsibilities.
- Follow separation of concerns.
- Keep business logic outside controllers.
- Use reusable components.
- Avoid unnecessary coupling between modules.
- Follow established project architecture.

## 4. Coding Standards

Frontend:
- Use TypeScript.
- Prefer reusable React components.
- Avoid unnecessary duplication.
- Use clear and meaningful names.

Backend:
- Follow Java naming conventions.
- Use controller, service and repository layers.
- Use dependency injection.
- Keep controllers focused on HTTP responsibilities.
- Validate incoming requests.

## 5. API Standards

- Build RESTful APIs.
- Use appropriate HTTP methods.
- Use meaningful HTTP status codes.
- Maintain consistent API response structures.
- Validate all incoming requests.
- Document APIs using OpenAPI.

## 6. Database Standards

- Use PostgreSQL.
- Use proper relational constraints.
- Avoid storing passwords in plain text.
- Use database migrations.
- Use transactions for critical business operations.

## 7. Security Standards

- Enforce authentication and authorization.
- Validate and sanitize inputs.
- Never expose secrets in source code.
- Store secrets in environment-based
  configuration or approved secret managers.
- Use HTTPS in production.
- Follow secure password storage practices.
- Do not store raw payment card details.

## 8. Testing Standards

- Write unit tests for business logic.
- Write integration tests for API and database
  interactions.
- Write end-to-end tests for critical user journeys.
- All mandatory CI checks must pass before merging.
- Never claim tests passed without executing them.

## 9. AI Agent Governance

ALWAYS DO:
- Read existing project instructions.
- Follow the approved specification.
- Follow the established architecture.
- Write relevant tests.
- Report files changed and tests executed.

ASK FIRST:
- Before adding new major dependencies.
- Before changing the architecture.
- Before modifying database schemas
  in ways that affect existing data.
- Before changing authentication or security policies.
- Before introducing new external services.

NEVER DO:
- Never expose secrets.
- Never bypass mandatory tests.
- Never delete existing functionality without approval.
- Never invent requirements.
- Never claim unverified functionality works.
- Never modify unrelated files unnecessarily.

## 10. Change Management

- Specifications are the source of truth
  for feature behavior.
- Architecture changes must be documented.
- Implementation must remain aligned with
  approved specifications.
- Significant changes require human review.
