// @vitest-environment node
//
// Server-only backend client (tasks.md T056; plan.md → Deviation: X-Forwarded-For handling).
// fetch is mocked; the real backend is exercised by the end-to-end test (T058).
import { readFileSync } from "node:fs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { BackendUnavailableError, login, logout } from "@/lib/api/backendClient";

const BACKEND = "http://backend.test/api/v1";
const fetchMock = vi.fn<typeof fetch>();

function json(status: number, body: unknown, contentType = "application/json"): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": contentType } });
}

describe("backendClient", () => {
  // Importing "server-only" makes the Next.js build fail if a client component imports this
  // module (plan.md → Approval Record #17). Vitest aliases it to an empty module
  // (vitest.config.ts), so the declaration itself is checked here.
  it("is marked server-only", () => {
    const source = readFileSync(new URL("../../src/lib/api/backendClient.ts", import.meta.url), "utf8");

    expect(source).toMatch(/^import "server-only";$/m);
  });

  beforeEach(() => {
    vi.stubEnv("BACKEND_API_URL", `${BACKEND}/`);
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.unstubAllEnvs();
  });

  describe("login", () => {
    it("posts the credentials as JSON and forwards X-Forwarded-For unchanged", async () => {
      fetchMock.mockResolvedValue(
        json(200, { token: "tok", tokenType: "Bearer", expiresAt: "2026-12-08T18:00:00Z", role: "ADMIN" }),
      );

      const outcome = await login("jane@shop.com", "pw", { forwardedFor: "203.0.113.7, 10.0.0.1" });

      expect(outcome).toEqual({ kind: "success", token: "tok", expiresAt: "2026-12-08T18:00:00Z", role: "ADMIN" });
      const [url, init] = fetchMock.mock.calls[0];
      expect(url).toBe(`${BACKEND}/auth/login`);
      expect(init?.method).toBe("POST");
      expect(init?.cache).toBe("no-store");
      expect(JSON.parse(init?.body as string)).toEqual({ email: "jane@shop.com", password: "pw" });
      const headers = new Headers(init?.headers);
      expect(headers.get("content-type")).toBe("application/json");
      expect(headers.get("x-forwarded-for")).toBe("203.0.113.7, 10.0.0.1");
    });

    it("sends no X-Forwarded-For when the incoming request had none", async () => {
      fetchMock.mockResolvedValue(
        json(200, { token: "tok", tokenType: "Bearer", expiresAt: "2026-12-08T18:00:00Z", role: "CUSTOMER" }),
      );

      await login("jane@shop.com", "pw", { forwardedFor: null });

      expect(new Headers(fetchMock.mock.calls[0][1]?.headers).has("x-forwarded-for")).toBe(false);
    });

    it("maps 401 and 429 to outcomes", async () => {
      fetchMock.mockResolvedValueOnce(json(401, { status: 401 }, "application/problem+json"));
      fetchMock.mockResolvedValueOnce(json(429, { status: 429 }, "application/problem+json"));

      expect(await login("a@b.co", "x", { forwardedFor: null })).toEqual({ kind: "invalid-credentials" });
      expect(await login("a@b.co", "x", { forwardedFor: null })).toEqual({ kind: "rate-limited" });
    });

    it("returns a 400 validation problem with only the Problem Details fields", async () => {
      fetchMock.mockResolvedValue(
        json(
          400,
          {
            type: "about:blank",
            title: "Bad Request",
            status: 400,
            detail: "Validation failed.",
            instance: "/api/v1/auth/login",
            errors: [{ field: "email", message: "must be a well-formed email address" }],
          },
          "application/problem+json",
        ),
      );

      expect(await login("nope", "x", { forwardedFor: null })).toEqual({
        kind: "invalid-request",
        problem: {
          type: "about:blank",
          title: "Bad Request",
          status: 400,
          detail: "Validation failed.",
          errors: [{ field: "email", message: "must be a well-formed email address" }],
        },
      });
    });

    it("throws BackendUnavailableError on a network error or an unexpected status", async () => {
      fetchMock.mockRejectedValueOnce(new TypeError("fetch failed"));
      fetchMock.mockResolvedValueOnce(json(500, {}));

      await expect(login("a@b.co", "x", { forwardedFor: null })).rejects.toBeInstanceOf(BackendUnavailableError);
      await expect(login("a@b.co", "x", { forwardedFor: null })).rejects.toBeInstanceOf(BackendUnavailableError);
    });

    it("throws BackendUnavailableError when BACKEND_API_URL is not configured", async () => {
      vi.stubEnv("BACKEND_API_URL", "");

      await expect(login("a@b.co", "x", { forwardedFor: null })).rejects.toThrow(/BACKEND_API_URL/);
      expect(fetchMock).not.toHaveBeenCalled();
    });
  });

  describe("logout", () => {
    it("sends the token as a Bearer header and forwards X-Forwarded-For unchanged", async () => {
      fetchMock.mockResolvedValue(new Response(null, { status: 204 }));

      expect(await logout("tok", { forwardedFor: "203.0.113.7" })).toBe("logged-out");

      const [url, init] = fetchMock.mock.calls[0];
      expect(url).toBe(`${BACKEND}/auth/logout`);
      expect(init?.method).toBe("POST");
      const headers = new Headers(init?.headers);
      expect(headers.get("authorization")).toBe("Bearer tok");
      expect(headers.get("x-forwarded-for")).toBe("203.0.113.7");
    });

    it("maps 401 to unauthorized", async () => {
      fetchMock.mockResolvedValue(json(401, { status: 401 }, "application/problem+json"));

      expect(await logout("tok", { forwardedFor: null })).toBe("unauthorized");
    });

    it("throws BackendUnavailableError on an unexpected status", async () => {
      fetchMock.mockResolvedValue(new Response(null, { status: 503 }));

      await expect(logout("tok", { forwardedFor: null })).rejects.toBeInstanceOf(BackendUnavailableError);
    });
  });
});
