# Mint 0.6.0 · Currencies, statistics and reports

## Recording money

Mint keeps the book in BDT. Under **More → Currencies**, use Rates to set the report currency or add a quote. Enter BDT per one unit of the currency and its effective date. Custom codes use 3–8 uppercase letters and 0–6 decimal places. Precision is fixed once defined. Mint uses the latest applicable dated quote, with the last saved quote winning on the same date.

To record a USD purchase paid from a BDT wallet, open **Currencies → Transaction**, select the wallet and USD, enter the original amount and check the conversion. A USD 10 purchase at 120 stays booked at ৳1,200 after a new rate of 130. A current valuation uses the newer quote. A different reporting currency can change translated totals. An absent conversion is marked **Missing FX** and prevents a complete total.

Use Accounts in Currencies to assign a unit to an unused account with zero opening balance. Fund it with a transfer. Check both sides and any fee before confirming. Fees are in source units and count toward spending. Principal is excluded from spending. Conversion rounds half to even, and transfers between like units preserve the exact original principal. Recreate a currency posting to change its amounts. Use the dedicated currency form for foreign movements. Ordinary recurring, loan, installment and card workflows remain BDT-based.

Manual rates work offline. The PC-enabled Android build can also fetch a quote on demand from a user-supplied HTTPS endpoint. Use a trusted BDT-base feed returning a rates object, for example `{"base":"BDT","rates":{"USD":0.008}}`. This means ৳125 per USD. Inspect the result and date before saving. The provider sees the request and network address. Keep private financial information out of the URL. The offline build has no Internet permission.

## Comparing periods

Android and PC Manager use the same ledger calculation. Choose a month, then select a bar, category, merchant or day to inspect the rows. Use the table for exact values. Filter by account, tag or text. Amount filters use BDT. Annual mode summarizes the calendar year. The trend shows six months ending in the selected month.

- A partial period, a single day or an unavailable baseline can suppress the comparison. Zero income makes the savings percentage unavailable.
- Refunds reduce expenses in the refund period. Split refunds follow the original allocation. A statement shows signed account movements, so its total can differ from spending.
- The report includes opening and closing balances and financial context. Net worth is book value. Goals, budgets, debts and scheduled amounts provide context beyond the selected rows. The 30-day forecast starts today and skips paused, cancelled, skipped and matched payments. It does not create transactions.

## Exporting safely

Check the period, scope, count and total before saving. Reports can include notes, references and broader financial context even after filtering. Review the whole file before sharing. Only a Mint backup can restore the ledger.

- CSV and Excel are intended for spreadsheets. Formula-like CSV text is escaped. XLSX text is stored as strings.
- HTML opens locally. Use Print or Save as PDF for a printable copy. The system or browser manages the final PDF and cancellation.
- With a 10–256 character password, the download is an encrypted HTML file. Open it locally in a desktop browser to unlock the selected file. The extracted copy and printed PDF are unencrypted. Protect or remove them separately.
- Android verifies saved bytes and attempts to delete a failed output. Check the selected destination if a document provider refuses deletion. A failed export leaves the ledger intact.

## Verification

Run from the repository root with the toolchain in the [README](../../README.md) and the [PC Manager prerequisites](../phase2/PC-Manager.md).

```sh
(cd desktop && npm ci && npm run build)
./gradlew :ledger:test :bridge:test :bridge:hostClasspath :app:testDebugUnitTest
python probes/reports_test.py
LAB_CP="$(cat bridge/build/host.cp)" python probes/desktop_test.py
python probes/mobile_storage_test.py
python probes/ledger_test.py
```

The file probe needs Python openpyxl, Playwright, Chromium and pdftotext. Set CHROMIUM to the executable path. The desktop probe uses a temporary test profile and synthetic ledger. For AT14 and AT21, November is ৳25,000 and December is ৳21,500 (−14%). Food should show ৳5,375 in both the selected ledger and download. Check that changing the month or clearing the filter refreshes both.

### Device checks pending

Use a separate test device or emulator with synthetic records. A different debug signing certificate prevents an in-place upgrade. Keep any existing installation and data intact.

1. Repeat AT14 and AT21 on Android and a paired Windows browser. Compare totals, chart selection, screen reader labels and the exported rows in light and dark modes.
2. Book the USD example, refresh the rate, remove connectivity and compare book value with current valuation. Try a missing quote and an invalid response from a test feed.
3. Cancel the save picker, simulate insufficient space and verify no partial document remains. Repeat with a large export and a provider that cannot read back a saved file.
4. Review Android print preview, printed Bengali text, taka signs, long notes, page breaks and wide values. Check both spreadsheet formats in the intended desktop application.
