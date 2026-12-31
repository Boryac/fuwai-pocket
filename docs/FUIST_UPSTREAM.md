# 福外口袋 · 上游公开来源与协议核查

**记录日期：2026-12-28（北京时间，Wave 5–9）**。仅记录直接公开查询、静态源定位、现有源码/离线测试或模拟器实际入口证据。公开接口可访问不等于得到第三方合作授权，也不能证明认证、支付或写入接口可用。本轮未复制外部项目源码、添加依赖或执行真实消费、设备控制、购票与业务办理。

## 1. 学校官网、公告、馆藏

| 来源 | 核验结果及采用方式 |
| --- | --- |
| [学校官网](https://www.fzfu.edu.cn/) | 公开入口；学校名称、长乐校区地址等展示信息 |
| [全校通知](https://www.fzfu.edu.cn/news/tzgg.htm) | HTTP 200，列表解析 7 项（当次抽样） |
| [福外要闻](https://www.fzfu.edu.cn/news/fwyw_.htm) | HTTP 200，列表 7 项；指向官方微信公众号文章，使用原网页 |
| [教务公告](https://www.fzfu.com/jwc/list.jsp?urltype=tree.TreeTempUrl&wbtreeid=1082) | HTTP 200，列表解析 20 项 |
| [学工公告](https://www.fzfu.com/xfzx/index/tzgg.htm) | HTTP 200，列表解析 10 项 |
| [公告示例](https://www.fzfu.edu.cn/info/1016/7306.htm) | HTTP 200，正文解析 17 个内容块；列表日期与正文日期缺失分别处理 |
| [就业网](https://jyb.fzfu.edu.cn/) | HTTPS 200；独立于博达公告 CMS，使用官方网页入口，不伪造原生列表 |
| [公开馆藏 OPAC](https://netlib.fzfu.com/opac/search.php) | 汇文系统；公开 Java 检索与馆藏详情模拟器已验证；个人借阅明细与统计是不同受保护接口，失败保留明确状态 |
| [官方校历](https://www.fzfu.com/jwc/info/1084/5556.htm) | 学校发布的公开校历入口；不自行补写缺失日期与周数 |
| [双校区出行指南](https://www.fzfu.edu.cn/bigdata/info/1052/5131.htm) | 学校 2026-06-27 发布的长乐、滨海校区交通指引；用于公交覆盖不足时的官方替代入口 |

公告抓取限定学校 HTTPS 域名，学校外的微信文章打开浏览器；列表缓存按来源版本隔离，网页响应最大 4 MiB。不宣称学校全站检索已接通。

## 2. 校园认证与教务

| 来源 | 适用面与限制 |
| --- | --- |
| [CAS 统一认证](https://portal.fzfu.edu.cn/cas/login) | HTTPS 认证入口；需要本人账号和相应验证 |
| [i福外个人中心](https://cas.fzfu.edu.cn/personal-center) | 只读门户接入；已核对部分响应结构，不保留个人字段值 |
| [办事大厅](https://cas.fzfu.edu.cn/office-hall)、[服务中心](https://cas.fzfu.edu.cn/serviceCenter)、[业务直通车](https://cas.fzfu.edu.cn/application-center) | Wave 6 当前角色的原生只读目录已实测：业务直通车 5 项、服务中心 7 项；保留官方网页回退，不宣称实际事务办理/审批通过 |
| [学校官方 VPN](https://vpn.fzfu.edu.cn/) | 公开根路径 302 至 `/portal/`，HTTPS 页面 HTTP 200；登录后跳转、具体教务接口需独立验收 |
| 正方教务（`jw.fzfu.edu.cn`） | 受保护请求存在 HTTP 降级情况；正式版禁止明文，Debug 仅显式选择兼容指定主机；完整安全登录和教务查询仍未宣称闭环 |

旧校专属认证、审批、后勤、聊天及支付供应商保持能力门禁。无受保护数据时明确提示登录、未接入或错误，不把失败标为零数据。测试与公开探测均不提供账号、凭据、会话或身份数据。

## 3. 交通公开查询

| 来源 | 真实证据与边界 |
| --- | --- |
| [车来了公开城市数据](https://web.chelaile.net.cn/cdatasource/citylist) | HTTP 200，福州 ID `047`，吉安 `258`，抚州 `394`；默认采用福州长乐校区参考位置，不请求设备定位权限 |
| 车来了线路数据（`https://web.chelaile.net.cn/api/bus/cityLineList`） | HTTP 200，福州返回 774 条线路，`**YGKJ…YGKJ##` 包装与既有解析器相符；当次列表未包含 611、613、620、636、642 路，故不得编造；应用提示供应商覆盖限制并提供学校出行指南 |
| [铁路 12306 公开查询](https://kyfw.12306.cn/otn/leftTicket/init?linktypeid=dc) | HTTPS 初始化 200，动态路径 `leftTicket/queryG`；当次公开匿名福州→厦门查询 200、214 条结果，每行 59 列；Wave 5 模拟器实时查询另一时点得到 212 趟，两者均为时点数据，并非固定数量 |
| [12306 正常预售期](https://help.12306.cn/cms/answer/h5/001531826595438842083440b580b2e0) | 正常预售 15 天（含当日），临时调整以官方公告为准；界面与查询验证采用相同范围 |

车来了并非学校公交部门，铁路只进行公众余票查询。交通请求使用隔离的只读 HTTPS GET 客户端，限制精确来源、三次同源重定向及 4 MiB 响应；不含账号授权、下单、支付或设备真实定位。既有第三方协议参数如 H5 来源标记未擅自替换，不作为运营方背书。

## 4. 校园生活与快递服务

| 服务来源 | 核验及接入方式 |
| --- | --- |
| [小依洗衣官网](https://www.qtx2015.com/) · [Android 官方应用链接](https://sj.qq.com/appdetail/com.sys.washmashine) | 官方包名 `com.sys.washmashine`；仅精确应用可见性/启动，微信与官方网页回退 |
| [易校园官方入口](https://h5.xiaofubao.com/app) · [Android 应用商店记录](https://app.mi.com/details?id=cn.com.yunma.school.app) | 官方包名 `cn.com.yunma.school.app`；精确应用启动，微信及官方网页回退；校园余额需授权 |
| 胖乖生活（现有 API `https://userapi.qiekj.com`；既有扫码测试域 `m.qiekj.com`、`em.qiekj.com`） | 保留现有适配与来源边界；测试域来自原工程离线夹具而非新认证实测。设备扫码不得导入登录迁移令牌，迁移使用显式一次性内存承接；未验证真实启停、扣款、订单 |
| 快递平台（拼多多、淘宝、京东、顺丰） | 独立账号和差异化能力标识；京东仅身份码，未实现列表不冒充空包裹。未执行真实登录、取件或数据查询 |

精确包名不等于学校在该平台的授权契约；具体服务须本人通过官方渠道确认。

## 5. 代码许可与回归证据

- 上游源码：[xyg-xjzzqy/japt-pocket](https://github.com/xyg-xjzzqy/japt-pocket)；MIT，原始版权为 Copyright (c) 2026 xyg-xjzzqy；根目录 `LICENSE` 原文保留。
- 本轮未导入新的开源依赖或复制第三方源码；沿用已有 Gradle 依赖、协议参考和 About 致谢，详见 [README](../README.md)。服务接口公开可达不等于获得商业使用、合作身份或资源再分发权限。正式发行仍需核查各第三方实际 LICENSE、通知及资源许可。
- Wave 5 JVM 统一测试 XML（北京时间 2026-12-28 04:39）：1418 项、1413 通过、0 失败、0 错误、5 跳过。
- Wave 6 JVM 统一测试 XML（北京时间 2026-12-28 04:53）：1432 项、1427 通过、0 失败、0 错误、5 跳过。
- Wave 7 一项架构测试失败；通过独立学业快照仓库封装数据库访问修复，未设置测试豁免。
- Wave 8 JVM 统一测试 XML（北京时间 2026-12-28）：201 套件、1443 项、1438 通过、0 失败、0 错误、5 跳过。Debug APK 110,830,252 B，05:04:15，SHA-256 `9BFAEF3856F38997AE31E704B345A20A2E78CEB6B872BD3C1F3A922DAB29BC4A`，MuMu 覆盖安装与 2950 ms 冷启动已验证。
- Wave 9 JVM 统一测试 XML（北京时间 2026-12-28）：201 套件、1443 项、1438 通过、0 失败、0 错误、5 跳过。Debug APK 112,466,556 B，05:10:55，SHA-256 `F0FBEBBB587DBEA36558CC3366DB639084D79930A9F17496B4849D0A21DAC8A7`，MuMu 覆盖安装与 1994 ms 冷启动已验证。
- 跳过的原校模块测试：`BpmLeaveFormAccountGateTest` 两项、`SwzxAppClientEnvelopeAndTransportTest` 三项。暂未启用旧接口；不把跳过计为通过。
- Wave 5–8 模拟器实际检查：公开 OPAC Java 检索、门户缓存第 18 周、学期校历、成绩归属保护、业务直通车 5 项与服务中心 7 项只读目录、福州公交默认城市和覆盖空态、12306 公众余票。工具及图书馆在 360dp 与 320dp × 2 倍字号下验证标签、筛选、滚动及导航可达；README 的两张公开页面截图来自 Wave 8。
- Wave 9 公告界面实际检查：360dp 标签完整，320dp × 2 倍字号下 13/13 项文字标签纵向滚动可达。恢复 1440×2560、字体比例 1.0。仅上述路径有实测证据，不等同于所有界面或全部业务端到端通过；受保护接口、交易、真实设备和正式签名包另行验收。
- 正式发布前置阻塞：缺正式签名配置；离线 Release 检查缺现有声明依赖 `sh.calvin.reorderable:reorderable-android:3.1.0` 缓存。不以 Debug 包充当 Release。
