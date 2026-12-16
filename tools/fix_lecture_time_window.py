"""
数据修复脚本 · 阶段 6：清理「年代不合理」的讲座（Crossref 元数据脏日期）。

问题：
  lecture.start_time 直接来自 Crossref 的 issued 日期，里面有 1995(453)、1997(2937)、
  2002(36608) 三个明显错误的聚集年份，合计 4.7 万场。这些讲座在库里还挂着 2026 年的报名与
  签到，等于"2002 年的讲座，2026 年有人报名"，一眼假。

修法：
  把 start_time < 2021-01-01 的讲座整体搬进 2021-01 ~ 2026-11 的合理窗口，
  日期随机、时分秒与讲座时长保持不变；同一讲座的报名时间、签到时间、评价时间按同样的
  delta 平移，保证"报名早于开场、签到落在开场前后"的时间关系不变。

可重复执行：脚本只处理 start_time < 2021-01-01 的讲座，跑完这批就没有了。
"""

import os
import datetime
import random
import sys
import time

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)

CUTOFF = datetime.datetime(2021, 1, 1)
WIN_START = datetime.datetime(2021, 1, 5)
WIN_END = datetime.datetime(2026, 11, 30)
BATCH = 300


def main():
    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    t0 = time.time()
    total = 0
    last_id = 0
    try:
        while True:
            cur.execute(
                """
                SELECT id, start_time, end_time
                FROM lecture
                WHERE deleted = 0 AND start_time < %s AND id > %s
                ORDER BY id
                LIMIT %s
                """,
                (CUTOFF, last_id, BATCH),
            )
            rows = cur.fetchall()
            if not rows:
                break
            last_id = rows[-1][0]
            span = int((WIN_END - WIN_START).total_seconds())
            for lecture_id, st, et in rows:
                dur = et - st
                new_st = WIN_START + datetime.timedelta(seconds=random.randint(0, span))
                new_st = new_st.replace(hour=st.hour, minute=st.minute, second=0)
                new_et = new_st + dur
                delta = new_st - st
                cur.execute(
                    "UPDATE lecture SET start_time=%s, end_time=%s WHERE id=%s",
                    (new_st, new_et, lecture_id),
                )
                cur.execute(
                    "UPDATE registration SET applied_at = DATE_ADD(applied_at, INTERVAL %s SECOND) WHERE lecture_id=%s",
                    (int(delta.total_seconds()), lecture_id),
                )
                cur.execute(
                    "UPDATE checkin_record SET checkin_time = DATE_ADD(checkin_time, INTERVAL %s SECOND) WHERE lecture_id=%s",
                    (int(delta.total_seconds()), lecture_id),
                )
                cur.execute(
                    "UPDATE feedback SET create_time = DATE_ADD(create_time, INTERVAL %s SECOND) WHERE lecture_id=%s",
                    (int(delta.total_seconds()), lecture_id),
                )
            conn.commit()
            total += len(rows)
            if total % 3000 == 0:
                print(f"已搬 {total} 场，耗时 {int(time.time()-t0)}s", flush=True)
        print(f"done: 共搬 {total} 场讲座，耗时 {int(time.time()-t0)}s", flush=True)
    finally:
        cur.close()
        conn.close()


if __name__ == "__main__":
    sys.exit(main())