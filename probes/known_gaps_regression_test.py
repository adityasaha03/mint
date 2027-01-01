"""Isolated regression checks for known baseline UX/productivity gaps on main (c5f3086).

These tests intentionally reproduce documented gaps that are either targeted by upcoming
tracks (G1 desktop UI, G2 desktop productivity, G5 report presentation) or require
backend/primary-agent coordination (e.g., AT18 desktop receipt attachment upload).

Run explicitly to verify defect reproduction or confirm fixes on feature branches:
    python probes/known_gaps_regression_test.py

Exit code 0 means all checks passed (expected on branches where gaps are fixed);
exit code 1 lists the still-open baseline gaps.
"""

from __future__ import annotations

import secrets
import sys
from pathlib import Path

from playwright.sync_api import expect, sync_playwright

# Reuse deterministic loopback harness from desktop_ui_regression_test.py
sys.path.insert(0, str(Path(__file__).resolve().parent))
from desktop_ui_regression_test import DIST, LoopbackServer, SyntheticLedger, find_chromium


def main() -> None:
    if not (DIST / "index.html").is_file():
        print("Build desktop first: npm run build --prefix desktop", file=sys.stderr)
        sys.exit(2)

    ledger = SyntheticLedger()
    server = LoopbackServer(ledger)
    url = server.start()
    chromium_path = find_chromium()
    failures: list[str] = []

    try:
        with sync_playwright() as pw:
            kwargs = {"args": ["--disable-background-networking", "--no-proxy-server"]}
            if chromium_path:
                kwargs["executable_path"] = chromium_path
            browser = pw.chromium.launch(**kwargs)
            page = browser.new_page(viewport={"width": 1440, "height": 900})
            page.set_default_timeout(8000)
            page.on("dialog", lambda d: d.accept())
            btn = lambda name: page.get_by_role("button", name=name, exact=True)

            page.goto(url)
            page.get_by_label("Invitation code").fill(ledger.invite_code)
            btn("Request access").click()
            ledger.approved_token = "sess-" + secrets.token_hex(8)
            expect(page.get_by_text("Chicken biryani")).to_be_visible()

            # Gap 1 (Target: G1): Closing editor via Esc restores focus to originating row/button
            try:
                origin = page.locator("tbody button.row", has_text="Food")
                origin.click()
                expect(page.get_by_role("heading", name="Edit transaction")).to_be_visible()
                page.keyboard.press("Escape")
                expect(origin).to_be_focused(timeout=2000)
            except AssertionError:
                failures.append(
                    "GAP-G1-FOCUS: Pressing Esc to close the transaction editor does not restore focus to the originating row button."
                )

            # Gap 2 (Target: G2): Batch entry highlights invalid fields with aria-invalid="true"
            try:
                btn("Batch entry").click()
                page.get_by_label("Paste rows").fill("2026-12-31\tExpense\tCash\t\t100\tMissing cat")
                btn("Preview rows").click()
                invalid_select = page.locator("tbody tr:nth-child(1) td:nth-child(5) select")
                assert invalid_select.get_attribute("aria-invalid") == "true"
            except AssertionError:
                failures.append(
                    "GAP-G2-BATCH-INVALID: Invalid batch cell (missing category) is not marked with aria-invalid='true'."
                )

            # Gap 3 (Target: G2): Transactions table provides sortable Date/Amount headers with aria-sort
            try:
                btn("Transactions").click()
                sortable = page.locator("table.ledger thead th[aria-sort]")
                assert sortable.count() >= 1
            except AssertionError:
                failures.append(
                    "GAP-G2-SORT: Transactions table headers lack sortable controls and aria-sort indicators."
                )

            # Gap 4 (Out-of-scope / Primary agent: AT18): Desktop receipt attachment upload control
            try:
                btn("New transaction").click()
                file_inputs = page.locator(".panel input[type='file']")
                assert file_inputs.count() >= 1
            except AssertionError:
                failures.append(
                    "GAP-PRIMARY-AT18: Desktop New transaction panel has no receipt attachment upload endpoint/input (documented in docs/phase7/Status.md as requiring primary backend support)."
                )

            browser.close()
    finally:
        server.stop()

    if failures:
        print(f"REPRODUCED {len(failures)} known baseline gap(s):")
        for f in failures:
            print("  -", f)
        sys.exit(1)
    print("PASS: All tracked baseline gaps are resolved!")


if __name__ == "__main__":
    main()
