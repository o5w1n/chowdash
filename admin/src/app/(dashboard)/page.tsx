import { OverviewClient } from "@/components/OverviewClient";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

export default async function OverviewPage() {
  await requireAdminSession();
  return <OverviewClient />;
}
