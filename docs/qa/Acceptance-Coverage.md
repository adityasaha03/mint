# Acceptance Test Coverage Matrix (AT01–AT27)

**Repository baseline:** `c5f3086a5ef363d7037bd0f710b5934e47e6d611` (`0.7.0-alpha`)

This matrix maps all 27 end-to-end acceptance scenarios from [PRD.md](../../PRD.md#8-end-to-end-acceptance-scenarios) and [Implementation_Plan.md](../../Implementation_Plan.md#acceptance-traceability) to existing automated tests and remaining validation requirements. Automated host coverage does **not** constitute final physical user acceptance.

## Status Classifications

- **Fully covered by host tests** — Complete scenario logic asserted automatically on host (still subject to final UAT sign-off).
- **Partially covered** — Domain, API, or browser UI verified on host; device or platform validation remains open.
- **Requires Android device** — Needs physical Android hardware (Keystore, biometrics, WorkManager, SMS, TalkBack, Compose rendering).
- **Requires Windows device** — Needs physical Windows browser (certificate trust, LAN pairing, print/Excel inspection).
- **Requires representative samples** — Needs real redacted Bangladeshi bank/wallet SMS or Money Manager / Shonchoy export files.
- **Deferred to Phase C** — Cloud synchronization / personal Neon PostgreSQL.
- **Unimplemented** — Feature not yet implemented in production code.

## Coverage Table

| ID | Scenario | Primary status | Additional requirements | Automated test files |
|---|---|---|---|---|
| AT01 | Food with note, Entertainment without note, theme switch & M01 contrast | Partially covered | Requires Android device | `ledger/.../DisplayTest.kt`, `probes/desktop_ui_regression_test.py` (G6) |
| AT02 | Backdate yesterday's tuition to prior month, change account on PC | Partially covered | Requires Android device, Requires Windows device | `ledger/.../BookTest.kt`, `bridge/.../ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT03 | Bank-to-wallet transfer with fee + scan both alerts | Partially covered | Requires Android device, Requires representative samples | `BookTest.kt`, `SignalsTest.kt`, `ReviewTest.kt` |
| AT04 | Financed purchase, installment payment, partial refund | Partially covered | Requires Android device | `InstallmentTest.kt`, `probes/desktop_test.py` |
| AT05 | Restart after months offline (paused, manual-paid, missed renewal) | Partially covered | Requires Android device | `ScheduleTest.kt`, `RecoveryOracleTest.kt`, `probes/desktop_test.py` |
| AT06 | Backdate expense into capped rollover budget period | Partially covered | Requires Android device | `BudgetTest.kt`, `probes/desktop_test.py` |
| AT07 | Split restaurant bill, partial settlement, write-off | Partially covered | Requires Android device | `SharedTest.kt`, `probes/desktop_test.py` |
| AT08 | Valid alert, duplicate, OTP, marketing text, unknown format | Partially covered | Requires Android device, Requires representative samples | `SignalsTest.kt`, `InboxPageTest.kt`, `ReviewTest.kt` |
| AT09 | PC entry offline from internet, interrupt save & retry, two-tab conflict | Partially covered | Requires Android device, Requires Windows device | `ApiTest.kt`, `probes/ledger_test.py`, `probes/browser_test.py`, `probes/desktop_test.py` |
| AT10 | Clean restore with attachments, schedules, FX, archived accounts | Partially covered | Requires Android device | `RecoveryOracleTest.kt`, `ReceiptsTest.kt`, `BackupPolicyTest.kt`, `probes/mobile_storage_test.py`, `probes/desktop_test.py` |
| AT11 | Disable SMS, notifications, biometrics, internet; verify local & LAN use | Partially covered | Requires Android device, Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT12 | A-to-C Neon cutover, offline edit, conflict, rollback | Deferred to Phase C | — | None (Phase C deferred) |
| AT13 | Switch Daily ↔ Calendar on 31 Dec, empty date, six-row month | Partially covered | Requires Android device | `MonthTest.kt`, `probes/desktop_ui_regression_test.py` |
| AT14 | Compare Dec ৳21,500 vs Nov ৳25,000 (−14%), category breakdown | Partially covered | Requires Android device | `AnalysisTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT15 | Review More in both themes, clear SMS queue, verify PC Manager stays off | Partially covered | Requires Android device | `ReviewTest.kt`, `SmsApiTest.kt`, `probes/desktop_test.py` |
| AT16 | Switch accounts via pills, backdate purchase, filter Accounts | Partially covered | Requires Android device | `BookTest.kt`, `DisplayTest.kt`, `probes/desktop_ui_regression_test.py` |
| AT17 | D01: Edit filtered row into prior month, press `Ctrl+S` twice | Partially covered | Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT18 | D02: Backdate expense, attach receipt on PC, press `Ctrl+Enter` | Partially covered | Unimplemented (desktop receipt upload), Requires Windows device | `probes/desktop_ui_regression_test.py` (`Ctrl+Enter` clean draft), `probes/known_gaps_regression_test.py` (reproduces missing desktop upload) |
| AT19 | D03: Move two expenses totaling ৳350 Cash → bKash, stale conflict check | Partially covered | Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py` |
| AT20 | D04: Paste 5 rows with missing category in row 3, explicit 4-row save + fix | Partially covered | Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py`, `probes/ledger_test.py` |
| AT21 | D05: Compare ৳21,500 vs ৳25,000, drill down to Food ৳5,375, export matches | Partially covered | Requires Windows device | `ReportTest.kt`, `probes/reports_test.py`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py`, `probes/report_layout_test.py` |
| AT22 | D06: Select 31 Dec (−৳800), dated creation, moving updates both days | Partially covered | Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT23 | D07: Select bKash, filter liabilities, confirm-only reconciliation | Partially covered | Requires Windows device | `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT24 | D08: Open SMS suggestion in browser, confirm on Android, no raw SMS | Partially covered | Requires Android device, Requires Windows device | `SmsApiTest.kt`, `probes/desktop_test.py` |
| AT25 | D09: Expire, cancel, retry pairing with delayed approval rejected | Partially covered | Requires Android device, Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT26 | D10: Lock during unacknowledged save, reconnect receipt check, revoke tab | Partially covered | Requires Android device, Requires Windows device | `ApiTest.kt`, `probes/desktop_test.py`, `probes/desktop_ui_regression_test.py` |
| AT27 | Narrow browser, zoom 100%–200%, switch theme while editing | Partially covered | Requires Windows device | `probes/desktop_ui_regression_test.py` (G6) |

See [Physical Test Checklist](Physical-Test-Checklist.md) for the remaining hardware verification steps.
