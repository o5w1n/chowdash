import { CampusSettingsClient } from "@/components/CampusSettingsClient";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

export default async function CampusPage() {
  await requireAdminSession();
  return <CampusSettingsClient />;
}
