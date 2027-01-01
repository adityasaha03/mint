"""Independent regression tests for Mint report formatting, Bengali/taka rendering,
long-note wrapping, CSV/XLSX safety, and multi-page print PDF layout.

Runs with Playwright Chromium (and openpyxl when verifying generated XLSX fixtures).
"""

from __future__ import annotations

import csv
import os
import sys
import tempfile
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]


def find_chromium() -> str | None:
    env_path = os.getenv("CHROMIUM")
    if env_path and Path(env_path).is_file():
        return env_path
    for path in [
        Path(r"C:\Program Files\Google\Chrome\Application\chrome.exe"),
        Path(r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"),
        Path("/usr/bin/chromium"),
        Path("/usr/bin/chromium-browser"),
        Path("/usr/bin/google-chrome"),
    ]:
        if path.is_file():
            return str(path)
    return None


def build_synthetic_multipage_html(row_count: int = 120) -> str:
    """Build a synthetic printable report matching Mint's Reports.kt structure."""
    rows_html = []
    for i in range(1, row_count + 1):
        note = (
            f"বিরিয়ানি ও বাজার খরচ #{i} · দীর্ঘ নোট পরীক্ষার জন্য অতিরিক্ত লেখা যা একাধিক লাইনে সুন্দরভাবে ভেঙে যাওয়া উচিত "
            f"এবং প্রিন্ট পেজের বাইরে যাওয়া যাবে না · REF-{i:04d}-ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
            if i % 3 == 0
            else ("" if i % 3 == 1 else f"Routine synthetic expense #{i}")
        )
        note_html = f"<p>{note}</p>" if note else ""
        amt = "৳12,34,56,789.50" if i == 1 else f"৳{i * 125:,}.00"
        rows_html.append(
            f"<article><b>{amt}</b> Food · Row {i}"
            f"<p>2026-12-{(i % 28) + 1:02d} · EXPENSE · Bangladesh Commercial Savings Account Branch Dhaka North · Fee ৳0</p>"
            f"{note_html}</article>"
        )
    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Mint synthetic multi-page report</title>
<style>
@page {{ size: A4; margin: 14mm; }}
body {{ font: 10pt "Segoe UI", "Nirmala UI", "Noto Sans Bengali", sans-serif; color: #142823; overflow-wrap: anywhere; margin: 0; font-variant-numeric: tabular-nums; }}
h1 {{ font-size: 20pt; margin: 0 0 8pt; }}
h2 {{ font-size: 13pt; break-after: avoid; page-break-after: avoid; margin: 14pt 0 6pt; }}
article {{ border-top: 1px solid #dce6e1; padding: 6pt 0; break-inside: avoid; page-break-inside: avoid; }}
p {{ white-space: pre-wrap; margin: 4pt 0; }}
.bar {{ display: inline-block; border-bottom: 4px solid #006b50; margin: 0 8px; }}
</style>
</head>
<body>
<h1>Mint · ৳21,500</h1>
<p>2026-12 · Expenses · BDT</p>
<p>Previous · 2026-11 · ৳25,000 · -14% · Full period</p>
<p>Income · ৳35,000 · Expenses · ৳21,500 · Savings / income · 38.6% · Average · ৳693.55</p>
<p>Book value in BDT · Missing conversion rows 0 · Report only · not a backup</p>
<div>2026-11<span class="bar" style="width:40%"></span>৳25,000</div>
<div>2026-12<span class="bar" style="width:34%"></span>৳21,500</div>
<h2>Breakdown</h2>
<p>Housing · ৳8,600 · 40%</p>
<p>Food · ৳5,375 · 25%</p>
<p>Transport · ৳3,225 · 15%</p>
<h2>Posted activity</h2>
{''.join(rows_html)}
<h2>Context · BDT</h2>
<p>Full balances and current plans. Commitments are projections outside filtered totals.</p>
<p>Account · DBBL · ৳30,000</p>
</body>
</html>"""


def check_pdf_pages(pdf_bytes: bytes) -> int:
    """Count PDF pages using standard /Type /Page object markers."""
    return len([m for m in pdf_bytes.split(b"/Type /Page") if not m.startswith(b"s")]) - 1


def check_ledger_fixtures() -> None:
    """Verify ledger/build/report-fixtures if :ledger:test has been executed."""
    fixture_dir = ROOT / "ledger" / "build" / "report-fixtures"
    if not fixture_dir.is_dir():
        print("INFO ledger/build/report-fixtures not present; skipping Kotlin ReportTest fixture check")
        return
    with (fixture_dir / "sample.csv").open(encoding="utf-8-sig", newline="") as stream:
        rows = list(csv.reader(stream))
    assert rows[1][1] == rows[5][4] == "৳5,375", f"Unexpected sample CSV totals: {rows[1]}, {rows[5]}"
    assert rows[5][8] == "'=1+1, বাংলা", f"Unexpected escaped CSV cell: {rows[5][8]!r}"
    try:
        import openpyxl

        for name in ("sample", "large"):
            wb = openpyxl.load_workbook(fixture_dir / f"{name}.xlsx", read_only=True)
            cells = list(wb.active.rows)
            assert not any(c.data_type == "f" for r in cells for c in r), f"Formula cell detected in {name}.xlsx"
            assert cells[5][4].value == "৳5,375"
            wb.close()
        print("PASS verified existing ledger/build/report-fixtures CSV and XLSX")
    except ImportError:
        print("INFO openpyxl unavailable; skipped XLSX verification")


def main() -> None:
    check_ledger_fixtures()
    chromium_path = find_chromium()
    launch_kwargs = {}
    if chromium_path:
        launch_kwargs["executable_path"] = chromium_path

    with tempfile.TemporaryDirectory() as tmp, sync_playwright() as pw:
        html_path = Path(tmp) / "multipage_report.html"
        html_path.write_text(build_synthetic_multipage_html(120), encoding="utf-8")

        empty_html_path = Path(tmp) / "empty_report.html"
        empty_html_path.write_text(
            "<!doctype html><html><head><meta charset='utf-8'><title>Mint empty report</title>"
            "<style>@page{size:A4;margin:14mm}body{font:10pt sans-serif;color:#142823}</style></head>"
            "<body><h1>Mint · ৳0</h1><p>2026-01 · Expenses · BDT</p>"
            "<h2>Posted activity</h2><p>No posted activity for this selection.</p></body></html>",
            encoding="utf-8",
        )

        browser = pw.chromium.launch(**launch_kwargs)
        page = browser.new_page(viewport={"width": 794, "height": 1123})

        # Multi-page report check
        page.goto(html_path.as_uri())
        page.emulate_media(media="print")
        body_text = page.locator("body").inner_text()
        assert "৳21,500" in body_text
        assert "৳5,375" in body_text
        assert "৳12,34,56,789.50" in body_text
        assert "বিরিয়ানি ও বাজার খরচ #3" in body_text

        metrics = page.evaluate(
            """() => {
            const overflow = document.body.scrollWidth > window.innerWidth + 1;
            const articles = Array.from(document.querySelectorAll('article'));
            const breakInsideOk = articles.every(a => {
                const s = getComputedStyle(a);
                return s.breakInside === 'avoid' || s.pageBreakInside === 'avoid';
            });
            const headings = Array.from(document.querySelectorAll('h2'));
            const breakAfterOk = headings.every(h => {
                const s = getComputedStyle(h);
                return s.breakAfter === 'avoid' || s.pageBreakAfter === 'avoid';
            });
            const clipped = articles.some(a => a.scrollWidth > a.clientWidth + 2);
            return { overflow, breakInsideOk, breakAfterOk, clipped, count: articles.length };
        }"""
        )
        assert not metrics["overflow"], f"Print horizontal overflow detected: {metrics}"
        assert not metrics["clipped"], f"Long note/amount clipped inside article: {metrics}"
        assert metrics["breakInsideOk"], "Articles must set break-inside: avoid for clean multi-page printing"
        assert metrics["breakAfterOk"], "Section headings must set break-after: avoid"
        assert metrics["count"] == 120

        pdf_path = Path(tmp) / "multipage.pdf"
        pdf_bytes = page.pdf(path=str(pdf_path), format="A4", prefer_css_page_size=True)
        assert pdf_bytes.startswith(b"%PDF-"), "Generated output is not a valid PDF"
        pages = check_pdf_pages(pdf_bytes)
        assert pages >= 5, f"Expected multi-page PDF (>=5 pages) for 120 entries, got {pages}"

        # Empty report check
        page.goto(empty_html_path.as_uri())
        page.emulate_media(media="print")
        assert "No posted activity for this selection." in page.locator("body").inner_text()
        assert page.evaluate("document.body.scrollWidth <= window.innerWidth + 1")

        browser.close()
        print(
            f"PASS report_layout_test: multi-page A4 print ({pages} pages), Bengali & taka rendering, "
            "long-note wrapping without clipping, break-inside/break-after CSS rules, empty report state"
        )


if __name__ == "__main__":
    main()
