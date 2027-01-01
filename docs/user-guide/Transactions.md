# Transactions Guide

Mint uses one detailed transaction form across manual entry, copies, SMS proposals, and desktop editing. All monetary amounts are stored as exact integer minor units (BDT poisha by default) using Asia/Dhaka effective dates.

## Category-First Presentation

Every ordinary transaction row follows Mint's presentation contract:
- **Primary line:** Category name (e.g., `Food`, `Entertainment`, `Tuition`). For non-category transfers, the title is `Transfer`.
- **Optional secondary line:** Your note appears in smaller muted text **only when non-blank**. Leaving the note empty (or whitespace-only) produces no blank line or placeholder.
- **Amounts & signs:** Expenses show `−`, income and refunds show `+`, transfers show `→`.

## Creating Transactions

### Expense & Income
1. Select **Expense** or **Income**.
2. Enter a positive amount. On Android, the four-column keypad supports inline arithmetic (`+`, `−`, `×`, `÷`); tap **Calculate** to evaluate before saving.
3. Choose the **Account** (via account pills on Android or dropdown on PC) and **Category**.
4. Review or edit **Date** and **Time** (defaults to now; **Yesterday** shortcut on Android).
   - **Backdating:** Entering a past date updates that historical period's totals, budgets, and subsequent balances without altering today's income or spending. Dates earlier than an account's opening date are rejected until the account's opening date/value is explicitly resolved.
   - **Future dates:** On Android, future dates default to `Planned` status and do not affect posted balances until posted.
5. Optionally enter a **Note**, expand **Details** for **Merchant**, **Reference**, **Tags**, **Bookmark**, or **Attach receipt** (Android, up to 4 MiB per file / 12 MiB total).
6. Tap **Save** (or **+** / **Save and add another** / `Ctrl+Enter` on PC to clear transaction-specific fields and start the next entry).

### Category Splits
- On **Expense** entries, split a single purchase across two or more expense categories (Android: **Details → Split this purchase**; PC: **Split by category**).
- Split portions must sum exactly to the expense total. Reports and budgets attribute each portion to its respective category without double-counting the purchase.

### Transfers & Fees
- Select **Transfer**, choose a **From** account and a different **Destination** account (same-account transfers are rejected).
- Optional **Fee** can be configured as:
  - **Added to debit** (default): Debits `amount + fee` from source, credits `amount` to destination.
  - **Deducted from amount**: Debits `amount` from source, credits `amount − fee` to destination.
- Principal movement never counts as income or spending; only the explicit fee counts as spending.

### Linked Refunds
- Open an existing posted expense and choose **Record refund** (Android) or **Record linked refund** (PC).
- The refund links to the original purchase, caps total refunds at the unrefunded amount, credits the original account, and reduces category spending on the refund's effective date.

### Foreign-Currency Transactions
- Configure currency quotes and non-BDT accounts under **More → Currencies** (Android) or **Currencies** (PC).
- Booked historical spending retains the transaction's recorded exchange rate even after newer rates are added. Missing rates are flagged explicitly (`Missing FX`) rather than counted as zero. See [Reports & Currencies](../phase6/Reports.md).

## Editing, Revisions, Duplicating & Trash

- **Revision history:** Every saved edit creates a new version (`v1`, `v2`, ...) preserving prior values. Open any transaction on Android to inspect all revisions and load an earlier version into the editor for review before saving.
- **Duplicate:** On Android, **Duplicate on original date** or **Duplicate today** creates a fresh draft with new operation IDs and no copied receipts or external settlement links.
- **Trash & Restore:** Moving an entry to Trash reverses its balance effects while keeping the record recoverable under **More → Trash**. Linked entries (such as active installment payments or loan settlements) are protected against breaking deletion.
- **Unsaved drafts:** Leaving the Android editor preserves your draft automatically (after a 500 ms debounce or on lock); tap **+** or **More → Resume draft** to continue, or tap **Discard** to clear it.

See also: [Android Guide](Android-Guide.md) · [PC Manager Guide](PC-Manager-Guide.md) · [Import & Export](Import-Export.md)
