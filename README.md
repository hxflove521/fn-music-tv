# 飞牛音乐（Android TV 客户端）

面向 Android TV / 投影设备、也可侧载到普通安卓设备的飞牛音乐第三方客户端。Kotlin + Compose for TV +
Media3，Gradle 多模块。

> 本项目为第三方客户端，与飞牛官方无关。使用前请确保已有可访问的飞牛音乐服务，并遵守相关服务条款。

## 来源与致谢

本项目基于 [QiaoKes/fn-music-tv](https://github.com/QiaoKes/fn-music-tv) 修改而来，
感谢原作者 [QiaoKes](https://github.com/QiaoKes) 的开源工作与贡献。

## 功能

**连接与登录**

- 账号密码登录，密码只在内存中转为 SHA-256 摘要，不落盘明文。
- 服务器地址支持 `IP:端口`、域名、带协议完整 URL；协议可由 HTTPS 开关或 URL 前缀决定。
- 同源重定向：直连只允许同主机跳转，中继域名之间可以互跳；跳转后的协议/端口会被记入持久化配置。
- FNID 登录：向 `5ddd.com` 查询候选地址，并发探测局域网 IPv4/IPv6、公网地址与飞牛中继，取第一个可达项；
  直连命中 NAS 自签证书或强制 HTTPS 跳转时自动回退飞牛中继，无需在电视端安装 NAS 证书。
- 可选访问码（`x-access-code` / `x-access-source` 头），中继模式额外附加 `Cookie: mode=relay`。
- 多账号登录历史（最多 5 条，按服务器 + 账号区分），加密保存在系统安全存储中；支持单条删除与全部清空。
- 断网时保留凭据并在进程内按 1/2/4/8/15/30 秒退避重试，恢复页可立即重试或切换登录。

**浏览**

- 首页：搜索胶囊、四个入口（随机漫游 / 收藏 / 最近播放 / 歌单），以及最近播放、最近添加歌曲、
  最近添加专辑三个横向栏目；入口与栏目都可在设置里单独隐藏（栏目至少保留一个）。
- 我的：账号资料条、歌手 / 专辑 / 全部歌曲 / 收藏入口。
- 全部歌手、全部专辑：每页 12 项固定 4×3 网格 + 上一页/页码/下一页分页器。
- 歌单、专辑、歌手、收藏、全部歌曲详情页，统一列表与分页；“全部歌曲”页可一键开始随机漫游。
- 搜索：服务端 `search/track`、`search/artist`、`search/playlist` 三组结果，命中总数单独显示。

**播放**

- 独立 `MediaSessionService` 播放服务，队列支持列表循环、随机、单曲循环与顺序播放。
- 超标队列使用滑窗分页（`SlidingQueueReducer`），方向键到队首/队尾自动续拉分页。
- 队列可在播放页逐项删除，删除当前项、队尾项、最后一项都能正确迁移播放状态与焦点。
- 播放快照（队列、进度、模式、随机顺序）按账号持久化，冷启动可续播；退出应用时同步落盘。
- 随机漫游：`track/roam-start`、`roam-next`、`roam-previous` 三接口，支持上一首/下一首/退出漫游。

**歌词与外观**

- 三种播放页样式：`Cover`（CD 转盘）、`Poster`（大海报）、`Lyrics`（全屏歌词）。
- 歌词来源：默认在线匹配（网易云 / QQ 音乐 / 酷狗，逐字 QRC/YRC/KRC 与 LRC），失败或无结果时回退飞牛歌词；
  匹配结果按账号 + 歌曲指纹缓存，可在设置中关闭在线匹配。
- 全屏歌词背景：静态图 / GIF / 动态 WebP / 视频（本地文件或 http(s) 地址），
  选源策略为封面优先 / 强制背景 / 随机；背景解析失败回落到歌曲封面。
- 歌词字号四档；字体支持系统、思源黑体、思源宋体与自定义 TTF（自定义字体需从手机扫码上传）。
- 播放页“找歌手”可直接跳转到以当前歌手为关键字的搜索页。

**扫码**

- 扫码登录：电视在局域网临时起 HTTP 服务，手机扫码后填写账号密码，凭据用 URL fragment 中的密钥加密回传，
  一次性有效（默认 120 秒）。
- 扫码配置：手机调整播放样式、歌词字号/字体、背景地址与策略、上传字体与动态背景、切换首页可见性、
  清除“最近在听”；默认 5 分钟有效，关闭页面或点“完成”立即停止并销毁密钥。
- 两个服务共用“扫码配对端口”（默认 8765，可配置 1024–65535），端口被占用时自动退到随机端口。

**更新**

- `sideload` 渠道内置更新检查：读取 HTTPS 更新清单 → 下载 APK → 校验 SHA-256 与包名/签名 → 交给系统安装程序；
  清单与 APK 地址仅放行 GitHub 域名及发布资产域的可信重定向，安装成功后提示立即重启。
- `store` 渠道使用 no-op 依赖，更新入口不显示。

## 界面截图

以下截图来自 Android TV 实机（1920×1080），均为当前版本界面。

![首页](docs/images/hub.png)

![我的](docs/images/me.png)

![歌手详情](docs/images/artist.png)

![专辑详情](docs/images/album.png)

![CD 转盘播放页](docs/images/full-screen-cd.png)

![全屏歌词](docs/images/full-screen-play.png)

![全屏歌词控制条](docs/images/full-screen-play-bar.png)

## 目录结构

```text
app/                       TV 应用：Compose 界面、应用容器、更新流程
  src/main/java/com/fnmusic/tv/
    ui/                    界面层（首页、库页、播放页、设置、扫码对话框、更新弹窗）
    update/                更新清单、下载、校验、安装
  src/sideload/            侧载渠道清单（自更新开关、安装未知来源权限、FileProvider）
  src/store/               商店渠道清单（强制 leanback/tv feature）
  src/test/ src/androidTest/ 单元测试与设备测试
baselineprofile/           Baseline Profile 生成（不做构建期自动生成）
core/model/                领域模型、播放队列纯逻辑、偏好枚举
core/data/                 飞牛 API、会话、连接解析、Room 缓存、扫码服务
core/lyrics/               在线歌词源、候选评分、解析与匹配编排
core/playback/             Media3 播放服务、播放控制器、快照与传输桥
third_party/
  accompanist-lyrics-ui/   歌词滚动组件（本地源码）
  gaze-capsule/            连续圆角路径库（被歌词组件使用）
  media3-decoder-flac/     libFLAC 解码 AAR + SHA-256 校验和（不是 Gradle 子项目）
contracts/update/          更新清单与发布元数据的 JSON 示例
tool/release-metadata/     发布元数据生成脚本与自测脚本
docs/                      截图、Logo、UI 改版设计稿
```

## 首次连接与登录

| 填写方式 | 示例 | HTTPS 开关 |
| --- | --- | --- |
| 局域网 HTTP | `192.168.1.10:5666` | 关闭 |
| HTTPS 域名 | `nas.example.com` | 打开 |
| 完整 URL | `http://nas.example.com:5666` / `https://nas.example.com` | 以 URL 前缀为准 |
| FNID | `yourfnid` | 无需设置；勾选时仅探测 HTTPS 候选 |

- 只填 IP/域名时端口按协议补默认值（HTTP 5666，HTTPS 443）；自定义端口需写进地址。
- 访问码是 NAS 的外网访问码，不是飞牛账号密码；未启用时留空。
- 勾选“保持登录”会保存服务器、账号、密码摘要、访问码与 token（系统安全存储加密），不保存明文密码。
- 登录历史最多 5 条，按服务器 + 账号区分；选择历史项直接登录，行尾可删除单条，底部可清空全部。

## 扫码登录与扫码配置

| 入口 | 用途 | 有效期 |
| --- | --- | --- |
| 登录页“手机扫码登录” | 手机填写账号密码并回传，一次有效 | 120 秒 |
| 设置 →“扫码配置” | 改播放样式、歌词字号/字体、背景地址与策略、上传字体/背景、首页可见性、清除最近在听 | 300 秒 |

两个服务都只监听二维码中的局域网地址；端口在 设置 →“扫码配对端口” 中配置（默认 8765）。
电视端没有系统文件选择器，字体与本地背景/视频文件必须通过手机页面 HTTP 上传。

## 已知限制

- 车机、投影等非 TV 认证设备可以侧载运行，但方向盘按键、低分辨率布局、车机音频策略未逐机验证；
  不等同于 Android Auto / CarPlay / Android Automotive 认证应用。
- 不同电视对 Android TV feature、音频编码与后台限制的实现不同，目前只在 Vidda C3 Pro 与 Google 盒子上验证过。
- CUE 分轨与 MP3/FLAC 以外的音频格式会按需请求飞牛服务端转码为 MP3 HLS 播放；服务端转码会话会自行回收，播放时遇到会话失效会自动重新申请，失败时提示「转码暂不可用，请稍后重试」。歌曲列表的「格式」列会给 CUE 分轨标注 `.CUE`（如 `FLAC.CUE`）。
- 在线歌词依赖第三方公开接口（网易云 / QQ 音乐 / 酷狗），接口变动会导致该源失效，此时回退飞牛歌词。
- 自定义字体与本地背景占用应用私有存储，不会随缓存清理释放，需要在设置或扫码页手动清除。

## 第三方与许可

- 本项目以 GNU GPL v3.0 发布，见 `LICENSE`。
- 歌词渲染组件与连续圆角库为本地源码（Apache-2.0），来源与改动说明见各自的 `PROVENANCE.md`。
- libFLAC 解码 AAR 与 Media3 的许可文本位于 `third_party/media3-decoder-flac/`。
- 字体为思源黑体 / 思源宋体，许可文本见 `app/src/main/assets/licenses/noto-sc-OFL.txt`。
- 在线歌词的检索策略参考 [LDDC](https://github.com/chenmozhijin/LDDC)，解析与展示基于
  [Accompanist Lyrics](https://github.com/6xingyv/Accompanist)。
