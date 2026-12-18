"""Portfolio Tracker - NSE + US stocks, multiple accounts.

Run:  python server.py      then open http://localhost:8050
No third-party packages needed. Data is saved to portfolio.json next to this file.
"""
import json
import os
import threading
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

BASE = os.path.dirname(os.path.abspath(__file__))
DATA_FILE = os.path.join(BASE, "portfolio.json")
INDEX_FILE = os.path.join(BASE, "android", "app", "src", "main", "assets", "index.html")
PORT = 8050
LOCK = threading.Lock()

DEFAULT_DATA = {
    "accounts": [
        {"id": "acc1", "name": "Account 1", "india": [], "us": []},
        {"id": "acc2", "name": "Account 2", "india": [], "us": []},
    ]
}


def load_data():
    if not os.path.exists(DATA_FILE):
        save_data(DEFAULT_DATA)
        return DEFAULT_DATA
    with open(DATA_FILE, "r", encoding="utf-8") as f:
        return json.load(f)


def save_data(data):
    with LOCK:
        tmp = DATA_FILE + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)
        os.replace(tmp, DATA_FILE)


def fetch_quote(symbol):
    """Return {price, prevClose, time, currency, name} from Yahoo Finance, or {error}."""
    url = ("https://query1.finance.yahoo.com/v8/finance/chart/"
           + urllib.parse.quote(symbol) + "?range=1d&interval=1d")
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            res = json.load(r)["chart"]["result"]
        if not res:
            return {"error": "not found"}
        m = res[0]["meta"]
        price = m.get("regularMarketPrice")
        prev = m.get("chartPreviousClose") or m.get("previousClose")
        if price is None:
            return {"error": "no price"}
        return {
            "price": price,
            "prevClose": prev if prev is not None else price,
            "time": m.get("regularMarketTime"),
            "currency": m.get("currency"),
            "name": m.get("shortName") or m.get("longName") or symbol,
        }
    except Exception as e:  # network error / bad symbol
        return {"error": str(e)}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass  # keep console quiet

    def _send(self, code, body, ctype="application/json"):
        if isinstance(body, (dict, list)):
            body = json.dumps(body)
        if isinstance(body, str):
            body = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        p = urllib.parse.urlparse(self.path)
        if p.path in ("/", "/index.html"):
            with open(INDEX_FILE, "rb") as f:
                return self._send(200, f.read(), "text/html; charset=utf-8")
        if p.path == "/api/portfolio":
            return self._send(200, load_data())
        if p.path == "/api/quotes":
            qs = urllib.parse.parse_qs(p.query)
            syms = [s for s in qs.get("symbols", [""])[0].split(",") if s]
            syms = list(dict.fromkeys(syms))[:200]
            with ThreadPoolExecutor(max_workers=12) as ex:
                results = dict(zip(syms, ex.map(fetch_quote, syms)))
            return self._send(200, results)
        if p.path == "/api/search":
            q = urllib.parse.parse_qs(p.query).get("q", [""])[0]
            url = ("https://query2.finance.yahoo.com/v1/finance/search?q="
                   + urllib.parse.quote(q) + "&quotesCount=20&newsCount=0")
            try:
                req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
                with urllib.request.urlopen(req, timeout=10) as r:
                    return self._send(200, json.load(r).get("quotes", []))
            except Exception:
                return self._send(200, [])
        self._send(404, {"error": "not found"})

    def do_POST(self):
        if self.path == "/api/portfolio":
            n = int(self.headers.get("Content-Length", 0))
            try:
                data = json.loads(self.rfile.read(n))
                assert isinstance(data.get("accounts"), list)
            except Exception:
                return self._send(400, {"error": "bad data"})
            save_data(data)
            return self._send(200, {"ok": True})
        self._send(404, {"error": "not found"})


if __name__ == "__main__":
    load_data()
    print(f"Portfolio Tracker running at http://localhost:{PORT}  (Ctrl+C to stop)")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
