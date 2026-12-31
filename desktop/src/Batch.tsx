import { useState } from "react";
import Papa from "papaparse";
import { Book, Line, blank, validate } from "./model";
import type { Commit } from "./main";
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
  const [rows, set] = useState<Line[]>([]),
    [raw, text] = useState(""),
    [seq, revision] = useState(b.sequence);
  function change(next: Line[]) {
    set(next);
    dirty(!!next.length || !!raw);
  }
  function preview(value: string) {
    const parsed = Papa.parse<string[]>(value.trim(), {
      skipEmptyLines: "greedy",
      delimitersToGuess: ["\t", ",", ";"],
    });
    if (
      parsed.errors.length ||
      !parsed.data.length ||
      parsed.data.length > 201
    ) {
      report("Check the format. Limit 200 entries.");
      return;
    }
    const grid = parsed.data,
      header = grid[0].map((v) => v.trim().toLowerCase()),
      has = header.includes("amount");
    const keys = ["date", "type", "account", "category", "amount", "note"];
    if (has && keys.slice(0, 5).some((k) => !header.includes(k))) {
      report("Missing a required column.");
      return;
    }
    const list = has ? grid.slice(1) : grid;
    if (
      list.length > 200 ||
      list.some((a) =>
        has ? a.length !== header.length : a.length < 5 || a.length > 6,
      )
    ) {
      report("Check column counts and row limit.");
      return;
    }
    const next = list.map((a) => {
      const [day, type, account, category, amount, note] = keys.map((k, i) =>
        (a[has ? header.indexOf(k) : i] || "").trim(),
      );
      const t = type.toUpperCase(),
        source = b.accounts.find(
          (v) => v.name.toLowerCase() === account.toLowerCase() && !v.archived,
        );
      return {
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
          has && header.includes("time") ? a[header.indexOf("time")] : "12:00",
      };
    });
    revision(b.sequence);
    set(next);
    dirty(!!next.length);
    text("");
    report("");
  }
  const valid = rows.filter((r) => !validate(b, r));
  async function save(partial: boolean) {
    const batch = partial ? valid : rows;
    if (
      partial &&
      !confirm("Save only " + valid.length + " valid rows and retain the rest?")
    )
      return;
    if (await commit({ sequence: seq, rows: batch })) {
      const pending = rows.filter((r) => !batch.includes(r));
      change(pending);
      revision(seq + 1);
    }
  }
  return (
    <section className="sheet">
      <h2>Batch entry</h2>
      <p>
        Paste spreadsheet rows or open a CSV. Use YYYY-MM-DD dates and BDT
        amounts.
      </p>
      <small>Date · Type · Account · Category · Amount · Note</small>
      <textarea
        aria-label="Paste rows"
        value={raw}
        disabled={busy}
        onChange={(e) => {
          text(e.target.value);
          dirty(!!e.target.value || !!rows.length);
        }}
        placeholder="Paste rows here"
      />
      <div className="actions">
        <button
          onClick={() => preview(raw)}
          disabled={!raw || busy || !!rows.length}
        >
          Preview rows
        </button>
        <label className="file">
          Open CSV
          <input
            type="file"
            accept=".csv,.tsv"
            disabled={busy || !!rows.length}
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (f && f.size < 500000) preview(await f.text());
              else report("File must be smaller than 500 KB.");
            }}
          />
        </label>
        <button
          disabled={busy || !!raw}
          onClick={() => {
            if (!rows.length) revision(b.sequence);
            change([...rows, blank(b)]);
          }}
        >
          + Row
        </button>
        <button
          disabled={busy}
          onClick={() => {
            if (confirm("Discard batch?")) {
              set([]);
              text("");
              dirty(false);
            }
          }}
        >
          Clear
        </button>
      </div>
      {rows.length > 0 && (
        <>
          <div className="scroll">
            <table
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  const t = e.target as HTMLElement;
                  t.closest("tr")
                    ?.nextElementSibling?.querySelector<HTMLElement>(
                      "td:nth-child(" +
                        ((t.closest("td")?.cellIndex || 0) + 1) +
                        ") :is(select,input)",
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
                    <th key={x}>{x}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((r, i) => {
                  const edit = (v: Partial<Line>) =>
                    change(rows.map((l, j) => (i === j ? { ...r, ...v } : l)));
                  return (
                    <tr key={i}>
                      <td>{i + 1}</td>
                      <td>
                        <input
                          type="date"
                          value={r.day}
                          onChange={(e) => edit({ day: e.target.value })}
                        />
                      </td>
                      <td>
                        <select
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
                          value={r.category || ""}
                          onChange={(e) => edit({ category: e.target.value })}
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
                          value={r.amount}
                          onChange={(e) => edit({ amount: e.target.value })}
                        />
                      </td>
                      <td>
                        <input
                          value={r.note}
                          onChange={(e) => edit({ note: e.target.value })}
                        />
                      </td>
                      <td>{validate(b, r) || "Ready"}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <div className="actions">
            <span>
              {valid.length} of {rows.length} ready
            </span>
            {seq !== b.sequence ? (
              <button onClick={() => revision(b.sequence)}>
                Review latest balances
              </button>
            ) : (
              <>
                <button
                  disabled={
                    busy || !valid.length || valid.length === rows.length
                  }
                  onClick={() => save(true)}
                >
                  Save valid only
                </button>
                <button
                  className="primary"
                  disabled={busy || valid.length !== rows.length}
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
