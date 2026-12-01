import { OrdersClient } from "@/components/OrdersClient";
import { requireAdminSession } from "@/lib/supabase/auth";

export const dynamic = "force-dynamic";

interface OrdersPageProps {
  searchParams: Promise<{
    orderId?: string | string[];
  }>;
}

function parseInitialOrderId(
  raw: string | string[] | undefined,
): number | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (!value) return null;
  const trimmed = value.trim();
  if (!/^\d+$/.test(trimmed)) return null;
  const parsed = Number(trimmed);
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
}

export default async function OrdersPage({ searchParams }: OrdersPageProps) {
  await requireAdminSession();
  const resolvedSearchParams = await searchParams;
  const initialOrderId = parseInitialOrderId(resolvedSearchParams.orderId);

  return <OrdersClient initialOrderId={initialOrderId} />;
}
