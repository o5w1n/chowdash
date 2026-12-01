import { describe, expect, it } from "vitest";
import {
  MAX_INT4_PESEWAS,
  formatBpsAsPercent,
  formatPesewas,
  formatPesewasAsInput,
  formatSignedPesewas,
  parseCediToPesewas,
  parsePercentToBps,
} from "../money";

describe("money utilities", () => {
  it("exports exact Postgres int4 max constant", () => {
    expect(MAX_INT4_PESEWAS).toBe(2_147_483_647);
  });

  describe("formatPesewas & formatSignedPesewas & formatPesewasAsInput", () => {
    it("formats pesewas into GH₵ strings accurately", () => {
      expect(formatPesewas(0)).toBe("GH₵ 0.00");
      expect(formatPesewas(5)).toBe("GH₵ 0.05");
      expect(formatPesewas(3550)).toBe("GH₵ 35.50");
      expect(formatPesewas(123456)).toBe("GH₵ 1,234.56");
      expect(formatPesewas(-1250)).toBe("-GH₵ 12.50");
    });

    it("formats signed pesewas with explicit + for positive and - for negative", () => {
      expect(formatSignedPesewas(3550)).toBe("+GH₵ 35.50");
      expect(formatSignedPesewas(-1250)).toBe("-GH₵ 12.50");
      expect(formatSignedPesewas(0)).toBe("GH₵ 0.00");
    });

    it("formats pesewas as plain decimal input strings without commas or currency", () => {
      expect(formatPesewasAsInput(0)).toBe("0.00");
      expect(formatPesewasAsInput(5)).toBe("0.05");
      expect(formatPesewasAsInput(3550)).toBe("35.50");
      expect(formatPesewasAsInput(123456)).toBe("1234.56");
    });
  });

  describe("parseCediToPesewas", () => {
    it("parses valid GH₵ strings into exact integer pesewas", () => {
      expect(parseCediToPesewas("35.50")).toBe(3550);
      expect(parseCediToPesewas("0")).toBe(0);
      expect(parseCediToPesewas("0.00")).toBe(0);
      expect(parseCediToPesewas("0.05")).toBe(5);
      expect(parseCediToPesewas("12.5")).toBe(1250);
      expect(parseCediToPesewas("  100  ")).toBe(10000);
      expect(parseCediToPesewas("21474836.47")).toBe(2_147_483_647);
    });

    it("rejects empty, negative, >2 decimals, non-numeric, and int4-overflowing values", () => {
      expect(parseCediToPesewas("")).toBeNull();
      expect(parseCediToPesewas("   ")).toBeNull();
      expect(parseCediToPesewas("-1")).toBeNull();
      expect(parseCediToPesewas("-0.50")).toBeNull();
      expect(parseCediToPesewas("1.234")).toBeNull();
      expect(parseCediToPesewas("21474836.48")).toBeNull();
      expect(parseCediToPesewas("99999999.99")).toBeNull();
      expect(parseCediToPesewas("abc")).toBeNull();
      expect(parseCediToPesewas("12.3.4")).toBeNull();
      expect(parseCediToPesewas(".")).toBeNull();
    });
  });

  describe("formatBpsAsPercent & parsePercentToBps", () => {
    it("formats basis points as percentage strings", () => {
      expect(formatBpsAsPercent(0)).toBe("0.00%");
      expect(formatBpsAsPercent(5)).toBe("0.05%");
      expect(formatBpsAsPercent(1250)).toBe("12.50%");
      expect(formatBpsAsPercent(1500)).toBe("15.00%");
      expect(formatBpsAsPercent(10000)).toBe("100.00%");
    });

    it("parses valid percentages into exact integer basis points (0..10000)", () => {
      expect(parsePercentToBps("15")).toBe(1500);
      expect(parsePercentToBps("12.5")).toBe(1250);
      expect(parsePercentToBps("12.55")).toBe(1255);
      expect(parsePercentToBps("0")).toBe(0);
      expect(parsePercentToBps("0.05")).toBe(5);
      expect(parsePercentToBps("100")).toBe(10000);
      expect(parsePercentToBps("100.00")).toBe(10000);
    });

    it("rejects negative, >100%, >2 decimals, empty, or non-numeric percentages", () => {
      expect(parsePercentToBps("")).toBeNull();
      expect(parsePercentToBps("-1")).toBeNull();
      expect(parsePercentToBps("100.01")).toBeNull();
      expect(parsePercentToBps("150")).toBeNull();
      expect(parsePercentToBps("12.345")).toBeNull();
      expect(parsePercentToBps("abc")).toBeNull();
    });
  });
});
