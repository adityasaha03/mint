# Financial automation · 0.4.1-alpha

In More → Recurring payments, select a posted payment, choose the first date after the original and review the mode. You can also manage schedules from PC Manager. A template drops receipts and external references. Use a finite count or leave it open. Dates use Dhaka time. A monthly payment anchored on January 31 moves to February's last day and returns to the 31st in March.

- Review leaves the ledger unchanged until confirmation. Reminder-only occurrences stay in the queue and are eligible for private Android notifications.
- Automatic mode requires explicit selection. It includes missed dates. An exact manual match for the same date, type, accounts, category and amount requires review. Link the existing payment or skip it. Similar amounts and adjacent dates can still create duplicates.
- The worker checks every six hours on a best-effort basis and defers while locked. Unlock or use Check due payments for another batch of up to 100. A paused occurrence is skipped. Cancellation preserves history.
- The Android interest calculator previews gross, withholding and net amounts. Select a day basis or monthly periods. The start date is included and the end date excluded. Monthly compounding reinvests gross interest. Estimates never change balances.

## Verification

Run `./gradlew :ledger:test :bridge:test :mobile:assembleDebug :mobile:lintDebug` and follow the [PC build and browser checks](../phase2/PC-Manager.md) for the second configuration. The host browser test creates, pauses, resumes and cancels a schedule on synthetic data.

Still pending are device reboot, battery restrictions, real reminder delivery, Windows pairing and long-running background validation. Device-specific delivery, issuer-specific formulas and complete notification navigation remain open. Use sample data only.

## Card and debt installments

Open Installments on Android under More or in the desktop sidebar. Record a purchase once as an expense on a card or debt account, then start a plan against it. Use a purchase with no preceding repayments or refunds. Select a cash, wallet or bank account and enter the down payment, number of months and first due date. A nonzero down payment posts immediately at the purchase date. The resulting schedule is a projection. It never debits an account on its own.

For example, a ৳60,000 purchase with ৳12,000 down leaves ৳48,000. Twelve monthly payments of ৳4,000 clear that principal. Each principal payment is a transfer to the liability. Only the purchase and any extra fees count as spending. Payments consume oldest dues first and the final date absorbs any rounding remainder. Refunds reduce the last dues first. A refund after payoff leaves credit on the card. The schedule never shows negative principal.

Use **Record payment** inside the plan for each repayment. A generic transfer, including a recurring transfer, changes account balances but cannot be attributed to an individual plan automatically. Avoid entering the same transfer twice. Amounts and dates reflect the current revisions of linked entries. A linked payment or purchase cannot be trashed while the link exists. The preview covers fixed principal with optional fees. Card settings cover statement cutoffs, minimums, spend targets and shared limits. Bank plans can record interest owed separately. The installment schedule does not apportion interest or support renegotiation and plan cancellation.

Run `./gradlew :ledger:test --tests '*InstallmentTest'` to check the purchase example, rounding, overpayment, stale submissions, serialization, partial refunds and settlement. The Chromium scenario creates a plan, pays part of the first installment, rejects an overpayment and settles the rest.

## Subscriptions · 0.3.2-alpha

Use More → Subscriptions on the phone, or Subscriptions in PC Manager. Choose a service, account, expense category, taka price, billing interval, note and first payment date. A new service starts at 09:00 Dhaka time and defaults to review. An automatic same-day renewal can post immediately after that time. Trial conversion must be in the future. The first payment date is the first chargeable day. Saving a free trial creates no synthetic transaction.

- The in-app notice appears within the chosen 0–90 day window. It does not depend on notification permission. The 0.4.0 preview also supports optional Android notifications.
- Use the next renewal amount for annualized cost and the monthly equivalent. Weekly and daily estimates use 52 and 365 periods respectively. These are run rates, so a finite plan can cost less. Actual amounts remain in the ledger.
- Change a price prospectively from the next eligible renewal or a later date. A lookup by occurrence date preserves older unpaid reviews as well as historical charges. New prices also apply to matching manual payments and automatic posting. A single effective date cannot have two price changes. Split expenses require a new schedule.
- Use Recurring to review, link, skip, pause or cancel. A paused renewal does not charge the account. Review overdue items before cancelling. Automatic postings falling due before cancellation are processed first.
- The current release only uses BDT. Service-specific icons, FX conversion and matching SMS confirmations remain open.

Run `./gradlew :ledger:test --tests '*SubscriptionTest'` for trial timing, projection, price history, missed payments, insufficient funds and duplicate prevention. The browser scenario adds a free trial, changes its price, verifies the revised projection and checks that the ledger count stays unchanged.

## Bank plans and reconciliation · 0.4.0-alpha

Use **More → Interest and bank fees** or **Bank plans** on PC. The standalone calculator remains a sandbox. A bank plan uses recorded daily balances and an independent posting interval. Confirmation is the default. Authorizing automatic posting includes eligible past periods.

- The period includes the first date and excludes the posting date. Daily balance changes are applied before that day's interest. Earned interest uses positive balances. Interest owed uses the magnitude of negative balances. Monthly basis divides annual interest by twelve across anchored months. Other choices use actual calendar-year length, 365 or 360 days. Optional monthly compounding reinvests gross accrual within the posting period. Later periods start from the actual ledger balance.
- A percentage fee uses the absolute closing balance before the posting date. A fixed fee is independent of balance. For example, set a 6% monthly-basis earned-interest plan on ৳100,000 and a separate fixed ৳500 fee every six months. A full first month estimates ৳500 gross. Closing mid-period prorates interest and omits incomplete fees.
- Add rates by effective date before the affected period has been processed. The latest applicable rate wins. For each completed period, Mint preserves the estimated gross, withholding and net amount. Only the net amount posts. Reconciliation revises that same entry. A correction does not duplicate the income or charge. Previously captured estimates remain historical snapshots.
- A similar manual entry, archived account, unavailable balance, zero estimate or earlier unresolved period can require review. Link an existing posting, confirm the actual amount or skip. Check older reviews first. Review outstanding periods before closing an account. A plan closing date is independent of account archiving.
- Recurring payments support individual skips, amount changes for one occurrence, or replacement of future prices and exceptions without rewriting paid history. Weekly schedules can select weekdays and a final date. Split templates retain their original shares.

## Private reminders

Open **More → Reminders**. Android notifications default to off. Permission denial leaves the in-app list available. Choose types and Dhaka quiet hours. Equal start and end disable quiet hours. One grouped notification hides all amounts, account names and descriptions. Opening it leads through device authentication to the reminder list. The snooze lasts at least an hour and ends at the next eligible refresh.

The worker runs approximately every six hours, subject to Android restrictions. It avoids reading a locked ledger. Unlock, background recovery and successful saves refresh notices. A reminder cannot post money. Trial and renewal notices respect the lead time. Card and installment alerts use a three-day window. Check the in-app list when the phone has been locked or offline. Android reboot, time-zone changes, battery restrictions and real permission prompts still require physical checks.

## Recovery evidence

BankTest and RecoveryOracleTest cover closure, rate and balance changes, duplicate recovery, a separate six-month credit calculation, missed renewals, manual links, quiet hours and suppression after confirmation. The browser fixture seeds missed, paused and manually recorded payments and exercises recovery through PC Manager. Tests use synthetic records. The host checks do not prove Android background delivery.
