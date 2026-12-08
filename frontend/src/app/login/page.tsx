// Login page (spec US4; tasks.md T060). LoginForm goes to "/" after a successful login.
import type { Metadata } from "next";
import { LoginForm } from "@/components/auth/LoginForm";

export const metadata: Metadata = {
  title: "Log in · AI-Native E-Commerce",
};

export default function LoginPage() {
  return (
    <main className="flex min-h-screen flex-col items-center justify-center gap-6 px-4">
      <h1 className="text-2xl font-semibold">Log in</h1>
      <LoginForm redirectTo="/" />
    </main>
  );
}
