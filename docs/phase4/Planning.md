# Planning and shared expenses · 0.4.1-alpha

The Android tools are in **More**. The PC sidebar has **Budgets**, **Savings** and **Loans & bills**. They share the encrypted phone ledger, including overrides and progress records. All amounts are BDT and arithmetic uses integer poisha.

## Budget periods

Choose Overall, a parent or a child. The first day anchors the financial calendar. Set days to 0 for calendar months, 7 for weeks, or 1–366 for a fixed-length period. The 31st rolls to the last valid date in a short month, then returns to the original day. A date before the first day has no allocation. Use the date selector to inspect history or forecast later periods.

- An explicit parent uses its own allocation and all spending below it. Without one, the dashboard shows a child aggregate. Parent limits and child limits are independent comparisons. The overall total uses the original expense once. Split purchases use their individual amounts. Partial refunds reverse the same proportions, with rounding allocated deterministically.
- A zero allocation is an explicit restriction. A blank period override restores the default. Removing a budget removes its overrides and leaves actual transactions intact. Resolve overlapping limits before merging categories. A category merge carries a lone limit to the destination.
- Unused positive funds can roll into the next period. A cap applies to the next base, including overrides. Each query recomputes from the original anchor so late entries and refunds propagate forward. Future periods assume no further spending beyond recorded data. Projected carry can therefore be high.
- The allowance divides the positive remainder by remaining days including today. It rounds down to poisha. Past periods return zero. A deficit remains visible. Warnings compare spending to a configurable percentage of the total available limit. Notification delivery is optional.
- On PC, **Preview budget** evaluates changes without writing. **Confirm change** commits against the previewed revision. Android shows the new limit and the projected next limit for an override.

## Savings goals

Create a goal, select an asset account and enter a target. An optional deadline shows the average amount needed per remaining calendar month including this month. An optional monthly reservation runs from the chosen next date. It stops at the target and waits when funds are unavailable. The projected finish assumes each remaining reservation succeeds.

**Reserve funds** earmarks money already held. **Transfer and reserve** moves money from a different account and earmarks it in the same save. Both preserve wealth and expense totals. The free balance subtracts all active reservations, including paused goals. The phone asks for an explicit override before spending reserved funds. PC users can release an earmark first.

- **Release** reduces the reservation without creating a deposit. Change a goal's destination only when that account can cover the whole reservation. This reassigns the earmark. To physically move money, use a transfer.
- Pausing stops future reservations and preserves existing funds. Resuming skips paused dates. Cancelling releases the reservation and keeps the log. An actual transfer is never reversed by cancellation.
- Use the history to review deposits and withdrawals. Linked transfers cannot be deleted while they back a goal. Choose a monthly earmark or record a monthly transfer from another eligible account. These are ledger entries only. Mint cannot move money at a financial institution.

## Lending and borrowing

Record each loan separately, even when the same person owes you money and you owe them. Names are local labels. Mint does not read your phone contacts. Choose the principal, direction, account, date, optional due date and note. A due date can trigger a reminder while a balance remains.

- Lending ৳2,000 moves the amount from cash to a receivable. Collecting ৳500 into a different account leaves ৳1,500 outstanding. Only interest received is income. Borrowing uses a liability and interest paid is an expense.
- A write-off requires an explicit category. Forgiving someone else's debt records an expense. A lender forgiving your debt records income. Neither moves cash.
- Mint protects linked entries against deletion and changes that break the loan. Review settlements on the loan. A stale balance or overpayment requires a fresh review.

## Shared bills

Use a one-off split or name a group. Selecting a saved group reuses the latest participant list. Include each payer and their contribution, including anyone who paid but owes no share. You can exclude a member by giving them zero weight. Keep members with unsettled balances in the group.

1. Enter the full bill and select your account and expense category. The first participant, **Me**, represents you.
2. Split equally, by whole weights, percentages or exact amounts. Payer contributions must match the total. Mint distributes leftover poisha in descending order of fractional remainder, breaking ties by participant order.
3. Review the preview before confirming. Only your share counts as spending. Your balances with others appear under loans. Recording a payment between two other people never moves your money.
4. Open the settlement summary to select and copy the text. It includes participant names, the bill title, original payments and shares, refunds and outstanding obligations. Review it before sharing. Mint sends nothing automatically.

The refund action assumes you received the money in the original account. Mint reduces your expense proportionately and creates explicit debts for the other members' credits. It preserves earlier payments and keeps opposite obligations separate. Refunds received directly by another member are outside this workflow.

## Verification

Run `./gradlew :ledger:test :bridge:test`. BudgetTest exercises AT06, explicit zero, parent and child allocation, refunds, calendar boundaries and projected carry. GoalTest exercises over-allocation, reserved spending, release, account changes, cancellation, transfers, recovery and target completion. The [PC workflow](../phase2/PC-Manager.md) also checks desktop preview and confirmation.

SharedTest covers AT07, partial repayments, interest, write-offs, duplicate settlement, uneven allocations, excluded participants, refunds after settlement and recovery. The combined case starts with ৳15,000, sets aside ৳3,000, lends ৳2,000 and pays a ৳2,000 bill for four. Net worth is ৳14,500 and outstanding receivables total ৳3,500. A ৳5,000 budget has ৳4,500 left.

Before using real data, repeat the combined workflow on a phone, restart, verify balances and reminders, and check Windows pairing and simultaneous edits. Physical validation remains pending.
