"""
数据修复脚本 · 阶段 3：报名量超过场地容量的讲座。

背景：阶段 2 补报名时用了"至少 60 人"的下限，对 15~50 座的小教室就会顶穿容量，
共 136 场讲座出现"报名人数 > 容量"。业务上容量是硬约束（选座、签到都按它算），
所以超出的部分要退回候补队列，而不是简单删掉（删掉会丢人的报名行为记录）。

处理：按 applied_at 先来后到排号，前 capacity 名保留原状态，
其余改为 WAITLISTED 并按 1..n 重编队号；这些报名单上的签到记录 / 评价一并清掉
（人都没挤进去，不该有签到和评价）。
"""

import os
import sys

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)

ACTIVE = "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')"


def over_capacity(cur):
    cur.execute(
        f"""
        SELECT l.id, l.capacity, COUNT(r.id) AS n
        FROM lecture l
        JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0
        WHERE l.deleted = 0 AND l.capacity IS NOT NULL
          AND r.status IN {ACTIVE}
        GROUP BY l.id, l.capacity
        HAVING n > l.capacity
        """
    )
    return cur.fetchall()


def main():
    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    fixed = 0
    try:
        rows = over_capacity(cur)
        print(f"超容量讲座 {len(rows)} 场", flush=True)
        for lecture_id, capacity, n in rows:
            cur.execute(
                f"""
                SELECT id FROM (
                    SELECT id, ROW_NUMBER() OVER (ORDER BY applied_at, id) AS rn
                    FROM registration
                    WHERE lecture_id = %s AND deleted = 0 AND status IN {ACTIVE}
                ) t WHERE t.rn > %s
                """,
                (lecture_id, capacity),
            )
            surplus = [r[0] for r in cur.fetchall()]
            if not surplus:
                continue
            ph = ",".join(["%s"] * len(surplus))
            cur.execute(f"DELETE FROM feedback WHERE registration_id IN ({ph})", surplus)
            cur.execute(f"DELETE FROM checkin_record WHERE registration_id IN ({ph})", surplus)
            cur.execute(
                f"""UPDATE registration r
                    JOIN (SELECT id, ROW_NUMBER() OVER (ORDER BY applied_at, id) AS rn
                          FROM registration WHERE id IN ({ph})) t ON t.id = r.id
                    SET r.status = 'WAITLISTED', r.queue_no = t.rn, r.seat_no = NULL
                    WHERE r.id IN ({ph})""",
                surplus + surplus,
            )
            fixed += len(surplus)
            conn.commit()
        print(f"done: 退回候补 {fixed} 条", flush=True)
    finally:
        cur.close()
        conn.close()


if __name__ == "__main__":
    sys.exit(main())