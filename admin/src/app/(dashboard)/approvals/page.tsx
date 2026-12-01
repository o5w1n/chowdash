import { ApprovalsClient } from "@/components/ApprovalsClient";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

export default async function ApprovalsPage() {
  await requireAdminSession();
  return <ApprovalsClient />;
}
