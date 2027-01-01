# Android Guide

Mint's Android interface uses four primary bottom-bar destinations (**Transactions**, **Statistics**, **Accounts**, **More**) plus a central **+** button for creating accounts or transactions.

## Primary Destinations

### Transactions
- Displays the selected month's **Monthly surplus**, inline **Income** and **Expenses**, and dated transaction rows.
- Switch views using the period pills: **Daily**, **Calendar**, **Monthly**, **Weekly**, **Yearly**, and **Custom** date ranges.
- Tap **SMS** to open the local SMS suggestion inbox (displays the pending count when non-zero; hides zero badges).
- Tap the search icon to filter by text, account, type, category, exact tag, inclusive BDT amount range (`Min ৳` / `Max ৳`), attachments, or bookmarks. Filters can be saved by name.
- Tap **Select** to multi-select rows for previewed bulk note replacement, date move, or moving to Trash.

### Calendar
- Accessible from the **Calendar** pill inside **Transactions**.
- Displays a seven-column month grid respecting your configured financial week start day (`Mon`–`Sun`).
- Posted activity is marked with a subtle neutral dot; the selected date is highlighted with a filled mint circle.
- Tap any date—including empty days—to view its daily net total, add or edit a **Day memo**, or tap **+** to create a transaction pre-dated to that day.

### Statistics
- Switch between **Expenses**, **Income**, **Budgets**, **Trends**, and **Statement**.
- Displays the selected period total, comparative percentage change (suppressed when prior baseline is zero, unavailable, or partial), daily average, savings rate, and a six-month **Bars**, **Line**, **Table**, or **Daily** breakdown.
- Tap any month bar, category, merchant, or day to drill down into matching transactions.
- Tap **Export / print** to save CSV, XLSX, HTML, password-protected HTML, or print via Android's Print Manager.

### Accounts
- Shows global **Net worth** above **All**, **Assets**, **Liabilities**, and **Archived** filter pills. Changing list filters never alters global net worth.
- Tap an account card to edit its details, archive/restore, move to top, or run **Check balance** reconciliation (which requires an explicit reason and confirmation before recording an adjustment).
- Credit card accounts display a **Statements** row for configuring credit limits, shared limit pools, closing/due days, spend targets, and recording permanent issued statement snapshots.

### More
Provides access to:
- **PC Manager** (PC-enabled build only; remains stopped until explicitly started).
- **Planning**: Reminders, Recurring payments, Installments, Subscriptions, Personal loans, Shared bills, Savings goals, Budgets, Interest and bank fees, and the standalone Interest calculator sandbox.
- **Tools & preferences**: SMS review, Categories, Currencies, Import history, Display & defaults, Appearance (`System` / `Light` / `Dark`), Resume draft (when an unsaved draft exists), Plans, Bookmarks, Trash, Automatic backups, Ledger and file integrity check, Encrypted backup export/restore, and Lock Mint.

## Display & Defaults

Open **More → Display & defaults** to configure:
- **Startup screen** (`Transactions`, `Stats`, `Accounts`, `More`)
- **Default entry type** and **Default account** (or `Last used`)
- **Financial week start** (`Mon`–`Sun`) and **Date format** (`Written`, `Day first`, `ISO`)
- **Compact transaction rows**, **Highlight incoming payments**, **Always show poisha**, and **12-hour clock**
- **Mask amounts on history and account lists** (displays `••••` in lists; details, editors, and reports continue showing exact values)
- **Previous month summary in reminders**
- **Restore Mint defaults** returns to M01 minimal defaults and `System` theme without affecting ledger records.

## Launcher Widget, Shortcuts & Voice Drafts

- **Privacy-safe launcher widget:** Implemented via native Android `RemoteViews` (`MintWidget.kt`, replacing the earlier Glance proposal). Provides six launcher buttons (**Expense**, **Income**, **Transfer**, **Recent**, **Overview**, **Accounts**) that route through Mint's normal unlock check and display **zero financial data** on the home screen.
- **App icon shortcuts:** Long-press the Mint icon for static **Expense**, **Income**, and **Transfer** shortcuts.
- **Optional voice drafts (Android 12+):** Available inside **SMS review → Test & add** when an on-device speech recognizer is installed (`SpeechRecognizer.isOnDeviceRecognitionAvailable`). Denying `RECORD_AUDIO` leaves typed quick drafts (e.g., `coffee 120` or `salary 45000 yesterday`) and manual entry unaffected. Every draft still opens the normal editable transaction form before saving.

See also: [Transactions Guide](Transactions.md) · [PC Manager Guide](PC-Manager-Guide.md) · [Backup & Recovery](Backup-Recovery.md)
