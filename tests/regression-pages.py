# -*- coding: utf-8 -*-
"""v1.01 页面级全接口回归：按"页面 → 该页面会发的请求"逐条校验，覆盖三角色。
输出：每条请求的 HTTP 状态、业务码、数据量；任何非 0 业务码或空数据都会标红。
用法：python regression-pages.py
"""
import json, sys, urllib.request, urllib.error, time

BASE = "http://localhost:8620"
OUT = []


def call(method, path, token=None, body=None):
    h = {}
    if token:
        h["Authorization"] = "Bearer " + token
    data = None
    if body is not None:
        h["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    req = urllib.request.Request(BASE + path, data=data, headers=h, method=method)
    try:
        r = urllib.request.urlopen(req, timeout=20)
        raw = r.read()
        return r.status, (json.loads(raw.decode()) if raw[:1] in (b"{", b"[") else {"binary": len(raw)})
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw.decode())
        except Exception:
            return e.code, {"raw": len(raw)}
    except Exception as e:
        return 0, {"msg": str(e)}


def login(u, p):
    s, r = call("POST", "/api/auth/login", body={"username": u, "password": p})
    return ((r.get("data") or {}) or {}).get("token")


def chk(page, path, token, expect_min=0, note=""):
    s, r = call("GET", path, token)
    if r.get("binary") is not None:          # 文件下载（模板）没有业务码，按 HTTP 状态判定
        ok = s == 200
        OUT.append({"page": page, "path": path, "status": s, "code": "binary", "n": r.get("binary"), "ok": ok, "note": note})
        print(("  OK   " if ok else "  FAIL ") + f"[{page}] {path}  http={s} binary={r.get('binary')}B")
        return ok
    code = r.get("code")
    d = r.get("data")
    n = None
    if isinstance(d, list):
        n = len(d)
    elif isinstance(d, dict):
        for k in ("total", "rows", "unread"):
            if k in d and isinstance(d[k], (int, list)):
                n = d[k] if isinstance(d[k], int) else len(d[k])
                break
    ok = s == 200 and code == 0 and (n is None or n >= expect_min)
    OUT.append({"page": page, "path": path, "status": s, "code": code, "n": n, "ok": ok, "note": note})
    flag = "OK  " if ok else "FAIL"
    print(f"  {flag} [{page}] {path}  http={s} code={code} n={n} {note}")
    return ok


def main():
    admin = login("admin", "Abc_123456")
    emp = login("test_emp", "Tiaoxiu@2026")
    # 临时录入员账号（用完删除）
    _, r = call("POST", "/api/users", admin, {"username": "reg_clerk", "name": "回归录入员",
                                              "email": "reg_clerk@t.com", "department": "软件研发部",
                                              "position": "实施工程师", "role": "CLERK", "password": "Tiaoxiu@2026"})
    clerk = login("reg_clerk", "Tiaoxiu@2026")
    print("tokens:", bool(admin), bool(clerk), bool(emp))

    print("\n[公共]")
    for who, t in (("admin", admin), ("clerk", clerk), ("emp", emp)):
        chk("公共", "/api/meta", t, 1, who)
        chk("公共", "/api/me", t)

    print("\n[管理员页面]")
    chk("首页", "/api/stats/overview?range=year", admin, 1)
    chk("审批中心", "/api/appeals?status=PENDING&all=true", admin)
    chk("审批中心", "/api/disputes?status=PENDING&all=true", admin)
    chk("加班台账", "/api/overtime?page=1&size=20", admin, 1)
    chk("调休台账", "/api/leave?page=1&size=20", admin, 1)   # 本次 500 的位置
    chk("调休台账", "/api/leave?page=1&size=20&status=VOID", admin)
    chk("调休总览", "/api/balance/staff", admin, 1)
    chk("统计分析", "/api/stats/overview?range=6m", admin, 1)
    chk("节假日", "/api/holidays?year=2026", admin, 1)
    chk("用户管理", "/api/users?page=1&size=20", admin, 1)
    chk("角色权限", "/api/roles", admin, 1)
    chk("角色权限", "/api/permissions/tree", admin, 1)
    chk("角色权限", "/api/configs", admin, 1)
    chk("审计日志", "/api/logs/audit?page=1&size=20", admin)
    chk("审计日志", "/api/logs/audit/modules", admin, 1)
    chk("系统日志", "/api/logs/system?page=1&size=20", admin)
    chk("消息", "/api/messages/timeline?limit=40", admin)
    chk("消息", "/api/messages/unread-count", admin)
    chk("模板", "/api/overtime/template", admin)

    print("\n[录入员页面]")
    chk("首页", "/api/stats/overview?range=year", clerk, 1)
    chk("加班台账", "/api/overtime?page=1&size=20", clerk, 1)
    chk("调休台账", "/api/leave?page=1&size=20", clerk, 1)
    chk("审批中心", "/api/appeals?status=PENDING&all=true", clerk)
    chk("调休总览", "/api/balance/staff", clerk, 1)
    chk("统计分析", "/api/stats/overview", clerk, 1)
    chk("节假日", "/api/holidays?year=2026", clerk, 1)
    chk("审计日志", "/api/logs/audit?page=1&size=20", clerk)
    chk("消息", "/api/messages/timeline?limit=20", clerk)
    chk("模板", "/api/overtime/template", clerk)

    print("\n[员工页面]")
    chk("首页", "/api/stats/me?range=year", emp)
    chk("我的余额", "/api/balance/me", emp)
    chk("我的余额", "/api/balance/logs?page=1&size=20", emp)
    chk("我的加班", "/api/overtime?page=1&size=20", emp)
    chk("我的调休", "/api/leave?page=1&size=20", emp)
    chk("我的申请", "/api/appeals?page=1&size=20", emp)
    chk("我的申请", "/api/disputes?page=1&size=20", emp)
    chk("消息", "/api/messages/timeline?limit=20", emp)
    chk("消息", "/api/messages/unread-count", emp)

    # 清理临时录入员
    _, u = call("GET", "/api/users?keyword=reg_clerk", admin)
    for row in (u.get("data") or {}).get("rows", []):
        call("DELETE", "/api/users/%s" % row["id"], admin)
        print("  cleaned temp clerk id=", row["id"])

    bad = [x for x in OUT if not x["ok"]]
    print("\n" + "=" * 70)
    print(f"共 {len(OUT)} 条请求，失败 {len(bad)} 条")
    for b in bad:
        print("  FAIL", b)
    print("=" * 70)
    json.dump(OUT, open("regression-pages-result.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
