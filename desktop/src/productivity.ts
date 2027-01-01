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

export function formatRowsAsTsv(rows: Row[], b: Book): string {
  const accountName = (id: string) =>
    b.accounts.find((a) => a.id === id)?.name || "";
  const clean = (s: string) => s.replace(/[\r\n\t]+/g, " ").trim();
  const header = ["Date", "Type", "Account", "Category", "Amount", "Note"].join(
    "\t",
  );
  const lines = rows.map((row) => {
    const r = row.input;
    const amt = isMaskedText(r.amount) ? "" : r.amount;
    return [
      r.day,
      r.type,
      clean(accountName(r.account)),
      clean(row.title),
      amt,
      clean(r.note),
    ].join("\t");
  });
  return [header, ...lines].join("\n");
}

export function formatBatchLinesAsTsv(rows: Line[], b: Book): string {
  const accountName = (id: string) =>
    b.accounts.find((a) => a.id === id)?.name || "";
  const categoryName = (id: string | null) =>
    b.categories.find((c) => c.id === id)?.label || "";
  const clean = (s: string) => s.replace(/[\r\n\t]+/g, " ").trim();
  const header = ["Date", "Type", "Account", "Category", "Amount", "Note"].join(
    "\t",
  );
  const lines = rows.map((r) =>
    [
      r.day,
      r.type,
      clean(accountName(r.account)),
      clean(categoryName(r.category)),
      isMaskedText(r.amount) ? "" : r.amount,
      clean(r.note),
    ].join("\t"),
  );
  return [header, ...lines].join("\n");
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

export function hasFormulaLikePrefix(value: string): boolean {
  return /^\s*[=+@-]/.test(value);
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
