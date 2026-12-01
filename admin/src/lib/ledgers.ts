import { formatPesewas } from "./money";
import type {
  RiderCashLedgerRow,
  RiderPayoutLedgerRow,
  VendorPayoutLedgerRow,
} from "./types";

export interface PayoutLedgerSummary {
  totalEarningsPesewas: number;
  totalSettledPesewas: number;
  totalAdjustmentsPesewas: number;
  balanceOwedPesewas: number;
}

export interface RiderCashSummary {
  totalCollectedPesewas: number;
  totalRemittedPesewas: number;
  totalAdjustmentsPesewas: number;
  cashOnHandPesewas: number;
}

export function summarizeVendorPayouts(
  entries: readonly VendorPayoutLedgerRow[],
): PayoutLedgerSummary {
  let totalEarningsPesewas = 0;
  let totalSettledPesewas = 0;
  let totalAdjustmentsPesewas = 0;
  let balanceOwedPesewas = 0;

  for (const entry of entries) {
    balanceOwedPesewas += entry.amount_pesewas;
    if (entry.entry_type === "order_earning") {
      totalEarningsPesewas += entry.amount_pesewas;
    } else if (entry.entry_type === "payout_settled") {
      totalSettledPesewas += Math.abs(entry.amount_pesewas);
    } else if (entry.entry_type === "adjustment") {
      totalAdjustmentsPesewas += entry.amount_pesewas;
    }
  }

  return {
    totalEarningsPesewas,
    totalSettledPesewas,
    totalAdjustmentsPesewas,
    balanceOwedPesewas,
  };
}

export function summarizeRiderPayouts(
  entries: readonly RiderPayoutLedgerRow[],
): PayoutLedgerSummary {
  let totalEarningsPesewas = 0;
  let totalSettledPesewas = 0;
  let totalAdjustmentsPesewas = 0;
  let balanceOwedPesewas = 0;

  for (const entry of entries) {
    balanceOwedPesewas += entry.amount_pesewas;
    if (entry.entry_type === "delivery_earning") {
      totalEarningsPesewas += entry.amount_pesewas;
    } else if (entry.entry_type === "payout_settled") {
      totalSettledPesewas += Math.abs(entry.amount_pesewas);
    } else if (entry.entry_type === "adjustment") {
      totalAdjustmentsPesewas += entry.amount_pesewas;
    }
  }

  return {
    totalEarningsPesewas,
    totalSettledPesewas,
    totalAdjustmentsPesewas,
    balanceOwedPesewas,
  };
}

export function summarizeRiderCash(
  entries: readonly RiderCashLedgerRow[],
): RiderCashSummary {
  let totalCollectedPesewas = 0;
  let totalRemittedPesewas = 0;
  let totalAdjustmentsPesewas = 0;
  let cashOnHandPesewas = 0;

  for (const entry of entries) {
    cashOnHandPesewas += entry.amount_pesewas;
    if (entry.entry_type === "cod_collected") {
      totalCollectedPesewas += entry.amount_pesewas;
    } else if (entry.entry_type === "cash_remitted") {
      totalRemittedPesewas += Math.abs(entry.amount_pesewas);
    } else if (entry.entry_type === "adjustment") {
      totalAdjustmentsPesewas += entry.amount_pesewas;
    }
  }

  return {
    totalCollectedPesewas,
    totalRemittedPesewas,
    totalAdjustmentsPesewas,
    cashOnHandPesewas,
  };
}

export function groupBalanceByKey<T extends { amount_pesewas: number }, K>(
  rows: readonly T[],
  keyFn: (row: T) => K,
): Map<K, number> {
  const balances = new Map<K, number>();
  for (const row of rows) {
    const key = keyFn(row);
    balances.set(key, (balances.get(key) ?? 0) + row.amount_pesewas);
  }
  return balances;
}

/**
 * Validates that a settlement/remittance amount is a positive integer within
 * `1..maxAllowedPesewas`. Returns an error message or `null` when valid.
 */
export function validateSettlementAmount(
  pesewas: number | null,
  maxAllowedPesewas: number,
): string | null {
  if (pesewas === null || !Number.isInteger(pesewas) || pesewas <= 0) {
    return "Enter a valid positive amount in GH₵.";
  }
  if (!Number.isInteger(maxAllowedPesewas) || maxAllowedPesewas <= 0) {
    return "There is no outstanding balance available to settle.";
  }
  if (pesewas > maxAllowedPesewas) {
    return `Amount exceeds the maximum allowed balance of ${formatPesewas(maxAllowedPesewas)}.`;
  }
  return null;
}
