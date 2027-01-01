# Getting Started with Mint

**Version:** `0.7.0-alpha` (private distribution; device validation pending)

Mint is a local-first personal finance manager for Android with an optional phone-hosted PC Manager for Windows browsers on a private network. The phone stores the encrypted ledger using SQLCipher and Android Keystore. Personal Neon cloud synchronization (Phase C) is deliberately deferred and not present in this release.

> **Synthetic data notice:** Device acceptance testing is still pending. Keep separate verified copies of your existing financial records and use synthetic data until you complete your own [Physical Test Checklist](../qa/Physical-Test-Checklist.md) and [Backup & Recovery](Backup-Recovery.md) rehearsal.

## Build Variants

Mint builds two APK variants from the `mobile` module (both use application ID `dev.mint.mobile` and share the same encrypted ledger format):

| Variant | Build command | Capabilities |
|---|---|---|
| Offline (default) | `./gradlew :mobile:assembleDebug` | Fully offline Android ledger, no `INTERNET` permission, no bundled desktop assets |
| PC-enabled (experimental) | `./gradlew -PpcManager=true :mobile:assembleDebug` | Adds bundled React/Vite desktop assets, embedded HTTPS PC Manager, and optional on-demand HTTPS FX rate fetch |

Use `gradlew.bat` on Windows PowerShell. Prerequisites: JDK 21, Android SDK 36, Android Build Tools 35.0.0, and Node.js 24 with npm (run `npm ci --prefix desktop` first for the PC-enabled build).

Do not confuse `mobile/` (the production Mint application) with `app/` (Mint Lab, an isolated Phase 0 feasibility harness with a different package name).

## Private Signing & Installation

Mint is not distributed through Google Play. For private release builds, configure signing via environment variables (`MINT_KEYSTORE`, `MINT_KEY_ALIAS`, `MINT_STORE_PASSWORD`, `MINT_KEY_PASSWORD`) outside the repository—never commit keystores or passwords. See [Private release instructions](../phase7/Private-release.md) for key generation, `apksigner` verification, and upgrade/rollback rules.

## First Launch on Android

1. **Enable a secure device screen lock** (PIN, pattern, or password). Mint uses Android's screen lock credential prompt (`KeyguardManager`) to unlock the encrypted database.
2. **Unlock Mint.** No ledger data is shown before authentication. Manual use requests no SMS, notification, microphone, or network permissions.
3. **Create your first account.** Tap the central **+** button. On an empty ledger, **+** opens **New account**. Set the account name, type (`Cash`, `Bank`, `Wallet`, `Savings`, `Card`, or `Debt`), opening balance (BDT), and an **opening date** on or before your earliest planned transaction.
4. **Record your first transaction.** Tap **+** again to open the detailed entry form.

## Next Guides

- [Android Guide](Android-Guide.md) — Navigation, widgets, voice drafts, planning, and preferences
- [Transactions Guide](Transactions.md) — Category-first rows, splits, transfers, refunds, and revisions
- [PC Manager Guide](PC-Manager-Guide.md) — Pairing, keyboard workflows, and batch entry
- [SMS Automation](SMS-Automation.md) — Opt-in local message review and current limitations
- [Import & Export](Import-Export.md) — Staged history import and CSV/XLSX/HTML/PDF reports
- [Backup & Recovery](Backup-Recovery.md) — Encrypted backups, retention, and clean restore rehearsal
- [Troubleshooting](Troubleshooting.md) — Common errors and safe recovery steps
