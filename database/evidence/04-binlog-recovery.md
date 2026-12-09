# 04 binlog 时间点恢复 —— 实测证据

| 项 | 值 |
|---|---|
| 采集时间 | 2026-12-09 23:42 |
| 采集人 | zjx（组长） |
| 复现脚本 | `database/evidence/04-binlog-recovery.sh` |
| 原始输出 | `04-binlog-recovery-result.txt` |
| 执行账号 | root（业务账号 `lsp` 无 `REPLICATION CLIENT`/`SUPER`，被迫用 root —— 这本身是正确的权限设计） |
| 结果 | 5 行误删数据 **100% 恢复**，重放耗时 **200 ms** |

## 1. 前置配置（本机实测值）

```
Variable_name	Value
binlog_format	ROW
gtid_mode	ON
log_bin	ON
server_id	1
```

| 参数 | 取值 | 为什么 |
|---|---|---|
| `log_bin` | ON | 不开就没有 binlog，任何恢复都无从谈起 |
| `binlog_format` | **ROW** | 记录行镜像而不是 SQL 文本。恢复时不重新执行 `NOW()`、`UUID()`、会话字符集等"当时上下文"，中文不会因主从/重放时的字符集差异变成乱码（实测恢复后中文完好） |
| `gtid_mode` | ON | 每个事务有全局唯一编号，主从切换/重放时能精确判断"哪些已执行"，不必人工推算 file+position |
| `server_id` | 1 | 复制拓扑里必须唯一，主从实验里从库设 2 |

> ⚠️ **交付给 Docker 时必须补参数**：`docker-compose.yml` 的 mysql 服务要显式加
> `--log-bin --server-id=1 --binlog-format=ROW --log-bin-trust-function-creators=1`。
> 官方镜像默认**不开** binlog；而 binlog 一开，`CREATE TRIGGER` 就需要
> `SUPER` 或 `log_bin_trust_function_creators=1`（P0 阶段踩过 `ERROR 1419`，已记录）。

## 2. 位点记录

```
P1 = 198     ← FLUSH BINARY LOGS 后新文件的起点（插入前）
P2 = 1183    ← 5 条 INSERT 之后、DELETE 之前（恢复的上界）
P3 = 2356    ← DELETE 之后
文件 = binlog.000047
```

**为什么要先 `FLUSH BINARY LOGS`**：造数阶段产生了 28 个 107 MB 的 binlog 文件，
直接在历史文件里定位区间既慢又容易把别的业务写入一起重放。
切一个新文件后起点固定为 `198`，区间干净、可复现。

## 3. 解析 binlog：先证明"能看到误删"

**P1~P2（插入段）**：

```
# at 1152  Write_rows: table id 106 flags: STMT_END_F
### INSERT INTO `lecturesignplatform`.`lecture`
###   @1=999100000000000001
### INSERT INTO `lecturesignplatform`.`lecture`
###   @1=999100000000000002
...（共 5 条）
```

**P2~P3（删除段）**：

```
# at 2325  Delete_rows: table id 106 flags: STMT_END_F
### DELETE FROM `lecturesignplatform`.`lecture`
###   @1=999100000000000001
### DELETE FROM `lecturesignplatform`.`lecture`
###   @1=999100000000000002
...（共 5 条，id 一个不差）
```

命令：

```bash
mysqlbinlog --base64-output=DECODE-ROWS -v \
            --start-position=198 --stop-position=1183 binlog.000047
```

- `--base64-output=DECODE-ROWS`：把 ROW 事件的二进制解析成人能读的 `###` 伪 SQL。
  **不加只会看到一团 base64**，无法确认"到底删了哪几行"。
- `-v`：verbose，输出列值。
- **这一步的意义**：恢复前必须先证明"binlog 里确实有这段数据"。
  否则恢复成功也可能只是"数据本来就没删掉"。

## 4. 重放恢复

```bash
mysqlbinlog --start-position=198 --stop-position=1183 --skip-gtids binlog.000047 | mysql -u root
```

```
重放退出码=0，耗时 200 ms
```

重放后验证：

```
5
999100000000000001	BINLOG 恢复测试 01	binlog 恢复实验第 1 条
999100000000000002	BINLOG 恢复测试 02	binlog 恢复实验第 2 条
999100000000000003	BINLOG 恢复测试 03	binlog 恢复实验第 3 条
999100000000000004	BINLOG 恢复测试 04	binlog 恢复实验第 4 条
999100000000000005	BINLOG 恢复测试 05	binlog 恢复实验第 5 条
```

**5 行全部回来，中文完好，一条不多一条不少。丢失数据 = 0。**

### `--skip-gtids` 是必须的

GTID 模式下直接重放会报 `GTID already exists`——因为 `gtid_mode=ON` 要求
每个 GTID 事务在实例上**只执行一次**，而这段 binlog 的 GTID 早就执行过了。
`--skip-gtids` 让输出不带 `SET @@SESSION.GTID_NEXT`，以匿名事务重放，
等于"把这段历史再演一遍"，绕开一次性约束。

这是时间点恢复最容易卡住的地方：报错信息看着像权限问题，实际是 GTID 语义。

## 5. 踩坑记录：脚本必须幂等

第一版脚本没清理上一轮残留，第二次执行时：

```
ERROR 1062 (23000) at line 2: Duplicate entry '999100000000000001' for key 'lecture.PRIMARY'
P2 = 198（插入后 / 误删前，恢复的上界）
...
########## 8. 验证恢复结果 ##########
0
```

INSERT 撞主键 → `P2` 等于 `P1` → 重放区间为空 → **"恢复 0 行"但脚本退出码 0**。
这是最危险的一类失败：**看起来跑完了，其实什么都没做**。

修正：脚本第 2.5 步先 `DELETE` 测试段，保证每次从干净状态开始。
教训写在脚本注释里——**任何时间点恢复脚本，第一步必须是清干净，而不是假设库是干净的**。

## 6. 这次恢复的时间账（答辩会被问）

| 环节 | 耗时 |
|---|---|
| 定位位点（`SHOW BINARY LOG STATUS`） | 瞬间 |
| 解析并确认误删事件 | < 1 s（区间只有 2 KB） |
| 重放恢复 | **200 ms** |
| 数据丢失 | **0 行** |

真实的 100 万行库如果发生误删，恢复耗时取决于"误删前有多少 binlog 要重放"，
不是取决于表有多大。**binlog 越久没归档，恢复越慢**——这也是要定期
`PURGE BINARY LOGS` / 做全备的原因（本实验未做全备，属已知缺口，如实说明）。

## 7. 与主从复制的衔接

同一个 binlog 流既能做时间点恢复，也能喂从库——`05-replication` 直接用
`CHANGE REPLICATION SOURCE TO ... SOURCE_AUTO_POSITION=1`，靠 GTID 自动对齐，
不需要手工指定 file/position。两者是同一套机制的两个用法。
