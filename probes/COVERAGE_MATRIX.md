# Mint Automated Acceptance Coverage Matrix (AT01–AT27)

Baseline repository commit: `c5f3086a5ef363d7037bd0f710b5934e47e6d611` (`0.7.0-alpha`).

Automated host-side tests do **not** replace physical Android and Windows user acceptance testing. Each scenario below is classified using the project's required coverage categories:

- **Fully covered by host tests** — Core logic and UI assertions verified on host (still requires final physical UAT where noted by `Implementation_Plan.md`).
- **Partially covered** — Domain, API, or browser UI verified on host; device/platform aspects remain open.
- **Requires Android device** — Depends on Android hardware, OS permissions, WorkManager, biometrics, Keystore, or Compose rendering.
- **Requires Windows device** — Depends on Windows browser certificate trust, LAN pairing, or Windows desktop print/Excel check.
- **Requires representative samples** — Depends on real redacted bank/wallet SMS or real Money Manager / Shonchoy export files.
- **Deferred to Phase C** — Cloud synchronization / personal Neon PostgreSQL.
- **Unimplemented** — Feature not yet implemented in production code.

| ID | Scenario summary | Primary status | Additional requirements | Automated host test coverage |
|---|---|---|---|---|
| AT01 | Category-first rows with/without notes, theme switch & M01 contrast | Partially covered | Requires Android device | `DisplayTest.kt`, `probes/desktop_ui_regression_test.py` (desktop light/dark WCAG >=4.5:1, empty note check) |
| AT02 | Backdate yesterday's tuition to prior month and change account on PC | Partially covered | Requires Android device, Requires Windows device | `BookTest.kt`, `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT03 | Bank-to-wallet transfer with fee, then scan both alerts | Partially covered | Requires Android device, Requires representative samples | `BookTest.kt`, `SignalsTest.kt`, `ReviewTest.kt` |
| AT04 | Financed purchase, installment payment, and partial refund | Partially covered | Requires Android device | `InstallmentTest.kt`, `probes/desktop_test.py` |
| AT05 | Restart after months offline with paused, manual-paid, and missed schedules | Partially covered | Requires Android device | `ScheduleTest.kt`, `RecoveryOracleTest.kt`, `probes/desktop_test.py` |
| AT06 | Backdate expense into capped rollover budget period | Partially covered | Requires Android device | `BudgetTest.kt`, `probes/desktop_test.py` |
| AT07 | Split restaurant bill, collect partial share, write off another | Partially covered | Requires Android device | `SharedTest.kt`, `probes/desktop_test.py` |
| AT08 | Scan valid alert, duplicate, OTP, marketing text, unknown format | Partially covered | Requires Android device, Requires representative samples | `SignalsTest.kt`, `InboxPageTest.kt`, `ReviewTest.kt` |
| AT09 | PC entry offline from internet, interrupt save & retry, two-tab conflict | Partially covered | Requires Android device, Requires Windows device | `ApiTest.kt`, `probes/ledger_test.py`, `probes/browser_test.py`, `probes/desktop_test.py` |
| AT10 | Clean-install backup restore with attachments, schedules, FX, archived accounts | Partially covered | Requires Android device | `RecoveryOracleTest.kt`, `ReceiptsTest.kt`, `BackupPolicyTest.kt`, `probes/mobile_storage_test.py`, `probes/desktop_test.py` |
| AT11 | Disable SMS, notifications, biometrics, internet; verify local & LAN use | Partially covered | Requires Android device, Requires Windows device | `probes/desktop_test.py` (local-only requests), `probes/desktop_ui_regression_test.py` (local-only requests) |
| AT12 | A-to-C Neon cutover, offline edit, conflict, and rollback | Deferred to Phase C | — | None (Phase C deliberately deferred) |
| AT13 | Switch Daily to Calendar on 31 Dec, empty date, six-row month | Partially covered | Requires Android device | `MonthTest.kt`, `probes/desktop_ui_regression_test.py` (desktop calendar empty day) |
| AT14 | Compare Dec ৳21,500 vs Nov ৳25,000 (−14%), category breakdown sums | Partially covered | Requires Android device | `AnalysisTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT15 | Review More in both themes, clear SMS queue, verify PC Manager stays off | Partially covered | Requires Android device | `ReviewTest.kt`, `SmsApiTest.kt`, `probes/desktop_test.py` |
| AT16 | Switch accounts via pills, backdate purchase, filter Accounts with fixed net worth | Partially covered | Requires Android device | `BookTest.kt`, `DisplayTest.kt`, `probes/desktop_ui_regression_test.py` |
| AT17 | D01: Edit filtered row into prior month, press Ctrl+S twice | Partially covered | Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT18 | D02: Backdate expense, attach receipt on PC, press Ctrl+Enter | Partially covered | Unimplemented (desktop receipt upload), Requires Windows device | `probes/desktop_ui_regression_test.py` (Ctrl+Enter clean next draft); `probes/known_gaps_regression_test.py` (reproduces missing desktop file upload) |
| AT19 | D03: Move two expenses totaling ৳350 Cash→bKash with stale conflict check | Partially covered | Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py` |
| AT20 | D04: Paste 5 rows with missing category in row 3, explicit 4-row save + fix row 3 | Partially covered | Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py`, `probes/ledger_test.py` |
| AT21 | D05: Compare ৳21,500 vs ৳25,000, drill down to Food ৳5,375, export matches | Partially covered | Requires Windows device | `ReportTest.kt`, `probes/reports_test.py`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py`, `probes/report_layout_test.py` |
| AT22 | D06: Select 31 Dec (−৳800), create dated entry, move updates both days | Partially covered | Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT23 | D07: Select bKash, filter liabilities, reconcile only with explicit confirmation | Partially covered | Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT24 | D08: Open SMS suggestion in browser, confirm on Android, no raw SMS in browser | Partially covered | Requires Android device, Requires Windows device | `SmsApiTest.kt`, `probes/desktop_test.py` |
| AT25 | D09: Expire, cancel, and retry pairing with delayed approval rejected | Partially covered | Requires Android device, Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT26 | D10: Lock during unacknowledged save, reconnect receipt check, revoke tab | Partially covered | Requires Android device, Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT27 | Narrow browser, zoom 100%–200%, switch theme while editing draft | Partially covered | Requires Windows device | `probes/desktop_ui_regression_test.py` (5 viewports + 100%–200% zoom + mid-edit theme switch) |

## Running the Regression Suites

```powershell
# 1. Build desktop production assets
npm run build --prefix desktop

# 2. Run cross-platform desktop UI, accessibility, responsive, zoom, batch & Unicode regression suite
python probes/desktop_ui_regression_test.py

# 3. Run report formatting, Bengali/taka & multi-page print layout regression suite
python probes/report_layout_test.py

# 4. Run isolated known-gap checks (documents open baseline gaps on main)
python probes/known_gaps_regression_test.py
```

## Isolated Known Gaps

See `probes/known_gaps_regression_test.py` for reproducible tests of baseline gaps on `c5f3086`:
1. `GAP-G1-FOCUS`: Focus is not restored to the originating control when closing the transaction editor via `Esc` (addressed in G1).
2. `GAP-G2-BATCH-INVALID`: Invalid batch cells lack `aria-invalid="true"` and visual error state (addressed in G2).
3. `GAP-G2-SORT`: Transactions table lacks sortable headers and `aria-sort` state (addressed in G2).
4. `GAP-PRIMARY-AT18`: Desktop New Transaction panel does not yet support receipt file upload to the phone backend (out of scope; requires backend API endpoint from the primary agent).
