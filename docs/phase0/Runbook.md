# Mint Lab device runbook

Use only a disposable test dataset, test senders, a secure screen lock and an isolated private network. The package is dev.mint.probe. It is debug-signed and contains diagnostic controls. It cannot migrate or manage actual finances. No external account, Neon connection or Google Play distribution is needed. Do not send device logs, keys, SMS, names, IPs, phone numbers or unredacted screenshots to GitHub.

## Reproduce the build

Use JDK 21, Android SDK Platform 36, Build Tools 35.0.0 and a compatible Android Studio or the included Gradle 8.13 wrapper. Set ANDROID_HOME. On Windows run the following from the extracted project root.

```powershell
.\gradlew.bat clean assembleDebug testDebugUnitTest lintDebug
```

The build produces `app/build/outputs/apk/debug/app-debug.apk`. Install by the actual intended private route and record it. A successful ADB install alone does not qualify a different installer. Do not force-grant restricted permissions. A local rebuild normally uses a different debug signer from the supplied APK. Use the same local key for any upgrade experiment. Do not uninstall anything that contains needed data.

For Linux host checks install Python 3.12, sqlcipher3-binary 0.6.0, Playwright 1.62.0, Chromium, NSS certutil and OpenSSL. Set GRADLE_HOME to the unzipped Gradle 8.13 folder, CHROMIUM to the browser executable and NANO_JAR to the resolved nanohttpd-2.3.1.jar. Run `bash probes/host.sh` and `python probes/measure.py`. The intentionally wrong key should produce SQLCipher diagnostics followed by a passing assertion. The browser test trusts an ephemeral root only in its temporary Linux profile. Use no certificate-warning overrides.

## 1. Check the phone first

1. Open Mint Lab with SMS permissions denied. Tap **Read encrypted demo**. A new database should show revision 0 and 100 minor units. Enter 45050 and save, read again and verify revision 1. Repeat after process restart. If blocked, record the exception class and stop that path.
2. Enter one controlled sender exactly as Android reports it, including any country prefix. Tap **Select test sender**. Clear and select a blank value to disable. The selection is stored as a local preference. Never use a personal bank or real account message.
3. Test **RECEIVE_SMS** alone and **READ_SMS** alone, then both and neither. Use Android settings to confirm actual grants and record any grouped permission behavior. Incoming alerts require reception access. **Recover from selected inbox** requires history access. Use a fresh reference for each successful case and the same reference for replay. Count proposals via **Read encrypted demo** before manually recovering.
4. Send the fixtures below to the test handset from a controlled test sender. On a separate emulator an example is `adb emu sms send 5550100 "PAY BDT 450.50 REF LAB01"`. An emulator cannot replace the physical run. Share the same synthetic text via Android's text share sheet to Mint Lab and explicitly tap review. Sharing requires no inbox grant and cannot authenticate the original sender.
5. Tap **Schedule one lab event in 60 seconds** once per run. Android may delay the inexact alarm. Record when it actually fires. Read counts before recovery. After unlocking tap **Recover due event** twice. Exactly one new occurrence should exist. Only one pending occurrence is supported. Reboot recovery is manual in this lab.

| Input | Expected |
|---|---|
| Selected sender, PAY BDT 450.50 REF LAB01 | One proposal for 45050 minor units, zero demo balance change |
| Same reference, PAY BDT ৪৫০.৫০ REF LAB01 | Same proposal count |
| Same reference with a different amount | Conflict, no overwrite |
| Other sender with a new valid reference | No automatic proposal |
| PAY BDT unknown or PAY BDT 0 REF LAB02 | Unsupported or review, no posted entry |
| PAY BDT 450 REF LAB03 OTP 123456 | Ignore completely |

Repeat across every state in the CSV. Before first unlock there is no direct-boot receiver. Locked broadcasts are deliberately skipped. A permitted rescan can recover matching messages that remain in the inbox. Without history or explicit sharing, missed messages may be unrecoverable. Disable SMS permissions after testing.

## 2. Windows HTTPS test

1. Use an isolated Windows test VM or disposable Windows account on the same private Wi-Fi as the phone. Disconnect public internet, keep the LAN up and confirm client isolation is disabled. Prepare Python, OpenSSL and Android platform tools beforehand. Use an authorized USB debugging connection for lab identity provisioning only. Record the phone's private Wi-Fi IPv4 address and ADB serial locally.
2. From a private working folder run `python probes/provision.py PHONE_IPV4 --device SERIAL`, substituting actual values. This creates a one-day test certificate with the phone IP, copies the password-protected identity to the debug package and prints a temporary password and public root fingerprint. Without --device it only verifies a disposable chain. Do not log the password. If USB or debug access is unavailable, record this provisioning dependency as blocked.
3. Verify the public file with `Get-FileHash .\mint-lab-root.cer -Algorithm SHA256`. Only if it matches, import that single certificate into the **current user's** Trusted Root Certification Authorities in the disposable environment. Never install the lab root machine-wide. Record the thumbprint for cleanup. Reject mismatches, expired certificates and browser warnings. This is a feasibility procedure. The eventual PC experience still needs usable trust enrollment.
4. Allow notifications, type the password in Mint Lab and tap **Start on private Wi-Fi**, then **Check PC status**. Check the persistent indicator. Open the exact displayed HTTPS address in Edge. Confirm the certificate and inspect Network for local assets only. Record elapsed start time and memory via `adb shell dumpsys meminfo dev.mint.probe`. Network state permissions support network detection and the connected-device service experiment. Android LAN restrictions and device policy must be recorded separately.
5. Try an incorrect code and a code older than 60 seconds. Then issue a fresh invitation on the phone for each tab. Use two tabs at most. Both should show the same revision and amount as **Read encrypted demo**. Save on one tab and verify the other sees a change. Each tab should retain its own unsaved correction on conflict. Refresh before applying an intentional replacement.
6. Read the same revision on the phone and both tabs. Submit three different amounts as close together as possible. Exactly one wins. Check revision +1 and matching amounts after refresh. Disconnect just after submitting a write. Never assume success. Reconnect, pair and check the stored value before retry. The lab API can replay an identical operation ID. The tab deliberately forgets its identity on lock. Durable client recovery after a lost acknowledgment still requires further validation.
7. Repeat with the Home button, task dismissal, screen off, lock, Wi-Fi change, lost Wi-Fi, battery saver, reboot, explicit stop and **Revoke both tabs**. The lab targets a two-minute idle cutoff, 15-minute maximum service time and immediate server denial on lock. Notice traffic must not extend idle time. Expect the browser to mask a dropped stream within roughly five seconds while active. Check suspended tabs after resuming. Revoke must leave the static pairing page usable. Stop must close the listener. A changed IP requires a new certificate and a fresh invitation.
8. Compare ten minutes of idle unlocked screen with ten minutes of backgrounded PC service at fixed brightness, Wi-Fi and power settings. Record starting and ending charge counters, elapsed time, OS restrictions and thermal state. Repeat three times with USB power disconnected. Record blocked if the device cannot expose a meaningful measurement.
9. Stop the service. Remove the temporary root by its exact thumbprint in the same current-user store, discard the VM or test profile and delete the public certificate file. Remove the test identity with `adb shell run-as dev.mint.probe rm files/lab.p12`. Revoke USB debugging authorization when finished.

## 3. Independent recovery

Close PC sessions and record demo amount, revision, due count and proposals. Use **Export encrypted demo once**. Record the displayed recovery key separately before leaving the app. Export is capped at 1 MiB and 10,000 diagnostic rows. It excludes SMS bodies, sender preference, alarm state, platform credentials, device key and browser sessions.

Use Windows **cmd.exe** for binary redirection. Replace SOURCE and DEST with serials of two authorized lab devices or separate installations. The destination must be fresh with no edits. Launch both apps and read the demo first.

```bat
adb -s SOURCE exec-out run-as dev.mint.probe cat files/lab.bin > lab.bin
adb -s DEST shell run-as dev.mint.probe mkdir -p files
adb -s DEST exec-in run-as dev.mint.probe dd of=files/lab.bin < lab.bin
```

Try a wrong recovery key first. Confirm the destination remains unchanged. Use the correct key and **Restore into empty demo**. Verify the recorded counts, amount and revision, restart and compare again. Exercise a truncated copy separately on an empty destination. Check denied key access and changes in biometric enrollment only on an authorized disposable device. Never remove a primary device's screen lock for this experiment. Encrypted data must remain inaccessible if key access fails.

## 4. Evidence and decision

Make a separate copy of the CSV per device and state. Record observations before and after manual recovery. Keep evidence sanitized. A blocked capability remains blocked until the relevant path passes. Attach the owner's agreed performance targets, OS support and financial policy choices to the phase review. Only after all milestones pass should the phase be pushed.
