# 婵娟 · Android 客户端

把 [../chanjuan](../chanjuan) 的「一起听」搬到了安卓原生 App：用 **Java + Gradle + OkHttp + Media3(ExoPlayer)** 重写了客户端，直接连你已经在服务器上跑着的婵娟后端。

> 服务端不搬进手机。婵娟本来就是「一个房间里的所有人听同一首歌」，服务端必须留在服务器上统一维护播放状态；安卓 App 是新的客户端，和电脑/手机浏览器、其它安卓手机**可以同时进同一个房间**。v1.3 的播放模式与真实待播队列依赖同目录 `../chanjuan` 更新后的服务端（实现在 `Room.java`，请同时更新并重启后端）；Android 11、Android 15 使用最终 APK 对接该后端验收。



---

## 一、长什么样

```
安卓 App                              婵娟服务器（../chanjuan，Java 17 + Spring Boot）
├─ MainActivity  登录页                  ├─ /api/health, /api/rooms, /api/room-name
│   ├─ 月亮 logo、名称、房间号            ├─ /api/upload, /api/upload/zip
│   ├─ 输入房间号 → 提示房间名            ├─ /api/audio/{id}   （HTTP Range 音频流）
│   └─ 输入 0924 → 实时房间菜单           └─ /ws              （WebSocket 状态广播）
└─ RoomActivity  房间页
    ├─ SyncPlayer：ExoPlayer 播音频流，按服务端状态对齐进度
    ├─ 歌单 / 队列 / 聊天 三个标签
    └─ 上传、改号、静音、切歌、顶替、下一首、播放模式、真实待播队列重排
```

**同步原理**和网页版一致：服务端每 400ms 维护一次唯一播放状态，通过 WebSocket 广播 `{type:"state", serverTime, state}`；客户端用 ping/pong 估算「服务端时间 − 本地时间」的偏移，算出 `目标位置 = positionMs + (已校准的现在 − serverTime)`，再让 ExoPlayer 对齐：偏差 >0.9s 直接 `seekTo`，0.13~0.9s 用 `playbackSpeed` 轻微加速/减速追上。音频本身不经过服务端混流，只下发状态，手机流量与服务器开销都很低。

---

## 二、跑起来

环境：**JDK 17**、Android SDK 35（platform `android-35` + build-tools `35.0.0`）、Gradle 8.7（用 Android Studio 打开会自动装）。最低支持 Android 8.0（API 26）。

1. 先在服务器/电脑上启动后端：`java -jar chanyuan.jar --server.port=8090`（沿用原来的项目，端口随意）。
2. 用 Android Studio 打开 `chanjuan-android/`，等 Gradle 同步完，点 Run 装到手机；或命令行：
   ```bash
   ./gradlew assembleDebug          # 产物 app/build/outputs/apk/debug/app-debug.apk
   ```
3. 打开 App，在「服务器」里填后端地址，例如 `http://192.168.1.10:8090`：
   - 真机与电脑在同一 WiFi：填电脑的局域网 IP（服务端默认监听 `0.0.0.0`，记得放行防火墙 8090）。
   - Android 模拟器访问宿主机：填 `http://10.0.2.2:8090`。
   - 部署到公网：填 `https://你的域名`（App 会自动用 `wss://`）。
4. 输入名称与房间号进入；输入 `0924` 会展开房间菜单，显示房间名、房间号、曲目数与**实时在线人数**（每 2 秒刷新）。菜单可上下滑动，在输入法打开时也会自动露出并支持继续上滑直到最后一行；点一行会自动填房间号并收起键盘。输入已存在的房间号，下方立刻提示对应房间名。

> 服务端是 HTTP 明文时，Manifest 里已开 `android:usesCleartextTraffic="true"`；用 Nginx 反代 HTTPS 也不需要改代码。

---

## 三、与网页版的功能对照

| 功能                  | 安卓客户端                                          |
| ------------------- | ---------------------------------------------- |
| 名称 + 房间号加入          | ✅ 服务器地址、名称在成功加入后本地保存；最近输入的房间号也会保存，下次打开自动回填 |
| 加入过的房间历史            | ✅ 成功加入才记录，最新在前、自动去重、最多 20 个；点胶囊一键回填，可单独清空；改房间号时同步更新 |
| 0924 隐藏菜单 + 实时人数    | ✅ 每 2 秒轮询，只更新数据不重建列表；列表可流畅滚动，键盘打开时自动上移并支持拖动 |
| 输入房间号提示房间名          | ✅ 防抖 220ms + 序号防旧响应覆盖                          |
| 全房间同步听同一首歌          | ✅ ExoPlayer + ping/pong 时钟校准 + 周期对齐            |
| 后台播放 / 锁屏媒体控制       | ✅ `MediaSessionService` 前台媒体服务 + 常驻通知；Home / 息屏继续播放，通知栏 / 锁屏可播放、暂停、切歌、拖动进度，指令同步整个房间 |
| 暂停 / 上一首 / 下一首 / 跳转 | ✅ 控制指令走 WebSocket，进度条拖动发 `seek`                |
| 播放模式 / 真实待播队列     | ✅ 手机播放器卡片「顺序播放 / 单曲循环 / 随机播放」点选，全房间共用服务端模式；队列只展示 `state.upcoming` 中接下来真实会播的曲目，不再复制歌单                    |
| 队列重排                 | ✅ 队列页「↑」上移待播曲目、`下一首` 可把某首提到待播首位、`顶替` 立即换当前曲；随机模式固定本轮顺序，重排不会重抽；`恢复顺序` 清除手动指定并回到歌单顺序   |
| 搜索 / 顶替播放 / 下一首播放   | ✅ 歌单搜索框 + 每行「顶替」「下一首」                          |
| 聊天室（时间 + 歌曲语境）      | ✅ 显示发送时刻、当时的歌名与歌曲内位置                           |
| 本地立即静音 / 音量         | ✅ 纯本地 `player.setVolume(0)`，刷新/重启后仍保持，不影响同房间的人 |
| 上传多首歌曲 / ZIP 压缩包    | ✅ 系统文件选择器多选，`multipart` 上传；ZIP 由服务端解压          |
| 同名歌曲直接跳过            | ✅ 沿用服务端策略（同名不覆盖、不加 `_2`）                       |
| 听众修改房间号             | ✅ 顶栏「改号」，服务端校验并广播                              |
| 房间没人就不播放            | ✅ 服务端状态机负责，客户端无需参与                             |
| 断线重连                | ✅ WebSocket 断开 3 秒后自动重连并重新加入                   |

**界面布局（v1.1）**：歌单与聊天是屏幕底部的两个主入口；队列、上传歌曲、上传 ZIP 放在播放器下方的同一操作行。聊天输入法弹出时进入专注输入布局，播放器和操作行暂时收起，底部歌单 / 聊天仍可切换。桌面版三栏并排改为手机分区。

**后台播放（v1.1）**：房间连接、上传令牌与 ExoPlayer 由 `PlaybackService`（Media3 `MediaSessionService`）托管，并启用网络唤醒锁，Home、锁屏、系统文件选择器不会中断播放。通知栏和锁屏媒体卡片的播放 / 暂停 / 上一首 / 下一首 / 进度拖动都转成 `control` 指令发给后端，不是只改本机；点「离开房间」或按系统返回键才显式停止服务并清除通知。Android 13+ 首次进入会申请通知权限；极少数厂商的强制省电策略仍可能要求在系统设置里允许后台运行。队列重排仍用「↑」按钮而不是拖拽。

**0924 菜单与滚动（v1.2）**：房间菜单从不可滚动的 `RecyclerView` 改为由外层 `NestedScrollView` 统一承载的普通列表，数据仍每 2 秒原地刷新、不重建行。登录页底部补齐输入法 inset；0924 菜单展开时自动滚到合适位置，用户可在菜单上直接上下滑动。输入法打开时隐藏「加入过的房间」卡片，避免挤压菜单，关闭键盘后自动恢复。

**最近房间与加入历史（v1.2）**：成功加入/改号后原来的服务器地址、名称、最近房间继续保存。输入房间号采用 450ms 防抖，只记录稳定的非口令数字；`0924` 及输入口令过程中的中间前缀都不会写入最近房间或历史。只有服务端确认加入成功才写入历史；历史最新在前、同名去重、最多保留 20 条，点胶囊回填并立刻刷新房间提示，「清空」只清除历史而不影响名称、服务器和最近房间。历史在重启 App 后保留；改号后旧号会从历史及最近房间替换为新号。

**播放模式（v1.3）**：播放器卡片右上角的模式按钮显示当前模式（顺序播放 / 单曲循环 / 随机播放），点一下弹出深色单选对话框；选择后发送 `control.mode`（`LOOP` / `SINGLE` / `SHUFFLE`），其他手机与网页同步生效。单曲循环自然播完会重播当前曲，手动点「下一首」仍会跳到下一首；随机模式由服务端生成并固定本轮顺序，不会每切一次歌就重排，也不会在队列展示时自行随机。静音移到音量行右侧，与播放模式分开，避免手机上误触。

**真实待播队列（v1.3）**：`state.upcoming` 是服务端已经确定的接下来播放序列，`state.nextSongId` 是用户为下一首指定的覆盖项。Android 的队列页只渲染这个序列：顺序播放时列出当前曲之后的待播曲；随机播放时显示本轮已固定的真实顺序；单曲循环时只列「当前曲」并提示播完后重播，禁用无意义的待播重排；指定下一首后把指定曲放在第一行。第一行高亮，`下一首` 禁止重复指定当前待播首位；重排发送 `reorderUpcoming`，`恢复顺序` 发送 `resetOrder`。测试中每次点「下一首」后的真实当前曲都与队列此前第一行一致，指定下一首播放后只出现一次然后被消费。

---

## 四、目录结构

```
chanjuan-android/
├─ settings.gradle, build.gradle, gradle.properties
├─ gradle/wrapper/gradle-wrapper.properties   （Gradle 8.7，国内镜像）
├─ gradlew, gradlew.bat
└─ app/src/main/
   ├─ AndroidManifest.xml
   ├─ java/com/chanyuan/android/
    │  ├─ MainActivity.java      登录页、0924 菜单、房间名提示
    │  ├─ RoomActivity.java     房间页 UI：歌单 / 聊天 / 队列、底部导航、改号
    │  ├─ PlaybackService.java  前台媒体服务：WebSocket、ExoPlayer、通知栏 / 锁屏媒体会话、后台上传
   │  ├─ ChanjuanClient.java   OkHttp WebSocket + REST + multipart 上传
   │  ├─ SyncPlayer.java       ExoPlayer 与服务端状态对齐
   │  ├─ Models.java           JSON 数据模型
    │  ├─ Prefs.java            服务器、名称、最近房间号、加入历史（最多 20 条）
   │  └─ SongAdapter / ChatAdapter / RoomAdapter
   └─ res/  layout/ drawable/ values/ mipmap-anydpi-v26/
```

依赖：`androidx.appcompat`、`material`、`recyclerview`、`constraintlayout`、`okhttp:4.12.0`、`androidx.media3:media3-exoplayer / media3-session / media3-ui:1.3.1`。JSON 用 Android 内置 `org.json`，不引入 Gson。`settings.gradle` 里配置了阿里云/google 镜像，国内同步更快。

---

## 五、WebSocket 协议速查（与后端一致）

客户端发：`join` / `ping` / `control` / `chat` / `reportDuration` / `trackEnded`；  
服务端发：`joined`（含 `uploadToken` / `state` / `songs` / `chat`）/ `state` / `songs` / `pong` / `chat` / `notice` / `error`。

`state` 中的播放计划字段：`mode`（`LOOP` / `SINGLE` / `SHUFFLE`）、`upcoming`（接下来真实会播放的 songId 数组）、`nextSongId`（可为 `null` 的指定下一首覆盖）、`round` / 队列版本由服务端维护；Android 解析 `nextSongId=null` 时转为空串，不会把字面量 `"null"` 当成歌曲 ID。

`control.action` 支持 `play`、`pause`、`toggle`、`next`、`prev`、`seek`（`positionMs`）、`mode`（`mode`）、`playNow`（`songId`）、`playNext`（`songId`）、`reorder`（`queue`）、`reorderUpcoming`（`queue`，只调整待播序列，不打断当前播放）、`resetOrder`、`setCode`（`newCode`）。`reorder` 是歌单操作，Android 的队列页重排使用 `reorderUpcoming`。音频流固定为 `GET {server}/api/audio/{songId}`。

上传时表单里带 `token`（`joined` 下发的一次性令牌）与 `code`，文件字段 `files`（可多个）或 `zip`（一个）；服务端凭 token 定位房间，只写进该房间文件夹，解压后广播新歌单。**同名歌曲会被服务端直接跳过**，结果在 `added` / `skipped` / `skippedMore` 里返回，App 会显示成功几首和跳过原因。

---

## 六、构建与已知边界

- 编译：`./gradlew assembleDebug`；发布包：`./gradlew assembleRelease`（当前未开启混淆、使用 debug 签名配置）。首次构建会下载 Gradle 8.7 与 Android 依赖，已配置国内镜像。
- 服务器地址只存在本机 SharedPreferences，换网络（WiFi 变了）需要手动改一次。
- 上传走系统「文件」选择器，某些国产 ROM 的文件管理器对 `application/zip` 的 MIME 识别不一致，所以统一用 `*/*`，由服务端校验扩展名与大小（默认单首 500MB、单个 zip 10GB）。
- 与网页版一样不做音频转码：浏览器/ExoPlayer 不支持的编码会加载失败，推荐统一 mp3。

---

## 七、验证记录

- 本机用 **JDK 17 + Android SDK 35 + Gradle 8.7** 真实执行 `./gradlew assembleDebug`，**BUILD SUCCESSFUL**，产出 `app/build/outputs/apk/debug/app-debug.apk`（v1.3 为 9,777,270 字节，debug 签名，可直接安装）。
- 用 `apkanalyzer` 检查 APK：Manifest 含 `INTERNET` 与 `usesCleartextTraffic="true"`，dex 内含 `com.chanyuan.android` 的全部 Activity / Client / Player / Adapter 类。
- 对着运行中的婵娟后端（8090）核对过 `joined` / `state` / `songs` / `pong` 的字段，与客户端 `Models` 解析一一对应；`control` 指令字段也与 `RealtimeHub` 一致。
- **2026-12-21～22 已用 Android Emulator 37.3.10 在 D 盘真机态模拟器验收**：Android 11（API 30，x86_64）与 Android 15（API 35，x86_64）各创建一台 Pixel 4 级 AVD（1080×2280、440 dpi），连接真实本地婵娟后端，实测登录、房间号提示与 0924 实时菜单、播放/暂停/切歌/进度/静音/音量、搜索、队列重排、聊天、MP3/ZIP 上传、同名跳过、改房间号、断线重连。
- **本轮验收发现并修复**：Material 按钮在深色房间页文字不可见 / 裁切、改号弹窗沿用浅色主题、Android 15 targetSdk 35 强制边到边时状态栏/导航栏遮挡、输入法弹出挤压聊天与搜索结果、提示重复显示并抖动、房间号过期响应 / 返回主界面不刷新、重连多定时器与旧连接干扰、后台冻结后上传 token 失效。修复后 `assembleDebug`、`lintDebug` 均成功，Android 11 / 15 回归通过。
- 安装位置：`D:\Android`（SDK `cj-sdk`、AVD `cj-avd`、最终 APK `D:\Android\apk\chanjuan-android-debug.apk`、启动脚本与测试后端说明见 `D:\Android\README.md`）。完整问题、前后对比截图与验证边界见 [`docs/emulator-test-report.md`](docs/emulator-test-report.md)。
- **v1.1 第二轮验收**：实现 `PlaybackService` 托管播放 / WebSocket / 后台上传，Home 后 Android 11（8 秒）与 Android 15（12 秒）继续播放；真正灭屏 Android 11 8 秒、Android 15 6 秒进度持续；两台模拟器的锁屏 / 通知栏媒体卡片均显示曲名歌手与上一首 / 暂停 / 下一首。实测后台硬件媒体键播放 / 暂停 / 下一首会更新后端 shared state、通知标题和回 App 后 UI；点离开 / 系统返回会停止服务、清通知、在线人数归零。聊天、MP3 上传、断线重连已在新服务架构回归。最终 v1.1 `assembleDebug + lintDebug` 通过（0 Error / 40 Warning）。
- **v1.2 第三轮验收（2026-12-22）**：修复 0924 菜单滚动并加入最近房间/加入历史。Android 11 用 10 个房间验证：0924 键盘打开时菜单自动露出并可一路滑到末行及页脚；Android 15 用 11 个房间验证同样通过，点选菜单行可正确回填并收起键盘。实测 450ms 防抖不会把口令前缀写入偏好；最近 7777 在未加入时也能跨强杀恢复；失败加入 7777 不进入历史；依次加入 0002/0003/0001 后最新在前且重复加入只移到最前；改号 0003→8888 后历史与最近房间同步为 8888；清空只清历史、名称/服务器/最近房间仍在；重启后历史保留；6 条历史胶囊可横向滑动查看较早条目。最终 v1.2 `assembleDebug + lintDebug`：**BUILD SUCCESSFUL**，0 Error / 40 Warning；Android 11、Android 15 均安装最终包并回归通过。证据：[Android 11 菜单滑到底](docs/emulator-test/v12-api30-secret-scroll-bottom.png)、[Android 15 菜单滑到底](docs/emulator-test/v12-api35-secret-scroll-bottom.png)、[多条历史](docs/emulator-test/v12-api30-history-many.png)、[改号同步后的历史](docs/emulator-test/v12-api30-history-renamed.png)、[Android 11 最终历史计数](docs/emulator-test/v12-api30-history-final-count.png)、[Android 15 最终历史计数](docs/emulator-test/v12-api35-history-final-count.png)。
- **v1.3 第四轮验收（2026-12-22）**：手机播放器卡片新增模式选择并验证顺序 / 单曲 / 随机三种模式均指向真实服务端；静音移到音量行，播放器控制不再拥挤。队列改为真实待播计划：顺序播放下列出当前曲之后的真实顺序；单曲循环只列当前曲并说明「播完后重播当前曲（手动下一首会跳歌）」；随机显示本轮确定的顺序且重排不重抽；待播重排、指定下一首、恢复顺序后，手机 UI 与后端的 `mode / currentSongId / nextSongId / upcoming` 逐项一致，实际切歌验证前两首命中队列。修复 Android `org.json` 把 `nextSongId:null` 读成字面量 `"null"` 导致待播状态误判的问题。后端 `RoomPlayPlanTest` 14/14 通过；Android 11、Android 15 安装最终包，模式切换、真实队列、下一首覆盖消费均通过。最终 `assembleDebug + lintDebug`：**BUILD SUCCESSFUL**，0 Error / 43 Warning（均为硬编码文案、无障碍等非阻断建议）；APK SHA-256 `2B09ED0F2748A69DCC9DF00EEA028313B7F50B21D35EE04020C7B60BED732DB8`。证据：[Android 11 顺序播放真实队列](docs/emulator-test/v13-08-queue-loop-fixed.png)、[下一首后队列刷新](docs/emulator-test/v13-09-queue-loop-after-next.png)、[待播重排](docs/emulator-test/v13-10-queue-reordered.png)、[单曲循环最终文案](docs/emulator-test/v13-15-single-final.png)、[随机播放真实顺序](docs/emulator-test/v13-16-queue-shuffle.png)、[指定下一首后的队列](docs/emulator-test/v13-19-shuffle-next-override.png)、[模式选择对话框](docs/emulator-test/v13-21-dialog-shuffle.png)、[Android 15 模式选择](docs/emulator-test/v13-32-api35-dialog.png)、[Android 15 单曲队列](docs/emulator-test/v13-33-api35-single-queue.png)、[Android 15 最终顺序队列](docs/emulator-test/v13-34-api35-final-queue.png)。
- 验证边界：未在实体手机或厂商 ROM 上测试；Android 15 验收用 headless + `-no-audio`，已验证播放状态、进度、通知卡片与无崩溃，但未评价扬声器听感；实体蓝牙耳机 / 车机按键和厂商强制省电不在覆盖范围。后台保活由前台媒体服务 + MediaSession + WakeLock 实现，不保证绕过所有厂商的强制清理策略。
