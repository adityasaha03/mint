import { Book, Line, Row, cents } from "./model";

export interface BatchFieldErrors {
  day: boolean;
  type: boolean;
  account: boolean;
  category: boolean;
  amount: boolean;
}

const MASK_PATTERN = /^[•*]+$/;

export function isMaskedText(value: string): boolean {
  const trimmed = value.trim();
  return trimmed.length > 0 && MASK_PATTERN.test(trimmed);
}

export function batchFieldErrors(b: Book, r: Line): BatchFieldErrors {
  const dayBad =
    !/^\d{4}-\d\d-\d\d$/.test(r.day) ||
    !Number.isFinite(Date.parse(r.day)) ||
    new Date(r.day).toISOString().slice(0, 10) !== r.day ||
    r.day > b.today;
  const typeBad = r.type !== "EXPENSE" && r.type !== "INCOME";
  const accountBad = !b.accounts.some(
    (a) => a.id === r.account && (!a.archived || r.version >= 0),
  );
  const categoryBad =
    typeBad ||
    !b.categories.some((c) => c.id === r.category && c.type === r.type);
  const amountBad =
    !/^\d{1,13}(\.\d{1,2})?$/.test(r.amount) || cents(r.amount) <= 0n;
  return {
    day: dayBad,
    type: typeBad,
    account: accountBad,
    category: categoryBad,
    amount: amountBad,
  };
}

export function hasFormulaLikePrefix(value: string): boolean {
  return /^\s*[=+\-@＝＋－＠]/.test(value);
}

/**
 * Safe spreadsheet text-cell serializer for TSV clipboard export.
 * Flattens embedded line breaks and tabs to single spaces and prefixes
 * formula-trigger characters (=, +, -, @ and full-width equivalents,
 * including after leading whitespace) with a single apostrophe so
 * spreadsheet applications treat text fields strictly as plain text.
 */
export function formatTsvTextCell(value: string): string {
  const flattened = value.replace(/[\r\n\t]+/g, " ").trim();
  if (!flattened) return "";
  return hasFormulaLikePrefix(flattened) ? "'" + flattened : flattened;
}

export function formatTsvNumericCell(value: string): string {
  const trimmed = value.trim();
  if (!trimmed || isMaskedText(trimmed)) return "";
  // Draft rows may contain arbitrary invalid input. Preserve numeric values as
  // numbers, and serialize everything else as a single safe text cell.
  return /^-?\d+(?:\.\d+)?$/.test(trimmed)
    ? trimmed
    : formatTsvTextCell(value);
}

export function formatRowsAsTsv(rows: Row[], b: Book): string {
  const accountName = (id: string) =>
    b.accounts.find((a) => a.id === id)?.name || "";
  const header = ["Date", "Type", "Account", "Category", "Amount", "Note"].join(
    "\t",
  );
  const lines = rows.map((row) => {
    const r = row.input;
    return [
      formatTsvTextCell(r.day),
      formatTsvTextCell(r.type),
      formatTsvTextCell(accountName(r.account)),
      formatTsvTextCell(row.title),
      formatTsvNumericCell(r.amount),
      formatTsvTextCell(r.note),
    ].join("\t");
  });
  return [header, ...lines].join("\n");
}

export function formatBatchLinesAsTsv(rows: Line[], b: Book): string {
  const accountName = (id: string) =>
    b.accounts.find((a) => a.id === id)?.name || "";
  const categoryName = (id: string | null) =>
    b.categories.find((c) => c.id === id)?.label || "";
  const header = ["Date", "Type", "Account", "Category", "Amount", "Note"].join(
    "\t",
  );
  const lines = rows.map((r) =>
    [
      formatTsvTextCell(r.day),
      formatTsvTextCell(r.type),
      formatTsvTextCell(accountName(r.account)),
      formatTsvTextCell(categoryName(r.category)),
      formatTsvNumericCell(r.amount),
      formatTsvTextCell(r.note),
    ].join("\t"),
  );
  return [header, ...lines].join("\n");
}

export type CopySelectionScope = "visible" | "all";

/**
 * Selects rows to copy in deterministic order according to explicit scope:
 * - "visible": only checked rows present in `visibleRows`, in visible order (never falls back silently to hidden rows)
 * - "all": visible selected rows in visible order followed by hidden selected rows
 */
export function selectRowsForCopy(
  visibleRows: Row[],
  checkedRows: Row[],
  scope: CopySelectionScope,
): Row[] {
  const checkedIds = new Set(checkedRows.map((c) => c.input.id));
  const visibleSelected = visibleRows.filter((r) => checkedIds.has(r.input.id));
  if (scope === "visible") return visibleSelected;
  const visibleIds = new Set(visibleSelected.map((r) => r.input.id));
  const hiddenSelected = checkedRows.filter((c) => !visibleIds.has(c.input.id));
  return [...visibleSelected, ...hiddenSelected];
}

export async function copyTextSafely(text: string): Promise<boolean> {
  if (!text) return false;
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // Fallback below when clipboard permission is unavailable
    }
  }
  try {
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    document.body.removeChild(area);
    return ok;
  } catch {
    return false;
  }
}

export type SortColumn = "date" | "title" | "account" | "amount";
export type SortDirection = "asc" | "desc";

export function sortLedgerRows(
  rows: Row[],
  column: SortColumn,
  direction: SortDirection,
  accountName: (id: string) => string,
): Row[] {
  const factor = direction === "asc" ? 1 : -1;
  return [...rows].sort((a, b) => {
    let cmp = 0;
    if (column === "date") {
      cmp =
        a.input.day.localeCompare(b.input.day) ||
        a.input.time.localeCompare(b.input.time);
    } else if (column === "title") {
      cmp =
        a.title.localeCompare(b.title, undefined, { sensitivity: "base" }) ||
        a.input.note.localeCompare(b.input.note, undefined, {
          sensitivity: "base",
        });
    } else if (column === "account") {
      cmp = accountName(a.input.account).localeCompare(
        accountName(b.input.account),
        undefined,
        { sensitivity: "base" },
      );
    } else if (column === "amount") {
      const av = cents(a.input.amount);
      const bv = cents(b.input.amount);
      cmp = av < bv ? -1 : av > bv ? 1 : 0;
    }
    if (cmp === 0) {
      cmp = a.input.id.localeCompare(b.input.id);
    }
    return cmp * factor;
  });
}
