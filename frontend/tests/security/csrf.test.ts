// @vitest-environment node
//
// CSRF guard for Route Handlers that change state (research.md R3; quickstart.md A22, A23;
// tasks.md T051).
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { checkCsrf } from "@/lib/security/csrf";

const APP_ORIGIN = "http://localhost:3000";
const URL = `${APP_ORIGIN}/api/auth/login`;

function post(headers: Record<string, string>): Request {
  return new Request(URL, { method: "POST", headers, body: "{}" });
}

async function expectProblem(response: Response | null, status: number, title: string) {
  expect(response).not.toBeNull();
  expect(response!.status).toBe(status);
  expect(response!.headers.get("content-type")).toBe("application/problem+json");
  expect(await response!.json()).toEqual({
    type: "about:blank",
    title,
    status,
    detail: expect.any(String),
  });
}

describe("checkCsrf", () => {
  beforeEach(() => {
    vi.stubEnv("APP_ORIGIN", APP_ORIGIN);
  });

  afterEach(() => {
    vi.unstubAllEnvs();
  });

  describe("Origin check", () => {
    it("allows a matching Origin", () => {
      expect(checkCsrf(post({ Origin: APP_ORIGIN, "Content-Type": "application/json" }))).toBeNull();
    });

    it("allows a matching Referer when Origin is missing", () => {
      const request = post({ Referer: `${APP_ORIGIN}/login?next=%2F`, "Content-Type": "application/json" });

      expect(checkCsrf(request)).toBeNull();
    });

    it("uses Origin, not Referer, when both are present", async () => {
      await expectProblem(
        checkCsrf(post({ Origin: "https://evil.example", Referer: `${APP_ORIGIN}/login`, "Content-Type": "application/json" })),
        403,
        "Forbidden",
      );
    });

    it("rejects a foreign Origin with 403", async () => {
      await expectProblem(
        checkCsrf(post({ Origin: "https://evil.example", "Content-Type": "application/json" })),
        403,
        "Forbidden",
      );
    });

    it("rejects a foreign Referer with no Origin with 403", async () => {
      await expectProblem(
        checkCsrf(post({ Referer: "https://evil.example/page", "Content-Type": "application/json" })),
        403,
        "Forbidden",
      );
    });

    it("rejects a request with neither Origin nor Referer with 403", async () => {
      await expectProblem(checkCsrf(post({ "Content-Type": "application/json" })), 403, "Forbidden");
    });

    it.each([
      ["a different scheme", "https://localhost:3000"],
      ["a different port", "http://localhost:3001"],
      ["a subdomain", "http://sub.localhost:3000"],
      ["a trailing slash", "http://localhost:3000/"],
      ["the opaque origin", "null"],
    ])("requires an exact match: rejects %s", async (_case, origin) => {
      await expectProblem(checkCsrf(post({ Origin: origin, "Content-Type": "application/json" })), 403, "Forbidden");
    });

    it("rejects a malformed Referer with 403", async () => {
      await expectProblem(checkCsrf(post({ Referer: "not a url", "Content-Type": "application/json" })), 403, "Forbidden");
    });

    it("checks the origin before the content type", async () => {
      await expectProblem(
        checkCsrf(post({ Origin: "https://evil.example", "Content-Type": "application/x-www-form-urlencoded" })),
        403,
        "Forbidden",
      );
    });

    it("fails closed when APP_ORIGIN is not configured", () => {
      vi.stubEnv("APP_ORIGIN", "");

      expect(() => checkCsrf(post({ Origin: APP_ORIGIN, "Content-Type": "application/json" }))).toThrow(/APP_ORIGIN/);
    });
  });

  describe("content type check", () => {
    it("allows application/json with a charset parameter", () => {
      const request = post({ Origin: APP_ORIGIN, "Content-Type": "application/json; charset=utf-8" });

      expect(checkCsrf(request)).toBeNull();
    });

    it.each([
      ["a form-encoded body", "application/x-www-form-urlencoded"],
      ["a multipart body", "multipart/form-data; boundary=x"],
      ["text/plain", "text/plain"],
      ["a JSON-like type", "application/json-patch+json"],
    ])("rejects %s with 415", async (_case, contentType) => {
      await expectProblem(
        checkCsrf(post({ Origin: APP_ORIGIN, "Content-Type": contentType })),
        415,
        "Unsupported Media Type",
      );
    });

    it("rejects a missing Content-Type with 415", async () => {
      const request = new Request(URL, { method: "POST", headers: { Origin: APP_ORIGIN } });

      await expectProblem(checkCsrf(request), 415, "Unsupported Media Type");
    });
  });
});
