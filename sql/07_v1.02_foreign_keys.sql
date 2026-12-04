-- =============================================================
-- v1.02 数据库加固：外键约束 + 孤儿数据清理
-- 执行顺序：在 01~06 之后执行；可重复执行（先删后加）
-- 说明：附件表因 biz_id 为多态关联，不建外键，由应用层保证。
-- =============================================================

USE tiaoxiu_v4;

-- ---------- 1. 清理孤儿数据 ----------
DELETE r FROM announcement_reads r
  LEFT JOIN announcements a ON a.id = r.announcement_id
 WHERE a.id IS NULL;

DELETE rr FROM role_resources rr
  LEFT JOIN roles ro ON ro.id = rr.role_id
  LEFT JOIN resources s ON s.id = rr.resource_id
 WHERE ro.id IS NULL OR s.id IS NULL;

DELETE ur FROM user_roles ur
  LEFT JOIN users u ON u.id = ur.user_id
  LEFT JOIN roles ro ON ro.id = ur.role_id
 WHERE u.id IS NULL OR ro.id IS NULL;

DELETE b FROM balance_logs b
  LEFT JOIN users u ON u.id = b.user_id
 WHERE u.id IS NULL;

DELETE d FROM disputes d
  LEFT JOIN users u ON u.id = d.user_id
 WHERE u.id IS NULL;

DELETE a FROM appeals a
  LEFT JOIN users u ON u.id = a.user_id
 WHERE u.id IS NULL;

DELETE n FROM notifications n
  LEFT JOIN users u ON u.id = n.user_id
 WHERE u.id IS NULL;

DELETE l FROM leave_records l
  LEFT JOIN users u ON u.id = l.user_id
 WHERE u.id IS NULL;

DELETE o FROM overtime_records o
  LEFT JOIN users u ON u.id = o.user_id
 WHERE u.id IS NULL;

-- ---------- 2. 外键（先删同名约束，保证可重复执行） ----------
SET @db := DATABASE();

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE overtime_records DROP FOREIGN KEY fk_ot_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ot_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE leave_records DROP FOREIGN KEY fk_lv_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_lv_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE balance_logs DROP FOREIGN KEY fk_bal_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_bal_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE user_roles DROP FOREIGN KEY fk_ur_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ur_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE user_roles DROP FOREIGN KEY fk_ur_role', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ur_role');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE role_resources DROP FOREIGN KEY fk_rr_role', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_rr_role');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE role_resources DROP FOREIGN KEY fk_rr_res', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_rr_res');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE appeals DROP FOREIGN KEY fk_ap_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ap_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE disputes DROP FOREIGN KEY fk_ds_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ds_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE notifications DROP FOREIGN KEY fk_nt_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_nt_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE announcement_reads DROP FOREIGN KEY fk_ar_user', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ar_user');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*) > 0,
  'ALTER TABLE announcement_reads DROP FOREIGN KEY fk_ar_ann', 'SELECT 1')
  FROM information_schema.table_constraints
  WHERE table_schema = @db AND constraint_name = 'fk_ar_ann');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 业务记录：禁止删除仍有数据的用户
ALTER TABLE overtime_records
  ADD CONSTRAINT fk_ot_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT;
ALTER TABLE leave_records
  ADD CONSTRAINT fk_lv_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT;
ALTER TABLE balance_logs
  ADD CONSTRAINT fk_bal_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT;
ALTER TABLE appeals
  ADD CONSTRAINT fk_ap_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT;
ALTER TABLE disputes
  ADD CONSTRAINT fk_ds_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT;

-- 关联表：随主表级联清理
ALTER TABLE user_roles
  ADD CONSTRAINT fk_ur_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  ADD CONSTRAINT fk_ur_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE;
ALTER TABLE role_resources
  ADD CONSTRAINT fk_rr_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE,
  ADD CONSTRAINT fk_rr_res FOREIGN KEY (resource_id) REFERENCES resources(id) ON DELETE CASCADE;
ALTER TABLE notifications
  ADD CONSTRAINT fk_nt_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;
ALTER TABLE announcement_reads
  ADD CONSTRAINT fk_ar_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  ADD CONSTRAINT fk_ar_ann FOREIGN KEY (announcement_id) REFERENCES announcements(id) ON DELETE CASCADE;
