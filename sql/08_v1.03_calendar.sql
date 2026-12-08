-- =============================================================
-- v1.03 日历口径调整
-- 1) 取消 LEGAL 类型，历史值并入 HOLIDAY
-- 2) 导入 2026 年法定节假日与补班日（依据国办发明电〔2025〕7号）
-- 说明：日历变更后由应用层重算历史加班记录，本脚本只负责数据归口。
-- =============================================================

USE tiaoxiu_v4;

-- 1. LEGAL -> HOLIDAY
UPDATE holidays SET type = 'HOLIDAY' WHERE type = 'LEGAL';

-- 2. 2026 年放假（HOLIDAY）与补班（MAKEUP）
-- 元旦 1/1-1/3，1/4 上班
INSERT INTO holidays (`date`, `type`, name, official_type, auto) VALUES
('2026-01-01','HOLIDAY','元旦','HOLIDAY',0),
('2026-01-02','HOLIDAY','元旦假期','HOLIDAY',0),
('2026-01-03','HOLIDAY','元旦假期','HOLIDAY',0),
('2026-01-04','MAKEUP','元旦调休上班','MAKEUP',0),

-- 春节 2/15-2/23，2/14、2/28 上班
('2026-02-15','HOLIDAY','春节','HOLIDAY',0),
('2026-02-16','HOLIDAY','春节','HOLIDAY',0),
('2026-02-17','HOLIDAY','春节','HOLIDAY',0),
('2026-02-18','HOLIDAY','春节','HOLIDAY',0),
('2026-02-19','HOLIDAY','春节','HOLIDAY',0),
('2026-02-20','HOLIDAY','春节','HOLIDAY',0),
('2026-02-21','HOLIDAY','春节','HOLIDAY',0),
('2026-02-22','HOLIDAY','春节','HOLIDAY',0),
('2026-02-23','HOLIDAY','春节','HOLIDAY',0),
('2026-02-14','MAKEUP','春节调休上班','MAKEUP',0),
('2026-02-28','MAKEUP','春节调休上班','MAKEUP',0),

-- 清明 4/4-4/6
('2026-04-04','HOLIDAY','清明节','HOLIDAY',0),
('2026-04-05','HOLIDAY','清明节','HOLIDAY',0),
('2026-04-06','HOLIDAY','清明节','HOLIDAY',0),

-- 劳动节 5/1-5/5，5/9 上班
('2026-05-01','HOLIDAY','劳动节','HOLIDAY',0),
('2026-05-02','HOLIDAY','劳动节','HOLIDAY',0),
('2026-05-03','HOLIDAY','劳动节','HOLIDAY',0),
('2026-05-04','HOLIDAY','劳动节','HOLIDAY',0),
('2026-05-05','HOLIDAY','劳动节','HOLIDAY',0),
('2026-05-09','MAKEUP','劳动节调休上班','MAKEUP',0),

-- 端午 6/19-6/21
('2026-06-19','HOLIDAY','端午节','HOLIDAY',0),
('2026-06-20','HOLIDAY','端午节','HOLIDAY',0),
('2026-06-21','HOLIDAY','端午节','HOLIDAY',0),

-- 中秋 9/25-9/27
('2026-09-25','HOLIDAY','中秋节','HOLIDAY',0),
('2026-09-26','HOLIDAY','中秋节','HOLIDAY',0),
('2026-09-27','HOLIDAY','中秋节','HOLIDAY',0),

-- 国庆 10/1-10/7，9/20、10/10 上班
('2026-10-01','HOLIDAY','国庆节','HOLIDAY',0),
('2026-10-02','HOLIDAY','国庆节','HOLIDAY',0),
('2026-10-03','HOLIDAY','国庆节','HOLIDAY',0),
('2026-10-04','HOLIDAY','国庆节','HOLIDAY',0),
('2026-10-05','HOLIDAY','国庆节','HOLIDAY',0),
('2026-10-06','HOLIDAY','国庆节','HOLIDAY',0),
('2026-10-07','HOLIDAY','国庆节','HOLIDAY',0),
('2026-09-20','MAKEUP','国庆调休上班','MAKEUP',0),
('2026-10-10','MAKEUP','国庆调休上班','MAKEUP',0)

ON DUPLICATE KEY UPDATE `type` = VALUES(`type`), name = VALUES(name),
                        official_type = VALUES(official_type), auto = 0;

-- 3. 校验
SELECT type, COUNT(*) FROM holidays GROUP BY type;
