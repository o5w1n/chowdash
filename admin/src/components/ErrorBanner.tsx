import { AlertCircle, X } from "lucide-react";

interface ErrorBannerProps {
  message: string | null | undefined;
  onDismiss?: () => void;
}

export function ErrorBanner({ message, onDismiss }: ErrorBannerProps) {
  if (!message) return null;

  return (
    <div
      role="alert"
      className="flex items-start justify-between gap-3 rounded-xl border border-danger/30 bg-danger/10 px-4 py-3 text-sm text-danger"
    >
      <div className="flex items-start gap-2.5">
        <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
        <p className="leading-snug font-medium">{message}</p>
      </div>
      {onDismiss ? (
        <button
          type="button"
          onClick={onDismiss}
          aria-label="Dismiss error"
          className="rounded-md p-0.5 text-danger/80 transition-colors hover:bg-danger/15 hover:text-danger"
        >
          <X className="h-4 w-4" />
        </button>
      ) : null}
    </div>
  );
}
