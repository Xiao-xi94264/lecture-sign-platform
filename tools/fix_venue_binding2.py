# -*- coding: utf-8 -*-
"""
第二遍：讲座 → 场地按"校园真实使用比例"绑定，容量对齐场地座位数。

第一遍按"场地容量 >= 原随机限额"筛，导致 15~50 座的小教室几乎没讲座；
按实际占位筛又会走到另一个极端（30 万场里绝大多数只有个位数报名，小教室被塞进一半讲座）。
所以这一遍用固定的校园使用比例分配场地，同时保留一条硬约束：场地必须装得下该讲座的真实占位数。

比例来自校园实际情况：日常讲座多在 60~150 座的教室和报告厅，能坐千人的大礼堂一年也没几场，
小研讨室只用于内部小范围交流。
"""
import os
import random
from collections import defaultdict

import pymysql

CONN = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
            database="LectureSignPlatform", charset="utf8mb4", autocommit=False)
OCCUPYING = ("REGISTERED", "CHECKED_IN", "ATTENDED", "EVALUATED")

# 场地 id -> 承接讲座的相对权重（校园真实使用比例）
POPULARITY = {
    1001: 16.0,   # 明德楼 A301（60 座教室，最常用）
    1002: 12.0,   # 崇文楼报告厅（120）
    1003: 7.0,    # 图书馆学术讲堂（200）
    1004: 2.5,    # 明德楼 B201 小教室（15，组内讨论）
    1005: 2.5,    # 明德楼 B202 研讨室（20）
    1006: 4.0,    # 明德楼 A305（30）
    1007: 4.5,    # 崇文楼 C101（40）
    1008: 6.0,    # 崇文楼 C102 阶梯教室（50）
    1009: 9.0,    # 博学楼 101（80）
    1010: 8.0,    # 博学楼 201 智慧教室（100）
    1011: 6.0,    # 博学楼 301 讲堂（150）
    1012: 5.0,    # 图书馆学术报告厅（180）
    1013: 3.5,    # 图书馆多功能厅（250）
    1014: 3.0,    # 大学生活动中心演播厅（300）
    1015: 1.8,    # 大学生活动中心剧场（350）
    1016: 1.5,    # 体育馆副馆（400）
    1017: 1.2,    # 学术交流中心一号厅（500）
    1018: 0.9,    # 学术交流中心二号厅（600）
    1019: 0.7,    # 工科楼报告厅（700）
    1020: 0.6,    # 大礼堂东厅（800）
    1021: 0.5,    # 大礼堂主厅（1000）
    1022: 0.3,    # 体育馆主场馆（1200）
    1023: 0.2,    # 大学城会议中心绿厅（1500）
    1024: 0.4,    # 音乐厅（900）
    1025: 2.5,    # 科创中心路演厅（130）
}
random.seed(20261211)


def main():
    conn = pymysql.connect(**CONN)
    cur = conn.cursor()

    cur.execute("SELECT id,name,capacity FROM venue WHERE deleted=0 ORDER BY id")
    venues = [dict(zip(["id", "name", "capacity"], r)) for r in cur.fetchall()]

    cur.execute("SELECT lecture_id, COUNT(*) FROM registration WHERE deleted=0 AND status IN %s "
                "GROUP BY lecture_id", (OCCUPYING,))
    occ = dict(cur.fetchall())
    cur.execute("SELECT id FROM lecture WHERE deleted=0")
    lecture_ids = [r[0] for r in cur.fetchall()]
    print(f"场地 {len(venues)} 个，讲座 {len(lecture_ids)} 场，有占位的讲座 {len(occ)} 场")

    def pick(need):
        pool = [(v, POPULARITY.get(v["id"], 1.0)) for v in venues if v["capacity"] >= need]
        if not pool:
            return max(venues, key=lambda v: v["capacity"])
        total = sum(w for _, w in pool)
        x = random.random() * total
        for v, w in pool:
            x -= w
            if x <= 0:
                return v
        return pool[-1][0]

    cur.execute("DROP TABLE IF EXISTS lecture_venue_assign2")
    cur.execute("CREATE TABLE lecture_venue_assign2 (lecture_id BIGINT PRIMARY KEY, venue_id BIGINT, "
                "capacity INT, location VARCHAR(100))")

    rows = []
    used = defaultdict(int)
    bumped = 0
    for lid in lecture_ids:
        need = max(occ.get(lid, 0), 1)
        v = pick(need)
        if v["capacity"] < need:
            bumped += 1
        used[v["id"]] += 1
        rows.append((lid, v["id"], v["capacity"], v["name"]))

    for i in range(0, len(rows), 5000):
        cur.executemany("INSERT INTO lecture_venue_assign2 (lecture_id,venue_id,capacity,location) "
                        "VALUES (%s,%s,%s,%s)", rows[i:i + 5000])
    conn.commit()

    cur.execute("""
        UPDATE lecture l JOIN lecture_venue_assign2 m ON m.lecture_id = l.id
           SET l.venue_id = m.venue_id, l.capacity = m.capacity, l.location = m.location
    """)
    conn.commit()
    print(f"lecture 更新 {cur.rowcount} 行，因占位放不下而升级场地的 {bumped} 场")
    cur.execute("DROP TABLE lecture_venue_assign2")
    conn.commit()

    print("\n各场地承接的讲座数：")
    for v in venues:
        print(f"  {v['id']} {v['name']:<20} 容量{v['capacity']:>5}  {used[v['id']]:>6} 场")

    print("\n===== 校验 =====")
    checks = [
        ("未绑定场地", "SELECT COUNT(*) FROM lecture WHERE deleted=0 AND venue_id IS NULL"),
        ("容量≠场地容量", "SELECT COUNT(*) FROM lecture l JOIN venue v ON v.id=l.venue_id "
                          "WHERE l.deleted=0 AND l.capacity<>v.capacity"),
        ("文字≠场地名", "SELECT COUNT(*) FROM lecture l JOIN venue v ON v.id=l.venue_id "
                        "WHERE l.deleted=0 AND l.location<>v.name"),
        ("占位>容量", "SELECT COUNT(*) FROM (SELECT l.id FROM lecture l JOIN registration r "
                      "ON r.lecture_id=l.id AND r.deleted=0 AND r.status IN "
                      "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED') "
                      "GROUP BY l.id HAVING COUNT(*) > MAX(l.capacity)) t"),
        ("座位数≠容量", "SELECT COUNT(*) FROM (SELECT v.id FROM venue v LEFT JOIN venue_seat s "
                        "ON s.venue_id=v.id WHERE v.deleted=0 GROUP BY v.id HAVING COUNT(s.id)<>v.capacity) t"),
        ("路线<5条", "SELECT COUNT(*) FROM (SELECT v.id FROM venue v LEFT JOIN venue_route r "
                     "ON r.venue_id=v.id GROUP BY v.id HAVING COUNT(r.id)<5) t"),
    ]
    for label, sql in checks:
        cur.execute(sql)
        print(f"  {label}: {cur.fetchone()[0]}")

    cur.execute("SELECT COUNT(DISTINCT venue_id) FROM lecture WHERE deleted=0")
    print(f"  有讲座的场地数: {cur.fetchone()[0]} / 25")
    cur.close()
    conn.close()


if __name__ == "__main__":
    main()
