-- =============================================================
-- 05_venue_seat_route.sql
-- 域：场地 / 座位 / 安全路线（本次新增）
-- 表：venue、venue_seat、venue_route，并给 lecture / registration 加列
-- 约定与全组一致：BIGINT 主键 + 雪花、DATETIME、deleted 逻辑删除、utf8mb4_0900_ai_ci
-- 本文件不写 CREATE DATABASE / USE，库名由命令行指定
-- =============================================================

-- -------------------------------------------------------------
-- 场地：教室 / 讲堂 / 报告厅
-- capacity 是"可容纳人数"，grid_rows × grid_cols 是座位图的物理排布。
-- 两者可以不等：报告厅可能只有部分座位参与线上选座（grid 表示可选区）。
-- -------------------------------------------------------------
CREATE TABLE `venue` (
  `id`          BIGINT       NOT NULL                   COMMENT '主键（雪花；seed 用 1001~1003）',
  `name`        VARCHAR(80)  NOT NULL                   COMMENT '场地名称，如「明德楼 A301」',
  `building`    VARCHAR(50)  NOT NULL                   COMMENT '楼栋',
  `floor`       INT          NOT NULL DEFAULT 1         COMMENT '楼层',
  `room_no`     VARCHAR(20)  NOT NULL                   COMMENT '房间号',
  `type`        TINYINT      NOT NULL DEFAULT 1         COMMENT '1 教室 2 讲堂 3 报告厅',
  `capacity`    INT          NOT NULL                   COMMENT '可容纳人数',
  `grid_rows`   INT          NOT NULL DEFAULT 6         COMMENT '座位图行数',
  `grid_cols`   INT          NOT NULL DEFAULT 10        COMMENT '座位图列数',
  `facilities`  VARCHAR(200) DEFAULT NULL               COMMENT '设施：投影/音响/话筒/无障碍通道等，逗号分隔',
  `status`      TINYINT      NOT NULL DEFAULT 1         COMMENT '1 可用 0 停用',
  `deleted`     TINYINT      NOT NULL DEFAULT 0         COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_capacity` (`status`, `capacity`),
  KEY `idx_type` (`type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地（教室/讲堂/报告厅）';

-- -------------------------------------------------------------
-- 座位：按 venue 的 grid_rows × grid_cols 生成，seat_no 形如 A1 / B12
-- zone 由行号推导：前 1/3 前区、中 1/3 中区、后 1/3 后区
-- 唯一键 venue_id + seat_no：并发选座时数据库兜底，不会出现两个同号座位
-- -------------------------------------------------------------
CREATE TABLE `venue_seat` (
  `id`          BIGINT      NOT NULL                   COMMENT '主键（雪花）',
  `venue_id`    BIGINT      NOT NULL                   COMMENT '场地ID，物理外键 → venue.id',
  `seat_no`     VARCHAR(10) NOT NULL                   COMMENT '座位号，如 A1 / B12',
  `row_no`      INT         NOT NULL                   COMMENT '行号，从 1 开始',
  `col_no`      INT         NOT NULL                   COMMENT '列号，从 1 开始',
  `zone`        VARCHAR(10) NOT NULL DEFAULT '中区'    COMMENT '前区/中区/后区',
  `seat_type`   TINYINT     NOT NULL DEFAULT 1         COMMENT '1 普通 2 靠过道 3 无障碍',
  `status`      TINYINT     NOT NULL DEFAULT 1         COMMENT '1 可选 0 停用',
  `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_venue_seat` (`venue_id`, `seat_no`),
  KEY `idx_venue_row` (`venue_id`, `row_no`, `col_no`),
  CONSTRAINT `fk_seat_venue`
    FOREIGN KEY (`venue_id`) REFERENCES `venue` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地座位（选座图）';

-- -------------------------------------------------------------
-- 安全路线：进出场、紧急疏散、洗手间
-- path_json 存示意图上的折线坐标，形如 "12,80;30,60;48,45"（画布 0~100 归一化坐标）
-- 前端用 SVG 直连这些点画路线，不依赖任何地图服务，离线可演示
-- -------------------------------------------------------------
CREATE TABLE `venue_route` (
  `id`          BIGINT       NOT NULL                  COMMENT '主键（雪花）',
  `venue_id`    BIGINT       NOT NULL                  COMMENT '场地ID，物理外键 → venue.id',
  `route_type`  VARCHAR(16)  NOT NULL                  COMMENT 'ENTRY 入场 / SEAT 入座 / EXIT 退场 / EMERGENCY 紧急疏散 / TOILET 洗手间',
  `name`        VARCHAR(60)  NOT NULL                  COMMENT '路线名称，如「A 门主入口 → 前区」',
  `direction`   VARCHAR(300) DEFAULT NULL              COMMENT '文字指引（给不看图的人）',
  `path_json`   VARCHAR(500) NOT NULL                  COMMENT '折线坐标 "x1,y1;x2,y2;..."，0~100 归一化',
  `color`       VARCHAR(16)  NOT NULL DEFAULT '#409EFF' COMMENT '路线颜色，区分不同类型',
  `sort`        INT          NOT NULL DEFAULT 0        COMMENT '同类路线排序',
  `status`      TINYINT      NOT NULL DEFAULT 1        COMMENT '1 启用 0 停用',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_venue_type` (`venue_id`, `route_type`, `sort`),
  CONSTRAINT `fk_route_venue`
    FOREIGN KEY (`venue_id`) REFERENCES `venue` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地安全进出与洗手间路线';

-- -------------------------------------------------------------
-- 讲座绑定场地：讲座发布时由主办方挑选教室/讲堂，容量以场地为准
-- 可空：历史讲座未绑定场地时退化为 lecture.location 文本
-- -------------------------------------------------------------
ALTER TABLE `lecture`
  ADD COLUMN `venue_id` BIGINT DEFAULT NULL COMMENT '场地ID，物理外键 → venue.id（2026-12-10 新增）' AFTER `location`,
  ADD KEY `idx_venue` (`venue_id`),
  ADD CONSTRAINT `fk_lecture_venue`
    FOREIGN KEY (`venue_id`) REFERENCES `venue` (`id`)
    ON DELETE SET NULL ON UPDATE CASCADE;

-- -------------------------------------------------------------
-- 报名单绑定座位：seat_no 为空表示"未选座"
-- seat_assign_type 记录来源：SELF 自选 / RANDOM 系统随机 / NULL 未分配
-- 唯一键 (lecture_id, seat_no)：同一场讲座一个座位只能有一个人，
--   并发选座时后到者直接撞键，比"先查再插"更可靠（MySQL 唯一索引允许多个 NULL）
-- -------------------------------------------------------------
ALTER TABLE `registration`
  ADD COLUMN `seat_no` VARCHAR(10) DEFAULT NULL COMMENT '座位号；NULL 表示未选座' AFTER `queue_no`,
  ADD COLUMN `seat_assign_type` VARCHAR(10) DEFAULT NULL COMMENT 'SELF 自选 / RANDOM 系统随机' AFTER `seat_no`,
  ADD UNIQUE KEY `uk_lecture_seat` (`lecture_id`, `seat_no`);
