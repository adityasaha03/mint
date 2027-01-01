import { useEffect, useRef } from "react";
import { X } from "lucide-react";

interface ShortcutHelpProps {
  onClose: () => void;
}

const shortcuts = [
  { keys: "Ctrl + K", summary: "Ctrl K · Search", description: "Focus Search Mint in the toolbar" },
  { keys: "Ctrl + S", summary: "Ctrl S · Save", description: "Save the active valid transaction edit once" },
  { keys: "Ctrl + Enter", summary: "Ctrl Enter · Save and continue", description: "Save a new transaction and open a clean next draft" },
  { keys: "Esc", summary: "Esc · Close", description: "Close shortcut help first, then the active editor or bulk panel" },
  { keys: "Tab / Shift + Tab", summary: "Tab · Move focus", description: "Move forward or backward through interactive fields and grid cells" },
  { keys: "Enter (Batch grid)", summary: "Enter · Next row", description: "Commit the current cell locally and jump to the same column in the next row" },
] as const;

export function ShortcutHelp({ onClose }: ShortcutHelpProps) {
  const closeRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    closeRef.current?.focus();
  }, []);

  return (
    <section
      className="shortcut-help"
      role="dialog"
      aria-label="Keyboard shortcuts reference"
      aria-modal="false"
    >
      <div className="shortcut-help-header">
        <div>
          <h3>Keyboard shortcuts</h3>
          <small>
            Ctrl K · Search · Ctrl S · Save · Ctrl Enter · Save and continue · Esc · Close
          </small>
        </div>
        <button
          ref={closeRef}
          type="button"
          aria-label="Close keyboard shortcuts"
          title="Close keyboard shortcuts (Esc)"
          onClick={onClose}
        >
          <X aria-hidden="true" />
        </button>
      </div>
      <dl className="shortcut-list">
        {shortcuts.map((item) => (
          <div key={item.keys} className="shortcut-item">
            <dt>
              <kbd>{item.keys}</kbd>
            </dt>
            <dd>{item.description}</dd>
          </div>
        ))}
      </dl>
    </section>
  );
}
