"use client";

// Login form (spec US4; tasks.md T059). Posts JSON to the Next.js Route Handler, which keeps the
// token in an HttpOnly cookie; this component never sees the token. Server responses are shown
// as generic messages only.
import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";

interface FieldErrors {
  email?: string;
  password?: string;
}

// Matches the backend rules loosely (contracts/auth-api.yaml → LoginRequest): the backend has
// the final say, so this only catches obvious mistakes.
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+$/;
const MAX_EMAIL_LENGTH = 254;
const MAX_PASSWORD_LENGTH = 256;

const MESSAGES: Record<number, string> = {
  400: "Check your email and password and try again.",
  401: "Invalid email or password.",
  429: "Too many attempts. Please try again later.",
};
const GENERIC_ERROR = "Something went wrong. Please try again.";

function validate(email: string, password: string): FieldErrors {
  const errors: FieldErrors = {};
  if (email === "") {
    errors.email = "Enter your email address.";
  } else if (email.length > MAX_EMAIL_LENGTH || !EMAIL_PATTERN.test(email)) {
    errors.email = "Enter a valid email address.";
  }
  if (password === "") {
    errors.password = "Enter your password.";
  } else if (password.length > MAX_PASSWORD_LENGTH) {
    errors.password = `Password must be at most ${MAX_PASSWORD_LENGTH} characters.`;
  }
  return errors;
}

export function LoginForm({ redirectTo = "/" }: { redirectTo?: string }) {
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFormError(null);

    const trimmedEmail = email.trim();
    const errors = validate(trimmedEmail, password);
    setFieldErrors(errors);
    if (errors.email || errors.password) {
      return;
    }

    setSubmitting(true);
    try {
      const response = await fetch("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        // The password is sent exactly as typed (never trimmed).
        body: JSON.stringify({ email: trimmedEmail, password }),
      });
      if (response.ok) {
        router.replace(redirectTo);
        router.refresh();
        return;
      }
      setFormError(MESSAGES[response.status] ?? GENERIC_ERROR);
    } catch {
      setFormError(GENERIC_ERROR);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form noValidate onSubmit={handleSubmit} className="flex w-full max-w-sm flex-col gap-4">
      {formError && (
        <p role="alert" className="rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {formError}
        </p>
      )}

      <div className="flex flex-col gap-1">
        <label htmlFor="login-email" className="text-sm font-medium">
          Email
        </label>
        <input
          id="login-email"
          name="email"
          type="email"
          autoComplete="username"
          value={email}
          onChange={(event) => setEmail(event.target.value)}
          aria-invalid={fieldErrors.email ? true : undefined}
          aria-describedby={fieldErrors.email ? "login-email-error" : undefined}
          className="rounded-md border border-gray-300 px-3 py-2 focus:border-gray-900 focus:outline-none aria-invalid:border-red-500"
        />
        {fieldErrors.email && (
          <p id="login-email-error" className="text-sm text-red-700">
            {fieldErrors.email}
          </p>
        )}
      </div>

      <div className="flex flex-col gap-1">
        <label htmlFor="login-password" className="text-sm font-medium">
          Password
        </label>
        <input
          id="login-password"
          name="password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          aria-invalid={fieldErrors.password ? true : undefined}
          aria-describedby={fieldErrors.password ? "login-password-error" : undefined}
          className="rounded-md border border-gray-300 px-3 py-2 focus:border-gray-900 focus:outline-none aria-invalid:border-red-500"
        />
        {fieldErrors.password && (
          <p id="login-password-error" className="text-sm text-red-700">
            {fieldErrors.password}
          </p>
        )}
      </div>

      <button
        type="submit"
        disabled={submitting}
        className="rounded-md bg-gray-900 px-4 py-2 font-medium text-white hover:bg-gray-700 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {submitting ? "Logging in…" : "Log in"}
      </button>
    </form>
  );
}
