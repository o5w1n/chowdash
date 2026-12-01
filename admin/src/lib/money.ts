export const MAX_INT4_PESEWAS = 2_147_483_647;
export const MAX_BPS = 10_000;

const DECIMAL_TWO_PLACES_RE = /^(\d+)(?:\.(\d{1,2}))?$/;

function formatAbsolutePesewasWithCommas(absPesewas: number): string {
  const whole = Math.trunc(absPesewas / 100);
  const frac = Math.abs(absPesewas % 100);
  const wholeFormatted = whole.toString().replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  const fracFormatted = frac.toString().padStart(2, "0");
  return `${wholeFormatted}.${fracFormatted}`;
}

export function formatPesewas(pesewas: number): string {
  const safe = Math.trunc(pesewas);
  const sign = safe < 0 ? "-" : "";
  return `${sign}GH₵ ${formatAbsolutePesewasWithCommas(Math.abs(safe))}`;
}

export function formatSignedPesewas(pesewas: number): string {
  const safe = Math.trunc(pesewas);
  if (safe > 0) {
    return `+GH₵ ${formatAbsolutePesewasWithCommas(safe)}`;
  }
  if (safe < 0) {
    return `-GH₵ ${formatAbsolutePesewasWithCommas(Math.abs(safe))}`;
  }
  return "GH₵ 0.00";
}

export function formatPesewasAsInput(pesewas: number): string {
  const safe = Math.trunc(pesewas);
  const sign = safe < 0 ? "-" : "";
  const abs = Math.abs(safe);
  const whole = Math.trunc(abs / 100);
  const frac = abs % 100;
  return `${sign}${whole}.${frac.toString().padStart(2, "0")}`;
}

/**
 * Strictly parses a non-negative GH₵ decimal string (at most 2 decimal places)
 * into exact integer pesewas without using floating-point arithmetic.
 * Caps at Postgres int4 max (`2_147_483_647`).
 */
export function parseCediToPesewas(raw: string): number | null {
  const trimmed = raw.trim();
  const match = DECIMAL_TWO_PLACES_RE.exec(trimmed);
  if (!match) return null;

  const wholePart = BigInt(match[1]);
  const fracStr = (match[2] ?? "").padEnd(2, "0");
  const fracPart = BigInt(fracStr);
  const total = wholePart * 100n + fracPart;

  if (total < 0n || total > BigInt(MAX_INT4_PESEWAS)) {
    return null;
  }
  return Number(total);
}

export function formatBpsAsPercent(bps: number): string {
  const safe = Math.trunc(bps);
  const sign = safe < 0 ? "-" : "";
  const abs = Math.abs(safe);
  const whole = Math.trunc(abs / 100);
  const frac = abs % 100;
  return `${sign}${whole}.${frac.toString().padStart(2, "0")}%`;
}

/**
 * Strictly parses a percentage string (`0` to `100`, at most 2 decimal places)
 * into exact integer basis points (`0..10000`) without using floating-point arithmetic.
 */
export function parsePercentToBps(raw: string): number | null {
  const trimmed = raw.trim();
  const match = DECIMAL_TWO_PLACES_RE.exec(trimmed);
  if (!match) return null;

  const wholePart = BigInt(match[1]);
  const fracStr = (match[2] ?? "").padEnd(2, "0");
  const fracPart = BigInt(fracStr);
  const totalBps = wholePart * 100n + fracPart;

  if (totalBps < 0n || totalBps > BigInt(MAX_BPS)) {
    return null;
  }
  return Number(totalBps);
}
