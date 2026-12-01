import type { ReactNode } from "react";
import { Sidebar } from "@/components/Sidebar";
import { TopBar } from "@/components/TopBar";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

export default async function DashboardLayout({
  children,
}: Readonly<{
  children: ReactNode;
}>) {
  const { user, profile } = await requireAdminSession();
  const displayName =
    profile.full_name?.trim() || user.email || "ChowDash Admin";

  return (
    <div className="flex min-h-screen bg-cream text-ink">
      <Sidebar />
      <div className="flex min-w-0 flex-1 flex-col">
        <TopBar adminName={displayName} role={profile.role} />
        <main className="flex-1 p-6">{children}</main>
      </div>
    </div>
  );
}
