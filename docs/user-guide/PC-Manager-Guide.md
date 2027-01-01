# PC Manager Guide

PC Manager lets you enter, review, filter, bulk-edit, reconcile, and export your Mint ledger from a Windows browser on a private local Wi-Fi network without internet access or cloud accounts. The Android phone remains the single authoritative encrypted ledger.

> **Current status:** PC Manager is an experimental feature in the `-PpcManager=true` debug/private build. Persistent browser trust enrollment, Windows hardware validation, and desktop receipt file upload (AT18) remain open. See [Phase 2 notes](../phase2/PC-Manager.md) and [Phase 7 status](../phase7/Status.md).

## Connection & Certificate Prerequisites

1. Install the PC-enabled Android APK (`-PpcManager=true`) on your phone.
2. Connect both the phone and Windows PC to the same private, trusted Wi-Fi network (public internet may be disconnected).
3. Generate a temporary one-day HTTPS identity bound to the phone's current private IPv4 address using `probes/provision.py` (see [Private release guide](../phase7/Private-release.md#lan-test-identity-without-adb) for USB import without ADB, or [Phase 2 guide](../phase2/PC-Manager.md) for ADB).
4. On Android, open **More → PC Manager → Import encrypted HTTPS identity**, verify the full SHA-256 hash against your computer's output, enter the identity password, and install.
5. On Windows (using an isolated test profile), verify and temporarily trust the generated disposable root certificate in the **current-user** store—never bypass browser TLS warnings. Remove the test root when finished.

## Starting a Session & Pairing

1. On Android, open **More → PC Manager**, enter the HTTPS certificate password, and tap **Start on Wi-Fi**.
2. Open the displayed `https://<PHONE-IP>:...` address in your Windows browser. No ledger content is exposed before authorization.
3. On Android, tap **Invite for 60 seconds** to generate an 8-digit invitation code.
4. Enter the 8 digits in the browser and click **Request access**.
5. Compare the 6-character matching suffix displayed in the browser with the approval prompt on your phone, then tap **Approve this browser** on Android.

### Session Safety Rules
- The phone service stops automatically when the screen turns off, the selected Wi-Fi network drops, after **15 minutes**, or when you tap **Stop PC Manager** or **Lock Mint**.
- An idle browser session expires after **2 minutes**.
- Up to **2 browser tabs** may be paired concurrently; each can be revoked individually on the phone or ended with **End session** in the browser.
- Locking or revoking clears transient ledger data from the browser view immediately.

## Workspace & Keyboard Shortcuts

| Shortcut | Scope | Action |
|---|---|---|
| `Ctrl + K` | Transactions / Calendar | Focus **Search Mint** |
| `Ctrl + S` | Active transaction editor | Save the valid edit once |
| `Ctrl + Enter` | New transaction editor | Save once and open a clean next entry |
| `Esc` | Workspace | Close shortcut help first, then close active editor or bulk panel |
| `Tab` / `Shift + Tab` | Forms & Batch grid | Move forward/backward through interactive controls |
| `Enter` | Batch entry grid | Move to the same column in the next row (never submits the batch) |

All actions remain accessible via visible buttons without needing shortcuts.

## Desktop Modules & Workflows

- **Transactions & Inspector:** Filter by month, account, or search query; click a row to edit in the right panel; check multiple expenses to bulk-move them to another account with an impact preview.
- **Batch Entry:** Paste up to **200 rows** (tab-, comma-, or semicolon-separated) or open a CSV/TSV file (`Date, Type, Account, Category, Amount, Note`; YYYY-MM-DD dates; BDT expenses or income). Preview makes no ledger writes. Default **Save all** is atomic; **Save valid only** commits valid rows once after confirmation and retains invalid rows for editing.
- **Calendar, Statistics, Accounts, Recurring, Installments, Cards, Subscriptions, Bank plans, Budgets, Savings, Loans & bills, SMS review, Currencies, Import history:** Available in the left sidebar using the same authoritative phone validation and revision checks.
- **Encrypted Backup Transfer:** Under **Import history → Encrypted backup**, authorize a single 60-second download or upload from Android (**PC Manager → Backup transfer**). Passwords are entered only on the phone, and restore confirmation always happens on Android.

## Concurrency & Disconnect Recovery

Every desktop write carries the current ledger `sequence` and a unique `operation` UUID:
- If the phone or another tab modifies the ledger while you edit, PC Manager warns that the ledger changed, preserves your draft, and requires reviewing the latest version before saving.
- If the connection drops after submitting a save, the open tab remembers only the pending operation UUID in memory and queries `/v1/receipt` after you reconnect so you know whether the write committed without creating duplicates. Reloading the tab clears that UUID—always inspect the ledger before retrying.

## Known Desktop Limitations (`0.7.0-alpha`)
- Receipt file attachments remain on Android; desktop displays filenames (`on phone`) but does not yet support uploading new receipt files (tracked under AT18).
- Raw SMS text, sender lists, and Android notification permissions never leave the phone.

See also: [Transactions Guide](Transactions.md) · [Import & Export](Import-Export.md) · [Troubleshooting](Troubleshooting.md)
