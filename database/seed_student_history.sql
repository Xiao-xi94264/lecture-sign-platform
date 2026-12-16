-- 8 个演示学生原先只有 2~3 条报名单（还都是 12-20 的未来讲座），
-- 导致「我的报名」「我的评价」点进去几乎是空的，答辩时像功能没做完。
-- 这里给每人补 10 场历史讲座：6 场听完并评价（EVALUATED），4 场听完未评价（ATTENDED），
-- 同时补签到记录，保证 报名 → 签到 → 评价 三张表口径一致。

DROP TEMPORARY TABLE IF EXISTS tmp_pick;
CREATE TEMPORARY TABLE tmp_pick (
    seq        BIGINT,
    user_id    BIGINT,
    lecture_id BIGINT,
    start_time DATETIME,
    rn         INT
);

INSERT INTO tmp_pick (seq, user_id, lecture_id, start_time, rn)
SELECT ROW_NUMBER() OVER (ORDER BY p.user_id, p.rn),
       p.user_id, p.lecture_id, p.start_time, p.rn
FROM (
    SELECT u.id AS user_id, l.id AS lecture_id, l.start_time,
           ROW_NUMBER() OVER (PARTITION BY u.id ORDER BY CRC32(CONCAT(u.id, '-', l.id))) AS rn
    FROM sys_user u
    JOIN (SELECT id, start_time FROM lecture
          WHERE deleted = 0
            AND start_time BETWEEN '2025-03-01' AND NOW() - INTERVAL 7 DAY
          ORDER BY RAND() LIMIT 400) l
    WHERE u.username IN ('stu2024001','stu2024002','stu2024003','stu2024004',
                         'stu2024005','stu2024006','stu2024007','stu2024008')
      AND NOT EXISTS (SELECT 1 FROM registration r
                      WHERE r.user_id = u.id AND r.lecture_id = l.id)
) p
WHERE p.rn <= 10;

SELECT COUNT(*) AS picked FROM tmp_pick;

-- 1) 报名单
INSERT INTO registration (id, lecture_id, user_id, status, applied_at, remark)
SELECT 910000000000000 + seq,
       lecture_id,
       user_id,
       CASE WHEN rn <= 6 THEN 'EVALUATED' ELSE 'ATTENDED' END,
       DATE_SUB(start_time, INTERVAL 3 DAY),
       NULL
FROM tmp_pick;

-- 2) 签到记录（讲座开始后 5 分钟自助签到）
INSERT INTO checkin_record (id, registration_id, lecture_id, checkin_code, checkin_time, checkin_method, operator_id)
SELECT 920000000000000 + seq,
       910000000000000 + seq,
       lecture_id,
       NULL,
       DATE_ADD(start_time, INTERVAL 5 MINUTE),
       1,
       NULL
FROM tmp_pick;

-- 3) 评价（前 6 场，分数 3~5，其中每 5 条一条匿名）
INSERT INTO feedback (id, registration_id, lecture_id, score, content, anonymous, create_time)
SELECT 900000000000000 + seq,
       910000000000000 + seq,
       lecture_id,
       3 + (seq % 3),
       ELT(1 + (seq % 6),
           '讲得很清楚，案例都是主讲人自己项目里的，听得进去。',
           '节奏偏快，后半段有点跟不上，希望多留提问时间。',
           '内容有用，就是投影偏暗，后排看不清图表。',
           '选题不错，建议下次增加互动环节。',
           '主讲人对提问回答得很耐心，收获挺大。',
           NULL),
       CASE WHEN seq % 5 = 0 THEN 1 ELSE 0 END,
       DATE_ADD(start_time, INTERVAL 2 HOUR)
FROM tmp_pick
WHERE rn <= 6;

SELECT u.username, COUNT(r.id) AS 报名数,
       SUM(r.status = 'EVALUATED') AS 已评价,
       SUM(r.status = 'ATTENDED') AS 已听讲未评价
FROM sys_user u
JOIN registration r ON r.user_id = u.id
WHERE u.username LIKE 'stu202400%' AND u.username IN
      ('stu2024001','stu2024002','stu2024003','stu2024004','stu2024005','stu2024006','stu2024007','stu2024008')
GROUP BY u.username ORDER BY u.username;

DROP TEMPORARY TABLE tmp_pick;