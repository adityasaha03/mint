# Budgets and savings · 0.4.0-alpha

The Android tools are in **More**. The PC sidebar has **Budgets** and **Savings**. They share the encrypted phone ledger, including overrides and progress records. All amounts are BDT and arithmetic uses integer poisha.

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
- Use the history to review deposits and withdrawals. Linked transfers cannot be deleted while they back a goal. The current preview supports monthly automatic earmarks and manual transfers. It has no automatic cross-account transfer for goals.

## Verification

Run `./gradlew :ledger:test :bridge:test`. BudgetTest exercises AT06, explicit zero, parent and child allocation, refunds, calendar boundaries and projected carry. GoalTest exercises over-allocation, reserved spending, release, account changes, cancellation, transfers, recovery and target completion. The [PC workflow](../phase2/PC-Manager.md) also checks desktop preview and confirmation.

Phase 4.3 personal lending and 4.4 group settlement remain separate milestones. AT07 and the combined Phase 4 exit are open.
