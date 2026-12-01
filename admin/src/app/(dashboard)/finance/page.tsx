import { FinanceClient } from "@/components/FinanceClient";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

export default async function FinancePage() {
  await requireAdminSession();
  return <FinanceClient />;
}
