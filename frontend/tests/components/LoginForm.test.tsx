// LoginForm client component (tasks.md T053, T059; plan.md → Testing Approach → Frontend unit).
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LoginForm } from "@/components/auth/LoginForm";

const router = { replace: vi.fn(), refresh: vi.fn(), push: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router }));

const fetchMock = vi.fn<typeof fetch>();

function problem(status: number, detail: string): Response {
  return new Response(JSON.stringify({ type: "about:blank", title: "x", status, detail }), {
    status,
    headers: { "Content-Type": "application/problem+json" },
  });
}

function fillIn(email: string, password: string) {
  fireEvent.change(screen.getByLabelText("Email"), { target: { value: email } });
  fireEvent.change(screen.getByLabelText("Password"), { target: { value: password } });
}

function submit() {
  fireEvent.click(screen.getByRole("button", { name: "Log in" }));
}

describe("LoginForm", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    router.replace.mockReset();
    router.refresh.mockReset();
    render(<LoginForm />);
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  describe("validation", () => {
    it("asks for an email address and a password when both are empty, without posting", async () => {
      submit();

      expect(await screen.findByText("Enter your email address.")).toBeInTheDocument();
      expect(screen.getByText("Enter your password.")).toBeInTheDocument();
      expect(fetchMock).not.toHaveBeenCalled();
    });

    it("treats an email of only spaces as empty", async () => {
      fillIn("   ", "pw");
      submit();

      expect(await screen.findByText("Enter your email address.")).toBeInTheDocument();
      expect(fetchMock).not.toHaveBeenCalled();
    });

    it("rejects a malformed email address", async () => {
      fillIn("jane.shop.com", "pw");
      submit();

      expect(await screen.findByText("Enter a valid email address.")).toBeInTheDocument();
      expect(fetchMock).not.toHaveBeenCalled();
    });

    it("rejects an email address longer than 254 characters", async () => {
      fillIn(`${"a".repeat(246)}@shop.com`, "pw");
      submit();

      expect(await screen.findByText("Enter a valid email address.")).toBeInTheDocument();
      expect(fetchMock).not.toHaveBeenCalled();
    });

    it("rejects a password longer than 256 characters", async () => {
      fillIn("jane@shop.com", "p".repeat(257));
      submit();

      expect(await screen.findByText("Password must be at most 256 characters.")).toBeInTheDocument();
      expect(fetchMock).not.toHaveBeenCalled();
    });

    it("marks invalid fields for assistive technology", async () => {
      submit();

      await screen.findByText("Enter your email address.");
      expect(screen.getByLabelText("Email")).toHaveAttribute("aria-invalid", "true");
      expect(screen.getByLabelText("Password")).toHaveAttribute("aria-invalid", "true");
    });
  });

  describe("submission", () => {
    it("posts JSON to /api/auth/login with the trimmed email and the password unchanged", async () => {
      fetchMock.mockResolvedValue(
        new Response(JSON.stringify({ role: "CUSTOMER", expiresAt: "2026-12-08T18:00:00Z" }), { status: 200 }),
      );

      fillIn("  jane@shop.com ", "  pass word ");
      submit();

      await waitFor(() => expect(fetchMock).toHaveBeenCalledOnce());
      const [url, init] = fetchMock.mock.calls[0];
      expect(url).toBe("/api/auth/login");
      expect(init?.method).toBe("POST");
      expect(new Headers(init?.headers).get("content-type")).toBe("application/json");
      expect(JSON.parse(init?.body as string)).toEqual({ email: "jane@shop.com", password: "  pass word " });
    });

    it("goes to the home page after a successful login", async () => {
      fetchMock.mockResolvedValue(
        new Response(JSON.stringify({ role: "CUSTOMER", expiresAt: "2026-12-08T18:00:00Z" }), { status: 200 }),
      );

      fillIn("jane@shop.com", "pw");
      submit();

      await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/"));
      expect(router.refresh).toHaveBeenCalled();
    });

    it("shows the generic failure message for 401", async () => {
      fetchMock.mockResolvedValue(problem(401, "Invalid email or password."));

      fillIn("jane@shop.com", "wrong");
      submit();

      expect(await screen.findByRole("alert")).toHaveTextContent("Invalid email or password.");
      expect(router.replace).not.toHaveBeenCalled();
    });

    it("shows the too-many-attempts message for 429", async () => {
      fetchMock.mockResolvedValue(problem(429, "Too many attempts. Please try again later."));

      fillIn("jane@shop.com", "wrong");
      submit();

      expect(await screen.findByRole("alert")).toHaveTextContent("Too many attempts. Please try again later.");
    });

    it("shows a check-your-input message for 400", async () => {
      fetchMock.mockResolvedValue(problem(400, "Validation failed."));

      fillIn("jane@shop.com", "pw");
      submit();

      expect(await screen.findByRole("alert")).toHaveTextContent("Check your email and password and try again.");
    });

    it.each([
      ["a 502 response", () => fetchMock.mockResolvedValue(problem(502, "x"))],
      ["a network error", () => fetchMock.mockRejectedValue(new TypeError("Failed to fetch"))],
    ])("shows a generic error for %s", async (_case, arrange) => {
      arrange();

      fillIn("jane@shop.com", "pw");
      submit();

      expect(await screen.findByRole("alert")).toHaveTextContent("Something went wrong. Please try again.");
    });

    it("disables the button while the request is in flight", async () => {
      let resolve!: (response: Response) => void;
      fetchMock.mockReturnValue(new Promise((r) => (resolve = r)));

      fillIn("jane@shop.com", "pw");
      submit();

      await waitFor(() => expect(screen.getByRole("button", { name: /Logging in/ })).toBeDisabled());
      resolve(problem(401, "x"));
      await waitFor(() => expect(screen.getByRole("button", { name: "Log in" })).toBeEnabled());
    });

    it("keeps the password out of the page", async () => {
      fetchMock.mockResolvedValue(problem(401, "Invalid email or password."));

      fillIn("jane@shop.com", "s3cret-value");
      submit();

      await screen.findByRole("alert");
      expect(document.body.textContent).not.toContain("s3cret-value");
      expect(screen.getByLabelText("Password")).toHaveAttribute("type", "password");
    });
  });
});
