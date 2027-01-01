import assert from "node:assert/strict";
import test from "node:test";
import { buildSync } from "esbuild";
import { pathToFileURL } from "node:url";
import { writeFileSync, unlinkSync } from "node:fs";
import { join } from "node:path";
import { tmpdir } from "node:os";

const bundle = buildSync({
  entryPoints: ["src/bulkValidation.ts"],
  bundle: true,
  format: "esm",
  platform: "node",
  write: false,
});
const tmpPath = join(tmpdir(), `mint-bulk-validation-${process.pid}.mjs`);
writeFileSync(tmpPath, bundle.outputFiles[0].text, "utf8");
const { validateBulkSelection } = await import(pathToFileURL(tmpPath).href);
try {
  unlinkSync(tmpPath);
} catch {
  // best-effort cleanup
}

const base = {
  changeAccount: false,
  account: "",
  changeCategory: false,
  category: "",
  changeDate: false,
  day: "2026-12-31",
  tagMode: "UNCHANGED",
  tags: "",
};

test("validateBulkSelection blocks preview when a checked account is empty even if another field is valid", () => {
  const res = validateBulkSelection({
    ...base,
    changeAccount: true,
    account: "",
    changeCategory: true,
    category: "cat-food",
  });
  assert.equal(res.canPreview, false);
  assert.equal(res.missingFields.length, 1);
  assert.match(res.missingFields[0], /account/i);
});

test("validateBulkSelection blocks preview when a checked category is empty even if account or tags are valid", () => {
  const res = validateBulkSelection({
    ...base,
    changeAccount: true,
    account: "acc-cash",
    changeCategory: true,
    category: "",
    tagMode: "ADD",
    tags: "work",
  });
  assert.equal(res.canPreview, false);
  assert.equal(res.missingFields.length, 1);
  assert.match(res.missingFields[0], /category/i);
});

test("validateBulkSelection blocks preview when a checked date is empty even if tags are valid", () => {
  const res = validateBulkSelection({
    ...base,
    changeDate: true,
    day: "",
    tagMode: "CLEAR",
  });
  assert.equal(res.canPreview, false);
  assert.equal(res.missingFields.length, 1);
  assert.match(res.missingFields[0], /date/i);
});

test("validateBulkSelection reports all missing checked fields independently", () => {
  const res = validateBulkSelection({
    ...base,
    changeAccount: true,
    account: "",
    changeCategory: true,
    category: "",
    changeDate: true,
    day: "",
    tagMode: "ADD",
    tags: "urgent",
  });
  assert.equal(res.canPreview, false);
  assert.equal(res.missingFields.length, 3);
});

test("validateBulkSelection allows preview when all checked fields have values", () => {
  const res = validateBulkSelection({
    ...base,
    changeAccount: true,
    account: "acc-bank",
    changeCategory: true,
    category: "cat-food",
    changeDate: true,
    day: "2026-12-20",
  });
  assert.equal(res.canPreview, true);
  assert.deepEqual(res.missingFields, []);
});

test("validateBulkSelection disallows preview when no field is checked", () => {
  const res = validateBulkSelection(base);
  assert.equal(res.hasCheckedField, false);
  assert.equal(res.canPreview, false);
  assert.deepEqual(res.missingFields, []);
});

test("tag actions requiring values cannot silently do nothing", () => {
  for (const tagMode of ["ADD", "REMOVE", "REPLACE"]) {
    const res = validateBulkSelection({ ...base, changeDate: true, tagMode, tags: " ,  ," });
    assert.equal(res.canPreview, false, tagMode);
    assert.match(res.missingFields[0], /tag/i);
    assert.equal(validateBulkSelection({ ...base, tagMode, tags: "work" }).canPreview, true);
  }
  assert.equal(validateBulkSelection({ ...base, tagMode: "CLEAR" }).canPreview, true);
});
