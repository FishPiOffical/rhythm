# 前端、皮肤、上传与游戏

[经典小游戏结算](../classic-game-wallet.md)记录五款游戏的新旧币种、对局排空和回退条件。

本文件为相关任务实施前必读的项目约定，与根目录 `AGENTS.md` 共同生效；迁移不代表重新验证实现或完成人工验收。文中从项目根出发的代码路径保留原写法。

关联阅读：[框架与原始请求](environment-framework.md)、[文章与评论](articles.md)、[安全检查](security-access.md)。

## 源码构建与页面约束

- 前端改动只改源码：`.scss` 与非 `min.js`；执行 `yarn run build` 生成产物；PC/移动端经典皮肤当前目录分别为 `skins/classic/pc` 与 `skins/classic/mobile`，改动需同步评估两端。
- 后台设置按管理对象组织：对象所在行显示当前值，操作紧邻该行；次要表单、确认和历史优先放独立弹窗，不叠窗。输入框、下拉和按钮复用统一的尺寸、边距与主题色。提交前核对成功、失败、空状态、返回、键盘焦点和移动端长内容的滚动，避免为了简洁漏掉必要交互。
- 页面分区的卡片应保持同级关系，禁止使用“卡片套卡片”的嵌套容器；外层布局容器不应再使用卡片背景、边框或阴影包裹内部卡片。
- 鱼排扩展独立脚本需包含标准 `UserScript` 头（至少 `@name`、`@match`、`@grant`、`@run-at`）；聊天室联调脚本建议同时匹配 `https://fishpi.cn/cr*` 与 `http://localhost:8080/cr*`。

## 资源与 CDN 防漏扫

- JS 版本号暴露排查使用 `tools/js-version-audit.mjs`；清理后执行 `yarn run build` 并复查，生产静态资源不要发布可泄露依赖信息的 source map。
- CDN 防漏扫排查：当用户要求“CDN 防漏扫/刷新列表/替换目录”时，扫描项目内 `https://file.fishpi.cn/...` 具体资源（排除 `.codex-tasks`、`target`、`node_modules`、`cdn-version-replacements`），下载可访问资源，检测路径/查询参数/内容中的版本号与 `sourceMappingURL`；命中资源按 CDN 路径镜像到 `cdn-version-replacements/files/`，但路径版本号目录改为稳定目录名（如 `vditor/3.11.1/dist -> vditor/latest/dist`），文件名版本号去掉（如 `jquery.color-2.1.2.min.js -> jquery.color.min.js`），源码引用也同步改成新 URL；版本目录型库必须在 CDN 侧保留原目录并复制完整目录树到稳定目录，不能只上传入口文件；生成 `report.md`、`version-findings.json`、`replacement-validation.json` 和一行一个的 `refresh-urls.txt`；替换副本需复扫并对 JS 执行 `node --check`，下载失败或动态拼接 URL 单独记录，不伪造结果。
- 文章代码高亮由 `src/main/resources/js/common.js` 的 `Util.parseHljs` 统一加载；`vditor/latest` 的 `.min.css` 高亮样式对应 `highlight.min.js` + `third-languages.js`，旧版样式才对应 `highlight.pack.js`。
- 经典站 PC/移动均使用 CDN 的 `darkreader.js`，发布副本来自 `src/main/resources/js/lib/darkreader.js`（不由 Gulp 重编）。先更新 CDN 脚本，确认新查询参数能取到新版本，再部署两端模板；若 CDN 不按查询参数分缓存，需刷新原路径。SVG 填色保持原配色规则，按帧先读尺寸、再写样式；验收时对比夜间首页首屏点击和性能录制，同时检查文章、聊天室图标及白天/夜间切换。

## 皮肤与模板

- Latke 原生仅提供轻量皮肤元信息能力（如 `Latkes#getSkinName` 读取 `/skins/<dir>/skin.properties`），不负责 Rhythm 的运行时选肤；Rhythm 当前皮肤链路在 `BeforeRequestHandler#resolveSkinDir` + `Sessions` + `processor/SkinRenderer` + `util/Templates`。
- Rhythm 当前“皮肤”本质是模板目录名：默认值来自 `symphony.properties` 的 `skinDirName=classic/pc`、`mobileSkinDirName=classic/mobile`；运行时先按 UA 分流 pc/mobile 默认皮肤，再按用户字段 `userSkin` / `userMobileSkin` 覆盖，设置页通过 `/settings/skin` 保存，`SkinQueryService` 负责扫描 `/skins/**/skin.properties` 识别可选主题。
- Rhythm 侧 `SkinQueryService` 现已按 UTF-8 读取 `skin.properties`，皮肤名称/描述可直接写中文；但 `src/main/resources/lib/latke-core.jar` 内的 `Latkes#getSkinName` 仍是旧 `Properties.load`，若后续有代码依赖该方法读取皮肤元信息，需要同步改 Latke 并替换 jar。
- 模板加载已支持“同设备 fallback”：若自定义皮肤缺少某个 FTL，`Templates` 会回退到默认皮肤的同路径模板（如 `foo/pc/header.ftl -> classic/pc/header.ftl`，`foo/mobile/common/comment.ftl -> classic/mobile/common/comment.ftl`）；因此新增皮肤可以按需覆盖，但至少要提供对应目录与 `skin.properties`。
- 皮肤设置页预览图来自各皮肤目录下 `skin.properties` 的 `previewUrl`；新增皮肤若希望在设置页展示预览图，需要同步配置该字段。
- 前端全局主题变量入口：`src/main/resources/scss/_variables.scss`；`$theme-primary` 会影响 `module`/首页卡片/聊天室等主区背景，深色会导致整站大面积染色；顶栏建议在 `base.scss`/`mobile-base.scss` 的 `.nav` 单独设色。

## 首页布局与数据

- 首页摸鱼倒计时的节假日数据在 `util/Vocation`：数据源为 holiday-cn（jsDelivr/GitHub raw 年度 JSON，国务院官方公告），本地计算 type/dayName/vName/vRest/wRest；不再依赖 timor.tech；刷新失败保留上次成功数据并按周末规则兜底，字段契约与 `/api/vocation` 不变。
- 首页右栏专栏列表（classic/pc）需使用 `module-list long-column-module-list`（见 `skins/classic/pc/index.ftl` 的“最新专栏/热门专栏/最近阅读”）；否则会命中 `.module-list .title` 默认 `margin-left: 30px` 产生左侧空白。
- 首页最新文章链路：`IndexProcessor#loadIndexData` 通过 `ArticleQueryService#getIndexRecentArticles(fetchSize, page)` 组装 classic/pc 与 classic/mobile 首页“最新文章”；第一页置顶插入与数量行为在该方法维护。
- 首页模块个性化链路：classic PC/移动首页模板引入 `home-personalize.js`、`home-modules.js`、`repeater-station.js`，配置状态保存在浏览器 `localStorage`；重置布局要按初始 DOM 锚点恢复，不能简单 append 到父容器末尾；移动端首页参与配置的模块需作为同一个 `home-personalize-zone` 的直接子项；复读机接口在 `RepeaterProcessor`，数据表为 `repeater_content`/`repeater_like`。
- 首页两列对齐约束：`getIndexRecentArticles` 的第一页会插入全部置顶且不截断；第二页起需按第一页“置顶占位数”补偿 `fetchSize` 与分页偏移，并基于已排除置顶 ID 的普通文章序列取数，保证两列等高、不重复、不丢中间文章。
- 首页右侧排行补偿（无前端延迟）：由 `IndexProcessor#loadIndexData` 按两列最新文章的最大行数计算 `rankCompensateRows`，先换算“右栏总补偿行数”再分摊到 `checkinVisibleCount/onlineVisibleCount`，Freemarker 直接按该数量渲染，不再依赖 JS 运行时增删行。

## 宠物账号保护

- 首次启用宠物账号保护前，核对目标库表前缀并完成 [宠物账号保护迁移](../../sql/20261113_api_v3_pet_risk.sql)，再启动依赖该迁移的应用版本。缺少迁移时应保留明确的错误，不降级为放行。接口和验收要求见 [宠物账号保护说明](../api-v3-pet-risk.md)。

## 上传与游戏

- [抢车位喷漆](../../API.md#抢车位第一方本人游戏)使用账号游园币钱包。车型和专属漆的默认目录统一维护在 `ParkingRules`。单车售价与费率以服务端当前目录为准，已有停车单按出车时的费率结算。扩充目录时，须验证旧车库的 `cars` 和 `paintwork` 字段能存下全车型、全部解锁项及每车当前配色。回归见 `ParkingRulesTest` 和 `GameActivitySettlementTest`。首次给旧车库启用喷漆前执行 `sql/20261201_parking_paint.sql`。车漆按账号和车型永久解锁；收费、所有权、当前配色和原单回执同事务提交。出停期间车主换漆后，双方再次读停车状态即可看到。买漆结果不明时客户端先读本人持有清单，重新提交前由玩家确认。

- Evolve 游戏入口是 `/games/evolve/`，PC/移动模板都在 `skins/classic/*/games/evolve/index.ftl`；生产资源使用 `https://file.fishpi.cn/evolve/`，模板需设置 `window.fishpiEvolveAssetBase` 供语言包、Worker 与 Wiki 链接解析；Worker 跨源加载需走同源 Blob 包装后 `importScripts` CDN 脚本；鱼排集成包含鱼游入口、左下角云存档面板、`gameId=40` 排行榜同步与 `gameId=evolve-save` 云存档；不再覆盖 CDN 根 `/main.js`；Evolve CDN 依赖是长缓存，主脚本和与主脚本版本强绑定的库（如 Popper）都需要带 `${staticResourceVersion}`。
- 上传链路：编辑器贴图走 RhyPic 前端直传（`Util.rhypicTicket` + `pic.fishpi.cn/api/v1/files`，字段名 `file`）；头像/裁剪/涂鸦等 `/upload` 代理通道字段名必须是 `file[]`，由 `FileUploadProcessor#uploadViaRhypic` 签票转发。图床拒绝无扩展名文件：FormData 裸 Blob（cropper、聊天室涂鸦）必须带文件名（append 第三参数），后端同时按 Content-Type 为无后缀文件名补扩展名，并在 succMap 保留原名别名兼容 `succMap.blob` 类老前端。前端魔数校验 `isImage` 只认 JPEG(SOI FF D8 FF)/PNG/GIF，WebP 不在 `upload.suffix` 白名单，头像场景给明确提示。
- RhyPic 上传、浏览器授权与服务端调用 Rhythm 是不同链路；`pic.fishpi.cn` 的 [启动白名单](captcha-crawlers.md#受保护入口与运行模式) 仅影响 Rhythm 实际看到的匹配来源 IP，不改变上传或 OAuth 鉴权。
- v3游戏存档仅`ApiV3GameSaveInputs`精确目录，首批evolve-save单槽；`ApiV3GameSaveService`新旧HTTP共锁owner，CAS/metadata回执/版本同严格根，迁移只复制唯一旧记录不覆盖。旧登记游戏保存须JSON、盲写递增版本，其他cloud键保留；先迁移20261025_api_v3_game_save.sql。
- v3 上传签票走 `ApiV3UploadProcessor` / `ApiV3UploadTicketService`，要求 uploads.write，当前用户只取Bearer并从数据库投影重读；`RhypicUploadTickets`只共用Ed25519协议，旧入口字段保持。v3的uploadURL是含/api/v1/files的完整公开地址，不能用internalUrl；短期凭据不落业务幂等表，每次取票新签发。文件直传字段file，旧/upload代理仍是file[]。

- 体法、仙魔与精修在同一修仙账户锁和幂等事务内结清旧巡猎后落档。两次正式选路永久生效，旧号从未选开始；首领锁定每位参战者首次出手时的路线、功法与装备，试剑只使用独立副本，金甲丹挡伤取该场实际的 wardBlocked。首领胜负和退场气血随本人参战结算入册，力竭后补领奖励保留当时的血量。逐件持有的随机成品以 instanceId 穿戴、刻纹和重铸，老装备沿用原有数值与器纹。字段见[修仙目录、本人状态与试剑台](../../API.md#读取修仙目录)。
- [修仙游戏](../../API.md#修仙洞府巡猎与渡劫)与宠物、车位、搭子共用第一方账号。修仙使用独立的账号存档和灵石，更新既有游园玩法时保留此资产边界。首次安装依次执行基础迁移 `sql/20261127_cultivation.sql` 、抽奖结果迁移 `sql/20261201_cultivation_draw_results.sql` 、境界榜索引迁移 `sql/20261201_cultivation_ranking.sql` 和装裱作品迁移 `sql/20261201_cultivation_atelier.sql`，均可重复执行。基础迁移初始化九境共十八个魔兽位置；已有修仙数据库升级时也要执行所缺的后续迁移。榜单仅读取正常账号已结算的进度，飞升者并列；同境同修为并列，榜外本人也取全榜名次。已有魔兽表的 `damageJson` 会从 VARCHAR 扩为 TEXT，保留参与者的贡献与战技快照，已是 TEXT 的表再次运行时跳过扩容。同一玩家的材料、共享战斗奖励、幂等回执在同一事务提交，规则与展示预估统一读 `CultivationRules`。按地图阶存灵植、兽材及四档药引，灵石与兽粮为账号共用。旧单主材在原境按一份抵一份补材料缺口，灵石余额和成丹保留。每日战利品额度九图共用，按北京时间实际击杀或探索日扣次。客户端按目录的地图基准与丹方倍数展示实价，写入后重读本人状态。修仙境界历程记录在本人存档，入道和成功突破随角色事务保存。升级旧档时仅可用已有成功突破回执恢复已知时间，其他已达境界保留空时间。衣橱纸娃娃四个图层随角色状态保存，斗笠和鱼篓需持有烟波钓客，剑需持有潮生剑。旧客户端只交四个图层时保留已存的捏脸配置，老像素搭配无 face 时按 oval/wheat/knot/calm 展示。同图查询只投影展示图层和捏脸的四个公开选项。恢复或穿脱整套时收起分件搭配，本人 gear.face 保留上次选择；同图道友只见当前展示。配色资格继续由所穿套装决定。永久装备和衣橱以个人持有记录为准；坊市兑换按服务端报价版本扣社区积分并记录积分流水。试剑台使用手动战斗的出招规则独立计算两份战报。真实战斗按同一玩家、魔兽世代锁定战技。驿站和灵圃的收藏奖励记在个人修仙存档。旅行图鉴以地区和路线为唯一键，保留首次收藏的故事与快照。发起人按本人状态的 journey.outgoingResult.ticket 和 status 核对这封邀请的接受或婉拒，重游沿用原画页。青竹谷装裱铺使用 GameWalletService 的游园币钱包；两份作品、实扣和原单回执同事务提交，青竹谷首游与免费原画展示继续可用。出发或发约时按同一宠物记录取物种和名字，驿车按同一停车记录取车型、副驾物种和坐骑样式。双方展示名与完成时间在成功应邀时冻结；独行在出发成功时记录完成时间。旧画页和在途邀请沿用已有字段，缺失的宠名、车型不事后补录。九图染种按目录中的 region、dye 和 swatch 关联采集地、永久配色与展示颜色。九图奇遇独行与携宠共用探索冷却、奖池和当日领奖次数。首次实际遇到即按地区和路线入册，领满后只记录故事。普通战按开战当日的剩余普通领奖次数决定是否使用补给，胜利才占次数，首领另行结算。新路线请求确认当前 region 与 path，携宠同时核对宠物实例 ID。空对象仍按当前地图普通探索；旧路线请求省略 region 时只适用青竹谷。全图手记以 region 与 path 保存首次原文和宠物快照，旧页读为地区 0；groveJournal 只提供青竹谷原五字段，路线回执 grove 表示本次见闻。后台修仙经济按北京时间实际入账日汇总，同一事务记入收支；首次启用需执行统一迁移并核对统计起点。卡境人数取读取时已保存的角色状态，不能作为历史日期的快照。
- [宗门共建和九境宗谱](../../API.md#执行修仙操作)需要在基础迁移之后、启动新版服务之前执行 `sql/20261212_cultivation_guild_study.sql`。旧宗门保留主题和成员，本门方始终可炼，两个外宗主题各自从零累计。旧藏品只在本人明确补录后入谱。材料和目标份数取目录 `world.guildStudy`，仅本人所属宗门的 `world.guild.study` 包含进度、首录页和名册。目录 `world.guilds` 不返回这些内容。名册只投影有效成员的展示名、本人标记、境界、飞升状态及此次入宗的共建份数。首录者不在名册时保留页面和时间，展示名为空。退宗清本次贡献数，个人收藏和账号当日共建记录保留，未解散宗门继续保留共建进度和宗谱。
- `guild-contribute` 按北京时间每个账号每日一份，换宗仍受限。新 `guild-craft` 同传宗门号和主题，旧请求省略这两项时仅炼本门方。个人首次炼成时只补宗谱中尚缺的页，`guild-publish` 仅免费补入已开放主题的缺页。三项写入沿用修仙幂等事务，先锁角色再锁宗门，同事务记录实扣和回执。断线时用原动作和原键[只读核对](../../API.md#查询上次修仙操作结果)，成功后重读本人状态，查无结果须重新确认。
- 丹房读取境界的三味当地副材、丹药基础方及 variants。仅地方方传 recipe=regional，旧丹栈与四档药引沿用原规则。有效巡猎按图累计产露、产砂，有奖普通怪掉髓。养元、金甲和采芝的预览及实际收获以服务端回执为准。
- 聚灵阵只加人物自然修为。打坐与巡猎按北京时间共用单一每日阵时，升级和突破保留当天已用时间。升阵前按[本人状态](../../API.md#读取本人修仙状态)展示下一重的价格和每日边际收益，飞升后额外修为为 0，升阵可更换外观。有 next.ascended 的报价应将该值随升阵提交；成功后重读状态，相同写请求保留原幂等键。
- 聚灵丹按服用时锁定的药效时长释放修为。下品至极品为八个有效巡猎小时，新服的神品为六小时，已生效的旧神品保留八小时。预览和实际结算共用算法及本境 3% 额度，成功突破时清除剩余的新药效。历史加速药效和回执沿用原速度字段，单位见[修仙本人状态](../../API.md#读取本人修仙状态)。
- [修仙立绘款式](../../API.md#读取本人修仙立绘款式)独立保存到当前账号。部署先执行 `sql/20261202_cultivation_portrait.sql`。读取或切换款式不建角色、不结算巡猎，也不改资料性别、时装和捏脸。同图和聊天室仅随有效公开角色投影该账号已保存的款式。没有公开的 `paperDoll.face` 时使用款式默认脸；本人保存的 `gear.face` 始终留在衣橱。
- 经典桌面及移动聊天室展开名片时按需加载同一立绘组件。更新衣橱分层素材或绘制代码后，从含对应立绘组件的 website_v3 检出执行 `node tools/build-classic-cultivation-art.mjs /path/to/website_v3`。该脚本清理立绘包的 Vue 版本标记、拒绝 source map 引用，并保留独立许可文件。再执行 `yarn run build` 生成压缩资源，复查两个立绘脚本和 WebP 资源，随经典站静态资源部署。
- 修仙捏脸按[衣橱和本人状态契约](../../API.md#读取本人修仙状态)处理。可写选项从 `gear.faceOptions` 读取，支持扩展捏脸的客户端用 `facePalette=2` 读取本人及同图形象。目录 `gear.customFaceColors` 为 true 时，两项色值分别接受六位十六进制色或 null（恢复原色），省略保留此前颜色。换穿整套保留本人的捏脸记忆，地图仅显示当前启用的搭配。本命使用已穿戴的 relic 槽，本人和同图道友都随状态读取显示，使用固定立绘时也保留。旧搭配 sword 字段和共鸣 active 分别维护。

## 游园中心

- 经典站 PC/移动端的 `/activities` 共用 `shared/garden-nav.ftl` 和页面专用 `garden-nav.scss` 展示新版游戏入口，聊天室通过 `shared/garden-chat.ftl` 提供发红包入口。[经典站游园红包](../../API.md#经典站游园红包)只在聊天室内查看和领取。两套聊天室都用 `chat-garden-envelope.js` 识别完整分享消息或独立链接，按需读取本人状态，确认后才领取。首次成功领取自动开通钱包。游园币卡片用青绿底和金色鱼币，积分卡片沿用原封面，两者均不叠加聊天气泡。
- 修改聊天样式后运行 `yarn run build` 和 `node tools/chat-garden-envelope-test.mjs`。用两个隔离账号分别在电脑和手机检查新版发送、经典站查看与领取、草稿保留、切回新版不可重复领取，以及历史记录、实时消息和积分红包入口。仅创建红包和游玩需要进入新版。
- [接口和规则](../../API.md#游园中心第一方本人游戏)适用于 V3 的 `/garden`。沿用账号钱包、流水、宠物背包与宗门编号，保留原有玩法收益和旧资产。迁移顺序见 [建表脚本](../../sql/20261215_garden_economy.sql)，先完成旧钱包、宠物、车库和宗门升级，再建四张新表并初始化交易锁。已有托管时先结清，回滚保留这些表。
- `GardenService` 负责第一方权限、同键回执和事务。奖励按北京时间周一累计补差，交易及退款不重复计算。委托按接单后完成的宠物采集验收。红包到期由发起人主动退回余额，聊天分享不执行交易。建设、称号和车库装扮不提高收益。
- 变更规则需同步服务端目录、V3 解码与页面文案，运行 `Garden*Test`，并用两名测试用户核对托管取消、交付、重复提交、到期退款、跨周和换号。SQLite 夹具无法证明 MySQL 行锁并发行为，部署前需单独验证。

## 农场与小镇

- 老铺新传由 FarmShop 管理本人农场 stateJson.oldShop。FarmPuzzleRules 提供六格配比全集，专用格重与种价独立。按种类数、两样招牌和总重出题，只接受至少两解的分量。第一解和第二解都只试排，不占田、不用种子、不动经验与钱包，不挂到街坊或种子会。按作物格数判重。撤单只清未完成订单，完成进度按题去重，最近六道不同订单各留一页。旧档只读时不落表，小院 shopOrders 只报进度。改动后跑 FarmShopTest 全量验算、事务回滚及 FarmShopRouteTest 原键恢复，核对电脑和手机的刷新续解、撤单、重玩与换号。
- 邻里种子会由 FarmSeedFair 管理本人农场 stateJson.seedFair，试排不写真实田地、题材、菜谱、活动或钱包。村里样本沿用 FarmPuzzleRules 的固定顺序，轮作复用 FarmTrial.rotationDish，仅限六种入门作物。自家种法只从 FarmPuzzles.sources 取。好友题与街坊出题共用当前挂出编号和互关校验，读取和推进都从原主解析，写入在同一事务内锁定原主及双向关注。未完成的进度只引用原主和编号、存本人的两格选择，失效只给过期标记并允许丢弃。最近六页只存新种法与留种成绩，金印不降级，小镇只给种子印数。旧档读取不落库，契约见 API.md，回归用 FarmSeedFairTest、FarmSeedFairRouteTest。
- 街坊出题复用本人农场的 stateJson.puzzles。FarmPlanting.plant 只登记一次种满六格的基础作物，FarmRules.tend 收齐整批才留下题材。FarmPuzzles.resume 清理失去地号、作物和播种时间凭据的批次。最近六份去重种法和旧档里已收齐的渡口轮次、已开张菜单可选，私人种法槽不能证明收成。
- FarmPuzzleRules 枚举四至六格的基础作物组合，三册练习和好友交卷共用换格数、种类、八成收购价和目标校验。原始目录价格、时长及枚举顺序影响已保存的题号与题面，变更这些规则时要先处理原档兼容。出题者必须先解，只存一道私题。显式挂出生成新 issue，收回删除 issue，重新挂出不能复用。FarmService.challenges 仅列有效互关账户当前挂出的题，与 visitable 分离。提交事务锁定两条关注关系并复查账号、挂出编号。只写答题者自己的最佳解法，最近 24 份按 issue 留存。禁止在好友题面投影对方答案、未挂出种法、进度或库存。六种操作均用本人 revision，沿用账户事务和幂等回执，不发币、不额外消耗库存。回归见 FarmChallengeTest 和 FarmChallengeRouteTest。
- FarmTrial 与原农场共用 stateJson。trial-mark 只允许本人在已开垦地块插一块牌，0 收起。首次挂牌后各地只记最近一次成功入库的作物。FarmRules.tend 在收获事务内按挂牌地连续两茬匹配 9 组各 2 条路线，水稻的两条仍用 trial.recipes 和 crop，另 16 条用 trial.rotation.recipes 和 rotationId。小镇省略前茬。当前主打取 rotation.featured ?? featured，切回水稻时清除前者。trial-serve 经 TownService.farmAction 重验本人、日期和双版本，招待或换主打菜只改传承记录。禁止客户端补记进度，保持原始库存、额度、夜市场次和画册编号不变。回归见 FarmTrialTest、FarmPlantingRouteTest、FarmRotationRouteTest。
- 农场混种由 FarmPlanting 校验已解锁作物和数量，按目录顺序填充编号最小的空田，复用 FarmRules.sow。三份种法和 FerrySupper 进度保存在原农场 stateJson，缺字段只读为空。渡口开饭按本茬播种时间和未收地号登记，普通收获路径在同一事务内推进，禁止客户端上报进度。开张只认已收齐的三份种法，展示切换保留另一条路线。池塘只投影本人当前展示，不对好友披露。收获物照常入库，故事不增加钱包流水。回归见 FarmPlantingTest。
- [溪畔农场](../../API.md#溪畔农场) 由 ApiV3FarmProcessor 和 FarmService 提供，先完成 [独立迁移](../../sql/20261221_farm.sql)。网站第一方本人权限通过 TownTransactions 在事务内重验，版本校验、钱包、存档与原键回执一起提交。读取仅推演生长和日切，首次开垦才建档。与灵圃分开。系统收购与小镇配送共用农场每天 360 游园币的额度，均不参与原有宠物兼职额度与游园周奖励。
- 农场种子册由 FarmCatalog、FarmSoil、FarmBreeding 和 FarmWorkshop 管理。FarmRules.CROPS 保留原 9 项，完整目录为 FarmCatalog.ALL，新增的 39 项只在 nursery.extraCrops 展示。读旧档时只补齐完整旧目录的两份内存库存，新旧混缺或数量错误须拒绝，正常写入时才随原档落库。混种和配送支持全部已解锁作物，原六格题、渡口开饭限原六种，试种牌仍认原九种种法。
- 24 块地固定地图分别记录收获种类、日期和上茬。播种时核验前茬或共边邻作、土质、育种位与种子，收获入库才计试育和复种。生菜首次必得，其他前三次各 25%，第四次保底，再复种两次永久留种。稳定作物共用原库存、售价和收购额度。旧客户端没有 nurseryVersion 时，浇水、施肥、收获涉及新品种或育种株须整批拒绝。种子册和工坊只读本人，好友不可见。制作指定纪念品确认后仅一次扣 3 份，换位置不再扣。回归见 FarmBreedingTest、FarmBreedingRouteTest。
- TownFlowerFair 只读本人真实留种、空闲伙伴与本领、出发时空闲的自家车、已出餐的双人订单、青竹谷画页及染方。借花篮、步行、街坊帮忙和借图样始终可用。选自家招牌或本周回访时另验农场版本和北京日期。未完成进度、最近 12 张纪念照和 12 次回访存小镇 stateJson.flowerFair，不存车号、搭子身份或订单号。花市不改钱包、宠物活动、车位、双人订单、修仙收藏或仓库。
- [渡口月景](../../sql/20261226_town_scenery.sql) 在池塘迁移后、新代码启动前执行。TownFerryService 用原 lastWeek 判断本周共建，个人 voteWeek、vote 与 TownSceneryRepository 的当月汇总及原键回执同事务。每周一票，跨月同周不重复，原共建次数不增加。展示最近 12 个有票月份，保留空月前的月景，只公开汇总。回归见 TownFlowerFairTest。回退时须保留汇总及个人数据，已有新作物的存档不能直接交给未识别新目录的服务写入。
- 田地、经验、种子和收获物以 FarmRules 与 FarmCatalog 为准。每个版本的目录同时核对 website_v3 的 v3-farm 解码、农场图集和页面。照料默认关闭，仅互关且主人允许时展示列表，写时重新确认，不能读取他人仓库和余额。
- [摸鱼小镇](../../API.md#摸鱼小镇) 使用 ApiV3TownProcessor、TownService、TownNeighbors 和[小镇存档](../../sql/20261221_town.sql)。迁移顺序为四款游戏及游园币基础表、农场、小镇、[池塘](../../sql/20261221_town_pond.sql)、[渡口月景](../../sql/20261226_town_scenery.sql)。三个 Processor 从 ApiV3GardenProcessor.register 注册。手记汇总本人宠物小院、青竹谷首游、灵圃、最近车辆、联名菜谱和农场。旧画页保留空日期。farm.preview 对应第 1 至 3 块田，空地保留 null，dates 统计全场。打开手记不能代领、结算、创建旧角色或发起邀请。旧玩法改变存档格式时同步核对这些投影与 website_v3 的 v3-town。
- 纸风车、个人菜谱、风铃音色和在途订单进小镇存档。摊主练习单复用 PartnerStallService 的配方，不能代替本人应邀、计入联名奖或写双人菜谱。原有染方、画页和收藏只作资格条件。换口粮由 ApiV3PetService 在小镇账号事务内更新背包、物品账和活动记录。配送按发货时的报价扣货锁价，车库只影响时长，收款时才计入当日收购额度，取回整箱不退发货次数。跨农场操作还要核对北京时间日期、农场版本和相关物品、宠物或车辆。小镇版本、农场版本与幂等回执各有用途，不能相互替代。
- 小镇导游由 TownGuide 维护本人小镇 stateJson.guide。六个散步地点有序选三站。出发时只读本人青竹谷首游画页，已有画页仅能选自己的，无画页才能借街坊样本，借阅标记在途中不变。服务端固定三道风铃、画签顺序和寻访目标，逐站核验，只投影当前提示和已得画签。每次走通按三站顺序去重，保留最近六条不同路线的手记。只走原小镇事务、版本和幂等回执，不记轨迹、不代盖章、不写修仙、钱包、背包或活动。旧档无此字段仅读时补空手记。回归见 TownGuideTest、TownGuideRouteTest。
- 散步地图在客户端移动。TownNeighbors 复用当前修仙公开搭配和生效染色，未入门仍返回空的 mountain，不读取备用捏脸。仅玩家主动盖章才调用原小镇写接口的 stamp，传 revision 和白名单地点 stop。TownService 按北京时间保存首次盖章日期和地点，旧存档未含 stamps 时只在读取结果中补空数组。与其他小镇操作共用账号事务、版本和幂等回执。无新增表，不上传位置，不作为奖励或行程证明。核对旧单、重复盖章、断线、账号切换与回滚，见 TownServiceTest 和 TownRouteTest。
- 第三章丰收夜市由 HarvestMarket 处理，使用小镇版本、账号事务及原键回执。没有 harvest 的旧存档只在读取时展示空食谱。首次端出特色菜在同一事务核对本人对应收成和地块档位，不扣库存、不发币、不写农场，学会后可一直重做。免费手推车对所有人开放，自家车仅开摊时核验归属、停车和配送。客人按开摊时刻依次到店，离线有效。仅保存最近一晚、完成晚数、最多十二道首制记录及当前摊旗。上菜的空串表示原味，未上菜为 null。个人摊旗和旧联名菜谱、鱼灯及搭子订单分开。回退时保留小镇存档和原回执。
- 丰收换桌走小镇 table-prepare、table-open、table-serve、table-stop，由 TownService.farmAction 核对第一方本人、北京日期、小镇和农场双版本。HarvestTables 在本人 farm.stateJson 的 tables 里只存当前席面和六页以内的私人纪念。接单后仅在 FarmRules.tend 的真实收获入库事务内计入不同地号，按前六份冻结，失败随仓库回滚。接单前种下但未收获的可用，已有库存、重复地号不算，每次重玩重收。开席先构造可解的两张点菜单，首桌上菜时在服务端验证另一桌有解。原夜市、渡口、试验田、练习和好友可见范围不变。农场只返回 tablePrep，详情在本人小镇 harvest.tables。回退先停用换桌操作，保留农场记录和原键回执。
- 换班掌勺由 TownShift 和 ShiftBoard 处理，顶层 shift 和丰收夜市 harvest.shift 分开。原 PartnerStallService.finish 的出餐事务仍写双方，保留首制署名和最近结单，另在本人摊位 shiftOrders 按三种菜各留最近一次出餐摘要。旧档可从已出餐的 last 或 recipes 接续。TownNeighbors 读取本人摊位一次，投影只给本人的客单号、分工、菜和星级。shift-start 带非空 ticket 时先锁本人小镇，再锁本人的摊位并核对出餐人。之后只在小镇使用已核实的菜、本人分工和星级，不改旧客单、关系、钱包和库存。单人无需搭子。
- shift-pass 核对第一轮，shift-serve 核对第二轮后按主菜加小食记最近一页，最多九页。双人按本人原分工和主菜记首次印记，最多六枚。shift-cancel 只收当前一班。修改线索和目录时须保留已开局题目，回退时保留两表的 stateJson 与写回执。回归 TownShiftTest、TownShiftRouteTest、PartnerStallTest 和新版小院、鱼丸摊入口、两位玩家各自接班、旧服务无 shift 和未知结果核对。
- 一日东家由 TownHost 复用小镇账号事务、版本和幂等回执。stateJson.host 只存 active 和 pages，旧档缺省不补写。known 只从本人丰收夜市和 TownShift.pages 提取已招待的客人，保留当前桌和已完成手记的老客桌，避免换班换菜覆盖原客后无法续玩。街坊桌不解锁老客。host-menu 按固定座次核对口味和两类菜，host-serve 单独核对出餐顺序，host-return 校验第二位客人改点同味另一道菜。按桌和回头客更新最近一页，最多十二页。host-cancel 只撤当前桌。无摊位、库存、钱包或其他账号写入。回退保留小镇存档和回执，回归 TownHostTest、TownHostRouteTest、旧档和换班覆盖后的续玩。
- 三年小展由 TownExhibit 在本人小镇事务中处理。stateJson.exhibit 只存 active 和 edition，缺省读作两个 null。choices 从本次已读的小镇和农场取六枚印章及十种已完成回忆，不查池塘、好友或搭子资料。前端另按本人池塘的 trail.pages、lights.pages 提供两项。exhibit-start 先锁本人小镇，按来源至多再锁本人农场或池塘，核对对应版本和真实记录。stamp-pond 只验小镇，supper、tables、seeds、shop 验农场，trail、lights 由 TownPondService.exhibitAt 核对本人最近完成页。仅保存来源、日期和地点，渡口开饭无日期用 null，导游地点取 found。换页或改版不改写选定展品。
- exhibit-revisit 核对该来源三个片段的先后，exhibit-bind 须已重访，只接收小镇版本、三件不同摆件的排列和封面。定稿清草稿，相同内容沿用版次和定稿日，小镇版本照常递增。exhibit-cancel 仅清草稿。每步原键核对、成功后重读，换号清理。任一操作都不改变来源存档、共建、物品或钱包。题卡只在玩家主动操作时由前端从封面和摆件离线生成。XZ- 后是三位序号和一位抄写校验，沿用首版目录顺序，不能带账号、来源和日期，不增公开发布、查询或答题接口。回退保留小镇存档和回执，回归 TownExhibitTest、TownExhibitRouteTest、旧档、续玩、改版确认和无登录解题。
- 两岸通邮由 TownPost 复用本人小镇事务和版本。post-start 步行传空车号，驿车在锁住本人小镇后锁车库及最近停车记录，核对 post.idleCar 仍可用。优先最近用的车，忙时按车库顺序选择其他空闲车，排除尚未收车和待处理配送的车型。空闲车只作当前投影，不写入存档或更改 parking。出发后不占车，不建立停车、货单、玩家消息或奖励。PostRoad 以存档中的编号、路线和岸恢复两列三行的路图，日后更换生成规则须兼容在途编号。post-stamp 只收当前岸的旋转结果，连通后保存，先西后东。post-give 只收本组游戏街坊，错选留线索，完成时每封口信的步行和驿车各保留最近一次，合计最多 18 封。post-cancel 只清在途。旧档无 post 视为未开始，旧服务无该字段时新版隐藏入口。回归 TownPostTest、TownPostRouteTest 以及新版小院和驿站的步行、驿车出发后继续配送、两岸续玩、原键恢复和换号。
- 窗前小展由 TownWindow 在本人小镇事务里处理 window-show、window-step、window-mail。任一真实印章、开张菜单、小路完成页或收席纪念均可，不要求装订画册。按来源只核对当前账号的对应存档和版本，锁定本人小镇后至多再读一次农场或池塘，不更新来源存档。window 仅存当前展品与路线、每位游戏街坊每种题字最近一封回信，最多六封。不保存玩家身份、私信或图片，不进入好友视图，不扣物品、不结算。走错只记线索，回执断流用原键核对。旧档无字段时只在内存中提供空展台。回退先停用新增操作，保留 window、原回执和独立画册。接口见[摸鱼小镇](../../API.md#摸鱼小镇)，验证入口见 TownWindowTest 和 TownWindowRouteTest。
- 第四章冬日画册由 TownAlbum 在本人小镇写事务内处理。album-bind 传完整选项、当前小镇 revision 和幂等键。无 album 的旧存档读作 null，不建档。每账号仅一本，只存当前版和展示所需的固定编号、真实日期和星级。灯船以灯型与原时间定位，仅允许沿用本册原灯或选取本人现有手记。不能代入别人的记录，也不储存双方身份。无奖励、扣费、库存变动或额外表。核对空白装订、换号、旧画页、重复点灯、并发改版、回执重试及事务回滚，导出只在浏览器本地进行。回退前暂停新装订并保留小镇存档与原回执。
- [池塘来信](../../API.md#池塘来信) 使用 ApiV3TownPondProcessor、TownPondService 和 PondStory。入口可独立使用，读操作不建档。灯骨可重复使用，已有芦苇或小舟可以描样，空闲车辆可以留影。手记按颜色与路线、双方身份分别更新，每人最多四页路线和四页互动纪念。原仓库、钱包、停车和宠物摆设保持不变。
- 渡口点灯用 PondLights 和 LightPattern。本人池塘存档 lightRun 记一组八灯开局，lightTurns 分灯阵轮换题目，lightPages 每种灯色和灯阵留最近一页，最多九页。旧档缺字段表示未开局、无灯页。本人读取投影 lights，好友、灯船和画册不读这些记录。客户端试按只传奇偶串，服务端按已保存的开局验算全亮，不能直接提交灯态或记次。
- light-finish 与 home、accept 都在锁定手记后调用 TownFerryService.contribute，使用同一 lastWeek 和周汇总。按完成时的北京时间周一换周，每人每周一次。开灯、收起不记，重玩可更新个人灯页。灯页的 contributed 只记该局是否增加共建，本周状态读 ferry。灯页、周汇总和回执必须一起提交或回滚。验收覆盖两种先后顺序、跨周开局、同伴独立记次、同局并发和旧版来访。
- 荷塘小路用 PondTrail 读写本人池塘的 trailRun 和 trailPages，共用池塘版本、事务和回执，旧档缺字段表示未出发、无回忆。三段各有沿岸与打听两路，步行和同行每路各留最近一页。TownNeighbors.trailPet 只读当前宠物，按家园离线规则判断休息和未领取活动。出发及每步核对同一空闲宠物的探索或表达总经验大于零，中途可改步行。座位认宠物编号，手记只展示历史名字，不把私有进度放到好友页、画册、渡口共建或钱包。回退前停用小路入口，保留池塘存档和回执。
- PondMailService 只展示本人可访问的好友与有效来信。池塘许可与农场照料分别保存，双方互关且都主动开放池塘才能来访。发信和应答时重查许可，关门或取消互关后旧信不能恢复。送信人始终能收回自己的灯。TownFerryService 按北京时间周一换周，逐人判断首次贡献，累计景观保留。双人应邀按账号顺序锁手记，再处理来信和周汇总，与回执一起提交。前端独立解码见 website_v3 的 v3-town-pond。
- Java 25 运行 FarmServiceTest、TownServiceTest、HarvestMarketTest、TownAlbumTest、TownPondServiceTest、PondTrailTest、PondLightsTest、GardenEconomyTest、GardenTradeServiceTest、GardenShowcaseTest、ParkingRulesTest、PartnerTransactionsTest 和 PartnerIncomeTest。用测试类路径单独运行 org.b3log.symphony.service.TownRouteTest、PondTrailRouteTest、PondLightsRouteTest、TownAlbumRouteTest、CultivationJourneyTest、PartnerStallTest、ApiV3PetTest 和 ApiV3PetCourtyardTest。SQLite 不能验证 MySQL 行锁，在临时 MySQL 另测同版并发装订、并发开摊、同单重放、重复迁移、并发发货与收款、双向来信、收回与接灯并发、回执写失败整单回滚、关闭照料或来访后拒绝旧请求。
- 双人验收时检查灯笺应邀、婉拒、超时、取关、关门与重开。核对一方已贡献时另一方仍可记入，跨周后可再贡献。同一邀请的原键恢复不能重复挂灯或多计进度。回退前暂停新的互动，保留池塘、来信、渡口周汇总与原回执。
- 用两个隔离账号在电脑和手机分别验证免费开垦、跨日降雨、收获售卖、断线原键恢复、取消互关及关闭照料。无车、无宠物或无搭子也能步行完成风铃。已有小院、联名菜谱、画页和染方应能复用。比对换粮、配送前后的仓库、口粮、游园钱包和周奖励。回退前先暂停新发货，处理在途订单，保留存档和钱包流水。
