# 项目约定专题索引

根目录 [AGENTS.md](../../AGENTS.md) 是所有编码 AI 的共同入口。以下专题是项目约定，不是可忽略的背景资料；开始任务先读 [维护问题与规避要求](maintenance.md)，实施前读 [开发、验证与交付](workflow.md) 和所有命中专题。跨模块任务同时读取相关文件，再沿“关联阅读”核对依赖边界；不可因为根文件精简而省略检查。

## 按任务读取

| 任务范围 | 必读专题 | 关键内容 |
| --- | --- | --- |
| 所有任务 | [维护问题与规避要求](maintenance.md) | 主动维护触发与完成标准、文档保密、历史冲突、局部验证教训、AI入口 |
| 调研、排错、方案说明、用户确认、生产协查 | [沟通与协查](communication.md) | 使用场景、完整结论、下一步、编号问题、生产 AI 只读提示词 |
| 代码实施、验证、交付、提交 | [开发、验证与交付](workflow.md) | 准入提醒、兼容、构建授权、测试、事务、提交消息 |
| Commit 审查、合并前检查、发布前复核 | [Commit 审查门禁](code-review.md) | 功能兼容、安全、隐私、防护链路、SQL 汇总、证据分级 |
| 环境、Java、数据库、Latke、原始请求、模板 | [环境与框架](environment-framework.md) | 当前8080、历史配置、严格提交、IoC、Cookie、原始字节 |
| Rhythm 与 website_v3 联调、V3 前端、跨仓库检查 | [website_v3 联调](website-v3-integration.md)、[验证码流程工作单](../api-v3-captcha-flow-work.md) | 前端修改前 pull、同意后 PR、两仓库边界、已确认第2/4/5步与未完成项 |
| 路由、鉴权、公开数据、审查、发布 | [访问控制与公开数据](security-access.md) | 匿名盾、apiKey、CSRF、脱敏、反漏扫、权限 |
| 验证码盾、黑名单、爬虫、来源统计 | [验证码盾与爬虫](captcha-crawlers.md) | 受保护边界、策略归属、监控、缓存、官方网段 |
| 验证码验收工具、压力测试、截图报告 | [验证码盾验收](captcha-acceptance.md) | 账号/IP安排、PRODUCTION、真实极验与ipset边界 |
| 接口契约、API文档、更新记录、幂等、覆盖审计 | [接口文档与幂等](api-contracts.md) | Markdown格式、旧apiKey/V3 Bearer、幂等与运行证据 |
| 登录、退出、Session、OAuth、账号、MFA、手机邮箱 | [登录与账号凭据](auth-account.md) | Cookie家族、凭据epoch、PKCE、应用登记与同步、授权资料与解除授权、验证码 |
| 文章、长篇、专栏、历史、草稿、阅读、RSS | [文章与专栏](articles.md) | 当前SQL授权、写入事务、锁、内容、阅读结算 |
| 评论、段评、表态、文章实时事件 | [评论与实时](comments-realtime.md) | 可见性、回复/渲染、互动、删除、段落定位 |
| 聊天、红包、弹幕、话题、撤回、Socket、在线 | [聊天室与在线](chat-online.md) | 消息准入、幂等、持久事件、票据、隐私、连接并集 |
| 积分、转账、通知、购买、改名、导出、签到、[每日活跃](../daily-liveness.md)、背包 | [积分与通知](points-notifications.md) | 账户对锁、事务、通知引用、费用、幂等回放、[限定外观与灯塔](../api-v3-appearance-shop-work.md) |
| 职业、会员、昵称样式、勋章、VIP管理 | [职业与会员](professions-membership.md) | 职业来源、隐私、全量昵称快照、管理页面 |
| 资料、年报、头像、QQ、标签、关注、表情、复读机、鱼游、大事记、官方评选 | [个人资料与社区](profile-community.md)、[年报预约与生成](../yearbook-queue.md)、[官方评选](../official-contests.md) | 输入/公开边界、本人年报、共享写入、投稿审核、固定选票与结算 |
| SCSS/JS、页面、皮肤、首页、上传、CDN、Evolve、云存档 | [前端与游戏](frontend-games.md) | PC/移动、构建产物、CDN完整目录、字段名、存档协议 |
| 环境恢复、历史协议、迁移前置、未验证进度 | [历史与验收状态](history.md) | 当前与历史的区别、正式迁移、未覆盖风险入口 |
| 核对本次文档迁移是否遗漏 | [原条目迁移对照](migration-map.md) | 整理前265条非空内容逐条去向 |

## 继续维护

- 每轮主动核对是否触发 [维护与完成标准](maintenance.md#维护触发与完成标准)，交付前完成更新或说明无需更新的理由；所有材料均遵守 [文档保密要求](maintenance.md#文档保密要求)，不得保存真实凭据或其他涉密内容。
- 根文件只放会影响所有任务的最高优先级约束；模块细节更新本目录已有专题。新主题建语义清晰的文件并补上本表，命中多个主题时拆开条目并相互链接。
- 已有 `docs/` 专项设计、部署、验收记录继续在原文件维护，专题给出必读入口和不易发现的限制；不要全文复制，避免两处事实各自变化。
- 先检索原约定再修改同一处。移除重复前核对限制、例外、兼容、迁移、安全边界和未验证项，不能只留下摘要；过期结论标明替代依据，历史事实保留到 [历史专题](history.md) 或对应记录。
- 根文件、专题索引、Claude/Gemini入口和迁移记录是不同职责。`migration-map.md` 只追溯本次整理，不为后续每个提交追加流水账；任务过程放 `.codex-tasks/`。

- 游园中心、分档周奖励、材料交易、红包、宗门建设和车库外观见 [游戏专题](frontend-games.md#游园中心)。溪畔农场的独立存档、互关照料、摸鱼小镇的风铃手记和跨游戏结算见 [农场与小镇](frontend-games.md#农场与小镇)。
- 宠物乱斗见 [V3 免费乱斗](../api-v3-pet-brawl.md)。宠物家园与后台日志见 [宠物账号保护](../api-v3-pet-risk.md) 及 [养成](../api-v3-pets-phase-one.md)、[外出与课程](../api-v3-pets-phase-two.md)、[兼职](../api-v3-pets-phase-three.md)、[探索](../api-v3-pets-phase-four.md)、[进阶](../api-v3-pets-phase-five.md)、[成长](../api-v3-pets-phase-six.md)；游戏钱包见 [游园币钱包](../../API.md#游园币钱包宠物目录-v4)。其他游戏接入时，在本人鉴权、用户行锁与业务幂等事务内调用 `GameWalletService.open` 开户，停车接入见 [抢车位](../../API.md#抢车位第一方本人游戏)，搭子的按位置营业及三方转手见[抢搭子](../../API.md#抢搭子)。停车结算调用 `change`，单次只向车主入账。宠物兼职等受宠物额度约束的收入调用 `creditEarned`，消费调用 `change`。每日补给的兼容接口保留领取状态与零发放审计。余额与流水以 `game_wallet`、`game_wallet_ledger` 为准，领取日额度继续复用账号级 `pet_income_account`。宠物写入使用用户行锁与原键回执，活动按冻结快照结算，账号资产与历史日志不随重新领养删除。
