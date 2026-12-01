import { DirectoryClient } from "@/components/DirectoryClient";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

export default async function DirectoryPage() {
  const { user } = await requireAdminSession();
  return <DirectoryClient currentAdminId={user.id} />;
}
