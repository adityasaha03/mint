import { useState } from "react";
import { money, cents, shift, type Book } from "./model";
import type { Commit } from "./main";

export function Installments({
  b,
  busy,
  commit,
  dirty,
}: {
  b: Book;
  busy: boolean;
  commit: Commit;
  dirty: (d: boolean) => void;
}) {
  const assets = b.accounts.filter(
    (a) => !a.archived && !["CARD", "DEBT"].includes(a.kind),
  );
  const [key, select] = useState(""),
    [rev, sequence] = useState(b.sequence);
  const [day, date] = useState(b.today),
    [actual, amount] = useState("0"),
    [fee, charge] = useState("0");
  const [count, term] = useState("12"),
    [account, source] = useState("");
  const find = (id: string) => b.records.find((r) => r.input.id === id);
  const sale = find(key),
    plan = b.plans.find((p) => p.purchase === key);
  const label = (id: string) => b.accounts.find((a) => a.id === id)?.name;
  const open = (id: string) => {
    if (key && !confirm("Discard the current form?")) return;
    const p = b.plans.find((p) => p.purchase === id);
    select(id);
    dirty(true);
    sequence(b.sequence);
    date(p ? b.today : shift(b.today.slice(0, 7), 1) + "-01");
    amount(p ? (Object.values(p.upcoming)[0] ?? "0") : "0");
    source(p?.source ?? assets[0]?.id ?? "");
    term("12");
    charge("0");
  };
  const close = () => {
    select("");
    dirty(false);
  };
  async function save() {
    if (
      !confirm(
        plan
          ? "Record this transfer and any fee?"
          : "Create this plan and transfer the down payment on the purchase date?",
      )
    )
      return;
    if (
      await commit({
        sequence: rev,
        action: plan ? "principal" : "finance",
        subject: key,
        actual,
        fee,
        account,
        day,
        count: Number(count),
        confirmed: true,
      })
    )
      close();
  }
  return (
    <>
      <section className="work">
        <h2>Installment plans</h2>
        {b.plans.map((p) => (
          <article key={p.purchase} className="sheet">
            <div className="actions">
              <b>
                {find(p.purchase)?.title} ·{" "}
                {label(find(p.purchase)?.input.account ?? "")}
              </b>
              <button disabled={busy} onClick={() => open(p.purchase)}>
                View plan
              </button>
            </div>
            <p>
              Remaining {money(p.remaining)} · Paid {money(p.paid)} · Refunds{" "}
              {money(p.refunded)}
            </p>
            <small>
              {Object.keys(p.upcoming)[0]
                ? "Next due " + Object.keys(p.upcoming)[0]
                : "Settled"}
            </small>
          </article>
        ))}
        <h3>Eligible purchases</h3>
        <p>
          Choose an existing purchase on a card or debt account without prior
          repayments.
        </p>
        {b.eligible.map((id) => {
          const r = find(id)!;
          return (
            <article className="sheet" key={id}>
              <div className="actions">
                <b>
                  {r.title} · {money(r.input.amount)}
                </b>
                <button
                  disabled={busy || !assets.length}
                  onClick={() => open(id)}
                >
                  Start plan
                </button>
              </div>
              <small>
                {label(r.input.account)} · {r.input.day} · {r.input.note}
              </small>
            </article>
          );
        })}
      </section>
      <section className="panel">
        {!key ? (
          <p>Select a purchase or plan to see its details.</p>
        ) : (
          <>
            <button disabled={busy} onClick={close}>
              Close
            </button>
            {rev !== b.sequence || !sale ? (
              <p>
                Ledger changed. Close and reopen this form to review new
                balances.
              </p>
            ) : (
              <>
                <h3>
                  {sale.title} · {money(sale.input.amount)}
                </h3>
                {plan ? (
                  <>
                    <p>
                      Financed {money(plan.financed)} from {label(account)}
                    </p>
                    <p>Remaining {money(plan.remaining)}</p>
                    <button
                      disabled={busy}
                      onClick={async () => {
                        const refund = prompt("Refund amount in taka");
                        if (!refund?.trim()) return;
                        const when = prompt(
                          "Refund date (YYYY-MM-DD)",
                          b.today,
                        );
                        if (
                          when &&
                          confirm(
                            "Credit " +
                              refund +
                              " to " +
                              label(sale.input.account) +
                              " on " +
                              when +
                              "?",
                          ) &&
                          (await commit({
                            action: "installmentRefund",
                            sequence: rev,
                            subject: key,
                            day: when,
                            actual: refund.trim(),
                            confirmed: true,
                          }))
                        )
                          close();
                      }}
                    >
                      Record refund
                    </button>
                  </>
                ) : (
                  <>
                    <label>
                      Pay from
                      <select
                        value={account}
                        onChange={(e) => source(e.target.value)}
                      >
                        {assets.map((a) => (
                          <option key={a.id} value={a.id}>
                            {a.name}
                          </option>
                        ))}
                      </select>
                    </label>
                    <label>
                      Monthly payments
                      <input
                        type="number"
                        min="1"
                        max="360"
                        value={count}
                        onChange={(e) => term(e.target.value)}
                      />
                    </label>
                  </>
                )}
                {(!plan || cents(plan.remaining) > 0n) && (
                  <>
                    <label>
                      {plan ? "Payment date" : "First due date"}
                      <input
                        type="date"
                        value={day}
                        min={sale.input.day}
                        max={plan ? b.today : undefined}
                        onChange={(e) => date(e.target.value)}
                      />
                    </label>
                    <label>
                      {plan ? "Principal" : "Down payment"}
                      <input
                        value={actual}
                        onChange={(e) => amount(e.target.value)}
                      />
                    </label>
                    {plan && (
                      <>
                        <button onClick={() => amount(plan.remaining)}>
                          Fill remaining amount
                        </button>
                        <label>
                          Extra fee
                          <input
                            value={fee}
                            onChange={(e) => charge(e.target.value)}
                          />
                        </label>
                      </>
                    )}
                    <button
                      disabled={busy || !day || !account}
                      className="primary"
                      onClick={save}
                    >
                      {plan ? "Record payment" : "Create plan"}
                    </button>
                  </>
                )}
                {plan && (
                  <>
                    <h3>Upcoming</h3>
                    {Object.entries(plan.upcoming).map(([d, value]) => (
                      <p key={d}>
                        {d} · {money(value)}
                      </p>
                    ))}
                    <h3>Payment history</h3>
                    {plan.payments.map((id) => {
                      const r = find(id)!.input;
                      return (
                        <p key={id}>
                          {r.day} ·{" "}
                          {money(
                            cents(r.amount) -
                              (r.deducted ? cents(r.fee || "0") : 0n),
                          )}{" "}
                          · Fee {money(r.fee || "0")}
                        </p>
                      );
                    })}
                  </>
                )}
              </>
            )}
          </>
        )}
      </section>
    </>
  );
}
