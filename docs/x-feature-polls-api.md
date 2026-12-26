# CurrentMusicX CI 新功能投票

面向 CurrentMusicX CI 版本的「新功能上线轻打扰弹窗」投票接口。客户端拉取生效中的投票活动，由**已登录 CurrentMusic 账号**提交点赞（`like`）或点踩（`dislike`），服务端严格按账号去重并永久留存每次投票、改票和撤回的完整历史流水，方便维护者根据采纳情况决定功能正式采用、继续迭代或下线。

全部投票接口均强制返回 `Cache-Control: no-store`，避免代理或浏览器缓存个人投票状态与实时票数。

## 生命周期与采纳结论

投票活动**不支持物理删除**，历史票数、流水记录与管理操作日志永久留存。

| 字段 | 取值 | 含义 |
| --- | --- | --- |
| `status` | `draft` | 草稿，仅管理端可见，客户端详情接口返回 `404`。 |
| `status` | `active` | 进行中；若设置了 `startsAt`/`endsAt`，仅在时间窗内接受投票。 |
| `status` | `closed` | 已结束，停止接受投票、改票与撤回，可公开查阅最终票数与结论。 |
| `status` | `archived` | 已归档，不再出现在客户端列表，但管理端与历史流水仍可查询。 |
| `decision` | `pending` | 待定（默认）。 |
| `decision` | `adopted` | 正式采用。 |
| `decision` | `removed` | 已下线移除。 |
| `decision` | `iterating` | 继续迭代调整。 |

## 客户端轻打扰接入建议

1. 启动或进入主界面后请求 `GET /cm/x/polls?channel=ci&appVersion=<当前版本>&unvotedOnly=1`。
2. 返回的 `items` 为空时**不弹窗、不打扰**。
3. 建议仅在 `authenticated: true` 且 `acceptingVotes: true` 时弹出投票卡片；未登录用户如需展示可引导登录后投票（提交接口强制 `Authorization: Bearer <token>`）。
4. 版本比较采用语义版本 + CI 序号规则：`1.3.6-ci.324 > 1.3.6-ci.323 > 1.3.6 > 1.3.5-ci.999`（允许可选 `v` 前缀与 `+build` 后缀）。当投票配置了 `minVersion` 时，未上报或格式无效的 `appVersion` 不会匹配该投票。

---

## GET /cm/x/polls

可选 `Authorization: Bearer <CurrentMusic 会话令牌>`。未登录也可读取公开票数，`myVote` 返回 `null`、`authenticated` 返回 `false`。

| 查询参数 | 默认值 | 说明 |
| --- | --- | --- |
| `channel` | `ci` | `ci`（返回 `ci` 与 `all`）、`stable`（返回 `stable` 与 `all`）或 `all`。 |
| `status` | `active` | `active`（当前时间窗内有效）、`closed`（含已过期）或 `all`（不含 `draft`、`archived`）。 |
| `appVersion` | 空 | 客户端版本号，如 `1.3.6-ci.323`，用于匹配投票的 `minVersion`。 |
| `unvotedOnly` | `0` | 传 `1` 或 `true` 时，在已登录状态下仅返回当前账号尚未投票的活动。 |
| `limit` | `20` | 整数，`1`–`50`。 |

```json
{
  "items": [
    {
      "id": 12,
      "featureKey": "ci.lyric_island",
      "title": "新版歌词悬浮窗",
      "summary": "在后台切歌时显示轻量胶囊歌词条。",
      "detail": "可在设置 → 播放中关闭，仅面向 CI 版本测试。",
      "channel": "ci",
      "minVersion": "1.3.6-ci.323",
      "status": "active",
      "acceptingVotes": true,
      "decision": "pending",
      "decisionNote": "",
      "pinned": true,
      "startsAt": 0,
      "endsAt": null,
      "closedAt": null,
      "decidedAt": null,
      "createdAt": 1798276000,
      "updatedAt": 1798276100,
      "counts": {
        "like": 42,
        "dislike": 7,
        "total": 49,
        "approvalRate": 0.8571
      },
      "myVote": null
    }
  ],
  "count": 1,
  "authenticated": true,
  "serverTime": 1798276200
}
```

## GET /cm/x/polls/{id}

可选 `Authorization: Bearer <token>`。获取单条投票详情（含 `authenticated` 与 `serverTime`）。不存在或仍为 `draft` 状态时返回 `404`。

## PUT /cm/x/polls/{id}/vote

需要 `Authorization: Bearer <CurrentMusic 会话令牌>`。按 `(poll_id, user_id)` 严格去重，进行中支持改票（赞/踩互切）和更新理由。

```json
{
  "vote": "like",
  "comment": "切换顺滑，不遮挡通知栏",
  "appVersion": "1.3.6-ci.325",
  "channel": "ci"
}
```

| 字段 | 约定 |
| --- | --- |
| `vote` | 必填，仅支持 `like` 或 `dislike`。 |
| `comment` | 可选，简短理由，去除首尾空白后最多 300 字。 |
| `appVersion` | 可选，客户端版本号，最多 64 字符（用于管理端版本分布统计与流水留存）。 |
| `channel` | 可选，`ci`、`stable` 或空串。 |

响应返回 `200`：

- 首次投票：`changed: true`、`action: "vote"`，流水表写入 `action="vote"`。
- 修改立场或理由：`changed: true`、`action: "change"`，流水表写入 `action="change"` 并保留 `previousVote`。
- 重复提交完全相同的 `vote` 与 `comment`：幂等返回 `changed: false`、`action: "unchanged"`，不写入冗余流水。

```json
{
  "ok": true,
  "changed": true,
  "action": "vote",
  "pollId": 12,
  "counts": { "like": 43, "dislike": 7, "total": 50, "approvalRate": 0.86 },
  "myVote": {
    "vote": "like",
    "comment": "切换顺滑，不遮挡通知栏",
    "appVersion": "1.3.6-ci.325",
    "channel": "ci",
    "createdAt": 1798276200,
    "updatedAt": 1798276200
  }
}
```

投票未开始、已结束或已归档时返回 `409`。

## DELETE /cm/x/polls/{id}/vote

需要 `Authorization: Bearer <CurrentMusic 会话令牌>`。撤回本人当前有效票（仅 `acceptingVotes: true` 时允许）。可选 JSON 请求体 `{ "appVersion": "...", "channel": "ci" }` 用于记录撤回时的客户端信息。

撤回后计数立即回退、`myVote` 置为 `null`，并在流水表追加 `action: "withdraw"`（保留 `previousVote`）。当前无票时幂等返回 `withdrawn: false`。结票后撤回返回 `409`。

---

## 管理端接口（RBAC）

管理端统一使用 `Authorization: Bearer <管理员会话令牌>`，权限点在「管理员面板 → 权限控制」中独立配置：

- `x_polls.read`：查看投票列表、详情、按版本分布、当前有效票及每次投票流水（`GET /cm/admin/x/polls*`）。
- `x_polls.write`：创建、编辑、变更状态与记录采纳结论（`POST/PUT /cm/admin/x/polls*`）。

所有写接口均采用 `revision` 乐观锁，版本号冲突返回 `409`；每次管理操作写入 `adminLogs`。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/cm/admin/x/polls` | 列表与汇总卡片；支持 `status`、`decision`、`channel`、`q`、`limit`（1–100）、`offset`。 |
| `POST` | `/cm/admin/x/polls` | 创建投票，返回 `201`。`status` 创建时支持 `draft` 或 `active`（默认 `active`）。 |
| `GET` | `/cm/admin/x/polls/records` | 全局每次投票流水时间线；支持 `pollId`、`userId`、`action`（`vote`/`change`/`withdraw`）、`before`、`limit`。 |
| `GET` | `/cm/admin/x/polls/{id}` | 单条投票详情，含 `versionBreakdown`（按 `appVersion` 聚合赞踩）与 `adminLogs`。 |
| `PUT` | `/cm/admin/x/polls/{id}` | 编辑元数据，必须携带当前 `revision`。 |
| `POST` | `/cm/admin/x/polls/{id}/status` | `{revision, status, note?}`，切换 `draft`/`active`/`closed`/`archived`。已过截止时间重新开启会返回 `400`。 |
| `POST` | `/cm/admin/x/polls/{id}/decision` | `{revision, decision, decisionNote?, closePoll?}`，记录采纳结论；`closePoll: true` 时同步结票。 |
| `GET` | `/cm/admin/x/polls/{id}/votes` | 查看当前有效票明细；支持 `vote=all\|like\|dislike`、`limit`、`offset`。 |
| `GET` | `/cm/admin/x/polls/{id}/records` | 查看该投票每次提交/改票/撤回的完整历史流水；支持 `action`、`userId`、`before`、`limit`。 |

## 错误码速查

| HTTP | 常见原因 |
| --- | --- |
| `400` | 参数类型、长度、枚举值、`minVersion`、`startsAt`/`endsAt` 或已过期重开校验失败。 |
| `401` | 投票写接口或管理接口未携带有效 Bearer 会话令牌。 |
| `403` | 普通账号或被撤销 `x_polls.read`/`x_polls.write` 权限的管理员访问管理接口。 |
| `404` | 投票不存在，或客户端尝试访问 `draft` 状态投票。 |
| `409` | 投票未开始/已结束无法投票或撤回，或管理端 `revision` 乐观锁冲突。 |
| `429` | 触发后端通用每 IP 频控。 |
