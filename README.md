# Mint

Mint is a personal finance manager planned for Android and Windows browsers. The phone will store the encrypted ledger and host PC Manager on a private network. Personal Neon synchronization is planned for a later, optional migration.

**Project status:** Planning and design. No application, release build or completed device tests yet.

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
