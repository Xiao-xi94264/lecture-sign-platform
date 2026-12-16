-- =====================================================================
-- 07 大数据量接入：数据来源标记 + 导入所需索引
--
-- 背景：为了让演示库有百万级数据，讲座元数据来自 Crossref 公开 API
-- （type=proceedings-article，真实会议/报告条目），报名与签到记录由生成器仿真。
-- 两者必须能一眼区分，否则答辩时说不清哪条是真的。
--
-- data_source 取值：
--   SEED           —— 原种子数据（手工录入的演示条目）
--   REAL_METADATA  —— Crossref 抓取的真实会议元数据（DOI 可回溯）
--   SIMULATED      —— 生成器造出来的报名/签到/评价
-- =====================================================================

ALTER TABLE lecture
    ADD COLUMN data_source VARCHAR(20) NOT NULL DEFAULT 'SEED' COMMENT '数据来源 SEED/REAL_METADATA/SIMULATED' AFTER description,
    ADD COLUMN source_id VARCHAR(150) NULL COMMENT '外部来源标识（Crossref DOI）' AFTER data_source,
    ADD COLUMN event_name VARCHAR(200) NULL COMMENT '所属会议/报告系列名称' AFTER source_id,
    ADD COLUMN event_location VARCHAR(150) NULL COMMENT '会议举办地（真实城市，可能与校园场地不同）' AFTER event_name;

UPDATE lecture SET data_source = 'SEED' WHERE data_source = 'SEED';

ALTER TABLE lecture ADD KEY idx_lecture_data_source (data_source);

ALTER TABLE registration
    ADD COLUMN data_source VARCHAR(20) NOT NULL DEFAULT 'SEED' COMMENT '数据来源 SEED/SIMULATED' AFTER seat_assign_type;

ALTER TABLE registration ADD KEY idx_reg_source (data_source);

-- 百万级数据后，统计与按人检索都靠这几条复合索引
ALTER TABLE checkin_record ADD KEY idx_checkin_lecture_time (lecture_id, checkin_time);
ALTER TABLE feedback ADD KEY idx_feedback_lecture (lecture_id);

-- 按学号查人是高频入口，sys_user.student_no 原来是普通索引，这里确认存在复合索引
ALTER TABLE sys_user ADD KEY idx_user_role (role_code, status);
