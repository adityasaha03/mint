# Mint Phase 0 decisions

31 December 2026 · Experimental baseline · See [the runbook](Runbook.md) for execution and [the status report](Mint-Phase0-Report.md) for evidence. The PRD stays authoritative. Proposed defaults below need owner confirmation before sign-off.

## 0.1 Accounting decisions

Use Asia/Dhaka effective local time with the original zone and offset retained. Default to a calendar month from midnight on day 1 until the next month starts. Use half-open intervals, Monday weeks and January years. Keep a separate creation instant, last mutation instant, origin, operation UUID, revision and reason. Store BDT as integer poisha. Reject fractions smaller than the currency permits, overflow and nonpositive ordinary amounts. Use exact decimal rates, round posted interest half-even at currency precision and assign allocation residuals by largest remainder with stable row order breaking ties. Show the applied rule. Anchor the 31st or leap day to the last valid day and return to the original anchor afterward.

Every accepted event gets a receipt and revision. Corrections retain the previous version, actor, source IDs and a reason. Reverse each linked group atomically with an opposite signed event referring to its original ID. Never reuse that ID for a different request. Rebuild dependent projections from the earliest affected date. Distinguish correction of a mistake on the original effective date from a real later refund or reversal on its own date.

| Event | Account effects | Reports | Correction and audit requirements |
|---|---|---|---|
| Income, including delayed tuition | Increase receiving asset | Income on actual receipt day | Reverse receipt and link revised date. Retain later entry time. |
| Expense or category split | Decrease asset once, or increase card debt | Only the purchased total, allocated exactly | Reverse every allocation. Reject a mismatch before posting. |
| Shared bill paid by owner | Decrease cash, add receivable for other shares | Personal share only | Reopen settlements before changing settled shares. Keep participant links. |
| Internal move, ATM or wallet top-up | Debit source, credit destination, debit fee payer | Only fees count. Preserve the exchange rate and both original amounts. | Reverse principal and fee legs together, link any separate refund. |
| Card or installment purchase | Increase debt for financed principal and debit down payment | Record full purchase once | Recompute derived dues and flag issued statement differences. |
| Card payment | Decrease bank asset and card debt, allow positive credit | No second expense | Reverse payment allocation and reopen affected dues. Preserve issued snapshot. |
| Loan, repayment or settlement | Exchange cash for receivable, or cash and debt rise together. Repayment reduces principal. | Separate interest and charges from principal | Reverse associated allocation, recompute open principal and preserve settlement IDs. |
| Interest or service fee | Change account or debt by posted amount | Income for earned interest, expense for charges | Reverse under original rate and basis. Keep rate history and occurrence ID. |
| Savings or earmark | Move funds once, or only change allocation | No new asset or expense | Undo allocation and any linked move. Keep goal history. |
| Refund | Credit original asset or lower debt, cap total refunds at eligible amount | Negative category expense on refund date, even in a later period | Undo only refunded portion. Preserve original statement and payment links. |
| Opening, valuation or reconciliation | Adjust balance by confirmed difference | Separate from ordinary surplus | Require a reason, timestamp and reported snapshot. Resolve pre-opening activity first. |
| Draft, suggestion, scheduled or pending item | None until posted | Exclude from actuals | Allow dismissal. Store link on acceptance and preserve occurrence key on retry. |
| Duplicate or stale request | No second effect | No second count | Same ID and payload return previous receipt. Reject changed payload. Ambiguous matches go to review. |

Warn on insufficient funds and allow an explicit, audited override for accounts configured to allow negatives. Never auto-override. Block same-account transfers. Preview card limit breaches. Preserve issued card statements as snapshots, show corrected projections and require explicit reconciliation. Default to no rollover. For opt-in positive rollover use the smaller of the cap and the unspent balance including prior carry. Recompute forward after backdating. Show deficits separately. Do not count pending items or children twice.

## Navigation review

Reviewed the two approved Android boards and all 20 PC PDF pages in light and dark. The following is a static mapping. Keyboard, screen reader, focus, touch targets and large text require interactive checks later.

| Android screen | Responsibility and modules |
|---|---|
| Transactions | Default, daily and period totals, search, review count. M01–M04, M17, M20 |
| Add transaction | Visible add action, amount, account pills, date, category, optional secondary note. M03, M05, M08 |
| Accounts | Net worth and filters, card details and reconciliation. M06–M08 |
| Statistics | Totals, comparisons and drill-down. M13, M19, M21 |
| Calendar | Transactions subview with date-preserving add action. M03–M04 |
| More | PC Manager first, planning, SMS, import, security and preferences. M09–M18, M22–M29 |

| Desktop view | Modules | Check in both themes |
|---|---|---|
| D01 Transactions | M02–05, M20, M24 | Selected row and edit panel stay in context |
| D02 New transaction | M03, M08 | Keyboard input and immediate date editing |
| D03 Bulk edit | M03, M20, M29 | Selection count and change preview |
| D04 Batch and CSV | M03, M23, M29 | Row 3 error and explicit four-row save |
| D05 Statistics | M19, M21, M24 | Chart totals equal breakdown |
| D06 Calendar | M04 | Date grid and selected day agree |
| D07 Accounts | M06–08 | Ledger and reconciliation side by side |
| D08 SMS | M17–18 | Proposal review without exposing raw messages |
| D09 Connect | M22 A, M25 | Explicit approval and current challenge |
| D10 Paused | M22 A, M25 | Mask amounts and require authorization again |

Keep Transactions, Statistics, Accounts and More as top-level Android destinations. Calendar belongs under Transactions. Keep add available without making it a fifth tab. Maintain category-first rows without empty note space. The mockups leave tab conflict resolution, ambiguous save recovery, biometric denial and missing certificate guidance to be designed. Lab controls and the diagnostic HTML are temporary.

## Platform and data ownership

- Test API 28 through 36 with target 36 and a secure screen lock. Validate the lower bound and the owner's actual OS separately. Use a disposable debug signature for the lab. For private release keep the signing key offline with a protected recovery copy, preserve application ID and signer, increment version code, compare fingerprints and test upgrade over an encrypted fixture. Verify an external backup before any downgrade or reinstall.
- The phone owns the only writable ledger. Browser tabs hold short-lived capabilities in memory. Revisions and receipts live with the row. No remote database, telemetry, notification listener or cloud backup in this experiment.
- Prefer the owner's current Windows Edge on a private Wi-Fi network. Use a dedicated test profile or VM with scoped certificate trust. A new address requires a verified identity for that address and fresh authorization. Trust setup and the normal browser approval flow remain open decisions.
- CIO is unsuitable for direct TLS in the examined revisions. The disposable NanoHTTPD adapter exercises HTTPS with certificate validation. It requires review or replacement before any production use. Prefer SSE for one-way version notices. REST already carries mutations and retry IDs. A bidirectional WebSocket adds a second request protocol and reconnect state. Revisit if mobile lifecycle tests reveal missed or delayed events. No WebSocket benchmark was run.
- Device-unlocked access is the lab boundary. Wrap a random SQLCipher key under Android Keystore, close Room after each operation, fail closed on key denial. Do not reset the database silently. Separate archive recovery uses an independent random key. Losing both usable device access and that recovery key means losing the data. Keep the recovery key apart from ciphertext. Later interactive biometric unlock needs its own policy and tests.
- Proposed workload is 50,000 events across five years, 20 accounts, 30 categories, two browser tabs and the phone. Candidate p95 targets are 300 ms for warm history or save, 1 s for a yearly report and 3 s for server start. Measure at least 100 warm operations and 20 cold starts on the named devices. Record device model, OS, storage, browser and power state. Confirm targets, device pair, category rules, account overrides, interest conventions and backup retention before acceptance.
