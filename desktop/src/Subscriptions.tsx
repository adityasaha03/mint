import { useState } from "react";
import { money, shift, title, type Book } from "./model";
import type { Commit } from "./main";
type Props = {
  b: Book;
  busy: boolean;
  commit: Commit;
  dirty: (d: boolean) => void;
};

export function Subscriptions({ b, busy, commit, dirty }: Props) {
  const services = b.rules
    .filter((r) => r.annual !== null)
    .sort((a, b) => (a.next ?? "z").localeCompare(b.next ?? "z"));
  const accounts = b.accounts.filter((a) => !a.archived),
    categories = b.categories.filter(
      (c) => c.type === "EXPENSE" && !c.archived,
    );
  const [selected, select] = useState(""),
    [rev, revision] = useState(b.sequence);
  const [memo, name] = useState(""),
    [actual, price] = useState(""),
    [note, notes] = useState("");
  const [account, source] = useState(""),
    [linked, category] = useState("");
  const [day, date] = useState(""),
    [trial, free] = useState(false);
  const [notice, days] = useState("3"),
    [mode, posting] = useState("REVIEW"),
    [cadence, interval] = useState("MONTHLY");
  function open(id: string) {
    select(id);
    revision(b.sequence);
    dirty(true);
    name("");
    notes("");
    price("");
    free(false);
    days("3");
    source(accounts[0]?.id ?? "");
    category(categories[0]?.id ?? "");
    posting("REVIEW");
    interval("MONTHLY");
    date(
      services.find((r) => r.id === id)?.next ??
        shift(b.today.slice(0, 7), 1) + "-01",
    );
  }
  function close() {
    dirty(false);
    select("");
  }
  const creating = selected === "new";
  async function save() {
    if (
      creating &&
      mode === "AUTOMATIC" &&
      !confirm("Post renewals automatically, including missed dates?")
    )
      return;
    if (
      !creating &&
      !confirm(
        "Use this price for future renewals from the selected date? Earlier payments will stay unchanged.",
      )
    )
      return;
    const data = creating
      ? {
          action: "subscribe",
          memo,
          note,
          account,
          linked,
          trial,
          mode,
          cadence,
          noticeDays: Number(notice),
          confirmed: mode === "AUTOMATIC",
        }
      : { action: "price", subject: selected };
    if (await commit({ ...data, actual, day, sequence: rev })) close();
  }
  return (
    <>
      <section className="work">
        <div className="actions">
          <h2>Subscriptions</h2>
          <button
            className="primary"
            disabled={
              busy || !!selected || !accounts.length || !categories.length
            }
            onClick={() => open("new")}
          >
            Add subscription
          </button>
        </div>
        <p>
          Projections use the next renewal price. Manage pending payments,
          pauses and cancellations in Recurring.
        </p>
        {!services.length && (
          <p>
            Add a service or mark an existing recurring expense as a
            subscription.
          </p>
        )}
        {services.map((r) => (
          <article key={r.id} className="sheet">
            <div className="actions">
              <b>
                {r.name} · {money(r.amount)}
              </b>
              {r.next && r.editablePrice && (
                <button
                  disabled={busy || !!selected}
                  onClick={() => open(r.id)}
                >
                  Change price
                </button>
              )}
            </div>
            <p>
              {r.account} · {r.category} · {title(r.cadence)} · {title(r.mode)}
            </p>
            <p>
              {r.ended
                ? "Cancelled"
                : r.paused
                  ? "Paused"
                  : r.next
                    ? (r.trial === r.next ? "Trial ends " : "Next renewal ") +
                      r.next
                    : "Finished"}
            </p>
            {r.notice && <strong>{r.notice}</strong>}
            {r.next && !r.paused && (
              <p>
                {money(r.monthly!)} monthly equivalent · {money(r.annual!)}{" "}
                annualized
              </p>
            )}
            {r.note && <p>{r.note}</p>}
            <details>
              <summary>Price history</summary>
              <p>Original price {money(r.original)}</p>
              {Object.entries(r.prices).map(([d, v]) => (
                <p key={d}>
                  {d} · {money(v)}
                </p>
              ))}
            </details>
          </article>
        ))}
      </section>
      {selected && (
        <section className="panel">
          <button disabled={busy} onClick={close}>
            Close
          </button>
          {rev !== b.sequence ? (
            <p>Ledger changed. Reopen to review.</p>
          ) : (
            <>
              {creating ? (
                <>
                  <label>
                    Service name
                    <input
                      value={memo}
                      onChange={(e) => name(e.target.value)}
                    />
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
                      onChange={(e) => category(e.target.value)}
                    >
                      {categories.map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.label}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    Billing interval
                    <select
                      value={cadence}
                      onChange={(e) => interval(e.target.value)}
                    >
                      {["MONTHLY", "YEARLY", "WEEKLY", "DAILY"].map((c) => (
                        <option key={c} value={c}>
                          {title(c)}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    <input
                      type="checkbox"
                      checked={trial}
                      onChange={(e) => free(e.target.checked)}
                    />{" "}
                    Free trial until first payment
                  </label>
                  <label>
                    In-app notice days
                    <input
                      type="number"
                      min="0"
                      max="90"
                      value={notice}
                      onChange={(e) => days(e.target.value)}
                    />
                  </label>
                  <label>
                    Posting
                    <select
                      value={mode}
                      onChange={(e) => posting(e.target.value)}
                    >
                      {["REVIEW", "AUTOMATIC", "REMINDER"].map((c) => (
                        <option key={c} value={c}>
                          {title(c)}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    Note
                    <input
                      value={note}
                      onChange={(e) => notes(e.target.value)}
                    />
                  </label>
                </>
              ) : (
                <h3>{services.find((r) => r.id === selected)?.name}</h3>
              )}
              <label>
                {creating ? "Renewal price" : "New price"}
                <input value={actual} onChange={(e) => price(e.target.value)} />
              </label>
              <label>
                {creating
                  ? "First payment at 09:00 Dhaka time"
                  : "Effective from"}
                <input
                  type="date"
                  min={b.today}
                  value={day}
                  onChange={(e) => date(e.target.value)}
                />
              </label>
              <button
                className="primary"
                disabled={
                  busy ||
                  !actual ||
                  !day ||
                  (creating && (!memo.trim() || !notice))
                }
                onClick={save}
              >
                {creating ? "Save subscription" : "Save future price"}
              </button>
            </>
          )}
        </section>
      )}
    </>
  );
}
