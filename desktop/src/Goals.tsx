import { useState } from "react";
import { type Book, money, cents, shift } from "./model";
import type { Commit } from "./main";

export function Goals({
  b,
  busy,
  commit,
  dirty,
}: {
  b: Book;
  busy: boolean;
  commit: Commit;
  dirty: (active: boolean) => void;
}) {
  const assets = b.accounts.filter(
    (a) => !a.archived && !["CARD", "DEBT"].includes(a.kind),
  );
  const [subject, select] = useState(""),
    [action, set] = useState(""),
    [rev, revision] = useState(b.sequence);
  const [memo, name] = useState(""),
    [actual, amount] = useState(""),
    [account, destination] = useState(""),
    [linked, source] = useState("");
  const [end, deadline] = useState(""),
    [minimum, monthly] = useState("0"),
    [day, date] = useState("");
  const locked = busy || !!action;
  function open(id = "", move = "") {
    const g = b.goals.find((t) => t.id === id);
    dirty(true);
    revision(b.sequence);
    set(move ? "goalMove" : "goal");
    select(id);
    name(move || g?.name || "");
    amount(move ? "" : g?.target || "");
    monthly(g?.monthly ?? "0");
    destination(g?.account ?? assets[0]?.id ?? "");
    source(move ? "" : (g?.funding ?? ""));
    deadline(g?.deadline ?? "");
    date(move ? b.today : (g?.next ?? shift(b.today.slice(0, 7), 1) + "-01"));
  }
  function close() {
    dirty(false);
    set("");
  }
  function state(id: string, verb: string) {
    if (
      verb === "cancel" &&
      !confirm(
        "Cancel the goal and release all reservations? No money will move.",
      )
    )
      return;
    commit({
      sequence: b.sequence,
      action: "goalState",
      subject: id,
      memo: verb,
      confirmed: true,
    });
  }
  async function submit() {
    if (
      action === "goal" &&
      Number(minimum) > 0 &&
      !confirm(
        linked
          ? "Record a monthly transfer and reserve it, including missed dates?"
          : "Reserve funds automatically each month, including missed dates?",
      )
    )
      return;
    if (
      action === "goalMove" &&
      linked &&
      !confirm("Transfer this amount to the goal account and reserve it?")
    )
      return;
    if (
      await commit({
        action,
        sequence: rev,
        memo,
        subject,
        account,
        day,
        end,
        linked,
        minimum,
        actual,
        confirmed: true,
      })
    )
      close();
  }
  return (
    <>
      <section className="work">
        <div className="actions">
          <h2>Savings goals</h2>
          <button
            className="primary"
            disabled={locked || !assets.length}
            onClick={() => open()}
          >
            Create goal
          </button>
        </div>
        <p>
          Reservations stay in the account. They do not increase your net worth.
        </p>
        {b.goals.map((g) => (
          <article key={g.id} className="sheet">
            <h3>
              {g.name} · {b.accounts.find((a) => a.id === g.account)?.name}
            </h3>
            <p>
              Reserved {money(g.saved)} of {money(g.target)} · Free balance{" "}
              {money(g.free)}
            </p>
            {g.cancelled ? (
              <b>Cancelled</b>
            ) : (
              <>
                {cents(g.free) < 0n && (
                  <p role="alert">Reservations exceed available funds.</p>
                )}
                {cents(g.saved) >= cents(g.target) && <b>Goal reached</b>}
                {g.deadline && g.needed && (
                  <p>
                    Due {g.deadline} · {money(g.needed)} needed monthly
                  </p>
                )}
                {g.finish && (
                  <p>
                    Projected finish {g.finish} · {money(g.monthly)} every month
                  </p>
                )}
                <div className="actions">
                  <button
                    disabled={locked || g.paused}
                    onClick={() => open(g.id, "add")}
                  >
                    Add funds
                  </button>
                  <button
                    disabled={locked || !cents(g.saved)}
                    onClick={() => open(g.id, "release")}
                  >
                    Release funds
                  </button>
                  <button disabled={locked} onClick={() => open(g.id)}>
                    Edit goal
                  </button>
                  <button
                    disabled={locked}
                    onClick={() => state(g.id, g.paused ? "resume" : "pause")}
                  >
                    {g.paused ? "Resume" : "Pause"}
                  </button>
                  <button
                    disabled={locked}
                    onClick={() => state(g.id, "cancel")}
                  >
                    Cancel goal
                  </button>
                </div>
              </>
            )}
            <details>
              <summary>Progress history</summary>
              {g.history.map((h, i) => (
                <p key={i}>{h}</p>
              ))}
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
            <p>Ledger changed. Reopen for current balances.</p>
          ) : (
            <>
              {action === "goal" ? (
                <>
                  <label>
                    Goal name
                    <input
                      value={memo}
                      onChange={(e) => name(e.target.value)}
                    />
                  </label>
                  <label>
                    Held in
                    <select
                      value={account}
                      onChange={(e) => {
                        destination(e.target.value);
                        source("");
                      }}
                    >
                      {assets.map((a) => (
                        <option key={a.id} value={a.id}>
                          {a.name}
                        </option>
                      ))}
                    </select>
                  </label>
                  <small>Changing accounts moves the reservation only.</small>
                  <label>
                    Deadline (optional)
                    <input
                      type="date"
                      value={end}
                      onChange={(e) => deadline(e.target.value)}
                    />
                  </label>
                  <label>
                    Monthly reservation (0 disables)
                    <input
                      value={minimum}
                      onChange={(e) => monthly(e.target.value)}
                    />
                  </label>
                  {Number(minimum) > 0 && (
                    <label>
                      Funding
                      <select
                        value={linked}
                        onChange={(e) => source(e.target.value)}
                      >
                        <option value="">Reserve existing money</option>
                        {assets
                          .filter((a) => a.id !== account)
                          .map((a) => (
                            <option key={a.id} value={a.id}>
                              Transfer from {a.name}
                            </option>
                          ))}
                      </select>
                      Next reservation
                      <input
                        type="date"
                        value={day}
                        onChange={(e) => date(e.target.value)}
                      />
                    </label>
                  )}
                </>
              ) : memo === "add" ? (
                <label>
                  Source
                  <select
                    value={linked}
                    onChange={(e) => source(e.target.value)}
                  >
                    <option value="">Earmark existing funds</option>
                    {assets
                      .filter((a) => a.id !== account)
                      .map((a) => (
                        <option key={a.id} value={a.id}>
                          Transfer from {a.name}
                        </option>
                      ))}
                  </select>
                </label>
              ) : (
                <p>Release reserved funds without transferring money.</p>
              )}
              <label>
                {action === "goal" ? "Goal target" : "Amount in taka"}
                <input
                  value={actual}
                  onChange={(e) => amount(e.target.value)}
                />
              </label>
              <button
                disabled={busy || !memo.trim() || !actual || !minimum}
                className="primary"
                onClick={submit}
              >
                {action === "goal"
                  ? "Save goal"
                  : memo === "release"
                    ? "Confirm release"
                    : linked
                      ? "Transfer and reserve"
                      : "Reserve funds"}
              </button>
            </>
          )}
        </section>
      )}
    </>
  );
}
