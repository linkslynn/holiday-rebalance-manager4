package com.tiaoxiu.v4.common;

import java.util.List;
import java.util.Set;

/** 当前登录人上下文（由 JwtFilter 写入）。 */
public final class Ctx {
    public record User(Long id, String username, String name, String email,
                       String department, String position, Set<String> roles) {
        public boolean isAdmin() { return roles.contains("ADMIN"); }
        public boolean isClerk() { return roles.contains("CLERK"); }
        /** 管理侧角色：管理员或录入员，可看全部门数据。 */
        public boolean isManagerSide() { return isAdmin() || isClerk(); }
    }

    private static final ThreadLocal<User> HOLDER = new ThreadLocal<>();

    public static void set(User u) { HOLDER.set(u); }
    public static void clear() { HOLDER.remove(); }

    public static User get() {
        User u = HOLDER.get();
        if (u == null) throw new BizException(401, "未登录或登录已过期");
        return u;
    }

    public static User getOrNull() { return HOLDER.get(); }

    /** 要求管理侧角色，否则 403。 */
    public static User requireManager() {
        User u = get();
        if (!u.isManagerSide()) throw new BizException(403, "当前身份无该操作权限");
        return u;
    }

    public static User requireAdmin() {
        User u = get();
        if (!u.isAdmin()) throw new BizException(403, "仅管理员可操作");
        return u;
    }

    public static List<String> roleList() { return List.copyOf(get().roles()); }
}
