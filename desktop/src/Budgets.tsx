import { useState, useEffect } from "react";
import { money, type Book } from "./model";
import type { Commit } from "./main";
type Settings = {
  start: string;
  allocation: string;
  days: number;
  rollover: boolean;
  cap: number | null;
  warn: number;
};
type Window = {
  start: string;
  end: string;
  base: string;
  carry: string;
  limit: string;
  spent: string;
  left: string;
  allowance: string;
  days: number;
  pace: string;
  percent: string | null;
  warning: boolean;
};
type Limit = {
  id: string;
  label: string;
  category: string | null;
  period: Window | null;
  next: Window | null;
  overridden: boolean;
  settings: Settings;
};
type Dashboard = {
  limits: Limit[];
  children: { label: string; spent: string; limit: string }[];
};
type Props = {
  b: Book;
  commit: Commit;
  dirty: (d: boolean) => void;
  busy: boolean;
  preview: (body: object) => Promise<string>;
};
export function Budgets({ b, commit, dirty, busy, preview }: Props) {
  const [day, date] = useState(b.today),
    [view, show] = useState<Dashboard | null>(null),
    [pending, stage] = useState<Dashboard | null>(null);
  const [action, edit] = useState(""),
    [rev, revision] = useState(b.sequence),
    [error, warn] = useState(""),
    [checking, check] = useState(false);
  const [subject, select] = useState(""),
    [linked, scope] = useState(""),
    [actual, amount] = useState("");
  const defaults: Settings = {
    start: day.slice(0, 7) + "-01",
    allocation: "",
    days: 0,
    rollover: false,
    cap: null,
    warn: 80,
  };
  const [budget, settings] = useState(defaults);
  const data = {
    sequence: rev,
    operation: "preview",
    action,
    day,
    subject,
    linked,
    actual,
    budget,
  };
  useEffect(() => {
    let current = true;
    show(null);
    stage(null);
    warn("");
    if (day)
      preview({
        sequence: b.sequence,
        operation: "preview",
        action: "inspect",
        day,
      })
        .then((t) => {
          if (current) show(JSON.parse(t));
        })
        .catch((e) => {
          if (current) warn(e.message);
        });
    return () => {
      current = false;
    };
  }, [day, b.sequence]);
  function start(type: string, r?: Limit) {
    stage(null);
    warn("");
    edit(type);
    revision(b.sequence);
    dirty(true);
    select(r?.id ?? "");
    scope(r?.category ?? "");
    settings(r?.settings ?? defaults);
    amount(r?.period?.base ?? "");
  }
  function close() {
    edit("");
    dirty(false);
    stage(null);
    warn("");
  }
  function update(p: Partial<Settings>) {
    settings({ ...budget, ...p });
  }
  async function inspect() {
    check(true);
    warn("");
    try {
      stage(JSON.parse(await preview(data)));
    } catch (e) {
      warn((e as Error).message);
    } finally {
      check(false);
    }
  }
  const locked = !!action || busy;
  return (
    <>
      <section className="work">
        <div className="actions">
          <h2>Budgets</h2>
          <input
            type="date"
            aria-label="View budget date"
            value={day}
            disabled={locked}
            onChange={(e) => date(e.target.value)}
          />
          <button
            className="primary"
            disabled={!view || locked}
            onClick={() => start("limit")}
          >
            New budget
          </button>
        </div>
        {error && <p role="alert">{error}</p>}
        {pending && (
          <p>Preview only · future carry depends on actual spending.</p>
        )}
        {(pending ?? view)?.limits.map((r) => {
          const w = r.period;
          return (
            <article className="sheet" key={r.id}>
              <div className="actions">
                <h3>{r.label}</h3>
                <button disabled={locked} onClick={() => start("limit", r)}>
                  Edit budget
                </button>
                <button
                  disabled={locked}
                  onClick={() => start("removeLimit", r)}
                >
                  Remove
                </button>
              </div>
              {w ? (
                <>
                  <p>
                    {w.start} – {w.end} {r.overridden ? "· Override" : ""}
                  </p>
                  <b>
                    Spent {money(w.spent)} of {money(w.limit)} ·{" "}
                    {w.percent === null ? "Zero allocation" : w.percent + "%"}{" "}
                    {w.warning ? "· Threshold reached" : ""}
                  </b>
                  <p>
                    Carried {money(w.carry)} · Remaining {money(w.left)} · Daily
                    pace {money(w.pace)}
                  </p>
                  <p>
                    Daily allowance {money(w.allowance)} · {w.days} days left
                  </p>
                  <button
                    disabled={locked}
                    onClick={() => start("override", r)}
                  >
                    Change this period
                  </button>
                </>
              ) : (
                <p>Starts {r.settings.start}</p>
              )}
              {r.next && (
                <p>
                  {w ? "Next" : "First"} projected limit {money(r.next.limit)} ·{" "}
                  {r.next.start}
                </p>
              )}
            </article>
          );
        })}
        {(pending ?? view)?.children.map((r) => (
          <p key={r.label}>
            {r.label} · child budgets {money(r.spent)} of {money(r.limit)}
          </p>
        ))}
      </section>
      {action && (
        <section className="panel">
          <button disabled={checking || busy} onClick={close}>
            Close
          </button>
          {rev !== b.sequence ? (
            <p>Ledger changed. Close and review the new figures.</p>
          ) : (
            <>
              <fieldset
                disabled={checking || busy}
                onChange={() => stage(null)}
              >
                {action === "removeLimit" ? (
                  <p>
                    Remove this budget and its overrides? Transactions stay in
                    the ledger.
                  </p>
                ) : action === "override" ? (
                  <label>
                    Period allocation (blank resets)
                    <input
                      value={actual}
                      onChange={(e) => amount(e.target.value)}
                    />
                  </label>
                ) : (
                  <>
                    <label>
                      Scope
                      <select
                        disabled={!!subject}
                        value={linked}
                        onChange={(e) => scope(e.target.value)}
                      >
                        <option value="">Overall</option>
                        {b.categories
                          .filter((c) => !c.archived && c.type === "EXPENSE")
                          .map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.label}
                            </option>
                          ))}
                      </select>
                    </label>
                    <label>
                      Base allocation
                      <input
                        value={budget.allocation}
                        onChange={(e) => update({ allocation: e.target.value })}
                      />
                    </label>
                    <label>
                      First day
                      <input
                        type="date"
                        value={budget.start}
                        onChange={(e) => update({ start: e.target.value })}
                      />
                    </label>
                    <label>
                      Days (0 monthly, 7 weekly)
                      <input
                        type="number"
                        min="0"
                        max="366"
                        value={budget.days}
                        onChange={(e) =>
                          update({ days: Number(e.target.value) })
                        }
                      />
                    </label>
                    <label>
                      Warning percentage
                      <input
                        type="number"
                        min="1"
                        max="100"
                        value={budget.warn}
                        onChange={(e) =>
                          update({ warn: Number(e.target.value) })
                        }
                      />
                    </label>
                    <label>
                      <input
                        type="checkbox"
                        checked={budget.rollover}
                        onChange={(e) => update({ rollover: e.target.checked })}
                      />{" "}
                      Carry unused funds
                    </label>
                    {budget.rollover && (
                      <label>
                        Cap % of next allocation (optional)
                        <input
                          value={budget.cap ?? ""}
                          type="number"
                          min="0"
                          max="100"
                          onChange={(e) =>
                            update({
                              cap:
                                e.target.value === ""
                                  ? null
                                  : Number(e.target.value),
                            })
                          }
                        />
                      </label>
                    )}
                  </>
                )}
              </fieldset>
              {pending ? (
                <button
                  disabled={busy}
                  className="primary"
                  onClick={async () => {
                    const { operation, ...body } = data;
                    if (await commit({ ...body, confirmed: true })) close();
                  }}
                >
                  Confirm change
                </button>
              ) : (
                <button
                  disabled={checking || busy}
                  className="primary"
                  onClick={inspect}
                >
                  Preview budget
                </button>
              )}
            </>
          )}
        </section>
      )}
    </>
  );
}
