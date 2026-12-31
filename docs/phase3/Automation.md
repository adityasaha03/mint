# Planning preview · 0.3.0-alpha

In More → Recurring payments, select a posted payment, choose the first date after the original and review the mode. You can also manage schedules from PC Manager. A template drops receipts and external references. Use a finite count or leave it open. Dates use Dhaka time. A monthly payment anchored on January 31 moves to February's last day and returns to the 31st in March.

- Review leaves the ledger unchanged until confirmation. Reminders only appear in the queue.
- Automatic mode requires explicit selection. It includes missed dates. An exact manual match for the same date, type, accounts, category and amount requires review. Link the existing payment or skip it. Similar amounts and adjacent dates can still create duplicates.
- The worker checks every six hours on a best-effort basis and defers while locked. Unlock or use Check due payments for another batch of up to 100. A paused occurrence is skipped. Cancellation preserves history.
- The Android interest calculator previews gross, withholding and net amounts. Select a day basis or monthly periods. The start date is included and the end date excluded. Monthly compounding reinvests gross interest. Estimates never change balances.

## Verification

Run `./gradlew :ledger:test :bridge:test :mobile:assembleDebug :mobile:lintDebug` and follow the [PC build and browser checks](../phase2/PC-Manager.md) for the second configuration. The host browser test creates, pauses, resumes and cancels a schedule on synthetic data.

Still pending are device reboot, battery restrictions, real reminder delivery, Windows pairing and long-running background validation. Bank-specific posting, notification actions and complete subscription management remain open. Use sample data only.
