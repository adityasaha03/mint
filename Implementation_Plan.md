# Mint — Implementation plan

**Baseline:** [PRD.md](PRD.md) v1.4 · **Plan version:** 1.0 · **Status:** Phase 7 in progress. See [execution notes](docs/phase7/Status.md).

Mint should first become a reliable offline ledger, then a tool the owner can use from Windows on a private network. The earliest candidate for replacing the existing trackers is the end of Phase 2. Keep the previous records and backups until migration and recovery have been verified. The move to a personal Neon database is a separate later decision, outside the initial release.

## How to use this plan

Each numbered milestone identifies its scope, the work to deliver, the tests to run and the observable result required for acceptance. PRD identifiers M01–M29 describe modules, D01–D10 describe PC Manager views and AT01–AT27 describe end-to-end scenarios. P0-01 through P0-05 retain the PRD's feasibility identifiers. Milestone numbers are proposed execution order, not time estimates.

| Stage | Outcome | Dependency |
|---|---|---|
| [0](#phase-0) | Evidence that the phone, browser, storage and permissions support the design | Actual Android installation route, Windows browser and private LAN |
| [1](#phase-1) | Encrypted, recoverable Android ledger | Accounting decisions and safe local storage |
| [2](#phase-2) | Daily entry on phone and PC via architecture A | Ledger, LAN and concurrent-write checks |
| [3](#phase-3) | Scheduling, interest, cards, installments and subscriptions | Posting rules and recovery |
| [4](#phase-4) | Budgets, goals, debts and group expenses | Linked events and scheduling |
| [5](#phase-5) | On-device financial message suggestions | Permission tests, deduplication, manual and scheduled events |
| [6](#phase-6) | Currency-aware analysis and reports | Consistent event types, filters and valuations |
| [7](#phase-7) | Migration, recovery, widgets and private release | Integrated modules and representative source files |
| [C](#phase-c) | Optional authenticated cloud transition | Stable local release and explicit owner enrollment |

### Engineering boundaries

- **Android.** Kotlin, Jetpack Compose, custom Material 3 themes, Navigation Compose, ViewModel and StateFlow, coroutines, Hilt and Gradle Kotlin DSL. Room over SQLCipher-encrypted SQLite owns the local ledger. Protect key material with Android Keystore and store non-sensitive preferences in DataStore.
- **Shared rules.** Plain Kotlin owns financial decisions. Android screens, SMS review, imports, scheduled work and desktop commands call the same use cases. Repository interfaces isolate persistence. Store currency and integer minor units, decimal rates, stable UUIDs, effective local dates, creation and modification instants, revisions, source links and deletion history.
- **Desktop A.** The phone hosts the browser assets and authenticated HTTPS API during an explicit session. Evaluate Ktor CIO in Phase 0. React, TypeScript, Vite, Tailwind CSS, shadcn/ui, TanStack Table and Query, React Hook Form, Zod and ECharts form the desktop client. Keep browser validation consistent with the authoritative service. Never place a separate writable ledger in the browser.
- **Later C.** Preserve a versioned API, replay-safe operations and portable financial records. Only after verified cutover does Kotlin/Ktor with Neon PostgreSQL become authoritative for shared data. No cloud provisioning, public endpoint, mandatory account, external SMS processing or independent desktop database in A.
- **Design references.** [Palette](docs/design/Mint-Palette.png), [entry and accounts](docs/design/Mint-Minimal.png), [statistics, calendar and More](docs/design/Mint-Minimal-Views.png), [Android SVGs](docs/design/Mint-Minimal-Full.zip), [PC Manager review](docs/design/Mint-PC-Manager.pdf) and [desktop sources](docs/design/Mint-PC-Manager.zip). M01's minimal defaults supersede colorful examples. Use the references for hierarchy, never as fixed data.

### Verification and completion rules

1. Before starting a milestone, identify dependent decisions, affected modules, acceptance IDs and a failure case. If one capability is blocked, record the limitation and continue independent work. Passing a fallback does not prove the original capability.
2. **Automated checks.** Run Kotlin unit and property tests with JUnit, MockK where needed and a controllable clock. Run Room migration and encrypted-storage instrumentation, Compose UI tests, Vitest for browser state and Playwright for desktop flows. Future CI should run relevant build, lint, type and automated regression checks on clean inputs. Keep signing keys, genuine financial records, SMS and unredacted screenshots out of GitHub.
3. **Physical checks.** Record device, OS, installer, permission states, power policy, browser, network state and build revision. Exercise both themes, large text, keyboard-only use, interrupted writes and offline recovery. Emulator coverage alone cannot establish SMS delivery, trusted LAN access or behavior after device lock.
4. **Evidence per milestone.** Record scenario, input, expected result, observed result, test environment, pass/fail/blocked status, evidence link and unresolved defects. Re-run affected earlier scenarios after schema, accounting, synchronization or permission changes. A failing data-loss, double-posting or unauthorized-access case blocks release of the affected path.
5. **Ongoing requirements.** M25 and M29 apply from the first stored record. From Phase 2 onward deliver available financial functions on both interfaces, with Android-only device controls retained on the phone. Extend backup, restore, revision history, export and tests whenever a module introduces durable data. Keep each milestone independently reviewable.

### Reusable synthetic fixtures

| Fixture | Independent check |
|---|---|
| December ledger, Asia/Dhaka | ৳35,000 income less ৳21,500 spending gives ৳13,500 surplus. A transfer changes neither total. On 31 December, ৳450 + ৳250 + ৳100 gives ৳800 expense. |
| Account snapshot | Cash ৳2,000, bKash ৳4,500, DBBL ৳30,000 and City Bank ৳16,000 total ৳52,500. Visa due ৳8,000 leaves ৳44,500 net worth. |
| Transfer | Move ৳5,000 from bank to wallet with an extra ৳10 source charge. Bank falls by ৳5,010, wallet rises by ৳5,000 and spending rises by ৳10. |
| Desktop batch | Five draft rows. Row 3 has no category. A four-row explicit save leaves one correctable draft. |
| Comparison | November ৳25,000 and December ৳21,500 yield −14%. December categories of ৳8,600, ৳5,375, ৳3,225, ৳2,580 and ৳1,720 sum to ৳21,500. |

Run fixtures independently or reset them before each scenario. Compare actual balances against an independent calculation from opening amounts and posted events. Do not calculate the expected answer through the same production query being tested.

## Phase 0

**Foundation and technical feasibility.** These are future experiments. Use disposable data and keep results separate from production readiness. The PRD's Section 7 defines the complete device matrix.

### 0.1 — Product and accounting decisions · M01–M08, M25, M29

- **Work:** Decide Android support range, private installation and upgrades, trusted Windows browser, financial periods, effective date semantics, amount precision, card statement corrections, insufficient-funds overrides, refunds, rollover basis and month-end rules. Map the six mobile views and ten desktop views to their modules. Document data ownership, key recovery and the permission matrix.
- **Tests:** Walk the synthetic fixtures through purchases, credit repayments, adjustments, split expenses, delayed entries, refunds, duplicate sources and restoration. Review navigation with each theme and identify missing decisions.
- **Accept:** Each event has an explicit balance, reporting, reversal and audit outcome. Each unresolved platform choice has an experiment and decision point. Agree target history size, responsiveness measures and representative devices before performance sign-off.

### 0.2 — P0-01 · SMS permission feasibility · M17–M18

- **Work:** Validate private installation, inbox query and incoming broadcast permissions separately. Define selected senders, explicit sharing and optional notification fallback.
- **Tests:** Use selected, unrelated, duplicate, unknown and OTP messages in foreground, background, recents dismissal, battery saving, lock, reboot and force-stop followed by relaunch. Revoke permissions and repeat manual entry.
- **Accept:** Document immediate delivery versus catch-up for each state. Supported alerts create exactly one proposal. OTP and unrelated content stay out of the ledger. If installer restrictions block access, mark that path blocked and report the independently tested fallback.

### 0.3 — P0-02 · Private HTTPS and browser trust · M22 A, M25

- **Work:** Evaluate embedded Ktor CIO packaging, certificate trust, local network permission, browser pairing, static assets and REST. Compare server-sent events and WebSockets for change notices.
- **Tests:** Disconnect public internet. Pair the intended browser, load every asset locally, edit a sample record and reconnect after an address change. Attempt expired, unpaired and revoked sessions. Measure start time and memory.
- **Accept:** A verified browser reads and writes one ledger without external fetches or bypassing certificate warnings. Record the selected engine and transport. If the engine fails, assess an alternative behind the same interface before relying on A.

### 0.4 — P0-03 · Service lifecycle and lock · M22 A, M25

- **Work:** Establish supported foreground service type, explicit start and stop, indicator, lock policy, trusted network boundary and idle expiry.
- **Tests:** On the target phone minimize, lock, unlock, change Wi-Fi, suspend power, revoke an open tab, stop the service and reboot. Measure session lifetime and battery impact.
- **Accept:** Authorized background use works within recorded limits. Lock hides sensitive views. Stop or network change leaves no unintended access. Reconnection verifies identity. Document unsupported operating conditions and retest any revised policy.

### 0.5 — P0-04 · Encrypted background work and recovery · M09, M17, M23, M25

- **Work:** Evaluate Room, SQLCipher, Keystore and backup key recovery separately from interactive app unlock.
- **Tests:** Trigger a due event and an alert while locked, before and after first unlock, after process death, denied key access and biometric changes. Restore an encrypted backup on another installation.
- **Accept:** Authorized work commits once. Protected work waits safely and recovers when possible. No plaintext fallback or sensitive logs. Restore succeeds without the original device key. Record any unrecoverable source gap.

### 0.6 — P0-05 · Concurrency and retry feasibility · M03, M08, M22, M29

- **Work:** Establish revision checks, linked write boundaries, stable operation identities, result lookup and duplicate matching.
- **Tests:** Race two tabs and a phone, interrupt transfers and batches, retry after a lost acknowledgment, and collide a manual payment with a schedule and SMS.
- **Accept:** Stale edits surface a conflict. Independent changes survive. Every confirmed operation appears once. No half-transfer, partial unintended batch or orphan fee survives restart.

**Phase exit:** Produce a decision record for all five experiments with evidence, limitations and next actions. Resolve storage and integrity issues before storing real records. Resolve browser and lifecycle blockers before releasing PC access. Defer unsupported automation paths explicitly.

## Phase 1

**Core ledger.** Establish the local write path first. The phone must work with no network and no optional SMS or biometric access.

### 1.1 — Project boundaries and encrypted persistence · M25, M29

- **Work:** Set up the Android build and test structure, plain Kotlin domain, repository interfaces, encrypted database, explicit migrations, revision history and attachment metadata. Establish a private signing process and a test-only data profile.
- **Tests:** Fresh install, version upgrade, failed migration, wrong key, interrupted startup, denied biometrics, app lock and relaunch. Inspect logs, recent-app preview and recovery behavior.
- **Accept:** A valid unlock opens the expected ledger. No error silently resets data. Failed migrations preserve the prior state. Domain tests can run without Android or a real network.

### 1.2 — Accounts, categories and tags · M05–M07

- **Work:** Implement assets, liability and wallet types, opening dates, ordering, grouping, account pills, archival and restoration. Add categories, subcategories, tags, sorting, merges and references.
- **Tests:** Load the account fixture. Filter liabilities, rename and merge categories, archive an active account, introduce a date before opening and attempt a category cycle. Run AT16 with 1.4.
- **Accept:** Net worth stays ৳44,500 through filtering. No dangling references, hidden double counting or hierarchy cycles. Transactions before opening require explicit resolution.

### 1.3 — Posting, transfers and corrections · M03, M07, M08, M29

- **Work:** Implement income, expense, split categories, linked transfers, withdrawal and funding, fees, credit obligations, refunds, adjustments, reconciliation, trash, undo and audit history. Separate drafts and projections from posted events.
- **Tests:** Run transfer fixture with both fee placements. Reverse, edit and restore events. Simulate failure during each linked write. Test over-refunds, invalid amounts, same-account transfers and a card payment. Cover AT03's ledger portion.
- **Accept:** Posted amounts reconcile exactly. Card payments never repeat expenditure. Splits add to the purchase. A failed write changes nothing. Reconciliation requires a reviewed adjustment.

### 1.4 — Detailed Android entry and history · M01–M04, M28

- **Work:** Deliver the four-tab shell, summary, account pills, arithmetic keypad, category shortcuts, notes, editable date and time, tags, bookmarks, duplication, draft recovery and save-and-continue. Keep category titles visible without notes.
- **Tests:** AT01, AT16 and Android portion of AT02. Try yesterday's tuition, moving across a year, invalid calculations, whitespace notes, long labels, theme switching, interrupted input and rapid saves. Time a routine preselected-account expense.
- **Accept:** The entry history and summaries use the effective date. No double posting or blank note line. A duplicate has fresh identifiers. Record results against the PRD's under-five-second routine-entry target.

### 1.5 — Backup and offline daily use · M02, M23, M25, M29

- **Work:** Add encrypted manual backup, local file export, integrity inspection, staged restore and a per-account balance check. Preserve linked records, dates and revisions.
- **Tests:** Restore a populated installation to a clean one. Try wrong password, corrupt file, insufficient storage and interrupted replacement. Run mobile portions of AT10 and AT11.
- **Accept:** Valid restore matches fixture counts and balances. Failure leaves the original intact. Offline manual entry and local reporting still work with optional permissions denied.

**Phase exit:** Rehearse a complete month offline, reconcile independently, back up and restore. Keep original trackers available until the Phase 2 switch decision.

## Phase 2

**Daily use and private PC Manager.** Start 2.1 after the ledger is stable. Build the LAN foundation in 2.2 before accepting any desktop writes. Desktop views use the approved light and dark pairs in the review PDF.

### 2.1 — Calendar, search and attachments · M03, M04, M20

- **Work:** Add daily, weekly, monthly, annual and custom views, date memos, activity markers, multi-select, saved filters, filtered totals, attached files and independent attachment protection. Extend backups immediately.
- **Tests:** AT13, cross-year edits, identical timestamps, six-week month, empty day, category rename, inclusive amount endpoints, combined tag and account filters, deleted files and restored attachments.
- **Accept:** Selected date survives navigation. Search totals match independently selected rows. Attachments remain linked after restore and do not leak to a duplicated draft.

### 2.2 — Pairing, desktop shell and session states · M01, M22 A, M25, D09–D10

- **Work:** Package the React client inside the APK, serve it using Phase 0's verified transport, add phone approval, revocable trust, expiration, lock, session list and explicit end. Provide sidebar, keyboard help, connection state, theme switch and local assets.
- **Tests:** AT25, AT26 and AT11 with public internet disconnected. Exercise simultaneous challenges, expired codes, stale approval, cancel, Back, lost network, address change, reboot and a revoked tab. Check the network log for external requests.
- **Accept:** No ledger before current approval. Lock hides sensitive content. Reconnect checks outstanding operations before editing. Closing the service blocks all new requests. Browser state and explicitly downloaded files follow the PRD privacy boundary.

### 2.3 — Ledger, inspector and keyboard entry · M02, M03, M20, M22, D01–D02

- **Work:** Implement the period summary, filtered table and independent inspector, bookmarks, date correction, direct amount input, merchant, fees and conditional transfer fields. Support Ctrl+K, Ctrl+S, Ctrl+Enter, Esc, visible alternatives, file picker and drop target.
- **Tests:** AT02, AT09, AT17, AT18 and AT27. Move a filtered row out of view. Retry after lost response, change the active record during upload, close a dirty form, edit simultaneously and resize at increased zoom.
- **Accept:** Confirmed changes appear on both devices. Keep current filters, scroll and valid input. No duplicate saves or silent conflicts. Failed uploads remain actionable. Save-and-continue clears unique references and files.

### 2.4 — Bulk edits and spreadsheet entry · M03, M20, M23, M29, D03–D04

- **Work:** Separate changes to existing IDs from new draft rows. Implement checked-field previews, frozen selections, Tab/Shift+Tab, Enter, clipboard and CSV mapping, row-level fixes, explicit valid-only submission and atomic default commits.
- **Tests:** AT19 and AT20. Reassign two expenses totaling ৳350. Paste five rows with one missing category. Test ambiguous dates, formula-like text, mixed currencies, stale revisions, failed network and repeated submission.
- **Accept:** A reassignment moves balances by opposite amounts with notes and spending preserved. Invalid preview changes nothing. An explicit subset saves four once, leaves one draft, and correcting it yields five total. No stale selection partially applies.

### 2.5 — Calendar, account history and reconciliation · M04, M06, M08, M22, D06–D07

- **Work:** Pair month grid with day detail, keyboard selection, memos and dated creation. Pair account cards with balance, recent activity, full history and reconciliation. Keep overall totals independent of account filters.
- **Tests:** AT22, AT23 and calendar portions of AT13. Compare daily and account totals before and after moving an entry. Hide the active account during reconciliation. Try a discrepancy with no confirmation.
- **Accept:** The selected day starts at −৳800 for the fixture. Filters never leave another account under a stale heading. No automatic adjustment or detached transfer is possible.

### 2.6 — Replacement rehearsal · M22 A, M23–M25, M29

- **Work:** Enable phone-to-PC encrypted backup, basic export and a staged import for the owner's essential history. Bring forward relevant 7.1 adapters when required. List unmapped fields and gaps before deciding on daily use.
- **Tests:** Pair offline, create on PC, edit on phone, import a small batch, save and restore the backup, then revoke access. Compare counts, opening balances, linked transfers and statement totals against a representative source export. Run the Phase 2 desktop set in both themes.
- **Accept:** Record a go/no-go decision. Daily replacement requires trustworthy recovery and all essential historical data accounted for. If a mandatory source sample or feature is missing, retain the previous tracker and identify the blocking milestone.

**Phase exit:** Pass AT01, AT02, AT09, AT11, AT13, AT16–AT20, AT22, AT23 and AT25–AT27. D08 and full D05 remain assigned to Phases 5 and 6.

## Phase 3

**Financial automation.** Use a single schedule and occurrence model across Android and PC. Separate due dates, projected amounts, reminders and actual postings.

### 3.1 — Recurrence and recovery · M09, M26, M29

- **Work:** Define interval rules, weekday sets, anchored month ends, count and date limits, one-off exceptions, pause, skip and series editing. Support automatic, review and reminder-only modes. Combine WorkManager with startup and recovery scans.
- **Tests:** AT05. Simulate the 31st through February, leap day, months offline, changed time zone, duplicate worker starts, previous manual payment, paused dates and an unavailable account.
- **Accept:** Exactly one outcome per intended occurrence, with clear scheduled, posted, skipped or review status. No unintended history changes, replay or notification-only postings.

### 3.2 — Interest, fees and bank adjustments · M08, M10

- **Work:** Support fixed and percentage fees, rate history, accrual periods, simple and compound methods, deductions and reconciliation against actual bank amounts.
- **Tests:** On ৳100,000 at 6% using a specified monthly simple rate of 6% ÷ 12, expect ৳500 gross for one full month. Independently check partial periods, rate changes, mid-cycle withdrawals, six-month fees, insufficient funds and early closure.
- **Accept:** Display assumptions and gross, deducted and net amounts. Estimates cannot silently become actuals. A corrected bank amount replaces the estimate's effect once.

### 3.3 — Cards and installment schedules · M07, M11

- **Work:** Track credit limits, statement cutoffs, minimum amounts, utilization, spend thresholds, payment dates, early settlement, fees, interest and remaining principal. Separate purchase and cash-flow views.
- **Tests:** AT04. Finance a ৳60,000 purchase with ৳12,000 down and twelve ৳4,000 payments. Exercise uneven rounding, cutoff-day purchase, prepayment, post-statement refund and a shared limit.
- **Accept:** The initial liability is ৳48,000. Twelve payments clear principal exactly. Only the original purchase and distinct charges count as spending. Refund and settlement preserve an auditable remaining balance.

### 3.4 — Subscriptions and reminder delivery · M12, M26

- **Work:** Add subscription dashboard, trial expiration, renewal date, price changes, linked account, monthly equivalent, annual forecast and status history. Use 3.1 for posting and configurable reminders.
- **Tests:** Free trial, annual plan, failed payment, paused subscription, cancellation, missed renewal, changed price and notification denial. Re-run AT05 with a subscription.
- **Accept:** Projections create no expense. Cancellation stops future processing. Overdue or failed payments remain visible. No duplicate charge or stale reminder after manual confirmation. Repeat with actual FX in Phase 6 and SMS in Phase 5.

**Phase exit:** All automatic events reconcile with independent schedules after simulated downtime. AT04 and AT05 pass on both interfaces for their supported controls.

## Phase 4

**Planning and shared expenses.** Reuse accounts and linked financial events so the same money cannot appear twice in net worth.

### 4.1 — Budgets and financial periods · M13

- **Work:** Add overall, parent and child budgets, custom cycles, overrides, planned periods, capped rollover, pace, allowance and threshold warnings.
- **Tests:** AT06. Compare ৳5,000 allocation with ৳3,000 spent and ten days left. Carry ৳1,000 unused into the next ৳5,000 period with and without a 10% cap. Test a backdated refund, zero versus unset and changed month start.
- **Accept:** Daily allowance is ৳200. Next budgets are ৳6,000 uncapped or ৳5,500 capped. Parent totals count each purchase once. Recompute downstream periods transparently.

### 4.2 — Savings goals · M14

- **Work:** Add concurrent goals, deadlines, earmarks, dedicated transfers, recurring contributions, withdrawals, progress logs and projections.
- **Tests:** Allocate ৳5,000 inside an existing balance, transfer to savings, attempt over-allocation, withdraw, move accounts, change deadlines and cancel an active goal.
- **Accept:** Reserved money is never a second asset. Net worth and spending remain unchanged by an allocation. Progress follows deposits, withdrawals and restorations. Cancelling releases funds without creating income.

### 4.3 — Personal lending and borrowing · M15

- **Work:** Add contacts, independent receivables and payables, due dates, principal, interest, partial settlements, reminders and explicit write-offs.
- **Tests:** Lend ৳2,000 and receive ৳500 into a different account. Test simultaneous debts in opposite directions, overpayment, forgiven amount and deletion with dependent payments.
- **Accept:** Receivable becomes ৳1,500 with no income from returned principal. Separate loans remain identifiable. Deletion cannot orphan payments. Interest and forgiveness have explicit accounting treatment.

### 4.4 — Groups and bill settlement · M16

- **Work:** Support quick splits, persistent groups, multiple payers, exclusions, equal, share, percentage and custom allocation, debt links and a previewable settlement summary.
- **Tests:** AT07. Split ৳2,000 equally among four including the owner. Test rounding, unequal contributions, refund after settlement, paying for another person, duplicate settlement and member removal.
- **Accept:** Owner spending is ৳500 and receivables are ৳1,500 when the owner paid all. Allocations and payer totals balance exactly. Settled shares cannot be collected twice. No participant login required.

**Phase exit:** AT06 and AT07 pass. Reconcile a combined budget, savings allocation, loan and shared purchase from the ledger without manual balancing entries.

## Phase 5

**Assisted entry.** Begin with the paths validated in Phase 0. Individual financial services need separate evidence. The presence of a sender name is insufficient.

### 5.1 — Consent, source selection and inbox · M17, M25

- **Work:** Configure disabled, suggest and explicitly trusted automatic modes. Implement selected sender and account mappings, historical preview, incremental reading and recovery, with sharing and optional notification intake. Keep parsing local.
- **Tests:** AT08 and permission portions of AT11. Include aliases, +880 and local formats, Bengali numerals, multiple accounts, message delays, old backlogs, ignored senders, OTPs, promotions and revoked permissions.
- **Accept:** No intake before selection. Existing history is imported only within the chosen scope. Repeated scans neither skip eligible records nor duplicate them. Unrelated and verification messages never persist. Manual recording works with all permissions denied.

### 5.2 — Parser coverage and reviewable rules · M17, M18

- **Work:** Start with representative redacted samples for bKash, Nagad and Rocket. Expand to Upay, DBBL, City Bank, BRAC Bank, Eastern Bank, Islami Bank and custom senders as samples permit. Capture direction, currency, fee, amount, balance, merchant, ID and timestamp. Support template previews, user overrides, merchant history, reset and optional text-to-draft entry.
- **Tests:** Maintain expected fields per service for supported positive, failure, reversal, refund, unfamiliar and ambiguous formats. Try overlapping rules, deleted categories, multiple amounts, uncertain dates and “coffee 120”.
- **Accept:** Every declared supported format passes its fixtures. Distinguish observed and inferred fields. Unknown financial formats need review. User choices outrank rules and historic suggestions. Learned guesses never authorize automatic posting. Publish a coverage matrix with unsupported cases.

### 5.3 — Matching and reconciliation · M08, M09, M17, M29

- **Work:** Match scoped IDs first, then score likely duplicates against manual, scheduled, opposite-account and earlier imported events. Keep fees separate, associate refunds and compare reported balances at the event time.
- **Tests:** AT03. Simulate SMS plus notification, bank debit plus wallet credit, delayed ATM withdrawal, recurring subscription alert, equal but unrelated purchases, partial refund and a bank-reported ৳5,250 versus calculated ৳5,750.
- **Accept:** One accepted transfer with one fee. Repeated sources link to the original record. Equal amounts alone never merge entries. The ৳500 discrepancy prompts review without changing the balance.

### 5.4 — Cross-device suggestion review · M17, M18, M22, D08

- **Work:** Provide pending, confirmed and ignored lists, synchronized count, editable proposal, match search, ignore, confirm, automatic posting history and undo. Pass only extracted fields to the PC.
- **Tests:** AT15 and AT24. Confirm on Android while the PC holds the same draft, retry a stale submission, reconnect, inspect the desktop payload and clear the final suggestion.
- **Accept:** Exactly one ledger effect. Both badges clear at zero. The browser receives no raw SMS. Opening PC Manager starts no session without user action. Unknown or untrusted suggestions remain unposted.

**Phase exit:** Pass AT03, AT08, AT15 and AT24 and re-run AT05 with matching alerts. Record degraded device support explicitly. External AI and optional receipt OCR are separate future decisions.

## Phase 6

**Analysis and data portability.** Establish currency semantics before certifying aggregated results.

### 6.1 — Original and reporting currencies · M21, M08

- **Work:** Add BDT defaults, custom currencies, per-account denominations, decimal precision, manual and optional online rates, original amounts and cross-currency transfer valuation.
- **Tests:** Record USD 10 at ৳120, refresh rates, change reporting currency, simulate missing rates offline, separate fees, and test currencies with different minor units. Re-run card and subscription cases.
- **Accept:** Historical spending remains ৳1,200 after refresh. New valuations are labeled. Missing rates never silently count as zero. Confirmed movements and rounding reconcile in both accounts.

### 6.2 — Statistics and drill-down · M02, M13, M19, M20, M22, D05

- **Work:** Implement the six-month default view and alternate charts, income, expenses, budget and trend tabs, category and merchant ranking, account and tag filters, averages, savings rate, net worth, commitments, forecasts, heatmaps and drill-down. Provide exact values and accessible alternatives.
- **Tests:** AT14 and AT21 using the comparison fixture. Test zero income, net refunds, no records, partial periods, hidden accounts, changed historical category, mixed currencies and changed filters.
- **Accept:** December shows −14% versus November and Food shows ৳5,375. Chart, opened rows and summary agree. State denominators, unavailable percentages and missing FX. Keep projections separate from posted totals.

### 6.3 — Statements, exports and printing · M23, M24

- **Work:** Add CSV, Excel and PDF outputs, filtered statements, monthly and annual summaries, account, debt, goal, budget and subscription reports. Include dates, scope, exclusions, opening and closing values, conversions and protection options.
- **Tests:** Compare exports with displayed values under AT21. Open generated files independently. Inspect print layout, Bengali notes, taka, special characters, formula-like input, large exports, cancellation and low storage.
- **Accept:** Reports reproduce selected totals and filters. No unintended formulas, clipped amounts or misleading missing-rate totals. Failed output is cleaned up. Label shareable reports separately from restorable backups.

**Phase exit:** Pass AT14 and AT21. Reconcile source entries, mobile statistics, desktop drill-down and exported results under the same scope.

## Phase 7

**Migration and private release.** Complete the owner’s data portability and reliability requirements. Any adapter already needed for replacement belongs in 2.6 first.

### 7.1 — Historical import and source adapters · M23, M29

- **Work:** Profile authorized Money Manager and Shonchoy exports separately. Support mapped CSV, TSV, TXT and spreadsheet input. Map opening balances, parent categories, transfers, schedules, debts, cards, goals and attachments. Report unavailable fields. Assess older platform exports only against actual examples.
- **Tests:** Import into staging, reconcile independently, repeat import and interrupt confirmation. Include mixed date formats, missing accounts, inconsistent transfers, duplicate names and previously due schedules.
- **Accept:** Present counts for imported, skipped, linked and unresolved rows. No silent loss or opening-balance duplication. Reimport is stable. A failed migration leaves the prior ledger intact. Record supported combinations and known gaps.

### 7.2 — Full recovery and security review · M23, M25, M29

- **Work:** Complete encrypted scheduled and change-count backups, retention, PC and USB copies, restoration preview, revision recovery, trash retention, integrity diagnostics and independent recovery instructions. Separate device secrets and permissions from portable data.
- **Tests:** AT10 and AT11. Restore an older schema and a mixed-currency backup with files and active schedules to a clean installation. Test altered backup, missing attachment, newer unsupported schema, lost credentials, changed biometrics, uninstall and interrupted restore.
- **Accept:** Verified restores match all expected totals, links, files and occurrence history without replay. Failed recovery preserves existing data and identifies the reason. Explain unrecoverable key loss. No desktop trust or Android grants transfer through the backup.

### 7.3 — Reminders, widgets and preferences · M01, M26, M27, M28

- **Work:** Complete reminders by type, grouping, snooze, quiet hours, monthly summaries, Glance widgets, shortcuts, optional voice drafts, theme and density settings, privacy masking and formatting preferences. Keep English first and preserve Bengali input.
- **Tests:** AT01 and AT15. Change dates, delete targets, reboot, deny notifications, switch themes mid-entry, change financial week start, mask balances and test small widgets on varied backgrounds. Check contrast and large type on all approved screens.
- **Accept:** No obsolete reminders or exposed locked balances. Voice and shortcuts use normal validation. Appearance changes preserve values and draft focus. Normal text meets 4.5:1 and meaningful outlines meet 3:1 under M01. Every destination remains discoverable without swiping.

### 7.4 — Regression, performance and signed release · M22 A, M25, M29

- **Work:** Run the integrated release matrix on the actual Android and Windows setup. Profile startup, ledger scrolling, search, bulk writes, backup, reports, desktop reconnect and service battery use. Prepare private signed installation, upgrade, backup and rollback instructions.
- **Tests:** Run AT01–AT11 and AT13–AT27 against the local release. Test realistic and stress histories, including a proposed 146,000-row history, and record hardware, data size, timings and failure rates. Rehearse upgrade and recovery with a previous backup.
- **Accept:** All applicable local scenarios pass with linked evidence. Compare timings with Phase 0 targets. No unexplained balance differences, duplicate charges, unauthorized access or silent loss. Verify the private package and a recoverable upgrade path. Distribution remains private.

**Phase exit:** Record the local release decision, limitations, supported devices and formats, known issues and recovery rehearsal. AT12 belongs to C. Local use must never depend on the cloud transition.

## Phase C

**Later, separately authorized transition.** Architecture A remains active until the owner opts in and the staged migration passes. Keep this phase out of the initial release. Do not provision Neon or upload personal data during planning.

### C.1 — Cloud boundary and contract · M22 C, M25

- **Work:** Decide hosting, authentication, allowed records, retention, client-side encryption and recovery, attachment handling, cost limits and rollback ownership. Specify the authenticated Ktor API, PostgreSQL migrations and supported client versions.
- **Tests:** Review the data inventory and exercise the contract against synthetic clients with expired sessions, revoked devices, older schema and restricted resources.
- **Accept:** Document owner approval and storage scope. Credentials stay server-side. Raw SMS, Keystore material, pairing secrets and permission state remain device-only. A remains usable without enrollment.

### C.2 — Staged migration and verification · M22 C, M23, M29

- **Work:** Verify an encrypted backup, freeze writes or capture changes, stage all approved records with stable identities and copy authorized attachments. Reconcile before switching authority.
- **Tests:** Interrupt mid-transfer, resume, rerun and inject mismatches in currency balances, attachment hashes, occurrence identities, deletion markers and revisions. Compare a sample of end-to-end histories.
- **Accept:** Rehearsal resumes without duplicates. Every mismatch blocks cutover. Failed staging leaves A authoritative. Record a verified snapshot and a complete reconciliation report.

### C.3 — Offline and conflict handling · M22 C, M29

- **Work:** Implement the future mobile outbox, acknowledged revisions, conflict review, deletion propagation, retry and attachment recovery. Show last sync and pending changes. Coordinate schedule execution across authorities.
- **Tests:** AT12 rehearsal with an offline phone correction and simultaneous browser edit. Include out-of-order and repeated delivery, lost response, deletion versus edit, revoked credentials, server outage and duplicate due events.
- **Accept:** Both disputed versions remain recoverable. No hidden overwrite, resurrected deletion or duplicate occurrence. The browser displays the last synchronized state and freshness while the phone is unavailable.

### C.4 — Controlled cutover and rollback · M22 C, M23, M25, M29

- **Work:** Rehearse rollback before live enrollment. After verification, switch authority once, block stale clients, preserve local offline use and recover cloud-only writes before reverting.
- **Tests:** Complete AT12. Edit from PC while the phone is off, synchronize the phone, introduce another server-only edit, then return to A using a reconciled snapshot. Repeat earlier integrity, recovery and authorization scenarios against C.
- **Accept:** Before and after rollback, counts, balances, files and revisions reconcile. Each record has one authoritative history. No newer edit disappears. Confirm the owner understands the changed privacy boundary.

**Phase exit:** Record the selected authority, verified restoration point, cutover result and rollback evidence. If acceptance fails, keep or return to verified A without losing newer records.

## Acceptance traceability

This index assigns the first complete demonstration of each scenario. Repeat the local set at 7.4. The [PRD acceptance tables](PRD.md#8-end-to-end-acceptance-scenarios) define the exact starting conditions and expected outcomes. Final device sign-off remains pending. Host checks are recorded in the [execution notes](docs/phase7/Status.md).

| PRD case | Milestone | Evidence to retain |
|---|---|---|
| AT01 | 1.4 | Both theme captures, with and without a note |
| AT02 | 2.3 | Prior-period and account totals before and after PC edit |
| AT03 | 5.3 | Two alerts linked to one transfer and one fee |
| AT04 | 3.3 | Purchase, amortization and refund reconciliation |
| AT05 | 3.4 | Restart timeline and unique occurrence records |
| AT06 | 4.1 | Recalculated allocation and capped rollover |
| AT07 | 4.4 | Owner share, partial settlement and write-off history |
| AT08 | 5.1, 5.2 | Redacted fixture outcomes and negative retention checks |
| AT09 | 2.3 | Interrupted save result and two-tab conflict |
| AT10 | 7.2 | Fresh-install restore comparison with foreign currency and attachments |
| AT11 | 2.2, 2.6 | Denied permission and internet-off LAN run |
| AT12 | C.4 | Migration, conflict, reconciliation and rollback record |
| AT13 | 2.1 | Calendar navigation across empty dates and six-week months |
| AT14 | 6.2 | Category sum and signed monthly comparison |
| AT15 | 5.4 | Phone and desktop badge updates and inactive server check |
| AT16 | 1.4 | Account pill, historical entry and filter result |
| AT17 | 2.3 | D01 filtered movement and single-save evidence |
| AT18 | 2.3 | D02 dated entry, attached file and clean next draft |
| AT19 | 2.4 | D03 two-row account change and conflict rejection |
| AT20 | 2.4 | D04 invalid preview, explicit four-row commit and remaining row |
| AT21 | 6.3 | D05 exact chart, detail and export comparison |
| AT22 | 2.5 | D06 selected-day entries and dated creation |
| AT23 | 2.5 | D07 filter and reconciliation review |
| AT24 | 5.4 | D08 duplicate confirmation prevention and payload inspection |
| AT25 | 2.2 | D09 challenge expiry, cancellation and fresh approval |
| AT26 | 2.2, 2.3 | D10 locked workspace, resolved write and revoked tab |
| AT27 | 2.3 | Narrow-width keyboard and zoom review in both themes |

### Progress record for future work

For each milestone, record the milestone ID, revision under test, owner, prerequisite decisions, affected PRD IDs, test inputs, expected and observed results, evidence references, known gaps and release decision. Keep real financial samples in private storage. Link only sanitized evidence from this public repository. A written plan or a passing documentation check does not constitute a product test result.

