"""Cross-platform Playwright desktop UI, accessibility, responsive, keyboard, and batch regression tests.

Runs against the real compiled desktop/dist production bundle served by a deterministic
in-memory loopback test server (http://127.0.0.1:<ephemeral>, which is a Chromium secure
context and requires no certificate warning bypass or global trust store changes).

Usage:
    npm run build --prefix desktop
    python probes/desktop_ui_regression_test.py
"""

from __future__ import annotations

import base64
import csv
import http.server
import io
import json
import mimetypes
import os
import re
import secrets
import socketserver
import sys
import tempfile
import threading
import time
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Any
from urllib.parse import urlparse

from playwright.sync_api import Page, expect, sync_playwright

ROOT = Path(__file__).resolve().parents[1]
DIST = ROOT / "desktop" / "dist"


def find_chromium() -> str | None:
    env_path = os.getenv("CHROMIUM")
    if env_path and Path(env_path).is_file():
        return env_path
    candidates = [
        Path(r"C:\Program Files\Google\Chrome\Application\chrome.exe"),
        Path(r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"),
        Path("/usr/bin/chromium"),
        Path("/usr/bin/chromium-browser"),
        Path("/usr/bin/google-chrome"),
    ]
    for path in candidates:
        if path.is_file():
            return str(path)
    return None


def parse_poisha(text: str) -> int:
    try:
        dec = Decimal(text.strip())
    except InvalidOperation as exc:
        raise ValueError(f"Invalid amount: {text!r}") from exc
    if dec.as_tuple().exponent < -2:
        raise ValueError(f"Too many decimals: {text!r}")
    return int((dec * 100).to_integral_exact())


def fmt_decimal(poisha: int) -> str:
    sign = "-" if poisha < 0 else ""
    n = abs(poisha)
    whole, frac = divmod(n, 100)
    if frac == 0:
        return f"{sign}{whole}"
    return f"{sign}{whole}.{frac:02d}"


def fmt_taka(poisha: int) -> str:
    sign = "−" if poisha < 0 else ""
    n = abs(poisha)
    whole, frac = divmod(n, 100)
    if frac == 0:
        return f"{sign}৳{whole:,}"
    return f"{sign}৳{whole:,}.{frac:02d}"


class SyntheticLedger:
    """Deterministic synthetic Mint ledger using the PRD/Implementation_Plan fixtures."""

    def __init__(self) -> None:
        self.lock = threading.Lock()
        self.sequence = 1
        self.today = "2026-12-31"
        self.invite_code = "12345678"
        self.pending_request: str | None = None
        self.approved_token: str | None = None
        self.denied = False
        self.ops: dict[str, str] = {}
        self.sse_queues: list[list[str]] = []

        self.accounts: list[dict[str, Any]] = [
            {"id": "acc-cash", "name": "Cash", "opening": 280000, "group": "Wallets", "kind": "CASH", "archived": False},
            {"id": "acc-bkash", "name": "bKash", "opening": 450000, "group": "Wallets", "kind": "WALLET", "archived": False},
            {"id": "acc-dbbl", "name": "DBBL", "opening": 3000000, "group": "Banks", "kind": "BANK", "archived": False},
            {"id": "acc-city", "name": "City Bank", "opening": 1600000, "group": "Banks", "kind": "BANK", "archived": False},
            {"id": "acc-visa", "name": "Visa", "opening": -800000, "group": "Cards", "kind": "CARD", "archived": False},
            {
                "id": "acc-long",
                "name": "Bangladesh Commercial Savings Account Branch Dhaka North 0042",
                "opening": 0,
                "group": "Banks",
                "kind": "SAVINGS",
                "archived": False,
            },
        ]
        self.categories: list[dict[str, Any]] = [
            {"id": "cat-food", "label": "Food", "type": "EXPENSE", "archived": False},
            {"id": "cat-transport", "label": "Transport", "type": "EXPENSE", "archived": False},
            {"id": "cat-ent", "label": "Entertainment", "type": "EXPENSE", "archived": False},
            {"id": "cat-shopping", "label": "Shopping", "type": "EXPENSE", "archived": False},
            {"id": "cat-housing", "label": "Housing", "type": "EXPENSE", "archived": False},
            {
                "id": "cat-long",
                "label": "Education → University Tuition & Laboratory Materials",
                "type": "EXPENSE",
                "archived": False,
            },
            {"id": "cat-tuition", "label": "Tuition", "type": "INCOME", "archived": False},
            {"id": "cat-salary", "label": "Salary", "type": "INCOME", "archived": False},
        ]
        self.rows: list[dict[str, Any]] = [
            {
                "id": "tx-1",
                "version": 0,
                "type": "EXPENSE",
                "day": "2026-12-31",
                "time": "13:45",
                "account": "acc-cash",
                "amount": "450",
                "category": "cat-food",
                "destination": None,
                "fee": "",
                "deducted": False,
                "note": "Chicken biryani",
                "merchant": "Campus Cafe",
                "reference": "",
                "tags": "",
                "star": False,
            },
            {
                "id": "tx-2",
                "version": 0,
                "type": "EXPENSE",
                "day": "2026-12-31",
                "time": "11:10",
                "account": "acc-cash",
                "amount": "250",
                "category": "cat-transport",
                "destination": None,
                "fee": "",
                "deducted": False,
                "note": "Ride to campus",
                "merchant": "",
                "reference": "",
                "tags": "",
                "star": False,
            },
            {
                "id": "tx-3",
                "version": 0,
                "type": "EXPENSE",
                "day": "2026-12-31",
                "time": "09:20",
                "account": "acc-cash",
                "amount": "100",
                "category": "cat-ent",
                "destination": None,
                "fee": "",
                "deducted": False,
                "note": "",
                "merchant": "",
                "reference": "",
                "tags": "",
                "star": False,
            },
        ]
        self.memos: dict[str, str] = {}

    def _row_view(self, line: dict[str, Any]) -> dict[str, Any]:
        amt = parse_poisha(line["amount"])
        fee = parse_poisha(line["fee"]) if line.get("fee") else 0
        cat_label = next((c["label"] for c in self.categories if c["id"] == line.get("category")), "Transfer")
        title = "Transfer" if line["type"] == "TRANSFER" else cat_label
        expense = 0
        income = 0
        legs: dict[str, str] = {}
        if line["type"] == "EXPENSE":
            expense = amt
            legs[line["account"]] = fmt_decimal(-amt)
        elif line["type"] == "INCOME":
            income = amt
            legs[line["account"]] = fmt_decimal(amt)
        elif line["type"] == "REFUND":
            expense = -amt
            legs[line["account"]] = fmt_decimal(amt)
        elif line["type"] == "TRANSFER":
            expense = fee
            if line.get("deducted"):
                legs[line["account"]] = fmt_decimal(-amt)
                if line.get("destination"):
                    legs[line["destination"]] = fmt_decimal(amt - fee)
            else:
                legs[line["account"]] = fmt_decimal(-(amt + fee))
                if line.get("destination"):
                    legs[line["destination"]] = fmt_decimal(amt)
        return {
            "input": line,
            "title": title,
            "expense": fmt_decimal(expense),
            "income": fmt_decimal(income),
            "legs": legs,
            "files": [],
            "split": bool(line.get("allocation")),
        }

    def snapshot(self) -> dict[str, Any]:
        with self.lock:
            balances = {a["id"]: a["opening"] for a in self.accounts}
            record_views = []
            for line in self.rows:
                rv = self._row_view(line)
                for acc_id, delta in rv["legs"].items():
                    if acc_id in balances:
                        balances[acc_id] += parse_poisha(delta)
                record_views.append(rv)
            accounts_out = [
                {
                    "id": a["id"],
                    "name": a["name"],
                    "balance": fmt_decimal(balances[a["id"]]),
                    "group": a["group"],
                    "kind": a["kind"],
                    "archived": a["archived"],
                }
                for a in self.accounts
            ]
            net = sum(balances[a["id"]] for a in self.accounts if not a["archived"])
            return {
                "sequence": self.sequence,
                "today": self.today,
                "net": fmt_decimal(net),
                "accounts": accounts_out,
                "categories": self.categories,
                "records": list(reversed(record_views)),
                "memos": dict(self.memos),
                "fx": {"digits": {"BDT": 2, "USD": 2}, "reporting": "BDT", "units": {}, "quotes": []},
                "nativeBalances": {},
                "valuations": {},
                "proposals": [],
                "loans": [],
                "bills": [],
                "goals": [],
                "bank": [],
                "cards": [],
                "eligible": [],
                "plans": [],
                "rules": [],
                "dues": [],
            }

    def commit(self, body: dict[str, Any]) -> tuple[int, str]:
        with self.lock:
            op = body.get("operation", "")
            if op and op in self.ops:
                return 200, "replayed"
            if body.get("sequence") != self.sequence:
                return 409, "Ledger changed. Review current balances first."
            action = body.get("action")
            if action == "memo":
                day = body["day"]
                memo = body.get("memo", "").strip()
                if memo:
                    self.memos[day] = memo
                else:
                    self.memos.pop(day, None)
            elif "rows" in body:
                incoming = body["rows"]
                for item in incoming:
                    amt = parse_poisha(str(item.get("amount", "")))
                    if amt <= 0:
                        return 400, "Check amount"
                    if item.get("type") in ("EXPENSE", "INCOME") and not item.get("category"):
                        return 400, "Choose category"
                    if not any(a["id"] == item.get("account") for a in self.accounts):
                        return 400, "Choose account"
                for item in incoming:
                    item_id = item.get("id") or f"tx-{len(self.rows) + 1}-{secrets.token_hex(3)}"
                    existing_idx = next((i for i, r in enumerate(self.rows) if r["id"] == item_id), None)
                    clean = {
                        "id": item_id,
                        "version": (self.rows[existing_idx]["version"] + 1) if existing_idx is not None else 0,
                        "type": item["type"],
                        "day": item["day"],
                        "time": item.get("time") or "12:00",
                        "account": item["account"],
                        "amount": fmt_decimal(parse_poisha(str(item["amount"]))),
                        "category": item.get("category"),
                        "destination": item.get("destination"),
                        "fee": item.get("fee", ""),
                        "deducted": bool(item.get("deducted", False)),
                        "note": item.get("note", ""),
                        "merchant": item.get("merchant", ""),
                        "reference": item.get("reference", ""),
                        "tags": item.get("tags", ""),
                        "star": bool(item.get("star", False)),
                    }
                    if existing_idx is not None:
                        self.rows[existing_idx] = clean
                    else:
                        self.rows.append(clean)
            self.sequence += 1
            if op:
                self.ops[op] = "committed"
            for q in self.sse_queues:
                q.append("data: update\n\n")
            return 200, "ok"

    def build_report(self, body: dict[str, Any]) -> dict[str, Any]:
        scope = body.get("scope", {})
        month = scope.get("month", "2026-12")
        category_filter = scope.get("category", "")
        # AT14 / AT21 comparison fixture when viewing 2026-12
        categories_data = [
            ("Housing", 860000, "40%"),
            ("Food", 537500, "25%"),
            ("Transport", 322500, "15%"),
            ("Shopping", 258000, "12%"),
            ("Other", 172000, "8%"),
        ]
        if category_filter:
            matched = [c for c in categories_data if c[0] == category_filter]
            total = matched[0][1] if matched else 0
            cats = [{"name": n, "value": fmt_taka(v), "weight": 1.0, "share": "100%"} for n, v, _ in matched]
        else:
            total = sum(v for _, v, _ in categories_data) if month == "2026-12" else 0
            cats = [
                {"name": n, "value": fmt_taka(v), "weight": v / 2150000, "share": s}
                for n, v, s in (categories_data if month == "2026-12" else [])
            ]
        rows = [
            {
                "id": "tx-food-fixture",
                "day": "2026-12-18",
                "title": "Food",
                "merchant": "Dhaka Kitchen",
                "account": "DBBL",
                "note": "বিরিয়ানি ও চা · =1+1",
                "tags": "at21",
                "reference": "REF-21",
                "amount": fmt_taka(537500),
                "original": "",
                "fee": "৳0",
                "type": "EXPENSE",
            }
        ] if month == "2026-12" and (not category_filter or category_filter == "Food") else []
        return {
            "period": month,
            "scope": f"{scope.get('tab', 'Expenses')} · {category_filter or 'All categories'}",
            "currency": "BDT",
            "total": fmt_taka(total),
            "previous": fmt_taka(2500000),
            "change": "-14%" if month == "2026-12" and not category_filter else "Unavailable",
            "average": fmt_taka(total // 31) if total else "৳0",
            "income": fmt_taka(3500000),
            "expenses": fmt_taka(total),
            "savings": "38.6%" if month == "2026-12" else "Unavailable",
            "partial": False,
            "bars": [
                {"name": "2026-07", "value": "৳16,500", "weight": 0.66, "share": ""},
                {"name": "2026-08", "value": "৳21,000", "weight": 0.84, "share": ""},
                {"name": "2026-09", "value": "৳13,500", "weight": 0.54, "share": ""},
                {"name": "2026-10", "value": "৳18,800", "weight": 0.75, "share": ""},
                {"name": "2026-11", "value": "৳25,000", "weight": 1.00, "share": ""},
                {"name": "2026-12", "value": fmt_taka(total), "weight": total / 2500000 if total else 0, "share": ""},
            ],
            "categories": cats,
            "merchants": [{"name": "Dhaka Kitchen", "value": fmt_taka(537500), "weight": 1.0, "share": "100%"}] if rows else [],
            "days": [{"name": "2026-12-18", "value": fmt_taka(537500), "weight": 1.0, "share": ""}] if rows else [],
            "snapshot": [["Account", "DBBL", "৳30,000"], ["Account", "Cash", "৳2,000"]],
            "comparison": "2026-11",
            "missing": 0,
            "basis": "Book value in BDT",
            "rows": rows,
        }


class LoopbackServer:
    def __init__(self, ledger: SyntheticLedger) -> None:
        self.ledger = ledger
        self.httpd: socketserver.ThreadingTCPServer | None = None
        self.thread: threading.Thread | None = None
        self.port = 0

    def start(self) -> str:
        ledger = self.ledger

        class Handler(http.server.BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, fmt: str, *args: Any) -> None:
                pass

            def _send(self, code: int, body: bytes | str, content_type: str = "text/plain; charset=utf-8") -> None:
                raw = body.encode("utf-8") if isinstance(body, str) else body
                self.send_response(code)
                self.send_header("Content-Type", content_type)
                self.send_header("Content-Length", str(len(raw)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(raw)

            def _authorized(self) -> bool:
                auth = self.headers.get("Authorization", "")
                return bool(ledger.approved_token) and auth == f"Bearer {ledger.approved_token}"

            def do_GET(self) -> None:
                path = urlparse(self.path).path
                rel = "index.html" if path in ("", "/") else path.lstrip("/")
                target = (DIST / rel).resolve()
                if not str(target).startswith(str(DIST.resolve())) or not target.is_file():
                    self._send(404, "Not found")
                    return
                ctype, _ = mimetypes.guess_type(str(target))
                self._send(200, target.read_bytes(), ctype or "application/octet-stream")

            def do_POST(self) -> None:
                length = int(self.headers.get("Content-Length", "0"))
                raw_body = self.rfile.read(length).decode("utf-8") if length else ""
                path = urlparse(self.path).path

                if path == "/pair":
                    if self.headers.get("X-Code") != ledger.invite_code:
                        self._send(403, "Invalid code")
                        return
                    ledger.pending_request = "req-" + secrets.token_hex(6)
                    ledger.denied = False
                    self._send(200, ledger.pending_request)
                    return

                if path == "/approval":
                    auth = self.headers.get("Authorization", "")
                    if not ledger.pending_request or auth != f"Bearer {ledger.pending_request}":
                        self._send(403, "Invalid request")
                        return
                    if ledger.denied:
                        self._send(403, "Denied")
                        return
                    if ledger.approved_token:
                        self._send(200, ledger.approved_token)
                    else:
                        self._send(200, "waiting")
                    return

                if path == "/end":
                    ledger.approved_token = None
                    self._send(200, "ok")
                    return

                if not self._authorized():
                    self._send(403, "Unauthorized")
                    return

                if path in ("/v1/book", "/v1/watch"):
                    self._send(200, json.dumps(ledger.snapshot()), "application/json; charset=utf-8")
                    return

                if path == "/v1/commit":
                    code, msg = ledger.commit(json.loads(raw_body))
                    self._send(code, msg)
                    return

                if path == "/v1/receipt":
                    op = self.headers.get("X-Operation", "")
                    self._send(200, ledger.ops.get(op, "missing"))
                    return

                if path == "/v1/report":
                    req = json.loads(raw_body)
                    rep = ledger.build_report(req)
                    fmt = req.get("format")
                    if fmt == "csv":
                        buf = io.StringIO()
                        w = csv.writer(buf)
                        w.writerow(["Mint report", rep["period"], rep["scope"], rep["currency"]])
                        w.writerow(["Total", rep["total"], "Comparison", rep["comparison"], rep["previous"], rep["change"]])
                        w.writerow(["Income", rep["income"], "Expenses", rep["expenses"]])
                        w.writerow([rep["basis"]])
                        w.writerow(["Date", "Type", "Category", "Account", "Amount (BDT)", "Original", "Fee", "Merchant", "Note"])
                        for r in rep["rows"]:
                            w.writerow([r["day"], r["type"], r["title"], r["account"], r["amount"], r["original"], r["fee"], r["merchant"], r["note"]])
                        encoded = base64.b64encode(("\ufeff" + buf.getvalue()).encode("utf-8")).decode("ascii")
                        self._send(200, encoded)
                    else:
                        self._send(200, json.dumps(rep), "application/json; charset=utf-8")
                    return

                if path == "/events":
                    self.send_response(200)
                    self.send_header("Content-Type", "text/event-stream")
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    queue: list[str] = []
                    with ledger.lock:
                        ledger.sse_queues.append(queue)
                    try:
                        while ledger.approved_token is not None:
                            if queue:
                                chunk = queue.pop(0)
                            else:
                                chunk = ": ping\n\n"
                            self.wfile.write(chunk.encode("utf-8"))
                            self.wfile.flush()
                            time.sleep(0.5)
                    except (BrokenPipeError, ConnectionResetError, OSError):
                        pass
                    finally:
                        with ledger.lock:
                            if queue in ledger.sse_queues:
                                ledger.sse_queues.remove(queue)
                    return

                self._send(404, "Not found")

        class ReuseTCPServer(socketserver.ThreadingTCPServer):
            allow_reuse_address = True
            daemon_threads = True

        self.httpd = ReuseTCPServer(("127.0.0.1", 0), Handler)
        self.port = self.httpd.server_address[1]
        self.thread = threading.Thread(target=self.httpd.serve_forever, daemon=True)
        self.thread.start()
        return f"http://127.0.0.1:{self.port}/"

    def stop(self) -> None:
        if self.httpd:
            self.ledger.approved_token = None
            self.httpd.shutdown()
            self.httpd.server_close()


def wcag_contrast_check(page: Page, theme_name: str) -> None:
    """Measure computed WCAG 2.1 contrast ratios on key UI surfaces and text."""
    results = page.evaluate(
        """() => {
        function parseRgb(str) {
            const m = str.match(/rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)/);
            return m ? [Number(m[1]), Number(m[2]), Number(m[3])] : null;
        }
        function relLum([r, g, b]) {
            const f = (c) => {
                const s = c / 255;
                return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
            };
            return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b);
        }
        function ratio(fg, bg) {
            const l1 = relLum(fg), l2 = relLum(bg);
            return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
        }
        const app = document.querySelector('.app');
        const card = document.querySelector('.metrics > div');
        const muted = document.querySelector('.metrics small');
        const primary = document.querySelector('aside button.primary');
        const activeNav = document.querySelector('aside button.active');
        const appBg = parseRgb(getComputedStyle(app).backgroundColor);
        const appFg = parseRgb(getComputedStyle(app).color);
        const cardBg = parseRgb(getComputedStyle(card).backgroundColor);
        const mutedFg = parseRgb(getComputedStyle(muted).color);
        const primaryBg = parseRgb(getComputedStyle(primary).backgroundColor);
        const primaryFg = parseRgb(getComputedStyle(primary).color);
        const activeBg = parseRgb(getComputedStyle(activeNav).backgroundColor);
        const activeFg = parseRgb(getComputedStyle(activeNav).color);
        return {
            text_on_canvas: ratio(appFg, appBg),
            text_on_surface: ratio(appFg, cardBg),
            muted_on_surface: ratio(mutedFg, cardBg),
            on_primary: ratio(primaryFg, primaryBg),
            active_nav: ratio(activeFg, activeBg),
        };
    }"""
    )
    for pair, val in results.items():
        assert val >= 4.5, f"[{theme_name}] WCAG AA contrast failed for {pair}: {val:.2f} < 4.5"


def assert_no_horizontal_page_overflow(page: Page, label: str) -> None:
    overflow = page.evaluate(
        "() => ({ scroll: document.documentElement.scrollWidth, inner: window.innerWidth })"
    )
    assert overflow["scroll"] <= overflow["inner"] + 2, (
        f"Horizontal page overflow at {label}: scrollWidth={overflow['scroll']} > innerWidth={overflow['inner']}"
    )


def assert_accessible_controls(page: Page, screen_label: str) -> None:
    """Verify visible interactive controls have non-empty accessible names."""
    unnamed = page.evaluate(
        """() => {
        const els = Array.from(document.querySelectorAll('button, input, select, textarea'));
        const bad = [];
        for (const el of els) {
            const style = getComputedStyle(el);
            if (style.display === 'none' || style.visibility === 'hidden' || el.offsetParent === null) continue;
            const aria = (el.getAttribute('aria-label') || '').trim();
            const labelledBy = (el.getAttribute('aria-labelledby') || '').trim();
            const text = (el.innerText || el.textContent || '').trim();
            const placeholder = (el.getAttribute('placeholder') || '').trim();
            const title = (el.getAttribute('title') || '').trim();
            const wrappedLabel = el.closest('label') ? el.closest('label').innerText.trim() : '';
            const idLabel = el.id ? document.querySelector(`label[for="${el.id}"]`)?.innerText?.trim() || '' : '';
            if (!(aria || labelledBy || text || wrappedLabel || idLabel || placeholder || title)) {
                bad.push(el.outerHTML.slice(0, 120));
            }
        }
        return bad;
    }"""
    )
    assert not unnamed, f"Unnamed visible interactive controls on {screen_label}: {unnamed}"


def main() -> None:
    if not (DIST / "index.html").is_file():
        print("desktop/dist/index.html missing. Run `npm run build --prefix desktop` first.", file=sys.stderr)
        sys.exit(2)

    ledger = SyntheticLedger()
    server = LoopbackServer(ledger)
    url = server.start()
    chromium_path = find_chromium()

    try:
        with sync_playwright() as pw:
            launch_kwargs: dict[str, Any] = {
                "args": ["--disable-background-networking", "--no-proxy-server"]
            }
            if chromium_path:
                launch_kwargs["executable_path"] = chromium_path
            browser = pw.chromium.launch(**launch_kwargs)
            page = browser.new_page(viewport={"width": 1440, "height": 900})
            page.set_default_timeout(12000)

            requests: list[str] = []
            page_errors: list[str] = []
            page.on("request", lambda r: requests.append(r.url))
            page.on("pageerror", lambda e: page_errors.append(str(e)))
            page.on("dialog", lambda d: d.accept())

            btn = lambda name: page.get_by_role("button", name=name, exact=True)

            # 1. Pre-auth isolation (D09/D10/AT25)
            page.goto(url)
            expect(page.get_by_text("Connect to Mint")).to_be_visible()
            assert "Chicken biryani" not in page.locator("body").inner_text()
            assert_accessible_controls(page, "Connect gate")

            # Deny path
            page.get_by_label("Invitation code").fill(ledger.invite_code)
            btn("Request access").click()
            expect(page.get_by_text("approve on your phone", exact=False)).to_be_visible()
            ledger.denied = True
            expect(page.get_by_text("Session paused")).to_be_visible()

            # Approve path
            ledger.approved_token = None
            page.get_by_label("Invitation code").fill(ledger.invite_code)
            btn("Request access").click()
            expect(page.get_by_text("approve on your phone", exact=False)).to_be_visible()
            ledger.approved_token = "sess-" + secrets.token_hex(8)
            expect(page.get_by_text("Chicken biryani")).to_be_visible()

            # 2. Category-first presentation & empty note check (AT01)
            ent_btn = page.locator("tbody button.row", has_text="Entertainment")
            expect(ent_btn).to_be_visible()
            assert ent_btn.locator("small").count() == 0, "Empty note must not render an empty <small> placeholder"
            food_btn = page.locator("tbody button.row", has_text="Food")
            expect(food_btn.locator("small")).to_have_text("Chicken biryani")
            # Table semantic structure
            assert page.locator("table.ledger thead th").count() == 5
            assert page.locator("table.ledger tbody tr").count() == 3

            # 3. Light & Dark themes + WCAG contrast verification (M01, AT01)
            wcag_contrast_check(page, "light")
            btn("Toggle theme").click()
            expect(page.locator(".app.dark")).to_be_visible()
            wcag_contrast_check(page, "dark")
            btn("Toggle theme").click()
            expect(page.locator(".app.dark")).to_have_count(0)

            # 4. Accessible names on Transactions
            assert_accessible_controls(page, "Transactions")

            # 5. Keyboard navigation: Ctrl+K, Help toggle, Esc, Ctrl+S, Ctrl+Enter (AT17, AT18)
            page.keyboard.press("Control+k")
            expect(page.get_by_label("Search Mint")).to_be_focused()
            btn("Keyboard shortcuts").click()
            expect(page.get_by_text("Ctrl K · Search", exact=False)).to_be_visible()
            page.keyboard.press("Escape")
            expect(page.get_by_text("Ctrl K · Search", exact=False)).to_have_count(0)

            # Unicode, Bengali & Taka + Ctrl+Enter save-and-continue
            btn("New transaction").click()
            page.get_by_label("Amount", exact=True).fill("1250.50")
            page.get_by_label("Note", exact=True).fill("দুপুরের বিরিয়ানি · ক্যাম্পাস")
            page.keyboard.press("Control+Enter")
            expect(page.locator("tbody").get_by_text("দুপুরের বিরিয়ানি · ক্যাম্পাস")).to_be_visible()
            expect(page.locator("tbody").get_by_text("৳1,250.50")).to_be_visible()
            # Next draft cleared
            expect(page.get_by_label("Note", exact=True)).to_have_value("")
            expect(page.get_by_label("Amount", exact=True)).to_have_value("")

            # Large monetary amount + long account & long category names
            page.get_by_label("Amount", exact=True).fill("999999999.99")
            page.locator(".panel select").nth(0).select_option(label="Bangladesh Commercial Savings Account Branch Dhaka North 0042")
            page.locator(".panel select").nth(1).select_option(label="Education → University Tuition & Laboratory Materials")
            page.get_by_label("Note", exact=True).fill("=SUM(A1:A5) বাংলা ফর্মুলা টেস্ট")
            page.keyboard.press("Control+s")
            expect(page.locator("tbody").get_by_text("৳999,999,999.99")).to_be_visible()
            expect(page.locator("tbody").get_by_text("Education → University Tuition & Laboratory Materials")).to_be_visible()
            assert_no_horizontal_page_overflow(page, "Transactions with long names and large amount")

            # Verify CSV export escapes formula-like text and preserves Bengali
            with page.expect_download() as dl_info:
                btn("Export visible CSV").click()
            csv_text = dl_info.value.path().read_text(encoding="utf-8")
            assert "'=SUM(A1:A5) বাংলা ফর্মুলা টেস্ট" in csv_text, "Formula-like note must be escaped in CSV"

            # 6. Empty states: search with no match + empty month
            page.get_by_label("Search Mint").fill("nonexistent-query-xyz")
            expect(page.get_by_text("No matching transactions")).to_be_visible()
            expect(page.get_by_label("Search Mint")).to_have_value("nonexistent-query-xyz")
            page.get_by_label("Search Mint").fill("")
            btn("Previous month").click()
            expect(page.get_by_text("No matching transactions")).to_be_visible()
            btn("Next month").click()

            # 7. Batch entry, clipboard paste, Enter-to-next-row, invalid row recovery (D04, AT20)
            btn("Batch entry").click()
            assert_accessible_controls(page, "Batch entry")
            before_count = len(ledger.rows)
            pasted = "\n".join(
                [
                    "2026-12-31\tExpense\tCash\tFood\t50\tRow 1",
                    "2026-12-31\tExpense\tCash\tTransport\t60\tRow 2",
                    "2026-12-31\tExpense\tCash\t\t70\t=1+1 Missing cat row 3",
                    "2026-12-31\tExpense\tCash\tShopping\t80\tRow 4",
                    "2026-12-31\tExpense\tCash\tFood\t90\tRow 5 বাংলা",
                ]
            )
            page.get_by_label("Paste rows").fill(pasted)
            btn("Preview rows").click()
            assert len(ledger.rows) == before_count, "Preview must never write to the ledger"
            expect(page.get_by_text("4 of 5 ready")).to_be_visible()
            expect(btn("Save all")).to_be_disabled()
            # Test Enter moves to next row in same column without submitting batch
            first_note = page.locator("tbody tr:nth-child(1) td:nth-child(7) input")
            second_note = page.locator("tbody tr:nth-child(2) td:nth-child(7) input")
            first_note.focus()
            page.keyboard.press("Enter")
            expect(second_note).to_be_focused()
            assert len(ledger.rows) == before_count, "Enter in batch grid must never submit batch"
            # Explicit valid-only commit
            btn("Save valid only").click()
            expect(page.get_by_text("0 of 1 ready")).to_be_visible()
            assert len(ledger.rows) == before_count + 4
            # Invalid row remains editable with its original text preserved
            expect(page.locator("tbody tr:nth-child(1) td:nth-child(7) input")).to_have_value("=1+1 Missing cat row 3")
            # Fix row 3 category and save remaining
            page.locator("tbody tr:nth-child(1) td:nth-child(5) select").select_option(label="Food")
            expect(page.get_by_text("1 of 1 ready")).to_be_visible()
            btn("Save all").click()
            expect(page.locator("tbody")).to_have_count(0)
            assert len(ledger.rows) == before_count + 5

            # 8. Calendar empty day & active day (D06, AT22)
            btn("Calendar").click()
            assert_accessible_controls(page, "Calendar")
            expect(page.locator(".calendar")).to_be_visible()
            page.locator(".calendar button").first.click()
            expect(page.get_by_text("No matching transactions")).to_be_visible()
            expect(btn("Add on this day")).to_be_visible()

            # 9. Accounts net worth & cards (D07, AT23)
            btn("Accounts").click()
            assert_accessible_controls(page, "Accounts")
            expect(page.get_by_text("Net worth")).to_be_visible()
            expect(page.get_by_text("bKash")).to_be_visible()

            # 10. SMS review empty state (D08)
            btn("SMS review").click()
            expect(page.get_by_text("No pending messages")).to_be_visible()

            # 11. Statistics comparison, drill-down & print media (D05, AT14, AT21)
            btn("Statistics").click()
            expect(page.locator(".analysis h1")).to_have_text("৳21,500")
            expect(page.get_by_text("-14% vs", exact=False)).to_be_visible()
            page.locator(".twocol").get_by_role("button").filter(has_text="Food").click()
            expect(page.locator(".analysis h1")).to_have_text("৳5,375")
            page.emulate_media(media="print")
            assert_no_horizontal_page_overflow(page, "Statistics print layout")
            page.emulate_media(media="screen")

            # 12. Responsive layouts across all 5 required viewport sizes
            btn("Transactions").click()
            for width, height in [(1920, 1080), (1440, 900), (1366, 768), (1280, 720), (1024, 768)]:
                page.set_viewport_size({"width": width, "height": height})
                assert_no_horizontal_page_overflow(page, f"viewport {width}x{height}")
                expect(btn("New transaction")).to_be_visible()

            # 13. Browser zoom / equivalent reduced viewports (100%, 125%, 150%, 200%) while editing (AT27)
            page.set_viewport_size({"width": 1440, "height": 900})
            btn("New transaction").click()
            page.get_by_label("Amount", exact=True).fill("775")
            page.get_by_label("Note", exact=True).fill("Zoom persistence check বাংলা")
            for label, width, height in [
                ("100%", 1440, 900),
                ("125%", 1152, 720),
                ("150%", 960, 600),
                ("200%", 720, 450),
            ]:
                page.set_viewport_size({"width": width, "height": height})
                assert_no_horizontal_page_overflow(page, f"zoom {label} ({width}x{height})")
                expect(page.get_by_label("Amount", exact=True)).to_have_value("775")
                expect(page.get_by_label("Note", exact=True)).to_have_value("Zoom persistence check বাংলা")
                expect(btn("Save changes")).to_be_visible()
            # Toggle theme while editing retains draft
            btn("Toggle theme").click()
            expect(page.locator(".app.dark")).to_be_visible()
            expect(page.get_by_label("Amount", exact=True)).to_have_value("775")
            expect(page.get_by_label("Note", exact=True)).to_have_value("Zoom persistence check বাংলা")
            page.keyboard.press("Escape")

            # 14. End session clears transient ledger state (D10, AT26)
            btn("End session").click()
            expect(page.get_by_text("Session paused")).to_be_visible()
            assert "Chicken biryani" not in page.locator("body").inner_text()
            assert "Zoom persistence check" not in page.locator("body").inner_text()

            # 15. Local-only network requests & zero uncaught JS errors
            assert all(r.startswith(url) for r in requests), f"External requests detected: {requests}"
            assert not page_errors, f"Uncaught JS errors: {page_errors}"

            browser.close()
            print(
                "PASS desktop_ui_regression_test: auth gate, AT01 category-first/empty notes, "
                "light/dark WCAG >=4.5:1 contrast, accessible names, Ctrl+K/S/Enter/Esc, "
                "Bengali/Unicode/taka, long names/large amounts, CSV formula escape, empty states, "
                "batch 4+1 & Enter-to-next-row, calendar, accounts, SMS empty state, statistics "
                "AT14/AT21 & print media, 5 viewports (1920..1024), 100%-200% zoom persistence, session end"
            )
    finally:
        server.stop()


if __name__ == "__main__":
    main()
