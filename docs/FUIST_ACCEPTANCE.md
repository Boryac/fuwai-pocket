# 福外口袋（FUIST）最终验收交接报告（Round 6 收敛完成）

- **分支与基线**：`main`（未推送、未公开、未覆盖用户未提交变更，无真实账号密码/验证码）。
- **包名与版本**：`cn.edu.fzfu.pocket` · `0.1.0-fuwai`（versionCode `1`）· App 名「福外口袋」。
- **最新构建产物**：
  - APK：`app/build/outputs/apk/debug/app-debug.apk`
  - 文件大小：`112,231,364` bytes
  - 修改时间：`2026-12-28T02:23:25.4265250+08:00`
  - **SHA-256**：`ECC1C087596AD488CF67A7E8265F0B5851AE04463EB9770D2C888469E2262882`
- **统一单测 XML（6 套，`app/build/test-results/testDebugUnitTest/*.xml`，`2026-12-27T18:23:31Z–35Z`）**：
  - `ArchitectureDependencyTest`：12/12
  - `CampusMiniAppsProtocolsTest`：10/10
  - `FuistAdaptersTest`：7/7
  - `HttpCleartextSecurityTest`：6/6（Round 6 新增，零真实网络/凭据 fail-closed 断言）
  - `StatusBarCapsuleProtocolTest`：3/3
  - `WidgetSnapshotTest`：14/14
  - **合计：52/52 通过，0 失败，0 错误，0 跳过。**

## Round 6 已闭环项
1. **状态栏极性统一上提至路由层**：`AppNavHost.kt` 通过 `LaunchedEffect(isMeCoverVisible, isDarkTheme, hostView)` 统一管理状态栏图标极性（`Me` 蓝色封面顶栏为白字 `false`，其余路由严格遵循 `!isDarkTheme`），移除 `MeScreen.kt` 内部 `DisposableEffect`；实拍确认 `Me → Tools → Home` 切换即时准确、无白字浅底残留。
2. **「我的」页去重复、图标高对比与大字体自适应**：
   - `AccountIconBadge` 恢复浅色模式清晰对比度（`primary` / `onSurfaceVariant`）。
   - 全页仅保留一个主蓝底「去登录」CTA（`LoginPromptCard`）；`账号与身份` 行改为带状态短标签与右侧箭头的紧凑可点击行。
   - `StatusPill` 移至副标题行，`1.5x` 字体下「统一身份认证」完整显示无截断。
3. **「工具」页「易校园」副标题去歧义**：更新为「一卡通与校园服务」，无尾部省略号。
4. **免责声明滚动留白与提示**：内层滚动容器底部留白增至 `28.dp` 并在下方增加「可上下滑动查看全部条款」提示；实拍确认滑到底部（第 3、4 条）留白充足。
5. **HTTP 明文安全自动化测试**：新增 `HttpCleartextSecurityTest.kt`（6 项纯本地 JVM 测试），证明 `ZfAuthClient.loginNative()`、`fetchCaptchaImage()`、`loginWithServiceTicket()` 与 `ZfClient.requireHttpsZfUrl()` 对非 HTTPS 地址严格 fail-closed、零网络发包。

## Round 6 实拍核验表（`r6_shots/`，全部 `uiautomator` 断言 `MATCH=True`）

| 截图 | 实际页面断言 | 主题 | 分辨率 / 密度 | `font_scale` | 字节数 | 核验结论 |
| --- | --- | --- | --- | --- | --- | --- |
| `01_disclaimer.png` | `MATCH=True` (`可上下滑动`) | light | `1080x2400` / `420dpi` | `1.0` | 333,381 | F-08 无通知弹窗遮挡，滚动提示清晰 |
| `01b_disclaimer_scrolled.png` | `MATCH=True` (`欢迎使用福外口袋`) | light | `1080x2400` / `420dpi` | `1.0` | 337,710 | 实滑到底部显示第 3/4 条，底部留白充足 |
| `05_me.png` | `MATCH=True` (`统一身份认证`) | light | `1080x2400` / `420dpi` | `1.0` | 351,586 | 白字状态栏清晰、单一主 CTA、账户图标高对比 |
| `05b_me_font15.png` | `MATCH=True` (`统一身份认证`) | light | `1080x2400` / `420dpi` | `1.5` | 344,823 | `统一身份认证` 与底栏 4 标签零截断 |
| `04_tools_from_me.png` | `MATCH=True` (`一卡通与校园服务`) | light | `1080x2400` / `420dpi` | `1.0` | 173,863 | 从 `Me` 切回状态栏**立即恢复深字**，副标题无省略号 |
| `02_home_from_tools.png` | `MATCH=True` (`校园概览`) | light | `1080x2400` / `420dpi` | `1.0` | 162,489 | 深字状态栏，无假 `0 节`，无重复登录卡 |
| `12_dark_home.png` | `MATCH=True` (`校园概览`) | **dark (App 内切换)** | `1080x2400` / `420dpi` | `1.0` | 156,988 | 真深色模式，白字状态栏清晰 |

抓图后已恢复 `wm size reset`、`wm density reset`、`font_scale 1.0`、`night no`、App 主题「浅色」，并正常关闭模拟器。

## 待人工真机验证的真实外部接口（保持诚实标注）
1. 受保护校园接口端到端链路（需用户真机输入真实账号与手动完成滑块验证）：`portal.fzfu.edu.cn/cas` 登录、门户个人信息与待办、教务课表/成绩/考试/空教室、图书馆借阅。
2. `SchoolConfig.WEBVPN_BASE` 实际 HTTPS 登录路径与 SSO 跳转验证。
3. `SchoolConfig.EMPLOYMENT_URL`（`jyb.fzfu.edu.cn`）HTTPS 支持情况（当前未列入 `network_security_config.xml` 明文白名单，默认被系统阻断）。
4. 第三方官方 App/微信跳转体验：易校园（校付宝）、小依洗衣、胖乖生活、菜鸟/驿站取件。

## Round 7 单点回归验证（`LoginPromptCard` 纵向自适应布局）
- **APK**：`app/build/outputs/apk/debug/app-debug.apk` | `112,231,364` bytes | `2026-12-28T02:34:50.1028194+08:00`
- **SHA-256**：`DFC48ECDA77FB2CC7B68E052AF27962E5ECBE3DCDECBAB2C9D258BE75D206562`
- **统一单测 XML（6 套，52/52 通过，0 失败，0 错误，0 跳过，`2026-12-27T18:34:58Z–35:02Z`）**：
  - `ArchitectureDependencyTest` 12/12 · `CampusMiniAppsProtocolsTest` 10/10 · `FuistAdaptersTest` 7/7 · `HttpCleartextSecurityTest` 6/6 · `StatusBarCapsuleProtocolTest` 3/3 · `WidgetSnapshotTest` 14/14
- **实拍核验（`r7_shots/`，4/4 `MATCH=True`）**：

| 截图 | 实际页面断言 | 分辨率 / 密度 | `font_scale` | 字节数 | 核验结论 |
| --- | --- | --- | --- | --- | --- |
| `05_me_font15.png` | `MATCH=True` (`登录校园账号`) | `1080x2400` / `420dpi` | `1.5` | 331,226 | 纵向堆叠 + 全宽 `去登录` 按钮，无截断 |
| `05b_me_font20.png` | `MATCH=True` (`登录校园账号`) | `1080x2400` / `420dpi` | `2.0` | 351,698 | 2.0x 极限字号下 `登录校园账号 / 门户与教务 / 去登录` 完整清晰 |
| `05c_me_compact320_font15.png` | `MATCH=True` (`登录校园账号`) | `720x1600` / `360dpi` (~320dp) | `1.5` | 233,781 | 首屏无溢出；2 列服务卡在 320dp+1.5x 下存在预期省略（`学业与...`），登录卡需下划可见 |
| `05d_me_scrolled_bottom.png` | `MATCH=True` (`账号与身份`) | `1080x2400` / `420dpi` | `1.5` | 244,118 | 账户区全部 3 行完整滚出浮栏上方、图标清晰可点击 |

抓图后已恢复 `wm size reset`、`wm density reset`、`font_scale 1.0` 并正常关闭模拟器。真实校园登录接口仍保持「未验证」标注。

## Round 8 最终回归验证（`CampusServicesSection` 与账户行自适应降级）
- **APK**：`app/build/outputs/apk/debug/app-debug.apk` | `112,231,364` bytes | `2026-12-28T02:40:32.8401996+08:00`
- **SHA-256**：`795D2E0D287A68EB378CF71BD94DCDBFB23F882AB5842AF79F8030D0F1F23B8D`
- **统一单测 XML（6 套，52/52 通过，0 失败，0 错误，0 跳过，`2026-12-27T18:40:39Z–43Z`）**：
  - `ArchitectureDependencyTest` 12/12 · `CampusMiniAppsProtocolsTest` 10/10 · `FuistAdaptersTest` 7/7 · `HttpCleartextSecurityTest` 6/6 · `StatusBarCapsuleProtocolTest` 3/3 · `WidgetSnapshotTest` 14/14
- **实拍核验（`r8_shots/`，7 张全目视通过）**：

| 截图 | 实际页面 / 断言 | 分辨率 / 密度 | `font_scale` | 字节数 | 核验结论 |
| --- | --- | --- | --- | --- | --- |
| `01_me_normal_10_top.png` | `MATCH=True` (`校园服务`) | `1080x2400` / `420dpi` | `1.0` | 314,876 | 保持 2 列 `校园服务`；`去登录` `clickable=true` `[106,1545][974,1671]` |
| `01b_me_normal_10_bottom.png` | `MATCH=True` (`账号与身份`) | `1080x2400` / `420dpi` | `1.0` | 228,468 | 3 行账户区完整滚出浮栏上方 |
| `02_me_320_15_top.png` | `MATCH=True` (`校园服务`) | `720x1600` / `360dpi` (~320dp) | `1.5` | 227,124 | 降级为单列 `ServiceListRow`，无省略号 |
| `02b_me_320_15_bottom.png` | `MATCH=True` (`账号与身份`) | `720x1600` / `360dpi` (~320dp) | `1.5` | 139,698 | 3 行账户纵向堆叠无截断，完整避开底栏 |
| `03_me_320_20_top.png` | `MATCH=True` (`校园服务`) | `720x1600` / `360dpi` (~320dp) | `2.0` | 222,456 | 极限 `320dp × 2.0x` 下单列无省略号 |
| `03b_me_320_20_mid.png` | `MATCH=True` (`登录校园账号`) | `720x1600` / `360dpi` (~320dp) | `2.0` | 146,513 | `去登录` `clickable=true` `[90,640][630,773]`，无截断 |
| `03c_me_320_20_bottom.png` | 已滑到底部（标题滚出视口上方） | `720x1600` / `360dpi` (~320dp) | `2.0` | 126,396 | `正方教务系统` 与 `易校园` 完整可见、底部留白充足 |

> **轻微备注（非阻塞）**：在「我的」页大幅下滑离开蓝色封面后，按路由固定的浅色（白字）状态栏图标位于浅灰背景上（`01b`/`02b`/`03c`），后续如需极致体验可改为随滚动偏移切换极性。

抓图后已恢复 `wm size reset`、`wm density reset`、`font_scale 1.0` 并正常关闭模拟器。所有受保护真实外部接口继续保持「未验证」声明。

## Round 9 单点收尾验证（`MeScreen` 滚动状态栏极性 + 纯色保护层）
- **APK**：`app/build/outputs/apk/debug/app-debug.apk` | `112,231,364` bytes | `2026-12-28T02:46:54.9433139+08:00`
- **SHA-256**：`5564CD7174D2504A9FACE0BB9E8627B830382F74EC470393248F109DD33326A6`
- **统一单测 XML（6 套，52/52 通过，0 失败，0 错误，0 跳过，`2026-12-27T18:47:01Z–05Z`）**：
  - `ArchitectureDependencyTest` 12/12 · `CampusMiniAppsProtocolsTest` 10/10 · `FuistAdaptersTest` 7/7 · `HttpCleartextSecurityTest` 6/6 · `StatusBarCapsuleProtocolTest` 3/3 · `WidgetSnapshotTest` 14/14
- **实拍核验（`r9_shots/`，7/7 `MATCH=True`）**：

| 截图 | 实际页面 / 断言 | 主题 | 分辨率 / 密度 | `font_scale` | 字节数 | 核验结论 |
| --- | --- | --- | --- | --- | --- | --- |
| `01_me_light_top.png` | `MATCH=True` (`校园同学`) | light | `1080x2400` / `420dpi` | `1.0` | 315,183 | 蓝底白字状态栏清晰 |
| `01b_me_light_bottom.png` | `MATCH=True` (`易校园`) | light | `1080x2400` / `420dpi` | `1.0` | 213,159 | **深字状态栏 + 纯色保护层，无滚动文字穿透** |
| `02_me_320_20_bottom.png` | `MATCH=True` (`易校园`) | light | `720x1600` / `360dpi` (~320dp) | `2.0` | 124,051 | **深字状态栏 + 纯色保护层**，账户行完整无截断 |
| `03_me_dark_top.png` | `MATCH=True` (`校园同学`) | dark (App 内) | `1080x2400` / `420dpi` | `1.0` | 324,670 | 深色蓝底白字状态栏清晰 |
| `03b_me_dark_bottom.png` | `MATCH=True` (`易校园`) | dark (App 内) | `1080x2400` / `420dpi` | `1.0` | 209,881 | **深底白字状态栏 + 深色纯色保护层，无文字穿透** |
| `04_tools_after_me.png` | `MATCH=True` (`一卡通与校园服务`) | light | `1080x2400` / `420dpi` | `1.0` | 174,172 | `Me → Tools` 状态栏即时深字 |
| `05_home_after_tools.png` | `MATCH=True` (`校园概览`) | light | `1080x2400` / `420dpi` | `1.0` | 162,424 | `Tools → Home` 状态栏即时深字 |

抓图后已恢复 `wm size reset`、`wm density reset`、`font_scale 1.0`、App 主题「浅色」并正常关闭模拟器。所有受保护真实外部接口继续保持「未验证」声明。
