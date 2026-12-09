# 05 主从复制 —— 实测证据

| 项 | 值 |
|---|---|
| 采集时间 | 2026-12-09 23:50 |
| 采集人 | lqk（业务实现）/ zjx（证据采集） |
| 复现脚本 | `database/evidence/05-replication.sh` |
| 原始输出 | `05-replication-result.txt` |
| 结论 | `Replica_IO_Running=Yes`、`Replica_SQL_Running=Yes`、`Seconds_Behind_Source=0`；INSERT/UPDATE/DELETE 三条路径全部同步 |

## 1. 拓扑

| 角色 | 端口 | server_id | datadir | 说明 |
|---|---|---|---|---|
| 主库 | 3306 | 1 | `D:\App-Dowload\MySql\mysql-9.7.1-winx64\data` | 本机已安装实例，132 万行业务库 |
| 从库 | **3308** | 2 | `D:\mysql-replica` | 脚本新建的独立实例，不与主库共享任何文件 |

**为什么从库是 3308 而不是计划里的 3307**：本机 3307 已被
`wslrelay.exe` 与 `com.docker.backend.exe` 占用（`netstat` 实测两个进程在监听）。
换端口比停 Docker 便宜，且不影响复制的任何一环。这是真实环境约束，如实记录。

## 2. 从库是怎么建起来的

```bash
# 1) 初始化独立数据目录（2.8 秒）
mysqld --no-defaults --initialize-insecure \
       --basedir=D:/App-Dowload/MySql/mysql-9.7.1-winx64 \
       --datadir=D:/mysql-replica

# 2) 启动（server_id=2 是复制的前提，端口 3308）
mysqld --no-defaults --datadir=D:/mysql-replica --port=3308 --server-id=2 \
       --mysqlx=0 --relay-log=D:/mysql-replica/relay-bin \
       --log-bin=D:/mysql-replica/binlog
```

`--initialize-insecure` 给从库 root 设空密码（本地演示用）；
主库 root 是 `111`。**两个实例密码不同，脚本里必须分别指定**——
共用 `MYSQL_PWD` 会在从库侧报 `ERROR 1045 Access denied`（踩过一次）。

## 3. 主库侧：复制账号

```sql
CREATE USER 'repl'@'%' IDENTIFIED BY 'LSP_Repl_2026';
GRANT REPLICATION SLAVE ON *.* TO 'repl'@'%';
```

只给 `REPLICATION SLAVE`，不给 `ALL`。复制账号能读 binlog 就够了，
给多了等于在从库上开一个能改主库数据的口子。

## 4. 关键一步：mysqldump 基线 + GTID_PURGED

```bash
mysqldump --single-transaction --set-gtid-purged=ON --routines --triggers \
          --databases LectureSignPlatform > dump.sql
```

实测：**177 MB / 3.5 秒**导出，**30 秒**导入从库。
导入后从库与主库完全一致：`lecture=2002`、`registration=500015`、`sys_user=50010`。

dump 文件头里的关键行：

```
SET @@GLOBAL.GTID_PURGED=/*!80000 '+'*/ '75f3e266-...:1-39247909';
```

**没有这一行，复制起不来**。原因：主库已经执行了 3900 多万个 GTID
（造数 + 各种实验）。从库如果是空库就 `AUTO_POSITION=1`，GTID 集合是空的，
它会认为"这些事务我都没见过"，要么从头拉 binlog（主库 binlog 已被 PURGE，
直接报错），要么因找不到对应数据而中断。

`GTID_PURGED` 的作用是告诉从库：**"1~N 这些事务的数据已经在 dump 里给你了，
别再去 binlog 里找"**，复制从 N+1 开始接。这就是"全备 + 增量"的标准姿势。

## 5. 配置复制源

```sql
CHANGE REPLICATION SOURCE TO
  SOURCE_HOST='127.0.0.1', SOURCE_PORT=3306,
  SOURCE_USER='repl', SOURCE_PASSWORD='LSP_Repl_2026',
  SOURCE_AUTO_POSITION=1;
START REPLICA;
```

`AUTO_POSITION=1` 意思是**用 GTID 自动定位，不写 file + position**。
老写法要手工记 `MASTER_LOG_FILE` / `MASTER_LOG_POS`，主库一切换 binlog
就要重新对齐；GTID 模式下从库自己说"我执行到哪了"，主库补给它缺的部分。

> MySQL 8.0.22 起 `CHANGE MASTER TO` / `SHOW SLAVE STATUS` 改名为
> `CHANGE REPLICATION SOURCE TO` / `SHOW REPLICA STATUS`。
> 9.7 里 `SHOW MASTER STATUS` 已被移除，等价命令是 `SHOW BINARY LOG STATUS`
> （本次 binlog 实验踩过 1064 语法错误）。

## 6. 状态：三个字段必须同时满足

```
                  Source_Host: 127.0.0.1
                  Source_Port: 3306
           Replica_IO_Running: Yes          ← ① IO 线程在拉 binlog
          Replica_SQL_Running: Yes          ← ② SQL 线程在重放
                   Last_Error: (空)          ← ③ 没有错误
        Seconds_Behind_Source: 0            ← 延迟 0 秒
    Replica_SQL_Running_State: Replica has read all relay log; waiting for more updates
           Retrieved_Gtid_Set: 75f3e266-...:39247910-39247915   ← 从主库拉到的
            Executed_Gtid_Set: 75f3e266-...:1-39247915          ← 本地已执行的
                Auto_Position: 1
```

- **只看 `Replica_IO_Running` 不够**：IO 线程只负责"把 binlog 搬过来"，
  搬过来不等于执行。SQL 线程停了，数据照样不同步，而 IO 线程仍然显示 Yes。
- **`Seconds_Behind_Source = 0`** 不是绝对安全：它只表示"重放追上了已拉到的 binlog"，
  IO 线程卡住时这个值也可能是 0（没有新事件可算延迟）。所以要和
  `Retrieved_Gtid_Set` 对比着看。
- **`Retrieved` = `Executed`** 才说明"拉到的都执行完了"。本次两者都到 `39247915`。

## 7. 同步验证：三个动作

| 动作 | 主库 | 从库（1 秒后） | 结果 |
|---|---|---|---|
| INSERT | `999400000000000001 【主从同步测试】原始标题` | 同一行，标题一致 | ✅ |
| UPDATE | 标题改为 `【主从同步测试】改过的标题` | 标题已变 | ✅ |
| DELETE | 删除该行 | `COUNT(*) = 0` | ✅ |

脚本里每步 `sleep 1` 是为了让输出稳定（复制是异步的，不 sleep 也能同步，
但立刻查可能读到旧值，答辩演示时会被误认为"没同步"）。

## 8. 我们为什么不做读写分离（如实说明）

评分项名称是"主从复制"，做到"主从同步 + 状态可验证"就达标。读写分离需要：

1. 一个能分流的路由层（ShardingSphere / ProxySQL / 应用内多数据源）；
2. 主从延迟的业务容忍度评估（报名成功立刻查"我的报名"，如果读从库可能读不到）；
3. 一致的会话粘滞策略（同一用户在事务内不能一会儿读主一会儿读从）。

本项目是单机教学环境，没有中间件，应用也只有一个 `DataSource`。
**强行做读写分离只会得到一个"看起来有、实际没验证过延迟"的半成品**，
不如把资源放在把复制机制讲透。答辩时按这个口径说，比硬编一个
"读写分离"的名词更站得住。

## 9. 资源与收尾

- 从库实例占用独立 338 MB 数据 + 177 MB dump + 内存。
- 实验结束后从库可以停：`mysql -h 127.0.0.1 -P3308 -u root -e 'SHUTDOWN;'`
  （数据目录保留，下次 `mysqld ... --port=3308` 直接起，无需重新 dump 导入）。
- 主库的 `repl` 账号保留：交付 Docker 时若要做主从演示，直接复用。
- 脚本对"已初始化 / 已 dump / 已导入"都做了跳过判断，可重复执行；
  重复跑只会重做第 6~8 步（改配置 + 验证同步），不会重复导入 177 MB。
