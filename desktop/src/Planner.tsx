import { useState } from "react";
import type { Book } from "./model";
import { money, kinds, title, shift } from "./model";
import type { Commit } from "./main";

export function Planner({
  b,
  commit,
  busy,
  dirty,
}: {
  b: Book;
  commit: Commit;
  busy: boolean;
  dirty: (d: boolean) => void;
}) {
  const [editing, edit] = useState(false),
    [rev, sequence] = useState(b.sequence);
  const [subject, source] = useState(""),
    [memo, name] = useState(""),
    [day, date] = useState(b.today);
  const [cadence, frequency] = useState("MONTHLY"),
    [mode, posting] = useState("REVIEW");
  const [subscription, sub] = useState(false),
    [every, interval] = useState("1"),
    [count, limit] = useState(""),
    [monthEnd, anchor] = useState(false);
  const [end, until] = useState(""),
    [weekday, setDays] = useState<number[]>([]);
  const records = b.records.filter((r) => kinds.includes(r.input.type));
  const selection = records.find((r) => r.input.id === subject);
  const send = (action: string, subject: string, linked?: string) =>
    commit({ sequence: b.sequence, action, subject, linked });
  function close() {
    edit(false);
    until("");
    setDays([]);
    dirty(false);
    source("");
    name("");
    posting("REVIEW");
    sub(false);
    interval("1");
    limit("");
    anchor(false);
  }
  async function create() {
    if (
      mode === "AUTOMATIC" &&
      !confirm("Post all eligible payments, including missed dates?")
    )
      return;
    if (
      await commit({
        sequence: rev,
        action: "schedule",
        subject,
        memo,
        day,
        cadence,
        end,
        weekdays: cadence === "WEEKLY" ? weekday : [],
        mode,
        every: Number(every),
        count: Number(count),
        subscription,
        monthEnd,
        confirmed: mode === "AUTOMATIC",
      })
    )
      close();
  }
  return (
    <>
      <section className="work">
        <div className="actions">
          <h2>Recurring payments</h2>
          <button disabled={busy || editing} onClick={() => send("scan", "")}>
            Check due
          </button>
          <button
            className="primary"
            disabled={busy || editing}
            onClick={() => {
              sequence(b.sequence);
              edit(true);
              dirty(true);
            }}
          >
            + Schedule
          </button>
        </div>
        {b.dues.map((d) => (
          <article className="sheet" key={d.key}>
            <b>
              {d.name} · {d.day} · {money(d.amount)}
            </b>
            <small>
              {d.reason ||
                (d.reminder ? "Reminder only" : "Awaiting confirmation")}
            </small>
            <div className="actions">
              {d.matches.map((id) => (
                <button
                  key={id}
                  disabled={busy}
                  onClick={() => send("link", d.key, id)}
                >
                  Link {b.records.find((r) => r.input.id === id)?.input.time}{" "}
                  payment
                </button>
              ))}
              {!d.reminder && !d.matches.length && (
                <button disabled={busy} onClick={() => send("post", d.key)}>
                  Confirm payment
                </button>
              )}
              <button disabled={busy} onClick={() => send("skip", d.key)}>
                Skip
              </button>
            </div>
          </article>
        ))}
        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Schedule</th>
                <th>Next due</th>
                <th>Amount</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {b.rules.map((r) => (
                <tr key={r.id}>
                  <td>
                    <b>{r.name}</b>
                    <br />
                    <small>
                      {title(r.cadence)} · {title(r.mode)}
                    </small>
                  </td>
                  <td>
                    {r.ended
                      ? "Cancelled"
                      : r.paused
                        ? "Paused"
                        : r.next || "Complete"}
                  </td>
                  <td>
                    {money(r.amount)}
                    {r.annual && r.next && !r.paused && (
                      <>
                        <br />
                        <small>{money(r.annual)} annualized</small>
                      </>
                    )}
                  </td>
                  <td>
                    {r.next && (
                      <>
                        <button
                          disabled={busy}
                          onClick={() =>
                            send(r.paused ? "resume" : "pause", r.id)
                          }
                        >
                          {r.paused ? "Resume" : "Pause"}
                        </button>
                        {r.editablePrice && (
                          <button
                            disabled={busy || editing}
                            onClick={() => {
                              const v = prompt(
                                "Next amount in taka. Enter 0 to skip this date.",
                                r.amount,
                              );
                              if (!v?.trim()) return;
                              const future =
                                Number(v) > 0 &&
                                confirm(
                                  "Replace all prices and exceptions from this date? Cancel applies this edit to one payment only.",
                                );
                              if (
                                confirm(
                                  "Apply " +
                                    v +
                                    " on " +
                                    r.next +
                                    (future
                                      ? " and future renewals?"
                                      : " only?"),
                                )
                              )
                                commit({
                                  sequence: b.sequence,
                                  action: "revise",
                                  subject: r.id,
                                  day: r.next,
                                  actual: v.trim(),
                                  memo: future ? "future" : "once",
                                  confirmed: true,
                                });
                            }}
                          >
                            Edit next
                          </button>
                        )}
                        <button
                          disabled={busy}
                          onClick={() => {
                            if (confirm("Cancel future payments?"))
                              send("cancel", r.id);
                          }}
                        >
                          Cancel
                        </button>
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {!b.rules.length && (
            <p className="empty">
              Repeat an existing payment, income or transfer.
            </p>
          )}
        </div>
      </section>
      {editing && (
        <section className="panel">
          <h3>Create schedule</h3>
          <label>
            Repeat transaction
            <select
              value={subject}
              onChange={(e) => {
                source(e.target.value);
                sub(false);
                const r = records.find((x) => x.input.id === e.target.value);
                if (r) date(shift(r.input.day.slice(0, 7), 1) + "-01");
              }}
            >
              <option value="">Choose a transaction</option>
              {records.map((r) => (
                <option key={r.input.id} value={r.input.id}>
                  {r.title} · {r.input.day} · {money(r.input.amount)}
                </option>
              ))}
            </select>
          </label>
          <label>
            Schedule name
            <input value={memo} onChange={(e) => name(e.target.value)} />
          </label>
          <label>
            First due
            <input
              type="date"
              value={day}
              onChange={(e) => date(e.target.value)}
            />
          </label>
          <label>
            Frequency
            <select
              value={cadence}
              onChange={(e) => {
                frequency(e.target.value);
                anchor(false);
              }}
            >
              {["DAILY", "WEEKLY", "MONTHLY", "YEARLY"].map((t) => (
                <option key={t} value={t}>
                  {title(t)}
                </option>
              ))}
            </select>
          </label>
          <label>
            Interval
            <input
              type="number"
              min={1}
              max={366}
              value={every}
              onChange={(e) => interval(e.target.value)}
            />
          </label>
          <label>
            Count (blank for ongoing)
            <input
              type="number"
              min={1}
              value={count}
              onChange={(e) => limit(e.target.value)}
            />
          </label>
          <label>
            Posting
            <select value={mode} onChange={(e) => posting(e.target.value)}>
              {["REVIEW", "AUTOMATIC", "REMINDER"].map((t) => (
                <option key={t} value={t}>
                  {title(t)}
                </option>
              ))}
            </select>
          </label>
          {selection?.input.type === "EXPENSE" && (
            <label>
              <input
                type="checkbox"
                checked={subscription}
                onChange={(e) => sub(e.target.checked)}
              />{" "}
              Subscription
            </label>
          )}
          <label>
            End date (optional)
            <input
              type="date"
              value={end}
              min={day}
              onChange={(e) => until(e.target.value)}
            />
          </label>
          {cadence === "WEEKLY" && (
            <fieldset>
              <legend>Weekdays (optional)</legend>
              {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((d, i) => (
                <label key={d}>
                  <input
                    type="checkbox"
                    checked={weekday.includes(i + 1)}
                    onChange={(e) =>
                      setDays(
                        e.target.checked
                          ? [...weekday, i + 1]
                          : weekday.filter((v) => v !== i + 1),
                      )
                    }
                  />
                  {d}
                </label>
              ))}
            </fieldset>
          )}
          {cadence === "MONTHLY" && (
            <label>
              <input
                type="checkbox"
                checked={monthEnd}
                onChange={(e) => anchor(e.target.checked)}
              />{" "}
              Last day of month
            </label>
          )}
          {rev !== b.sequence ? (
            <p>Ledger changed. Reopen to review.</p>
          ) : (
            <button
              className="primary"
              disabled={
                busy ||
                !selection ||
                !memo.trim() ||
                !day ||
                day <= selection.input.day ||
                Number(every) < 1
              }
              onClick={create}
            >
              Save schedule
            </button>
          )}
          <button onClick={close}>Discard</button>
        </section>
      )}
    </>
  );
}
