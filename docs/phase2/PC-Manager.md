# Mint PC Manager · experimental Android build

The default mobile build stays offline. The optional PC build embeds React, TypeScript and Vite assets, the Kotlin ledger API and a phone-started HTTPS service. The separate lab APK is still only a diagnostic harness. Use synthetic records on an isolated, trusted test LAN. The embedded server has not passed device or production security review.

## Build

Use JDK 21, Android SDK 36, Build Tools 35.0.0 and Node 24 with npm. From the repository root, run the following. Windows users can substitute gradlew.bat for ./gradlew.

```sh
npm ci --prefix desktop
./gradlew -PpcManager=true :mobile:assembleDebug :mobile:lintDebug :bridge:test :ledger:test
```

The APK appears at mobile/build/outputs/apk/debug/mobile-debug.apk. Omit -PpcManager=true for the offline variant. Both use dev.mint.mobile and the same local ledger. Keep a verified independent backup and verify the signing certificate before installing updates. No signing key is in this repository. A different signer cannot upgrade an existing installation directly.

## First-use experiment

1. Start with the PC-enabled APK in a disposable test profile. Set a device screen lock and open Mint. Create at least two accounts, choose appropriate opening dates and record some synthetic transactions.
2. For USB file setup without debugging, follow the [temporary identity guide](../phase7/Private-release.md#lan-test-identity-without-adb). For the ADB route, prepare an isolated Windows VM or test account, Python 3, OpenSSL and ADB. Connect the phone and Windows computer to private Wi-Fi. Use the phone's actual LAN IPv4 address and a USB-authorized device serial. Disconnect WAN while retaining the LAN.
3. In a private folder run `python probes/provision.py PHONE_IPV4 --device SERIAL --pc-manager` with the actual values. This writes a one-day password-protected identity to the private debug package and supplies a temporary root certificate, fingerprint and password. Keep these out of logs and version control. Without --device the script only verifies a test chain.
4. Follow the certificate verification and temporary **current-user** trust procedure in [the device runbook](../phase0/Runbook.md). Use only an isolated test environment. Never bypass browser certificate errors. An address change requires a new IP certificate. This manual provisioning step is temporary.
5. In Mint open More → PC Manager, allow the notification, enter the certificate password and start. Open the displayed HTTPS URL in the browser after verifying identity. Tap Invite, enter the eight digits within one minute and compare the six-character suffix on both screens before approving. Deny unknown requests. The browser receives no ledger before phone approval.
6. Keep the phone unlocked and its screen on. The service is intended to stop at screen off, loss of the selected network or 15 minutes. An idle browser expires after two minutes. Revoke individual clients in PC Manager, use End session in the browser or stop the entire service. Up to two active tabs can pair independently. Mint's explicit Lock action ends PC access. Switching apps may require unlocking the Android UI again.
7. Remove the exact test trust root, stop the service, remove the test identity with `adb shell run-as dev.mint.mobile rm files/lab.p12` and revoke USB debugging authorization. Do not retain an unused trusted root.

## Operation and recovery

- Ctrl+K focuses the month search, Ctrl+S saves, Ctrl+Enter saves and continues a new entry, and Escape closes the active panel. Select multiple expenses to preview account reassignment. CSV export is plaintext outside Mint. A spreadsheet export is not a full backup.
- Batch accepts a header or column order Date, Type, Account, Category, Amount, Note. Use YYYY-MM-DD and BDT. Imported rows are expenses or income. A missing category must be resolved or explicitly left out with Save valid only. The maximum is 200 rows and the commit body limit is 512 KiB.
- The phone validates each transaction and atomically commits a new revision. A stale sequence is rejected. An exact operation replay returns the previous outcome. On an ambiguous disconnect the open page keeps just the pending operation identifier for receipt lookup after re-pairing. Reloading the tab discards this identifier. Review the ledger before retrying. Reconnection never silently sends queued changes.
- The browser holds transient state in memory. Change notices use an authenticated event stream. The browser supports category splits and linked refunds. For [encrypted backup transfer](../phase7/Recovery.md), each upload or download needs separate phone approval. The phone handles restore confirmation. Individual attachments, raw messages, phone drafts and attachment keys remain on Android. Drafts in a revoked session are deliberately cleared.
- Windows trust, device network reachability, background lifecycle, energy use, production trust enrollment, remembered devices, desktop file transfers and full import/export parity are pending. Do not replace your current ledger.

## Linux verification

Build desktop assets with `npm run build --prefix desktop`. Run `./gradlew :bridge:hostClasspath`, then export LAB_CP from the contents of bridge/build/host.cp and CHROMIUM as the absolute browser executable. With Playwright, OpenSSL and NSS certutil installed run `python probes/desktop_test.py` from the repository root. The test starts the same Kotlin HTTPS server on loopback with a disposable in-memory repository. It uses a temporary trusted root and no certificate warning override. The test host accepts approval commands on stdin only. Neither the host fixture nor its synthetic data is included in the mobile APK.

## Check a pair of debug APKs

Copy each APK out of the common build output directory before changing build flags. Keep the desktop production files used for packaging in desktop/dist. From the repository root, run this command with Python 3 and the path to Android SDK Build Tools 35.0.0.

```sh
python probes/verify_apks.py offline.apk pc.apk --tools /path/to/sdk/build-tools/35.0.0 --previous older.apk
```

Omit the optional previous APK when no earlier build exists. The check runs locally without ADB. It verifies signatures, alignment, package identity, matching version and signer, Internet permission separation, the exact SMS permission set (read and receive starting at version code 8) the microphone permission for voice drafts starting at version code 10 and exact desktop asset contents. It also flags filenames associated with private keys. This is a packaging check and cannot establish trust in a new signer. Compare against a previously trusted artifact. A different signer can prevent upgrades across the entire device. Preserve the installed app and data if this check fails.
