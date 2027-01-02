export type Kind = "EXPENSE" | "INCOME" | "TRANSFER" | "ADJUSTMENT" | "REFUND";
export interface AttachmentInfo {
  id: string;
  name: string;
  size: number;
  mediaType: string;
}
export interface Line {
  allocation?: Record<string, string> | null;
  purchase?: string | null;
  attachmentIds?: string[] | null;
  draftKey?: string;
  id: string;
  version: number;
  type: Kind;
  day: string;
  time: string;
  account: string;
  amount: string;
  category: string | null;
  destination: string | null;
  fee: string;
  deducted: boolean;
  note: string;
  merchant: string;
  reference: string;
  tags: string;
  star: boolean;
}
export interface Row {
  input: Line;
  title: string;
  expense: string;
  income: string;
  legs: Record<string, string>;
  files: string[];
  attachments?: AttachmentInfo[];
  split: boolean;
}
export interface Terms {
  limit: string;
  pool: string;
  closingDay: number;
  cutoff: number;
  dueDay: number;
  minimum: string;
  target: string;
  window: string;
}
export type BankPeriod = {
  key: string;
  day: string;
  gross: string;
  tax: string;
  net: string;
  actual: string | null;
  status: string;
  pending: boolean;
  skipped: boolean;
  matches: string[];
};
export interface Book {
  fx: {
    digits: Record<string, number>;
    reporting: string;
    units: Record<string, string>;
    quotes: { code: string; day: number; rate: string }[];
  };
  nativeBalances: Record<string, string>;
  valuations: Record<string, string | null>;
  proposals: {
    id: string;
    service: string;
    status: string;
    inferred: boolean;
    uncertain: boolean;
    currency: string;
    basis: string;
    entry: Line;
    unknown: boolean;
    external: string;
    ref: string;
    balance: string | null;
    difference: string | null;
    link: string | null;
    matches: string[];
    peers: string[];
  }[];
  loans: {
    id: string;
    person: string;
    lent: boolean;
    principal: string;
    remaining: string;
    day: string;
    due: string | null;
    note: string;
    history: string[];
  }[];
  bills: {
    id: string;
    name: string;
    group: string;
    day: string;
    total: string;
    refundable: string;
    summary: string;
    parts: { name: string; paid: string; share: string }[];
    debts: {
      id: string;
      from: string;
      to: string;
      left: string;
      loan: string | null;
    }[];
  }[];
  goals: {
    funding: string | null;
    id: string;
    name: string;
    account: string;
    target: string;
    saved: string;
    free: string;
    deadline: string | null;
    monthly: string;
    next: string | null;
    needed: string | null;
    finish: string | null;
    paused: boolean;
    cancelled: boolean;
    history: string[];
  }[];
  bank: {
    id: string;
    name: string;
    kind: string;
    account: string;
    months: number;
    basis: string;
    compound: boolean;
    automatic: boolean;
    closed: string | null;
    rates: Record<string, string>;
    next: BankPeriod | null;
    events: BankPeriod[];
  }[];
  cards: {
    account: string;
    settings: Terms;
    outstanding: string;
    credit: string;
    used: string;
    available: string;
    utilization: string;
    spend: string;
    payments: string[];
    reviews: {
      day: string;
      cutoff: string;
      due: string;
      amount: string;
      minimum: string;
      paid: string;
      refunded: string;
      remaining: string;
      minimumLeft: string;
      saved: boolean;
      changed: boolean;
      overdue: boolean;
    }[];
  }[];
  eligible: string[];
  plans: {
    purchase: string;
    source: string;
    financed: string;
    paid: string;
    refunded: string;
    remaining: string;
    upcoming: Record<string, string>;
    payments: string[];
  }[];
  rules: {
    id: string;
    name: string;
    cadence: string;
    every: number;
    mode: string;
    paused: boolean;
    ended: boolean;
    next: string | null;
    amount: string;
    annual: string | null;
    monthly: string | null;
    notice: string | null;
    trial: string | null;
    account: string;
    category: string | null;
    original: string;
    prices: Record<string, string>;
    editablePrice: boolean;
    note: string;
  }[];
  dues: {
    key: string;
    name: string;
    day: string;
    amount: string;
    reason: string;
    reminder: boolean;
    matches: string[];
  }[];

  sequence: number;
  today: string;
  net: string;
  accounts: {
    id: string;
    name: string;
    balance: string;
    group: string;
    kind: string;
    archived: boolean;
  }[];
  categories: { id: string; label: string; type: Kind; archived: boolean }[];
  records: Row[];
  memos: Record<string, string>;
}
export const monthName = (m: string) =>
  new Date(m + "-01T12:00:00Z").toLocaleString("en", {
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  });
export const pad = (n: number) => String(n).padStart(2, "0");
export function shift(m: string, n: number) {
  const d = new Date(m + "-01T12:00:00Z");
  d.setUTCMonth(d.getUTCMonth() + n);
  return d.toISOString().slice(0, 7);
}
export function cents(s: string) {
  if (!/^-?\d+(\.\d{1,2})?$/.test(s)) throw Error("Invalid amount");
  const [a, b = ""] = s.replace("-", "").split(".");
  return (
    (s.startsWith("-") ? -1n : 1n) *
    (BigInt(a) * 100n + BigInt(b.padEnd(2, "0")))
  );
}
export function money(v: bigint | string) {
  const x = typeof v === "string" ? cents(v) : v,
    n = x < 0n ? -x : x;
  return (
    (x < 0n ? "−" : "") +
    "৳" +
    (n / 100n).toLocaleString("en-US") +
    (n % 100n ? "." + String(n % 100n).padStart(2, "0") : "")
  );
}
export function totals(rows: Row[]) {
  const income = rows.reduce((a, r) => a + cents(r.income), 0n),
    spent = rows.reduce((a, r) => a + cents(r.expense), 0n);
  return { income, spent, net: income - spent };
}
export const kinds: Kind[] = ["EXPENSE", "INCOME", "TRANSFER"];
export const title = (s: string) => s[0] + s.slice(1).toLowerCase();
export function blank(
  b: Book,
  day = b.today,
  type: Kind = "EXPENSE",
  source?: string,
): Line {
  const accounts = b.accounts.filter((a) => !a.archived);
  const account = source || accounts[0]?.id || "";
  return {
    id: "",
    version: -1,
    day,
    type,
    account,
    time: new Date().toLocaleTimeString("en-GB", {
      timeZone: "Asia/Dhaka",
      hour: "2-digit",
      minute: "2-digit",
    }),
    category:
      b.categories.find((c) => c.type === type && !c.archived)?.id ?? null,
    destination:
      type === "TRANSFER"
        ? (accounts.find((a) => a.id !== account)?.id ?? null)
        : null,
    amount: "",
    fee: "",
    deducted: false,
    note: "",
    tags: "",
    merchant: "",
    reference: "",
    star: false,
  };
}
export function validate(b: Book, r: Line) {
  if (
    !/^\d{4}-\d\d-\d\d$/.test(r.day) ||
    !Number.isFinite(Date.parse(r.day)) ||
    new Date(r.day).toISOString().slice(0, 10) !== r.day ||
    r.day > b.today
  )
    return "Check date";
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(r.time)) return "Check time";
  if (!/^\d{1,13}(\.\d{1,2})?$/.test(r.amount) || cents(r.amount) <= 0n)
    return "Check amount";
  if (
    !b.accounts.some(
      (a) => a.id === r.account && (!a.archived || r.version >= 0),
    )
  )
    return "Choose account";
  if (r.type === "REFUND") {
    const original = b.records.find((v) => v.input.id === r.purchase)?.input;
    if (
      !original ||
      original.type !== "EXPENSE" ||
      original.day > r.day ||
      original.account !== r.account ||
      original.category !== r.category
    )
      return "Check original purchase";
  } else if (r.type === "TRANSFER") {
    if (!r.destination || r.account === r.destination)
      return "Choose a different destination";
    if (r.fee && !/^\d{1,13}(\.\d{1,2})?$/.test(r.fee)) return "Check fee";
  } else if (
    !b.categories.some((c) => c.id === r.category && c.type === r.type)
  )
    return "Choose category";
  const portions = Object.entries(r.allocation ?? {});
  if (
    portions.length &&
    (r.type !== "EXPENSE" ||
      portions.length < 2 ||
      !portions.some(([id]) => id === r.category) ||
      portions.some(
        ([, v]) => !/^\d{1,13}(\.\d{1,2})?$/.test(v) || cents(v) <= 0n,
      ) ||
      portions.reduce((n, [, v]) => n + cents(v), 0n) !== cents(r.amount))
  )
    return "Split amounts must match the expense";
  return "";
}
export function csv(rows: Row[], b: Book) {
  const safe = (s: string) =>
    '"' + (/^[\s]*[=+@-]/.test(s) ? "'" : "") + s.replaceAll('"', '""') + '"';
  const lines = rows.map(({ input: r, title }) => [
    r.day,
    r.time,
    r.type,
    b.accounts.find((a) => a.id === r.account)?.name || "",
    title,
    r.amount,
    r.note,
  ]);
  const blob = new Blob(
    [
      [
        "Date,Time,Type,Account,Category,Amount,Note",
        ...lines.map((line) => line.map(safe).join(",")),
      ].join("\r\n"),
    ],
    { type: "text/csv;charset=utf-8" },
  );
  const link = document.createElement("a");
  link.href = URL.createObjectURL(blob);
  link.download = "Mint-export.csv";
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 2000);
}
