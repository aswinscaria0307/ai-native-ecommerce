// LogoutButton client component (tasks.md T059).
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogoutButton } from "@/components/auth/LogoutButton";

const router = { replace: vi.fn(), refresh: vi.fn(), push: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router }));

const fetchMock = vi.fn<typeof fetch>();

describe("LogoutButton", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    router.refresh.mockReset();
    render(<LogoutButton />);
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("posts JSON to /api/auth/logout and refreshes the page", async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }));

    fireEvent.click(screen.getByRole("button", { name: "Log out" }));

    await waitFor(() => expect(router.refresh).toHaveBeenCalled());
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("/api/auth/logout");
    expect(init?.method).toBe("POST");
    expect(new Headers(init?.headers).get("content-type")).toBe("application/json");
  });

  it("refreshes the page even when logout fails, because the cookie is cleared anyway", async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 502 }));

    fireEvent.click(screen.getByRole("button", { name: "Log out" }));

    await waitFor(() => expect(router.refresh).toHaveBeenCalled());
  });

  it("shows an error when the request cannot be sent", async () => {
    fetchMock.mockRejectedValue(new TypeError("Failed to fetch"));

    fireEvent.click(screen.getByRole("button", { name: "Log out" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Could not log out. Please try again.");
    expect(router.refresh).not.toHaveBeenCalled();
  });
});
