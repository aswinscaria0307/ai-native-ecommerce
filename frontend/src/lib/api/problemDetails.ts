// RFC 9457 Problem Details, the project-wide error structure (docs/architecture.md §9;
// contracts/auth-api.yaml → ProblemDetail). Route Handlers return errors in the same shape as
// the backend.

export interface FieldError {
  field: string;
  message: string;
}

export interface ProblemDetails {
  type: string;
  title: string;
  status: number;
  detail?: string;
  errors?: FieldError[];
}

export const PROBLEM_CONTENT_TYPE = "application/problem+json";

/** A Problem Details response. `extraHeaders` may add headers such as Set-Cookie. */
export function problemResponse(problem: ProblemDetails, extraHeaders?: HeadersInit): Response {
  const headers = new Headers(extraHeaders);
  headers.set("Content-Type", PROBLEM_CONTENT_TYPE);
  headers.set("Cache-Control", "no-store");
  return new Response(JSON.stringify(problem), { status: problem.status, headers });
}

/** Shorthand for a problem with `type: "about:blank"`. */
export function problem(status: number, title: string, detail: string): ProblemDetails {
  return { type: "about:blank", title, status, detail };
}
