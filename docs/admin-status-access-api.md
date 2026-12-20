# 管理台服务事件与账号权限

管理台所有 `/cm/admin/` 请求使用 `Authorization: Bearer …`。权限按请求校验，结果禁止缓存。站长和超管保留完整管理权限。普通管理员保留原有日常权限，新增的状态事件权限由站长或超管单独授予。普通用户具备账号功能的默认访问权限。

## 账号权限

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/cm/admin/access/me` | 当前管理员的有效管理权限、角色与 `canManage` |
| GET | `/cm/admin/access/users/{uid}` | 目标账号可配置的权限、版本号及最近变更 |
| PUT | `/cm/admin/access/users/{uid}` | 保存指定权限的覆盖值 |

只有站长或超管可以查看和设置普通管理员、普通用户的权限。已持有站长或超管角色的账号使用受保护的角色权限。普通管理员无法授予角色或更改同级及以上账号的密码、会话、禁用状态、资料和积分。角色变更与权限覆盖均留有审计记录。

提交时提供当前 `revision` 和要修改的 `overrides`。`true` 代表显式允许，`false` 代表限制，`null` 恢复角色默认。省略的权限保持原值。并发编辑返回 `409`，需重新读取。

```json
{"revision":0,"overrides":{"status.read":true,"status.draft":true,"users.security":false}}
```

管理权限可按模块区分查看与操作，例如查看用户、重置密码、强制下线、查看 AI 对话、修改模型设置和发布服务事件。账号功能可限制发帖与评论、聊天室、一起听、音频取址、个人曲库、AI 和开发者应用。一起听会下发播放地址，因此需要同时拥有一起听和播放取址权限。公开帖子、公告、搜索、歌词等游客资料仍按公开规则提供。新签发的站内投屏地址会在每次拉流时重新检查播放权限。第三方直链和升级前签发的投屏地址按各自有效期结束。

## 服务状态事件

| 方法 | 路径 | 权限 |
| --- | --- | --- |
| GET | `/cm/admin/status/events` | `status.read` |
| GET | `/cm/admin/status/events/{id}` | `status.read` |
| POST | `/cm/admin/status/events` | `status.draft` |
| PUT / DELETE | `/cm/admin/status/events/{id}` | 草稿 `status.draft`，已发布 `status.publish` |
| POST | `/cm/admin/status/events/{id}/publish` | `status.publish` |
| POST | `/cm/admin/status/events/{id}/updates` | `status.publish` |
| POST | `/cm/admin/status/events/{id}/restore` | 草稿 `status.draft`，已发布 `status.publish` |

列表支持 `visibility=all|draft|published|deleted` 及 `before` 游标，每页至多 30 条。保存草稿或编辑资料使用 `kind`（`incident` 或 `maintenance`）、`title`、`description`、`affected`、`impact`（`notice`、`degraded`、`outage`）和 Unix 秒级时间 `startsAt`。维护事件还需提供 `plannedEnd`。事件创建后类型固定。除创建外，写操作均需提供所见版本的 `revision`。

进展请求包含 `state` 和公开文本 `note`。故障可以调查、定位、观察或解决，维护可以计划、开始、完成或取消。详情返回当前可进入的 `nextStates`。删除将事件移入回收站，恢复会保留它原来的发布状态。

状态页导出任务合并 Gatus 探测与已发布的人工事件。草稿、删除记录和操作者信息不会写入公开快照。已发布的进展同步至事件日历、通告和 RSS，现有探测可用率继续依据 Gatus 数据计算。


## 状态邮件

发布、编辑已发布通告及发布进展后，系统把通知加入邮件队列。Gatus 对同一服务连续探测失败两次后，也会发送故障提醒。一次检查中同时确认的故障合并到一封邮件。启用通知时已有的故障和通告不补发。

通知单独投递给每个已绑定邮箱的注册账号。同一通知对相同地址去重，SMTP 暂时不可用时保留待投递记录。邮件沿用注册验证码的视觉模板，内容为事件详情和状态页链接。
