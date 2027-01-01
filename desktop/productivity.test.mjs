import assert from "node:assert/strict";
import test from "node:test";
import { buildSync } from "esbuild";
import { pathToFileURL } from "node:url";
import { writeFileSync, unlinkSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";

// Bundle src/productivity.ts (and its ./model dependency) into a temp ESM module for Node test execution
const bundle = buildSync({
  entryPoints: ["src/productivity.ts"],
  bundle: true,
  format: "esm",
  platform: "node",
  write: false,
});
const tmpModulePath = join(tmpdir(), `mint-productivity-${process.pid}.mjs`);
writeFileSync(tmpModulePath, bundle.outputFiles[0].text, "utf8");
const {
  formatBatchLinesAsTsv,
  formatRowsAsTsv,
  formatTsvTextCell,
  selectRowsForCopy,
} = await import(pathToFileURL(tmpModulePath).href);
try {
  unlinkSync(tmpModulePath);
} catch {
  // best-effort cleanup
}

const book = {
  today: "2026-12-31",
  sequence: 1,
  accounts: [
    { id: "acc-1", name: "=CashWallet", kind: "CASH", archived: false, balance: 1000n },
    { id: "acc-2", name: "বাংলা ব্যাংক", kind: "BANK", archived: false, balance: 5000n },
  ],
  categories: [
    { id: "cat-1", type: "EXPENSE", label: "+Food\nDining", archived: false },
    { id: "cat-2", type: "INCOME", label: "বেতন", archived: false },
  ],
  records: [],
  memos: {},
};

test("formatTsvTextCell neutralizes formula prefixes, leading whitespace, line breaks, and preserves Bengali", () => {
  assert.equal(formatTsvTextCell("=1+2"), "'=1+2");
  assert.equal(formatTsvTextCell("   =SUM(A1:A5)"), "'=SUM(A1:A5)");
  assert.equal(formatTsvTextCell("+cmd|' /C calc'!A0"), "'+cmd|' /C calc'!A0");
  assert.equal(formatTsvTextCell("-100+200"), "'-100+200");
  assert.equal(formatTsvTextCell("@SUM(1,2)"), "'@SUM(1,2)");
  assert.equal(formatTsvTextCell("＝1+2"), "'＝1+2");
  assert.equal(formatTsvTextCell("\n\t=1+2"), "'=1+2");
  assert.equal(formatTsvTextCell("Line 1\r\nLine 2\tবাংলা নোট"), "Line 1 Line 2 বাংলা নোট");
  assert.equal(formatTsvTextCell("বাংলা বাজার খরচ"), "বাংলা বাজার খরচ");
});

test("formatRowsAsTsv and formatBatchLinesAsTsv sanitize all text cells while preserving numeric amounts", () => {
  const line = {
    id: "tx-1",
    version: 0,
    day: "2026-12-31",
    time: "12:00",
    type: "EXPENSE",
    account: "acc-1",
    category: "cat-1",
    destination: null,
    amount: "450.50",
    fee: "0",
    note: "  =1+2\nবাংলা নোট",
    merchant: "",
    reference: "",
    tags: "",
  };
  const row = {
    title: "@Food\tLunch",
    input: line,
  };

  const rowsTsv = formatRowsAsTsv([row], book);
  const rowCols = rowsTsv.split("\n")[1].split("\t");
  assert.equal(rowCols[0], "2026-12-31");
  assert.equal(rowCols[1], "EXPENSE");
  assert.equal(rowCols[2], "'=CashWallet");
  assert.equal(rowCols[3], "'@Food Lunch");
  assert.equal(rowCols[4], "450.50");
  assert.equal(rowCols[5], "'=1+2 বাংলা নোট");

  const batchTsv = formatBatchLinesAsTsv([line], book);
  const batchCols = batchTsv.split("\n")[1].split("\t");
  assert.equal(batchCols[2], "'=CashWallet");
  assert.equal(batchCols[3], "'+Food Dining");
  assert.equal(batchCols[4], "450.50");
  assert.equal(batchCols[5], "'=1+2 বাংলা নোট");

  // Masked amount is never copied verbatim
  const maskedLine = { ...line, amount: "••••" };
  const maskedCols = formatBatchLinesAsTsv([maskedLine], book).split("\n")[1].split("\t");
  assert.equal(maskedCols[4], "");
});

test("both clipboard exports safely preserve invalid amount cells", () => {
  const base = { id: "tx-1", day: "2026-12-31", type: "EXPENSE", account: "acc-1", category: "cat-1", note: "" };
  for (const [amount, expected] of [
    ["=1+2", "'=1+2"],
    ["  +cmd|' /C calc'!A0", "'+cmd|' /C calc'!A0"],
    ["\t@SUM(1,2)\n", "'@SUM(1,2)"],
    ["1\t=1+2\nবাংলা", "1 =1+2 বাংলা"],
    ["-12.50", "-12.50"],
    ["450.50", "450.50"],
    ["••••", ""],
  ]) {
    const line = { ...base, amount };
    const batch = formatBatchLinesAsTsv([line], book).split("\n")[1].split("\t");
    const posted = formatRowsAsTsv([{ title: "Food", input: line }], book).split("\n")[1].split("\t");
    assert.equal(batch.length, 6);
    assert.equal(posted.length, 6);
    assert.equal(batch[4], expected, `batch amount ${JSON.stringify(amount)}`);
    assert.equal(posted[4], expected, `posted amount ${JSON.stringify(amount)}`);
  }
});

test("selectRowsForCopy enforces explicit visible vs all scope including hidden-only selection", () => {
  const r1 = { title: "Food", input: { id: "1" } };
  const r2 = { title: "Rent", input: { id: "2" } };
  const r3 = { title: "Bills", input: { id: "3" } };

  // Hidden-only case: r1 is checked, but only r2 & r3 are currently visible
  assert.deepEqual(selectRowsForCopy([r2, r3], [r1], "visible"), []);
  assert.deepEqual(selectRowsForCopy([r2, r3], [r1], "all"), [r1]);

  // Mixed case: r1 hidden, r3 visible (checked order [r1, r3], visible order [r3, r2])
  assert.deepEqual(selectRowsForCopy([r3, r2], [r1, r3], "visible"), [r3]);
  assert.deepEqual(selectRowsForCopy([r3, r2], [r1, r3], "all"), [r3, r1]);
});
