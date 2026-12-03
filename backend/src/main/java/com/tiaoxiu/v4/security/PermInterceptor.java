package com.tiaoxiu.v4.security;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

/**
 * 资源码权限拦截器（P1-03）。
 *
 * 设计取舍：不在 60 多个接口上逐个加注解，而是用「路径 → 资源码」映射表统一收口，
 * 好处是规则集中、便于审计，新增接口时只需在表里补一行；坏处是路径改动要同步改表，
 * 因此在类注释里写明维护方式，并在启动日志里打印规则条数。
 *
 * 资源码取自 resources 表的 code（菜单级），动作位取自 role_resources 的 can_view/create/update/delete。
 * 未命中映射的接口只要求登录（如 /meta、/attachments，后者在服务层做归属校验）。
 */
@Component
public class PermInterceptor implements HandlerInterceptor {
    private final PermissionService perms;

    public PermInterceptor(PermissionService perms) {
        this.perms = perms;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        Ctx.User me = Ctx.getOrNull();
        if (me == null) return true;                     // 公开接口，由 JwtFilter 放行
        if ("OPTIONS".equalsIgnoreCase(req.getMethod())) return true;

        String path = req.getRequestURI().substring("/api".length());
        String[] rule = resolve(path, req.getMethod());
        if (rule == null) return true;                   // 仅要求登录

        String code = rule[0], action = rule[1];
        List<String> roles = List.copyOf(me.roles());
        if (!perms.canAction(roles, code, action)) {
            throw new BizException(403, "当前身份无该操作权限（" + code + "." + action + "），如需开通请联系管理员");
        }
        return true;
    }

    /** 路径 → {资源码, 动作}；返回 null 表示只校验登录。 */
    static String[] resolve(String path, String method) {
        String m = method.toUpperCase();
        String action = switch (m) {
            case "GET" -> "view";
            case "POST" -> "create";
            case "PUT", "PATCH" -> "update";
            case "DELETE" -> "delete";
            default -> "view";
        };

        if (path.equals("/meta") || path.startsWith("/meta/")) return null;
        if (path.startsWith("/attachments")) return null;          // 归属校验在服务层
        if (path.startsWith("/auth") || path.startsWith("/health")) return null;
        if (path.equals("/me") || path.startsWith("/me/")) return null;

        // 台账：模板/导入固定归管理侧；员工只能读自己的记录，写操作一律拒绝
        boolean manager = meIsManager();
        if (path.startsWith("/overtime")) {
            if (path.endsWith("/template") || path.endsWith("/import"))
                return new String[]{"ledger-overtime", "create"};
            if (!manager) return new String[]{"my-overtime", action};
            String act = (path.endsWith("/void") || path.endsWith("/restore")) ? "update"
                    : path.endsWith("/batch") ? "create" : action;
            return new String[]{"ledger-overtime", act};
        }
        if (path.startsWith("/leave")) {
            if (path.endsWith("/template") || path.endsWith("/import"))
                return new String[]{"ledger-leave", "create"};
            if (!manager) return new String[]{"my-leave", action};
            String act = (path.endsWith("/void") || path.endsWith("/restore")) ? "update"
                    : path.endsWith("/batch") ? "create" : action;
            return new String[]{"ledger-leave", act};
        }
        if (path.startsWith("/approvals")) return new String[]{"approval", "update"};

        if (path.startsWith("/appeals")) {
            if ("POST".equals(m) && !path.contains("/withdraw")) return new String[]{"appeal-overtime", "create"};
            return new String[]{meIsManager() ? "approval" : "my-applications", "view"};
        }
        if (path.startsWith("/disputes")) {
            if ("POST".equals(m) && !path.contains("/withdraw")) return new String[]{"appeal-overtime", "create"};
            return new String[]{meIsManager() ? "approval" : "my-applications", "view"};
        }

        if (path.startsWith("/users")) {
            String act = action;
            if (path.endsWith("/status") || path.endsWith("/resign") || path.endsWith("/reset-password")) act = "update";
            if (path.endsWith("/options")) act = "view";
            return new String[]{"users", act};
        }
        if (path.startsWith("/configs")) return new String[]{"config", action};
        if (path.startsWith("/permissions") || path.startsWith("/roles")) return new String[]{"config", action};
        if (path.startsWith("/logs/audit")) return new String[]{"audit", "view"};
        if (path.startsWith("/logs/system")) return new String[]{"syslog", "view"};
        if (path.startsWith("/holidays")) return new String[]{"holiday", action};
        if (path.startsWith("/stats/me")) return new String[]{"dashboard", "view"};
        if (path.startsWith("/stats")) return new String[]{"stats", "view"};
        if (path.startsWith("/balance/staff")) return new String[]{"all-staff", "view"};
        if (path.startsWith("/balance")) return new String[]{"my-balance", "view"};
        if (path.startsWith("/announcements")) {
            if (path.endsWith("/read")) return new String[]{"messages", "view"};
            if ("POST".equals(m)) return new String[]{"messages", "create"};
            if ("DELETE".equals(m)) return new String[]{"messages", "delete"};
            return new String[]{"messages", "view"};
        }
        if (path.startsWith("/messages")) return new String[]{"messages", "view"};
        return null;
    }

    private static boolean meIsManager() {
        Ctx.User u = Ctx.getOrNull();
        return u != null && u.isManagerSide();
    }
}
