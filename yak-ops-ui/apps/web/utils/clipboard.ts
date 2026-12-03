/**
 * Copy plain text to the system clipboard.
 *
 * The Async Clipboard API is preferred when the page is served from a secure
 * context. For HTTP deployments, fall back to execCommand synchronously while
 * the original click/keyboard user activation is still active.
 */
function copyWithLegacyCommand(text: string): boolean {
  if (
    typeof document === "undefined" ||
    !document.body ||
    typeof document.execCommand !== "function"
  ) {
    return false;
  }

  const activeElement = document.activeElement as HTMLElement | null;
  let textarea: HTMLTextAreaElement | null = null;

  try {
    textarea = document.createElement("textarea");
    textarea.value = text;
    textarea.setAttribute("readonly", "");
    textarea.setAttribute("aria-hidden", "true");
    textarea.style.position = "fixed";
    textarea.style.top = "0";
    textarea.style.left = "-9999px";
    textarea.style.opacity = "0";
    textarea.style.pointerEvents = "none";

    document.body.appendChild(textarea);
    textarea.focus({ preventScroll: true });
    textarea.select();
    textarea.setSelectionRange(0, textarea.value.length);
    return document.execCommand("copy");
  } catch {
    return false;
  } finally {
    try {
      textarea?.remove();
    } catch {
      // Cleanup must not mask the copy result.
    }

    if (activeElement && typeof activeElement.focus === "function") {
      try {
        activeElement.focus({ preventScroll: true });
      } catch {
        try {
          activeElement.focus();
        } catch {
          // Restoring focus is best-effort.
        }
      }
    }
  }
}

/**
 * Prefer navigator.clipboard.writeText, then use the legacy synchronous
 * fallback for insecure HTTP origins or browsers that reject the modern API.
 */
export async function copyTextToClipboard(text: string): Promise<void> {
  try {
    const clipboard = typeof navigator === "undefined" ? undefined : navigator.clipboard;
    if (clipboard?.writeText) {
      await clipboard.writeText(text);
      return;
    }
  } catch {
    // Fall through to the legacy copy command.
  }

  if (copyWithLegacyCommand(text)) return;
  throw new Error("Clipboard access is unavailable or was denied.");
}
