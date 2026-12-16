#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
生成学生与主办方账号（CSV，供 LOAD DATA 导入）。

设计约束：
  1. 绝不使用真实姓名/学号 —— 姓名从常见姓 + 常见名组合，学号是"年份 + 序号"，
     对应不到任何真人；导入后 data_source 一类字段会标明这是仿真账号。
  2. 密码统一复用库里已有的 BCrypt 串（LSP@2026），避免为了生成密码引入 bcrypt 依赖。
  3. 输出 tab 分隔的 CSV，NULL 写成 \\N，配合 LOAD DATA 使用。

用法：
  python gen_users.py --students 80000 --teachers 1200 --hash '<bcrypt串>' --out-dir ../.data
"""
import argparse
import csv
import os
import random

SURNAMES = "王李张刘陈杨黄赵吴周徐孙马朱胡郭何高林罗郑梁谢宋唐许韩冯邓曹彭曾肖田董袁潘蒋蔡余杜叶程苏魏吕丁任沈姚卢姜崔钟谭陆汪范金石廖贾夏韦付方白邹孟熊秦邱江尹薛闫段雷侯龙史陶黎贺顾毛郝龚邵万钱严覃武戴莫孔向汤"
GIVEN = "伟芳娜秀英敏静丽强磊军洋勇艳杰娟涛明超秀霞平刚桂英建华文博宇轩浩然子涵欣怡雨泽梓萱思远嘉怡俊杰晨曦若曦一诺天宇振宇佳琪梦洁志强建国立新春燕晓东海燕鹏飞雪梅冬梅国庆红梅玉兰"
COLLEGES = [
    "计算机科学与技术学院", "软件学院", "数学与统计学院", "物理与电子科学学院",
    "外国语学院", "经济管理学院", "法学院", "机械工程学院", "化学与化工学院", "生命科学学院",
]
MAJORS = ["软工", "计科", "软件", "大数据", "人工智能", "网络工程", "信息安全", "数学", "统计", "电子"]
CLASS_SUFFIX = ["01", "02", "03", "04", "05", "06"]


def gen_name(rng):
    return rng.choice(SURNAMES) + rng.choice(GIVEN) + (rng.choice(GIVEN) if rng.random() < 0.35 else "")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--students", type=int, default=80000)
    ap.add_argument("--teachers", type=int, default=1200)
    ap.add_argument("--hash", required=True, help="BCrypt 密码串")
    ap.add_argument("--out-dir", default="./data")
    ap.add_argument("--seed", type=int, default=20261210)
    args = ap.parse_args()

    rng = random.Random(args.seed)
    os.makedirs(args.out_dir, exist_ok=True)
    path = os.path.join(args.out_dir, "sys_user.tsv")

    cols = ["id", "username", "password", "real_name", "role_code", "student_no", "employee_no",
            "college", "class_name", "phone", "email", "status", "deleted"]

    n_stu = args.students
    n_tea = args.teachers
    # id 段：学生 2,000,001 起；教师 3,000,001 起；都不与既有 1001~1012 冲突
    with open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_MINIMAL)
        for i in range(n_stu):
            uid = 2000001 + i
            year = 2020 + (i % 6)          # 2020~2025 六级
            seq = 1000 + (i // 6) % 900000
            student_no = f"{year}{seq:06d}"
            name = gen_name(rng)
            college = rng.choice(COLLEGES)
            major = rng.choice(MAJORS)
            cls = f"{major}{year % 100:02d}{rng.choice(CLASS_SUFFIX)}"
            w.writerow([
                uid, f"stu{student_no}", args.hash, name, 1, student_no, r"\N",
                college, cls, f"1{rng.choice('3589')}{rng.randint(100000000, 999999999)}",
                f"stu{student_no}@stu.example.edu.cn", 1, 0,
            ])
        for i in range(n_tea):
            uid = 3000001 + i
            emp = f"T{2015 + i % 10}{1000 + i:05d}"
            name = gen_name(rng)
            college = rng.choice(COLLEGES)
            w.writerow([
                uid, f"teacher{i + 1:04d}", args.hash, name, 2, r"\N", emp,
                college, r"\N", f"1{rng.choice('3589')}{rng.randint(100000000, 999999999)}",
                f"{emp.lower()}@example.edu.cn", 1, 0,
            ])

    print(f"生成 {n_stu} 学生 + {n_tea} 主办方 -> {path}")
    print(f"学生 id 段 2000001~{2000000 + n_stu}，主办方 id 段 3000001~{3000000 + n_tea}")


if __name__ == "__main__":
    main()
