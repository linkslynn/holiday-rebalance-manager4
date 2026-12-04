#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""调休管家 4.0 全量验收：三角色权限矩阵 + 各模块 CRUD + 业务联动 + 安全基线。

用法：python full-suite.py [base_url]
输出：控制台摘要 + tests/report-full.json
"""
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from datetime import date, timedelta

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8620"
RESULTS = []


def call(method, path, token=None, body=None, raw=False):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        resp = urllib.request.urlopen(req, timeout=30)
        payload = resp.read()
        if raw:
            return resp.status, payload
        return resp.status, (json.loads(payload.decode()) if payload[:1] in (b"{", b"[") else {"bin": len(payload)})
    except urllib.error.HTTPError as e:
        payload = e.read()
        try:
            return e.code, json.loads(payload.decode())
        except Exception:
            return e.code, {"raw": payload[:80].decode("utf-8", "ignore")}
    except Exception as e:  # 连接失败
        return 0, {"error": str(e)}


def check(name, ok, detail=""):
    RESULTS.append({"name": name, "ok": bool(ok), "detail": str(detail)[:300]})
    print(("  OK   " if ok else "  FAIL ") + name + ("  " + str(detail)[:120] if detail and not ok else ""))


def login(u, p):
    s, d = call("POST", "/api/auth/login", body={"username": u, "password": p})
    return (d.get("data") or {}).get("token") if s == 200 and d.get("code") == 0 else None


def main():
    admin = login("admin", "Abc_123456")
    clerk = login("luruyuan", "Clerk@2026")
    emp = login("test_emp", "Tiaoxiu@2026")
    print("\n[0] 登录")
    check("管理员登录", bool(admin))
    check("录入员登录", bool(clerk))
    check("员工登录", bool(emp))
    if not (admin and clerk and emp):
        print("登录失败，终止")
        return

    today = date.today()
    def pick_workday(start, back_max=120):
        """按系统日历判定 WORKDAY（排除法定休息日/节假日/补班日）"""
        for i in range(back_max):
            d = start - timedelta(days=i)
            if d.weekday() >= 5:
                continue
            st, dd = call("GET", "/api/meta/day-type?date=" + d.isoformat(), admin)
            if st == 200 and (dd.get("data") or {}).get("dayType") == "WORKDAY":
                return d
        return start
    # 用运行时间做偏移，避免重复跑时撞上同一天同一时段
    import time as _t
    run_tag = int(_t.time()) % 60
    wd = pick_workday(today - timedelta(days=30 + run_tag))
    d1 = wd.isoformat()
    d2 = (wd - timedelta(days=1)).isoformat()

    # 员工 id
    s, d = call("GET", "/api/me", emp)
    emp_id = ((d.get("data") or {}).get("user") or {}).get("id")

    print("\n[1] 权限矩阵（越权应 403）")
    cases = [
        ("员工读全员统计", "GET", "/api/stats/overview?range=month", emp, 403),
        ("员工读全员余额", "GET", "/api/balance/staff", emp, 403),
        ("员工读用户列表", "GET", "/api/users", emp, 403),
        ("员工改配置", "PUT", "/api/configs/system.name", emp, 403),
        ("员工看审批中心", "GET", "/api/appeals?page=1&size=5", emp, 200),
        ("录入员读用户列表", "GET", "/api/users", clerk, 403),
        ("录入员看审批中心", "GET", "/api/appeals?page=1&size=5", clerk, 200),
        ("未登录访问", "GET", "/api/overtime?page=1&size=5", None, 401),
    ]
    for name, m, p, tok, expect in cases:
        s, d = call(m, p, tok, {"value": "x"} if m == "PUT" else None)
        ok = s in expect if isinstance(expect, tuple) else s == expect
        check(name, ok, "got %s" % s)

    print("\n[2] 加班台账 CRUD")
    payload = {"userId": emp_id, "date": d1, "mode": "OVERTIME", "calcMode": "AUTO",
               "start": "18:30", "end": "21:00", "clock": "18:25", "remark": "全量测试-%d" % run_tag}
    # 若该日期已有记录，向前顺延一个工作日重试，保证脚本可重复执行
    s, d = call("POST", "/api/overtime", admin, payload)
    for _ in range(8):
        if s == 200 and d.get("code") == 0:
            break
        if "重复" not in str(d.get("msg")):
            break
        cur = date.fromisoformat(payload["date"]) - timedelta(days=1)
        payload["date"] = pick_workday(cur).isoformat()
        d1 = payload["date"]
        s, d = call("POST", "/api/overtime", admin, payload)
    ok = s == 200 and d.get("code") == 0
    check("新增加班记录", ok, d.get("msg"))
    ot_id = (d.get("data") or {}).get("id")
    if ok:
        s2, d2r = call("GET", f"/api/overtime/{ot_id}", admin)
        check("查询单条", s2 == 200 and d2r["data"]["id"] == ot_id)
        s3, _ = call("PUT", f"/api/overtime/{ot_id}", admin, {**payload, "end": "21:30"})
        check("编辑记录", s3 == 200)
        s4, d4 = call("POST", f"/api/overtime/{ot_id}/void", admin, {"reason": "全量测试清理"})
        check("作废记录", s4 == 200)
        s5, d5 = call("POST", f"/api/overtime/{ot_id}/restore", admin, {"reason": "全量测试还原"})
        check("还原记录", s5 == 200)

    print("\n[3] 规则校验（应拒绝）")
    bad = [
        ("工作日白天加班", {**payload, "date": d2, "start": "09:00", "end": "18:00"}),
        ("缺模式", {k: v for k, v in payload.items() if k != "mode"}),
        ("缺计算模式", {k: v for k, v in payload.items() if k != "calcMode"}),
        ("缺打卡时间", {k: v for k, v in payload.items() if k != "clock"}),
        ("非半点时间", {**payload, "start": "18:35"}),
    ]
    for name, body in bad:
        s, d = call("POST", "/api/overtime", admin, body)
        check(name + " 被拒", s >= 400, "got %s %s" % (s, d.get("msg")))

    print("\n[4] 调休与余额")
    s, d = call("GET", f"/api/balance/me", emp)
    avail = float((d.get("data") or {}).get("balance") or 0)
    s2, d2 = call("POST", "/api/leave", admin, {"userId": emp_id, "date": d1, "start": "09:00",
                                              "end": "18:00", "calcMode": "AUTO", "remark": "全量测试-%d" % run_tag})
    if avail < 7.5:
        check("余额不足被拦", s2 >= 400 and "余额" in str(d2.get("msg")), d2.get("msg"))
    else:
        check("余额充足时可正常申请（余额 %.2fh）" % avail, s2 == 200)
        lid = (d2.get("data") or {}).get("id")
        if lid:
            call("POST", f"/api/leave/{lid}/void", admin, {"reason": "全量测试清理"})

    print("\n[5] 补录与审批联动")
    s, d = call("POST", "/api/appeals", emp, {"kind": "OT", "payload": {
        "date": d2, "mode": "OVERTIME", "calcMode": "AUTO", "start": "18:30", "end": "20:30",
        "clock": "18:28", "remark": "全量测试-%d" % run_tag}, "attachmentIds": []})
    check("补录缺凭证被拒", s >= 400, d.get("msg"))

    print("\n[6] 公告与 XSS")
    s, d = call("POST", "/api/announcements", admin, {"title": "全量测试公告",
                "bodyHtml": "<p>正常</p><script>alert(1)</script><img src=x onerror=alert(2)>",
                "scopeType": "ALL", "scope": []})
    check("发布公告", s == 200)
    ann_id = (d.get("data") or {}).get("id")
    body = (d.get("data") or {}).get("bodyHtml", "")
    check("脚本被过滤", "<script" not in body and "onerror" not in body, body[:60])
    if ann_id:
        s, d = call("GET", f"/api/announcements/{ann_id}", emp)
        check("员工可读公告", s == 200)

    print("\n[7] 用户与角色")
    s, d = call("POST", "/api/roles", admin, {"name": "全量测试角色"})
    check("新增角色", s == 200)
    rid = (d.get("data") or {}).get("id")
    if rid:
        check("改名", call("PUT", f"/api/roles/{rid}", admin, {"name": "全量测试角色2"})[0] == 200)
        check("分配用户", call("POST", f"/api/roles/{rid}/users", admin, {"userIds": [emp_id]})[0] == 200)
        check("移出用户", call("DELETE", f"/api/roles/{rid}/users/{emp_id}", admin)[0] == 200)
        check("删除角色", call("DELETE", f"/api/roles/{rid}", admin)[0] == 200)
    s, d = call("POST", "/api/users", admin, {"username": "test_dup_admin", "name": "重复测试",
                "password": "Abc_123456", "role": "EMPLOYEE"})
    check("重复账号被拒", s >= 400, d.get("msg"))

    print("\n[8] 配置与导出")
    s, d = call("GET", "/api/configs", admin)
    check("配置读取", s == 200 and len(d.get("data") or []) >= 8, len(d.get("data") or []))
    s, body = call("GET", "/api/overtime/export?size=50", admin, raw=True)
    check("加班导出 xlsx", s == 200 and body[:2] == b"PK", body[:4])

    print("\n[9] 消息与待审")
    s, d = call("GET", "/api/messages/timeline?limit=50&keyword=" + urllib.parse.quote("补录"), admin)
    check("消息搜索", s == 200)
    s, d = call("GET", "/api/me/pending", emp)
    check("待审聚合", s == 200 and "total" in (d.get("data") or {}))

    print("\n[10] 安全基线")
    s, _ = call("GET", "/api/overtime?page=1&size=5&sort=id;DROP%20TABLE%20users", admin)
    check("排序注入被白名单挡住", s == 200)
    s, _ = call("GET", "/api/attachments/1", None)
    check("附件未授权访问被拒", s == 401)
    s, _ = call("POST", "/api/auth/login", body={"username": "admin", "password": "wrong"})
    check("错误密码被拒", s == 401 or s == 400)

    total = len(RESULTS)
    failed = [r for r in RESULTS if not r["ok"]]
    print("\n" + "=" * 62)
    print("共 %d 项，通过 %d，失败 %d" % (total, total - len(failed), len(failed)))
    for f in failed:
        print("  FAIL %s | %s" % (f["name"], f["detail"]))
    print("=" * 62)
    with open("report-full.json", "w", encoding="utf-8") as fp:
        json.dump({"total": total, "failed": failed, "all": RESULTS}, fp, ensure_ascii=False, indent=2)


if __name__ == "__main__":
    main()
