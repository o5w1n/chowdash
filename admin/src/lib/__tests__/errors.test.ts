import { describe, expect, it } from "vitest";
import { mapSupabaseError, validateChatBody, validateRequiredText } from "../errors";

describe("error mapping & input validation", () => {
  describe("mapSupabaseError", () => {
    it("maps Postgres SQLSTATE codes to operator-friendly messages", () => {
      expect(mapSupabaseError({ code: "23503", message: "fk violation" })).toMatch(
        /referenced|in use|reassign|remove/i,
      );
      expect(mapSupabaseError({ code: "23505", message: "unique violation" })).toMatch(
        /already exists|duplicate/i,
      );
      expect(mapSupabaseError({ code: "22023", message: "invalid param" })).toMatch(
        /invalid param/i,
      );
      expect(mapSupabaseError({ code: "42501", message: "forbidden" })).toMatch(
        /permission|admin|authorized/i,
      );
      expect(mapSupabaseError({ code: "P0002", message: "not found" })).toMatch(/not found/i);
    });

    it("falls back cleanly for generic Error or unknown values", () => {
      expect(mapSupabaseError(new Error("Network timeout"))).toBe("Network timeout");
      expect(mapSupabaseError(null)).toBe("An unexpected error occurred.");
    });
  });

  describe("validateRequiredText (Review Focus #5)", () => {
    it("rejects empty or whitespace-only text", () => {
      expect(validateRequiredText("", "Cancellation reason")).toMatch(/Cancellation reason/);
      expect(validateRequiredText("   \n\t  ", "Refund reference")).toMatch(/Refund reference/);
    });

    it("accepts non-empty text", () => {
      expect(validateRequiredText("Customer requested cancellation", "Reason")).toBeNull();
    });
  });

  describe("validateChatBody (Review Focus #5)", () => {
    it("rejects empty, whitespace-only, or >1000 trimmed character messages", () => {
      expect(validateChatBody("")).not.toBeNull();
      expect(validateChatBody("   ")).not.toBeNull();
      expect(validateChatBody("a".repeat(1001))).not.toBeNull();
    });

    it("accepts 1..1000 trimmed characters", () => {
      expect(validateChatBody("Hi")).toBeNull();
      expect(validateChatBody("a".repeat(1000))).toBeNull();
      expect(validateChatBody(`  ${"a".repeat(1000)}  `)).toBeNull();
    });
  });
});
