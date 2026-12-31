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
      <article className="sheet">
        <h3>{name}</h3>
        {list.map((p) => (
          <button
            className="breakdown"
            key={p.name}
            onClick={() => set({ ...q, [field]: p.name })}
          >
            <span>{p.name}</span>
            <small>{p.share}</small>
            <b>{p.value}</b>
          </button>
        ))}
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
          <p>
            {r.period} · {r.scope}
          </p>
          <h1>{r.total}</h1>
          <p>
            {r.change} vs {r.previous} · {r.comparison}{" "}
            {r.partial && "· Partial period"}
          </p>
          <p>
            Income {r.income} · Expenses {r.expenses} · Savings {r.savings} ·
            Average {r.average}
          </p>
          <small>{r.basis}</small>
          {r.missing > 0 && (
            <p role="alert">
              {r.missing} missing conversions. Add a dated rate.
            </p>
          )}
          <div className="twocol">
            <article className="sheet">
              <h3>Six months</h3>
              {chart === "Heatmap" ? (
                <div className="actions">
                  {r.days.map((p) => (
                    <button
                      key={p.name}
                      title={p.value}
                      onClick={() => set({ ...q, day: p.name })}
                    >
                      <svg width="13" height="13">
                        <rect
                          width="13"
                          height="13"
                          fill="currentColor"
                          opacity={0.15 + 0.85 * Math.abs(p.weight)}
                        />
                      </svg>
                      {p.name} · {p.value}
                    </button>
                  ))}
                </div>
              ) : (
                <>
                  {chart !== "Table" && (
                    <svg
                      className="trend6"
                      viewBox="0 0 360 140"
                      role="img"
                      aria-label="Six months, exact values below"
                    >
                      <path stroke="currentColor" opacity=".3" d="M0 72H360" />
                      {chart === "Line" && (
                        <polyline
                          points={r.bars
                            .map((p, i) =>
                              [30 + 60 * i, 72 - p.weight * 65].join(","),
                            )
                            .join(" ")}
                          fill="none"
                          stroke="var(--accent)"
                          strokeWidth="3"
                        />
                      )}
                      {r.bars.map((p, i) => (
                        <g key={p.name} onClick={() => select(p.name)}>
                          <rect
                            width="60"
                            height="140"
                            x={60 * i}
                            fill="transparent"
                          />
                          {chart === "Line" ? (
                            <circle
                              cx={30 + 60 * i}
                              cy={72 - p.weight * 65}
                              r="5"
                              fill="var(--accent)"
                            />
                          ) : (
                            <rect
                              x={60 * i + 13}
                              y={72 - Math.max(0, p.weight) * 65}
                              width="34"
                              height={Math.abs(p.weight) * 65}
                              rx="4"
                              fill={i === 5 ? "var(--accent)" : "var(--muted)"}
                            />
                          )}
                        </g>
                      ))}
                    </svg>
                  )}
                  {r.bars.map((p) => (
                    <button
                      key={p.name}
                      className="breakdown"
                      onClick={() => select(p.name)}
                    >
                      {p.name}
                      <b>{p.value}</b>
                    </button>
                  ))}
                </>
              )}
            </article>
            {ranking("Categories", r.categories, "category")}
          </div>
          {!r.rows.length && <p>No posted activity for this selection.</p>}
          {ranking("Merchants", r.merchants, "merchant")}
          {r.rows.map((row, i) => (
            <button key={i} className="breakdown" onClick={() => open(row.id)}>
              <span>
                {row.day} · {row.title} · {row.account}
                <br />
                {[row.note, row.merchant, row.tags, row.original]
                  .filter(Boolean)
                  .join(" · ")}
              </span>
              <b>{row.amount}</b>
            </button>
          ))}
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
              <b>{a[2]}</b>
            </div>
          ))}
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
