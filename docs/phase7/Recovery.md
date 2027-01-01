# Recovery rehearsal

Use synthetic records until testing on your Android and Windows devices is complete. Keep one independently verified backup outside Mint and outside any folder managed by automatic retention. Uninstall removes private data, the device key and backup configuration. Losing the backup password prevents recovery.

## Automatic copies

In More → Automatic backups, choose a dedicated folder on device storage or USB. Set daily or weekly and a change threshold (1–10,000 ledger revisions). Either condition triggers work. The first run is queued immediately. Android may delay work. Checks also run on the existing periodic worker, approximately every six hours. Work waits for an accessible device key. If storage is unavailable, reconnect it and check the status. Store your password separately. A device-only Android Keystore key protects the copy of the password used by the worker.

Each copy includes encrypted attachments and is decrypted and compared in memory before saving. Mint checks the saved bytes before rotating older files. Keep 2–30 verified copies. Rotation only considers tracked files in the configured folder. If a provider changes a name or refuses deletion, inspect the folder manually. Disabling automation leaves the existing files in place. Re-enabling or switching folders starts a new retention history. Changing passwords does not change older backups.

## Paired browser

Start a trusted PC Manager session and open Import history → Encrypted backup. On Android under PC Manager, choose Backup transfer under the correct browser label. Authorize one download using a new backup password or one upload. Complete within 60 seconds. The browser never needs the password. A downloaded .mint file is sensitive and stays in your Downloads folder until you move or delete it.

For upload, select a .mint file on PC and then Inspect received backup on the phone before expiry. Verify the password, account balances, record count, attachments, schedules and quotes on the phone before replacing data. Cancelling the preview makes no ledger change. No desktop action can confirm replacement. Reconnect after restore. On restore, re-enable selected message sources and review trusted rules. Android permissions, device keys and browser trust are device-specific.

## Checks before relying on a backup

1. Make two copies. On a clean test device, preview one, cancel and compare the existing ledger. Try a wrong password and a damaged copy.
2. Restore the valid copy. Compare all balances, native units, files, linked refunds, due dates, paid occurrences, pending approvals and revisions. Reopen twice and confirm no duplicates.
3. Disconnect USB during an automatic save. Verify previous copies still open. Test revoked folder access, low space, lost device credentials and a locked phone.
4. Confirm revoked sessions cannot transfer files, that a second download requires approval, and that a rejected or expired upload leaves the ledger intact.
