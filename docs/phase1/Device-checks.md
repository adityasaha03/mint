# Mint offline alpha · device checks

The preview is a debug build for synthetic records only. Keep existing finance apps and backups. Device testing was deferred. Record observations separately for each Android version, phone, installation method, battery policy and app build. Do not publish actual financial information, passwords or screenshots.

## Install and open

1. Verify the SHA-256 against the build report. Install the mobile APK on a disposable test profile with a secure screen lock. Look for **Mint**. The diagnostic application is called **Mint Lab**. They have different packages and cannot open each other's ledgers.
2. Turn on airplane mode. Launch Mint, cancel system authentication, then unlock with the screen lock. Check that no transaction list is accessible before authentication. Confirm that manual use asks for no SMS, notifications, network, biometric enrollment or storage-wide access.
3. Tap +, create a bank account, set its opening balance to 30,000 and set its opening date before the earliest planned test. The first + sets up an account. Use + again to record a transaction. Enter amounts in taka. Dot denotes poisha.
4. Lock the phone, switch apps, rotate and relaunch. Check recent-app masking, relock behavior and pending form recovery. A normal OS file picker may also cause a relock. Use + or More → Resume draft to continue. Very recent edits inside the 500 ms debounce interval can be lost if the process is killed.

## Functional scenarios

| Case | Steps | Required evidence |
|---|---|---|
| AT01 | Enter Food for 450 with Chicken biryani as the note. Enter Entertainment for 100 with whitespace only. Switch Light, Dark and System in More. | Category remains the title, note is secondary, blank note has no empty line. Check text scaling and contrast on device. |
| AT02 · phone | Save Tuition income for 8,000 yesterday. Open the row, edit the date into a prior year and change the account. | The old month and account lose that amount once. The new month gains it once. Inspect both revisions. |
| AT03 · ledger | Transfer 5,000 with a 10 fee from the bank to a wallet. Try both fee placements independently. | Added fee debits 5,010 and credits 5,000. Deducted fee debits 5,000 and credits 4,990. Only 10 is spending. |
| AT16 | Build accounts of 2,000 cash, 4,500 bKash, 30,000 DBBL, 16,000 City and 8,000 Visa debt. Try filters and a backdated purchase. | Net stays 44,500 across filters before the purchase. A date before opening is rejected until explicitly resolved. |
| Credit | Charge 5,000 to Visa, repay it from the bank, then refund 1,200. Try another refund exceeding the remaining amount. | Spending is 3,800. Repayment has no spending effect. Excess refund is rejected. |
| Classification | Change a category parent, try a cycle, merge two categories and archive an account. | Historical titles remain reachable. Reassigned entries retain earlier revisions. |
| Draft | Enter amount, split share, tag and note. Wait one second, leave and return. Tap Save rapidly twice. | No duplicate posting. A recovered draft preserves the date and text. A discarded draft disappears. |
| AT13 | Select a date in a six-row month, such as August 2026. Change views, add a day memo and select an empty date. | Check selection, activity dots, final week access, empty state, memo retention and dated + action. |
| Search | Combine Food, one wallet, an exact tag and inclusive bounds of 100 and 500. Save the filter. Select two entries and change the note. | Correct matching count, totals, preview, all-or-nothing changes and saved filter after restart. |
| Receipts | Attach a test image and a PDF. Export a copy to local storage. Duplicate the entry. | The duplicate has no file links. The exported copy is readable outside Mint. The original stays linked. |
| AT10 · partial | Export a backup using a new password. Attempt wrong password, truncation, low storage and interrupted write. Then restore a good copy on a separate clean installation. | Failure keeps the prior ledger. Successful restore matches every balance, receipt, revision, filter and memo. Future modules require separate replay tests. |
| AT11 · phone | Keep airplane mode enabled, decline optional access, record and edit a transaction, export locally and restart. | No online requirement. PC Manager remains outside this build. |
| Performance | Preselect the account and record ten ordinary expenses on each representative phone. Measure from + until the saved row appears. | Report individual elapsed times against the under-five-second target. Measure cold unlock and restore separately. |

## Controlled upgrades and signing

The supplied debug signer is disposable. A locally generated debug key normally differs. Build both upgrade fixtures under the same local key and use the same application ID. Never erase an occupied installation to resolve a signature mismatch. Keep a verified external backup and its password before any replacement.

For future private builds use Android Studio's signed APK flow for the mobile module. Generate and retain the release keystore outside the checkout on owner-controlled encrypted storage, keep an independent recovery copy, record its certificate fingerprint, increment versionCode and compare the signing certificate on every upgrade. Do not distribute the lab with the main app. A debug-to-release attempt with different signers must use a separate test installation and a verified restore. No release key has been generated for the owner.

## Evidence record

Record the package version, install source, phone model, OS/API, authentication method, test ID, expected result, actual result, restoration outcome and a sanitized evidence reference. Keep Phase 0's SMS, service lifecycle and Windows trust matrix open independently. Do not mark an entire phase complete on the basis of host tests.
