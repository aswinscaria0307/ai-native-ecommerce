// Home page (spec US4; tasks.md T060). A server component that only checks whether the
// __Host-session cookie exists. It does not ask the backend whether the session is valid, so the
// label says "session cookie present", never "logged in".
import { cookies } from "next/headers";
import Link from "next/link";
import { LogoutButton } from "@/components/auth/LogoutButton";
import { SESSION_COOKIE_NAME } from "@/lib/security/sessionCookie";

export default async function HomePage() {
  const hasSessionCookie = Boolean((await cookies()).get(SESSION_COOKIE_NAME)?.value);

  return (
    <main className="flex min-h-screen flex-col items-center justify-center gap-6 px-4">
      <h1 className="text-2xl font-semibold">AI-Native E-Commerce</h1>
      {hasSessionCookie ? (
        <>
          <p className="text-gray-700">Session cookie present</p>
          <LogoutButton />
        </>
      ) : (
        <>
          <p className="text-gray-700">No session cookie</p>
          <Link href="/login" className="rounded-md bg-gray-900 px-4 py-2 font-medium text-white hover:bg-gray-700">
            Log in
          </Link>
        </>
      )}
    </main>
  );
}
