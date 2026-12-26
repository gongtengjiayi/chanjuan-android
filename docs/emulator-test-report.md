# 婵娟 Android 客户端：模拟器安装、实测与修复报告

- 验收日期：2026-12-21 ～ 2026-12-22
- 被测项目：`D:\GitHub\chanjuan-android`
- 安装位置：`D:\Android`（SDK、模拟器、系统镜像、AVD、APK、验收资料全部在 D 盘）
- 结论：**模拟器安装完成并在 Android 11、Android 15 上真实运行；主要功能可用。第一轮修复了房间页可读性 / 遮挡、状态与连接问题；第二轮（v1.1）新增后台保活、通知栏 / 锁屏媒体控制，并按用户要求重排底部歌单 / 聊天与队列 / 上传操作。两轮均重新构建并回归通过。**

## 1. 安装环境

| 项目 | 实际配置 |
| --- | --- |
| 宿主 | Windows 11，Intel i7-13700H，16 GB RAM，WHPX 可用 |
| Android Emulator | 37.3.10（build 16970787），官方归档 SHA-1 校验通过 |
| Android 11 AVD | `Chanjuan_API30`，AOSP x86_64 API 30 revision 11 |
| Android 15 AVD | `Chanjuan_API35`，AOSP x86_64 API 35 revision 2 |
| 虚拟屏幕 | 1080 × 2280、440 dpi、4 核、3 GB RAM、6 GB 数据分区 |
| 构建环境 | JDK 17、Gradle 8.7、Android SDK 35 / build-tools 35.0.0 |
| 验收后端 | 原项目真实 `chanyuan.jar`，独立端口 8090，独立测试数据目录 |
| 最终 APK | `D:\Android\apk\chanjuan-android-debug.apk`，v1.1（versionCode 2），9,724,678 字节，SHA-256 `07E4512D981988E8BFA7CB7175451CBBA99922AD91FDEFF6C5A1D2DB5B967339` |

模拟器路径：`D:\Android\cj-sdk\emulator\emulator.exe`；ADB：`D:\Android\cj-sdk\platform-tools\adb.exe`；AVD 根目录：`D:\Android\cj-avd`。快捷启动、重启后端及测试账号说明见 `D:\Android\README.md`。

> 测试使用独立的 `D:\Android\test-server` 曲库和聊天目录，音乐来自原项目文件的副本；没有修改原 `D:\GitHub\chanjuan` 后端源码、原始曲库或原始 `server-data`。后端仅作为被验收客户端的真实对端。

## 2. 验收范围与结果

| 模块 | 实测操作 | Android 11 | Android 15 | 结果 |
| --- | --- | --- | --- | --- |
| 登录页 | 启动、输入服务器 / 名称 / 房间号、保存地址与名称 | ✅ | ✅ | 正常，深色主题与排版一致 |
| 房间号提示 | 输入存在房间、不存在房间；输入后立即清空；延迟响应回归 | ✅ | ✅ | 修复后不会显示过期结果 |
| 0924 菜单 | 打开菜单、点击房间自动填号、第二客户端加入 / 离开后在线人数自动刷新 | ✅ | — | 在线 0 → 1 → 0 更新正确 |
| 非法入口 | 用 0924 直接进房被拦截；改号时输入保留口令被拒绝 | ✅ | ✅ | 提示正确 |
| 进入房间 | 正常加入、标题、在线人数、歌单显示 | ✅ | ✅ | 正常 |
| 播放控制 | 暂停 / 继续、上一首、下一首、顶替播放、下一首指定 | ✅ | ✅（暂停、继续、下一首） | 状态、曲名、进度与后端一致；自然播完可自动切下一首 |
| 进度同步 | 暂停拖动进度条；播放时进度推进、后端锚点同步 | ✅ | ✅ | 拖到约 31 s / 41 s，客户端和后端位置一致 |
| 音量 / 静音 | 静音 / 恢复；音量拖动到 32%；离开重进偏好持久化 | ✅ | ✅（静音切换） | 仅本地偏好，不改变他人 / 服务端状态 |
| 搜索 | 歌单实时过滤、清空恢复；键盘打开时列表可用性 | ✅ | — | 正常；修复后打字时结果区充足 |
| 队列 | 切换队列页、↑ 上移、恢复顺序；当前歌曲不被重排打断 | ✅ | — | 顺序和 currentIndex 与后端一致 |
| 聊天 | 本机发送、另一 WebSocket 客户端消息实时进入列表；时间 / 歌曲语境；键盘弹出与发送 | ✅ | ✅ | 正常，记录落盘 JSONL |
| 上传歌曲 | 系统文件选择器单选 MP3；上传成功、重复同名跳过 | ✅ | ✅（含断线自动重试、重复上传） | 新歌实时进入歌单，同名不覆盖 |
| 上传 ZIP | 选择含嵌套目录和 txt 的 zip；解压出新音频并汇报跳过项 | ✅ | — | 成功 1 首，readme.txt 被跳过并提示 |
| 改房间号 | 重复号、保留口令报错；有效改号广播；离开后主界面自动回填新号 | ✅ | ✅（对话框外观 / 取消） | 状态、数据库映射、广播标题正确 |
| 断线重连 | 停止后端 → 提示 → 重启后端 → 自动恢复 | —（代码审查定位隐患） | ✅（仅 1 次重新加入，消息自动清除） | 修复后单实例连接 |
| 上传会话恢复 | Android 15 冻结后台导致 WebSocket 断开后再选择文件 | — | ✅ | 自动重连并用新 token 重试，文件成功落盘 |

说明：“Android 11”列包含基线版本上完成的完整交互覆盖，以及修复后的关键路径回归；“Android 15”列是修复后的定向验收，重点覆盖 targetSdk 35 强制边到边、键盘、连接和上传。最终 APK 另在 Android 11 做了最终冒烟。

## 3. 基线发现的问题与修复

### 3.1 房间页多个按钮文字不可见、低对比或被截断（严重 / UI）

**基线现象**：`改号`、`上传歌曲`、`上传 ZIP`、`恢复顺序` 几乎完全不可见；`上一首 / 下一首` 只露出一个残缺三角；`静音 / 恢复` 下半截被切掉；`离开房间` 灰字垫在金色底上对比度低；从歌单切到队列后，原“歌单”按钮仍残留金色底，金色文字叠在金色上。播放按钮是 ASCII 的 `||` / `>`，含义和风格都不统一。

**原因**：布局中的 `Button` 使用 MaterialComponents 默认的 `colorPrimary` 金色填充，又给文字设为金色，且 34–40 dp 固定高度叠加默认 insets / padding，内部内容被裁切。Tab 用半透明 `0x22FFFFFF` 调色叠在已金色的背景上，导致旧激活按钮褪色残留。

**修复**：新增两套 `Widget.Chanjuan.Button.Secondary / Primary` 样式（深色描边次按钮、金色主按钮、统一 44–48 dp 高度、显式 insets 与内边距），全部按钮显式使用样式；Tabs 改用不透明的 `panel / gold` 状态色；控制按钮换成清晰的 `上一首`、`暂停 / 播放`、`下一首`、`静音 / 恢复` 文案。

**证据**：[修复前房间页](emulator-test/api30-before-room.png) → [修复后房间页](emulator-test/api30-after-room.png)；[修复后队列页](emulator-test/api30-after-queue.png)。

### 3.2 改房间号对话框是白底浅色文字（严重 / UI）

**基线现象**：全 App 是深色，弹窗却为白底；标题、输入数字、按钮都是浅奶油 / 浅金色，几乎不可读，输入框紧贴弹窗两边。[修复前](emulator-test/api30-before-dialog.png)。

**原因**：主题继承 `Theme.MaterialComponents.DayNight`，系统是浅色模式，而界面颜色是硬编码深色，`AlertDialog` 按浅色主题取白色表面。

**修复**：改为明确的深色 `Theme.MaterialComponents.NoActionBar`，设置深色 surface / onSurface / backgroundFloating 等调色；给输入框包一层 24 dp 水平内边距容器并显式设置文字、提示颜色。[Android 11 修复后](emulator-test/api30-after-dialog.png)；[Android 15 修复后](emulator-test/api35-after-dialog.png)。

### 3.3 Android 15 强制边到边：状态栏 / 导航栏盖住内容（严重 / 兼容）

**基线现象（targetSdk 35 + API 35）**：标题卡片顶到状态栏图标后面；底部上传按钮被系统导航栏的半透明遮罩压暗并部分遮挡。[修复前](emulator-test/api35-before-edge-to-edge.png)。

**修复**：两个 Activity 调用 `WindowCompat.setDecorFitsSystemWindows(false)`，对根容器使用 `ViewCompat.setOnApplyWindowInsetsListener`，把 `systemBars + displayCutout` 的顶部 / 左右 / 底部 inset 加到原有 padding，并明确使用浅色系统栏图标；主题中系统栏透明。不采用简单的固定高度，旋转 / 刘海设备也可按实际 inset 适配。Android 11 同样回归布局未重复留白。

**证据**：[Android 15 修复后](emulator-test/api35-after-edge-to-edge.png)、[Android 11 修复后](emulator-test/api30-after-room.png)。

最终交付 APK 已再次 `adb install -r` 到两台 AVD；Android 11 的可见窗口最终冒烟截图见 [android30-final-room](emulator-test/api30-final-room.png)，Android 15 最终包冷启动到主界面正常、crash buffer 为空。

### 3.4 输入法弹出后聊天 / 搜索结果几乎没有显示空间（较高 / UX）

**基线现象**：键盘打开时，头图、播放器、Tab、输入栏、上传按钮、提示全在剩余高度内挤压，聊天记录区只剩约 107 px（一条消息也看不到），搜索结果行被裁掉。[聊天修复前](emulator-test/api30-before-keyboard.png)。

**修复**：房间页 IME inset 处理进入“专注输入”状态：键盘可见时暂时隐藏播放器卡片与上传按钮，键盘收起立即恢复；输入栏使用 IME 的 bottom inset，聊天记录 / 搜索结果获得完整可用高度。播放和上传状态不被销毁，回位后保持。

**证据**：[Android 11 聊天键盘修复后](emulator-test/api30-after-keyboard.png)、[Android 15 聊天键盘修复后](emulator-test/api35-after-keyboard.png)；搜索过滤 `Only` 时结果行完整可见、可点。

### 3.5 同一提示显示两遍，并造成布局跳动（中等 / UI）

**基线**：`hint()` 同时写 `playerHint` 和 `roomHint`，同一句“成功上传 1 首 / 已设置下一首 / 房间号已改”等上下出现两次；长消息时播放器卡片高度变高，整页控件上下跳动。

**修复**：仅保留下方 `roomHint`（预留单行最小高度、最多 3 行），移除 `playerHint`；连接类提示单独记录，重连成功后只清除仍是那条连接提示的文本，不误清上传错误。最终 [上传成功](emulator-test/api35-after-upload-retry.png) 与重复上传只显示一条底部反馈。

### 3.6 房间号防抖的过期响应覆盖输入 / 主界面长期显示旧房间信息（中等 / 功能）

**基线复现**：

- 用延迟 12 秒的测试端点输入 `0002` 后清空输入，旧响应最终仍把“房间名 · 慢响应房间 · 9 首 · 7 人在听”显示在空白输入框下。原因是 `doLookup()` 在空值 / 口令分支提前 return，没有递增 `lookupSeq`。
- 在房间内上传 / 改号后返回主界面，`onResume` 不刷新查询。实际看到旧号 `0001` 仍提示“夜航 · 4 首”，而后端已是 `8888 · 6 首`；离开瞬间在线数也可能短暂不准。

**修复**：`doLookup()` 一进入就 `++lookupSeq`，使空值、0924、服务器地址修改都能作废旧请求；`onResume` 刷新，并在 900 ms 后再刷新一次等旧 WebSocket 的离开事件落定；房间通过 `setResult` 返回当前 `code`，主界面无需重新输入即可回填改后的新号并刷新 hint。

**验证**：同一慢响应脚本回归，清空并隐藏键盘后不再出现过期提示；改号后离开，主界面自动回填新号，在线人数稳定为 0。

### 3.7 重连可能多定时器 / 旧连接回调干扰新连接（中等 / 稳定性）

**基线代码风险**：每次 `onClosed` / `onFailure` 都独立 `postDelayed` 新建客户端，旧客户端关闭的迟到回调还可能再排一个重连任务，形成并发 / 来回踢掉正常连接。

**修复**：重连用 `reconnectScheduled` 单飞；每次 `openClient()` 分配 `connectionGeneration`，旧连接的四个回调全部按 generation 丢弃；`onDestroy` 关闭并递增 generation。连接提示和成功 join 分开管理。

**验证**：在 Android 15 房间中 kill 后端 → 2 秒内界面出现“连接失败：Connection reset，正在重连…”；重启后端后自动回到房间。后端日志只有一条 `API35_Tester 加入房间 0001（1 人）`；再等一段时间无重复加入；在线人数 1，旧提示消失，播放状态继续同步。

### 3.8 Android 15 后台冻结导致上传 token 失效（中等 / 功能边界）

**实测**：在 Android 15 模拟器打开系统文件选择器停留约 10 秒，系统冻结后台 App 的 WebSocket，服务端记录 `离开房间（0 人）`。返回后立即用旧 `uploadToken` 上传会被服务端拒绝 `请先进入房间后再上传歌曲`；基线会失败，且“正在上传”提示可能干扰判断。对真实手机在低内存 / 厂商省电策略下同样有风险。

**修复**：选择文件后把 URI 列表保留为待上传任务；未连接或 token 已失效时先走重连，收到新 `joined` 新 token 后自动继续；若 HTTP 返回房间失效错误，最多自动重试 2 次；最终成功 / 明确业务失败才清理任务。上传 HTTP 非 2xx 也优先显示服务端返回的可读 `error / message`，不再只有 `HTTP xxx`。

**验证**：打开选择器等连接数变为 0，选择全新的 `QA_retry.mp3`；后端日志出现一次重新加入 `API35_Tester 加入房间 0001（1 人）`，随后 `上传成功 1 首歌曲：[QA_retry.mp3]`，文件 3,081,448 字节落盘，App 列表新增 `QA_retry` 且底部只显示“成功上传 1 首”。再次上传同名文件：列表仍 7 首，文件仅 1 份，提示已跳过。

## 4. 构建与质量门禁

- `gradlew.bat --no-daemon assembleDebug`：**BUILD SUCCESSFUL**，最终 APK 9,482,648 字节。
- `gradlew.bat --no-daemon lintDebug`：**BUILD SUCCESSFUL**，0 个 Error；40 个 Warning 主要为既有硬编码中文文案、`notifyDataSetChanged`、输入法 hint、Launcher monochrome 等非阻断项。期间 Lint 发现主题 XML 的 `windowLightNavigationBar` 在 minSdk 26 上需 API 27，已移除该 XML 属性，仍通过兼容的 `WindowInsetsControllerCompat` 设置外观，复跑通过。
- `adb logcat -b crash`：最终流程后为空；`FATAL EXCEPTION` 日志未出现。
- 最终 APK：`D:\Android\apk\chanjuan-android-debug.apk`；SHA-256 见开头。

## 5. 改动文件

相对备份 `D:\Android\qa\baseline` 修改了 7 个源文件：

1. `app/src/main/java/com/chanyuan/android/MainActivity.java`：系统栏 inset、生命周期刷新、过期查询序号、返回新房间号。
2. `app/src/main/java/com/chanyuan/android/RoomActivity.java`：系统栏 + IME inset、专注输入布局、连接 generation、待上传恢复、深色改号弹窗、回传房间号、提示去重、文字化播放控制。
3. `app/src/main/java/com/chanyuan/android/ChanjuanClient.java`：HTTP 错误详情优先用服务端可读消息。
4. `app/src/main/res/layout/activity_main.xml`：根 id、主按钮样式。
5. `app/src/main/res/layout/activity_room.xml`：统一按钮样式、文字标签、移除重复提示栏、新增根 / 播放器 / 上传行 id。
6. `app/src/main/res/values/themes.xml`：明确深色主题与按钮样式。
7. `app/src/main/AndroidManifest.xml`：RoomActivity 明确 `adjustResize`。

另修改 `local.properties` 指向 `D:\Android\cj-sdk`；新增本报告和 `docs/emulator-test/` 验收截图。未改动后端业务代码或原始后端数据。

## 6. 验证边界

- 覆盖两台 AOSP 官方模拟器镜像（Android 11 / 15）及 1080 × 2280 默认缩放；没有在实体手机或各家厂商 ROM 上实机测试。
- 已校验播放 / 暂停 / 切歌 / Seek / 同步进度与 Media3 无运行时报错；Android 15 验证用 headless 且 `-no-audio`，因此未对实际扬声器音质、蓝牙路由或听感做主观评价；Android 11 的带窗口实例运行过默认音频配置，播放器状态正常。
- 第一轮验收时后台保活 / 通知栏媒体控制尚未实现；该边界已在第二轮（见下节）实现并验证。
- 自动化输入环境无法注入中文到普通 `adb input text`，聊天和名称测试用英文 / 数字；中文显示覆盖来自真实曲名、标签、提示、后端中文错误，均正常。

## 8. 第二轮迭代（v1.1）：后台保活、锁屏媒体控制与新布局

### 8.1 实现方式

- 新增 `PlaybackService extends MediaSessionService`（Media3 Session 1.3.1），统一持有房间 WebSocket、`SyncPlayer` / ExoPlayer、媒体通知与 `MediaSession`。`RoomActivity` 改为纯 UI：启动并绑定前台服务，只渲染服务推送的房间状态；返回桌面、锁屏、文件选择器不再依赖 Activity 存活。
- 播放时 Media3 自动发布常驻媒体通知并进入前台（Android 11 `isForeground=true`；Android 15 `types=0x2` 即 `mediaPlayback`），显示应用、曲名、歌手与上一首 / 暂停或播放 / 下一首；Android 15 的系统媒体卡片还显示可拖动进度条。通知频道名“婵娟正在播放”。
- ExoPlayer 启用 `WAKE_MODE_NETWORK`，实际持有 `ExoPlayer:WakeLockManager` 部分唤醒锁；清单声明 `FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`WAKE_LOCK`、`POST_NOTIFICATIONS`，Android 13+ 进入房间时动态申请通知权限；Android 15 冷启动播放确认无前台服务类型 / 权限异常。
- 媒体会话只做“遥控器”：`ForwardingPlayer` 拦截播放、暂停、上一首、下一首、Seek、停止等外部指令，全部转成 WebSocket `control` 发给服务器，由服务器广播状态后再驱动播放器。因此锁屏 / 通知栏操作和 App 内按钮效果一致，会同步整个房间，而不是只改本机声音。
- 点击通知回到已有的 `RoomActivity`（`singleTop` / `CLEAR_TOP`），绑定到仍在运行的服务并立即渲染当前状态，不新建房间连接。用户点「离开房间」或按系统返回键才显式停止服务、关闭 WebSocket、清除通知；后台系统回收 Activity 不会误停播放。
- [清单](../app/src/main/AndroidManifest.xml) 增加前台媒体服务与权限；[PlaybackService.java](../app/src/main/java/com/chanyuan/android/PlaybackService.java) 管理连接 / 播放 / 通知；[SyncPlayer.java](../app/src/main/java/com/chanyuan/android/SyncPlayer.java) 写入媒体元数据并提供原始 ExoPlayer。

### 8.2 新布局

- 顶部分区原三标签行替换为一行：**队列 ｜ 上传歌曲 ｜ 上传 ZIP**（均在 `uploadRow` 内）。
- **歌单 / 聊天**移到屏幕最底部的 `bottomNav`；非聊天页的搜索 / 恢复顺序仍在列表上方；聊天输入框位于聊天列表与底部导航之间。
- 队列激活时“队列”金色高亮、底部两项保持次按钮样式；切到聊天时仅底部“聊天”金色高亮。输入法弹出时仍隐藏播放器和队列 / 上传行，但底部导航保留，聊天历史自动滚到最新消息，输入框位于键盘上方。
- 实证：[队列与上传同行](emulator-test/layout-queue-actionrow-api30.png)、[底部歌单 / 聊天及聊天页](emulator-test/layout-chat-bottomnav-api30.png)、[聊天键盘态](emulator-test/layout-chat-keyboard-api30.png)、[Android 15 新布局](emulator-test/layout-room-api35.png)、[v1.1 最终 Android 11 截图](emulator-test/room-v11-api30.png)。

### 8.3 后台与媒体控制实测

| 验收项 | 实测结果 |
| --- | --- |
| 通知栏媒体卡片 | Android 11 实际下拉通知截图：[通知栏](emulator-test/background-notification-api30.png)；Android 15：[系统媒体卡片](emulator-test/background-notification-api35.png)。均显示正确曲名 / 歌手与三个传输按钮；`dumpsys notification` 标题随切歌从《三葉の通学》→《秋祭り》→《見えないふたり》→《来自压缩包》同步。 |
| Home 后继续播放 | Android 11 按 Home 8 秒：桌面为 resumed，后台服务仍 `isForeground=true`，服务端同一首歌位置 6.6 s → 15.6 s；Android 15 按 Home 停留 12 秒：服务端位置 15.3 s → 27.7 s，进程 pid 保持 1876，前台类型 `mediaPlayback`。上一轮无服务时 Android 15 后台约 7 秒即被冻结，本轮不再断线。 |
| 真正熄屏保活 | Android 11 `KEYCODE_SLEEP` 后 `mWakefulness=Asleep` 8 秒，服务端 playing=true、位置 7.7 s → 16.7 s；Android 15 熄屏 6 秒位置 4.6 s → 11.0 s，pid 保持，系统电源诊断含 `ExoPlayer:WakeLockManager`。 |
| 锁屏界面 | 启用系统滑动锁屏后，Android 11 [锁屏播放态](emulator-test/background-lockscreen-api30.png) / [暂停态](emulator-test/background-lockscreen-paused-api30.png)，Android 15 [锁屏媒体卡片](emulator-test/background-lockscreen-api35.png) / [锁屏暂停态](emulator-test/background-lockscreen-paused-api35.png)。卡片显示正确标题、歌手、按钮 / 进度条。 |
| 后台媒体键 | Android 11 在桌面 / 锁屏通过 `KEYCODE_MEDIA_PAUSE` → 后端 playing=false，`KEYCODE_MEDIA_PLAY` → playing=true 且位置继续；`KEYCODE_MEDIA_NEXT` 把 currentIndex 从 1 推到 2 并更新通知。Android 15 后台：pause→false，play→true，next→currentIndex 4→5 且通知标题变《来自压缩包》；锁屏暂停后服务端位置定格 17.5 s、MediaSession `PAUSED`。 |
| 通知栏按钮 | 不只用媒体键：Android 11 展开通知后，用系统无障碍定位到的 `action1`（Play / Pause）与 `action2`（Next）实际点击，后端 playing 与 currentIndex 2→3、通知标题同步变化。 |
| 通知回到 App | Android 11 / 15 点击媒体卡片回到原 `RoomActivity`，进程 pid、ActivityRecord 未重建，UI 显示后台切歌后的曲名、暂停态和一致进度；服务端日志没有新增重复 `join`。 |
| 显式离开 / 返回 | 播放中在 Android 11 点「离开房间」：回登录页，服务记录为空、应用通知为 0、服务端 listeners=0；重新进入后按系统返回键同样停止服务并离开。Android 15 点「离开房间」同样移除前台服务与通知、listeners=0。 |
| 服务重连回归 | Android 15 房间中 kill 测试后端：界面提示断线；重启后服务自动重连，新后端日志仅一条 `API35_Tester 加入房间 0001（1 人）`，自动恢复播放并重新进入前台，进程不变。 |
| 服务承载聊天 / 上传 | 新架构下聊天通过服务 WebSocket 发送并进入 JSONL；Android 11 从新行打开系统选择器选 `QA_service.mp3`，服务成功上传 3,081,448 字节并实时新增歌单项，底部只显示一次“成功上传 1 首”。 |
| 构建 / 静态检查 | 最终 v1.1 `assembleDebug` + `lintDebug`：**BUILD SUCCESSFUL**，0 Error / 40 Warning；Android 11、Android 15 最终包均 `adb install -r` 成功并通过冷启动冒烟，crash buffer 为空。 |

### 8.4 版本与边界

- 最终版本：`versionCode 2 / versionName 1.1`，APK：`D:\Android\apk\chanjuan-android-debug.apk`；Android 11 可见窗口最终留在一间暂停的房间内，后台服务已按暂停状态退出前台（点播放即重新进入前台）。
- 仍无实体手机 / 厂商 ROM；前台服务 + MediaSession + WakeLock 可显著降低后台被冻结 / 杀进程概率，但部分厂商的强制省电 / 自启动限制仍可能需要用户将 App 设为“不限制电池”。
- 锁屏 / 通知栏控制通过系统实际媒体键与通知按钮验证；Android 15 的媒体卡片可操作，实体蓝牙耳机按键、车机与音频输出路由未实测。Android 15 模拟器仍为无音频软件渲染，听感不在结论范围。

## 9. 第三轮迭代（v1.2）：0924 菜单滚动、最近房间与加入历史

### 9.1 需求与根因

用户反馈：在房间号输入 `0924` 后生成的菜单无法滑动；同时要求除名称外保存最近输入的房间号，并新增加入过的房间号历史记录。

- 旧实现把实时房间菜单的 `RecyclerView` 放在外层 `ScrollView` 内，又设置了 `android:nestedScrollingEnabled="false"`，菜单上拖动时父容器收不到合适的滚动事件；同时 `applySystemBarInsets` 只处理系统栏，没有处理输入法底部 inset。键盘弹出后表单和菜单下半部分被盖住，0924 菜单只能看到最上面一两行且拖不动。
- `MainActivity` 以前只用 `Prefs` 保存服务器和名称，没有保存用户输入过的房间号，也没有加入历史的数据结构或界面。

### 9.2 修复与实现

- **统一滚动容器**：根布局改用 `androidx.core.widget.NestedScrollView`；0924 菜单的 `roomList` 改为普通纵向 `LinearLayout`，由 `RoomAdapter` 直接管理子 View。数据轮询仍每 2 秒原地更新文本，不重建菜单；滚动完全交给外层统一处理。
- **输入法适配**：`applySystemBarInsets` 的底部 padding 取系统栏与 `ime().bottom` 的较大值；0924 菜单展开后调用 `smoothScrollTo` 自动露出，用户可继续用手势上下滑动，按钮行不拦截纵向拖动。
- **最近输入房间号**：`Prefs.K_RECENT_ROOM` 独立保存。输入监听增加 450ms 防抖，只保存稳定的 1–12 位数字，排除 `0924` 以及仍在输入口令时的前缀（`0`、`09`、`092`）；`onPause` 会落盘当前有效值。下次启动或重新进入登录页自动回填最近输入值，即使该房间尚未成功加入过。
- **加入历史**：`Prefs.K_ROOM_HISTORY` 存 JSON 数组，最新在前、去重、最多 20 条。只有收到服务端确认的 `joined` 才写入；加入失败不写。改房间号后 `replaceJoinedRoom` 同时把历史和最近房间中的旧号替换为新号。历史胶囊点击即可回填并刷新房间提示、重新触发查询；「清空」只清历史，不影响服务器、名称、最近房间。历史卡片支持横向滑动，并在标题显示条数。
- **版式**：历史卡片沿用深蓝卡片与金色胶囊；0924 菜单显示期间自动隐藏历史卡片，关闭菜单后恢复。改动集中在 `MainActivity.java`、`RoomAdapter.java`、`Prefs.java`、`PlaybackService.java`、`activity_main.xml`、`strings.xml`，版本号升至 `versionCode 3 / versionName 1.2`。

### 9.3 实测结果

| 验收项 | 环境 | 结果 |
| --- | --- | --- |
| 旧问题复现 | Android 11 | 输入 0924 后键盘盖住菜单，仅见前两行；在菜单行上拖动不移动，问题稳定复现。 |
| 0924 菜单自动露出并可滚动 | Android 11（10 个测试房间） | 输入完成后菜单自动滚到可见区；连续上滑可看到 0001…0010、8888 最后一行与页脚，滚动位置与截图 [菜单滑到底](emulator-test/v12-api30-secret-scroll-bottom.png) 一致。 |
| 0924 菜单自动露出并可滚动 | Android 15（11 个测试房间） | 首屏只显示前两行；在菜单上拖动一次即可到达最后一行和页脚，之后可回滑；[自动露出](emulator-test/v12-api35-secret-auto-reveal.png)、[滑到底](emulator-test/v12-api35-secret-scroll-bottom.png)。点击滚出的「0002 晨光」行后输入框回填 `0002`、键盘收起、提示「房间名 · 晨光 · 2 首 · 0 人在听」。 |
| 最近输入值保存 | Android 11 / 15 | 输入 `7777` 等待防抖后仅 `recent_room=7777`；强制停止并重启后仍回填 `7777`。输入 `0924` 后偏好中没有口令或 `0/09/092` 前缀；先试输入口令再改 `0002` 时最近值正确变为 `0002`。 |
| 成功才记历史 | Android 11 | 先加入 0001 得 `joined_rooms=["0001"]`；随后尝试不存在的 7777 得到错误提示，但历史仍只有 `0001`，最近输入为 `7777`。 |
| 去重与最新在前 | Android 11 | 依次加入 0002、0003、0001 后为 `["0001","0003","0002"]`，重复的 0001 仅移到最前不重复；界面胶囊同步重排。 |
| 点击回填 | Android 11 / 15 | 点击 `0001` 胶囊后输入框变为 `0001`、最近值更新、提示刷新且可直接进入；Android 15 加入 0002 后历史标题显示「加入过的房间 · 1」并出现 0002 胶囊：[终态](emulator-test/v12-api35-history-final-count.png)。 |
| 改号同步 | Android 11 | 加入 0003 后在房间内改号为 8888，返回登录页输入框自动为 `8888`，历史由 `["0003","0002","0001"]` 更新为 `["8888","0002","0001"]`，最近房间为 `8888`：[改号同步](emulator-test/v12-api30-history-renamed.png)。 |
| 清空是独立操作 | Android 11 | 点「清空」后历史卡片消失、`joined_rooms` 移除；`name`、`server`、`recent_room=8888` 保留；重启后仍只有最近房间被回填、历史为空。 |
| 多条历史与重启 | Android 11 / 15 | 连续加入 0001/0002/0004/0005/0006/0008 后偏好顺序为 `["0008","0006","0005","0004","0002","0001"]`，安装最终版覆盖后冷启动仍显示 6 条且标题「加入过的房间 · 6」：[最终版](emulator-test/v12-api30-history-final-count.png)，横向滑动可看到较早的 0001：[滑动后](emulator-test/v12-api30-history-many-horiz-scrolled.png)。 |
| 最终构建 | JDK 17 / SDK 35 / Gradle 8.7 | `assembleDebug + lintDebug`：**BUILD SUCCESSFUL**，0 Error / 40 Warning。APK 9,773,438 字节，SHA-256 `F65E0E3974C2E42F9B3E0C6D0A7B6D4076E380CFDBFC2DAC794467F8CC83EC06`；两台模拟器均 `adb install -r` 成功并冒烟通过。 |

### 9.4 复现证据、边界与交付

- 视觉证据（位于 `docs/emulator-test/`）：[Android 11 0924 菜单滑到底](emulator-test/v12-api30-secret-scroll-bottom.png)、[Android 15 自动露出](emulator-test/v12-api35-secret-auto-reveal.png)、[Android 15 滑到底](emulator-test/v12-api35-secret-scroll-bottom.png)、[一条历史](emulator-test/v12-api30-history-one.png)、[三条历史](emulator-test/v12-api30-history-three.png)、[改号同步](emulator-test/v12-api30-history-renamed.png)、[六条历史初始视图](emulator-test/v12-api30-history-many.png)、[横向滑动后](emulator-test/v12-api30-history-many-horiz-scrolled.png)、[Android 11 最终版](emulator-test/v12-api30-history-final-count.png)、[Android 15 最终版](emulator-test/v12-api35-history-final-count.png)。
- 测试后端使用独立目录 `D:\Android\test-server`；为滚动测试临时增加了房间和文件夹，验收后已恢复为初始两间房（夜航 4 首、晨光 2 首）并移除全部 QA 上传文件与聊天记录，不影响真实后端数据。
- 交付 APK：`D:\Android\apk\chanjuan-android-debug.apk`（v1.2，debug 签名）；源码/文档在 `D:\GitHub\chanjuan-android`。未在实体手机/厂商 ROM 测试；Android 15 仍为 headless + `-no-audio`，本轮只评价布局/滚动/持久化/功能，不评价音频听感。
- 历史最多 20 条、胶囊超过一屏时横向滚动；房间号限制为 1–12 位数字沿用原服务端约定，隐藏口令不进入最近值或历史。

---

## 十、v1.3 手机播放模式与真实待播队列（2026-12-22 晚间）

### 10.1 用户反馈与复现

- 反馈：手机上无法调整「顺序播放 / 单曲循环 / 随机播放」；「队列」展示内容和「歌单」一样，不是接下来真实会播放的曲目。
- 旧版 Android 房间页没有模式入口，只显示模式字符串；队列标签直接用完整 `songs` 渲染，因此看起来与歌单相同。服务端旧版的 `state` 也没有单独提供接下来真实的待播序列，无法让客户端自行可靠推断。
- 修复范围：更新 `../chanjuan` 的 `Room.java`（播放计划）、`RealtimeHub.java`（广播完整计划/队列版本）、Web 队列页与 Android 客户端；Android 版本升到 `versionCode 4 / versionName 1.3`。

### 10.2 实现要点

- **服务端是唯一真相**：`mode` 支持 `LOOP`（顺序）、`SINGLE`（单曲）、`SHUFFLE`（随机）。`state.upcoming` 只包含接下来真实会播的 songId；`nextSongId` 表示手动指定的下一首覆盖项，可为 `null`。随机模式固定本轮顺序，重排不重抽；`next/prev` 消费播放计划，单曲自然结束重播当前曲，手动下一首仍可跳歌；`reorderUpcoming` 只调整待播序列、不打断当前播放；`resetOrder` 清除覆盖并恢复歌单顺序。
- **手机入口**：播放器卡片新增 `modeBtn`，显示当前模式；点击弹出深色单选 `AlertDialog`（顺序播放 / 单曲循环 / 随机播放），选择后发 `control.mode`。全房间共享，不仅改本机显示。
- **手机真实队列**：选中「队列」时只渲染 `state.upcoming` 对应的歌曲，不再 `addAll(songs)`。第一行是下一首（金色高亮），当前曲用 ♪ 标识；「下一首」对当前曲和已指定首位禁用（灰显），避免重复指定；单曲模式仅列当前曲且不提供待播重排；随机说明「本轮随机顺序已确定」；指定覆盖后说明「下一首已指定」。
- **手机操作**：待播行「↑」发 `reorderUpcoming`；`恢复顺序` 仅在有待播可调整时出现并发 `resetOrder`；搜索只过滤当前待播列表；`下一首` / `顶替` 复用服务端既有语义。
- **版式与空值修复**：模式按钮独占控制行，静音移到音量行右侧，解决手机宽度下按钮文字挤压；模式显示的 `SINGLE` 不再误写为循环；`RoomState.from` 改用 `isNull("nextSongId") ? "" : optString(...)`，修复 `org.json` 的 `JSONObject.NULL.optString` 返回字面量 `"null"` 导致首行高亮和汇总错误的问题。

### 10.3 实测结果

验收设备：Android 11（API 30，`emulator-5554`，可见窗口）与 Android 15（API 35，`emulator-5556`，headless + `-no-audio`）；同一真实本地婵娟后端 `127.0.0.1:8090`（jar 更新后重启），测试房 `0001`。另一 WebSocket 观察器只读记录 `joined/state`，不代替 App 操作。

| 验收项 | 环境 | 结果 |
| --- | --- | --- |
| 入口与视觉 | Android 11 / 15 | 播放器卡片显示当前模式；顺序 / 单曲 / 随机文案清晰、不截断，静音位于音量行右侧；深色对话框三个单选项及当前选中态正常，无浅色闪烁。见 [模式入口](emulator-test/v13-05-mode-loop.png)、[单曲最终文案](emulator-test/v13-15-single-final.png)、[随机对话框](emulator-test/v13-21-dialog-shuffle.png)、[Android 15 对话框](emulator-test/v13-32-api35-dialog.png)。 |
| 顺序播放 | Android 11 | 通过手机对话框选择后后端 `mode=LOOP`；初始当前曲为 `三葉の通学`，待播为 `秋祭り → 見えないふたり → Only in My Dreams`（不是歌单的从 1 开始）。点「下一首」后当前变 `秋祭り`，队列立即变 `見えないふたり → Only in My Dreams → 三葉の通学`，与点击前第一行一致。见 [顺序队列](emulator-test/v13-08-queue-loop-fixed.png)、[切歌后的队列](emulator-test/v13-09-queue-loop-after-next.png)。 |
| 单曲循环 | Android 11 / 15 | 手机选择 `SINGLE` 后待播仅 `[当前曲 秋祭り]`，说明「单曲循环 · 播完后重播当前曲（手动下一首会跳歌）」一行完整；当前行有 ♪，「下一首」灰显，无待播重排箭头、无恢复顺序按钮。Android 15 [单曲队列](emulator-test/v13-33-api35-single-queue.png)；后端自然播完测试证实回到同一曲开头，手动 MEDIA_NEXT 按说明跳歌。 |
| 随机播放 | Android 11 | 手机选择 `SHUFFLE` 后后端 `mode=SHUFFLE`；本轮 `秋祭り → 三葉の通学 → Only in My Dreams`，界面逐项相同且显示「本轮随机顺序已确定」。等待刷新未出现每次重抽，UI 只投影服务端已定计划。见 [随机队列](emulator-test/v13-16-queue-shuffle.png)。 |
| 待播重排与真实切歌 | Android 11 | 随机待播第三行点 ↑ 后，后端与界面待播同为 `秋祭り → Only in My Dreams → 三葉の通学`；实际点「下一首」两次依次播放 `秋祭り`、`Only in My Dreams`，每次播放后 UI 高亮/序号/♪ 与后端 `currentSongId/upcoming` 一致。随机跨轮可能出现与上一轮重复的曲名，但它是 `upcoming` 中真实下一首，不是虚构条目。见 [重排](emulator-test/v13-10-queue-reordered.png)。 |
| 下一首覆盖 | Android 11 | 随机队列中把第 2 行 `秋祭り` 设为下一首：后端 `nextSongId=秋祭り`，待播 `秋祭り → 見えないふたり → Only in My Dreams → 三葉の通学`；界面第一行高亮、提示「下一首已指定 · 随后按随机顺序继续」，其他行无错误置灰。点全局下一首后实际切入 `秋祭り`，覆盖项消费为 `null`，待播恢复余下三项，UI 同步。见 [覆盖后的队列](emulator-test/v13-19-shuffle-next-override.png)。 |
| 恢复顺序 | Android 11 / 15 | 点「恢复顺序」后手动重排/覆盖被清除，`upcoming` 回歌单后续原始顺序，第一行回到第一首可调整项；最终两台设备均在顺序模式，当前 `秋祭り`，待播 `見えないふたり → Only in My Dreams → 三葉の通学`。Android 15 [最终顺序队列](emulator-test/v13-34-api35-final-queue.png)。 |
| Android 15 回归 | API 35 | 安装最终 APK、清数据、授予通知权限、正常进入 0001；播放器与队列版式无裁切，模式按钮可点，实测手机选单曲后后端 `mode=SINGLE` 且队列仅当前曲，再次通过对话框切回顺序，后端与 UI 同步为顺序。见 [Android 15 房间](emulator-test/v13-31-api35-room.png)。 |
| 自动化与构建 | 本机 | 后端 `RoomPlayPlanTest` **14 tests, 0 failures, 0 errors**；Android `assembleDebug` **BUILD SUCCESSFUL**；`lintDebug` **BUILD SUCCESSFUL，0 Error / 43 Warning**（HardcodedText、Autofill、NotifyDataSetChanged 等非阻断建议）。最终 APK 9,777,270 字节，SHA-256 `2B09ED0F2748A69DCC9DF00EEA028313B7F50B21D35EE04020C7B60BED732DB8`，两台模拟器均安装成功。 |

### 10.4 交付与边界

- 最终 APK：`D:\Android\apk\chanjuan-android-debug.apk`（v1.3，debug 签名）；同步更新的后端：`D:\Android\apk\chanyuan.jar`。**只替换 APK 而保留旧后端会导致计划字段缺失，必须同时更新后端并重启。**
- 证据图均位于 `docs/emulator-test/v13-*.png`（本轮选入 14 张）；源码在 `D:\GitHub\chanjuan-android` 与 `D:\GitHub\chanjuan`。
- 测试后端仅使用 `D:\Android\test-server` 测试数据（夜航 4 首、晨光 2 首），本轮没有向测试曲库新增上传文件；验收后后端保持健康、两台模拟器仍在线且 App 已暂停，未清除模拟器 AVD 本身。
- 边界：未在实体手机/厂商 ROM 上测试；Android 15 为 headless + `-no-audio`，本轮验证真实状态、界面、交互与跨客户端同步，不评价扬声器听感。随机性的统计分布仅由后端单元测试覆盖，手机端验收关注「显示的就是已确定的真实待播序列」。v1.3 的 lint 比 v1.2 多 3 条非阻断样式提示，无 Error。
