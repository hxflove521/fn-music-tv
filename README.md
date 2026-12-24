# 飞牛音乐（Android TV 客户端）

面向 Android TV / 投影设备、也可侧载到普通安卓设备的飞牛音乐第三方客户端。Kotlin + Compose for TV +
Media3，Gradle 多模块。

> 本项目为第三方客户端，与飞牛官方无关。使用前请确保已有可访问的飞牛音乐服务，并遵守相关服务条款。

## 当前版本与包标识

| 项 | 值 | 来源 |
| --- | --- | --- |
| 应用名 | 飞牛音乐 | `app/src/main/res/values/strings.xml` 的 `app_name` |
| applicationId | `com.fnmusic.tvplus`（debug 变体为 `com.fnmusic.tvplus.debug`） | `app/build.gradle.kts` |
| 代码 namespace | `com.fnmusic.tv` | `app/build.gradle.kts` |
| versionName / versionCode | `1.0.0` / `1`（debug 版本名追加 `-debug`） | `version.properties` |
| minSdk / targetSdk / compileSdk | 23 / 36 / 36 | 各模块 `build.gradle.kts` |
| 渠道变体 | `sideload`（应用内自更新开启）、`store`（关闭自更新） | `app/build.gradle.kts` 的 `productFlavors` |
| 语言 / 构建 | Kotlin 2.3.10、AGP 8.13.2、Gradle 8.14、Compose BOM 2026.06.00、Media3 1.10.1 | `gradle/libs.versions.toml`、`gradle/wrapper/gradle-wrapper.properties` |

版本号唯一事实来源是根目录 `version.properties`；`CHANGELOG.md` 当前为空，
CI 在没有对应 `## <VERSION_NAME>` 小节时使用默认发行说明，后续版本按需补充。

## 功能

**连接与登录**

- 账号密码登录，密码只在内存中转为 SHA-256 摘要，不落盘明文。
- 服务器地址支持 `IP:端口`、域名、带协议完整 URL；协议可由 HTTPS 开关或 URL 前缀决定。
- 同源重定向：直连只允许同主机跳转，中继域名之间可以互跳；跳转后的协议/端口会被记入持久化配置。
- FNID 登录：向 `5ddd.com` 查询候选地址，并发探测局域网 IPv4/IPv6、公网地址与飞牛中继，取第一个可达项。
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

- `sideload` 渠道内置更新检查：读取 HTTPS 更新清单 → 下载 APK → 校验 SHA-256 与包名/签名 → 交给系统安装程序。
- `store` 渠道使用 no-op 依赖，更新入口不显示。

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

## 模块与关键文件

行号为当前工作区快照，仅作定位参考。

### app

| 文件 | 作用 | 入口（快照行号） |
| --- | --- | --- |
| `MainActivity.kt` | 唯一的 Activity：装 Compose 内容、把更新效果转成 Intent、生命周期转发、退出时关播放服务 | `MainActivity` L13、`onCreate` L17 |
| `TvMusicApplication.kt` | Application 与手写依赖容器：装配仓库、播放、封面缓存、更新，并启动播放运行时 | `AppContainer` L24、`startPlaybackRuntime` L64 |
| `AppUiDependencies.kt` | UI 可见的能力接口（会话、仓库、播放、封面、更新、字体） | `AuthenticatedAppDependencies` L10 |
| `AuthenticatedAppCoordinator.kt` | 会话状态驱动：切换账号命名空间、绑定播放凭据、失效清理、进程内恢复 | `start` L43、`switchAccount` L101 |
| `PlaybackDataAdapters.kt` | 把 `LocalStore` 与 `MusicRepository` 适配成播放模块的端口 | `LocalPlaybackSessionStore` L14 |
| `NowPlayingPresenter.kt` | 当前播放的元数据/封面解析与展示状态（含陈旧结果丢弃） | `NowPlayingPresenter` L54 |
| `ArtworkBitmapCache.kt` | 解码后 Bitmap 的单飞缓存与渐进加载 | L16、`decodeArtwork` L101 |
| `ui/FnMusicApp.kt` | 顶层：Loading / Recovering / 登录 / 已登录四态切换，挂更新弹窗 | `FnMusicApp` L96、`LoginScreen` L203 |
| `ui/AuthenticatedApp.kt` | 已登录壳：路由栈、返回键、首页、我的、搜索、详情、媒体列表、封面绘制 | L175、路由分发 L236、`BrowseHome` L605、`BrowseMy` L2120、`SearchScreen` L1282 |
| `ui/PlayerScreen.kt` | 沉浸式播放页：三种样式、歌词、队列浮层、控制栏、配色提取 | `ImmersivePlayer` L248、`TvLyrics` L1360、`PlaybackQueueOverlay` L1521 |
| `ui/LibraryState.kt` | 路由枚举与页面状态保留（分页快照、焦点、列表） | `LibraryRoute` L16、`LibraryRetainedStateStore` L174 |
| `ui/PlayerPresentation.kt` | 播放页纯投影：样式标签、封面规格、状态与重试 | L27、`playerStyleLabel` L119 |
| `ui/SettingsScreen.kt` | 设置：样式、歌词字号/字体、背景、缓存、端口、扫码配置、关于、更新 | `SettingsScreen` L80 |
| `ui/ScanConfigController.kt` | 扫码配置落地：写偏好、存字体与背景文件、清最近在听 | L18 |
| `ui/CustomFontStore.kt` | 自定义字体导入/校验/清除 | L29 |
| `ui/LoginPairingDialog.kt` | 扫码登录对话框与二维码 | L54 |
| `ui/LyricsBackgroundImage.kt` / `ui/LyricsVideoBackground.kt` | 全屏歌词静态/GIF/WebP 背景与视频背景（ExoPlayer） | 视频 L58 |
| `update/UpdateCoordinator.kt` | 更新状态机：自动/手动检查、下载、校验、权限与安装交接 | L25、`onForeground` L60 |
| `update/UpdateClient.kt` | 拉取并严格校验 HTTPS 更新清单 | L25 |
| `update/UpdateDownloader.kt` / `ApkVerifier.kt` / `UpdateInstaller.kt` | 下载 APK、校验 SHA-256 与包名签名、发起系统安装 | 各文件入口类 |

### core:model

| 文件 | 作用 |
| --- | --- |
| `Models.kt` | 服务器、用户、歌单、歌手、专辑、歌曲、分页、搜索、播放凭据、`PlayerStyle`、`CoverVariant` |
| `playback/Playback.kt` | 队列来源、播放模式、滑窗分段、`SlidingQueueReducer` / `QueueReducer` 纯逻辑 |
| `preferences/Preferences.kt` | 偏好枚举（缓存上限、歌词字号/字体、背景类型与策略、首页可见性）与存储值解析 |
| `AppError.kt` | 统一错误域与 `AppException` |

### core:data

| 文件 | 作用 | 入口 |
| --- | --- | --- |
| `api/TrimMusicApi.kt` | 飞牛音乐 HTTP API、鉴权头、重定向白名单与 `rebase`、状态码分类、密码哈希 | L28、`executeResponse` L198 |
| `api/ApiContract.kt` | 响应信封解码与业务码映射 | `ApiDecoder` L12 |
| `server/ServerUrlNormalizer.kt` | 地址规范化：协议、端口、`/music/api/v1` 前缀、可编辑回显 | L30、`normalize` L47 |
| `server/ConnectionResolver.kt` | 直连/FNID 选路、访问码校验、候选探测 | L64、`resolve` L74、`resolveFnId` L107 |
| `server/FnConnectSigner.kt` | FNID 查询的 `authx` 签名（构建期注入的 AES-GCM 载荷） | L59、`authx` L64 |
| `repository/SessionRepository.kt` | 会话状态机：恢复、登录、历史登录、登出、播放凭据、缓存命名空间 | L71、`restore` L105、`login` L145 |
| `repository/MusicRepository.kt` | 业务数据门面：分页/索引两级缓存、搜索、歌词、封面、收藏、漫游 | L175、`search` L348、`currentLyrics` L417 |
| `repository/ArtworkCache.kt` | 封面磁盘/内存缓存与预算淘汰 | 类声明 |
| `repository/SerializedResponseCache.kt` | 账号命名空间下的响应级缓存与失效 | 类声明 |
| `repository/OnlineLyricsResolver.kt` | 在线歌词解析、指纹校验、缓存与回退编排 | L30 |
| `local/AppDatabase.kt` / `local/LocalStore.kt` | Room 表结构（账号、分页、歌词、匹配歌词、索引）与预算治理 | `AppDatabase` L195 / `LocalStore` L10 |
| `security/SecureTokenStore.kt` | 会话载荷的加密存储 | 类声明 |
| `pairing/LanPairingServer.kt` + `pairing/PairingPage.kt` | 扫码登录临时 HTTP 服务与内嵌页面 | 服务 L32、页面 L7 |
| `scanconfig/ScanConfigServer.kt` + `ScanConfigPage.kt` + `ScanConfig.kt` | 扫码配置服务、内嵌页面、状态/更新契约 | 服务 L40、页面 L7、契约 L14 |
| `preferences/AppPreferences.kt` | SharedPreferences 偏好、按账号绑定与旧键迁移 | L29 |

### core:lyrics

| 文件 | 作用 |
| --- | --- |
| `LyricsSdk.kt` | 统一解析入口（QRC/YRC/KRC/LRC）、翻译与罗马音合并、去逐字降级 |
| `OnlineLyricsSources.kt` | 网易云、QQ 音乐、酷狗三个歌词源的搜索与抓取（含解密/解压） |
| `LyricsMatchCoordinator.kt` | 并发检索 + 评分 + 抓取编排 |
| `LyricsMatchPolicy.kt` / `LyricsContentQuality.kt` | 匹配阈值与内容质量判定 |
| `LyricsHttpClient.kt` / `LyricsModels.kt` | 歌词请求客户端与模型 |

### core:playback

| 文件 | 作用 | 入口 |
| --- | --- | --- |
| `PlaybackService.kt` | `MediaSessionService`：ExoPlayer、LoadControl、HTTP 头注入、随机顺序与三个自定义命令 | L93、自定义命令 L128 |
| `PlaybackController.kt` | 播放门面：连接/配置、队列构建与分页、随机与漫游、快照读写、UI 状态投影 | L72、`connect` L154、`playQueue` L231、`startRoam` L297 |
| `PlaybackState.kt` | UI 状态、进度、队列投影 | — |
| `PlaybackSnapshot.kt` + `PlaybackSnapshotWriter.kt` + `PlaybackSnapshotCommitTracker.kt` | 播放快照编码、落盘节流与提交状态 | `PlaybackSnapshotCodec` L40 |
| `PlaybackTransitionGuards.kt` | 切歌/漫游/随机的边界守卫 | — |
| `PlaybackTransportBridge.kt` | 系统传输指令（通知、按键）到漫游逻辑的桥 | L14 |
| `PlaybackCommands.kt` / `PlaybackDataSource.kt` | 自定义命令常量、会话与内容端口 | — |

### third_party 与其他

| 路径 | 作用 |
| --- | --- |
| `third_party/accompanist-lyrics-ui` | 歌词渲染组件（逐字高亮、双语、自动滚动），源自 Accompanist Lyrics UI |
| `third_party/gaze-capsule` | 连续圆角路径计算，被上面的歌词组件使用 |
| `third_party/media3-decoder-flac` | libFLAC 解码 AAR 与校验和；构建时由 `verifyFlacDecoderArtifact` 校验 |
| `baselineprofile` | Baseline Profile 与启动基准（`automaticGenerationDuringBuild = false`） |
| `tool/release-metadata` | 生成发布元数据 JSON（APK 大小、SHA-256、签名证书指纹） |

## 关键链路

### 登录与会话

`LoginScreen` → `SessionRepository.login()`（密码转 SHA-256）→ `connect()`（地址规范化 + 访问码校验）
→ `TrimMusicApi.systemConfig()` 拿服务器身份 → `user/password-login` → 写加密会话 → `SessionState.SignedIn`。
`remember = true` 时写入账号历史，`false` 时删除同服务器同账号的历史项。

已登录后的 `SessionState` 变化由 `AuthenticatedAppCoordinator.start()` 消费：命名空间变化时清封面缓存、
重置收藏状态、绑定偏好命名空间、下发播放凭据；遇到 `Unauthenticated` / `AccountDisabled` 时清空播放快照与缓存。

进程启动时 `restore()` 先尝试内存 token，失败再用保存的密码摘要重登；网络类失败进入 `Recovering` 退避重试。

### 网络与重定向

`TrimMusicApi` 关闭 OkHttp 自动重定向，自己最多跟随 5 跳：直连只允许同主机，中继模式允许任意 http(s) 域名。
跟随成功后 `rebaseTo()` 会改写后续请求与持久化地址（例如 HTTP→HTTPS 升级）。HTTP/1.1 连接会显式 `Connection: close`
以规避 Android 6 的复用问题。状态码映射：401→未登录、404→不存在、其余非 2xx→网络不可用（408/429/5xx 可重试）。

### 连接解析与 FNID

非 FNID 输入走 `ServerUrlNormalizer`；FNID 输入先把 `authx` 签名 POST 到 `https://5ddd.com/api/v1/fn/con`，
再按“局域网 IPv4 / 公网 IPv6 / 公网 IPv4 / 中继”生成候选，用 1 秒超时的探测客户端并发探测，
取第一个可达项。FNID 需要构建期注入的两项凭据，缺省时 `authx` 返回 null，FNID 登录直接判定不可用。

### 首页与库页路由

`AuthenticatedApp` 用一个 `List<LibraryRoute>` 当返回栈：首页 → 我的 / 收藏 / 全部歌单 → 歌单、专辑、
歌手详情 → 搜索 → 播放页 → 设置。`rememberSaveableStateHolder` + `LibraryRetainedStateStore` 保留分页数据、
选中项和焦点；路由出栈时释放。首页按两次返回退出应用。

### 播放服务与队列

`PlaybackController` 以 `MediaController` 连到 `PlaybackService`，通过三个自定义命令与会话交互：
`ConfigureAuth`（注入音频请求头）、`ClearAuth`、`SetShuffleOrder`（校验并设置随机顺序）。
队列超过阈值时退化为滑窗分页，到边界触发 `loadQueuePage`；漫游队列用 `RoamAutoAdvanceGate` 防止重复推进。
播放快照由 `PlaybackSnapshotWriter` 在 IO 线程编码落盘，`PlaybackSnapshotCommitTracker` 负责节流与提交状态。

### 歌词与在线歌词源

`MusicRepository.currentLyrics()` → `OnlineLyricsResolver.resolve()`（先查缓存，指纹或版本不符则重新匹配）
→ `LyricsMatchCoordinator.match()`：三源并发搜索（每源 1.8 秒超时）→ 评分排序 → 每源最多抓 N 个候选 →
按“逐字 > 带翻译 > 普通”的内容质量择优 → 缓存。任一环节异常或被关闭时回退 `lyric/list` 的飞牛歌词。

### 扫码配对登录与扫码配置

两者结构一致：临时 `ServerSocket` 只绑定二维码里的局域网地址、密钥只出现在 URL fragment、
所有 `/api` 请求校验 `X-Config-Key`（常量时间比较，失败 8 次即关闭），超时或页面关闭即销毁密钥。
扫码登录拿到凭据后立即关闭服务并一次性登录；扫码配置把修改交给 `ScanConfigController` 落到偏好与私有文件，
并可通过 `/api/recent-listening/clear` 清空当前播放。

### 缓存与偏好

偏好分两层：`AppPreferences`（SharedPreferences，歌词外观、端口、首页可见性等全局项）与 Room 的
`account_state`（按“服务器 GUID:用户 GUID”命名空间保存样式、缓存上限、在线歌词开关、播放快照）。
数据缓存三层：`SerializedResponseCache`（内存）→ Room（分页/索引/歌词/匹配歌词）→ 网络。
Room 侧有 32 MB 上限、24 MB 可淘汰目标、按 `accessedAt` 批量淘汰与增量 VACUUM；封面另有独立磁盘预算。

### 更新检查

`sideload` 渠道在应用进入前台时检查一次，之后按 Timer 复检；手动检查走设置页。清单必须 HTTPS、
同主机、无跨域跳转、体积上限 256 KB；APK 需匹配 `com.fnmusic.tvplus`、版本号高于当前、SHA-256 一致。
安装前后通过 `onResumeFromSystem` 区分“授权返回”和“安装器返回”。

## 构建

### 环境要求

- JDK 21（代码 `jvmTarget = 17`，CI 用 Temurin 21）
- Android SDK Platform 36 + Build-Tools 36.0.0
- Gradle 由 wrapper 提供（8.14），无需本机安装

### 常用命令与产物

```sh
# 侧载调试包
./gradlew :app:assembleSideloadDebug
# 产物：app/build/outputs/apk/sideload/debug/fn-music-tv-1.0.0-sideload-debug.apk

# 侧载发布包（需要下面的签名与配置前提）
./gradlew -PfnMusicUpdateManifestUrl=https://example.com/update.json :app:assembleSideloadRelease
# 产物：app/build/outputs/apk/sideload/release/fn-music-tv-1.0.0-sideload-release.apk
```

APK 文件名由 `app/build.gradle.kts` 的 `archivesName = "fn-music-tv-$VERSION_NAME"` 与变体名拼成；
版本号改动只需改 `version.properties`。`sideload` 包包含 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`
四个 ABI（依赖随包分发的 libFLAC 解码 AAR）。

### release 构建的实际前提

1. **签名**：默认读取 `~/.config/fn-music-tv/release.jks`，可用 `-PfnMusicReleaseStoreFile=<path>` 覆盖；
   alias 固定为 `fn-music-tv`，store/key 密码相同，来源优先级为
   `-PfnMusicReleasePassword` → 环境变量 `FN_MUSIC_RELEASE_PASSWORD` → `~/.config/fn-music-tv/release.password`。
   签名开启 v1 + v2。`package*Release` / `bundle*Release` 会先执行 `verifyReleaseSigning`，
   缺 keystore 或密码直接失败；仅在显式 `-PallowUnsignedRelease=true` 时跳过。
2. **FN Connect 凭据**：`FN_CONNECT_API_KEY` 与 `FN_CONNECT_AUTHX_PREFIX` 必须**成对**提供，
   构建期由 `generateFnConnectPayload` 生成加密载荷；`compileReleaseKotlin` / `kspReleaseKotlin`
   会先跑 `verifyFnConnectReleaseConfiguration`，缺失即失败。若用 `-x verifyFnConnectReleaseConfiguration`
   跳过，生成的载荷 `isConfigured = false`，release 包**不含 FNID 选路能力**（`authx` 返回 null →
   `FnIdUnavailable`），IP/域名登录、播放与其余功能不受影响。
3. **侧载更新清单**：`assembleSideloadRelease` 额外要求
   `-PfnMusicUpdateManifestUrl` 或 `FN_MUSIC_UPDATE_MANIFEST_URL`，且必须是 **HTTPS、无 userInfo、
   无 fragment** 的地址，否则 `verifySideloadUpdateConfiguration` 失败并中止打包。
   `store` 渠道不检查此项，且 `SELF_UPDATE_ENABLED = false`。
4. **FLAC AAR**：`preBuild` 依赖 `verifyFlacDecoderArtifact`，校验 AAR 的 SHA-256 与四个 ABI 是否齐全。

清单文件各字段含义见 `contracts/update/update-manifest-v1.example.json`；
`tool/release-metadata/generate-release-metadata.sh` 生成发布元数据（同样使用 `com.fnmusic.tvplus`）。

### 质量检查

```sh
./gradlew \
  :core:model:test \
  :core:data:testDebugUnitTest \
  :core:playback:testDebugUnitTest \
  :app:testSideloadDebugUnitTest \
  :app:lintSideloadDebug \
  :app:lintStoreDebug
```

Lint 配置为 `abortOnError = true`、`warningsAsErrors = true`，只豁免 AGP/依赖版本类检查。
设备测试（`app/src/androidTest`）需要真机或模拟器。

## 首次连接与登录

| 填写方式 | 示例 | HTTPS 开关 |
| --- | --- | --- |
| 局域网 HTTP | `192.168.1.10:5666` | 关闭 |
| HTTPS 域名 | `nas.example.com` | 打开 |
| 完整 URL | `http://nas.example.com:5666` / `https://nas.example.com` | 以 URL 前缀为准 |
| FNID | `yourfnid` | 无需设置，自动探测 |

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
- CUE 分轨与 HLS 转码未接入：`CueTrack` 会直接返回 `TranscodeUnavailable`，界面提示暂不可用。
- 在线歌词依赖第三方公开接口（网易云 / QQ 音乐 / 酷狗），接口变动会导致该源失效，此时回退飞牛歌词。
- 自定义字体与本地背景占用应用私有存储，不会随缓存清理释放，需要在设置或扫码页手动清除。

## 环境性测试失败

以下两项与代码逻辑无关，是本机 Windows 环境导致的：

- `:core:data:testDebugUnitTest` 的 `AppDatabaseMigrationTest`：Robolectric 下 `MigrationTestHelper`
  抛 `IllegalArgumentException: This driver is configured to open a database named 'migration-test.db' but ...`，
  `migration-test.db` 与 `migration-v3-test.db` 两个用例都会失败。
- `:core:playback:testDebugUnitTest` 的 `PlaybackServiceConfigurationTest`：
  `legacy cleanup does not follow a media symlink` 用例调用 `Files.createSymbolicLink`，
  在未授予创建符号链接权限的 Windows 上抛 `FileSystemException: … 客户端没有所需的特权`。

在 Linux/macOS、WSL，或开启 Windows 开发者模式（获得符号链接权限）后应可正常通过。

## 第三方与许可

- 本项目以 GNU GPL v3.0 发布，见 `LICENSE`。
- 歌词渲染组件与连续圆角库为本地源码（Apache-2.0），来源与改动说明见各自的 `PROVENANCE.md`。
- libFLAC 解码 AAR 与 Media3 的许可文本位于 `third_party/media3-decoder-flac/`。
- 字体为思源黑体 / 思源宋体，许可文本见 `app/src/main/assets/licenses/noto-sc-OFL.txt`。
- 在线歌词的检索策略参考 [LDDC](https://github.com/chenmozhijin/LDDC)，解析与展示基于
  [Accompanist Lyrics](https://github.com/6xingyv/Accompanist)。
