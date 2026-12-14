# 公开昵称样式和会员昵称快照

用户站首屏使用公开昵称样式。保留原会员客户端的全量接口，不恢复逐用户查询或 v1 协议。

## 协议及缓存

- `GET /api/v3/membership/nickname-styles` 允许匿名，显式 Bearer 需 profile.read。仅返回有颜色、加粗或下划线实际生效的条目，不返回样式为空、全部关闭、配置异常或重复绑定的会员。参数、版本确认及条目字段与下述接口一致，但按公开内容单独计算版本。网站 SSR 无凭据共享公开样式，首屏只需附带页面涉及的公开昵称样式。客户端有效期最长 5 分钟。
- Rhythm `GET /api/v3/membership/styles` 保留既有 profile.read/Bearer；首次无参数返回 `version / unchanged=false / maxAgeMs / list`，后续 `?version=<64位小写SHA-256>`，相同版本返回 `unchanged=true`，不返回list。旧 userIds 参数返回 422，客户端有效期最长 30 秒。
- 原登录接口的 list 为当前有效账号/有效会员，稳定按ID排序；每项 `{userId,configJson}`。configJson是**仅bold/underline/color**的规范化JSON字符串，不是裸数据库configJson，不含自动签到、档位、费用、到期等其他权益。坏配置/不确定到期/重复绑定为null（未知），不拖垮其他人；合法无样式为"{}"。不能据空样式或名单外ID断言非会员。
- 版本对展示内容计算SHA-256，不依赖会员人数、服务重启计数或单一updatedAt。人数不变的改色/替换同样改变版本；不影响公开展示的其他字段修改可能不改变版本，这是预期。
- 两个接口共用一次查询结果，按最近自然到期时间和一小时上限在下一次读取时重建。整份快照重建时若发生变更或跨过到期时间，只重试一次。两个接口的 maxAgeMs 都受本次剩余时间约束，版本未变也要更新有效期。
- 开通、修改配置、停用或调整档位时走 MembershipCache 的写入或清除逻辑。后台更新账号状态或永久停用在事务结束后失效。MembershipQueryService 的只读预热、清除自然到期的单人缓存均不重置全站快照。变更通知只在当前进程生效，其他节点或直接改库最迟在一小时后的下一次查询时重新读取。
- HTTP 响应保持 no-store。网站只对公开展示字段做应用内共享缓存。原登录接口仍逐次验证有效账号，不共享其结果给游客。
- 读取候选含重复关联最多10000行；SQL同语句先约束配置/档位原始输入总预算2MB，再受控投影，输出也限2MB，超出503，不能成功截断。不新增表、迁移、写API或匿名豁免。

## 原登录接口历史记录（2026-11-06）

website_v3：`src/api/v3-membership-styles.ts`（完整/条件响应解码）、`src/composables/useVipNickname.ts`（共享快照/可见校验/身份清理）、三个`tools/v3-membership-style*-test.mjs`及`tools/helpers/membership-style-fixture.mjs`；README/AGENTS/迁移记录同步。

Rhythm：`ApiV3MembershipStyleProcessor.java`、`ApiV3MembershipStyleQueryService.java`、`util/MembershipStyleCache.java`、`cache/MembershipCache.java`、`MembershipMgmtService.java`；`ApiV3MembershipStyleTest.java`/专项runner及API/AGENTS/本记录同步。PC/mobile皮肤不改；旧全量接口不改。

### 原登录接口验证与限制

- website类型、客户端及SSR完整构建通过；完整v3专项105脚本通过。专项覆盖500昵称共享一份名单、缺省ID无额外读取、null未知、同版本确认/同人数改色、租期清CSS、屏外无轮询、身份/失效迟到、退避、HMR/退出清计时器。
- Rhythm使用Java25隔离javac + 实际Dispatcher/Auth/SQL/DTO、SQLite夹具：新快照7组通过，原会员读取7组回归通过。实际MembershipCache本地缓存put/remove的失效及相同内容不失效已运行；候选/输入预算与DB错误已覆盖。没有执行Maven或改真实数据。
- 浏览器使用实际Vue昵称组件/API/helper + 本机HTTP夹具（2秒lease用于缩短等待）：150用户/2会员只下载一份，未变化仅版本确认，同人数改色后第二次下载并显示新色。截图 `/tmp/fp-membership-snapshot-browser.png`。这是浏览器协议/组件验证，不冒称运行了新Java或真实MySQL链路。
- 鉴权/非法参数已过实际中间件隔离测试；不新增匿名路由、viewSkips、Cookie/apiKey回退、静态CDN资产、上传/下载路径、模板或JS生成产物。真实BeforeRequest黑名单/首访验证码/解封、真实MySQL/多节点及PC/移动设备仍需按下述步骤人工验收，不默认通过。

## 当前验证与人工验收

使用 Java 25 运行 `node tools/api-v3-membership-style-test.mjs`。该测试覆盖实际路由、Bearer 权限、SQLite 查询、字段投影、版本、到期和缓存失效。匿名阅读校验仅验证调用和拒绝传递，未模拟线上人机验证。

1. 先在 IDEA 重新编译并重启 Rhythm，再更新用户站。在电脑和手机用游客打开首页或文章，核对首屏样式并确认匿名文章没有显示作者样式。
2. 首次访问公开接口应返回有效样式。带上次 version 重读，未变时应省略 list 并返回新的剩余时间。无凭据读取原登录接口仍需登录。
3. 在隔离账号上改色、开通、调整档位或停用，重新校验公开版本并核对显示。等待自然到期，核对无需再写数据即可移除样式。未变更时普通用户读取不应反复重建全站快照。
4. 核对异常配置、请求失败与恢复，以及真实匿名阅读验证、登录切换和多节点更新。验证挑战须人工完成。未测试真实环境前保留人工验收状态。
