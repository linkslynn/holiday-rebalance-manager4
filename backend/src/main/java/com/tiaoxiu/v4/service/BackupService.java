package com.tiaoxiu.v4.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 数据库每日全量备份：默认每天 13:00，保留最近 N 天。
 * 走 mysqldump 子进程，输出到配置目录；失败写日志但不影响主服务。
 */
@Service
public class BackupService {
    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final String dir;
    private final String mysqldump;
    private final String dbName;
    private final String dbUser;
    private final String dbPass;
    private final int keepDays;
    private final String attachDir;

    public BackupService(@Value("${app.backup.dir}") String dir,
                         @Value("${app.backup.mysqldump}") String mysqldump,
                         @Value("${app.backup.keep-days:30}") int keepDays,
                         @Value("${app.storage.attachments}") String attachDir,
                         @Value("${spring.datasource.url}") String url,
                         @Value("${spring.datasource.username}") String dbUser,
                         @Value("${spring.datasource.password}") String dbPass) {
        this.dir = dir;
        this.mysqldump = mysqldump;
        this.keepDays = keepDays;
        this.attachDir = attachDir;
        this.dbUser = dbUser;
        this.dbPass = dbPass;
        // 从 jdbc:mysql://host:port/db?... 中取库名
        String db = url;
        int slash = db.indexOf('/', db.indexOf("//") + 2);
        if (slash > 0) {
            db = db.substring(slash + 1);
            int q = db.indexOf('?');
            if (q > 0) db = db.substring(0, q);
        }
        this.dbName = db;
    }

    /** 启动补备份：当天若还没有备份（比如 13:00 时服务没起），启动后补一次 */
    @EventListener(ApplicationReadyEvent.class)
    public void catchUpOnStartup() {
        new Thread(() -> {
            try {
                if (hasTodayBackup()) {
                    log.info("启动检查：今日已有备份，跳过补备份");
                    return;
                }
                log.info("启动补备份：今日尚无备份，开始执行");
                File f = runOnce();
                log.info("启动补备份完成：{}（{} 字节）", f.getName(), f.length());
            } catch (Exception e) {
                log.error("启动补备份失败：{}", e.getMessage(), e);
            }
        }, "backup-catchup").start();
    }

    /** 今天是否已有备份文件 */
    private boolean hasTodayBackup() {
        Path today = Paths.get(dir).resolve(LocalDate.now().toString());
        File[] files = today.toFile().listFiles((d, n) -> n.startsWith(dbName + "_") && n.endsWith(".sql"));
        return files != null && files.length > 0;
    }

    /** 每天 13:00 执行 */
    @Scheduled(cron = "${app.backup.cron:0 0 13 * * ?}")
    public void daily() {
        try {
            File f = runOnce();
            log.info("数据库备份完成：{}（{} 字节）", f.getAbsolutePath(), f.length());
        } catch (Exception e) {
            log.error("数据库备份失败：{}", e.getMessage(), e);
        }
    }

    /** 立即备份一次：数据库 dump + 附件目录打包（供定时/手动/启动补备份复用） */
    public File runOnce() throws Exception {
        Path dirPath = Paths.get(dir);
        // 按日期分目录：TXGJ-Backup/2026-12-04/xxx.sql + attachments_xxx.zip
        dirPath = dirPath.resolve(LocalDate.now().toString());
        Files.createDirectories(dirPath);
        String name = dbName + "_" + LocalDateTime.now().format(STAMP) + ".sql";
        File out = dirPath.resolve(name).toFile();

        List<String> cmd = new ArrayList<>(List.of(
                mysqldump,
                "-u" + dbUser,
                "-p" + dbPass,
                "--default-character-set=utf8mb4",
                "--single-transaction",
                "--quick",
                "--routines",
                "--triggers",
                "--set-gtid-purged=OFF",
                dbName));
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectOutput(out);
        pb.redirectErrorStream(false);
        Process p = pb.start();
        boolean done = p.waitFor(10, TimeUnit.MINUTES);
        if (!done || p.exitValue() != 0) {
            Files.deleteIfExists(out.toPath());
            throw new IllegalStateException("mysqldump 退出码 " + (done ? p.exitValue() : "超时"));
        }
        if (out.length() < 1024) {
            Files.deleteIfExists(out.toPath());
            throw new IllegalStateException("备份文件过小，疑似失败");
        }
        try {
            File zip = zipAttachments(dirPath);
            if (zip != null) log.info("附件备份完成：{}（{} 字节）", zip.getName(), zip.length());
        } catch (Exception e) {
            log.error("附件备份失败：{}", e.getMessage(), e);
        }
        cleanOld(dirPath);
        return out;
    }

    /** 把附件目录递归打包成 zip，与 sql 同目录 */
    private File zipAttachments(Path dirPath) throws Exception {
        Path src = Paths.get(attachDir);
        if (!Files.exists(src) || !Files.isDirectory(src)) {
            log.info("附件目录不存在，跳过：{}", attachDir);
            return null;
        }
        File out = dirPath.resolve("attachments_" + LocalDateTime.now().format(STAMP) + ".zip").toFile();
        try (java.util.zip.ZipOutputStream zos =
                     new java.util.zip.ZipOutputStream(Files.newOutputStream(out.toPath()));
             var walk = Files.walk(src)) {
            var it = walk.filter(Files::isRegularFile).iterator();
            while (it.hasNext()) {
                Path f = it.next();
                String name = src.relativize(f).toString().replace('\\', '/');
                zos.putNextEntry(new java.util.zip.ZipEntry(name));
                Files.copy(f, zos);
                zos.closeEntry();
            }
        } catch (Exception e) {
            Files.deleteIfExists(out.toPath());
            throw e;
        }
        if (out.length() < 22) {
            Files.deleteIfExists(out.toPath());
            return null;
        }
        return out;
    }

    /** 删除超过保留天数的备份 */
    private void cleanOld(Path anyDayDir) {
        Path root = Paths.get(dir);
        LocalDate limit = LocalDate.now().minusDays(keepDays);

        // 日期子目录：整目录删除
        File[] dirs = root.toFile().listFiles(File::isDirectory);
        if (dirs != null) {
            for (File d : dirs) {
                try {
                    LocalDate day = LocalDate.parse(d.getName());
                    if (day.isBefore(limit)) {
                        deleteRecursively(d);
                        log.info("清理过期备份目录：{}", d.getName());
                    }
                } catch (Exception ignore) {
                    // 非日期目录，跳过
                }
            }
        }

        // 兼容早期直接放在根目录的文件
        File[] files = root.toFile().listFiles((d, n) ->
                (n.startsWith(dbName + "_") && n.endsWith(".sql")) || n.startsWith("attachments_"));
        if (files != null) {
            for (File f : files) {
                LocalDate day = LocalDate.ofEpochDay(f.lastModified() / 86400000L);
                if (day.isBefore(limit) && f.delete()) log.info("清理过期备份：{}", f.getName());
            }
        }
    }

    private void deleteRecursively(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursively(k);
        f.delete();
    }

    public String info() {
        return "目录=" + dir + "（按日期分文件夹），含数据库与附件，保留 " + keepDays + " 天，每日 13:00，启动补备份已开启";
    }
}
