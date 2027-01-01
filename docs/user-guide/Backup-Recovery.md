# Backup & Recovery Guide

Mint stores your ledger and receipt attachments encrypted on your Android phone. Only a verified `.mint` encrypted backup can fully restore Mint—CSV, Excel, and HTML/PDF reports are **not** backups.

> **Irreversible password warning:** Mint encrypts `.mint` backups with a strong password (10–256 characters) independent of your device key. **If you lose both your phone/device access and your backup password, the backup cannot be recovered.** Store the password separately from your phone and keep an independent backup copy outside app-private storage.

## Manual Encrypted Backup (Android)

1. Open **More → Encrypted backup**.
2. Choose a destination in local device storage or external USB storage.
3. Enter and repeat a passphrase of at least **10 characters**.
4. Tap **Export**. Mint packs the portable ledger and encrypted receipts, encrypts the `.mint` archive, decrypts and verifies it in memory, writes it to storage, and reads the saved bytes back to verify integrity.

## Automatic Scheduled & Change-Count Backups

1. Open **More → Automatic backups → Choose device or USB folder**.
2. Select a dedicated folder outside app-private storage (so backups survive uninstall).
3. Configure:
   - **Schedule:** `Daily` (1 day) or `Weekly` (7 days)
   - **Change threshold:** `1` to `10,000` ledger revisions (whichever triggers first)
   - **Retention:** `2` to `30` verified copies to keep
   - **Backup password:** 10–256 characters (protected on-device via Android Keystore for background worker use; still store your own copy separately!)
4. Tap **Enable and back up**.

Automatic backups run when the device is unlocked and the periodic worker checks roughly every 6 hours. Rotation only removes tracked files inside the configured folder after verifying the new copy. Disabling automatic backups keeps existing files intact.

## Paired Browser Backup Transfer (PC Manager)

1. Start an approved PC Manager session and open **Import history → Encrypted backup** in the browser.
2. On Android, open **More → PC Manager → Backup transfer** under the connected browser's label.
3. Authorize **one download** (entering a new backup password on the phone—never on the PC) or **one restore upload** within **60 seconds**.
4. For uploads, select the `.mint` file in the browser, then tap **Inspect received backup** on Android to verify the password and preview before confirming replacement. No browser button can confirm a restore.

## Staged Restore & Verification

1. Open **More → Restore backup** and select a `.mint` file.
2. Enter the backup password and tap **Preview**.
3. Mint decrypts and stages the backup without modifying your live ledger, showing:
   - File attachment count, schedule count, FX quote count
   - Entry and revision counts compared against your current ledger
   - Every account's reconstructed balance and total net worth
4. Review every figure. Cancelling leaves your current ledger completely untouched.
5. Check **Replace this device’s ledger and draft** and tap **Replace ledger**. Any active PC Manager session is closed automatically.

### What Does Not Transfer in a Backup
For security and device isolation, backups intentionally exclude:
- Android runtime permissions (`READ_SMS`, `RECEIVE_SMS`, notifications, microphone)
- Device-local Android Keystore keys and automatic backup folder grants
- PC Manager HTTPS identities and browser session trust
- SMS scan cursors; saved SMS sources are restored in **Off** mode so you can review and re-enable them deliberately.

## Ledger & File Integrity Check

Run **More → Ledger and file integrity** at any time to verify the encrypted database snapshot, reconstruct and compare every account balance, and decrypt-check every linked receipt attachment.

See also: [Recovery rehearsal notes](../phase7/Recovery.md) · [Troubleshooting](Troubleshooting.md) · [Physical Test Checklist](../qa/Physical-Test-Checklist.md)
