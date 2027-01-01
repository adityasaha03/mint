# Mint 0.7.0-alpha · local release progress

Phase 7 is in progress. Keep original records and verified independent backups. Use synthetic data for device trials. See the [implementation plan](../../Implementation_Plan.md#phase-7) for the acceptance scenarios.

## What to try

1. Follow the [history import walkthrough](Import.md) on Android and repeat it from PC Manager. Compare the sample balances and check that repeat rows link without duplicating transactions. Source labels select duplicate scopes. Native Money Manager and Shonchoy compatibility needs representative exports. Complex schedules, debts, foreign amounts, card terms, goals and receipts need separate handling.
2. Follow the [recovery rehearsal](Recovery.md). Configure scheduled and change-count backups, check rotation, inspect ledger and file integrity, review prior transaction versions and test the one-use browser transfer. Keep the backup password separate from your device. Configurable trash expiry and an independent security review remain open.
3. In More, change the default account, transaction type, start screen, financial week, date, clock, amount formatting and row density. Check the previous-month reminder option. Masking applies to history and account lists. Details, reports and editors still show amounts. The native Android RemoteViews widget opens six destinations through Mint's access checks and displays no financial values. This replaces the proposed Glance implementation.
4. Try an optional voice draft on Android 12 or newer with an available on-device recognizer. Denying microphone access should leave manual entry available. Verify the transcript and complete the usual editor before saving.
5. In PC Manager, split an expense across categories and link a refund to an eligible purchase. Use a separate account for a monthly goal transfer. Check that net worth stays constant and the transfer is recorded once. Mint cannot initiate a bank payment.
6. Follow the [private build guide](Private-release.md) to rehearse signing, temporary HTTPS identity transfer over USB, upgrade and rollback. Persistent enrollment and an owner-signed release remain pending.

## Host verification

The 92 Gradle tests cover the ledger (79), bridge (7) and feasibility lab (6). Eight additional SQLCipher host tests cover storage, migration and failure cases. Linux Chromium exercised PC Manager including category splits, partial linked refunds, import preview, encrypted backup download and upload, approval, concurrent editing, planning and revocation. Independent report checks covered CSV, XLSX, password-protected download, PDF and long reports. The temporary identity smoke test verified both fingerprints and successfully opened the password-protected PKCS12 container.

### Large history

One Linux host run on an AMD EPYC 9V74 with JDK 21, a 2,200 MiB heap limit and concurrent build work used 146,000 synthetic BDT expenses in one account, 40 per day with distinct notes and no attachments. All assertions passed. Use the bridge test runtime classpath and run `dev.mint.ledger.StressKt 146000` with `-Xmx2200m -XX:TieredStopAtLevel=1`.

| Operation | Elapsed |
| --- | ---: |
| Verify and reconcile net worth | 3.402 s |
| Find the final payment by note | 2.652 s |
| January report selection | 2.633 s |
| Encode history | 10.894 s |
| Reopen and compare every record | 8.796 s |
| Encrypted export, restore and equality check | 18.211 s |

Encoded history occupied 8,154,990 bytes. Large histories use streamed compression. The stored payload limit is 32 MiB with a 128 MiB expansion bound and additional overhead for an encrypted backup. Earlier uncompressed input remains readable. Keep a pre-upgrade backup for rollback.

These times do not establish phone latency, memory safety on low-RAM devices or sustained write throughput. Repeat the local acceptance matrix on Android and Windows. Include clean restore with attachments and due schedules, upgrade, biometric changes, network loss, SMS delivery, notification timing, voice, widgets, accessibility, print, reboot, battery use and scrolling. Validate real export layouts and sender formats using authorized, redacted samples. Personal Neon sync remains a separate decision.

## Evidence for the next acceptance run

The following sources exercise parts of the [acceptance scenarios](../../Implementation_Plan.md). None of these groups has full Android and Windows sign-off. Record device, OS, build fingerprint, expected result and actual result for each remaining check. Use redacted screenshots and synthetic entries only.

| Scenarios | Existing host evidence | Remaining checks |
| --- | --- | --- |
| AT01, AT13, AT16 | [Display](../../ledger/src/test/kotlin/dev/mint/ledger/DisplayTest.kt) and [month boundaries](../../ledger/src/test/kotlin/dev/mint/ledger/MonthTest.kt) | Verify both themes, category-first rows with and without notes, empty dates, account pills and historical edits. |
| AT02, AT09, AT17–20, AT22–27 | [Browser flow](../../probes/desktop_test.py) and [API tests](../../bridge/src/test/kotlin/dev/mint/bridge/ApiTest.kt) | Repeat against the phone, including interrupted writes, expiry, revocation, date filters, zoom and two browser tabs. AT18 still needs desktop receipt attachment support. |
| AT03, AT08, AT15 | [Signals](../../ledger/src/test/kotlin/dev/mint/ledger/SignalsTest.kt) and [review](../../ledger/src/test/kotlin/dev/mint/ledger/ReviewTest.kt) | Confirm sender mappings with real redacted examples, linked transfer fees, synchronized counts, denied permissions and background delivery. |
| AT04–07 | [Ledger suites](../../ledger/src/test/kotlin/dev/mint/ledger) | Reconcile installments, restart schedules, verify caps and partial settlements after a reboot. Check advanced installment changes and third-party refund cases separately. |
| AT10–11 | [Recovery oracle](../../ledger/src/test/kotlin/dev/mint/ledger/RecoveryOracleTest.kt) and [schema checks](../../probes/mobile_storage_test.py) | Restore on a clean phone, verify attachments, currency history and scheduled occurrences. Disconnect the WAN and test USB setup and LAN pairing on Windows. |
| AT14, AT21 | [Report checks](../../probes/reports_test.py) | Compare category and monthly totals to chart drill-downs, files and the Android print preview. |

AT12 belongs to the deferred Neon migration. Do not enable cloud services for the local acceptance run.
