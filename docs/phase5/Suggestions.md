# Assisted entry · 0.5.0-alpha

## Start with a sample

Open **More → SMS review → Sources**. The Transactions SMS button opens the same inbox. Add a service, enter the sender aliases you actually see, and select an account or **Ask each time**. Separate aliases and keyword lists with commas. Exclusions win. Set an account suffix when the service uses one sender for multiple accounts. If mappings overlap or the suffix is missing, select the account during review.

**Test & add** accepts a shared message or pasted sample and sender without SMS permission. Preview fields, then explicitly add the proposal to review. Sample text is transient. Do not paste real messages into a GitHub issue. For a quick manual draft try `coffee 120` or `salary 45000 yesterday`. Verify the type, account, category and time in the normal editor.

## Consent and recovery

- No source is configured on first use. **Off** excludes the source. **Suggest** is the initial mode after selection. Receiving new SMS and reading history are independent Android controls. Permission alone does not enable a source. The APK cannot send SMS.
- Android permissions can expose the entire inbox or all app notifications. Use the narrowest option that works. **Receive new SMS** handles incoming broadcasts. **Recover SMS** scans from service activation on unlock, on refresh and during periodic recovery. Mint reads provider headers before requesting a selected sender's body. It keeps a per-service row cursor in the encrypted ledger. A page contains up to 150 headers. The cursor and proposals commit together.
- For earlier messages choose a range of up to 31 Dhaka calendar days. Inspect each page, accept it for review and continue until complete. Historical import never automatically posts and does not move the incremental cursor. Repeat a range after interruption. Repeated provider IDs and matching service IDs are checked again.
- For notifications enter the exact package in Sources, enable selected app notifications and grant Android notification access. Only the configured package's text is considered. Group summaries are skipped. Notifications always require review. Revoke access in system settings and turn off the switch in Mint to stop intake.
- **Clear pending data** removes proposals and related pending drafts. A later explicit historical import can propose those records again. Ignore keeps a decision for deduplication. Reset merchant history separately in Rules.
- The worker requires an accessible, unlocked encrypted ledger. A missed broadcast can be recovered from the inbox with read permission. Without that permission, share the message manually. Notifications received while locked have no guaranteed replay. Some installers or devices restrict SMS permissions. Denied permission leaves ordinary entry and text preview available.

## Coverage matrix

These are synthetic format checks. No bank or wallet has been certified against production messages.

| Service | Fixture coverage | Limits |
|---|---|---|
| bKash | Payment, merchant, reference, TrxID, balance, local timestamp, debit, credit, fees and refund | No claim about current production templates |
| Nagad | Generic debit, credit, fee, refund and reversal | No verified vendor-specific template |
| Rocket | Generic debit, credit, fee, refund and reversal | No verified vendor-specific template |
| DBBL | Synthetic withdrawal and bank-to-wallet transfer | No verified statement format |
| Upay, City Bank, BRAC Bank, Eastern Bank, Islami Bank and custom senders | Configurable aliases and generic parser | No provider-specific fixtures |

The first three exercise failed, ambiguous and unknown inputs as well. Examples of recognized structures are `Payment Tk 450.00 to ABC Restaurant successful. Balance Tk 5,250. TrxID AX129 Ref lunch 2025-01-01 08:30`, `A/C **1234 debited BDT 1,200 Fee Tk 5 Bal Tk 15,000 Txn ID RK999` and `Received Tk 150 from Merchant.`. Bengali digits, grouped amounts and selected Bengali keywords are recognized. BDT is the posting currency. Foreign amounts require manual conversion and linking. Unrecognized text without a financial signal and currency amount is discarded. Ambiguous directions or multiple principal amounts require correction.

## Rules and trust

Use a literal keyword, optional amount range in taka, priority, category and tag. The service determines the account mapping. A template such as `Payment Tk {amount}` restricts a rule to that literal phrase with the extracted numeric token. It does not run arbitrary regular expressions. Test the rule before saving. Selecting an existing rule edits it. Explicit edits win over the highest-priority matching rule, followed by prior choices for the same merchant, account, service and direction. Learning comes from manually confirmed proposals. Resetting learned suggestions leaves transactions intact.

Automatic mode requires a separately trusted rule matching the exact merchant. Only a live SMS with a recognized completed payment structure, unique ID, explicit local date and time, one category match and an unambiguous account can qualify. A sender label is not proof of origin. Keep Suggest enabled for unverified formats. Fees, potential matches, refunds, conflicting rules, reported balance differences and failed posting checks stay in review. Changes to mapping details reset the service's rules.

## Review and reconciliation

Pending items have no financial effect. Review observed details and any receipt-time fallback. Timestamps use Asia/Dhaka. Check the prefilled category, date, merchant, amount, fee and account before saving. Match by scoped ID first. Otherwise compare the direction, account, amount, merchant and nearby dates. Equal amounts alone never authorize a merge. Without a stable transaction ID, differing alerts may require manual linking.

- Choose **Find an existing entry** for manual or scheduled payments. Select the matching record to link it without a second posting. A possible match requires an explicit separate-payment choice to post another purchase.
- Confirm opposite pending alerts together to post one transfer and its debit fee. For a withdrawal choose Cash as the destination. A purchase fee is a separate Other expense. A refund needs the original purchase and cannot exceed the unrefunded amount.
- A reported balance of ৳5,250 against a calculated ৳5,750 produces a negative ৳500 difference. The calculation includes posted entries through the event minute. No balancing adjustment is made.
- Confirmed shows links, manual confirmations and automatic history. Undo trashes an unchanged automatic entry and keeps its decision. Edited or dependent entries require manual review. Ignored includes undone items.
- PC Manager receives extracted proposals, never the source SMS body, service selector list, fingerprints or scan cursors. Start the PC session on the phone explicitly. Server revision checks reject stale confirmations. A repeated commit with the same operation ID returns its receipt.

## Validation

Run `./gradlew :ledger:test :bridge:test :bridge:hostClasspath` and the [browser workflow](../phase2/PC-Manager.md). SignalsTest, InboxPageTest, ReviewTest and SmsApiTest cover AT03, AT05, AT08, AT15 and AT24 at the domain or API boundary. The Chromium workflow simulates a phone save while a browser proposal is open.

Still required on hardware are permission prompts and revocation, locked and reboot recovery, actual multipart messages, listener delivery, manufacturer battery restrictions, real sender formats, Android badge layout in both themes, and Windows pairing. Test with disposable records first.
