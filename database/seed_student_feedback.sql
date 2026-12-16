-- 给 8 个演示学生各补 5 条评价，让「我的评价」页在学生端不是空的。
-- 只取「已签到 + 讲座已结束」的报名单，评价时间设在讲座结束后 2 小时，避免出现未来时间的评价。
-- id 用 900000000000 + registration_id，与雪花 ID 区间（1.9e18）不冲突，便于回滚。

INSERT IGNORE INTO feedback (id, registration_id, lecture_id, score, content, anonymous, create_time)
SELECT 900000000000 + t.id,
       t.id,
       t.lecture_id,
       3 + (t.id % 3),
       ELT(1 + (t.id % 6),
           '讲得很清楚，案例都是自己项目里的，听得进去。',
           '节奏偏快，后半段有点跟不上，希望多留提问时间。',
           '内容有用，就是场地投影偏暗，后排看不清图。',
           '选题不错，建议下次增加互动环节。',
           '主讲人对提问回答得很耐心，收获挺大。',
           NULL),
       CASE WHEN t.id % 7 = 0 THEN 1 ELSE 0 END,
       LEAST(DATE_ADD(t.start_time, INTERVAL 2 HOUR), NOW())
FROM (
    SELECT r.id, r.lecture_id, l.start_time,
           ROW_NUMBER() OVER (PARTITION BY r.user_id ORDER BY r.id) AS rn
    FROM registration r
    JOIN sys_user u ON u.id = r.user_id
    JOIN lecture l ON l.id = r.lecture_id
    WHERE u.username IN ('stu2024001','stu2024002','stu2024003','stu2024004',
                         'stu2024005','stu2024006','stu2024007','stu2024008')
      AND r.status = 'ATTENDED'
      AND r.deleted = 0
      AND l.start_time < NOW()
      AND l.deleted = 0
) t
WHERE t.rn <= 5;

-- 报名状态跟着推进到 EVALUATED，否则「我的报名」里会显示"已听讲但没评价"
UPDATE registration r
JOIN feedback f ON f.registration_id = r.id
SET r.status = 'EVALUATED'
WHERE f.id >= 900000000000 AND r.status = 'ATTENDED';

SELECT COUNT(*) AS added FROM feedback WHERE id >= 900000000000;