"""
数据修复脚本 · 阶段 2：报名密度 + 选座座位号。

问题：
  1) 全库 30 万场讲座摊 121 万条报名，平均每场 4 人；三个演示主办方名下 1205/902/702 场
     平均每场也只有 4 人，到场率图上满屏 100%，答辩时一眼假。
  2) registration.seat_no 全为 NULL —— 选座功能有页面、有座位表，但没有一张报名单真正选了座。

修法：
  - 给三个演示主办方「最近 45 场已开讲座 + 未来 15 场讲座」补报名，把单场报名量抬到
    容量的 40%~85%（60~180 人），已开讲座按 70% 到场 / 12% 未到场 / 18% 已评价分状态，
    并同步写签到记录与评价；未来讲座只写报名，状态 REGISTERED。
  - 给未来 30 天内的报名单分配座位号，座位从该场讲座所属场地的座位表按顺序取，
    保证同一场讲座内座位不重复。

可重复执行：报名用 INSERT IGNORE（有 uk_lecture_user 兜底），座位只补 seat_no 为空的行。
"""

import os
import random
import sys
import time

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)

TEACHERS = ["teacher01", "teacher02", "teacher03"]
PAST_PER_TEACHER = 45
FUTURE_PER_TEACHER = 15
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

REG_BASE = 930000000000000
CHK_BASE = 940000000000000
FB_BASE = 950000000000000


def pick_lectures(cur, organizer_id, past=True, limit=45):
    cond = "l.start_time <= NOW()" if past else "l.start_time > NOW()"
    order = "DESC" if past else "ASC"
    cur.execute(
        f"""
        SELECT l.id, l.start_time, COALESCE(l.capacity, 100)
        FROM lecture l
        WHERE l.organizer_id = %s AND l.deleted = 0
          AND l.status NOT IN ('DRAFT','CANCELLED')
          AND {cond}
        ORDER BY l.start_time {order}
        LIMIT %s
        """,
        (organizer_id, limit),
    )
    return cur.fetchall()


def existing(cur, lecture_id):
    cur.execute("SELECT COUNT(*) FROM registration WHERE lecture_id=%s AND deleted=0", (lecture_id,))
    return cur.fetchone()[0]


def random_users(cur, k):
    cur.execute("SELECT id FROM sys_user WHERE role_code=1 ORDER BY RAND() LIMIT %s", (k,))
    return [r[0] for r in cur.fetchall()]


def fill_lecture(conn, cur, lecture_id, start_time, capacity, past, seq):
    """把一场讲座的报名补到目标量，返回（新增报名数, 新的 seq）"""
    cur_count = existing(cur, lecture_id)
    target = int(capacity * random.uniform(0.40, 0.85))
    target = max(60, min(target, 180))
    gap = target - cur_count
    if gap <= 0:
        return 0, seq

    users = random_users(cur, gap * 2)  # 多取一倍，撞唯一键的由 INSERT IGNORE 丢掉
    reg_rows, chk_rows, fb_rows = [], [], []
    for uid in users:
        seq += 1
        reg_id = REG_BASE + seq
        if past:
            r = random.random()
            if r < 0.12:
                status, has_checkin = "NO_SHOW", False
            elif r < 0.30:
                status, has_checkin = "EVALUATED", True
            else:
                status, has_checkin = "ATTENDED", True
        else:
            status, has_checkin = "REGISTERED", False
        reg_rows.append((reg_id, lecture_id, uid, status))

        if has_checkin:
            chk_rows.append((CHK_BASE + seq, reg_id, lecture_id))
        if status == "EVALUATED":
            fb_rows.append((FB_BASE + seq, reg_id, lecture_id))

    cur.executemany(
        """INSERT IGNORE INTO registration (id, lecture_id, user_id, status, applied_at)
           VALUES (%s, %s, %s, %s, DATE_SUB(%s, INTERVAL FLOOR(1 + RAND()*13) DAY))""",
        [(r[0], r[1], r[2], r[3], start_time) for r in reg_rows],
    )
    if chk_rows:
        cur.executemany(
            """INSERT IGNORE INTO checkin_record
                   (id, registration_id, lecture_id, checkin_time, checkin_method)
               VALUES (%s, %s, %s, DATE_ADD(%s, INTERVAL FLOOR(RAND()*55) - 30 MINUTE), 1)""",
            [(c[0], c[1], c[2], start_time) for c in chk_rows],
        )
    if fb_rows:
        cur.executemany(
            """INSERT IGNORE INTO feedback
                   (id, registration_id, lecture_id, score, content, anonymous, create_time)
               VALUES (%s, %s, %s, %s, %s, %s, DATE_ADD(%s, INTERVAL FLOOR(60 + RAND()*180) MINUTE))""",
            [(f[0], f[1], f[2], random.choice([3, 4, 4, 5, 5]),
              random.choice(FEEDBACK_TEXT), 1 if random.random() < 0.15 else 0, start_time)
             for f in fb_rows],
        )
    conn.commit()
    return len(reg_rows), seq


def assign_seats(conn, cur):
    """未来 30 天内的报名单按场次分配座位号，同一场不重复"""
    cur.execute(
        """
        SELECT l.id, l.venue_id
        FROM lecture l
        WHERE l.deleted = 0 AND l.venue_id IS NOT NULL
          AND l.start_time BETWEEN NOW() AND DATE_ADD(NOW(), INTERVAL 30 DAY)
        """
    )
    lectures = cur.fetchall()
    seated = 0
    for lecture_id, venue_id in lectures:
        cur.execute(
            """SELECT id FROM registration
               WHERE lecture_id=%s AND deleted=0 AND seat_no IS NULL
                 AND status IN ('REGISTERED','CHECKED_IN')
               ORDER BY applied_at, id""",
            (lecture_id,),
        )
        regs = [r[0] for r in cur.fetchall()]
        if not regs:
            continue
        cur.execute(
            "SELECT seat_no FROM venue_seat WHERE venue_id=%s ORDER BY id",
            (venue_id,),
        )
        seats = [r[0] for r in cur.fetchall()]
        if not seats:
            continue
        # registration 上有 uk_lecture_seat（lecture_id + seat_no）唯一键：
        # 已经被人占掉的座位必须先剔掉，否则插到第 N 个就撞 1062。
        cur.execute(
            "SELECT seat_no FROM registration WHERE lecture_id=%s AND seat_no IS NOT NULL",
            (lecture_id,),
        )
        taken = {r[0] for r in cur.fetchall()}
        seats = [s for s in seats if s not in taken]
        if not seats:
            continue
        pairs = [(seats[i], regs[i]) for i in range(min(len(seats), len(regs)))]
        cur.executemany("UPDATE registration SET seat_no=%s WHERE id=%s", pairs)
        seated += len(pairs)
        if seated % 500 == 0:
            conn.commit()
    conn.commit()
    return seated


def main():
    # 支持只跑座位：python tools\fix_volume_and_seats.py seats
    # 补报名有 INSERT IGNORE 与 gap 判断兜底，但重复跑会继续往"容量 40%~85%"抬，
    # 所以补量与座位拆成两段，避免第二次把报名量推过界。
    only_seats = len(sys.argv) > 1 and sys.argv[1] == "seats"

    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    seq = 0
    added = 0
    try:
        if not only_seats:
            cur.execute("SELECT id, username FROM sys_user WHERE username IN %s",
                        (tuple(TEACHERS),))
            teachers = {name: uid for uid, name in cur.fetchall()}

            for name in TEACHERS:
                uid = teachers.get(name)
                if not uid:
                    print(f"跳过 {name}：账号不存在", flush=True)
                    continue
                for past, n in ((True, PAST_PER_TEACHER), (False, FUTURE_PER_TEACHER)):
                    for lecture_id, start_time, capacity in pick_lectures(cur, uid, past, n):
                        k, seq = fill_lecture(conn, cur, lecture_id, start_time, capacity, past, seq)
                        added += k
                    print(f"[{name}] {'历史' if past else '未来'}场次补报名完成，累计 {added} 条",
                          flush=True)

        seated = assign_seats(conn, cur)
        print(f"done: 新增报名 {added} 条，分配座位 {seated} 个", flush=True)
    finally:
        cur.close()
        conn.close()


if __name__ == "__main__":
    sys.exit(main())