import { describe, expect, it } from "vitest";
import {
  groupBalanceByKey,
  summarizeRiderCash,
  summarizeRiderPayouts,
  summarizeVendorPayouts,
  validateSettlementAmount,
} from "../ledgers";
import type {
  RiderCashLedgerRow,
  RiderPayoutLedgerRow,
  VendorPayoutLedgerRow,
} from "../types";

describe("ledger summaries & settlement validation", () => {
  it("summarizes vendor payout ledger entries accurately", () => {
    const entries: VendorPayoutLedgerRow[] = [
      {
        id: 1,
        vendor_id: 10,
        order_id: 101,
        entry_type: "order_earning",
        amount_pesewas: 4250,
        note: null,
        recorded_by: null,
        created_at: "2026-12-01T10:00:00Z",
      },
      {
        id: 2,
        vendor_id: 10,
        order_id: 102,
        entry_type: "order_earning",
        amount_pesewas: 3000,
        note: null,
        recorded_by: null,
        created_at: "2026-12-01T11:00:00Z",
      },
      {
        id: 3,
        vendor_id: 10,
        order_id: null,
        entry_type: "payout_settled",
        amount_pesewas: -5000,
        note: "MoMo ref 123",
        recorded_by: "admin-1",
        created_at: "2026-12-01T12:00:00Z",
      },
      {
        id: 4,
        vendor_id: 10,
        order_id: null,
        entry_type: "adjustment",
        amount_pesewas: -250,
        note: "packaging correction",
        recorded_by: "admin-1",
        created_at: "2026-12-01T13:00:00Z",
      },
    ];

    expect(summarizeVendorPayouts(entries)).toEqual({
      totalEarningsPesewas: 7250,
      totalSettledPesewas: 5000,
      totalAdjustmentsPesewas: -250,
      balanceOwedPesewas: 2000,
    });
  });

  it("summarizes rider payout ledger entries accurately", () => {
    const entries: RiderPayoutLedgerRow[] = [
      {
        id: 1,
        rider_id: "rider-1",
        order_id: 101,
        entry_type: "delivery_earning",
        amount_pesewas: 800,
        note: null,
        recorded_by: null,
        created_at: "2026-12-01T10:00:00Z",
      },
      {
        id: 2,
        rider_id: "rider-1",
        order_id: 102,
        entry_type: "delivery_earning",
        amount_pesewas: 1200,
        note: null,
        recorded_by: null,
        created_at: "2026-12-01T11:00:00Z",
      },
      {
        id: 3,
        rider_id: "rider-1",
        order_id: null,
        entry_type: "payout_settled",
        amount_pesewas: -1500,
        note: "Weekly payout",
        recorded_by: "admin-1",
        created_at: "2026-12-01T12:00:00Z",
      },
    ];

    expect(summarizeRiderPayouts(entries)).toEqual({
      totalEarningsPesewas: 2000,
      totalSettledPesewas: 1500,
      totalAdjustmentsPesewas: 0,
      balanceOwedPesewas: 500,
    });
  });

  it("summarizes rider COD cash ledger entries accurately", () => {
    const entries: RiderCashLedgerRow[] = [
      {
        id: 1,
        rider_id: "rider-1",
        order_id: 101,
        entry_type: "cod_collected",
        amount_pesewas: 5500,
        note: null,
        recorded_by: null,
        created_at: "2026-12-01T10:00:00Z",
      },
      {
        id: 2,
        rider_id: "rider-1",
        order_id: null,
        entry_type: "cash_remitted",
        amount_pesewas: -3000,
        note: "Cash dropped at hub",
        recorded_by: "admin-1",
        created_at: "2026-12-01T12:00:00Z",
      },
    ];

    expect(summarizeRiderCash(entries)).toEqual({
      totalCollectedPesewas: 5500,
      totalRemittedPesewas: 3000,
      totalAdjustmentsPesewas: 0,
      cashOnHandPesewas: 2500,
    });
  });

  it("groups balances by entity key accurately", () => {
    const rows = [
      { vendor_id: 1, amount_pesewas: 2000 },
      { vendor_id: 2, amount_pesewas: 1500 },
      { vendor_id: 1, amount_pesewas: -500 },
    ];
    const grouped = groupBalanceByKey(rows, (r) => r.vendor_id);
    expect(grouped.get(1)).toBe(1500);
    expect(grouped.get(2)).toBe(1500);
  });

  describe("validateSettlementAmount (overpayment guard)", () => {
    it("rejects null, zero, negative, non-integer, and amounts exceeding maxAllowedPesewas", () => {
      expect(validateSettlementAmount(null, 5000)).not.toBeNull();
      expect(validateSettlementAmount(0, 5000)).not.toBeNull();
      expect(validateSettlementAmount(-100, 5000)).not.toBeNull();
      expect(validateSettlementAmount(5001, 5000)).not.toBeNull();
      expect(validateSettlementAmount(100, 0)).not.toBeNull();
      expect(validateSettlementAmount(100, -50)).not.toBeNull();
      expect(validateSettlementAmount(12.5, 5000)).not.toBeNull();
    });

    it("accepts positive integer amounts within 1..maxAllowedPesewas", () => {
      expect(validateSettlementAmount(1, 5000)).toBeNull();
      expect(validateSettlementAmount(2500, 5000)).toBeNull();
      expect(validateSettlementAmount(5000, 5000)).toBeNull();
    });
  });
});
