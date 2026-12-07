# 纯净饮水 · Pure Water Android

> 极简、克制、无广告的校园/社区饮水 Android 客户端（非官方开源项目，仅供个人学习使用）。
> 采用 **Kotlin + Jetpack Compose** 与 **Apple HIG（iOS 26 Liquid Glass）设计理念** 全面重塑交互体验。

---

## ⬇️ 快速下载安装

| 入口 | 跳转链接 | 说明 |
| --- | --- | --- |
| **📦 最新版本发布页（推荐）** | 👉 [**前往 Gitee Releases 下载页**](https://gitee.com/niub66666/pure-water/releases) | 查看全部版本、更新日志与安装包校验值 |
| **🚀 正式版 APK 直链下载** | 👉 [**点击直接下载 `pure-water-v2.4.0-release.apk`**](https://gitee.com/niub66666/pure-water/releases/download/v2.4.0/pure-water-v2.4.0-release.apk) | 已签名混淆 Release 包（约 2.7 MB，支持 Android 7.0 – 16） |
| **🏷️ 最新正式标签** | 👉 [**查看 v2.4.0 发行说明**](https://gitee.com/niub66666/pure-water/releases/tag/v2.4.0) | 含 SHA-256 校验与完整变更记录 |

> **安装提示**：下载 APK 后在手机文件管理中点击安装即可；如系统提示「未知来源应用」，允许本次安装。本应用仅支持 Android 端（API 24+，targetSdk 36），不收集定位、无广告、无第三方追踪。

---

## ✨ 核心特性与设计亮点

### 🍎 Apple HIG 设计语言与极致手感
- **克制纯净的层级关系**：遵循 Apple HIG 黄金法则——内容卡片采用纯粹浅灰画布（`#F2F2F7`）与纯白卡片（`#FFFFFF`）、深色模式采用纯正 OLED 黑（`#000000` + `#1C1C1E`），**Liquid Glass 仅用于悬浮胶囊底栏与顶部圆形控制钮**，彻底告别廉价糊玻璃与视觉噪音。
- **精细排版与触感反馈**：全应用金额、时长、容量与倒计时均启用等宽数字（`tnum`）；交互配备弹簧物理缩放与轻触震动反馈；接水确认、消费电子凭证、设备管理与饮水目标均以 **iOS 风格圆角底部抽屉（Bottom Sheet）** 呈现。
- **跨页实时接水灵动条**：接水进行中保持屏幕常亮；切到「统计」或「设置」时顶部自动浮现 Dynamic Island / Live Activity 风格实时状态条，轻点即可秒回接水台。

### 💧 高频实用能力（为真实日常接水打造）
- **Apple Wallet 蓝宝石余额卡 + 续航预测**：基于近 30 天消费均值自动估算「预计还可接约 N 次 / 约 M 天」，支持自定义低余额预警阈值（默认 ≤ ¥2.00）。
- **Apple Health 今日饮水进度环**：按学校直饮水/开水单价实时折算估算水量，可视化展示每日饮水目标（支持 1000–3000 mL 快捷设定）与连续饮水打卡天数。
- **扫码识别即接水**：扫描饮水机二维码后自动保存设备并直达接水确认抽屉，省去回列表寻找的步骤；支持设备自定义别名、置顶常用主设备与历史使用统计。
- **可交互消费统计与账单导出**：
  - iOS 滑动分段筛选：**今日 / 近7天 / 本月 / 本年 / 全部**，展示本月相对上月环比省/增提示与高频接水时段洞察；
  - **可点按近 7 天柱状图**：点击任意日期查看当天详情，并支持在「花费 (¥)」与「水量 (L)」视图间切换；
  - **多维检索 + 无权限导出**：按设备点击联动筛选、关键词搜索设备名/别名/订单号，支持一键分享电子收据/消费简报，或通过 Android 原生 SAF **导出 UTF-8 BOM CSV 账单文件**（Excel / Numbers / WPS 直接打开不乱码）。
- **Gitee 版本更新检测**：启动时静默检测 Gitee Releases 新版本（12 小时节流，首页非阻塞提示 + 设置页手动随时检查），支持查看更新日志、跳往系统浏览器直链下载新版 APK 或「暂不提示此版本」，也可在设置中关闭自动检测。

### 🔔 本地通知与桌面入口（全部默认关闭，按需开启）
- **每日饮水目标提醒**：AlarmManager 每天在用户自选的时刻（默认 20:30，24 小时制时间选择器，任意时刻可选，选完立即重排）核对今日进度，**达标当天自动静默**；只读本机数据，离线也能判断。开机与覆盖安装后自动重排。
- **余额跌破预警线提醒**：仅在每次接水或补结算后的余额刷新里触发，同一次「余额见底」至少间隔 12 小时，避免反复打扰。
- **接水完成与异常提醒**：接好水时带震动与提示音通知（放下手机也能知道）；接水中断或结算状态不明时提醒回机旁核对。
- **桌面小组件（Glance）**：展示余额、今日饮水进度环与扫码入口。**只渲染应用写入的本机快照，不发起网络请求，也不提供后台一键接水** —— 接水与结算必须在应用前台、由确认抽屉完成。
  - ⚠️ 权限副作用：Glance 的小组件会话运行在 AndroidX WorkManager 上，因此清单会多出 `WAKE_LOCK` / `ACCESS_NETWORK_STATE` / `FOREGROUND_SERVICE` 三项权限（来自 `androidx.work:work-runtime`，随 `androidx.glance:glance` 传递引入）。它们只服务于小组件渲染，不用于后台接水，也不上传任何数据；但如果项目要求「清单里只留 INTERNET + CAMERA」，就需要改用经典 `RemoteViews` 实现小组件。
- **长按图标快捷方式与下拉磁贴**：直达「扫码接水」「查看余额」，同样只负责把用户送进应用。
- **通知权限与开关**：Android 13+ 首次开启任一开关时申请 `POST_NOTIFICATIONS`；未授权时开关会记住选择但不会推送，设置页会提示去系统设置开启。所有通知只在本机生成。

### 🩺 诊断信息与手动补水
- **诊断信息页**（设置 → 数据与隐私）：一次性展示协议版本、账号命名空间（脱敏）、未结算会话与结算闸门状态、通知状态与**最近错误码**，可一键复制到问题反馈；不包含 token、手机号与完整订单号。
- **手动补水**：记录瓶装水、宿舍水壶等饮水机之外的水（+150 / +250 / +350 / +500 mL），与机器接水量合并计算今日进度与连续饮水天数；仅写本机，不产生订单、不触碰任何资金接口，写盘失败时如实提示。

### 🛡️ 资金安全、断线恢复与隐私红线
- **先享后付（小额免密）按账号显式授权**：默认关闭，仅在用户主动确认后为当前账号开启；积分抵扣可随时开关。
- **结算幂等闸门（`SettlementGate`）**：提交结算前先落盘尝试标记；结果不明时绝不重复提交，仅提供只读核对；已取得账单编号时直接复用读取详情。
- **中断恢复与防误判**：启动/断网/取消等待不误判为已停水；重开恢复轮询继承已接水时长，且先观测设备状态再判超时；弱证据路径附 90 秒自动结算倒计时与机旁确认提醒。
- **硬件级凭证加密**：Token 使用 Android Keystore AES-GCM 加密存储并支持密钥损坏自愈；移除网络日志拦截器与广告/定位接口，饮水业务仅直连 `userapi.qiekj.com`（版本检测仅只读访问 Gitee 公开 Releases，不上传任何账号或设备数据）。

---

## 🛠️ 开发者快速构建

环境要求：JDK 17 或 JDK 21、Android SDK 36、Gradle 8.11.1（Wrapper 自带）、AGP 8.10.1。

```sh
# macOS / Linux
bash ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

```powershell
# Windows PowerShell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

| 产物 | 路径 | 说明 |
| --- | --- | --- |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | `applicationId` 带 `.debug` 后缀，可与正式版共存 |
| Release APK | `app/build/outputs/apk/release/app-release.apk` | R8 混淆 + 资源压缩 + Release 签名 |

### Release 签名配置

Release 构建优先读取仓库根目录的 `keystore.properties`（或环境变量 `PW_STORE_FILE` / `PW_STORE_PASSWORD` / `PW_KEY_ALIAS` / `PW_KEY_PASSWORD`）；未配置时默认回退 debug 签名（设置 `PW_REQUIRE_RELEASE_SIGNING=true` 可强制阻断未签名正式构建）。

```properties
storeFile=pure-water-release.jks
storePassword=...
keyAlias=purewater
keyPassword=...
```

> 仓库**不包含任何密钥文件**（`keystore.properties` 与 `*.jks` 均在 `.gitignore` 中忽略）。自建密钥示例：
> ```sh
> keytool -genkeypair -v -keystore my-release.jks -storetype PKCS12 \
>   -keyalg RSA -keysize 2048 -validity 10000 -alias mykey
> ```

---

## ❓ 接水中断时怎么办

- **启动超时 / 取消等待**：启动设备前已保存本地会话，不会误记为已停水。请在机旁或官方客户端核对；「我已核对，解除」仅清除本机提醒，不控制设备。
- **补结算与只读核对**：仅当应用已确认停水、取得订单号且确认未提交结算时才提供「补结算」；结算结果不明时仅可「核对订单」，不会重复扣款；已取得账单编号时「读取账单」不会再次提交结算。
- **写盘异常兜底**：订单写盘失败会明确提示并在本次运行内暂存内存快照，存储恢复后可在统计页同步服务端历史。

---

## 📂 项目目录结构

```text
app/src/main/java/com/water/pure/
├── data/            # 网络协议、Keystore 加密存储、接水状态机与结算幂等闸门、统计核心、手动补水与诊断日志
├── domain/          # 纯函数洞察引擎（今日饮水环、余额续航、习惯分析）、账单检索与 CSV/凭证导出
├── notify/          # 本地通知渠道、每日提醒调度与判定、快捷方式与下拉磁贴
├── widget/          # 桌面小组件（Glance）与只读快照
├── ui/
│   ├── designsystem/# Apple HIG 视觉组件库（悬浮 Liquid Glass 底栏、滑动分段器、饮水环、交互图表）
│   ├── theme/       # 浅色/OLED 深色语义色板、等宽数字排版与同心圆角规范
│   ├── component/   # 实时接水活动面板、电子收据与全套 iOS 底部抽屉
│   ├── screen/      # 首页、统计、设置、登录、扫码页
│   └── MainViewModel.kt
├── util/            # 线程安全日期/时长格式化、短信验证码正则提取
└── MainActivity.kt
app/src/test/        # 纯 JVM 单元测试（状态机、结算闸门、容错编解码、洞察与导出全覆盖）
```

---

## 📋 版本演进摘要

- **v2.4.0**：本地通知（每日目标提醒 / 余额预警 / 接水完成与异常）、提醒时刻自由选择（24 小时制时间选择器）、Glance 桌面小组件、手动补水记录、诊断信息页（含最近错误码）、长按图标快捷方式与下拉磁贴；通知开关默认关闭，开启时才申请通知权限；新增 `androidx.glance:glance-appwidget`，Release 包约 2.7 MB。
- **v2.3.0**：新增 Gitee Releases 版本更新检测（启动 12 小时节流静默检测、首页非阻塞更新横幅、底栏设置红点、登录页与设置页随时手动检查）；新增 Apple 风格「软件更新」底部抽屉，支持展示更新日志、系统浏览器直链下载新版 APK、跳过单版本与自由开关自动检测；独立网络通道零凭证透传、严格 HTTPS + `gitee.com` 域名白名单校验。
- **v2.2.0**：以 Apple HIG & iOS 26 Liquid Glass 设计规范全面重写前端 UI（悬浮胶囊底栏、Wallet 余额卡、Health 饮水环、可交互 7 天趋势图、iOS 分组设置、全套底部抽屉与跨页实时灵动条）；新增每日饮水目标、低余额预警、余额续航预测、扫码直达接水、账单搜索/设备联动筛选、电子凭证分享及 SAF 无权限 CSV 导出；补充领域层纯函数单元测试。
- **v2.1.0**：引入 `SettlementGate` 结算幂等闸门与 `localId` 会话隔离、账号级免密隔离、Keystore 自愈与内存缓存、弱证据与 90 秒自动结算倒计时、逐行容错订单列表解析、收缩 R8 规则（Release 包约 1.8 MB）。
- **v2.0.0**：先享后付改为显式授权、积分抵扣可关闭、接水会话持久化与断线补结算、订单存储逐行容错、不采集定位与零广告。

---

## ⚠️ 已知限制与声明

- 协议基于公开抓包推断，若平台接口调整可能导致部分功能失效；`identify` 字段语义在不同设备上可能存在差异，当前已对强/弱证据路径做全面兜底。
- 通知、桌面小组件与快捷方式需要真机验证：单元测试只覆盖判定与编解码等纯逻辑，Glance 渲染、AlarmManager 触发与通知渠道行为无法在 JVM 单测里验证。
- 本项目与官方「胖乖生活」无任何关联，仅供学习交流，遵循 MIT 协议开源。

社区来源信息保留供维护者核查：[qiekj](https://github.com/3ryng1um/qiekj) · [qiekj-android](https://github.com/wzs0512/qiekj-android)
