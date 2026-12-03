# -*- coding: utf-8 -*-
"""逐路由加载，采集前端控制台错误 + 关键 DOM 状态，用于发现"页面空白/丢数据"。
用法：python ui-console-check.py <token> [role]
"""
import base64, json, os, sys, time, subprocess, urllib.request, tempfile
import websocket

CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
PORT = 9335
BASE = "http://localhost:8621"

ADMIN_ROUTES = ["#/dashboard", "#/approval", "#/ledger-overtime", "#/ledger-leave", "#/all-staff",
                "#/stats", "#/holiday", "#/users", "#/config", "#/audit", "#/syslog",
                "#/messages", "#/profile"]
EMP_ROUTES = ["#/dashboard", "#/my-balance", "#/my-overtime", "#/my-leave", "#/appeal-overtime",
              "#/appeal-leave", "#/my-applications", "#/messages", "#/profile"]


def ensure():
    try:
        urllib.request.urlopen(f"http://127.0.0.1:{PORT}/json/version", timeout=1)
        return
    except Exception:
        pass
    prof = os.path.join(tempfile.gettempdir(), "cdp-console")
    subprocess.Popen([CHROME, "--headless=new", "--disable-gpu", "--no-sandbox",
                      f"--remote-debugging-port={PORT}", f"--user-data-dir={prof}",
                      "--window-size=1440,900", "about:blank"],
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    for _ in range(60):
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{PORT}/json/version", timeout=1)
            return
        except Exception:
            time.sleep(0.25)
    raise RuntimeError("chrome not ready")


class C:
    def __init__(self):
        tabs = json.loads(urllib.request.urlopen(f"http://127.0.0.1:{PORT}/json").read())
        page = next(t for t in tabs if t["type"] == "page")
        self.ws = websocket.create_connection(page["webSocketDebuggerUrl"], timeout=30)
        self.i = 0
        self.errors = []

    def send(self, method, **params):
        self.i += 1
        self.ws.send(json.dumps({"id": self.i, "method": method, "params": params}))
        return self.i

    def cmd(self, method, **params):
        mid = self.send(method, **params)
        while True:
            m = json.loads(self.ws.recv())
            if m.get("id") == mid:
                return m.get("result", {})

    def drain(self, seconds):
        end = time.time() + seconds
        self.ws.settimeout(0.4)
        try:
            self._drain_loop(end)
        finally:
            self.ws.settimeout(30)   # 复位，否则后续 cmd 会超时

    def _drain_loop(self, end):
        while time.time() < end:
            try:
                m = json.loads(self.ws.recv())
            except Exception:
                continue
            method = m.get("method")
            p = m.get("params") or {}
            if method == "Runtime.exceptionThrown":
                d = (p.get("exceptionDetails") or {})
                self.errors.append("EXC " + str(d.get("text")) + " " +
                                   str((d.get("exception") or {}).get("description", ""))[:200])
            elif method == "Runtime.consoleAPICalled" and p.get("type") in ("error", "warning"):
                args = " ".join(str(a.get("value") or a.get("description") or "")[:160] for a in p.get("args", []))
                self.errors.append(f"{p.get('type').upper()} {args}")
            elif method == "Log.entryAdded":
                e = p.get("entry") or {}
                if e.get("level") in ("error", "warning"):
                    self.errors.append(f"LOG-{e.get('level')} {str(e.get('text'))[:160]}")

    def ev(self, expr):
        r = self.cmd("Runtime.evaluate", expression=expr, returnByValue=True)
        return r.get("result", {}).get("value")


def main():
    token = sys.argv[1]
    role = sys.argv[2] if len(sys.argv) > 2 else "admin"
    routes = ADMIN_ROUTES if role == "admin" else EMP_ROUTES
    ensure()
    c = C()
    c.cmd("Page.enable")
    c.cmd("Runtime.enable")
    c.cmd("Log.enable")
    boot = ("try{localStorage.setItem('tx4.token'," + json.dumps(token) + ");"
            "localStorage.setItem('tx4.themeMode','manual');localStorage.setItem('tx4.theme','light');}catch(e){}")
    c.cmd("Page.addScriptToEvaluateOnNewDocument", source=boot)

    report = []
    for route in routes:
        c.errors = []
        c.cmd("Page.navigate", url=BASE + "/" + route)
        c.drain(4.5)
        info = c.ev("""(() => {
          const t = document.querySelector('.page-title');
          const cards = document.querySelectorAll('.card, .stat-card').length;
          const rows = document.querySelectorAll('.table tbody tr').length;
          const empty = document.querySelector('.empty .t1');
          const loading = document.body.innerText.includes('加载中');
          return {title: t ? t.textContent.trim() : '', cards, rows,
                  empty: empty ? empty.textContent.trim() : '', loading,
                  hash: location.hash};
        })()""")
        errs = [e for e in c.errors if "favicon" not in e.lower()]
        ok = bool(info and info.get("cards", 0) > 0 or info.get("title")) and not errs and not info.get("loading")
        report.append({"route": route, "ok": ok, "info": info, "errors": errs[:5]})
        print(("OK  " if ok else "FAIL") + f" {route}  title={info.get('title')!r} cards={info.get('cards')} rows={info.get('rows')} loading={info.get('loading')}")
        for e in errs[:4]:
            print("      !", e[:200])

    bad = [x for x in report if not x["ok"]]
    print("\n" + "=" * 60)
    print(f"{role}: {len(routes)} 个页面，异常 {len(bad)} 个")
    json.dump(report, open(f"ui-console-{role}.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
