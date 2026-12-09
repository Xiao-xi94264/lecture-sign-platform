# 接口文档快照（docs/api-doc）

本目录存放后端接口文档的**离线快照**，供评审与课程设计报告引用。在线文档以 Knife4j 为准：
`http://localhost:8080/api/doc.html`。

## 内容

| 文件 | 说明 |
|---|---|
| `openapi.json` | 由 `GET /api/v3/api-docs` 导出的 OpenAPI 3 描述，含全部路径、参数、响应结构 |
| `screenshots/01-knife4j-home.png` | Knife4j 首页：9 个分组、接口统计（见下表） |

## 导出信息

| 项 | 值 |
|---|---|
| 导出时间 | **2026-12-10 00:52（UTC+8）** |
| 导出环境 | K8s Pod 内后端（`lsp-api:v2`），经 Ingress `http://lecture-sign-platform.course.local/api/v3/api-docs` |
| 后端版本 | `main` @ `e7794d5`（运行镜像 `lsp-api:v2`，该镜像自 P3 重建后无 Java 代码变更，故与 HEAD 的注解一致） |
| OpenAPI 版本 | 3.0.1（springdoc 自动生成） |
| 路径数 | **27** |
| 操作数 | **37**（与 `docs/requirements.md` 第 9.2 节清单一致） |
| 方法分布 | GET 15 / POST 9 / PATCH 6 / PUT 4 / DELETE 3 |
| 分组 | 讲座发布与管理 6 / 报名与候补 9 / 账号与权限 6 / 讲座分类管理 4 / 签到核销 4 / 统计 3 / 用户管理 2 / 讲座评价 2 / 健康检查 1 |

### 相对上一版（2026-12-09）的增量

上一版是 25 路径 / 33 操作，本版 27 / 37。新增 4 个操作全部来自讲座分类域（P1 补齐）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/categories` | 分类列表，含每个分类下的讲座数 `lectureCount` |
| POST | `/categories` | 新建分类（`code` 限 `^[A-Z][A-Z0-9_]*$`） |
| PUT | `/categories/{id}` | 修改分类（刻意不允许改 `code`，避免历史讲座失去引用） |
| DELETE | `/categories/{id}` | 删除分类，被讲座引用时返回 11006 而非依赖物理外键报 40002 |

## 复现方式

```bash
# 方式一：经 Ingress（部署态）
curl -s -H "Host: lecture-sign-platform.course.local" \
     http://127.0.0.1:8090/api/v3/api-docs -o docs/api-doc/openapi.json

# 方式二：本地后端
curl -s http://127.0.0.1:8080/api/v3/api-docs -o docs/api-doc/openapi.json
```

## 说明

- 本文件是**代码注解的产物**，不手改。接口签名调整后重新导出即可，不要直接编辑 `openapi.json`。
- 分组截图只保留首页一张：Knife4j 4.5 的分组是左侧折叠面板，不产生独立路由，逐组截图会得到重复画面，没有证据价值。各分组下的接口清单在首页左栏已完整可见，且 `openapi.json` 中按 tag 分组可查。
- 导出时签到与评价的**写路径已在部署态实测通过**：经 Ingress 提交 `POST /api/feedbacks` → 评价落库 → 报名单 `ATTENDED → EVALUATED` → `status_log` 留痕，见 `evidence/08-e2e/01-business-chain.txt`。因此本快照可作为「接口可用」的证据，而非仅有定义。
- **快照与源码的已知差异（1 处，仅文案）**：本快照由 `lsp-api:v2` 导出。导出后发现 `GET /checkins` 的接口描述过期（原写「用户 ID 过滤待报名端口就绪」），且其权限口径也记错（该接口**仅主办方/管理员**可查，不对学生开放）。源码已更正，但未为一行注解重建镜像，故 `openapi.json` 中该条 description 仍是旧文案。最终重建镜像后会重新导出。
- **已知的显示瑕疵（不影响使用）**：`tags` 数组里「签到核销」出现两次。原因是 `CheckinRecordController`（自助签到 / 批量核销 / 记录查询）与 `AttendedController`（标记听讲）都用了同名 `@Tag`，springdoc 按控制器逐个收集，同名标签被列了两条。**Knife4j 左侧分组会正确合并成一组**，只是 json 里的数组冗余。为这一个字段重建一次镜像不划算，故保留并在此说明。

## 接口与错误码的对应关系

全项目错误码段位表在 `backend/src/main/java/com/lecturesignplatform/common/result/ResultCode.java`，
分段规则：`10xxx` 用户与会话 / `11xxx` 讲座与分类 / `20xxx` 报名 / `30xxx` 签到 / `31xxx` 评价 / `32xxx` 统计 / `40xxx` 通用（参数、鉴权、系统）。
跨段使用会在代码评审时被打回，这条规则由 zjx 统一维护。
