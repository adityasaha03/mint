# Mint 0.1.0 alpha

31 December 2026 · Offline Android preview · Device validation deferred

**What to install.** Mint-0.1.0-alpha.apk is the first offline Mint interface. Mint Lab stays separate. The preview opens an empty test ledger and uses Android's screen lock. Use synthetic data until real-device restore, lock and upgrade tests pass. Keep your current trackers.

**First run.** Unlock and tap + to create an account. Choose an opening date no later than your earliest intended entry and enter the balance at that time. Tap + again to add a transaction. The amount keypad accepts arithmetic. Choose an account and category, change the date or use Yesterday, and add an optional note. Tap a row to edit it. More contains themes, categories, drafts, bookmarks, plans, trash, backup and restore.

## Delivery status

| Area | Included | Still open |
|---|---|---|
| 1.1 Foundation | Separate Kotlin ledger module and Android application. Room with SQLCipher, Keystore-wrapped key, revision guard, explicit v1 → v2 migration, system credential unlock, background relock and protected window. | Phone startup, rotation, lock and OS upgrade behavior. Screen lock is required. No dedicated Mint PIN or configured biometric flow yet. |
| 1.2 Accounts and labels | Cash, bank, wallet, savings, card and debt accounts, groups, opening values, ordering, archive and restore. Global net worth stays independent of filters. Parent/child categories, merge and tags. | Full tag manager, advanced account types, credit statements, grouping UI and opening-change audit. |
| 1.3 Posting | Exact BDT minor units, linked transfers with source or deducted fees, card payments, two-category splits, purchase-linked refunds, adjustments, reconciliation, plans, revisions, trash and restore. | More than two split categories, refund allocation across split categories, full card schedules and currency conversions. |
| 1.4 Entry | Four-tab Compose app with system/light/dark themes, pill selectors, note below category, date and time, bookmarks, tags, payee, reference, calculator, duplicate, draft recovery and save-and-continue. | Physical interaction speed, accessibility, keyboard, theme and long-label validation. |
| 1.5 Recovery | Password-protected local backup with read-back verification, authenticated preview, balances by account and transactional replacement. | Fresh-device restore, storage shortage, interrupted file providers and key-loss scenarios. Keep a separate copy of the password. |
| 2.1 Offline extensions | Calendar, daily list, week/month/year and custom ranges, date memos, saved filters, combined search, multi-select, reviewed batch changes, category breakdown, six-month spending chart, encrypted attachments. | Runtime file-picker and resume checks, scroll and focus continuity, per-day total options, attachment cleanup and large-history profiling. |
| 2.2 and later | The existing Phase 0 experiment remains isolated. | No LAN listener, cloud connection, real SMS parsing or production PC access in this APK. The planned PC integration depends on verified phone-to-Windows transport. |

## Evidence

Clean Gradle build succeeded with 107 executed tasks. Android lint reported no issues in either Android module. APK signature verification and 16 KiB ZIP alignment passed. Android package dev.mint.mobile has minimum API 28 and target API 36. The merged manifest contains no INTERNET, SMS, biometric or notification permission. The AndroidX internal receiver permission is present.

| Suite | Result |
|---|---|
| Kotlin ledger | 15 passed, zero failures or skips |
| SQLCipher host tests for the mobile schema | 2 passed, including migration rollback and interrupted block replacement |
| Earlier diagnostic regression checks | 6 Kotlin and 6 SQLCipher host tests passed |

The December fixture restored 155 records with ৳35,000 income, ৳21,500 spending, ৳13,500 surplus and final account balances of ৳39,300 and ৳8,700. A separate deterministic 200-operation test checked each intermediate balance, retried every operation, then moved the first expense into the previous year. Receipt tests covered a second directory, duplicate exclusion, missing data and ciphertext tampering. The migration tests executed exported schema SQL and migration SQL against host SQLCipher. They do not run the Android Room framework or Keystore.

**Important limitations.** The debug APK has not been launched on a phone or emulator. The physical Android, private installation, Windows LAN and performance gates remain open. Phase 0 and Phase 1 are not signed off. No GitHub push was made.

## Storage and recovery

The alpha stores the serialized ledger in 256 KiB blocks inside a single encrypted Room transaction. Form autosaves use a separate encrypted database table. Full writes currently revalidate and rewrite the ledger. This favors simple rollback for the preview and needs performance testing before use with large datasets. The proposed 50,000-event target is unverified.

Receipt files have independent random keys. Their encrypted bytes live in app-private storage and their keys stay in the encrypted ledger. A portable backup includes the encrypted files and their metadata inside the password-protected archive. The preview limits files to 4 MiB each, 12 MiB total including historical references, and a 32 MiB archive. Exporting an individual receipt creates an unencrypted copy at the selected destination. Select device-local folders in the system file picker to avoid synced storage. A cancelled restore can leave unreferenced encrypted files in private storage.

The archive uses AES-GCM with a random salt and nonce and PBKDF2-HMAC-SHA256 with 600,000 iterations. Choose a strong unique passphrase and retain it independently. Backups do not include the device key. The supplied signature is a disposable debug signature. Do not rely on installing subsequent local builds over it without checking the signer.

## Reproduce

The source ZIP includes the Gradle wrapper, all three modules, the two Room schemas, host tests and runbooks. Extract it at a clean project root. Use JDK 21, Android SDK 36 and Build Tools 35.0.0. On Windows run the following.

```powershell
.\gradlew.bat clean :ledger:test :mobile:assembleDebug :mobile:lintDebug :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

On Linux use ./gradlew for the same tasks. For the database tests use Python 3.12 with sqlcipher3-binary 0.6.0 and run python probes/mobile_storage_test.py and python probes/ledger_test.py. See docs/phase1/Device-checks.md for the phone matrix and docs/phase0/Runbook.md for the isolated diagnostic APK. Local SDK paths, dependency caches, signing secrets and generated build outputs are excluded.

APK SHA-256

`5468965533ef53f95ede81ee76a607f85357c50f806a25407123c160848f8280`
