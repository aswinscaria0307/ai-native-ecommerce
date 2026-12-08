// @vitest-environment node
//
// POST /api/auth/login Route Handler (plan.md → Request Flows → Frontend Route Handlers;
// quickstart.md A21–A23; tasks.md T052). The backend client is mocked.
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { BackendUnavailableError, login } from "@/lib/api/backendClient";
import { POST } from "@/app/api/auth/login/route";

vi.mock("@/lib/api/backendClient", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/api/backendClient")>()),
  login: vi.fn(),
  logout: vi.fn(),
}));

const APP_ORIGIN = "http://localhost:3000";
const NOW = new Date("2026-12-08T10:00:00Z");
const TOKEN = "dGhpcyBpcyBhIHRlc3QgdG9rZW4gb2YgNDMgY2hhcnM";
const EXPIRES_AT = "2026-12-08T18:00:00Z";

const loginMock = vi.mocked(login);

function loginRequest(
  body: string = JSON.stringify({ email: "jane@shop.com", password: "correct horse" }),
  headers: Record<string, string> = {},
): Request {
  return new Request(`${APP_ORIGIN}/api/auth/login`, {
    method: "POST",
    headers: { Origin: APP_ORIGIN, "Content-Type": "application/json", ...headers },
    body,
  });
}

function succeed() {
  loginMock.mockResolvedValue({ kind: "success", token: TOKEN, expiresAt: EXPIRES_AT, role: "CUSTOMER" });
}

describe("POST /api/auth/login", () => {
  beforeEach(() => {
    vi.stubEnv("APP_ORIGIN", APP_ORIGIN);
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(NOW);
    loginMock.mockReset();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllEnvs();
  });

  describe("success", () => {
    it("A21: sets the __Host-session cookie with every required attribute and Max-Age from expiresAt", async () => {
      succeed();

      const response = await POST(loginRequest());

      expect(response.status).toBe(200);
      expect(response.headers.getSetCookie()).toEqual([
        `__Host-session=${TOKEN}; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=28800`,
      ]);
    });

    it("returns only the role and expiry, never the token", async () => {
      succeed();

      const response = await POST(loginRequest());
      const text = await response.text();

      expect(JSON.parse(text)).toEqual({ role: "CUSTOMER", expiresAt: EXPIRES_AT });
      expect(text).not.toContain(TOKEN);
      expect(response.headers.get("cache-control")).toBe("no-store");
    });

    it("passes the email, the password and the incoming X-Forwarded-For chain unchanged to the backend", async () => {
      succeed();

      await POST(
        loginRequest(JSON.stringify({ email: " Jane@Shop.com ", password: "  spaced  " }), {
          "X-Forwarded-For": "203.0.113.7, 10.0.0.1",
        }),
      );

      expect(loginMock).toHaveBeenCalledExactlyOnceWith(" Jane@Shop.com ", "  spaced  ", {
        forwardedFor: "203.0.113.7, 10.0.0.1",
      });
    });

    it("forwards no X-Forwarded-For when the request has none", async () => {
      succeed();

      await POST(loginRequest());

      expect(loginMock).toHaveBeenCalledWith("jane@shop.com", "correct horse", { forwardedFor: null });
    });
  });

  describe("backend failures", () => {
    it("passes a backend 401 through as the generic message, with no cookie", async () => {
      loginMock.mockResolvedValue({ kind: "invalid-credentials" });

      const response = await POST(loginRequest());

      expect(response.status).toBe(401);
      expect(response.headers.get("content-type")).toBe("application/problem+json");
      expect(await response.json()).toEqual({
        type: "about:blank",
        title: "Unauthorized",
        status: 401,
        detail: "Invalid email or password.",
      });
      expect(response.headers.getSetCookie()).toEqual([]);
    });

    it("passes a backend 429 through as the generic message, with no cookie and no Retry-After", async () => {
      loginMock.mockResolvedValue({ kind: "rate-limited" });

      const response = await POST(loginRequest());

      expect(response.status).toBe(429);
      expect(await response.json()).toEqual({
        type: "about:blank",
        title: "Too Many Requests",
        status: 429,
        detail: "Too many attempts. Please try again later.",
      });
      expect(response.headers.get("retry-after")).toBeNull();
      expect(response.headers.getSetCookie()).toEqual([]);
    });

    it("passes a backend 400 validation problem through", async () => {
      const problem = {
        type: "about:blank",
        title: "Bad Request",
        status: 400,
        detail: "Validation failed.",
        errors: [{ field: "email", message: "must be a well-formed email address" }],
      };
      loginMock.mockResolvedValue({ kind: "invalid-request", problem });

      const response = await POST(loginRequest(JSON.stringify({ email: "nope", password: "x" })));

      expect(response.status).toBe(400);
      expect(response.headers.get("content-type")).toBe("application/problem+json");
      expect(await response.json()).toEqual(problem);
    });

    it("returns 502 with no cookie when the backend cannot be reached", async () => {
      loginMock.mockRejectedValue(new BackendUnavailableError("connection refused"));

      const response = await POST(loginRequest());

      expect(response.status).toBe(502);
      expect(await response.json()).toMatchObject({ title: "Bad Gateway", status: 502 });
      expect(response.headers.getSetCookie()).toEqual([]);
    });
  });

  describe("request checks", () => {
    it("A22: runs the CSRF guard before the backend is called (foreign Origin → 403)", async () => {
      const response = await POST(loginRequest(undefined, { Origin: "https://evil.example" }));

      expect(response.status).toBe(403);
      expect(loginMock).not.toHaveBeenCalled();
    });

    it("A22: rejects a request with no Origin or Referer before calling the backend", async () => {
      const request = new Request(`${APP_ORIGIN}/api/auth/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: "{}",
      });

      const response = await POST(request);

      expect(response.status).toBe(403);
      expect(loginMock).not.toHaveBeenCalled();
    });

    it("A23: rejects a form-encoded body with 415 before calling the backend", async () => {
      const response = await POST(
        loginRequest("email=jane%40shop.com&password=x", { "Content-Type": "application/x-www-form-urlencoded" }),
      );

      expect(response.status).toBe(415);
      expect(loginMock).not.toHaveBeenCalled();
    });

    it.each([
      ["malformed JSON", "{not json"],
      ["a JSON array", "[]"],
      ["a missing password", JSON.stringify({ email: "jane@shop.com" })],
      ["a non-string email", JSON.stringify({ email: 42, password: "x" })],
    ])("rejects %s with 400 Problem Details without calling the backend", async (_case, body) => {
      const response = await POST(loginRequest(body));

      expect(response.status).toBe(400);
      expect(response.headers.get("content-type")).toBe("application/problem+json");
      expect(response.headers.get("cache-control")).toBe("no-store");
      expect(await response.json()).toEqual({
        type: "about:blank",
        title: "Bad Request",
        status: 400,
        detail: "The request body must be a JSON object with an email and a password.",
      });
      expect(loginMock).not.toHaveBeenCalled();
    });
  });
});
