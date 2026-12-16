# 百万级数据自建指南（组员在本机复现）

仓库里**不包含**导出的数据文件（`.data/` 下上百万行 jsonl/tsv 有几百 MB，不进 Git）。
你拉下代码后，按本文在本机重跑一遍生成脚本，就能得到和主开发者本机一样的数据量与页面效果。

预计全程 1～2 小时，主要时间花在抓取课程元数据（联网）和灌库（磁盘 IO）。

---

## 0. 前置条件

| 项 | 要求 |
| --- | --- |
| Python | 3.9+，需要 `pip install pymysql bcrypt` |
| MySQL | 8.0，客户端 `mysql` 在 PATH 里，或后续用 `--mysql` 指定绝对路径 |
| 后端配置 | `application.yml` 里 `DB_PASSWORD` 默认是 `change_me`，本机请用环境变量传，**不要提交真实密码** |
| 建表 | 先执行 `database/schema.sql`，再执行 `database/seed.sql`（场馆/座位/分类等基础数据，必须先生成主办方才能挂讲座） |

所有脚本都可以用环境变量代替命令行参数，推荐先把这几个设好（PowerShell 示例）：

```powershell
$env:LSP_DB_HOST="127.0.0.1"
$env:LSP_DB_PORT="3306"
$env:LSP_DB_USER="root"
$env:LSP_DB_PASSWORD="你的本机密码"
$env:LSP_DB="LectureSignPlatform"
$env:LSP_MYSQL="C:\path\to\mysql.exe"   # 可省略，省略则要求 mysql 在 PATH
```

脚本会读取 `LSP_DB_*`，所以下面命令里不用再写 `--password`。

---

## 1. 生成账号（sys_user，约 8.1 万）

演示账号密码统一 `LSP@2026`。`gen_users.py` 需要一段 BCrypt 串，先自己算一段（同一段全表复用即可，别用明文）：

```powershell
python -c "import bcrypt;print(bcrypt.hashpw(b'LSP@2026', bcrypt.gensalt(rounds=10)).decode())"
```

```powershell
cd tools
python gen_users.py --students 80000 --teachers 1200 --hash "<上一步输出的 $2a$10$... 串>"
```

产出 `tools/data/sys_user.tsv`：80,000 学生 + 1,200 主办方（id 段 `3000001-3001200`）。
管理员账号由 `database/seed.sql` 里的固定记录提供，不由脚本生成。

## 2. 抓讲座元数据（真实来源，约 30 万条）

数据来自 Crossref 公开元数据（真实出版/会议信息，不是随机编造）。脚本带游标，断了重跑会续传。

```powershell
python fetch_crossref.py --target 300000 --out ../.data/lectures_raw.jsonl
```

- 每页 1000 条、间隔 0.15s，300 页。网络正常约 20～40 分钟。
- 中途 Ctrl+C 不会丢进度：游标写在 `../.data/lectures_raw.jsonl.cursor`。
- 该目录已在 `.gitignore` 里，产物不要提交。

## 3. 生成讲座（lecture，30 万场）

```powershell
python gen_lectures.py --src ../.data/lectures_raw.jsonl --organizers 3000001-3001200
```

产出 `tools/data/lectures.tsv` + `lectures_meta.tsv`（后者给下一步算容量/时间用）。
时间线、容量、场地绑定在这一步就按“真实分布 + 少量异常样本”造好，方便演示统计口径。

## 4. 生成报名与反馈（约 159 万报名 / 104 万签到 / 25 万评价）

```powershell
python gen_regs.py --meta ./data/lectures_meta.tsv
```

产出 `registrations.tsv`、`checkins.tsv`、`feedbacks.tsv`。
到场率被刻意做成 93% 左右（含一部分提前取消、一部分未签到），这样统计页不会全是 100% 的假数据。

## 5. 灌库（按外键顺序，别乱序）

```powershell
python load_all.py
```

`load_all.py` 内部按 `sys_user → lecture → registration → checkin_record → feedback` 顺序逐表调 `load_chunked.py`，列清单写死在与表结构一致的位置，避免手抄 `LOAD DATA` 列顺序时把“签到时间”灌进“签到码”。

- 依赖 `local_infile=ON`（脚本会自动带上，服务端 `local_infile` 也要开：`SET GLOBAL local_infile=1;`）。
- 只重灌某张表：`python load_all.py --only registration`。
- 百万行灌库时间主要看磁盘，SSD 上 5～15 分钟。

## 6. 补报名轨迹（status_log，约 334 万条）

报名/取消/候补的状态流水，用于“按人检索”和轨迹回放，由独立脚本幂等重建：

```powershell
python backfill_status_log.py
```

本机实测约 25 分钟，跑完 `status_log` 约 3,341,060 条。重复执行不会产生重复行。

---

## 7. 灌完之后的自检

```sql
SELECT 'sys_user', COUNT(*) FROM sys_user
UNION ALL SELECT 'lecture', COUNT(*) FROM lecture
UNION ALL SELECT 'registration', COUNT(*) FROM registration
UNION ALL SELECT 'checkin_record', COUNT(*) FROM checkin_record
UNION ALL SELECT 'feedback', COUNT(*) FROM feedback
UNION ALL SELECT 'status_log', COUNT(*) FROM status_log;
```

参考值（主开发者本机）：81,212 / 300,008 / 1,594,904 / 1,044,480 / 252,916 / 3,342,478。

数量级一致即可，行数不必完全相同——随机种子相同会一致，但如果你改过 `--seed`，报名数会略有出入。

---

## 8. 性能相关的两个坑（照抄可避免）

1. **缓冲池**：`innodb_buffer_pool_size` 默认 128MB 时，`/api/stats/overview` 冷态要 117～123 秒；改成 4G 后正常。改 `my.ini` 后要重启 MySQL 服务。
2. **主从复制的 1062**：如果配了 3306→3307 复制，`status_log` 这种流水表容易出现“两侧内容一致但主键重复”导致 `Replica_SQL_Running: No`。从库常开 `SET GLOBAL replica_exec_mode='IDEMPOTENT';`，不要追平后改回 STRICT。

---

## 9. 只想看界面、不想跑数据？

`database/seed.sql` + 少量手工数据也能把三端页面跑起来，只是统计卡片数字很小（几十条），图表不好看。
需要“百万级效果”就必须走完上面 1～7 步，这是当前唯一方案——仓库不放数据文件。