import { useState } from "react";
import type { Commit } from "./main";
type Review = {
  sequence: number;
  accepted: number;
  linked: number;
  skipped: number;
  issues: Record<string, string>;
  balances: string[];
  details: string[];
  headers: string[];
  sheets?: string[];
  selectedSheet?: string;
};
export function ImportHistory({
  backup,
  request,
  commit,
  busy,
  sequence,
}: {
  backup: (file?: File) => Promise<void>;
  request: (body: object) => Promise<string>;
  commit: Commit;
  busy: boolean;
  sequence: number;
}) {
  const [file, choose] = useState<File>(),
    [source, select] = useState("Generic"),
    [dates, order] = useState("ISO"),
    [mapping, map] = useState(""),
    [skip, omit] = useState(""),
    [distinct, allow] = useState(""),
    [sheet, setSheet] = useState(""),
    [result, set] = useState<{ review: Review; migration: object }>(),
    [message, say] = useState(""),
    [loading, wait] = useState(false);
  async function transfer(file?: File) {
    wait(true);
    try {
      await backup(file);
      say(
        file
          ? "Review on phone before replacing any records."
          : "Encrypted download started.",
      );
    } catch {
      say("Check phone approval, file size and connection.");
    } finally {
      wait(false);
    }
  }
  async function preview() {
    if (!file) return;
    say("");
    wait(true);
    set(undefined);
    try {
      if (file.size > 360 * 1024)
        throw Error(
          "Choose up to 360 KiB on PC, or use Android for larger files.",
        );
      const bytes = new Uint8Array(await file.arrayBuffer());
      let raw = "";
      for (let i = 0; i < bytes.length; i += 8192)
        raw += String.fromCharCode(...bytes.subarray(i, i + 8192));
      const rows = (s: string) =>
        s
          .split(",")
          .map((v) => v.trim())
          .filter(Boolean)
          .map((v) => {
            if (!/^\d+$/.test(v)) throw Error("Check row numbers");
            return Number(v);
          });
      const migration = {
        source,
        dates,
        mapping,
        sheet,
        data: btoa(raw),
        skip: rows(skip),
        distinct: rows(distinct),
      };
      const review = JSON.parse(await request(migration)) as Review;
      set({ review, migration });
    } catch (e) {
      say(
        e instanceof Error && e.message
          ? e.message
          : "Check file, header mapping and connection.",
      );
    } finally {
      wait(false);
    }
  }
  const r = result?.review;
  return (
    <section className="work analysis">
      <details className="sheet">
        <summary>Encrypted backup</summary>
        <p>
          On your phone, open PC Manager → Backup transfer for this session.
          Approve a single download or upload within 60 seconds. Inspect and
          confirm restores on the phone.
        </p>
        <button disabled={busy || loading} onClick={() => transfer()}>
          Download encrypted backup
        </button>
        <label>
          {" "}
          Send backup to phone{" "}
          <input
            type="file"
            accept=".mint"
            disabled={busy || loading}
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) transfer(f);
              e.target.value = "";
            }}
          />
        </label>
      </details>
      <article className="sheet">
        <h2>Import history</h2>
        <p>
          Back up first. Use one worksheet or a delimited text file with a
          header. BDT only, up to 1,000 rows. Use existing accounts or add
          Opening rows with signed amounts and account kind.
        </p>
        <fieldset
          disabled={busy || loading}
          onChange={() => {
            set(undefined);
            say("");
          }}
        >
          <div className="actions controls">
            <input
              aria-label="History file"
              type="file"
              accept=".csv,.tsv,.txt,.xlsx"
              onChange={(e) => {
                choose(e.target.files?.[0]);
                setSheet("");
              }}
            />
            <select
              aria-label="Source"
              value={source}
              onChange={(e) => select(e.target.value)}
            >
              {["Generic", "Money Manager", "Shonchoy"].map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
            <select
              aria-label="Date order"
              value={dates}
              onChange={(e) => order(e.target.value)}
            >
              {["ISO", "DMY", "MDY"].map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
          </div>
          <p>
            Fields include date, type, account, amount, category, child, note,
            time, kind, currency, merchant, tags, reference, to and fee. Map one
            header per line.
          </p>
          <textarea
            placeholder="When=date"
            value={mapping}
            onChange={(e) => map(e.target.value)}
          />
          <div className="actions controls">
            <input
              placeholder="Skip rows e.g. 3,5"
              value={skip}
              onChange={(e) => omit(e.target.value)}
            />
            <input
              placeholder="Distinct payments e.g. 4,7"
              value={distinct}
              onChange={(e) => allow(e.target.value)}
            />
            <button disabled={!file} onClick={preview}>
              Preview import
            </button>
            {result && (
              <button
                type="button"
                onClick={() => {
                  set(undefined);
                  say("Preview cancelled. Nothing imported.");
                }}
              >
                Cancel preview
              </button>
            )}
          </div>
          {r?.sheets && r.sheets.length > 1 && (
            <div className="actions controls">
              <label>
                Worksheet
                <select
                  aria-label="Worksheet"
                  value={sheet}
                  onChange={(e) => setSheet(e.target.value)}
                >
                  <option value="">Choose worksheet</option>
                  {r.sheets.map((s) => (
                    <option key={s} value={s}>
                      {s}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          )}
        </fieldset>
        <p role="status">{message}</p>
        {r && result && (
          <>
            <p>
              Ready {r.accepted} · linked {r.linked} · skipped {r.skipped} ·
              unresolved {Object.keys(r.issues).length}
            </p>
            {r.sequence !== sequence && <p>Ledger changed. Preview again.</p>}
            {r.balances.map((v) => (
              <p key={v}>{v}</p>
            ))}
            {Object.entries(r.issues).map(([n, v]) => (
              <p key={n}>
                #{n} · {v}
              </p>
            ))}
            <button
              disabled={
                busy ||
                r.sequence !== sequence ||
                !!Object.keys(r.issues).length ||
                !r.accepted
              }
              onClick={async () => {
                if (
                  await commit({
                    sequence: r.sequence,
                    action: "import",
                    migration: result.migration,
                  })
                ) {
                  set(undefined);
                  say("Imported " + r.accepted + " rows");
                }
              }}
            >
              Import reviewed rows
            </button>
            {r.details.map((v) => (
              <p key={v}>{v}</p>
            ))}
          </>
        )}
      </article>
    </section>
  );
}
