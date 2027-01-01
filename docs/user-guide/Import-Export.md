# Import & Export Guide

Mint supports staged historical file imports and multiple financial report export formats. Always create a verified [encrypted backup](Backup-Recovery.md) before importing history.

> **Important distinction:** CSV, Excel (`.xlsx`), HTML, and PDF exports are **reports**, not restorable Mint backups. Use `.mint` encrypted backups for recovery.

## Staged History Import

Open **More → Import history** on Android or **Import history** in PC Manager. Files are always parsed and validated on the phone.

### Supported Formats & Limits
- **Formats:** UTF-8 delimited text (`.csv`, `.tsv`, `.txt` using comma, tab, or semicolon) or single-worksheet `.xlsx` (text dates and values only).
- **Limits:** Up to **1,000 data rows** and **64 columns**; maximum file size **1 MiB** on Android and **360 KiB** on PC Manager.
- **Currency:** Currently BDT only for staged history import. Record foreign-currency entries, recurring schedules, credit card terms, loans, goals, linked refunds, and receipt attachments separately.

### Columns & Custom Mapping
Standard field names: `date`, `time`, `type`, `account`, `amount`, `category`, `child`, `to`, `fee`, `currency`, `merchant`, `tags`, `reference`, `note`, `kind`.

- Map custom headers one per line (or comma-separated on Android) using `Header=field` (for example, `When=date`).
- Select a **Date order** (`ISO`, `DMY`, or `MDY`) and a **Source** label (`Generic`, `Money Manager`, or `Shonchoy`). Keep the same source label on later imports so Mint scopes duplicate detection properly. *(Note: Native Money Manager and Shonchoy export layouts have not yet been verified against real user exports; use mapped columns first.)*
- For new accounts, include `Opening` rows with a signed opening amount (negative for credit card / debt obligations) and `kind` (`CASH`, `BANK`, `WALLET`, `SAVINGS`, `CARD`, or `DEBT`). Leave `time`, `note`, `tags`, `merchant`, `category`, `to`, and `fee` empty on `Opening` rows (only `kind` is allowed beyond the shared fields `date`, `type`, `account`, `amount`, `currency`, and `reference`).
- Represent internal transfers as a **single** `Transfer` row using `to` (destination account) and optional `fee`—never split a transfer into two separate rows.

### Staging, Duplicate Handling & Atomic Commit
1. Select the file and run **Preview** / **Preview import**. Nothing is written to the ledger during preview.
2. Inspect the reconstructed account balances and counts (`Ready`, `linked`, `skipped`, `unresolved`).
3. Resolve every reported issue: either fix the source file, list row numbers to **Skip**, or list row numbers that are deliberately **Distinct payments**.
4. Tap **Import reviewed rows** to commit atomically against the reviewed ledger revision.

### Synthetic Examples
- [sample-import.csv](examples/sample-import.csv) — Synthetic BDT opening rows, expenses (including Bengali note), income, and a fee-bearing transfer.
- [sample-batch.tsv](examples/sample-batch.tsv) — Synthetic tab-separated rows ready for PC Manager **Batch entry**.
- See also the repository's existing fixture at [docs/phase7/example.csv](../phase7/example.csv).

## Reports & Exports

Open **Statistics** (Android or PC Manager), select your tab (`Expenses`, `Income`, `Budgets`, `Trends`, or `Statement`), period, currency, and filters, then export:

| Format | Notes & Safety |
|---|---|
| **CSV** | UTF-8 with BOM (`\uFEFF`) for Excel compatibility; cells starting with `=`, `+`, `-`, `@` (or full-width equivalents) are prefixed with `'` to prevent spreadsheet formula injection. |
| **XLSX** | Every cell is written as an explicit inline string (`t="inlineStr"`), preventing unintended formula evaluation. |
| **HTML** | Standalone local printable report with Bengali and `৳` typography and multi-page print CSS. |
| **Protected HTML** | Entering a **10–256 character password** encrypts the CSV, XLSX, or HTML payload with PBKDF2-HMAC-SHA256 (600,000 iterations) + AES-256-GCM inside a self-contained HTML unlocker you open locally in a desktop browser. The unlocked downloaded file is plaintext—protect or delete it separately. |
| **Print / Save PDF** | Uses Android Print Manager or browser print dialog (unencrypted). |

On Android, saved report files are read back and byte-verified; failed writes attempt document cleanup while leaving the ledger untouched.

See also: [Phase 6 Reports notes](../phase6/Reports.md) · [Phase 7 Import notes](../phase7/Import.md)
