-- =====================================================================
-- 06 角色界面收敛 / 场地扩容 / 座位位置描述 / 按学号工号检索
-- owner: 本次改造
--
-- 解决四件事：
--   1) 工号字段：主办方与管理员需要"按工号查举办过的讲座"，sys_user 原来只有学号；
--   2) 场地位置描述：venue 增加 location_desc，用于列表里一句话说清"在哪"；
--   3) 座位位置描述：venue_seat 增加 position_desc，输出"A区12排13列"这种口语化坐标，
--      学生看座位号 A1 是看不出在第几排第几列的；
--   4) 场地容量区间从 15 人拉到 1500 人（见 seed/06），座位沿用懒生成，不预铺。
-- =====================================================================

-- ---------- 1. 工号 ----------
ALTER TABLE sys_user
    ADD COLUMN employee_no VARCHAR(30) NULL COMMENT '工号（主办方/管理员）' AFTER student_no;
ALTER TABLE sys_user
    ADD UNIQUE KEY uk_employee_no (employee_no);

-- ---------- 2. 场地位置描述 ----------
ALTER TABLE venue
    ADD COLUMN location_desc VARCHAR(200) NULL COMMENT '位置描述（楼栋+楼层+方位）' AFTER room_no;

-- ---------- 3. 座位位置描述 ----------
ALTER TABLE venue_seat
    ADD COLUMN position_desc VARCHAR(50) NULL COMMENT '位置描述 A区12排13列' AFTER col_no;

-- 历史座位回填：区域改成 A/B/C 三段（前段 A、中段 B、后段 C），与 position_desc 口径一致
UPDATE venue_seat s
    JOIN (SELECT venue_id, MAX(row_no) AS rows_total FROM venue_seat GROUP BY venue_id) t
    ON s.venue_id = t.venue_id
SET s.zone = CASE
        WHEN s.row_no <= t.rows_total / 3.0 THEN 'A'
        WHEN s.row_no <= t.rows_total * 2 / 3.0 THEN 'B'
        ELSE 'C'
    END;

UPDATE venue_seat
SET position_desc = CONCAT(zone, '区', row_no, '排', col_no, '列');

-- 已有三处场地的位置描述
UPDATE venue SET location_desc = '明德楼 A 座 3 层东侧，电梯口右转第 2 间' WHERE id = 1001;
UPDATE venue SET location_desc = '崇文楼 1 层中庭，正门进来直走到底' WHERE id = 1002;
UPDATE venue SET location_desc = '图书馆 1 层西北角，独立入口' WHERE id = 1003;

-- ---------- 4. 检索用索引 ----------
CREATE INDEX idx_reg_user ON registration (user_id);
CREATE INDEX idx_lecture_organizer ON lecture (organizer_id);
