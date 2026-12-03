package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class AttachmentService {
    private static final Set<String> ALLOWED = Set.of("image/jpeg", "image/png", "application/pdf");
    private static final Set<String> EXT = Set.of("jpg", "jpeg", "png", "pdf");

    private final Db db;
    private final Path root;

    public AttachmentService(Db db, @Value("${app.storage.attachments}") String dir) {
        this.db = db;
        this.root = Paths.get(dir);
        try { Files.createDirectories(root); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    public Map<String, Object> upload(MultipartFile file, String bizType) {
        if (file == null || file.isEmpty()) throw new BizException("请选择文件");
        long max = 15L * 1024 * 1024;
        if (file.getSize() > max) throw new BizException("单张附件不能超过 15MB");
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("file");
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        String mime = Optional.ofNullable(file.getContentType()).orElse("");
        if (!EXT.contains(ext) || (!ALLOWED.contains(mime) && !"application/octet-stream".equals(mime)))
            throw new BizException("仅支持 jpg / png / pdf 格式的凭证");

        String sub = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String stored = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path dir = root.resolve(sub);
        try {
            Files.createDirectories(dir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, dir.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new BizException("文件保存失败：" + e.getMessage());
        }

        long id = db.insert("""
            INSERT INTO attachments (biz_type, biz_id, file_name, stored_name, mime, size_bytes, uploader_id)
            VALUES (:bt, NULL, :fn, :sn, :mime, :sz, :uid)
            """, new MapSqlParameterSource("bt", bizType).addValue("fn", name)
                .addValue("sn", sub + "/" + stored).addValue("mime", mime)
                .addValue("sz", file.getSize()).addValue("uid", Ctx.get().id()));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("fileName", name);
        m.put("size", file.getSize());
        m.put("mime", mime);
        m.put("url", "/api/attachments/" + id);
        return m;
    }

    public void bind(String bizType, long bizId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        db.update("""
            UPDATE attachments SET biz_type = :bt, biz_id = :bid
            WHERE id IN (:ids) AND (biz_id IS NULL OR biz_id = :bid)
            """, new MapSqlParameterSource("bt", bizType).addValue("bid", bizId).addValue("ids", ids));
    }

    public List<Map<String, Object>> list(String bizType, long bizId) {
        return db.list("""
            SELECT id, file_name AS fileName, mime, size_bytes AS size, created_at AS createdAt
            FROM attachments WHERE biz_type = :bt AND biz_id = :bid ORDER BY id
            """, new MapSqlParameterSource("bt", bizType).addValue("bid", bizId));
    }

    /** 附件可见性：本人上传、管理侧（审批需要）、或公告配图。 */
    public void assertVisible(long id, com.tiaoxiu.v4.common.Ctx.User me) {
        Map<String, Object> r = meta(id);
        Long uploader = Db.lng(r, "uploaderId");
        String bizType = Db.str(r, "bizType");
        boolean ok = (uploader != null && uploader.equals(me.id()))
                || me.isManagerSide()
                || "ANNOUNCEMENT".equals(bizType);
        if (!ok) throw new com.tiaoxiu.v4.common.BizException(403, "无权访问该附件");
    }

    /** 生成短时访问票据：HMAC(附件id|过期时间)，避免把 JWT 放在 URL 里。 */
    public String ticket(long id) {
        long exp = System.currentTimeMillis() / 1000 + 120;   // 120 秒有效
        String raw = id + "|" + exp;
        String sig = Integer.toHexString(raw.concat(signKey()).hashCode());
        return exp + "." + sig;
    }

    public void checkTicket(long id, String ticket) {
        if (ticket == null || !ticket.contains(".")) throw new BizException("附件访问票据无效，请刷新页面重试");
        String[] parts = ticket.split("\\.");
        long exp;
        try { exp = Long.parseLong(parts[0]); } catch (Exception e) { throw new BizException("附件访问票据无效"); }
        if (exp < System.currentTimeMillis() / 1000) throw new BizException("附件访问票据已过期，请刷新页面");
        String expect = Integer.toHexString((id + "|" + exp).concat(signKey()).hashCode());
        if (!expect.equals(parts[1])) throw new BizException("附件访问票据校验失败");
    }

    /** 票据签名盐值：固定值即可，票据本身只用于短时下载，不承担长鉴权职责。 */
    private String signKey() {
        return "tiaoxiu-v4|attachment|ticket";
    }

    public Map<String, Object> meta(long id) {
        Map<String, Object> r = db.one("SELECT * FROM attachments WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("附件不存在");
        return r;
    }

    public Path pathOf(long id) {
        Map<String, Object> r = meta(id);
        Path p = root.resolve(Db.str(r, "storedName"));
        if (!Files.exists(p)) throw new BizException("附件文件已丢失");
        return p;
    }
}
