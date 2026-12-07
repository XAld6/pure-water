# 纯净饮水 Android v2.0.0

非官方 Android 客户端，仅供个人学习使用。**本仓库只保留 Android 端，iOS 工程已停止维护并移除。**

## 快速开始

```sh
# 环境：JDK 17、Android SDK 36、Gradle 8.11.1（wrapper 自带）、AGP 8.10.1
bash ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Windows PowerShell 可用 `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。

产物：

| 类型 | 路径 | 说明 |
| --- | --- | --- |
| Debug | `app/build/outputs/apk/debug/app-debug.apk` | applicationId 带 `.debug` 后缀，可与正式包共存 |
| Release | `app/build/outputs/apk/release/app-release.apk` | 已混淆 + 资源压缩 + 签名 |

最低支持 Android 7.0（API 24），targetSdk 36。

## 签名

Release 签名读取仓库根目录的 `keystore.properties`（不存在时回落到环境变量，再没有则退回 debug 签名，保证构建不会因缺密钥而失败）：

```properties
storeFile=pure-water-release.jks
storePassword=...
keyAlias=purewater
keyPassword=...
```

仓库**不包含任何签名密钥**（`keystore.properties` 与 `*.jks` 均被 `.gitignore` 排除）。自己打包 release 前先本地生成一份：

```sh
keytool -genkeypair -v -keystore my-release.jks -storetype PKCS12 \
  -keyalg RSA -keysize 2048 -validity 10000 -alias mykey
```

`keystore.properties` 与 `*.jks` 已加入 `.gitignore`，不会被误提交。

## 接水中断时怎么办

- 启动设备前先保存本地会话。如果启动请求超时、取消或未取得订单号，不会把它记作已停水。请在设备旁或官方客户端核对；「解除提醒」只清理本地记录，不控制设备。
- 只有 App 已记录停水状态、取得订单号，且确认还未提交结算时，才提供「补结算」。结算请求结果未知，或升级前留下的会话没有提交记录时，请先到官方客户端核对。已取得账单编号时可以继续读取详情，不会再次提交；查到最近订单也不代表该订单已经支付。
- 免密支付授权按账号记录。升级后不会沿用旧版的全局开关；如有需要，请在当前账号重新确认。关闭开关不会解除已在支付平台开通的协议。
- 如果订单写盘失败，应用会提示失败并在本次运行内保留待写记录。退出应用可能丢失尚未落盘的记录，可在存储恢复后同步服务端订单。

## v2.0.0 相比 v1.9.0 改了什么

### 资金与合规（原来是「静默扣款」）
- **先享后付（小额免密）改为显式授权**：默认关闭。用户必须在接水确认面板或设置页主动打开，App 才会调用 `payChannelRoute/addUserAfterPayChannel`。原版每次接水都静默申请。
- **积分抵扣可关闭**：下单不再硬编码携带 `promotionType=8`，由用户开关决定。
- **位置风控不再伪装**：`phoneBrand` / `User-Agent` 等指纹项集中到 `ApiConfig` 并注明「这是未验证的服务端要求，不是安全措施」；不申请定位权限、不上传经纬度。

### 接水可靠性（原来会「锁死」）
- **接水会话持久化**：`PourSession` 记录 `orderNo` / `skuId` / `startedAt` / 阶段。App 被杀、切后台后重启可以：
  - 会话仍新鲜（15 分钟内）→ 自动恢复轮询；
  - 已停水且确认未提交过结算 → 可手动补结算；
  - 结算状态未知 → 只读同步最近订单，再到官方客户端核对支付状态。
  原版只存了一个设备名，中断后既无法补结算，又会硬锁「开始接水」按钮。
- **结束判定不再依赖未验证的 `identify`**：识别码缺失或不是订单号时走弱证据路径（连续 3 次非运行即结算），**绝不首轮判失败**；终态码交替时用连续次数兜底，不再活锁到 600 秒超时。结算始终使用本地订单号，弱证据不会导致错单。
- **过期会话不再阻塞**：超过 15 分钟的会话仍可核对，但不挡新接水。过期不等于停水。

### 数据健壮性（原来会「历史消失」）
- **订单存储逐行容错**：坏行只丢自己；没有订单号的行才丢弃；时间解析失败改为标记 `timeUnknown` 并保留在「全部」范围。解析永不抛异常。
- **同步保留本机详情**：同一订单保留本机已知的原价、抵扣和时长，并从服务端补上缺失的实付金额和时间。
- **同步不再静默丢弃**：返回 `SyncReport(新增 / 跳过 / 时间未知)`，并在 UI 上说明。
- **旧版本数据迁移**：登录 scope 迁移别名、扫码设备、默认设备；scope 加每设备随机盐。

### 体验
- 接水面板用「阶段清单 + 转圈」替换伪造的进度条；「机旁确认」有 90 秒自动继续说明。
- 下拉刷新、空态与错误态区分、设备「使用中」标记、扫码设备可删除、余额显示「更新于 HH:mm」。
- 订单明细支持复制订单号、展示原价/抵扣/时长与「时间未知」标记。
- 主题新增深水渐变，修复浅底白字对比度；按钮文字按强调色亮度自动选黑/白。
- 登录页支持粘贴短信原文自动提取数字，填满 6 位自动提交。

### 工程化
- 恢复腾讯云 / 阿里云 Gradle 镜像（国内网络首轮解析不再超时）。
- 显式声明 OkHttp 4.12.0，补上 Android 端遗漏的 `+` 表单编码修正（iOS 早已修）。
- Lint 基线 + `abortOnError`；JVM 单元测试覆盖接水状态判定、异常结算恢复、订单容错写入、账号授权和消费统计。
- 删除死代码：`LiquidGlassSegment`、`WaveGradientBar`、`userInfo` 接口、`AppError.readResolve`。

## 已知限制

- `identify` 字段语义未经真机验证（可能是订单号、设备号或 IMEI，也可能不返回）。当前实现对三种情况都做了兜底，但弱证据路径的真实表现需要实机确认。
- 协议基于对官方客户端的抓包推断，平台改版后可能失效。

## 目录

```
app/src/main/java/com/water/pure/
├── data/          # 网络、存储、接水状态机、统计（纯函数部分可单测）
├── ui/            # ViewModel、屏幕、组件、主题
└── MainActivity.kt
app/src/test/       # JVM 单元测试
```

社区来源信息保留供维护者核查：[qiekj](https://github.com/3ryng1um/qiekj) · [qiekj-android](https://github.com/wzs0512/qiekj-android)
