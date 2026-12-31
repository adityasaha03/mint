import { useState } from "react";
import { type Book, type Line, type Kind, money } from "./model";
import type { Commit } from "./main";

type Proposal = Book["proposals"][number];
export function SmsReview({
  b,
  commit,
  busy,
  dirty,
}: {
  b: Book;
  commit: Commit;
  busy: boolean;
  dirty: (value: boolean) => void;
}) {
  const [tab, filter] = useState("Pending");
  const [active, select] = useState<Proposal | null>(null);
  const [entry, set] = useState<Line | null>(null);
  const [revision, rev] = useState(0);
  const [term, search] = useState("");
  const [find, toggle] = useState(false);
  const [separate, allow] = useState(false);
  const [purchase, refund] = useState("");
  const accounts = b.accounts.filter((a) => !a.archived);
  const name = (key: string) =>
    b.accounts.find((a) => a.id === key)?.name || "Choose account";
  const rows = b.proposals
    .filter(
      (p) =>
        (p.status === "PENDING"
          ? "Pending"
          : ["IGNORED", "UNDONE"].includes(p.status)
            ? "Ignored"
            : "Confirmed") === tab,
    )
    .reverse();
  function open(p: Proposal | null) {
    select(p);
    set(p?.entry ?? null);
    rev(b.sequence);
    search("");
    toggle(false);
    allow(false);
    refund("");
    dirty(!!p);
  }
  function patch(change: Partial<Line>) {
    if (entry) set({ ...entry, ...change });
  }
  async function act(action: string, linked = "") {
    if (!active || revision !== b.sequence || busy) return;
    if (
      await commit({
        sequence: revision,
        action,
        subject: active.id,
        linked,
        confirmed: separate,
        rows: action === "smsConfirm" ? [entry] : [],
      })
    )
      open(null);
  }
  const choices = b.records.filter((r) =>
    [
      r.title,
      r.input.amount,
      r.input.note,
      r.input.reference,
      r.input.day,
      name(r.input.account),
    ]
      .join(" ")
      .toLowerCase()
      .includes(term.toLowerCase()),
  );
  const available = active?.status === "PENDING";
  const matches = find
    ? choices
    : b.records.filter((r) => active?.matches.includes(r.input.id));
  const heading = (p: Proposal) =>
    [
      p.service,
      p.entry.merchant || "Check merchant",
      p.entry.amount
        ? p.currency === "BDT"
          ? money(p.entry.amount)
          : p.currency + " " + p.entry.amount
        : "Check amount",
    ].join(" · ");
  return (
    <>
      <section className="work">
        <div className="actions">
          {["Pending", "Confirmed", "Ignored"].map((t) => (
            <button
              key={t}
              disabled={!!active}
              className={tab === t ? "active" : ""}
              onClick={() => filter(t)}
            >
              {t}
            </button>
          ))}
        </div>
        <p>Manage senders, rules and permissions on your phone.</p>
        {!rows.length && <p>No {tab.toLowerCase()} messages</p>}
        {rows.map((p) => (
          <article key={p.id} className="sheet">
            <button disabled={!!active} onClick={() => open(p)}>
              {heading(p)}
            </button>
            <p>
              {p.entry.day} · {p.entry.time} · {name(p.entry.account)} ·{" "}
              {p.unknown ? "Check direction" : p.entry.type} · {p.status}
            </p>
            {p.difference && p.difference !== "0" && (
              <p>
                Reported minus ledger at event time · {money(p.difference)}.
                Check for missing or duplicate entries.
              </p>
            )}
          </article>
        ))}
      </section>
      {active && entry && (
        <section className="panel">
          <button disabled={busy} onClick={() => open(null)}>
            Close
          </button>
          <h3>{heading(active)}</h3>
          {revision !== b.sequence ? (
            <p role="alert">
              Ledger changed. Close and review the latest status.
            </p>
          ) : (
            <>
              <p>
                {active.basis} ·{" "}
                {active.inferred ? "Receipt time" : "Message time"}{" "}
                {active.uncertain ? "· Check details" : ""}
              </p>
              <p>
                {active.external} {active.ref}{" "}
                {active.balance !== null
                  ? "· Reported balance " +
                    active.currency +
                    " " +
                    active.balance
                  : ""}
              </p>
              {active.status === "AUTO" && (
                <button disabled={busy} onClick={() => act("smsUndo")}>
                  Undo automatic posting
                </button>
              )}
              {active.link &&
                b.records
                  .filter((r) => r.input.id === active.link)
                  .map((r) => (
                    <p key={r.input.id}>
                      Linked to {r.title} · {r.input.day} ·{" "}
                      {money(r.input.amount)}
                    </p>
                  ))}
              {available && (
                <fieldset disabled={busy}>
                  <button onClick={() => toggle(!find)}>
                    Find an existing entry
                  </button>
                  {(find || entry.type === "REFUND") && (
                    <label>
                      Search records
                      <input
                        value={term}
                        onChange={(e) => search(e.target.value)}
                      />
                    </label>
                  )}
                  {matches.slice(0, 40).map((r) => (
                    <button
                      key={r.input.id}
                      onClick={() => act("smsLink", r.input.id)}
                    >
                      Link · {r.input.day} · {r.title} · {money(r.input.amount)}{" "}
                      · {name(r.input.account)}
                    </button>
                  ))}
                  {b.proposals
                    .filter((p) => active.peers.includes(p.id))
                    .map((p) => (
                      <button key={p.id} onClick={() => act("smsPair", p.id)}>
                        Confirm one transfer with {heading(p)} · fee{" "}
                        {money(p.entry.fee || entry.fee || "0")}
                      </button>
                    ))}
                  {active.currency !== "BDT" ? (
                    <p>Convert manually and link the existing entry.</p>
                  ) : (
                    <>
                      <label>
                        Type
                        <select
                          value={entry.type}
                          onChange={(e) => {
                            refund("");
                            patch({
                              type: e.target.value as Kind,
                              category: null,
                              destination: null,
                              deducted: false,
                            });
                          }}
                        >
                          {["EXPENSE", "INCOME", "TRANSFER", "REFUND"].map(
                            (t) => (
                              <option key={t}>{t}</option>
                            ),
                          )}
                        </select>
                      </label>
                      {entry.type === "REFUND" ? (
                        <label>
                          Original purchase
                          <select
                            value={purchase}
                            onChange={(e) => {
                              refund(e.target.value);
                              const p = b.records.find(
                                (r) => r.input.id === e.target.value,
                              )?.input;
                              if (p)
                                patch({
                                  account: p.account,
                                  category: p.category,
                                  fee: "",
                                });
                            }}
                          >
                            <option value="">Select purchase</option>
                            {choices
                              .filter((r) => r.input.type === "EXPENSE")
                              .map((r) => (
                                <option key={r.input.id} value={r.input.id}>
                                  {r.input.day} · {r.title} ·{" "}
                                  {money(r.input.amount)} ·{" "}
                                  {name(r.input.account)}
                                </option>
                              ))}
                          </select>
                        </label>
                      ) : (
                        <>
                          <label>
                            Account
                            <select
                              value={entry.account}
                              onChange={(e) =>
                                patch({ account: e.target.value })
                              }
                            >
                              <option value="">Choose account</option>
                              {accounts.map((a) => (
                                <option key={a.id} value={a.id}>
                                  {a.name}
                                </option>
                              ))}
                            </select>
                          </label>
                          {entry.type === "TRANSFER" ? (
                            <label>
                              Destination
                              <select
                                value={entry.destination ?? ""}
                                onChange={(e) =>
                                  patch({ destination: e.target.value || null })
                                }
                              >
                                <option value="">Choose destination</option>
                                {accounts
                                  .filter((a) => a.id !== entry.account)
                                  .map((a) => (
                                    <option key={a.id} value={a.id}>
                                      {a.name}
                                    </option>
                                  ))}
                              </select>
                            </label>
                          ) : (
                            <label>
                              Category
                              <select
                                value={entry.category ?? ""}
                                onChange={(e) =>
                                  patch({ category: e.target.value || null })
                                }
                              >
                                <option value="">Choose category</option>
                                {b.categories
                                  .filter(
                                    (c) => !c.archived && c.type === entry.type,
                                  )
                                  .map((c) => (
                                    <option key={c.id} value={c.id}>
                                      {c.label}
                                    </option>
                                  ))}
                              </select>
                            </label>
                          )}
                        </>
                      )}
                      {(
                        [
                          "amount",
                          "day",
                          "time",
                          "fee",
                          "merchant",
                          "reference",
                          "note",
                          "tags",
                        ] as const
                      ).map((k) => (
                        <label key={k}>
                          {k[0].toUpperCase() + k.slice(1)}
                          <input
                            type={
                              k === "day"
                                ? "date"
                                : k === "time"
                                  ? "time"
                                  : "text"
                            }
                            value={entry[k]}
                            onChange={(e) => patch({ [k]: e.target.value })}
                          />
                        </label>
                      ))}
                      {entry.type === "TRANSFER" && (
                        <label>
                          <input
                            type="checkbox"
                            checked={entry.deducted}
                            onChange={(e) =>
                              patch({ deducted: e.target.checked })
                            }
                          />
                          Deduct fee from amount
                        </label>
                      )}
                      {active.matches.length > 0 && (
                        <label>
                          <input
                            type="checkbox"
                            checked={separate}
                            onChange={(e) => allow(e.target.checked)}
                          />
                          I checked matches. This is a separate payment.
                        </label>
                      )}
                      <button
                        className="primary"
                        disabled={
                          !entry.account ||
                          !entry.amount ||
                          (entry.type === "TRANSFER"
                            ? !entry.destination
                            : !entry.category) ||
                          (entry.type === "REFUND" && !purchase) ||
                          (active.matches.length > 0 && !separate)
                        }
                        onClick={() => act("smsConfirm", purchase)}
                      >
                        Confirm suggestion
                      </button>
                    </>
                  )}
                  <button onClick={() => act("smsIgnore")}>Ignore</button>
                </fieldset>
              )}
            </>
          )}
        </section>
      )}
    </>
  );
}
