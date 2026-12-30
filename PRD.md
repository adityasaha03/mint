# Mint — Personal Finance Manager

**Product requirements document · v1.4 · 31 December 2026 · Planning only**

**Owner and primary user** — One person managing personal finances in Bangladesh on Android and a Windows PC. The product name is **Mint**. Use Mint on the Android launcher, PC Manager, desktop browser title, notifications, reports and backup labels. No implementation, infrastructure provisioning, data migration or release is authorized by this document.

## 1. Product brief

The owner wants to record detailed entries, including from a PC, without having to write a note to make a transaction recognizable. A tuition payment received yesterday must be easy to enter today and must appear in yesterday's accounts. When a bank alert already contains the amount, date and account, the app should prepare the entry for review.

Keep Money Manager's controls and familiar navigation. Use Shonchoy's clear account grouping, visual hierarchy, recurrence and interest handling as references. Borrow the idea of sender listeners and parsing templates from [Pocket Pixel](https://github.com/ali-ahnaf/pocket_pixel). Design original screens and behavior around the owner's workflow.

### Decisions and scope

| Status | Decision |
|---|---|
| Agreed | One detailed form for manual and suggested entries. Notes are visible during entry and optional. Categories lead transaction rows. No mandatory quick, standard and advanced modes. |
| Agreed | Android first, private distribution, English interface, BDT default, offline core, no required login in local mode. No Play Store publication work, advertising, paywalls, subscriptions to use features, artificial quotas or mandatory telemetry. |
| Agreed | Money Manager-style navigation, polished light and dark themes, Shonchoy-inspired accounts, complete editing from a PC. |
| Agreed | Module 22 starts with **A**, a phone-hosted browser interface on a private network. Later move to **C**, a personal Neon PostgreSQL deployment behind an authenticated backend. The switch requires deliberate enrollment and verified migration. |
| Agreed | Native Kotlin and Jetpack Compose on Android, Room with SQLCipher, and a React and TypeScript browser client. Use Kotlin and Ktor with personal Neon PostgreSQL in C. Section 2 defines the boundaries. Section 7 lists the Phase 0 checks. |
| Deferred or excluded | Independent desktop database with peer synchronization (B), dedicated self-hosted server, public sharing, multiplayer accounts, mandatory AI, mascot and gamification. Imported payments are bookkeeping records. The app does not initiate real money transfers. |

**Scope convention.** All 29 modules describe the intended full product. The release plan sequences them. “Optional” means user-controlled unless marked as a future candidate. Proposed defaults resolve unspecified details for review. They do not claim verified behavior in other apps.

### Outcomes to verify

- Save a routine expense with a preselected account in under five seconds as a usability target. Measure from opening entry to save confirmation. Never hide date, account or note to reach that target.
- Enter and later correct a prior-month tuition payment without touching today's income. The calendar, account, budget and reports must agree.
- Read a list containing entries with and without notes without seeing a blank title, placeholder or empty second line.
- From Windows, enter a batch and edit existing transactions with phone and PC disconnected from the internet. Confirm the same balances on both devices.
- Review an SMS suggestion, change its category and save it once. Repeated scans and matching scheduled entries must not duplicate it.
- Recover a backup into a clean installation and reconcile balances, linked records and attachments before relying on it.

### Reading guide

| Modules | Workflow |
|---|---|
| M01–M05 | Navigate, enter, browse and classify |
| M06–M08 | Manage accounts, cards, transfers and balances |
| M09–M12 | Schedule payments, fees, installments and subscriptions |
| M13–M16 | Plan budgets and savings, track debts and split bills |
| M17–M18 | Review SMS and apply categorization rules |
| M19–M21 | Analyze, search and convert currencies |
| M22 | Work from Windows now and move to Neon later |
| M23–M29 | Protect, migrate, export, customize and recover data |

## 2. Technical architecture and shared financial rules

### Finalized stack

**Decision rationale.** The Android app owns SMS intake, scheduled work, protected local storage and a user-started desktop session. Native Kotlin keeps these paths in one Android lifecycle and lets them call the same financial operations. Compose supports a custom interface in both Mint themes. A dedicated web client supports keyboard entry, wide tables and printing on Windows. Its API contract carries forward from A to C.

| Area | Selected technology and responsibility |
|---|---|
| Android application | Kotlin, Gradle Kotlin DSL, modular MVVM, Hilt dependency injection, Kotlin coroutines, ViewModel and StateFlow. Android Studio for mobile work. |
| Mobile interface | Jetpack Compose, Material 3 with the app's own typography, spacing and colors, Navigation Compose, Coil for images and Jetpack Glance for widgets. |
| Financial domain | Plain Kotlin on the JVM. Keep validation, categorization, financial calculations, schedules and reconciliation independent of Android, HTTP and database classes. Reuse this domain in the future backend. |
| Local persistence | Room over SQLCipher-encrypted SQLite, Kotlin Flow for reactive queries, explicit versioned migrations and Jetpack DataStore for non-sensitive preferences. Use UUIDs, record revisions, exact minor units and decimal exchange rates. |
| Local security | Android Keystore protects key material. AndroidX Biometric controls interactive authentication. Protect attachment files separately. Define an independent recovery path for encrypted backups. |
| Android automation | BroadcastReceiver for incoming SMS, ContentResolver and Telephony.Sms for permitted history, optional NotificationListenerService for selected apps, Kotlin templates and rules, WorkManager for deferred processing and recovery, NotificationManager for suggestions. |
| PC Manager in A | User-started Android foreground service with an embedded HTTPS server. Evaluate Ktor Server with CIO first in P0-02 and P0-03. Bundle the compiled web assets inside the signed APK. No PC runtime installation or public hosting. |
| Browser client | React, TypeScript, Vite, Tailwind CSS, shadcn/ui, TanStack Table, TanStack Query, Apache ECharts, React Hook Form and Zod. VS Code for web work. |
| Interface contract | Versioned HTTPS REST API, Kotlinx Serialization, consistent validation errors, revisions and replay-safe operation IDs. Use server-sent events or WebSockets for change notifications. Refresh authoritative records after reconnect. |
| C backend | Kotlin, Ktor and personal Neon PostgreSQL behind an authenticated API. Keep encrypted Room storage for offline phone use. Implement revision-based synchronization as described in M22. |
| Verification and delivery | JUnit, MockK, Compose UI tests, Android instrumentation, Room migration tests, Vitest and Playwright. GitHub and GitHub Actions for source control and CI. Distribute privately signed APKs. Keep signing secrets and personal data out of the repository and test logs. |

**Choices pending evaluation.** The embedded engine must pass the Android feasibility checks. Select the live update transport after reconnect testing. Evaluate Vico or custom Compose charts for mobile, ML Kit for optional local receipt OCR and Flyway for server migrations before C. These candidates do not block the agreed Kotlin, React and local-first architecture.

### Ownership and execution boundaries

1. **One financial write path.** Compose screens send actions through ViewModels. The browser sends authenticated requests to the phone in A. Both call the same domain operations as SMS review, scheduled work and imports. Repository interfaces separate those operations from Room. Commit all linked effects and the operation identity together. Only acknowledge a write after commit. Browser validation helps the user, but the authoritative service repeats it.
2. **One live ledger in A.** Room owns the phone database. Phone views observe committed changes through Flow. The browser refreshes affected records after a change event. It cannot open the database directly or continue writing after disconnect. No cloud dependency is introduced in A.
3. **Recoverable background work.** Keep receiver work brief. Schedule deferred tasks and check overdue events on startup, refresh and device recovery. Identify each occurrence by schedule and intended occurrence, independently of execution time. Preserve review status across restarts. An exact alarm, if justified for a reminder, never determines whether money is posted.
4. **Separate authorization policies.** Device unlock, app unlock, access to encryption keys, background processing and desktop pairing have distinct controls. Default to suspending desktop access on lock. If protected storage is unavailable, defer affected work and reconcile after unlock where permitted. Never create an unencrypted fallback ledger or log raw financial messages.
5. **Portable contract for C.** Preserve identifiers, revisions, source references, timestamps, deletion markers and attachment identities. Switch the browser endpoint to the authenticated backend after verified cutover. Keep Android receivers, permissions, Keystore secrets and device pairing on the phone. The backend owns shared writes after cutover. Apply the migration and rollback rules in M22.

### Financial events and dates

- A posted event changes balances. Drafts, unconfirmed suggestions, reminders and projections do not. A scheduled occurrence becomes posted only on confirmation or successful automatic recording. A linked SMS can confirm an existing event without creating another.
- Store the effective transaction date and time separately from creation and last modification times. Preserve the original local date, offset or zone where available and the financial calendar used for reporting. Default to Asia/Dhaka. A device time-zone change must not silently move yesterday's expenses into today.
- Use the effective date for all historical calculations. A correction invalidates affected balances, statement summaries, budget rollovers, goal progress and reports from the earliest changed date. Keep the edit history.
- Store posted amounts in integer minor units with currency-specific precision. Use exact decimal arithmetic for rates and intermediate calculations. Require a positive magnitude for ordinary entries and derive direction from the transaction type. Support a zero opening balance. Allocate rounding remainders deterministically and show where they went.
- Treat linked movements as one financial event with multiple account effects. Commit all effects together. A retry uses the same operation identity. Reports count a purchase once, even if represented in several modules.
- Distinguish an account balance movement from income or expense. Show projections, actuals and reconciliation adjustments separately. A custom reporting view may classify selected transfers as expenses without altering the underlying ledger.

| Event | Required effect |
|---|---|
| Income or purchase | Increase income or expenditure on the effective date and update the selected account. |
| Internal transfer, cash withdrawal or wallet funding | Move principal between accounts. Only an explicit service charge counts as spending. |
| Loan issued or received | Exchange cash for a receivable or add cash and a liability. Principal is neither income nor expense. |
| Principal repayment | Reduce the corresponding receivable or liability. Separate interest and fees. |
| Card or financed purchase | Recognize purchase expenditure once. Repayment reduces the liability. |
| Savings contribution | Earmark funds or transfer them. Do not add another asset or expense. |
| Refund | Reverse the linked expense to the extent refunded. Show the link and refund date. |
| Opening value or correction | Record separately from ordinary income and expenditure with an explanation and revision history. |

**Reporting definitions.** Net worth equals assets less outstanding liabilities, counted once. Surplus equals income less eligible expenses. Savings rate equals surplus divided by income times 100, unavailable when income is zero. Budget remaining equals allocation plus eligible rollover less eligible spending. Show fund movements separately from surplus, especially for credit purchases.

## 3. Functional requirements

### M01 — Navigation and visual design

**Features and behavior.** Open Transactions by default. Keep four primary destinations in a persistent bottom bar, a visible add button, a consistent period selector and horizontal period navigation. Use a sidebar on wider desktop screens. Support an alternative startup screen.

| Destination | Contents |
|---|---|
| Transactions | Daily list, calendar, monthly view, summary and dated notes. Weekly and annual summaries via period controls. |
| Statistics | Income, expenses, budgets and trends with drill-down. |
| Accounts | Assets, liabilities, account groups and account history. |
| More | Savings, lending, groups, schedules, installments, subscriptions, automation, PC Manager, data tools, security and preferences. |

**Minimal Android design.** Use a near-monochrome interface with mint accents. Lead with one number or one primary action per view. Place content directly on Canvas, use whitespace and fine dividers between sections, and reserve Surface cards for distinct objects or important destinations. Use neutral icons, readable labels and restrained animation. Keep swipe shortcuts optional. Maintain a visible route to edit dates, notes and all accounting controls.

**Reference screens.** The approved visual direction comes from Mint-Minimal.png (Transactions, Add transaction and Accounts). Mint-Minimal-Views.png extends it to Statistics, Calendar and More. Mint-Minimal-Full.zip contains the six views in both modes. These are static design references with illustrative December 2026 data. Use their layout and hierarchy, never hard-code amounts, dates or item counts.

| Screen | Default hierarchy and interaction |
|---|---|
| Transactions | Month selector, search and SMS count, prominent surplus with inline income and expenses, underlined view tabs, dated rows. Notes and additional views remain reachable under the overflow menu. |
| Add transaction | Type selector, centered editable amount, horizontal account pills, arithmetic keypad, category shortcuts, date, time and inline note. Save remains prominent. |
| Accounts | Net worth, All / Assets / Liabilities pills, spacious individual account cards. Grouping stays available as an alternative view. |
| Statistics | Selected month, metric tabs, one total and comparative change, a six-month chart and sortable category rows. |
| Calendar | Transactions subview with a tab underline, seven-column grid, selected date, daily net and matching transaction rows. |
| More | PC Manager, then Planning and Tools & preferences as flat labeled groups. |

**Layout guidance.** The mockups use a 412 × 900 reference frame, roughly 20–24 units of horizontal padding, Inter typography, rounded Material icons and a Bengali font fallback for the taka glyph. Adapt to the device and text scale. Keep navigation and primary save actions clear of system gestures. Preserve logical focus order and large touch targets. Let long content scroll instead of shrinking labels or obscuring amounts. Use the same bottom navigation and central add action throughout the four main destinations. Calendar keeps Transactions active. The entry form replaces navigation with save actions.

**More.** Show PC Manager as a single neutral card with a mint icon and a local connection description. Opening the card shows pairing or session controls without starting the service automatically. Under Planning, offer Savings goals, Loans & bill splitting, Recurring payments, and Installments & subscriptions. Combined rows open separate tools. Under Tools & preferences, offer SMS suggestions, Categories & tags, Backup, import & export, Security & privacy, and Appearance. Show the current theme setting and the same pending count as Transactions. Hide zero badges. Keep search and settings in the header. Search must also find nested destinations. Preserve access to all financial planning, automation and data tools.

**Edge cases and acceptance.** Preserve scroll position, applicable filters and selected period across tab changes and editing. Ask before discarding unsaved changes. A theme switch, rotation or resize preserves data entry. Test large numbers, long labels, empty states, large text, keyboard access and tablet landscape. The owner must reach an existing transaction, edit its date and return to the same list without knowing a gesture.

#### Mint color palette

**Default palette for M01 and M28.** Use the same named roles in Compose and the desktop web client. System mode selects the light or dark palette. An explicit Light or Dark choice overrides it. Keep Mint’s colors consistent across devices unless the owner chooses a custom accent. The light theme pairs a cool off-white canvas with deep mint actions. The dark theme uses green-tinted charcoal surfaces and luminous mint with dark lettering.

| Role | Light | Dark | Use |
|---|---|---|---|
| Canvas | `#F5F8F7` | `#101716` | Page background |
| Surface | `#FFFFFF` | `#182220` | Transaction rows, account cards and navigation |
| Raised | `#FFFFFF` | `#21302D` | Dialogs, menus and elevated panels |
| Inset | `#EDF3F0` | `#14201D` | Input wells and grouped sections |
| Text | `#142823` | `#F0F7F4` | Category titles, balances and headings |
| Secondary | `#50645D` | `#B2C5BE` | Notes, accounts, timestamps and supporting labels |
| Divider | `#DCE6E1` | `#31433E` | Decorative separators only |
| Outline | `#72867D` | `#78958B` | Input borders and meaningful control boundaries |
| Primary | `#006B50` | `#65E6B9` | Add, Save, links, active icons and keyboard focus ring |
| On-primary | `#FFFFFF` | `#073528` | Text and icons on primary and pressed fills |
| Pressed | `#00533E` | `#47CCA0` | Pressed primary button fill |
| Selected | `#D5F6E8` | `#153E32` | Active navigation pill, chosen filter or selected row |
| On-selected | `#00543F` | `#A0F4D6` | Active labels and icons on selected fill |
| Income | `#176B38` | `#91DF92` | Positive income with a plus sign |
| Expense | `#B33045` | `#FF94A3` | Ordinary expense with a minus sign |
| Transfer | `#2859AD` | `#94BFFF` | Internal movement with direction arrow and account names |
| Pending | `#865100` | `#FFC36D` | Review queue, approaching limits and reminders |
| Savings | `#6944AE` | `#C7ACFF` | Savings goal progress and contributions |
| Error | `#A51D2D` | `#FFA8A9` | Invalid input, destructive action or overdue state with explicit label |

**Application rules**

- In the default minimal view, use Text for category titles, balances and ordinary negative amounts. Use Secondary for optional notes, timestamps and account labels. Omit the note line when blank. Use explicit signs for income and expense, a direction arrow for transfers and a minus sign for liabilities.
- Use Primary sparingly for actions, active controls, the selected chart month and positive income. Keep inactive bars neutral. The Income, Expense, Transfer, Pending and Savings palette entries remain available for optional financial color coding. Do not force multiple colors into default lists or charts. Error remains available for real validation and destructive states. Changing appearance never changes accounting treatment.
- Use On-primary on filled actions, including the pressed state. Use On-selected on the navigation pill. Selected rows retain readable signed amounts. Use On-primary for a selected day or filled filter pill. Mark focus with a visible Primary ring separated from a filled control by a surface-colored gap. Give disabled controls an explicit disabled state and readable Secondary labels on Inset.
- Pair status colors with signs, labels or icons. Distinguish chart series with labels, marker shapes or patterns, especially adjacent green series. Put chart text on neutral surfaces. Use contrasting separators between adjacent fills. Decorative dividers cannot be the only cue for a control boundary.
- Preserve category and account colors as optional accents. Preview overrides in both modes, reject unreadable pairings and offer Restore Mint defaults. Verify translucent widgets on their composited background or provide an opaque backing. Keep form values, scroll position and focus when changing modes.

**Palette acceptance.** Require at least 4.5 to 1 contrast for normal text and 3 to 1 for meaningful outlines and focus indicators. Check Text, Secondary, Primary and all financial and status foregrounds against Canvas, Surface, Raised, Inset and Selected. Check each button and selected-label pairing separately. The lowest default text ratios across these pairs are 5.31 to 1 in light mode and 5.67 to 1 in dark mode, both for Expense on Selected. Recheck rendered states, charts and any user overrides during UI testing.

### M02 — Dashboard and period summary

**Features and behavior.** Show monthly surplus as the main figure, with income and expenses on a single line underneath. Replace the default suggestion banner with an SMS icon and count. Keep extra panels collapsed or hidden by default. Allow expanding, reordering or hiding panels for assets, liabilities, net worth, recent entries, budget remaining, upcoming payments, debts, savings progress, pending suggestions and balance discrepancies. Selecting a total opens its contributing records. Offer a separate customizable overview without making it a compulsory first screen.

**Edge cases and acceptance.** A historical selection shows period totals and balances as of its end. Hidden accounts remain included unless explicitly excluded. Label any exclusions and incomplete currency totals. Keep future events separate. With ৳35,000 income, ৳21,500 spending and a ৳2,000 internal transfer, show ৳13,500 surplus. Card repayments do not lower it again.

### M03 — Detailed transaction entry

**Features and behavior.** Use one form for manual entry, copies, suggestions, scheduled items and desktop edits. On Android, switch Expense / Income / Transfer in a segmented selector. Account pills show familiar names and icons with one clearly selected source. Scroll or open the full picker for additional accounts. Transfers expose a separate destination. The four-column keypad supports arithmetic, decimal input and backspace. Handle invalid expressions without losing input. Show frequent categories plus More for the full picker. The chosen subcategory remains editable. Keep date, time, attachment access and the optional note visible. Details exposes tags, fees, schedules, installments and other conditional fields. Label the secondary plus action “Save and add another” for accessibility. Income, expense and transfer are primary choices. Offer refund, adjustment and linked loan, card, installment, savings and settlement workflows. Show relevant fields together. Allow creating a category or account inline without losing the current draft.

| Field | Behavior |
|---|---|
| Type, amount and account | Required. Offer an arithmetic calculator and number pad. Remember useful prior selections, always editable. |
| Destination | Required for internal transfers. Offer swap and independently editable received amount for foreign exchange. |
| Category and subcategory | Category required for ordinary income and expense. Subcategory optional. Support splitting a purchase across categories. |
| Date and time | Visible and editable on creation and later. Default to now, with yesterday and calendar shortcuts. |
| Note | Visible on the initial form, optional, no subsequent swipe required. |
| Context | Optional merchant or payee, person, tags, reference, multiple receipt images or files and external transaction ID. |
| Accounting | Optional fee and fee category, currency defaulting to account currency, rate where needed, recurrence, installment plan and linked goal or debt. |
| Provenance | Preserve origin, source reference, status, effective time, creation time and edit time. Distinguish inferred fields from observed values. |

Support save, save-and-continue, templates, bookmarks, duplicate with original date or today, autocomplete, draft recovery, bulk editing, deletion and restoration. Copying clears unique source identifiers and settlement links. All business fields remain correctable, with a preview when linked records will change.

**Presentation contract.** The first line is always the category for ordinary entries. Optionally show the subcategory alongside it. Show the note in smaller secondary text only when nonblank. Keep account, signed amount and relevant time readable. Use a meaningful type title for non-category events such as transfers. Never use a merchant or note as a required title.

| Primary line | Optional secondary line | Account | Amount |
|---|---|---|---:|
| Food | Chicken biryani | bKash | −৳450 |
| Entertainment | | Cash | −৳100 |
| Tuition | December salary | Bank | +৳8,000 |
| Transfer | Bank → bKash | Bank | ৳2,000 |

**Edge cases and acceptance.** Reject invalid and zero ordinary amounts, mismatched split totals and missing conditional fields. Preview unusually large amounts and warn on insufficient funds with an explicit override where appropriate. Prevent double saves. Preserve a draft after interruption. Treat future dates as planned by default. On account, type or period changes, reverse old effects and apply new ones together. Confirm impacts on linked plans, debts and goals. Whitespace-only notes render a single line.

### M04 — History, calendar and memos

**Features and behavior.** Daily lists, weekly, monthly and yearly summaries, custom dates, a month grid with optional per-cell income and expense totals, running balances, date-specific memos and searchable notes. In the default grid, a single neutral dot denotes posted activity. A filled mint circle with a contrasting numeral indicates selection and replaces the dot. Announce date, selection and activity to assistive technology. Select a day to see its full date, transaction count, net movement and the same category-first entries as Daily. Daily summary opens income, spending and transfer totals. Empty days show zero and a dated add action. Keep the selected date when switching between Daily and Calendar. Honor week-start settings, support six-row months and let the list scroll above navigation. Support multi-select, totals, copying, bulk changes to dates or notes and reversible deletion.

**Edge cases and acceptance.** Stable ordering for identical timestamps. Handle leap days, month boundaries, travel, dense days, cross-year edits and restored entries. Label future entries separately. Recording yesterday's ৳8,000 tuition today credits yesterday and changes every subsequent running balance exactly once. Editing it into the prior year updates both years.

### M05 — Categories and tags

**Features and behavior.** Separate income and expense categories, parent and child categories, icons, colors, ordering, search, recent or frequent choices, budgets, merchant associations, merge and archive. Allow unlimited independent tags, for example Food → Restaurant tagged “Cox's Bazar trip”. Search by category, subcategory or tag.

**Edge cases and acceptance.** Disambiguate duplicate names with their parent. Prevent hierarchy loops. Preview budget and rule conflicts before merging or moving categories. Offer reassignment or archival for referenced items. Archived labels remain visible historically. Repair references in active schedules and templates. Removing a tag must preserve transactions and other tags.

### M06 — Accounts and assets

**Features and behavior.** Lead with total net worth, then All, Assets and Liabilities filters. Show each account as an individual neutral card with a simple icon, name, type and right-aligned balance. Tap for history and details. Filtering changes the list while net worth stays global. Keep asset and liability totals, custom groups and expandable sections available in the grouped view. Mask balances consistently with the eye control. Support cash, banks, mobile wallets such as bKash, Nagad and Rocket, credit cards, savings, DPS, fixed deposits, manually valued investments, loans, receivables and custom types. Allow custom groups, ordering, color, icon, memo, currency, opening balance and date, visibility, archival, restoration, sender associations, fees and interest. Provide daily, monthly and annual account history, balance graphs, statements and reconciliation.

**Edge cases and acceptance.** Recalculate after an opening value change. Before inserting an earlier entry, resolve the opening date and value so history is not counted twice. Allow negative balances where meaningful. Resolve residual funds before closure. Preserve transfer counterparts and archived history. Require an explicit conversion plan before changing a funded account's currency. Distinguish multiple accounts at one bank. With wallets ৳7,500, banks ৳45,000 and liabilities ৳8,000, net worth is ৳44,500.

### M07 — Credit cards

**Features and behavior.** Track credit and shared limits, utilization, available credit, outstanding and statement balances, statement cutoff, payment due date, minimum payment, partial and advance payments, installment purchases, fee and interest records, annual fees, spending thresholds and reminders. Support thresholds over a configured period such as the previous month or a 90-day average. Distinguish current outstanding from remaining statement dues. Offer a separate payment-date cash flow view.

**Edge cases and acceptance.** A ৳5,000 card purchase raises expenses and liabilities by ৳5,000. Paying it from a bank reduces cash and liability equally with no second expense. Support pre-statement payments and positive card credit after overpayment. Warn on limit breaches. Handle cutoff-time purchases, short months, late fees, shared limits, partial dues and post-statement refunds. Flag discrepancies with an issued statement after historical edits.

### M08 — Transfers and reconciliation

**Features and behavior.** Support cash deposits and withdrawals, wallet funding, bank transfers, source and destination swap, charges on either side, different currencies, linked account movements and matching imported records. Show pending, completed, failed and reversed status. Reconcile a reported balance against the ledger at the same time. Offer a reasoned adjustment only after confirmation. Allow a transfer-to-expense reporting preference for selected destinations.

**Edge cases and acceptance.** Reject same-account transfers. Resolve an external destination explicitly as an external payment or untracked counterparty. On a ৳5,000 transfer with ৳10 source fee, debit ৳5,010, credit ৳5,000 and record ৳10 spending. For a fee deducted from principal, show the lower received amount. Preserve the link on changes and deletion. Match delayed or separately imported confirmations without assuming every equal amount is a pair. Never silently overwrite a balance.

### M09 — Shared recurring event scheduler

**Features and behavior.** One schedule engine serves salary, tuition, rent, utilities, insurance, subscriptions, installments, loan repayments, savings contributions, interest and fees. Allow daily, weekly, monthly, annual or custom intervals, selected weekdays, specific dates, last day of month, start and end dates, occurrence count or indefinite duration. Support fixed and variable amounts, linked account, category, history, next date, preview, pause, resume, skip and catch-up.

| Mode | On due date |
|---|---|
| Automatic | Post a complete, authorized occurrence once. Send exceptions for review. |
| Confirm first | Prepare an editable draft. An uncertain variable amount requires review. |
| Reminder only | Notify without changing balances. |

Offer editing this occurrence, this and future occurrences, or the whole series. Show the impact before modifying completed history. Keep existing completed events when a schedule ends unless the user explicitly requests a separate change.

**Edge cases and acceptance.** Proposed default for an unavailable date such as the 31st or February 29 is the last valid day, preserving the original anchor for later months. Preview the rule. After downtime, process each missed occurrence once, summarize catch-up and skip explicitly paused or skipped dates. Match manual payments and SMS confirmations before posting. Flag unavailable accounts or insufficient funds. Rebooting twice must never post the same occurrence twice.

### M10 — Interest and account fees

**Features and behavior.** Support recurring fixed or percentage charges, interest earned or owed, simple and compound methods, balance basis, accrual and posting intervals, rate history, withholding or other deductions, next posting date, estimates, manual confirmation and reconciliation. Show gross interest, deductions and net movement separately. An account can accrue at 6% annually with monthly postings and an independent ৳500 fee every six months.

**Edge cases and acceptance.** Handle rate changes, mid-period deposits or withdrawals, partial periods, leap years, compounding, different day-count conventions, overdraft charges and closure before posting. Label estimates and display assumptions. If a bank confirms a different amount, reconcile the existing event and retain the estimate in history. Never post both.

### M11 — Installments

**Features and behavior.** Record price, down payment, financed amount, interest, processing charges, first date, number of payments, installment amounts and linked card or loan. Show remaining principal, payment breakdown, upcoming schedule, history, partial payments and early settlement. Support editing future payments together.

**Edge cases and acceptance.** For a ৳60,000 purchase with ৳12,000 down and no interest, show ৳48,000 financed in 12 payments of ৳4,000. Recognize the purchase once. Separate later principal, interest and fees. Resolve rounding in the final payment. Recalculate remaining amounts after early settlement, missed payments, cancellation, partial refunds or negotiated changes. Never recreate paid installments.

### M12 — Subscriptions

**Features and behavior.** Dedicated dashboard for services the owner pays for. Capture service name, icon, color, price, currency, payment method, notes, category, billing interval, next renewal, trial end, automatic posting and reminder preferences. Track active, paused and cancelled subscriptions, price history, annual projection and monthly equivalent. Use M09 for actual occurrences.

**Edge cases and acceptance.** Notify before trial conversion. Do not charge a free period. Annual costs divided into monthly equivalents are projections only. Apply price changes prospectively. Cancellation stops future charges while preserving paid periods. Reconcile foreign-currency renewals, missed events, failed payments and SMS confirmations. Mark unknown future conversion rates as estimates.

### M13 — Budgets

**Features and behavior.** Overall, category and subcategory limits. Weekly, monthly or custom intervals, start dates, financial month boundaries, default allocations and specific period overrides. Provide a planner, history, future periods, threshold alerts, utilization, spending pace, daily allowance and remaining balance. Carry positive unused budget forward when enabled, with an optional percentage cap. Proposed cap basis is the next period's base allocation.

**Edge cases and acceptance.** An explicit parent limit includes its children. If the parent is unset, show the child aggregate. Distinguish zero from unset. Show overspending as a deficit. Never divide by zero at period end. Preview changes to prior allocations, rollover, merged categories, refunds, backdated purchases and financial calendar changes. With ৳5,000 allocated, ৳3,000 spent and 10 days left, show ৳200 per day. With ৳1,000 unused and another ৳5,000 allocation, full rollover gives ৳6,000 and a 10% cap gives ৳5,500.

### M14 — Savings goals

**Features and behavior.** Unlimited concurrent goals, names, targets, optional deadlines, initial balances, account links, manual and recurring deposits, withdrawals, progress, history, required monthly amount and estimated completion. Allow pause, completion, cancellation and a home panel. Support earmarking money inside an existing account and moving it to a dedicated account.

**Edge cases and acceptance.** Detect over-allocation across goals sharing the same funds. Warn when spending reserved money. Moving funds between accounts must preserve goal ownership. Adjust progress after a withdrawal, changed deadline, early completion, target edit or cancellation. Releasing an earmark creates no income. Allocating ৳5,000 changes neither expense nor net worth.

### M15 — Lending and borrowing

**Features and behavior.** Maintain people and separate loans per person, direction, principal, linked account, issue date, due date, terms, optional interest, notes, reminders, partial payments, outstanding amounts and settlement history. Show receivables and payables separately. Allow write-offs or forgiveness with an explicit accounting impact preview. Link debts originating in group expenses.

**Edge cases and acceptance.** A loan of ৳2,000 to a friend reduces cash and increases receivables. A ৳500 return leaves ৳1,500 owed with no income. Separate principal from interest. Permit opposite-direction loans and payment into another account. Resolve overpayments explicitly. Require handling dependent settlements before deleting the original loan. Do not silently net balances by contact.

### M16 — Bill splitting

**Features and behavior.** Quick one-off splits and persistent groups with named participants, multiple payers, equal amounts, custom amounts, percentages or shares. Exclude individuals per item. Show who owes whom, individual totals, group history, settlement records, payment accounts and a shareable summary. Participants need no app or login. Link unsettled amounts to M15.

**Edge cases and acceptance.** Payers and allocated shares must each sum to the bill. Explain rounding. If the owner pays ৳2,000 for four equal participants including themselves, record ৳500 personal spending and ৳1,500 receivable. Handle partial settlements, someone paying for another, duplicate confirmations and subsequent refunds. Resolve outstanding balances before removing a participant. Share only a previewed summary on explicit action.

## 4. Assisted input and analysis

### M17 — SMS transaction suggestions

**Features and behavior.** Android SMS access is opt-in. Configure a service, sender aliases, account mapping, keywords to include or exclude, optional templates and mode per service. Target bKash, Nagad, Rocket, Upay, DBBL, City Bank, BRAC Bank, Eastern Bank and Islami Bank first. Support custom senders. These are integration targets pending sample messages and verification.

| Mode | Result |
|---|---|
| Disabled | Ignore this sender. No service participates before selection. |
| Suggest, default once enabled | Create an editable proposal and offer Review, Save or Ignore. Save requires a complete valid entry. |
| Automatic | Post only when an explicitly trusted rule matches unambiguously and duplicate, transfer and scheduled-event checks pass. Preserve review history and undo. |

**Workflow**

1. Explain broad Android access and request permission only on activation. Query selected senders where possible. Permit a bounded historical import with preview, incremental scanning on open or refresh, new-message detection and optional notification-based detection. Accept user-shared messages without continuous access.
2. Normalize sender aliases, numeric prefixes including +880 and local forms where unambiguous, whitespace, Bengali numerals and amount separators. Apply exclusions first. Ignore OTPs, marketing and unrelated messages. Never treat a sender label as proof a payment occurred.
3. Extract direction, amount, account identifier, sender, recipient, merchant, reference, external transaction ID, service fee, currency, timestamp and reported balance. Separate transaction amount from balance and fees. Mark inferred fields and timestamp fallbacks.
4. Check prior imports, manual entries, scheduled occurrences, card payments, reversals and the opposite account of a transfer. Suggest a link when a plausible counterpart already exists. Uncertain cases stay pending.
5. Apply M18. Present the same full editable form on phone or desktop. Only a confirmed or explicitly authorized automatic entry changes balances. Keep pending, ignored, linked and posted states distinguishable.
6. Compare a reported balance with the account at the event time. A computed ৳5,750 versus reported ৳5,250 flags a ৳500 discrepancy. Offer review of missing or duplicated transactions.

**Example.** A selected bKash message reports a ৳450 payment to ABC Restaurant, balance ৳5,250 and a reference. Suggest Expense, bKash, ৳450, Food → Restaurant, merchant, actual timestamp and reference. Offer the merchant as an editable note. Food remains the title. The pending entry has no financial effect.

**Edge cases and acceptance**

| Input or failure | Outcome |
|---|---|
| OTP mixed with financial wording, promotions, failed transaction | Ignore verification content. Do not post a completed expense. |
| Unknown financial format, several accounts per sender, ambiguous amounts | Request review or account selection. Allow local template testing against a chosen sample. |
| Late or missing date | Use the transaction timestamp where reliable. Otherwise label receipt time for correction. |
| Duplicate, overlapping scan, SMS and notification for same event | Prefer scoped external ID, then compare account, amount, direction, merchant and time. Never merge distinct payments by amount alone. |
| Bank debit and bKash credit | Suggest one linked transfer. Keep any charge separate. |
| ATM withdrawal or wallet cash-out | Suggest transfer to Cash plus any fee. |
| Refund or reversal | Suggest linking and correcting the original. Preserve partial refunds. |
| Reboot, long backlog, revoked permission | Resume safely in batches without dropping older messages or duplicating records. Keep manual input available. |

**Privacy.** Process locally, minimize pending content and discard raw messages after successful processing by default. Keep only necessary extracted values and deduplication references. No automatic forwarding to AI, analytics, desktop logs or future Neon storage. Let the owner clear pending data, revoke listeners and disable scanning immediately.

### M18 — Categorization, templates and intelligent input

**Features and behavior.** Support merchant normalization, sender and keyword conditions, amount ranges, account constraints, historical category and tag suggestions, editable templates, preview tests, priority ordering and a resettable history of learned mappings. Prefer explicit user choices, then prioritized specific rules, then prior selections. Allow optional conversational input such as “coffee 120” or “salary 45000 yesterday” to populate the full form. Future candidates include local receipt OCR and optional AI-assisted parsing. No API key is needed for core workflows.

| Example | Proposed result |
|---|---|
| Foodpanda or Uber | Food → Delivery or Transport → Ride sharing |
| Mobile recharge | Utilities → Mobile |
| Tuition reference on incoming payment | Income → Tuition |
| Own wallet recipient | Suggest internal transfer |
| Maintenance fee or interest credited | Bank charges or interest income |

**Edge cases and acceptance.** Conflicting equally specific rules, changed merchant names, deleted categories, mixed-purpose merchants, ambiguous dates or multiple amounts require review. A correction affects new proposals without retroactively reclassifying history. Do not let a learned suggestion authorize automatic posting. No external processing without a separate explicit decision.

### M19 — Statistics and analytics

**Default Statistics view.** Select Expenses, Income, Budgets or Trends with text tabs and a single active underline. Open Expenses with the selected period total, signed change versus the previous comparable period and six chronological monthly bars sharing a zero baseline. Highlight the selected month in mint and label it explicitly. Tap a bar to select its period and update the total and category rows. Show exact values on selection and in accessible chart descriptions. Keep alternative charts and filters in the header. Default to descending amount, with neutral category icons, percentages and right-aligned amounts. A row opens matching transactions. Suppress misleading percentage changes when the prior amount is zero or unavailable. Identify incomplete comparisons. Show an empty state for no activity and use a signed baseline for net refunds.

**Features and behavior.** Income sources, spending, subcategories, accounts, merchants, largest entries, daily averages, weekly to annual trends, comparison periods, savings rate, budget use, net worth history, fixed and variable costs, commitments, debt, forecasts, streaks as optional factual insights and calendar heatmaps. Offer pie, donut, bar, line, stacked, radar where appropriate, budget progress and tables. Every chart opens its contributing records. Label periods, units, actuals and projections.

**Edge cases and acceptance.** Handle no income, no expenses, deficits, refunds larger than spending, partial periods, excluded accounts and missing FX rates. Show the averaging denominator. Historical corrections and category changes must propagate. Drill-down totals must match chart values under identical filters.

### M20 — Search and filtering

**Features and behavior.** Search notes, memos, category, subcategory, account, tag, merchant, external ID, amount, date, transaction type, origin and attachment presence. Combine filters, save searches, show matching totals and enable previewed bulk operations. Offer select all matches distinctly from selecting the current page.

**Edge cases and acceptance.** Search archived and renamed records with clear labels. Handle partial terms, duplicated merchant names, no matches, large datasets and edits that remove a result. A November search for Food paid from bKash between ৳100 and ৳500 includes both endpoints and shows only matching totals.

### M21 — Currencies

**Features and behavior.** BDT default, primary reporting currency, secondary and custom currencies, account denomination, transaction rates, manual rate edits, historical rates, optional online updates, configurable decimal precision and cross-currency transfers. Display original and converted amounts together. Record the rate used and distinguish a historical conversion from current valuation.

**Edge cases and acceptance.** USD 10 at ৳120 remains ৳1,200 in historical spending after a rate refresh. Handle offline or missing rates, different buy and sell rates, fees and rounding. Preserve original amounts when reporting currency changes. Flag incomplete totals and request a rate before finalizing an entry requiring conversion.

## 5. Desktop access and architecture

### M22 — Private desktop access, A first and C later

**Primary job.** The owner can sit down at a Windows PC and enter, inspect, correct and export personal finances without repeatedly handling the phone. Initial pairing and sensitive operations can require mobile confirmation. Both interfaces apply the same validations, date rules, authorization and accounting effects.

| Decision | A · initial release | C · later release |
|---|---|---|
| Authority | Encrypted phone SQLite database | Personal Neon PostgreSQL behind an authenticated backend for shared records, with an offline phone replica |
| PC | Browser connected to the phone | Browser connected to the backend, independent of phone availability after sync |
| Connectivity | Reachable private network, no public internet required | Internet needed for remote access and synchronization. Offline phone entry survives outages. |
| Storage boundary | Financial records stay on the phone except explicit exports, backups and transient desktop display | Approved records leave the phone. Disclose cloud storage and the scope before enabling it. |
| Conflict model | One live ledger, record revision checks | Versioned changes, idempotent retries, explicit conflicts, deletion propagation |
| Availability | Phone must be reachable with the service active | PC sees last synchronized data when phone is offline. Show freshness and pending changes. |

#### A. Phone-hosted browser interface

1. Open **More → PC Manager** and start a private session. Explain the selected network and show a reachable local address and pairing challenge. Provide a visible stop control and active-device list.
2. Open the local page in a Windows browser. Verify the phone's identity and approve the requesting PC on the phone. Support separately revocable remembered devices. Do not turn device trust into permanent active access.
3. Serve the interface, fonts, charts and other assets locally. Use authenticated, encrypted connections, short-lived sessions, origin checks and explicit network scope. Do not expose a public endpoint or require an external content service.
4. Route every desktop edit through the same financial operations as mobile entry. Return confirmed results and refresh affected screens on both devices. Never expose direct database access to the browser.
5. Provide idle expiry, explicit session termination and revocation. Clear transient financial state at logout or revocation. Avoid persistent browser caches by default. Downloaded reports and backups remain under the owner's control.

**Desktop feature parity**

- Responsive sidebar, complete dashboard, detailed keyboard entry, keyboard shortcuts, spreadsheet-style multi-row entry, paste preview, inline validation, copying, filtering, bulk edit, history, calendar and reconciliation.
- Accounts, categories, tags, cards, transfers, schedules, interest, fees, installments, subscriptions, budgets, goals, debts and groups. Each module becomes available on desktop with its corresponding functional release.
- SMS review and mapping, drag-and-drop attachments, interactive charts, file import, backup management, printable reports and export. Android permission prompts, sensor access, network selection and device pairing stay on the phone.
- Show row-level errors before committing a batch. Default to an atomic batch with the option to explicitly select valid rows. A disconnected PC must never claim a save succeeded without confirmation.

#### Desktop layout and interaction contract

**Approved visual reference.** Mint-PC-Manager.pdf contains ten pairs of screens. The first page of each pair shows light mode and the second shows dark mode. Mint-PC-Manager.zip contains the PNG and SVG sources. Use the reference for layout and hierarchy. Amounts, account names, dates, counts, pairing codes and timeout values are illustrative. Behavior below also covers states beyond the pictured examples.

**Workspace.** At the 1440 × 940 reference size, use a persistent left sidebar of about 244 px, a top command bar, a flexible work area and, where needed, a right panel of about 384 px. Keep the list, current selection and editor visible together. The desktop form accepts direct keyboard input instead of opening the mobile keypad. Use M01's neutral surfaces, mint highlights, restrained borders, readable signs, category-first labels and smaller notes. Keep totals aligned and currency symbols readable. Light, dark and system modes follow M28.

- **Sidebar.** Keep New transaction prominent. Expose Transactions, Batch entry, Calendar, Statistics, Accounts and SMS review directly. Group Savings & budgets, Recurring, Loans & splits and Categories under Planning. Keep Import & export and Settings below them. The footer shows the actual connection state, transport and a session action. Use text alongside state indicators.
- **Command bar.** Show the current screen name, Search Mint, shortcut help, theme control and End session. Global search follows M20. Distinguish global results from local filters. Returning from a result restores period, filters, scroll position and focus where still valid. Hide zero pending counts. Refresh the SMS badge after phone and browser actions.
- **Sizing and access.** At smaller widths or increased zoom, collapse the sidebar to a labeled menu and then move the inspector into a dismissible panel. Retain a clear route back to the original row. Confine horizontal scrolling to wide grids. Keep column headings, validation context and save controls reachable. Use visible focus, accessible control names, keyboard-operable menus, textual error descriptions and logical tab order. No critical action depends solely on hover, color or dragging.
- **View state.** Changing theme or resizing retains drafts and selection. Before changing records, closing a dirty editor or leaving a draft, offer to save, discard or stay. If security requires an immediate lock, hide the content first. Never delay a remote revocation for a draft prompt. Distinguish focused row, checked rows and unsaved changes.

#### Keyboard and pointer behavior

| Input | Scope and expected result |
|---|---|
| Ctrl+K | Focus Search Mint when the browser permits. The search control remains clickable. |
| Ctrl+S | Save the active, valid transaction edit once. Keep the panel open on validation or server errors. |
| Ctrl+Enter | In New transaction, save once and open a fresh entry only after confirmation. Provide a visible save-and-add-another action. |
| Esc | Dismiss the innermost menu first, then the inspector. Protect dirty work and return focus to the originating control. |
| Tab / Shift+Tab | Move forward or backward through fields and editable cells. Skip read-only positions. |
| Enter in the batch grid | Commit the current cell locally and move to the next row in the same column. Never submit the batch implicitly. |
| Ctrl+V / Paste rows | Preview tabular content in Batch entry. Preserve ordinary paste in text fields. Offer file import if clipboard access is unavailable. |
| Copy, drag and drop | Copy selected cells or rows in visible order. Accept attachments on the active draft with a file-picker alternative. Do not associate dropped files with a different row after selection changes. |

Show shortcuts in the help menu and near relevant actions. Scope shortcuts to the focused view. Preserve native text editing, browser behavior outside Mint and input-method composition. Disable repeat submission during an outstanding write. Provide a visible alternative for every shortcut.

#### Screen requirements and exceptions

**D01 · Transactions and edit panel · pp. 1–2 · M02–M05, M20, M24**

Show the month selector, period arrows, surplus, income, expenses, export and All / Expenses / Income / Transfers tabs with additional filters. The ledger contains selection boxes, sortable dates, category with optional note, account, right-aligned amount and row actions. Open a row in the right inspector. Changing focus must not check a row for bulk editing. Distinguish whole-period totals from filtered or selected totals and label the export scope.

Preserve the current view after save. If an edit moves the record out of the month or filter, explain where it went and offer to view it. If no results remain, retain filters with a clear reset action. Refresh unedited records on incoming changes. Protect dirty fields against silent replacement, including remote deletion or archival of the selected account.

**D02 · New transaction · pp. 3–4 · M03, M08**

Open beside the current ledger with amount focused. Expose Expense / Income / Transfer, currency, calculator, account, category, date, time, note and merchant. Keep attachments and Tags, fees & other details accessible. Show destination and exchange fields when applicable. Use M03 validation, including editable backdates. Show the pending, confirmed or failed state of attachments separately.

Saving and continuing clears transaction-specific fields, files, identifiers and links. Keep only deliberate defaults. Reject incomplete values and surface the first invalid field. If an upload fails, allow retry or explicit removal. Do not show a completed upload or create another transaction when retrying.

**D03 · Bulk edit existing entries · pp. 5–6 · M03, M20, M29**

Show selected count, signed total and an impact preview. Separate different currencies or label the conversion basis. Only checked fields change. Unchecked account, category, date and tags retain their original values. Distinguish clearing a value from leaving it unchanged. Show whether tags will be added, removed or replaced. Use a count-specific confirmation action.

Distinguish visible rows from all matching results. Freeze the confirmed selection before submitting. If filters change, disclose hidden selections or clear them explicitly. Flag incompatible linked transfers, settlements and mixed types. A changed revision, removed row or invalid dependency blocks the full edit until resolved. Review the updated impact before retrying. Cancelling leaves all originals intact.

**D04 · Batch entry and CSV preview · pp. 7–8 · M03, M23, M29**

Preview new records in a spreadsheet with row number, date, type, account, category, note and amount with currency. Allow adding rows, editing cells, pasting, importing CSV and discarding the draft. Map unfamiliar columns before saving. Keep source row numbers, show the valid count, identify errors at cell and row level and provide a control to focus the next issue.

Treat pasted formulas as data. Flag ambiguous dates, decimal conventions, duplicate candidates, unknown account names, missing conditional fields and inconsistent currency. Ignore entirely empty trailing lines. No preview changes the ledger. The default save is atomic. If the owner explicitly selects valid rows only, confirm the exact subset, commit that subset atomically and leave rejected rows editable. Exclude confirmed rows from subsequent submissions. If the connection drops, establish the first submission's outcome before any retry.

**D05 · Statistics · pp. 9–10 · M19, M21, M24**

Show Expenses, Income, Budgets and Trends, with the selected metric, comparable change, average, category leader and relevant proportions above side-by-side trend and category charts. Selecting a month updates the whole view. Selecting a category opens the matching ledger. Export and print retain the period, filters, currency and comparison basis. Provide exact values without requiring hover.

Handle unavailable comparison periods, zero income, net refunds, incomplete months and missing rates explicitly. Do not present a misleading percentage. Recheck totals when returning from an edited record. Under zoom, stack the charts without changing their scope.

**D06 · Calendar · pp. 11–12 · M04**

Keep month navigation, Today and a seven-column grid beside a selected-day panel. Show subtle activity dots, a distinct selected date and an optional daily totals view. The panel shows the full date, net, count, category-first rows, memo action and Add to selected date. Support keyboard date selection. Today follows the financial calendar.

An empty day still allows a memo or transaction. Support six-week months, configured week starts and dense days without clipping. Changing an entry's date updates both days. Keep a deliberate selected date through refresh. Distinguish projected items from posted amounts.

**D07 · Accounts and reconciliation · pp. 13–14 · M06–M08**

Keep overall net worth, assets and liabilities above account filters. Pair account cards with the selected account's balance, edit control, recent activity, Full history and Reconcile. Account filters do not alter global totals. Label the selected account consistently in the panel and any reconciliation confirmation.

If filtering hides the active account, close or explicitly replace its details. Never leave stale data under another name. Resolve pending changes before switching. Compare balances at the same effective time, show any discrepancy and require confirmation of a reasoned adjustment. Preserve both sides of transfers. Respect masking in the panel and summary.

**D08 · SMS review · pp. 15–16 · M17–M18**

Provide Pending, Confirmed and Ignored views. Show extracted merchant, service, amount, time, possible matches and an editable review panel. Offer Find an existing entry, Ignore and Confirm. Link an existing event instead of duplicating it. The phone parses messages. The desktop displays only the necessary extracted fields and never needs the original SMS body.

If an item was already confirmed, ignored or linked on Android, refresh its state and prevent a second posting. Recheck potential duplicates at commit. Flag uncertain account, date, direction and fee values. Never treat reconnection as permission to confirm a pending proposal.

**D09 · Connect phone · pp. 17–18 · M22 A, M25**

Before pairing, show a standalone local connection screen without ledger content. Display a short-lived matching code and remaining time, Request phone approval and Cancel. The owner compares codes on both devices and approves the specific browser on Android. The code alone never grants access.

Reject mismatches, reused or expired challenges and declined requests. Cancel invalidates the pending request. A late approval for an older attempt cannot authorize a newer one. Show a safe retry path after denial, network change or timeout. Never reveal financial data before authorization.

**D10 · Session paused · pp. 19–20 · M22 A, M25**

On phone lock, replace the financial workspace with a neutral paused view. Hide ledger content, amounts, search results, drafts and previews. Show the reason, required phone action, waiting state, Reconnect and End session. Reconnect requests fresh authorization when required. It must not bypass a lock or replay an unresolved write.

Distinguish temporary network loss, phone lock, stopped service, expired session and revoked access. On authorized return, reconcile uncertain writes and refresh revisions before enabling edits. Restore still-valid context only within the approved session. On termination clear transient data across affected tabs and prevent browser history from revealing the old ledger. Explicitly downloaded files remain under user control.

#### Failure behavior and acceptance

| Scenario | Required outcome |
|---|---|
| Phone locked, application stopped or phone rebooted | Default to suspending sensitive access on lock. Show an explicit session-lock policy. A terminated service requires a restart and renewed authorization. Verify actual Android background behavior. |
| Wi-Fi drops, address changes or network switches | Show disconnected state, disable unsafe writes and reconnect only to the verified device. Stop serving on unapproved networks. |
| Save accepted but response lost | Query the operation result or retry with the same identity. Confirm one committed change. |
| Browser closes during bulk entry | Either commit the confirmed batch in full or report no commit. Preserve recoverable drafts only within the intended privacy boundary. |
| Two tabs or phone and PC edit the same entry | Reject a stale revision, show the current and proposed values and let the user resolve. Never silently overwrite a newer amount. |
| Lost trusted computer, expired session or unapproved request | Deny access. Allow immediate revocation from the phone, including open tabs on next contact. |
| Update, restore or schema migration | Block competing writes, close incompatible sessions and refresh from the verified database after completion. |
| Unreachable LAN or browser cannot verify the connection | Explain the issue. Offer reconnection and phone entry. Do not require bypassing browser trust warnings. |

**Release gate for A.** With public internet disconnected, pair a PC, add a transaction, edit it on the phone, check its PC view, import a small batch, revoke the device and verify subsequent requests fail. Resolve certificate trust, reliable phone service lifetime, privacy on lock and browser compatibility before treating the workflow as ready.

#### C. Planned move to personal Neon PostgreSQL

**Decision.** Build A first. Later introduce a private authenticated API serving the desktop and syncing the phone to a personal Neon database. Keep the mobile ledger usable offline. Do not build the independent peer-to-peer desktop database in between. Remote browser editing while both offline and disconnected from the phone is outside the agreed scope.

**Prepare during A**

- Give all records stable identifiers, timestamps and revisions independent of SQLite row numbers. Track origin, links, transaction status, device identity, deletion markers, schedule occurrence identity and replay-safe write identifiers.
- Keep accounting rules independent of storage and presentation. Use compatible exact amounts, explicit currencies, portable timestamp semantics and versioned backups. Separate device-only permissions, credentials, raw SMS and pairing secrets from financial records.
- Prepare attachment metadata with stable identifiers, sizes and integrity checks. Keep local files protected. Decide cloud attachment location and encryption before migration. Avoid assuming binary files will live in PostgreSQL.

**Cutover and recovery**

1. Explain the change in privacy boundary. Verify backend authentication, secure transport, server-side authorization, storage encryption, backup recovery and which fields synchronize. Never ship database credentials in a browser or APK. Evaluate client-side encryption and key recovery before real data leaves the phone.
2. Produce and validate an encrypted local backup. Temporarily pause writes for the initial snapshot or capture intervening changes reliably. Copy all approved data, links and revision information into a staged personal database.
3. Compare counts, balances by account and currency, transaction samples, category totals, attachment integrity, active schedules, pending statuses and deletion markers. Resume interrupted migration without duplicates. Keep A authoritative until all checks pass.
4. Switch authority once. Preserve the verified local copy. Show last successful sync, queued changes, conflicts and clear retry controls. Prevent old clients from acting as independent authorities.
5. After cutover, phone changes queue offline and replay safely. Resolve same-record changes explicitly. Preserve both proposed versions for review. Propagate deletions without resurrecting records. Assign one execution responsibility per schedule occurrence across devices.
6. If verification fails before cutover, discard staging and continue with A. For rollback after cloud writes, first retrieve and reconcile cloud-only changes into a verified local snapshot. Never replace newer records with an older backup silently.

**Edge cases and acceptance.** Simulate revoked credentials, internet loss, backend downtime, stale clients, duplicate or out-of-order delivery, interrupted attachment transfer and phone replacement. Test an offline phone correction against a simultaneous browser edit. Both must remain recoverable. A fully synchronized PC session must work while the phone is switched off. User-approved backups remain separate from sync.

## 6. Data ownership, security and recovery

### M23 — Backup, restoration and migration

**Features and behavior.** Full encrypted local backup with linked files, user settings, rules and schedules. Manual PC download, USB transfer, daily or weekly automatic runs, configurable change-count triggers such as every five transactions, history, retention, integrity checks and restoration preview. Offer explicit email or file sharing of an encrypted backup and optional future cloud backup. Explain which backups will disappear on uninstall. Keep a copy outside app-private storage for recovery.

Support selective CSV, TSV, TXT and spreadsheet import with column mapping, sample template, preview, duplicate decisions, error list and rollback. Prioritize actual Money Manager and Shonchoy sample exports before promising fidelity. Check legacy platform exports, including iPhone-origin files, for compatibility individually.

| Source content | Required migration handling |
|---|---|
| Accounts, balances and currencies | Reconstruct opening values and dates without counting history twice. Map credit obligations to liabilities. |
| Categories, subcategories, tags and notes | Preserve hierarchy, names and notes independently. Resolve collisions before import. |
| Transactions and transfers | Preserve effective dates and amounts, match transfer sides and fees, retain source references. |
| Schedules, debts, savings and subscriptions | Preserve supported terms, statuses, payments and links. Do not automatically replay past due dates. |
| Attachments and unsupported fields | Verify files, show missing references and report information that cannot be mapped. |

**Edge cases and acceptance.** Test corrupt files, wrong password, older or newer schema, mixed dates, unknown currencies, missing categories, inconsistent names, duplicate imports, partial exports, low space and interrupted restores. Back up before destructive replacement. Validate in isolation and apply atomically. Reimporting the same file should identify duplicates. A spreadsheet report is not a full recovery backup.

### M24 — Reports and exports

**Features and behavior.** CSV, Excel and PDF outputs, print preview, monthly and annual reports, account statements, budgets, debt, savings, subscriptions and filtered selections. Show opening and closing balances, movements, fees, transfer distinctions, categories, charts, period, exclusions, FX basis and calculation assumptions as applicable. Preview before sharing. Support password protection where the format allows it and encrypted packaging otherwise.

**Edge cases and acceptance.** Handle Bengali text, taka symbols, long tables, empty reports, mixed currencies, archived accounts and missing files. Protect spreadsheet users from formula interpretation of untrusted text. Remove incomplete output on storage failure and preserve source data. Export totals must match the originating view, including active filters.

### M25 — Security and privacy

**Features and behavior.** Local PIN, optional device biometrics, automatic lock timer, masked balances, privacy mode, optional screenshot protection, hidden notification details and protected recent-app previews. Encrypt the ledger, attachments and backups. Keep secrets out of logs and exports. Provide permission controls, trusted-device management and a private activity history. No mandatory external analytics, ads, external processing or cloud account in A. Online exchange rates and future remote synchronization must be separately enabled.

**Edge cases and acceptance.** Define PIN recovery, biometric enrollment changes, lost phone, lost PC, revoked permissions, reinstall, replacement device and forgotten backup passphrase before release. Explain unrecoverable key loss before users rely on encrypted backups. Failed authentication must not silently reset or erase financial data. Test session revocation and fresh-device restore. Sensitive screens remain protected even when the app is backgrounded.

### M26 — Notifications and reminders

**Features and behavior.** Optional daily logging reminder, subscriptions and trials, upcoming installments, credit card dues, debts, goal contributions, budget thresholds, recurring confirmations, SMS suggestions, discrepancies, backup reminders and monthly summaries. Per-type settings, quiet hours, grouping, snooze and direct navigation to the relevant item. Keep notification details private until unlocked.

**Edge cases and acceptance.** Rebuild valid reminders after reboot or time-zone changes. Suppress stale notices for paid, skipped, deleted or paused events. Coalesce overlapping alerts. If permission is denied, delivery delayed or the app force-stopped, show outstanding work in-app on return. A reminder must never create a duplicate payment.

### M27 — Widgets and shortcuts

**Features and behavior.** Quick income, expense and transfer launchers, recent entries, monthly overview, remaining budget, card and account balances. Offer widget sizes, themes and transparency. Support home-screen shortcuts and optional voice-assisted draft entry. Use the normal editable form and validation.

**Edge cases and acceptance.** Respect masking and app lock, even after reboot. Mark stale content, handle missing accounts, small layouts and theme changes. Require confirmation for uncertain voice input. Disable voice gracefully when permissions or suitable local processing are unavailable.

### M28 — Customization and localization

**Features and behavior.** Default to the minimal styling in M01 in both themes. Appearance controls system, light and dark modes independently of optional financial color coding. Restore Mint defaults returns to the minimal styling. Support light, dark and system themes, accent and transaction colors, icons, compact or comfortable list density, amount masking, dashboard arrangement, startup view, shortcuts, account and category order, default account and entry type. Support date and money formatting, 12/24-hour clocks, week start, financial month start and optional weekend handling. English first. Preserve Bengali names, numerals and notes. Bengali UI localization is a future candidate.

**Edge cases and acceptance.** Preview changes to reporting boundaries before applying. Keep values unchanged when only formatting changes. Handle deleted defaults, unreadable custom colors, long translated strings and switching appearance during entry. Restore preferences without importing device-specific credentials or permissions.

### M29 — Integrity, revision history and recovery

**Features and behavior.** Stable IDs, linked financial events, atomic writes, exact money, revision history, undo, trash, configurable retention, reference-aware recovery, duplicate prevention, consistency checks, automatic balance reconstruction, schema migration safety and occurrence history. Record creation, changes, source, reconciliation and linked event effects. Preserve enough information to explain why a balance changed.

**Edge cases and acceptance.** Crash during a transfer must leave either all movements or none. Undo and trash restoration use dependency checks. For deleted linked accounts or categories, offer restoration or reassignment before posting. Warn before permanent purge. Prevent duplicate execution after restart, concurrent PC requests or future synchronization. Detect mismatched totals after precision changes, historical edits, migration and restoration. Provide a discrepancy report and explicit repair path. Never hide an inconsistency with an unexplained balancing entry.

## 7. Delivery sequence

| Phase | Deliverables | Exit evidence |
|---|---|---|
| 0 · Foundation and technical feasibility | Accounting model, visual system, navigation, dates, backup and key recovery, A trust design, C compatibility and P0-01 through P0-05 below | Record evidence and limitations for each check, then resolve failed assumptions before depending on them. |
| 1 · Core ledger | M01–M06, basic card liabilities, M08, manual edits, calendar periods, local backup, basic totals and recovery | Daily entry, backdating, linked transfers, restore and balance tests pass offline. |
| 2 · Daily use and PC | M22 A, full calendar and memos, M20, bulk operations, attachments, both themes, mobile and desktop parity for available modules | Complete a private LAN session and reconcile a representative history import before replacing existing apps. Verify D01–D04, D06–D07 and D09–D10 in both themes. Verify D08 in Phase 5 and full D05 in Phase 6. |
| 3 · Financial automation | M07 and M09–M12 with reminders | Card, interest, charge and recurrence examples reconcile after downtime. |
| 4 · Planning | M13–M16 | Budgets roll over and savings, debts and splits preserve net worth correctly. |
| 5 · Assisted entry | M17–M18, pending inbox, mappings, duplicates and reconciliation | Representative consented, redacted message samples pass positive and negative tests service by service. |
| 6 · Analysis | Complete M19, M21 and M24 | Filtered charts, FX history, exports and ledger reconcile. |
| 7 · Migration and refinement | Complete M23, M26–M28, source-specific imports, widgets, recovery and performance testing | Verify representative backups and large histories across themes and devices. |
| Later · Cloud transition | M22 C, personal backend, Neon, synchronization and verified cutover | Rehearse migration, conflict resolution, privacy checks and rollback before use. |

M25 and M29 apply from the first stored transaction. Add relevant desktop support, reminders, settings, export and recovery behavior alongside each module. Bring forward any migration feature required for actual daily use. Phase 2 is a candidate replacement milestone only after the owner's essential data and workflows are verified.

### Phase 0 — Technical feasibility checks

**Status for all five checks — planned, unexecuted.** This revision defines the work only. After implementation approval, use the owner's actual Android installation route and Windows browser with synthetic financial records and redacted samples. Record the device, OS, installer, browser, relevant permission state, observed behavior and evidence for each run. Keep device-dependent results separate from emulator and CI results.

#### P0-01 · SMS permissions and background reception · High · M17–M18

- **Exercise.** Privately install a signed test build. Check incoming SMS and inbox history permissions independently, including installer restrictions. Test selected and unselected senders, duplicates, an OTP, an unknown format and a historical scan. Repeat with the UI closed, after removing it from recents, screen locked, battery optimization enabled, after reboot and after force-stop followed by manual relaunch. Revoke permissions and retest manual entry.
- **Pass criteria.** On the intended installation route, a supported selected alert produces exactly one suggestion. Unselected and verification messages produce none. Record which states deliver immediately and which require recovery. A permitted rescan recovers missed alerts once. A force-stop test must document the actual delivery gap. Manual entry remains usable after denial.
- **If blocked.** Report the missing permission or delivery path. Retain explicit message sharing and, if authorized, notification intake. Record live SMS automation as unverified or unavailable until a successful retest.

#### P0-02 · Embedded HTTPS from Windows · High · M22 A

- **Exercise.** Evaluate Ktor Server with CIO on the target phone for packaging, TLS, local network access, memory use and startup. Disconnect public internet, keep both devices on the LAN, pair from Windows, load all bundled assets, submit a synthetic transaction and test change delivery. Try an unpaired browser, an expired session, revocation and a changed phone address.
- **Pass criteria.** The browser verifies the connection without bypassing certificate warnings. The paired PC reads and edits the same ledger as the phone without external fetches. Unauthorized, expired and revoked requests fail. Reconnecting verifies the device and refreshes the view.
- **If blocked.** Identify whether the engine, certificate provisioning or network access caused failure. Evaluate another compatible embedded engine behind the same contract if necessary. Do not weaken TLS or move to cloud hosting to bypass this check.

#### P0-03 · Foreground service and lock behavior · High · M22 A, M25

- **Exercise.** Start PC Manager explicitly. Check the applicable Android foreground service type and permissions. Minimize the app, turn off the screen, lock and unlock, enable battery saving, switch Wi-Fi, lose connectivity, stop the service and reboot. Measure session lifetime and battery impact. Test idle expiration and revocation with a connected tab.
- **Pass criteria.** A permitted active session remains usable while the UI is backgrounded. Lock suspends sensitive access by default. Disconnected clients cannot claim successful writes. Stop, network changes and reboot leave no unintended listener or reusable unauthorized session. Reauthorization restores a current view. Document the supported lifetime and lock policy.
- **If blocked.** Restrict the session to verified operating conditions, expose the limitation and retest lifecycle recovery before releasing A.

#### P0-04 · Encrypted ledger and background access · Medium · M09, M17, M23, M25

- **Exercise.** Use a disposable Room and SQLCipher ledger with Keystore-protected key material. Trigger a due occurrence and selected SMS while unlocked, locked, after process death and after reboot before and after first unlock. Check denied key access, biometric changes and restoration to a second installation.
- **Pass criteria.** Authorized operations commit once. If the key cannot be used, protected work waits for authorized access and recovers once where source data remains available. No plaintext fallback or sensitive log entries appear. Record any unrecoverable delivery gaps. A verified encrypted backup restores without the original device key.
- **If blocked.** Revise key policy or defer processing until unlock. Preserve the encryption boundary and repeat restoration and duplicate checks.

#### P0-05 · Concurrent phone and PC operations · Medium · M03, M08, M22, M29

- **Exercise.** Have two tabs and the phone edit the same revision, submit independent writes, interrupt a fee-bearing transfer and a batch, then retry a committed request whose response was lost. Race a manual entry with a matching scheduled occurrence and SMS confirmation.
- **Pass criteria.** Stale edits return a visible conflict and preserve the proposed correction. Independent edits persist. Each linked operation commits fully or rolls back. Retrying never duplicates principal, fees or occurrences. All clients converge after refresh. Compare ledger totals, revisions and record counts.
- **If blocked.** Fix transaction boundaries, revision checks, matching or retry handling before accepting concurrent writes. Re-run the same cases after restart.

**Phase 0 exit review.** Mark each check passed, failed or blocked with evidence, affected modules and the next action. A fallback does not count as a pass for the original capability. Record any resulting scope decision explicitly. Phase 0 tests feasibility. The later M22 release gate and end-to-end acceptance scenarios still apply.

## 8. End-to-end acceptance scenarios

| ID | Exercise | Pass condition |
|---|---|---|
| AT01 | Save Food with a note and Entertainment without one, then change theme | Category titles persist, notes are secondary, no blank row appears and both themes meet M01 contrast targets on phone and PC. |
| AT02 | Record tuition received yesterday, move to last month and change account on PC | Correct period and account show one income. Old effects disappear and history remains inspectable. |
| AT03 | Move money from bank to wallet with a fee, then scan both alerts | One transfer, one fee and no extra income or expenditure. |
| AT04 | Record a financed purchase, pay an installment and receive a partial refund | Purchase, liability, principal and refund reconcile without duplicate spending. |
| AT05 | Restart after months offline with a paused schedule, a manually paid bill and a missed renewal | Paused dates stay skipped, manual payment links, eligible renewal appears once. |
| AT06 | Backdate an expense into a capped rollover period | Subsequent budget availability, category totals and reports agree. |
| AT07 | Split a restaurant bill, collect one share and forgive another | Only personal share starts as spending. Partial repayment and documented write-off adjust receivables once. |
| AT08 | Scan a valid service alert, duplicate, OTP, marketing text and unknown financial format | One valid suggestion, no OTP or marketing retention, unknown format waits for review. |
| AT09 | Enter from PC offline from the internet, interrupt save and retry, then edit in two tabs | Exactly one write, conflict visible, unauthorized client denied. |
| AT10 | Restore a backup with attachments, recurring rules, foreign currency and archived accounts | Counts, balances, links, rates and files match. No past schedule is reposted. |
| AT11 | Disable SMS, notifications, biometrics and all internet access | Manual ledger, local reporting, encrypted backup and reachable LAN functionality remain usable with local authentication. |
| AT12 | Rehearse A-to-C cutover, edit offline, conflict with browser and roll back | No duplicate events, silent conflict resolution or lost cloud-only edits. |
| AT13 | Switch Daily to Calendar on 31 December, then select an empty date and a six-row month | Daily and Calendar agree on signed amounts and notes. The empty date supports entry and the final week stays accessible. |
| AT14 | Compare December spending of ৳21,500 with November spending of ৳25,000 | Show −14%, with category amounts summing to ৳21,500. Selecting another bar refreshes the total and breakdown. |
| AT15 | Review More in both themes, clear the SMS queue and open PC Manager | Both count badges clear. The PC service remains off until explicitly started. Planning and settings remain reachable at larger text sizes. |
| AT16 | Switch accounts using pills, backdate a purchase and filter Accounts | The selected account receives the entry on the chosen date. Changing the account list filter leaves net worth unchanged. |

### Desktop acceptance scenarios

Run each applicable scenario in light and dark modes. Use keyboard-only navigation as well as pointer input. These scenarios describe planned checks.

| ID | Exercise | Pass condition |
|---|---|---|
| AT17 | D01 · Edit a filtered row into the prior month and press Ctrl+S twice | One correction is saved. The filter persists, the moved row is explained and both periods reconcile. |
| AT18 | D02 · Backdate an expense, attach a receipt and use Ctrl+Enter | The date persists, one event posts and the next draft is clear of the previous receipt and reference. |
| AT19 | D03 · Move two expenses totaling ৳350 from Cash to bKash with only Account checked | Both balances change by opposite amounts. Spending, dates and notes remain unchanged. A stale revision prevents partial application. |
| AT20 | D04 · Paste five rows with a missing category in row 3 | Preview posts nothing. Fix navigates to row 3. Explicit valid-only save posts four once and retains the remaining draft. |
| AT21 | D05 · Compare ৳21,500 to ৳25,000 and open Food | The comparison shows −14%. The category ledger and exported report agree with the selection. |
| AT22 | D06 · Select 31 December with three expenses of ৳450, ৳250 and ৳100 | The panel shows −৳800. A new entry inherits 31 December. Moving one expense updates both dates. |
| AT23 | D07 · Select bKash, filter to liabilities and return to reconcile | Global net worth stays fixed. No hidden account remains a reconciliation target. No adjustment occurs without confirmation. |
| AT24 | D08 · Open one suggestion in the browser and confirm it on Android | The pending count updates, a stale confirmation cannot duplicate it and no raw SMS appears in the browser. |
| AT25 | D09 · Expire, cancel and retry pairing with a delayed approval | Only the current verified request may open the ledger. No earlier challenge unlocks it. |
| AT26 | D10 · Lock during an unacknowledged save, then reconnect and revoke access | Amounts disappear, the save resolves once and revoked tabs cannot recover financial content via Back. |
| AT27 | Narrow the browser, zoom in and change theme while editing | The draft, focus and readable totals persist. Save, cancel, errors and shortcut alternatives remain reachable. |

## 9. Remaining decisions and validation

- Set minimum and target Android versions, compatible dependency versions, key access and recovery policy, and private signing and update procedures. Validate the selected stack through Phase 0.
- Validate PC pairing, local certificate trust, session duration, phone-lock policy and Android service lifetime with the intended Windows browser. A remains the selected architecture.
- Confirm defaults for missing calendar dates, refunds across closed periods, card statement corrections, insufficient funds, category rollover and rate calculations.
- Obtain representative redacted service messages and user-exported files to validate parsing and migration. Sender names alone do not establish reliable support.
- Choose backup retention, desktop performance targets and history size for load testing. Set measurable targets after evaluating a representative dataset.
- Before C, decide backend hosting, authentication, client-side encryption and recovery, sync scope, attachment storage, retention, cost limits and rollback ownership. No cloud resources are needed for A.

**Reference boundary.** Money Manager 4.14.3 GF and Shonchoy 4.0.2 informed the discussion through static inspection and the owner's experience. Pocket Pixel's [SMS service](https://github.com/ali-ahnaf/pocket_pixel/blob/develop/packages/app/src/services/sms.service.ts) and [Android inbox reader](https://github.com/ali-ahnaf/pocket_pixel/blob/develop/packages/app/modules/sms-inbox/android/src/main/java/expo/modules/smsinbox/SmsInboxModule.kt) informed the review workflow. This document specifies the desired product. It makes no claim that these acceptance tests have been run or that any module has been implemented.

