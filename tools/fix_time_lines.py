"""
数据修复脚本 · 阶段 1：把报名时间、签到时间重新绑回讲座时间轴。

问题（体检结论）：
  - registration.applied_at 最早比开场早 32 年、平均早 2.9 年 —— 造数时用的是独立随机日期；
  - checkin_record.checkin_time 相对开场从 -60 分钟一直到 +31 年，平均偏 1064 天；
  - 于是"报名 → 签到 → 评价"的时间线整体不成立。

修法（只在内存里算不写死常量，避免二次跑偏）：
  - applied_at = 开场前 0.5~13 天（越接近开场越密），精确到分钟；
  - checkin_time = 开场前 30 分钟 ~ 开场后 25 分钟（签到窗口）。

按主键分块更新，每块 20000 行，边跑边打印进度；可中断后重跑（不改变已经合理的行，
因为表达式对同一行多次执行只会得到新的合理值，不会越跑越偏）。
"""

import os
import sys
import time

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)
CHUNK = 20000


def chunk_ids(cur, table, last_id):
    cur.execute(f"SELECT id FROM {table} WHERE id > %s ORDER BY id LIMIT %s", (last_id, CHUNK))
    return [row[0] for row in cur.fetchall()]


def fix_applied_at(conn, cur):
    total = 0
    last = 0
    started = time.time()
    while True:
        ids = chunk_ids(cur, "registration", last)
        if not ids:
            break
        last = ids[-1]
        ph = ",".join(["%s"] * len(ids))
        cur.execute(
            f"""
            UPDATE registration r
            JOIN lecture l ON l.id = r.lecture_id
            SET r.applied_at = DATE_SUB(
                    DATE_SUB(l.start_time,
                             INTERVAL FLOOR(1 + RAND() * RAND() * 13) DAY),
                    INTERVAL FLOOR(RAND() * 1440) MINUTE)
            WHERE r.id IN ({ph})
            """,
            ids,
        )
        conn.commit()
        total += len(ids)
        print(f"[applied_at] {total} 行 / {time.time() - started:.0f}s", flush=True)
    return total


def fix_checkin_time(conn, cur):
    total = 0
    last = 0
    started = time.time()
    while True:
        ids = chunk_ids(cur, "checkin_record", last)
        if not ids:
            break
        last = ids[-1]
        ph = ",".join(["%s"] * len(ids))
        cur.execute(
            f"""
            UPDATE checkin_record c
            JOIN lecture l ON l.id = c.lecture_id
            SET c.checkin_time = DATE_ADD(l.start_time, INTERVAL FLOOR(RAND() * 55) - 30 MINUTE)
            WHERE c.id IN ({ph})
            """,
            ids,
        )
        conn.commit()
        total += len(ids)
        print(f"[checkin_time] {total} 行 / {time.time() - started:.0f}s", flush=True)
    return total


def main():
    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    try:
        print("=== 阶段 1-a 重算报名时间 ===", flush=True)
        n1 = fix_applied_at(conn, cur)
        print("=== 阶段 1-b 重算签到时间 ===", flush=True)
        n2 = fix_checkin_time(conn, cur)
        print(f"done: registration={n1} checkin={n2}", flush=True)
    finally:
        cur.close()
        conn.close()


if __name__ == "__main__":
    sys.exit(main())