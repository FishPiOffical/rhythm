# 项目 Agent 约定

## 开始任务必读

- 所有 AI 开始任务先读 [维护问题与规避要求](docs/agent-guides/maintenance.md)、[专题索引](docs/agent-guides/README.md)；代码实施前再读 [开发、验证与交付](docs/agent-guides/workflow.md) 及索引中命中的专题。专题约定与本文件共同生效，不能只读根文件就修改代码。
- 涉及摸鱼派 v3 用户站联调、检查或优化时，另读 [website_v3 联调](docs/agent-guides/website-v3-integration.md)；前端仓库位于 `C:\Users\陈辉\IdeaProjects\fishpi_website_v3`，与 Rhythm 独立提交，具体入口、协议边界和本地拓扑以该专题为准。验证码盾已确认的第 2/4/5 步实施范围、未完成项与验收入口见 [V3 验证码流程工作单](docs/api-v3-captcha-flow-work.md)，恢复该任务时必读，不得把已确认方案当成已完成实现。
- 当前问题是规则重复、旧结论覆盖新协议、临时环境写成长久事实，以及只测局部导致反复修 bug；规避办法见必读维护文档。后续架构、业务细节、迁移和验收要求统一维护在 `docs/agent-guides/` 对应专题及其引用文档，更新索引；根文件只保留最高优先级、跨任务的长期约束，禁止追加修复流水账。
- 所有 AI 对本轮发现的长期规则、明确偏好、实现变化和文档错误负有主动维护责任，不等待用户再次提醒；按 [维护触发与完成标准](docs/agent-guides/maintenance.md#维护触发与完成标准) 当轮更新，交付时说明更新位置或无需更新的理由。不得为凑记录重复追加、猜测用户性格或把临时状态写成长期事实。
- 文档维护绝对禁止记录任何涉密内容，包括真实密码、密钥、令牌、Cookie、验证码及其片段；此要求覆盖规则文档、任务记录、示例、截图、日志摘录和提交说明，具体按 [文档保密要求](docs/agent-guides/maintenance.md#文档保密要求) 执行。
- 本项目公开：`AGENTS.md` 及其他可提交文档只保留通用安全约束，不记录未修复漏洞清单、可利用入口、触发条件、复现步骤或攻击链；不得移到其他 Markdown、公开 Issue/PR 或提交说明中变相保存。具体发现仅在当前对话或经用户明确认可的私密渠道沟通，不能把标为“内部”或被 Git 忽略当作私密保证；公开披露须另获用户明确同意。
- 调研、排错和方案回复先用具体使用场景讲清用户操作、触发条件、预期与实际结果及影响，再给证据和不确定项；任务未完成时说明下一步及所需确认，将需用户协助的问题汇成编号清单。必要时询问能否联系生产环境 AI，用户确认后提供具体、只读且不含秘密的转发提示词，详见 [沟通与协查](docs/agent-guides/communication.md)。

## 开发门禁

- 每个新代码任务先核实现有入口、调用链、业务规则和事务边界，说明方案、影响、兼容风险与自测要求，并发送 [开发准入提醒](docs/agent-guides/workflow.md#开发准入与兼容)。收到当前开发者明确确认后才可改代码；未确认只能只读调研。恢复任务须核实本轮确认记录，范围或规则实质变化须再次确认；用户明确要求的本文件及配套规则文档维护不受代码门禁阻塞。
- 不猜业务规则，不擅改旧入口、接口字段、鉴权、异常语义或兼容行为；不以吞错、静默降级或夹具成功掩盖问题。源码清晰可读，新增注释用简体中文；不顺手扩大重构或把业务值配置化。
- 验证码盾及受保护调用未经阿达明确允许不得修改、移动、删除或绕过；部署前运行 `python tools/check-captcha-shield.py`，禁止重建指纹消除失败。相关任务必读 [保护边界](docs/agent-guides/captcha-crawlers.md) 和 [验证码盾说明](docs/captcha-shield.md)。

## 实施底线

- 当前开发环境为 `http://localhost:8080`，生产为 `https://fishpi.cn`。Java 固定25；未经用户明确要求或同意，不主动执行 Maven 编译。Java/FTL 联调前明确提醒用户通过 IDEA 重新编译或重启并等待确认；JS/SCSS 构建后强刷。环境、`target/classes` 与本地 Latke 陷阱见 [框架专题](docs/agent-guides/environment-framework.md)。
- 前端只改 `.scss` 与非 `min.js` 源码，执行 `yarn run build` 生成产物；同步评估 `skins/classic/pc` 与 `skins/classic/mobile`，不得只修一端。页面卡片保持同级，不嵌套卡片容器。
- 数据库写入必须完整事务提交；新增 Repository 同步 SQL 和 `src/main/resources/repository.json`，模型/仓库名不加 `symphony_` 前缀。框架严格提交、锁序和缓存边界按相关专题执行。
- 输出或整合 SQL 前核对目标库设置。生产默认表前缀为 `symphony_`（`jdbc.tablePrefix=symphony`），字符集及排序规则为 `utf8mb4` / `utf8mb4_0900_ai_ci`；没有相反信息时直接采用这些默认值，无需重复询问。新增表和字段不得擅自使用其他字符集或排序规则。
- 用户要求执行 `pull` 时，先记录拉取前的 `HEAD`；成功后默认以该提交为生产迁移基线，检查该基线到拉取后 `HEAD` 之间新增或修改的全部 `.sql` 文件。用户明确指定其他生产基线时，按该基线到拉取后 `HEAD` 的迁移闭包生成，不凭历史脚本猜测已执行状态。若范围内有 SQL，将相关内容按依赖顺序完整聚合为单个 `.sql` 文件放到桌面，并在回复中给出完整路径。生产库已存在的历史基础 `CREATE TABLE` 不得重复放入执行段，后续结构变更必须用对应的独立迁移 `ALTER`/条件 DDL。桌面脚本必须保留实际可执行 SQL，注释只用于来源、顺序、前置条件和风险说明；必需迁移、可选迁移与只读分析须分段标注，不得把可选或只读项当作必需迁移。若拉取失败，或有证据表明默认库设置或默认基线不适用、且实际值尚未确认，先报告限制，不生成可直接执行的整合脚本。
- 每次审查生成桌面 SQL 后，自动按依赖顺序同步本轮完整的必需迁移到本地 Rhythm 测试库，无需另行确认；目标、凭据与失败处理遵循[本地测试库迁移](docs/agent-guides/environment-framework.md#本地测试库迁移)。此授权仅限本地，不得执行生产 SQL。
- 已提交的历史 SQL 文件不得为后续变更修改、覆盖或追加内容；需要变更时新建带日期的独立 SQL 迁移。已有表结构升级使用可重复执行的 `ALTER TABLE` 或条件 DDL，不得修改旧 `CREATE TABLE`；新表在新迁移中创建。新迁移注明前置迁移、执行顺序和回滚限制。
- 每次成功 `pull` 后，按同一基线核对 `src/main/resources/` 下的 `latke.properties`、`local.properties`、`symphony.properties`。有变更时，将变更配置的人工核对稿与本批 SQL 放在桌面同一个按拉取日期命名的 `YYYY-MM-DD` 文件夹，供用户手动更新生产；细节见[生产配置交付](docs/agent-guides/environment-framework.md#生产配置交付)。
- 新路由默认显式要求登录，匿名入口必须接入验证码盾；旧接口的 Sessions/apiKey 与 V3 Bearer 身份边界不可混用。公开响应、模板和事件使用白名单/脱敏；接口变更须评估鉴权、越权、CSRF、XSS、注入、SSRF、批量滥用及敏感信息泄露，详见 [访问控制](docs/agent-guides/security-access.md)。
- `API.md` 面向所有公众，只写调用方完成操作所需的契约。示例使用占位凭据与虚构数据，禁止披露防护判定、服务端实现和运维细节。新增、修改、删除接口须同步 `API.md` 和 `UPDATE_LOG.md`，影响客户端的契约变更先取得同意。Scalar 开发文档由 Rhythm 的 `/api-docs` 提供，v2 对应旧版及兼容接口，v3 对应当前版本化接口。修改接口时检查中文字段说明，并验证 Maven 自动生成的两版文档，按[接口文档专题](docs/agent-guides/api-contracts.md#scalar-开发文档)逐项核对。

## 验证与提交

- AI 每次在 Rhythm 执行 `git commit` 前（含文档提交、`--amend` 和推送前自动提交）必须先完成暂存，确认检查脚本没有未暂存差异，再运行 `python tools/check-captcha-shield.py --staged`。检查失败或暂存内容随后变更时，必须重新检查通过后才能提交；不得用 `git commit -a` 或带文件路径的提交改变已检查的内容。未经阿达明确允许，不得修改指纹清单、检查脚本或本条门槛来消除失败。
- 提交前完成与范围匹配的自动验证和真实链路核对；代码审查、发布及公开入口改动必须执行适用 [反漏扫检查](docs/agent-guides/security-access.md#反漏扫与安全检查)、验证码盾指纹、JS版本/CDN/source map检查。不适用说明依据，未验证明确保留；夹具、构建或AI检查不能替代人工验收。
- Commit 审查、合并前检查和发布前复核按 [Commit 审查门禁](docs/agent-guides/code-review.md) 执行；其中包含功能兼容、安全、隐私、防护链路、SQL 汇总和证据分级要求。
- 交付列出实际文件与行为、验证命令和结果、未覆盖风险，并提供完整人工测试步骤；前端须开发者亲测PC/移动。阶段完成先报告并等待用户确认，未收到亲测结果只能标“待人工验收”，不得宣称可合入/发布；缺少亲测、检查失败或质量不足按 [交付门禁](docs/agent-guides/workflow.md#测试与交付) 明确“拒绝合入”。
- 每次修改完成并通过适用验证后，AI 必须主动创建本地 commit；完成后可选择性询问用户是否需要 push，未经用户明确同意不得推送。无关工作区改动保留并继续本次任务，结束只提交本次必要改动，告知跳过项；同文件交叉改动按 [提交边界](docs/agent-guides/workflow.md#协作与文档维护) 处理。
- website_v3 前端每次开始修改前先检查分支/差异并 pull 最新代码，保留已有改动；拉取冲突或失败必须显式处理，不得覆盖本地工作或省略失败继续改。修改完成并验证后，须取得用户明确同意，才可推送工作分支并创建 PR；不得直接 push 目标分支，也不自动合并。此项是前端专用约定，后端 Rhythm 沿用原提交/推送流程，细节见 [联调专题](docs/agent-guides/website-v3-integration.md#前端同步与-pr-交付)。
- 用户消息去除首尾空白后仅为 `commit`，即授权提交当前工作区全部未提交内容；仅为 `push`，在 Rhythm 授权先提交全部未提交内容再推送，website_v3 仍走前述 PR 流程，不因此直接 push 目标分支。Rhythm 与 website_v3 分别提交，未明确要求不推送；提交消息必须中文，技术标识可保留英文，开头可加一个 Git emoji，**emoji 后必须加一个空格**，例如 `:memo: 精简项目约定`。

目录、模块入口和全部细节见 [专题索引](docs/agent-guides/README.md)，宠物账号保护的启用前置见 [宠物部署约定](docs/agent-guides/frontend-games.md#宠物账号保护)；旧条目去向见 [迁移对照](docs/agent-guides/migration-map.md)。Claude/Gemini 入口只引用本文件，不另存一套规则。
