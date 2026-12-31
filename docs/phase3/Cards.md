# Credit cards · 0.3.1-alpha

Create a card in Android Accounts and tap **Statements** on its row. In PC Manager use **Cards**. Configure the limit, closing day and time, due day, estimated minimum and optional spend target. For a shared credit line, use the same name and total limit on every member. The name ignores case and surrounding spaces. The ordinary account group remains independent.

## Billing rules

- Dhaka time applies. Day 31 clamps to the last calendar day of each shorter month. A cutoff of 15:00 includes entries marked 15:00. The preview becomes available at 15:01. The due date is the first configured day strictly after closing, clamped in the same way.
- Current outstanding uses all posted entries through today. Card credit is shown separately. Available credit subtracts positive debts across the shared line, including debt on archived members. A positive balance cannot increase another card's limit. A negative available amount triggers an over-limit warning. Mint still records the transaction.
- The latest completed cycle gets an estimate. Check its date against the bank bill before recording the issued amount and minimum. Recording is permanent and never moves funds. A later change in closing balance, or a difference from the issued amount, flags the statement for review. Older saved statements keep their original terms. Unrecorded earlier cycles have no snapshot.
- Record repayments as transfers to the card. Payment history shows the amount received after any deducted fee. A payment through the cutoff reduces closing debt. Later payments reduce outstanding statement dues. A refund for an earlier purchase reduces remaining dues. A refund for a newer purchase affects only current debt. Refunds do not independently satisfy a minimum, which is capped at the remaining debt.
- Each statement includes carried balances. Never add multiple statement dues together. A payment after the cutoff is shown against every earlier statement for which it is relevant. No payment is posted twice.
- The optional spending comparison uses net purchases after refunds for the previous calendar month, or the preceding 90 complete days divided by three. The latter shows a 30-day equivalent. Neither measure counts repayments.

The issuer's actual bill and allocation rules may differ. Minimums are user-entered. Automatic statement imports, changing an entire shared limit in one edit, issuer-specific fee calculations, correction of saved statement details and system due notifications remain open. Use synthetic data until device checks are complete.

## Automated checks

Run `./gradlew :ledger:test :bridge:test`. Card tests exercise leap years, the closing minute, prepayment, partial repayment, overpayment, refunds, historical edits, shared limits, stale writes and snapshot replay. Follow [PC Manager verification](../phase2/PC-Manager.md) to exercise setup, over-limit warning and discrepancy display in Chromium.
