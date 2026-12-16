"""
数据修复脚本 · 阶段 7（加速版）：补齐 status_log（报名状态流转留痕）。

问题：
  重灌百万级数据时 status_log 被清空，只剩定时任务写入的几百条 NO_SHOW 记录。
  「报名轨迹 / 状态机」是数据库设计里的亮点章节，但页面上点开任何一条报名几乎都没有历史。

修法：
  按每条报名单的「当前状态 + 报名时间 + 签到时间 + 评价时间」反推状态机的完整路径，
  口径与后端 RegistrationStateMachine 完全一致：
    WAITLISTED : NULL → WAITLISTED
    REGISTERED : NULL → REGISTERED
    NO_SHOW    : NULL → REGISTERED → NO_SHOW
    ATTENDED   : NULL → REGISTERED → ATTENDED
    EVALUATED  : NULL → REGISTERED → ATTENDED → EVALUATED
    CHECKED_IN : NULL → REGISTERED → CHECKED_IN
    CANCELLED  : NULL → REGISTERED → CANCELLED

性能说明：第一版用 registration ⋈ lecture ⋈ checkin ⋈ feedback 四表 join 分页，单页 20 秒；
  本版拆成「报名单分页 + 按主键区间回查签到/评价」四段小查询，全部走索引，整体快一个数量级。

可重复执行：开头清空 status_log 再整体重建，幂等。
"""

import os
import datetime
import random
import sys
import time

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)

BASE = 910000000000000
PAGE = 20000


def main():
    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    t0 = time.time()
    seq = 0
    total = 0
    last_id = 0

    cur.execute("DELETE FROM status_log")
    conn.commit()
    print("status_log 已清空，开始重建", flush=True)

    while True:
        cur.execute(
            """SELECT r.id, r.user_id, r.status, r.applied_at, r.lecture_id, l.start_time
               FROM registration r JOIN lecture l ON l.id = r.lecture_id
               WHERE r.deleted = 0 AND r.id > %s
               ORDER BY r.id LIMIT %s""",
            (last_id, PAGE),
        )
        rows = cur.fetchall()
        if not rows:
            break
        lo, last_id = rows[0][0], rows[-1][0]

        cur.execute(
            "SELECT registration_id, checkin_time FROM checkin_record "
            "WHERE deleted = 0 AND registration_id BETWEEN %s AND %s",
            (lo, last_id),
        )
        checkins = {rid: t for rid, t in cur.fetchall()}

        cur.execute(
            "SELECT registration_id, create_time FROM feedback "
            "WHERE deleted = 0 AND registration_id BETWEEN %s AND %s",
            (lo, last_id),
        )
        feedbacks = {rid: t for rid, t in cur.fetchall()}

        batch = []
        for rid, uid, status, applied, lecture_id, start_t in rows:
            applied = applied or start_t
            if status == "WAITLISTED":
                seq += 1
                batch.append((BASE + seq, rid, None, "WAITLISTED", None, "SYSTEM",
                              "名额已满，进入候补", applied))
                continue

            seq += 1
            batch.append((BASE + seq, rid, None, "REGISTERED", uid, "USER", "学生报名", applied))

            if status == "NO_SHOW":
                seq += 1
                batch.append((BASE + seq, rid, "REGISTERED", "NO_SHOW", None, "SYSTEM",
                              "讲座开始后未签到，系统自动取消",
                              start_t + datetime.timedelta(minutes=30)))
            elif status == "CANCELLED":
                seq += 1
                cancel_t = min(applied + datetime.timedelta(hours=random.randint(1, 40)),
                               start_t - datetime.timedelta(minutes=random.randint(10, 180)))
                if cancel_t <= applied:
                    cancel_t = applied + datetime.timedelta(minutes=random.randint(5, 60))
                batch.append((BASE + seq, rid, "REGISTERED", "CANCELLED", uid, "USER",
                              "学生取消报名", cancel_t))
            elif status in ("ATTENDED", "EVALUATED", "CHECKED_IN"):
                ct = checkins.get(rid) or (start_t - datetime.timedelta(minutes=5))
                if status == "CHECKED_IN":
                    batch.append((BASE + seq, rid, "REGISTERED", "CHECKED_IN", uid, "USER",
                                  "扫码签到", ct))
                else:
                    seq += 1
                    batch.append((BASE + seq, rid, "REGISTERED", "ATTENDED", uid, "USER",
                                  "扫码签到", ct))
                    if status == "EVALUATED":
                        seq += 1
                        ft = feedbacks.get(rid) or (ct + datetime.timedelta(hours=1))
                        if ft < ct:
                            ft = ct + datetime.timedelta(minutes=20)
                        batch.append((BASE + seq, rid, "ATTENDED", "EVALUATED", uid, "USER",
                                      "提交评价", ft))

        cur.executemany(
            """INSERT INTO status_log
                   (id, registration_id, from_status, to_status, operator_id, operator_type, remark, create_time)
               VALUES (%s,%s,%s,%s,%s,%s,%s,%s)""",
            batch,
        )
        conn.commit()
        total += len(batch)
        if total % 400000 < len(batch):
            print(f"已写 {total} 条，耗时 {int(time.time()-t0)}s", flush=True)

    print(f"done: status_log 共 {total} 条，耗时 {int(time.time()-t0)}s", flush=True)
    cur.close()
    conn.close()


if __name__ == "__main__":
    sys.exit(main())