import type { ReactNode } from "react";

export type BadgeTone =
  | "neutral"
  | "ember"
  | "success"
  | "warning"
  | "danger"
  | "info";

const TONE_CLASSES: Record<BadgeTone, string> = {
  neutral: "bg-cream-variant text-muted-ink",
  ember: "bg-ember/15 text-ember-dark",
  success: "bg-success/15 text-success",
  warning: "bg-gold/50 text-ink",
  danger: "bg-danger/15 text-danger",
  info: "bg-sky-100 text-sky-800",
};

const AUTO_TONE_BY_VALUE: Record<string, BadgeTone> = {
  approved: "success",
  active: "success",
  online: "success",
  delivered: "success",
  paid: "success",
  refunded: "info",
  pending: "warning",
  pending_payment: "warning",
  placed: "ember",
  accepted: "ember",
  preparing: "ember",
  ready_for_pickup: "info",
  picked_up: "info",
  refund_pending: "danger",
  rejected: "danger",
  cancelled: "danger",
  payment_failed: "danger",
  failed: "danger",
  suspended: "danger",
  inactive: "neutral",
  offline: "neutral",
};

interface StatusBadgeProps {
  value: string;
  label?: string;
  tone?: BadgeTone;
  icon?: ReactNode;
}

export function StatusBadge({ value, label, tone, icon }: StatusBadgeProps) {
  const normalized = value.toLowerCase();
  const resolvedTone = tone ?? AUTO_TONE_BY_VALUE[normalized] ?? "neutral";
  const display =
    label ??
    value
      .replace(/_/g, " ")
      .replace(/\b\w/g, (char) => char.toUpperCase());

  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${TONE_CLASSES[resolvedTone]}`}
    >
      {icon}
      {display}
    </span>
  );
}
