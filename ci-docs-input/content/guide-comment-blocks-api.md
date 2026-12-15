# 帖子评论黑名单

黑名单属于 CurrentMusic 登录账号，按服务器保存，仅控制该账号看到的帖子评论与回复引用。拉黑不会限制对方发言，也不会向对方发送通知。歌曲平台评论使用各平台的用户身份。

所有黑名单接口均要求 `Authorization: Bearer <token>`，响应使用 `Cache-Control: no-store`。

| 方法 | 路径 | 结果 |
| --- | --- | --- |
| GET | `/profile/comment-blocks` | `{"users":[{"id":42,"nickname":"听友","avatar":""}]}` |
| PUT | `/profile/comment-blocks/{userId}` | 幂等拉黑，返回 `{"ok":true}` |
| DELETE | `/profile/comment-blocks/{userId}` | 幂等移除，返回 `{"ok":true}` |

拉黑自身或不存在的用户返回 400。未登录返回 401。接口不接受 query token。

带 Bearer 身份读取 `GET /posts/{id}/comments` 时，在分页前过滤被拉黑作者，并移除对这些作者的 `replyTo` 引用。匿名读取保持公开评论。分页游标仍使用评论 ID，拉黑后的页大小与 `nextAfter` 基于可见评论计算。

客户端缓存以标准化服务器地址和账号 ID 为键。进入评论页或黑名单页重新获取云端列表，成功写入云端后更新本机缓存。网络请求失败时提示错误，保留已有缓存。移出黑名单后重新加载评论即可恢复显示。

当前帖子评论没有独立的回复或 @ 推送通道。后续增加此类通知时，需要按通知接收者的黑名单过滤评论作者。
