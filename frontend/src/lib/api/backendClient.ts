// Server-only client for the backend auth API (contracts/auth-api.yaml; tasks.md T056).
//
// Only Route Handlers and Server Components may import this module; never import it from a
// client component. Two guards (plan.md → Approval Record #17): the "server-only" import makes the
// Next.js build fail if a client component imports this module, and ESLint forbids importing it
// in src/components. BACKEND_API_URL has no NEXT_PUBLIC_ prefix, so it is never sent to the
// browser.
//
// X-Forwarded-For: the incoming chain is forwarded unchanged. The trusted edge proxy has already
// appended the browser's IP, and the backend walks the chain right to left past its trusted
// proxies (research.md R8; plan.md → Deviation: X-Forwarded-For handling). Next.js cannot see the
// TCP peer address, so it adds nothing itself.
import "server-only";
import type { FieldError, ProblemDetails } from "@/lib/api/problemDetails";

export type Role = "CUSTOMER" | "ADMIN";

export type LoginOutcome =
  | { kind: "success"; token: string; expiresAt: string; role: Role }
  | { kind: "invalid-credentials" }
  | { kind: "rate-limited" }
  | { kind: "invalid-request"; problem: ProblemDetails };

export type LogoutOutcome = "logged-out" | "unauthorized";

/** What is passed on from the browser's request to the backend. */
export interface ForwardingContext {
  /** The incoming `X-Forwarded-For` header, or `null` when there is none. */
  forwardedFor: string | null;
}

/** The backend could not be reached, or answered with something the contract does not allow. */
export class BackendUnavailableError extends Error {
  constructor(message: string, options?: ErrorOptions) {
    super(message, options);
    this.name = "BackendUnavailableError";
  }
}

export async function login(email: string, password: string, context: ForwardingContext): Promise<LoginOutcome> {
  const response = await send("/auth/login", context, {
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email, password }),
  });

  switch (response.status) {
    case 200:
      return { kind: "success", ...(await readLoginResponse(response)) };
    case 400:
      return { kind: "invalid-request", problem: await readValidationProblem(response) };
    case 401:
      return { kind: "invalid-credentials" };
    case 429:
      return { kind: "rate-limited" };
    default:
      throw new BackendUnavailableError(`Unexpected status ${response.status} from backend login.`);
  }
}

export async function logout(token: string, context: ForwardingContext): Promise<LogoutOutcome> {
  const response = await send("/auth/logout", context, {
    headers: { Authorization: `Bearer ${token}` },
  });

  switch (response.status) {
    case 204:
      return "logged-out";
    case 401:
      return "unauthorized";
    default:
      throw new BackendUnavailableError(`Unexpected status ${response.status} from backend logout.`);
  }
}

async function send(
  path: string,
  context: ForwardingContext,
  init: { headers: Record<string, string>; body?: string },
): Promise<Response> {
  const baseUrl = process.env.BACKEND_API_URL;
  if (!baseUrl) {
    throw new BackendUnavailableError("BACKEND_API_URL is not configured.");
  }

  const headers = new Headers(init.headers);
  headers.set("Accept", "application/json, application/problem+json");
  if (context.forwardedFor !== null) {
    headers.set("X-Forwarded-For", context.forwardedFor);
  }

  try {
    return await fetch(`${baseUrl.replace(/\/+$/, "")}${path}`, {
      method: "POST",
      headers,
      body: init.body,
      cache: "no-store",
      redirect: "error",
    });
  } catch (error) {
    throw new BackendUnavailableError("The backend could not be reached.", { cause: error });
  }
}

async function readJson(response: Response): Promise<Record<string, unknown>> {
  try {
    const body: unknown = await response.json();
    if (typeof body === "object" && body !== null && !Array.isArray(body)) {
      return body as Record<string, unknown>;
    }
  } catch {
    // Falls through to the error below.
  }
  throw new BackendUnavailableError(`The backend sent an unreadable ${response.status} body.`);
}

async function readLoginResponse(response: Response): Promise<{ token: string; expiresAt: string; role: Role }> {
  const { token, expiresAt, role } = await readJson(response);
  if (
    typeof token !== "string" ||
    typeof expiresAt !== "string" ||
    (role !== "CUSTOMER" && role !== "ADMIN")
  ) {
    throw new BackendUnavailableError("The backend login response does not match the contract.");
  }
  return { token, expiresAt, role };
}

/** Keeps only the Problem Details fields, so nothing else from the backend reaches the browser. */
async function readValidationProblem(response: Response): Promise<ProblemDetails> {
  const body = await readJson(response);
  const problem: ProblemDetails = {
    type: typeof body.type === "string" ? body.type : "about:blank",
    title: typeof body.title === "string" ? body.title : "Bad Request",
    status: 400,
  };
  if (typeof body.detail === "string") {
    problem.detail = body.detail;
  }
  if (Array.isArray(body.errors)) {
    problem.errors = body.errors.filter(isFieldError).map(({ field, message }) => ({ field, message }));
  }
  return problem;
}

function isFieldError(value: unknown): value is FieldError {
  return (
    typeof value === "object" &&
    value !== null &&
    typeof (value as FieldError).field === "string" &&
    typeof (value as FieldError).message === "string"
  );
}
