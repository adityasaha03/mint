import { useState } from "react";
import { type Book, type Terms, cents, money, pad } from "./model";
import type { Commit } from "./main";

type Props = {
  b: Book;
  busy: boolean;
  commit: Commit;
  dirty: (d: boolean) => void;
};
const initial: Terms = {
  limit: "",
  pool: "",
  closingDay: 31,
  cutoff: 1439,
  dueDay: 15,
  minimum: "0",
  target: "0",
  window: "PREVIOUS_MONTH",
};

export function CreditCards({ b, busy, commit, dirty }: Props) {
  const accounts = b.accounts.filter((a) => a.kind === "CARD" && !a.archived);
  const [selected, select] = useState(accounts[0]?.id ?? "");
  const [form, edit] = useState<"settings" | "statement" | null>(null);
  const [rev, revision] = useState(b.sequence);
  const [terms, settings] = useState<Terms>(initial);
  const [actual, amount] = useState(""),
    [minimum, min] = useState("0");
  const card = b.cards.find((c) => c.account === selected);
  const account = accounts.find((a) => a.id === selected);
  const update = (changes: Partial<Terms>) =>
    settings({ ...terms, ...changes });
  function close() {
    edit(null);
    dirty(false);
  }
  function start(kind: "settings" | "statement") {
    settings(card?.settings ?? initial);
    amount(card?.reviews[0]?.amount ?? "0");
    min(card?.reviews[0]?.minimum ?? "0");
    revision(b.sequence);
    edit(kind);
    dirty(true);
  }
  async function save() {
    const statement = form === "statement";
    if (
      statement &&
      !confirm("Save this permanent statement snapshot? No money will move.")
    )
      return;
    const action = statement
      ? {
          action: "statement",
          day: card?.reviews[0]?.day,
          actual,
          minimum,
          confirmed: true,
        }
      : { action: "card", settings: terms };
    if (await commit({ ...action, sequence: rev, account: selected })) close();
  }
  return (
    <>
      <section className="work">
        <h2>Credit cards</h2>
        {!accounts.length && (
          <p>Create a card account on the phone to get started.</p>
        )}
        <div className="actions">
          {accounts.map((a) => (
            <button
              key={a.id}
              disabled={!!form || busy}
              className={a.id === selected ? "primary" : ""}
              onClick={() => select(a.id)}
            >
              {a.name}
            </button>
          ))}
        </div>
        {account && (
          <div className="actions">
            <h3>{account.name}</h3>
            <button disabled={!!form || busy} onClick={() => start("settings")}>
              Card settings
            </button>
          </div>
        )}
        {card && account ? (
          <>
            <article className="sheet">
              <h3>
                Outstanding {money(card.outstanding)} · Credit{" "}
                {money(card.credit)}
              </h3>
              <p>
                {card.settings.pool
                  ? "Shared · " + card.settings.pool
                  : "Limit"}{" "}
                {money(card.settings.limit)} · Used {money(card.used)} (
                {card.utilization}%)
              </p>
              <b>
                {cents(card.available) < 0n
                  ? "Over limit by " + money(-cents(card.available))
                  : "Available " + money(card.available)}
              </b>
              {cents(card.settings.target) > 0n && (
                <p>
                  {card.settings.window === "PREVIOUS_MONTH"
                    ? "Previous month"
                    : "30-day average over 90 days"}{" "}
                  · {money(card.spend)} of {money(card.settings.target)}
                </p>
              )}
            </article>
            {!card.reviews.length && (
              <p>No completed cycle since account opening.</p>
            )}
            {card.reviews.map((r) => (
              <article className="sheet" key={r.day}>
                <div className="actions">
                  <b>
                    {r.saved ? "Recorded statement" : "Estimate"} · {r.day}{" "}
                    {r.cutoff}
                  </b>
                  {!r.saved && (
                    <button
                      disabled={busy || !!form}
                      onClick={() => start("statement")}
                    >
                      Record issued statement
                    </button>
                  )}
                </div>
                <p>
                  Closing debt {money(r.amount)} · Payments since{" "}
                  {money(r.paid)} · Eligible refunds {money(r.refunded)}
                </p>
                <b>
                  {r.overdue ? "Overdue" : "Remaining"} {money(r.remaining)} ·
                  Minimum left {money(r.minimumLeft)} · Due {r.due}
                </b>
                {r.changed && (
                  <p role="alert">
                    Recorded statement differs from the ledger. Check earlier
                    transactions.
                  </p>
                )}
              </article>
            ))}
          </>
        ) : (
          account && (
            <p>
              Set a credit limit and billing dates to preview the last completed
              cycle.
            </p>
          )
        )}
      </section>
      <section className="panel">
        {form ? (
          <>
            <button disabled={busy} onClick={close}>
              Close
            </button>
            {rev !== b.sequence ? (
              <p>Ledger changed. Reopen the form to review updated balances.</p>
            ) : (
              <>
                {form === "settings" ? (
                  <>
                    <label>
                      Credit limit
                      <input
                        value={terms.limit}
                        onChange={(e) => update({ limit: e.target.value })}
                      />
                    </label>
                    <label>
                      Shared limit name
                      <input
                        value={terms.pool}
                        onChange={(e) => update({ pool: e.target.value })}
                      />
                    </label>
                    <small>
                      Use a matching name and limit on each card in a group.
                    </small>
                    <label>
                      Closing day
                      <input
                        type="number"
                        min="1"
                        max="31"
                        value={terms.closingDay || ""}
                        onChange={(e) =>
                          update({ closingDay: Number(e.target.value) })
                        }
                      />
                    </label>
                    <label>
                      Include through (Dhaka)
                      <input
                        type="time"
                        value={
                          pad(Math.floor(terms.cutoff / 60)) +
                          ":" +
                          pad(terms.cutoff % 60)
                        }
                        onChange={(e) => {
                          if (e.target.value)
                            update({ cutoff: e.target.valueAsNumber / 60000 });
                        }}
                      />
                    </label>
                    <label>
                      Due day
                      <input
                        type="number"
                        min="1"
                        max="31"
                        value={terms.dueDay || ""}
                        onChange={(e) =>
                          update({ dueDay: Number(e.target.value) })
                        }
                      />
                    </label>
                    <label>
                      Estimated minimum
                      <input
                        value={terms.minimum}
                        onChange={(e) => update({ minimum: e.target.value })}
                      />
                    </label>
                    <label>
                      Spend target (0 disables)
                      <input
                        value={terms.target}
                        onChange={(e) => update({ target: e.target.value })}
                      />
                    </label>
                    <label>
                      Period
                      <select
                        value={terms.window}
                        onChange={(e) => update({ window: e.target.value })}
                      >
                        <option value="PREVIOUS_MONTH">Previous month</option>
                        <option value="AVERAGE_90_DAYS">90-day average</option>
                      </select>
                    </label>
                  </>
                ) : (
                  <>
                    <label>
                      Issued debt
                      <input
                        value={actual}
                        onChange={(e) => amount(e.target.value)}
                      />
                    </label>
                    <label>
                      Issued minimum
                      <input
                        value={minimum}
                        onChange={(e) => min(e.target.value)}
                      />
                    </label>
                    <p>
                      Check the bill before saving. This snapshot is permanent.
                    </p>
                  </>
                )}
                <button className="primary" disabled={busy} onClick={save}>
                  {form === "settings"
                    ? "Save card settings"
                    : "Confirm statement"}
                </button>
              </>
            )}
          </>
        ) : (
          <>
            <h3>Payments received</h3>
            {card?.payments.map((id) => {
              const r = b.records.find((r) => r.input.id === id)!;
              return (
                <p key={id}>
                  {r.input.day} · {r.title} · {money(r.legs[selected])}
                </p>
              );
            })}
          </>
        )}
      </section>
    </>
  );
}
