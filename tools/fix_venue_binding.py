# -*- coding: utf-8 -*-
"""
把"每个场地都一样"这件事修掉：
1. 30 万场讲座原本 venue_id 全是 NULL，容量是从固定集合里随机抽的，跟场地无关；
   现在按"能装下这场讲座"的规则绑定到真实场地，location 同步改成场地名。
2. 原来只有 5 个场地有座位表，其余 20 个场地选座页是空的；
   现在按每个场地的容量各自拆出不同的排×列（教室 5×6、报告厅 10×20、体育馆 30×40 各不相同）。
3. 原来只有 3 个场地有路线图，且坐标是同一套模板；
   现在 25 个场地各生成 5 条路线（进场/入座/散场/疏散/洗手间），坐标按场地位置、排数分别计算。

只增不改既有 5 个场地的座位数据，避免动到已有报名的 seat_no。
"""
import os
import math
import random
from collections import defaultdict

import pymysql

CONN = dict(host=os.environ.get("LSP_DB_HOST", "127.0.0.1"), port=int(os.environ.get("LSP_DB_PORT", "3306")), user=os.environ.get("LSP_DB_USER", "root"), password=os.environ.get("LSP_DB_PASSWORD", ""),
            database="LectureSignPlatform", charset="utf8mb4", autocommit=False)

OCCUPYING = ("REGISTERED", "CHECKED_IN", "ATTENDED", "EVALUATED")

random.seed(20261210)


def seat_shape(capacity, taken):
    """给一个容量，找出能整除它的 (rows, cols)，挑最像教室的排布，且不与既有场地重样。"""
    cands = []
    for cols in range(4, 61):
        if capacity % cols == 0:
            rows = capacity // cols
            if 2 <= rows <= 40:
                cands.append((rows, cols))
    if not cands:
        return None
    # 越接近 4:3（cols/rows≈1.33）越像真实教室/报告厅
    cands.sort(key=lambda rc: abs((rc[1] / rc[0]) - 1.33) + (0 if rc not in taken else 0.5))
    for rc in cands:
        if rc not in taken:
            return rc
    return cands[0]


def row_letter(idx):
    letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    if idx < 26:
        return letters[idx]
    return letters[idx // 26 - 1] + letters[idx % 26]


def main():
    conn = pymysql.connect(**CONN)
    cur = conn.cursor()

    cur.execute("SELECT id,name,building,floor,room_no,type,capacity,grid_rows,grid_cols "
                "FROM venue WHERE deleted=0 ORDER BY id")
    venues = [dict(zip(["id", "name", "building", "floor", "room_no", "type",
                        "capacity", "grid_rows", "grid_cols"], r)) for r in cur.fetchall()]
    print(f"场地 {len(venues)} 个")

    # ---------------- 1. 补座位表 ----------------
    cur.execute("SELECT venue_id, COUNT(*) FROM venue_seat GROUP BY venue_id")
    seat_count = dict(cur.fetchall())
    cur.execute("SELECT MAX(id) FROM venue_seat")
    next_seat_id = (cur.fetchone()[0] or 0) + 1

    taken_shapes = set()
    for v in venues:
        if seat_count.get(v["id"], 0) > 0:
            taken_shapes.add((v["grid_rows"], v["grid_cols"]))

    new_seats = []
    shape_report = []
    for v in venues:
        if seat_count.get(v["id"], 0) > 0:
            shape_report.append((v["id"], v["name"], v["grid_rows"], v["grid_cols"],
                                 seat_count[v["id"]], "既有"))
            continue
        shape = seat_shape(v["capacity"], taken_shapes)
        if not shape:
            print(f"  !! {v['id']} {v['name']} 容量 {v['capacity']} 无法拆分排布，跳过")
            continue
        rows, cols = shape
        taken_shapes.add(shape)

        for r in range(1, rows + 1):
            for c in range(1, cols + 1):
                zone = "A" if cols <= 15 else ("A" if c <= cols // 3 else ("B" if c <= cols * 2 // 3 else "C"))
                new_seats.append((
                    next_seat_id, v["id"], f"{row_letter(r - 1)}{c}", r, c,
                    f"{zone}区{r}排{c}列", zone, 1, 1,
                ))
                next_seat_id += 1
        shape_report.append((v["id"], v["name"], rows, cols, rows * cols, "新生成"))
        cur.execute("UPDATE venue SET grid_rows=%s, grid_cols=%s WHERE id=%s", (rows, cols, v["id"]))

    if new_seats:
        cur.executemany(
            "INSERT INTO venue_seat (id,venue_id,seat_no,row_no,col_no,position_desc,zone,seat_type,status) "
            "VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s)", new_seats)
        print(f"新增座位 {len(new_seats)} 个")
    conn.commit()

    print("\n各场地座位布局：")
    for vid, name, rows, cols, cnt, tag in shape_report:
        print(f"  {vid} {name:<18} {rows:>2}排×{cols:>2}列 = {cnt:>5} 座  [{tag}]")

    # ---------------- 2. 讲座绑定场地 ----------------
    cur.execute("SELECT id, capacity, venue_id FROM lecture WHERE deleted=0")
    lectures = cur.fetchall()
    print(f"\n讲座 {len(lectures)} 场")

    cur.execute("SELECT lecture_id, COUNT(*) FROM registration WHERE deleted=0 AND status IN %s "
                "GROUP BY lecture_id", (OCCUPYING,))
    occ = dict(cur.fetchall())

    def pick(old_cap, need):
        pool = []
        for v in venues:
            if v["capacity"] < need:
                continue
            # 场地比限额大太多就压权重：60 人的讲座不该塞进 1500 人的厅
            gap = (v["capacity"] - old_cap) / max(old_cap, 1)
            w = 1.0 / (1.0 + gap) ** 2
            if old_cap >= 300 and v["type"] in (2, 3):
                w *= 1.8          # 大型讲座更可能进报告厅/剧场/体育馆
            elif old_cap <= 40 and v["type"] == 1:
                w *= 1.6          # 小讲座更可能在教室
            elif old_cap <= 40 and v["capacity"] > 300:
                w *= 0.15         # 小讲座几乎不会占大场地
            pool.append((v, w))
        total = sum(w for _, w in pool)
        x = random.random() * total
        for v, w in pool:
            x -= w
            if x <= 0:
                return v
        return pool[-1][0]

    cur.execute("DROP TABLE IF EXISTS lecture_venue_assign")
    cur.execute("CREATE TABLE lecture_venue_assign (lecture_id BIGINT PRIMARY KEY, venue_id BIGINT, location VARCHAR(100))")

    rows = []
    used = defaultdict(int)
    for lid, cap, cur_vid in lectures:
        need = max(occ.get(lid, 0), 1)
        cap = cap or need
        v = pick(cap, max(cap, need))
        used[v["id"]] += 1
        rows.append((lid, v["id"], v["name"]))

    for i in range(0, len(rows), 5000):
        cur.executemany("INSERT INTO lecture_venue_assign (lecture_id,venue_id,location) VALUES (%s,%s,%s)",
                        rows[i:i + 5000])
    conn.commit()
    print("映射表写入完成，开始回写 lecture ...")

    cur.execute("""
        UPDATE lecture l JOIN lecture_venue_assign m ON m.lecture_id = l.id
           SET l.venue_id = m.venue_id, l.location = m.location
    """)
    conn.commit()
    print(f"lecture 回写 {cur.rowcount} 行")
    cur.execute("DROP TABLE lecture_venue_assign")
    conn.commit()

    print("\n讲座落到各场地的数量：")
    for v in venues:
        print(f"  {v['id']} {v['name']:<18} {used[v['id']]:>6} 场")

    # ---------------- 3. 补路线图 ----------------
    cur.execute("SELECT venue_id, COUNT(*) FROM venue_route GROUP BY venue_id")
    route_count = dict(cur.fetchall())
    cur.execute("SELECT MAX(id) FROM venue_route")
    next_route_id = (cur.fetchone()[0] or 0) + 1

    COLORS = {"ENTRY": "#409EFF", "SEAT": "#36CFC9", "EXIT": "#67C23A",
              "EMERGENCY": "#F56C6C", "TOILET": "#E6A23C"}
    new_routes = []
    for i, v in enumerate(venues):
        if route_count.get(v["id"], 0) >= 5:
            continue
        rows_, cols_ = v["grid_rows"], v["grid_cols"]
        floor = v["floor"]
        # 每个场地一套独立坐标：进门方向、楼层高度、场地面宽都参与计算
        door_x = 62 + (i * 3) % 18
        aisle_x = 46 + (i * 7) % 12
        side = i % 4
        gate_x, gate_y = (2, 30 + (i * 5) % 40) if side == 0 else \
                         (98, 30 + (i * 5) % 40) if side == 1 else \
                         (20 + (i * 9) % 60, 98) if side == 2 else (20 + (i * 9) % 60, 2)
        front_y = 22 + (i * 3) % 6
        mid_y = 44 + rows_ % 8
        rear_y = min(88, 66 + (i * 2) % 14)
        stair_x = 6 + (i * 4) % 10
        wc_y = 20 + (i * 6) % 30

        entry_path = f"{gate_x},{gate_y};{aisle_x},86;{aisle_x},{front_y};{int(aisle_x) + 4},{front_y}"
        seat_path = f"{int(aisle_x) + 4},{front_y};{int(aisle_x) + 4},{mid_y};{aisle_x},{mid_y}"
        exit_path = f"{aisle_x},{mid_y};{aisle_x},{rear_y};{door_x},{rear_y};{door_x},96"
        emergency_path = f"{door_x},{rear_y};{door_x},92;{stair_x},92;{stair_x},99"
        toilet_path = f"{door_x},{rear_y};{door_x},{wc_y};{stair_x + 2},{wc_y}"

        entries = [
            ("ENTRY", f"{v['room_no']} 正门 → 前区",
             f"从{v['building']} {floor} 层沿指示牌到 {v['room_no']} 正门，进门后按过道向前走到第 1 排，本厅共 {rows_} 排 {cols_} 列",
             entry_path, 1),
            ("SEAT", f"前区 → {rows_ // 2 + 1} 排座位",
             f"前区沿侧过道向后，第 {rows_ // 2 + 1} 排起为居中区域，座位扶手贴有排号列号",
             seat_path, 1),
            ("EXIT", f"{v['room_no']} 散场缓退",
             f"散场时随人流沿侧过道向后，从 {v['room_no']} 后门离开，经{v['building']}西侧楼梯下楼，避免在门口滞留",
             exit_path, 1),
            ("EMERGENCY", f"{v['room_no']} 紧急疏散",
             f"听到警报后立即停止活动，按就近原则从 {v['room_no']} 两侧门撤离，禁止使用电梯，下楼后到{v['building']}前广场集合",
             emergency_path, 1),
            ("TOILET", f"{v['room_no']} 洗手间",
             f"出{v['room_no']} 门沿走廊直行约 15 米，走廊尽头右手边即洗手间；{floor} 层无洗手间时下 1 层",
             toilet_path, 1),
        ]
        for rtype, name, direction, path, sort in entries:
            new_routes.append((next_route_id, v["id"], rtype, name, direction, path,
                               COLORS[rtype], sort, 1))
            next_route_id += 1

    if new_routes:
        cur.executemany(
            "INSERT INTO venue_route (id,venue_id,route_type,name,direction,path_json,color,sort,status) "
            "VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s)", new_routes)
        print(f"\n新增路线 {len(new_routes)} 条（覆盖 {len(new_routes) // 5} 个场地）")
    conn.commit()

    # ---------------- 4. 校验 ----------------
    print("\n===== 校验 =====")
    checks = [
        ("未绑定场地的讲座", "SELECT COUNT(*) FROM lecture WHERE deleted=0 AND venue_id IS NULL"),
        ("讲座限额超过场地容量的", "SELECT COUNT(*) FROM lecture l JOIN venue v ON v.id=l.venue_id "
                                   "WHERE l.deleted=0 AND l.capacity > v.capacity"),
        ("占位超过限额的讲座", "SELECT COUNT(*) FROM (SELECT l.id FROM lecture l JOIN registration r "
                              "ON r.lecture_id=l.id AND r.deleted=0 AND r.status IN "
                              "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED') "
                              "GROUP BY l.id HAVING COUNT(*) > l.capacity) t"),
        ("座位数与容量不符的场地", "SELECT COUNT(*) FROM (SELECT v.id FROM venue v LEFT JOIN venue_seat s "
                                  "ON s.venue_id=v.id WHERE v.deleted=0 GROUP BY v.id "
                                  "HAVING COUNT(s.id) <> v.capacity) t"),
        ("路线不足 5 条的场地", "SELECT COUNT(*) FROM (SELECT v.id FROM venue v LEFT JOIN venue_route r "
                               "ON r.venue_id=v.id GROUP BY v.id HAVING COUNT(r.id) < 5) t"),
        ("路线坐标完全重复的组数", "SELECT COUNT(*) FROM (SELECT path_json FROM venue_route "
                                  "GROUP BY path_json HAVING COUNT(*) > 1) t"),
    ]
    for label, sql in checks:
        cur.execute(sql)
        print(f"  {label}: {cur.fetchone()[0]}")

    cur.close()
    conn.close()


if __name__ == "__main__":
    main()
