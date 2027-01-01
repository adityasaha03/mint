# Personalization Persistence Interface Proposal (G4)

This document records the persistence interfaces required from the primary development agent before wiring currently isolated personalization controls into Mint's production UI. Per assignment scope boundaries, no production ledger data models, Room schemas, or Bridge API contracts were modified by G4, and no nonfunctional controls are exposed in production screens.

## 1. Currently Supported & Wired in Production

Already persisted in `dev.mint.ledger.Book` and `dev.mint.ledger.DisplayOptions`:
- `Book.theme`: `"System" | "Light" | "Dark"`
- `DisplayOptions.compact`, `mask`, `clock12`, `fixed`, `firstDay`, `start`, `defaultAccount`, `type`, `dateStyle`, `highlights`, `monthly`

`Preferences.kt` wires these backed controls with live Light/Dark transaction row previews (`ThemePreviewRow`) and a read-only summary of registered launcher shortcuts and the privacy-safe widget (`ShortcutSummaryPanel`).

## 2. Isolated Reusable Components Pending Persistence

The following components are built, type-checked / statically reviewed, and kept isolated until the primary agent adds durable storage:

| Capability | Ready component(s) | Required persistence fields |
|---|---|---|
| Account icons | `desktop/src/personalization/icons.tsx` (`IconPicker`, `ACCOUNT_ICONS`), `mobile/.../PersonalizationComponents.kt` (`IconPickerSection`, `MintIconCatalog.accountIcons`) | Optional `icon: String = ""` on `Account` (ledger + bridge DTO) |
| Category icons | `IconPicker` (`CATEGORY_ICONS`), `IconPickerSection` (`MintIconCatalog.categoryIcons`) | Optional `icon: String = ""` on `Category` (ledger + bridge DTO) |
| Subscription icons | `IconPicker` (`SUBSCRIPTION_ICONS`), `IconPickerSection` (`MintIconCatalog.subscriptionIcons`) | Optional `icon: String = ""` on `Rule` (ledger + bridge DTO) |
| Accent palette override | `desktop/src/personalization/colors.tsx` (`AccentColorPicker`, `ACCENT_PRESETS`, `isPresetReadable`), `PersonalizationComponents.kt` (`AccentColorPicker`) | Optional `accent: String = "mint"` on `DisplayOptions` (restricted to WCAG-verified preset IDs; default `"mint"`) |
| Optional financial color coding | `TransactionColorPreview` (`colorCodedAmounts`) | Optional `colorAmounts: Boolean = false` on `DisplayOptions` (default minimal M01 monochrome) |
| Widget appearance backing | `WidgetAppearanceControl` (`PersonalizationComponents.kt`) | Device-local `SharedPreferences` / DataStore key `widget_theme` read by `MintWidget.onUpdate` without exposing any financial values |
| Custom launcher shortcuts | `ShortcutSummaryPanel` (`PersonalizationComponents.kt`) | Device-local preference + Android `ShortcutManager` dynamic shortcut registration |

## 3. Design & Privacy Invariants

1. **Mint Default**: `"mint"` accent and minimal monochrome amounts remain the default in both light and dark modes, with a one-tap `Restore Mint defaults` control.
2. **No Financial Impact**: Changing visual preferences never alters accounting treatment, balances, or reports.
3. **No Remote or Proprietary Assets**: All icons come strictly from bundled `lucide-react` (desktop) and `material-icons-core` (Android).
4. **Widget Privacy**: `MintWidget` continues to display zero financial data even when unlocked.
