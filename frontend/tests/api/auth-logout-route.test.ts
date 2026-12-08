// @vitest-environment node
//
// POST /api/auth/logout Route Handler (plan.md → Request Flows → Frontend Route Handlers;
// quickstart.md A22, A23; tasks.md T052). The backend client is mocked.
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { BackendUnavailableError, logout } from "@/lib/api/backendClient";
import { POST } from "@/app/api/auth/logout/route";

vi.mock("@/lib/api/backendClient", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/api/backendClient")>()),
  login: vi.fn(),
  logout: vi.fn(),
}));

const APP_ORIGIN = "http://localhost:3000";
const TOKEN = "dGhpcyBpcyBhIHRlc3QgdG9rZW4gb2YgNDMgY2hhcnM";
const CLEARED = "__Host-session=; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=0";

const logoutMock = vi.mocked(logout);

function logoutRequest(headers: Record<string, string> = {}): Request {
  return new Request(`${APP_ORIGIN}/api/auth/logout`, {
    method: "POST",
    headers: {
      Origin: APP_ORIGIN,
      "Content-Type": "application/json",
      Cookie: `theme=dark; __Host-session=${TOKEN}; other=1`,
      ...headers,
    },
    body: "{}",
  });
}

describe("POST /api/auth/logout", () => {
  beforeEach(() => {
    vi.stubEnv("APP_ORIGIN", APP_ORIGIN);
    logoutMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it("revokes the session with the cookie's token as the Bearer token and clears the cookie", async () => {
    logoutMock.mockResolvedValue("logged-out");

    const response = await POST(logoutRequest({ "X-Forwarded-For": "203.0.113.7" }));

    expect(logoutMock).toHaveBeenCalledExactlyOnceWith(TOKEN, { forwardedFor: "203.0.113.7" });
    expect(response.status).toBe(204);
    expect(response.headers.getSetCookie()).toEqual([CLEARED]);
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("clears the cookie even when the backend returns 401", async () => {
    logoutMock.mockResolvedValue("unauthorized");

    const response = await POST(logoutRequest());

    expect(response.status).toBe(204);
    expect(response.headers.getSetCookie()).toEqual([CLEARED]);
  });

  it("clears the cookie and reports 502 when the backend cannot be reached", async () => {
    logoutMock.mockRejectedValue(new BackendUnavailableError("connection refused"));

    const response = await POST(logoutRequest());

    expect(response.status).toBe(502);
    expect(response.headers.get("content-type")).toBe("application/problem+json");
    expect(response.headers.getSetCookie()).toEqual([CLEARED]);
  });

  it("clears the cookie without calling the backend when there is no session cookie", async () => {
    const response = await POST(logoutRequest({ Cookie: "theme=dark" }));

    expect(logoutMock).not.toHaveBeenCalled();
    expect(response.status).toBe(204);
    expect(response.headers.getSetCookie()).toEqual([CLEARED]);
  });

  it("never puts the token in the response body", async () => {
    logoutMock.mockResolvedValue("logged-out");

    const response = await POST(logoutRequest());

    expect(await response.text()).not.toContain(TOKEN);
  });

  it("A22: runs the CSRF guard first: a foreign Origin gets 403, the backend is not called and the cookie is kept", async () => {
    const response = await POST(logoutRequest({ Origin: "https://evil.example" }));

    expect(response.status).toBe(403);
    expect(logoutMock).not.toHaveBeenCalled();
    expect(response.headers.getSetCookie()).toEqual([]);
  });

  it("A23: a form-encoded body gets 415, the backend is not called and the cookie is kept", async () => {
    const response = await POST(logoutRequest({ "Content-Type": "application/x-www-form-urlencoded" }));

    expect(response.status).toBe(415);
    expect(logoutMock).not.toHaveBeenCalled();
    expect(response.headers.getSetCookie()).toEqual([]);
  });
});
