# Mint Physical Device Testing Checklist

Host-side automated tests cannot verify Android hardware lifecycles, Keystore/biometric behavior, real SMS reception, Windows certificate trust, LAN networking, or human visual readability. Complete this checklist using **synthetic data only** on your actual Android phone and Windows PC before migrating real records.

Record for every run: **Phone model**, **Android OS / API level**, **APK variant & SHA-256**, **Windows version & browser**, **Network state**, and **Commit SHA**.

## 1. Installation, Signing & Offline Core (Android)

- [ ] Verify APK signature, alignment, permissions, and desktop assets with `python probes/verify_apks.py offline.apk pc.apk --tools <BUILD_TOOLS_35>`.
- [ ] Install **offline** APK on a disposable profile with secure screen lock enabled; confirm no `INTERNET` permission is requested.
- [ ] Enable Airplane Mode; launch Mint; cancel device credential prompt and confirm **no ledger data is exposed**.
- [ ] Unlock Mint; confirm manual entry requires **zero** SMS, notification, microphone, or storage-wide permissions (AT11).
- [ ] Lock phone, switch apps, rotate screen, and inspect recent-apps switcher: confirm `FLAG_SECURE` masks preview and app relocks on background.
- [ ] Enter a routine expense with preselected account and time from `+` to save confirmation (PRD usability target: under 5 seconds).

## 2. Core Ledger, Visual Polish & Accessibility (Android)

- [ ] **AT01:** Save `Food` `৳450` with note `Chicken biryani` and `Entertainment` `৳100` with whitespace-only note; verify category-first rows and **zero empty note placeholder** in both **Light** and **Dark** themes.
- [ ] **AT16:** Create Cash `৳2,000`, bKash `৳4,500`, DBBL `৳30,000`, City Bank `৳16,000`, Visa `−৳8,000` (net worth `৳44,500`). Switch **All / Assets / Liabilities** filters and confirm net worth stays `৳44,500`. Verify pre-opening-date entries are rejected.
- [ ] **AT13:** Switch Daily ↔ Calendar on 31 December, select an empty day, add a day memo, and test a six-row month (e.g., August 2026).
- [ ] **Large text & small screen:** Set Android display/font scale to 1.5x and 2.0x; verify all 4 tabs, `+` button, keypad keys, account cards, `More` sections, and amounts remain readable without overlapping or clipping.
- [ ] **TalkBack:** Traverse Transactions, Add transaction keypad (`Divide`, `Multiply`, `Subtract`, `Add`, `Backspace`), Calendar dates, Accounts, and Statistics bars with TalkBack enabled.
- [ ] **Bengali & Taka:** Enter Bengali notes/categories and large BDT values (e.g., `৳99,99,99,999.99`) and confirm clean rendering without truncation.

## 3. Automation, Planning, Widgets & Voice (Android)

- [ ] **AT04:** Record a `৳60,000` Visa purchase, start a 12-month installment plan with `৳12,000` down, pay an installment, record a partial refund, and confirm no duplicate spending.
- [ ] **AT05:** Seed recurring schedules (automatic, review, paused), move/reboot device, run recovery, and confirm zero duplicate postings.
- [ ] **AT06 & AT07:** Rehearse capped budget rollover after backdated expense and a 4-way `৳2,000` shared bill with partial repayment and write-off.
- [ ] **Reminders & quiet hours:** Enable private Android notifications; verify grouped notification hides all amounts/names on lock screen and opens to Reminders after unlock; verify denial leaves in-app reminders functional.
- [ ] **Launcher widget & shortcuts:** Add the Mint `RemoteViews` widget on light and dark wallpapers; verify **zero balances** appear even when unlocked and all 6 launcher tiles route through Mint's unlock check. Test app-icon long-press shortcuts.
- [ ] **Voice draft (Android 12+):** Deny `RECORD_AUDIO` and confirm typed drafts still work; grant permission and test local on-device dictation into the normal editor.

## 4. SMS & Notification Intake (Android — P0-01)

- [ ] With all SMS permissions denied, verify **Test & add** (pasted + shared text) works locally.
- [ ] Privately test `RECEIVE_SMS` and `READ_SMS` with redacted representative samples (valid alert, duplicate, OTP, marketing, unknown format) across foreground, background, locked screen, battery optimization, and reboot (AT03, AT08).
- [ ] Verify OTP and marketing alerts create zero records and are not retained; verify reported-vs-ledger balance discrepancy flags for review without auto-adjusting balance.

## 5. PC Manager & Windows Browser (P0-02, P0-03, P0-05)

- [ ] Disconnect public internet (WAN off), keep phone & Windows PC on private LAN.
- [ ] Generate temporary identity with `probes/provision.py`, import `mint-phone.p12` on Android via USB, compare full SHA-256, and trust temporary root in an **isolated Windows current-user test profile** (never bypass TLS warnings).
- [ ] **AT25:** Test expired code, cancelled pairing, denied pairing, and delayed approval rejection before completing a valid pairing.
- [ ] **AT02, AT09, AT17–AT20, AT22–AT24, AT26:**
  - Edit a prior-month transaction on PC (`Ctrl+S`), confirm balances match on phone and PC.
  - Pair two browser tabs and race concurrent edits on the same record; verify stale-revision conflict preserves draft.
  - Run 5-row batch paste with missing category in row 3; verify preview writes nothing, explicit 4-row save leaves row 3 editable, fixing row 3 saves 5 total.
  - Test SMS review simultaneous confirmation on Android while open in browser (AT24); inspect DevTools Network tab to verify zero raw SMS text and zero external network requests.
  - Lock phone / turn off screen during active session; verify PC immediately hides ledger (D10) and revoked tab cannot recover data via browser Back.
- [ ] **AT27 & Responsive/Zoom:** Inspect all desktop views in both Light and Dark themes in Windows Edge/Chrome at `1920×1080`, `1440×900`, `1366×768`, `1280×720`, `1024×768` and browser zoom `100%`, `125%`, `150%`, `200%` while editing a draft.
- [ ] Remove the temporary Windows trust root and delete the temporary `.p12` identity after testing.

## 6. Reports, Import, Backup, Upgrade & Rollback (AT10, AT14, AT21)

- [ ] **AT14 & AT21:** Compare December `৳21,500` vs November `৳25,000` (`−14%`), drill down to `Food` (`৳5,375`), export CSV, XLSX, HTML, password-protected HTML, and print PDF on both Android and Windows. Open CSV/XLSX in Microsoft Excel and verify formula-like strings (`=1+1`) do not execute and Bengali/taka render cleanly.
- [ ] Rehearse staged history import with [sample-import.csv](../user-guide/examples/sample-import.csv) and with your own redacted real Money Manager / Shonchoy exports (document any unmapped columns).
- [ ] **AT10:** Create manual + automatic `.mint` encrypted backups (including receipt attachments, FX quotes, and schedules), test wrong password & truncated file rejection, then restore cleanly onto a second device or clean profile and verify every balance, attachment, and occurrence count matches without replaying past schedules.
- [ ] Rehearse an in-place signed APK upgrade with the same owner keystore and confirm rollback via pre-upgrade backup on an isolated device.
