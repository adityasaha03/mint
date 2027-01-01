import { ImportHistory } from "./ImportHistory";
import { Analysis, FX } from "./Analysis";
import { SmsReview } from "./SmsReview";
import { Sharing } from "./Sharing";
import { Goals } from "./Goals";
import { Budgets } from "./Budgets";
import { BankPlans } from "./BankPlans";
import { Subscriptions } from "./Subscriptions";
import { CreditCards } from "./CreditCards";
import { Installments } from "./Installments";
import { useState, useRef, useEffect, ReactNode } from "react";
import {
  ArrowLeftRight,
  MessageSquare,
  CalendarDays,
  ChartColumn,
  ChevronLeft,
  ChevronRight,
  Download,
  Grid2x2,
  Keyboard,
  LockKeyhole,
  Plus,
  Search,
  Wallet,
  X,
} from "lucide-react";
import {
  AttachmentInfo,
  Book,
  Line,
  Row,
  Kind,
  blank,
  cents,
  money,
  totals,
  monthName,
  shift,
  kinds,
  title,
  validate,
  pad,
  csv,
} from "./model";
import { Brand, Commit } from "./main";
import { Planner } from "./Planner";
import { Batch } from "./Batch";
import {
  CopySelectionScope,
  SortColumn,
  SortDirection,
  copyTextSafely,
  formatRowsAsTsv,
  selectRowsForCopy,
  sortLedgerRows,
} from "./productivity";
import { ShortcutHelp } from "./ShortcutHelp";
import { AttachmentsPanel } from "./AttachmentsPanel";
const nav = [
  ["Transactions", ArrowLeftRight],
  ["Batch entry", Grid2x2],
  ["Calendar", CalendarDays],
  ["Statistics", ChartColumn],
  ["Accounts", Wallet],
  ["Recurring", CalendarDays],
  ["Installments", Wallet],
  ["Cards", Wallet],
  ["Subscriptions", CalendarDays],
  ["Bank plans", Wallet],
  ["Budgets", ChartColumn],
  ["Savings", Wallet],
  ["Loans & bills", Wallet],
  ["SMS review", MessageSquare],
  ["Currencies", ArrowLeftRight],
  ["Import history", Grid2x2],
] as const;
interface Props {
  report: (body: object) => Promise<string>;
  split: (body: object) => Promise<string>;
  backup: (file?: File) => Promise<void>;
  migration: (body: object) => Promise<string>;
  preview: (body: object) => Promise<string>;
  uploadAttachment: (
    file: File,
    draftKey: string,
    signal?: AbortSignal,
  ) => Promise<AttachmentInfo>;
  downloadAttachment: (
    id: string,
    entryId?: string,
    draftKey?: string,
  ) => Promise<Blob>;
  discardAttachment: (id: string, draftKey: string) => Promise<void>;
  b: Book;
  commit: Commit;
  busy: boolean;
  notice: string;
  message: (s: string) => void;
  end: () => void;
  mode: ReactNode;
}
export function Workspace({
  report,
  split,
  backup,
  migration,
  preview,
  uploadAttachment,
  downloadAttachment,
  discardAttachment,
  b,
  commit,
  busy,
  notice,
  message,
  end,
  mode,
}: Props) {
  const [view, page] = useState(0),
    [month, period] = useState(b.today.slice(0, 7)),
    [day, date] = useState(b.today);
  const [query, search] = useState(""),
    [acc, filter] = useState(""),
    [typeFilter, setTypeFilter] = useState<"ALL" | Kind>("ALL"),
    [sortCol, setSortCol] = useState<SortColumn>("date"),
    [sortDir, setSortDir] = useState<SortDirection>("desc"),
    [help, toggle] = useState(false);
  const [draft, edit] = useState<Line | null>(null),
    [draftKey, setDraftKey] = useState(""),
    [draftAttachments, setDraftAttachments] = useState<AttachmentInfo[]>([]),
    [dirty, mark] = useState(false),
    [base, rev] = useState(b.sequence);
  const stagedAttachmentIds = useRef<Set<string>>(new Set());
  const draftKeyRef = useRef("");
  draftKeyRef.current = draftKey;
  const [checked, check] = useState<Row[]>([]),
    [to, target] = useState(""),
    [memo, setMemo] = useState(""),
    [actual, balance] = useState(""),
    [reason, explain] = useState("");
  const focus = useRef<HTMLInputElement>(null),
    amount = useRef<HTMLInputElement>(null),
    panelRef = useRef<HTMLElement>(null),
    returnFocus = useRef<HTMLElement | null>(null),
    helpTrigger = useRef<HTMLButtonElement>(null),
    newTxTrigger = useRef<HTMLButtonElement>(null);
  function captureFocus(el?: HTMLElement | null) {
    returnFocus.current =
      el ??
      (document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null);
  }
  function restoreFocus(fallback?: HTMLElement | null) {
    const target = returnFocus.current;
    returnFocus.current = null;
    requestAnimationFrame(() => {
      if (target && target.isConnected) {
        target.focus();
      } else if (fallback && fallback.isConnected) {
        fallback.focus();
      }
    });
  }
  const accounts = b.accounts.filter((a) => !a.archived),
    name = (id: string) => b.accounts.find((a) => a.id === id)?.name || "";
  const selected = b.records.find((r) => r.input.id === draft?.id);
  const all = b.records.filter(
    ({ input: r, title: t }) =>
      r.day.startsWith(month) &&
      (typeFilter === "ALL" || r.type === typeFilter) &&
      (!acc || r.account === acc || r.destination === acc) &&
      [
        t,
        r.note,
        r.tags,
        r.day,
        r.amount,
        r.merchant,
        r.reference,
        name(r.account),
      ].some((s) => s.toLowerCase().includes(query.trim().toLowerCase())),
  );
  const sum = totals(all),
    filteredRows = view === 2 ? all.filter((r) => r.input.day === day) : all,
    rows =
      view === 0
        ? sortLedgerRows(filteredRows, sortCol, sortDir, name)
        : filteredRows;
  const visibleRowIds = new Set(rows.map((r) => r.input.id));
  const hiddenChecked = checked.filter((c) => !visibleRowIds.has(c.input.id));
  const hasFilters = Boolean(
    query.trim() ||
      acc ||
      typeFilter !== "ALL" ||
      sortCol !== "date" ||
      sortDir !== "desc",
  );
  function toggleSort(col: SortColumn) {
    if (sortCol === col) {
      setSortDir((d) => (d === "desc" ? "asc" : "desc"));
    } else {
      setSortCol(col);
      setSortDir(col === "date" || col === "amount" ? "desc" : "asc");
    }
  }
  function resetFilters() {
    search("");
    filter("");
    setTypeFilter("ALL");
    setSortCol("date");
    setSortDir("desc");
  }
  const visibleSelectedCount = rows.filter((r) =>
    checked.some((c) => c.input.id === r.input.id),
  ).length;
  async function copySelectedRows(scope: CopySelectionScope) {
    const toCopy = selectRowsForCopy(rows, checked, scope);
    if (!toCopy.length) {
      message(
        "No visible selected rows to copy. Choose Copy all selected or clear filters.",
      );
      return;
    }
    const ok = await copyTextSafely(formatRowsAsTsv(toCopy, b));
    const scopeLabel =
      scope === "visible" ? "visible selected" : "selected (including hidden)";
    message(
      ok
        ? `Copied ${toCopy.length} ${scopeLabel} row${toCopy.length === 1 ? "" : "s"}.`
        : "Clipboard unavailable in this browser.",
    );
  }
  const stale = b.sequence !== base;
  function discard() {
    return !busy && (!dirty || confirm("Discard unsaved changes?"));
  }
  function discardStagedAttachments() {
    const key = draftKeyRef.current;
    if (key && stagedAttachmentIds.current.size > 0) {
      for (const attId of stagedAttachmentIds.current) {
        void discardAttachment(attId, key);
      }
    }
    stagedAttachmentIds.current.clear();
  }
  function clear() {
    discardStagedAttachments();
    edit(null);
    setDraftKey("");
    setDraftAttachments([]);
    mark(false);
    check([]);
    target("");
    message("");
    rev(b.sequence);
    balance("");
    explain("");
  }
  function go(n: number) {
    if (!discard()) return;
    clear();
    page(n);
    resetFilters();
    setMemo(b.memos[day] || "");
  }
  function pick(l: Line | null, trigger?: HTMLElement | null) {
    if (!discard()) return;
    if (l) {
      captureFocus(trigger);
      clear();
      const key = l.id || crypto.randomUUID();
      const existing = b.records.find((r) => r.input.id === l.id)?.attachments ?? [];
      setDraftKey(key);
      setDraftAttachments(existing);
      edit(l);
    } else {
      clear();
      restoreFocus(newTxTrigger.current);
    }
  }
  function create(trigger?: HTMLElement | null) {
    if (!discard()) return;
    captureFocus(trigger);
    clear();
    page(0);
    setDraftKey(crypto.randomUUID());
    setDraftAttachments([]);
    edit(
      blank(
        b,
        view === 2
          ? day
          : month === b.today.slice(0, 7)
            ? b.today
            : month + "-01",
      ),
    );
    requestAnimationFrame(() => amount.current?.focus());
  }
  function change(part: Partial<Line>) {
    if (draft) {
      edit({ ...draft, ...part });
      mark(true);
    }
  }
  async function save(again = false) {
    if (!draft || busy) return;
    const error = validate(b, draft);
    if (error) {
      message(error);
      if (error.toLowerCase().includes("amount")) {
        amount.current?.focus();
      } else if (error.toLowerCase().includes("date")) {
        panelRef.current?.querySelector<HTMLElement>('input[type="date"]')?.focus();
      } else if (error.toLowerCase().includes("time")) {
        panelRef.current?.querySelector<HTMLElement>('input[type="time"]')?.focus();
      } else {
        panelRef.current?.querySelector<HTMLElement>("select, input")?.focus();
      }
      return;
    }
    if (await commit({ sequence: base, rows: [draft] })) {
      stagedAttachmentIds.current.clear();
      mark(false);
      period(draft.day.slice(0, 7));
      date(draft.day);
      rev(base + 1);
      if (again) {
        setDraftKey(crypto.randomUUID());
        setDraftAttachments([]);
        edit(blank(b, draft.day, draft.type, draft.account));
        amount.current?.focus();
      } else {
        setDraftKey("");
        setDraftAttachments([]);
        edit(null);
      }
    } else {
      amount.current?.focus();
    }
  }
  useEffect(() => {
    function key(e: KeyboardEvent) {
      if (e.isComposing || e.repeat) return;
      if (e.ctrlKey && e.key.toLowerCase() === "k") {
        e.preventDefault();
        focus.current?.focus();
      }
      if (e.key === "Escape") {
        if (help) {
          toggle(false);
          requestAnimationFrame(() => helpTrigger.current?.focus());
        } else if (draft || checked.length) {
          pick(null);
        }
      }
      if (
        draft &&
        e.ctrlKey &&
        (e.key.toLowerCase() === "s" || e.key === "Enter")
      ) {
        e.preventDefault();
        if (!stale) void save(e.key === "Enter" && draft.version < 0);
      }
    }
    addEventListener("keydown", key);
    return () => removeEventListener("keydown", key);
  });
  useEffect(() => {
    if (!dirty && !checked.length && !draft) {
      rev(b.sequence);
      setMemo(b.memos[day] || "");
    }
  }, [b.sequence, day, dirty, checked, draft]);
  const chooseMonth = (n: number) => {
    if (discard()) {
      clear();
      const m = shift(month, n);
      period(m);
      date(m + "-01");
    }
  };
  const selectDay = (d: string) => {
    if (discard()) {
      clear();
      date(d);
      setMemo(b.memos[d] || "");
    }
  };
  const staleText = (
    <div className="warning" role="alert">
      Ledger changed. Your input has been kept. Review the latest values first.
    </div>
  );
  const accountOptions = accounts.map((a) => (
    <option key={a.id} value={a.id}>
      {a.name}
    </option>
  ));
  const hasActiveFilter = Boolean(query.trim() || acc || typeFilter !== "ALL");
  const sortHeader = (col: SortColumn, label: string) => {
    const active = sortCol === col;
    const ariaSort: "ascending" | "descending" | "none" = active
      ? sortDir === "asc"
        ? "ascending"
        : "descending"
      : "none";
    const arrow = active ? (sortDir === "asc" ? " ↑" : " ↓") : " ↕";
    return (
      <th scope="col" aria-sort={view === 0 ? ariaSort : undefined}>
        {view === 0 ? (
          <button
            type="button"
            className="sort-header"
            onClick={() => toggleSort(col)}
          >
            {label}
            <span aria-hidden="true">{arrow}</span>
          </button>
        ) : (
          label
        )}
      </th>
    );
  };
  const grid = (
    <>
      {view === 0 && checked.length > 0 && (
        <div className="selection-bar" role="status">
          <span>
            {checked.length} selected · Spending {money(totals(checked).spent)}
            {hiddenChecked.length > 0
              ? ` (${visibleSelectedCount} visible, ${hiddenChecked.length} hidden by filters)`
              : ""}
          </span>
          <div className="actions">
            {hiddenChecked.length > 0 ? (
              <>
                <button
                  type="button"
                  disabled={visibleSelectedCount === 0}
                  onClick={() => void copySelectedRows("visible")}
                >
                  Copy visible ({visibleSelectedCount})
                </button>
                <button
                  type="button"
                  onClick={() => void copySelectedRows("all")}
                >
                  Copy all selected ({checked.length})
                </button>
                <button
                  type="button"
                  onClick={() =>
                    check(checked.filter((c) => visibleRowIds.has(c.input.id)))
                  }
                >
                  Clear hidden ({hiddenChecked.length})
                </button>
              </>
            ) : (
              <button
                type="button"
                onClick={() => void copySelectedRows("visible")}
              >
                Copy selected ({visibleSelectedCount})
              </button>
            )}
            <button type="button" onClick={() => check([])}>
              Clear selection
            </button>
          </div>
        </div>
      )}
      <div
        className="scroll"
        tabIndex={0}
        role="region"
        aria-label="Transactions list"
      >
      <table className="ledger">
        <caption className="sr-only">
          Transactions for {view === 2 ? day : monthName(month)}
          {acc ? " filtered by " + name(acc) : ""}
          {query.trim() ? ' matching "' + query.trim() + '"' : ""}
        </caption>
        <thead>
          <tr>
            {view === 0 && (
              <th scope="col">
                <input
                  aria-label="Select all filtered"
                  title="Select all visible rows"
                  type="checkbox"
                  checked={
                    !!rows.length &&
                    rows.every((r) =>
                      checked.some((c) => c.input.id === r.input.id),
                    )
                  }
                  disabled={!!draft || busy}
                  onChange={(e) => {
                    check(e.target.checked ? rows : []);
                    rev(b.sequence);
                  }}
                />
              </th>
            )}
            {sortHeader("date", "Date")}
            {sortHeader("title", "Transaction")}
            {sortHeader("account", "Account")}
            {sortHeader("amount", "Amount")}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => {
            const r = row.input,
              on = checked.some((c) => c.input.id === r.id),
              focused = draft?.id === r.id,
              accountLabel = name(r.account);
            return (
              <tr
                key={r.id}
                className={
                  (on ? "selected-row " : "") +
                  (on || focused ? "active" : "")
                }
              >
                {view === 0 && (
                  <td>
                    <input
                      aria-label={"Select " + row.title}
                      type="checkbox"
                      checked={on}
                      disabled={!!draft || busy || (stale && !!checked.length)}
                      onChange={() => {
                        if (!checked.length) rev(b.sequence);
                        check(
                          on
                            ? checked.filter((c) => c.input.id !== r.id)
                            : [...checked, row],
                        );
                      }}
                    />
                  </td>
                )}
                <td className="date-cell">
                  {r.day.slice(8)} <small>{monthName(month).slice(0, 3)}</small>
                </td>
                <td>
                  <button
                    type="button"
                    className="row"
                    aria-expanded={draft?.id === r.id}
                    title={row.title + (r.note ? " — " + r.note : "")}
                    onClick={(e) => pick(r, e.currentTarget)}
                  >
                    <span className="row-title">
                      {r.star ? "★ " : ""}
                      {row.title}
                    </span>
                    {r.note.trim() && <small>{r.note}</small>}
                  </button>
                </td>
                <td className="account-cell" title={accountLabel}>
                  {accountLabel}
                </td>
                <td
                  className={
                    "amount-cell" +
                    (cents(row.income) > 0n || r.type === "REFUND"
                      ? " positive"
                      : "")
                  }
                >
                  {r.type === "TRANSFER"
                    ? "→ "
                    : cents(row.expense) > 0n
                      ? "− "
                      : cents(row.income) > 0n || r.type === "REFUND"
                        ? "+ "
                        : ""}
                  {money(r.amount)}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      {!rows.length && (
        <div className="empty" role="status">
          <p>No matching transactions</p>
          <small>
            {hasActiveFilter
              ? "Try clearing your search or account filter to see all entries in this period."
              : view === 2
                ? "No transactions recorded on " + day + "."
                : "No transactions recorded in " + monthName(month) + "."}
          </small>
          <div className="empty-actions">
            {hasActiveFilter && (
              <button
                type="button"
                onClick={resetFilters}
              >
                Clear filters
              </button>
            )}
            <button
              type="button"
              className="primary"
              onClick={(e) => create(e.currentTarget)}
            >
              Add transaction
            </button>
          </div>
        </div>
      )}
      </div>
    </>
  );
  const calendar = () => {
    const first = new Date(month + "-01T12:00Z"),
      size = new Date(
        Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0),
      ).getUTCDate();
    return (
      <div className="calendar">
        {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((d) => (
          <small key={d}>{d}</small>
        ))}
        {Array.from({ length: (first.getUTCDay() + 6) % 7 }, (_, i) => (
          <span key={"e" + i} />
        ))}
        {Array.from({ length: size }, (_, i) => {
          const d = month + "-" + pad(i + 1),
            group = all.filter((r) => r.input.day === d),
            dayNet = group.length ? money(totals(group).net) : "";
          return (
            <button
              type="button"
              key={d}
              onClick={() => selectDay(d)}
              className={day === d ? "active" : ""}
              aria-current={day === d ? "date" : undefined}
              aria-label={
                d +
                (group.length
                  ? `, ${group.length} transaction${group.length === 1 ? "" : "s"}, net ${dayNet}`
                  : ", no transactions")
              }
            >
              <span>{i + 1}</span>
              <small>{dayNet}</small>
            </button>
          );
        })}
      </div>
    );
  };
  const account = b.accounts.find((a) => a.id === acc && !a.archived);
  const liability = account && ["CARD", "DEBT"].includes(account.kind);
  const difference =
    account && /^\d+(\.\d{1,2})?$/.test(actual)
      ? (liability ? -1n : 1n) * cents(actual) - cents(account.balance)
      : 0n;
  return (
    <div className="frame">
      <a className="skip-link" href="#mint-workspace-main">
        Skip to main content
      </a>
      <aside aria-label="Workspace sidebar">
        <Brand />
        <button
          ref={newTxTrigger}
          type="button"
          className="primary"
          title="Create a new transaction"
          onClick={(e) => create(e.currentTarget)}
        >
          <Plus aria-hidden="true" /> New transaction
        </button>
        <small>Workspace</small>
        <nav aria-label="Primary navigation" className="sidebar-nav">
          {nav.map(([label, Icon], i) => (
            <button
              type="button"
              key={label}
              className={view === i ? "active" : ""}
              aria-current={view === i ? "page" : undefined}
              onClick={() => go(i)}
            >
              <Icon aria-hidden="true" />
              <span>
                {label}
                {i === 13 && b.proposals.some((p) => p.status === "PENDING")
                  ? " " + b.proposals.filter((p) => p.status === "PENDING").length
                  : ""}
              </span>
            </button>
          ))}
        </nav>
        <div className="bottom">
          <small>
            <LockKeyhole aria-hidden="true" /> Connected to phone
          </small>
          <button
            type="button"
            title="End this PC Manager session and lock the workspace"
            onClick={() => {
              if (discard()) end();
            }}
          >
            End session
          </button>
        </div>
      </aside>
      <main id="mint-workspace-main" tabIndex={-1}>
        <header>
          <b role="heading" aria-level={1}>
            {nav[view][0]}
          </b>
          {view !== 3 && view !== 1 && view !== 4 && view < 5 && (
            <label className="search">
              <Search aria-hidden="true" />
              <input
                aria-label="Search Mint"
                ref={focus}
                disabled={!!checked.length}
                value={query}
                onChange={(e) => search(e.target.value)}
                placeholder="Search Mint    Ctrl K"
              />
            </label>
          )}
          <button
            ref={helpTrigger}
            type="button"
            aria-label="Keyboard shortcuts"
            aria-expanded={help}
            title="Keyboard shortcuts"
            onClick={() => toggle(!help)}
          >
            <Keyboard aria-hidden="true" />
          </button>
          {mode}
        </header>
        {help && (
          <ShortcutHelp
            onClose={() => {
              toggle(false);
              requestAnimationFrame(() => helpTrigger.current?.focus());
            }}
          />
        )}
        {(notice || busy) && (
          <div
            className={
              "notice" +
              (!busy && /check|choose|failed|changed|invalid|cannot/i.test(notice)
                ? " notice-error"
                : "")
            }
            role="status"
            aria-live="polite"
          >
            {busy ? "Saving…" : notice}
          </div>
        )}
        <div className="content">
          {view === 3 ? (
            <Analysis
              b={b}
              request={report}
              month={month}
              period={period}
              open={(id) => {
                const r = b.records.find((x) => x.input.id === id);
                if (r) pick(r.input);
              }}
            />
          ) : view === 15 ? (
            <ImportHistory
              backup={backup}
              request={migration}
              busy={busy}
              sequence={b.sequence}
              commit={commit}
            />
          ) : view === 14 ? (
            <FX b={b} busy={busy} commit={commit} />
          ) : view === 13 ? (
            <SmsReview b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 12 ? (
            <Sharing
              b={b}
              commit={commit}
              busy={busy}
              dirty={mark}
              split={split}
            />
          ) : view === 11 ? (
            <Goals b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 10 ? (
            <Budgets
              b={b}
              preview={preview}
              busy={busy}
              commit={commit}
              dirty={mark}
            />
          ) : view === 9 ? (
            <BankPlans b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 8 ? (
            <Subscriptions b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 7 ? (
            <CreditCards b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 6 ? (
            <Installments b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 5 ? (
            <Planner b={b} commit={commit} busy={busy} dirty={mark} />
          ) : view === 1 ? (
            <Batch
              b={b}
              busy={busy}
              commit={commit}
              report={message}
              dirty={mark}
            />
          ) : (
            <>
              <section className="work">
                {view !== 4 ? (
                  <>
                    <div className="actions">
                      <button
                        type="button"
                        aria-label="Previous month"
                        title="Previous month"
                        onClick={() => chooseMonth(-1)}
                      >
                        <ChevronLeft aria-hidden="true" />
                      </button>
                      <h2>{monthName(month)}</h2>
                      <button
                        type="button"
                        aria-label="Next month"
                        title="Next month"
                        onClick={() => chooseMonth(1)}
                      >
                        <ChevronRight aria-hidden="true" />
                      </button>
                      <select
                        aria-label="Filter by account"
                        disabled={!!checked.length}
                        value={acc}
                        onChange={(e) => filter(e.target.value)}
                      >
                        <option value="">All accounts</option>
                        {b.accounts.map((a) => (
                          <option key={a.id} value={a.id}>
                            {a.name}
                          </option>
                        ))}
                      </select>
                      {view === 0 && hasFilters && (
                        <button type="button" onClick={resetFilters}>
                          Reset filters
                        </button>
                      )}
                      <button
                        type="button"
                        aria-label="Export visible CSV"
                        title="Download currently visible rows as CSV"
                        onClick={() => csv(rows, b)}
                      >
                        <Download aria-hidden="true" /> CSV
                      </button>
                    </div>
                    {view === 0 && (
                      <div className="actions type-tabs" role="tablist" aria-label="Filter by transaction type">
                        {(
                          [
                            ["ALL", "All"],
                            ["EXPENSE", "Expenses"],
                            ["INCOME", "Income"],
                            ["TRANSFER", "Transfers"],
                          ] as const
                        ).map(([val, label]) => (
                          <button
                            key={val}
                            type="button"
                            role="tab"
                            aria-selected={typeFilter === val}
                            className={typeFilter === val ? "active" : ""}
                            onClick={() => setTypeFilter(val)}
                          >
                            {label}
                          </button>
                        ))}
                      </div>
                    )}
                    <div className="metrics">
                      {[
                        ["Monthly surplus", sum.net],
                        ["Income", sum.income],
                        ["Expenses", sum.spent],
                      ].map(([label, value]) => (
                        <div key={String(label)}>
                          <small>{label}</small>
                          <h2>{money(value)}</h2>
                        </div>
                      ))}
                    </div>
                  </>
                ) : (
                  <>
                    <small>Net worth</small>
                    <h1>{money(b.net)}</h1>
                  </>
                )}
                {view === 0 && grid}
                {view === 2 && (
                  <>
                    {calendar()}
                    <h3>
                      {day} · {money(totals(rows).net)}
                    </h3>
                    {grid}
                  </>
                )}
                {view === 4 && (
                  <div className="cards">
                    {accounts.map((a) => (
                      <button
                        type="button"
                        key={a.id}
                        className={acc === a.id ? "active" : ""}
                        aria-pressed={acc === a.id}
                        title={a.name + " · " + money(a.balance)}
                        onClick={() => {
                          if (discard()) {
                            clear();
                            filter(a.id);
                          }
                        }}
                      >
                        <small>{a.kind}</small>
                        <b className="card-name">{a.name}</b>
                        <h2 className="card-balance">{money(a.balance)}</h2>
                      </button>
                    ))}
                  </div>
                )}
              </section>
              {draft ? (
                <section
                  className="panel"
                  ref={panelRef}
                  role="region"
                  aria-label={
                    draft.version < 0 ? "New transaction" : "Edit transaction"
                  }
                >
                  <div className="actions">
                    <h3>
                      {draft.version < 0
                        ? "New transaction"
                        : "Edit transaction"}
                    </h3>
                    <button
                      type="button"
                      aria-label="Close editor"
                      title="Close editor (Esc)"
                      onClick={() => pick(null)}
                    >
                      <X aria-hidden="true" />
                    </button>
                  </div>
                  {stale && (
                    <>
                      {staleText}
                      {selected && (
                        <p>
                          Current · {selected.title} ·{" "}
                          {money(selected.input.amount)} · {selected.input.note}
                        </p>
                      )}
                      <button
                        onClick={() => {
                          if (!selected && draft.version >= 0) return;
                          rev(b.sequence);
                          edit({
                            ...draft,
                            version: selected?.input.version ?? -1,
                          });
                        }}
                      >
                        Keep draft against current version
                      </button>
                      {selected && (
                        <button onClick={() => pick(selected.input)}>
                          Reload record
                        </button>
                      )}
                    </>
                  )}
                  {!kinds.includes(draft.type) && draft.type !== "REFUND" ? (
                    <p>Edit this entry on the phone.</p>
                  ) : (
                    <>
                      <div className="types">
                        {draft.type === "REFUND" ? (
                          <strong>Linked refund</strong>
                        ) : (
                          kinds.map((t) => (
                            <button
                              type="button"
                              disabled={draft.version >= 0}
                              key={t}
                              className={t === draft.type ? "active" : ""}
                              aria-pressed={t === draft.type}
                              onClick={() => {
                                const v = blank(b, draft.day, t, draft.account);
                                change({
                                  type: t,
                                  allocation: {},
                                  category: v.category,
                                  destination: v.destination,
                                  fee: "",
                                  deducted: false,
                                });
                              }}
                            >
                              {title(t)}
                            </button>
                          ))
                        )}
                      </div>
                      <fieldset disabled={busy}>
                        <label>
                          Amount (৳)
                          <input
                            autoFocus
                            aria-label="Amount"
                            className="amount"
                            ref={amount}
                            inputMode="decimal"
                            value={draft.amount}
                            onChange={(e) => change({ amount: e.target.value })}
                          />
                        </label>
                        <label>
                          Account
                          <select
                            value={draft.account}
                            onChange={(e) =>
                              change({ account: e.target.value })
                            }
                          >
                            {accountOptions}
                          </select>
                        </label>
                        {draft.type === "TRANSFER" ? (
                          <>
                            <label>
                              Destination
                              <select
                                value={draft.destination || ""}
                                onChange={(e) =>
                                  change({ destination: e.target.value })
                                }
                              >
                                <option value="">Choose</option>
                                {accountOptions}
                              </select>
                            </label>
                            <label>
                              Fee
                              <input
                                value={draft.fee}
                                onChange={(e) =>
                                  change({ fee: e.target.value })
                                }
                              />
                            </label>
                            <label>
                              <input
                                type="checkbox"
                                checked={draft.deducted}
                                onChange={(e) =>
                                  change({ deducted: e.target.checked })
                                }
                              />{" "}
                              Deduct fee from transfer
                            </label>
                          </>
                        ) : (
                          <label>
                            Category
                            <select
                              disabled={
                                draft.type === "REFUND" ||
                                !!Object.keys(draft.allocation ?? {}).length
                              }
                              value={draft.category || ""}
                              onChange={(e) =>
                                change({ category: e.target.value })
                              }
                            >
                              {b.categories
                                .filter(
                                  (c) =>
                                    c.type ===
                                      (draft.type === "REFUND"
                                        ? "EXPENSE"
                                        : draft.type) &&
                                    (!c.archived || c.id === draft.category),
                                )
                                .map((c) => (
                                  <option key={c.id} value={c.id}>
                                    {c.label}
                                  </option>
                                ))}
                            </select>
                          </label>
                        )}
                        {draft.type === "EXPENSE" && (
                          <>
                            {draft.category &&
                            !Object.keys(draft.allocation ?? {}).length ? (
                              <button
                                onClick={() =>
                                  change({
                                    allocation: {
                                      [draft.category!]: draft.amount,
                                    },
                                  })
                                }
                              >
                                Split by category
                              </button>
                            ) : (
                              draft.category && (
                                <>
                                  {Object.entries(draft.allocation ?? {}).map(
                                    ([key, v]) => (
                                      <label key={key}>
                                        {
                                          b.categories.find((c) => c.id === key)
                                            ?.label
                                        }
                                        <input
                                          value={v}
                                          inputMode="decimal"
                                          onChange={(e) =>
                                            change({
                                              allocation: {
                                                ...draft.allocation,
                                                [key]: e.target.value,
                                              },
                                            })
                                          }
                                        />
                                        {key !== draft.category && (
                                          <button
                                            onClick={() => {
                                              const next = {
                                                ...draft.allocation,
                                              };
                                              delete next[key];
                                              change({ allocation: next });
                                            }}
                                          >
                                            Remove share
                                          </button>
                                        )}
                                      </label>
                                    ),
                                  )}
                                  <select
                                    aria-label="Add split category"
                                    value=""
                                    onChange={(e) =>
                                      change({
                                        allocation: {
                                          ...draft.allocation,
                                          [e.target.value]: "",
                                        },
                                      })
                                    }
                                  >
                                    <option value="" disabled>
                                      Add category
                                    </option>
                                    {b.categories
                                      .filter(
                                        (c) =>
                                          c.type === "EXPENSE" &&
                                          !c.archived &&
                                          !(c.id in (draft.allocation ?? {})),
                                      )
                                      .map((c) => (
                                        <option key={c.id} value={c.id}>
                                          {c.label}
                                        </option>
                                      ))}
                                  </select>
                                  <button
                                    onClick={() => change({ allocation: {} })}
                                  >
                                    Use one category
                                  </button>
                                </>
                              )
                            )}
                            {draft.id && (
                              <button
                                disabled={stale}
                                onClick={() => {
                                  if (!discard()) return;
                                  const purchase = selected?.input;
                                  if (!purchase) return;
                                  edit({
                                    ...blank(
                                      b,
                                      b.today,
                                      "REFUND",
                                      purchase.account,
                                    ),
                                    category: purchase.category,
                                    purchase: purchase.id,
                                  });
                                  mark(true);
                                }}
                              >
                                Record linked refund
                              </button>
                            )}
                          </>
                        )}
                        <div className="two">
                          <label>
                            Date
                            <input
                              type="date"
                              value={draft.day}
                              onChange={(e) => change({ day: e.target.value })}
                            />
                          </label>
                          <label>
                            Time
                            <input
                              type="time"
                              value={draft.time}
                              onChange={(e) => change({ time: e.target.value })}
                            />
                          </label>
                        </div>
                        <label>
                          Note
                          <textarea
                            aria-label="Note"
                            value={draft.note}
                            onChange={(e) => change({ note: e.target.value })}
                          />
                        </label>
                        <details>
                          <summary>Details</summary>
                          {(["merchant", "tags", "reference"] as const).map(
                            (k) => (
                              <label key={k}>
                                {title(k)}
                                <input
                                  value={draft[k]}
                                  onChange={(e) =>
                                    change({ [k]: e.target.value })
                                  }
                                />
                              </label>
                            ),
                          )}
                          <label>
                            <input
                              type="checkbox"
                              checked={draft.star}
                              onChange={(e) =>
                                change({ star: e.target.checked })
                              }
                            />{" "}
                            Bookmark
                          </label>
                          {draftKey && (
                            <AttachmentsPanel
                              draftKey={draftKey}
                              entryId={draft.id}
                              items={draftAttachments}
                              disabled={busy}
                              onUpload={uploadAttachment}
                              onDownload={downloadAttachment}
                              onDiscard={discardAttachment}
                              onChange={(next, stagedAdded, stagedRemoved) => {
                                if (stagedAdded) {
                                  stagedAttachmentIds.current.add(stagedAdded);
                                }
                                if (
                                  stagedRemoved &&
                                  stagedAttachmentIds.current.has(stagedRemoved)
                                ) {
                                  stagedAttachmentIds.current.delete(stagedRemoved);
                                  void discardAttachment(stagedRemoved, draftKey);
                                }
                                setDraftAttachments(next);
                                change({
                                  attachmentIds: next.map((a) => a.id),
                                  draftKey,
                                });
                              }}
                              onStatus={message}
                            />
                          )}
                        </details>
                        <button
                          className="primary"
                          disabled={stale}
                          onClick={() => save()}
                        >
                          Save changes
                        </button>
                        {draft.version < 0 && (
                          <button disabled={stale} onClick={() => save(true)}>
                            Save and add another
                          </button>
                        )}
                      </fieldset>
                    </>
                  )}
                </section>
              ) : checked.length ? (
                <section className="panel">
                  <h3>Bulk edit · {checked.length}</h3>
                  {stale && staleText}
                  {hiddenChecked.length > 0 && (
                    <div className="warning" role="status">
                      {hiddenChecked.length} selected row
                      {hiddenChecked.length === 1 ? " is" : "s are"} hidden by
                      active filters. Clear hidden rows or review before saving.
                    </div>
                  )}
                  <p>Spending {money(totals(checked).spent)}</p>
                  <div className="actions">
                    {hiddenChecked.length > 0 ? (
                      <>
                        <button
                          type="button"
                          disabled={visibleSelectedCount === 0}
                          onClick={() => void copySelectedRows("visible")}
                        >
                          Copy visible ({visibleSelectedCount})
                        </button>
                        <button
                          type="button"
                          onClick={() => void copySelectedRows("all")}
                        >
                          Copy all selected ({checked.length})
                        </button>
                      </>
                    ) : (
                      <button
                        type="button"
                        onClick={() => void copySelectedRows("visible")}
                      >
                        Copy selected ({visibleSelectedCount})
                      </button>
                    )}
                  </div>
                  <label>
                    Move to account
                    <select value={to} onChange={(e) => target(e.target.value)}>
                      <option value="">Choose</option>
                      {accountOptions}
                    </select>
                  </label>
                  {checked.map((r) => (
                    <p key={r.input.id}>
                      {r.title} · {name(r.input.account)} → {name(to) || "…"} ·{" "}
                      {money(r.input.amount)}
                    </p>
                  ))}
                  <button
                    className="primary"
                    disabled={
                      !to ||
                      busy ||
                      stale ||
                      checked.some((c) => c.input.type !== "EXPENSE")
                    }
                    onClick={async () => {
                      if (
                        await commit({
                          sequence: base,
                          rows: checked.map((c) => ({
                            ...c.input,
                            account: to,
                          })),
                        })
                      ) {
                        check([]);
                        target("");
                      }
                    }}
                  >
                    Move selected expenses
                  </button>
                  <button onClick={() => pick(null)}>Cancel</button>
                </section>
              ) : view === 2 ? (
                <section className="panel" role="region" aria-label={"Details for " + day}>
                  <h3>{day}</h3>
                  <button
                    type="button"
                    className="primary"
                    onClick={(e) => create(e.currentTarget)}
                  >
                    Add on this day
                  </button>
                  <label>
                    Day memo
                    <textarea
                      value={memo}
                      onChange={(e) => {
                        setMemo(e.target.value);
                        mark(true);
                      }}
                    />
                  </label>
                  {stale && dirty && staleText}
                  <button
                    disabled={busy || !dirty || stale}
                    onClick={async () => {
                      if (
                        await commit({
                          action: "memo",
                          sequence: base,
                          day,
                          memo,
                        })
                      )
                        mark(false);
                    }}
                  >
                    Save memo
                  </button>
                </section>
              ) : view === 4 && account ? (
                <section className="panel">
                  <h3>{account.name}</h3>
                  <h2>{money(account.balance)}</h2>
                  <label>
                    {liability ? "Reported debt" : "Reported balance"}
                    <input
                      value={actual}
                      onChange={(e) => {
                        balance(e.target.value);
                        mark(true);
                      }}
                    />
                  </label>
                  <label>
                    Reason
                    <input
                      value={reason}
                      onChange={(e) => {
                        explain(e.target.value);
                        mark(true);
                      }}
                    />
                  </label>
                  {stale && dirty && staleText}
                  <button
                    className="primary"
                    disabled={busy || !difference || !reason.trim() || stale}
                    onClick={async () => {
                      if (
                        confirm(
                          "Adjust " +
                            account.name +
                            " by " +
                            money(difference) +
                            "?",
                        ) &&
                        (await commit({
                          action: "reconcile",
                          actual,
                          account: account.id,
                          sequence: base,
                          confirmed: true,
                          memo: reason,
                        }))
                      ) {
                        mark(false);
                        balance("");
                        explain("");
                      }
                    }}
                  >
                    Reconcile · {money(difference)}
                  </button>
                  <h3>Account history</h3>
                  {b.records
                    .filter((r) => account.id in r.legs)
                    .map((r) => (
                      <p key={r.input.id}>
                        {r.input.day} · {r.title} · {money(r.legs[account.id])}
                      </p>
                    ))}
                </section>
              ) : null}
            </>
          )}
        </div>
      </main>
    </div>
  );
}
