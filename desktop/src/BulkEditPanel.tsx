import { useEffect, useState } from "react";
import { Book, Row, money, totals } from "./model";
import { CopySelectionScope } from "./productivity";
import { TagPatchMode, validateBulkSelection } from "./bulkValidation";

export type { TagPatchMode };

export interface BulkPatchPayload {
  targets: { id: string; version: number }[];
  account?: string | null;
  category?: string | null;
  day?: string | null;
  tagMode: TagPatchMode;
  tags: string;
}

export interface BulkPreviewData {
  sequence: number;
  eligibleCount: number;
  errorCount: number;
  spendingBefore: string;
  spendingAfter: string;
  incomeBefore: string;
  incomeAfter: string;
  accountImpacts: {
    accountId: string;
    name: string;
    before: string;
    after: string;
    delta: string;
  }[];
  rows: {
    id: string;
    version: number;
    title: string;
    ok: boolean;
    error: string;
    summary: string;
  }[];
}

interface BulkEditPanelProps {
  b: Book;
  baseSequence: number;
  stale: boolean;
  busy: boolean;
  checked: Row[];
  visibleSelectedCount: number;
  hiddenCheckedCount: number;
  onCopy: (scope: CopySelectionScope) => void;
  onClearHidden: () => void;
  onClearSelection: () => void;
  onPreview: (body: object) => Promise<string>;
  onApply: (sequence: number, bulk: BulkPatchPayload) => Promise<boolean>;
  onMessage: (s: string) => void;
}

export function BulkEditPanel({
  b,
  baseSequence,
  stale,
  busy,
  checked,
  visibleSelectedCount,
  hiddenCheckedCount,
  onCopy,
  onClearHidden,
  onClearSelection,
  onPreview,
  onApply,
  onMessage,
}: BulkEditPanelProps) {
  const [changeAccount, setChangeAccount] = useState(false);
  const [account, setAccount] = useState("");
  const [changeCategory, setChangeCategory] = useState(false);
  const [category, setCategory] = useState("");
  const [changeDate, setChangeDate] = useState(false);
  const [day, setDay] = useState(b.today);
  const [tagMode, setTagMode] = useState<TagPatchMode>("UNCHANGED");
  const [tags, setTags] = useState("");
  const [preview, setPreview] = useState<BulkPreviewData | null>(null);
  const [previewSig, setPreviewSig] = useState("");
  const [loading, setLoading] = useState(false);

  const bdtAccounts = b.accounts.filter(
    (a) => !a.archived && (b.fx.units[a.id] ?? "BDT") === "BDT",
  );
  const activeCategories = b.categories.filter((c) => !c.archived);

  const targets = checked.map((r) => ({
    id: r.input.id,
    version: r.input.version,
  }));
  const validation = validateBulkSelection({
    changeAccount,
    account,
    changeCategory,
    category,
    changeDate,
    day,
    tagMode,
    tags,
  });
  const bulk: BulkPatchPayload = {
    targets,
    account: changeAccount && account ? account : null,
    category: changeCategory && category ? category : null,
    day: changeDate && day ? day : null,
    tagMode,
    tags: tagMode === "UNCHANGED" || tagMode === "CLEAR" ? "" : tags,
  };
  const currentSig = JSON.stringify({
    baseSequence,
    bulk,
    missing: validation.missingFields,
  });
  const canPreview = validation.canPreview;
  const previewCurrent =
    canPreview && preview !== null && previewSig === currentSig && !stale;

  useEffect(() => {
    if ((previewSig && previewSig !== currentSig) || !canPreview) {
      setPreview(null);
      setPreviewSig("");
    }
  }, [currentSig, previewSig, canPreview]);

  async function runPreview() {
    if (!canPreview || busy || loading || stale) return;
    setLoading(true);
    onMessage("");
    try {
      const raw = await onPreview({
        operation: crypto.randomUUID(),
        sequence: baseSequence,
        action: "bulkPreview",
        bulk,
      });
      const parsed = JSON.parse(raw) as BulkPreviewData;
      setPreview(parsed);
      setPreviewSig(currentSig);
    } catch (e) {
      setPreview(null);
      setPreviewSig("");
      onMessage((e as Error).message || "Could not preview bulk edit.");
    } finally {
      setLoading(false);
    }
  }

  async function applyPatch() {
    if (!previewCurrent || !preview || preview.errorCount > 0 || busy) return;
    const ok = await onApply(baseSequence, bulk);
    if (ok) {
      setPreview(null);
      setPreviewSig("");
      setChangeAccount(false);
      setAccount("");
      setChangeCategory(false);
      setCategory("");
      setChangeDate(false);
      setTagMode("UNCHANGED");
      setTags("");
      onClearSelection();
    }
  }

  return (
    <section className="panel" role="region" aria-label="Bulk edit">
      <h3>Bulk edit · {checked.length}</h3>
      {stale && (
        <div className="warning" role="alert">
          Ledger changed. Reload or re-preview before applying bulk changes.
        </div>
      )}
      {hiddenCheckedCount > 0 && (
        <div className="warning" role="status">
          {hiddenCheckedCount} selected row
          {hiddenCheckedCount === 1 ? " is" : "s are"} hidden by active filters.
          Clear hidden rows or verify before applying.
        </div>
      )}
      <p>Spending {money(totals(checked).spent)}</p>
      <div className="actions">
        {hiddenCheckedCount > 0 ? (
          <>
            <button
              type="button"
              disabled={visibleSelectedCount === 0}
              onClick={() => onCopy("visible")}
            >
              Copy visible ({visibleSelectedCount})
            </button>
            <button type="button" onClick={() => onCopy("all")}>
              Copy all selected ({checked.length})
            </button>
            <button type="button" onClick={onClearHidden}>
              Clear hidden ({hiddenCheckedCount})
            </button>
          </>
        ) : (
          <button type="button" onClick={() => onCopy("visible")}>
            Copy selected ({visibleSelectedCount})
          </button>
        )}
      </div>

      <fieldset disabled={busy || loading} className="bulk-fields">
        <label className="bulk-check">
          <input
            type="checkbox"
            checked={changeAccount}
            onChange={(e) => setChangeAccount(e.target.checked)}
          />{" "}
          Change account
        </label>
        {changeAccount && (
          <select
            aria-label="Bulk target account"
            value={account}
            onChange={(e) => setAccount(e.target.value)}
          >
            <option value="">Choose BDT account</option>
            {bdtAccounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.name}
              </option>
            ))}
          </select>
        )}

        <label className="bulk-check">
          <input
            type="checkbox"
            checked={changeCategory}
            onChange={(e) => setChangeCategory(e.target.checked)}
          />{" "}
          Change category
        </label>
        {changeCategory && (
          <select
            aria-label="Bulk target category"
            value={category}
            onChange={(e) => setCategory(e.target.value)}
          >
            <option value="">Choose category</option>
            {activeCategories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.label} ({c.type.toLowerCase()})
              </option>
            ))}
          </select>
        )}

        <label className="bulk-check">
          <input
            type="checkbox"
            checked={changeDate}
            onChange={(e) => setChangeDate(e.target.checked)}
          />{" "}
          Change date
        </label>
        {changeDate && (
          <input
            type="date"
            aria-label="Bulk target date"
            value={day}
            max={b.today}
            onChange={(e) => setDay(e.target.value)}
          />
        )}

        <label>
          Tags
          <select
            aria-label="Bulk tag mode"
            value={tagMode}
            onChange={(e) => setTagMode(e.target.value as TagPatchMode)}
          >
            <option value="UNCHANGED">Keep existing tags</option>
            <option value="ADD">Add tags</option>
            <option value="REMOVE">Remove tags</option>
            <option value="REPLACE">Replace all tags</option>
            <option value="CLEAR">Clear all tags</option>
          </select>
        </label>
        {(tagMode === "ADD" || tagMode === "REMOVE" || tagMode === "REPLACE") && (
          <input
            aria-label="Bulk tags"
            placeholder="comma, separated, tags"
            value={tags}
            onChange={(e) => setTags(e.target.value)}
          />
        )}
      </fieldset>

      {validation.missingFields.length > 0 && (
        <div className="warning" role="alert">
          {validation.missingFields.map((msg) => (
            <div key={msg}>{msg}</div>
          ))}
        </div>
      )}

      <div className="actions">
        <button
          type="button"
          disabled={!canPreview || busy || loading || stale}
          onClick={() => void runPreview()}
        >
          {loading ? "Previewing…" : "Preview impact"}
        </button>
        <button
          type="button"
          className="primary"
          disabled={
            !previewCurrent ||
            !preview ||
            preview.errorCount > 0 ||
            busy ||
            stale
          }
          onClick={() => void applyPatch()}
        >
          Apply {checked.length} change{checked.length === 1 ? "" : "s"}
        </button>
        <button type="button" onClick={onClearSelection}>
          Clear selection
        </button>
      </div>

      {preview && (
        <div className="bulk-preview" role="status">
          <strong>
            Preview: {preview.eligibleCount} ready · {preview.errorCount} blocked
          </strong>
          <small>
            Spending {money(preview.spendingBefore)} →{" "}
            {money(preview.spendingAfter)}
          </small>
          {preview.accountImpacts.map((imp) => (
            <small key={imp.accountId}>
              {imp.name}: {money(imp.before)} → {money(imp.after)} (
              {imp.delta.startsWith("-") ? "" : "+"}
              {money(imp.delta)})
            </small>
          ))}
          <ul className="bulk-preview-list">
            {preview.rows.map((r) => (
              <li
                key={r.id}
                className={r.ok ? "batch-status-ok" : "batch-status-error"}
              >
                {r.title}: {r.ok ? r.summary : r.error}
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}
