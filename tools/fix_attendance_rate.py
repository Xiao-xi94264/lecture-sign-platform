"""
数据修复脚本 · 阶段 4：到场率过于"完美"。

现象：很多讲座"有效报名 = 到场人数"，到场率整列 100%。真实高校讲座 10%~18% 报名不来，
到场率通常在 82%~92%。之前造数时 ATTENDED 占比过高，签到记录也跟着齐。

处理：对已开讲座的报名单，按 12% 概率把 ATTENDED/EVALUATED 改成 NO_SHOW，
并删掉对应的签到记录与评价（人没来，不该有签到；评价也一并撤掉，
保持"有评价 → 状态 EVALUATED"这条不变式）。
按主键分块执行，可中断。
"""

import os
import sys
import time

import pymysql

DB = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
          database="LectureSignPlatform", charset="utf8mb4", autocommit=False)
CHUNK = 20000
NO_SHOW_RATE = 0.12


def main():
    conn = pymysql.connect(**DB)
    cur = conn.cursor()
    total = 0
    last = 0
    started = time.time()
    try:
        while True:
            # 按主键顺序取一整块作为游标推进单位（不能用 MAX(id) 当游标，
            # 否则第一块就把游标推到表尾，后面的行全被跳过）
            cur.execute(
                "SELECT id FROM registration WHERE id > %s ORDER BY id LIMIT %s",
                (last, CHUNK),
            )
            block = [row[0] for row in cur.fetchall()]
            if not block:
                break
            last = block[-1]

            ph = ",".join(["%s"] * len(block))
            cur.execute(
                f"""SELECT r.id FROM registration r JOIN lecture l ON l.id = r.lecture_id
                    WHERE r.id IN ({ph}) AND r.deleted = 0
                      AND r.status IN ('ATTENDED','EVALUATED')
                      AND l.start_time < NOW()
                      AND RAND() < %s""",
                block + [NO_SHOW_RATE],
            )
            ids = [row[0] for row in cur.fetchall()]

            if ids:
                ph2 = ",".join(["%s"] * len(ids))
                cur.execute(f"DELETE FROM feedback WHERE registration_id IN ({ph2})", ids)
                cur.execute(f"DELETE FROM checkin_record WHERE registration_id IN ({ph2})", ids)
                cur.execute(f"UPDATE registration SET status='NO_SHOW' WHERE id IN ({ph2})", ids)
                total += len(ids)
                conn.commit()
                print(f"[no_show] 累计 {total} 条 / {time.time() - started:.0f}s", flush=True)
        print(f"done: 转未到场 {total} 条", flush=True)
    finally:
        cur.close()
        conn.close()


if __name__ == "__main__":
    sys.exit(main())