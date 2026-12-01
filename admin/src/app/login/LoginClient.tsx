"use client";

import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { Flame, LogOut, ShieldAlert } from "lucide-react";
import { ErrorBanner } from "@/components/ErrorBanner";
import { mapSupabaseError } from "@/lib/errors";
import { isAdminProfile } from "@/lib/orders";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type { ProfileRow } from "@/lib/types";

export interface ForbiddenAccountInfo {
  email: string | null;
  role: string | null;
  isActive: boolean;
}

interface LoginClientProps {
  initialForbidden: ForbiddenAccountInfo | null;
}

export function LoginClient({ initialForbidden }: LoginClientProps) {
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [signingOut, setSigningOut] = useState(false);
  const [forbidden, setForbidden] = useState<ForbiddenAccountInfo | null>(
    initialForbidden,
  );

  async function handleSignOut() {
    setSigningOut(true);
    setError(null);
    try {
      const supabase = createBrowserSupabaseClient();
      await supabase.auth.signOut();
      setForbidden(null);
      router.refresh();
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setSigningOut(false);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !password) {
      setError("Enter both your email address and password.");
      return;
    }

    setSubmitting(true);
    try {
      const supabase = createBrowserSupabaseClient();
      const { data, error: signInError } =
        await supabase.auth.signInWithPassword({
          email: trimmedEmail,
          password,
        });

      if (signInError || !data.user) {
        setError(mapSupabaseError(signInError ?? new Error("Sign-in failed.")));
        return;
      }

      const { data: profile, error: profileError } = await supabase
        .from("profiles")
        .select("*")
        .eq("id", data.user.id)
        .maybeSingle<ProfileRow>();

      if (profileError) {
        setError(mapSupabaseError(profileError));
        return;
      }

      if (!profile || !isAdminProfile(profile)) {
        setForbidden({
          email: data.user.email ?? trimmedEmail,
          role: profile?.role ?? null,
          isActive: profile?.is_active ?? false,
        });
        return;
      }

      router.replace("/");
      router.refresh();
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-cream px-4 py-12">
      <div className="w-full max-w-md rounded-2xl border border-cream-variant bg-surface p-8 shadow-sm">
        <div className="mb-6 flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-ember text-white shadow-sm">
            <Flame className="h-6 w-6" />
          </div>
          <div>
            <h1 className="text-xl font-bold tracking-tight text-ink">
              ChowDash Admin
            </h1>
            <p className="text-xs text-muted-ink">
              Academic City Campus Operations Console
            </p>
          </div>
        </div>

        {forbidden ? (
          <div className="space-y-4">
            <div className="rounded-xl border border-danger/25 bg-danger/10 p-4">
              <div className="flex items-start gap-3">
                <ShieldAlert className="mt-0.5 h-5 w-5 shrink-0 text-danger" />
                <div className="space-y-1 text-sm">
                  <h2 className="font-bold text-danger">
                    Admin access required
                  </h2>
                  <p className="text-ink/90">
                    {forbidden.role === "admin" && !forbidden.isActive
                      ? "Your admin account is currently suspended. Contact another active administrator to restore access."
                      : "This account does not have active administrator permissions to access the ChowDash operations console."}
                  </p>
                  {forbidden.email ? (
                    <p className="pt-1 text-xs text-muted-ink">
                      Signed in as <span className="font-semibold">{forbidden.email}</span>
                      {forbidden.role ? ` (${forbidden.role})` : ""}
                    </p>
                  ) : null}
                </div>
              </div>
            </div>

            <ErrorBanner message={error} onDismiss={() => setError(null)} />

            <button
              type="button"
              onClick={handleSignOut}
              disabled={signingOut}
              className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-ember px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-ember-dark disabled:opacity-50"
            >
              <LogOut className="h-4 w-4" />
              {signingOut ? "Signing out..." : "Sign Out"}
            </button>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <ErrorBanner message={error} onDismiss={() => setError(null)} />

            <div>
              <label
                htmlFor="admin-email"
                className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
              >
                Email
              </label>
              <input
                id="admin-email"
                type="email"
                autoComplete="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="ops@chowdash.app"
                className="w-full rounded-xl border border-cream-variant bg-cream/40 px-3.5 py-2.5 text-sm text-ink placeholder:text-muted-ink/60 focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>

            <div>
              <label
                htmlFor="admin-password"
                className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
              >
                Password
              </label>
              <input
                id="admin-password"
                type="password"
                autoComplete="current-password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                className="w-full rounded-xl border border-cream-variant bg-cream/40 px-3.5 py-2.5 text-sm text-ink placeholder:text-muted-ink/60 focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="w-full rounded-xl bg-ember px-4 py-2.5 text-sm font-semibold text-white shadow-sm transition-colors hover:bg-ember-dark disabled:opacity-50"
            >
              {submitting ? "Signing in..." : "Sign In"}
            </button>
          </form>
        )}
      </div>
    </div>
  );
}
