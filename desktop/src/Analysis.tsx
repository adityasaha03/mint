import { useEffect, useState } from "react";
import { Book, Kind, money, shift } from "./model";
import type { Commit } from "./main";
type Point = { name: string; value: string; weight: number; share: string };
type Report = {
  period: string;
  scope: string;
  currency: string;
  total: string;
  previous: string;
  change: string;
  average: string;
  income: string;
  expenses: string;
  savings: string;
  partial: boolean;
  bars: Point[];
  categories: Point[];
  merchants: Point[];
  days: Point[];
  snapshot: string[][];
  comparison: string;
  missing: number;
  basis: string;
  rows: {
    id: string;
    day: string;
    title: string;
    merchant: string;
    account: string;
    note: string;
    tags: string;
    reference: string;
    amount: string;
    original: string;
    fee: string;
    type: string;
  }[];
};
const filters = {
  account: "",
  tag: "",
  query: "",
  category: "",
  merchant: "",
  day: "",
  annual: false,
  code: "",
  hidden: true,
  min: "",
  max: "",
};
export function Analysis({
  b,
  request,
  month,
  period,
  open,
}: {
  b: Book;
  request: (body: object) => Promise<string>;
  month: string;
  period: (value: string) => void;
  open: (id: string) => void;
}) {
  const [tab, choose] = useState("Expenses"),
    [q, set] = useState(filters),
    [chart, plot] = useState("Bars"),
    [focusedBar, setFocusedBar] = useState<Point | null>(null),
    [password, protect] = useState(""),
    [error, fail] = useState(""),
    [result, show] = useState<{ key: string; r: Report } | null>(null);
  const key = JSON.stringify({
    scope: { ...q, month, tab },
    sequence: b.sequence,
  });
  const r = result?.key === key ? result.r : null;
  useEffect(() => {
    let live = true;
    fail("");
    const timer = setTimeout(() => {
      request(JSON.parse(key))
        .then((v) => {
          if (live) show({ key, r: JSON.parse(v) });
        })
        .catch(() => {
          if (live) fail("Check the filters and connection.");
        });
    }, 180);
    return () => {
      live = false;
      clearTimeout(timer);
    };
  }, [key]);
  function select(m: string) {
    period(m);
    set({ ...q, annual: false, day: "" });
  }
  async function download(format: string) {
    try {
      const encoded = await request({ ...JSON.parse(key), format, password });
      const blob = new Blob([
        Uint8Array.from(atob(encoded), (c) => c.charCodeAt(0)),
      ]);
      const link = document.createElement("a");
      link.href = URL.createObjectURL(blob);
      link.download =
        "Mint-" + month + "." + (password ? "protected.html" : format);
      link.click();
      protect("");
      setTimeout(() => URL.revokeObjectURL(link.href), 30000);
    } catch {
      fail("Export failed. Refresh the report and check the password length.");
    }
  }
  function ranking(
    name: string,
    list: Point[],
    field: "category" | "merchant",
  ) {
    return (
      <article className="sheet report-card">
        <div className="report-card-header">
          <h3>{name}</h3>
          <small>{list.length} {list.length === 1 ? "item" : "items"}</small>
        </div>
        {!list.length ? (
          <p className="report-empty" role="status">
            No {name.toLowerCase()} recorded for this selection.
          </p>
        ) : (
          list.map((p) => (
            <button
              type="button"
              className="breakdown"
              key={p.name}
              aria-label={`${p.name}, ${p.share ? p.share + ", " : ""}${p.value}`}
              onClick={() => set({ ...q, [field]: p.name })}
            >
              <span className="breakdown-label">
                <span>{p.name}</span>
                <span className="breakdown-bar" aria-hidden="true">
                  <span
                    style={{
                      width: `${Math.min(100, Math.max(4, Math.round(Math.abs(p.weight) * 100)))}%`,
                    }}
                  />
                </span>
              </span>
              {p.share && <small className="breakdown-share">{p.share}</small>}
              <b className="report-amount">{p.value}</b>
            </button>
          ))
        )}
      </article>
    );
  }
  return (
    <section className="work analysis">
      <div className="actions controls">
        {["Expenses", "Income", "Budgets", "Trends", "Statement"].map((t) => (
          <button
            key={t}
            className={t === tab ? "chosen" : ""}
            onClick={() => {
              choose(t);
              set({ ...q, day: "", category: "", merchant: "" });
            }}
          >
            {t}
          </button>
        ))}
      </div>
      <div className="actions controls">
        <button
          aria-label="Earlier month"
          onClick={() => select(shift(month, -1))}
        >
          ‹
        </button>
        <input
          aria-label="Report month"
          type="month"
          value={month}
          onChange={(e) => e.target.value && select(e.target.value)}
        />
        <button
          aria-label="Later month"
          onClick={() => select(shift(month, 1))}
        >
          ›
        </button>
        <label>
          <input
            type="checkbox"
            checked={q.annual}
            onChange={(e) => set({ ...q, annual: e.target.checked, day: "" })}
          />
          Annual
        </label>
        <select
          aria-label="Report account"
          value={q.account}
          onChange={(e) => set({ ...q, account: e.target.value })}
        >
          <option value="">All accounts</option>
          {b.accounts.map((a) => (
            <option key={a.id} value={a.id}>
              {a.name}
            </option>
          ))}
        </select>
        <select
          aria-label="Currency"
          value={q.code || b.fx.reporting}
          onChange={(e) => set({ ...q, code: e.target.value })}
        >
          {Object.keys(b.fx.digits).map((c) => (
            <option key={c}>{c}</option>
          ))}
        </select>
        <select
          aria-label="Chart"
          value={chart}
          onChange={(e) => plot(e.target.value)}
        >
          {["Bars", "Line", "Table", "Heatmap"].map((c) => (
            <option key={c}>{c}</option>
          ))}
        </select>
        <button onClick={() => set(filters)}>Clear filters</button>
      </div>
      <details className="controls">
        <summary>Search and filters</summary>
        <div className="actions">
          {(["query", "tag", "min", "max"] as const).map((k, i) => (
            <input
              key={k}
              placeholder={["Search", "Tag", "Minimum BDT", "Maximum BDT"][i]}
              value={q[k]}
              onChange={(e) => set({ ...q, [k]: e.target.value })}
            />
          ))}
          <label>
            <input
              type="checkbox"
              checked={q.hidden}
              onChange={(e) => set({ ...q, hidden: e.target.checked })}
            />
            Include archived
          </label>
        </div>
      </details>
      {error && <p role="alert">{error}</p>}
      {r && (
        <>
          <div className="report-summary-header">
            <small className="report-period-label">
              {r.period} · {r.scope} · {r.currency}
            </small>
            <h1 className="report-amount">{r.total}</h1>
            <p className="report-comparison">
              {r.change} vs {r.previous} · {r.comparison}{" "}
              {r.partial && "· Partial period"}
            </p>
            <div className="report-kpis">
              <div className="report-kpi">
                <small>Income</small>
                <b className="report-amount">{r.income}</b>
              </div>
              <div className="report-kpi">
                <small>Expenses</small>
                <b className="report-amount">{r.expenses}</b>
              </div>
              <div className="report-kpi">
                <small>Savings rate</small>
                <b className="report-amount">{r.savings}</b>
              </div>
              <div className="report-kpi">
                <small>Daily average</small>
                <b className="report-amount">{r.average}</b>
              </div>
            </div>
            <small>{r.basis}</small>
          </div>
          {r.missing > 0 && (
            <p role="alert">
              {r.missing} missing conversions. Add a dated rate.
            </p>
          )}
          <div className="twocol">
            <article className="sheet report-card">
              <div className="report-card-header">
                <h3>Six months</h3>
                <div className="chart-legend" aria-label="Chart legend">
                  <span className="legend-item">
                    <span className="legend-swatch legend-selected" aria-hidden="true" />
                    Selected month
                  </span>
                  <span className="legend-item">
                    <span className="legend-swatch legend-prior" aria-hidden="true" />
                    Earlier months
                  </span>
                </div>
              </div>
              {chart === "Heatmap" ? (
                !r.days.length ? (
                  <p className="report-empty" role="status">
                    No daily activity for this period.
                  </p>
                ) : (
                  <div className="actions heatmap-grid">
                    {r.days.map((p) => (
                      <button
                        type="button"
                        key={p.name}
                        title={`${p.name}: ${p.value}`}
                        aria-label={`${p.name}: ${p.value}`}
                        onClick={() => set({ ...q, day: p.name })}
                      >
                        <svg width="13" height="13" aria-hidden="true">
                          <rect
                            width="13"
                            height="13"
                            rx="2"
                            fill="currentColor"
                            opacity={0.15 + 0.85 * Math.abs(p.weight)}
                          />
                        </svg>
                        <span>{p.name}</span>
                        <b className="report-amount">{p.value}</b>
                      </button>
                    ))}
                  </div>
                )
              ) : (
                <>
                  {chart !== "Table" && (
                    <>
                      <div className="chart-readout" role="status" aria-live="polite">
                        {focusedBar
                          ? `${focusedBar.name} · ${focusedBar.value}`
                          : r.bars[r.bars.length - 1]
                            ? `${r.bars[r.bars.length - 1].name} · ${r.bars[r.bars.length - 1].value}`
                            : "Select a month bar to inspect its period"}
                      </div>
                      <svg
                        className="trend6"
                        viewBox="0 0 360 156"
                        role="img"
                        aria-label={`Six-month trend ending ${r.period}. Exact values listed below.`}
                      >
                        <title>Six-month financial trend</title>
                        <desc>
                          {r.bars.map((p) => `${p.name}: ${p.value}`).join(", ")}
                        </desc>
                        <line
                          x1="0"
                          y1="72"
                          x2="360"
                          y2="72"
                          stroke="currentColor"
                          strokeDasharray="3 3"
                          opacity=".35"
                        />
                        {chart === "Line" && (
                          <polyline
                            points={r.bars
                              .map((p, i) =>
                                [30 + 60 * i, 72 - p.weight * 60].join(","),
                              )
                              .join(" ")}
                            fill="none"
                            stroke="var(--accent)"
                            strokeWidth="3"
                          />
                        )}
                        {r.bars.map((p, i) => (
                          <g
                            key={p.name}
                            role="button"
                            tabIndex={0}
                            aria-label={`${p.name}: ${p.value}`}
                            onClick={() => select(p.name)}
                            onMouseEnter={() => setFocusedBar(p)}
                            onMouseLeave={() => setFocusedBar(null)}
                            onFocus={() => setFocusedBar(p)}
                            onBlur={() => setFocusedBar(null)}
                            onKeyDown={(e) => {
                              if (e.key === "Enter" || e.key === " ") {
                                e.preventDefault();
                                select(p.name);
                              }
                            }}
                          >
                            <title>{`${p.name}: ${p.value}`}</title>
                            <rect
                              width="60"
                              height="156"
                              x={60 * i}
                              fill="transparent"
                            />
                            {chart === "Line" ? (
                              <circle
                                cx={30 + 60 * i}
                                cy={72 - p.weight * 60}
                                r={i === 5 ? "6" : "4.5"}
                                fill={i === 5 ? "var(--accent)" : "var(--muted)"}
                              />
                            ) : (
                              <rect
                                x={60 * i + 13}
                                y={72 - Math.max(0, p.weight) * 60}
                                width="34"
                                height={Math.max(2, Math.abs(p.weight) * 60)}
                                rx="4"
                                fill={i === 5 ? "var(--accent)" : "var(--muted)"}
                              />
                            )}
                            <text
                              x={30 + 60 * i}
                              y="148"
                              textAnchor="middle"
                              fontSize="10"
                              fill="currentColor"
                              opacity={i === 5 ? "1" : "0.72"}
                              fontWeight={i === 5 ? "600" : "400"}
                            >
                              {p.name.slice(5)}
                            </text>
                          </g>
                        ))}
                      </svg>
                    </>
                  )}
                  <div aria-label="Monthly values table">
                    {r.bars.map((p) => (
                      <button
                        type="button"
                        key={p.name}
                        className={
                          "breakdown" + (p.name === month ? " active" : "")
                        }
                        aria-pressed={p.name === month}
                        onClick={() => select(p.name)}
                      >
                        <span>{p.name}</span>
                        <b className="report-amount">{p.value}</b>
                      </button>
                    ))}
                  </div>
                </>
              )}
            </article>
            {ranking("Categories", r.categories, "category")}
          </div>
          {!r.rows.length ? (
            <div className="sheet report-empty" role="status">
              <p>No posted activity for this selection.</p>
              <small>
                Adjust the period or clear filters to inspect other transactions.
              </small>
            </div>
          ) : (
            <>
              {ranking("Merchants", r.merchants, "merchant")}
              <article className="sheet report-card">
                <div className="report-card-header">
                  <h3>Posted activity</h3>
                  <small>
                    {r.rows.length} {r.rows.length === 1 ? "entry" : "entries"}
                  </small>
                </div>
                <div className="scroll report-table-wrap">
                  <table className="report-table">
                    <caption className="sr-only">
                      Posted transactions included in {r.period} {r.scope}
                    </caption>
                    <thead>
                      <tr>
                        <th scope="col">Date</th>
                        <th scope="col">Category / Note</th>
                        <th scope="col">Account</th>
                        <th scope="col">Amount ({r.currency})</th>
                      </tr>
                    </thead>
                    <tbody>
                      {r.rows.map((row, i) => {
                        const meta = [
                          row.note,
                          row.merchant,
                          row.tags,
                          row.original,
                        ]
                          .filter(Boolean)
                          .join(" · ");
                        return (
                          <tr key={row.id + "-" + i}>
                            <td className="report-date">{row.day}</td>
                            <td className="report-note-cell">
                              <button
                                type="button"
                                className="row"
                                onClick={() => open(row.id)}
                              >
                                <span>{row.title}</span>
                                {meta && <small>{meta}</small>}
                              </button>
                            </td>
                            <td>{row.account}</td>
                            <td className="report-amount">{row.amount}</td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              </article>
            </>
          )}
          <article className="sheet report-card">
            <h3>Context · BDT</h3>
            <small>
              Full balances and current plans. Projections are separate from
              posted totals.
            </small>
            {r.snapshot.map((a, i) => (
              <div key={i} className="breakdown">
                <span>
                  {a[0]} · {a[1]}
                </span>
                <b className="report-amount">{a[2]}</b>
              </div>
            ))}
          </article>
          <div className="controls sheet">
            <p>
              Reports include notes and financial context. They cannot restore
              Mint.
            </p>
            <div className="actions">
              <input
                type="password"
                autoComplete="off"
                value={password}
                onChange={(e) => protect(e.target.value)}
                placeholder="Optional password"
              />
              {["csv", "xlsx", "html"].map((f) => (
                <button
                  disabled={!!password && password.length < 10}
                  key={f}
                  onClick={() => download(f)}
                >
                  Export {f.toUpperCase()}
                </button>
              ))}
              <button disabled={!!password} onClick={() => window.print()}>
                Print / Save PDF
              </button>
            </div>
            <small>
              Passwords require 10 characters and produce a protected HTML
              download. Print is unencrypted.
            </small>
          </div>
        </>
      )}
    </section>
  );
}
export function FX({
  b,
  busy,
  commit,
}: {
  b: Book;
  busy: boolean;
  commit: Commit;
}) {
  const accounts = b.accounts.filter((a) => !a.archived),
    codes = Object.keys(b.fx.digits);
  const [account, pick] = useState(accounts[0]?.id || ""),
    [target, to] = useState(""),
    [day, date] = useState(b.today),
    [code, choose] = useState("USD"),
    [precision, digits] = useState("2"),
    [amount, value] = useState(""),
    [rate, quote] = useState(""),
    [destRate, setRate] = useState(""),
    [fee, cost] = useState(""),
    [note, memo] = useState(""),
    [type, setType] = useState<Kind>("EXPENSE"),
    [category, cat] = useState("");
  const epoch = Date.parse(day) / 86400000,
    unit = b.fx.units[account] || "BDT",
    dest = b.fx.units[target] || "BDT",
    currency = unit === "BDT" && type !== "TRANSFER" ? code : unit;
  const send = (action: string, fields: object) =>
    commit({ action, sequence: b.sequence, ...fields });
  const latest = (c: string) =>
    c === "BDT"
      ? "1"
      : b.fx.quotes
          .filter((q) => q.code === c && q.day <= epoch)
          .sort((a, b) => a.day - b.day)
          .pop()?.rate || "";
  return (
    <section className="work analysis">
      <h2>Currencies</h2>
      <label>
        Default report currency
        <select
          disabled={busy}
          value={b.fx.reporting}
          onChange={(e) => send("reportCurrency", { memo: e.target.value })}
        >
          {codes.map((c) => (
            <option key={c}>{c}</option>
          ))}
        </select>
      </label>
      <label>
        Effective date
        <input type="date" value={day} onChange={(e) => date(e.target.value)} />
      </label>
      <div className="actions">
        <input
          aria-label="Currency code"
          value={code}
          onChange={(e) => {
            choose(e.target.value.toUpperCase());
            quote("");
          }}
          list="codes"
        />
        <datalist id="codes">
          {codes.map((c) => (
            <option key={c}>{c}</option>
          ))}
        </datalist>
        {!codes.includes(code) && (
          <input
            aria-label="Decimal places"
            value={precision}
            onChange={(e) => digits(e.target.value)}
          />
        )}
        <input
          aria-label="BDT per unit"
          placeholder={latest(code) || "BDT per unit"}
          value={rate}
          onChange={(e) => quote(e.target.value)}
        />
        <button
          disabled={busy || !rate || !day || code === "BDT"}
          onClick={() =>
            send("rate", {
              quote: { code, day: epoch, rate },
              precision: b.fx.digits[code] ?? Number(precision),
            })
          }
        >
          Save rate
        </button>
      </div>
      {b.fx.quotes
        .slice()
        .reverse()
        .map((v, i) => (
          <small key={i}>
            {v.code} · {new Date(v.day * 86400000).toISOString().slice(0, 10)} ·
            ৳{v.rate}
          </small>
        ))}
      <h3>Account and transaction</h3>
      <label>
        Source account
        <select value={account} onChange={(e) => pick(e.target.value)}>
          {accounts.map((a) => (
            <option key={a.id} value={a.id}>
              {a.name} · {b.fx.units[a.id] || "BDT"}
            </option>
          ))}
        </select>
      </label>
      {unit !== "BDT" && (
        <p>
          {unit} {b.nativeBalances[account]} · current valuation{" "}
          {b.valuations[account]
            ? money(b.valuations[account]!)
            : "Missing rate"}
        </p>
      )}
      <button
        disabled={busy || !codes.includes(code)}
        onClick={() => send("denominate", { account, memo: code })}
      >
        Set unused account to {code}
      </button>
      <div className="actions">
        <select
          aria-label="Transaction type"
          value={type}
          onChange={(e) => {
            setType(e.target.value as Kind);
            cat("");
          }}
        >
          {["EXPENSE", "INCOME", "TRANSFER"].map((t) => (
            <option key={t}>{t}</option>
          ))}
        </select>
        {type === "TRANSFER" ? (
          <>
            <select
              aria-label="Destination"
              value={target}
              onChange={(e) => {
                to(e.target.value);
                setRate("");
              }}
            >
              <option value="">Destination</option>
              {accounts
                .filter((a) => a.id !== account)
                .map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
            </select>
            {dest !== "BDT" && dest !== currency && (
              <input
                placeholder={"BDT / " + dest + " " + latest(dest)}
                value={destRate}
                onChange={(e) => setRate(e.target.value)}
              />
            )}
            <input
              placeholder={"Fee in " + unit}
              value={fee}
              onChange={(e) => cost(e.target.value)}
            />
          </>
        ) : (
          <select
            aria-label="Category"
            value={category}
            onChange={(e) => cat(e.target.value)}
          >
            <option value="">Category</option>
            {b.categories
              .filter((c) => c.type === type && !c.archived)
              .map((c) => (
                <option key={c.id} value={c.id}>
                  {c.label}
                </option>
              ))}
          </select>
        )}
        <input
          aria-label="Foreign amount"
          placeholder={"Amount · " + currency}
          value={amount}
          onChange={(e) => value(e.target.value)}
        />
        <input
          placeholder="Note"
          value={note}
          onChange={(e) => memo(e.target.value)}
        />
      </div>
      <p>
        Rate · {currency} 1 = BDT{" "}
        {(currency === code && rate) || latest(currency) || "missing"}
      </p>
      <button
        className="primary"
        disabled={
          busy ||
          !day ||
          !amount ||
          !codes.includes(currency) ||
          (type === "TRANSFER" ? !target : !category)
        }
        onClick={async () => {
          if (
            await send("foreign", {
              foreign: {
                account,
                code: currency,
                day: epoch,
                type,
                amount,
                category: category || null,
                destination: type === "TRANSFER" ? target : null,
                rate: currency === code ? rate : "",
                targetRate: destRate,
                fee: type === "TRANSFER" ? fee : "",
                note,
              },
            })
          )
            value("");
        }}
      >
        Record transaction
      </button>
    </section>
  );
}
