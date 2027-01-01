# Mint

Mint is a personal finance manager for Android and Windows browsers. The phone stores the encrypted ledger and can host an experimental PC Manager on a private network. Personal Neon synchronization is planned for a later, optional migration.

**Android and PC Manager · 0.7.0-alpha.** Device validation is pending. Use synthetic data and keep a separate copy of any existing records.

- [Phase 7 progress and remaining checks](docs/phase7/Status.md)
- [Importing history](docs/phase7/Import.md) · [Recovery rehearsal](docs/phase7/Recovery.md)
- [Private signing, USB pairing setup and rollback](docs/phase7/Private-release.md)
- [Currencies, statistics and reports](docs/phase6/Reports.md)
- [SMS suggestions, supported formats and privacy](docs/phase5/Suggestions.md)
- [Budgets, savings goals, loans and shared bills](docs/phase4/Planning.md)
- [Original offline build report](docs/phase1/Mint-Alpha-Report.md)
- [Device checks and private signing](docs/phase1/Device-checks.md)
- [PC Manager build, pairing and verification](docs/phase2/PC-Manager.md) · optional private network debug build
- [Subscriptions, recurring payments, installments and interest](docs/phase3/Automation.md)
- [Card statements, shared limits and payment history](docs/phase3/Cards.md)
- [Isolated Phase 0 lab](docs/phase0/Runbook.md)

Build with JDK 21, Android SDK 36 and Build Tools 35.0.0. Run `./gradlew :ledger:test :mobile:assembleDebug :mobile:lintDebug` or use `gradlew.bat` on Windows. The offline application is in `mobile`. The separate `app` module builds Mint Lab, a synthetic test harness.

## Planning documents

- [Product requirements v1.4](PRD.md) covers 29 modules, the accounting rules, approved screens and 27 acceptance scenarios.
- [Implementation plan v1.0](Implementation_Plan.md) breaks Phases 0–7 and the later cloud transition into 40 milestones with tests and acceptance criteria.
- [Phase 0](Implementation_Plan.md#phase-0) covers feasibility on the intended Android device, installation route and Windows browser.

## Design references

| Area | Review | Design files |
|---|---|---|
| Visual system | [Light and dark palettes](docs/design/Mint-Palette.png) | [Minimal styling rules](PRD.md#mint-color-palette) |
| Android | [Transactions, entry and accounts](docs/design/Mint-Minimal.png) · [Statistics, calendar and More](docs/design/Mint-Minimal-Views.png) | [Six screens in both themes](docs/design/Mint-Minimal-Full.zip) |
| PC Manager | [Review all 20 pages](docs/design/Mint-PC-Manager.pdf) · [Light](docs/design/Mint-PC-Manager-Light.png) · [Dark](docs/design/Mint-PC-Manager-Dark.png) | [PNG and SVG files](docs/design/Mint-PC-Manager.zip) |

The mockups use illustrative data. Keep real statements, SMS, financial backups, credentials and signing keys out of this public repository.
