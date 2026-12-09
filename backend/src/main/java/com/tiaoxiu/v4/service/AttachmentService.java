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
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class AttachmentService {
    private static final Set<String> ALLOWED = Set.of("image/jpeg", "image/png", "application/pdf");
    private static final Set<String> EXT = Set.of("jpg", "jpeg", "png", "pdf");

    /** 公告附件：常见办公/图片/压缩包/音视频/文本，单文件 ≤15MB */
    private static final Set<String> DOC_EXT = Set.of(
            "jpg","jpeg","png","gif","webp","bmp","pdf",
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
    /** 票据签名密钥：复用 JWT 密钥（部署时已要求替换），避免再引入一套密钥配置。 */
    private final byte[] ticketKey;

    public AttachmentService(Db db, ConfigService cfg, @Value("${app.storage.attachments}") String dir,
                             @Value("${app.jwt.secret}") String jwtSecret) {
        this.db = db;
        this.cfg = cfg;
        this.root = Paths.get(dir);
        this.ticketKey = jwtSecret.getBytes(StandardCharsets.UTF_8);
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
        long uid = Ctx.get().id();
        List<Long> distinct = ids.stream().distinct().toList();
        long mine = db.count("SELECT COUNT(*) FROM attachments WHERE id IN (:ids) AND uploader_id = :uid",
                new MapSqlParameterSource("ids", distinct).addValue("uid", uid));
        if (mine != distinct.size())
            throw new BizException(403, "存在不属于当前账号的附件，无法提交");
        db.update("""
            UPDATE attachments SET biz_type = :bt, biz_id = :bid
            WHERE id IN (:ids) AND uploader_id = :uid AND (biz_id IS NULL OR biz_id = :bid)
            """, new MapSqlParameterSource("bt", bizType).addValue("bid", bizId)
                .addValue("ids", distinct).addValue("uid", uid));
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

    /** 生成短时访问票据：HMAC-SHA256(附件id|过期时间|用户id)，票据与用户绑定。 */
    public String ticket(long id, long uid) {
        long exp = System.currentTimeMillis() / 1000 + 120;   // 120 秒有效
        return exp + "." + sign(id + "|" + exp + "|" + uid);
    }

    public void checkTicket(long id, long uid, String ticket) {
        if (ticket == null || !ticket.contains(".")) throw new BizException(400, "附件访问票据无效，请刷新页面重试");
        String[] parts = ticket.split("\\.");
        long exp;
        try { exp = Long.parseLong(parts[0]); } catch (Exception e) { throw new BizException(400, "附件访问票据无效"); }
        long now = System.currentTimeMillis() / 1000;
        if (exp < now) throw new BizException(400, "附件访问票据已过期，请刷新页面");
        if (exp - now > 300) throw new BizException(400, "附件访问票据无效");   // 最长 5 分钟
        String expect = sign(id + "|" + exp + "|" + uid);
        if (!java.security.MessageDigest.isEqual(expect.getBytes(StandardCharsets.UTF_8),
                parts[1].getBytes(StandardCharsets.UTF_8)))
            throw new BizException(403, "附件访问票据校验失败");
    }

    private String sign(String raw) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(ticketKey, "HmacSHA256"));
            byte[] out = mac.doFinal(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(out.length * 2);
            for (byte b : out) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new BizException(500, "票据签名失败");
        }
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
        return "ANNOUNCEMENT".equals(biz) && mime != null
                && mime.startsWith("image/") && !mime.toLowerCase().contains("svg");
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
