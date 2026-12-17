-- =============================================================
-- 05b_venue_route_fix.sql  重灌场地级路线折线（2026-12-17）
-- 背景：早期批量生成脚本把入场折线写成了「画布顶边(y=2) → 底边 → 又折回前排」，
--       视觉上等于从讲台/黑板上飞进来。这里统一按真实方位重建：
--       讲台在上方(y 12~21)，座位区 y 30~82，
--       西门/东门在左右墙 y=70，正门在后墙中间 (50,92)，后排通道 y=86。
-- 用法：mysql --user=root --password=*** --host=127.0.0.1 LectureSignPlatform < 本文件
-- =============================================================

-- 只清 ENTRY / EXIT / SEAT / EMERGENCY / TOILET 五类，保留其它自定义路线
DELETE FROM `venue_route` WHERE `route_type` IN ('ENTRY', 'EXIT', 'SEAT', 'EMERGENCY', 'TOILET');

INSERT INTO `venue_route` (`id`, `venue_id`, `route_type`, `name`, `direction`, `path_json`, `color`, `sort`)
SELECT 500000 + v.`id` * 10 + 1, v.`id`, 'ENTRY',
       CONCAT(v.`name`, ' 正门 → 前区'),
       CONCAT('从后墙中间的正门进入', v.`name`, '，进门后沿左侧过道向前走到前区，靠讲台一侧就座；讲台在前方，不需要穿过讲台'),
       '50,92;50,86;20,86;20,36;46,36', '#409EFF', 1
  FROM `venue` v WHERE v.`deleted` = 0;

INSERT INTO `venue_route` (`id`, `venue_id`, `route_type`, `name`, `direction`, `path_json`, `color`, `sort`)
SELECT 500000 + v.`id` * 10 + 2, v.`id`, 'SEAT',
       '前区 → 中区座位',
       '从前区沿左侧过道向后走，过道旁的座位扶手贴有区号与排号；中区从中段排开始',
       '46,36;20,36;20,58;40,58', '#36CFC9', 1
  FROM `venue` v WHERE v.`deleted` = 0;

INSERT INTO `venue_route` (`id`, `venue_id`, `route_type`, `name`, `direction`, `path_json`, `color`, `sort`)
SELECT 500000 + v.`id` * 10 + 3, v.`id`, 'EXIT',
       CONCAT(v.`name`, ' 散场 → 东门'),
       '散场时请沿右侧过道向后走，从东门离开；靠近后墙的座位可直接走正门，避免全挤在一条过道',
       '40,58;80,58;80,70;94,70', '#67C23A', 1
  FROM `venue` v WHERE v.`deleted` = 0;

INSERT INTO `venue_route` (`id`, `venue_id`, `route_type`, `name`, `direction`, `path_json`, `color`, `sort`)
SELECT 500000 + v.`id` * 10 + 4, v.`id`, 'EMERGENCY',
       CONCAT(v.`name`, ' 紧急疏散'),
       CONCAT('听到警报立即停止活动，西门、东门与正门同时开放，按就近原则撤离，禁止乘坐电梯，下楼后到', v.`building`, '前广场集合'),
       '50,60;50,86;50,98', '#F56C6C', 1
  FROM `venue` v WHERE v.`deleted` = 0;

INSERT INTO `venue_route` (`id`, `venue_id`, `route_type`, `name`, `direction`, `path_json`, `color`, `sort`)
SELECT 500000 + v.`id` * 10 + 5, v.`id`, 'TOILET',
       CONCAT(v.`name`, ' 洗手间'),
       CONCAT('出正门后沿走廊直行约 15 米，走廊尽头右手边即洗手间；', v.`floor`, ' 层无洗手间时下一层'),
       '50,86;50,94;86,94', '#E6A23C', 1
  FROM `venue` v WHERE v.`deleted` = 0;