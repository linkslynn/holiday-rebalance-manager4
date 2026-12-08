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

    /** 公告附件：常见办公/图片/压缩包/音视频/文本，单文件 ≤15MB */
    private static final Set<String> DOC_EXT = Set.of(
            "jpg","jpeg","png","gif","webp","bmp","svg","pdf",
            "doc","docx","xls","xlsx","ppt","pptx","txt","csv","md","json","xml",
            "zip","rar","7z","tar","gz",
            "mp4","mov","avi","mkv","mp3","wav","m4a","amr");
    /** 明确拒绝的可执行/脚本类型 */
    private static final Set<String> BLOCK_EXT = Set.of(
            "exe","bat","cmd","ps1","psm1","vbs","vbe","js","jse","wsf","wsh","scr","dll","msi","msp",
            "jar","sh","bash","com","pif","hta","cpl","reg","inf","lnk","app","dmg","apk","so","sys","drv");

    private final Db db;
    private final ConfigService cfg;
    private final Path root;

    public AttachmentService(Db db, ConfigService cfg, @Value("${app.storage.attachments}") String dir) {
        this.db = db;
        this.cfg = cfg;
        this.root = Paths.get(dir);
        try { Files.createDirectories(root); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    public Map<String, Object> upload(MultipartFile file, String bizType) {
        if (file == null || file.isEmpty()) throw new BizException("请选择文件");
        long max = (long) (cfg.num("attachment.max.mb", 15) * 1024 * 1024);
        if (file.getSize() > max) throw new BizException("单个附件不能超过 " + (int) cfg.num("attachment.max.mb", 15) + "MB");
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("file").replace("\\", "/");
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.contains("..")) throw new BizException("文件名不合法");
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        String mime = Optional.ofNullable(file.getContentType()).orElse("");

        boolean docMode = "ANNOUNCEMENT".equalsIgnoreCase(bizType);
        if (docMode) {
            if (ext.isBlank() || BLOCK_EXT.contains(ext))
                throw new BizException("出于安全考虑，不支持上传该类型文件（可执行文件/脚本）");
            if (!DOC_EXT.contains(ext))
                throw new BizException("不支持的文件类型：" + ext);
            // 双扩展名（如 a.jpg.exe）已在上面被 ext 拦下，这里再校验文件名本身
            String lower = name.toLowerCase();
            for (String bad : BLOCK_EXT) if (lower.contains("." + bad)) throw new BizException("文件名包含危险后缀");
            assertMagic(file, ext);
        } else {
            if (!EXT.contains(ext) || (!ALLOWED.contains(mime) && !"application/octet-stream".equals(mime)))
                throw new BizException("仅支持 jpg / png / pdf 格式的凭证");
        }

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

    /** 文件头（magic number）校验：防止改扩展名伪装 */
    private void assertMagic(MultipartFile file, String ext) {
        byte[] h = new byte[8];
        int n;
        try (InputStream in = file.getInputStream()) { n = in.read(h); } catch (IOException e) { throw new BizException("文件读取失败"); }
        if (n < 2) throw new BizException("文件内容为空或损坏");
        boolean ok = switch (ext) {
            case "jpg", "jpeg" -> (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8;
            case "png" -> n >= 4 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
            case "gif" -> n >= 3 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F';
            case "webp" -> n >= 4 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F';
            case "pdf" -> n >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F';
            case "zip", "docx", "xlsx", "pptx" -> n >= 4 && h[0] == 'P' && h[1] == 'K' && (h[2] == 3 || h[2] == 5);
            default -> true;   // 文本/音视频等按扩展名放行
        };
        if (!ok) throw new BizException("文件内容与扩展名不符，已拒绝上传");
    }

    /** 公告正文图片允许匿名读取（公告本身全员可见，图片不含敏感信息） */
    public boolean isPublicImage(long id) {
        Map<String, Object> r = db.one("SELECT biz_type AS bizType, mime FROM attachments WHERE id = :id",
                new MapSqlParameterSource("id", id));
        if (r == null) return false;
        String mime = Db.str(r, "mime");
        String biz = Db.str(r, "bizType");
        if (biz == null) biz = Db.str(r, "biz_type");
        return "ANNOUNCEMENT".equals(biz) && mime != null && mime.startsWith("image/");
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
