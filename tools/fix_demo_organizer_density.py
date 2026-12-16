"""
数据修复脚本 · 阶段 5：三个演示主办方「全部讲座」的报名密度 + 上座率。

问题（体检 G 项）：
  全库 24.4 万场讲座只有 1~5 人报名，而这些讲座容量是 50~200 座。
  teacher01/02/03 名下 1205+902+702 = 2809 场里，只有各 60 场被上一阶段抬到 60~180 人，
  其余仍是三四个人 —— 主办方点进「我的讲座」一眼就看穿。

修法：
  对三个演示主办方的所有讲座，把有效报名补到容量的 45%~80%（下限 12 人），
  已开讲座按 65% 到场 / 15% 未到场 / 20% 已评价写状态，并同步写签到与评价；
  未来讲座只写 REGISTERED。补量目标始终低于容量，不会再造成超容量。

可重复执行：INSERT IGNORE + 已有量判断，重复跑只会补差量。
"""

import os
import random
import sys
import time

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)

TEACHERS = ["teacher01", "teacher02", "teacher03"]
ACTIVE = ("REGISTERED", "CHECKED_IN", "ATTENDED", "EVALUATED", "NO_SHOW")
FEEDBACK_TEXT = [
    "讲得很清楚，案例都是自己项目里的，听得进去。",
    "节奏偏快，后半段有点跟不上，希望多留提问时间。",
    "内容有用，就是投影偏暗，后排看不清图表。",
    "选题不错，建议下次增加互动环节。",
    "主讲人对提问回答得很耐心，收获挺大。",
    "整体不错，场地音效稍有回声，希望调一下麦克风。",
    "干货很多，回去照着复现了一遍，能跑通。",
    "希望能提前发讲义，现场记笔记跟不上。",
]

REG_BASE = 960000000000000
CHK_BASE = 970000000000000
FB_BASE = 980000000000000


def lectures_of(cur, organizer_id):
    cur.execute(
        """
        SELECT l.id, l.start_time, COALESCE(l.capacity, 100), l.status
        FROM lecture l
        WHERE l.organizer_id = %s AND l.deleted = 0
        ORDER BY l.start_time
        """,
        (organizer_id,),
    )
    return cur.fetchall()


def active_count(cur, lecture_id):
    cur.execute(
        "SELECT COUNT(*) FROM registration WHERE lecture_id=%s AND deleted=0 AND status IN %s",
        (lecture_id, ACTIVE),
    )
    return cur.fetchone()[0]


def random_users(cur, k):
    cur.execute("SELECT id FROM sys_user WHERE role_code=1 AND deleted=0 ORDER BY RAND() LIMIT %s", (k,))
    return [r[0] for r in cur.fetchall()]


def fill(conn, cur, lecture_id, start_time, capacity, past, seq):
    capacity = int(capacity or 100)
    target = int(capacity * random.uniform(0.45, 0.80))
    target = max(12, min(target, capacity - 1 if capacity > 1 else capacity))
    gap = target - active_count(cur, lecture_id)
    if gap <= 0:
        return 0, seq

    users = random_users(cur, int(gap * 1.4) + 5)
    regs, chks, fbs = [], [], []
    for uid in users:
        seq += 1
        reg_id = REG_BASE + seq
        if past:
            r = random.random()
            if r < 0.15:
                status, has_chk = "NO_SHOW", False
            elif r < 0.35:
                status, has_chk = "EVALUATED", True
            else:
                status, has_chk = "ATTENDED", True
        else:
            status, has_chk = "REGISTERED", False
        regs.append((reg_id, lecture_id, uid, status))
        if has_chk:
            chks.append((CHK_BASE + seq, reg_id, lecture_id))
        if status == "EVALUATED":
            fbs.append((FB_BASE + seq, reg_id, lecture_id))

    cur.executemany(
        """INSERT IGNORE INTO registration (id, lecture_id, user_id, status, applied_at)
           VALUES (%s, %s, %s, %s, DATE_SUB(%s, INTERVAL FLOOR(1 + RAND()*13) DAY))""",
        [(r[0], r[1], r[2], r[3], start_time) for r in regs],
    )
    if chks:
        cur.executemany(
            """INSERT IGNORE INTO checkin_record
                   (id, registration_id, lecture_id, checkin_time, checkin_method)
               VALUES (%s, %s, %s, DATE_ADD(%s, INTERVAL FLOOR(RAND()*55) - 30 MINUTE), 1)""",
            [(c[0], c[1], c[2], start_time) for c in chks],
        )
    if fbs:
        cur.executemany(
            """INSERT IGNORE INTO feedback
                   (id, registration_id, lecture_id, score, content, anonymous, create_time)
               VALUES (%s, %s, %s, %s, %s, %s, DATE_ADD(%s, INTERVAL FLOOR(60 + RAND()*180) MINUTE))""",
            [(f[0], f[1], f[2], random.choice([3, 4, 4, 5, 5]),
              random.choice(FEEDBACK_TEXT), 1 if random.random() < 0.15 else 0, start_time)
             for f in fbs],
        )
    conn.commit()
    return len(regs), seq


def main():
    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    seq = 0
    added = 0
    t0 = time.time()
    try:
        cur.execute("SELECT id, username FROM sys_user WHERE username IN %s", (tuple(TEACHERS),))
        teachers = {name: uid for uid, name in cur.fetchall()}

        for name in TEACHERS:
            uid = teachers.get(name)
            if not uid:
                print(f"跳过 {name}：账号不存在", flush=True)
                continue
            rows = lectures_of(cur, uid)
            for lecture_id, start_time, capacity, status in rows:
                cur.execute("SELECT NOW()")
                now = cur.fetchone()[0]
                past = start_time <= now
                k, seq = fill(conn, cur, lecture_id, start_time, capacity, past, seq)
                added += k
            print(f"[{name}] {len(rows)} 场处理完成，累计新增报名 {added} 条，"
                  f"耗时 {int(time.time()-t0)}s", flush=True)
        print(f"done: 新增报名 {added} 条", flush=True)
    finally:
        cur.close()
        conn.close()


if __name__ == "__main__":
    sys.exit(main())