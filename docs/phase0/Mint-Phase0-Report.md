# Mint Phase 0 verification report

**31 December 2026 · Blocked on target devices and owner decisions · No GitHub push**

The diagnostic APK builds and passes host checks. No physical phone, Android runtime or Windows LAN session was available for this run. Do not enter genuine financial data. This build is a disposable lab under its own package, dev.mint.probe. The main Mint interface and production database remain outside Phase 0.

## What passed and what remains

| Milestone | Verdict | Observed evidence | Next decision or test |
|---|---|---|---|
| 0.1 · M01–08, M25, M29 | Blocked on agreement | Reviewed both themes for six phone views and ten PC views. Documented event effects, reversals, reporting and audit rules. Ran the December accounting fixtures. | Confirm devices, Android range, private upgrade route, history size, latency and policy defaults. |
| P0-01 · M17–18 | Blocked on device | Synthetic Kotlin rules accept selected lab alerts with Bengali digits, exclude OTP, unrelated and disabled sources, and distinguish unknown formats. APK includes separate grants, exact-sender scan and explicit sharing. | Measure delivery and recovery per state and installer. No real provider parser or notification listener is enabled. |
| P0-02 · M22 A, M25 | CIO failed direct TLS. Alternative blocked on Windows and Android | Verified local HTTPS, two independent pairings, local assets, simultaneous open sessions, edits, stale correction retention, retry, change notices, idle expiration and revocation on Linux. Verified a disposable IP certificate chain in a provisioning dry run. | Test the signed package on private Wi-Fi without WAN. Validate Windows trust, pairing, changed IP, startup and memory. |
| P0-03 · M22 A, M25 | Blocked on device | Compiled a user-started connected-device foreground service with notification, Wi-Fi checks, screen-off stop and timeout. Host browser denied expired and revoked sessions. | Confirm service eligibility, actual lock behavior, notification denial, suspension, Wi-Fi changes, battery use, reboot and cleanup. |
| P0-04 · M09, M17, M23, M25 | Blocked on device | Host SQLCipher rejected an incorrect key and restored an export under another key. Archive tests rejected corruption, truncation and a wrong key. Room generated the Android schema. | Exercise actual Keystore access before and after unlock, biometric changes, process death and independent restore on a second installation. |
| P0-05 · M03, M08, M22, M29 | Blocked on cross-device confirmation | Host SQLCipher transactions survived a killed writer mid-transfer. Three simulated writers produced one winner and two conflicts. Independent edits survived. A shared confirmed source produced one commit and two reviews. A four-row subset posted once, leaving row 3 as a draft. | Repeat on the real phone with both Windows tabs. Extend device integration for full transfers, source matching, batch interruption and receipt lookup. |

## Reproducible results

- Clean Gradle 8.13 build on Linux with JDK 21, AGP 8.11.1, Kotlin 2.1.21, Kotlin DSL, Room 2.7.2 and SQLCipher Android 4.9.0. Tasks clean, assembleDebug, testDebugUnitTest and lintDebug succeeded. Six JUnit tests passed with zero skipped. Lint reported no issues. Build dependencies used a temporary local retrieval cache. No cache configuration, machine paths or credentials are required by the project.
- Six additional host SQLCipher 4.12.0 tests passed. The wrong-key negative test produces expected database error diagnostics. The independent host model uses multiple SQLCipher connections. It does not execute the Android Room adapter.
- Playwright 1.62.0 with Linux Chromium headless 134.0.6998.88 passed the two-tab scenario against the Kotlin TLS adapter with a temporary trusted root and certificate verification enabled. The host adapter uses one synthetic in-memory record. Page requests stayed on loopback. Server initialization took 158 ms and JVM resident memory was 92,064 KiB in the last run. The timer excludes JVM startup. No phone performance conclusion follows.
- A separate 50,000-row encrypted query fixture over five years had warm p95 times of 0.136 ms for the latest 100 rows, 0.637 ms for the monthly grouping and 10.604 ms for the annual grouping across 100 repetitions each. These measure Linux SQL queries only.
- Debug APK 0.0.1-lab targets API 36 with minimum 28. Signature scheme v2 and 16 KiB ZIP alignment verified. Packaged native ABIs include arm64-v8a, armeabi-v7a, x86 and x86_64. SHA-256 of this exact APK is `d242bdca01d4ad8295a8ed8e9ad9e2315747f666e0ce8d4a21a96940272282d9`. Local rebuilds will use a different signing key.

## Engineering findings

The [Ktor CIO 3.6.3 source archive](https://repo.maven.apache.org/maven2/io/ktor/ktor-server-cio-jvm/3.6.3/ktor-server-cio-jvm-3.6.3-sources.jar) explicitly rejects HTTPS connectors. The lab uses NanoHTTPD 2.3.1 as an experimental alternative. Its selection for production remains open. The browser receives version notices over an authenticated event stream and retrieves authoritative values by HTTPS. With compression enabled, notices were delayed. Disabling compression resolved the failing change-notice assertion. A heartbeat watchdog masks stale views when the stream stalls. Compare behavior on a suspended PC before accepting it.

The lab stores synthetic records and replay receipts together in encrypted Room. A separate archive key protects the diagnostic export. A valid test sender is an opt-in local preference. Only exact lab-format matches can become suggestions. The service permits up to two separately invited tabs and has no internet hosting or cloud dependency. Temporary certificate provisioning requires USB debugging and a disposable Windows trust environment. Normal PC enrollment, service reliability and sustained use remain unproven.

## How to continue

Open the source archive at docs/phase0. Decisions.md holds the proposed defaults. Runbook.md covers device preparation, exact fixtures, Windows trust, recovery, cleanup and reruns. Device-Matrix.csv contains 81 pending scenarios. Record sanitized evidence for each applicable row. Keep this package separate from any real ledger. Reassess all six milestones before advancing to Phase 1 or publishing a commit.
