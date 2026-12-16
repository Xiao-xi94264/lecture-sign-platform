-- 数据合理性体检：只读，不改数据。逐项输出异常条数，用来决定修哪些。
SELECT '01 未来讲座却有签到记录' AS 检查项, COUNT(*) AS 异常条数
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id
WHERE l.start_time > NOW() AND c.deleted = 0
UNION ALL
SELECT '02 未来讲座却有评价', COUNT(*)
FROM feedback f JOIN lecture l ON l.id = f.lecture_id
WHERE l.start_time > NOW() AND f.deleted = 0
UNION ALL
SELECT '03 签到时间早于讲座开始', COUNT(*)
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id
WHERE c.checkin_time < l.start_time AND c.deleted = 0
UNION ALL
SELECT '04 签到时间晚于开始6小时', COUNT(*)
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id
WHERE c.checkin_time > DATE_ADD(l.start_time, INTERVAL 6 HOUR) AND c.deleted = 0
UNION ALL
SELECT '05 状态已签到/已听讲/已评价但无签到记录', COUNT(*)
FROM registration r
WHERE r.status IN ('CHECKED_IN','ATTENDED','EVALUATED') AND r.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM checkin_record c WHERE c.registration_id = r.id AND c.deleted = 0)
UNION ALL
SELECT '06 有签到记录但状态仍是已报名', COUNT(*)
FROM registration r
WHERE r.status = 'REGISTERED' AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM checkin_record c WHERE c.registration_id = r.id AND c.deleted = 0)
UNION ALL
SELECT '07 有评价但状态不是已评价', COUNT(*)
FROM registration r
WHERE r.status <> 'EVALUATED' AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM feedback f WHERE f.registration_id = r.id AND f.deleted = 0)
UNION ALL
SELECT '08 报名时间晚于讲座开始', COUNT(*)
FROM registration r JOIN lecture l ON l.id = r.lecture_id
WHERE r.applied_at > l.start_time AND r.deleted = 0
UNION ALL
SELECT '09 报名人数超过场地容量的讲座数', COUNT(*)
FROM (SELECT r.lecture_id, COUNT(*) AS n
      FROM registration r
      WHERE r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED') AND r.deleted = 0
      GROUP BY r.lecture_id) t
JOIN lecture l ON l.id = t.lecture_id
WHERE l.capacity IS NOT NULL AND t.n > l.capacity
UNION ALL
SELECT '10 报名了座位号为空', COUNT(*)
FROM registration WHERE seat_no IS NOT NULL AND deleted = 0
UNION ALL
SELECT '11 未到场却有签到记录', COUNT(*)
FROM registration r
WHERE r.status = 'NO_SHOW' AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM checkin_record c WHERE c.registration_id = r.id AND c.deleted = 0)
UNION ALL
SELECT '12 讲座已结束状态却还是已发布', COUNT(*)
FROM lecture WHERE deleted = 0 AND start_time < NOW() - INTERVAL 1 DAY
  AND status IN ('PUBLISHED','REGISTRATION_OPEN');