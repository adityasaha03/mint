import { useState } from "react";
import { money, type Book, type BankPeriod } from "./model";
import type { Commit } from "./main";
type Props = {
  b: Book;
  busy: boolean;
  commit: Commit;
  dirty: (d: boolean) => void;
};
export function BankPlans({ b, busy, commit, dirty }: Props) {
  const accounts = b.accounts.filter((a) => !a.archived);
  const [action, setAction] = useState(""),
    [subject, select] = useState(""),
    [rev, setRev] = useState(b.sequence);
  const [memo, name] = useState(""),
    [kind, choose] = useState("EARNED"),
    [account, source] = useState(""),
    [linked, cat] = useState("");
  const [day, date] = useState(b.today),
    [actual, amount] = useState(""),
    [every, interval] = useState("1"),
    [tax, withhold] = useState("0");
  const [auto, authorize] = useState(false),
    [compound, compounding] = useState(false),
    [basis, method] = useState("MONTHLY");
  const categories = (kind: string) =>
    b.categories.filter(
      (c) =>
        !c.archived && c.type === (kind === "EARNED" ? "INCOME" : "EXPENSE"),
    );
  const creating = action === "bankCreate",
    closing = action === "bankClose",
    resolving = action === "bankResolve";
  const interest = kind === "OWED" || kind === "EARNED";
  function open(type: string, key = "", value = "") {
    dirty(true);
    setRev(b.sequence);
    setAction(type);
    select(key);
    date(b.today);
    amount(value);
    name("");
    choose("EARNED");
    source(accounts[0]?.id ?? "");
    cat(categories("EARNED")[0]?.id ?? "");
    authorize(false);
    compounding(false);
    method("MONTHLY");
    withhold("0");
    interval("1");
  }
  function close() {
    dirty(false);
    setAction("");
  }
  async function save() {
    if (
      (closing || resolving || auto) &&
      !confirm(
        closing
          ? "Stop fees and prorate any final interest at this date?"
          : resolving
            ? "Save the actual amount against this event?"
            : "Post eligible amounts automatically, including past periods?",
      )
    )
      return;
    if (
      await commit({
        action,
        subject,
        account,
        day,
        linked: creating ? linked : "",
        memo,
        sequence: rev,
        every: Number(every),
        actual,
        confirmed: true,
        bank: creating
          ? {
              kind,
              basis,
              auto,
              compound: interest && compound,
              tax: kind === "EARNED" ? tax : "0",
            }
          : null,
      })
    )
      close();
  }
  const disabled = busy || !!action;
  function period(e: BankPeriod) {
    return (
      <article key={e.key} className="sheet">
        <b>
          {e.day} · {e.status}
        </b>
        <p>
          Gross {money(e.gross)} · Withheld {money(e.tax)} · Net estimate{" "}
          {money(e.net)}
        </p>
        {e.actual && <p>Actual {money(e.actual)}</p>}
        {!e.skipped && (
          <div className="actions">
            <button
              disabled={disabled}
              onClick={() => open("bankResolve", e.key, e.actual ?? e.net)}
            >
              {e.pending ? "Confirm posting" : "Correct amount"}
            </button>
            {e.matches.map((id) => (
              <button
                key={id}
                disabled={disabled}
                onClick={() => {
                  if (confirm("Link this existing transaction?"))
                    commit({
                      sequence: b.sequence,
                      action: "bankResolve",
                      subject: e.key,
                      linked: id,
                      confirmed: true,
                    });
                }}
              >
                Link{" "}
                {money(b.records.find((r) => r.input.id === id)!.input.amount)}
              </button>
            ))}
            {e.pending && (
              <button
                disabled={disabled}
                onClick={() => {
                  if (confirm("Skip this posting?"))
                    commit({
                      sequence: b.sequence,
                      action: "bankResolve",
                      subject: e.key,
                      memo: "skip",
                      confirmed: true,
                    });
                }}
              >
                Skip
              </button>
            )}
          </div>
        )}
      </article>
    );
  }
  return (
    <>
      <section className="work">
        <div className="actions">
          <h2>Interest and fees</h2>
          <button
            disabled={disabled}
            onClick={() => commit({ action: "scan", sequence: b.sequence })}
          >
            Check due
          </button>
          <button
            className="primary"
            disabled={disabled || !accounts.length}
            onClick={() => open("bankCreate")}
          >
            New bank plan
          </button>
        </div>
        <p>
          Estimates use posted balances. Corrections update the same ledger
          entry.
        </p>
        {b.bank.map((p) => (
          <article key={p.id} className="sheet">
            <h3>
              {p.name} · {p.account}
            </h3>
            <p>
              {p.kind.replaceAll("_", " ").toLowerCase()} · every {p.months}{" "}
              month(s) · {p.automatic ? "automatic" : "review"}
            </p>
            {p.next && (
              <p>
                Estimate for {p.next.day} · {money(p.next.net)}
              </p>
            )}
            {p.closed ? (
              <p>Closing date {p.closed}</p>
            ) : (
              <div className="actions">
                {p.kind !== "FIXED_FEE" && (
                  <button
                    disabled={disabled}
                    onClick={() => open("bankRate", p.id)}
                  >
                    Change rate
                  </button>
                )}
                <button
                  disabled={disabled}
                  onClick={() => open("bankClose", p.id)}
                >
                  Close plan
                </button>
              </div>
            )}
            {p.events.filter((e) => e.pending).map(period)}
            <details>
              <summary>Rates and history</summary>
              <p>
                {p.basis} · {p.compound ? "monthly compounding" : "simple"}
              </p>
              {Object.entries(p.rates).map(([d, r]) => (
                <p key={d}>
                  {d} · {r}%
                </p>
              ))}
              {p.events.filter((e) => !e.pending).map(period)}
            </details>
          </article>
        ))}
      </section>
      {action && (
        <section className="panel">
          <button disabled={busy} onClick={close}>
            Close
          </button>
          {b.sequence !== rev ? (
            <p>Ledger changed. Reopen to review.</p>
          ) : (
            <>
              {creating && (
                <>
                  <label>
                    Plan name
                    <input
                      value={memo}
                      onChange={(e) => name(e.target.value)}
                    />
                  </label>
                  <label>
                    Calculation
                    <select
                      value={kind}
                      onChange={(e) => {
                        choose(e.target.value);
                        cat(categories(e.target.value)[0]?.id ?? "");
                        amount("");
                      }}
                    >
                      <option value="EARNED">
                        Interest on positive balances
                      </option>
                      <option value="OWED">Interest on debt</option>
                      <option value="FIXED_FEE">Fixed fee</option>
                      <option value="PERCENT_FEE">
                        Percentage of closing balance
                      </option>
                    </select>
                  </label>
                  <label>
                    Account
                    <select
                      value={account}
                      onChange={(e) => source(e.target.value)}
                    >
                      {accounts.map((a) => (
                        <option key={a.id} value={a.id}>
                          {a.name}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    Category
                    <select
                      value={linked}
                      onChange={(e) => cat(e.target.value)}
                    >
                      {categories(kind).map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.label}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    Months between postings
                    <input
                      type="number"
                      min="1"
                      max="120"
                      value={every}
                      onChange={(e) => interval(e.target.value)}
                    />
                  </label>
                  {interest && (
                    <>
                      <label>
                        Basis
                        <select
                          value={basis}
                          onChange={(e) => method(e.target.value)}
                        >
                          {[
                            "MONTHLY",
                            "ACTUAL_YEAR",
                            "DAYS_365",
                            "DAYS_360",
                          ].map((x) => (
                            <option key={x}>{x}</option>
                          ))}
                        </select>
                      </label>
                      <label>
                        <input
                          type="checkbox"
                          checked={compound}
                          onChange={(e) => compounding(e.target.checked)}
                        />{" "}
                        Compound monthly
                      </label>
                    </>
                  )}
                  {kind === "EARNED" && (
                    <label>
                      Withholding (%)
                      <input
                        value={tax}
                        onChange={(e) => withhold(e.target.value)}
                      />
                    </label>
                  )}
                  <label>
                    <input
                      type="checkbox"
                      checked={auto}
                      onChange={(e) => authorize(e.target.checked)}
                    />{" "}
                    Automatically post eligible amounts
                  </label>
                </>
              )}
              {!resolving && (
                <label>
                  {creating ? "Accrual starts" : "Effective date"}
                  <input
                    type="date"
                    value={day}
                    onChange={(e) => date(e.target.value)}
                  />
                </label>
              )}
              {!closing && (
                <label>
                  {resolving
                    ? "Bank amount"
                    : kind === "FIXED_FEE"
                      ? "Fee in taka"
                      : creating && interest
                        ? "Annual rate (%)"
                        : "Rate (%)"}
                  <input
                    value={actual}
                    onChange={(e) => amount(e.target.value)}
                  />
                </label>
              )}
              <button
                className="primary"
                disabled={
                  busy ||
                  !day ||
                  (!closing && !actual) ||
                  (creating && (!memo.trim() || !linked))
                }
                onClick={save}
              >
                {creating
                  ? "Save bank plan"
                  : resolving
                    ? "Save amount"
                    : "Apply"}
              </button>
            </>
          )}
        </section>
      )}
    </>
  );
}
