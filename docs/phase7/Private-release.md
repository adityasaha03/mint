# Private installation and upgrade rehearsal

These instructions cover a private candidate. Keep your existing tracker and backups. The browser service needs a device security review, a real Windows trust check and offline LAN testing before relying on it. No cloud service is required.

## Owner signing

Use a private directory outside the repository. Keep the same owner key for every upgrade. Record its certificate fingerprint offline, protect its password separately and keep a second secure copy. Generate the key once with a JDK, for example on Windows PowerShell.

```powershell
keytool -genkeypair -keystore "$HOME\mint-owner.p12" -storetype PKCS12 -alias mint -keyalg RSA -keysize 3072 -validity 10000
```

Set the process variables MINT_KEYSTORE (absolute path), MINT_KEY_ALIAS, MINT_STORE_PASSWORD and MINT_KEY_PASSWORD using your local secret manager. PKCS12 normally uses the same password for both. Do not commit secrets, pass passwords as command arguments or paste them into support messages. Without the variables the release output is unsigned. Build either variant, copying each result out before switching.

```powershell
npm ci --prefix desktop
.\gradlew.bat --no-daemon -PpcManager=true :mobile:assembleRelease
.\gradlew.bat --no-daemon :mobile:assembleRelease
```

Use SDK Build Tools apksigner verify --print-certs on the intended file and prior APK. Verify the package name, version code and certificate. Back up before updating. If the certificate differs, Android will reject an in-place update. Preserve the existing installation until a separate-device restore has been verified. A release key differs from a debug key. Do not uninstall your only copy of the ledger to resolve a mismatch.

## LAN test identity without ADB

The PC-enabled build accepts a temporary password-protected HTTPS identity from local storage. This is separate from APK signing. Use an isolated Windows test account and a private, trusted Wi-Fi network. From the repository, use Python and OpenSSL with the phone's current private IPv4 address and a fresh private directory. For example,

```powershell
python probes/provision.py 192.168.1.21 --private-folder "$HOME\mint-test-identity"
```

Keep the terminal private. The script generates a one-day server identity and disposable authority. Copy only mint-phone.p12 to the phone over USB. Open More → PC Manager → Import encrypted HTTPS identity. After unlocking, compare the entire file SHA-256 with the computer output, enter the identity password on the phone and install. Remove temporary transfer copies after verification. A changed IP or expiry requires a new identity. A phone with an unsupported PKCS12 provider may fail to open the file.

Follow the [isolated current-user certificate verification and removal procedure](../phase0/Runbook.md) for mint-lab-root.cer. Check both fingerprints independently. Never bypass a browser certificate error. Pair through the invitation and phone approval as in [PC Manager](../phase2/PC-Manager.md). Revoke the session and remove the exact temporary trust root after testing. Persistent enrollment is still pending.

## Upgrade and rollback

Test with synthetic data on two devices. Preserve a verified pre-upgrade backup, prior signed installer and signing fingerprint. Record account balances, original currencies, revisions, due occurrences, attachments and selected reports. Install the new build, verify all counts, reopen twice and exercise offline entry. Confirm backup restoration on the second device before switching. An older APK may reject a newer schema, including compressed large histories. Roll back using the matching older backup on an isolated installation. Preserve newer edits separately and reconcile them before resuming writes. Do not force a downgrade over live data.
