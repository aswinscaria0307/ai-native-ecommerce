
# Application Architecture

## 1. Architecture Overview

The application will use a separated frontend
and backend architecture.

The frontend will communicate with the backend
through REST APIs.

The backend will manage business logic,
authentication, authorization, integrations
and database operations.

PostgreSQL will serve as the primary relational
database.

## 2. Technology Stack

### Frontend
- Next.js
- React
- TypeScript
- Tailwind CSS

### Backend
- Java 21
- Spring Boot
- Spring Security
- Spring Data JPA (repository layer)
- REST APIs

### Database
- PostgreSQL
- Flyway (versioned schema migrations)

### Version Control
- Git
- GitHub

### AI Integration
- LLM provider through backend integration.
- AI-powered product discovery and recommendations.

### API Documentation
- OpenAPI / Swagger.

## 3. Architectural Style

The initial backend architecture will follow
a modular monolith approach.

The application will run as one backend
application with clearly separated business
modules.

Microservices will not be introduced unless
a documented architectural decision justifies
the additional complexity.

## 4. High-Level Components

### 4.1 Frontend

Responsibilities:
- Render user interfaces.
- Handle user interactions.
- Manage frontend application state.
- Communicate with backend REST APIs.
- Display API responses and errors.

The frontend shall not connect directly
to the PostgreSQL database.

### 4.2 Backend

Responsibilities:
- Implement business logic.
- Validate incoming requests.
- Authenticate and authorize users.
- Manage products and inventory.
- Manage shopping carts.
- Process orders.
- Coordinate payment operations.
- Integrate with AI services.

### 4.3 Database

PostgreSQL will store persistent application data.

Expected data domains include:
- Users and roles.
- Products and categories.
- Inventory.
- Shopping carts.
- Orders and order items.
- Payment references and transaction statuses.

### 4.4 External Integrations

The backend may integrate with:

- Payment provider.
- LLM provider.
- Email notification provider.

External integrations shall be accessed
through backend-controlled interfaces.

## 5. Logical Backend Modules

The backend shall organize business
responsibilities into modules.

### Authentication Module
Responsible for registration, login,
authentication and authorization.

### Product Module
Responsible for product catalog,
search and product information.

### Cart Module
Responsible for shopping cart operations.

### Order Module
Responsible for order creation,
order history and order status.

### Payment Module
Responsible for coordinating
external payment operations.

### Inventory Module
Responsible for product availability
and stock management.

### AI Assistant Module
Responsible for AI-powered product
discovery and shopping assistance.

## 6. Request Flow

The standard request flow shall be:

1. Customer interacts with the frontend.
2. Frontend sends an HTTP request
   to the backend REST API.
3. Backend validates the request.
4. Authentication and authorization
   are enforced where required.
5. The relevant business service processes
   the operation.
6. Repositories interact with PostgreSQL
   when persistence is required.
7. Backend returns an appropriate response.
8. Frontend displays the result.

## 7. Backend Layer Responsibilities

### Controller Layer
- Handle HTTP requests.
- Validate request inputs.
- Return appropriate HTTP responses.
- Delegate business operations to services.

### Service Layer
- Implement business logic.
- Coordinate business operations.
- Enforce application rules.
- Manage transaction boundaries where required.

### Repository Layer
- Handle database access.
- Execute persistence operations.
- Abstract database interactions.

### DTO Layer
- Define request and response structures.
- Prevent direct exposure of database entities
  through public API contracts.

## 8. Security Architecture

- Authentication and authorization
  shall be managed by the backend.
- Protected APIs shall enforce access controls.
- Role-based permissions shall be applied
  to administrative operations.
- Secrets shall be managed outside source code.
- Sensitive information shall not be exposed
  in application logs.
- Payment operations shall be verified
  through trusted provider responses or webhooks.
- The Next.js server must never be directly
  internet-facing; a trusted edge proxy must
  set X-Forwarded-For. The backend trusts
  `X-Forwarded-For` only from configured
  trusted proxies (see ADR-002 and
  `specs/001-user-authentication/research.md` R8).

## 9. API Standards

- Use RESTful API conventions.
- Use appropriate HTTP methods and status codes.
- Maintain consistent request and response formats.
- Validate request data.
- Document API contracts using OpenAPI.
- Apply API versioning when required.
- Return every error response as RFC 9457
  Problem Details (`application/problem+json`),
  using Spring's `ProblemDetail` support and one
  shared exception handler. Validation errors add
  an `errors` array of `{field, message}` entries.
- Business modules signal API errors by throwing
  exceptions that extend the shared `ApiException`
  base type (in the `common.error` package), which
  carries the HTTP status, title and detail. The
  shared exception handler handles `ApiException`
  and never references feature-module classes, so
  shared code never depends on business modules.

## 10. Database Standards

- PostgreSQL shall be the primary database.
- Use relational constraints and indexes
  where appropriate.
- Use database migration tooling: Flyway
  versioned migrations, kept under source control.
- Access the database through Spring Data JPA
  repositories in the backend persistence layer.
- Apply transactions to critical operations.
- Avoid direct database access from the frontend.
- Avoid exposing internal database entities
  through API responses.

## 11. Testing Architecture

The application shall use multiple testing levels.

### Unit Testing
Validate individual business components.

### Integration Testing
Validate interactions between services,
repositories and external dependencies.

### End-to-End Testing
Validate complete customer workflows.

### Architecture Verification
Check that important architectural
boundaries and dependencies are respected.

## 12. Observability

The application shall support:

- Structured application logging.
- Error monitoring.
- Relevant application metrics.
- Request tracing where appropriate.
- Monitoring of critical business operations.

## 13. Architectural Constraints

- Frontend and backend responsibilities
  shall remain separated.
- Controllers shall not contain business logic.
- Business modules shall have clear boundaries.
- Database access shall be handled through
  the backend persistence layer.
- External services shall not be called
  directly from frontend components.
- New architectural patterns require review
  before adoption.

## 14. Future Architectural Decisions

The following decisions require detailed
planning before implementation:

- Authentication token strategy and lifecycle
  (decided: see ADR-002).
- Payment provider selection.
- AI provider and model selection.
- Caching strategy.
- Deployment architecture.
- Background job processing.
- Email provider selection.
- Production scaling strategy.

These decisions shall be documented through
Architecture Decision Records when appropriate.
