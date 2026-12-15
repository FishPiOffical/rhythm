# 开发环境与 Latke 框架

本文件为相关任务实施前必读的项目约定，与根目录 `AGENTS.md` 共同生效；迁移不代表重新验证实现或完成人工验收。文中从项目根出发的代码路径保留原写法。

关联阅读：[历史恢复记录](../local-idea-environment.md)、[环境变更说明](history.md)、[登录凭据](auth-account.md)、[游戏存档](frontend-games.md)。

## 当前环境与历史配置

- 当前开发环境为 `http://localhost:8080`，生产环境为摸鱼派 `https://fishpi.cn`（用户于2026-11-13确认）。可用 Chrome 辅助诊断；JS/SCSS 构建后强制刷新。Java/FTL 联调前须明确提醒用户通过 IDEA 重新编译或重启，确认前不以旧页面行为判断改动无效。本地服务经常读取 `target/classes`，资源未更新时优先同步对应资源或提醒重新编译。
- 在 WSL 环境中不要依赖 git 状态/差异判断工作区是否干净（可能存在异常噪声）；默认按任务目标直接改指定文件，git 清理由用户在 Windows 环境统一处理
- 当前开发地址按用户2026-11-13确认使用8080；旧 `Rhythm Local` 的8081、独立 MySQL容器/3319、IPv4/IPv6分流与临时target仅属历史恢复记录，见 `history.md`、`../local-idea-environment.md`，不得据此覆盖当前环境。向服务发送凭据前核对监听进程及无凭据响应；不停止其他项目。私有配置保持忽略，历史路径 `.idea/rhythm-local/` 由 `LATKE_LOCAL_PROPS` 加载。自动建表不替代正式 SQL 迁移（生成列、索引、种子）；Docker mysql 显式 `--default-character-set=utf8mb4`，读取正文/JSON 用 `--raw` 或 HEX 传输，防止字符集及批量反斜杠转义损坏内容。

## 生产配置交付

- 成功拉取后，以 SQL 使用的同一基线对比到拉取后 `HEAD`。只导出 `src/main/resources/` 下 `latke.properties`、`local.properties`、`symphony.properties` 实际变动的配置；容器、测试副本和本地未提交修改不纳入。没有变化的文件不复制；没有 SQL 时仍按相同方式交付配置差异。
- SQL 和每个有变更的配置核对稿都放在桌面 `YYYY-MM-DD` 文件夹（用户本地的拉取日期）；文件名用提交范围区分同日多次拉取。分别列出新增、删除及修改的键、非敏感旧值和新值，并给出完整路径。只供对照手工更新，不导出可用于整文件覆盖生产的配置，也不自动修改生产。
- 不复制本机或生产的配置文件、凭据和其他秘密；敏感变化只标注键名及需手工核对，具体值不进入核对稿。遵守[文档保密要求](maintenance.md#文档保密要求)。

## 本地测试库迁移

- 审查生成桌面 SQL 后，同轮自动同步该批全部必需段；同批另有修复补充脚本时，主批次在先、补充在后。不执行可选或只读段，不用同步这一步改动桌面生产脚本或生产基线。
- 默认目标为本机回环 `localhost:3306` 的 Rhythm 开发库 `b3log_symphony`，使用本地 `root` 账号；密码只从本机私有配置、凭据存储或当轮安全输入读取，不落到仓库、日志、命令参数或桌面文件。执行前核对项目实际 JDBC 目标及本地监听、库名、表前缀、字符集和迁移前置，不连接生产或其他项目库。
- 涉及停写、旧任务暂停或备份时，先确认满足脚本要求，不擅停其他进程；旧对局和历史数据不能凭假设处理。核对已应用项及其实际结构，不重复执行不可重入段；第一处错误立即停止，说明已执行和未执行的范围。完成后核对实际表、字段、索引和种子记录并报告结果；本地验证不等于生产已迁移或完成验收。

## 目录与框架来源

- 后端：`src/main/java/org/b3log/symphony`（入口 `Server.java`，核心分层 `processor/service/repository/model/util`）。
- 资源：`src/main/resources`（配置、静态资源、`skins` 模板）。
- 前端编译输出：`src/main/resources/css`、`src/main/resources/js`。
- 构建：后端 Maven（`pom.xml`），前端 Gulp（`gulpfile.js`、`package.json`）。
- PR 和 master 的 `rhythm-builder` 用 Java 25 执行 `mvn -B -ntp -DfailIfNoTests=true -Pci clean verify`，一次完成测试和打包。SQLite JDBC 仅供内存数据库测试使用，保持 Maven `test` 作用域，不进入 `target/symphony.zip`。失败用例可在 Actions 任务摘要中查看。
- 本地 Latke 框架源码：`C:\Users\陈辉\IdeaProjects\rhy-latke`（非官方版本，分析框架行为优先对照这里，不要假设与官方仓库一致）。

## 事务与 IoC 陷阱

- `ChatroomProcessor` 到 `ApiV3ChatRedPacketService` 必须请求时获取，不能字段注入：红包服务发布消息又依赖该处理器，Latke 启动会递归溢出。
- `ApiV3TransactionSavepoint`嵌套primitive须检测原owner仍active且TX未换；内层回滚保存点失败已中止根时，外层不可再次碰已关闭连接或覆盖原错。
- 当前Latke JDBC `commit()`会吞掉提交异常；v3幂等/Token/Socket根事务用`ApiV3Transactions.strict`提交，primitive不能绕回原提交。旧注解事务未全局替换，不能仅凭事务结束判定成功；升级jar需重跑提交故障专项。WS回调和后台worker必须显式释放JDBC线程资源，不能依赖HTTP收尾。
- Latke IoC 会通过 Javassist 为每个 `@Singleton` Bean 生成子类代理，因此 `@Singleton` 类不能声明为 `final`；新增或修改 Bean 后需检查这一点，否则生产启动可能只显示 `Latke init failed`。
- 直接以方法引用注册到 `Dispatcher` 的路由处理方法必须是 `public`，因为 Latke 从框架类反射调用它们；普通内部辅助方法不需要公开。新增或修改路由时，核对注册引用与接收单个 `RequestContext` 参数的方法签名，并实际请求入口验证，不能只看编译通过。
- 项目内 Latke 的 `Cookie#setSameSite` 接收字符串（如 `"Strict"`），不是 Netty 枚举；v3 刷新 Cookie 统一经 `ApiV3RefreshCookies` 构造，真实框架类型检查在 token 专项脚本中。

## 原始请求与响应 Cookie

- 捆绑Latke会有损重写getBytes，存档须经同包`ApiV3GameSaveRawBody`读原Netty字节校验，不能换回框架归一化正文；企业认证JPEG/PNG上传也复用该原始字节适配器，测试必须覆盖parseForm真实有损预处理，不能只setBytes注入。 共享ApiV3WriteInputs也必须从原始Netty字节严格解析，不得回退到getBytes；三认证入口用有界重载（4096字节），刷新/退出先同源再验空体/空对象，格式拒绝不得消费或清Cookie；捆绑Latke会把入站Cookie预填到响应且丢属性，全局Before须先用ApiV3RefreshCookies移除fp_v3_refresh响应副本，只有认证端点显式签发/清除；隔离HTTP夹具须写真实Netty buffer并覆盖parseForm。允许空体的阅读登记同样须校验原始Netty字节：Latke遇非法JSON可能清空getBytes，不能据此当成真正空请求；回归须实际parseForm。

## 路由与请求阶段

- Latke 路由存在静态段被相邻动态段截获的风险（如 `/article/{id}/revisions/list` 可能进入 `/article/{id}/revisions/{revisionId}`）；新增相邻路由时需避免路径歧义，或在处理方法中显式识别保留字。
- `BeforeRequestHandler` 通过 `Dispatcher.startRequestHandler` 在路由中间件前执行；该阶段 `query/form/cookie` 已由 latke-core 解析，可直接读取请求参数与 Cookie。
- `BeforeRequestHandler` 获取当前用户优先用 `UserQueryService#getCurrentUser(request)`（底层 `Sessions.currentUser(request)`）；`Sessions.getUser()` 仅读取 ThreadLocal，未 `Sessions.setUser(...)` 前通常为 `null`。

## 模板数据兼容

- Freemarker + `org.json` 兼容约束：顶层放进 dataModel 的 `List/JSONArray` 可直接 `#list`，但挂在 `JSONObject` 字段里的嵌套 `JSONArray/Iterable` 在 FTL 中可能被包装成非序列；这类数据优先展开成固定字段，或改为顶层列表再渲染。
