# 网易云代理 T1

详见[统一请求约定](conventions.md)，上游说明不能覆盖本站权限边界。

## /cm/ncm/ad/listening/rights

获取免费听时长状态

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取免费听剩余时长

**接口地址 :** `/ad/listening/rights`

**调用例子 :** `/ad/listening/rights`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ad/listening/rights' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/aidj/content/rcmd

私人 DJ

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口可以获取私人 DJ 的推荐内容 (包括 DJ 声音和推荐歌曲)

**接口地址:** `/aidj/content/rcmd`

**可选参数：** `longitude` `latitude` : 当前的经纬度


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/aidj/content/rcmd' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/album/sublist

获取已收藏专辑列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得已收藏专辑列表

**可选参数 :**
`limit`: 取出数量 , 默认为 25

`offset`: 偏移数量 , 用于分页 , 如 :( 页数 -1)\*25, 其中 25 为 limit 的值 , 默认
为 0

**接口地址 :** `/album/sublist`

**调用例子 :** `/album/sublist` ( 周杰伦 )


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/album/sublist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/artist/new/mv

关注歌手新 MV

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取关注歌手新 MV

**可选参数 :** `limit`: 取出评论数量 , 默认为 20

`before`: 上一页数据返回的 publishTime 的数据

**接口地址 :** `/artist/new/mv`

**调用例子 :** `/artist/new/mv?limit=1` `/artist/new/mv?limit=1&before=1602777625000`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/artist/new/mv' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/artist/new/song

关注歌手新歌

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取关注歌手新歌

**可选参数 :** `limit`: 取出评论数量 , 默认为 20

`before`: 上一页数据返回的 publishTime 的数据

**接口地址 :** `/artist/new/song`

**调用例子 :** `/artist/new/song?limit=1` `/artist/new/song?limit=1&before=1602777625000`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/artist/new/song' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/artist/new/song/mv/list/v2

关注歌手新作品（歌曲/MV）

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口可分页获取关注歌手的新歌曲和 MV

**可选参数 :** `limit`: 返回数量，默认为 10

`startTimestamp`: 时间游标，首次请求默认为当前时间，后续请求传入上一页返回的时间游标

`before`: `startTimestamp` 的别名

`sourceType`: 作品来源类型，已确认 `1` 表示新歌，其他取值待确认，默认为 `1`

`firstRequest`: 是否首次请求，默认为 `true`，翻页时传 `false`

**接口地址 :** `/artist/new/song/mv/list/v2`

**调用例子 :** `/artist/new/song/mv/list/v2` `/artist/new/song/mv/list/v2?startTimestamp=1783680576099&sourceType=1&limit=10&firstRequest=false`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/artist/new/song/mv/list/v2' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/artist/new/song/playall

关注歌手最近新歌 - 播放全部

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口可获取所有关注歌手最近的 50 首新歌

**接口地址 :** `/artist/new/song/playall`

**调用例子 :** `/artist/new/song/playall`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/artist/new/song/playall' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/artist/sublist

收藏的歌手列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口,可获取收藏的歌手列表

**可选参数 :**

`limit`: 取出歌单数量 , 默认为 25

`offset`: 偏移数量 , 用于分页 , 如 :( 评论页数 -1)\*25, 其中 25 为 limit 的值

**接口地址 :** `/artist/sublist`

**调用例子 :** `/artist/sublist`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/artist/sublist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/broadcast/channel/collect/list

广播电台 - 我的收藏

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口, 获取广播电台 - 我的收藏

**可选参数 :**

`limit` : 返回数量 , 默认为 99999

**接口地址:** `/broadcast/channel/collect/list`

**调用例子:** `/broadcast/channel/collect/list`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/broadcast/channel/collect/list' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/cellphone/existence/check

检测手机号码是否已注册

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 ,可检测手机号码是否已注册
**必选参数 :**
`phone` : 手机号码

**可选参数 :**
`countrycode`: 国家码，用于国外手机号，例如美国传入：`1` ,默认 86 即中国

**接口地址 :** `/cellphone/existence/check`

**调用例子 :** `/cellphone/existence/check?phone=13xxx`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/cellphone/existence/check' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/cloud/lyric/get

获取云盘歌词

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口, 获取云盘歌曲的歌词，歌词来自此文件的音乐元数据`LYRICS`标签。

**可选参数 :**

`uid`: 用户 id

`sid`: 云盘的歌曲 id

**接口地址:** `/cloud/lyric/get`

**调用例子:** `/cloud/lyric/get?uid=1&sid=aaa`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/cloud/lyric/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/device/list

获取在线设备列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 获取在线设备列表

**接口地址:** `/device/list`

**调用例子:** `/device/list`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/device/list' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/digitalAlbum/detail

数字专辑详情

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 传入专辑 id, 可获取数字专辑信息

**必选参数 :** `id` : 专辑 id

**接口地址 :** `/digitalAlbum/detail`

**调用例子 :** `/digitalAlbum/detail?id=120605500`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/digitalAlbum/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/digitalAlbum/purchased

我的数字专辑

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 ,可获取我的数字专辑

**接口地址 :** `/digitalAlbum/purchased`

**调用例子 :** `/digitalAlbum/purchased?limit=10`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/digitalAlbum/purchased' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/digitalAlbum/sales

数字专辑销量

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 传入专辑 id, 可获取数字专辑销量

**必选参数 :** `ids` : 专辑 id, 支持多个,用`,`隔开

**接口地址 :** `/digitalAlbum/sales`

**调用例子 :** `/digitalAlbum/sales?ids=120605500` `/digitalAlbum/sales?ids=120605500,125080528`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/digitalAlbum/sales' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/dj/difm/subscribe/channels/get

DIFM电台 - 收藏列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口, 获取DIFM电台收藏列表

**必选参数 :**

`sources`: 来源列表, 0: 最嗨电音 1: 古典电台 2: 爵士电台

**接口地址:** `/dj/difm/subscribe/channels/get`

**调用例子:** `/dj/difm/subscribe/channels/get?sources=[0]`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/dj/difm/subscribe/channels/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/dj/sublist

电台的订阅列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可获取订阅的电台列表

**接口地址 :** `/dj/sublist`

**调用例子 :** `/dj/sublist`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/dj/sublist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/dj/subscriber

电台订阅者列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口,可获取电台订阅者列表
**必选参数 :** `id`: 电台 id

**可选参数 :**
`time` : 分页参数,默认-1,传入上一次返回结果的 time,将会返回下一页的数据

`limit` : 返回数量,默认为 20

**接口地址 :** `/dj/subscriber`

**调用例子 :** `/dj/subscriber?id=335425050` , `/dj/subscriber?id=335425050&time=1602761825390`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/dj/subscriber' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/event

获取动态列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获取各种动态 , 对应网页版网易云，朋友界面里的各种动态消息
，如分享的视频，音乐，照片等！

**必选参数 :**
`pagesize` : 每页数据,默认 20

`lasttime` : 返回数据的 `lasttime` ,默认-1,传入上一次返回结果的 lasttime,将会返回下一页的数据

**接口地址 :** `/event`

**调用例子 :** `/event?pagesize=30&lasttime=1556740526369`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/event' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/fanscenter/basicinfo/age/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

模块未直接读取业务参数。

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/fanscenter/basicinfo/age/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/fanscenter/basicinfo/gender/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

模块未直接读取业务参数。

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/fanscenter/basicinfo/gender/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/fanscenter/basicinfo/province/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

模块未直接读取业务参数。

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/fanscenter/basicinfo/province/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/fanscenter/overview/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

模块未直接读取业务参数。

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/fanscenter/overview/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/fanscenter/trend/list

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`endTime`, `startTime`, `type`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `endTime` | <code>endTime: query.endTime &#124;&#124; Date.now(),</code> |
| `startTime` | <code>startTime: query.startTime &#124;&#124; Date.now() - 7 * 24 * 3600 * 1000,</code> |
| `type` | <code>type: query.type &#124;&#124; 0, //新增关注:0 新增取关:1</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/fanscenter/trend/list' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/get/userids

根据 nickname 获取 userid

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 使用此接口,传入用户昵称,可获取对应的用户 id,支持批量获取,多个昵称用`分号(;)`隔开

**必选参数：**

`nicknames`: 用户昵称,多个用分号(;)隔开

**接口地址:** `/get/userids`

**调用例子:** `/get/userids?nicknames=binaryify` `/get/userids?nicknames=binaryify;binaryify2`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/get/userids' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/history/recommend/songs

获取历史日推可用日期列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得历史日推可用日期列表

**接口地址 :** `/history/recommend/songs`

**调用例子 :** `/history/recommend/songs`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/history/recommend/songs' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/history/recommend/songs/detail

获取历史日推详情数据

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 ,传入当日日期, 可获得当日历史日推数据

**必选参数 :** `date`: 日期,通过历史日推可用日期列表接口获取,不能任意日期

**接口地址 :** `/history/recommend/songs/detail`

**调用例子 :** `/history/recommend/songs/detail?date=2020-06-21`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/history/recommend/songs/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/likelist

喜欢音乐列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 传入用户 id, 可获取已喜欢音乐 id 列表(id 数组)

**必选参数 :** `uid`: 用户 id

**接口地址 :** `/likelist`

**调用例子 :** `/likelist?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/likelist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/listen/data/realtime/report

听歌足迹 - 本周/本月收听时长

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取本周/本月收听时长

**必选参数 :**

`type`: 维度类型 周 week 月 month; 今年没结束，不支持今年的数据

**接口地址 :** `/listen/data/realtime/report`

**调用例子 :** `/listen/data/realtime/report?type=month`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/listen/data/realtime/report' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/listen/data/report

听歌足迹 - 周/月/年收听报告

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取周/月/年收听报告

**必选参数 :**

`type`: 维度类型 周 week 月 month 年 year

**可选参数 :**

`endTime` : 周: 每周周六 0 点的时间戳 月: 每月最后一天 0 点的时间戳 年: 每年最后一天 0 点的时间戳
不填就是本周/月的, 今年没结束，则没有今年的数据

**接口地址 :** `/listen/data/report`

**调用例子 :** `/listen/data/report?type=month`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/listen/data/report' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/listen/data/song/play/rank

听歌足迹 - 歌曲播放排行

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取歌曲播放排行, 返回每首歌的播放次数 (playCount); 默认返回前 20 名 (Top20), 不足则返回全部

**必选参数 :**

`type`: 维度类型 周 week 月 month

**可选参数 :**

`endTime` : 周: 每周周六 0 点的时间戳 月: 每月最后一天 0 点的时间戳
不填就是本周/月的

**接口地址 :** `/listen/data/song/play/rank`

**调用例子 :** `/listen/data/song/play/rank?type=month`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/listen/data/song/play/rank' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/listen/data/today/song

听歌足迹 - 今日收听

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取今日收听

**接口地址 :** `/listen/data/today/song`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/listen/data/today/song' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/listen/data/total

听歌足迹 - 总收听时长

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取总收听时长; 相关接口可能需要 vip 权限

**接口地址 :** `/listen/data/total`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/listen/data/total' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/listen/data/year/report

听歌足迹 - 年度听歌足迹

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取年度听歌足迹

**接口地址 :** `/listen/data/year/report`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/listen/data/year/report' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/middle/play/lottery/remain/chance

云小编 - 剩余抽奖次数

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 获取今日云小编抽奖剩余次数

**可选参数:**

`activityId`: 活动 ID, 默认 `6501202`

**接口地址:** `/middle/play/lottery/remain/chance`

**调用例子:** `/middle/play/lottery/remain/chance?activityId=6501202`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/middle/play/lottery/remain/chance' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/msg/comments

通知 - 评论

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 ,可获取评论

**必选参数 :** `uid`: 用户 的 id，只能和登录账号的 id 一致

**可选参数 :**

`limit` : 返回数量 , 默认为 30

`before` : 分页参数,取上一页最后一个歌单的 `updateTime` 获取下一页数据

**接口地址 :** `/msg/comments`

**调用例子 :** `/msg/comments?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/msg/comments' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/msg/notices

通知 - 通知

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 ,可获取通知

**可选参数 :**

`limit` : 返回数量 , 默认为 30

`lasttime` : 返回数据的 `time` ,默认-1,传入上一次返回结果的 time,将会返回下一页的数据

**接口地址 :** `/msg/notices`

**调用例子 :** `/msg/notices?limit=3`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/msg/notices' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/msg/private

通知 - 私信

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 ,可获取私信

**可选参数 :**

`limit` : 返回数量 , 默认为 30

`offset` : 偏移数量，用于分页 , 如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/msg/private`

**调用例子 :** `/msg/private?limit=3`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/msg/private' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/msg/private/history

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`before`, `limit`, `uid`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `before` | <code>time: query.before &#124;&#124; 0,</code> |
| `limit` | <code>limit: query.limit &#124;&#124; 30,</code> |
| `uid` | <code>userId: query.uid,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/msg/private/history' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/msg/recentcontact

最近联系人

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 ,可获取最接近联系人

**接口地址 :** `/msg/recentcontact`

**调用例子 :** `/msg/recentcontact`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/msg/recentcontact' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/music/first/listen/info

回忆坐标

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 可以获取当前歌曲的回忆坐标信息 (见手机 APP 百科页的回忆坐标功能)

**接口地址:** `/music/first/listen/info`

**必选参数：** `id` : 歌曲 ID


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/music/first/listen/info' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/musician/cloudbean

账号云豆数

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 音乐人登录后调用此接口 , 可获取账号云豆数

**接口地址 :** `/musician/cloudbean`

**调用例子 :** `/musician/cloudbean`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/musician/cloudbean' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/musician/data/overview

音乐人数据概况

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 音乐人登录后调用此接口 , 可获取统计数据概况

**接口地址 :** `/musician/data/overview`

**调用例子 :** `/musician/data/overview`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/musician/data/overview' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/musician/play/trend

音乐人播放趋势

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 音乐人登录后调用此接口 , 可获取歌曲播放趋势

**必选参数 :** `startTime` : 开始时间

`endTime` : 结束时间

**接口地址 :** `/musician/play/trend`

**调用例子 :** `/musician/play/trend?startTime=2021-05-24&endTime=2021-05-30`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/musician/play/trend' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/musician/tasks

音乐人任务

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 音乐人登录后调用此接口 , 可获取音乐人任务。返回的数据中`status`字段为任务状态，0 表示任务未开始，10 表示任务正在进行中，20 表示任务完成，但未领取云豆，100 表示任务完成，并且已经领取了相应的云豆(貌似只能获取到做过的任务了)

**接口地址 :** `/musician/tasks`

**调用例子 :** `/musician/tasks`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/musician/tasks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/musician/tasks/new

音乐人任务(新)

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 音乐人登录后调用此接口 , 可获取音乐人任务。返回的数据中`status`字段为任务状态，0 表示任务未开始，10 表示任务正在进行中，20 表示任务完成，但未领取云豆，100 表示任务完成，并且已经领取了相应的云豆

**接口地址 :** `/musician/tasks/new`

**调用例子 :** `/musician/tasks/new`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/musician/tasks/new' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/musician/vip/tasks

音乐人黑胶会员任务

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 音乐人登录后调用此接口 , 可获取音乐人黑胶会员任务。返回的数据中`missionStatus`字段为任务状态，100 表示任务完成。

**接口地址 :** `/musician/vip/tasks`

**调用例子 :** `/musician/vip/tasks`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/musician/vip/tasks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/mv/sublist

收藏的 MV 列表

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口,可获取收藏的 MV 列表

**接口地址 :** `/mv/sublist`

**调用例子 :** `/mv/sublist`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/mv/sublist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/nickname/check

重复昵称检测

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 ,可检测昵称是否重复,并提供备用昵称
**必选参数 :**
`nickname` : 昵称

**接口地址 :** `/nickname/check`

**调用例子 :** `/nickname/check?nickname=binaryify`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/nickname/check' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/personal/fm/mode

私人 FM 模式选择

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口返回私人 FM 内容, 并可以选择模式

**必选参数：**

`mode`: 模式 (`DEFAULT`: 默认模式,`FAMILIAR`: 熟悉模式,`EXPLORE`: 探索模式,`SCENE_RCMD`: 场景模式, 需要传入`submode`参数,`PUZZLE_MODE_RCMD`: 拼图模式)

**可选参数：**

`submode`: 当 mode 为 SCENE_RCMD 时传入 ( `EXERCISE`: 运动, `FOCUS`: 专注, `NIGHT_EMO`: 伤感, `SLEEP_HELP`: 助眠, `RELAX`: 放松, `CHEERFUL`: 欢快, `LYRICAL`: 抒情, `CURE`: 治愈, `SWEET`: 情歌, `RHYTHM_BLUES`: R&B, `RAINY`: 雨天, `GAMES`: 游戏, `RAP`: 说唱, `K_POP`: K-Pop, `ORIGINAL_MUSICIAL`: 宝藏原创, `ELECTRONIC`: 电音, `COMMUTE`: 出行, `TAKE_SHOWER`: 洗澡, `COFFEE_SHOP`: 咖啡馆, `ROCK`: 摇滚, `INSPIRATIONAL`: 励志, `CHINESE`: 华语, `ENGLISH`: 欧美, `YUEYU`: 粤语, `MANYAO`: 慢摇DJ, `JINGDIAN`: 经典, `LIGHT`: 轻音乐, `GUOFENG`: 国风, `FOLK`: 民谣, `ACG`: 二次元, `GUDIAN`: 古典, `JAZZ`: 爵士, `JAPANESE`: 日语, `GLOBAL`: 全球, `FRANCH`: 法语, `BLUE`: 蓝调, `DANCE`: 舞蹈, `LATIN`: 拉丁, `PUNK`: 放克, `COUNTRY`: 乡村乐, `MUSICAL`: 音乐剧, `YINGSHI`: 影视)

**接口地址:** `/personal/fm/mode`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/personal/fm/mode' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/personal_fm

私人 FM

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 私人 FM( 需要登录 )

**接口地址 :** `/personal_fm`

**调用例子 :** `/personal_fm`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/personal_fm' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/pl/count

私信和通知接口

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口,可获取私信和通知数量信息

**接口地址 :** `/pl/count`

**调用例子 :** `/pl/count`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/pl/count' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/playlist/import/task/status

歌单导入 - 任务状态

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口, 传入导入歌单任务 id, 获取任务状态

**必选参数：**

`id`: 任务 id

**接口地址:** `/playlist/import/task/status`

**调用例子:** `/playlist/import/task/status?id=123834369`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/playlist/import/task/status' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/playlist/mylike

获取点赞过的视频

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 可获取获取点赞过的视频

**接口地址 :** `/playlist/mylike`

**调用例子 :** `/playlist/mylike`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/playlist/mylike' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/playlist/video/recent

最近播放的视频

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获取最近播放的视频 ( 需要登录 )

**接口地址 :** `/playlist/video/recent`

**调用例子 :** `/playlist/video/recent`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/playlist/video/recent' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/playmode/intelligence/list

心动模式/智能播放

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可获取心动模式/智能播放列表
**必选参数 :** `id` : 歌曲 id

`pid` : 歌单 id

**可选参数 :**
`sid` : 要开始播放的歌曲的 id

**接口地址 :** `/playmode/intelligence/list`

**调用例子 :** `/playmode/intelligence/list?id=33894312&pid=24381616` , `/playmode/intelligence/list?id=33894312&pid=24381616&sid=36871368`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/playmode/intelligence/list' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/playmode/song/vector

（文档未收录）

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`ids`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `ids` | <code>ids: query.ids,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/playmode/song/vector' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/radio/sport/get

跑步漫游

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 调用此接口，获取跑步漫游的歌曲信息

**必选参数：**

`bpm`: 步频

**接口地址:** `/radio/sport/get`

**调用例子:** `/radio/sport/get?bpm=50`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/radio/sport/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/recent/listen/list

最近听歌列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用后可获取最近听歌列表

**接口地址 :** `/recent/listen/list`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/recent/listen/list' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/recommend/resource

获取每日推荐歌单

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **1**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得每日推荐歌单 ( 需要登录 )

**接口地址 :** `/recommend/resource`

**调用例子 :** `/recommend/resource`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/recommend/resource' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/recommend/songs

获取每日推荐歌曲

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **1**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得每日推荐歌曲 ( 需要登录 )

**可选参数 :** `afresh`: 是否刷新日推 , 默认为 false

**接口地址 :** `/recommend/songs`

**调用例子 :** `/recommend/songs`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/recommend/songs' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/record/recent/album

最近播放-专辑

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得最近播放-专辑

**可选参数 :** `limit` : 返回数量 , 默认为 100

**接口地址 :** `/record/recent/album`

**调用例子 :** `/record/recent/album?limit=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/record/recent/album' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/record/recent/dj

最近播放-播客

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得最近播放-播客

**可选参数 :** `limit` : 返回数量 , 默认为 100

**接口地址 :** `/record/recent/dj`

**调用例子 :** `/record/recent/dj?limit=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/record/recent/dj' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/record/recent/playlist

最近播放-歌单

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得最近播放-歌单

**可选参数 :** `limit` : 返回数量 , 默认为 100

**接口地址 :** `/record/recent/playlist`

**调用例子 :** `/record/recent/playlist?limit=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/record/recent/playlist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/record/recent/song

最近播放-歌曲

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得最近播放-歌曲

**可选参数 :** `limit` : 返回数量 , 默认为 100

**接口地址 :** `/record/recent/song`

**调用例子 :** `/record/recent/song?limit=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/record/recent/song' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/record/recent/video

最近播放-视频

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得最近播放-视频

**可选参数 :** `limit` : 返回数量 , 默认为 100

**接口地址 :** `/record/recent/video`

**调用例子 :** `/record/recent/video?limit=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/record/recent/video' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/record/recent/voice

最近播放-声音

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得最近播放-声音

**可选参数 :** `limit` : 返回数量 , 默认为 100

**接口地址 :** `/record/recent/voice`

**调用例子 :** `/record/recent/voice?limit=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/record/recent/voice' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/rep/ugc/activity/get

云小编 - 活动信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 查询云小编会员活动信息

**接口地址:** `/rep/ugc/activity/get`

**调用例子:** `/rep/ugc/activity/get`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/rep/ugc/activity/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/rep/ugc/exam/info/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`examType`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `examType` | <code>if (!query.examType) ; examType: query.examType,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/rep/ugc/exam/info/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/rep/ugc/exam/question/single/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`examType`, `taskId`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `examType` | <code>if (!query.examType &#124;&#124; !query.taskId) ; examType: query.examType,</code> |
| `taskId` | <code>if (!query.examType &#124;&#124; !query.taskId) ; taskId: query.taskId,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/rep/ugc/exam/question/single/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/rep/ugc/exam/result/get

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`examType`, `taskId`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `examType` | <code>if (!query.examType &#124;&#124; !query.taskId) ; examType: query.examType,</code> |
| `taskId` | <code>if (!query.examType &#124;&#124; !query.taskId) ; taskId: query.taskId,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/rep/ugc/exam/result/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/rep/ugc/user/get

云小编 - 获取用户详情

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 获取云小编用户详情

**接口地址:** `/rep/ugc/user/get`

**调用例子:** `/rep/ugc/user/get`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/rep/ugc/user/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/rep/ugc/user/vip

云小编 - 查询会员任务状态

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 查询云小编会员任务状态, 当 `data.status = 20` 时, 可调用 `/rep/ugc/user/collect-vip` 领取会员

**接口地址:** `/rep/ugc/user/vip`

**调用例子:** `/rep/ugc/user/vip`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/rep/ugc/user/vip' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/cloud/download

直接获取云盘歌曲下载链接

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 传入云盘歌曲 id, 可直接获取云盘歌曲下载链接

**必选参数 :** `id`: 云盘歌曲 id

**接口地址 :** `/song/cloud/download`

**调用例子 :** `/song/cloud/download?id=123456789`'


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/cloud/download' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/downlist

会员下载歌曲记录

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 可获得当前账号会员下载歌曲记录

**可选参数 :**

`limit` : 返回数量 , 默认为 20

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/song/downlist`

**调用例子 :** `/song/downlist`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/downlist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/like/check

歌曲是否喜爱

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 传入歌曲 id, 可判断歌曲是否被喜爱;

若传入一个包含多个歌曲 ID 的数组, 则接口将返回一个由这些 ID 中被标记为喜爱的歌曲组成的数组

**必选参数 :**

`ids`: 歌曲 id 列表

**接口地址 :** `/song/like/check`

**调用例子 :** `/song/like/check?ids=[2058263032,1497529942]`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/like/check' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/lyrics/mark

歌词摘录 - 歌词摘录信息

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 传入歌曲 id, 获取歌词摘录信息

**必选参数：**

`id`: 歌曲 id

**接口地址:** `/song/lyrics/mark`

**调用例子:** `/song/lyrics/mark?id=2058263032`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/lyrics/mark' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/lyrics/mark/user/page

歌词摘录 - 我的歌词本

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 获取我的歌词本

**可选参数 :**

`limit` : 返回数量 , 默认为 20

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址:** `/song/lyrics/mark/user/page`

**调用例子:** `/song/lyrics/mark/user/page`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/lyrics/mark/user/page' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/monthdownlist

会员本月下载歌曲记录

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 可获得当前账号会员本月下载歌曲记录

**可选参数 :**

`limit` : 返回数量 , 默认为 20

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/song/monthdownlist`

**调用例子 :** `/song/monthdownlist`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/monthdownlist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/purchased

已购单曲

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取已购买的单曲

**可选参数 :** `limit`: 取出评论数量 , 默认为 20

`offset`: 偏移数量 , 用于分页 , 如 :( 评论页数 -1)\*10, 其中 10 为 limit 的值

**接口地址 :** `/song/purchased`

**调用例子 :** `/song/purchased?limit=10`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/purchased' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/song/singledownlist

已购买单曲

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **2**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 可获得当前账号已购买单曲

**可选参数 :**

`limit` : 返回数量 , 默认为 20

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/song/singledownlist`

**调用例子 :** `/song/singledownlist`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/song/singledownlist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/style/preference

曲风偏好

权限层级 **T1** · 网关缓存 **3600 秒** · 登记阶段 **1**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口获取我的曲风偏好

**接口地址:** `/style/preference`

**调用例子:** `/style/preference`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/style/preference' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/summary/annual

年度听歌报告

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

> 上游年度总结接口曾返回 404，登记不代表上游仍提供该能力。年度听歌数据请使用 `/cm/ncm/listen/data/year/report`。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,可获取当前登录用户年度听歌报告，目前支持 2017-2024 年的报告

**必选参数：**

`year`: 报告年份

**接口地址:** `/summary/annual`

**调用例子:** `/summary/annual?year=2024`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/summary/annual' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/thinktank/audit/resource/detail

云小编 - 获取任务

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


> 注意: 调用前请先使用官方客户端完成云小编“情绪标签审核”入站考试

**可选参数:**

`type`: 任务类型, 1: 歌曲曲风审核, 2: 歌曲语种审核, 3: 歌曲原唱审核, 4: 情绪标签审核, 默认 `4`

**接口地址:** `/thinktank/audit/resource/detail`

**调用例子:** `/thinktank/audit/resource/detail?type=4`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/thinktank/audit/resource/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/album/get

专辑简要百科信息

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,传入专辑 id,可获取对应的专辑简要百科信息

**必选参数：**

`id`: 专辑 id

**接口地址:** `/ugc/album/get`

**调用例子:** `/ugc/album/get?id=168223858`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/album/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/artist/get

歌手简要百科信息

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,传入歌手 id,可获取对应的歌手简要百科信息

**必选参数：**

`id`: 歌手 id

**接口地址:** `/ugc/artist/get`

**调用例子:** `/ugc/artist/get?id=15396`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/artist/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/artist/search

搜索歌手

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,传入歌手名关键字或者歌手 id,可获取搜索到的歌手信息

**必选参数：**

`keyword`: 关键字或歌手 id

**可选参数：**

`limit`: 取出条目数量 , 默认为 40

**接口地址:** `/ugc/artist/search`

**调用例子:** `/ugc/artist/search?keyword=sasakure`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/artist/search' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/detail

用户贡献内容

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,可获取当前登录用户贡献内容

**必选参数：**

`type`: 内容种类
分为以下几种类型:
曲库纠错 歌手:1 专辑:2 歌曲:3 MV:4 歌词:5 翻译:6
曲库补充 专辑:101 MV:103

**可选参数：**
`limit`: 取出条目数量 , 默认为 10

`offset`: 偏移数量

`auditStatus`: 审核状态
待审核:0 未采纳:-5 审核中:1 部分审核通过:4 审核通过:5

`order`: 排序,默认为降序 降序:desc 顺序:asc

**接口地址:** `/ugc/detail`

**调用例子:** `/ugc/detail`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/mv/get

mv 简要百科信息

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,传入 mv id,可获取对应的 mv 简要百科信息

**必选参数：**

`id`: mv id

**接口地址:** `/ugc/mv/get`

**调用例子:** `/ugc/mv/get?id=14572641`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/mv/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/song/get

歌曲简要百科信息

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,传入歌曲 id,可获取对应的歌曲简要百科信息

**必选参数：**

`id`: 歌曲 id

**接口地址:** `/ugc/song/get`

**调用例子:** `/ugc/song/get?id=2058263032`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/song/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/ugc/user/devote

用户贡献条目、积分、云贝数量

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **3**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口,使用此接口,可获取当前登录用户贡献条目、积分、云贝数量

**接口地址:** `/ugc/user/devote`

**调用例子:** `/ugc/user/devote`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/ugc/user/devote' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/account

获取账号信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 ,可获取用户账号信息

**接口地址 :** `/user/account`

**调用例子 :** `/user/account`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/account' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/audio

用户电台

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 传入用户 id 可获取用户创建的电台

**必选参数 :** `uid`: 用户 id

**接口地址 :** `/user/audio`

**调用例子 :** `/user/audio?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/audio' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/cloud

云盘

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可获取云盘数据 , 获取的数据没有对应 url, 需要再调用一
次 `/song/url` 获取 url

**可选参数 :**

`limit` : 返回数量 , 默认为 30

`offset` : 偏移数量，用于分页 , 如 :( 页数 -1)\*200, 其中 200 为 limit 的值 , 默认为 0

**接口地址 :** `/user/cloud`

**调用例子 :** `/user/cloud`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/cloud' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/cloud/detail

云盘数据详情

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入云盘歌曲 id，可获取云盘数据详情

**必选参数 :** `id`: 歌曲 id,可多个,用逗号隔开

**接口地址 :** `/user/cloud/detail`

**调用例子 :** `/user/cloud/detail?id=5374627`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/cloud/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/comment/history

获取用户历史评论

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户历史评论

**必选参数 :** `uid` : 用户 id

**可选参数 :**

`limit` : 返回数量 , 默认为 10

`time`: 上一条数据的 time,第一页不需要传,默认为 0

**接口地址 :** `/user/comment/history`

**调用例子 :** `/user/comment/history?uid=32953014` `/user/comment/history?uid=32953014&limit=1&time=1616217577564` (需要换成自己的用户 id)


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/comment/history' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/detail

获取用户详情

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户详情

**必选参数 :** `uid` : 用户 id

**接口地址 :** `/user/detail`

**调用例子 :** `/user/detail?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/detail/new

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`uid`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `uid` | <code>userId: query.uid, ; `/api/w/v1/user/detail/${query.uid}`,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/detail/new' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/dj

获取用户电台

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户电台

**必选参数 :** `uid` : 用户 id

**接口地址 :** `/user/dj`

**调用例子 :** `/user/dj?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/dj' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/event

获取用户动态

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户动态

**必选参数 :** `uid` : 用户 id

**可选参数 :** `limit` : 返回数量 , 默认为 30

`lasttime` : 返回数据的 `lasttime` ,默认-1,传入上一次返回结果的 lasttime,将会返回下一页的数据

接口会传入官方客户端使用的 `fromRN=true`，登录用户读取自己的动态时可获得网易云允许本人查看的非公开动态。返回的 `size` 是网易云账户侧统计值，不保证等于分页后实际可获取的动态数量。

**接口地址 :** `/user/event`

**调用例子 :** `/user/event?uid=32953014` `/user/event?uid=32953014&limit=1&lasttime=1558011138743`

返回结果的`type`参数对应:

```
18 分享单曲
19 分享专辑
17、28 分享电台节目
22 转发
39 发布视频
35、13 分享歌单
24 分享专栏文章
41、21 分享视频
```


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/event' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/event/all

获取当前登录用户的全部可枚举动态

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口，会组合 `/user/account` 与 `/user/event` 的原子能力：先从 Cookie 取得当前用户 id，再自动跟随 `lasttime` 游标读取至 `more=false`。接口返回网易云允许当前用户本人查看的公开及非公开动态，不能读取其他用户的私密动态。

本接口不接受 `limit` 或 `lasttime`，一次请求会完成全部上游分页。账号动态较多时，请预留足够的请求时间。

数量字段说明：

- `size`：网易云返回的账户统计数量，可能包含已删除、被屏蔽、资源失效或旧类型且不再下发的记录。
- `retrievedCount`：本次实际取得的唯一动态数量，始终等于 `events.length`。
- `unavailableCount`：`size - retrievedCount` 的正差值；缺失记录没有返回 id，无法继续读取或修改。
- `sizeMismatch`：`size` 与 `retrievedCount` 是否不一致。若上游未返回 `size`，相关字段为 `null`。
- `pageCount`：本次实际请求的上游分页数量。

每条动态的 `privacySetting` 表示当前可见权限：`0` 为所有人，`1` 为我关注的人，`2` 为仅自己，`6` 为互相关注的人。

**接口地址 :** `/user/event/all`

**调用例子 :** `/user/event/all`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/event/all' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/follow/mixed

当前账号关注的用户/歌手

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 可获得当前账号关注的用户/歌手

**可选参数 :** `size` : 返回数量 , 默认为 30

`cursor` : 返回数据的 cursor, 默认为 0 , 传入上一次返回结果的 cursor,将会返回下一页的数据

`scene` : 场景, 0 表示所有关注, 1 表示关注的歌手, 2 表示关注的用户, 默认为 0

**接口地址 :** `/user/follow/mixed`

**调用例子 :** `/user/follow/mixed?scene=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/follow/mixed' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/followeds

获取用户粉丝列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户粉丝列表

**必选参数 :** `uid` : 用户 id

**可选参数 :**
`limit` : 返回数量 , 默认为 20

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/user/followeds`

**调用例子 :** `/user/followeds?uid=32953014` `/user/followeds?uid=416608258&limit=1` `/user/followeds?uid=416608258&limit=1&offset=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/followeds' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/follows

获取用户关注列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户关注列表

**必选参数 :** `uid` : 用户 id

**可选参数 :**

`limit` : 返回数量 , 默认为 30

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/user/follows`

**调用例子 :** `/user/follows?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/follows' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/level

获取用户等级信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可以获取用户等级信息,包含当前登录天数,听歌次数,下一等级需要的登录天数和听歌次数,当前等级进度,对应 https://music.163.com/#/user/level

**接口地址 :** `/user/level`

**调用例子 :** `/user/level`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/level' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/medal

用户徽章

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 传入用户 id, 获取用户徽章

**必选参数 :**

`uid`: 用户 id

**接口地址 :** `/user/medal`

**调用例子 :** `/user/medal?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/medal' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/mutualfollow/get

用户是否互相关注

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 传入用户 id, 可判断用户是否互相关注

**必选参数 :**

`uid`: 用户 id

**接口地址 :** `/user/mutualfollow/get`

**调用例子 :** `/user/mutualfollow/get?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/mutualfollow/get' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/playlist

获取用户歌单

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可以获取用户歌单

**必选参数 :** `uid` : 用户 id

**可选参数 :**

`limit` : 返回数量 , 默认为 30

`offset` : 偏移数量，用于分页 , 如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/user/playlist`

**调用例子 :** `/user/playlist?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/playlist' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/playlist/collect

用户的收藏歌单列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 传入用户id, 获取用户的收藏歌单列表

**必选参数 :**

`uid`: 用户 id

**可选参数 :**

`limit` : 返回数量 , 默认为 100

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/user/playlist/collect`

**调用例子 :** `/user/playlist/collect?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/playlist/collect' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/playlist/create

用户的创建歌单列表

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口, 传入用户id, 获取用户的创建歌单列表

**必选参数 :**

`uid`: 用户 id

**可选参数 :**

`limit` : 返回数量 , 默认为 100

`offset` : 偏移数量，用于分页 ,如 :( 页数 -1)\*30, 其中 30 为 limit 的值 , 默认为 0

**接口地址 :** `/user/playlist/create`

**调用例子 :** `/user/playlist/create?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/playlist/create' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/record

获取用户播放记录

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 传入用户 id, 可获取用户播放记录

**必选参数 :** `uid` : 用户 id

**可选参数 :** `type` : type=1 时只返回 weekData, type=0 时返回 allData

**接口地址 :** `/user/record`

**调用例子 :** `/user/record?uid=32953014&type=1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/record' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/social/status

用户状态

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 传入用户 id, 获取用户状态

**必选参数 :**

`uid`: 用户 id

**接口地址 :** `/user/social/status`

**调用例子 :** `/user/social/status?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/social/status' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/social/status/rcmd

用户状态 - 相同状态的用户

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取相同状态的用户

**接口地址 :** `/user/social/status/rcmd`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/social/status/rcmd' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/user/social/status/support

用户状态 - 支持设置的状态

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **4**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取支持设置的状态

**接口地址 :** `/user/social/status/support`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/user/social/status/support' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/growthpoint

vip 成长值

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可获取当前会员成长值

**接口地址 :** `/vip/growthpoint`

**调用例子 :** `/vip/growthpoint`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/growthpoint' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/growthpoint/details

vip 成长值获取记录

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取会员成长值领取记录

**可选参数 :** `limit`: 取出评论数量 , 默认为 20

`offset`: 偏移数量 , 用于分页 , 如 :( 评论页数 -1)\*10, 其中 10 为 limit 的值

**接口地址 :** `/vip/growthpoint/details`

**调用例子 :** `/vip/growthpoint/details?limit=10`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/growthpoint/details' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/info

获取 VIP 信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口，可获取当前 VIP 信息。

**可选参数 :** `uid` : 用户 id

**接口地址 :** `/vip/info`

**调用例子 :** `/vip/info`, `/vip/info?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/info' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/info/v2

获取 VIP 信息(app 端)

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口，可获取当前 VIP 信息。

**可选参数 :** `uid` : 用户 id

**接口地址 :** `/vip/info/v2`

**调用例子 :** `/vip/info/v2`, `/vip/info/v2?uid=32953014`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/info/v2' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/sign/detail

黑胶乐签详情

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 传入时间戳, 获取黑胶乐签详情

**必选参数 :** `timestamp`: 时间戳, 单位毫秒, 如 `1704067200000` 表示 2024 年 12 月 31 日 0 点 (不传入会出现随机的乐签详情)

**接口地址 :** `/vip/sign/detail`

**调用例子 :** `/vip/sign/detail`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/sign/detail' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/sign/history

黑胶乐签历史

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取黑胶乐签历史

**接口地址 :** `/vip/sign/history`

**调用例子 :** `/vip/sign/history`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/sign/history' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/sign/info

黑胶乐签未来打卡信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明: 登录后调用此接口, 获取黑胶乐签打卡信息

**接口地址:** `/vip/sign/info`

**调用例子:** `/vip/sign/info`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/sign/info' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/tasks

vip 任务

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可获取会员任务

**接口地址 :** `/vip/tasks`

**调用例子 :** `/vip/tasks`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/tasks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/tasks/v1

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`id`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `id` | <code>userId: query.id,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/tasks/v1' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/vip/timemachine

黑胶时光机

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 调用此接口 , 可获得黑胶时光机数据

**可选参数 :** `startTime` : 开始时间
`endTime` : 结束时间
`limit` : 返回数量 , 默认为 60

**接口地址 :** `/vip/timemachine`

**调用例子 :** `/vip/timemachine` `/vip/timemachine?startTime=1638288000000&endTime=1640966399999&limit=10`（2021 年 12 月） `/vip/timemachine?startTime=1609430400&endTime=1640966399999&limit=60`(2021 年)


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/vip/timemachine' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/voicelist/my/created

我创建的播客声音

权限层级 **T1** · 网关缓存 **600 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口, 获取我创建的博客声音

**可选参数 :**

`limit` : 返回数量 , 默认为 20

**接口地址 :** `/voicelist/my/created`

**调用例子 :** `/voicelist/my/created`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/voicelist/my/created' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei

云贝

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口可获取云贝签到信息(连续签到天数,第二天全部可获得的云贝)

**接口地址 :** `/yunbei`

**调用例子 :** `/yunbei`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/expense

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`limit`, `offset`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `limit` | <code>limit: query.limit &#124;&#124; 10,</code> |
| `offset` | <code>offset: query.offset &#124;&#124; 0,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/expense' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/info

云贝账户信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取云贝账户信息(账户云贝数)

**接口地址 :** `/yunbei/info`

**调用例子 :** `/yunbei/info`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/info' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/rcmd/song/history

云贝推歌历史记录

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口 , 可以获得云贝推歌历史记录

**可选参数 :** `size` : 返回数量 , 默认为 20

`cursor` : 返回数据的 cursor, 默认为 '' , 传入上一次返回结果的 cursor,将会返回下一页的数据

**接口地址 :** `/yunbei/rcmd/song/history`

**调用例子 :** `/yunbei/rcmd/song/history?size=10`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/rcmd/song/history' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/receipt

（文档未收录）

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游模块读取的参数

`limit`, `offset`

该路径未匹配到上游独立说明段。字段来自已部署模块；必填条件与默认值请对照模块，不将未验证信息标为完整响应示例。

| 参数 | 模块中的读取/默认表达式 |
| --- | --- |
| `limit` | <code>limit: query.limit &#124;&#124; 10,</code> |
| `offset` | <code>offset: query.offset &#124;&#124; 0,</code> |

### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/receipt' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/task/list/v1

云贝广告任务 - 今日任务状态

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可查询云贝广告任务（"听歌/看视频得云贝"）今日状态。逆向自云贝任务中心 H5 页面（st.music.163.com/yunbei-listen）。返回 `times`（今日已完成次数）、`amount`（今日累计云贝）、`singleAmount`（单次可得云贝）。单日上限 10 次。

**接口地址 :** `/yunbei/task/list/v1`

**调用例子 :** `/yunbei/task/list/v1`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/task/list/v1' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/task/recommend/song

云贝广告任务 - 获取推荐歌曲

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取云贝广告任务的推荐歌曲列表。返回数组项含 `songId`、`songName`、`artistName`、`albumUrl`、`songChorusStartTime`、`likeFlag`、`alg`（均为 `alg_payrec_yunBei_*`）。

**可选参数 :** `offset`: 偏移数量，默认为 0

`limit`: 取出数量，默认为 10（客户端每次固定取 10 首）

**接口地址 :** `/yunbei/task/recommend/song`

**调用例子 :** `/yunbei/task/recommend/song` `/yunbei/task/recommend/song?offset=0&limit=10`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/task/recommend/song' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/tasks

云贝所有任务

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取云贝所有任务

**接口地址 :** `/yunbei/tasks`

**调用例子 :** `/yunbei/tasks`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/tasks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/tasks/todo

云贝 todo 任务

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 :登录后调用此接口可获取云贝 todo 任务

**接口地址 :** `/yunbei/tasks/todo`

**调用例子 :** `/yunbei/tasks/todo`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/tasks/todo' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。

## /cm/ncm/yunbei/today

云贝今日签到信息

权限层级 **T1** · 网关缓存 **0 秒** · 登记阶段 **5**。

需要 CurrentMusic Bearer 和有效的网易云绑定；使用该用户的网易云登录态，不共享账号缓存。

### 上游参数与业务说明

> 下述来自已部署上游版本。原始路径与 Cookie 登录说明属于上游；本站统一加 `/cm/ncm` 前缀，禁止传 Cookie、token、realIP、randomCNIP 等保留参数。


说明 : 登录后调用此接口可获取云贝今日签到信息(今日签到获取的云贝数)

**接口地址 :** `/yunbei/today`

**调用例子 :** `/yunbei/today`


### 调用模板

```bash
curl 'https://music.20110208.xyz/cm/ncm/yunbei/today' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

模板须补齐该接口的业务参数。响应结构由上游接口决定，项目专用封装见自有路由。
