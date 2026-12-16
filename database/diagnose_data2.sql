-- 进一步定位：签到时间偏离程度、待选座规模、主办方名下讲座的报名密度
SELECT 'A 签到时间偏差(分钟) min/avg/max' AS 项,
       MIN(TIMESTAMPDIFF(MINUTE, l.start_time, c.checkin_time)) AS v1,
       ROUND(AVG(TIMESTAMPDIFF(MINUTE, l.start_time, c.checkin_time))) AS v2,
       MAX(TIMESTAMPDIFF(MINUTE, l.start_time, c.checkin_time)) AS v3
FROM checkin_record c JOIN lecture l ON l.id = c.lecture_id WHERE c.deleted = 0;

SELECT 'B 报名时间偏差(小时) min/avg/max' AS 项,
       MIN(TIMESTAMPDIFF(HOUR, r.applied_at, l.start_time)) AS v1,
       ROUND(AVG(TIMESTAMPDIFF(HOUR, r.applied_at, l.start_time))) AS v2,
       MAX(TIMESTAMPDIFF(HOUR, r.applied_at, l.start_time)) AS v3
FROM registration r JOIN lecture l ON l.id = r.lecture_id WHERE r.deleted = 0;

SELECT 'C 近30天讲座的有效报名数(待选座)' AS 项, COUNT(*) AS 值
FROM registration r JOIN lecture l ON l.id = r.lecture_id
WHERE r.deleted = 0 AND r.status IN ('REGISTERED','CHECKED_IN')
  AND l.start_time BETWEEN NOW() AND DATE_ADD(NOW(), INTERVAL 30 DAY)
  AND l.venue_id IS NOT NULL;

SELECT 'D 报名状态分布' AS 项, status, COUNT(*) AS 值
FROM registration WHERE deleted = 0 GROUP BY status ORDER BY 值 DESC;

SELECT 'E 三个演示主办方名下讲座的报名密度' AS 项,
       u.username,
       COUNT(DISTINCT l.id) AS 讲座数,
       COUNT(r.id) AS 报名数,
       ROUND(COUNT(r.id) / COUNT(DISTINCT l.id), 2) AS 每场平均,
       MAX(cnt) AS 单场最多
FROM sys_user u
JOIN lecture l ON l.organizer_id = u.id AND l.deleted = 0
LEFT JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0
LEFT JOIN (SELECT lecture_id, COUNT(*) AS cnt FROM registration WHERE deleted = 0 GROUP BY lecture_id) x
       ON x.lecture_id = l.id
WHERE u.username IN ('teacher01','teacher02','teacher03')
GROUP BY u.username;

SELECT 'F 全库单场报名数分布' AS 项,
       SUM(cnt = 0) AS 零报名,
       SUM(cnt BETWEEN 1 AND 5) AS 1到5,
       SUM(cnt BETWEEN 6 AND 20) AS 6到20,
       SUM(cnt BETWEEN 21 AND 100) AS 21到100,
       SUM(cnt > 100) AS 超100
FROM (SELECT l.id, COUNT(r.id) AS cnt
      FROM lecture l LEFT JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0
      WHERE l.deleted = 0 GROUP BY l.id) t;