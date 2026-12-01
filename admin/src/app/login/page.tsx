import { redirect } from "next/navigation";
import { getAdminSessionState } from "@/lib/supabase/auth";
import { LoginClient } from "./LoginClient";

export const dynamic = "force-dynamic";

export default async function LoginPage() {
  const session = await getAdminSessionState();

  if (session.status === "authenticated") {
    redirect("/");
  }

  const initialForbidden =
    session.status === "forbidden"
      ? {
          email: session.user.email ?? null,
          role: session.profile?.role ?? null,
          isActive: session.profile?.is_active ?? false,
        }
      : null;

  return <LoginClient initialForbidden={initialForbidden} />;
}
