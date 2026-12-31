<div align="center">
  <img src="docs/screenshots/app-icon.jpg" width="96" height="96" alt="福外口袋图标" style="border-radius: 22px;">
  <h1>福外口袋 · FUIST Pocket</h1>
  <p>为福州外语外贸学院同学打造的第三方校园生活与学习助手（Android）</p>
  <p>
    <a href="https://github.com/Boryac/fuwai-pocket/releases"><img src="https://img.shields.io/badge/版本-v0.2.0--fuwai-2563EB?style=flat-square" alt="版本 v0.2.0-fuwai"></a>
    <img src="https://img.shields.io/badge/系统-Android%2012%2B-34A853?style=flat-square" alt="Android 12+">
    <a href="LICENSE"><img src="https://img.shields.io/badge/协议-MIT-6B7280?style=flat-square" alt="MIT 协议"></a>
  </p>
  <p>
    <a href="https://github.com/Boryac/fuwai-pocket/releases"><strong>📥 下载安装包（Releases）</strong></a> ·
    <a href="#界面预览">界面预览</a> ·
    <a href="#能帮你做什么">功能一览</a> ·
    <a href="#常见问题">常见问题</a> ·
    <a href="#开发者文档">开发者文档</a>
  </p>
</div>

> **免责声明**：本项目是独立开源的校园辅助工具，**并非**福州外语外贸学院、易校园（校付宝）、小依洗衣、胖乖生活或任何服务商的官方应用。涉及缴费、充值、选课、借还书及正式审批等业务，请以学校和对应平台官方渠道为准。

---

## 下载与使用（三步上手）

1. 前往 [GitHub Releases](https://github.com/Boryac/fuwai-pocket/releases) 下载最新的 `fuwai-pocket-0.2.0-debug.apk`（支持 **Android 12 及以上 · arm64-v8a** 手机）。
2. 在手机上安装打开，先阅读并确认首次使用说明即可进入。**无需登录**就能直接浏览公开校园公告、查询图书馆馆藏、查公交与火车余票。
3. 需要同步校园信息时，在「我的」按需登录校园账号；「工具」里可一键直达易校园、小依洗衣、胖乖生活及快递等常用服务。

> 当前 Releases 提供的是 **测试版（Debug）安装包**，尚未配置正式 Release 签名与自动更新，适合体验与反馈，请勿在不可信网络中输入个人密码。

---

## 界面预览

<p align="center">
  <img src="docs/screenshots/home-light.png" width="220" alt="首页（浅色）">
  <img src="docs/screenshots/home-dark.png" width="220" alt="首页（深色）">
  <img src="docs/screenshots/tools.png" width="220" alt="工具页">
  <img src="docs/screenshots/library-catalog.png" width="220" alt="图书馆馆藏检索">
</p>

<p align="center">
  <img src="docs/screenshots/me-light.png" width="220" alt="我的（个人主页）">
  <img src="docs/screenshots/yixiaoyuan.png" width="220" alt="易校园·校园卡">
  <img src="docs/screenshots/xiaoyi.png" width="220" alt="小依洗衣">
</p>

*以上截图均来自 Android 模拟器实机运行，未包含任何真实个人账号信息。*

---

## 能帮你做什么

| 场景 | 可以直接用什么 | 说明 |
| --- | --- | --- |
| 📰 **校园公告** | 全校通知、福外要闻、教务公告、学工公告 | 支持列表浏览与原文查看，无需登录 |
| 📚 **图书馆查书** | 馆藏搜索、书目详情、索书号查看 | 公开检索已实测可用；个人借阅需登录后查看 |
| 📅 **课表与考试** | 本地课表、学期周次、倒计时、桌面小组件与提醒 | 适配福外 11 节作息；不展示假数据，未同步显示 `—` |
| 🧺 **宿舍与生活** | 易校园（校付宝）、小依洗衣、胖乖生活、取快递 | 常用服务一键直达，下单与支付在官方端完成 |
| 🚌 **出行查询** | 福州公交、线路与站点搜索、铁路 12306 余票 | 仅做信息查询，购票请前往官方渠道 |
| 🧭 **校园指南** | 校历、校园门户、VPN、长乐/滨海校区出行入口 | 汇总学校公开资料与常用官方入口 |
| 🎨 **视觉体验** | 浅色 / 深色主题、液态玻璃导航栏、大字体适配 | 支持「减少透明度」无障碍选项，小屏与高字号清晰可读 |

---

## 隐私与安全承诺

- **密码不经过任何第三方服务器**：应用直连学校及对应服务官方接口，不自建中转服务器。
- **本机加密保存**：账号凭据与会话使用 Android Keystore 加密存储，并关闭系统云端备份（`allowBackup=false`）。
- **拒绝明文 HTTP 提交密码**：由于当前部分教务入口仅支持明文 HTTP，正式策略默认阻止通过 HTTP 直接提交密码或票据，优先引导你使用学校 [HTTPS 统一认证](https://portal.fzfu.edu.cn/cas/login) 或 [官方 VPN](https://vpn.fzfu.edu.cn/)。
- **无多余权限**：已移除与福外实际场景无关的蓝牙、精确定位等权限（原上游趣智热水、电费、闪开充电等模块已停用）。

---

## 常见问题

**Q：这是学校官方 App 吗？**  
不是。「福外口袋」是基于开源项目二次开发的第三方学生工具，与学校及第三方平台无隶属关系。

**Q：为什么部分教务直连功能提示需要通过浏览器或官方门户？**  
学校部分教务入口目前仍在使用明文 HTTP，出于保护大家账号密码安全的考虑，应用主动拦截了不安全的明文登录，引导走学校 HTTPS 统一认证门户。

**Q：需要手机登录才能用吗？**  
不需要。公告、图书馆查书、公交、12306 余票和校园指南都可以直接打开使用；校园卡、小依洗衣、胖乖生活等服务在各自官方通道中独立授权。

**Q：遇到问题或想提建议怎么办？**  
欢迎在本仓库 [Issues](https://github.com/Boryac/fuwai-pocket/issues) 反馈，附带手机型号、Android 版本与**打码后的截图**即可，**切勿在公开 Issue 中发送学号、密码或验证码**。

---

## 开发者文档

> 以下内容面向想自行编译、二次开发或核查代码实现的开发者。

### 技术栈与构建环境

| 项目 | 版本 / 要求 |
| --- | --- |
| 语言与 UI | Kotlin `2.4.21` · Jetpack Compose · Material 3 · [Glasmio](https://github.com/NEORUAA/Glasmio)（液态玻璃） |
| 架构与依赖 | Hilt · Coroutines · OkHttp · Room · DataStore · KSP `2.3.16` |
| Gradle / AGP | Gradle Wrapper `9.6.0` · Android Gradle Plugin `9.4.1` |
| JDK / Android SDK | JDK `21` · `compileSdk 37`（minor API 2）· `targetSdk 36` · `minSdk 31` · `arm64-v8a` |

依赖版本集中在 [`gradle/libs.versions.toml`](gradle/libs.versions.toml)，Gradle Wrapper 见 [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties)。

### Windows 本地构建

安装 JDK 21 与对应 Android SDK（生成本地 `local.properties` 指向 SDK 路径，切勿提交本地路径或签名文件），在仓库根目录执行：

```powershell
# 构建 Debug APK
.\gradlew.bat :app:assembleDebug

# 运行单元测试
.\gradlew.bat :app:testDebugUnitTest

# 静态检查
.\gradlew.bat :app:lintDebug
```

- 单元测试报告：`app/build/test-results/testDebugUnitTest/`
- Debug APK 产物：`app/build/outputs/apk/debug/app-debug.apk`
- 正式 Release 构建需自行在本地准备签名 keystore 与根目录 `keystore.properties`，切勿提交签名材料。

### 工程结构

单模块 `:app`，`applicationId = "cn.edu.fzfu.pocket"`（保留历史 Kotlin namespace `com.japt.pocket.v2` 以兼容既有工程与架构测试）：

```text
app/src/main/java/com/japt/pocket/v2/
├── core/       # 校园配置、网络安全、设计系统（Liquid Glass）与共享导航
├── domain/     # 业务模型与规则（11 节作息、小依/易校园模型等）
├── data/       # 公开/受保护接口适配、仓库与加密持久化
├── feature/    # Compose 页面与 ViewModel
├── plugins/    # 进程内微内核业务插件
├── di/         # Hilt 依赖装配
└── widgets/    # 桌面小组件与系统提醒
```

依赖约束详见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)。

### 已停用的原校模块

为避免混淆与无效请求，以下原上游（吉职）模块已关闭或隐藏：完美校园电费、闪开充电、趣智蓝牙热水、旧后勤（报修/失物/二手）、校园聊天、原生请假/BPM 审批及志愿服务。

### 验证状态与已知边界

详细记录见 [`docs/FUIST_020_CHECKS.md`](docs/FUIST_020_CHECKS.md)、[`docs/FUIST_ACCEPTANCE.md`](docs/FUIST_ACCEPTANCE.md) 与 [`docs/FUIST_UPSTREAM.md`](docs/FUIST_UPSTREAM.md)：

- **2026-12-28 单元测试（0.2.0-fuwai）**：204 套件 / 1459 项，1454 通过，5 项原校跳过，0 失败 / 0 错误。
- **HTTP 安全与 UI 回归**：新增 `HttpCleartextSecurityTest` 自动化拦截测试；在正常宽度、320dp 紧凑屏、1.5x/2.0x 大字体、深浅主题与滚动状态栏保护下均完成模拟器实拍复核。
- **待真机/外部核验**：正方教务受保护入口 HTTPS 化与完整免密跳转、部分个人借阅明细、支付/选课/设备启停等真实写入业务、正式 Release 签名及依赖离线缓存。

---

## 开源致谢与许可证

本项目基于 [xyg-xjzzqy/japt-pocket](https://github.com/xyg-xjzzqy/japt-pocket)（MIT）进行福外适配，完整保留原始版权及许可，详见 [`LICENSE`](LICENSE)。

感谢以下上游与参考项目：

- **上游基线**：[xyg-xjzzqy/japt-pocket](https://github.com/xyg-xjzzqy/japt-pocket)（MIT）
- **小依洗衣协议参考**：[Yun1uo-07/Mju-tool](https://github.com/Yun1uo-07/Mju-tool)（MIT）
- **液态玻璃组件**：[NEORUAA/Glasmio](https://github.com/NEORUAA/Glasmio)（Apache-2.0）
- **核心开源组件**：[Kotlin](https://github.com/JetBrains/kotlin)、[Android Jetpack](https://developer.android.com/jetpack)、[Dagger Hilt](https://github.com/google/dagger)、[OkHttp](https://github.com/square/okhttp)、[MaterialKolor](https://github.com/jordond/MaterialKolor)、[ZXing](https://github.com/zxing/zxing)
- **其他协议参考**：[Andtun02/school-charge-open](https://github.com/Andtun02/school-charge-open)、[zuwei522/perfect-campus_electricity-alert](https://github.com/zuwei522/perfect-campus_electricity-alert)、[yehu-imei/linyu](https://github.com/yehu-imei/linyu)、[jasonmumiao/EndlessPower](https://github.com/jasonmumiao/EndlessPower)、[Lumorian/chelaile-open](https://github.com/Lumorian/chelaile-open)

外部服务、商标、数据及资源的使用条件与本仓库代码许可证相互独立。  
**License**: MIT License · Copyright (c) 2026 xyg-xjzzqy & FUIST Pocket contributors.
