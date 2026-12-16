-- 修复后体检（口径校正版）
-- 与 diagnose_data.sql 的区别：签到时间允许在开场前 30 分钟以内（签到窗口提前开），
-- 因此"过早"的判据改为 < 开场前 30 分钟。
SELECT '01 未来讲座却有签到记录' AS 检查项, COUNT(*) AS 异常条数
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id
WHERE l.start_time > NOW() AND c.deleted = 0
UNION ALL SELECT '02 未来讲座却有评价', COUNT(*)
FROM feedback f JOIN lecture l ON l.id = f.lecture_id
WHERE l.start_time > NOW() AND f.deleted = 0
UNION ALL SELECT '03 签到早于开场30分钟', COUNT(*)
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id
WHERE c.checkin_time < DATE_SUB(l.start_time, INTERVAL 30 MINUTE) AND c.deleted = 0
UNION ALL SELECT '04 签到晚于开场6小时', COUNT(*)
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id
WHERE c.checkin_time > DATE_ADD(l.start_time, INTERVAL 6 HOUR) AND c.deleted = 0
UNION ALL SELECT '05 状态已签到/已听讲/已评价但无签到记录', COUNT(*)
FROM registration r
WHERE r.status IN ('CHECKED_IN','ATTENDED','EVALUATED') AND r.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM checkin_record c WHERE c.registration_id = r.id AND c.deleted = 0)
UNION ALL SELECT '06 有签到记录但状态仍是已报名', COUNT(*)
FROM registration r
WHERE r.status = 'REGISTERED' AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM checkin_record c WHERE c.registration_id = r.id AND c.deleted = 0)
UNION ALL SELECT '07 有评价但状态不是已评价', COUNT(*)
FROM registration r
WHERE r.status <> 'EVALUATED' AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM feedback f WHERE f.registration_id = r.id AND f.deleted = 0)
UNION ALL SELECT '08 报名时间晚于讲座开始', COUNT(*)
FROM registration r JOIN lecture l ON l.id = r.lecture_id
WHERE r.applied_at > l.start_time AND r.deleted = 0
UNION ALL SELECT '09 报名人数超过场地容量的讲座数', COUNT(*)
FROM (SELECT r.lecture_id, COUNT(*) AS n FROM registration r
      WHERE r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED') AND r.deleted = 0
      GROUP BY r.lecture_id) t
JOIN lecture l ON l.id = t.lecture_id
WHERE l.capacity IS NOT NULL AND t.n > l.capacity
UNION ALL SELECT '10 报名单已有座位号', COUNT(*)
FROM registration WHERE seat_no IS NOT NULL AND deleted = 0
UNION ALL SELECT '11 未到场却有签到记录', COUNT(*)
FROM registration r WHERE r.status = 'NO_SHOW' AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM checkin_record c WHERE c.registration_id = r.id AND c.deleted = 0)
UNION ALL SELECT '12 同一讲座出现重复座位号', COUNT(*)
FROM (SELECT lecture_id, seat_no FROM registration
      WHERE seat_no IS NOT NULL AND deleted = 0
      GROUP BY lecture_id, seat_no HAVING COUNT(*) > 1) x;