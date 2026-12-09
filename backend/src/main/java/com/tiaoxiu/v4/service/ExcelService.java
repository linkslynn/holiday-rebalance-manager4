package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.*;

/**
 * 台账 Excel 模板与导入。
 * 模板即"可填写样例"：表头 + 一行示例 + 下拉选项 + 填写说明，导入时逐行校验，错误按行返回。
 */
@Service
public class ExcelService {
    private final OvertimeService overtime;
    private final LeaveService leave;
    private final Db db;
    private final BalanceService balance;

    public ExcelService(OvertimeService overtime, LeaveService leave, Db db, BalanceService balance) {
        this.overtime = overtime;
        this.leave = leave;
        this.db = db;
        this.balance = balance;
    }

    private static final String[] OT_HEAD = {
            "员工账号*", "姓名（核对用）", "加班日期*（yyyy-MM-dd）", "模式（加班转休/其他转休）",
            "开始时间（HH:mm）", "结束时间（HH:mm）", "打卡时间（HH:mm，选填）",
            "折算时长（其他转休必填）", "计算模式（自动/标准）", "备注"
    };
    private static final String[] LV_HEAD = {
            "员工账号*", "姓名（核对用）", "调休日期*（yyyy-MM-dd）", "开始时间（HH:mm）",
            "结束时间（HH:mm）", "计算模式（自动/标准）", "备注"
    };

    // ---------------- 模板 ----------------
    public byte[] overtimeTemplate() {
        return build(OT_HEAD, new String[]{"zhangwei", "张伟", "2026-11-24", "加班转休",
                "18:30", "21:00", "18:25", "", "自动", "版本发布值守"},
                new int[]{22, 14, 22, 20, 16, 16, 22, 22, 18, 30},
                new int[]{3, 8}, new String[][]{{"加班转休", "其他转休"}, {"自动", "标准"}});
    }

    public byte[] leaveTemplate() {
        return build(LV_HEAD, new String[]{"zhangwei", "张伟", "2026-11-25", "09:00",
                "18:00", "自动", "家中有事，使用 7.5 小时"},
                new int[]{22, 14, 22, 16, 16, 18, 34},
                new int[]{5}, new String[][]{{"自动", "标准"}});
    }

    private byte[] build(String[] head, String[] sample, int[] widths, int[] dropCols, String[][] dropOptions) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet ws = wb.createSheet("导入数据");
            CellStyle headStyle = wb.createCellStyle();
            Font hf = wb.createFont();
            hf.setBold(true);
            hf.setColor(IndexedColors.WHITE.getIndex());
            headStyle.setFont(hf);
            headStyle.setFillForegroundColor(IndexedColors.ROYAL_BLUE.getIndex());
            headStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headStyle.setAlignment(HorizontalAlignment.CENTER);
            headStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            Row hr = ws.createRow(0);
            hr.setHeightInPoints(34);
            for (int i = 0; i < head.length; i++) {
                Cell c = hr.createCell(i);
                c.setCellValue(head[i]);
                c.setCellStyle(headStyle);
                ws.setColumnWidth(i, widths[i] * 256);
            }

            Row sr = ws.createRow(1);
            CellStyle sampleStyle = wb.createCellStyle();
            Font gray = wb.createFont();
            gray.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
            gray.setItalic(true);
            sampleStyle.setFont(gray);
            for (int i = 0; i < sample.length; i++) {
                Cell c = sr.createCell(i);
                c.setCellValue(sample[i]);
                c.setCellStyle(sampleStyle);
            }

            for (int k = 0; k < dropCols.length; k++) {
                DataValidationHelper helper = ws.getDataValidationHelper();
                DataValidationConstraint cons = helper.createExplicitListConstraint(dropOptions[k]);
                DataValidation dv = helper.createValidation(cons,
                        new CellRangeAddressList(1, 500, dropCols[k], dropCols[k]));
                dv.setShowErrorBox(true);
                ws.addValidationData(dv);
            }

            XSSFSheet note = wb.createSheet("填写说明");
            String[][] notes = {
                    {"字段", "说明"},
                    {"员工账号", "必填，填写登录账号（不确定可先填姓名，系统会提示）"},
                    {"加班日期", "必填，格式 yyyy-MM-dd；只能填今天及以前"},
                    {"模式", "加班转休：按开始/结束时间自动算；其他转休：直接填折算时长"},
                    {"开始/结束时间", "24 小时制 HH:mm；加班结束早于开始视为跨零点"},
                    {"打卡时间", "选填，仅记录，不参与计算"},
                    {"计算模式", "自动（默认）：扣除 12:30-14:00、18:00-18:30 休息时段；标准：不扣除，备注必填"},
                    {"备注", "计算模式选「标准」时必填，需说明休息时间未休息的原因"},
                    {"重复校验", "同一员工同一天同一开始时间只允许一条，重复行会整行报错"}
            };
            CellStyle ns = wb.createCellStyle();
            Font nb = wb.createFont();
            nb.setBold(true);
            ns.setFont(nb);
            for (int i = 0; i < notes.length; i++) {
                Row r = note.createRow(i);
                r.createCell(0).setCellValue(notes[i][0]);
                r.createCell(1).setCellValue(notes[i][1]);
                if (i == 0) {
                    r.getCell(0).setCellStyle(ns);
                    r.getCell(1).setCellStyle(ns);
                }
            }
            note.setColumnWidth(0, 18 * 256);
            note.setColumnWidth(1, 70 * 256);

            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new BizException("模板生成失败：" + e.getMessage());
        }
    }

    // ---------------- 导入 ----------------
    /** 两阶段导入：先全部校验，任一行失败则整批不落库并返回全部错误（P2-03）。 */
    @org.springframework.transaction.annotation.Transactional
    public Map<String, Object> importOvertime(MultipartFile file) {
        List<Map<String, Object>> errors = new ArrayList<>();
        List<OvertimeService.OtReq> todo = new ArrayList<>();
        int total = 0;
        try (InputStream in = file.getInputStream(); Workbook wb = WorkbookFactory.create(in)) {
            Sheet ws = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            for (int i = 1; i <= ws.getLastRowNum(); i++) {
                Row row = ws.getRow(i);
                if (row == null) continue;
                String account = cell(row, 0, fmt);
                if (account.isBlank()) continue;
                if (i == 1 && account.equalsIgnoreCase("zhangwei")) continue;
                total++;
                try {
                    Long uid = resolveUser(account, cell(row, 1, fmt));
                    String modeText = cell(row, 3, fmt);
                    if (modeText.isBlank()) throw new BizException("请填写模式（加班转休/其他转休）");
                    if (!modeText.contains("加班") && !modeText.contains("其他"))
                        throw new BizException("模式列内容不正确，应填：加班转休 / 其他转休");
                    String mode = modeText.contains("其他") ? "MANUAL" : "OVERTIME";
                    Double manualHours = parseDouble(cell(row, 7, fmt));
                    String calc = cell(row, 8, fmt);
                    if (calc.isBlank()) throw new BizException("请填写计算模式（自动/标准）");
                    OvertimeService.OtReq req = new OvertimeService.OtReq(
                            uid, cell(row, 2, fmt), mode, cell(row, 4, fmt), cell(row, 5, fmt),
                            cell(row, 6, fmt), manualHours, cell(row, 9, fmt), null, normalizeMode(calc));
                    overtime.prepare(req);                    // 只校验，不落库
                    todo.add(req);
                } catch (Exception e) {
                    errors.add(Map.of("row", i + 1, "msg", brief(e.getMessage())));
                }
            }
        } catch (Exception e) {
            throw new BizException("文件解析失败，请使用系统提供的模板：" + e.getMessage());
        }
        if (!errors.isEmpty()) return result(total, 0, errors);   // 整批失败
        int ok = 0;
        for (OvertimeService.OtReq req : todo) {
            overtime.create(req, "IMPORT");
            ok++;
        }
        return result(total, ok, errors);
    }

    @org.springframework.transaction.annotation.Transactional
    public Map<String, Object> importLeave(MultipartFile file) {
        List<Map<String, Object>> errors = new ArrayList<>();
        List<LeaveService.LvReq> todo = new ArrayList<>();
        Map<Long, Double> used = new LinkedHashMap<>();
        int total = 0;
        try (InputStream in = file.getInputStream(); Workbook wb = WorkbookFactory.create(in)) {
            Sheet ws = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            for (int i = 1; i <= ws.getLastRowNum(); i++) {
                Row row = ws.getRow(i);
                if (row == null) continue;
                String account = cell(row, 0, fmt);
                if (account.isBlank()) continue;
                if (i == 1 && account.equalsIgnoreCase("zhangwei")) continue;
                total++;
                try {
                    Long uid = resolveUser(account, cell(row, 1, fmt));
                    String calc = cell(row, 5, fmt);
                    if (calc.isBlank()) throw new BizException("请填写计算模式（自动/标准）");
                    LeaveService.LvReq req = new LeaveService.LvReq(uid, cell(row, 2, fmt), cell(row, 3, fmt),
                            cell(row, 4, fmt), cell(row, 6, fmt), null, normalizeMode(calc));
                    Map<String, Object> v = leave.prepare(req);
                    double h = ((Number) v.get("hours")).doubleValue();
                    // 同一员工多行累计，逐行校验余额，避免"单行够、合计超"
                    used.merge(uid, h, Double::sum);
                    Map<String, Object> t = balanceTotals(uid);
                    double avail = ((Number) t.getOrDefault("balance", 0.0)).doubleValue();
                    if (used.get(uid) > avail + 1e-6)
                        throw new BizException("余额不足：可用 " + round(avail) + " 小时，本次合计需要 "
                                + round(used.get(uid)) + " 小时");
                    todo.add(req);
                } catch (Exception e) {
                    errors.add(Map.of("row", i + 1, "msg", brief(e.getMessage())));
                }
            }
        } catch (Exception e) {
            throw new BizException("文件解析失败，请使用系统提供的模板：" + e.getMessage());
        }
        if (!errors.isEmpty()) return result(total, 0, errors);
        int ok = 0;
        for (LeaveService.LvReq req : todo) {
            leave.create(req, "IMPORT");
            ok++;
        }
        return result(total, ok, errors);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> balanceTotals(Long uid) {
        return (Map<String, Object>) db.one("SELECT 0 AS dummy", new MapSqlParameterSource()) != null
                ? balance.totals(uid) : Map.of();
    }

    private static double round(double v) { return Math.round(v * 100) / 100.0; }

    // ---------------- 导出 ----------------
    public byte[] exportOvertime(Map<String, Object> filter) {
        List<Map<String, Object>> rows = overtime.exportRows(filter);
        String[] head = {"单号", "姓名", "部门", "岗位", "日期", "日类型", "开始", "结束", "打卡时间",
                "加班时长", "扣除休息", "折算系数", "折算时长", "模式", "计算模式", "状态", "备注"};
        List<Object[]> data = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            data.add(new Object[]{Db.str(r, "bizNo"), Db.str(r, "name"), Db.str(r, "department"),
                    Db.str(r, "position"), Db.str(r, "overtimeDate"), dayTypeLabel(Db.str(r, "dayType")),
                    hhmm(r.get("startTime")), hhmm(r.get("endTime")), hhmm(r.get("clockTime")),
                    Db.num(r, "rawHours"), Db.num(r, "deductedHours"), r.get("ratio"),
                    Db.num(r, "convertedHours"),
                    "MANUAL".equals(Db.str(r, "mode")) ? "其他转休" : "加班转休",
                    "MANUAL".equals(Db.str(r, "mode")) ? "—" : ("STANDARD".equals(Db.str(r, "calcMode")) ? "标准" : "自动"),
                    "VOID".equals(Db.str(r, "status")) ? "已作废" : "正常",
                    Db.str(r, "remark")});
        }
        return table("加班台账", head, data,
                new int[]{18, 10, 14, 18, 12, 12, 8, 8, 10, 10, 10, 10, 10, 12, 10, 10, 30});
    }

    public byte[] exportLeave(Map<String, Object> filter) {
        List<Map<String, Object>> rows = leave.exportRows(filter);
        String[] head = {"单号", "姓名", "部门", "岗位", "日期", "开始", "结束", "区间时长",
                "扣除午休", "使用时长", "计算模式", "状态", "备注"};
        List<Object[]> data = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            data.add(new Object[]{Db.str(r, "bizNo"), Db.str(r, "name"), Db.str(r, "department"),
                    Db.str(r, "position"), Db.str(r, "useDate"), hhmm(r.get("startTime")),
                    hhmm(r.get("endTime")), Db.num(r, "rawHours"), Db.num(r, "deductedHours"),
                    Db.num(r, "hours"),
                    "MANUAL".equals(Db.str(r, "mode")) ? "—" : ("STANDARD".equals(Db.str(r, "calcMode")) ? "标准" : "自动"),
                    "VOID".equals(Db.str(r, "status")) ? "已作废" : "正常",
                    Db.str(r, "remark")});
        }
        return table("调休台账", head, data,
                new int[]{18, 10, 14, 18, 12, 8, 8, 10, 10, 10, 10, 10, 30});
    }

    private byte[] table(String sheetName, String[] head, List<Object[]> rows, int[] widths) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet ws = wb.createSheet(sheetName);
            CellStyle hs = wb.createCellStyle();
            Font hf = wb.createFont();
            hf.setBold(true);
            hf.setColor(IndexedColors.WHITE.getIndex());
            hs.setFont(hf);
            hs.setFillForegroundColor(IndexedColors.ROYAL_BLUE.getIndex());
            hs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            hs.setAlignment(HorizontalAlignment.CENTER);
            Row hr = ws.createRow(0);
            hr.setHeightInPoints(28);
            for (int i = 0; i < head.length; i++) {
                Cell c = hr.createCell(i);
                c.setCellValue(head[i]);
                c.setCellStyle(hs);
                ws.setColumnWidth(i, widths[Math.min(i, widths.length - 1)] * 256);
            }
            int r = 1;
            for (Object[] row : rows) {
                Row rr = ws.createRow(r++);
                for (int i = 0; i < row.length; i++) {
                    Cell c = rr.createCell(i);
                    Object v = row[i];
                    if (v instanceof Number n) c.setCellValue(n.doubleValue());
                    else c.setCellValue(v == null ? "" : String.valueOf(v));
                }
            }
            ws.createFreezePane(0, 1);
            ws.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, Math.max(1, rows.size()), 0, head.length - 1));
            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new BizException("导出失败：" + e.getMessage());
        }
    }

    private static String dayTypeLabel(String t) {
        return switch (t == null ? "" : t) {
            case "WORKDAY" -> "法定工作日";
            case "RESTDAY" -> "法定休息日";
            case "HOLIDAY", "LEGAL" -> "法定节假日";
            case "MAKEUP" -> "补班日";
            default -> t == null ? "" : t;
        };
    }

    private static String hhmm(Object o) {
        String s = o == null ? "" : String.valueOf(o);
        return s.length() >= 5 ? s.substring(0, 5) : s;
    }

    private Map<String, Object> result(int total, int ok, List<Map<String, Object>> errors) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", total);
        m.put("success", ok);
        m.put("failed", errors.size());
        m.put("errors", errors.size() > 100 ? errors.subList(0, 100) : errors);
        return m;
    }

    private static String normalizeMode(String s) {
        return (s != null && s.contains("标准")) ? RuleService.STANDARD : RuleService.AUTO;
    }

    private static String brief(String msg) {
        if (msg == null) return "未知错误";
        return msg.length() > 160 ? msg.substring(0, 160) : msg;
    }

    /** 先按账号找，找不到再按姓名唯一匹配。 */
    private Long resolveUser(String account, String name) {
        Map<String, Object> u = db.one("SELECT id FROM users WHERE username = :a",
                new MapSqlParameterSource("a", account));
        if (u != null) return Db.lng(u, "id");
        if (name != null && !name.isBlank()) {
            List<Map<String, Object>> list = db.list("SELECT id FROM users WHERE name = :n AND status = 'ACTIVE'",
                    new MapSqlParameterSource("n", name));
            if (list.size() == 1) return Db.lng(list.get(0), "id");
            if (list.size() > 1) throw new BizException("姓名「" + name + "」对应多个账号，请改填账号");
        }
        throw new BizException("找不到员工账号「" + account + "」");
    }

    /** 单元格取值：兼容日期、时间小数与文本。 */
    private static String cell(Row row, int idx, DataFormatter fmt) {
        Cell c = row.getCell(idx);
        if (c == null) return "";
        if (c.getCellType() == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(c)) {
                Date d = c.getDateCellValue();
                java.time.LocalDateTime dt = new java.util.Date(d.getTime()).toInstant()
                        .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
                if (dt.getYear() <= 1900) return String.format("%02d:%02d", dt.getHour(), dt.getMinute());
                if (dt.getHour() == 0 && dt.getMinute() == 0) return dt.toLocalDate().toString();
                return String.format("%s %02d:%02d", dt.toLocalDate(), dt.getHour(), dt.getMinute());
            }
            double v = c.getNumericCellValue();
            if (v > 0 && v < 1) {                        // 纯时间写成小数
                int mins = (int) Math.round(v * 1440);
                return String.format("%02d:%02d", mins / 60, mins % 60);
            }
            return fmt.formatCellValue(c).trim();
        }
        String s = fmt.formatCellValue(c).trim();
        if (s.matches("\\d{4}/\\d{1,2}/\\d{1,2}")) {
            String[] p = s.split("/");
            return String.format("%s-%02d-%02d", p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        }
        if (s.matches("\\d{1,2}:\\d{2}:\\d{2}")) return s.substring(0, 5);
        return s;
    }

    private static Double parseDouble(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Double.parseDouble(s); } catch (Exception e) { return null; }
    }
}
