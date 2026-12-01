interface SupabaseLikeError {
  code?: string | null;
  message?: string | null;
  details?: string | null;
}

function isErrorObject(err: unknown): err is SupabaseLikeError {
  return typeof err === "object" && err !== null;
}

export function mapSupabaseError(err: unknown): string {
  if (isErrorObject(err)) {
    const code = typeof err.code === "string" ? err.code : undefined;
    const message =
      typeof err.message === "string" && err.message.trim().length > 0
        ? err.message.trim()
        : undefined;

    switch (code) {
      case "23503":
        return "This record is still referenced by related items. Reassign or remove dependent records first, or deactivate it instead.";
      case "23505":
        return "A record with this unique value already exists. Please use a different value.";
      case "22023":
        return message ?? "One or more input parameters are invalid.";
      case "42501":
        return "Permission denied. Active admin authorization is required for this action.";
      case "P0002":
        return message ?? "The requested record was not found.";
      default:
        if (message) return message;
    }
  }

  if (err instanceof Error && err.message.trim().length > 0) {
    return err.message.trim();
  }

  return "An unexpected error occurred.";
}

export function validateRequiredText(raw: string, label: string): string | null {
  if (raw.trim().length === 0) {
    return `${label} is required.`;
  }
  return null;
}

export function validateChatBody(raw: string): string | null {
  const trimmed = raw.trim();
  if (trimmed.length === 0) {
    return "Message cannot be empty.";
  }
  if (trimmed.length > 1000) {
    return "Message must be 1,000 characters or fewer.";
  }
  return null;
}
