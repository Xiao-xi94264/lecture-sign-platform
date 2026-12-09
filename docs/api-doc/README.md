# 接口文档快照（docs/api-doc）

本目录存放后端接口文档的**离线快照**，供评审与课程设计报告引用。在线文档以 Knife4j 为准：
`http://localhost:8080/api/doc.html`。

## 内容

| 文件 | 说明 |
|---|---|
| `openapi.json` | 由 `GET /api/v3/api-docs` 导出的 OpenAPI 3 描述，含全部路径、参数、响应结构 |
| `screenshots/01-knife4j-home.png` | Knife4j 首页：8 个分组、接口统计 GET 14 / PUT 3 / DELETE 2 / POST 8 / PATCH 6 |

## 导出信息

| 项 | 值 |
|---|---|
| 导出时间 | 2026-12-09 15:59（UTC+8） |
| 后端版本 | `feat/zjx-m2-closeout` 分支，Spring Boot 3.3.5 |
| 路径数 | 25 |
| 操作数 | **33**（与 `docs/requirements.md` 第 9.2 节清单一致） |
| 分组 | 文档管理 1 / 账号与权限 8 / 用户管理 2 / 签到核销 4 / 报名与候补 8 / 讲座发布与管理 8 / 统计 3 / 讲座评价 2 / 健康检查 1 |

## 复现方式

```bash
# 后端启动后（本地 8080 或容器映射端口）
curl -s http://127.0.0.1:8080/api/v3/api-docs -o docs/api-doc/openapi.json
```

## 说明

- 本文件是**代码注解的产物**，不手改。接口签名调整后重新导出即可，不要直接编辑 `openapi.json`。
- 分组截图只保留首页一张：Knife4j 4.5 的分组是左侧折叠面板，不产生独立路由，逐组截图会得到重复画面，没有证据价值。各分组下的接口清单在首页左栏已完整可见，且 `openapi.json` 中按 tag 分组可查。
- 导出时签到与评价的**写路径已实测通过**（报名 → 自助签到 → 标记听讲 → 提交评价，见 `docs/team/progress-check.md` 第 8 节），因此本快照可作为「接口可用」的证据，而非仅有定义。
