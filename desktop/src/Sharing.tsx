import { useState } from "react";
import { type Book, cents, money } from "./model";
import type { Commit } from "./main";

type Props = {
  b: Book;
  commit: Commit;
  busy: boolean;
  dirty: (value: boolean) => void;
  split: (v: object) => Promise<string>;
};
type Preview = { shares: string[]; instructions: string[] };
const member = (name: string) => ({ name, paid: "0", weight: "1" });
export function Sharing({ b, commit, busy, dirty, split }: Props) {
  const assets = b.accounts.filter((a) => !a.archived);
  const [action, set] = useState(""),
    [rev, revision] = useState(b.sequence),
    [subject, select] = useState("");
  const [actual, amount] = useState(""),
    [day, date] = useState(b.today),
    [end, due] = useState(""),
    [fee, interest] = useState("0");
  const [account, source] = useState(""),
    [memo, name] = useState(""),
    [note, notes] = useState(""),
    [linked, link] = useState("");
  const [lent, direction] = useState(true),
    [writeOff, waive] = useState(false);
  const [participants, people] = useState([member("Me"), member("")]),
    [division, method] = useState("EQUAL");
  const [preview, show] = useState<Preview | null>(null),
    [waiting, wait] = useState(false),
    [error, warn] = useState("");
  const [tab, change] = useState("Loans");
  const locked = busy || !!action;
  const loan = b.loans.find((l) => l.id === subject);
  const isBill = action === "bill",
    repay = action === "settle";
  const data = {
    sequence: rev,
    action,
    subject,
    actual,
    account,
    memo,
    note,
    linked,
    day,
    end,
    fee,
    lent,
    writeOff,
    division,
    participants,
  };
  const categoryType = isBill || lent === writeOff ? "EXPENSE" : "INCOME";
  const choices = b.categories.filter(
    (c) => !c.archived && c.type === categoryType,
  );
  function open(type: string, id = "", edge = "") {
    const current = b.loans.find((l) => l.id === id);
    set(type);
    revision(b.sequence);
    select(id);
    link(edge);
    dirty(true);
    show(null);
    warn("");
    date(b.today);
    due("");
    name("");
    notes("");
    source(assets[0]?.id ?? "");
    interest("0");
    waive(false);
    direction(current?.lent ?? true);
    amount(current?.remaining ?? "");
    people([member("Me"), member("")]);
    method("EQUAL");
  }
  function close() {
    dirty(false);
    set("");
    show(null);
    warn("");
  }
  async function distribute() {
    wait(true);
    warn("");
    try {
      show(JSON.parse(await split({ ...data, operation: "preview" })));
    } catch {
      warn(
        "Check the names, payer totals and shares. Percentages must add up to 100.",
      );
    } finally {
      wait(false);
    }
  }
  async function save() {
    const question = writeOff
      ? "Record " +
        actual +
        " as " +
        categoryType.toLowerCase() +
        " without moving cash?"
      : "Confirm this " +
        (isBill
          ? "split"
          : action === "peer"
            ? "payment between members"
            : action === "billRefund"
              ? "refund and the resulting balances"
              : "entry") +
        "?";
    if (confirm(question) && (await commit({ ...data, confirmed: true })))
      close();
  }
  function sum(lent: boolean) {
    return b.loans
      .filter((l) => l.lent === lent)
      .reduce((total, l) => total + cents(l.remaining), 0n);
  }
  return (
    <>
      <section className="work">
        <div className="actions">
          {["Loans", "Shared bills"].map((t) => (
            <button
              key={t}
              disabled={locked}
              className={t === tab ? "active" : ""}
              onClick={() => change(t)}
            >
              {t}
            </button>
          ))}
          <button
            className="primary"
            disabled={locked || !assets.length}
            onClick={() => open(tab === "Loans" ? "loan" : "bill")}
          >
            {tab === "Loans" ? "New loan" : "Split a bill"}
          </button>
        </div>
        {tab === "Loans" ? (
          <>
            <h3>
              Receivable {money(sum(true))} · Payable {money(sum(false))}
            </h3>
            {b.loans
              .slice()
              .reverse()
              .map((l) => (
                <article className="sheet" key={l.id}>
                  <div className="actions">
                    <b>
                      {l.person} · {l.lent ? "Lent" : "Borrowed"}{" "}
                      {money(l.principal)}
                    </b>
                    {cents(l.remaining) > 0n ? (
                      <button
                        disabled={locked}
                        onClick={() => open("settle", l.id)}
                      >
                        Settle
                      </button>
                    ) : (
                      <small>Settled</small>
                    )}
                  </div>
                  <p>
                    Outstanding {money(l.remaining)} · {l.day}{" "}
                    {l.due && " · Due " + l.due} {l.note}
                  </p>
                  {l.history.map((s, i) => (
                    <small key={i}>{s}</small>
                  ))}
                </article>
              ))}
          </>
        ) : (
          <>
            <p>
              Record your own repayments under Loans. Payments between other
              people leave your ledger unchanged.
            </p>
            {b.bills
              .slice()
              .reverse()
              .map((x) => (
                <article className="sheet" key={x.id}>
                  <h3>
                    {x.name} · {money(x.total)}
                  </h3>
                  <p>
                    {x.group || "One-off"} · {x.day}
                  </p>
                  {x.parts.map((p) => (
                    <p key={p.name}>
                      {p.name} paid {money(p.paid)} · Share {money(p.share)}
                    </p>
                  ))}
                  {x.debts.map((d) => (
                    <div className="actions" key={d.id}>
                      <b>
                        {d.from} → {d.to} ·{" "}
                        {cents(d.left) > 0n ? money(d.left) : "Settled"}
                      </b>
                      {cents(d.left) > 0n && (
                        <button
                          disabled={locked}
                          onClick={() =>
                            d.loan
                              ? open("settle", d.loan)
                              : open("peer", x.id, d.id)
                          }
                        >
                          {d.loan ? "Settle" : "Record peer payment"}
                        </button>
                      )}
                    </div>
                  ))}
                  <details>
                    <summary>Settlement summary</summary>
                    <textarea
                      aria-label="Settlement summary"
                      readOnly
                      rows={8}
                      value={x.summary}
                      onFocus={(event) => event.target.select()}
                    />
                  </details>
                  {cents(x.refundable) > 0n && (
                    <button
                      disabled={locked}
                      onClick={() => open("billRefund", x.id)}
                    >
                      Record refund
                    </button>
                  )}
                </article>
              ))}
          </>
        )}
      </section>
      {action && (
        <section className="panel">
          <button disabled={busy || waiting} onClick={close}>
            Close
          </button>
          {b.sequence !== rev ? (
            <p>Ledger changed. Reopen to review balances.</p>
          ) : (
            <>
              <fieldset
                onChange={() => {
                  show(null);
                  warn("");
                }}
                disabled={busy || waiting}
              >
                {action === "loan" && (
                  <>
                    <label>
                      Person
                      <input
                        list="contacts"
                        value={memo}
                        onChange={(e) => name(e.target.value)}
                      />
                    </label>
                    <datalist id="contacts">
                      {Array.from(new Set(b.loans.map((l) => l.person))).map(
                        (n) => (
                          <option key={n} value={n} />
                        ),
                      )}
                    </datalist>
                    <label>
                      Direction
                      <select
                        value={lent ? "lend" : "borrow"}
                        onChange={(e) => direction(e.target.value === "lend")}
                      >
                        <option value="lend">I lent</option>
                        <option value="borrow">I borrowed</option>
                      </select>
                    </label>
                    <label>
                      Due date (optional)
                      <input
                        type="date"
                        value={end}
                        min={day}
                        onChange={(e) => due(e.target.value)}
                      />
                    </label>
                    <label>
                      Terms or note
                      <input
                        value={note}
                        onChange={(e) => notes(e.target.value)}
                      />
                    </label>
                  </>
                )}
                {isBill && (
                  <>
                    <label>
                      Bill name
                      <input
                        value={memo}
                        onChange={(e) => name(e.target.value)}
                      />
                    </label>
                    <label>
                      Group (optional)
                      <input
                        list="groups"
                        value={note}
                        onChange={(e) => {
                          notes(e.target.value);
                          const prior = b.bills
                            .slice()
                            .reverse()
                            .find((x) => x.group && x.group === e.target.value);
                          if (prior)
                            people(prior.parts.map((p) => member(p.name)));
                        }}
                      />
                    </label>
                    <datalist id="groups">
                      {Array.from(new Set(b.bills.map((x) => x.group))).map(
                        (g) => (
                          <option key={g} value={g} />
                        ),
                      )}
                    </datalist>
                  </>
                )}
                {repay && loan && (
                  <>
                    <h3>
                      {loan.person} · {money(loan.remaining)} outstanding
                    </h3>
                    <label>
                      <input
                        type="checkbox"
                        checked={writeOff}
                        onChange={(e) => {
                          waive(e.target.checked);
                          interest("0");
                          link("");
                        }}
                      />{" "}
                      Write off or forgive principal
                    </label>
                    {!writeOff && (
                      <label>
                        Interest paid separately
                        <input
                          value={fee}
                          onChange={(e) => interest(e.target.value)}
                        />
                      </label>
                    )}
                  </>
                )}
                {action === "billRefund" && (
                  <p>
                    Record a refund received by you. Other members’ shares
                    become separate payables. Existing settlements stay
                    unchanged.
                  </p>
                )}
                <label>
                  {isBill
                    ? "Total in taka"
                    : action === "loan" || repay
                      ? "Principal"
                      : "Amount"}
                  <input
                    value={actual}
                    onChange={(e) => amount(e.target.value)}
                  />
                </label>
                <label>
                  Transaction date
                  <input
                    type="date"
                    value={day}
                    max={b.today}
                    onChange={(e) => date(e.target.value)}
                  />
                </label>
                {!writeOff && action !== "peer" && action !== "billRefund" && (
                  <label>
                    Account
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
                )}
                {(isBill || writeOff || Number(fee) > 0) && (
                  <label>
                    {isBill ? "Bill category" : categoryType + " category"}
                    <select
                      value={linked}
                      onChange={(e) => link(e.target.value)}
                    >
                      <option value="">Choose category</option>
                      {choices.map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.label}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                {isBill && (
                  <>
                    <label>
                      Split method
                      <select
                        value={division}
                        onChange={(e) => method(e.target.value)}
                      >
                        {["EQUAL", "PERCENT", "SHARES", "CUSTOM"].map((d) => (
                          <option key={d}>{d}</option>
                        ))}
                      </select>
                    </label>
                    <small>
                      Zero excludes a person. Extra poisha go to the largest
                      remainders, then in list order.
                    </small>
                    {participants.map((p, i) => {
                      const update = (v: Partial<typeof p>) =>
                        people(
                          participants.map((m, j) =>
                            j === i ? { ...m, ...v } : m,
                          ),
                        );
                      return (
                        <div key={i}>
                          {i === 0 ? (
                            <h3>Me</h3>
                          ) : (
                            <label>
                              Member {i}
                              <input
                                value={p.name}
                                onChange={(e) =>
                                  update({ name: e.target.value })
                                }
                              />
                            </label>
                          )}
                          <label>
                            Paid by {p.name || i}
                            <input
                              value={p.paid}
                              onChange={(e) => update({ paid: e.target.value })}
                            />
                          </label>
                          {division === "EQUAL" ? (
                            <label>
                              <input
                                type="checkbox"
                                checked={p.weight !== "0"}
                                onChange={(e) =>
                                  update({
                                    weight: e.target.checked ? "1" : "0",
                                  })
                                }
                              />{" "}
                              Include
                            </label>
                          ) : (
                            <label>
                              {division}
                              <input
                                value={p.weight}
                                onChange={(e) =>
                                  update({ weight: e.target.value })
                                }
                              />
                            </label>
                          )}
                          {i > 0 && (
                            <button
                              onClick={() => {
                                show(null);
                                people(participants.filter((_, j) => i !== j));
                              }}
                            >
                              Remove
                            </button>
                          )}
                        </div>
                      );
                    })}
                    <button
                      disabled={participants.length >= 50}
                      onClick={() => {
                        show(null);
                        people([...participants, member("")]);
                      }}
                    >
                      Add person
                    </button>
                  </>
                )}
              </fieldset>
              {error && <p role="alert">{error}</p>}
              {isBill && preview && (
                <>
                  <h3>Settlement preview</h3>
                  {preview.shares.map((v, i) => (
                    <p key={i}>
                      {participants[i].name} · {money(v)}
                    </p>
                  ))}
                  {preview.instructions.map((s, i) => (
                    <p key={i}>{s}</p>
                  ))}
                </>
              )}
              {isBill && !preview ? (
                <button
                  disabled={busy || waiting || !linked || !memo.trim()}
                  onClick={distribute}
                >
                  Preview split
                </button>
              ) : (
                <button
                  className="primary"
                  disabled={
                    busy ||
                    !day ||
                    !actual ||
                    ((writeOff || Number(fee) > 0) && !linked)
                  }
                  onClick={save}
                >
                  {isBill
                    ? "Confirm split"
                    : action === "loan"
                      ? "Save loan"
                      : repay
                        ? "Record settlement"
                        : "Confirm payment"}
                </button>
              )}
            </>
          )}
        </section>
      )}
    </>
  );
}
