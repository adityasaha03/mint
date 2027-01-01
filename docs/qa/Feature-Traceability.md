# PRD Feature Traceability Matrix (M01–M29 & D01–D10)

**Baseline inspected:** `c5f3086a5ef363d7037bd0f710b5934e47e6d611` (`0.7.0-alpha`)

This document maps each requirement module from [PRD.md](../../PRD.md) to its actual implementation files in the repository and explicitly lists partial implementations, gaps, and deferred features.

## Functional Modules (M01–M29)

| Module | Status | Implementation files | Known gaps / pending items |
|---|---|---|---|
| **M01** Navigation & visual design | Implemented (device UAT pending) | `mobile/.../Mint.kt`, `Manage.kt`, `desktop/src/Workspace.tsx`, `style.css` | Physical font scaling, contrast & TalkBack audit pending |
| **M02** Dashboard & period summary | Implemented | `ledger/.../History.kt`, `mobile/.../Mint.kt`, `desktop/src/Workspace.tsx` | Customizable reorderable home panels not implemented (minimal default used) |
| **M03** Detailed transaction entry | Mostly implemented | `ledger/.../Book.kt`, `mobile/.../Editor.kt`, `desktop/src/Workspace.tsx`, `Batch.tsx` | Desktop receipt file upload (AT18) unimplemented; desktop has no inline calculator widget |
| **M04** History, calendar & memos | Implemented | `ledger/.../History.kt`, `mobile/.../Mint.kt`, `Tools.kt`, `desktop/src/Workspace.tsx` | Physical six-week month & dense-day device check pending |
| **M05** Categories & tags | Implemented | `ledger/.../Book.kt`, `mobile/.../Manage.kt`, `Editor.kt` | Per-category custom icon/color persistence not yet in `Category` model |
| **M06** Accounts & assets | Implemented | `ledger/.../Book.kt`, `mobile/.../Manage.kt`, `desktop/src/Workspace.tsx` | Per-account custom icon/color persistence & grouped collapsible view not yet in `Account` model |
| **M07** Credit cards | Implemented (partial) | `ledger/.../Cards.kt`, `mobile/.../CardSheet.kt`, `desktop/src/CreditCards.tsx` | Automatic statement imports, bulk shared-limit edits, issuer fee formulas, and saved statement editing remain open |
| **M08** Transfers & reconciliation | Implemented | `ledger/.../Book.kt`, `mobile/.../Editor.kt`, `Manage.kt`, `desktop/src/Workspace.tsx` | Transfer-to-expense custom reporting override not exposed |
| **M09** Recurring event scheduler | Implemented | `ledger/.../Schedule.kt`, `Recovery.kt`, `mobile/.../Planning.kt`, `desktop/src/Planner.tsx` | Physical reboot, battery restriction & long-running WorkManager validation pending |
| **M10** Interest & account fees | Implemented | `ledger/.../Bank.kt`, `mobile/.../BankSheet.kt`, `Planning.kt`, `desktop/src/BankPlans.tsx` | Issuer-specific formulas require manual verification |
| **M11** Installments | Implemented (partial) | `ledger/.../Installments.kt`, `mobile/.../Installments.kt`, `desktop/src/Installments.tsx` | Interest apportionment, plan renegotiation, and plan cancellation remain open |
| **M12** Subscriptions | Implemented (partial) | `ledger/.../Subscriptions.kt`, `mobile/.../Subscriptions.kt`, `desktop/src/Subscriptions.tsx` | BDT only; per-service icon persistence and FX renewal reconciliation remain open |
| **M13** Budgets | Implemented | `ledger/.../Budgets.kt`, `mobile/.../BudgetSheet.kt`, `desktop/src/Budgets.tsx`, `bridge/.../BudgetApi.kt` | Physical rollover & notification timing check pending |
| **M14** Savings goals | Implemented | `ledger/.../Goals.kt`, `mobile/.../GoalSheet.kt`, `desktop/src/Goals.tsx`, `bridge/.../GoalApi.kt` | Device verification pending |
| **M15** Lending & borrowing | Implemented | `ledger/.../Loans.kt`, `mobile/.../Loans.kt`, `desktop/src/Sharing.tsx`, `bridge/.../SharingApi.kt` | Device verification pending |
| **M16** Bill splitting | Implemented | `ledger/.../Bills.kt`, `mobile/.../Bills.kt`, `desktop/src/Sharing.tsx`, `bridge/.../SharingApi.kt` | Third-party direct refund (received by another member) outside current workflow |
| **M17** SMS suggestions | Implemented (synthetic only) | `ledger/.../Signals.kt`, `InboxPage.kt`, `Review.kt`, `mobile/.../Intake.kt`, `SmsSheet.kt`, `bridge/.../SmsApi.kt`, `desktop/src/SmsReview.tsx` | No real Bangladeshi bank/wallet templates certified yet; Android permission/reboot/multipart device checks pending |
| **M18** Categorization & rules | Implemented (local rules) | `ledger/.../Signals.kt`, `Review.kt`, `mobile/.../SmsSheet.kt`, `VoiceDraft.kt` | Optional receipt OCR and external AI parsing remain future candidates (not implemented) |
| **M19** Statistics & analytics | Implemented | `ledger/.../Analysis.kt`, `mobile/.../Analytics.kt`, `desktop/src/Analysis.tsx`, `bridge/.../ReportApi.kt` | Pie/donut/radar chart variants not implemented (Bars, Line, Table, Daily/Heatmap implemented) |
| **M20** Search & filtering | Implemented | `ledger/.../History.kt`, `mobile/.../Tools.kt`, `desktop/src/Workspace.tsx`, `Analysis.tsx` | Desktop saved search presets not exposed (Android has saved filters) |
| **M21** Currencies | Implemented (partial) | `ledger/.../Currency.kt`, `mobile/.../FxSheet.kt`, `desktop/src/Analysis.tsx` (`FX`) | Recurring, loan, installment, and card workflows remain BDT-only |
| **M22 A** Phone-hosted PC Manager | Implemented (experimental) | `bridge/.../PcServer.kt`, `LedgerApi.kt`, `mobile/src/pc/.../Desktop.kt`, `Connection.kt`, `Identity.kt`, `desktop/src/*` | Persistent browser trust enrollment, Windows LAN validation, and security review pending |
| **M22 C** Personal Neon cloud sync | Deferred to Phase C | None | Intentionally deferred; zero cloud code or credentials in `0.7.0-alpha` |
| **M23** Backup, restore & migration | Implemented (partial) | `ledger/.../Vault.kt`, `Receipts.kt`, `Migration.kt`, `ImportFile.kt`, `mobile/.../AutomaticBackup.kt`, `BackupSheet.kt`, `ImportSheet.kt`, `desktop/src/ImportHistory.tsx` | Native Money Manager & Shonchoy exports unverified against real samples; staged import BDT-only (1,000 rows) |
| **M24** Reports & exports | Implemented | `ledger/.../Reports.kt`, `mobile/.../Analytics.kt`, `desktop/src/Analysis.tsx` | Android print preview & Excel desktop visual check pending |
| **M25** Security & privacy | Implemented (review pending) | `mobile/.../MainActivity.kt`, `Storage.kt`, `ledger/.../Vault.kt`, `bridge/.../PcServer.kt` | Independent security review, PIN/biometric hardware matrix, and persistent TLS enrollment pending |
| **M26** Notifications & reminders | Implemented (device check pending) | `ledger/.../Reminders.kt`, `mobile/.../Alerts.kt`, `Planning.kt` | Device reboot, time-zone change, battery policy & notification navigation checks pending |
| **M27** Widgets & shortcuts | Implemented (RemoteViews) | `mobile/.../MintWidget.kt`, `VoiceDraft.kt`, `res/layout/mint_widget.xml`, `res/xml/shortcuts.xml` | Uses privacy-safe `RemoteViews` launcher (replaces Glance proposal); widget theme/transparency customization not yet persisted |
| **M28** Customization & localization | Partially implemented | `ledger/.../DisplayOptions.kt`, `mobile/.../Preferences.kt` | Accent color, custom icons, dashboard layout reordering, and Bengali UI translation not yet persisted (Bengali text/numerals & `৳` supported) |
| **M29** Integrity, revisions & recovery | Implemented (partial) | `ledger/.../Book.kt`, `Vault.kt`, `Recovery.kt`, `mobile/.../Manage.kt`, `Editor.kt` | Configurable automatic trash expiry remains open |

## Desktop Views (D01–D10)

| View | Primary file(s) | Status & gaps |
|---|---|---|
| **D01** Transactions & edit panel | `desktop/src/Workspace.tsx` | Implemented; desktop saved-search UI not yet added |
| **D02** New transaction | `desktop/src/Workspace.tsx` | Implemented; receipt file upload (AT18) requires backend endpoint |
| **D03** Bulk edit existing entries | `desktop/src/Workspace.tsx` | Implemented for moving expenses between accounts; bulk category/date/tag editing on desktop not yet wired to backend |
| **D04** Batch entry & CSV preview | `desktop/src/Batch.tsx` | Implemented (up to 200 rows, BDT expense/income, atomic & valid-only save) |
| **D05** Statistics | `desktop/src/Analysis.tsx` | Implemented (Bars, Line, Table, Heatmap, drill-down, CSV/XLSX/HTML/PDF export) |
| **D06** Calendar | `desktop/src/Workspace.tsx` | Implemented (month grid, day panel, memos, dated creation) |
| **D07** Accounts & reconciliation | `desktop/src/Workspace.tsx` | Implemented (net worth, cards, confirm-only reconciliation, account history); account create/edit remains on Android |
| **D08** SMS review | `desktop/src/SmsReview.tsx` | Implemented (Pending/Confirmed/Ignored, link, pair transfer, confirm, ignore, undo; no raw SMS exposed) |
| **D09** Connect phone | `desktop/src/main.tsx` | Implemented (8-digit invitation code, 6-char match, phone approval) |
| **D10** Session paused | `desktop/src/main.tsx` | Implemented (hides ledger immediately, receipt lookup on reconnect, revocation clear) |
