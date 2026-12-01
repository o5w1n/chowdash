"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { LogOut, ShieldCheck } from "lucide-react";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";

interface TopBarProps {
  adminName: string;
  role: string;
}

export function TopBar({ adminName, role }: TopBarProps) {
  const router = useRouter();
  const [signingOut, setSigningOut] = useState(false);

  async function handleSignOut() {
    setSigningOut(true);
    try {
      const supabase = createBrowserSupabaseClient();
      await supabase.auth.signOut();
      router.replace("/login");
      router.refresh();
    } finally {
      setSigningOut(false);
    }
  }

  return (
    <header className="flex h-16 shrink-0 items-center justify-between border-b border-cream-variant bg-surface px-6">
      <div className="flex items-center gap-2 text-sm text-muted-ink">
        <span className="inline-block h-2 w-2 rounded-full bg-success" />
        <span className="font-medium text-ink">Campus Operations</span>
      </div>

      <div className="flex items-center gap-4">
        <div className="flex items-center gap-2.5">
          <div className="text-right">
            <p className="text-sm font-semibold leading-tight text-ink">
              {adminName}
            </p>
          </div>
          <span className="inline-flex items-center gap-1 rounded-full bg-cream-variant px-2.5 py-0.5 text-xs font-semibold uppercase tracking-wide text-ember-dark">
            <ShieldCheck className="h-3.5 w-3.5" />
            {role}
          </span>
        </div>

        <button
          type="button"
          onClick={handleSignOut}
          disabled={signingOut}
          className="inline-flex items-center gap-1.5 rounded-lg border border-cream-variant bg-cream px-3 py-1.5 text-xs font-semibold text-ink transition-colors hover:border-ember hover:text-ember-dark disabled:opacity-50"
        >
          <LogOut className="h-3.5 w-3.5" />
          {signingOut ? "Signing out..." : "Sign Out"}
        </button>
      </div>
    </header>
  );
}
