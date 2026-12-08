// @vitest-environment node
//
// __Host-session cookie helpers (research.md R3 → Session cookie attributes; tasks.md T055).
import { describe, expect, it } from "vitest";
import { clearSessionCookie, readSessionToken, sessionCookie } from "@/lib/security/sessionCookie";

const NOW = new Date("2026-12-08T10:00:00Z");

describe("sessionCookie", () => {
  it("sets every attribute, with Max-Age = whole seconds until expiresAt (never longer than the token)", () => {
    expect(sessionCookie("abc_DEF-123", "2026-12-08T17:59:59.900Z", NOW)).toBe(
      "__Host-session=abc_DEF-123; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=28799",
    );
  });

  it("uses Max-Age=0 when expiresAt has already passed", () => {
    expect(sessionCookie("abc", "2026-12-08T09:00:00Z", NOW)).toMatch(/; Max-Age=0$/);
  });

  it.each([
    ["a token with a separator", "abc; Domain=evil.example"],
    ["an empty token", ""],
  ])("rejects %s", (_case, token) => {
    expect(() => sessionCookie(token, "2026-12-08T18:00:00Z", NOW)).toThrow();
  });

  it("rejects an expiresAt that is not a date", () => {
    expect(() => sessionCookie("abc", "tomorrow", NOW)).toThrow();
  });

  it("clears the cookie with the same attributes and Max-Age=0", () => {
    expect(clearSessionCookie()).toBe("__Host-session=; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=0");
  });

  it.each([
    ["the only cookie", "__Host-session=tok", "tok"],
    ["among others", "a=1; __Host-session=tok; b=2", "tok"],
    ["absent", "a=1; session=tok", undefined],
    ["empty", "__Host-session=", undefined],
    ["no Cookie header", null, undefined],
  ])("reads the token when it is %s", (_case, header, expected) => {
    expect(readSessionToken(header)).toBe(expected);
  });
});
