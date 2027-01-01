import { useRef, useState } from "react";
import Papa from "papaparse";
import { Book, Line, blank, validate } from "./model";
import type { Commit } from "./main";
import {
  batchFieldErrors,
  copyTextSafely,
  formatBatchLinesAsTsv,
  hasFormulaLikePrefix,
} from "./productivity";

interface DraftItem {
  sourceRow: number;
  line: Line;
}

export function Batch({
  b,
  commit,
  busy,
  report,
  dirty,
}: {
  b: Book;
  commit: Commit;
  busy: boolean;
  report: (s: string) => void;
  dirty: (v: boolean) => void;
}) {
  const [items, setItems] = useState<DraftItem[]>([]),
    [raw, text] = useState(""),
    [seq, revision] = useState(b.sequence),
    [previewInfo, setPreviewInfo] = useState("");
  const tableRef = useRef<HTMLTableElement>(null);
  const rows = items.map((x) => x.line);

  function change(next: DraftItem[], keepRaw = raw) {
    setItems(next);
    dirty(!!next.length || !!keepRaw);
  }

  function parseRows(value: string, startRowNumber = 1): DraftItem[] | null {
    const trimmed = value.trim();
    if (!trimmed) {
      report("Paste rows or select a CSV file to preview.");
      return null;
    }
    const parsed = Papa.parse<string[]>(trimmed, {
      skipEmptyLines: "greedy",
      delimitersToGuess: ["\t", ",", ";"],
    });
    if (
      parsed.errors.length ||
      !parsed.data.length ||
      parsed.data.length > 201
    ) {
      report("Check the format. Limit 200 entries.");
      return null;
    }
    const grid = parsed.data,
      header = grid[0].map((v) => v.trim().toLowerCase()),
      has = header.includes("amount");
    const keys = ["date", "type", "account", "category", "amount", "note"];
    if (has && keys.slice(0, 5).some((k) => !header.includes(k))) {
      report("Missing a required column.");
      return null;
    }
    const list = has ? grid.slice(1) : grid;
    if (
      list.length > 200 ||
      list.some((a) =>
        has ? a.length !== header.length : a.length < 5 || a.length > 6,
      )
    ) {
      report("Check column counts and row limit.");
      return null;
    }
    const next = list.map((a, idx) => {
      const [day, type, account, category, amount, note] = keys.map((k, i) =>
        (a[has ? header.indexOf(k) : i] || "").trim(),
      );
      const t = type.toUpperCase(),
        source = b.accounts.find(
          (v) => v.name.toLowerCase() === account.toLowerCase() && !v.archived,
        );
      return {
        sourceRow: startRowNumber + idx,
        line: {
          ...blank(b),
          day,
          type: (t === "EXPENSE" || t === "INCOME" ? t : "") as Line["type"],
          account: source?.id || "",
          category:
            b.categories.find(
              (c) =>
                c.type === t &&
                !c.archived &&
                c.label.toLowerCase() === category.toLowerCase(),
            )?.id || null,
          amount,
          note,
          time:
            has && header.includes("time")
              ? (a[header.indexOf("time")] || "12:00").trim() || "12:00"
              : "12:00",
        },
      };
    });
    const delimiterLabel =
      parsed.meta.delimiter === "\t"
        ? "Tab-separated"
        : parsed.meta.delimiter === ";"
          ? "Semicolon-separated"
          : "Comma-separated";
    setPreviewInfo(
      `${delimiterLabel} · ${next.length} row${next.length === 1 ? "" : "s"}${has ? " (header detected)" : " (positional columns)"} · Preview only — nothing saved yet.`,
    );
    return next;
  }

  function preview(value: string) {
    const next = parseRows(value, 1);
    if (!next) return;
    revision(b.sequence);
    setItems(next);
    dirty(!!next.length);
    text("");
    report("");
  }

  function handleGridPaste(e: React.ClipboardEvent<HTMLTableElement>) {
    if (busy) return;
    const clip = e.clipboardData?.getData("text") ?? "";
    // Preserve native single-cell paste inside inputs/text fields
    if (!clip.includes("\n") && !clip.includes("\t")) return;
    e.preventDefault();
    const nextSource =
      items.reduce((max, item) => Math.max(max, item.sourceRow), 0) + 1;
    const parsed = parseRows(clip, nextSource);
    if (!parsed) return;
    if (items.length + parsed.length > 200) {
      report("Batch limit is 200 rows.");
      return;
    }
    if (!items.length) revision(b.sequence);
    change([...items, ...parsed]);
    report(`Added ${parsed.length} pasted row${parsed.length === 1 ? "" : "s"} to preview.`);
  }

  function focusFirstInvalidCell() {
    const table = tableRef.current;
    if (!table) return;
    const bad = table.querySelector<HTMLElement>('[aria-invalid="true"]');
    if (bad) {
      bad.focus();
      bad.scrollIntoView({ block: "nearest", inline: "nearest" });
    }
  }

  const validItems = items.filter((item) => !validate(b, item.line));
  const valid = validItems.map((x) => x.line);
  const invalidCount = items.length - validItems.length;
  const hasFormulaNotes = rows.some((r) => hasFormulaLikePrefix(r.note));

  async function save(partial: boolean) {
    const batchItems = partial ? validItems : items;
    const batch = batchItems.map((x) => x.line);
    if (
      partial &&
      !confirm("Save only " + valid.length + " valid rows and retain the rest?")
    )
      return;
    if (await commit({ sequence: seq, rows: batch })) {
      const committedSet = new Set(batchItems);
      const pending = items.filter((item) => !committedSet.has(item));
      change(pending);
      revision(seq + 1);
      if (pending.length) {
        requestAnimationFrame(() => focusFirstInvalidCell());
      } else {
        setPreviewInfo("");
      }
    } else {
      requestAnimationFrame(() => focusFirstInvalidCell());
    }
  }

  return (
    <section className="sheet">
      <h2>Batch entry</h2>
      <p>
        Paste spreadsheet rows or open a CSV. Use YYYY-MM-DD dates and BDT
        amounts.
      </p>
      <small>
        Date · Type · Account · Category · Amount · Note · Tab moves across
        cells · Enter moves to next row (never submits)
      </small>
      <textarea
        aria-label="Paste rows"
        value={raw}
        disabled={busy}
        onChange={(e) => {
          text(e.target.value);
          dirty(!!e.target.value || !!items.length);
        }}
        placeholder="Paste rows here (e.g. 2026-12-31	Expense	Cash	Food	450	Lunch)"
      />
      <div className="actions">
        <button
          type="button"
          onClick={() => preview(raw)}
          disabled={!raw || busy || !!items.length}
        >
          Preview rows
        </button>
        <label className="file">
          Open CSV
          <input
            type="file"
            accept=".csv,.tsv"
            disabled={busy || !!items.length}
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (f && f.size < 500000) preview(await f.text());
              else if (f) report("File must be smaller than 500 KB.");
              e.target.value = "";
            }}
          />
        </label>
        <button
          type="button"
          disabled={busy || !!raw}
          onClick={() => {
            if (!items.length) revision(b.sequence);
            const nextNum =
              items.reduce((max, item) => Math.max(max, item.sourceRow), 0) + 1;
            change([...items, { sourceRow: nextNum, line: blank(b) }]);
          }}
        >
          + Row
        </button>
        {items.length > 0 && (
          <button
            type="button"
            disabled={busy}
            onClick={async () => {
              const ok = await copyTextSafely(formatBatchLinesAsTsv(rows, b));
              report(
                ok
                  ? `Copied ${rows.length} batch row${rows.length === 1 ? "" : "s"} to clipboard.`
                  : "Clipboard unavailable in this browser.",
              );
            }}
          >
            Copy rows
          </button>
        )}
        <button
          type="button"
          disabled={busy}
          onClick={() => {
            if (confirm("Discard batch?")) {
              setItems([]);
              text("");
              setPreviewInfo("");
              dirty(false);
            }
          }}
        >
          Clear
        </button>
      </div>
      {previewInfo && items.length > 0 && (
        <small role="status">{previewInfo}</small>
      )}
      {hasFormulaNotes && (
        <small>
          Notes starting with =, +, − or @ are stored as plain text and prefixed
          with &apos; when copied to TSV.
        </small>
      )}
      {items.length > 0 && (
        <>
          <div className="scroll">
            <table
              ref={tableRef}
              className="batch-table"
              onPaste={handleGridPaste}
              onKeyDown={(e) => {
                if (e.nativeEvent.isComposing || e.repeat) return;
                if (e.key === "Enter") {
                  const target = e.target as HTMLElement;
                  if (target.tagName === "BUTTON") return;
                  e.preventDefault();
                  const rowEl = target.closest("tr");
                  const colIdx = (target.closest("td")?.cellIndex ?? 0) + 1;
                  const nextRow = e.shiftKey
                    ? rowEl?.previousElementSibling
                    : rowEl?.nextElementSibling;
                  nextRow
                    ?.querySelector<HTMLElement>(
                      `td:nth-child(${colIdx}) :is(select,input)`,
                    )
                    ?.focus();
                }
              }}
            >
              <thead>
                <tr>
                  {[
                    "#",
                    "Date",
                    "Type",
                    "Account",
                    "Category",
                    "Amount",
                    "Note",
                    "Review",
                  ].map((x) => (
                    <th key={x} scope="col">
                      {x}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {items.map((item, i) => {
                  const r = item.line;
                  const rowError = validate(b, r);
                  const fieldErr = batchFieldErrors(b, r);
                  const edit = (v: Partial<Line>) =>
                    change(
                      items.map((entry, j) =>
                        i === j
                          ? { ...entry, line: { ...r, ...v } }
                          : entry,
                      ),
                    );
                  return (
                    <tr
                      key={item.sourceRow}
                      className={rowError ? "batch-row-invalid" : ""}
                    >
                      <td>{item.sourceRow}</td>
                      <td>
                        <input
                          type="date"
                          aria-label={`Row ${item.sourceRow} date`}
                          aria-invalid={fieldErr.day ? "true" : undefined}
                          className={fieldErr.day ? "invalid-cell" : ""}
                          value={r.day}
                          onChange={(e) => edit({ day: e.target.value })}
                        />
                      </td>
                      <td>
                        <select
                          aria-label={`Row ${item.sourceRow} type`}
                          aria-invalid={fieldErr.type ? "true" : undefined}
                          className={fieldErr.type ? "invalid-cell" : ""}
                          value={r.type}
                          onChange={(e) =>
                            edit({
                              type: e.target.value as Line["type"],
                              category: null,
                            })
                          }
                        >
                          <option value="">Choose</option>
                          <option value="EXPENSE">Expense</option>
                          <option value="INCOME">Income</option>
                        </select>
                      </td>
                      <td>
                        <select
                          aria-label={`Row ${item.sourceRow} account`}
                          aria-invalid={fieldErr.account ? "true" : undefined}
                          className={fieldErr.account ? "invalid-cell" : ""}
                          value={r.account}
                          onChange={(e) => edit({ account: e.target.value })}
                        >
                          <option value="">Choose</option>
                          {b.accounts
                            .filter((a) => !a.archived)
                            .map((a) => (
                              <option key={a.id} value={a.id}>
                                {a.name}
                              </option>
                            ))}
                        </select>
                      </td>
                      <td>
                        <select
                          aria-label={`Row ${item.sourceRow} category`}
                          aria-invalid={fieldErr.category ? "true" : undefined}
                          className={fieldErr.category ? "invalid-cell" : ""}
                          value={r.category || ""}
                          onChange={(e) =>
                            edit({ category: e.target.value || null })
                          }
                        >
                          <option value="">Choose</option>
                          {b.categories
                            .filter((c) => !c.archived && c.type === r.type)
                            .map((c) => (
                              <option key={c.id} value={c.id}>
                                {c.label}
                              </option>
                            ))}
                        </select>
                      </td>
                      <td>
                        <input
                          aria-label={`Row ${item.sourceRow} amount`}
                          aria-invalid={fieldErr.amount ? "true" : undefined}
                          className={fieldErr.amount ? "invalid-cell" : ""}
                          inputMode="decimal"
                          value={r.amount}
                          onChange={(e) => edit({ amount: e.target.value })}
                        />
                      </td>
                      <td>
                        <input
                          aria-label={`Row ${item.sourceRow} note`}
                          value={r.note}
                          onChange={(e) => edit({ note: e.target.value })}
                        />
                      </td>
                      <td className="batch-review-cell">
                        <span
                          className={
                            rowError ? "batch-status-error" : "batch-status-ok"
                          }
                        >
                          {rowError || "Ready"}
                        </span>
                        <button
                          type="button"
                          className="row-remove-btn"
                          disabled={busy}
                          aria-label={`Remove row ${item.sourceRow}`}
                          title={`Remove row ${item.sourceRow}`}
                          onClick={() =>
                            change(items.filter((_, j) => j !== i))
                          }
                        >
                          ×
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <div className="actions">
            <span>
              {valid.length} of {items.length} ready
            </span>
            {invalidCount > 0 && (
              <button
                type="button"
                disabled={busy}
                onClick={focusFirstInvalidCell}
              >
                Focus next issue ({invalidCount})
              </button>
            )}
            {seq !== b.sequence ? (
              <button type="button" onClick={() => revision(b.sequence)}>
                Review latest balances
              </button>
            ) : (
              <>
                <button
                  type="button"
                  disabled={
                    busy || !valid.length || valid.length === items.length
                  }
                  onClick={() => save(true)}
                >
                  Save valid only
                </button>
                <button
                  type="button"
                  className="primary"
                  disabled={busy || valid.length !== items.length}
                  onClick={() => save(false)}
                >
                  Save all
                </button>
              </>
            )}
          </div>
        </>
      )}
    </section>
  );
}
