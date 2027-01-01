# SMS Automation Guide

Mint's assisted entry system parses financial messages **entirely on your Android device** to prepare editable transaction proposals. No messages are sent to external servers, analytics, AI services, or the PC Manager browser.

> **Important limitation:** Current parser coverage is validated against **synthetic test fixtures only**. No Bangladeshi bank or mobile wallet has been certified against real production SMS templates yet. Keep services in **Suggest** mode and review extracted fields carefully until you validate your own alerts.

## Consent, Permissions & Privacy

- **Opt-in by default:** No sender is enabled on first launch. Granting Android permissions alone does not activate any sender.
- **Independent controls (More → SMS review → Sources):**
  - **Receive new SMS (`RECEIVE_SMS`):** Processes incoming broadcasts for enabled senders.
  - **Recover SMS (`READ_SMS`):** Incrementally scans selected senders from service activation on unlock, manual refresh, and periodic background recovery (up to 150 headers per page with a per-service cursor stored in the encrypted ledger).
  - **Selected app notifications (`NotificationListenerService`):** Optional fallback for a configured app package; always creates proposals in review mode (never auto-posts) and skips group summaries.
  - **Manual share / paste (`Test & add`):** Works with **zero SMS or notification permissions**. Share a message to Mint or paste it into **Test & add** to preview and explicitly queue a proposal.
- **PC Manager privacy boundary:** PC Manager displays only extracted proposal fields (service, merchant, amount, date, possible matches). Raw SMS text, sender filters, fingerprints, and scan cursors stay strictly on Android.

## Configuring a Service

1. Open **More → SMS review → Sources** (or tap **SMS** on the Transactions header) and tap **Add service**.
2. Pick a preset target (`bKash`, `Nagad`, `Rocket`, `Upay`, `DBBL`, `City Bank`, `BRAC Bank`, `Eastern Bank`, `Islami Bank`) or enter a custom name.
3. Configure comma-separated **Sender aliases**, optional **Last account digits** (to distinguish multiple accounts under one sender), mapped **Account** (or **Ask each time**), and optional **Include** / **Exclude** keywords (exclusions always win).
4. Choose a mode:
   - **Off:** Ignore sender completely.
   - **Suggest (recommended default):** Queue an editable proposal with zero balance impact until confirmed.
   - **Automatic:** Posts only for live incoming SMS matching an explicitly trusted exact-merchant rule with a unique ID, explicit local date/time, unambiguous account, single category match, no fee/refund/discrepancy, and no potential duplicate. Because SMS sender IDs can be spoofed, prefer **Suggest**.

## Rules, Templates & Learning

Under **More → SMS review → Rules**:
- Define literal keyword or exact-merchant rules with optional amount bounds, priority, category, tag, and literal template syntax (e.g., `Payment Tk {amount}`—no arbitrary regular expressions).
- Use **Test without saving** to preview rule matching against a sample message.
- Precedence: explicit user edits > highest-priority matching rule > learned merchant history (from manually confirmed items). Learned guesses never authorize automatic posting.
- Use **Reset merchant history** to clear learned mappings without touching posted transactions.

## Historical Scanning & Review

- **Bounded historical scan:** With `READ_SMS` enabled, scan up to **31 Dhaka calendar days** per range, previewing up to 150 records per page and accepting each page explicitly into Pending review. Historical scans never auto-post.
- **Reviewing proposals (Android or PC):**
  - Inspect observed vs inferred fields (such as receipt-time fallback) and any **reported balance discrepancy** (shown for investigation without auto-adjusting your balance).
  - **Find an existing entry** to link a manual or scheduled payment without creating a duplicate.
  - **Confirm one transfer** when opposite bank-debit and wallet-credit pending alerts are detected together, keeping the fee separate.
  - **Ignore** records a deduplication decision so repeat scans do not re-propose the same message; **Clear pending data** clears unreviewed proposals.
  - **Undo automatic posting** (under **Confirmed**) trashes an unmodified automatic entry and retains its ignored decision.

## Current Synthetic Coverage Matrix

| Service | Synthetic fixture coverage | Certification status |
|---|---|---|
| bKash | Payment, merchant, reference, TrxID, balance, local timestamp, debit, credit, fees, refund, failed/ambiguous | Synthetic fixtures only |
| Nagad | Generic debit, credit, fee, refund, reversal, failed/ambiguous | Synthetic fixtures only |
| Rocket | Generic debit, credit, fee, refund, reversal, failed/ambiguous | Synthetic fixtures only |
| DBBL | Synthetic ATM withdrawal and bank-to-wallet transfer | Synthetic fixtures only |
| Upay, City Bank, BRAC Bank, Eastern Bank, Islami Bank, custom | Configurable aliases + generic parser (Bengali numerals & selected Bengali keywords supported) | No provider-specific fixtures yet |

See also: [Phase 5 notes](../phase5/Suggestions.md) · [Troubleshooting](Troubleshooting.md)
