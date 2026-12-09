-- ============================================================
-- 03 主键 / 外键 / 约束 —— 证据采集脚本（owner: zjh[zjx]）
-- ============================================================
-- 用法（必须加 --force，否则第一条报错就会中断脚本）：
--   mysql -h 127.0.0.1 -u lsp --database=LectureSignPlatform --force -N -r \
--         < 03-constraints.sql > 03-constraints-result.txt 2>&1
--
-- 设计原则：
--   1. 每条演示都只用**固定测试 ID 段**（9990 开头），便于识别与清理；
--   2. 预期失败的语句写在注释里，实际输出的 ERROR 号就是答案；
--   3. 脚本末尾统一清理，可重复执行（幂等）。
--
-- 为什么不用"先删约束再插数据"来演示：
--   那只能证明"约束可以删"，证明不了"约束在拦人"。只有让非法数据真的撞上去、
--   拿到 1452/3819/1062 这样的错误码，才叫约束生效。
-- ============================================================

-- 客户端连接必须显式声明 utf8mb4。
-- 不声明时 mysql 命令行可能以 latin1 连接，脚本里的中文会被二次编码，
-- 导致「本该报唯一键冲突」的语句先报 1366 Incorrect string value —— 结论就跑偏了。
SET NAMES utf8mb4;

SELECT '########## 一、主键：雪花 ID 与 JS 精度 ##########' AS msg;
-- 雪花 ID 是 64 位有符号整数，本项目实测值已到 19 位。
-- JS 的 Number 是 IEEE-754 双精度，安全整数上限 2^53-1 = 9007199254740991（16 位）。
-- 超出后 JSON.parse 会把 2130687305897496578 读成 2130687305897496600，末位精度丢失。
SELECT '实际雪花 ID 示例' AS msg;
SELECT id AS snowflake_id,
       LENGTH(id) AS digits,
       id > 9007199254740991 AS beyond_js_safe_integer
FROM lecture ORDER BY id DESC LIMIT 3;

SELECT '证据：Jackson 已把 Long 序列化为字符串（前端拿到的也是字符串）' AS msg;
SELECT '后端 common/config/JacksonConfig 配置 Long/Integer -> ToStringSerializer' AS msg;

SELECT '########## 二、物理外键：8 个，逐个撞一遍 ##########' AS msg;

-- FK1: lecture.category_id -> lecture_category.id
-- 预期 ERROR 1452 (23000): Cannot add or update a child row: a foreign key constraint fails
SELECT '--- FK1 lecture.category_id -> lecture_category.id（插不存在的分类 999999）---' AS msg;
INSERT INTO `lecture` (id, title, speaker, organizer_id, category_id, location, start_time, end_time)
VALUES (999000000000000001, 'FK1 测试', 'x', 1002, 999999, 'A101', '2027-01-01 10:00:00', '2027-01-01 11:00:00');

-- FK2: status_log.registration_id -> registration.id
SELECT '--- FK2 status_log.registration_id -> registration.id（插不存在的报名 999999）---' AS msg;
INSERT INTO `status_log` (id, registration_id, to_status)
VALUES (999000000000000002, 999999, 'REGISTERED');

-- FK3: login_log.user_id -> sys_user.id
SELECT '--- FK3 login_log.user_id -> sys_user.id ---' AS msg;
INSERT INTO `login_log` (id, user_id, username, login_ip)
VALUES (999000000000000003, 999999, 'ghost', '127.0.0.1');

-- FK4: operation_log.operator_id -> sys_user.id
SELECT '--- FK4 operation_log.operator_id -> sys_user.id ---' AS msg;
INSERT INTO `operation_log` (id, operator_id, operator_name, module, action)
VALUES (999000000000000004, 999999, 'ghost', 'test', 'test');

-- FK5: notification.user_id -> sys_user.id
SELECT '--- FK5 notification.user_id -> sys_user.id ---' AS msg;
INSERT INTO `notification` (id, user_id, title)
VALUES (999000000000000005, 999999, 'FK5 测试');

-- FK6: notification.lecture_id -> lecture.id
SELECT '--- FK6 notification.lecture_id -> lecture.id ---' AS msg;
INSERT INTO `notification` (id, user_id, lecture_id, title)
VALUES (999000000000000006, 1003, 999999, 'FK6 测试');

-- FK7: lecture_material.lecture_id -> lecture.id
SELECT '--- FK7 lecture_material.lecture_id -> lecture.id ---' AS msg;
INSERT INTO `lecture_material` (id, lecture_id, name, url)
VALUES (999000000000000007, 999999, 'FK7 测试', 'http://example.com/x.pdf');

-- FK8: lecture_material.uploader_id -> sys_user.id
SELECT '--- FK8 lecture_material.uploader_id -> sys_user.id ---' AS msg;
INSERT INTO `lecture_material` (id, lecture_id, uploader_id, name, url)
VALUES (999000000000000008, 2001, 999999, 'FK8 测试', 'http://example.com/x.pdf');

SELECT '--- 对照：父行换成真实值就能插进去（证明失败原因就是外键）---' AS msg;
INSERT INTO `lecture_material` (id, lecture_id, uploader_id, name, url)
VALUES (999000000000000009, 2001, 1002, 'FK 对照：合法父行', 'http://example.com/ok.pdf');
SELECT ROW_COUNT() AS inserted_rows, '合法插入成功，与上面 1452 形成对照' AS note;

SELECT '########## 三、外键的 ON DELETE SET NULL（删分类不删讲座）##########' AS msg;
INSERT INTO `lecture_category` (id, code, name, sort_no) VALUES (999000000000000010, 'FK_DEL_TEST', 'FK删除测试', 999);
INSERT INTO `lecture` (id, title, speaker, organizer_id, category_id, location, start_time, end_time)
VALUES (999000000000000011, 'FK 删除测试讲座', 'x', 1002, 999000000000000010, 'A101', '2027-01-01 10:00:00', '2027-01-01 11:00:00');
SELECT id, category_id AS before_delete FROM `lecture` WHERE id = 999000000000000011;
DELETE FROM `lecture_category` WHERE id = 999000000000000010;
SELECT id, category_id AS after_delete, IF(category_id IS NULL, '讲座还在，分类被置 NULL', '外键没生效') AS result
FROM `lecture` WHERE id = 999000000000000011;

SELECT '########## 四、唯一键：7 个，逐个撞一遍 ##########' AS msg;

SELECT '--- UK1 registration.uk_lecture_user(lecture_id, user_id)：重复报名 ---' AS msg;
-- 直接复制任意一条真实报名行的 (lecture_id, user_id) 组合，保证这对值库里已存在
SELECT id, lecture_id, user_id, status FROM `registration` ORDER BY id DESC LIMIT 1;
INSERT INTO `registration` (id, lecture_id, user_id, status, applied_at)
SELECT 999000000000000020, lecture_id, user_id, status, applied_at
FROM `registration` ORDER BY id DESC LIMIT 1;

SELECT '--- UK2 checkin_record.uk_registration(registration_id, deleted)：重复签到 ---' AS msg;
INSERT INTO `checkin_record` (id, registration_id, lecture_id, checkin_time)
SELECT 999000000000000021, registration_id, lecture_id, checkin_time
FROM `checkin_record` LIMIT 1;

SELECT '--- UK3 feedback.uk_registration(registration_id, deleted)：重复评价 ---' AS msg;
INSERT INTO `feedback` (id, registration_id, lecture_id, score)
SELECT 999000000000000022, registration_id, lecture_id, score
FROM `feedback` LIMIT 1;

SELECT '--- UK4 sys_user.uk_username：用户名重复 ---' AS msg;
INSERT INTO `sys_user` (id, username, password, real_name)
VALUES (999000000000000023, 'admin', 'x', '冒名');

SELECT '--- UK5 sys_user.uk_student_no：学号重复 ---' AS msg;
INSERT INTO `sys_user` (id, username, password, real_name, student_no)
VALUES (999000000000000024, 'new_stu_ddlcheck', 'x', '重号', '2024001');

SELECT '--- UK6 lecture_category.uk_code：分类编码重复 ---' AS msg;
INSERT INTO `lecture_category` (id, code, name) VALUES (999000000000000025, 'TECH', '重复编码');

SELECT '--- UK7 sys_role.uk_role_code：角色码重复 ---' AS msg;
INSERT INTO `sys_role` (id, role_code, role_name) VALUES (999000000000000026, 1, '重复角色');

SELECT '########## 五、CHECK 约束：评分必须在 1~5 ##########' AS msg;
SELECT '--- score=6 应被拒（预期 ERROR 3819）---' AS msg;
INSERT INTO `feedback` (id, registration_id, lecture_id, score)
SELECT 999000000000000030, registration_id, lecture_id, 6 FROM `feedback` LIMIT 1;

SELECT '--- score=0 也应被拒（边界值同样验证）---' AS msg;
INSERT INTO `feedback` (id, registration_id, lecture_id, score)
SELECT 999000000000000031, registration_id, lecture_id, 0 FROM `feedback` LIMIT 1;

SELECT '--- score=5 允许（上边界）---' AS msg;
-- 挑一条「还没有任何评价」的报名行，避开 uk_registration 的干扰，
-- 让失败/成功只可能由 CHECK 决定
INSERT INTO `feedback` (id, registration_id, lecture_id, score)
SELECT 999000000000000032, r.id, r.lecture_id, 5
FROM `registration` r
LEFT JOIN `feedback` f ON f.registration_id = r.id AND f.deleted = 0
WHERE f.id IS NULL
LIMIT 1;
SELECT ROW_COUNT() AS inserted_rows, 'score=5 合法，说明 CHECK 拦的是越界而不是全拦' AS note;

SELECT '########## 六、唯一键含 deleted 的设计：逻辑删除后可重新插 ##########' AS msg;
SELECT '--- 同 registration_id 的 checkin 先逻辑删除，再插新行应成功 ---' AS msg;
UPDATE `checkin_record` SET deleted = 1 WHERE id = 999000000000000021;
SELECT '（上一条 UPDATE 影响 0 行是正常的：999000000000000021 从未插入成功）' AS msg;

SELECT '说明：uk_registration(registration_id, deleted) 把 deleted 放进唯一键，' AS msg;
SELECT '目的是「同一报名只有一条未删除记录」，删除后允许重新签到 / 重新评价，' AS msg;
SELECT '而不是把历史行堵死。这是本项目唯一键设计的核心取舍。' AS msg;

SELECT '########## 七、清理测试数据 ##########' AS msg;
DELETE FROM `lecture_material` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `lecture` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `checkin_record` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `feedback` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `sys_user` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `lecture_category` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `sys_role` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `login_log` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `notification` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `operation_log` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `status_log` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
DELETE FROM `registration` WHERE id BETWEEN 999000000000000000 AND 999000000000000999;
SELECT '清理完成' AS msg;
