package com.tiaoxiu.v4.common;

import java.util.LinkedHashMap;
import java.util.Map;

/** 统一响应体：code=0 成功。 */
public class R {
    private int code;
    private String msg;
    private Object data;

    public R() {}

    public R(int code, String msg, Object data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    public static R ok(Object data) { return new R(0, "ok", data); }
    public static R ok() { return new R(0, "ok", null); }
    public static R fail(String msg) { return new R(400, msg, null); }
    public static R fail(int code, String msg) { return new R(code, msg, null); }

    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    public int getCode() { return code; }
    public void setCode(int code) { this.code = code; }
    public String getMsg() { return msg; }
    public void setMsg(String msg) { this.msg = msg; }
    public Object getData() { return data; }
    public void setData(Object data) { this.data = data; }
}
