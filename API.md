# 摸鱼派 API 文档

- [API v3](#api-v3)
  - [账号与授权](#账号与授权) · [文章与评论](#文章与评论) · [聊天与通知](#聊天与通知) · [社区与个人资料](#社区与个人资料) · [积分与权益](#积分与权益) · [文件与工具](#文件与工具) · [游戏](#游戏) · [管理接口](#管理接口)

- [旧版及兼容 API](#旧版及兼容-api)
  - [接入与鉴权](#接入与鉴权) · [帖子与专栏](#帖子与专栏) · [消息与聊天室](#消息与聊天室) · [用户与社区](#用户与社区) · [鱼游与工具](#鱼游与工具)

网页登录后可打开 [Scalar API 开发文档](/api-docs)。在页面上切换 **v3（当前接口）** 和 **v2（旧版及兼容接口）**，或下载对应的 OpenAPI 文件。旧版接口沿用正文中的原始地址。

## API v3

`/api/v3` 提供版本化 Web API，也支持已登记的第三方应用通过 OAuth 授权接入。除下文 OAuth 授权接口外，响应使用统一信封：

```json
{ "code": 0, "msg": "", "data": {} }
```

成功时 `code` 为 `0`。失败时 `data` 为 `null`，并结合 HTTP 状态码与 `code`、`msg` 处理错误。资源 ID 均为字符串，时间字段默认使用毫秒时间戳；自然日等其他格式以各接口字段说明为准。

> 第三方网页调用 V3 业务接口时，请使用 `Authorization: Bearer`，并将 fetch 的 `credentials` 设为 `omit`（Axios 不启用 `withCredentials`）。第三方 OAuth 换码与撤销请求同样不携带站点 Cookie，浏览器来源须符合该应用已登记的回调地址。第一方网站沿用网页登录方式；原生及服务端客户端调用方式不变。

> 支持Idempotency-Key的写接口遇到连接中断或服务端错误时，应使用原键和原请求体重试，不要为同一次操作换新键。

> v3 JSON业务写入请使用标准UTF-8 JSON对象，不接受单引号、重复字段、损坏JSON或无效UTF-8；非法JSON返回400，正文超限返回413，错误媒体类型返回415。只有明确允许省略正文的接口可提交真正空体；正常空对象及业务字段仍按各接口约定校验。

> V3 请求需要人机验证时返回 HTTP 403，`code` 为 `captcha_required`，`data` 为 `null`。这与 HTTP 401 登录失效不同，重新登录不能代替人机验证。客户端应合并同时出现的验证请求，服务端确认通过后再恢复原请求；写操作沿用原请求体及适用的 Idempotency-Key，不能因网络错误或未知提交结果自动重发。

`POST /api/v3/auth/session` 供第一方网页使用当前会话 Cookie 查询登录状态。

- 返回 `data.linked: false`（布尔值）时，请求携带刷新 Cookie，但当前没有新旧站绑定会话。这个结果不确认刷新 Cookie 有效，也不表示已退出。
- 已确认绑定会话时，返回字符串 `data.userId` 和 `data.revision`；未确认有效会话且未进入前述未绑定分支时，两字段均为 `null`。

### 账号与授权

#### 注册与登录

##### 提交访问人机验证

`POST /validateCaptcha`

提交极验4交互结果，成功后可重试受限的 V3 请求。此入口沿用独立响应格式，不使用 V3 信封；它也不替代注册、找回密码、联系方式或宠物操作各自要求的验证。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| captcha | 极验4结果序列化后的JSON字符串，含 lot_number、captcha_output、pass_token、gen_time | <组件结果JSON字符串> |

请求示例：

```bash
curl 'https://fishpi.cn/validateCaptcha' \
  -H 'Content-Type: application/json' \
  --data '{"captcha":"<组件结果JSON字符串>"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 服务端确认通过为0，验证失败为-1 | 0 |

> 验证失败或验证服务异常时保持受限，取消组件交互也不会解除限制。组件使用公开 captchaId 初始化；受限前可通过账号验证组件接口获取并保留该公开标识。提交验证须与被限制的请求经过相同的网络出口；服务端预取与浏览器访问应分别处理验证结果。仍受其他访问限制时，以后续请求的实际错误为准。

##### 查询账号验证组件

`GET /api/v3/auth/captcha-options`

获取账号流程使用的验证组件标识，用于初始化极验4组件。

请求：无参数。

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/auth/captcha-options'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 验证组件信息 | {} |
| - provider | 组件类型，固定 geetest4 | geetest4 |
| - captchaId | 初始化组件使用的公开标识 | your-captcha-id |

> 完成组件交互后，将返回的 lot_number、captcha_output、pass_token、gen_time 四个字符串组成 JSON，再序列化为 captcha 字符串传给短信申请接口。组件配置不可用时返回 HTTP 503。

##### 查询注册选项

`GET /api/v3/auth/registration-options`

查询当前注册状态、邀请码要求及注册表单的用户名长度和角色选项。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| referral | 可选，邀请人用户名，去除首尾空白后最多64个字符 | username |

请求示例：

```bash
curl --get 'https://fishpi.cn/api/v3/auth/registration-options' \
  --data-urlencode 'referral=username'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 注册选项 | {} |
| - mode | open 开放、invitation 邀请注册、closed 关闭 | invitation |
| - enabled | 是否开放注册 | true |
| - inviteCodeRequired | 是否需要邀请码；关闭注册时为 false | true |
| - referralAccepted | 提供的邀请人是否具有邀请链接资格；关闭注册时为 false | false |
| - username | 用户名长度要求 | {} |
| -- minLength | 最小长度 | 1 |
| -- maxLength | 最大长度 | 64 |
| - appRoles | 可选注册角色 | [] |
| -- value | 角色值：0 程序员、1 设计师 | 0 |
| -- label | 角色名称 | 程序员 |

> 邀请注册模式下，有效邀请链接可免填邀请码；关闭注册时邀请链接也不能注册。邀请人不存在或没有邀请资格时 referralAccepted 为 false，用户名格式不合法返回 HTTP 422。查询结果供表单展示，最终以提交时的状态为准。

##### 申请注册短信

`POST /api/v3/auth/registration/request`

完成账号验证组件交互后申请注册短信，收到验证码后调用完成注册接口。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userName | 用户名，1–64位英文字母、数字或连字符，不允许保留名称 | Fresh-Name |
| userPhone | 手机号，11位数字且以1开头 | PHONE_NUMBER |
| captcha | 极验4结果的JSON字符串，最多4096个UTF-8字节；四个字段均为非空字符串 | {"lot_number":"...","captcha_output":"...","pass_token":"...","gen_time":"..."} |
| invitecode | 可选，16位英文字母或数字；邀请注册且没有有效邀请链接时必填 | INVITE_CODE |
| referral | 可选，已激活的其他用户的用户名，最多64字符 | username |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/registration/request' \
  --header 'Content-Type: application/json' \
  --data '{"userName":"Fresh-Name","userPhone":"PHONE_NUMBER","captcha":"{\"lot_number\":\"...\",\"captcha_output\":\"...\",\"pass_token\":\"...\",\"gen_time\":\"...\"}","invitecode":"INVITE_CODE","referral":"username"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 申请结果 | {} |
| - accepted | 申请已受理，不表示短信已经到达 | true |

> 请求为JSON，最多8192字节，只接受表中字段，不接受查询参数。开放注册、邀请链接和邀请码三种方式均须提交极验结果。开放注册时忽略邀请码；邀请注册时，具有邀请链接资格的邀请人可免填邀请码，显式填写的邀请码仍须有效。显式提供的 referral 须为已激活的其他用户，是否免填邀请码仍取决于邀请链接资格。
>
> 验证码有效期一天；邀请码为该手机号预留一天，同手机号重发可续期，其他手机号在预留到期前不能使用。完成注册时请沿用申请时的邀请人；用户名或邀请信息变化后重新获取验证码。
>
> 注册关闭返回HTTP 403；字段、极验、邀请人或邀请码无效返回422；用户名已占用、手机号不可用、邀请码已被预留或注册信息变化返回409；请求过于频繁返回429；暂时无法受理返回503。发送后如果注册状态发生变化，可能收到无法用于完成注册的短信，请以接口结果为准。本接口不自动登录，也不支持 Idempotency-Key；请勿在超时后自动反复申请短信。

##### 完成注册

`POST /api/v3/auth/registration/complete`

为已申请注册短信的手机号设置密码和角色，激活账号。成功后使用登录接口获取访问令牌。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userPhone | 注册短信对应的当前手机号，11位数字 | PHONE_NUMBER |
| code | 注册短信验证码，6位数字 | VERIFICATION_CODE |
| userPassword | 密码的32位小写MD5 | PASSWORD_MD5 |
| userAppRole | 可选，0 程序员、1 设计师，默认0；使用JSON数字 | 0 |
| mbti | 可选，最多32字符；沿用资料页格式，转为大写，不符合格式时保存为空 | INFJ-T |
| referral | 可选，邀请人用户名，去除首尾空白后最多64字符 | username |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/registration/complete' \
  --header 'Content-Type: application/json' \
  --data '{"userPhone":"PHONE_NUMBER","code":"VERIFICATION_CODE","userPassword":"PASSWORD_MD5","userAppRole":0,"mbti":"INFJ-T","referral":"username"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 注册结果 | {} |
| - userId | 新注册用户ID，字符串 | 1630000000000 |
| - registered | 注册完成 | true |

> 参数仅放在 JSON 请求体中，不接受查询参数、userId 或其他未列出字段，请求体最多4096字节。referral 只能使用用户名允许的字母、数字和连字符，邀请人不存在时没有邀请链接奖励；完成时请使用申请短信时的邀请信息，名称或邀请信息变化后请重新获取验证码；MBTI支持16种类型及可选的-A、-T后缀。注册完成保留原有初始积分、邀请链接及邀请码奖励规则。已激活账号不能重复注册，验证码成功后不能重复使用。
>
> 注册关闭返回 HTTP 403；验证码无效、过期、用途不符或与注册资料不符返回422；用户名已被占用或注册信息变化返回409；请求过于频繁返回429；暂时无法完成返回503。本接口不自动登录，也不提供 Idempotency-Key 回执。响应丢失时先尝试登录，避免把已激活账号当成新注册再次提交。

##### 申请找回密码短信

`POST /api/v3/auth/password-reset/request`

完成账号验证组件交互后，申请找回密码短信。手机号符合账号使用条件时发送，随后调用完成密码重置接口。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userPhone | 当前手机号，11位数字 | PHONE_NUMBER |
| captcha | 极验4结果的JSON字符串，最多4096个UTF-8字节；四个字段均为非空字符串 | {"lot_number":"...","captcha_output":"...","pass_token":"...","gen_time":"..."} |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/password-reset/request' \
  --header 'Content-Type: application/json' \
  --data '{"userPhone":"PHONE_NUMBER","captcha":"{\"lot_number\":\"...\",\"captcha_output\":\"...\",\"pass_token\":\"...\",\"gen_time\":\"...\"}"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 申请结果 | {} |
| - accepted | 申请已受理，不表示手机号一定对应可用账号或短信已到达 | true |

> 请求体最多8192字节，只接受表中字段，不接受查询参数。验证失败或字段不合法返回 HTTP 422；请求过于频繁返回429；申请暂不可用返回503。受理结果不包含账号可用性或服务商发送结果；请收到短信后再提交6位验证码，验证码有效期一天。本接口不支持 Idempotency-Key；每次申请独立处理，请勿在超时后自动反复申请。

##### 完成密码重置

`POST /api/v3/auth/password-reset/complete`

使用已收到的找回密码短信验证码设置新密码。成功后请重新登录；已签发的 v3 访问令牌、刷新令牌及尚未完成的授权需要重新获取。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userPhone | 接收验证码的当前手机号，11位数字 | PHONE_NUMBER |
| code | 找回密码短信验证码，6位数字 | VERIFICATION_CODE |
| userPassword | 新密码的32位小写MD5 | PASSWORD_MD5 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/password-reset/complete' \
  --header 'Content-Type: application/json' \
  --data '{"userPhone":"PHONE_NUMBER","code":"VERIFICATION_CODE","userPassword":"PASSWORD_MD5"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 重置结果 | {} |
| - changed | 密码已修改 | true |

> 参数放在 JSON 请求体中，不接受查询参数；请求体最多4096字节，仅接受表中字段。验证码一次有效，错误、过期或用途不符返回 HTTP 422。请求过于频繁返回 HTTP 429，暂时无法完成返回 HTTP 503。本接口不自动登录，也不提供 Idempotency-Key 回执；响应丢失时可尝试使用新密码登录，或重新获取验证码。

##### 登录

> 网站客户端统一使用本节登录、刷新和退出接口；旧 `POST /__fp/page-auth` 转换入口已停止提供，已有集成请迁移。

> 新版网页入口为 https://new.fishpi.cn/，原 yui.fishpi.cn 已停用。

`POST /api/v3/auth/login`

用于 website_v3 登录并获取短期访问令牌。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| nameOrEmail | 用户名或邮箱 | username |
| userPassword | 密码的 32 位小写 MD5 | PASSWORD_MD5 |
| mfaCode | 两步验证码，未启用时可不传 | VERIFICATION_CODE |
| deviceId | 可选 UUID v4 设备提示；服务端以签名设备 Cookie 识别网站设备 | 随机 UUID v4 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/login' \
  --header 'Content-Type: application/json' \
  --data '{"nameOrEmail":"username","userPassword":"PASSWORD_MD5"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.accessToken | Bearer 访问令牌 | 字符串 |
| data.tokenType | 固定为 `Bearer` | 字符串 |
| data.expiresIn | 访问令牌有效秒数 | 整数 |
| data.refreshExpiresIn | 刷新登录状态有效秒数 | 整数 |
| data.scope | 已授予权限 | 字符串 |

> 启用两步认证的账号首次请求会返回 `mfa_required`，携带 `mfaCode` 后再次登录。

> 密码登录成功后记录最近登录时间；登录失败、刷新登录状态和普通读取不会更新该时间。

> 请求体最多4096字节，使用标准UTF-8 JSON对象，仅接受表中的字符串字段；非法JSON返回400，未知字段或非字符串值返回422，超限413，错误媒体类型415。

##### 查看已授权应用

`GET /api/v3/me/security/authorizations`

第一方网站使用本人的 `profile.read` 权限查看第三方应用。相同应用的多次授权合并展示。

```bash
curl 'https://fishpi.cn/api/v3/me/security/authorizations' --header 'Authorization: Bearer <access_token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功状态 | 0 |
| data | 授权信息 | `{...}` |
| - list | 已授权应用列表 | `[]` |
| -- id | 本次授权编号，撤销时原样传入 | `application.snapshot` |
| -- name | 应用名称 | 示例应用 |
| -- scopes | 仍然有效的权限 | `["profile.basic"]` |
| -- lastActiveAt | 最近授权、访问或续期时间，毫秒时间戳 | 1795000000000 |

##### 解除应用授权

`DELETE /api/v3/me/security/authorizations/{id}`

第一方网站使用本人 `settings.write` 权限解除该应用的所有当前授权。无请求体。授权已变更时返回 409，请重新获取列表；如有尚未确认的授权申请，请勿继续确认。应用没有有效授权或待确认申请时，重复解除返回成功。

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 授权列表返回的操作编号 | `application.snapshot` |

```bash
curl -X DELETE 'https://fishpi.cn/api/v3/me/security/authorizations/{id}' --header 'Authorization: Bearer <access_token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功状态 | 0 |
| data | 操作结果 | `{...}` |
| - revoked | 已解除授权 | true |

##### 查看网页登录设备

`GET /api/v3/me/security/devices`

请求：第一方已绑定网页设备的 Bearer，权限为 `profile.read`。

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/security/devices' --header 'Authorization: Bearer <access_token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.list | 本人的有效网页登录设备，按最近活动排序 | 数组 |
| - id | 本次可退出的设备编号，原样用于退出请求 | 字符串 |
| - label | 浏览器和系统名称 | Safari · iPhone |
| - lastActiveAt | 该设备仍有效的登录会话中，最近一次登录、续期或访问的毫秒时间戳；访问时间按分钟记录 | 1795000000000 |
| - current | 是否为发起请求的设备 | true |

> 同一浏览器的多个标签和新旧网站共享设备；第三方应用的授权独立管理。已有绑定的浏览器在后续会话核验时显示为「早期网页登录」，未能核实归属的历史登录不会列入。

##### 退出其他网页登录设备

`DELETE /api/v3/me/security/devices/{deviceId}`

请求：第一方已绑定网页设备的 Bearer，权限为 `settings.write`。

| Key | 说明 | 示例 |
| --- | --- | --- |
| deviceId | 路径参数，使用列表返回的本次设备编号 | data.list 中的 id |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/me/security/devices/<deviceId>' --header 'Authorization: Bearer <access_token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.revoked | 指定的有效登录已清除，重复请求可安全返回 | true |

> 退出当前设备返回 409 `current_device`。设备重新登录后旧编号返回 409 `device_changed`，须重新读取列表并确认。操作只影响当前账号在所选浏览器上的网页登录。

##### 刷新登录状态

`POST /api/v3/auth/refresh`

用于同域 website_v3 恢复登录状态。刷新凭据校验和轮换成功后，服务端续期当前账号的来源 IP 租约，不清除已触发的人机验证或 IP 封禁。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| 无 | 浏览器自动携带登录 Cookie | - |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/refresh'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.accessToken | 新的 Bearer 访问令牌 | 字符串 |
| data.expiresIn | 访问令牌有效秒数 | 整数 |
| data.refreshExpiresIn | 刷新登录状态有效秒数 | 整数 |

> 可省略正文；提交正文时仅接受 `Content-Type: application/json` 的空对象 `{}`，最多4096字节。非法JSON返回400，非空对象字段返回422，超限413，错误媒体类型415。

> 刷新成功后浏览器使用新的登录 Cookie。请勿重复使用刷新前的 Cookie；重复使用会使本次登录失效，需要重新登录。 账号已停用、未激活或不存在时返回 HTTP 401，不能继续刷新。

> 缺少刷新 Cookie 或刷新凭据失效时返回 HTTP 401。登录存储暂时不可用时返回 HTTP 503，保留刷新 Cookie。

##### 退出登录

`POST /api/v3/auth/logout`

结束当前浏览器的 v3 登录状态。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| 无 | 浏览器自动携带登录 Cookie | - |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/auth/logout'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 空对象 | {} |

> 服务端完成退出处理后，本次登录下的访问令牌不再可用；其他独立登录不受影响。

> 可省略正文；提交正文时仅接受 `Content-Type: application/json` 的空对象 `{}`，最多4096字节。非法JSON返回400，非空对象字段返回422，超限413，错误媒体类型415。

##### 当前用户

`GET /api/v3/me`

读取当前登录用户的基础资料。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 用户 ID | 字符串 |
| data.userName | 用户名 | 字符串 |
| data.userNickname | 昵称 | 字符串 |
| data.userAvatarURL | 头像地址 | 字符串 |
| data.userIntro | 个人简介 | 字符串 |
| data.userURL | 个人主页链接 | 字符串 |
| data.userPoint | 积分 | 整数 |
| data.userGuideStep | 新手引导进度 | 整数 |
| data.isAdmin | 当前账号为管理员且使用网站第一方访问令牌时为 true | 布尔值 |
| data.capabilities.chatRevokeOthers | 第一方网页账号是否具有旧站聊天室管理撤回权限；管理员、OP、纪律委员为 true | 布尔值 |
| data.capabilities.viewArticleHistory / data.capabilities.viewCommentHistory | 第一方网页账号当前角色是否获授文章 / 评论历史查看权限；作者自己的历史仍由资源接口单独校验 |  |
| data.capabilities.canAccessAdmin | 第一方网页账号当前角色是否获授旧后台入口权限 menuAdmin | 布尔值 |
| data.userRole / data.userRoleId | 角色显示名 / 角色 ID，仅供展示与识别 |  |
| data.userNo / data.userAppRole | 用户编号 / 社区角色 |  |
| data.userCity | 公开城市，位置未公开时为空字符串 | 字符串 |
| data.userOnlineFlag / data.onlineMinute | 在线标记 / 累计在线分钟数 |  |
| data.userLatestLoginTime | 最后登录时间，Unix 毫秒时间戳。仅第一方网站令牌读取本人资料且有登录记录时返回 | 整数 |

> 返回当前账号资料；账号不再有效或已删除时，原访问令牌也会返回 HTTP 401。
>
> capabilities 仅是网站入口提示，不代替资源接口的当前鉴权；第三方访问令牌的以上能力均为 false，不扩大其 OAuth 授权。角色名称和 ID 仅用于展示，不能据此推导管理权限。历史查看与后台入口取当前角色的真实权限配置，权限回收后重新读取即更新；isAdmin 仍只代表管理员，不包含 OP 或纪律委员。

##### 记录本人当天使用新版网页

`PUT /api/v3/me/frontend-usage`

供新版网页记录当前登录账号当天的使用。同一账号当天多次打开、刷新或换设备使用新版，在新版人数中只计一次。当天也使用过经典版的账号会同时计入两个站点，在两站合计中只计一次。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 新版网页当前账号的第一方 Bearer 访问令牌，需 `profile.read` 权限 | Bearer TOKEN |
| Origin | 必填请求头，由浏览器提供新版网页来源 | https://new.fishpi.cn |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/frontend-usage' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Origin: https://new.fishpi.cn'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.date | 已计入统计的北京时间自然日，格式为 YYYY-MM-DD | 2026-12-01 |

> 请求无正文。成功返回 HTTP 200；收到成功回执后再标记当日已记录。未登录返回 401，使用第三方令牌或不受支持的来源返回 403。

##### 查看本人的 2026 年报或预约状态

`GET /api/v3/me/yearbook/2026`

仅供第一方网页查询本人进度。打开页面不会自动预约。按北京时间，2026 年 12 月 13 日零点起可预约，12 月 31 日 10 点起可查看已完成的年报。错过预约也可在开放后申请生成。

请求头：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer 访问令牌，需 `profile.read` 权限 | Bearer TOKEN |

```bash
curl 'https://fishpi.cn/api/v3/me/yearbook/2026' \
  --header 'Authorization: Bearer TOKEN'
```

响应字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.year | 年报年份 | 2026 |
| data.serverTime | 服务器当前时间，Unix 毫秒 | 1798686000000 |
| data.bookingAt | 开始预约时间，Unix 毫秒 | 1797091200000 |
| data.opensAt | 开放查看时间，Unix 毫秒 | 1798682400000 |
| data.endAt | 全年统计的结束边界，不含此时刻，Unix 毫秒 | 1798732800000 |
| data.state | upcoming 尚未开放预约，available 可申请，reserved 已预约待开放，queued 排队中，ready 可查看 | ready |
| data.asOf | 仅 ready 返回。本次统计的结束边界，不含此时刻，Unix 毫秒 | 1798682400000 |
| data.report | 仅 ready 返回的本人年度统计 | 对象 |
| data.report.joinedAt | 可确认时返回的注册时间，Unix 毫秒 | 1735651200000 |
| data.report.activeDays | 有活跃记录的天数 | 180 |
| data.report.longestStreak | 最长连续活跃天数 | 19 |
| data.report.checkins | 按北京时间去重的签到天数 | 112 |
| data.report.articles | 有效公开署名文章数 | 8 |
| data.report.comments | 有效公开署名评论数 | 43 |
| data.report.breezemoons | 本人发布的有效清风明月条数 | 3 |
| data.report.reads | 记录过阅读的不同长文篇数 | 11 |
| data.report.reactions | 发出且仍然保留的表态数 | 23 |
| data.report.repliesReceived | 他人在本人公开文章下发表且保留的公开评论数 | 16 |
| data.report.packetsSent | 新版红包记录中的发放次数 | 5 |
| data.report.petTrips | 已结算的宠物外出次数 | 12 |
| data.report.parkingTrips | 发起的停车次数 | 28 |
| data.report.partnerTrades | 本人作为搭子被雇佣的次数 | 6 |
| data.report.cultivationDays | 修仙中领取普通怪、首领或奇遇奖励的天数 | 7 |
| data.report.messages | 可统计时返回的公共聊天室留存发言数 | 108 |
| data.report.chatDays | 可统计时返回的聊天室发言天数 | 50 |
| data.report.chatHour | 有发言且可统计时返回的最常发言小时，北京时间 0 至 23 | 14 |
| data.report.chatPhrases | 可选，最常说的 1 至 3 句短语。按次数从多到少排列，次数相同时先说过的排在前面。第一句是年度口头禅 | 数组 |
| - text | 短语文本，1 至 40 个 Unicode 码点 | 下班了吗？ |
| - count | 本人说过这句话的次数，至少 2 次 | 17 |
| data.report.chatEmoji | 可选，出现次数最多的表情 | 对象 |
| - text | 一个 Unicode 表情或站内表情别名，最多 64 个 UTF-16 代码单元 | 😂 |
| - count | 表情在发言中出现的总次数，至少 1 次 | 28 |
| data.report.chatLateAt | 可选，夜里最晚一次发言的 Unix 毫秒时间戳。比较北京时间 22:00 至次日 05:59 的时刻，凌晨排在前夜之后，同一时刻取首次记录 | 1784054160000 |

> 这三项只统计本人在公共聊天室留存的普通发言，排除图片、链接、引用、红包等卡片和系统消息。无符合条件的记录、旧版年报未统计或未能在统计预算内完成时，省略对应字段。发言总数、发言天数和最常发言时段仍按原口径统计。
>
> 年报仅本人可见。请将短语当作纯文本展示。分享时默认不带原话，只有本人明确选中并确认后才可公开口头禅。

> 所有统计按北京时间自然年计算。若 `asOf` 早于 `endAt`，这是截至当前统计进度的版本。元旦后再次读取可查看补齐后的全年版本。缺省项表示无法统计，不能视作零。未登录返回 401，第三方令牌或缺少权限返回 403。

##### 预约或申请生成本人的 2026 年报

`PUT /api/v3/me/yearbook/2026/reservation`

仅在本人点击预约或生成时调用。无请求体，重复申请只保留一份年报。断线后可先查询进度，仍需重试时沿用同一 Idempotency-Key。

请求头：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer 访问令牌，需 `settings.write` 权限 | Bearer TOKEN |
| Idempotency-Key | 必填请求头，本次申请的幂等键 | yearbook-2026-example |

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/yearbook/2026/reservation' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: yearbook-2026-example'
```

响应字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.year | 已受理的年报年份，最新状态请重新读取本人年报 | 2026 |

> 未到预约时间返回 409 `yearbook_not_open`，未登录返回 401，第三方令牌或缺少权限返回 403，幂等键缺失或格式错误返回 422。

#### API v3 第三方授权

应用需先登记 client_id、允许的权限及完整回调地址。支持 HTTPS；开发环境支持 HTTP 回环地址；原生应用支持预登记的反向域名专用 scheme，例如 `com.example.app:/oauth2redirect`。回调地址含端口、路径和查询参数必须精确匹配，不允许片段、用户凭据及预置 OAuth 响应参数。

本模块采用授权码与 PKCE S256，不接收 apiKey。授权页返回 HTML，授权决定返回 HTTP 303，令牌及撤销响应为直接 JSON，不使用 code/msg/data 信封。错误 JSON 包含 error、error_description；参数错误为 HTTP 400，凭据或来源不受支持为 401/403，媒体类型错误为 415，请求过频为 429，暂时不可用为 503。

旧 OpenID 授权使用已登记的回调地址，用户资源接口需要有效 Bearer 令牌及对应 scope。

##### 读取本人授权资料

`GET /api/v3/open/me`

第三方应用使用本次授权的访问令牌。仅返回已授权的字段，不包含联系方式、积分流水或会员设置。以下权限可以独立申请，缺少全部三项权限时返回 403。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 已获用户授权的 Bearer 令牌 | Bearer YOUR_ACCESS_TOKEN |

```bash
curl 'https://fishpi.cn/api/v3/open/me' --header 'Authorization: Bearer <access_token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功状态 | 0 |
| data | 已授权字段 | `{...}` |
| - id | profile.basic，用户编号，按字符串处理 | `"1234567890123"` |
| - nickname | profile.basic，昵称 | 示例用户 |
| - avatarUrl | profile.basic，头像地址 | https://example.com/avatar.png |
| - balance | points.balance.read，当前积分余额 | 100 |
| - membership | membership.read，会员状态 | `{...}` |
| -- active | 会员是否有效 | true |
| -- levelCode | 会员等级，无有效会员时为空字符串 | VIP |

> 文章、评论、聊天记录、签到情况和积分记录的授权互相独立。通知沿用 `notifications.read` 权限和 `/api/v3/me/notifications`。各项读取均需用户同意，资料权限不会自动包含其他权限。

##### 授权读取文章列表

`GET /api/v3/open/articles`

申请 `articles.read` 后使用用户的访问令牌。参数、响应字段和可见范围同下文的 `/api/v3/articles`。

```bash
curl 'https://fishpi.cn/api/v3/open/articles' --header 'Authorization: Bearer <access_token>'
```

##### 授权读取文章评论

`GET /api/v3/open/articles/{articleId}/comments`

申请 `comments.read` 后使用用户的访问令牌。参数、响应字段和可见范围同下文的 `/api/v3/articles/{articleId}/comments`。

```bash
curl 'https://fishpi.cn/api/v3/open/articles/1234567890/comments' --header 'Authorization: Bearer <access_token>'
```

##### 授权读取文章详情

`GET /api/v3/open/articles/{articleId}`

申请 `articles.read` 后使用用户的访问令牌。参数、响应字段和可见范围同下文的 `/api/v3/articles/{articleId}`。

```bash
curl 'https://fishpi.cn/api/v3/open/articles/1234567890' --header 'Authorization: Bearer <access_token>'
```

##### 授权读取聊天记录

`GET /api/v3/open/chat/messages`

申请 `chat.read` 后使用用户的访问令牌。参数、响应字段和可见范围同下文的 `/api/v3/chat/messages`。

```bash
curl 'https://fishpi.cn/api/v3/open/chat/messages' --header 'Authorization: Bearer <access_token>'
```

##### 授权读取签到情况

`GET /api/v3/open/me/checkin`

使用用户的 `checkin.read` 访问令牌，无查询参数。

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.date | 当日日期，格式为 `yyyyMMdd` | `"20261216"` |
| data.checkedIn | 当日是否签到 | true |
| data.streak | 连续签到天数 | 5 |

```bash
curl 'https://fishpi.cn/api/v3/open/me/checkin' --header 'Authorization: Bearer <access_token>'
```

##### 授权读取积分记录

`GET /api/v3/open/me/points`

使用用户的 `points.history.read` 访问令牌。仅返回变动记录，不含余额或备注。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 页码，从 1 开始 | 1 |
| size | 每页数量，最多 50 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.list | 变动记录 | 数组 |
| - time | 毫秒时间戳 | 1795000000000 |
| - amount | 积分数量 | 10 |
| - type | 类型编号 | 1 |
| - operation | 变动方向 | 字符串 |
| - displayType | 类型名称 | 字符串 |
| data.pagination.p | 当前页 | 1 |
| data.pagination.size | 每页数量 | 20 |
| data.pagination.total | 总条数 | 1 |
| data.pagination.pageCount | 总页数 | 1 |

```bash
curl 'https://fishpi.cn/api/v3/open/me/points' --header 'Authorization: Bearer <access_token>'
```

##### 打开授权页面

`GET /api/v3/oauth/authorize`

在浏览器打开此地址，用户登录后查看应用、账号和申请权限，再明确选择允许或拒绝。允许与拒绝均回到登记地址，并原样带回 state；拒绝时返回 error=access_denied，不生成授权码。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| response_type | 固定为 code | code |
| client_id | 已登记应用 ID | example_app |
| redirect_uri | 完整登记回调地址 | https://example.com/callback |
| scope | 空格分隔的申请权限，必须在应用允许范围内 | content.read profile.read |
| state | 可选，客户端生成并在回调中核对，最多 1024 个 UTF-8 字节 | random-state |
| code_challenge | code_verifier 的 SHA-256 摘要，Base64URL 无填充编码 | PKCE_CHALLENGE |
| code_challenge_method | 固定为 S256 | S256 |

请求示例：

```bash
curl --get 'https://fishpi.cn/api/v3/oauth/authorize' \
  --data-urlencode 'response_type=code' --data-urlencode 'client_id=example_app' \
  --data-urlencode 'redirect_uri=https://example.com/callback' \
  --data-urlencode 'scope=content.read profile.read' --data-urlencode 'state=random-state' \
  --data-urlencode 'code_challenge=PKCE_CHALLENGE' --data-urlencode 'code_challenge_method=S256'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| HTML | 授权页面；未登录时为登录引导，HTTP 401 | 应用名、账号与权限列表 |

> 上例用于构造地址，实际授权应由用户在浏览器完成。code_verifier 应由客户端随机生成并保留，长度 43–128，仅使用字母、数字和 `-._~`。

##### 提交授权决定

`POST /api/v3/oauth/consent`

由授权页提交用户的明确选择，使用 application/x-www-form-urlencoded。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| request | 授权页提供的请求标识，10 分钟内有效 | REQUEST |
| proof | 授权页提供的确认凭据 | PROOF |
| decision | 允许 approve 或拒绝 deny | approve |
| csrfToken | 授权页提供的表单令牌 | FORM_TOKEN |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/oauth/consent' \
  --cookie cookies.txt --header 'Origin: https://fishpi.cn' \
  --data-urlencode 'request=REQUEST' --data-urlencode 'proof=PROOF' \
  --data-urlencode 'decision=approve' --data-urlencode 'csrfToken=FORM_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Location | HTTP 303 回调地址；允许时带 code，拒绝时带 error=access_denied；带回非空 state | https://example.com/callback?code=CODE&state=random-state |

> 此示例仅供调试表单；客户端应让用户操作授权页。决定只能提交一次，不能切换或重放。授权码有效期为 5 分钟。

##### 换取或刷新令牌

`POST /api/v3/oauth/token`

使用 application/x-www-form-urlencoded。授权码换取令牌，或使用 refresh_token 轮换令牌；不发送 Authorization 请求头。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| grant_type | authorization_code 或 refresh_token | authorization_code |
| client_id | 已登记应用 ID | example_app |
| code | 换码时必填，授权回调提供 | CODE |
| redirect_uri | 换码时必填，与授权请求完全一致 | https://example.com/callback |
| code_verifier | 换码时必填，生成 challenge 时保留的原串 | PKCE_VERIFIER |
| refresh_token | 刷新时必填 | REFRESH_TOKEN |
| scope | 仅刷新时可选，空格分隔，只能缩小已有权限 | content.read |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/oauth/token' \
  --data-urlencode 'grant_type=authorization_code' --data-urlencode 'client_id=example_app' \
  --data-urlencode 'code=CODE' --data-urlencode 'redirect_uri=https://example.com/callback' \
  --data-urlencode 'code_verifier=PKCE_VERIFIER'

curl --request POST 'https://fishpi.cn/api/v3/oauth/token' \
  --data-urlencode 'grant_type=refresh_token' --data-urlencode 'client_id=example_app' \
  --data-urlencode 'refresh_token=REFRESH_TOKEN' --data-urlencode 'scope=content.read'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| access_token | 访问令牌，业务请求使用 Authorization: Bearer | ACCESS_TOKEN |
| token_type | 固定 Bearer | Bearer |
| expires_in | 访问令牌有效秒数 | 900 |
| refresh_token | 新刷新令牌，妥善保存并替换旧值 | REFRESH_TOKEN |
| refresh_expires_in | 刷新令牌有效秒数 | 2592000 |
| scope | 本次授予的权限 | content.read profile.read |

> 授权码及刷新令牌均只能消费一次。使用正确 PKCE 重放已消费授权码，或重用已轮换刷新令牌，会使该次授权的相关令牌失效。客户端应串行刷新；丢失成功响应后重新发起授权。本模块不使用 Idempotency-Key。
>
> 原生客户端可直接使用正确绑定的授权码与PKCE换码，或使用当前有效刷新令牌刷新，不需要网页登录Cookie或apiKey。浏览器跨域换码的 Origin 须匹配登记 HTTP(S) 回调的来源，fetch 使用 credentials: omit。表单使用 UTF-8 百分号编码，不接受重复、未知参数或 JSON；换码与刷新参数不可混用。

##### 撤销本次授权

`POST /api/v3/oauth/revoke`

使用 access_token 或 refresh_token 撤销该次授权的令牌，使用 application/x-www-form-urlencoded。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| client_id | 已登记应用 ID | example_app |
| token | 本次授权的访问令牌或刷新令牌 | TOKEN |
| token_type_hint | 可选，提示令牌类型 | refresh_token |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/oauth/revoke' \
  --data-urlencode 'client_id=example_app' --data-urlencode 'token=TOKEN' \
  --data-urlencode 'token_type_hint=refresh_token'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| JSON | 已受理请求成功为 HTTP 200；未知或已撤销令牌的协议结果相同 | {} |

> 原生客户端可用属于当前应用的有效 access_token 或 refresh_token 直接撤销，不需要网页登录Cookie或apiKey。请检查HTTP状态和Content-Type，不要把重定向或HTML页面当作撤销成功。

#### API v3 官方 APP 扫码登录

已登录网页生成短期二维码，未登录APP扫码并核对账号后确认，网页再明确批准，APP才能一次换取独立v3令牌。有效期为创建后两分钟，后续操作不会续期。任一端拒绝后不可恢复。

`request`、`codeVerifier`及`codeChallenge`均为32字节数据的不带填充base64url编码，长度43，区分大小写。APP自行生成随机`codeVerifier`，`codeChallenge = BASE64URL(SHA256(ASCII(codeVerifier)))`。二维码只编码创建响应的`qrPayload`文本，不是登录令牌；请妥善保管。

##### 创建 APP 扫码请求

`POST /api/v3/auth/app-login/requests`

需要第一方网页登录授权，且同时具有settings.write、profile.read。每次成功创建返回新的扫码请求。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌 | Bearer WEB_ACCESS_TOKEN |
| Content-Type | application/json，请求体为空对象 | application/json |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/requests' \
  --header 'Authorization: Bearer WEB_ACCESS_TOKEN' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 扫码请求 | `{...}` |
| - request | 本次请求标识，仅本次响应提供 | REQUEST_FROM_CREATE |
| - qrPayload | 本地生成二维码所用完整文本 | fishpi-login:v3:REQUEST_FROM_CREATE |
| - state | 初始状态 | waiting |
| - expiresAt | 到期时间，毫秒时间戳 | 1792915320000 |

> 创建响应丢失时，可重新创建新请求；没有拿到标识的请求不能继续批准。此接口不创建APP登录态或返回旧apiKey。

##### 读取网页登录确认状态

`POST /api/v3/auth/app-login/status`

需要当前第一方网页登录授权及profile.read，只能读取本人请求。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌 | Bearer WEB_ACCESS_TOKEN |
| request | 创建时取得的请求标识 | REQUEST_FROM_CREATE |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/status' \
  --header 'Authorization: Bearer WEB_ACCESS_TOKEN' \
  --header 'Content-Type: application/json' --data '{"request":"REQUEST_FROM_CREATE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 当前状态 | `{...}` |
| - state | waiting、claimed、app_confirmed、web_approved、consumed或denied | app_confirmed |
| - expiresAt | 原到期时间，不续期 | 1792915320000 |

##### 网页批准或拒绝 APP 登录

`POST /api/v3/auth/app-login/decision`

需要当前第一方网页登录授权及settings.write。仅APP已经明确确认时，网页才可批准。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌 | Bearer WEB_ACCESS_TOKEN |
| request | 本人的请求标识 | REQUEST_FROM_CREATE |
| decision | approve批准，deny拒绝 | approve |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/decision' \
  --header 'Authorization: Bearer WEB_ACCESS_TOKEN' \
  --header 'Content-Type: application/json' --data '{"request":"REQUEST_FROM_CREATE","decision":"approve"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 决定后的状态 | `{...}` |
| - state | web_approved或denied | web_approved |
| - expiresAt | 原到期时间 | 1792915320000 |

##### APP 绑定扫码请求

`POST /api/v3/auth/app-login/claim`

APP扫描严格格式`fishpi-login:v3:REQUEST`，提取request并提交自己的绑定challenge。此时尚未登录；应展示返回账号供用户核对。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| request | 扫码取得的请求标识 | REQUEST_FROM_CREATE |
| codeChallenge | APP本次随机证明对应的S256 challenge | APP_CODE_CHALLENGE |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/claim' \
  --header 'Content-Type: application/json' \
  --data '{"request":"REQUEST_FROM_CREATE","codeChallenge":"APP_CODE_CHALLENGE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 当前扫码状态和目标账号 | `{...}` |
| - state | 初次为claimed，同一APP重试可返回后续状态 | claimed |
| - expiresAt | 原到期时间 | 1792915320000 |
| - account | 用户核对用账号概要 | `{...}` |
| -- id | 用户ID | 1700000000001 |
| -- userName | 用户名 | Vanessa |
| -- userNickname | 昵称，可为空 | Vanessa |
| -- userAvatarURL | 头像地址，可为空 | https://images.example/avatar.png |

> 首次绑定后，其他challenge不能替换已绑定APP。同一challenge重试不延长期限，不重置已有确认。

##### APP 读取等待状态

`POST /api/v3/auth/app-login/app-status`

APP使用绑定证明读取当前状态，等待网页批准；不要把等待状态视为已登录。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| request | 已绑定的请求标识 | REQUEST_FROM_CREATE |
| codeVerifier | APP最初生成并保留的随机证明 | APP_CODE_VERIFIER |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/app-status' \
  --header 'Content-Type: application/json' \
  --data '{"request":"REQUEST_FROM_CREATE","codeVerifier":"APP_CODE_VERIFIER"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 当前扫码状态 | `{...}` |
| - state | claimed、app_confirmed、web_approved、consumed或denied | web_approved |
| - expiresAt | 原到期时间 | 1792915320000 |
| - account | 目标账号概要，字段同绑定响应 | `{...}` |

##### APP 明确确认或拒绝

`POST /api/v3/auth/app-login/app-decision`

仅在用户核对目标账号后提交confirm；deny取消本次请求。确认成功仍需等待网页批准。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| request | 已绑定的请求标识 | REQUEST_FROM_CREATE |
| codeVerifier | APP绑定证明 | APP_CODE_VERIFIER |
| decision | confirm确认，deny拒绝 | confirm |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/app-decision' \
  --header 'Content-Type: application/json' \
  --data '{"request":"REQUEST_FROM_CREATE","codeVerifier":"APP_CODE_VERIFIER","decision":"confirm"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 决定后的状态 | `{...}` |
| - state | app_confirmed、已推进的web_approved或denied | app_confirmed |
| - expiresAt | 原到期时间 | 1792915320000 |

##### APP 一次换取 v3 令牌

`POST /api/v3/auth/app-login/exchange`

双端确认后，APP以原绑定证明一次换取独立令牌。请求消费与令牌签发同时成功或失败，不返回网页登录Cookie。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| request | 双端已确认的请求标识 | REQUEST_FROM_CREATE |
| codeVerifier | APP原绑定证明 | APP_CODE_VERIFIER |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/auth/app-login/exchange' \
  --header 'Content-Type: application/json' \
  --data '{"request":"REQUEST_FROM_CREATE","codeVerifier":"APP_CODE_VERIFIER"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 独立APP令牌 | `{...}` |
| - accessToken | 业务接口访问令牌 | ACCESS_TOKEN |
| - refreshToken | 本客户端刷新令牌 | REFRESH_TOKEN |
| - tokenType | Bearer | Bearer |
| - expiresIn | 访问有效期，秒 | 900 |
| - refreshExpiresIn | 刷新有效期，秒 | 2592000 |
| - scope | 实际授予权限，以此为准 | content.read profile.read |
| - clientId | 固定官方APP客户端ID | fishpi_app_v3 |

> 成功换取APP令牌时记录最近登录时间；扫码状态查询、双端确认及令牌刷新不重复记录。

> 令牌通过`Authorization: Bearer ACCESS_TOKEN`调用v3，不可用作旧apiKey。刷新和撤销走既有OAuth token/revoke接口，`client_id`使用`fishpi_app_v3`；OAuth请求/响应字段仍按该协议的下划线风格。部分仅网页登录可用的本人设置接口不会因此自动向APP开放。
>
> 越序确认或其他APP抢占返回409；尚未绑定、绑定证明错误或当前发码授权失效返回403；过期、已拒绝或重复换码返回410，标识不存在返回404，参数不合法返回422，服务暂不可用返回503。换码响应丢失后，已消费请求不会再次返回令牌，应重新生成二维码并完成双端确认。

#### API v3 账号安全设置

##### MFA状态

`GET /api/v3/me/security/mfa`

读取本人MFA启用状态。仅第一方客户端，需要Bearer Token（profile.read）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/security/mfa' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.enabled | 是否已启用MFA | true |

##### 修改密码

`PUT /api/v3/me/settings/password`

修改本人密码。仅第一方客户端，需要Bearer Token（settings.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| currentPassword | 当前密码的小写32位MD5摘要 | 32位小写十六进制 |
| newPassword | 新密码的小写32位MD5摘要 | 32位小写十六进制 |
| currentTotp | 已启用MFA时必填，当前6位验证码字符串 | VERIFICATION_CODE |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/password' -X PUT -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Content-Type: application/json' --data '{"currentPassword":"CURRENT_PASSWORD_MD5","newPassword":"NEW_PASSWORD_MD5","currentTotp":"VERIFICATION_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.changed | 是否成功 | true |
| data.reauthenticationRequired | 需要重新登录 | true |

> 成功后所有既有登录及授权凭据失效，需重新登录或授权。错误密码或MFA证明返回422。请求成功后旧凭据不能继续重试；遇网络未收到响应，请重新登录核实结果。
>
> 网站客户端的新密码输入为6至128个UTF-16字符，保留首尾空白、允许Unicode，不接受控制字符或无效代理字符；当前密码不截断或规范化。接口仍使用上述32位小写MD5摘要字段。

#### API v3 MFA准备与设置

##### 准备绑定 MFA

`POST /api/v3/me/security/mfa/preparations`

为当前未启用MFA的账号生成绑定资料。需要第一方 Bearer Access Token（settings.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| currentPassword | 当前密码的小写32位MD5摘要 | PASSWORD_MD5 |
| currentTotp | 已启用MFA时需要当前6位验证码字符串 | VERIFICATION_CODE |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/security/mfa/preparations' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Content-Type: application/json' \
  -d '{"currentPassword":"PASSWORD_MD5"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 当次绑定资料 | 对象 |
| - preparationId | 本次准备标识 | PREPARATION_ID |
| - secret | 本次认证器密钥，仅当次返回 | BASE32_SECRET |
| - otpauthUri | 可供本地认证器绑定的URI，仅当次返回 | otpauth://totp/... |
| - expiresAt | 失效时间，毫秒 | 1790000600000 |

> 准备十分钟有效，新请求会废弃上一次准备。密钥及URI无法重复取回；响应丢失时请重新准备。已启用MFA需先停用后再绑定，返回409。请在本地展示或录入绑定资料。

##### 启用 MFA

`PUT /api/v3/me/security/mfa`

验证准备密钥对应的新验证码并启用MFA。需要第一方 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| currentPassword | 当前密码的小写32位MD5摘要 | PASSWORD_MD5 |
| currentTotp | 当前已启用MFA时需要的6位字符串 | VERIFICATION_CODE |
| preparationId | 最近一次未过期准备标识 | PREPARATION_ID |
| newTotp | 新绑定认证器的6位验证码字符串 | VERIFICATION_CODE |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/me/security/mfa' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: mfa-enable-001' \
  -H 'Content-Type: application/json' \
  -d '{"currentPassword":"PASSWORD_MD5","preparationId":"PREPARATION_ID","newTotp":"VERIFICATION_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次结果 | 对象 |
| - enabled | 已启用 | true |

> 成功会使已有登录凭据失效，请重新登录。准备过期、已替换或已使用返回409，验证码错误返回422。相同键恢复原结果也需要重新认证及当前安全证明，不会覆盖后来完成的MFA设置。

##### 停用 MFA

`DELETE /api/v3/me/security/mfa`

停用当前账号MFA。需要第一方 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| currentPassword | 当前密码的小写32位MD5摘要 | PASSWORD_MD5 |
| currentTotp | 已启用MFA时需要当前6位验证码字符串 | VERIFICATION_CODE |

请求示例：

```bash
curl -X DELETE 'https://fishpi.cn/api/v3/me/security/mfa' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: mfa-disable-001' \
  -H 'Content-Type: application/json' \
  -d '{"currentPassword":"PASSWORD_MD5","currentTotp":"VERIFICATION_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次结果 | 对象 |
| - enabled | 已停用 | false |

> 成功会使已有登录凭据失效，请重新登录；尚未启用时也需要当前密码，完成后已有凭据同样失效。相同键重试返回原结果，但仍需当前认证与安全证明。

#### API v3 联系方式验证与修改

##### 申请手机绑定验证码

`POST /api/v3/me/settings/phone/verification`

向新手机号发送绑定验证码。仅第一方客户端，需要Bearer Token（settings.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| target | 新手机号，11位大陆手机号 | PHONE_NUMBER |
| currentPassword | 当前密码的小写32位MD5摘要 | 32位小写十六进制 |
| currentTotp | 已启用MFA时必填，6位字符串 | VERIFICATION_CODE |
| captcha | 极验结果JSON字符串，lot_number/captcha_output/pass_token/gen_time四字段 | 组件返回值 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/phone/verification' -X POST -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Content-Type: application/json' --data '{"target":"PHONE_NUMBER","currentPassword":"PASSWORD_MD5","currentTotp":"VERIFICATION_CODE","captcha":"{\"lot_number\":\"LOT\",\"captcha_output\":\"OUTPUT\",\"pass_token\":\"PASS\",\"gen_time\":\"TIME\"}"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.accepted | 发送申请成功 | true |

> 验证码6位、10分钟有效；每次成功申请新码后，该用途的旧码失效。目标必须未占用且与当前不同。发送失败不会使旧有效码失效。

##### 修改手机号

`PUT /api/v3/me/settings/phone`

使用新手机号验证码修改绑定。仅第一方客户端，需要Bearer Token（settings.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| target | 申请验证码时的新手机号 | PHONE_NUMBER |
| currentPassword | 当前密码的小写32位MD5摘要 | 32位小写十六进制 |
| currentTotp | 已启用MFA时必填，6位字符串 | VERIFICATION_CODE |
| code | 收到的6位验证码字符串 | VERIFICATION_CODE |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/phone' -X PUT -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Content-Type: application/json' --data '{"target":"PHONE_NUMBER","currentPassword":"PASSWORD_MD5","currentTotp":"VERIFICATION_CODE","code":"VERIFICATION_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.changed | 修改成功 | true |
| data.reauthenticationRequired | 需要重新登录 | true |

> 成功后所有既有登录及授权凭据失效，需要重新登录或授权。失败不消费验证码；账号资料已变化时需重新申请。请求未收到响应时，请重新登录核实结果。

##### 申请邮箱绑定验证码

`POST /api/v3/me/settings/email/verification`

向新邮箱发送绑定验证码。仅第一方客户端，需要Bearer Token（settings.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| target | 新邮箱，去首尾空白后转小写，最多255字符 | new@example.com |
| currentPassword | 当前密码的小写32位MD5摘要 | 32位小写十六进制 |
| currentTotp | 已启用MFA时必填，6位字符串 | VERIFICATION_CODE |
| captcha | 极验结果JSON字符串，字段同手机验证码申请 | 组件返回值 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/email/verification' -X POST -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Content-Type: application/json' --data '{"target":"new@example.com","currentPassword":"PASSWORD_MD5","currentTotp":"VERIFICATION_CODE","captcha":"{\"lot_number\":\"LOT\",\"captcha_output\":\"OUTPUT\",\"pass_token\":\"PASS\",\"gen_time\":\"TIME\"}"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.accepted | 发送申请成功 | true |

> 验证码6位、10分钟有效；成功申请后该用途旧码失效，发送失败保留旧有效码。只需验证新邮箱，无需旧邮箱验证码。

##### 修改邮箱

`PUT /api/v3/me/settings/email`

使用新邮箱验证码修改绑定。仅第一方客户端，需要Bearer Token（settings.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| target | 申请验证码时的新邮箱 | new@example.com |
| currentPassword | 当前密码的小写32位MD5摘要 | 32位小写十六进制 |
| currentTotp | 已启用MFA时必填，6位字符串 | VERIFICATION_CODE |
| code | 收到的6位验证码字符串 | VERIFICATION_CODE |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/email' -X PUT -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Content-Type: application/json' --data '{"target":"new@example.com","currentPassword":"PASSWORD_MD5","currentTotp":"VERIFICATION_CODE","code":"VERIFICATION_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.changed | 修改成功 | true |
| data.reauthenticationRequired | 需要重新登录 | true |

> 成功后所有既有登录及授权凭据失效，需重新登录或授权；失败不消费验证码，账号资料已变化时需重新申请。请求未收到响应时，请重新登录核实结果。

#### API v3 邀请码

##### 查询邀请码状态

`POST /api/v3/invitation-codes/status`

查询一个已知邀请码的存储状态，需要 activity.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| code | 邀请码，去除首尾空白后16位字母或数字 | INVITE_CODE |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/invitation-codes/status' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"code":"INVITE_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 查询结果 | `{...}` |
| - status | 存储状态：unused 未使用、used 已使用、stopped 停用 | unused |

> 请求体最多1024字节。unused 不保证当前可用于注册，是否可用以注册接口结果为准。不存在返回 HTTP 404，非法参数返回 422。

##### 购买邀请码

`POST /api/v3/me/invitation-codes`

购买一枚邀请码，当前邀请注册模式可用，每次100积分，余额不足不购买。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌，需activity.write | Bearer ACCESS_TOKEN |
| Idempotency-Key | 本次购买唯一键；重试使用同一键 | invitation-20261022-001 |

请求体可省略或为空JSON对象。

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/invitation-codes' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: invitation-20261022-001' \
  -H 'Content-Type: application/json' \
  -d '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 购买结果 | object |
| - code | 本次购买的16位邀请码 | INVITE_CODE |
| - expiresAt | 到期时间，Unix毫秒 | 1792900000000 |
| - paidPoints | 实付积分 | 100 |

> 同一幂等键返回原邀请码和到期时间，不重复购买。即使邀请码已使用、过期或注册模式已变化，重试恢复的仍是原购买结果，不代表当前可注册。另一次购买使用新键并重新校验当前条件。

> 邀请码属于可使用凭据，请妥善保管。余额不足或当前模式不支持购买返回409；参数不合法返回422。

#### API v3 官方认证（企业）

首批仅企业入驻，提交一张营业执照图片。以下接口仅向第一方客户端开放；审核入口仅指定审核员可使用。提供申请、状态、审核列表、一次性材料读取和结论提交。审核结论只记录通过或驳回，不会自动发放勋章或改变账号权限，原人工发放流程保留。

##### 提交企业认证申请

`POST /api/v3/me/identity-applications/enterprise`

需要 settings.write，直接上传营业执照原始图片数据。请按二进制发送完整文件，不要先转为字符串。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer {accessToken} |
| Content-Type（Header） | 仅image/jpeg或image/png | image/png |
| Idempotency-Key（Header） | 本次申请唯一键，重试不变 | enterprise-20261024-1 |
| 请求体 | 一张JPEG或PNG原始图片，最多5MiB；不是JSON或multipart | license.png的二进制内容 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/identity-applications/enterprise' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: image/png' \
  --header 'Idempotency-Key: enterprise-20261024-1' \
  --data-binary '@license.png'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 申请结果 | |
| - id | 申请ID | 1792800000000 |
| - createdAt | 创建毫秒时间戳 | 1792800000000 |

> 同一用户最多一份待处理申请，包括证明图片已读取但尚未给结论的申请；重复新键返回409（application_pending）。同键同图片及类型重试返回原申请，同键提交另一张有效图片返回409（idempotency_conflict）。重放不会重新保存已经读取的图片，也不保证原申请当前仍待处理。
>
> 不接收图片网址、PDF、多张图片或其他认证类型。图片格式不符或无法解析返回422，不支持的Content-Type返回415，超过5MiB返回413；解析资源暂不足时返回503，不会以截断图片提交成功。图片没有公开地址。

##### 本人认证申请列表

`GET /api/v3/me/identity-applications`

查询本人申请，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer {accessToken} |
| p | 页码，默认1 | 1 |
| size | 每页数量，默认20、最多50 | 20 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/me/identity-applications?p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 分页数据 | |
| - list | 按申请ID降序排列的记录 | `[]` |
| -- id | 申请 ID | `"1792800000000"` |
| -- type | 固定 enterprise | enterprise |
| -- status | pending、approved或rejected | pending |
| -- createdAt | 创建毫秒时间戳 | 1792800000000 |
| -- materialReadAt | 首次读取材料时间，未读为0 | 0 |
| -- reviewedAt | 结论时间，未处理为0 | 0 |
| -- note | 审核说明，无说明为空 | 字符串 |
| - pagination | p、size、total、pageCount | |

> 仅返回状态及时间等申请资料，不返回图片、图片地址或图片内容。读取材料不会自动把申请标记为已完成。

##### 本人认证申请详情

`GET /api/v3/me/identity-applications/{applicationId}`

查询本人单份申请，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer {accessToken} |
| applicationId（Path） | 本人申请ID | 1792800000000 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/me/identity-applications/1792800000000' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 与本人申请列表单条记录相同 | |
| - id / type / status | 申请ID、类型与状态 | 1792800000000 / enterprise / pending |
| - createdAt / materialReadAt / reviewedAt | 毫秒时间戳，未发生为0 | |
| - note | 审核说明 | 字符串 |

> 不存在或不属于本人的申请返回404。本人也不能通过此接口重新取得已提交的证明图片。

##### 审核员认证申请列表

`GET /api/v3/review/identity-applications`

指定审核员查询申请，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer {accessToken} |
| status | pending（默认）、approved或rejected | pending |
| p / size | 页码 / 每页数量，默认1 / 20，size最多50 | 1 / 20 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/review/identity-applications?status=pending&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 分页数据 | |
| - list | 与本人列表字段相同，另外包含申请人ID | `[]` |
| -- applicantId | 申请人公开用户ID | 1630399192600 |
| - pagination | p、size、total、pageCount | |

> 不是指定审核员返回403；仅有管理员角色不代表拥有材料审核资格。列表不含证明图片。

##### 审核员一次性读取证明图片

`POST /api/v3/review/identity-applications/{applicationId}/material/open`

指定审核员读取图片，需要 settings.write。这是一次性操作。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer {accessToken} |
| applicationId（Path） | 申请ID | 1792800000000 |
| 请求体 | 可省略；如提交JSON，只能为空对象 | {} |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/review/identity-applications/1792800000000/material/open' \
  --header 'Authorization: Bearer {accessToken}' \
  --output enterprise-proof.png
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| HTTP 200响应体 | 图片原始二进制，不套JSON信封 | |
| Content-Type（Header） | image/jpeg或image/png | image/png |
| Content-Disposition（Header） | 图片附件名称 | enterprise-proof-1792800000000.png |
| Cache-Control（Header） | 不缓存 | no-store |

> 首次读取提交时删除服务端材料并记录读取时间，随后才发送图片。断网、响应丢失或客户端未保存都不能再次读取；重试返回410（material_consumed）。不提供可公开访问的下载地址，也不通过幂等键保留图片副本。非指定审核员403，不存在申请404，已读取或已不可用410；失败响应沿v3 JSON错误格式。

##### 提交企业认证审核结论

`PUT /api/v3/review/identity-applications/{applicationId}/decision`

指定审核员提交通过或驳回，需要 settings.write，且必须先完成该申请的证明图片读取。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer {accessToken} |
| Content-Type（Header） | JSON请求体 | application/json |
| Idempotency-Key（Header） | 本次结论唯一键，重试保持不变 | enterprise-review-20261024-1 |
| applicationId（Path） | 申请ID | 1792800000000 |
| status | approved（通过）或rejected（驳回） | approved |
| note | 可省略或空，去首尾空白后最多256个UTF-16字符的纯文本说明 | 材料已核对 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/review/identity-applications/1792800000000/decision' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: enterprise-review-20261024-1' \
  --data '{"status":"approved","note":"材料已核对"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 本次结论 | |
| - id | 申请ID | 1792800000000 |
| - status | approved或rejected | approved |
| - reviewedAt | 结论毫秒时间戳 | 1792800000000 |
| - note | 保存的纯文本说明 | 材料已核对 |

> 未读取图片返回409（material_unread），不保存结论；以服务端已提交的读取记录为准，读取响应丢失也不能恢复图片。结论提交后释放本人的待处理申请资格，状态和说明保留，图片不会恢复。说明拒绝HTML标签、控制字符、无效Unicode及超长内容；JSON请求体最多4096字节。
>
> 同键同申请、状态和说明重试返回原结论；同键换内容返回409（idempotency_conflict）。申请已有结论时，新键再次提交返回409（application_reviewed），不能覆盖原结论；同键重放不会影响本人后来提交的另一份申请。结论和请求回执一起成功或失败，失败不释放待处理资格。客户端应将note作为纯文本展示。

### 文章与评论

#### 专栏与章节

##### 最新专栏

`GET /api/v3/columns?p=1&size=12`

读取有当前可见章节的公开专栏，按可见章节最近更新时间倒序排列。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌（可选），使用令牌时需要content.read | Bearer TOKEN |
| p | 页码，从1开始 | 1 |
| size | 每页数量，默认12，最大50 | 12 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/columns?p=1&size=12'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 专栏列表 |  |
| -- id / columnId | 专栏ID，两个字段值相同 |  |
| -- title / coverURL | 标题 / 封面地址 |  |
| -- articleCount | 当前可见章节数量 | 整数 |
| -- updatedAt | 可见章节最近更新时间，毫秒时间戳 | 整数 |
| -- chapters | 最近两个可见章节 | [] |
| --- id / title / chapterNo | 文章ID / 标题 / 原章节序号 |  |
| --- permalink / createdAt / preview | 文章链接 / 创建时间（毫秒）/ 文本摘要 |  |
| - pagination | 分页信息 | {} |
| -- p / size / total / pageCount | 页码 / 每页数量 / 可见专栏数 / 总页数 |  |

> 仅收录当前可读、可列出的非匿名长文章及有效作者。专栏没有可见章节时不进入列表；数量、最近章节和排序按当前可见范围计算，可能与此前结果不同。游客不包含禁止访客阅读的章节。

##### 热门专栏

`GET /api/v3/columns/hot?p=1&size=12`

按当前可见章节数量倒序排列，同数量时按可见章节最近更新时间排列。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌（可选），使用令牌时需要content.read | Bearer TOKEN |
| p | 页码，从1开始 | 1 |
| size | 每页数量，默认12，最大50 | 12 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/columns/hot?p=1&size=12'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果，与最新专栏相同 |  |
| - list | 专栏列表，字段同最新专栏 | [] |
| - pagination | p、size、total、pageCount |  |

> 可见范围、章节数量及最近章节规则与最新专栏相同。

##### 专栏详情

`GET /api/v3/columns/{columnId}`

读取公开专栏和当前可见的章节目录。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌（可选），使用令牌时需要content.read | Bearer TOKEN |
| columnId | 专栏ID | 2026101600000000001 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/columns/2026101600000000001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 详情结果 |  |
| - column | 专栏资料，字段同最新专栏 | {} |
| - chapters | 按原章节序号升序排列的可见目录 | [] |
| -- id / title / chapterNo | 文章ID / 标题 / 原章节序号 |  |
| -- permalink / createdAt | 文章链接 / 创建时间（毫秒） |  |

> 不存在、不可用或没有当前可见章节时返回HTTP 404。章节被隐藏后原序号可能不连续，不重新编号；articleCount只计算当前可见章节。

##### 专栏章节

`GET /api/v3/columns/{columnId}/articles?p=1&size=20`

分页读取当前可见章节，保留原章节序号并按序号升序排列。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌（可选），使用令牌时需要content.read | Bearer TOKEN |
| columnId | 专栏ID | 2026101600000000001 |
| p | 页码，从1开始 | 1 |
| size | 每页数量，默认20，最大50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/columns/2026101600000000001/articles?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 目录结果 |  |
| - list | 可见章节列表 | [] |
| -- id / title / chapterNo | 文章ID / 标题 / 原章节序号 |  |
| -- permalink / createdAt | 文章链接 / 创建时间（毫秒） |  |
| - pagination | 分页信息 | {} |
| -- p / size / total / pageCount | 页码 / 每页数量 / 可见章节数量 / 总页数 |  |

> 可见范围与专栏详情相同；没有当前可见章节时返回HTTP 404。读取暂不可用时返回503，不能将失败当作空目录。

##### 长篇章节导航

`GET /api/v3/articles/{articleId}/column`

读取文章当前可见的所属专栏、章号及前后章节。章节目录使用现有专栏章节分页接口。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌（可选），使用令牌时需要content.read | Bearer TOKEN |
| articleId | 文章ID | 1770000000001 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1770000000001/column'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 当前章节导航 |  |
| - articleId | 请求的文章ID | 字符串 |
| - column | 专栏摘要；没有可见关联时为null |  |
| -- id / title / coverURL | 专栏ID、名称、封面地址 |  |
| -- articleCount / updatedAt | 当前可见章节数、更新时间（毫秒） |  |
| - chapterNo | 当前原章节号；没有关联时为null |  |
| - previous / next | 前一章 / 后一章；不存在时为null |  |
| -- id / title / chapterNo | 文章ID、标题、原章节号 |  |
| -- permalink / createdAt | 文章链接、创建时间（毫秒） |  |

> 不存在或不可读的文章返回HTTP 404。可读但没有可见专栏关联、未列出或非长篇文章返回column=null，chapterNo、previous、next也均为null。只按当前可见章节定位前后章，不重新编号；此响应不包含完整目录或文章正文。读取暂不可用时返回503。

#### API v3 专栏管理

##### 修改专栏名称

`PUT /api/v3/columns/{columnId}/title`

修改当前账号的有效专栏，需要 content.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变 | column-title-001 |
| columnId | 路径参数，专栏 ID | 20261016001 |
| title | 新名称，去除首尾空白，1–64 字符 | 我的专栏 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/columns/20261016001/title' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: column-title-001' \
  --header 'Content-Type: application/json' \
  --data '{"title":"我的专栏"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的专栏摘要 | `{...}` |
| - id / title | 专栏 ID / 名称 | 20261016001 / 我的专栏 |
| - order | 手动排序位置，越小越靠前 | 0 |
| - coverURL | 封面地址，可为空 | /images/cover.png |
| - articleCount | 章节数 | 3 |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒 | 1792108800000 |

> 专栏不存在或不属于当前账号时返回 HTTP 404；名称冲突返回 HTTP 409。写接口支持 Idempotency-Key，同键更换请求内容返回 HTTP 409。

##### 修改或清空专栏封面

`PUT /api/v3/columns/{columnId}/cover`

修改当前账号专栏封面，需要 content.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变 | column-cover-001 |
| columnId | 路径参数，专栏 ID | 20261016001 |
| coverURL | 必填，最多 1024 字符，HTTP/HTTPS 地址或以单个 / 开头的站内路径；空字符串清空 | /images/cover.png |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/columns/20261016001/cover' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: column-cover-001' \
  --header 'Content-Type: application/json' \
  --data '{"coverURL":"/images/cover.png"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 专栏摘要，字段同“修改专栏名称” | `{...}` |

> 缺少 coverURL 不等同于清空。地址格式不合法时返回 HTTP 422。

##### 调整个人专栏顺序

`PUT /api/v3/me/columns/order`

按提交顺序设置专栏位置，需要 content.write。未提交的专栏保持原排序值。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变 | column-order-001 |
| columnIds | 1–200 个不重复的专栏 ID 字符串，每个为 1–19 位数字，均须属于当前账号 | ["20261016002","20261016001"] |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/columns/order' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: column-order-001' \
  --header 'Content-Type: application/json' \
  --data '{"columnIds":["20261016002","20261016001"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 排序结果 | `{...}` |
| - columnIds | 本次调整的 ID 顺序，对应位置从 0 开始 | ["20261016002","20261016001"] |

> 任一专栏不可操作时整次排序失败，不会部分保存。重复 ID、空数组或超出数量限制返回 HTTP 422。

##### 删除空专栏

`DELETE /api/v3/columns/{columnId}`

删除当前账号的空专栏，需要 content.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变 | column-delete-001 |
| columnId | 路径参数，专栏 ID | 20261016001 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/columns/20261016001' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: column-delete-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 删除结果 | `{...}` |
| - id | 专栏 ID | 20261016001 |
| - deleted | 已删除 | true |

> 含有章节时返回 HTTP 409，请先移出章节。重试成功删除的原请求须保持同一 Idempotency-Key；换用新键访问已删除专栏返回 HTTP 404。

#### 文章读写

文章、评论、段评和清风明月的发布或编辑可能返回 HTTP 422 `content_rejected`，此时本次内容不会保存。发布成功的内容仍可能在后续复核中下架；不增加待审响应字段。

##### 发布文章

`POST /api/v3/articles`

发布普通帖、讨论帖、同城广播、问答或长篇文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次发布的唯一请求键 | article-publish-20261017-001 |
| title | 标题，必填，最多 255 字符 | 我的第一篇文章 |
| content | Markdown 正文，必填，4–1024000 字符 | 大家好，这是我的介绍。 |
| tags | 逗号分隔的标签，最多 255 字符，按平台标签规则整理 | 新人报道,日常 |
| type | 默认 0；0 普通、1 讨论、2 同城广播、5 问答、6 长篇 | 0 |
| anonymous | 是否匿名发表，布尔值，默认 false | false |
| notifyFollowers | 是否通知关注者，布尔值，默认 false | false |
| showInList | 是否展示在文章列表，0 否、1 是，默认 1 | 1 |
| commentable | 是否允许评论，布尔值，默认 true | true |
| statement | 声明，默认 0；0 无、1 AI、2 剧透、3 虚构 | 0 |
| goodPost | 是否标记为奖励帖，布尔值，默认 false；新人报道帖不可开启 | false |
| rewardPoint | 打赏阅读价格，非负整数，默认 0 表示关闭 | 0 |
| rewardContent | 打赏正文，最多 102400 字符；启用时至少 4 字符，关闭时留空 | 补充阅读内容 |
| qnaOfferPoint | 问答悬赏积分，非负整数，默认 0；问答至少 20 | 0 |
| columnId | 本人专栏 ID，仅长篇使用；留空可通过 columnTitle 新建 | 1770000000000 |
| columnTitle | 新专栏标题，最多 64 字符，仅长篇使用 | 我的专栏 |
| chapterNo | 正整数的字符串，最大 2147483647；不传时自动分配 | 1 |
| columnCoverURL | 专栏封面 HTTP/HTTPS 地址或站内路径，最多 1024 字符 | /images/logo.png |
| draftId | 可选的本人草稿 ID；发布成功后删除该草稿 | 1770000000001 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: article-publish-20261017-001' \
  --data '{"title":"我的第一篇文章","content":"大家好，这是我的介绍。","tags":"新人报道,日常","type":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 发布结果 |  |
| - id | 文章 ID | 字符串 |
| - permalink | 文章站内链接，例如 /article/1770000000002 | 字符串 |

> 需要满足手机绑定、首帖标签、发帖间隔、周报及积分等平台规则；正文与打赏正文需通过内容审核。思绪新增仍关闭。长篇不提供专栏 ID 和标题时不关联专栏。
>
> 相同请求键和内容重试返回原文章；同键不同内容返回 HTTP 409。提供的草稿不存在或不属于当前用户时返回 HTTP 404，整次发布失败；成功时草稿与发布一并完成。
>
> 缺少登录凭据返回 HTTP 401，缺少权限、未绑定手机或发布思绪返回 HTTP 403；字段、审核或发布条件不满足返回 HTTP 422，操作过于频繁返回 HTTP 429。

##### 本人文章编辑源码

`GET /api/v3/me/articles/{articleId}/source`

读取本人已发布文章的原始内容和编辑选项，用于回填编辑器。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| articleId | 本人文章 ID，路径参数 | 1770000000002 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/articles/1770000000002/source' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 编辑源码及选项 |  |
| - id | 文章 ID | 字符串 |
| - title / tags | 原标题 / 逗号分隔标签 |  |
| - content | 原始 Markdown 正文；思绪为原始回放记录串 | 字符串 |
| - type | 文章类型 | 整数 |
| - rewardContent / rewardPoint | 本人打赏正文源码 / 打赏价格 |  |
| - qnaOfferPoint | 悬赏积分 | 整数 |
| - commentable | 是否允许评论，布尔值 | 布尔值 |
| - showInList | 是否在列表展示，0 否、1 是 | 整数 |
| - statement | 声明，0 无、1 AI、2 剧透、3 虚构 | 整数 |
| - columnId / columnTitle | 所属本人有效专栏 ID / 标题；无有效专栏时为空串 |  |
| - columnCoverURL / chapterNo | 专栏封面 / 章节号字符串；无有效专栏时为空串 |  |
| - anonymous | 是否匿名，布尔值；只读 | 布尔值 |
| - status | 状态，0 正常、1 不可用、2 锁定；只读 | 整数 |
| - editorType | 原编辑器类型；只读 | 整数 |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒时间戳；只读 |  |
| - permalink | 文章站内链接；只读 | 字符串 |

> 不存在或不属于本人的文章统一返回 HTTP 404。本人仍可读取锁定文章源码，读取成功不代表允许编辑；编辑时仍须满足权限和文章状态要求。
>
> content 与 rewardContent 为未渲染源码，适合填充编辑器；展示时需按格式渲染。调用编辑接口时仅提交需要修改的可写字段，不要把整个响应原样提交。

##### 编辑本人文章

`PUT /api/v3/articles/{articleId}`

部分更新本人文章，至少提交一个字段；未提交的持久化字段和章节关系保持原值。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次编辑的唯一请求键 | article-edit-20261017-001 |
| articleId | 本人文章 ID，路径参数 | 1770000000002 |
| title | 标题，最多 255 字符；周报标题不可修改 | 更新后的标题 |
| content | Markdown 正文，4–1024000 字符；历史思绪使用原回放记录串 | 更新后的正文内容 |
| tags | 逗号分隔标签，最多 255 字符 | 日常,分享 |
| type | 0 普通、1 讨论、2 同城广播、5 问答、6 长篇；3 仅用于原有思绪 | 0 |
| rewardPoint | 非负打赏价格；传 0 会保留已启用的价格和正文，不会关闭打赏 | 10 |
| rewardContent | 新打赏正文，最多 102400 字符；启用时至少 4 字符 | 付费阅读正文 |
| qnaOfferPoint | 悬赏积分，只能增加；问答至少 20 | 30 |
| commentable | 是否允许评论，布尔值 | true |
| showInList | 是否展示在列表，0 否、1 是 | 1 |
| statement | 声明，0 无、1 AI、2 剧透、3 虚构 | 0 |
| notifyFollowers | 本次是否通知关注者，布尔值，默认 false | false |
| columnId | 本人专栏 ID；空串且不提供新专栏标题时取消关联 | 1770000000000 |
| columnTitle | 新专栏标题，最多 64 字符，仅 columnId 为空时使用 | 新专栏 |
| chapterNo | 正整数的字符串，最大 2147483647；变更专栏且不传时自动分配 | 2 |
| columnCoverURL | 封面 HTTP/HTTPS 地址或站内路径，最多 1024 字符 | /images/logo.png |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/articles/1770000000002' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: article-edit-20261017-001' \
  --data '{"title":"更新后的标题","content":"更新后的正文内容"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 编辑结果 |  |
| - id | 文章 ID | 字符串 |
| - permalink | 文章站内链接 | 字符串 |

> 作者、匿名状态、奖励帖标记及草稿 ID 不支持在此接口修改。编辑费用、五分钟规则、周报标题和悬赏规则沿用平台行为；正文与打赏正文需通过审核。
>
> 历史思绪未提交 content 时保留记录；提供 content 时必须保留原分隔记录格式。其他类型不能改成思绪，原思绪改为其他类型时必须同时提供正文。
>
> 不存在或不属于本人的文章返回 HTTP 404，锁定文章或缺权限返回 HTTP 403；字段、审核或编辑条件不满足返回 HTTP 422。相同请求键重试不重复编辑或扣款，重放不会覆盖后续编辑；同键不同内容返回 HTTP 409。长篇正文的段落标识无法唯一对应时同样返回 HTTP 409，编辑及关联变更一并取消。

##### 删除本人文章

`DELETE /api/v3/articles/{articleId}`

删除满足平台删除条件的本人文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次删除的唯一请求键 | article-remove-20261017-001 |
| articleId | 本人文章 ID，路径参数 | 1770000000002 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/articles/1770000000002' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: article-remove-20261017-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 删除结果 |  |
| - id | 已删除的文章 ID | 字符串 |

> 文章发布满 24 小时后才可删除，周报不可删除；有评论、订阅、收藏、赞踩、打赏或感谢的文章不可删除。
>
> 不存在或不属于本人的文章返回 HTTP 404，锁定文章或缺权限返回 HTTP 403，不满足删除条件返回 HTTP 422。相同请求键重试返回原删除结果；已删除后使用新键请求返回 HTTP 404。
>
> 删除文章时清理其 emoji reaction，并保留其他文章、评论、用户和标签的投票及奖励记录，同时处理可确认关联的通知；其他消息保留，请求和响应字段保持不变。

##### 作者付费置顶

`POST /api/v3/articles/{articleId}/stick`

付费刷新本人有效且可读文章的置顶时间。每个新幂等键按现有置顶费用收费，目前为100积分；与置顶时间一起成功或失败。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌，需要content.write、activity.write | Bearer TOKEN |
| Idempotency-Key | 幂等键，同键同文章重试返回原结果 | stick-1645002736006-1 |
| articleId | URL参数，文章ID | 1645002736006 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles/1645002736006/stick' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: stick-1645002736006-1' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示，成功时code为0 | 0 |
| data | 本次操作结果 | |
| - id | 文章ID | 1645002736006 |
| - stuckAt | 本次保存的置顶时间，毫秒时间戳 | 1792800000000 |
| - paidPoints | 本次支付积分 | 100 |

> 请求体为空对象，不接收作者、费用或置顶时间。余额不足或管理员永久置顶返回409；非本人、不存在、无效或锁定文章返回404。不设额外数量上限，置顶期限沿站点现有规则。新键会再次收费并刷新时间；同键返回历史结果，不保证文章目前仍在置顶，也不会恢复后来已更改、过期或删除的文章；同键换文章返回409。

##### 文章列表

`GET /api/v3/articles`

分页读取文章摘要。`type=recent` 为普通文章列表，`type=long` 为长篇列表，`type=qna` 为问答，`type=perfect` 为优选（含优选长篇）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |
| sort | latest（默认）、active（最新回复）、hot（热度）、comments（评论数）、month-comments（近一个自然月内按置顶优先、评论数排序） | latest |
| type | recent（默认）、long、qna、perfect | recent |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles?p=1&size=20&sort=latest&type=recent'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示，成功时 code 为 0 |  |
| data | 列表数据 |  |
| - list | 文章摘要数组 | [] |
| -- id | 文章 ID | 字符串 |
| -- title | 标题（文本） | 字符串 |
| -- preview | 摘要（文本），思绪帖为空 | 字符串 |
| -- tags | 逗号分隔的标签 | 字符串 |
| -- type | 文章类型，与旧接口 articleType 一致 | 整数 |
| -- anonymous | 是否匿名发表 | 布尔值 |
| -- perfect | 是否为优选文章，布尔值 | 布尔值 |
| -- author | 公开作者资料 | {} |
| --- id | 用户 ID，匿名发表时为空 | 字符串 |
| --- userName | 用户名，匿名发表时显示匿名用户 | 字符串 |
| --- userNickname | 昵称，匿名发表时显示匿名用户 | 字符串 |
| --- userAvatarURL | 头像地址，匿名发表时为空 | 字符串 |
| -- permalink | 文章链接 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- commentCount | 评论数 | 整数 |
| -- viewCount | 浏览数 | 整数 |
| -- stick | 当前置顶状态 |  |
| --- active | 置顶是否仍有效 | 布尔值 |
| --- permanent | 是否管理员永久置顶 | 布尔值 |
| --- expiresAt | 到期毫秒时间戳；未置顶为0，永久置顶为null |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> type=recent的所有排序均先排列仍有效的置顶，管理员永久置顶最先，再按原排序排列；已过期记录不再因旧置顶时间优先。列表仅返回可列出的文章，不包含讨论帖。普通文章列表不包含长篇；month-comments 的时间门槛为当前服务端时间减一个自然月，按文章ID计龄，筛选后再统计与分页；超出总页数返回空数组。非法分页和筛选参数返回 HTTP 422。

##### 文章详情

`GET /api/v3/articles/{articleId}`

读取文章正文及当前阅读者可查看的打赏内容。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| articleId | 文章 ID | 1636516552191 |
| includeInteractions | 可选，登录后传 true 同时读取文章互动状态 | true |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1636516552191?includeInteractions=true' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 文章详情，包含文章列表的摘要字段及以下字段 |  |
| - content | 正文源内容；Markdown 或思绪记录字符串 | 字符串 |
| - contentFormat | markdown 或 thought | 字符串 |
| - contentHtml | 正文 HTML；思绪帖为空，需要由客户端播放 content 中的记录 | 字符串 |
| - commentable | 当前是否允许发布或编辑评论，布尔值；历史状态无法识别时为 null |  |
| - statement | 创作声明：0 无、1 AI、2 剧透、3 虚构；历史状态无法识别时为 null |  |
| - rewardPoint | 打赏所需积分 | 整数 |
| - rewarded | 当前阅读者是否已打赏或为文章作者 | 布尔值 |
| - rewardContent | 可查看的打赏内容源文本，否则为空 | 字符串 |
| - rewardContentHtml | 可查看的打赏内容 HTML，否则为空 | 字符串 |
| - interactions | 可选，仅登录且请求该字段时返回。单项缺失表示该项状态未取得 |  |
| -- vote | 当前投票及赞同、反对计数，格式同文章投票状态 | {} |
| -- thanks | 当前感谢状态、计数与所需积分，格式同文章感谢状态 | {} |
| -- reactions | 当前表态及汇总，格式同文章表态状态 | {} |
| -- collection / subscription | 当前收藏和订阅状态，各包含 targetId 和 following |  |
| - qna | 问答当前公开状态；非问答为 null |  |
| -- offerPoint | 文章当前悬赏积分 | 整数 |
| -- accepted | 是否存在已采纳回答；包括隐藏或匿名回答，不包含回答编号、作者或正文 | 布尔值 |

> commentable 为 false 或 null 时，不应发起新评论、回复或评论编辑；已有评论仍可读取，已成功请求的原幂等键可以恢复。旧服务未提供这些字段时应展示状态暂不可用，不推定允许评论或无创作声明。

> 每次读取按文章和作者当前状态、匿名访问设置及当前讨论范围判断，并返回当前内容；失效或已不可读的内容不会沿用之前的读取结果。不存在或不可查看的文章返回 HTTP 404。原始内容与文本字段应按文本处理，展示富文本使用 contentHtml；思绪播放器需要自行安全处理记录。此接口仅执行读取，不增加浏览数。

##### 文章评论列表

`GET /api/v3/articles/{articleId}/comments`

分页读取文章的普通评论，包含回复，不包含段评。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| articleId | 文章 ID | 1636516552191 |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |
| sort | oldest（默认）、latest、hot | oldest |
| view | 默认 flat。threads 按一级评论分页，replies 读取同一线程的回复页 | threads |
| rootId | 仅当 view=replies 时必须提供，值为本文一级评论 ID | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1636516552191/comments?p=1&size=20&sort=oldest' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 评论数组 | `[]` |
| -- id | 评论 ID | 字符串 |
| -- articleId | 所属文章 ID | 字符串 |
| -- parentId | 被回复评论 ID，无回复目标时为空 | 字符串 |
| -- content | 评论 Markdown 源文本，不可查看时为空 | 字符串 |
| -- contentHtml | 评论 HTML，不可查看时为空 | 字符串 |
| -- contentVisible | 当前阅读者是否可查看正文 | 布尔值 |
| -- createdAt | 创建时间，毫秒时间戳 | 整数 |
| -- anonymous | 是否匿名发表 | 布尔值 |
| -- author | 公开作者资料，字段与文章摘要 author 一致 | {} |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 文章和评论引用均按当前状态及可读范围返回。文章不存在或不可查看时返回 HTTP 404。仅作者可见评论的正文只对评论作者和文章作者可见，其他阅读者会得到 contentVisible=false 的占位记录。非法 ID、分页或排序返回 HTTP 422。

> 每条评论附带 `interactions`，其中 `vote` 含赞同数、反对数，`thanks` 含感谢数，`reactions` 含各表情的计数。登录读者同时获得自己的投票、感谢状态与费用、表态选择。正文不可见时 `interactions` 为 null。表态用户明细可通过单条表态接口读取。

> `threads` 和 `replies` 固定 `oldest`、每页 20 条。线程视图的每条一级评论额外返回 `replyCount` 和至多 3 条 `replies`，分页只统计一级评论。回复视图返回 `data.rootId`，按评论 ID 升序分页返回该线程所有层的回复，`parentId` 仍指直接回复对象。缺失或失效父评论的可用子评论以独立线程展示。不可用的线程返回 HTTP 404。默认平铺视图的字段与分页保持原规则。

#### API v3 草稿写入

##### 创建草稿

`POST /api/v3/me/drafts`

保存一个新草稿，支持普通文章、长篇和思绪草稿。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 content.write | Bearer TOKEN |
| Idempotency-Key | 请求头；必填，重试同一次操作保持不变，1–128 个英文字母、数字或 `._:-` | 550e8400-e29b-41d4-a716-446655440000 |
| title | 标题，最多 255 字符，默认空 | 草稿标题 |
| content | 编辑器正文，最多 1024000 字符，默认空 | 正文 |
| thoughtContent | 思绪记录字符串，最多 1024000 字符，默认空 | 思绪记录文本 |
| tags | 标签输入，最多 255 字符，默认空 | Java,生活 |
| type | 文章类型，默认 0，与现有 articleType 一致 | 6 |
| columnId | 专栏 ID，最多 19 位数字，可为空 | 20261016001 |
| columnTitle | 专栏标题，最多 64 字符，可为空 | 我的专栏 |
| chapterNo | 章节号输入，最多 32 字符，可为空 | 1 |
| rewardContent | 打赏正文，最多 102400 字符，默认空 | 补充内容 |
| rewardPoint | 非负整数打赏积分，默认 0 | 0 |
| qnaOfferPoint | 非负整数悬赏积分，默认 0 | 0 |
| commentable | 是否允许评论，默认 true | true |
| anonymous | 是否匿名发表，默认 false | false |
| notifyFollowers | 是否通知关注者，默认 false | false |
| showInList | 列表展示选项，0 或 1，默认 1 | 1 |
| statement | 文章声明，0 无、1 AI、2 剧透、3 虚构，默认 0 | 0 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/drafts' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440000' \
  --data '{"title":"我的草稿","content":"正文","thoughtContent":"[]","type":3}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 新草稿摘要，字段与草稿列表中的单项一致 | {} |
| - id / title / summary | 草稿 ID / 标题 / 文本摘要 |  |
| - tags / type | 标签 / 文章类型 |  |
| - columnId / columnTitle / chapterNo | 专栏 ID / 标题 / 章节号 |  |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒时间戳 |  |

> 使用 JSON 请求体，最大 8 MiB；仅接受表中列出的正文参数，数字和布尔字段需使用对应 JSON 类型。草稿正文是编辑器源内容，保存草稿不会发布文章。成功请求使用相同幂等键重试返回原结果；同一操作使用相同键提交不同内容返回 HTTP 409。变更内容后应使用新键。

##### 完整替换草稿

`PUT /api/v3/me/drafts/{draftId}`

完整替换当前用户的草稿。未提供的正文参数恢复创建接口中的默认值，草稿 ID 和创建时间保留。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 content.write | Bearer TOKEN |
| Idempotency-Key | 请求头；必填，同一次替换的重试使用相同键 | 550e8400-e29b-41d4-a716-446655440001 |
| draftId | 路径中的草稿 ID | 20261016003 |
| title / content / thoughtContent / tags / type | 与创建草稿相同 | 正文 |
| columnId / columnTitle / chapterNo | 与创建草稿相同 | 1 |
| rewardContent / rewardPoint / qnaOfferPoint | 与创建草稿相同 | 0 |
| commentable / anonymous / notifyFollowers / showInList / statement | 与创建草稿相同 | true |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/drafts/20261016003' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440001' \
  --data '{"title":"更新后的标题","content":"完整正文","type":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 更新后的草稿摘要，字段与创建草稿一致 | {} |
| - id / createdAt / updatedAt | 原草稿 ID / 原创建时间 / 本次更新时间 |  |

> 草稿不存在或不属于当前账号时返回 HTTP 404。此接口为完整替换，不是局部更新；请同时提交需要保留的思绪记录、专栏信息和其他选项。

##### 删除草稿

`DELETE /api/v3/me/drafts/{draftId}`

删除当前用户的草稿。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 content.write | Bearer TOKEN |
| Idempotency-Key | 请求头；同一次删除的重试使用相同键 | 550e8400-e29b-41d4-a716-446655440002 |
| draftId | 草稿 ID | 20261016003 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/me/drafts/20261016003' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440002'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 成功时 code 为 0 |  |
| data | 空对象 | {} |

> 无需请求体。成功删除后用相同键重试仍成功；使用新键删除不存在或不属于当前账号的草稿返回 HTTP 404。原创建请求的重试不会重新创建后来已删除的草稿。

##### 定时发布草稿

`POST /api/v3/me/drafts/schedule`

按发帖字段校验并审核后，保存为带定时时间的草稿。到期按普通发帖流程发布；临时失败会保留预约并重试，发布成功或确定不能发布时发送系统通知。可传 `draftId` 覆盖已有草稿并重新定时。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 content.write | Bearer TOKEN |
| Idempotency-Key | 请求头；必填，同一次定时操作的重试保持不变，1–128 个英文字母、数字或 `._:-` | 550e8400-e29b-41d4-a716-446655440010 |
| scheduledAt | 必填；计划发布时间，Unix 毫秒时间戳，必须晚于当前时间 | 1733904000000 |
| title | 标题，必填，最多 255 字符 | 定时帖标题 |
| content | 正文，必填，至少 4 字符，最多 1024000 字符 | 正文内容 |
| tags | 标签输入，最多 255 字符 | Java,生活 |
| type | 文章类型，与发布文章一致；不支持思绪类型 | 0 |
| draftId | 可选；已有草稿 ID，传入则覆盖该草稿并改定时 | 20261016003 |
| rewardContent / rewardPoint / qnaOfferPoint | 与发布文章相同 | 0 |
| anonymous / notifyFollowers / commentable | 与发布文章相同 | false |
| showInList / statement | 与发布文章相同 | 1 |
| columnId / columnTitle / chapterNo / columnCoverURL | 长篇相关字段，与发布文章相同 |  |
| goodPost | 是否标记为奖励帖，布尔值，默认 false；新人报道帖不可开启 | false |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/drafts/schedule' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440010' \
  --data '{"title":"定时帖","content":"至少四个字","tags":"待分类","type":0,"scheduledAt":1733904000000}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 草稿摘要；正文请通过草稿详情接口读取 | {} |
| - id / title / summary | 草稿 ID / 标题 / 文本摘要 |  |
| - tags / type | 标签 / 文章类型 |  |
| - scheduledAt | 定时发布时间，Unix 毫秒时间戳；未定时为 null | 整数 |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒时间戳 |  |

> 使用 JSON 请求体，仅接受表中列出的字段。新预约的定时时间不晚于当前时间时返回 HTTP 422。内容审核或发帖规则不通过时返回对应业务错误，不会写入定时。成功请求使用相同幂等键重试返回原结果，即使已超过预约时间；同一操作使用相同键提交不同内容返回 HTTP 409。普通保存或删除该草稿可取消预约，也可重新定时覆盖。宵禁等间隔规则在真正发布时按当时条件处理。

#### API v3 段落与评论详情

##### 确认长篇有效阅读

`POST /api/v3/articles/{articleId}/reading-progress`

需要 `content.read` 和 `activity.write`。先登记长篇阅读，正文可见时累计前台阅读时间，有实际阅读进度后再提交一次。作者本人、未登录或当前无权阅读的用户不计奖。每篇每名登录读者按北京时间每日首次有效阅读为作者增加 20 分，当日再次有效阅读至少间隔 6 小时，每次增加 5 分。按窗口统一结算。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| visibleSeconds | 必填，整数，前台阅读秒数，15 至 86400 | 16 |
| progress | 必填，整数，正文阅读百分比，20 至 100 | 42 |

返回 `data.articleId` 和 `data.counted`。已计入或未满足条件时返回 false，不会重复计奖。

##### 本人积分奖励

`GET /api/v3/me/point-rewards`

限第一方用户站，需 `activity.read`。返回最近三个完整自然日的 `days`，每项提供日期 date（yyyyMMdd）、积分 amount、是否已领 claimed 和当前能否领取 claimable。可领取时还提供原活跃分 score 和兑换百分比 percent，amount 为实际积分。新人进度 newcomer 和职业本周有效贡献 professionWeek 由服务端计算并自动发放。professionMonth 返回 month（yyyy-MM）、本月已发升级积分 earned 及上限 limit（5000），上限不影响每周奖励。

新活跃日按截至当日的近 30 个北京时间自然日收盘余额均值兑换，注册不足 30 天按已有天数。均值低于 1000、达到 1000、5000、10000、50000、100000 时，分别兑换 100%、90%、75%、50%、30%、15%。正奖励向下取整且最低 1 分。此前日期仍按原规则领取。

##### 补领活跃奖励

`POST /api/v3/me/point-rewards/claim`

限第一方用户站，需 `activity.write`。请求头 `Idempotency-Key` 必填，JSON 的 date 为八位日期字符串。请使用奖励列表返回的日期。成功返回 date、amount、claimed，刷新列表及余额获取当前状态。未确认时用同一标识与原日期恢复。已领、无奖励或日期过期返回 409。与昨日活跃奖励共用领取记录。

##### 查看社区基金

`GET /api/v3/admin/community-fund`

仅限有管理菜单权限的第一方管理员，需 `profile.read`。返回累计实收 received（转账及积分红包手续费、灯塔赞助全额）、回收 burned、待分配尾数 pending、任务可用 taskAvailable 和已发 taskPaid、新人及优质内容共用的可用 rewardAvailable 和已发 rewardPaid，均为整数积分。

##### 发放社区基金奖励

`POST /api/v3/admin/community-fund/pay`

仅限有管理菜单权限的第一方管理员，需 `settings.write` 和请求头 `Idempotency-Key`。请核实贡献与收款人后提交。JSON 传 kind、凭证编号 referenceId、收款用户编号 userId 和正整数积分 amount，编号均为数字字符串。task 适用他人问答下的公开有效回答，填评论编号。quality 适用署名好帖，填文章编号。newcomer 适用已完成至少一项进阶新人奖励的账号，填该用户编号。

成功返回上述字段及 transferId。每个凭证只能使用一次。结果未确认时用原请求和原键恢复。余额不足、凭证已发放或归属不符返回 409。发放后重新查询余额。

##### 管理员积分收支

`GET /api/v3/admin/point-economy`

限有管理菜单权限的第一方管理员，需 `profile.read`。查询参数 days 可取 7、30 或 90。返回日期范围、生成时间、总计 totals、按来源归类的 sources 和异常摘要 alerts。统计只读，不修改流水和余额。

##### 登记长篇阅读

`POST /api/v3/articles/{articleId}/reads`

正文成功显示后登记阅读，需要 Bearer 令牌及 `content.read`、`activity.write`。仅支持当前可读、可列出的署名长篇，作者本人不计入。每次实际显示正文时调用一次，预览及读取失败时请勿调用。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| articleId（路径） | 长篇文章ID | 1645002736006 |
| Authorization（Header） | Bearer访问令牌，需要content.read、activity.write | Bearer TOKEN |
| 请求体 | 可省略，或提交空JSON对象；无其他字段 | {} |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles/1645002736006/reads' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为0 | 0 |
| msg | 提示信息 |  |
| data | 登记结果 | {} |
| - articleId | 本次文章ID | 1645002736006 |
| - recorded | 本次是否新增登记，同日同窗口已登记返回 false | true |

> 不使用Idempotency-Key，服务端按当前用户、文章及 6 小时窗口去重。同日同窗口内重试不会重复计数。跨窗口调用可新增一次。同一窗口跨北京时间零点时，前一天已完成有效阅读的用户可为新一天重新登记。登记不直接发放奖励，也不接受读者身份、窗口、计数或奖励参数；奖励沿后台结算，结算失败后由后台重试，不由客户端重复发奖。本人阅读返回409，目标不符合条件或不可读返回404，非法JSON返回400、非JSON请求体返回415，参数错误422，暂不可用503。旧Markdown接口及经典浏览量链路的长篇奖励登记采用相同资格和窗口；旧响应及页面浏览量保持。

##### 长篇段落列表

`GET /api/v3/articles/{articleId}/paragraphs`

获取当前长篇正文的段落锚点、摘要和段评数量，供段评发布与定位使用。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| articleId | 长篇文章 ID，路径参数 | 1770000000001 |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |
| includeContent | 可选，true 时同时返回带段落锚点的正文 HTML，默认 false | true |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1770000000001/paragraphs?p=1&size=20&includeContent=true' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 段落结果 |  |
| - list | 按正文顺序排列的当前段落 | `[]` |
| -- id | 64 位小写段落锚点，用作发布时的 paragraphId | 字符串 |
| -- kind | 段落类型，如 paragraph、heading、list-item、blockquote、code、table、media | 字符串 |
| -- index | 在整篇正文中的位置，从 0 开始 | 整数 |
| -- snapshot | 纯文本段落摘要，按普通文本展示 | 字符串 |
| -- state | 当前段落为 active | 字符串 |
| -- commentCount | 此锚点下有效段评数量，包含回复 | 整数 |
| - pagination | 分页信息 | {} |
| -- p / size | 当前页 / 每页数量 |  |
| -- total / pageCount | 段落总数 / 总页数 |  |
| - contentHtml | 仅 includeContent=true 时返回；完整正文 HTML，元素带 data-long-paragraph-id、data-long-paragraph-kind 和 data-long-paragraph-index | 字符串 |

> 正文中的站内文章链接仅展示当前可公开的标题；无可公开标题时显示网址，不提供受限标题；链接保留原网址目标及查询参数、片段。

> 锚点以本接口当前结果为准，建议与 includeContent 返回的正文共同使用。正文编辑或相关标题变化后应重新获取；分页只影响 list，contentHtml 始终为整篇正文。兼容既有段落标识；标识无法唯一对应时返回 HTTP 409，不会猜测评论归属。不存在、不可查看或非长篇文章返回 HTTP 404，非法分页或 includeContent 返回 HTTP 422。

##### 长篇段评列表

`GET /api/v3/articles/{articleId}/paragraph-comments`

读取段评及回复，也可读取已失效的段评关联。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| articleId | 长篇文章 ID，路径参数 | 1770000000001 |
| paragraphId | 可选，64 位小写段落锚点；不传则查询全文段评 | 64 位小写 SHA-256 |
| state | active（默认）、orphaned（段落失效）、all | active |
| sort | oldest（默认）、latest、hot | oldest |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1770000000001/paragraph-comments?state=all&sort=oldest&p=1&size=20' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 段评结果 |  |
| - list | 段评与回复的平铺列表，可通过 parentId 关联 | `[]` |
| -- id | 评论 ID | 字符串 |
| -- articleId | 所属文章 ID | 字符串 |
| -- parentId | 原评论 ID，独立段评时为空 | 字符串 |
| -- content | Markdown 正文，不可读时为空 | 字符串 |
| -- contentHtml | 正文 HTML，不可读时为空 | 字符串 |
| -- contentVisible | 当前阅读者是否可读正文 | 布尔值 |
| -- createdAt | 创建时间戳（毫秒） | 整数 |
| -- anonymous | 是否匿名 | 布尔值 |
| -- author | 公开作者资料 | {} |
| --- id / userName / userNickname / userAvatarURL | 公开 ID / 用户名 / 昵称 / 头像；匿名作者 ID 为空 |  |
| -- type | 段评固定为 1 | 整数 |
| -- paragraph | 段落关联信息 | {} |
| --- id / kind / index / state | 锚点 / 类型 / 位置 / active 或 orphaned |  |
| -- permalink | 文章内评论链接 | 字符串 |
| - pagination | 分页信息 | {} |
| -- p / size / total / pageCount | 当前页 / 每页数量 / 总数 / 总页数 |  |

> 仅楼主可见评论的正文仅评论者本人及楼主可读。当前段落摘要从长篇段落列表获取，评论对象不返回历史段落快照。段评与回复均参与分页；给定锚点下无匹配记录时返回空列表。不存在、不可查看或非长篇文章返回 HTTP 404，非法筛选、排序或分页返回 HTTP 422，段落标识无法唯一对应时返回 HTTP 409。

> 每条评论附带 `interactions`，其中 `vote` 含赞同数、反对数，`thanks` 含感谢数，`reactions` 含各表情的计数。登录读者同时获得自己的投票、感谢状态与费用、表态选择。正文不可见时 `interactions` 为 null。表态用户明细可通过单条表态接口读取。

##### 评论详情

`GET /api/v3/comments/{commentId}`

读取单条普通评论或段评，也可按 parentId 读取回复目标。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1770000000003' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 评论对象 |  |
| - id / articleId / parentId | 评论 ID / 所属文章 ID / 原评论 ID |  |
| - content / contentHtml / contentVisible | 正文 / 正文 HTML / 是否可读；不可读时正文为空 |  |
| - createdAt / anonymous | 创建时间戳（毫秒） / 是否匿名 |  |
| - author | 公开作者资料 | {} |
| -- id / userName / userNickname / userAvatarURL | 公开 ID / 用户名 / 昵称 / 头像；匿名作者 ID 为空 |  |
| - type | 0 普通评论，1 段评 | 整数 |
| - paragraph | 普通评论为 null；段评为关联信息 |  |
| -- id / kind / index / state | 锚点 / 类型 / 位置 / active 或 orphaned |  |
| - permalink | 文章内评论链接 | 字符串 |

> 不存在、已失效的评论或所属文章不可查看时返回 HTTP 404。仅楼主可见正文及匿名作者资料遵循段评列表的规则；有效段评标识无法唯一对应时返回 HTTP 409。

##### 读取评论当前位置

`GET /api/v3/comments/{commentId}/location`

查询普通评论或段评在当前列表中的位置，用于打开文章后定位评论。

普通评论附加 `?view=threads` 时，`data.page` 是根评论所在页，并返回 `rootId` 和 `replyPage`。目标是根评论时 `replyPage` 为 0，否则为该回复在 `view=replies` 中的页码。段评沿用原定位规则。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1770000000003/location' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 当前定位信息，不包含评论正文或作者身份 |  |
| - id / articleId | 评论 ID / 所属文章 ID |  |
| - type | 0 普通评论，1 段评 | 整数 |
| - page / size | 当前页码 / 固定每页20条，按评论ID升序 |  |
| - paragraph | 普通评论为 null；段评为当前分组信息 |  |
| -- id | 段落标识；有效旧标识归入当前兼容分组 | 字符串 |
| -- state | active 当前段评，orphaned 原段落已移除的段评 | 字符串 |

> 普通评论使用文章普通评论列表；段评使用返回的 paragraph.id 和 state 查询段评列表，二者均按 oldest、每页20条读取。私密正文不可见时仍可定位其列表占位，不会因此获得正文或匿名作者身份。
>
> 位置反映查询时的当前列表；删除、编辑或段落变化后可能需要重新查询，不保证页码永久不变。不存在、失效或所属文章不可查看，以及当前无法列出的评论返回 HTTP 404；非法ID返回422，位置暂不可计算返回503。

#### API v3 评论写入

> 写入请求触发 V3 通用频率限制时返回 HTTP 429，按 `Retry-After` 响应头等待后再试。

##### 发表评论或回复

`POST /api/v3/articles/{articleId}/comments`

在可评论的文章下发表评论、回复或长篇段评。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次发布的唯一请求键 | comment-post-20261017-001 |
| articleId | 文章 ID，路径参数 | 1770000000001 |
| content | 必填，Markdown 正文，1–4096 字符，不可全为空白 | 这篇文章写得很好 |
| anonymous | 可选，是否匿名，布尔值，默认 false；需要匿名评论权限 | false |
| visible | 可选，是否仅楼主可见，布尔值，默认 false；评论者本人仍可见 | false |
| parentId | 可选，当前文章内可读的原评论 ID；不传时发表独立评论 | 1770000000003 |
| paragraphId | 可选，v3 长篇段落列表提供的 64 位小写段落锚点；不传时发表普通评论，回复段评时自动继承原段落 | 64 位小写 SHA-256 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles/1770000000001/comments' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-post-20261017-001' \
  --data '{"content":"这篇文章写得很好","anonymous":false,"visible":false}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 发布结果 |  |
| - id | 新评论 ID | 字符串 |
| - permalink | 文章内评论链接；段评链接包含 paragraph 参数 | 字符串 |

> 需要绑定手机、具备评论权限并通过正文审核，收费和匿名余额条件沿用平台规则。回复目标必须属于当前文章且可读；回复段评时可省略 paragraphId，若传入则必须与原段落一致。独立段评必须指向当前正文中存在的段落。兼容既有段落标识；无法唯一对应时返回 HTTP 409，且不发表或扣款。
>
> 相同请求键及相同内容重试返回原发布结果，不重复发布或扣款；同键不同内容返回 HTTP 409。文章或原评论不存在、不可查看、跨文章回复、段落不存在时返回 HTTP 404；缺少权限、未绑定手机、文章禁止评论或评论状态未知时返回 HTTP 403；字段、审核或余额条件未满足时返回 HTTP 422。

##### 编辑本人评论

`PUT /api/v3/comments/{commentId}`

编辑本人已有评论或段评，保留作者、匿名状态、回复目标和段落关联。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次编辑的唯一请求键 | comment-edit-20261017-001 |
| commentId | 本人评论 ID，路径参数 | 1770000000003 |
| content | 必填，Markdown 正文，1–4096 字符，不可全为空白 | 更新后的评论 |
| visible | 可选，是否仅楼主可见，布尔值；不传保留原值，评论者本人仍可见 | false |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/comments/1770000000003' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-edit-20261017-001' \
  --data '{"content":"更新后的评论","visible":false}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 编辑结果 |  |
| - id | 评论 ID | 字符串 |
| - permalink | 文章内评论链接 | 字符串 |

> 正文需通过审核。编辑费用与五分钟规则沿用平台行为；窗口外的普通公开评论编辑即使正文未变化，也按原规则收费。相同请求键重试不重复编辑、扣款或发送提醒，重放不会覆盖后续编辑；同键不同内容返回 HTTP 409。
>
> 不存在、不属于本人或所属文章不可查看时返回 HTTP 404；文章锁定、评论关闭或状态未知、评论不可编辑或缺权限返回 HTTP 403。字段、审核或余额不满足要求返回 HTTP 422。

##### 删除本人评论

`DELETE /api/v3/comments/{commentId}`

删除满足平台条件的本人评论或段评，费用沿用原删除规则。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次删除的唯一请求键 | comment-delete-20261018-001 |
| commentId | 本人评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/comments/1770000000003' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-delete-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 删除结果 |  |
| - id | 评论 ID | 字符串 |
| - removed | 是否已删除，成功时为 true | 布尔值 |

> 请求体可省略或为 `{}`，不接受其他字段。已有回复、赞踩、感谢、已被采纳或积分不足时拒绝删除；匿名及私密评论仍沿用原删除费用，失败不扣款。
>
> 同键重试返回原结果，不重复扣费；删除后使用新键返回 HTTP 404。不存在、不属于本人或所属文章不可查看时返回 HTTP 404；缺少权限返回 HTTP 403；参数、互动或余额条件不满足时返回 HTTP 422，操作过于频繁返回 HTTP 429。
>
> 删除时清理该评论的 emoji reaction，处理可确认关联的评论通知，保留其他消息；成功字段与费用保持不变。

##### 读取评论感谢状态

`GET /api/v3/comments/{commentId}/thanks`

评论感谢状态及当前费用，适用于可阅读的普通评论和段评。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1770000000003/thanks' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 当前状态 |  |
| - id | 评论 ID | 字符串 |
| - thanked | 本人是否已感谢 | 布尔值 |
| - canThank | 是否为他人评论且本人尚未感谢 | 布尔值 |
| - thankCount | 当前感谢次数 | 整数 |
| - thankPoint | 默认感谢积分，匿名为 0 | 15 |
| - thankPointOptions | 可选积分数组，匿名为空数组 | [3,5,15] |

> canThank 为当前基本资格提示；权限、余额及最终费用在提交时重新校验。目标不存在、失效、作者不可用或正文不可阅读时返回 HTTP 404；缺少权限返回 HTTP 403，编号不合法返回 HTTP 422。

##### 感谢评论

`POST /api/v3/comments/{commentId}/thanks`

感谢可阅读的他人评论或段评，默认 15 积分。同一用户对同一评论仅感谢一次。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次感谢的唯一请求键 | comment-thank-20261018-001 |
| thankPoint | 可选整数，可选 3、5、15。省略按默认金额，匿名请省略。同键更改金额会冲突 | 15 |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/comments/1770000000003/thanks' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-thank-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 感谢结果 |  |
| - id | 评论 ID | 字符串 |
| - thanked | 是否已感谢，成功时为 true | 布尔值 |

> 请求体可省略、传 `{}` 或仅传 thankPoint。同键重试返回原结果，换键重复感谢也不重复扣费。匿名评论保留原有免转账规则。
>
> 评论不存在、不可阅读或作者不可用时返回 HTTP 404；缺少权限返回 HTTP 403；感谢自己、积分不足或参数不合法返回 HTTP 422，评论归属变化时返回 HTTP 409，操作过于频繁返回 HTTP 429。保存失败不扣款。

> 写入成功时，`data.interaction` 返回当前评论互动状态，字段同对应单条读取接口。相同幂等键保留原操作结果，当前状态可能已变化。目标已不可读时，`data.interaction` 为 null。状态补查失败时省略该字段。

##### 读取评论采纳状态

`GET /api/v3/comments/{commentId}/accept`

评论采纳状态及当前费用，适用于可阅读的普通评论和段评。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1770000000003/accept' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 当前状态 |  |
| - id | 评论 ID | 字符串 |
| - accepted | 当前评论是否已被采纳 | 布尔值 |
| - canAccept | 当前读者为问答文章作者、非评论作者，文章悬赏至少20积分且尚无采纳时为 true | 布尔值 |
| - offerPoint | 当前采纳费用；匿名评论为 0 | 整数 |

> canAccept 为当前基本资格提示；余额及最终资格在提交时重新校验。仅返回当前评论的状态，不提供其他被采纳评论的编号。目标不存在、失效、作者不可用或正文不可阅读时返回 HTTP 404；缺少权限返回 HTTP 403，编号不合法返回 HTTP 422。

##### 采纳评论

`POST /api/v3/comments/{commentId}/accept`

文章作者采纳一条可阅读的他人评论，悬赏积分及匿名免转账规则沿用平台行为。一篇文章仅能采纳一条评论。

> 仅支持问答文章（type=5），文章当前悬赏至少20积分；普通文章或低于最低悬赏时返回 HTTP 422。匿名回答仍沿用免转账规则，但文章也须满足上述资格。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次采纳的唯一请求键 | comment-accept-20261018-001 |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/comments/1770000000003/accept' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-accept-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 采纳结果 |  |
| - id | 被采纳评论 ID | 字符串 |
| - accepted | 是否已采纳，成功时为 true | 布尔值 |

> 请求体可省略或为 `{}`，不接受其他字段。相同请求键重试返回原结果；换用新键重复采纳同一评论也不重复付款。保存失败时不扣款。
> 已成功请求使用原键重试仍返回原结果；新键按文章当前类型及悬赏资格检查。
>
> 评论不存在、失效、不可阅读或作者不可用时返回 HTTP 404；非文章作者或缺少权限返回 HTTP 403；采纳自己、余额不足或参数不合法返回 HTTP 422；已有其他采纳或评论归属变化返回 HTTP 409；操作过于频繁返回 HTTP 429。

#### API v3 文章与评论历史

##### 文章历史列表

`GET /api/v3/articles/{articleId}/revisions`

分页读取文章历史元数据。需要Bearer Token（content.read）；作者本人可读，其他读者还需文章历史查看权限，并且当前可以阅读文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| articleId | 文章ID | 1636516552191 |
| p | 页码，默认1 | 1 |
| size | 每页条数，默认20，最多50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1636516552191/revisions?p=1&size=20' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.items | 按时间升序的历史元数据 | [] |
| - id | 版本ID；current表示当前虚拟版本 | 1761000000000 |
| - time | 版本时间戳（毫秒） | 1761000000000 |
| - index | 从1开始的全列表序号 | 1 |
| - current | 是否当前虚拟版本 | false |
| data.pagination | 分页信息 | {} |
| - page | 当前页 | 1 |
| - size | 每页条数 | 20 |
| - total | 版本总数，包含存在的current | 3 |
| - pageCount | 总页数 | 1 |

> 只有已有存储历史且当前标题或正文与最后版本忽略空白后不同时，才会追加current。历史不包含每次编辑的完整审计；正文没有当时权限快照，当前获准读者可能读到后来删除的文字。

##### 文章历史详情

`GET /api/v3/articles/{articleId}/revisions/{revisionId}`

读取清洗后的历史标题和正文。需要Bearer Token（content.read），访问范围同文章历史列表。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| articleId | 文章ID | 1636516552191 |
| revisionId | 列表中的版本ID或current | 1761000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1636516552191/revisions/1761000000000' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 版本ID | 1761000000000 |
| data.time | 版本时间戳（毫秒） | 1761000000000 |
| data.index | 全列表序号 | 1 |
| data.current | 是否当前虚拟版本 | false |
| data.title | HTML编码后的标题 | 历史标题 |
| data.content | 沿旧历史格式清洗后的正文，保留换行，并非原始Markdown | 历史正文 |

> 不返回编辑者真实ID或额外的打赏内容。current仅在历史列表确有该条目时存在，否则404。

##### 评论历史列表

`GET /api/v3/comments/{commentId}/revisions`

分页读取评论历史元数据。需要Bearer Token（content.read）；评论作者本人可读，其他读者还需评论历史查看权限，且当前可读评论及所属文章。私密评论只允许评论作者、文章作者双方。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| commentId | 评论ID | 1761000000100 |
| p | 页码，默认1 | 1 |
| size | 每页条数，默认20，最多50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1761000000100/revisions?p=1&size=20' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.items | 升序历史元数据，结构同文章历史列表 | [] |
| - id | 版本ID或current | current |
| - time | 存储版本时间戳；评论current修改时间未知，返回null | null |
| - index | 全列表序号 | 2 |
| - current | 是否当前虚拟版本 | true |
| data.pagination | page、size、total、pageCount | {} |

> 仅已有存储历史且当前原始正文与最后存储版本忽略空白后不同时追加current。不返回匿名作者真实ID；历史正文没有当时权限快照，当前获准读者可能读到后来删除的文字。

##### 评论历史详情

`GET /api/v3/comments/{commentId}/revisions/{revisionId}`

读取清洗后的评论历史正文。需要Bearer Token（content.read），访问范围同评论历史列表。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| commentId | 评论ID | 1761000000100 |
| revisionId | 列表中的版本ID或current | current |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1761000000100/revisions/current' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 版本ID或current | current |
| data.time | 存储版本时间戳；current为null | null |
| data.index | 全列表序号 | 2 |
| data.current | 是否当前虚拟版本 | true |
| data.content | 沿旧历史格式清洗后的正文，保留换行，并非原始Markdown | 评论正文 |

> current仅在列表确有该条目时存在，否则404；不返回修订者真实ID或其他内部字段。

#### API v3 文章感谢与打赏

##### 读取文章感谢状态

`GET /api/v3/articles/{articleId}/thanks`

读取本人是否感谢过文章、当前感谢次数及感谢费用。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| articleId | 文章 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1770000000003/thanks' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 感谢状态 |  |
| - id | 文章 ID | 字符串 |
| - thanked | 本人是否已感谢 | 布尔值 |
| - thankCount | 当前感谢次数 | 整数 |
| - thankPoint | 默认感谢积分，匿名为 0 | 20 |
| - thankPointOptions | 可选积分数组，匿名为空数组 | [5,10,20,50] |

> 文章不存在、作者不可用或不可阅读时返回 HTTP 404。锁定但仍可阅读的文章沿用原感谢规则。

##### 感谢文章

`POST /api/v3/articles/{articleId}/thanks`

感谢可阅读的他人文章，默认 20 积分。匿名文章免转账。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次感谢的唯一请求键 | article-thank-20261018-001 |
| thankPoint | 可选整数，可选 5、10、20、50。省略按默认金额，匿名请省略。同键更改金额会冲突 | 20 |
| articleId | 文章 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles/1770000000003/thanks' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: article-thank-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 感谢结果 |  |
| - id | 文章 ID | 字符串 |
| - thanked | 成功时为 true | 布尔值 |

> 请求体可省略、传 `{}` 或仅传 thankPoint。同键重试返回原结果，换新键重复感谢也不再次扣款、计数或提醒；保存失败不扣款。
>
> 感谢本人文章、余额或参数条件不满足时返回 HTTP 422；目标不可用或不可阅读返回 HTTP 404，缺少权限返回 HTTP 403，文章归属变化返回 HTTP 409，操作过于频繁返回 HTTP 429。

> 成功响应可包含 `data.interaction`，表示当前感谢状态。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 读取文章打赏状态

`GET /api/v3/articles/{articleId}/reward`

读取本人打赏状态和文章当前打赏价格。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| articleId | 文章 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1770000000003/reward' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 打赏状态 |  |
| - id | 文章 ID | 字符串 |
| - rewarded | 本人已打赏或本人是文章作者时为 true | 布尔值 |
| - rewardPoint | 文章当前打赏积分；小于 1 表示未启用打赏 | 整数 |

> 正文通过文章详情接口读取，需要 content.read。文章不存在、作者不可用或不可阅读时返回 HTTP 404。

##### 打赏文章

`POST /api/v3/articles/{articleId}/reward`

按提交时文章设定的价格打赏，成功后通过文章详情读取打赏正文。匿名文章保留免转账规则。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次打赏的唯一请求键 | article-reward-20261018-001 |
| articleId | 文章 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles/1770000000003/reward' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: article-reward-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 打赏结果 |  |
| - id | 文章 ID | 字符串 |
| - rewarded | 成功时为 true | 布尔值 |

> 请求体可省略或为 `{}`，不接受自定义价格。同键重试返回原结果，换新键重复打赏也不再次扣款或提醒；文章价格调整后，已有打赏记录不会再次付款。保存失败不扣款。
>
> 打赏本人文章、文章未启用打赏、余额或参数条件不满足返回 HTTP 422；目标不可用或不可阅读返回 HTTP 404，缺少权限返回 HTTP 403，文章归属变化返回 HTTP 409，操作过于频繁返回 HTTP 429。作者可直接通过文章详情读取自己的打赏正文。

#### API v3 文章投票

##### 读取文章投票

`GET /api/v3/articles/{articleId}/vote`

读取本人对可阅读文章的投票，以及文章当前赞踩计数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| articleId | 文章 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/1770000000003/vote' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 投票状态 |  |
| - id | 文章 ID | 字符串 |
| - vote | 本人投票：up、down；未投票为 null |  |
| - upCount | 当前赞数 | 整数 |
| - downCount | 当前踩数 | 整数 |

> 文章不存在、失效、作者不可用或不可阅读时返回 HTTP 404；缺少 content.read 返回 HTTP 403，ID 格式不合法返回 HTTP 422。

##### 设置文章投票

`PUT /api/v3/articles/{articleId}/vote`

设置赞或踩。重复设置相同值不会取消投票，从赞改为踩或从踩改为赞会同步更新计数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次设置的唯一请求键 | article-vote-20261018-001 |
| articleId | 文章 ID，路径参数 | 1770000000003 |
| vote | 必填，只接受 up 或 down | up |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/articles/1770000000003/vote' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: article-vote-20261018-001' \
  --data '{"vote":"up"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 本次操作结果 |  |
| - id | 文章 ID | 字符串 |
| - vote | 设置后的本人投票：up 或 down | up |
| - upCount | 本次操作后的赞数 | 整数 |
| - downCount | 本次操作后的踩数 | 整数 |

> 普通用户不能对本人文章投票。字段或自投条件不满足时返回 HTTP 422；目标不可用或不可阅读时返回 HTTP 404，缺少权限返回 HTTP 403，文章归属变化时返回 HTTP 409，操作过于频繁返回 HTTP 429。
>
> 相同请求键及相同 vote 重试返回原结果，不重复修改计数或发送提醒。换用新键设置相同值也不重复计数；同键改变 vote 或改为清除操作返回 HTTP 409。重放结果包含原操作时的计数，不覆盖后续投票；获取最新状态请调用读取接口。

> 成功响应可包含 `data.interaction`，表示当前投票状态。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 清除文章投票

`DELETE /api/v3/articles/{articleId}/vote`

清除本人的赞或踩；本来未投票时保持不变。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.write | Bearer TOKEN |
| Idempotency-Key | 本次清除的唯一请求键 | article-vote-clear-20261018-001 |
| articleId | 文章 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/articles/1770000000003/vote' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: article-vote-clear-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 本次操作结果 |  |
| - id | 文章 ID | 字符串 |
| - vote | 清除后为 null |  |
| - upCount | 本次操作后的赞数 | 整数 |
| - downCount | 本次操作后的踩数 | 整数 |

> 请求体可省略或为 `{}`，不接受其他字段。同键重试返回原结果，换新键重复清除也不重复改变计数；重放不会覆盖后续投票。目标和权限限制与设置接口一致，保存失败不改变投票及计数。

#### API v3 评论投票

> 成功响应可包含 `data.interaction`，表示当前投票状态。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 读取评论投票

`GET /api/v3/comments/{commentId}/vote`

读取本人对可阅读评论的投票，以及评论当前赞踩计数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/comments/1770000000003/vote' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 投票状态 |  |
| - id | 评论 ID | 字符串 |
| - vote | 本人投票：up、down；未投票为 null |  |
| - upCount | 当前赞数 | 整数 |
| - downCount | 当前踩数 | 整数 |

> 评论不存在、失效、作者不可用或不可阅读时返回 HTTP 404；缺少 content.read 返回 HTTP 403，ID 格式不合法返回 HTTP 422。

##### 设置评论投票

`PUT /api/v3/comments/{commentId}/vote`

设置赞或踩。重复设置相同值不会取消投票，从赞改为踩或从踩改为赞会同步更新计数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次设置的唯一请求键 | comment-vote-20261018-001 |
| commentId | 评论 ID，路径参数 | 1770000000003 |
| vote | 必填，只接受 up 或 down | up |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/comments/1770000000003/vote' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-vote-20261018-001' \
  --data '{"vote":"up"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 本次操作结果 |  |
| - id | 评论 ID | 字符串 |
| - vote | 设置后的本人投票：up 或 down | up |
| - upCount | 本次操作后的赞数 | 整数 |
| - downCount | 本次操作后的踩数 | 整数 |

> 普通用户不能对本人评论投票。字段或自投条件不满足时返回 HTTP 422；目标不可用或不可阅读时返回 HTTP 404，缺少权限返回 HTTP 403，评论归属变化时返回 HTTP 409，操作过于频繁返回 HTTP 429。
>
> 相同请求键及相同 vote 重试返回原结果，不重复修改计数或发送提醒。换用新键设置相同值也不重复计数；同键改变 vote 或改为清除操作返回 HTTP 409。重放结果包含原操作时的计数，不覆盖后续投票；获取最新状态请调用读取接口。

> 写入成功时，`data.interaction` 返回当前评论互动状态，字段同对应单条读取接口。相同幂等键保留原操作结果，当前状态可能已变化。目标已不可读时，`data.interaction` 为 null。状态补查失败时省略该字段。

##### 清除评论投票

`DELETE /api/v3/comments/{commentId}/vote`

清除本人的赞或踩；本来未投票时保持不变。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 comments.write | Bearer TOKEN |
| Idempotency-Key | 本次清除的唯一请求键 | comment-vote-clear-20261018-001 |
| commentId | 评论 ID，路径参数 | 1770000000003 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/comments/1770000000003/vote' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: comment-vote-clear-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 本次操作结果 |  |
| - id | 评论 ID | 字符串 |
| - vote | 清除后为 null |  |
| - upCount | 本次操作后的赞数 | 整数 |
| - downCount | 本次操作后的踩数 | 整数 |

> 请求体可省略或为 `{}`，不接受其他字段。同键重试返回原结果，换新键重复清除也不重复改变计数；重放不会覆盖后续投票。目标和权限限制与设置接口一致，保存失败不改变投票及计数。

> 写入成功时，`data.interaction` 返回当前评论互动状态，字段同对应单条读取接口。相同幂等键保留原操作结果，当前状态可能已变化。目标已不可读时，`data.interaction` 为 null。状态补查失败时省略该字段。

#### API v3 表态

##### 可用表情

`GET /api/v3/reactions/emojis`

读取可用于表态的 value 与 emoji 对照。可携带 Bearer 访问令牌（content.read）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选） | Bearer TOKEN |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/reactions/emojis'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 结果 |  |
| - list | 可用表情数组 | [] |
| -- value / emoji | 提交值 / 对应表情，如 heart / ❤️ |  |

##### 读取文章表态

`GET /api/v3/articles/{targetId}/reactions`

读取当前可访问文章的表态汇总。可携带 Bearer 访问令牌（content.read）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选） | Bearer TOKEN |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/articles/1770000000000/reactions'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |

> 目标不存在或当前不可访问时返回 HTTP 404。

##### 设置文章表态

`PUT /api/v3/articles/{targetId}/reactions`

设置当前账号对该文章的表情，需要 reactions.write。同一账号、同一目标同时保留一个表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | reaction-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |
| value | 可用表情的 value，见可用表情接口 | heart |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/articles/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: reaction-example-1' \
  --header 'Content-Type: application/json' --data '{"value":"heart"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |
| - changed | 本次首次执行是否改变表态状态 | 布尔值 |

> 目标不存在或当前不可访问时返回 HTTP 404。相同幂等键重试返回原结果，不会覆盖后来更改的状态；同一目标设置与清除请使用不同键，否则返回 HTTP 409。重复设置相同 value 不会取消表态，changed=false；设置其他 value 会替换原表情。

> 成功响应可包含 `data.interaction`，表示当前文章表态状态。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 清除文章表态

`DELETE /api/v3/articles/{targetId}/reactions`

清除当前账号对该文章的表情，需要 reactions.write。同一账号、同一目标同时保留一个表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | reaction-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/articles/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: reaction-example-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |
| - changed | 本次首次执行是否改变表态状态 | 布尔值 |

> 目标不存在或当前不可访问时返回 HTTP 404。相同幂等键重试返回原结果，不会覆盖后来更改的状态；同一目标设置与清除请使用不同键，否则返回 HTTP 409。请求体可省略或为 {}；没有表态时成功返回 changed=false。

> 成功响应可包含 `data.interaction`，表示当前文章表态状态。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 读取评论表态

`GET /api/v3/comments/{targetId}/reactions`

读取当前可访问评论的表态汇总。可携带 Bearer 访问令牌（content.read）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选） | Bearer TOKEN |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/comments/1770000000000/reactions'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |

> 目标不存在或当前不可访问时返回 HTTP 404。评论表态同样遵循目标文章的阅读权限，私密评论仅有权阅读正文的账号可访问。

##### 设置评论表态

`PUT /api/v3/comments/{targetId}/reactions`

设置当前账号对该评论的表情，需要 reactions.write。同一账号、同一目标同时保留一个表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | reaction-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |
| value | 可用表情的 value，见可用表情接口 | heart |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/comments/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: reaction-example-1' \
  --header 'Content-Type: application/json' --data '{"value":"heart"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |
| - changed | 本次首次执行是否改变表态状态 | 布尔值 |

> 目标不存在或当前不可访问时返回 HTTP 404。评论表态同样遵循目标文章的阅读权限，私密评论仅有权阅读正文的账号可访问。相同幂等键重试返回原结果，不会覆盖后来更改的状态；同一目标设置与清除请使用不同键，否则返回 HTTP 409。重复设置相同 value 不会取消表态，changed=false；设置其他 value 会替换原表情。

> 写入成功时，`data.interaction` 返回当前评论互动状态，字段同对应单条读取接口。相同幂等键保留原操作结果，当前状态可能已变化。目标已不可读时，`data.interaction` 为 null。状态补查失败时省略该字段。

##### 清除评论表态

`DELETE /api/v3/comments/{targetId}/reactions`

清除当前账号对该评论的表情，需要 reactions.write。同一账号、同一目标同时保留一个表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | reaction-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/comments/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: reaction-example-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |
| - changed | 本次首次执行是否改变表态状态 | 布尔值 |

> 目标不存在或当前不可访问时返回 HTTP 404。评论表态同样遵循目标文章的阅读权限，私密评论仅有权阅读正文的账号可访问。相同幂等键重试返回原结果，不会覆盖后来更改的状态；同一目标设置与清除请使用不同键，否则返回 HTTP 409。请求体可省略或为 {}；没有表态时成功返回 changed=false。

> 写入成功时，`data.interaction` 返回当前评论互动状态，字段同对应单条读取接口。相同幂等键保留原操作结果，当前状态可能已变化。目标已不可读时，`data.interaction` 为 null。状态补查失败时省略该字段。

##### 读取聊天室消息表态

`GET /api/v3/chat/messages/{targetId}/reactions`

读取当前可访问聊天室消息的表态汇总。需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/chat/messages/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |

> 目标不存在或当前不可访问时返回 HTTP 404。

##### 设置聊天室消息表态

`PUT /api/v3/chat/messages/{targetId}/reactions`

设置当前账号对该聊天室消息的表情，需要 reactions.write。同一账号、同一目标同时保留一个表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | reaction-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |
| value | 可用表情的 value，见可用表情接口 | heart |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/chat/messages/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: reaction-example-1' \
  --header 'Content-Type: application/json' --data '{"value":"heart"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |
| - changed | 本次首次执行是否改变表态状态 | 布尔值 |

> 目标不存在或当前不可访问时返回 HTTP 404。相同幂等键重试返回原结果，不会覆盖后来更改的状态；同一目标设置与清除请使用不同键，否则返回 HTTP 409。重复设置相同 value 不会取消表态，changed=false；设置其他 value 会替换原表情。

> 成功回执可带 data.interaction，表示当前可见的表态状态。目标已不可查看时该字段为 null。状态补查失败时省略该字段。

##### 清除聊天室消息表态

`DELETE /api/v3/chat/messages/{targetId}/reactions`

清除当前账号对该聊天室消息的表情，需要 reactions.write。同一账号、同一目标同时保留一个表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | reaction-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/chat/messages/1770000000000/reactions' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: reaction-example-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 表态结果 |  |
| - targetId | 目标 ID | 字符串 |
| - targetType | 目标类型，可为 article、comment 或 chat | article |
| - groupType | 表态分组，固定为 emoji | emoji |
| - currentUserReaction | 当前账号的 value，无表态为空字符串；匿名读取为空字符串 | 字符串 |
| - summary | 表情汇总数组，仅包含数量大于零的表情 |  |
| -- value | 提交值 | 字符串 |
| -- emoji | 展示表情 | 字符串 |
| -- count | 表态数量 | 整数 |
| -- selected | 当前账号是否选择 | 布尔值 |
| -- users | 展示名称数组 | [] |
| -- userDetails | 公开用户展示资料数组 | [] |
| --- userName | 用户名 | 字符串 |
| --- displayName | 展示名称 | 字符串 |
| --- avatarURL | 头像地址 | 字符串 |
| - changed | 本次首次执行是否改变表态状态 | 布尔值 |

> 目标不存在或当前不可访问时返回 HTTP 404。相同幂等键重试返回原结果，不会覆盖后来更改的状态；同一目标设置与清除请使用不同键，否则返回 HTTP 409。请求体可省略或为 {}；没有表态时成功返回 changed=false。

#### API v3 文章热度

##### 读取文章当前热度

`GET /api/v3/articles/{articleId}/heat`

读取可访问文章的当前连接热度，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| articleId | 路径参数，文章 ID | 123456789 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/123456789/heat' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前热度 | `{...}` |
| - articleId | 文章 ID | 123456789 |
| - heat | 当前节点的文章连接数近似值，无连接时为 0 | 3 |

> 多个标签页或设备分别计数；该值不是去重人数、累计浏览量或全站在线人数。重新查询会得到当前值，不提供历史游标。文章不存在或不可访问时返回 HTTP 404。

#### API v3 文章实时订阅

##### 获取文章连接票据

`POST /api/v3/articles/{articleId}/realtime-ticket`

订阅一篇当前可阅读文章的变更提示，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 content.read | Bearer ACCESS_TOKEN |
| articleId | 路径参数，文章 ID | 1636516552191 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/articles/1636516552191/realtime-ticket' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 连接凭据 | `{...}` |
| - ticket | 一次性连接票据 | OPAQUE_TICKET |
| - expiresIn | 可用于认证的剩余秒数，最多60秒 | 60 |
| - path | 同一服务上的 WebSocket 路径，包含部署路径 | /api/v3/realtime |
| - channel | 订阅类型，固定为 article | article |
| - articleId | 本票据绑定的文章 ID | 1636516552191 |

> 请求体可省略或为 `{}`，不接受自定义用户、频道、文章、scope 或有效期。每次请求签发新票据，无需 Idempotency-Key；票据最多成功使用一次，不能在连接中更换文章。
>
> 无访问凭据返回 HTTP 401，缺少 content.read 返回 HTTP 403，文章不存在或无权阅读返回 HTTP 404，非法文章 ID 或多余字段返回 HTTP 422；实时文章服务暂不可用返回 HTTP 503（realtime_unavailable）。

##### 连接文章通道

`WS /api/v3/realtime`

使用文章票据响应的 path 连接。收到 authentication.required 后发送 authenticate，认证成功收到 ready；后续收到 article.changed 时重新读取文章、评论或 reaction。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | 认证消息固定为 authenticate | authenticate |
| ticket | 上一步取得的文章票据 | OPAQUE_TICKET |

请求示例：

```bash
SOCKET_TICKET='OPAQUE_TICKET' node --input-type=module <<'JS'
const socket = new WebSocket('wss://fishpi.cn/api/v3/realtime');
let heartbeat;
socket.addEventListener('close', () => clearInterval(heartbeat));
socket.addEventListener('message', ({ data }) => {
  const message = JSON.parse(data);
  if (message.type === 'authentication.required') {
    socket.send(JSON.stringify({ type: 'authenticate', ticket: process.env.SOCKET_TICKET }));
  } else if (message.type === 'ready') {
    heartbeat = setInterval(() => {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'ping' }));
    }, 25000);
  } else if (message.type === 'article.changed') {
    console.log('请重新读取文章及评论', message.data.articleId);
  } else {
    console.log(message);
  }
});
JS
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | authentication.required、ready、pong 或 article.changed | ready |
| data | 消息数据；authentication.required 与 pong 为空对象 | `{...}` |
| - channel | ready 中的订阅类型 | article |
| - articleId | ready 与 article.changed 中的目标文章 ID | 1636516552191 |
| - expiresAt | ready 中的连接授权到期时间，毫秒时间戳 | 1792304100000 |

> 连接地址不带查询参数。认证成功后需定期发送 `{"type":"ping"}`，收到 pong；建议每25秒一次，连续60秒未发送会关闭连接。服务端推送不会代替客户端心跳，连接授权到期仍需重新取票连接。票据重放、过期、非法消息、访问令牌失效或失去文章阅读权限时连接关闭；文章删除后应重新请求 HTTP 接口确认状态。
>
> article.changed 提示文章、评论或 emoji reaction 已变化，不携带正文、评论作者或互动明细。请用同一访问身份重新读取相应 HTTP 接口。提示可能合并或重复，不提供持久化重放；首次连接及重连后应主动读取 HTTP 状态。
>
> 连接有效期不超过原访问令牌到期时间；刷新令牌不会延长已有连接，需重新取票连接。文章连接不接收通知提示或聊天消息；本接口不提供在线人数或热度事件。

#### API v3 清风明月写入与详情

> 成功回执可带 data.interaction，表示当前可见的表态状态。目标已不可查看时该字段为 null。状态补查失败时省略该字段。

##### 发布清风明月

`POST /api/v3/breezemoons`

发布一条清风明月，需要 `content.write`、账号具备发布权限且已绑定手机号码。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | breezemoon-create-1 |
| content | 正文，去除首尾空白后 1–512 字符；HTML 标签会被移除 | 今日晴，适合摸鱼 |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/v3/breezemoons' \
  --header 'Authorization: Bearer TOKEN' --header 'Idempotency-Key: breezemoon-create-1' \
  --header 'Content-Type: application/json' --data '{"content":"今日晴，适合摸鱼"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 已发布记录 |  |
| - id / content / contentHtml | ID / 正文 / 渲染正文 |  |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒时间戳 |  |
| - author | 公开作者资料 | {} |
| -- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |

> 审核未通过返回 HTTP 422，未绑定手机返回 HTTP 403，操作过于频繁返回 HTTP 429。相同幂等键与正文重试返回原记录，不会重复发布；同键使用不同正文返回 HTTP 409。清风明月列表设为不公开时仍可发布，但不会进入全站公开列表。

##### 清风明月详情

`GET /api/v3/breezemoons/{breezemoonId}`

读取一条当前可访问的清风明月。可携带 Bearer 访问令牌（`content.read`）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| breezemoonId | URL 参数，清风明月 ID | 1770000000000 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/breezemoons/1770000000000'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 清风明月记录 |  |
| - id / content / contentHtml | ID / 正文 / 渲染正文 |  |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒时间戳 |  |
| - author | 公开作者资料 | {} |
| -- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |

> 遵循作者的清风明月列表公开设置；本人或具备相应权限的账号可读取私密列表记录。不存在、不可访问或已失效的记录返回 HTTP 404。

##### 编辑本人的清风明月

`PUT /api/v3/breezemoons/{breezemoonId}`

替换本人清风明月的正文，需要 `content.write` 和编辑权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | breezemoon-edit-1 |
| breezemoonId | URL 参数，清风明月 ID | 1770000000000 |
| content | 正文，去除首尾空白后 1–512 字符 | 更新后的正文 |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/breezemoons/1770000000000' \
  --header 'Authorization: Bearer TOKEN' --header 'Idempotency-Key: breezemoon-edit-1' \
  --header 'Content-Type: application/json' --data '{"content":"更新后的正文"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 更新后的记录 |  |
| - id / content / contentHtml | ID / 正文源文本 / 清洗后的渲染正文 |  |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒时间戳 |  |
| - author | 公开作者资料 | {} |
| -- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |

> 沿用原编辑规则，保留正文源标记；页面展示请使用清洗后的 contentHtml，或把 content 当作文本。审核未通过返回 HTTP 422；不存在、非本人或失效记录返回 HTTP 404。编辑不改变作者和创建时间。同键重试返回原编辑结果，不会覆盖后续编辑；同键提交不同正文返回 HTTP 409。

##### 本人的清风明月关注流

`GET /api/v3/me/watching/breezemoons`

分页读取当前账号关注用户的公开清风明月，需要 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/me/watching/breezemoons?p=1&size=20' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 清风明月记录，按发布时间倒序 | `[]` |
| -- id | 清风 ID | 字符串 |
| -- content | 正文 | 字符串 |
| -- contentHtml | 渲染正文 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- author | 公开作者资料 | {} |
| --- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 只包含关注用户公开且有效的内容。没有关注用户或没有可展示内容时返回空列表，不回退为全站列表。

##### 删除本人的清风明月

`DELETE /api/v3/breezemoons/{breezemoonId}`

删除当前账号发布的记录，需要 `content.write` 和删除权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | breezemoon-delete-1 |
| breezemoonId | URL 参数，清风明月 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/breezemoons/1770000000000' \
  --header 'Authorization: Bearer TOKEN' --header 'Idempotency-Key: breezemoon-delete-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 空对象 | `{}` |

> 请求体可省略或为 `{}`。其他账号的记录、记录不存在时返回 HTTP 404；成功后使用原幂等键重试仍成功。删除后重试原发布请求不会重新创建内容。

##### 清风明月实时订阅

`POST /api/v3/breezemoons/realtime-ticket`

需要 V3 Bearer 和 `content.read`。请求体可省略或为 `{}`。响应的 `data` 包含一次性 `ticket`、`expiresIn`、`path`（`/api/v3/realtime`）及 `channel`（`breezemoons`），沿用 V3 WebSocket 的认证、心跳、过期和连接限制。

同一 Rhythm 实例上的公开清风发布、编辑或删除提交后，已认证的该频道连接可收到 `{"type":"breezemoons.changed","data":{}}`。事件可以合并，不携带正文、作者或编号。收到事件或重连后，客户端重新读取 `GET /api/v3/breezemoons`。旧版 `/user-channel` 继续提供原有发布通知。

### 聊天与通知

#### API v3 聊天室消息

##### 发送普通消息

`POST /api/v3/chat/messages`

发送当前账号的普通聊天室正文，需要 content.write 和 Idempotency-Key。成功后可使用消息查询接口读取详情，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| content | 消息正文，支持 Markdown，最多4096字符。仅发送引用时可留空 | 大家好！ |
| replyToMessageId | 可选，原消息 ID，1 至 32 位数字组成的字符串。设置后另需 content.read | 1792304100000 |
| client | 客户端标记，可选，格式为品牌/版本，支持 `Deepseek Harness`、`Codex`、`WPS` 等客户端名，最多128字符 | WPS/1.0 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/messages' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: chat-message-001' \
  --data '{"content":"大家好！","client":"Web/MyClient"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 发送结果 | |
| - id | 消息 ID | 1792304100000 |
| - createdAt | 发送时间 | 1792304100000 |

> 发送引用时，只需传原消息 ID 和自己写的正文。服务端读取当前可见原消息并生成旧客户端可显示的 Markdown，合并后仍受 4096 字符上限和内容规则约束。来源不可见或已撤回时返回 HTTP 404。已提交的同键重放直接返回回执，无需再次读取来源。
>
> 普通正文也支持管理员执法命令：账号具备旧版执法权限时，`执法` 或 `zf` 前缀会复用旧聊天室命令处理；无权限返回 HTTP 403（forbidden）。命令首次提交成功后执行一次，同键同内容重试不会重复执行。完整的红包、音乐、天气、话题、弹幕业务包装及红包/天气/音乐卡片 JSON 仍返回 HTTP 422（special_message_required）；解释性引用按普通正文发送，不执行业务命令或自动 AI 回复。
>
> 正文按平台规则处理并去除首尾空白。client 使用支持的品牌和格式，不能识别的标记不展示。未绑定手机或当前账号不可发言时拒绝发送；需要再次确认正文时返回 HTTP 409（confirmation_required），请使用原 Idempotency-Key 和原请求体再次发送。
>
> 同键同内容重试返回首次结果，不重复发送或扣分；同键不同内容返回 HTTP 409（idempotency_conflict）。服务端错误或断线后也请使用原键和原请求体重试确认结果。广播和提醒可能延迟或丢失，客户端应结合消息查询与实时提示同步记录。

> 服务端按发送时的设置为符合条件的 V3 消息生成可选 `tail`，并按当前宠物状态生成可选 `petStatus`。客户端只发送原正文和可选 `client`，新字段从消息读取接口取得。小尾巴在发送时也会经过内容审核，审核未通过返回 HTTP 422 `content_rejected`，本次消息不会保存。

##### 撤回聊天室消息

`DELETE /api/v3/chat/messages/{messageId}`

撤回当前账号发布的聊天室消息，需要 content.write 和 Idempotency-Key。第一方网页的管理员、OP、纪律委员另可沿用旧站权限撤回他人普通消息；第三方访问令牌始终只能撤回本人消息。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次操作的幂等键 | chat-withdraw-001 |
| messageId（Path） | 待撤回消息 ID | 1792304100000 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/chat/messages/1792304100000' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: chat-withdraw-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 撤回结果 | |
| - id | 消息 ID | 1792304100000 |
| - removed | 已撤回 | true |
| - cost | 本次消耗积分 | 32 |

> 无需请求体，也可发送空 JSON 对象。普通用户每天可撤回多次，当天费用依次为 0、32、64……积分，与旧撤回接口共享计次；改名和服务重启不重置计次，平台自然日切换后重新计算。原有管理角色的免费规则保留。
>
> 不存在、已撤回或无权撤回的消息返回 HTTP 404；红包消息对所有角色返回 HTTP 409（message_not_removable），积分不足返回 HTTP 409（insufficient_points）。未提交成功的操作不会扣分或增加计次。 拒绝撤回时保留消息及已有互动，客户端无需按撤回成功清理记录。
>
> 同键重试返回首次成功回执，不重复扣分。报错或断线后请保留原消息 ID 和幂等键重试确认，不要换键；成功后可用消息查询接口确认 HTTP 404，并清理本地记录及 reaction。实时提示可能延迟或丢失。
>
> 回执仍绑定当前账号、目标 ID 和原幂等键，只包含 id、removed、cost。随后角色或客户端变化时可恢复该历史元数据，但不会再次删除、扣分或广播，也不授予新的管理操作；身份和 content.write 校验仍照常执行。
>
> 撤回后消息不再对外可读，平台保留非公开的撤回记录用于管理核查。保存记录失败时撤回不生效，也不会扣分或增加计次；同键重试不会重复生成撤回记录。

##### 查询当前话题

`GET /api/v3/chat/topic`

读取当前聊天室话题，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/topic' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 当前话题 | |
| - text | 话题纯文本 | 今天摸什么鱼？ |

> text 应作为纯文本展示。话题修改后会保存，重启不会清空；后续修改会更新当前值。

##### 修改聊天室话题

`PUT /api/v3/chat/topic`

设置聊天室话题，需要 content.write，每次成功修改消耗 16 积分。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |
| Content-Type（Header） | JSON 请求体 | application/json |
| Idempotency-Key（Header） | 本次操作的唯一键，重试时保持不变 | topic-20261019-1 |
| text | 话题文本，最多 64 个 UTF-16 单位；按聊天室话题字符规则过滤并去除首尾空白，结果不能为空 | 今天摸什么鱼？ |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/chat/topic' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: topic-20261019-1' \
  --data '{"text":"今天摸什么鱼？"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 本次修改结果 | |
| - text | 保存后的话题纯文本 | 今天摸什么鱼？ |
| - cost | 本次话题费用 | 16 |
| - revision | 字符串形式的变更版本 | 123 |

> 超长或无有效内容返回 HTTP 422；余额不足返回 HTTP 409（insufficient_points）。需要再次确认时返回 HTTP 409（confirmation_required），使用原键及原请求体再次发送。
>
> 同键同内容重试返回原结果，不重复扣费；同键换内容返回 HTTP 409（idempotency_conflict）。断线或服务端错误后也请保留原键重试。另用新键修改，即使文本相同仍按一次修改收费。原结果不代表最新话题，读取当前值请调用 GET /api/v3/chat/topic。
>
> 新旧话题修改均保存当前值，话题与费用未提交成功时不扣分；旧入口正常请求和成功字段保持。客户端应将话题作为纯文本展示。

##### 发送音乐卡片

`POST /api/v3/chat/music`

发送音乐卡片，需要 content.write。标题和来源作为纯文本展示，沿聊天室普通发言资格。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |
| Content-Type（Header） | JSON 请求体 | application/json |
| Idempotency-Key（Header） | 本次发送的唯一键，重试保持不变 | music-20261024-1 |
| title | 去首尾空白，1至128个UTF-16字符的纯文本 | 午后音乐 |
| from | 可省略或空，去首尾空白，最多64个UTF-16字符的纯文本 | 分享者 |
| source | 1至32位网易云歌曲ID，或最多2048字符的合法HTTPS音频地址 | 123456 |
| coverURL | 可省略或空，最多2048字符的合法HTTPS封面地址 | https://example.com/cover.png |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/music' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: music-20261024-1' \
  --data '{"title":"午后音乐","from":"分享者","source":"123456","coverURL":""}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 发送结果 | |
| - id | 消息ID | 1792800000000 |
| - createdAt | 创建时间，毫秒时间戳 | 1792800000000 |

> 不接受HTML标签、控制字符、无效Unicode或超长文本；URL不接受用户凭据、片段、反斜杠及无效端口，完整查询参数会保留。服务端不抓取封面或音频，不保证远程地址可播放，版权、来源服务器限制和浏览器支持会影响播放。
>
> 同键同内容重试返回原发送结果；同键换内容返回409。成功回执不保证消息当前仍存在。需要再次确认时返回409（confirmation_required），保留原键和请求体再次发送；其他发言资格与禁言规则沿聊天室规则。卡片文本不会触发执法、红包、话题等命令，也不会因标题或URL中的用户名产生提及通知。

##### 发送天气卡片

`POST /api/v3/chat/weather`

分享客户端提供的五日天气卡片，需要 content.write。此接口保存客户端数据，不提供权威天气查询。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |
| Content-Type（Header） | JSON 请求体 | application/json |
| Idempotency-Key（Header） | 本次发送的唯一键，重试保持不变 | weather-20261024-1 |
| city | 去首尾空白，1至64个UTF-16字符的纯文本 | 北京 |
| description | 可省略或空，去首尾空白，最多128个UTF-16字符的纯文本 | 客户端预报 |
| days | 固定5项，按日期连续递增 | |
| - date | 有效日期yyyy-MM-dd，年份0001至9999 | 2026-10-24 |
| - code | 天气代码，区分大小写 | CLEAR_DAY |
| - min / max | -100至100的整数，最低不得高于最高 | 5 / 15 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/weather' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: weather-20261024-1' \
  --data '{"city":"北京","description":"客户端预报","days":[{"date":"2026-10-24","code":"CLEAR_DAY","min":5,"max":15},{"date":"2026-10-25","code":"CLOUDY","min":6,"max":16},{"date":"2026-10-26","code":"WIND","min":4,"max":14},{"date":"2026-10-27","code":"LIGHT_RAIN","min":5,"max":13},{"date":"2026-10-28","code":"CLEAR_DAY","min":6,"max":17}]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 发送结果 | |
| - id | 消息ID | 1792800000000 |
| - createdAt | 创建时间，毫秒时间戳 | 1792800000000 |

> code允许：CLEAR_DAY、CLEAR_NIGHT、PARTLY_CLOUDY_DAY、PARTLY_CLOUDY_NIGHT、CLOUDY、LIGHT_HAZE、MODERATE_HAZE、HEAVY_HAZE、LIGHT_RAIN、MODERATE_RAIN、HEAVY_RAIN、STORM_RAIN、FOG、LIGHT_SNOW、MODERATE_SNOW、HEAVY_SNOW、STORM_SNOW、DUST、SAND、WIND。
>
> 日期可跨月或跨年，但必须连续且恰好5天；不限制为今日开始。文本拒绝HTML标签、控制字符、无效Unicode及超长内容，不截断。不接收字符串或小数温度。无效字段返回422，不保存任何消息。同键重试、发言资格及409确认方式与音乐卡片一致。
>
> 两类卡片发送后可通过消息列表、详情和上下文读取。音乐card含title/from/source/coverURL；天气card沿现有date/weatherCode/max/min/t/st格式，前四项为逗号分隔的五日文本，t为城市、st为描述。新卡片文字及URL按保存值返回，客户端需将文字作为纯文本展示。

##### 发送聊天室弹幕

`POST /api/v3/chat/barrager`

发送即时弹幕，需要 content.write，费用以发送时的弹幕价格为准。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |
| Content-Type（Header） | JSON 请求体 | application/json |
| Idempotency-Key（Header） | 本次发送的唯一键，重试保持不变 | barrage-20261019-1 |
| content | 正文，原始输入最多4096个UTF-16单位；去除HTML后为1至32个UTF-16单位的纯文本，超长拒绝 | 今天也要开心 😀 |
| color | 可选，#RRGGBB颜色，默认#FFFFFF；返回事件统一为大写 | #66CCFF |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/barrager' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: barrage-20261019-1' \
  --data '{"content":"今天也要开心 😀","color":"#66CCFF"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 本次受理结果 | |
| - id | 弹幕标识，不是聊天历史消息ID | 00000000-0000-4000-8000-000000000001 |
| - createdAt | 受理时间，毫秒时间戳 | 1792304100000 |
| - cost | 本次费用，积分数 | 5 |
| - unit | 当前价格的显示单位 | 积分 |

> 空白、清洗后为空、超长或颜色无效返回 HTTP 422（invalid_barrage）；余额不足返回 HTTP 409（insufficient_points）。需要再次确认时返回 HTTP 409（confirmation_required），使用原键和原请求体再次发送；发送过于频繁返回 HTTP 429。
>
> 同键同请求重试返回原回执，不再次扣费或播放；同键换请求返回 HTTP 409（idempotency_conflict）。发送后价格变化不改变原回执；另用新键视为另一次发送。服务端错误或断线后也请保留原键重试确认结果。
>
> 弹幕为即时动画，不保存到聊天历史，不支持按标识读取、撤回或离线补播。回执表示已受理及扣费成功，不保证每个在线客户端收到动画；提交后的断线或传输失败也不会因同键重试而补播。v3 的 chat.barrager 事件发送给接收请求实例上已连接的 chat 订阅，客户端必须将正文和作者资料按纯文本展示。

##### 查询弹幕价格

`GET /api/v3/chat/barrager/price`

读取当前弹幕价格，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer {accessToken} |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/barrager/price' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 当前价格 | |
| - amount | 当前配置的积分费用 | 5 |
| - unit | 价格显示单位 | 积分 |

> 此接口不发送弹幕或扣分。unit 为显示文本，实际使用积分；价格可能调整，消耗以发送时的规则为准。

##### 查询聊天室作者游园状态

`GET /api/v3/chat/game-status?userIds=1,2`

第一方登录态需要 `content.read` 和 `profile.read`。参数是 1 到 50 个以半角逗号分隔的用户编号。响应的 `data.list` 通过 `userId` 关联作者，不可展示的账号会省略；没有可展示的游戏状态、也没有明确选择的账号会省略。

- 已选展示游戏的账号返回 `gameDisplay`，取值为 `pet`（宠物）、`cultivation`（修仙）、`parking`（抢车位）、`partner`（搭子）；即使对应玩法暂无状态，仍返回其选择。未设置时省略，兼容原展示规则。
- 作者明确选择宠物且当前仍领养宠物时，返回 `petStatus`（宠名 `name`、状态 `state`、等级 `level`、品种 `speciesId`、编号 `petId`）。这是当前状态，和普通发言随消息保存的宠物快照分别读取。
- 已有车位的账号返回 `parkingFree` 布尔值，表示该用户自己的车位当前是否空闲。
- 已开放搭子名片的账号返回 `partner.displayValue`（十进制身价字符串）和 `partner.full`（已到最高成交档）。
- 修仙角色返回 `cultivation`，包含 `realm`（0 到 8 依次为炼气至渡劫）、`ascended`、`realmName`（大境界）、`stageName`（完整小境界）和 `activity`。飞升后 `realm` 仍为 8，大境界显示「飞升」。
- `activity` 为 `idle`（洞府休息）、`meditate`（打坐）、`hunt`（后台历练）或 `boss`（迎战首领）。历练和首领战能确认地点时附 `region`（0 至 8 的地图编号）、`mapName`。确认本次同行且仍是当前灵宠时附 `companion`，仅含 `species` 和 `name`。消息原有的家园宠物快照独立展示。
- 可选的 `portraitVariant` 是该作者已选的立绘款式（`male` 男款、`female` 女款）。省略时按男款展示。
- `look` 是角色实际公开的纸娃娃，四个布尔图层为 `robe`、`hat`、`basket`、`sword`。具名套装可有 `outfit`，已公开的捏脸可有 `face`。已穿戴有效染色或本命时分别附 `dyeColor`（六位十六进制色值）和 `relic`（装备 ID）。
- 读取显示最近一次已结算的境界，保留已有角色的选择，不推进历练、战斗或营业，不为未游玩者建档。

旧站聊天室使用 `GET /chat-room/game-status?userIds=1,2`，由旧站网页登录 Cookie 验证身份，参数、响应字段及展示范围与上面一致。

##### 查询在线用户

`GET /api/v3/chat/online-users`

查询当前统计范围内的聊天室在线用户，需要 content.read。按用户名升序排列，同一用户的多个连接只返回一次。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 页码，默认1 | 1 |
| size | 每页条数，默认20，最多50 | 20 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/online-users?p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 在线用户结果 | |
| - list | 当前页用户 | [] |
| -- id | 用户 ID | 123456 |
| -- userName | 用户名 | Fish |
| -- userAvatarURL | 头像地址 | https://example.com/image.png |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 1 |
| -- size | 每页条数 | 20 |
| -- total | 本次结果中对当前阅读者可见的用户数 | 42 |
| -- pageCount | 总页数 | 3 |
| - hasMore | 是否有下一页 | true |
| - nodesSampledAt | 最近一次节点采样时间，尚未采样为0 | 1792304100000 |
| - nodesComplete | 该次采样是否包含全部配置节点 | true |

> 结果合并当前服务实例的聊天室连接及最近一次节点名单；v3 连接只有完成聊天室订阅认证才计入，通知或文章订阅不计入。其他服务实例独立建立的 v3 连接不在此统计范围内。人数为该范围内有效在线账号数，不代表全站实时总人数。
>
> 名单不受资料在线状态设置或查看者角色影响，停用或无效用户不展示。节点名单是采样值，nodesComplete 只描述该次采样是否完整，不保证当前仍在线；请结合 nodesSampledAt 判断时间，连接变化时分页结果可能改变。

##### 查询思过崖

`GET /api/v3/chat/mutes`

查询当前尚未到期的个人聊天室禁言，按解除时间、用户ID升序分页。需要 Bearer 访问令牌及 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌 | Bearer ACCESS_TOKEN |
| p | 页码，默认1 | 1 |
| size | 每页条数，默认20，最多50 | 20 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/mutes?p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 结果说明 | |
| data | 查询结果 | |
| - list | 当前页记录 | [] |
| -- id | 用户ID | 123456 |
| -- userName | 当前用户名 | Fish |
| -- userNickname | 昵称，可空 | 鱼 |
| -- userAvatarURL | 头像地址，可空 | https://example.com/image.png |
| -- expiresAt | 解除时间，毫秒时间戳 | 1793116800000 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 1 |
| -- size | 每页条数 | 20 |
| -- total | 本次查询的有效记录数 | 42 |
| -- pageCount | 总页数 | 3 |
| - hasMore | 是否有下一页 | true |

> 仅包含当前有效账号的个人禁言，不含全体禁言、风控记录、禁言原因或操作者。状态改变或到期后，分页结果可能变化；服务暂不可用时返回503，请勿当作空名单。

##### 查询消息列表

`GET /api/v3/chat/messages`

查询聊天室历史消息，需要 content.read。列表按消息 ID 升序排列；不传游标时返回最近一批消息。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 content.read | Bearer ACCESS_TOKEN |
| size | 条数，1–50，默认20 | 20 |
| before | 可选，只查询此 ID 之前的消息，不含本条；不能与 after 同用 | 1792304100000 |
| after | 可选，只查询此 ID 之后的消息，不含本条；不能与 before 同用 | 1792304100000 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/messages?size=20' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 消息列表 | `{...}` |
| - list | 消息对象列表，按 ID 升序 | `[]` |
| -- id | 消息 ID | 1792304100000 |
| -- createdAt | 创建时间，毫秒时间戳 | 1792304100000 |
| -- type | text、redPacket、weather、music 或 unavailable | text |
| -- content | 普通消息的原始 Markdown；卡片及 unavailable 为空 | 大家好 |
| -- contentHtml | 普通消息的清洗后 HTML；其他类型为空 | `<p>大家好</p>` |
| -- author | 消息发布时的公开作者信息 | `{...}` |
| --- id | 作者 ID；系统机器人可能为空 | 1630399192600 |
| --- userName | 用户名 | reader |
| --- userNickname | 昵称 | 摸鱼中 |
| --- userAvatarURL | 头像地址 | https://example.com/image.png |
| -- client | 客户端标记，可能为空 | Web/PC网页端 |
| -- petStatus | 可选，普通消息发言时的宠物快照 | `{"petId":"1792304000001","speciesId":"hexiaotun","name":"荷小豚","state":"course","level":12}` |
| --- name | 宠物昵称，纯文本 | 荷小豚 |
| --- state | `idle` 空闲、`rest` 休息、`outing` 外出、`course` 上课、`work` 兼职、`claimable` 待领取 | course |
| --- level | 可选，发言时的宠物等级，整数 1–40 | 12 |
| --- speciesId | 可选，物种 ID，支持 `momota`、`hexiaotun`、`yubingmiao`、`paixiaoyu` | hexiaotun |
| --- petId | 可选，宠物 ID，字符串 | 1792304000001 |
| -- tail | 可选，小尾巴快照 | `{"text":"今天也来摸鱼 🐟"}` |
| --- text | 单行纯文本，可含 Emoji，按纯文本渲染 | 今天也来摸鱼 🐟 |
| -- appearance | 发言时的外观快照，动态气泡可额外含 `bubbleRevision` 和 `bubbleStyle` | `{"bubbleId":"classic","frameId":"none","version":1}` |
| -- medals | 可选，按原顺序返回发言时已公开的勋章，含 `name`、`type`、`description` 和可选 `id` | `[{"id":"12","name":"摸鱼派粉丝","type":"稀有","description":"感谢支持"}]` |
| -- card | 卡片数据；普通消息及 unavailable 为空对象，字段见下表 | `{}` |
| -- reactionsUnavailable | 表态查询失败时为 true，消息正文仍可读取 | true |
| -- reactions | 可读消息的表态快照，含汇总和当前账号的选择 | `{"targetId":"1792304000000","targetType":"chat","groupType":"emoji","currentUserReaction":"","summary":[]}` |
| - hasMore | 当前查询方向是否还有更多消息；不传游标时指更早消息 | true |
| - nextBefore | 本批最早消息 ID，用于继续查询更早消息；空列表为空 | `"1792304000000"` |
| - nextAfter | 本批最新消息 ID，用于查询之后的新消息；空列表为空 | `"1792304100000"` |

卡片字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| redPacket.type | random、average、specify、heartbeat、rockPaperScissors、dice 或 unknown | random |
| redPacket.message | 红包留言，纯文本 | 一起摸鱼 |
| redPacket.redPacketSkinId | 发送时的红包皮肤。缺失、classic 或未知值均显示默认红金款 | pet-momota |
| redPacket.money | 红包金额 | 256 |
| redPacket.count / got | 总份数 / 已领取份数 | 10 / 2 |
| weather.date | 日期文本，沿用消息中的逗号分隔格式 | 2026-10-18,2026-10-19 |
| weather.weatherCode | 天气代码文本 | CLEAR_DAY,CLOUDY |
| weather.max / min | 最高 / 最低温文本 | 25,26 / 18,19 |
| weather.t / st | 温度 / 体感文本 | 22 / 舒适 |
| music.title | 音乐标题，纯文本 | 一首歌 |
| music.source | 音乐 ID 或地址；不可用时为空 | 123456 |
| music.coverURL | 封面地址，可能为空 | https://example.com/image.png |
| music.from | 音乐来源标记，可能为空 | netease |

> card 中直接使用相应类型的字段，例如 `{"type":"random","message":"一起摸鱼","money":256,"count":10,"got":2}`。所有卡片文本按纯文本展示；content 是源文本，展示 HTML 时使用 contentHtml。
>
> before/after 是数字消息 ID。向前或向后翻页时保留原查询方向，并使用对应游标；空列表时保留上次非空游标。hasMore=false 表示本次查询时该方向已无更多消息，之后仍可能产生新消息。
>
> unavailable 表示该历史消息暂不可读取；仍返回 id 以便继续翻页。详情接口也返回 reactions，需查看表态用户明细时可使用 `GET /api/v3/chat/messages/{targetId}/reactions`。读取红包摘要不会领取红包。
>
> 历史、详情、上下文与实时的消息快照共用这套字段。宠物、小尾巴、勋章和外观用于展示发言时的状态。可选字段缺失时直接省略对应展示，保留正文。旧消息不会按当前配置补齐快照。
>
> `petStatus` 只出现在有作者的普通消息中。宠物资料可从 `GET /api/v3/chat/messages/{messageId}/pet` 查询，旧消息没有 `petId` 时也可用该入口。
>
> `tail.text` 独立于 `content` 和 `contentHtml`。有可见正文的文字、图文混排或「引用加正文」可附带小尾巴。纯引用、纯图片或其他纯媒体、红包、天气、音乐和独立即时事件均不附带。引用、复读读取原正文。精简模式的隐藏仅为前端显示设置。
>
> 勋章名称、类型和说明为纯文本；省略 `medals` 表示没有可用的公开勋章快照。外观缺少有效快照时，气泡和头像框分别采用 `classic` 和 `none`。
>
> 缺少访问凭据返回 HTTP 401，缺少 content.read 返回 HTTP 403；非法或冲突游标、条数超限返回 HTTP 422。

##### 查询单条消息

`GET /api/v3/chat/messages/{messageId}`

查询一条聊天室消息，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 content.read | Bearer ACCESS_TOKEN |
| messageId | 路径参数，消息 ID | 1792304100000 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/messages/1792304100000' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 消息对象，字段同消息列表 list 中的对象 | `{...}` |
| - id | 消息 ID | 1792304100000 |
| - type | 消息类型 | text |
| - content / contentHtml | 原始 Markdown / 清洗后 HTML | 大家好 |
| - author / card / client / createdAt | 作者、卡片、客户端及时间，结构同列表 | `{...}` |
| - petStatus / tail / medals / appearance | 宠物、小尾巴、勋章及外观，结构与可选规则同消息列表 | `{"text":"今天也来摸鱼 🐟"}`（tail） |

> 消息不存在或已撤回返回 HTTP 404；非法消息 ID 返回 HTTP 422。

##### 查询消息上下文

`GET /api/v3/chat/messages/{messageId}/context`

查询本条消息及前后相邻消息，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 content.read | Bearer ACCESS_TOKEN |
| messageId | 路径参数，上下文中心消息 ID | 1792304100000 |
| radius | 前后各取的条数，1–25，默认10；最多返回51条 | 10 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/chat/messages/1792304100000/context?radius=10' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 上下文 | `{...}` |
| - anchorId | 中心消息 ID | 1792304100000 |
| - list | 消息对象列表，含中心消息一次，按 ID 升序；对象结构同消息列表 | `[]` |
| - hasMoreBefore / hasMoreAfter | 前方 / 后方是否还有更多消息 | true / false |
| - nextBefore | 本批最早消息 ID；前方无消息时为中心 ID | `"1792304000000"` |
| - nextAfter | 本批最新消息 ID；后方无消息时为中心 ID | `"1792304200000"` |

> 中心消息不存在或已撤回返回 HTTP 404；非法 ID 或 radius 超限返回 HTTP 422。位于历史边缘时，仅返回实际存在的相邻消息；可用列表接口及 before/after 继续读取。

#### API v3 聊天室实时订阅

##### 获取聊天室连接票据

`POST /api/v3/chat/realtime-ticket`

获取公共聊天室消息变更订阅票据，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 content.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/realtime-ticket' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 连接凭据 | `{...}` |
| - ticket | 一次性连接票据 | OPAQUE_TICKET |
| - expiresIn | 可用于认证的剩余秒数，最多60秒 | 60 |
| - path | 同一服务上的 WebSocket 路径，包含部署路径 | /api/v3/realtime |
| - channel | 订阅类型，固定为 chat | chat |

> 请求体可省略或为 {}，不接受用户、房间、频道、scope 或有效期等自定义字段。每次请求签发新票据，无需 Idempotency-Key；最多成功使用一次。
>
> 无访问凭据返回 HTTP 401，缺少 content.read 返回 HTTP 403，多余字段返回 HTTP 422；实时聊天室服务暂不可用返回 HTTP 503（realtime_unavailable）。

##### 连接聊天室通道

`WS /api/v3/realtime`

使用票据响应中的 path 连接，等待 authentication.required 后发送 authenticate，认证成功返回 ready。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | 认证消息固定为 authenticate | authenticate |
| ticket | 上一步返回的一次性聊天室票据 | OPAQUE_TICKET |

请求示例：

```bash
SOCKET_TICKET='OPAQUE_TICKET' node --input-type=module <<'JS'
const socket = new WebSocket('wss://fishpi.cn/api/v3/realtime');
let heartbeat;
socket.addEventListener('close', () => clearInterval(heartbeat));
socket.addEventListener('message', ({ data }) => {
  const message = JSON.parse(data);
  if (message.type === 'authentication.required') {
    socket.send(JSON.stringify({ type: 'authenticate', ticket: process.env.SOCKET_TICKET }));
  } else if (message.type === 'ready') {
    heartbeat = setInterval(() => {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'ping' }));
    }, 25000);
  } else if (message.type === 'chat.sync_required') {
    console.log('丢弃旧缓存并重新读取当前消息窗口');
  } else if (message.type.startsWith('chat.message.')) {
    console.log(message.type, message.data.messageId);
  } else if (message.type === 'chat.topic_changed') {
    console.log('重新读取 GET /api/v3/chat/topic');
  }
});
JS
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | authentication.required、ready、pong、chat.sync_required、chat.topic_changed 或下列消息变更类型 | ready |
| data | 消息数据；authentication.required、pong、chat.sync_required 为空对象 | `{...}` |
| - channel | ready 中的订阅类型 | chat |
| - expiresAt | ready 中的连接授权到期时间，毫秒时间戳 | 1792304100000 |
| - nodeName | 可选字符串，当前聊天室连接的节点显示名称 | 摸鱼派主站 |
| - messageId | chat.message.* 中的目标消息 ID | 1792304100000 |
| - revision | chat.message.* 或 chat.topic_changed 中的变更版本，字符串 | `"123"` |
| - message | 创建、更新事件可选的完整消息对象，含可用的 `petStatus`、`tail`、`medals` 和 `appearance` | `{...}` |

> 变更类型为 chat.message.created、chat.message.updated、chat.message.deleted、chat.message.reactions，分别表示消息创建、内容/卡片更新、撤回及 emoji reaction 变化。
>
> 创建或更新事件可携带 data.message，表态事件可携带 data.reactions。表态快照包含当前连接所属账号的选择。消息快照或表态事件标记 reactionsUnavailable=true 时，显示表态暂不可用并跳过自动补查。未带标记的旧事件缺失快照时，可按消息 ID 补读相应接口。撤回后移除对应缓存。

> 聊天室实时事件仍逐条发送，每帧为一个 JSON 对象；客户端无需接收事件数组。快照表示读取时的消息或表态状态，revision 仍用于变更顺序及缺口同步。
>
> chat.topic_changed 的 data 仅包含 revision；收到后重新读取 GET /api/v3/chat/topic，不按消息 ID 查询。客户端应忽略无法识别的提示类型。
>
> 首次连接、重连后应主动读取 HTTP 状态。收到 chat.sync_required 时，清除旧消息缓存及版本去重状态，重新同步当前窗口。提示可能重复，不提供按版本断点续传；不能只依赖提示恢复历史状态。
>
> 地址不带查询参数，认证仅提交 type 和 ticket；成功后需定期发送 {"type":"ping"}，收到 pong；建议每25秒一次，连续60秒未发送会关闭连接。服务端推送不会代替客户端心跳，连接授权到期仍需重新取票连接。票据重放/过期、非法消息、令牌或账号失效时连接关闭；刷新访问令牌不会延长已有连接，需重新取票连接。
>
> 本订阅支持已保存消息、emoji reaction、话题变更提示、即时弹幕及下列聊天室公告。发送仍使用 HTTP 接口；不提供在线人数事件。

##### 接收红包领取和进出场提示

认证为 `chat` 后，当前连接所在的 Rhythm 实例可推送以下即时事件：

| type | data 字段 | 触发条件 |
| --- | --- | --- |
| `chat.red_packet.claimed` | `id`、`createdAt`、`actor`、`sender`、`packetId`、`got`、`count` | V3 结算服务首次成功提交一笔领取，包括经过该服务的经典站领取 |
| `chat.presence.changed` | `id`、`createdAt`、`actor`、`kind`（`join` 或 `leave`）、`text` | 配置了对应提示或装备有效座驾的用户在本实例建立第一个 V3 聊天订阅，或关闭最后一个；合并短暂重连 |

进出场文案复用经典站管理员配置，进场时有效座驾优先于文案，并附带 `mount`（`id`、`version`）和 `avatarURL`。缺少对应方向的文案且没有适用座驾时不发事件。`text` 为完成变量替换后的纯文本，文案最多 512 个 Unicode 字符。进出提示、座驾和聊天室在线名单均不受资料在线状态设置影响。

`actor` 和 `sender` 只包含 `id`、`userName`、`userNickname`。红包事件不包含积分、出拳结果或指定领取名单。`createdAt` 为毫秒时间戳，`id` 用于客户端去重。事件不写入聊天历史，断线后不补播。进出场状态按实例计数，经典站连接及其他节点不纳入。

##### 接收即时弹幕

`WS /api/v3/realtime`

使用 chat 票据认证后接收当前连接所在实例的 `chat.barrager` 事件。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | 首帧认证类型 | authenticate |
| ticket | 从聊天室取票接口获得的票据 | {ticket} |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/realtime-ticket' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | 即时弹幕类型 | chat.barrager |
| data | 弹幕公开内容 | |
| - id | 弹幕标识 | 00000000-0000-4000-8000-000000000001 |
| - content | 纯文本正文 | 今天也要开心 😀 |
| - color | #RRGGBB颜色 | #66CCFF |
| - createdAt | 受理时间，毫秒时间戳 | 1792304100000 |
| - author | 发送时的公开作者资料 | |
| -- id | 作者ID | 123 |
| -- userName | 用户名 | Fish |
| -- userNickname | 昵称 | 摸鱼人 |
| -- userAvatarURL | 头像地址，可为空 | https://example.com/image.png |

> 沿用上节的连接及认证步骤。此事件没有 revision，不加入聊天历史游标；重连或收到 chat.sync_required 时不补播。显示昵称和正文时使用文本节点，并按 id 去重；客户端应忽略未知事件类型。

#### API v3 聊天室红包

##### 读取红包类型目录

`GET /api/v3/chat/red-packet-types`

获取红包类型及积分风险提示，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/chat/red-packet-types' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 类型目录 | `{...}` |
| - types | 类型列表 | `[]` |
| -- id | 类型标识：random、average、specify、heartbeat、rockPaperScissors | random |
| -- name | 类型名称 | 拼手气红包 |
| -- mayLosePoints | 领取该类型是否可能损失积分，心跳和猜拳为 true | false |
| - creationSupported | 当前是否提供 v3 创建接口（支持目录中的五类） | true |
| - claimSupported | 当前是否提供 v3 领取接口（支持目录中的五类） | true |

> 当前v3支持目录中五类红包的创建和领取。心跳与猜拳的创建和领取均须显式riskAccepted=true，可能扣除领取者积分。当前未列入骰子红包。

##### 创建聊天室红包

`POST /api/v3/chat/red-packets`

创建拼手气、普通、专属、心跳或猜拳红包，需要 content.write、activity.write，发送者需满足聊天室发言条件。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次创建重试保持不变 | red-packet-create-001 |
| type | random（拼手气）、average（普通）、specify（专属）、heartbeat（心跳）、rockPaperScissors（猜拳） | average |
| money | 整数积分；猜拳256至10240，其他类型32至10240；普通和专属为每份金额，其他类型为总额 | 100 |
| count | 拼手气和普通必填，1至100份；心跳必填，5至100份；猜拳可不传或传1；专属不传 | 2 |
| recipientIds | 专属必填，1至100个当前有效的其他用户ID，不重复；其他类型不传 | `["123","456"]` |
| message | 可选留言，沿聊天室红包字符过滤后最多20个UTF-16单位，超长返回422 | 一起摸鱼 |
| riskAccepted | 心跳和猜拳必填，必须为布尔值true，表示接受可能扣积分的风险；其他类型不传 | true |
| gesture | 猜拳发送者出拳，整数0石头、1剪刀、2布；其他类型不传 | 0 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/red-packets' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: red-packet-create-001' \
  --header 'Content-Type: application/json' \
  --data '{"type":"average","money":100,"count":2,"message":"一起摸鱼"}'
```

猜拳创建示例（心跳改用heartbeat并传count，不传gesture）：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/red-packets' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: red-packet-rps-create-001' \
  --header 'Content-Type: application/json' \
  --data '{"type":"rockPaperScissors","money":1000,"riskAccepted":true,"gesture":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 红包创建结果 | `{...}` |
| - id | 聊天消息ID，也是红包ID | 1782119519493 |
| - createdAt | 创建时间，毫秒时间戳 | 1782119519493 |
| - principalPoints | 发送者支付的总积分 | 200 |
| - poolPoints | 可领取的总积分 | 194 |
| - taxPoints | 红包税额 | 6 |

> 普通、拼手气和心跳税率3%，专属税率1%，猜拳税率15%；税后金额向下取整，税额为差额。普通/专属按每份计算后乘份数，专属份数为接收人数；principalPoints = poolPoints + taxPoints。精确有效的 VIP4_YEAR、VIP4_MONTH 免税，所有发送者适用相同金额和份数上限。
>
> 留言保留英文字母、数字、中文基本汉字、空白及 `,，.。！!?？《》`，不接受控制字符。拼手气允许领到0积分，分配保存后不再重抽；红包无自动过期或退款，领完为止，专属接收人发出后固定。未领完的红包消息不能撤回或删除，返回409；领完后按原删除权限处理。失败不部分扣款或创建；遇到暂不可用或响应中断，请保留原键与原参数重试。同键重试返回原结果，不重复发红包；同键不同内容返回409。

> 心跳可能领取负积分，发送者也可参与。以初始税后奖池P及份数N计算，额外金额E=floor(P/N)+10：一个大奖为P+E，其余份额合计为-E，全部份额之和仍为P。领取前余额至少为P，失败不占份额；未领取的份额不公开。
>
> 猜拳发送者不能领取，领取者余额至少为税后金额P。领取者获胜得到P；失败扣P且发送者收回2P；平局领取者不增减、发送者收回P，税额不退。发送者出拳仅本人及结算后可见。客户端必须明确告知风险后再提交riskAccepted=true，不能为用户自动确认。

##### 读取红包详情

`GET /api/v3/chat/red-packets/{id}`

读取当前仍可访问的红包消息及领取记录，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| id | 路径参数，红包消息ID | 1782119519493 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/chat/red-packets/1782119519493' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前红包详情 | `{...}` |
| - id | 红包消息ID | 1782119519493 |
| - type | 红包类型 | average |
| - message | 纯文本留言 | 一起摸鱼 |
| - money | 创建时的税前金额，含义同创建请求 | 100 |
| - count | 总份数 | 2 |
| - got | 已领取份数，含0积分份额 | 1 |
| - redPacketSkinId | 发送时的皮肤，可为 classic、pet-momota、pet-hexiaotun、pet-yubingmiao、sakura-letter 或 sakura-moon。历史红包可缺省，显示默认红金款 | sakura-moon |
| - principalPoints | 支付的总积分 | 200 |
| - poolPoints | 初始奖池总积分 | 194 |
| - taxPoints | 红包税额 | 6 |
| - createdAt | 创建时间，毫秒时间戳 | 1782119519493 |
| - sender | 发送者公开资料 | `{...}` |
| -- id | 用户ID | 123 |
| -- userName | 用户名 | fish |
| -- userNickname | 昵称 | 摸鱼人 |
| -- userAvatarURL | 头像地址 | https://example.com/avatar.png |
| - claims | 已领取记录，按时间排序 | `[...]` |
| -- user | 领取者公开资料，字段同sender | `{...}` |
| -- amount | 领取积分，可为0；心跳和猜拳可能为负数，表示扣款 | 97 |
| -- claimedAt | 领取时间，毫秒时间戳 | 1782119519500 |
| -- gesture | 猜拳领取者出拳，仅猜拳记录存在 | 2 |
| -- outcome | 猜拳领取者结果，win、lose或tie | win |
| -- senderRefundPoints | 猜拳结算退回发送者的积分 | 0 |
| - currentUserClaim | 本人领取结果，未领取时为null | `{...}` |
| -- amount | 本人领取积分，可为0或负数 | 97 |
| -- claimedAt | 本人领取时间 | 1782119519500 |
| -- gesture | 猜拳领取者的出拳，0石头、1剪刀、2布；仅猜拳结果存在 | 2 |
| -- outcome | 猜拳领取者结果，win、lose或tie；仅猜拳结果存在 | win |
| -- senderRefundPoints | 猜拳本次结算退回发送者的积分；仅猜拳结果存在 | 0 |
| - senderGesture | 猜拳发送者出拳，仅发送者本人或已结算后可见 | 0 |
| - recipientIds | 仅专属红包发送者本人可见的接收人ID | `["456"]` |

> 新版红包沿用上表。经典站新发红包使用相同结算服务。旧经典红包返回 `legacy: true` 和已保存的发送者、类型、留言、份数、领取进度、原红包金额（可用时）及公开领取记录，省略无法可靠还原的结算字段；只可查看，不支持通过 v3 领取。消息不存在或已删除时返回404。未领取者和非专属接收人可查看当前可读红包的公开领取记录，但不能取得接收人名单。

##### 领取聊天室红包

`POST /api/v3/chat/red-packets/{id}/claims`

领取一份当前可领取的红包，需要 activity.write，仍须满足当前禁言及领取资格条件。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次领取重试保持不变 | red-packet-claim-001 |
| id | 路径参数，红包消息ID | 1782119519493 |
| riskAccepted | 心跳和猜拳必填，必须为布尔值true；其他类型不传 | true |
| gesture | 猜拳领取者出拳，整数0石头、1剪刀、2布；其他类型不传 | 2 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/red-packets/1782119519493/claims' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: red-packet-claim-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

猜拳领取示例（心跳只传riskAccepted，不传gesture）：

```bash
curl --request POST 'https://fishpi.cn/api/v3/chat/red-packets/1782119519493/claims' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: red-packet-rps-claim-001' \
  --header 'Content-Type: application/json' \
  --data '{"riskAccepted":true,"gesture":2}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本人领取结果 | `{...}` |
| - id | 红包消息ID | 1782119519493 |
| - amount | 本次领取积分，可为0；心跳和猜拳可能为负数，表示扣款 | 97 |
| - claimedAt | 领取时间，毫秒时间戳 | 1782119519500 |
| - gesture | 猜拳领取者出拳，仅猜拳结果存在 | 2 |
| - outcome | 猜拳领取者结果，win、lose或tie；仅猜拳结果存在 | win |
| - senderRefundPoints | 猜拳本次结算退回发送者的积分；仅猜拳结果存在 | 0 |

> 每人对同一红包只能领取一次，重复操作返回原领取结果，不重复入账。同键换红包或换出拳返回409；猜拳本人已经领取后，换新键也不能改变出拳，返回409；红包领完返回409，非专属接收人领取返回403。领取金额、领取状态及消息更新一起提交，失败不消费份额或部分入账。旧领取接口兼容省略 riskAccepted，并可传 viewOnly=true 只看详情。v3 领取接口仍要求心跳与猜拳显式传 riskAccepted=true。猜拳发送者停用但账号仍存在时继续结算返还；账号已删除返回409，不扣领取者积分或占份额。旧历史红包的原领取规则保持。

#### 深海鎏金限定外观

##### 查询本人限定外观与报价

`GET /api/v3/me/limited-shop`

第一方网站使用本人 Bearer 访问令牌和 `profile.read`。限定商品单独报价，原外观商城调用方式保持不变。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 本人 Bearer 令牌 | Bearer TOKEN |

```bash
curl 'https://fishpi.cn/api/v3/me/limited-shop' -H 'Authorization: Bearer TOKEN'
```

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 限定目录和本人的权益 | 对象 |
| - balance | 当前积分余额 | 100000 |
| - serverNow | 当前服务器时间，Unix 毫秒 | 1800000000000 |
| - list | 全部限定商品 | 数组 |
| -- productId / name | 商品编号和名称 | night-voyage / 夜航 |
| -- price / revision | 积分价格、报价版本 | 10000 / 1 |
| -- days | 本次时长，0 表示永久 | 90 |
| -- owned / equipped | 当前有权使用、当前展示 | true / false |
| -- expiresAt | 到期时间，Unix 毫秒。未拥有过及永久商品为 0 | 1807776000000 |
| - lighthouse | 本期赞助，结构见下，无赞助返回 null | null |

> 夜航 `night-voyage` 每 90 天 10,000 积分，海底藏馆 `aquarium` 每 90 天 20,000 积分。首次购买或过期后重购需手动佩戴，未过期续期从到期时刻累加并保留选择。月下鲸跃 `moonrise` 为永久纪念章，50,000 积分，每人限购一次，初始展示，可隐藏。灯塔 `lighthouse` 每期 100,000 积分，立即展示七天。所有商品均不自动续费。

##### 查询灯塔互助专场

`GET /api/v3/community/lighthouse`

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 令牌，需要 profile.read | Bearer TOKEN |

```bash
curl 'https://fishpi.cn/api/v3/community/lighthouse' -H 'Authorization: Bearer TOKEN'
```

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本期赞助信息 | 对象 |
| - serverNow | 服务器当前时间，Unix 毫秒 | 1800000000000 |
| - lighthouse | 当前占用席位，空席为 null | 对象 |
| -- userId / userName / userNickname | 赞助人编号、用户名及昵称。账号不可用时均为空字符串，仍占用至到期 | 123 / Alice / 小鱼 |
| -- expiresAt | 展示到期时间，Unix 毫秒 | 1800604800000 |

> 全站仅一席。每期回收 50,000 分，30,000 分用于社区任务，20,000 分用于新人和优质内容。

##### 购买限定外观或赞助灯塔

`POST /api/v3/me/limited-purchases`

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方网站本人 Bearer 令牌，需要 settings.write | Bearer TOKEN |
| Idempotency-Key | 每次确认生成一个请求头，结果未知时使用原键、原内容核对 | demo-limited-buy-001 |
| productId | 商品编号 | moonrise |
| revision | 购买前确认的报价版本，正整数 | 1 |

```bash
curl 'https://fishpi.cn/api/v3/me/limited-purchases' -H 'Authorization: Bearer TOKEN' -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-limited-buy-001' -d '{"productId":"moonrise","revision":1}'
```

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 原交易回执，重读本人库存获取当前状态 | 对象 |
| - id / productId | 购买编号、商品编号 | 123 / moonrise |
| - paidPoints | 实扣积分 | 50000 |
| - expiresAt | 本次购买确定的到期时间，Unix 毫秒，永久为 0 | 0 |

> 报价已更新、积分不足、已拥有永久章、灯塔已占用均返回 HTTP 409，分别为 quote_changed、insufficient_points、already_owned、lighthouse_occupied。仅在用户重新确认新交易后生成新键。

##### 调整限定外观展示

`PUT /api/v3/me/limited-equipment`

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方网站本人 Bearer 令牌，需要 settings.write | Bearer TOKEN |
| Idempotency-Key | 同一次操作重试使用原键及原内容 | demo-limited-wear-001 |
| productId | night-voyage、aquarium 或 moonrise | moonrise |
| equipped | 布尔值，true 展示，false 隐藏 | false |

```bash
curl -X PUT 'https://fishpi.cn/api/v3/me/limited-equipment' -H 'Authorization: Bearer TOKEN' -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-limited-wear-001' -d '{"productId":"moonrise","equipped":false}'
```

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次展示设置回执 | 对象 |
| - productId / equipped | 商品编号和本次设定 | moonrise / false |

> 未购买或已过期返回 HTTP 403（appearance_required）。夜航优先于普通框，卸下后恢复普通框。聊天消息 appearance 可含 nightVoyage 和 moonrise 两个布尔标记，仅展示时为 true。只影响新消息，历史消息保留发送时的外观。

#### API v3 个人聊天外观

`GET /api/v3/me/chat-appearance` 读取本人有效气泡、头像框与红包封面 `redPacketSkinId`（默认 `classic`），需要第一方网页身份与 profile.read。

`PUT /api/v3/me/chat-appearance` 设置本人聊天外观，需要第一方网页身份、settings.write 和 Idempotency-Key。`bubbleId` 与 `frameId` 一起提交；`redPacketSkinId` 可以单独提交，也可以随二者一同提交。至少提交一项选择，省略的选择保留。

```json
{"bubbleId":"paipai-orange","frameId":"fishpond-blue"}
```

红包封面可以选择 `classic`（默认）、`pet-momota`、`pet-hexiaotun`、`pet-yubingmiao`、`sakura-letter` 和 `sakura-moon`。有效租期或该款包含的 VIP 资格允许装备，在发送时按当前有效样式保存。

气泡支持 `classic`（默认）、`paipai-orange`、`fishpond-blue`、`candy`（会员）；头像框支持 `none`（默认）、`paipai-orange`、`fishpond-blue`、`gold`（会员）。会员样式要求当前有效会员资格，不满足返回 HTTP 403（membership_required）；未知 ID 或多余字段返回 HTTP 422（invalid_request）。

气泡和头像框各支持 `sakura-letter`（花瓣折笺）和 `sakura-moon`（月弧夜樱）。旧 `night-sakura` 装备在当前读取和新发消息时映射为花瓣折笺，旧消息快照维持旧标识。装备该项需当前有效 VIP 或该项有效周租，否则返回 HTTP 403（appearance_required）。两种资格都到期后，仅有效外观读取和之后发送的消息回退默认样式。历史快照保持原样。

外观商城 `GET /api/v3/appearance-shop?includeVipWeekly=1` 返回 `bubble-night-sakura` 和 `frame-night-sakura`（沿用旧商品 ID 和租期），以及 `bubble-sakura-moon` 和 `frame-sakura-moon`。四件商品带 `vipIncluded:true`，`price30:0` 表示不提供 30 天。头像框另有 `price1:50`，可传 `days:1` 购买一天，其他种类不支持一天。未携带参数的目录请求省略四件商品。使用既有 `POST /api/v3/me/appearance-purchases` 购买。有效 VIP 可直接装备，发起新购买返回 HTTP 409（appearance_included_in_vip），同键成功回放仍返回原回执。

`GET /api/v3/appearance-shop?includeRedPacketSkins=1` 额外返回五款 `kind=redPacket` 的红包封面，可以同时传 `includeVipWeekly=1` 查看既有周租商品。两项参数各自只在值为 `1` 时生效。红包商品编号为 `red-packet-` 加样式 ID；三款宠物封面每款 128 积分 / 7 天，花瓣折笺与月弧夜樱每款 256 积分 / 7 天，均无月档。两款樱花带 `vipIncluded:true`，有效会员可直接装备。每款封面权益与同主题气泡、头像框分别计算。

两个接口成功的 data 为：

```json
{"bubbleId":"paipai-orange","frameId":"fishpond-blue","version":1}
```

同键同内容重试返回首次结果，同键不同内容返回 HTTP 409（idempotency_conflict）。更新响应是该次操作结果；请 GET 确认当前选择。会员到期时读取与新消息采用有效默认项。主题不在此接口范围。

聊天室消息查询（列表、详情、上下文）的每条消息增加 `appearance`，结构同上；它是消息实际发布时保存的外观，不是作者当前配置。修改外观只影响之后发布的消息，会员到期不剥除历史快照。旧消息无快照按 classic/none、version=1 展示。普通消息发送请求不增加外观参数，也不接受客户端提供 CSS 或资源 URL。

version 为样式目录版本；客户端应保留已支持版本的历史视觉，未知版本或 ID 按默认展示。不支持此渲染协议的客户端可忽略该字段。

#### 聊天气泡


- `GET /api/v3/chat/bubbles` 需要登录和 `profile.read`。返回 `{list}`，元素为 `{id,name,access,style,bubbleRevision}`，仅含已发布上架的免费和 VIP 气泡。积分气泡及独立报价版本纳入现有外观商城目录。

- 动态气泡消息的 `appearance` 额外包含 `bubbleRevision` 与发送时的完整 `bubbleStyle`。目录更新、下架、会员或积分权益到期均不改变历史快照。下架后停止首次装备和购买，当前已装备的免费/VIP 气泡可继续使用，积分气泡可用到权益到期。

#### API v3 聊天室昵称旁的游戏展示

##### 读取本人展示偏好

`GET /api/v3/me/settings/chat-game-display`

使用第一方网站 Bearer 和 `profile.read`。

| 响应字段 | 说明 | 示例 |
| --- | --- | --- |
| data.gameDisplay | 可选。本人保存的选择；未选时省略。 | `cultivation` |
| data.petStatus | 可选。本人当前在养宠物的公开摘要，用于选择预览。无当前宠物时省略。 | `{"petId":"123","name":"阿荷","speciesId":"hexiaotun","level":28,"state":"idle"}` |

##### 保存本人展示偏好

`PUT /api/v3/me/settings/chat-game-display`

使用第一方网站 Bearer、`settings.write` 和 `Idempotency-Key`，请求体为 `application/json`。输入的唯一字段 `gameDisplay` 须为四个有效值之一。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| gameDisplay | 必填，`pet`、`cultivation`、`parking` 或 `partner` | `cultivation` |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.gameDisplay | 本次操作保存的展示选择；核对当前值请重新 GET。 | `cultivation` |

本人设置跨新旧站共享。经典聊天室使用同源网页 Cookie 访问 `/chat-room/game-display`，GET 和 PUT 的字段相同，PUT 同样需要 `Idempotency-Key`。

#### API v3 聊天室小尾巴

##### 读取本人小尾巴设置

`GET /api/v3/me/settings/chat-tail`

查询当前账号的小尾巴设置，需要第一方网站 Bearer 与 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 第一方网站访问令牌 | `Bearer ACCESS_TOKEN` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/chat-tail' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人设置；从未设置时为 `{"enabled":false,"text":""}` | `{"enabled":true,"text":"今天也来摸鱼 🐟"}` |
| - enabled | 是否为符合条件的新消息附加小尾巴 | `true` |
| - text | 保存的单行纯文本，关闭后仍可保留 | `今天也来摸鱼 🐟` |

##### 保存本人小尾巴设置

`PUT /api/v3/me/settings/chat-tail`

需要第一方网站 Bearer、`settings.write` 和 `Idempotency-Key`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| enabled | 必填布尔值 | `true` |
| text | 必填字符串。启用时必须有可见内容，关闭时可传现有文字以保留 | `今天也来摸鱼 🐟` |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/chat-tail' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: CHAT_TAIL_KEY' \
  -H 'Content-Type: application/json' -d '{"enabled":true,"text":"今天也来摸鱼 🐟"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次保存成功的设置 | `{"enabled":true,"text":"今天也来摸鱼 🐟"}` |
| - enabled / text | 保存的启用状态及去除首尾空白后的纯文本 | `true` / `今天也来摸鱼 🐟` |

> 上限为 24 个字素（组合 Emoji 按一个计算），输入同时受 512 个 UTF-16 单元限制。拒绝换行、控制字符和双向控制字符。内容不合法返回 HTTP 422 `invalid_chat_tail`，内容审核未通过返回 HTTP 422 `content_rejected`。同键同内容返回原回执，查询当前设置请重新 GET。

#### 私信（API v3）

读取接口需要 `messages.read`，发送、撤回与标记已读接口需要 `messages.write`。已有登录令牌须重新登录取得新增权限；第三方应用须先获准申请对应权限，再让用户重新授权。刷新已有令牌不会增加权限。读取不会自动标记已读。

##### 发送私信

`POST /api/v3/me/conversations/{peerId}/messages`

向指定用户发送 Markdown 私信，需要 messages.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer xxx |
| Idempotency-Key（Header） | 本次发送的唯一键，重试保持不变 | private-send-20261020-1 |
| peerId（Path） | 接收用户ID；文件传输助手为1000000000086 | 1630000000001 |
| content | Markdown正文，最多10240个UTF-16单元，去除首尾空白后不能为空 | **你好** |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/conversations/1630000000001/messages' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: private-send-20261020-1' \
  --header 'Content-Type: application/json' \
  --data '{"content":"**你好**"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 已发送回执 | {} |
| - id | 消息ID | 1792450000000 |
| - peerId | 接收用户ID | 1630000000001 |
| - sentAt | 服务器当地时间，yyyy-MM-dd HH:mm:ss | 2026-10-20 12:34:56 |

> 仅允许向当前已激活的其他用户或文件传输助手发送，不允许给自己发信。正文沿用现有保留词处理和长度规则；JSON请求体最多65536字节，只接受 content，不接受查询参数。发送者与时间由服务端确定。
>
> 同键同内容重试返回原回执，不会重复发送；同键不同内容返回HTTP 409。请求中断或暂不可用时应沿用原键和原正文重试，已保存的消息会返回原回执，不要换新键重复发送。正文不合法返回422，目标不存在或不可用返回404，暂时无法完成返回503。收到成功回执后，可用消息详情或会话历史读取正文，需要 messages.read；客户端应继续查询历史与未读数，本次回执不保证实时推送。

##### 撤回本人私信

`DELETE /api/v3/me/messages/{messageId}`

撤回当前账号发送的私信，需要 messages.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer访问令牌 | Bearer xxx |
| Idempotency-Key（Header） | 本次撤回的唯一键，重试保持不变 | private-withdraw-20261020-1 |
| messageId（Path） | 本人发送的私信消息ID | 1792450000000 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/me/messages/1792450000000' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: private-withdraw-20261020-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 撤回回执 | {} |
| - id | 已撤回的消息ID | 1792450000000 |
| - peerId | 原接收用户ID | 1630000000001 |
| - removed | 已撤回 | true |

> 无需请求体，也可发送空JSON对象，最多1024字节，不接受查询参数或其他字段。只能撤回本人发送的消息，接收者不能代为撤回；原接收者已删除或停用时仍可撤回本人历史消息，文件传输助手消息同样支持。
>
> 仅清理能准确关联到本条消息的未读记录，不清除同一发送者的其他未读。无法归属的历史未读可能保留，可由接收方使用标记已读接口处理。回执不提供接收者是否已读或剩余未读数。
>
> 同键重试返回原回执，不重复删除；使用新键撤回不存在、已撤回或非本人消息返回HTTP 404；非法消息ID、缺少幂等键或字段不合法返回422；消息状态变化返回409；暂时无法完成返回503。撤回后详情不再可读，会话最新消息相应回退，没有剩余历史时会话不再出现在列表。客户端应重新查询历史及列表刷新显示，本次不保证实时撤回推送。

##### 标记指定会话已读

`POST /api/v3/me/conversations/{peerId}/read`

清除本人来自指定用户的未读记录，需要 messages.write 和 Idempotency-Key，不删除历史消息。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer xxx |
| Idempotency-Key（Header） | 本次操作的唯一键，重试保持不变 | private-read-20261020-1 |
| peerId（Path） | 对方用户ID；允许处理已有的失效或删除账号会话 | 1630000000001 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/conversations/1630000000001/read' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: private-read-20261020-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 操作结果 | {} |
| - changed | 本次清除的未读记录数，没有未读时为0 | 2 |

> 无需请求体，也可发送空JSON对象，最多1024字节，不接受查询参数或其他字段。非法用户ID或本人ID返回HTTP 422；合法ID没有未读记录时成功返回0。changed 是本次操作回执中的记录数，不是当前未读总数，也不表示逐条消息的已读状态。同键重试不会再次清除后来产生的未读记录；需要再次标记时使用新的操作键。

##### 标记全部私信已读

`POST /api/v3/me/conversations/read`

清除本人收到的全部未读记录，需要 messages.write 和 Idempotency-Key，不删除会话或历史消息。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | Bearer 访问令牌 | Bearer xxx |
| Idempotency-Key（Header） | 本次操作的唯一键，重试保持不变 | private-read-all-20261020-1 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/conversations/read' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: private-read-all-20261020-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 操作结果 | {} |
| - changed | 本次清除的本人未读记录数 | 5 |

> 请求体和重试规则同标记指定会话已读。并发到达的新消息仍可能产生未读，请以未读数查询结果为准；如需继续标记，应发起新的操作。

##### 查询本人私信会话

`GET /api/v3/me/conversations`

按最新消息 ID 倒序分页返回当前用户已有的私信会话。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 messages.read | Bearer ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/conversations?p=1&size=20' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 会话分页 | {} |
| - list | 当前页会话 | [] |
| -- peerId | 对方用户 ID | 1480000000000 |
| -- peer | 对方公开资料，字段见下表 | {} |
| -- lastMessage | 最新消息，字段见消息表 | {} |
| -- unreadCount | 来自该用户的未读记录数 | 2 |
| - pagination | 分页信息 | {} |
| -- p | 当前页 | 1 |
| -- size | 每页条数 | 20 |
| -- total | 会话总数 | 3 |
| -- pageCount | 总页数 | 1 |

对方资料字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 用户 ID | 1480000000000 |
| userName | 当前用户名；不可用时为空 | Alice |
| userNickname | 当前昵称；不可用时为空 | 小鱼 |
| userAvatarURL | 头像网址；不可用时为空 | https://example.com/avatar.png |
| available | 对方账号资料是否可用 | true |
| builtin | 是否为内置文件传输助手 | false |

消息字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 消息 ID | 1792390000000 |
| fromId | 发送者用户 ID | 1480000000000 |
| toId | 接收者用户 ID | 1490000000000 |
| fromMe | 是否由当前用户发送 | false |
| sentAt | 既有消息的服务器当地时间，格式 yyyy-MM-dd HH:mm:ss；无法识别时为空 | 2026-10-19 12:34:56 |
| content | 原始 Markdown | 你好 |
| contentHtml | 清洗后的 HTML；渲染不可用时为空 | <p>你好</p> |
| preview | 纯文本摘要，最多 120 个 Unicode 字符 | 你好 |
| available | 消息正文是否可用；不可用时正文及摘要为空 | true |

> 用户名与昵称按文本展示。自行渲染 content 时须清洗 HTML。已删除或停用的对方保留会话及本人有权阅读的消息，其 peer.available 为 false；文件传输助手的 peerId 固定为 1000000000086。未读数是现有未读记录数量，不表示每条消息的已读状态。

##### 查询本人指定私信会话

`GET /api/v3/me/conversations/{peerId}`

返回与指定用户已有会话的公开资料、最新消息和未读数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 messages.read | Bearer ACCESS_TOKEN |
| peerId | 路径参数，对方用户 ID | 1480000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/conversations/1480000000000' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 会话信息 | {} |
| - peerId | 对方用户 ID | 1480000000000 |
| - peer | 对方公开资料，同会话列表 | {} |
| - lastMessage | 最新消息，同消息字段表 | {} |
| - unreadCount | 来自该用户的未读记录数 | 2 |

> 不存在本人参与的会话时返回 HTTP 404。peerId 使用用户 ID，不使用用户名或会话字符串；不能指定本人。

##### 查询本人私信历史

`GET /api/v3/me/conversations/{peerId}/messages`

初次获取最新一页，后续使用消息 ID 游标向前或向后读取；每页消息始终按 ID 升序返回。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 messages.read | Bearer ACCESS_TOKEN |
| peerId | 路径参数，对方用户 ID | 1480000000000 |
| size | 每页条数，默认 20，最大 50 | 20 |
| before | 可选，只取小于此消息 ID 的记录；与 after 互斥 | 1792390000000 |
| after | 可选，只取大于此消息 ID 的记录；与 before 互斥 | 1792380000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/conversations/1480000000000/messages?size=20&before=1792390000000' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 消息页 | {} |
| - peerId | 对方用户 ID | 1480000000000 |
| - peer | 对方公开资料，同会话列表 | {} |
| - list | 消息列表，同消息字段表 | [] |
| - hasMore | 本次查询方向是否还有记录 | true |
| - nextBefore | 本页最小消息 ID，供 before 使用；空页为空 | `"1792380000000"` |
| - nextAfter | 本页最大消息 ID，供 after 使用；空页为空 | `"1792390000000"` |

> 已有会话翻到尽头返回空列表；不存在本人参与的会话返回 HTTP 404。游标不包含边界记录。ID 必须是无前导零的正整数字符串，最多 19 位；非法 ID、同时传 before 与 after、超出分页范围返回 HTTP 422。

##### 查询本人私信消息详情

`GET /api/v3/me/messages/{messageId}`

读取当前用户作为发送者或接收者的一条消息。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 messages.read | Bearer ACCESS_TOKEN |
| messageId | 路径参数，消息 ID | 1792390000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/messages/1792390000000' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 消息详情 | {} |
| - peerId | 对方用户 ID | 1480000000000 |
| - peer | 对方公开资料，同会话列表 | {} |
| - message | 消息，同消息字段表 | {} |

> 消息不存在或不属于当前用户时返回 HTTP 404。

##### 查询本人私信未读数

`GET /api/v3/me/messages/unread-count`

返回当前用户收到的未读记录总数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 messages.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/messages/unread-count' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 未读统计 | {} |
| - count | 未读记录数 | 2 |

> 以上读取接口凭据无效返回 HTTP 401，缺少 messages.read 返回 HTTP 403，当前账号不可用返回 HTTP 404，服务暂不可用返回 HTTP 503。发送、已读和撤回见本模块前文；实时订阅见本模块的私信连接票据与通道说明。

##### 获取私信连接票据

`POST /api/v3/me/messages/realtime-ticket`

订阅本人私信状态变更，需要 messages.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 messages.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/messages/realtime-ticket' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 连接凭据 | `{...}` |
| - ticket | 一次性连接票据 | OPAQUE_TICKET |
| - expiresIn | 可用于认证的剩余秒数，最多60秒 | 60 |
| - path | 同一服务上的 WebSocket 路径，包含部署路径 | /api/v3/realtime |
| - channel | 订阅类型，固定为 messages | messages |

> 请求体可省略或为 {}，不接受 userId、peerId、channel、scope 等自定义字段。每次请求签发新票据，无需 Idempotency-Key；最多成功使用一次。
>
> 无访问凭据返回 HTTP 401，缺少 messages.read 返回 HTTP 403，多余字段返回 HTTP 422；实时私信服务暂不可用返回 HTTP 503（realtime_unavailable）。

##### 连接私信通道

`WS /api/v3/realtime`

使用票据响应中的 path 连接，等待 authentication.required 后发送 authenticate，认证成功返回 ready。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | 认证消息固定为 authenticate | authenticate |
| ticket | 上一步返回的一次性私信票据 | OPAQUE_TICKET |

请求示例：

```bash
SOCKET_TICKET='OPAQUE_TICKET' node --input-type=module <<'JS'
const socket = new WebSocket('wss://fishpi.cn/api/v3/realtime');
let heartbeat;
socket.addEventListener('close', () => clearInterval(heartbeat));
socket.addEventListener('message', ({ data }) => {
  const message = JSON.parse(data);
  if (message.type === 'authentication.required') {
    socket.send(JSON.stringify({ type: 'authenticate', ticket: process.env.SOCKET_TICKET }));
  } else if (message.type === 'ready') {
    heartbeat = setInterval(() => {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'ping' }));
    }, 25000);
    console.log('重新读取本人会话、历史及未读数');
  } else if (message.type === 'messages.changed') {
    console.log('重新读取本人会话、历史及未读数');
  }
});
JS
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | authentication.required、ready、pong 或 messages.changed | messages.changed |
| data | 消息数据；authentication.required、pong、messages.changed 为空对象 | `{}` |
| - channel | ready 中的订阅类型 | messages |
| - expiresAt | ready 中的连接授权到期时间，毫秒时间戳 | 1792304100000 |

> 本人发送、收到消息、已读、撤回或会话列表变化可能触发 messages.changed。提示不含消息 ID、正文、对方身份或未读数量；收到后使用本人会话、历史及未读数接口读取当前状态，读取历史不会自动标记已读。
>
> 首次 ready 和重连 ready 后必须主动查询当前状态。提示可能合并、重复或在断开时丢失，不提供逐条消息事件、可靠送达或断点续传；不要将提示数量当作消息数，也不要只依赖提示恢复历史。
>
> 地址不带查询参数，认证仅提交 type 和 ticket；成功后需定期发送 {"type":"ping"}，收到 pong；建议每25秒一次，连续60秒未发送会关闭连接。服务端推送不会代替客户端心跳，连接授权到期仍需重新取票连接。票据重放/过期、非法消息、令牌或账号失效时连接关闭；刷新访问令牌不会延长已有连接，需重新取票连接。发送、已读和撤回继续使用对应 HTTP 接口。

#### API v3 通知

本模块使用 Bearer 访问令牌。读取需要 `notifications.read`，状态变更需要 `notifications.write`；升级后请重新登录获取包含相应权限的令牌。

##### 通知列表

`GET /api/v3/me/notifications`

按未读优先、时间倒序分页读取当前用户通知。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.read | Bearer TOKEN |
| type | all（默认）、commented、reply、at、following、point、broadcast、sys-announce、other | all |
| status | all（默认）、unread、read | unread |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/me/notifications?type=all&status=unread&p=1&size=20' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 通知数组，单项字段与通知详情一致 | [] |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 读取不会自动标记已读。相关内容不存在或不可查看时返回 contentAvailable=false 的占位通知，不提供相关资源和跳转链接。 涉及文章的通知说明使用当前可读文章的标题，目标变化后不继续展示旧标题。

##### 通知未读计数

`GET /api/v3/me/notifications/unread-count`

读取当前用户的未读通知总数及分类计数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.read | Bearer TOKEN |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/me/notifications/unread-count' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 计数对象 |  |
| - total | 未读总数 | 整数 |
| - categories | 分类计数对象 | {} |
| -- commented / reply / at / following / point / broadcast / sys-announce / other | 各分类的未读数 |  |

##### 通知详情

`GET /api/v3/me/notifications/{notificationId}`

读取当前用户的一条通知。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.read | Bearer TOKEN |
| notificationId | 通知 ID | 20261016004 |

请求示例：

```bash
curl --request GET 'https://fishpi.cn/api/v3/me/notifications/20261016004' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 通知对象 |  |
| - id / type / category | 通知 ID / 数字类型 / 分类 |  |
| - title | 通知标题文本 | 字符串 |
| - hasRead / createdAt | 是否已读 / 创建时间（毫秒时间戳） |  |
| - description / descriptionHtml | 通知说明文本 / HTML |  |
| - url | 相关页面链接，无可用目标时为空 | 字符串 |
| - chatMessageId | 可选字符串，聊天室 @ 或红包通知所指向的可读消息 ID | `"1792304100000"` |
| - contentAvailable | 相关内容当前是否可展示 | 布尔值 |
| - article / comment / actor | 可选的公开文章摘要 / 评论 / 操作用户资料；字段与对应 v3 资源一致 |  |

> 通知不存在或不属于当前账号时返回 HTTP 404。

> 在列表和详情中，帖子感谢、打赏等通知的 `descriptionHtml` 可包含 `/member/{userName}` 和 `/article/{articleId}` 形式的站内链接。即使 `url` 为空，也可分别打开正文中的用户主页和帖子。相关内容不可用时不提供这些链接。

> 历史聊天室消息缺少有效作者ID时省略 `actor`；仍可读的正文和聊天室链接保留。
>
> `chatMessageId` 与通知自身的 `id` 分别标识消息和通知。带 `chatMessageId` 时，`url` 指向 `/cr#chatroom{chatMessageId}`。具备 `content.read` 时，可将该 ID 用于读取聊天室消息上下文。消息撤回或不可读时省略 `chatMessageId`。

> 关注、文章关注/收藏及投票通知中的操作用户资料使用当前用户名、昵称和头像；聊天室通知带有作者ID时同样使用当前资料。作者已删除时省略操作用户资料，新关注者通知则显示为不可用；仍可读的文章、评论和聊天室内容不受影响。

##### 标记单条通知已读

`POST /api/v3/me/notifications/{notificationId}/read`

将当前用户的一条通知标记已读。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.write | Bearer TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变；格式与草稿写入一致 | 550e8400-e29b-41d4-a716-446655440010 |
| notificationId | 通知 ID | 20261016004 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/notifications/20261016004/read' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440010'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 操作结果 |  |
| - changed | 本次原操作变更的通知数；重试返回原结果 | 整数 |

> 无需请求体。通知已读时 changed=0；不存在或不属于当前账号时返回 HTTP 404。

##### 批量标记通知已读

`POST /api/v3/me/notifications/read`

标记当前用户全部或指定分类的通知已读。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.write | Bearer TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变；格式与草稿写入一致 | 550e8400-e29b-41d4-a716-446655440010 |
| type | 通知分类，与列表一致；默认 all，可省略请求体 | commented |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/notifications/read' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440010' \
  --header 'Content-Type: application/json' \
  --data '{"type":"commented"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 操作结果 |  |
| - changed | 本次原操作变更的通知数；重试返回原结果 | 整数 |

> 成功后使用原键重试返回原结果，不会标记后来新增的通知。需要处理新通知时请使用新键。

##### 删除单条通知

`DELETE /api/v3/me/notifications/{notificationId}`

删除当前用户的一条通知。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.write | Bearer TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变；格式与草稿写入一致 | 550e8400-e29b-41d4-a716-446655440010 |
| notificationId | 通知 ID | 20261016004 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/me/notifications/20261016004' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440010'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 操作结果 |  |
| - changed | 本次原操作变更的通知数；重试返回原结果 | 整数 |

> 无需请求体。成功删除后使用原键重试仍成功；使用新键删除不存在或不属于当前账号的通知返回 HTTP 404。

##### 按分类删除通知

`DELETE /api/v3/me/notifications`

删除当前用户指定分类的通知。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，需要 notifications.write | Bearer TOKEN |
| Idempotency-Key | 请求头，同一次操作重试保持不变；格式与草稿写入一致 | 550e8400-e29b-41d4-a716-446655440010 |
| type | 必填：commented、reply、at、following、point、broadcast、sys-announce 或 other | point |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/me/notifications' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: 550e8400-e29b-41d4-a716-446655440010' \
  --header 'Content-Type: application/json' \
  --data '{"type":"point"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 操作结果 |  |
| - changed | 本次原操作变更的通知数；重试返回原结果 | 整数 |

> 需要 JSON 请求体及明确分类，不支持 all。成功后的重试不删除后来新增的通知。

#### API v3 实时连接协议

`GET /api/v3/realtime`

通过一次性票据订阅一个频道。先调用对应 HTTP 票据接口，再按返回的 `path` 建立同源 WebSocket。握手成功为 HTTP 101。连接 URL 不带查询参数。

| 频道 | 票据接口 | 服务端业务帧 |
| --- | --- | --- |
| `notifications` | `/api/v3/realtime/tickets` | `notifications.changed`，`data: {}` |
| `messages` | `/api/v3/me/messages/realtime-ticket` | `messages.changed`，`data: {}` |
| `article` | `/api/v3/articles/{articleId}/realtime-ticket` | `article.changed`，`data.articleId` 为字符串 |
| `breezemoons` | `/api/v3/breezemoons/realtime-ticket` | `breezemoons.changed`，`data: {}` |
| `chat` | `/api/v3/chat/realtime-ticket` | 见下表 |

每帧是一个 JSON 对象。服务端帧包含 `type` 和 `data`。客户端按以下顺序认证和保活。

| 方向 | 帧 | 内容 |
| --- | --- | --- |
| 服务端 | `authentication.required` | `data: {}`。收到后提交票据 |
| 客户端 | `authenticate` | `{"type":"authenticate","ticket":"TICKET"}` |
| 服务端 | `ready` | `data.channel`、`data.expiresAt`（Unix 毫秒）。文章频道另带 `articleId`，聊天室频道另带 `presenceControl: true` 和可选字符串 `nodeName` |
| 客户端 | `ping` | 收到 `ready` 后建议每 25 秒发送 `{"type":"ping"}` |
| 服务端 | `pong` | `data: {}` |
| 客户端 | `chat.presence` | 聊天室认证后可用，帧为 `{"type":"chat.presence","active":true}`，`active` 为布尔值 |

从 `ready` 开始，连续 60 秒未收到有效 `ping` 时服务端关闭连接。推送和 `chat.presence` 不计入心跳。授权到 `expiresAt` 仍会结束。连接关闭后需申请新票据并重新认证，收到 `ready` 后通过相应 HTTP 接口重新读取状态。事件可能合并或重复，断线期间的事件不保证补发。

| 聊天室服务端帧 | data |
| --- | --- |
| `chat.message.created`、`chat.message.updated` | `messageId` 和 `revision`，均为字符串。可附 `message` 快照 |
| `chat.message.deleted` | `messageId`、`revision` |
| `chat.message.reactions` | `messageId`、`revision`，可附 `reactions` 或 `reactionsUnavailable` |
| `chat.topic_changed` | `revision`，字符串。收到后重读话题 |
| `chat.sync_required` | `{}`。收到后重同步当前消息窗口 |
| `chat.barrager` | `id`、`content`、`color`、`createdAt`、`author` |
| `chat.red_packet.claimed` | `id`、`createdAt`、`actor`、`sender`、`packetId`、`got`、`count` |
| `chat.presence.changed` | `id`、`createdAt`、`actor`、`kind`（`join` 或 `leave`）、`text`，座驾进场可附 `mount` 和 `avatarURL` |

即时公告中的 `id` 为字符串，`createdAt` 为 Unix 毫秒。`author` 含 `id`、`userName`、`userNickname` 和 `userAvatarURL`，`actor` 和 `sender` 只包含前三个字段。即时公告可按 `id` 去重，断线后不会补播。

#### API v3 实时通知

##### 获取实时连接票据

`POST /api/v3/realtime/tickets`

获取当前用户的一次性通知连接票据，需要 notifications.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 notifications.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/realtime/tickets' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 连接凭据 | `{...}` |
| - ticket | 一次性连接票据 | OPAQUE_TICKET |
| - expiresIn | 可用于认证的剩余秒数，最多60秒 | 60 |
| - path | 同一服务上的WebSocket路径，包含部署路径 | /api/v3/realtime |
| - channel | 订阅类型 | notifications |

> 请求体可省略或为 `{}`，不接受指定用户、父令牌、频道、scope或有效期。每次请求签发新票据，无需Idempotency-Key；票据最多成功使用一次。缺少权限返回HTTP 403，访问凭据不可用返回HTTP 401；实时通知服务暂不可用返回HTTP 503（realtime_unavailable）。

##### 连接通知通道

`WS /api/v3/realtime`

使用取票响应的path连接同一服务。HTTPS服务使用wss，开发环境可使用ws。收到authentication.required后，立即发送authenticate消息。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | 认证消息固定为authenticate | authenticate |
| ticket | 上一步返回的一次性票据 | OPAQUE_TICKET |

请求示例：

```bash
SOCKET_TICKET='OPAQUE_TICKET' node --input-type=module <<'JS'
const socket = new WebSocket('wss://fishpi.cn/api/v3/realtime');
let heartbeat;
socket.addEventListener('close', () => clearInterval(heartbeat));
socket.addEventListener('message', ({ data }) => {
  const message = JSON.parse(data);
  if (message.type === 'authentication.required') {
    socket.send(JSON.stringify({ type: 'authenticate', ticket: process.env.SOCKET_TICKET }));
  } else if (message.type === 'ready') {
    heartbeat = setInterval(() => {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'ping' }));
    }, 25000);
  } else {
    console.log(message);
  }
});
JS
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | authentication.required、ready、pong或notifications.changed | ready |
| data | 消息数据；除ready外为空对象 | `{...}` |
| - channel | ready消息中的订阅类型 | notifications |
| - expiresAt | ready消息中的连接授权到期时间，毫秒时间戳 | 1792304100000 |

> 连接地址不带查询参数；认证只接受`{"type":"authenticate","ticket":"..."}`。不要在URL中放票据、accessToken或apiKey。认证成功后需定期发送`{"type":"ping"}`，服务端返回pong；建议每25秒一次，连续60秒未发送会关闭连接。服务端推送不会代替客户端心跳，连接授权到期仍需重新取票连接。重复认证、无效/过期/已使用票据、非法消息或失效的连接授权会关闭连接。
>
> notifications.changed是本账号通知刷新的提示，data为空；收到后重新调用`GET /api/v3/me/notifications/unread-count`或通知列表。提示可能合并或重复，不提供持久化重放；建立、恢复连接时应主动读取HTTP状态。
>
> 连接授权不超过取票时原访问令牌的有效期。刷新访问令牌不会延长已经建立的连接；到期后使用新的访问令牌重新取票并连接。本通道用于通知刷新，不发送通知正文或聊天消息。

### 社区与个人资料

#### 官方评选

仅供第一方网站使用。响应表列出成功响应 `data` 内的字段。时间均为 Unix 毫秒时间戳。写入需发送不超过 64 KiB 的 JSON 对象及 `Idempotency-Key`，网络重试应保留原键和原请求体。更换操作或修改内容时使用新键。遇到版本冲突请先重新读取数据，再让用户确认。

##### 评选列表

`GET /api/v3/contests`

按阶段浏览评选，管理员查看活动清单也使用此接口。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `profile.read` | Bearer ACCESS_TOKEN |
| p | 查询参数，页码从 1 开始，默认 1，每页 20 条 | 1 |
| phase | 查询参数，默认 ALL，可选 SUBMIT、REVIEW、VOTING、VERIFY、PUBLISHED | VOTING |

请求示例：

```bash
curl -X GET 'https://fishpi.cn/api/v3/contests?p=1&phase=VOTING' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| list | 本页活动列表 | [] |
| - id | 活动编号，字符串 | 1734567890123 |
| - title | 活动标题 | 社区图标设计 |
| - description | 评选说明和规则 | 为新活动选择图标 |
| - format | TEXT 文字、IMAGE 图片、MIXED 图文、OPTION 普通选项 | IMAGE |
| - phase | SUBMIT 征集、REVIEW 待开票、VOTING 投票、VERIFY 待复核、PUBLISHED 已揭榜 | VOTING |
| - groupSize | 每张选票固定展示的作品或选项数量 | 6 |
| - maxChoices | 每张选票至多可选的数量 | 2 |
| - minReviews | 排名所需的每件作品最低有效参评次数 | 30 |
| - accountDays | 要求的最低注册天数 | 30 |
| - activeDays | 公告前 30 个完整自然日内所需活跃天数 | 5 |
| - submitUntil | 投稿截止时间，普通选项为 0 | 1800000000000 |
| - voteFrom | 开票时间 | 1800086400000 |
| - voteUntil | 当前投票截止时间，延期后以新值为准 | 1800691200000 |
| - extensionDays | 样本不足时的延期天数，0 表示不延期 | 3 |
| - extended | 活动是否已延期 | false |
| - award | 奖项说明，无则空字符串 | 社区创意奖 |
| - winners | 设奖名额 | 1 |
| - createdAt | 活动公告时间 | 1799800000000 |
| pagination | 分页信息 | {} |
| - p | 当前页码 | 1 |
| - size | 每页条数 | 20 |
| - total | 总条数 | 42 |
| - pageCount | 总页数 | 3 |

##### 评选详情与本人选票

`GET /api/v3/contests/{contestId}`

查看本人投稿、作品展示、参评资格、选票及揭榜结果。投稿和审核期间，登录用户均可浏览已通过审核的作品，无需领取选票。改稿后需重新通过审核才会再次展示。开票后按本人选票展示作品。支持率为有效支持票数除以有效参评次数，参评次数为 0 时不计算百分比。支持率相同的作品并列，零支持不授奖。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `profile.read` | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |

请求示例：

```bash
curl -X GET 'https://fishpi.cn/api/v3/contests/1734567890123' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contest | 活动信息，字段见评选列表 | {} |
| eligible | 本人是否具备本次投票资格 | true |
| showcase | 匿名作品数组，最多 200 件。仅非 OPTION 的 SUBMIT、REVIEW 阶段返回，无过审作品时为空数组 | [] |
| - title | 作品标题 | 浪花 |
| - content | 纯文本正文或作品说明 | 以海浪为灵感 |
| - imageUrl | 作品图片地址，无图时为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| myEntry | 本人稿件，未投稿时为 null | {} |
| - id | 本人稿件的编号，字符串 | 1734567890987 |
| - title | 作品标题 | 浪花 |
| - content | 纯文本正文或说明 | 以海浪为灵感 |
| - imageUrl | 作品图片地址，无则为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| - status | PENDING 待审、APPROVED 通过、REJECTED 驳回 | PENDING |
| - reason | 审核说明 | 空字符串 |
| - version | 稿件版本号 | 1 |
| ballot | 本人选票，未领取时为 null | {} |
| - status | DRAWN 已领取、VOTED 已投、ABSTAIN 已弃权、VOID 已作废 | VOTED |
| - version | 当前选票版本号 | 2 |
| - reason | 复核原因 | 空字符串 |
| - appeal | 本人提交的申诉理由 | 空字符串 |
| - appealResolved | 是否已经处理申诉 | false |
| - choices | 已选位置，从 0 开始，仅投票期内未作废的选票提供 | [0,2] |
| - items | 固定顺序的候选作品，仅投票期内未作废的选票提供 | [] |
| -- title | 作品标题 | 浪花 |
| -- content | 纯文本正文或说明 | 以海浪为灵感 |
| -- imageUrl | 作品图片地址，无则为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| results | 揭榜结果，公布前为 null | {} |
| - ranked | 是否公布排名 | true |
| - validBallots | 有效投票人数，不含弃权和已作废选票 | 180 |
| - items | 参评作品汇总 | [] |
| -- title | 作品标题 | 浪花 |
| -- content | 纯文本正文或说明 | 以海浪为灵感 |
| -- imageUrl | 作品图片地址，无则为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| -- authorName | 作者名，普通选项没有参赛作者 | 示例作者 |
| -- supports | 获得的有效支持票数 | 42 |
| -- reviews | 有效参评次数 | 60 |
| -- rank | 按支持率排名，未排名为 0 | 1 |
| -- winner | 是否获奖 | true |

##### 提交或修改作品

`POST /api/v3/contests/{contestId}/entry`

在征集期提交，每人每场一件。改稿需重新审核，每场最多审核通过 200 件。普通选项活动不开放投稿。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| title | 必填，作品标题，1 至 80 字符 | 浪花 |
| content | 纯文本，最多 12000 字符，TEXT、MIXED 必填 | 以海浪为灵感 |
| imageUrl | 站内图床上传返回的 HTTPS 文件地址，支持标准路径和个性名路径，保存为标准路径。最长 512 字符，限 png、gif、jpeg、jpg、webp，不带查询串或片段。IMAGE、MIXED 必填，TEXT 不填 | https://file.fishpi.cn/f/2026/12/01/123.png |
| version | 必填，首次投稿为 0，修改时传当前稿件版本号 | 0 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/contests/1734567890123/entry' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"title":"浪花","content":"以海浪为灵感","imageUrl":"https://file.fishpi.cn/f/2026/12/01/123.png","version":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 领取选票

`POST /api/v3/contests/{contestId}/draw`

具备投票资格时，在投票期内发送空 JSON 对象领取固定选票。排除本人作品后数量不足一组时无法领票。领取后读取详情查看作品和选票版本。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/contests/1734567890123/draw' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 提交选票或改票

`POST /api/v3/contests/{contestId}/ballot`

截止前可改票。选择的是本人选票中作品的位置，数组为空表示主动弃权。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| choices | 必填，不重复的整数位置，数量不超过 maxChoices | [0,2] |
| version | 必填，最近读取的版本号，版本冲突时应刷新后重新确认 | 1 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/contests/1734567890123/ballot' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"choices":[0,2],"version":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 申诉已作废选票

`POST /api/v3/contests/{contestId}/appeal`

选票作废后可在揭榜前申诉一次。未申诉时至少保留 24 小时，申诉处理完成后可提前揭榜。通过详情中的 appealResolved 查询处理进度。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| reason | 必填，申诉说明，1 至 300 字符 | 请重新核对我的选票 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/contests/1734567890123/appeal' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"reason":"请重新核对我的选票"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

#### API v3 内容发现与公开主页

##### 搜索文章

`GET /api/v3/search`

按标题或正文包含的关键字查询文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| q | 关键字，去除首尾空白后为 1–100 字符 | Java |
| sort | latest（默认）、active、hot、comments | latest |
| type | all（默认）、recent、long | all |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/search?q=Java&p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / title | 文章 ID / 标题 |  |
| -- preview / tags | 文本摘要 / 逗号分隔标签 |  |
| -- type / anonymous | 文章类型 / 是否匿名发表 |  |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL；匿名发表时隐藏真实身份 | {} |
| -- permalink | 文章链接 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- commentCount / viewCount | 评论 / 浏览数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 特殊字符按字面含义搜索；结果不包含讨论帖和不可列出的文章。非法参数返回 HTTP 422；请求过于频繁返回 HTTP 429。

##### 标签目录

`GET /api/v3/tags`

分页读取正在使用的标签，按关联文章数排序。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/tags'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id | 标签 ID | 字符串 |
| -- title / uri | 标签名称 / 标签路径名 |  |
| -- description | 描述源文本 | 字符串 |
| -- iconURL | 图标地址 | 字符串 |
| -- articleCount / followerCount | 关联文章数 / 关注人数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 标签详情

`GET /api/v3/tags/{tagId}`

读取标签详情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| tagId | 标签 ID | 20261016001 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/tags/20261016001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 详情对象 |  |
| - id | 标签 ID | 字符串 |
| - title / uri | 标签名称 / 标签路径名 |  |
| - description | 描述源文本 | 字符串 |
| - iconURL | 图标地址 | 字符串 |
| - articleCount / followerCount | 关联文章数 / 关注人数 |  |

> 标签不存在或不可用时返回 HTTP 404。

##### 标签文章

`GET /api/v3/tags/{tagId}/articles`

分页读取标签关联的文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| tagId | 标签 ID | 20261016001 |
| sort | latest（默认）、active、hot、comments | latest |
| type | all（默认）、recent、long | all |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/tags/20261016001/articles'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / title | 文章 ID / 标题 |  |
| -- preview / tags | 文本摘要 / 逗号分隔标签 |  |
| -- type / anonymous | 文章类型 / 是否匿名发表 |  |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL；匿名发表时隐藏真实身份 | {} |
| -- permalink | 文章链接 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- commentCount / viewCount | 评论 / 浏览数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 标签不存在或不可用时返回 HTTP 404。

##### 领域目录

`GET /api/v3/domains`

分页读取可用领域，按领域顺序排列。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/domains'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id | 领域 ID | 字符串 |
| -- title / uri | 领域名称 / 路径名 |  |
| -- description | 描述源文本 | 字符串 |
| -- iconURL | 图标地址 | 字符串 |
| -- tagCount | 关联标签数 | 整数 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 领域详情

`GET /api/v3/domains/{domainId}`

读取领域详情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| domainId | 领域 ID | 20261016002 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/domains/20261016002'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 详情对象 |  |
| - id | 领域 ID | 字符串 |
| - title / uri | 领域名称 / 路径名 |  |
| - description | 描述源文本 | 字符串 |
| - iconURL | 图标地址 | 字符串 |
| - tagCount | 关联标签数 | 整数 |

> 领域不存在或不可用时返回 HTTP 404。

##### 领域标签

`GET /api/v3/domains/{domainId}/tags`

分页读取领域关联的标签。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| domainId | 领域 ID | 20261016002 |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/domains/20261016002/tags'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id | 标签 ID | 字符串 |
| -- title / uri | 标签名称 / 标签路径名 |  |
| -- description | 描述源文本 | 字符串 |
| -- iconURL | 图标地址 | 字符串 |
| -- articleCount / followerCount | 关联文章数 / 关注人数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 领域不存在或不可用时返回 HTTP 404。

##### 领域文章

`GET /api/v3/domains/{domainId}/articles`

分页读取领域下的文章，同一文章只出现一次。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| domainId | 领域 ID | 20261016002 |
| sort | latest（默认）、active、hot、comments | latest |
| type | all（默认）、recent、long | all |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/domains/20261016002/articles'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / title | 文章 ID / 标题 |  |
| -- preview / tags | 文本摘要 / 逗号分隔标签 |  |
| -- type / anonymous | 文章类型 / 是否匿名发表 |  |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL；匿名发表时隐藏真实身份 | {} |
| -- permalink | 文章链接 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- commentCount / viewCount | 评论 / 浏览数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 领域不存在或不可用时返回 HTTP 404。

##### 公开用户资料

`GET /api/v3/users/{userName}`

读取用户公开资料。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 profile.read | Bearer TOKEN |
| userName | 用户名，最多 64 字符 | Vanessa |
| includeLoginTime | 可选，值为 true 时包含有效最后登录时间和当前公开的限定外观 | true |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 详情对象 |  |
| - id / userName | 用户 ID / 用户名 |  |
| - userNickname / userAvatarURL | 昵称 / 头像 |  |
| - userIntro / userURL | 个人介绍文本 / 个人网址 |  |
| - userRole / userRoleId | 当前角色显示名 / 稳定角色 ID，仅供身份标签展示，不是读者的操作授权 |  |
| - cardBg | 个性卡片背景图片 URL，未设置或无有效图片地址时为空字符串 | 字符串 |
| - userPoint | 当前积分余额，整数 | 整数 |
| - onlineMinute | 累计在线时长，单位分钟，非负整数 | 整数 |
| - limited | 可选，主页当前展示。serverNow 是服务器当前时间，aquariumUntil、nightVoyageUntil 是生效中的藏馆、夜航的到期时间，均为 Unix 毫秒。moonrise 仅展示时为 true。无展示项时省略整个对象 | 对象 |
| - userLatestLoginTime | 可选，被查看用户的最后登录时间，Unix 毫秒时间戳。显式请求且有有效记录时返回 | 整数 |

> 用户不存在或不可用时返回 HTTP 404。 资料及相关列表按当前账号状态和隐私范围读取；收回公开权限后，无权读者的相关列表返回 HTTP 403，本人和符合既有权限的管理员例外保持。

##### 用户文章

`GET /api/v3/users/{userName}/articles`

分页读取用户公开发表的可列出文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名 | Vanessa |
| sort | latest（默认）、active、hot、comments | latest |
| type | recent（默认）、long、all | recent |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa/articles'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / title | 文章 ID / 标题 |  |
| -- preview / tags | 文本摘要 / 逗号分隔标签 |  |
| -- type / anonymous | 文章类型 / 是否匿名发表 |  |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL；匿名发表时隐藏真实身份 | {} |
| -- permalink | 文章链接 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- commentCount / viewCount | 评论 / 浏览数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 沿用用户文章列表隐私设置，无权查看返回 HTTP 403；不包含匿名发表文章和讨论帖。

##### 用户评论

`GET /api/v3/users/{userName}/comments`

读取用户公开署名、位于可列出文章下的评论，包含普通评论和段评。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名，URL 参数 | Vanessa |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/users/Vanessa/comments?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 记录数组 | [] |
| -- id / articleId / parentId | 评论 ID / 文章 ID / 原评论 ID |  |
| -- type | 0 普通评论，1 段评 | 整数 |
| -- content / contentHtml / contentVisible | 正文 / 渲染正文 / 当前阅读者是否可见正文 |  |
| -- createdAt / anonymous / author | 创建时间（毫秒） / 是否匿名 / 公开作者资料 |  |
| -- article | 文章摘要，与用户文章列表的记录字段相同 | {} |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 遵循用户的评论列表公开设置；不收录匿名评论、讨论帖或当前不可访问的文章。私密评论在无权阅读时保留记录，正文为空且 contentVisible=false。

##### 用户关注动态

`GET /api/v3/users/{userName}/watching`

聚合用户关注的用户和标签的新文章，同一篇文章只出现一次。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名，URL 参数 | Vanessa |
| source | all（默认）、users、tags | all |
| sort | latest（默认）、active、hot、comments | latest |
| type | all（默认）、recent、long | all |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/users/Vanessa/watching?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 记录数组 | [] |
| -- id / title / preview / tags / type / anonymous | 文章 ID / 标题 / 摘要 / 标签 / 类型 / 是否匿名 |  |
| -- author / permalink / createdAt / updatedAt / commentCount / viewCount | 公开作者 / 链接 / 创建和更新时间 / 评论和浏览次数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 遵循用户的关注文章列表公开设置；按关注用户查找时不收录其匿名文章。source=all 合并用户和标签两个来源，不包括文章订阅。

##### 用户订阅文章

`GET /api/v3/users/{userName}/watching/articles`

分页读取用户订阅的文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名，URL 参数 | Vanessa |
| sort | latest（默认）、active、hot、comments | latest |
| type | all（默认）、recent、long | all |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/users/Vanessa/watching/articles?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 记录数组 | [] |
| -- id / title / preview / tags / type / anonymous | 文章 ID / 标题 / 摘要 / 标签 / 类型 / 是否匿名 |  |
| -- author / permalink / createdAt / updatedAt / commentCount / viewCount | 公开作者 / 链接 / 创建和更新时间 / 评论和浏览次数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 遵循用户的关注文章列表公开设置；仅包含当前可列出的订阅文章，收藏文章请使用 following/articles。

##### 用户清风明月

`GET /api/v3/users/{userName}/breezemoons`

分页读取用户的清风明月。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名 | Vanessa |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa/breezemoons'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id | 清风明月 ID | 字符串 |
| -- content / contentHtml | 正文 Markdown / 正文 HTML |  |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL | {} |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 沿用用户清风明月列表隐私设置，无权查看返回 HTTP 403。 单条详情同样按当前作者状态及可见范围判断，不可读时返回 HTTP 404。

##### 用户关注的用户

`GET /api/v3/users/{userName}/following/users`

分页读取用户关注的用户。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 profile.read | Bearer TOKEN |
| userName | 用户名 | Vanessa |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa/following/users'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 沿用用户关注列表隐私设置，无权查看返回 HTTP 403。

##### 用户关注的标签

`GET /api/v3/users/{userName}/following/tags`

分页读取用户关注的标签。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名 | Vanessa |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa/following/tags'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id | 标签 ID | 字符串 |
| -- title / uri | 标签名称 / 标签路径名 |  |
| -- description | 描述源文本 | 字符串 |
| -- iconURL | 图标地址 | 字符串 |
| -- articleCount / followerCount | 关联文章数 / 关注人数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 沿用用户关注标签隐私设置，无权查看返回 HTTP 403。

##### 用户收藏的文章

`GET /api/v3/users/{userName}/following/articles`

分页读取用户收藏的可列出文章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| userName | 用户名 | Vanessa |
| sort | latest（默认）、active、hot、comments | latest |
| type | all（默认）、recent、long | all |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa/following/articles'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / title | 文章 ID / 标题 |  |
| -- preview / tags | 文本摘要 / 逗号分隔标签 |  |
| -- type / anonymous | 文章类型 / 是否匿名发表 |  |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL；匿名发表时隐藏真实身份 | {} |
| -- permalink | 文章链接 | 字符串 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- commentCount / viewCount | 评论 / 浏览数 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 沿用用户收藏文章隐私设置，无权查看返回 HTTP 403；文章字段与文章列表一致。

##### 用户粉丝

`GET /api/v3/users/{userName}/followers`

分页读取用户的粉丝。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 profile.read | Bearer TOKEN |
| userName | 用户名 | Vanessa |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Vanessa/followers'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 沿用用户粉丝列表隐私设置，无权查看返回 HTTP 403。

##### 清风明月列表

`GET /api/v3/breezemoons`

按发布时间倒序读取清风明月。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/breezemoons'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 结果数组 | [] |
| -- id | 清风明月 ID | 字符串 |
| -- content / contentHtml | 正文 Markdown / 正文 HTML |  |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL | {} |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

#### v3 发现与公开操作记录

##### 读取最近注册用户

`GET /api/v3/recent-members`

按用户ID倒序读取最多20名当前有效用户。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 可选，v3 Bearer Access Token，需profile.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/recent-members'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 查询结果 | {} |
| - list | 用户列表，最多20条 | [] |
| -- id | 公开用户ID | 1770000000000 |
| -- userName | 用户名 | FishPi |
| -- userNickname | 昵称 | 鱼油 |
| -- userAvatarURL | 头像 | https://example.com/avatar.png |

> 不返回注册时间或其他账号资料；没有符合条件的用户时返回空列表，读取暂不可用返回503。

##### 读取随机发现文章

`GET /api/v3/articles/random`

从当前可读、可列出的文章中发现内容。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 可选，v3 Bearer Access Token，需content.read | Bearer ACCESS_TOKEN |
| size | 条数，默认8，1至20 | 8 |
| excludeId | 可选，要排除的一个文章ID，1至32位数字 | 1770000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/articles/random?size=8&excludeId=1770000000000'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 查询结果 | {} |
| - list | 不重复的文章摘要列表 | [] |
| -- id | 文章ID | 1770000000001 |
| -- title | 标题 | 今日摸鱼 |
| -- preview | 纯文本摘要 | 正文摘要 |
| -- tags | 标签 | 摸鱼 |
| -- type | 文章类型，沿用文章列表 | 0 |
| -- anonymous | 是否匿名文章 | false |
| -- author | 作者公开资料；匿名时ID、头像为空，名称为匿名用户 | {} |
| --- id | 公开用户ID | 1770000000000 |
| --- userName | 用户名 | FishPi |
| --- userNickname | 昵称 | 鱼油 |
| --- userAvatarURL | 头像 | https://example.com/avatar.png |
| -- permalink | 文章链接 | /article/1770000000001 |
| -- createdAt | 创建时间，毫秒时间戳 | 1770000000001 |
| -- updatedAt | 更新时间，毫秒时间戳 | 1770000000001 |
| -- commentCount | 评论数 | 1 |
| -- viewCount | 浏览数 | 10 |
| -- stick | 置顶状态 | {} |
| --- active | 当前是否置顶 | false |
| --- permanent | 是否永久置顶 | false |
| --- expiresAt | 到期时间，毫秒时间戳；永久时为null | null |

> 按既有随机字段选择起点并回绕，再打乱结果，不保证全库等概率；可用内容不足时条数可以少于size。不包含讨论帖及不可列出内容；游客不能发现限制游客阅读的文章。参数无效返回422，读取暂不可用返回503。

##### 分页读取公开操作记录

`GET /api/v3/logs`

读取公开操作的时间与类别，需要 Bearer 访问令牌及 `activity.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| p | 页码，默认1，1至42949672 | 1 |
| size | 每页条数，默认20，最多50 | 20 |
| category | 可选的操作类别，取下列公开类别之一。省略时读取全部 | 扣除积分 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/logs?p=1&size=20' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 分页结果 | {} |
| - list | 按记录ID倒序的公开记录 | [] |
| -- id | 记录ID | 1770000000000 |
| -- time | 记录时间，yyyy-MM-dd HH:mm:ss，保留原记录文本 | 2026-10-28 12:00:00 |
| -- category | 操作类别 | 增加积分 |
| - p | 当前页码 | 1 |
| - size | 每页条数 | 20 |
| - total | 符合条件的记录数 | 21 |
| - pageCount | 总页数 | 2 |

> 首批类别：增加积分、扣除积分、发送系统通知、调整用户背包、移除勋章、移除勋章(使用UserId)、添加勋章、解封IP、封禁IP、发放工资、上传摸鱼大闯关数据、上传摸鱼小闯关数据、发送弹幕、发帖并标记为有奖励积分、应用发放积分、应用扣除积分。不返回操作正文、备注或操作对象；读取暂不可用返回503。

#### API v3 标签联想

##### 按名称联想标签

`GET /api/v3/suggestions/tags`

查询仍有关联文章的有效标签名称，最多7条。空前缀返回热门标签；非空按名称忽略大小写匹配前缀，并优先返回使用较多的标签。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌；需要 content.read | Bearer TOKEN |
| prefix | 可选，去首尾空白后最多64个UTF-16单位；只接受中文、英文字母、数字、下划线及 & # + - .，空值返回热门标签 | C+ |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/suggestions/tags?prefix=C%2B' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为0 | 0 |
| msg | 提示信息 | 空字符串 |
| data | 联想结果 | 对象 |
| - list | 标签名称数组，最多7项 | `["C++"]` |

> 无匹配时list为空数组；无效前缀返回422。本接口只查询，不创建标签。客户端选择建议时只替换当前标签，保留其他输入；文章提交规则保持。

#### API v3 用户联想

##### 按用户名联想

`GET /api/v3/suggestions/users`

按用户名忽略大小写匹配前缀，返回最多10个当前有效账号，供输入用户名时选择。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 profile.read | Bearer TOKEN |
| prefix | 可选，空值或不传时返回空列表；非空为1至64位英文字母、数字、下划线或连字符，不裁剪首尾空白 | al |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/suggestions/users?prefix=al' \
  --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为0 | 0 |
| msg | 提示信息 | 空字符串 |
| data | 联想结果 | 对象 |
| - list | 用户数组，最多10项 | 数组 |
| -- id | 公开用户ID | 1770000000001 |
| -- userName | 用户名，保留原大小写 | Alpha |
| -- userNickname | 昵称文本，可为空 | 示例昵称 |
| -- userAvatarURL | 头像地址，可为空 | https://example.com/image.png |

> 只匹配用户名，不搜索昵称；下划线按普通字符匹配。不返回总人数或分页信息，空前缀不返回管理员名单。无匹配时list为空数组；无效前缀返回422。昵称按文本展示。

#### API v3 社区信息

##### 鱼游列表

`GET /api/v3/fish-games`

分页读取已审核的鱼游。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| sort | votes（默认，总投票数优先）、likes（点赞数优先） | votes |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/fish-games'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 鱼游数组 |  |
| -- id / name / description | 鱼游 ID / 名称 / 描述文本 |  |
| -- url / iconURL | 游戏链接 / 图标链接 |  |
| -- author | 公开作者资料，包含 id、userName、userNickname、userAvatarURL | {} |
| -- upCount / downCount | 点赞数 / 点踩数 |  |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| -- userVote | 当前阅读者投票：like、dislike 或空字符串 | 字符串 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 描述为文本；需要当前投票状态时携带 Bearer。

##### 鱼游详情

`GET /api/v3/fish-games/{gameId}`

读取已审核的鱼游。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| gameId | 鱼游 ID | 20261016005 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/fish-games/20261016005'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 鱼游对象，字段与列表单项一致 | {} |

> 不存在或未审核通过的鱼游返回 HTTP 404。

##### 鱼游评论列表

`GET /api/v3/fish-games/{gameId}/comments`

按时间倒序分页读取鱼游评论。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| gameId | 鱼游 ID | 20261016005 |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/fish-games/20261016005/comments'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 评论数组 | `[]` |
| -- id | 评论 ID | 字符串 |
| -- gameId | 鱼游 ID | 字符串 |
| -- content | 正文文本 | 字符串 |
| -- contentAvailable | 正文是否可展示 | 布尔值 |
| -- author | 公开作者资料 | {} |
| -- createdAt | 创建时间，毫秒时间戳 | 整数 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 父鱼游不存在或未审核通过时返回 HTTP 404。

##### 大事记列表

`GET /api/v3/milestones`

分页读取已审核的大事记，按日期倒序。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/milestones'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 大事记数组 |  |
| -- id / title | 大事记 ID / 标题文本 |  |
| -- date / endDate | 开始 / 结束日期，YYYY-MM-DD；无结束日期时为空 |  |
| -- content / contentHtml | 正文文本 / HTML |  |
| -- link | 相关链接 | 字符串 |
| -- media | 媒体对象 | {} |
| --- url / type / caption | 媒体链接 / 类型（image 或 video）/ 说明文本 |  |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 大事记详情

`GET /api/v3/milestones/{milestoneId}`

读取已审核的大事记。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| milestoneId | 大事记 ID | 20261016006 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/milestones/20261016006'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 大事记对象，字段与列表单项一致 | {} |

> 不存在或未审核通过时返回 HTTP 404。

##### 社区统计

`GET /api/v3/statistics`

读取社区公开统计。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/statistics'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 统计对象 |  |
| - memberCount / articleCount / commentCount | 用户 / 文章 / 评论数 |  |
| - domainCount / tagCount / linkCount | 领域 / 标签 / 链接数 |  |
| - onlineVisitorCount / onlineMemberCount | 当前在线总数 / 在线成员数 |  |
| - peakOnlineVisitorCount | 历史最高在线总数 | 整数 |

##### 同城用户

`GET /api/v3/cities/{cityName}/users`

分页读取公开位置的同城用户。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 profile.read | Bearer TOKEN |
| cityName | 城市名，最多 64 字符，路径需 URL 编码 | 上海 |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/cities/%E4%B8%8A%E6%B5%B7/users'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 用户数组 | `[]` |
| -- id | 用户 ID | 字符串 |
| -- userName | 用户名 | 字符串 |
| -- userNickname | 昵称 | 字符串 |
| -- userAvatarURL | 头像 | 字符串 |
| -- userIntro | 个人介绍文本 | 字符串 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 同城文章

`GET /api/v3/cities/{cityName}/articles`

分页读取同城公开署名文章，包含长篇。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌（可选），使用令牌时需要 content.read | Bearer TOKEN |
| cityName | 城市名，最多 64 字符，路径需 URL 编码 | 上海 |
| sort | latest（默认）、active、hot、comments | latest |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/cities/%E4%B8%8A%E6%B5%B7/articles'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表数据 |  |
| - list | 文章摘要数组，字段与文章列表一致 | [] |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 只包含作者公开位置的文章，不包含匿名发表、讨论帖或不可列出的文章。

##### 设置鱼游投票

`PUT /api/v3/fish-games/{gameId}/vote`

设置当前账号对已公开鱼游的投票，需要 reactions.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | game-vote-1 |
| gameId | URL 参数，鱼游 ID | 1770000000000 |
| value | like 点赞、dislike 点踩 | like |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/fish-games/1770000000000/vote' \
  --header 'Authorization: Bearer TOKEN' --header 'Idempotency-Key: game-vote-1' \
  --header 'Content-Type: application/json' --data '{"value":"like"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 投票结果 |  |
| - upCount / downCount | 当前点赞数 / 点踩数 |  |
| - userVote | 当前账号投票，like、dislike 或空字符串 | 字符串 |
| - changed | 本次首次执行是否改变投票状态 | 布尔值 |

> 同值重复设置不会取消投票，changed=false；设置另一值会换票。同键重试返回原结果，不改变后续投票状态；同键使用不同值返回 HTTP 409。鱼游不存在或尚未公开返回 HTTP 404。

##### 清除鱼游投票

`DELETE /api/v3/fish-games/{gameId}/vote`

清除当前账号的投票，需要 reactions.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | game-vote-clear-1 |
| gameId | URL 参数，鱼游 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/fish-games/1770000000000/vote' \
  --header 'Authorization: Bearer TOKEN' --header 'Idempotency-Key: game-vote-clear-1'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 投票结果 |  |
| - upCount / downCount | 当前点赞数 / 点踩数 |  |
| - userVote | 空字符串 | 字符串 |
| - changed | 是否清除了已有投票 | 布尔值 |

> 请求体可省略或为 {}。没有投票时成功返回 changed=false；设置与清除请使用不同幂等键，否则返回 HTTP 409。目标必须已经公开。

##### 发表鱼游评论

`POST /api/v3/fish-games/{gameId}/comments`

对已公开鱼游发表评论，需要 comments.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | game-comment-1 |
| gameId | URL 参数，鱼游 ID | 1770000000000 |
| content | 评论正文；去除 HTML 标签和首尾空白后 1–500 字符 | 很有趣 |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/v3/fish-games/1770000000000/comments' \
  --header 'Authorization: Bearer TOKEN' --header 'Idempotency-Key: game-comment-1' \
  --header 'Content-Type: application/json' --data '{"content":"很有趣"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 已创建的评论 |  |
| - id / gameId | 评论 ID / 鱼游 ID |  |
| - content / contentAvailable | 评论文本 / 当前是否可展示 |  |
| - author | 公开作者资料 | {} |
| -- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 |  |
| - createdAt | 创建时间，毫秒时间戳 | 整数 |

> 同键重试返回原评论，不会重复发布；同键提交不同正文返回 HTTP 409。目标不存在或尚未公开返回 HTTP 404；非法内容返回 HTTP 422。

#### API v3 本人大事记投稿

##### 提交大事记

`POST /api/v3/milestones`

提交大事记并等待审核，需要 content.write。正文使用 Markdown，渲染为清洗后的 HTML 保存。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次投稿重试保持不变 | milestone-submit-001 |
| title | 必填，去除首尾空白，最多 255 字符 | 社区活动 |
| date | 必填，YYYY-MM-DD，有效日历日期 | 2026-10-17 |
| endDate | 可选，空字符串表示无结束日期，不得早于 date | 2026-10-18 |
| content | 必填，Markdown，最多 102400 字符，渲染后也需在容量内 | **活动详情** |
| mediaURL | 可选，媒体地址，最多 1024 字符 | https://example.com/event.png |
| mediaType | image / video；提供 mediaURL 时必填 | image |
| mediaCaption | 可选，媒体标题，最多 255 字符 | 合影 |
| link | 可选，相关链接，最多 1024 字符 | https://fishpi.cn/ |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/milestones' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: milestone-submit-001' \
  --header 'Content-Type: application/json' \
  --data '{"title":"社区活动","date":"2026-10-17","content":"**活动详情**","mediaURL":"https://example.com/event.png","mediaType":"image"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 投稿回执 | `{...}` |
| - id | 投稿 ID | 20261017001 |
| - status | 初始为 pending，等待审核 | pending |
| - createdAt / updatedAt | 创建 / 更新时间，毫秒 | 1792195200000 |

> 同键重试返回原回执，不重复投稿；同键更改内容返回 HTTP 409。地址支持 HTTP/HTTPS 或站内路径。可通过本人投稿接口查询审核状态；审核通过前不会进入公开时间线。

##### 查询本人投稿列表

`GET /api/v3/me/milestones`

分页查询当前账号提交的大事记，包含待审核、已通过及已拒绝记录，需要 content.read。按投稿时间倒序排列。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| status | all / pending / approved / rejected，默认 all | pending |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/milestones?status=pending&p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 投稿列表 | `{...}` |
| - list | 本人投稿数组 | `[...]` |
| -- id / title | 投稿 ID / 标题原文 | 20261017001 / 社区活动 |
| -- date / endDate | 事件开始 / 结束日期，结束日期可为空 | 2026-10-16 / 空字符串 |
| -- content | 保存后的正文；v3 投稿为已渲染的 HTML，历史记录也可能是纯文本 | `<p>活动详情</p>` |
| -- media | 媒体信息 | `{...}` |
| --- url / type / caption | 媒体地址 / image 或 video / 标题 | https://example.com/a.png / image / 合影 |
| -- link | 相关链接，可为空 | https://fishpi.cn/ |
| -- status | pending 待审核 / approved 已通过 / rejected 已拒绝 | pending |
| -- createdAt / updatedAt | 投稿创建 / 更新时间，毫秒 | 1792195200000 |
| - pagination | p / size / total / pageCount | `{...}` |

> 只返回当前账号投稿；没有记录或超出总页数时 list 为空。公开时间线仍仅展示已通过的大事记。

##### 查询本人投稿详情

`GET /api/v3/me/milestones/{milestoneId}`

读取本人指定投稿及当前状态，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| milestoneId | 路径参数，投稿 ID | 20261017001 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/milestones/20261017001' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 投稿对象，字段同列表中的单项 | `{...}` |

> 不存在或不属于当前账号的记录均返回 HTTP 404。

#### API v3 关注、收藏与订阅

##### 本人的关注用户列表

`GET /api/v3/me/follows/users`

读取当前账号的关注用户列表，需要 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/me/follows/users?p=1&size=20' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 用户公开资料：id、userName、userNickname、userAvatarURL | [] |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 添加关注用户

`PUT /api/v3/me/follows/users/{targetId}`

添加当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/me/follows/users/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | true |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 目标不存在或不可访问时返回 HTTP 404；添加收藏、订阅还需账号具备相应功能权限。

##### 取消关注用户

`DELETE /api/v3/me/follows/users/{targetId}`

取消当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/me/follows/users/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | false |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 可以清理已删除或当前不可访问目标的关系。关系不存在时成功返回 `changed=false`。

##### 本人的关注标签列表

`GET /api/v3/me/follows/tags`

读取当前账号的关注标签列表，需要 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/me/follows/tags?p=1&size=20' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 标签公开资料，与标签列表一致 | [] |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 添加关注标签

`PUT /api/v3/me/follows/tags/{targetId}`

添加当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/me/follows/tags/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | true |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 目标不存在或不可访问时返回 HTTP 404；添加收藏、订阅还需账号具备相应功能权限。

##### 取消关注标签

`DELETE /api/v3/me/follows/tags/{targetId}`

取消当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/me/follows/tags/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | false |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 可以清理已删除或当前不可访问目标的关系。关系不存在时成功返回 `changed=false`。

##### 本人的收藏文章列表

`GET /api/v3/me/collections`

读取当前账号的收藏文章列表，需要 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/me/collections?p=1&size=20' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 文章摘要，与用户文章列表一致；另含 available | [] |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 按添加关系的先后倒序。每条记录的 `available` 为布尔值。可读取的文章返回摘要与 `available=true`（包括有权阅读的讨论帖）；当前不可阅读或已删除的目标仅返回 `id` 与 `available=false`，仍可取消该关系。

##### 添加收藏文章

`PUT /api/v3/me/collections/{targetId}`

添加当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/me/collections/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | true |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 目标不存在或不可访问时返回 HTTP 404；添加收藏、订阅还需账号具备相应功能权限。

> 成功响应可包含 `data.interaction`，表示当前收藏状态，包含 targetId 和 following。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 取消收藏文章

`DELETE /api/v3/me/collections/{targetId}`

取消当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/me/collections/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | false |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 可以清理已删除或当前不可访问目标的关系。关系不存在时成功返回 `changed=false`。

> 成功响应可包含 `data.interaction`，表示当前收藏状态，包含 targetId 和 following。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 本人的订阅文章列表

`GET /api/v3/me/subscriptions`

读取当前账号的订阅文章列表，需要 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/me/subscriptions?p=1&size=20' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 列表结果 |  |
| - list | 文章摘要，与用户文章列表一致；另含 available | [] |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 按添加关系的先后倒序。每条记录的 `available` 为布尔值。可读取的文章返回摘要与 `available=true`（包括有权阅读的讨论帖）；当前不可阅读或已删除的目标仅返回 `id` 与 `available=false`，仍可取消该关系。

##### 添加订阅文章

`PUT /api/v3/me/subscriptions/{targetId}`

添加当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request PUT 'https://fishpi.cn/api/v3/me/subscriptions/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | true |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 目标不存在或不可访问时返回 HTTP 404；添加收藏、订阅还需账号具备相应功能权限。

> 成功响应可包含 `data.interaction`，表示当前订阅状态，包含 targetId 和 following。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 取消订阅文章

`DELETE /api/v3/me/subscriptions/{targetId}`

取消当前账号与目标的关系，需要 `follows.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 幂等键，1–128 位字母、数字或 . _ : - | follow-example-1 |
| targetId | URL 参数，目标 ID | 1770000000000 |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/v3/me/subscriptions/1770000000000' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Idempotency-Key: follow-example-1' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 / 空字符串 |
| data | 操作结果 | `{...}` |
| - following | 本次操作要求的关系状态 | false |
| - changed | 本次首次执行是否改变关系 | true |

> 请求体可省略或为 `{}`。重复设置相同状态成功返回，`changed=false`。使用相同幂等键重试返回原操作结果，不代表当前状态；同一关系的添加与取消请使用不同键，否则返回 HTTP 409。

> 可以清理已删除或当前不可访问目标的关系。关系不存在时成功返回 `changed=false`。

#### v3 本人用户关注状态

##### 读取对指定用户的关注状态

`GET /api/v3/me/follows/users/{targetId}`

读取当前账号是否关注目标用户，需要 Bearer 访问令牌及 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| targetId | 路径参数，目标用户ID，1至19位正整数字符串 | 1770000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/follows/users/1770000000000' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人关注状态 | {} |
| - targetId | 目标用户ID | 1770000000000 |
| - following | 是否已关注 | true |

> 目标不存在或当前不可访问返回404，无效ID返回422。该接口只返回当前账号与指定目标的关系。设置或取消关注继续使用同路径已有PUT/DELETE及follows.write；写入重试回执不一定代表最新状态，可在成功后重新GET。

#### v3 本人标签关注、收藏与订阅状态

##### 读取标签关注状态

`GET /api/v3/me/follows/tags/{targetId}`

读取本人对指定标签的当前状态，需要 Bearer 访问令牌及 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| targetId | 路径参数，标签ID，1至19位正整数字符串 | 1770000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/follows/tags/1770000000000' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人关系状态 | {} |
| - targetId | 目标标签ID | 1770000000000 |
| - following | 是否已关注 | true |

> 目标不存在、失效或当前不可读返回404，无效ID返回422。设置或取消继续使用同路径PUT/DELETE及follows.write；写入重试回执不一定代表最新状态，可在成功后重新GET。

##### 读取文章收藏状态

`GET /api/v3/me/collections/{targetId}`

读取本人对指定文章的当前状态，需要 Bearer 访问令牌及 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| targetId | 路径参数，文章ID，1至19位正整数字符串 | 1770000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/collections/1770000000000' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人关系状态 | {} |
| - targetId | 目标文章ID | 1770000000000 |
| - following | 是否已收藏 | true |

> 目标不存在、失效或当前不可读返回404，无效ID返回422。设置或取消继续使用同路径PUT/DELETE及follows.write；写入重试回执不一定代表最新状态，可在成功后重新GET。

##### 读取文章订阅状态

`GET /api/v3/me/subscriptions/{targetId}`

读取本人对指定文章的当前状态，需要 Bearer 访问令牌及 `content.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| targetId | 路径参数，文章ID，1至19位正整数字符串 | 1770000000000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/subscriptions/1770000000000' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人关系状态 | {} |
| - targetId | 目标文章ID | 1770000000000 |
| - following | 是否已订阅 | true |

> 目标不存在、失效或当前不可读返回404，无效ID返回422。设置或取消继续使用同路径PUT/DELETE及follows.write；写入重试回执不一定代表最新状态，可在成功后重新GET。

#### API v3 个人资源

以下接口使用 Bearer 访问令牌读取当前账号的数据。无效或缺失令牌返回 HTTP 401，缺少所需权限返回 HTTP 403。

##### 读取个人设置

`GET /api/v3/me/settings`

读取个人资料、隐私开关和显示偏好。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 profile.read | Bearer TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 设置对象 |  |
| - profile | 包含 userNickname、userIntro、userURL | {} |
| - privacy | 各列表是否公开，true 表示公开 | {} |
| -- articles / comments / breezemoons / points | 文章 / 评论 / 清风明月 / 积分 |  |
| -- followers / followingUsers / followingTags / followingArticles | 粉丝 / 关注用户 / 关注标签 / 收藏文章 |  |
| - display | 显示偏好 | {} |
| -- commentViewMode / avatarViewMode | 评论 / 头像模式 |  |
| -- skin / mobileSkin | 桌面 / 移动皮肤 |  |

##### 读取签到状态

`GET /api/v3/me/checkin`

读取今日签到与活跃状态。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 activity.read | Bearer TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/checkin' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 签到状态 |  |
| - checkedIn | 今日是否已签到 | 布尔值 |
| - liveness | 当前活跃度百分比 | 12.5 |
| - date | 当前站点日期，yyyyMMdd | 20261215 |
| - points | 今日活跃分，已计入游戏贡献 | 111 |
| - maxPoints | 每日活跃分上限 | 888 |
| - gamePoints | 今日游园活跃分 | 15 |
| - gameLimit | 全部游戏共用的每日活跃分上限 | 60 |
| - threshold | 自动签到活跃度门槛 | 整数 |
| - streak | 连续签到天数 | 整数 |

> 此接口只读取状态，不执行签到。

##### 读取背包

`GET /api/v3/me/bag`

读取当前用户的背包物品数量。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 activity.read | Bearer TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/bag' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 背包数据 |  |
| - list | 物品列表 | [] |
| -- code / count | 物品编码 / 数量 |  |

##### 读取积分流水

`GET /api/v3/me/points`

分页读取当前用户的积分流水。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 activity.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/points' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 流水数据 |  |
| - list | 积分记录数组 | `[]` |
| -- time | 发生时间，毫秒时间戳 | 整数 |
| -- amount | 变动数量 | 整数 |
| -- operation | 收支符号（+ 或 -） | + |
| -- balance | 变动后的本人余额 | 整数 |
| -- type | 类型编码 | 整数 |
| -- displayType | 类型名称 | 字符串 |
| -- descriptionHtml | 记录说明 HTML | 字符串 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

##### 读取会员积分记录

`GET /api/v3/users/{userName}/points`

按用户的积分公开设置分页读取流水概要。关闭公开时，本人及管理员通过第一方网页登录仍可读取，其他查看者收到 HTTP 403，`code=point_history_private`。接口响应不可缓存。详细说明仍由本人积分流水接口返回。

| Key | 说明 | 示例 |
| --- | --- | --- |
| userName | 路径参数，用户名 | Alice |
| Authorization | 可选 Bearer 访问令牌，提供时需要 `profile.read` | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

```bash
curl 'https://fishpi.cn/api/v3/users/Alice/points?p=1&size=20'
```

| Key | 说明 |
| --- | --- |
| code / msg | 结果码 / 提示 |
| data.list | 流水概要数组 |
| -- time | 流水时间，毫秒时间戳 |
| -- type / displayType | 流水类型编号 / 展示名称 |
| -- amount / operation | 变动金额 / 记账方向（`+` 或 `-`） |
| -- balance | 目标用户交易后余额 |
| data.pagination | `{p,size,total,pageCount}` |

> 用户不存在或不可访问时返回 404。流水概要省略交易备注、交易对手和来源细节。

##### 读取草稿列表

`GET /api/v3/me/drafts`

分页读取当前用户的发帖草稿，按更新时间倒序。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/drafts' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 草稿列表数据 |  |
| - list | 草稿摘要数组 | [] |
| -- id / title / summary | 草稿 ID / 标题 / 文本摘要 |  |
| -- tags / type | 标签 / 文章类型 |  |
| -- columnId / columnTitle / chapterNo | 专栏 ID / 专栏标题 / 章节号 |  |
| -- scheduledAt | 定时发布时间，Unix 毫秒时间戳；未定时为 null | 整数或 null |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

> 列表不包含正文、思绪记录或打赏正文。`scheduledAt` 大于 0 表示已预约定时发布。

##### 读取草稿详情

`GET /api/v3/me/drafts/{draftId}`

读取当前用户的单个草稿。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| draftId | 草稿 ID | 20261016003 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/drafts/20261016003' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 草稿对象，包含列表摘要字段及以下字段 |  |
| - scheduledAt | 定时发布时间，Unix 毫秒时间戳；未定时为 null | 整数或 null |
| - content / thoughtContent | 编辑器正文 / 思绪记录，分别保留 |  |
| - rewardContent / rewardPoint | 打赏正文 / 打赏积分 |  |
| - qnaOfferPoint | 悬赏积分 | 整数 |
| - commentable / anonymous / notifyFollowers | 允许评论 / 匿名发表 / 通知关注者 |  |
| - showInList / statement | 列表展示选项 / 文章声明 |  |

> 草稿不存在或不属于当前账号时返回 HTTP 404。所有正文均为编辑器源内容，按文本处理。

##### 读取个人专栏

`GET /api/v3/me/columns`

分页读取当前用户的专栏，按手动顺序排列。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| p | 页码，默认 1，最大 42949672 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/columns' --header 'Authorization: Bearer TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 |  |
| data | 专栏列表数据 |  |
| - list | 专栏摘要数组 | `[]` |
| -- id | 专栏 ID | 字符串 |
| -- title | 标题 | 字符串 |
| -- coverURL | 封面地址 | 字符串 |
| -- order | 手动排序值 | 整数 |
| -- articleCount | 文章数量 | 整数 |
| -- createdAt | 创建时间，Unix 毫秒时间戳 | 整数 |
| -- updatedAt | 更新时间，Unix 毫秒时间戳 | 整数 |
| - pagination | 分页信息 | {} |
| -- p | 当前页码 | 整数 |
| -- size | 每页数量 | 整数 |
| -- total | 总条数 | 整数 |
| -- pageCount | 总页数 | 整数 |

#### API v3 个人设置

##### 读取本人 QQ

`GET /api/v3/me/settings/qq`

读取当前账号已保存的 QQ，仅第一方本人可用，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 profile.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/qq' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 当前设置 | `{...}` |
| - qq | 当前保存的 QQ 字符串；未设置为空 | 00123456 |

> 不在公开用户资料或现有第三方资料响应中返回此字段。读取保留当前已保存值；不符合新格式的历史值须修改或清除后才能重新保存。

##### 设置本人 QQ

`PUT /api/v3/me/settings/qq`

设置或清除当前账号的 QQ，仅第一方本人可用，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 settings.write | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次操作重试使用同一个键 | qq-20261025-001 |
| qq | 字符串；去首尾空白后为空则清除，否则仅接受1至12位英文数字，保留前导0 | 00123456 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/qq' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: qq-20261025-001' \
  --data '{"qq":"00123456"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 本次操作结果 | `{...}` |
| - qq | 本次保存的规范化字符串；清除后为空 | 00123456 |

> 不验证号码是否实际存在。格式错误返回422；同键同内容重试返回原结果，不覆盖后来保存的值，同键异内容返回409。第三方客户端即使持有相同 scope 也不能使用此资源。

##### 读取本人个人标签

`GET /api/v3/me/settings/tags`

读取当前账号已保存的个人标签，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 profile.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/tags' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 当前设置 | `{...}` |
| - tags | 已保存的标签字符串；未设置为空 | JavaScript,Elasticsearch |

> 读取保留当前已保存值；保存时采用下述严格规则，不会自动修改历史值。

##### 设置本人个人标签

`PUT /api/v3/me/settings/tags`

完整替换或清除当前账号的个人标签，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 settings.write | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次操作重试使用同一个键 | tags-20261025-001 |
| tags | 必填字符串，原始及规范化后均最多128个UTF-16字符；空字符串清除 | JS；ES、JavaScript |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/tags' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: tags-20261025-001' \
  --data '{"tags":"JS；ES、JavaScript"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 本次操作结果 | `{...}` |
| - tags | 规范化并去重后的标签字符串，英文逗号分隔；清除后为空 | JavaScript,Elasticsearch |

> 支持中英文逗号、顿号和中英文分号分隔，移除空白并沿现有标签别名及目录规范化，忽略大小写去重后最多4项。普通标签最多12个UTF-16字符；Elasticsearch、CoffeeScript、C#等现有白名单例外保留。仅接受汉字（U+4E00至U+9FA5）、英文字母、数字、下划线及`&#+-.`，不接受HTML或emoji；无效项不丢弃、超限不截断，整笔返回422。只有分隔符而无标签的非空输入也返回422。普通用户不能设置保留标签，内容须通过现有审核。
>
> 成功时个人设置与标签关联一起更新；清除个人标签不会删除全站标签或其他用户的关联。同键同内容重试返回原结果，不覆盖后来保存的值；同键异内容返回409。客户端应以响应中的规范化字符串为准。

##### 读取常用表情

`GET /api/v3/me/settings/emotions`

读取当前账号的常用表情别名，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/emotions' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - emotions | 有序的表情别名数组，未设置时返回默认列表 | `["smile","flushed","joy"]` |

##### 设置本人常用表情

`PUT /api/v3/me/settings/emotions`

完整替换常用表情及顺序。可选别名来自表情选项目录；空数组恢复默认常用表情。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | `Bearer` 访问令牌，需要 `settings.write` | `Bearer ACCESS_TOKEN` |
| Idempotency-Key | 本次操作的幂等键 | `emotions-selection-001` |
| emotions | 不重复的表情别名数组，顺序保留；仅接受选项目录中的别名；数量最多为目录有效项数 | `["sob","+1","smile"]` |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/me/settings/emotions' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: emotions-selection-001' \
  -H 'Content-Type: application/json' \
  -d '{"emotions":["sob","+1","smile"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 设置结果 | — |
| - emotions | 本次设置后的有效常用表情；空数组请求时返回默认列表 | `["sob","+1","smile"]` |

> 重复、空白、未知或目录外别名返回 422。相同幂等键与内容返回原操作结果，不覆盖之后的新设置。

##### 读取常用表情可选项

`GET /api/v3/me/settings/emotion-options`

获取表情选择器的分组别名和默认列表，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/emotion-options' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 表情可选项 | `{...}` |
| - groups | 按展示顺序排列的二维别名数组 | `[["smile","laughing"],["+1","-1"]]` |
| - defaults | 默认常用表情别名数组 | `["smile","flushed","joy"]` |

##### 读取本人图片表情分组

`GET /api/v3/me/settings/emoji-groups`

分页读取当前账号已有的图片表情分组，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/emoji-groups?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分组列表和分页 | `{...}` |
| - list | 按排序值和 ID 升序排列的分组 | `[]` |
| -- id | 分组 ID | 123456789 |
| -- name | 分组名称 | 常用 |
| -- sort | 排序值 | 0 |
| -- type | 分组类型：0 自定义，1 全部 | 0 |
| - pagination | 分页信息 | `{...}` |
| -- p / size / total / pageCount | 页码 / 每页数量 / 总数 / 页数 | 1 / 20 / 0 / 0 |

> 尚无分组时返回空列表。读取不会自动创建“全部”分组。

##### 读取本人分组图片表情

`GET /api/v3/me/settings/emoji-groups/{groupId}/emojis`

分页读取本人分组中可用的图片表情，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| groupId | 路径参数，本人分组 ID | 123456789 |
| p | 页码，默认 1 | 1 |
| size | 每页数量，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/emoji-groups/123456789/emojis?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 图片表情列表和分页 | `{...}` |
| - list | 按排序值和条目 ID 升序排列的表情 | `[]` |
| -- id | 分组条目 ID | 123456790 |
| -- emojiId | 图片表情 ID | 123456791 |
| -- name | 条目名称 | 小鱼 |
| -- sort | 排序值 | 0 |
| -- url | 可用的图片地址，地址不可用时为空字符串 | https://images.example/fish.png |
| - pagination | 分页信息 | `{...}` |
| -- p / size / total / pageCount | 页码 / 每页数量 / 总数 / 页数 | 1 / 20 / 0 / 0 |

> 不存在或不属于本人的分组返回 HTTP 404。已删除或无法关联到图片的条目不计入列表。

##### 读取 MBTI 设置

`GET /api/v3/me/settings/personality`

读取当前账号的 MBTI，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/personality' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - mbti | 已保存的标准 MBTI，可带 -A/-T；未设置或不可用时为空字符串 | INTJ-A |

##### 修改 MBTI 设置

`PUT /api/v3/me/settings/personality`

修改当前账号的 MBTI，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-mbti-001 |
| mbti | 必填字符串，16 种标准类型，可选 -A/-T；忽略大小写与首尾空白，空字符串清空 | intj-a |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/personality' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-mbti-001' \
  --header 'Content-Type: application/json' \
  --data '{"mbti":"intj-a"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次修改结果 | `{...}` |
| - mbti | 规范为大写的 MBTI，清空时为空字符串 | INTJ-A |

> 类型目录见下方可选项接口。无效类型、非字符串、额外后缀（如 INTJ-A-extra）返回 HTTP 422，保留原设置。同一幂等键对大小写与首尾空白规范化后的相同内容返回原结果，不覆盖后续修改；不同内容返回 HTTP 409。操作过于频繁时返回 HTTP 429。

##### 读取 MBTI 可选项

`GET /api/v3/me/settings/personality-options`

获取 MBTI 类型与后缀选项，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/personality-options' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 可选项 | `{...}` |
| - types | 16 种标准类型，字符串数组 | `["INTJ","INTP","ENTJ","ENTP","INFJ","INFP","ENFJ","ENFP","ISTJ","ISFJ","ESTJ","ESFJ","ISTP","ISFP","ESTP","ESFP"]` |
| - variants | 可选后缀，字符串数组 | `["A","T"]` |

> 不带后缀也是完整的 MBTI 类型，例如 INTJ；带后缀时用连字符连接，例如 INTJ-A。

##### 读取头像设置

`GET /api/v3/me/settings/avatar`

读取当前账号保存的头像地址，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/avatar' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - avatarURL | 保存的头像地址；没有可用地址时为空字符串 | https://images.example/avatar.png |

> 返回保存的地址，保留查询参数，不追加缩放或静态化参数。历史 HTTP 和站内相对地址仍可读取；客户端显示头像时应按 URL 处理。 公开资料及文章、评论作者头像同样保留合法地址中的完整查询参数，避免签名失效。

##### 修改头像设置

`PUT /api/v3/me/settings/avatar`

设置当前账号的头像地址，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-avatar-001 |
| avatarURL | 必填字符串，去除首尾空白后 1–255 个 UTF-16 单位；合法 HTTPS 地址，允许外部图片地址，禁止用户凭据 | https://images.example/avatar.png |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/avatar' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-avatar-001' \
  --header 'Content-Type: application/json' \
  --data '{"avatarURL":"https://images.example/avatar.png"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次修改结果 | `{...}` |
| - avatarURL | 本次保存的头像地址 | https://images.example/avatar.png |

> 可先使用上传票据上传图片，再提交公开图片 URL，也可直接使用外部 HTTPS 图片地址。接口只校验地址格式，不检查远程图片是否可访问；允许无扩展名和带查询参数的图片地址。不接受空字符串清空。重复请求返回原结果，不覆盖后来保存的新头像；同键不同内容返回 HTTP 409。旧页面的头像缩放、静态化及来源展示规则仍适用。

##### 个人卡片背景设置

`GET /api/v3/me/settings/card-background` 需要 `profile.read`。返回 `data.cardBg`，默认背景用空字符串表示。已在经典站设置的背景沿用原地址。

`PUT /api/v3/me/settings/card-background` 需要 `settings.write` 和 `Idempotency-Key`。JSON 请求体只接受必填字符串 `cardBg`。先通过上传票据取得图片地址，再提交该地址。非空地址须为合法 HTTPS URL，最多 2048 个 UTF-16 单位，禁止用户凭据，保留签名查询参数。提交 `{"cardBg":""}` 恢复默认。服务端仅校验地址，不会读取远端图片。

写入只更新经典站共用的背景字段。响应的 `data.cardBg` 是本次写入的回执，同键重试返回原回执，同键不同内容返回 HTTP 409。查询当前背景使用 GET。

##### 使用积分修改用户名

`PUT /api/v3/me/settings/user-name`

修改当前账号的用户名，每次收取当前改名费用（目前为1000积分），需要 activity.write 和 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-user-name-001 |
| userName | 必填字符串，1至64位英文字母、数字或连字符 `-`；不接受空白、下划线、保留名称或已使用名称 | new-fish |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/user-name' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-user-name-001' \
  --header 'Content-Type: application/json' \
  --data '{"userName":"new-fish"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次改名结果 | `{...}` |
| - userName | 本次保存的用户名 | new-fish |
| - paidPoints | 本次支付的积分 | 1000 |

> 名称还需通过内容校验。名称与扣费一起保存，余额不足或名称已被使用返回 HTTP 409，失败不改名、不扣费。当前名称及仅大小写不同的同名也视为已被使用。同键同请求重试返回原结果，不重复扣费，也不覆盖后来设置的用户名；同键不同请求返回 HTTP 409。遇到连接中断或结果暂未确认，请保留原幂等键与请求体重试。改名卡仍使用独立的改名卡接口。

##### 读取个人资料

`GET /api/v3/me/settings/profile`

读取当前账号的个人资料，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/profile' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - userNickname | 昵称，最多 20 字符，可为空 | 小鱼 |
| - userIntro | 简介，最多 255 字符，可为空并保留换行 | 喜欢摸鱼 |
| - userURL | HTTP/HTTPS 个人网址，最多 100 字符；空字符串清空 | https://example.com/ |

##### 修改个人资料

`PUT /api/v3/me/settings/profile`

仅修改本次提交的字段，未提交字段保留，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-profile-001 |
| userNickname | 昵称，最多 20 字符，可为空 | 小鱼 |
| userIntro | 简介，最多 255 字符，可为空并保留换行 | 喜欢摸鱼 |
| userURL | HTTP/HTTPS 个人网址，最多 100 字符；空字符串清空 | https://example.com/ |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/profile' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-profile-001' \
  --header 'Content-Type: application/json' \
  --data '{"userNickname":"小鱼"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的完整个人资料，字段同对应读取接口 | `{...}` |

> 昵称和简介的特殊字符可能占用更多保存长度，超出容量返回 HTTP 422。至少提交一个字段。同键重试返回原结果，同键更改内容返回 HTTP 409；重放旧请求不会覆盖之后的新设置。

##### 读取隐私开关

`GET /api/v3/me/settings/privacy`

读取当前账号的隐私开关，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/privacy' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - articles | 文章列表公开 | true |
| - comments | 评论列表公开 | true |
| - breezemoons | 清风明月列表公开 | true |
| - points | 积分记录公开 | true |
| - followers | 粉丝列表公开 | true |
| - followingUsers | 关注用户公开 | true |
| - followingTags | 关注标签公开 | true |
| - followingArticles | 文章收藏公开 | true |
| - watchingArticles | 文章订阅公开 | true |
| - online | 是否公开资料在线状态，不影响聊天室在线名单 | true |
| - userAgent | 设备信息公开 | true |
| - joinPointRank | 参加积分榜 | true |
| - joinUsedPointRank | 参加消费积分榜 | true |

##### 修改隐私开关

`PUT /api/v3/me/settings/privacy`

仅修改本次提交的字段，未提交字段保留，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-privacy-001 |
| articles | 文章列表公开 | true |
| comments | 评论列表公开 | true |
| breezemoons | 清风明月列表公开 | true |
| points | 积分记录公开 | true |
| followers | 粉丝列表公开 | true |
| followingUsers | 关注用户公开 | true |
| followingTags | 关注标签公开 | true |
| followingArticles | 文章收藏公开 | true |
| watchingArticles | 文章订阅公开 | true |
| online | 是否公开资料在线状态，不影响聊天室在线名单 | true |
| userAgent | 设备信息公开 | true |
| joinPointRank | 参加积分榜 | true |
| joinUsedPointRank | 参加消费积分榜 | true |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/privacy' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-privacy-001' \
  --header 'Content-Type: application/json' \
  --data '{"articles":false}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的完整隐私开关，字段同对应读取接口 | `{...}` |

> 至少提交一个字段。同键重试返回原结果，同键更改内容返回 HTTP 409；重放旧请求不会覆盖之后的新设置。

##### 读取显示设置

`GET /api/v3/me/settings/display`

读取当前账号的显示设置，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/display' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - commentViewMode | 评论模式，0 传统 / 1 实时 | 0 |
| - avatarViewMode | 头像模式，0 原图 / 1 静态 | 1 |
| - skin | PC 皮肤 ID，最多 32 字符，须为有效 PC 皮肤 | classic/pc |
| - mobileSkin | 移动皮肤 ID，最多 32 字符，须为有效移动皮肤 | classic/mobile |

##### 修改显示设置

`PUT /api/v3/me/settings/display`

仅修改本次提交的字段，未提交字段保留，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-display-001 |
| commentViewMode | 评论模式，0 传统 / 1 实时 | 0 |
| avatarViewMode | 头像模式，0 原图 / 1 静态 | 1 |
| skin | PC 皮肤 ID，最多 32 字符，须为有效 PC 皮肤 | classic/pc |
| mobileSkin | 移动皮肤 ID，最多 32 字符，须为有效移动皮肤 | classic/mobile |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/display' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-display-001' \
  --header 'Content-Type: application/json' \
  --data '{"commentViewMode":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的完整显示设置，字段同对应读取接口 | `{...}` |

> 至少提交一个字段。同键重试返回原结果，同键更改内容返回 HTTP 409；重放旧请求不会覆盖之后的新设置。

##### 可用皮肤目录

`GET /api/v3/me/settings/skins`

读取 PC 和移动端可选皮肤，供显示设置使用，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/skins' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 皮肤目录 | `{...}` |
| - list | 皮肤数组 | `[...]` |
| -- id | 写入 skin/mobileSkin 的皮肤 ID | classic/pc |
| -- device | pc / mobile | pc |
| -- name / description | 名称 / 描述 | 经典主题 / 经典布局 |
| -- previewURL | 预览图地址，可为空 | /images/preview.png |
| -- order | 展示排序值 | 0 |

> 皮肤必须与设备匹配。原 `GET /api/v3/me/settings` 汇总接口保持原字段不变；上述子接口提供完整隐私开关和文本资料。升级后请重新登录获取 settings.write 权限。

##### 读取功能设置

`GET /api/v3/me/settings/functions`

读取当前账号的功能设置，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/functions' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - listPageSize | 文章列表每页条数，10–96 | 20 |
| - listViewMode | 列表显示，0 标题 / 1 标题与摘要 | 1 |
| - notifications | 通知提示开关 | true |
| - subscriptionEmail | 订阅邮件开关 | false |
| - keyboardShortcuts | 键盘快捷键开关 | true |
| - autoSubscribeOnReply | 回复后自动订阅文章 | true |
| - externalLinkConfirmation | 站外链接跳转确认开关 | true |
| - chatImageBlur | 聊天室图片自动模糊开关 | true |
| - indexRedirectURL | 首页跳转地址，最多 255 字符；空字符串清空，仅可设置当前站点及部署路径内的绝对地址 | https://fishpi.cn/recent |

##### 修改功能设置

`PUT /api/v3/me/settings/functions`

仅修改提交字段，未提交字段保留，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-functions-001 |
| listPageSize | 文章列表每页条数，10–96 | 20 |
| listViewMode | 列表显示，0 标题 / 1 标题与摘要 | 1 |
| notifications | 通知提示开关 | true |
| subscriptionEmail | 订阅邮件开关 | false |
| keyboardShortcuts | 键盘快捷键开关 | true |
| autoSubscribeOnReply | 回复后自动订阅文章 | true |
| externalLinkConfirmation | 站外链接跳转确认开关 | true |
| chatImageBlur | 聊天室图片自动模糊开关 | true |
| indexRedirectURL | 首页跳转地址，最多 255 字符；空字符串清空，仅可设置当前站点及部署路径内的绝对地址 | https://fishpi.cn/recent |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/functions' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-functions-001' \
  --header 'Content-Type: application/json' \
  --data '{"listPageSize":20,"notifications":true}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的完整功能设置，字段同对应读取接口 | `{...}` |

> 至少提交一个字段。无效枚举、错误类型或超出范围返回 HTTP 422；同键重试返回原结果，同键更换内容返回 HTTP 409。布尔开关必须使用 true/false。

> 用户站登录后进入不带筛选或定位信息的首页时，按首页跳转设置前往已支持的站内页面。空值保持默认首页；目标未支持或设置读取失败时保留首页并提示。

##### 读取位置公开设置

`GET /api/v3/me/settings/location`

读取当前账号的位置公开设置，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/location' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - publicLocation | 是否公开位置；不提供城市或 IP 修改 | false |

##### 修改位置公开设置

`PUT /api/v3/me/settings/location`

仅修改提交字段，未提交字段保留，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-location-001 |
| publicLocation | 是否公开位置；不提供城市或 IP 修改 | false |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/location' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-location-001' \
  --header 'Content-Type: application/json' \
  --data '{"publicLocation":false}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的完整位置公开设置，字段同对应读取接口 | `{...}` |

> 至少提交一个字段。无效枚举、错误类型或超出范围返回 HTTP 422；同键重试返回原结果，同键更换内容返回 HTTP 409。布尔开关必须使用 true/false。

##### 读取语言和时区

`GET /api/v3/me/settings/locale`

读取当前账号的语言和时区，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/locale' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 当前设置 | `{...}` |
| - language | 语言代码，取自可选项目录 | zh_CN |
| - timezone | 时区 ID，取自可选项目录 | Asia/Shanghai |

##### 修改语言和时区

`PUT /api/v3/me/settings/locale`

仅修改提交字段，未提交字段保留，需要 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次修改重试保持不变 | settings-locale-001 |
| language | 语言代码，取自可选项目录 | zh_CN |
| timezone | 时区 ID，取自可选项目录 | Asia/Shanghai |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/settings/locale' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: settings-locale-001' \
  --header 'Content-Type: application/json' \
  --data '{"language":"zh_CN","timezone":"Asia/Shanghai"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改后的完整语言和时区，字段同对应读取接口 | `{...}` |

> 至少提交一个字段。无效枚举、错误类型或超出范围返回 HTTP 422；同键重试返回原结果，同键更换内容返回 HTTP 409。布尔开关必须使用 true/false。

##### 语言和时区可选项

`GET /api/v3/me/settings/locale-options`

读取站点支持的语言及服务器可用时区，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/settings/locale-options' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 可选项 | `{...}` |
| - languages | 语言代码数组 | ["en_US","zh_CN"] |
| - timezones | 时区数组 | `[...]` |
| -- id / name | 时区 ID / 显示名称 | Asia/Shanghai / 中国标准时间 |

> 修改位置公开设置不会更改账号记录的位置。首页跳转地址必须与当前站点协议、主机和端口一致；指向站点首页的地址归一为空字符串。旧功能设置入口同样只接受当前站点及部署路径内的首页跳转地址；中文路径、锚点和正常编码文件名保持可用。

#### API v3 本人匿名内容

##### 读取本人匿名文章列表

`GET /api/v3/me/anonymous-articles`

分页读取当前账号的匿名文章概要，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/anonymous-articles?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 本人匿名文章概要，按创建时间、ID 降序 | `[]` |
| -- id | 文章 ID | 1700000000001 |
| -- title | 纯文本标题 | 我的文章 |
| -- type | 文章类型，取值同文章接口 | 0 |
| -- createdAt | 创建时间，毫秒时间戳 | 1700000000000 |
| -- updatedAt | 更新时间，毫秒时间戳 | 1700000000000 |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

> 仅包含当前账号的有效匿名文章；文章正文请使用文章详情接口读取。

##### 读取本人匿名评论列表

`GET /api/v3/me/anonymous-comments`

分页读取当前账号在当前可读文章中的匿名评论概要，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/anonymous-comments?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 本人匿名评论概要，按创建时间、ID 降序 | `[]` |
| -- id | 评论 ID | 1700000000002 |
| -- articleId | 所属文章 ID | 1700000000001 |
| -- articleTitle | 所属文章纯文本标题 | 文章标题 |
| -- createdAt | 评论创建时间，毫秒时间戳 | 1700000000000 |
| -- visibility | 0 普通，1 私密 | 0 |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

> 讨论帖按当前阅读权限筛选。已删除或当前无权阅读的目标不列出；评论正文请使用评论详情接口读取。暂时无法完成查询时返回 HTTP 503。

#### API v3 本人内容导出

##### 创建本人内容导出

`POST /api/v3/me/exports/posts`

导出仍在主表中的全部本人文章和评论，包括匿名、讨论、私密、隐藏、锁定及无效状态，以及本人文章的付费区原文。仅第一方客户端可用，需要 settings.write、profile.read；每次收取100积分，文件就绪后扣费。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次导出重试保持不变 | posts-export-001 |
| currentPassword | 当前密码的32位小写MD5摘要 | PASSWORD_MD5 |
| currentTotp | 已启用两步验证时必填，当前6位验证码 | VERIFICATION_CODE |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/exports/posts' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: posts-export-001' \
  --header 'Content-Type: application/json' \
  --data '{"currentPassword":"PASSWORD_MD5","currentTotp":"VERIFICATION_CODE"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 导出结果 | `{...}` |
| - jobId | 导出任务ID | 1782119519493 |
| - status | 文件状态，ready表示可下载；同键重试过期任务时为expired | ready |
| - paidPoints | 此任务支付的积分，不重复收费 | 100 |
| - createdAt | 文件就绪时间，毫秒时间戳 | 1782119519493 |
| - capturedAt | 本次内容快照时间，毫秒时间戳 | 1782119519000 |
| - expiresAt | 下载期限，文件就绪后24小时 | 1782205919493 |
| - articleCount | 本人文章数 | 10 |
| - commentCount | 本人评论数 | 50 |
| - byteLength | ZIP字节数 | 10240 |
| - sha256 | ZIP的SHA-256摘要 | 64位小写十六进制字符串 |

> 文章与评论来自同一次完整内容快照；文件就绪后仅扣费一次。
>
> ZIP内包含UTF-8 manifest.json，以及按固定ID命名的 articles/{id}.md、articles/{id}.reward.md、comments/{id}.md。清单包含当前原文和状态、匿名标记、真实时间；不包含他人正文、他人文章标题、账号联系方式、IP或凭据。已物理删除的内容无法恢复，历次编辑版本不在此包中。
>
> 同键重试恢复同一任务，不再次扣费；每次仍需有效的当前密码和已有两步验证。文件过期后不会用原键重新生成或收费，expired响应仅保留jobId、status、paidPoints；重新导出请使用新键。余额不足返回409，失败不扣费；内容规模超过当前处理能力时返回503，不以部分导出替代完整结果。遇响应丢失请保留原键重试。

##### 读取本人导出状态

`GET /api/v3/me/exports/posts/{jobId}`

读取本人的导出任务，需要第一方客户端的 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| jobId | 路径参数，导出任务ID | 1782119519493 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/exports/posts/1782119519493' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 与创建成功时相同的ready任务信息 | `{...}` |

> 文件可下载时间为就绪后24小时。任务过期返回410，已清理或任务不存在返回404；不能读取他人的任务。

##### 下载本人导出文件

`GET /api/v3/me/exports/posts/{jobId}/download`

下载本人未过期的ZIP，需要第一方客户端的 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| jobId | 路径参数，导出任务ID | 1782119519493 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/exports/posts/1782119519493/download' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --output posts.zip
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Content-Type | 成功时为ZIP二进制，不套JSON信封 | application/zip |
| Content-Disposition | 下载文件名 | attachment; filename="posts-1782119519493.zip" |
| 响应体 | 可校验SHA-256的完整ZIP字节 | 二进制 |

> 每次下载均需本人当前有效授权，不返回公开下载地址。授权失效、任务不存在/过期或文件不可用时返回JSON错误，请客户端先确认HTTP状态和Content-Type再保存文件。

#### API v3 举报

##### 举报分类

`GET /api/v3/report/options`

获取可用举报目标和理由。需要Bearer Token（content.read）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/report/options' -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.targets | 举报目标数组 | [] |
| - targetType | 0文章、1评论、2用户、3聊天室消息、4复读内容 | 0 |
| - label | 目标名称 | 文章 |
| - reasons | 当前目标可用理由。聊天室消息支持垃圾广告、低俗色情、违法违规、涉嫌侵权、人身攻击、其他 | [] |
| -- reason | 理由编号 | 49 |
| -- label | 理由名称 | 其他 |

##### 提交举报

`POST /api/v3/reports`

举报当前可读的有效他人目标。需要Bearer Token（content.write）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer Token | Bearer ACCESS_TOKEN |
| Idempotency-Key | 本次请求幂等键 | report-001 |
| targetType | 0文章、1评论、2用户、3聊天室消息、4复读内容 | 0 |
| targetId | 目标ID字符串 | 1636516552191 |
| reason | 分类接口返回的理由编号 | 49 |
| memo | 可选纯文本备注，去HTML并去首尾空白，最多10240字符；格式或存储长度约束不满足时422 | 需要核实 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/reports' -X POST -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: report-001' -H 'Content-Type: application/json' --data '{"targetType":0,"targetId":"1636516552191","reason":49,"memo":"需要核实"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 举报ID | 1761000000000 |

> 不支持自举报；聊天室消息按消息ID举报，理由仅49。同一目标已有本人未处理举报时返回原ID；处理后可使用新幂等键再次举报。相同幂等键和请求内容始终返回原举报ID，不创建新举报；同键不同内容返回409。

#### API v3 复读机

##### 复读机列表

`GET /api/v3/repeater/items`

读取按点赞数、创建时间排列的复读机内容。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 可选请求头，Bearer accessToken，需要content.read | Bearer YOUR_ACCESS_TOKEN |
| type | 可选，joke段子、kfc疯狂星期四、fish鱼类科普；省略查询全部类型 | joke |
| size | 返回条数，默认12，最大50 | 12 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/repeater/items?type=joke&size=12' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 列表数据 | `{...}` |
| - items | 内容数组；没有内容时为空 | `[]` |
| -- id | 内容ID | 123 |
| -- type | 内容类型，joke/kfc/fish | joke |
| -- content | 纯文本正文 | 今日笑话 |
| -- likeCount | 点赞数 | 12 |
| -- createdTime | 创建时间，毫秒时间戳 | 1792584000000 |
| -- liked | 当前用户是否点赞；未提供Bearer时为false | false |
| -- author | 作者公开资料；无可展示作者时为null | `{"id":"123","name":"Alice"}` |
| --- id | 作者公开ID | 123 |
| --- name | 作者名称，纯文本 | Alice |

> 返回排序最靠前的指定条数，不提供全量分页。内容和作者名称应按纯文本显示。非法类型或条数返回422；内容资料异常或暂不可读返回503。apiKey不会为本接口提供个人点赞状态。

##### 随机下一条复读机内容

`GET /api/v3/repeater/next`

从对应类型的全部有效内容中排除指定内容，再随机返回一条。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 可选请求头，Bearer accessToken，需要content.read | Bearer YOUR_ACCESS_TOKEN |
| type | 可选，joke/kfc/fish；省略查询全部类型 | joke |
| excludeId | 可选，排除的内容ID，1–32位数字 | 123 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/repeater/next?type=joke&excludeId=123' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 随机结果 | `{...}` |
| - item | 与复读机列表单项字段相同；没有候选时为null | `{"id":"124","type":"joke","content":"今日笑话","likeCount":0,"createdTime":1792584000000,"liked":false,"author":null}` |

> 候选不再限于热门前50条。没有候选时返回item:null；未传excludeId时允许返回当前已显示的内容。非法类型或ID返回422，内容资料异常或暂不可读返回503。

##### 投稿复读内容

`POST /api/v3/repeater/items`

提交纯文本复读内容，审核通过后发布。需要 Bearer Access Token（content.write），并提供 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer访问令牌 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 本次操作幂等键，请求头 | repeater-post-001 |
| type | joke、kfc 或 fish，首尾空白会移除 | joke |
| content | 清理HTML后2至500个UTF-16单位，保留换行与内部空白 | 今天也要开心摸鱼 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/repeater/items' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: repeater-post-001' \
  -H 'Content-Type: application/json' \
  -d '{"type":"joke","content":"今天也要开心摸鱼"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 投稿结果 | 对象 |
| - id | 内容ID | 1790000000000 |
| - type | 类型 | joke |
| - createdTime | 创建时间，毫秒 | 1790000000000 |

> 同一键与相同规范化内容重试返回原结果；同一键提交不同内容返回409。新投稿审核未通过返回422，审核暂不可用返回503。已成功投稿的回执仍可回放。

##### 设置复读内容点赞

`PUT /api/v3/repeater/items/{itemId}/like`

`DELETE /api/v3/repeater/items/{itemId}/like`

PUT设置点赞，DELETE取消点赞。需要 Bearer Access Token（content.write），并提供 Idempotency-Key。请求无需正文。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer访问令牌 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 本次操作幂等键，请求头 | repeater-like-001 |
| itemId | 路径参数，内容ID | 1790000000000 |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/repeater/items/1790000000000/like' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: repeater-like-001'
```

取消点赞请求示例：

```bash
curl -X DELETE 'https://fishpi.cn/api/v3/repeater/items/1790000000000/like' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: repeater-unlike-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 设置结果 | 对象 |
| - id | 内容ID | 1790000000000 |
| - liked | 本次结果 | true |
| - likeCount | 点赞数 | 12 |

> 重复设置相同状态不会重复点赞或减计数。同键重试返回原结果，不覆盖后来完成的设置。

#### API v3 鱼游投稿与编辑

##### 投稿鱼游

`POST /api/v3/fish-games`

提交鱼游并进入待审，需要content.write。授权网址按[第三方接入说明](https://fishpi.cn/article/1782119519493)检查参数和同站回调；管理员审核通过后才公开。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer访问令牌，请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 本次申请唯一键，重试沿用 | fish-game-submit-001 |
| name | 名称，清洗后1至80字符 | 示例游戏 |
| description | 描述，清洗后1至1000字符 | 游戏说明 |
| url | HTTPS游戏地址，最多512字符 | https://game.example/play |
| iconUrl | HTTPS图标地址，最多512字符 | https://game.example/icon.png |
| oauthLoginUrl | 旧OpenID授权地址，最多4096字符 | https://fishpi.cn/openid/login?... |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/fish-games' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: fish-game-submit-001' \
  -H 'Content-Type: application/json' \
  --data '{"name":"示例游戏","description":"游戏说明","url":"https://game.example/play","iconUrl":"https://game.example/icon.png","oauthLoginUrl":"https://fishpi.cn/openid/login?openid.ns=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0&openid.mode=checkid_setup&openid.identity=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.claimed_id=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.return_to=https%3A%2F%2Fgame.example%2Fcallback&openid.realm=https%3A%2F%2Fgame.example&fishpi.scope=profile.read"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次申请结果 | object |
| - id | 鱼游ID | 1760000000000 |
| - status | 本次申请时状态；0待审、1已审核 | 0 |
| - editPending | 本次是否提交编辑申请 | false |

> 授权地址只允许接入说明列出的参数。return_to和realm各最多2048字符，均使用与游戏相同的HTTPS站点和有效端口；realm为return_to的前缀。拒绝重复参数、用户凭据、片段和相似域名。scope仅支持该说明中的五种权限，省略或为空按profile.read；本接口只检查地址结构，不代表已验证站点归属或实际完成授权。
>
> 当前网址或其他待审编辑已占用该网址返回409。同键同请求恢复原申请，不重复创建；同键不同内容409。响应记录申请时状态，后续审核状态请通过鱼游查询读取。

##### 申请编辑本人鱼游

`PUT /api/v3/fish-games/{gameId}`

对本人已审核鱼游提交完整编辑申请，需要content.write。请求头和五个必填内容字段与投稿相同；每次使用新的幂等键。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| gameId | 路径参数，本人已审核鱼游ID | 1760000000000 |
| Authorization | Bearer访问令牌，请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 本次编辑唯一键 | fish-game-edit-001 |
| name | 修改后名称，最多80字符 | 新名称 |
| description | 修改后描述，最多1000字符 | 新说明 |
| url | 修改后HTTPS游戏地址，最多512字符 | https://game.example/new |
| iconUrl | 修改后HTTPS图标地址，最多512字符 | https://game.example/icon.png |
| oauthLoginUrl | 对应游戏同站回调的授权地址，最多4096字符 | https://fishpi.cn/openid/login?... |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/fish-games/1760000000000' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: fish-game-edit-001' \
  -H 'Content-Type: application/json' \
  --data '{"name":"新名称","description":"新说明","url":"https://game.example/new","iconUrl":"https://game.example/icon.png","oauthLoginUrl":"https://fishpi.cn/openid/login?openid.ns=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0&openid.mode=checkid_setup&openid.identity=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.claimed_id=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.return_to=https%3A%2F%2Fgame.example%2Fcallback&openid.realm=https%3A%2F%2Fgame.example&fishpi.scope=profile.read"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次编辑申请 | object |
| - id | 鱼游ID | 1760000000000 |
| - status | 已审核作品状态 | 1 |
| - editPending | 已提交待审核编辑 | true |

> 申请期间公开内容保持原样；批准后才生效，拒绝后保留原公开内容。非本人或不存在返回404；未审核作品或已有待审核编辑返回409。

#### API v3 排行榜

> 成功响应可包含 `data.interaction`，表示当前订阅状态，包含 targetId 和 following。已不可查看时为 null，旧服务或状态补查失败时可能省略该字段。

##### 获取排行榜

`GET /api/v3/rankings/{type}`

返回站点现有榜单的公开排名，按榜单快照分页。可携带 Bearer 访问令牌（`content.read`）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| type | URL 参数；links、balance、consumption、checkin、online、adr、mofish、smallmofish、lifeRestart、evolve、emoji、xiaoice、invite、donate、perfect、pets、articleViews | balance |
| subType | evolve 支持 achievement（默认）、know、reset、days；xiaoice 支持 0（默认）、1、2、3；其他榜单省略 | achievement |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50；donate 榜实际最多返回前 10 名 | 20 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/v3/rankings/evolve?subType=achievement&p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示信息 | 0 / 空字符串 |
| data | 榜单结果 | `{...}` |
| - type / subType | 榜单类型 / 子榜单；无子榜单为空字符串 | evolve / achievement |
| - list | 排名记录 | `[...]` |
| -- rank | 当前榜单中的名次，从 1 开始，跨页连续 | 1 |
| -- score | 当前排序指标的数值 | 100 |
| -- metrics | 该榜单的公开指标，见下表 | `{...}` |
| -- user | 用户榜单的公开资料 | `{...}` |
| --- id / userName / userNickname / userAvatarURL | 用户 ID / 用户名 / 昵称 / 头像 | 123 / user / 昵称 / URL |
| -- pet | 仅 pets 返回，含 id、name、speciesId、level、experience | `{...}` |
| -- link | links 榜单的链接资料，此类记录没有 user | `{...}` |
| --- id / title / url | 链接 ID / 标题 / 链接地址 | 123 / 标题 / URL |
| - summary | 仅 donate 返回前 10 名捐助者的汇总 | `{...}` |
| -- amount / supportedDays | 前 10 名捐助者的捐助金额 / 支持运营天数 | 100 / 20 |
| - pagination | 分页信息 | `{...}` |
| -- p / size / total / pageCount | 页码 / 每页数量 / 当前榜单总条数 / 总页数 | 1 / 20 / 64 / 4 |

| type | score 对应指标 | metrics 字段 |
| --- | --- | --- |
| links | 点击次数 | clickCount |
| balance / consumption | 积分余额 / 累计消费积分 | points |
| checkin | 今日连续签到天数 | streak |
| online | 累计在线分钟 | minutes |
| adr / mofish / smallmofish / emoji | 游戏得分 | points |
| lifeRestart | 重开次数 | times、achievement（成就数量） |
| evolve | subType 选中的历史最高指标 | achievement、know、reset、days、currentKnow、currentDays |
| xiaoice | 0 经验 / 1 死亡次数 / 2 历练次数 / 3 吐纳次数 | 对应 exp / dieTimes / allExTimes / allBsTimes；0 另有 ancestry、gongfa |
| articleViews | 作者公开署名帖的累计浏览量 | views、articleCount（计入榜单的帖子数） |
| invite | 邀请次数 | count |
| donate | 赞助金额 | amount、count（赞助次数） |
| perfect | 优选文章数量 | count |
| pets | 宠物等级 | level、experience |

> 这是现有有限榜单的分页，`total` 表示本次可展示的榜单条数，不代表全站用户数量。donate 榜最多返回前 10 名，`summary` 也按这 10 名汇总，与旧版捐助榜人数上限一致；其余捐助金额、捐助次数字段保持现有 V3 响应。Evolve 与人生重开沿用现有最近 100 份游戏记录的排名范围。未知类型或子榜单返回 HTTP 422；小冰榜上游暂不可用时返回 HTTP 503，可稍后重试。

##### 查看宠物资料

`GET /api/v3/pets/{petId}/profile`

宠物榜只统计有效账号当前领养的宠物，沿用总榜条数上限。等级降序，同级经验降序，同经验按宠物 ID 升序。可使用榜单返回的 `pet.id` 查询公开资料，无需登录；可选 Bearer 需要 `content.read`。

`data` 返回 `id`、`name`、`speciesId`、`level`、`experience` 和与榜单相同的 `user` 摘要。另返回 `learning`（学习技能）和 `career`（职业熟练度），每项包含目录的 `id`、`name` 及当前 `level`。重新领养后旧宠物 ID 仍可读取，返回归档时的等级、经验和旧宠物的学习及职业等级，附加 `archived: true`。停用账号的宠物返回 404。

###### 从聊天室查看宠物资料

`GET /api/v3/chat/messages/{messageId}/pet`

需要 `content.read`。返回可见消息的宠物资料与发送人摘要 `user`，活动状态 `state` 取自发言时。宠物仍由同一主人领养时，返回当前等级、经验、`learning` 和 `career`；已归档宠物附加 `archived: true`，学习与职业等级仍按旧宠物 ID 读取。没有宠物 ID 的旧快照通过主人、品种及领养与归档时间核对。无法匹配的历史宠物仍显示发言时的资料，省略成长等级。消息已撤回、不可见或无宠物快照时返回 404。

### 积分与权益

#### API v3 开放平台订单结算

仅供已登记的结算服务调用。第三方应用通过 Credit 创建订单、查询和退款。每个请求都须签名。签名输入按顺序为大写请求方法、以 `/` 开头的完整路径、秒级时间戳和原始请求体，字段间使用换行符。GET 请求体为空。使用双方配置的独立密钥解码后的字节计算 HMAC-SHA256，结果为小写十六进制。

付款、退款和查单均返回同一份订单回执。网络中断后请按原单号查单。暂时查不到订单不能当作付款失败。

##### 结算订单

`POST /api/v3/settlement/pay`

仅限结算服务。扣款和入账同时完成。同一订单号重复提交相同内容返回已有结果。更改金额或交易双方会被拒绝。付款余额不足返回 `failed`，补足后须重新下单。

请求字段如下

| Key | 说明 | 示例 |
| --- | --- | --- |
| X-Credit-Timestamp | 必填请求头，秒级时间戳 | TIMESTAMP |
| X-Credit-Signature | 必填请求头，服务签名 | SIGNATURE |
| orderId | 必填，全局唯一的平台订单号，小写 UUID | b1489270-4bce-464a-917f-6fc398f3d805 |
| appId | 必填，应用编号，1 到 64 位字母、数字、点、连字符或下划线 | example-app |
| appName | 必填，下单时的应用名，最多 40 字 | 示例商店 |
| payerId | 必填，付款人的鱼排用户编号，十进制字符串 | 890003 |
| payeeId | 必填，收款人的鱼排用户编号，不能与付款人相同 | 890001 |
| amount | 必填，订单积分，1 到 1000000 的整数 | 100 |
| payeeAmount | 必填，收款方实收积分，0 到订单金额的整数 | 98 |

请求示例

```bash
curl -X POST 'https://fishpi.cn/api/v3/settlement/pay' -H 'X-Credit-Timestamp: TIMESTAMP' -H 'X-Credit-Signature: SIGNATURE' -H 'Content-Type: application/json' --data-binary '{"orderId":"b1489270-4bce-464a-917f-6fc398f3d805","appId":"example-app","appName":"示例商店","payerId":"890003","payeeId":"890001","amount":100,"payeeAmount":98}'
```

响应字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 请求成功 | 0 |
| msg | 状态说明 | 空字符串 |
| data | 结算回执，未发生的流水编号为空字符串 | 对象 |
| - orderId | 全局唯一的平台订单号，小写 UUID | b1489270-4bce-464a-917f-6fc398f3d805 |
| - appId | 应用编号，1 到 64 位字母、数字、点、连字符或下划线 | example-app |
| - appName | 下单时的应用名，最多 40 字 | 示例商店 |
| - payerId | 付款人的鱼排用户编号，十进制字符串 | 890003 |
| - payeeId | 收款人的鱼排用户编号，不能与付款人相同 | 890001 |
| - amount | 订单积分，1 到 1000000 的整数 | 100 |
| - payeeAmount | 收款方实收积分，0 到订单金额的整数 | 98 |
| - status | 支付完成 paid、已退款 refunded 或扣款失败 failed | paid |
| - paymentDebitId | 付款扣款流水编号 | 10001 |
| - paymentCreditId | 收款入账流水编号 | 10002 |
| - refundDebitId | 退款扣回流水编号 | 空字符串 |
| - refundCreditId | 原路退回流水编号 | 空字符串 |
| - reason | 仅余额不足时出现 | insufficient_points |

##### 按原单退款

`POST /api/v3/settlement/refund`

仅限结算服务。仅允许按原单全额退回一次。重复提交不重复退款。收款方余额不足时仍为 `paid`，并返回 `reason=insufficient_points`，补足后可按原单重试。

请求字段如下

| Key | 说明 | 示例 |
| --- | --- | --- |
| X-Credit-Timestamp | 必填请求头，秒级时间戳 | TIMESTAMP |
| X-Credit-Signature | 必填请求头，服务签名 | SIGNATURE |
| orderId | 必填，全局唯一的平台订单号，小写 UUID | b1489270-4bce-464a-917f-6fc398f3d805 |
| appId | 必填，应用编号，1 到 64 位字母、数字、点、连字符或下划线 | example-app |

请求示例

```bash
curl -X POST 'https://fishpi.cn/api/v3/settlement/refund' -H 'X-Credit-Timestamp: TIMESTAMP' -H 'X-Credit-Signature: SIGNATURE' -H 'Content-Type: application/json' --data-binary '{"orderId":"b1489270-4bce-464a-917f-6fc398f3d805","appId":"example-app"}'
```

响应字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 请求成功 | 0 |
| msg | 状态说明 | 空字符串 |
| data | 结算回执，未发生的流水编号为空字符串 | 对象 |
| - status | 支付完成 paid、已退款 refunded 或扣款失败 failed | refunded |

> 其他回执字段见[结算订单](#结算订单)。

##### 查询结算结果

`GET /api/v3/settlement/orders/{id}`

仅限结算服务。按平台订单号查询当前结算状态。没有对应记录返回 404。

请求字段如下

| Key | 说明 | 示例 |
| --- | --- | --- |
| X-Credit-Timestamp | 必填请求头，秒级时间戳 | TIMESTAMP |
| X-Credit-Signature | 必填请求头，服务签名 | SIGNATURE |
| id | 必填路径参数，平台订单号 | b1489270-4bce-464a-917f-6fc398f3d805 |

请求示例

```bash
curl -X GET 'https://fishpi.cn/api/v3/settlement/orders/b1489270-4bce-464a-917f-6fc398f3d805' -H 'X-Credit-Timestamp: TIMESTAMP' -H 'X-Credit-Signature: SIGNATURE'
```

响应字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 请求成功 | 0 |
| msg | 状态说明 | 空字符串 |
| data | 结算回执，未发生的流水编号为空字符串 | 对象 |
| - status | 支付完成 paid、已退款 refunded 或扣款失败 failed | paid |

> 其他回执字段见[结算订单](#结算订单)。

#### API v3 积分转账

##### 转账积分

`POST /api/v3/me/point-transfers`

向当前有效的其他用户转账，需要 `activity.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌，请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 同一次操作使用同一幂等键，请求头 | points-transfer-001 |
| userName | 接收者用户名，1至64位字母、数字、下划线或连字符，不支持自己或机器人 | receiver |
| amount | 含手续费的整数总额，至少2积分 | 100 |
| memo | 可选，trim后最多128字符，清除HTML | 谢谢 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/point-transfers' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: points-transfer-001' \
  -H 'Content-Type: application/json' \
  --data '{"userName":"receiver","amount":100,"memo":"谢谢"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 状态码 | 0 |
| msg | 状态说明 | 空字符串 |
| data | 转账结果 | 对象 |
| - transferId | 转账记录ID | 1760000000000 |
| - recipient | 接收者 | 对象 |
| -- userId | 接收者ID | 10001 |
| -- userName | 本次转账时用户名 | receiver |
| - amount | 总扣款积分 | 100 |
| - receivedPoints | 主转账到账积分，不含手续费款项 | 99 |
| - feePoints | 手续费积分 | 1 |
| - memo | 处理后的备注 | 谢谢 |

> 转账 2～99 积分免手续费，100 积分起按总额的 1% 向下取整，有效 VIP4 及原免手续费账户仍免收。总额包含手续费。余额不足或接收者积分超过上限时返回409，不扣款。
>
> 同键同请求返回原转账结果，接收者后续改名或停用不改变该历史结果；同键不同请求返回409。旧版普通转账同样适用小额免手续费。

> 新收的转账及积分红包手续费按累计实收的 50% 回收、30% 用于社区任务、20% 用于新人和优质内容。备注处理后过长或格式不合法返回422。

#### API v3 活动奖励

##### 登记已阅读文章

`POST /api/v3/me/activity/article-views`

需要 content.read 和 activity.write。登录后首次看到可读正文时提交，预加载和服务端渲染不提交。经典站和新版每个账号每天合计最多五篇，同日同篇只计算一次。接口回执仅确认登记请求已处理，今日进度以重新读取签到状态为准。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌 | Bearer TOKEN |
| Idempotency-Key | 必填，同次操作重试使用原值 | VIEW_KEY |
| articleId | 必填，文章 ID 字符串 | `"1683775497629"` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/activity/article-views' \
  -H 'Authorization: Bearer TOKEN' -H 'Idempotency-Key: VIEW_KEY' \
  -H 'Content-Type: application/json' -d '{"articleId":"1683775497629"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为 0 | 0 |
| data | 阅读登记回执 | {} |
| - articleId | 文章 ID | `"1683775497629"` |

> 文章不存在或当前账号不可见时返回 404。请勿将请求失败当作文章读取失败。

##### 查询昨日活跃度奖励

`GET /api/v3/me/activity/yesterday-reward`

查询当前账号昨日活跃度可兑换的积分及今日领取状态，需要 activity.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/activity/yesterday-reward' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 奖励状态 | `{...}` |
| - date | 奖励对应的昨日日期，按服务端日期计算 | 20261016 |
| - amount | 按昨日活跃度计算的奖励积分，无可用记录时为 0 | 50 |
| - claimed | 今日是否已领取这类奖励 | false |
| - claimable | 当前是否可领取 | true |

> 查询不会领取奖励。amount 是该日计算出的奖励，即使已领取也保留此数值；请用 claimable 判断是否可领取。

##### 领取昨日活跃度奖励

`POST /api/v3/me/activity/yesterday-reward`

领取当前账号的昨日活跃度奖励，需要 activity.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次领取重试保持不变 | reward-20261017-001 |
| expectedDate | 可选，查询返回的奖励日期，8位YYYYMMDD；仅校验当前可领日期 | 20261016 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/activity/yesterday-reward' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: reward-20261017-001' \
  --header 'Content-Type: application/json' \
  --data '{"expectedDate":"20261016"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 领取结果 | `{...}` |
| - date | 奖励对应的昨日日期 | 20261016 |
| - amount | 本次获得积分 | 50 |
| - claimed | 已领取 | true |

> 无可领取奖励或今日已经领取时返回 HTTP 409。成功请求同键重试返回原结果，不再发放积分；不同日期的领取请使用新的键。接口不接受指定账号或积分数量。expectedDate 不用于选择历史奖励；日期已变化且原请求尚未执行时返回 HTTP 409（reward_date_changed），请重新查询后决定。已提交请求的同键同内容重试仍返回原日期回执。省略 expectedDate 时沿服务端当前日期领取；同键不能更换 expectedDate。升级后请重新登录获取 activity.write 权限。日常签到仍由活跃度自动触发，可用 `GET /api/v3/me/checkin` 查询。

#### API v3 背包物品使用

##### 使用单日免签卡

`POST /api/v3/me/bag/checkin1day/use`

消耗当前账号一张单日免签卡，增加 1 天剩余免签天数，需要 activity.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次使用的重试保持不变 | card-use-001 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/bag/checkin1day/use' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: card-use-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 使用结果 | `{...}` |
| - itemCode | 消耗的物品代码 | checkin1day |
| - remainingDays | 使用后的剩余免签天数 | 4 |
| - bag | 使用后的背包，结构同 `GET /api/v3/me/bag` | `{...}` |
| -- list | 物品列表 | `[...]` |
| --- code / count | 物品代码 / 数量 | checkin1day / 1 |

> 每次成功请求消耗一张卡；例如已有 3 天，用后为 4 天。同键重试返回原结果，不会再次消耗；另用一张卡须换新键。没有卡或剩余天数无法继续增加时返回 HTTP 409。不接受指定账号、数量或免签天数。

##### 使用两日免签卡

`POST /api/v3/me/bag/checkin2days/use`

消耗当前账号一张两日免签卡，增加 2 天剩余免签天数，需要 activity.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次使用的重试保持不变 | card-use-002 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/bag/checkin2days/use' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: card-use-002' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 使用结果，结构同“使用单日免签卡” | `{...}` |
| - itemCode | 消耗的物品代码 | checkin2days |
| - remainingDays | 使用后的剩余免签天数 | 5 |
| - bag | 使用后的背包 | `{...}` |

> 例如已有 3 天，用后为 5 天；幂等与错误处理同单日免签卡。免签天数供系统后续自动签到使用，不代表此请求立即完成今日签到。升级后请重新登录获取 activity.write 权限。

##### 使用补签卡

`POST /api/v3/me/bag/patchCheckinCard/use`

消耗当前账号一张补签卡，按平台自然日补一天；能连接已有连续记录时接回。需要 activity.write，不额外发放签到积分。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 activity.write | Bearer TOKEN |
| Idempotency-Key | 同一次补签重试时保持不变 | patch-checkin-20261018-001 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/bag/patchCheckinCard/use' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: patch-checkin-20261018-001' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 使用结果 | `{...}` |
| - itemCode | 消耗的物品代码 | patchCheckinCard |
| - streak | 补签后的连续天数 | 29 |
| - streakStart | 当前连续记录起始日，yyyyMMdd | 20260201 |
| - streakEnd | 当前连续记录结束日，yyyyMMdd | 20260301 |
| - longestStreak | 最长连续天数 | 29 |
| - bag | 使用后的背包 | `{...}` |
| -- list | 数量型物品列表 | `[]` |
| --- code | 物品代码 | patchCheckinCard |
| --- count | 剩余数量 | 1 |

> 请求体可省略或为 `{}`，不接受自定义日期、数量或用户。需要卡片、可用补签记录且今天已签到；当前连续记录本身就是最长记录时不可使用。断签超过一天时只补一日。
>
> 同键重试返回原结果，不重复扣卡；成功后使用新键通常因无补签记录返回 HTTP 409。读取最新背包请使用 `GET /api/v3/me/bag`，读取最新签到状态请使用 `GET /api/v3/me/checkin`。
>
> 无卡、无可用记录、今天未签到或其他补签条件不满足返回 HTTP 409（item_unavailable、patch_unavailable、not_checked_in 或 current_longest）；失败保留卡片和补签记录。账户不可用返回 HTTP 404，缺少权限返回 HTTP 403，缺失/非法请求键或多余字段返回 HTTP 422，请求过于频繁返回 HTTP 429。此接口不会触发今日签到。

##### 使用改名卡

`POST /api/v3/me/bag/nameCard/use`

消耗当前账号一张改名卡并修改用户名，需要 activity.write 和 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；同时需要 activity.write 和 settings.write | Bearer TOKEN |
| Idempotency-Key | 同一次改名重试时保持不变 | name-card-20261018-001 |
| userName | 新用户名；去除首尾空白后为 1–64 位英文字母、数字或 `-`，规则同注册 | Fresh-Name |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/bag/nameCard/use' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --header 'Idempotency-Key: name-card-20261018-001' \
  --data '{"userName":"Fresh-Name"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 使用结果 | `{...}` |
| - itemCode | 消耗的物品代码 | nameCard |
| - userName | 本次成功修改的用户名 | Fresh-Name |
| - bag | 使用后的背包，结构同 `GET /api/v3/me/bag` | `{...}` |
| -- list | 数量型物品列表 | `[]` |
| --- code | 物品代码 | nameCard |
| --- count | 剩余数量 | 1 |

> 不接受保留用户名、已使用的用户名或当前用户名；不接受自定义用户、数量或其他字段。无卡返回 HTTP 409（item_unavailable），用户名已使用返回 HTTP 409（name_taken），格式错误返回 HTTP 422（invalid_name）。账户不可用返回 HTTP 404，缺少任一权限返回 HTTP 403。
>
> 扣卡与改名一并保存，校验或保存失败不消耗卡片。同键同内容重试返回原结果，不重复改名或扣卡；同键不同内容返回 HTTP 409。后续再次改名后重放旧请求仍返回当时的结果，当前资料与背包请重新查询。
>
> 遇到服务端错误或断线，操作可能已经保存，请使用原 Idempotency-Key 和原请求体重试确认结果。

#### API v3 职业

##### 读取职业目录

`GET /api/v3/professions`

分页读取已发布职业的名称和说明。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken（可选）；提供时需要 profile.read | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/professions?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 职业列表 | `[]` |
| -- professionId | 职业 ID | 1700000000001 |
| -- professionCode | 职业代码 | writer |
| -- displayName | 名称 | 创作者 |
| -- shortName | 简称 | 创作 |
| -- description | 说明 | 参与内容创作 |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

##### 读取本人职业

`GET /api/v3/me/professions`

读取当前账号的职业选择、隐私设置和分页进度，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/professions?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本人职业结果 | `{...}` |
| - state | 选择与隐私状态 | `{...}` |
| -- onboardingState | UNDECIDED、SKIPPED 或 SELECTED | SELECTED |
| -- primaryProfessionId | 主职业 ID，未选择为空 | 1700000000001 |
| -- primaryProfessionState | NONE、ACTIVE、RETIRED 或 DELETED | ACTIVE |
| -- privacyPreset | ALL_PUBLIC、LEVEL_ONLY、PRIMARY_ONLY、SELF_ONLY、FULLY_HIDDEN 或 CUSTOM | SELF_ONLY |
| -- moduleVisibility | 各模块可见性，值为 PUBLIC、LOGGED_IN、SELF 或 HIDDEN | `{...}` |
| --- primaryProfession | 主职业模块 | PUBLIC |
| --- allProfessions | 全部职业模块 | SELF |
| --- experience | 经验模块 | SELF |
| --- rarity | 稀有度模块 | PUBLIC |
| --- majorContributions | 主要贡献模块 | PUBLIC |
| --- contributionStats | 贡献统计模块 | PUBLIC |
| --- activityFeed | 活动模块 | SELF |
| --- levelHistory | 等级历史模块 | SELF |
| --- rewards | 奖励模块 | SELF |
| --- ranking | 排行模块 | HIDDEN |
| - list | 已产生进度的职业，含目录中的名称与说明字段 | `[]` |
| -- state | ACTIVE 或 RETIRED | ACTIVE |
| -- totalExperience | 总经验 | 120 |
| -- levelCode | 当前等级代码 | novice |
| -- levelName | 当前等级名称 | 初学者 |
| -- levelDescription | 等级说明 | 开始积累经验 |
| -- requiredExperience | 当前等级所需经验 | 100 |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

> 本人可以读取隐藏的职业进度。列表只包含已有进度记录的职业；已选主职业可能尚未出现在列表中，请同时读取 state。

##### 本人职业详情

`GET /api/v3/me/professions/{professionId}`

读取本人已有职业进度的历史展示资料、等级路线及贡献汇总，需要profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| professionId | 路径参数，职业ID，1–19位数字 | 10 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/professions/10' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 职业详情 | `{...}` |
| - profession | 本人真实职业进度 | `{...}` |
| -- professionId | 职业ID | 10 |
| -- professionCode | 职业编码 | writer |
| -- displayName | 关联版本展示名称 | 写作者 |
| -- shortName | 简称 | 作者 |
| -- description | 职业介绍 | 记录生活 |
| -- state | ACTIVE或RETIRED | ACTIVE |
| -- totalExperience | 当前累计经验 | 50 |
| -- levelCode | 当前等级编码 | L1 |
| -- levelName | 当前等级名称 | 初级 |
| -- requiredExperience | 当前等级累计经验门槛 | 0 |
| - levels | 关联等级方案的完整路线 | `[{...}]` |
| -- levelCode | 等级编码 | L1 |
| -- sortOrder | 展示顺序 | 0 |
| -- requiredExperience | 累计经验门槛 | 0 |
| -- displayName | 等级名称 | 初级 |
| -- shortName | 等级简称 | 初 |
| -- description | 等级介绍 | 初始等级 |
| -- achievementDescription | 达成描述 | 开始创作 |
| -- topLevel | 是否最高等级 | false |
| - contributions | 按动作汇总的贡献 | `[{...}]` |
| -- actionCode | 动作编码 | article.publish |
| -- experienceSum | 累计实际经验，可为负 | 50 |
| -- eventCount | 效果次数 | 2 |
| -- lastOccurredAt | 最近发生毫秒时间戳 | 1792600000000 |

> 无本人真实职业进度返回404，即使已选为主职业；不会自动创建零级进度。退休职业的本人历史进度仍可读取。资料异常或暂时无法完整读取返回503。返回字符串请按文本展示。

##### 本人职业经验记录

`GET /api/v3/me/professions/{professionId}/records`

读取本人该职业最近90天已应用的非零经验变化，需要profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| professionId | 路径参数，职业ID，1–19位数字 | 10 |
| p | 页码，默认1 | 1 |
| size | 每页条数，默认20、最大50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/professions/10/records?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 按发生时间倒序的经验记录 | `[{...}]` |
| -- actionCode | 动作编码 | article.publish |
| -- experienceDelta | 实际经验变化，可为负 | 2 |
| -- beforeExperience | 变化前累计经验 | 48 |
| -- afterExperience | 变化后累计经验 | 50 |
| -- beforeLevelCode | 变化前等级编码 | L1 |
| -- afterLevelCode | 变化后等级编码 | L1 |
| -- occurredAt | 发生毫秒时间戳 | 1792600000000 |
| - pagination | 分页信息，含p、size、total、pageCount | `{...}` |

> 无本人真实职业进度返回404；有进度但无匹配记录返回空list。非法ID/分页返回422，资料异常或读取暂不可用返回503。仅返回经验记录概要，不含来源内容正文。

##### 设置主职业

`PUT /api/v3/me/professions/primary`

选择当前已发布的主职业，需要 settings.write 和 Idempotency-Key。无需已有职业经验，不收取积分。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次操作的幂等键 | primary-001 |
| professionId | 已发布职业 ID，字符串 | 1700000000001 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/professions/primary' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: primary-001' \
  --header 'Content-Type: application/json' \
  --data '{"professionId":"1700000000001"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次选择结果 | `{...}` |
| - onboardingState | 选择完成状态 | SELECTED |
| - primaryProfessionId | 主职业 ID | 1700000000001 |

> 只修改职业选择，不创建经验记录或更改隐私设置。成功后可重新读取本人职业状态。同键同请求重试返回原结果，不覆盖后续选择；同键更换职业返回 HTTP 409。无效参数返回 422，职业不存在或未发布返回 404。

##### 跳过职业引导

`PUT /api/v3/me/professions/onboarding`

跳过职业选择引导，需要 settings.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次操作的幂等键 | onboarding-001 |
| onboardingState | 仅接受 SKIPPED | SKIPPED |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/professions/onboarding' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: onboarding-001' \
  --header 'Content-Type: application/json' \
  --data '{"onboardingState":"SKIPPED"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次引导设置结果 | `{...}` |
| - onboardingState | 跳过状态 | SKIPPED |
| - primaryProfessionId | 清空主职业 | 空字符串 |

> 已选主职业时也会清空选择，已有经验和隐私保持。同键重试返回原回执，不清空后续重新选择的主职业。请求体最多4096字节，超限413，无效参数422。

##### 设置职业隐私

`PUT /api/v3/me/professions/privacy`

替换本人职业隐私设置，需要 settings.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次操作的幂等键 | profession-privacy-001 |
| preset | ALL_PUBLIC、LEVEL_ONLY、PRIMARY_ONLY、SELF_ONLY、FULLY_HIDDEN 或 CUSTOM | SELF_ONLY |
| moduleVisibility | CUSTOM 必填，完整模块与可见范围对象；其他预设按预设生成 | `{...}` |

moduleVisibility 模块：primaryProfession、allProfessions、experience、rarity、majorContributions、contributionStats、activityFeed、levelHistory、rewards、ranking。每项仅接受 PUBLIC、LOGGED_IN、SELF、HIDDEN。

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/professions/privacy' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: profession-privacy-001' \
  --header 'Content-Type: application/json' \
  --data '{"preset":"SELF_ONLY"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次隐私设置结果 | `{...}` |
| - privacyPreset | 预设 | SELF_ONLY |
| - moduleVisibility | 完整十模块可见范围 | `{...}` |
| -- primaryProfession | 主职业可见范围，其他模块同结构 | SELF |

> ALL_PUBLIC 全部公开；LEVEL_ONLY 与 PRIMARY_ONLY 当前均仅公开 primaryProfession，其他模块隐藏；SELF_ONLY 全部仅本人；FULLY_HIDDEN 全部隐藏。CUSTOM 必须完整提交十个模块。其他预设附带合法 moduleVisibility 时忽略其中值。主职业、引导状态和经验保持；同键重试不覆盖后续隐私设置。请求体最多4096字节，超限413；无效参数422，同键更换内容409。

##### 职业成长提示

`GET /api/v3/professions/{professionId}/guides`

读取已发布职业的成长来源与等级奖励概要，需要profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| professionId | 路径参数，职业ID，1–19位数字 | 10 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/professions/10/guides' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 成长提示 | `{...}` |
| - professionId | 职业ID | 10 |
| - triggers | 按展示顺序排列的来源，允许同类型多条 | `[{"triggerType":"article.published"}]` |
| -- triggerType | 来源类型 | article.published |
| - rewards | 按展示顺序排列的等级奖励概要 | `[{"rewardType":"POINT","amount":12}]` |
| -- rewardType | POINT或MEDAL | POINT |
| -- amount | POINT奖励积分；MEDAL不含此字段 | 12 |

> 来源类型包括long_article.read_settled、article.published、comment.published、breezemoon.published、repeater.published、chatroom.message.published、user.online.settled。此概要仅说明成长来源和奖励类型，不保证每次操作都会增加经验或发放奖励。不存在或已退休职业返回404，非法职业ID返回422；资料异常或暂时无法完整读取返回503。无需已有本人职业进度，读取不会创建进度。

##### 职业排行榜

`GET /api/v3/professions/{professionId}/ranking`

读取当前读者可见的职业排行榜，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| professionId | 已发布职业 ID，路径参数 | 10 |
| p | 页码，默认1 | 1 |
| size | 每页条数，默认20，最大50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/professions/10/ranking?p=1&size=20' \
  -H 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.list | 当前页榜单 | [] |
| - rank | 当前读者可见榜单中的连续名次 | 1 |
| - userName | 公开用户名 | fish |
| - userNickname | 公开昵称，空昵称使用用户名 | 小鱼 |
| - userAvatarURL | 头像地址 | https://example.com/avatar.png |
| - professionId | 职业 ID | 10 |
| - professionCode | 职业编码 | writer |
| - professionName | 用户进度关联版本的职业名称 | 创作者 |
| - levelCode | 当前等级编码 | L1 |
| - levelName | 当前等级名称 | 初学者 |
| - totalExperience | 经验值，仅当前读者允许读取时返回 | 100 |
| data.pagination | 页码、条数、可见总数及总页数 | {} |

> 先筛选当前读者可见用户，再按经验降序及用户ID稳定排序、分页和编号。隐藏经验但允许上榜时仍显示名次与等级，不返回经验值。无可见用户时列表为空；职业未发布或不存在返回404，临时不可用返回503。

##### 读取用户公开职业资料

`GET /api/v3/users/{userName}/professions`

读取用户允许展示的职业、贡献、奖励和近期动态概要。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userName | 路径参数，用户名 | Alice |
| Authorization | 请求头，Bearer accessToken（可选）；提供时需要 profile.read | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/Alice/professions'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 结果码 | 0 |
| data | 当前读者可见的职业资料 | 对象 |
| - primaryProfession | 可选，主职业定义或真实进度 | 对象 |
| -- professionId | 职业ID | 10 |
| -- professionCode | 职业编码 | writer |
| -- displayName | 职业名称 | 创作者 |
| -- shortName | 职业简称 | 创作 |
| -- description | 职业描述 | 创作与分享 |
| -- state | ACTIVE、RETIRED；选择但尚无进度时为SELECTED | ACTIVE |
| -- levelCode | 真实进度的等级编码 | L1 |
| -- levelName | 真实进度的等级名称 | 入门 |
| -- totalExperience | 经验可见时提供的总经验 | 50 |
| -- requiredExperience | 经验可见时提供的当前等级门槛 | 0 |
| -- rarity | 可选，与当前读者可见职业榜一致的排名概要 | 对象 |
| --- rank | 可见榜单名次 | 2 |
| --- totalUsers | 可见榜单人数 | 10 |
| --- surpassedPercent | 超过的可见用户百分比 | 80.0 |
| - professions | 可选，全部真实职业进度，字段同上 | 数组 |
| - majorContributions | 可选，贡献分类概要 | 数组 |
| -- professionId | 职业ID | 10 |
| -- actionCode | 贡献动作编码 | article.publish |
| -- eventCount | 事件次数 | 2 |
| -- lastOccurredAt | 最后发生时间，毫秒 | 1792636800000 |
| -- experienceSum | 经验可见时提供的合计变化 | 50 |
| - contributionStats | 可选，按职业汇总；含professionId、eventCount、lastOccurredAt及可见时的experienceSum | 数组 |
| - activityFeed | 可选，仅收录经验有增减且来源公开可读的动态，返回近 90 天内最近 30 条 | 数组 |
| -- professionId | 职业ID | 10 |
| -- actionCode | 动作编码 | article.publish |
| -- sourceDescription | 当前公开可见的来源类型说明 | 发布帖子 |
| -- occurredAt | 发生时间，毫秒 | 1792636800000 |
| -- experienceDelta | 仅在经验可见时提供，正数表示增加，负数表示减少 | 5 |
| - levelHistory | 可选，近90天最多30条当前可读公开来源等级变化 | 数组 |
| -- professionId | 职业ID | 10 |
| -- beforeLevelCode | 变化前等级编码 | L1 |
| -- afterLevelCode | 变化后等级编码 | L2 |
| -- occurredAt | 发生时间，毫秒 | 1792636800000 |
| - rewards | 可选，奖励概要 | 数组 |
| -- professionId | 职业ID | 10 |
| -- levelCode | 等级编码 | L1 |
| -- rewardCode | 奖励编码 | first |
| -- rewardType | POINT或MEDAL | MEDAL |
| -- status | PENDING、GRANTED、REVOKED | GRANTED |
| -- grantedAt | 发放时间，毫秒 | 1792636800000 |
| - ranking | 可选，当前可见榜中的本人职业名次；每项含professionId、rank、totalUsers、surpassedPercent | 数组 |

> 不可见模块或字段直接省略；没有可展示资料时返回404。HIDDEN内容在此公开接口对本人也不显示，本人完整资料请使用本人职业接口。
>
> 没有真实进度的主职业仅返回定义和SELECTED状态，不提供等级、经验或排名。经验不可见时，贡献和动态也不返回经验数值。
>
> 动态仅包含当前仍可阅读的公开来源概要；匿名和私密来源不在此公开摘要中关联。本文接口不提供来源正文。无权阅读或不进入当前可见榜的职业不返回对应排名；资料暂不可用时返回503。

> 名次按经验降序、用户ID稳定排序连续编号；surpassedPercent = (totalUsers - rank) × 100 / totalUsers，统计人数仅含当前读者可见用户。

#### API v3 勋章

##### 读取本人勋章

`GET /api/v3/me/medals`

分页读取本人有效勋章，包含隐藏勋章，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/medals?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 勋章列表，按显示顺序排列 | `[]` |
| -- id | 勋章定义 ID | annual |
| -- name | 名称，纯文本 | 年度勋章 |
| -- type | 类型 | special |
| -- description | 说明，纯文本 | 感谢参与 |
| -- order | 显示顺序 | 0 |
| -- expiresAt | 到期时间，毫秒时间戳；本人记录中小于等于 0 表示永久 | 0 |
| -- displayed | 是否展示 | false |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

##### 读取用户公开勋章

`GET /api/v3/users/{userName}/medals`

分页读取指定用户当前公开展示的有效勋章。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken（可选）；提供时需要 profile.read | Bearer YOUR_ACCESS_TOKEN |
| userName | 路径参数，用户名 | fishpi |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/fishpi/medals?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 公开勋章列表，字段同本人读取，不含 displayed | `[]` |
| -- expiresAt | 到期时间，毫秒时间戳；0 表示永久 | 0 |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

> 隐藏或过期勋章不出现在公开结果中。用户不存在或不可访问时返回 HTTP 404。

##### 设置勋章显示

`PUT /api/v3/me/medals/{medalId}/display`

设置本人有效勋章是否展示，需要 settings.write 和 Idempotency-Key，不收取积分。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次操作的幂等键 | medal-display-001 |
| medalId | 路径参数，勋章定义 ID，1–128 个 UTF-16 单位；保留原值并进行 URL 编码 | 0 |
| displayed | 布尔值，true 展示、false 隐藏 | false |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/medals/0/display' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: medal-display-001' \
  --header 'Content-Type: application/json' \
  --data '{"displayed":false}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本次设置结果 | `{...}` |
| - id | 勋章定义 ID | 0 |
| - displayed | 本次设置的展示状态 | false |

> 本接口是设置操作，重复设置相同值不会反向切换。成功后可重新读取本人及公开勋章列表。同键同请求返回原结果，不覆盖后续设置；同键更换目标或状态返回 HTTP 409。无持有记录、过期或目标不存在返回 404；状态异常暂不可修改时返回 409。勋章顺序保持。

##### 移动本人勋章

`POST /api/v3/me/medals/{medalId}/move`

将本人勋章上移或下移一个位置，需要 settings.write 和 Idempotency-Key，不收取积分。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次移动的幂等键 | medal-move-001 |
| medalId | 路径参数，勋章定义ID，1–128个UTF-16单位，保留原值并URL编码 | 0 |
| direction | up 或 down，忽略大小写，不去除首尾空白 | up |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/medals/0/move' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: medal-move-001' \
  --header 'Content-Type: application/json' \
  --data '{"direction":"up"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 本次移动结果 | `{...}` |
| - id | 勋章定义ID | 0 |
| - direction | 规范化后的方向 | up |
| - order | 本次移动后在全部持有勋章中的位置，从0开始 | 0 |

> 隐藏和过期的持有记录也参与排序。按原顺序相邻交换后，全部持有记录重新编号；原顺序相同时按持有记录标识稳定排序，已在边界时位置保持。展示开关和有效期不变，不删除过期记录。
>
> 同键同请求返回原回执，不再次移动或覆盖后续排序；同键更换目标或方向返回409。无持有记录返回404，数据异常暂不可排序返回409，参数无效返回422。成功后重新读取勋章列表取得当前顺序。

#### v3 勋章图片

##### 读取本人持有的勋章图片

`GET /api/v3/me/medals/image`

读取本人当前有效持有的勋章图片，包含隐藏勋章，需要 Bearer 访问令牌及 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| medalId | 查询参数，勋章定义ID；沿勋章列表原值，最多128字符，进行URL编码 | 7 |
| size | full或mini，默认full；mini不显示名称文字 | full |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/medals/image?medalId=7&size=full' \
  --header 'Authorization: Bearer ACCESS_TOKEN' --output medal.svg
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Content-Type | 成功响应类型 | image/svg+xml; charset=UTF-8 |
| body | SVG图片二进制；浏览器客户端应作为图片展示 | medal.svg |

> 沿勋章列表的当前有效期判断；勋章不存在、已失效或本人未持有返回404，无效参数返回422，图片暂不可用返回503。错误仍为通用JSON响应。图片仅保留支持的SVG图形、样式与动画，部分效果可能与经典页面不同；无需提交原始样式参数。

##### 读取用户公开展示的勋章图片

`GET /api/v3/users/{userName}/medals/image`

读取用户公开展示且有效的勋章图片。游客可读，携带 Bearer 令牌时需要 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 可选请求头 | Bearer ACCESS_TOKEN |
| userName | 路径参数，用户名，1至64位英文字母、数字、下划线或连字符 | FishPi |
| medalId | 查询参数，沿公开勋章列表的定义ID，最多128字符，URL编码 | 7 |
| size | full或mini，默认full | mini |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/users/FishPi/medals/image?medalId=7&size=mini' \
  --header 'Authorization: Bearer ACCESS_TOKEN' --output medal-mini.svg
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Content-Type | 成功响应类型 | image/svg+xml; charset=UTF-8 |
| body | SVG图片二进制 | medal-mini.svg |

> 用户、勋章不存在或未公开展示时返回 404。查看本人的隐藏勋章请使用本人接口。

#### API v3 会员

##### 读取会员档位

`GET /api/v3/membership/levels`

分页读取会员档位及已知权益，需要 content.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/membership/levels?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 档位列表 | `[]` |
| -- id | 档位 ID | 1700000000001 |
| -- code | 档位代码 | vip |
| -- name | 档位名称 | 会员 |
| -- price | 积分价格 | 1000 |
| -- durationType | 时长类型 | month |
| -- durationValue | 周期值，单位天 | 30 |
| -- trialOptions | 可选，仅 VIP1 月卡提供体验时长 days 和积分 price | [{"days":1,"price":128},{"days":7,"price":896}] |
| -- benefits | 已知权益，字段同本人会员 config | `{...}` |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

##### 读取本人会员状态

`GET /api/v3/me/membership`

读取本人当前会员状态与已知配置，需要 profile.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/membership' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 本人状态 | `{...}` |
| - active | 当前是否有效 | true |
| - levelCode | 当前档位代码，无有效会员时为空 | vip |
| - expiresAt | 到期时间，毫秒时间戳；有效会员的 0 表示永久 | 0 |
| - config | 已知配置；未设置或无有效会员时为空对象 | `{...}` |
| -- bold | 昵称加粗，可选 | true |
| -- underline | 昵称下划线，可选 | false |
| -- color | 昵称颜色或预设名称，可选 | #FF8800 |
| -- autoCheckin | 自动签到，可选 | true |
| -- checkinCard | 签到卡数量，可选 | 1 |
| -- metal | 勋章权益，可选 | true |
| -- jointVip | 联合会员权益，可选 | false |

> 未开通或已过期返回 active=false、空 levelCode、expiresAt=0 和空 config。未识别或格式不合法的可选权益字段不返回。

##### 公开昵称样式

`GET /api/v3/membership/nickname-styles`

游客可直接读取。传入 Bearer 时需要 `profile.read`。只返回当前有可见样式的昵称，列表中缺少某个用户不能说明其会员状态。

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| version | 可选，首次省略，后续传本接口上次返回的 64 位小写十六进制版本 | `0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef` |

```bash
curl 'https://fishpi.cn/api/v3/membership/nickname-styles'
curl --get 'https://fishpi.cn/api/v3/membership/nickname-styles' --data-urlencode 'version=PREVIOUS_64_CHARACTER_VERSION'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功时为 0 | 0 |
| data | 昵称样式快照 | `{...}` |
| - version | 本次公开展示内容的版本 | `0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef` |
| - unchanged | 版本相同为 true，此时省略 list | false |
| - maxAgeMs | 这份样式还可复用的毫秒数，范围为 0 到 300000 | 300000 |
| - list | 版本变化或首次读取时返回的全部有效样式 | `[...]` |
| -- userId | 用户 ID 字符串 | `"12345"` |
| -- configJson | JSON 字符串，可包含加粗 bold、下划线 underline 和颜色或特效 color | `"{\"bold\":true,\"color\":\"rainbow\"}"` |

> 版本确认后也要更新有效期。到期后重新校验，样式未变时继续使用原列表。无效版本或重复参数返回 422，服务暂不可用时返回 503。

##### 全量会员昵称样式快照

`GET /api/v3/membership/styles`

需要 `profile.read` 与有效 Bearer。首次不带参数，返回全部当前有效会员的展示配置；不再接受 `userIds`。之后传 `version`（64位小写 SHA-256），相同版本仅确认未变化，不重复传输名单。版本由排序后全部展示内容生成，人数不变但配置修改、会员新增/失效、自然到期都会改变版本。

```bash
curl 'https://fishpi.cn/api/v3/membership/styles' --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
curl --get 'https://fishpi.cn/api/v3/membership/styles' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --data-urlencode 'version=PREVIOUS_64_CHARACTER_VERSION'
```

响应 data：

| 字段 | 说明 |
| --- | --- |
| version | 当前完整展示快照的 SHA-256，64位小写十六进制 |
| unchanged | 与请求 version 相同为 true，此时不返回 list |
| maxAgeMs | 本次可缓存毫秒数，0～30000；受最近会员自然到期时间约束 |
| list | 仅 unchanged=false 时返回，按用户 ID 字符串稳定排序的完整列表 |
| list[].userId | 用户 ID 字符串 |
| list[].configJson | 规范化 JSON 字符串，仅包含 bold、underline、color；异常/重复绑定或缺少合法档位定义时为 null，表示未知 |

`configJson="{}"` 表示没有可展示字段；`null` 不能解释为非会员。color 为 `#RRGGBB`，有效 VIP4 另外支持八种效果；只投影档位支持且本人设置有效的字段，不补默认值。不返回原始配置中的自动签到等其他权益、会员档位、到期时间或后台字段。过期/停用用户不进入正常名单；异常到期数据无法判断时保留 ID，配置为 null。

接口返回 `Cache-Control: no-store`，客户端仅在内存中保存快照。

服务暂不可用时返回 503，请保留已有快照并稍后重试。参数重复、使用旧参数 `userIds` 或版本无效时返回 422。

##### 设置本人会员展示

`PUT /api/v3/me/membership/config`

部分更新当前有效会员的展示设置，需要settings.write和Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次操作的幂等键 | membership-config-001 |
| bold | 可选，布尔值，是否加粗 | true |
| underline | 可选，布尔值，是否显示下划线 | false |
| color | 可选，#RRGGBB；VIP4_YEAR/VIP4_MONTH额外支持八种效果 | #AABBCC |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/membership/config' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: membership-config-001' \
  --header 'Content-Type: application/json' \
  --data '{"bold":true,"color":"#AABBCC"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 本次配置结果 | `{...}` |
| - config | 展示字段，仅返回已有合法值 | `{...}` |
| -- bold | 是否加粗 | true |
| -- underline | 是否显示下划线 | false |
| -- color | 颜色或效果 | #AABBCC |

> 至少提交一个字段，仅接受当前档位支持的字段。未提交项和其他会员权益保持，档位、有效期和积分不变。VIP4额外效果为rainbow、neon、fire、ocean、forest、sunset、metal、galaxy，区分大小写。
>
> 同键同请求恢复原回执，不覆盖之后的配置；同键更换内容返回409。无当前有效会员返回404，参数无效422，请求体超过4096字节413，配置暂不可用503。成功后重新读取本人会员状态取得当前结果。

##### 积分开通本人会员

`POST /api/v3/me/membership`

按当前档位价格使用积分开通会员，需要activity.write和Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次开通的幂等键 | membership-open-001 |
| levelId | 会员档位列表中的id，1–19位数字字符串 | 1700000000001 |
| trialDays | 可选整数，VIP1 月卡可传 1 或 7，分别为 24 或 168 小时，不可用券，无年卡礼包，有效会员不可重复开通 | 1 |
| couponCode | 可选优惠券，去除首尾普通空白后8–32个UTF-16单位；省略或空白表示不用券 | COUPON1234 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/membership' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: membership-open-001' \
  --header 'Content-Type: application/json' \
  --data '{"levelId":"1700000000001","couponCode":"COUPON1234"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 本次开通结果 | `{...}` |
| - id | 本人会员记录ID | 1700000000002 |
| - levelCode | 开通档位代码 | VIP1_YEAR |
| - paidPoints | 实际扣除积分，优惠价格四舍五入 | 1000 |
| - expiresAt | 到期毫秒时间戳 | 1824249600000 |

> 仅当前未激活的非永久会员、尚无会员记录或已到期账号可开通；有效会员和永久会员返回409。期限按服务器时区从次日零点起加durationValue个自然日，durationType为周期名称。配置由服务端按所选档位默认值初始化，不接受用户指定权益、价格或账号。
>
> 无效、非折扣、用尽或不可用优惠券返回422，不扣积分；积分不足返回409。VIP1_YEAR、VIP2_YEAR、VIP3_YEAR分别赠送20、50、120张免签卡，VIP4_YEAR增加366天免签额度；其他档位无此礼包。背包达到数量上限时保持上限。扣费、优惠券次数、会员记录及礼包一起成功或失败。
>
> 同键同请求恢复原结果，不重复扣费、用券或赠送；同键更换内容返回409。请求体超过4096字节413，参数无效422，档位不存在404，暂不可开通503。成功后重新读取本人会员、背包与积分流水；响应中断时保留原幂等键重试。

#### API v3 捐助页面

##### 读取捐助页面链接

`GET /api/v3/payments/donation-page`

获取当前站点的积分捐助页面链接，需要 activity.read。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/payments/donation-page' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 页面信息 | `{...}` |
| - url | 当前站点的捐助页面 | https://fishpi.cn/charge/point |

> 在浏览器打开 url 后按页面操作，浏览器未登录时需要先完成网页登录。此接口只返回页面链接，不创建支付订单。

### 文件与工具

#### API v3 Markdown

##### 预览 Markdown

`POST /api/v3/markdown/preview`

将提交的 Markdown 转为清洗后的 HTML，供编辑器预览，不保存或发布正文。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | Bearer 访问令牌；需要 content.read | Bearer TOKEN |
| Content-Type | application/json | application/json |
| content | 必填字符串，最多1024000个UTF-16单位；保留首尾空白，可为空；控制字符只允许换行、回车和制表符 | # 标题 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/markdown/preview' \
  --header 'Authorization: Bearer TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"content":"# 标题\n\n**正文**"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为0 | 0 |
| msg | 提示信息 | 空字符串 |
| data | 预览结果 | 对象 |
| - html | 清洗后的HTML；空正文返回空字符串 | &lt;h1&gt;标题&lt;/h1&gt; |

> 预览不扣积分，无需Idempotency-Key。正文不合法返回422；请保留编辑内容，待预览服务恢复后重试。预览只展示受支持的Markdown格式，文章发布后的排版可能有所不同。

#### API v3 文件上传

##### 获取上传票据

`POST /api/v3/uploads/tickets`

获取当前用户的短期文件上传票据，需要 uploads.write。文件随后直接上传到响应中的地址。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 访问令牌；需要 uploads.write | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/uploads/tickets' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 结果码 / 提示 | 0 |
| data | 上传凭据 | `{...}` |
| - ticket | 上传票据 | eyJ... |
| - tokenType | 上传票据类型 | Bearer |
| - uploadURL | 完整文件上传地址；使用实际响应值 | https://pic.fishpi.cn/api/v1/files |
| - fieldName | multipart 文件字段名 | file |
| - expiresIn | 票据有效秒数 | 180 |

> 请求体可省略或为 `{}`，不接受用户、目标网址、scope、有效期等自定义字段。每次请求签发新票据，无需 Idempotency-Key。取票后尽快上传；续取票据不会延长旧票据的有效期。
>
> 缺少权限返回 HTTP 403，账户不可用返回 HTTP 404，上传服务未启用或暂不可用返回 HTTP 503（upload_unavailable）。已有登录令牌需重新登录获取 uploads.write；刷新已有登录状态不会增加权限。

##### 使用票据直传文件

`POST {uploadURL}`

向上一步返回的完整地址发送 multipart/form-data，请求头使用上传票据。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，Bearer 上传票据 | Bearer UPLOAD_TICKET |
| file | 文件；必须提供文件名，多文件可重复该字段 | @example.png |

请求示例：

```bash
curl --request POST 'https://pic.fishpi.cn/api/v1/files' \
  --header 'Authorization: Bearer UPLOAD_TICKET' \
  --form 'file=@example.png'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code / msg | 图床返回的结果码 / 提示 | 0 |
| data | 上传结果 | `{...}` |
| - succMap | 原文件名到文件网址的映射 | `{"example.png":"https://example.com/image.png"}` |
| - errFiles | 上传失败的文件名列表 | `[]` |

> 图床响应沿用其上传协议，文件格式、大小及失败响应以图床服务为准。直传请求使用 ticket，不能使用 Rhythm 的 accessToken；uploadURL 已包含 `/api/v1/files`，无需再追加路径。裸 Blob 也应提供文件名，例如 `form.append('file', blob, 'example.png')`。

#### API v3 图片表情分组管理

##### 创建图片表情分组

`POST /api/v3/me/settings/emoji-groups`

创建自定义分组。需要 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| name | trim后1至64个UTF-16单位纯文本名称，支持emoji | 摸鱼 😀 |
| sort | 可选，32位整数排序，默认0，越小越靠前，可并列 | 0 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/settings/emoji-groups' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: emoji-group-create-001' \
  -H 'Content-Type: application/json' \
  -d '{"name":"摸鱼 😀","sort":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 分组 | 对象 |
| - id | 分组ID | 1790000000000 |
| - name | 分组名称 | 摸鱼 😀 |
| - sort | 排序 | 0 |
| - type | 自定义分组类型 | 0 |

> 名称不能包含控制字符或HTML标签；本人已有同名组返回409。创建自定义分组不会自动创建全部分组。

##### 修改图片表情分组

`PUT /api/v3/me/settings/emoji-groups/{groupId}`

修改本人自定义分组名称与排序。需要 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| groupId | 路径参数，分组ID | 1790000000000 |
| name | trim后1至64个UTF-16单位纯文本名称 | 收藏 |
| sort | 可选，32位整数排序，省略设为0 | 1 |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/me/settings/emoji-groups/1790000000000' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: emoji-group-update-001' \
  -H 'Content-Type: application/json' \
  -d '{"name":"收藏","sort":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 分组 | 对象 |
| - id | 分组ID | 1790000000000 |
| - name | 修改后名称 | 收藏 |
| - sort | 修改后排序 | 1 |
| - type | 自定义分组类型 | 0 |

> 全部分组不能修改，返回409；不存在或非本人分组返回404。同键重试返回原结果，不覆盖后来完成的修改。

##### 删除图片表情分组

`DELETE /api/v3/me/settings/emoji-groups/{groupId}`

删除本人自定义分组及其分组成员。需要 Bearer Access Token（settings.write）及 Idempotency-Key，无需正文。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| groupId | 路径参数，分组ID | 1790000000000 |

请求示例：

```bash
curl -X DELETE 'https://fishpi.cn/api/v3/me/settings/emoji-groups/1790000000000' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Idempotency-Key: emoji-group-delete-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 删除结果 | 对象 |
| - id | 分组ID | 1790000000000 |
| - deleted | 已删除 | true |

> 全部分组不能删除，返回409。不会删除其他分组中的同图片，也不会删除已有分享快照。同键重试返回原成功结果；新键删除不存在的组返回404。

#### API v3 图片表情成员管理

##### 登记图片表情到全部分组

`POST /api/v3/me/settings/emojis`

登记HTTPS图片地址到本人全部分组。需要 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| url | HTTPS图片地址，最多512个UTF-16单位，完整保留query | https://example.com/a.png?sign=AbC |
| name | 可选，trim后最多64个UTF-16单位纯文本，可空 | 摸鱼 😀 |
| sort | 可选32位整数，默认0；新增时不大于0则追加 | 0 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/settings/emojis' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-upload-001' \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/a.png?sign=AbC","name":"摸鱼 😀"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 成员 | 对象 |
| - id | 分组成员ID | 1790000000001 |
| - groupId | 全部分组ID | 1790000000000 |
| - emojiId | 全局图片ID | 1790000000002 |
| - name | 本组成员名称 | 摸鱼 😀 |
| - sort | 本组排序 | 1 |
| - url | 完整图片地址 | https://example.com/a.png?sign=AbC |

> 全部分组不存在时自动创建。此接口登记图片地址，不接收文件。地址不能包含用户凭据或片段。已存在成员返回原成员，不覆盖名称和排序。

##### 添加图片表情到分组

`POST /api/v3/me/settings/emoji-groups/{groupId}/emojis`

按HTTPS地址或有效全局图片ID添加到本人分组。需要 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| groupId | 路径参数，本人分组ID | 1790000000000 |
| url | 与emojiId二选一，HTTPS、最多512个UTF-16单位 | https://example.com/a.png |
| emojiId | 与url二选一，有效全局图片ID | 1790000000002 |
| name | 可选，trim后最多64个UTF-16单位纯文本，可空 | 收藏 |
| sort | 可选32位整数，默认0；新增时不大于0则追加 | 0 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/settings/emoji-groups/1790000000000/emojis' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-add-001' \
  -H 'Content-Type: application/json' -d '{"emojiId":"1790000000002","name":"收藏"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 目标组成员 | 对象 |
| - id | 分组成员ID | 1790000000001 |
| - groupId | 目标分组ID | 1790000000000 |
| - emojiId | 全局图片ID | 1790000000002 |
| - name | 本组成员名称 | 收藏 |
| - sort | 本组排序 | 1 |
| - url | 完整图片地址 | https://example.com/a.png |

> 自定义分组添加时同时加入全部分组；缺少全部分组时自动创建。重复添加返回原成员，保留原名称/排序，并补齐缺少的全部分组副本。相同URL按完整路径与query区分大小写。名称不能包含控制字符或HTML标签。

##### 修改分组图片表情

`PUT /api/v3/me/settings/emoji-groups/{groupId}/emojis/{itemId}`

修改当前分组成员名称和排序。需要 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| groupId | 路径参数，本人分组ID | 1790000000000 |
| itemId | 路径参数，该组成员ID，即GET返回的id | 1790000000001 |
| name | 可选，trim后最多64个UTF-16单位纯文本，省略或空字符串设为空 | 新名称 |
| sort | 可选32位整数，省略设为0，可负数或并列 | -1 |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/me/settings/emoji-groups/1790000000000/emojis/1790000000001' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-update-001' \
  -H 'Content-Type: application/json' -d '{"name":"新名称","sort":-1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 修改后成员 | 对象 |
| - id | 分组成员ID | 1790000000001 |
| - groupId | 分组ID | 1790000000000 |
| - emojiId | 全局图片ID | 1790000000002 |
| - name | 修改后名称 | 新名称 |
| - sort | 修改后排序 | -1 |
| - url | 完整图片地址 | https://example.com/a.png |

> 仅修改该分组成员，不同步改其他组同图片的名称/排序。itemId是分组成员ID，不是emojiId。

##### 移出分组图片表情

`DELETE /api/v3/me/settings/emoji-groups/{groupId}/emojis/{itemId}`

移出本人分组成员。需要 Bearer Access Token（settings.write）及 Idempotency-Key，无需正文。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| groupId | 路径参数，本人分组ID | 1790000000000 |
| itemId | 路径参数，该组成员ID | 1790000000001 |

请求示例：

```bash
curl -X DELETE 'https://fishpi.cn/api/v3/me/settings/emoji-groups/1790000000000/emojis/1790000000001' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-remove-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 移除结果 | 对象 |
| - id | 成员ID | 1790000000001 |
| - groupId | 目标组ID | 1790000000000 |
| - deleted | 已移除 | true |

> 从自定义分组移出仅影响该组；从全部分组移出会同步移出本人所有分组。不会删除其他用户成员或已有分享。同键重试返回原结果；新键操作不存在成员返回404。

#### API v3 表情包目录

目录仅展示审核通过的公开表情包。投稿时提交分组快照，随后编辑来源分组不更新这份快照。图片须使用韵图公开地址。添加完全免费，存入账号的收藏分组。撤回后停止继续提供预览和添加，已添加的副本仍可使用。经典站管理员在 `/admin/emoji-market` 审核。

##### 分页浏览公开表情包

`GET /api/v3/emoji-market`

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最多 50 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 分页结果 | {} |
| - list | 已上架表情包 | [] |
| -- id | 表情包 ID | 1770000000123 |
| -- name | 表情包名称 | 示例表情包 |
| -- count | 图片总数 | 8 |
| -- submittedAt | 投稿时刻，Unix 毫秒 | 1770000000123 |
| - pagination | 分页信息，含 p、size、total、pageCount | {} |

##### 预览公开表情包

`GET /api/v3/emoji-market/{packId}`

| Key | 说明 | 示例 |
| --- | --- | --- |
| packId | 表情包 ID | 1770000000123 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 表情包详情，包含公开目录中同样的单项字段 | {} |
| - items | 图片数组，按原分组顺序展示 | [] |
| -- name | 名称，可以为空字符串 | 示例 |
| -- url | 图片 URL | https://file.fishpi.cn/demo/example.png |

下架、待审及不存在的表情包均返回 404。

##### 查询本人的投稿

`GET /api/v3/me/settings/emoji-market-submissions`

第一方网站凭据，要求 `profile.read`。分页使用 `p` 和 `size`，格式同公开目录。每项另有 `groupId` 和 `status`。状态为 `pending`、`approved`、`rejected` 或 `withdrawn`。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最多 50 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 分页结果 | {} |
| - list | 本人的投稿记录 | [] |
| -- id | 投稿 ID | 1770000000123 |
| -- groupId | 来源分组 ID | 1770000000012 |
| -- name | 投稿的表情包名称 | 示例表情包 |
| -- count | 图片数 | 8 |
| -- submittedAt | 投稿时刻，Unix 毫秒 | 1770000000123 |
| -- status | 当前投稿状态 | pending |
| - pagination | 分页信息，含 p、size、total、pageCount | {} |

##### 提交本人的自定义表情分组

`POST /api/v3/me/settings/emoji-groups/{groupId}/market-submissions`

第一方网站凭据，要求 `settings.write`。请求体为空或 `{}`。若同一组已有待审或已上架的投稿，则返回该投稿 ID。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次投稿重试沿用 | REQUEST_KEY |
| groupId | 本人的自定义分组 ID | 1770000000012 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 投稿 ID，当前状态请重新读取本人的投稿 | 1770000000123 |

##### 添加上架表情包

`POST /api/v3/me/settings/emoji-market/{packId}/import`

第一方网站凭据，要求 `settings.write`。请求体为空或 `{}`。成功后读取当前分组列表。无法确认结果时，用原标识重试。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次添加重试沿用 | REQUEST_KEY |
| packId | 表情包 ID | 1770000000123 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 添加回执 | {} |
| - groupId | 新分组 ID | 1770000000456 |
| - groupName | 新分组名称 | 示例表情包 |
| - emojiCount | 已添加图片数 | 8 |
| - sourceGroupName | 原表情包名称 | 示例表情包 |

##### 撤回本人的投稿

`DELETE /api/v3/me/settings/emoji-market-submissions/{packId}`

第一方网站凭据，要求 `settings.write`。待审和已上架的投稿均可撤回。相同投稿重复撤回返回相同状态。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| packId | 本人的投稿 ID | 1770000000123 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 投稿 ID | 1770000000123 |
| data.status | 撤回状态 | withdrawn |

#### API v3 邮件提醒

以下接口仅限第一方网站。读取需要 `profile.read`，其他操作需要 `settings.write`。使用当前绑定并已在此验证的邮箱。未读消息会合并提醒，邮件只包含站内查看入口。配置和邮箱验证状态不对外公开。

##### 获取邮件提醒设置

`GET /api/v3/me/settings/notification-email`

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 当前邮件提醒设置 | {} |
| - emailAvailable | 账号已绑定可用邮箱 | true |
| - verified | 当前邮箱已完成提醒验证 | true |
| - replies | 通知帖子评论及评论回复 | true |
| - mentions | 通知帖子、评论或聊天室的 @ 提醒 | false |
| - messages | 通知私信 | false |

##### 保存邮件提醒设置

`PUT /api/v3/me/settings/notification-email`

提交以下三个开关。打开任意开关前需要验证邮箱，否则返回 409。响应与查询设置相同。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| replies | 是否提醒帖子评论及评论回复 | true |
| mentions | 是否提醒 @ | false |
| messages | 是否提醒私信 | false |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 当前邮件提醒设置 | {} |
| - emailAvailable | 已绑定可用邮箱 | true |
| - verified | 当前邮箱已通过提醒验证 | true |
| - replies | 回复提醒是否开启 | true |
| - mentions | @ 提醒是否开启 | false |
| - messages | 私信提醒是否开启 | false |

##### 发送邮件验证证明

`POST /api/v3/me/settings/notification-email/verification`

向本人当前绑定地址发送验证码。请求体为空或 `{}`。没有可用邮箱或已验证时返回 409，频繁申请返回 429。如果是否寄出尚无法确认，请先检查邮箱。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.sent | 邮件服务已接受验证码邮件 | true |

##### 验证当前邮箱

`POST /api/v3/me/settings/notification-email/verify`

验证码为大小写敏感的 16 位字符串，10 分钟内有效。响应与查询设置相同。修改绑定邮箱后需重新验证。

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| code | 邮件中的验证码 | VERIFICATION_CODE |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 当前邮件提醒设置 | {} |
| - emailAvailable | 已绑定可用邮箱 | true |
| - verified | 当前邮箱已通过提醒验证 | true |
| - replies | 回复提醒是否开启 | true |
| - mentions | @ 提醒是否开启 | false |
| - messages | 私信提醒是否开启 | false |

#### API v3 图片表情分享与迁移

##### 分享图片表情分组

`POST /api/v3/me/settings/emoji-groups/{groupId}/shares`

生成本人自定义分组的分享快照。需要 Bearer Access Token（settings.write）及 Idempotency-Key，无需正文。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| groupId | 路径参数，本人自定义分组ID | 1790000000000 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/settings/emoji-groups/1790000000000/shares' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-share-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 分享结果 | 对象 |
| - shareCode | 分享码 | ABCDEFGH1234 |
| - groupName | 快照分组名 | 摸鱼 |
| - emojiCount | 快照内不同图片数 | 12 |
| - createdTime | 创建时间，毫秒 | 1790000000000 |

> 仅非空自定义组可分享。快照不随来源组修改或删除失效，分享码长期有效；持码用户可导入。任一图片地址、名称或状态不符合规则时整批422，不生成分享码。

##### 导入图片表情分享

`POST /api/v3/me/settings/emoji-group-imports`

从分享快照创建本人独立分组，并加入全部分组。需要 Bearer Access Token（settings.write）及 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| shareCode | 分享码，忽略首尾空白及字母大小写 | ABCDEFGH1234 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/settings/emoji-group-imports' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-import-001' \
  -H 'Content-Type: application/json' -d '{"shareCode":"ABCDEFGH1234"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 导入结果 | 对象 |
| - groupId | 新分组ID | 1790000000001 |
| - groupName | 新分组名，重名时添加导入后缀 | 摸鱼-导入 |
| - emojiCount | 实际不同图片数 | 12 |
| - sourceGroupName | 分享时的分组名 | 摸鱼 |

> 每个新幂等键创建独立组；相同键重试返回同组。同名依次追加-导入、-导入2等，名称总长不超过64个UTF-16单位。任一地址、名称、结构或图片状态无效，整批422且不创建组。来源组删除不影响快照。

##### 迁移历史图片表情

`POST /api/v3/me/settings/emoji-migrations`

将本人历史云表情复制到全部分组，保留历史云数据及已有成员。需要 Bearer Access Token（settings.write）及 Idempotency-Key，无需正文。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| 无 | 使用本人历史数据 | — |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/me/settings/emoji-migrations' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: emoji-migrate-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 迁移结果 | 对象 |
| - groupId | 全部分组ID | 1790000000000 |
| - processedCount | 本次历史数据中不同图片地址数 | 12 |
| - addedCount | 实际新加入全部分组的成员数 | 8 |

> 已有成员保留名称和排序。相同键重试返回原结果；使用新键再次迁移时，已存在成员不重复增加。无历史数据或空数组返回409；任一历史项无效则整批422，不部分迁移。

#### API v3 客户端下载目录

`GET /api/v3/client-downloads` 可选 Bearer，已认证请求使用 `content.read`。返回 `{list}`，每项含 `id,name,icon,group,status,authors,recommended,sortOrder`。仅 `active` 包含 `links`，已下架 `retired`、即将推出 `comingSoon` 均不返回下载地址。分组有 `desktop`、`mobile`、`tools`、`terminal`、`more`。

### 游戏

#### v3 游戏云存档

##### 获取游戏存档目录

`GET /api/v3/game-save-options`

获取当前支持云存档的游戏，需要 Bearer 访问令牌及 `activity.read`。首批仅支持 Evolve，每人每游戏一个槽。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/game-save-options' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 结果对象 | {} |
| - list | 游戏目录 | [] |
| -- gameId | 游戏标识，区分大小写 | evolve-save |
| -- name | 游戏名称 | Evolve |
| -- dataFormat | 存档格式 | string |
| -- maxLength | 最大UTF-16长度 | 500000 |
| -- maxBytes | 最大UTF-8字节数 | 2097152 |
| -- legacyMigration | 是否支持显式迁移旧存档 | true |

> 目录不包含排行榜计分、图片表情或其他云数据。Evolve 的完整存档标识是 evolve-save，40 是排行榜摘要。

##### 读取本人游戏存档

`GET /api/v3/me/game-saves/{gameId}`

读取本人的当前存档，需要 Bearer 访问令牌及 `activity.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| gameId | 路径参数，目录中的游戏标识 | evolve-save |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/game-saves/evolve-save' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 当前存档 | {} |
| - gameId | 游戏标识 | evolve-save |
| - revision | 当前版本，首次保存为1 | 1 |
| - updatedAt | 最近保存时间，毫秒时间戳 | 1792857600000 |
| - byteLength | 存档UTF-8字节数 | 4 |
| - sha256 | 存档UTF-8内容的SHA-256，小写十六进制 | 64位摘要 |
| - data | 原始存档字符串 | AAA= |

> 没有新存档返回404；仅存在旧存档时，请显式迁移。未知游戏返回422。内容原样返回，不去除空白或处理HTML；客户端应交给相应游戏导入，不作为HTML展示。

##### 保存本人游戏存档

`PUT /api/v3/me/game-saves/{gameId}`

保存或覆盖当前存档，需要 Bearer 访问令牌及 `activity.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次保存重试保持不变 | evolve-save-001 |
| Content-Type | 请求头 | application/json |
| gameId | 路径参数 | evolve-save |
| data | 有效Unicode字符串；可空，原样保存；最多500000个UTF-16单位，且UTF-8不超过2097152字节 | AAA= |
| expectedRevision | 必需的整数，首次保存为0；覆盖时使用最近读取的版本，范围0至9007199254740991 | 0 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/me/game-saves/evolve-save' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Idempotency-Key: evolve-save-001' \
  --header 'Content-Type: application/json' \
  --data '{"data":"AAA=","expectedRevision":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本次保存结果，不包含存档正文 | {} |
| - gameId | 游戏标识 | evolve-save |
| - revision | 本次提交后的版本 | 1 |
| - updatedAt | 本次保存时间，毫秒时间戳 | 1792857600000 |
| - byteLength | 存档UTF-8字节数 | 4 |
| - sha256 | 存档SHA-256，小写十六进制 | 64位摘要 |

> 每次成功保存递增版本。版本不符返回409，请重新读取并由用户决定是否覆盖；不要自动覆盖冲突。同一幂等键和相同参数返回原结果，不再次写入；不同参数复用同一键返回409。重试返回的是该次保存结果，不代表当前最新版本。错误JSON返回400，错误Content-Type返回415，字符串或版本不合法返回422；请求体最多4MiB，超过返回413。没有删除、备份版本或计分能力。

##### 迁移本人旧游戏存档

`POST /api/v3/me/game-saves/{gameId}/migrations`

将本人唯一的一份旧存档复制到尚未建立的新槽，需要 Bearer 访问令牌及 `activity.write`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头，同一次迁移重试保持不变 | evolve-migrate-001 |
| Content-Type | 发送空对象 `{}` 时使用 application/json；请求体可省略 | application/json |
| gameId | 路径参数 | evolve-save |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/me/game-saves/evolve-save/migrations' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Idempotency-Key: evolve-migrate-001' \
  --header 'Content-Type: application/json' --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 迁移结果，不包含存档正文 | {} |
| - gameId | 游戏标识 | evolve-save |
| - revision | 初始版本 | 1 |
| - updatedAt | 迁移时间，毫秒时间戳 | 1792857600000 |
| - byteLength | 存档UTF-8字节数 | 4 |
| - sha256 | 存档SHA-256，小写十六进制 | 64位摘要 |
| - migrated | 已迁移 | true |

> 请求体可以为空或{}，不得传入其他字段。旧存档缺失返回404，存在多条旧记录或已有新存档返回409，不自动挑选或覆盖；旧内容不符合上述字符串规则返回422。迁移保留旧记录，同键重试返回原迁移结果，也不会覆盖后来保存的内容。

> 旧 POST /api/cloud/get、POST /api/cloud/sync 对 evolve-save 共用当前存档：旧读取优先返回新槽，无新槽时仍读取旧内容；旧保存保留无版本覆盖语义，每次成功也递增版本，正常code/msg/data字段保持。登记游戏的旧保存必须使用application/json，缺失或错误类型按旧错误格式返回；其他cloud键和旧读取保持原链路。

#### 游园币钱包（宠物目录 v4）

`GET /api/v3/me/pet` 的 `catalogVersion=4` 与 `GET /api/v3/pets/catalog` 的 `version=4`、`activityVersion=6` 配套。以下各批记录中的旧金额按 1 宠物币兑 10 游园币换算。接口直接返回游园币整数，客户端原样显示。本人聚合沿用 `wallet.coins`、`income.{date,earned,remaining,limit}`；活动成本、预期和实际收益、操作日志的金额采用相同单位。未领养的用户也能读到自己的已有游戏余额。

首次领养奖励 1,000，基础口粮 50，兼职计划薪酬 120，每账号每日活动收益上限 600，重新领养 5,120。消费不会增加当日可赚额度。跨日兼职按出发时冻结的薪酬和领取当日剩余额度结算。已用额度及已领取记录一起换算，重放已确认命令仍返回原回执。积分商品仍用站点积分计价。

#### 宠物家园（第一批）

以下接口需要当前第一方 V3 Bearer；不支持 Cookie 或旧 apiKey。两项读取使用 `profile.read`，五项写入使用 `settings.write`，写入需 `Idempotency-Key`。

- `GET /api/v3/pets/catalog`：四种宠物、食品价格、规则及目录版本。
- `GET /api/v3/me/pet`：本人宠物、宠物币、背包、今日补给与活动状态。未领养返回 `pet:null`，读取不创建账号。
  精力低于 15 且空闲满 2 小时后自动休息。还未到时可返回可选的 `pet.autoRestAt`（Unix 毫秒），到时沿用原 `activity.kind=rest`。离线时按应开始休息的时刻结算，活动进行中和待领取时优先显示原活动。
- `POST /api/v3/me/pet/adoption`：`{speciesId,name}`，每账号免费领养一次；名字为 1～12 个可见字素。
- `PUT /api/v3/me/pet/name`：`{petId,name}`，修改当前宠物名字。
- `POST /api/v3/me/pet/actions`：`{petId,action,itemId?}`；action 为 `feed/water/pet/play/rest/wake`，仅 feed 需要 `itemId:"food"`。
- `POST /api/v3/me/pet/supplies`：`{expectedDate}`，上海自然日日期 `YYYY-MM-DD`，每日一次。兼容旧客户端，仍返回原写回执并更新领取状态，游园币和口粮发放已停止。`dailySupply.coins` 和 `dailySupply.food` 是保留的旧字段。
- `POST /api/v3/me/pet/purchases`：`{petId,itemId:"food",quantity,catalogVersion}`，数量 1～20，服务端核价及扣宠物币。

领养、重新领养和改名都会审核填写的名字。审核未通过返回 HTTP 422（`content_rejected`），审核暂不可用返回 HTTP 503；这两种情况均不保存宠物变更或扣费。已提交的原键回执可直接恢复。

写回执只包含 `{operation,petId,committedAt}`，客户端再读取聚合状态，不把旧回执当当前余额。未知结果使用原内容和原键恢复，不自动创建另一笔消费。

#### 宠物互动小院

`GET /api/v3/me/pet` 在有在养宠物时还可返回 `courtyard`，包含版本 `revision`、当前布景 `scene`、是否持有雨夜 `rainOwned`、价格 `rainPrice`、已摆放的收藏 ID 数组 `placed` 和相框中当前宠物的姿态 `pose`（可为 null）。小院归账号，换宠后原宠物的姿态不会显示在新宠物身上。

- `POST /api/v3/me/pet/courtyard` 保存小院。第一方 `settings.write`，携带 `Idempotency-Key`。请求体含 `petId,revision,action,value`。摆上或收起用 `place/remove` 加已有收藏 ID，拍照用 `pose` 加 `idle/play/sleep`，换景用 `scene` 加 `yard/rain`。购买雨夜用 `buy` 加 `rain` 和已确认的整数 `price`。购买成功在同一事务扣游园币并换上布景。回执给出操作、值、实际扣币和新版本。写后重读本人状态，旧版本返回 409。
- `GET /api/v3/me/pet/courtyard/receipt` 使用第一方 `profile.read` 和原 `Idempotency-Key`，只查原操作。未找到返回 `{status:"not_found"}`，已成返回 `{status:"completed",receipt}`。未成交的购买须重新确认。

#### 宠物外出与学校（第二批）

继续使用上述本人第一方授权与幂等写入。

- `POST /api/v3/me/pet/activities`：`{petId,kind:"outing"|"course",entryId,activityVersion}`，开始三地点或六课程之一，费用/时长/成果由服务端冻结。
- `POST /api/v3/me/pet/activities/claim`：`{petId,activityId}`，服务器计时到期后领取冻结成果。正在活动及待领取都占用唯一活动槽，不允许照顾/休息覆盖。

本人状态 `pet.skills[]` 对每项技能返回等级 `level`、总经验 `experience` 及 `experienceBreakdown`。其中 `home` 是家园已领取的学习经验，`practice` 是历练已获得的技能经验，两者之和等于总经验。`source` 为 `boss`（首领个人奖励）、`encounter`（有奖奇遇）或 null（本物种的此技能只能在家园学习）。`remaining` 为目前还能通过历练取得的点数，有来源时按 `max(0, 2 × floor(home / 10) − practice)` 计算，无来源时为 0。各技能独立，额度不按天重置，旧版服务可省略整个明细。

目录新增独立 `activityVersion`、六项 `skills`、`places`、`courses`。本人聚合增加 `pet.skills`，新活动包含 `id/kind/entryId/name/startedAt/endsAt/status/cost/rewards`，status 为 `running/claimable`。读取不发奖。写回执为 `{operation,petId,activityId,committedAt}`，operation 为 `activity-start/activity-claim`。

#### 宠物见习工作与活动日志（第三批）

- `GET /api/v3/me/pet/activities`：第一方本人 `profile.read`。`kind=all|outing|course|work`，`p=1..10000`，`size=1..50`（缺省10），按开始时间/ID倒序，返回 `{serverNow,list,pagination:{page,pageSize,total,pageCount}}`。日志分别提供冻结 `rewards` 与 `actualRewards`，旧记录实际成果未知为 null。

原活动开始接口新增 kind=work，继续原幂等与领取协议。目录 activityVersion 升2，新增六工作及技能解锁条件、incomeRules；本人状态新增 income 与 pet.jobs。六工作均20分钟、对应技能经验10解锁，计划薪酬12宠物币/熟练度10。账号每日工作产币上限60，按上海领取日实际剩余额度结算。

#### 宠物进阶探索、配方与统一日志（第四批）

仍仅本人第一方 Bearer；读取 `profile.read`，写入 `settings.write` 与 `Idempotency-Key`。目录 `version=2`、`activityVersion=3`，旧开始活动的快照不重新核价或改奖。

- `GET /api/v3/pets/catalog`：新增三个进阶地点、`recipes`、永久 `collections` 与扩展 `items`。活动目录统一 `requirements:[{skillId,experience}]`；工作仍保留原 `requirement`。所有 `rewards` 新增 `items:[{itemId,quantity}]`。
- `GET /api/v3/me/pet`：库存投影全部已知物品，未持有为 0；新增账号永久收藏 `collections:[{id,unlockedAt}]`。
- `POST /api/v3/me/pet/actions`：`feed` 可传食品 `itemId`；`water` 不传 `itemId` 仍免费饮水，传 `spring-water` 消费饮料。材料不能当食品或饮料使用。六种日常照顾均记入照顾日志。
- `POST /api/v3/me/pet/purchases`：仍为 `{petId,itemId,quantity,catalogVersion}`，数量 1～20；只有目录 `price` 非 null 的物品可购买，服务端核价及扣宠物币。
- `POST /api/v3/me/pet/crafts`：`{petId,recipeId,catalogVersion}`。空闲且技能达标后，原子扣材料与宠物币、解锁永久收藏；同收藏每账号仅一次。写回执继续为 `{operation:"craft",petId,committedAt}`，客户端确认后读取聚合状态。
- `GET /api/v3/me/pet/journal?kind=all&p=1&size=10`：统一本人计时活动和照顾/制作/购买事件。`kind=all|outing|course|work|care|craft|purchase`，`p=1..10000`、`size=1..50`；返回 `{serverNow,list,pagination:{page,pageSize,total,pageCount}}`。按事件时间/ID 倒序分页，旧 `/activities` 仍保留计时活动列表。

日志条目是联合类型：`recordType:"activity"` 保留原活动历史字段；`recordType:"event"` 包含 `{id,petId,kind,action,name,occurredAt,itemChanges:[{itemId,quantity}],coinsDelta,effects:{hunger,water,mood,energy,experience,friendship},collectionId}`。`quantity` 与 `coinsDelta` 为有符号实际变化；前四个效果允许小数且在 -100～100，经验与亲密度为非负整数。效果在离线结算之后计算，只记录本次操作净变化；非制作事件 `collectionId=null`。不回填此前未记录的照顾行为。

新增冲突包括 `409 skill_required`、`collection_owned`、`not_enough_items`；沿用 `catalog_changed`、`pet_resting`、`pet_busy`、`not_enough_coins` 等原语义。未知物品/配方或错误使用类别为 422，服务暂不可用为 503，均不自动二次消费。

#### 宠物进阶课程、事件链与重新领养（第五批）

目录 `version=3`、`activityVersion=4`。新增六门进阶课，沿原 course 活动开始及领取接口；同技能经验需 ≥20，30 分钟、10 宠物币，成果为 30 宠物经验/20 对应技能/5 心情，具体消耗见目录。旧冻结活动保持原成果。

- `GET /api/v3/pets/catalog` 新增 `stories:[{id,name,description,steps:[{id,description}],rewards:{items:[{itemId,quantity}]}}]` 与 `readoptionRules:{coins:512}`。
- `GET /api/v3/me/pet` 新增 `stories:[{id,completedSteps,status,completedAt,claimedAt}]`，status 为 active/claimable/claimed；未完成/未领取时间为 null。三步顺序按真实照顾动作或活动领取推进，不追溯旧历史，不接受客户端自报进度。
- `POST /api/v3/me/pet/stories/claim`：`{petId,storyId,catalogVersion}`。本人空闲后显式领完整事件链的一次性物品奖励；回执 `{operation:"story-claim",petId,storyId,committedAt}`。新增 `story_incomplete`、`story_claimed` 冲突。
- `POST /api/v3/me/pet/readoption`：`{petId,speciesId,name,catalogVersion,resetAccepted:true}`。空闲且余额充足后扣 512 宠物币，原宠物归档、新 ID 从初始状态开始，不发首奖；回执 `{operation:"readoption",petId:"新ID",previousPetId:"旧ID",committedAt}`。账号钱包、背包、收藏、补给、每日成长次数、收入预算、事件进度及原互动冷却保留，旧成长和活动记录不删。
- `GET /api/v3/me/pet/journal` 新增 kind=story/readoption。事件奖励为正向物品、零币；重新领养为负 512 币、无物品变化，effects 均为零，不伪造成长增减。旧日志字段不变。

领奖和重新领养均需要第一方本人 `settings.write` 和 `Idempotency-Key`。使用原键和原内容重试会返回原回执，随后请重新读取当前状态。

#### 宠物成长规则与活动数值（第六批）

`GET /api/v3/pets/catalog`

沿原认证与目录响应，`version` 仍为 3，`activityVersion` 升为 5。新开始的广场散步获得 5 宠物经验；六门进阶课各获得 45 宠物经验、30 对应技能经验。其他成果、成本和时长不变；旧活动按出发时保存的成果领取，不补差或追溯修改历史。

响应增加：

| Key | 说明 | 示例 |
| --- | --- | --- |
| growthRules | 宠物成长规则 | object |
| - experiencePerLevel | 每一级需要的经验 | 100 |
| - maxLevel | 显示的最高等级 | 30 |
| - careExperience | 当日成长次数内，每次成功照顾的经验 | 10 |
| - careFriendship | 当日成长次数内，每次成功照顾的亲密度，上限 100 | 2 |

> 成长照顾包括喂食、饮水、抚摸、玩耍；休息和醒来不增加经验或亲密度。每日次数继续读取 `rules.growthDailyLimit`，超过次数仍能照顾宠物。等级为 `min(maxLevel,1+floor(experience/experiencePerLevel))`，满级后仍保留实际累计经验。工作收入查询 `income`，消费不会恢复当天工作收入额度。

> 客户端兼容旧后端时，可以将 `growthRules` 作为可选字段；缺少时不应猜测下一级进度。开始新活动应使用当前返回的 `activityVersion`，原成功命令仍使用原请求和原幂等键恢复。

#### 宠物咖啡（第一方）

- `GET /api/v3/me/pet/coffee` 需要 `profile.read`，返回 `{product,enabled,price,version,today,dailyLimit,remaining,energy,balance}`。`product` 为 `coffee`，`price` 和 `balance` 为整数，单位为站点积分，`today` 是北京时间日期。默认售价 64 积分，每个账号每天三次。
- `POST /api/v3/me/pet/coffee` 需要 `settings.write` 和 `Idempotency-Key`。提交 `{petId,expectedDate,version}`，使用上次读取的日期和商品版本。购买立即恢复至多 30 精力（上限 100），需当前宠物空闲且精力未满。成功回执为 `{operation:"coffee",petId,committedAt}`。扣积分、恢复精力、扣当日次数、积分流水及活动日志一并提交。同键同内容重放返回原回执，客户端成功后重新读取当前状态和咖啡信息。
- 当前日期、售价版本变化或商品下架分别返回 409（`date_changed`、`coffee_price_changed`、`coffee_off_sale`）。用完次数、余额不足或满精力也返回 409（`coffee_daily_limit`、`insufficient_points`、`already_full`）。拒绝时不扣积分或次数。

#### v3 宠物账号保护

本节三个接口仅接受当前本人第一方 V3 Bearer，均要求 `settings.write`；不接受页面 Cookie、旧 apiKey 或第三方令牌。

写请求返回 `429 pet_rate_limited` 时，按 `Retry-After` 等待。返回 `403 pet_verification_required` 时，请为原操作申请验证。

验证后由用户继续原操作，重试沿用原请求体及原 `Idempotency-Key`。

##### 读取本人宠物操作保护状态

`GET /api/v3/me/pet/risk`

在操作被限流或要求验证后显式读取当前状态，不需要定时轮询。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer，需 settings.write | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/risk' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 当前账号的保护状态 | {} |
| - serverNow | 服务端当前毫秒时间戳 | 1794528000000 |
| - retryAt | 业务冷却截止毫秒时间戳，0 表示没有业务冷却；传输额度另按 Retry-After 等待 | 1794528060000 |
| - verificationRequired | 后续原命令是否需要安全验证 | true |

> 客户端用 `serverNow` 换算本机倒计时；`retryAt` 已过期不代表某个业务命令一定可以成功，资格、余额和活动状态仍由原写接口复核。没有有效 Bearer 返回 401，缺少权限或非第一方返回 403，存储暂不可用返回 503。

##### 为被拦截的原命令申请验证

`POST /api/v3/me/pet/risk/challenge`

只接受已在宠物写接口登记的原命令。响应不执行该命令，不扣款、不发奖；不用为此接口另外创建业务幂等键。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer，需 settings.write | Bearer ACCESS_TOKEN |
| operation | 原命令服务端类别，见下方说明 | purchase |
| idempotencyKey | 原写请求的 Idempotency-Key，1～128 位字母、数字、点、下划线、冒号或连字符 | pet-buy-001 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/risk/challenge' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"operation":"purchase","idempotencyKey":"pet-buy-001"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 与原命令绑定的挑战 | {} |
| - operation | 原命令类别 | purchase |
| - idempotencyKey | 原业务幂等键 | pet-buy-001 |
| - serverNow | 服务端当前毫秒时间戳 | 1794528000000 |
| - challengeId | 挑战标识，与当前账号及原命令绑定 | CHALLENGE_ID |
| - expiresAt | 未验证时为挑战到期时间，已验证时为原命令授权到期时间 | 1794528300000 |
| - verified | 该原命令是否已经验证成功，用于恢复丢失的验证回执 | false |
| - provider | 验证提供方 | geetest4 |
| - captchaId | 极验公开组件 ID，不是服务端密钥 | CAPTCHA_ID |

> `operation` 可为 `adoption/readoption/story-claim/name/action/supplies/purchase/craft/activity-start/activity-claim`，对应原宠物写接口的操作，不使用复数 URL 片段作为操作名。

> 原操作无需验证或无法申请时返回 `409 pet_challenge_unavailable`。收到 429 时请等待，503 时稍后重试。返回 `verified=true` 时可继续原操作。

##### 提交宠物操作验证证明

`POST /api/v3/me/pet/risk/verify`

提交极验组件生成的证明；验证通过只授权被冻结的原命令，不自动执行任何宠物操作。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer，需 settings.write | Bearer ACCESS_TOKEN |
| challengeId | 上一步返回的挑战标识 | CHALLENGE_ID |
| captcha | JSON 字符串，仅含下述四个字符串字段，总计不超过 4096 UTF-8 字节 | JSON 字符串 |
| - lot_number | 极验批次号，同批次不能用于别的账号或挑战 | LOT_NUMBER |
| - captcha_output | 极验返回的验证结果 | CAPTCHA_OUTPUT |
| - pass_token | 极验返回的证明令牌 | PASS_TOKEN |
| - gen_time | 极验生成时间，秒级时间戳字符串；不得由客户端伪造当前时间 | 1794528000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/risk/verify' \
  --header 'Authorization: Bearer ACCESS_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"challengeId":"CHALLENGE_ID","captcha":"{\"lot_number\":\"LOT_NUMBER\",\"captcha_output\":\"CAPTCHA_OUTPUT\",\"pass_token\":\"PASS_TOKEN\",\"gen_time\":\"1794528000\"}"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 原命令验证结果 | {} |
| - operation | 原命令类别 | purchase |
| - idempotencyKey | 原业务幂等键 | pet-buy-001 |
| - verified | 验证是否成功，成功为 true | true |
| - serverNow | 服务端当前毫秒时间戳 | 1794528000000 |
| - expiresAt | 原命令验证授权的到期时间（毫秒时间戳） | 1794528900000 |

> 证明格式有误返回 `422 invalid_request`，验证失败返回 `422 invalid_captcha`。挑战失效返回 `409 pet_challenge_expired`，请重新申请。请求过频返回 429，验证服务暂不可用返回 503。

> 验证回执丢失时，为同一原命令重新申请挑战并查看 `verified`。用户继续时沿用原操作、请求体及幂等键。写入成功后重新读取当前状态。

##### 读取普通喂食与饮水的可核对时间

`GET /api/v3/me/pet`

沿原本人第一方 `profile.read` 授权读取聚合状态；新增可选 `pet.careAvailableAt`，既有字段及业务规则不变。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer，需 profile.read | Bearer ACCESS_TOKEN |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet' \
  --header 'Authorization: Bearer ACCESS_TOKEN'
```

响应字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 原宠物聚合状态 | {} |
| - serverNow | 服务端当前毫秒时间戳 | 1794528000000 |
| - pet | 本人宠物，未领养仍为 null | {} |
| -- careAvailableAt | 基于当前真实小数状态计算的普通照顾可核对时间 | {} |
| --- feed | 普通口粮达到有效喂食阈值的毫秒时间戳 | 1794529800000 |
| --- water | 免费饮水达到有效操作阈值的毫秒时间戳 | 1794529200000 |

> 时间小于或等于 `serverNow` 表示已达到对应状态阈值，不保证库存、活动、休息、账号保护等其他条件也满足。客户端到点合并一次状态读取，不能直接衰减或改写权威快照，不进行轮询；旧后端缺少该字段时保持兼容。扩展食品、饮料仍按实际物品效果和原写接口判断。

##### 聊天消息宠物状态

旧版网页聊天室普通消息及 V3 普通聊天消息可以带有可选字段 `petStatus: {name, state, level?, speciesId?, petId?}`。这是发言时的公开展示快照，包含宠物昵称、状态类别、等级、品种 ID 和宠物 ID。旧快照可能缺少等级或品种；品种取值为 `momota`、`hexiaotun`、`yubingmiao`、`paixiaoyu`。状态值为 `idle`（空闲）、`rest`（休息中）、`outing`（外出中）、`course`（上课中）、`work`（兼职中）、`claimable`（待领取）。未领养、历史消息没有快照或无法取得宠物数据时省略字段。客户端无需另外请求宠物资料。

#### 宠物乱斗

以下为第一方本人资源。读取需要 Bearer 和 `profile.read`，写入需要 Bearer、`settings.write` 与 `Idempotency-Key`。正式开战和强化要求当前宠物达到 Lv.10。本人仍可读取重新领养前的战报。

##### 查询乱斗状态与强化目录

`GET /api/v3/me/pet/brawl`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 第一方网站访问令牌 | `Bearer ACCESS_TOKEN` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人乱斗状态 | `{}` |
| - petId / species | 当前宠物 ID、物种 ID，未领养时均为 null | `"1794000000000"` / `"hexiaotun"` |
| - level / minLevel | 当前宠物等级、参战最低等级，未领养时 level 为 0 | `10` / `10` |
| - version / materials | 当前乱斗规则版本、本人历练材料余额 | `2` / `20` |
| - stages / unlocked / cleared | 关卡总数、最高可挑战关卡、已推进的关卡数 | `3` / `1` / `0` |
| - rewardCount / rewards | 今日已获得闯关奖励的场次、按场次发放的材料数量 | `0` / `[5,5,10]` |
| - levels | 按武器 ID 分别记录的强化等级 | `{"SPOON":4,"LOTUS":0}` |
| - equipmentCatalog | 当前物种可装备的 `weapons` 和 `skills` | `{}` |
| -- weapons[] / skills[] | 条目含 `id`、`name`、`effect` 和 `exclusive`（是否物种专属） | `{"id":"LOTUS","name":"莲蓬锤","effect":"第 5、8 回合各加伤 4","exclusive":true}` |
| - costs | 按当前武器等级索引的升一级材料费用；版本 2 共 20 项 | `costs[0]=3` |
| - growth | 按强化等级索引，从 +0 开始；版本 2 共 21 项 | `growth[4].maxHp=10080` |
| -- level / maxHp / attack | 强化等级、开场生命、基础伤害；生命和伤害均以百分之一 HP 为单位 | `4` / `10080` / `908` |
| -- weapon / skill / gearHp / gearAttack | 目录条目的示例配装与零值装备增益；本人实际配装独立读取 `levels` 和 `gear` | `"SPOON"` / `"SPLASH"` / `0` / `0` |
| - pvp / gear | 当前报名、约战出战配置与进阶配装 | 见下文 |

版本 2 所有武器共用同一条强化曲线，每把武器独立保存等级。以下是换算成 HP 后的关键档位，完整逐级数值以 `growth` 为准。

| 等级 | 开场生命 | 基础伤害 |
| --- | ---: | ---: |
| +0 | 100.00 | 9.00 |
| +4 | 100.80 | 9.08 |
| +8 | 101.80 | 9.16 |
| +12 | 103.00 | 9.26 |
| +16 | 104.40 | 9.38 |
| +20 | 106.00 | 9.50 |

| 适用物种 | 武器 ID | 招式 ID |
| --- | --- | --- |
| 通用 | `SPOON` 小木勺、`GUARD` 软垫护腕、`FAN` 折纸扇 | `SPLASH`、`CURL`、`BREATHE` |
| `momota` 摸摸獭 | `PEBBLE` 卵石拍、`SHELL` 贝壳盾 | `COUNTER`、`DIVE` |
| `hexiaotun` 荷小豚 | `LEAF` 荷叶伞、`LOTUS` 莲蓬锤 | `SHELTER`、`CHEW` |
| `yubingmiao` 鱼饼喵 | `CLAW` 鱼饼爪套、`SLING` 小鱼弹弓 | `DOUBLE`、`RUSH` |
| `paixiaoyu` 派小鱼 | `FIN` 浪花尾鳍、`BUBBLE` 泡泡炮 | `SLIDE`、`BURST` |

> 强化只提高开场生命和基础伤害。武器与招式的触发回合及额外伤害、减伤、追击或穿透以当前 `equipmentCatalog` 为准，不随强化等级递增。写入使用真实选项 ID，跨物种使用专属选项返回 HTTP 409 `brawl_equipment_unavailable`。客户端应容许目录、配装和战报出现新增 ID。

> 版本 1 账号的武器强化等级按四倍映射到版本 2，原有神器保留。旧战报继续返回各场原始版本、等级和属性。

##### 发起陪练或正式闯关

`POST /api/v3/me/pet/brawl/matches`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| petId | 当前宠物 ID | `"1794000000000"` |
| weapon / skill | 可用武器与招式 ID | `"LOTUS"` / `"CHEW"` |
| stage / practice | 关卡号、是否陪练 | `1` / `false` |
| version | 当前乱斗版本 | `2` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/matches' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: NPC_COMMAND_KEY' \
  -H 'Content-Type: application/json' \
  -d '{"petId":"1794000000000","weapon":"LOTUS","skill":"CHEW","stage":1,"practice":false,"version":2}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 开战回执 | `{}` |
| - operation / petId / committedAt | 操作名、本人宠物 ID、提交时间（毫秒） | `"brawl-fight"` / `"1794000000000"` / `1794700000000` |
| - matchId | 已结算战报 ID | `"1794700000001"` |

> 陪练双方使用 +0 和无进阶增益的基础属性，保留选择的武器与招式，不发材料、不推进关卡。正式闯关采用当前装备，按北京时间每日前三场依次发 5、5、10 份材料，胜败均可领取。使用相同请求体和幂等键恢复回执时不会创建新对局。

##### 查询乱斗战报列表

`GET /api/v3/me/pet/brawl/matches`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| before | 可选，上一页的 `next` 游标 | `1794700000001` |
| includePvp | 可选，传 `1` 时加入随机匹配战报 | `1` |
| includeFriendly | 可选，传 `1` 时加入好友约战战报 | `1` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/matches?includePvp=1&includeFriendly=1' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人战报分页 | `{}` |
| - list | 按战报 ID 倒序，每页最多 20 条，默认仅 NPC 战报 | `[]` |
| -- id / createdAt | 战报 ID 和创建时间（毫秒） | `"1794700000001"` / `1794700000000` |
| -- mode / stage / practice / reward | 对局类型、关卡、是否陪练、本场材料奖励；随机与好友约战的后三项固定为 0、false、0 | `"friendly"` / `0` / `false` / `0` |
| -- winner | 本人视角的胜负，0 胜、1 负、-1 平 | `0` |
| -- opponentPetId / opponentSpecies | 随机匹配或好友约战的对手宠物 ID 与物种，取出战快照 | `"1794000000002"` / `"paixiaoyu"` |
| -- opponentPetName / opponentOwnerNickname | 对手宠物和主人昵称，旧快照缺失时省略 | `"派小鱼"` / `"鱼油"` |
| - next | 下一页游标，末页为 null | `null` |

> `mode` 为 `npc`、`pvp` 或 `friendly`。两个筛选开关相互独立，翻页时保留同一组开关。对手头像可按物种选取，对手资料链接可使用 `GET /api/v3/pets/{petId}/profile`，资料仍受公开可见性规则约束。

##### 查询乱斗战报详情

`GET /api/v3/me/pet/brawl/matches/{id}`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id（Path） | 战报 ID | `1794700000001` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/matches/1794700000001' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 对局结算快照 | `{}` |
| - id / createdAt / version | 战报 ID、创建时间（毫秒）、开战时规则版本 | `"1794700000001"` / `1794700000000` / `2` |
| - mode / stage / practice / reward / winner | 同战报列表含义；NPC 详情可省略 mode，客户端按 `npc` 处理 | `"friendly"` / `0` / `false` / `0` / `0` |
| - petId / species | 本人出战宠物 ID、物种 | `"1794000000000"` / `"hexiaotun"` |
| - opponentPetId / opponentSpecies | 随机匹配或好友约战的对手宠物 ID、物种 | `"1794000000002"` / `"paixiaoyu"` |
| - player / opponent | 本人和对手的出战配置 | `{}` |
| -- weapon / skill / level | 武器 ID、招式 ID、武器强化等级 | `"LOTUS"` / `"CHEW"` / `20` |
| -- maxHp / attack | 含配装增益的开场生命、基础伤害 | `10612` / `952` |
| -- gearHp / gearAttack / gear | 装备生命增益、装备基础伤害增益及可选进阶配装快照 | `12` / `2` / `{"artifact":1,"slot":0,"soul":"","rune":""}` |
| -- petName / ownerNickname | 可选出战昵称快照；主人未设置昵称时使用用户名 | `"荷小豚"` / `"鱼油"` |
| - turns | 逐行动结果，数组顺序为实际结算顺序 | `[]` |
| -- round / actor | 回合号、出手方（0 本人、1 对手） | `5` / `0` |
| -- damage / healing | 本次造成的伤害、出手方获得的治疗 | `1300` / `0` |
| -- playerHp / opponentHp | 本次行动结算后双方生命 | `6000` / `4300` |
| -- effects | 新战报包含的伤害构成，旧战报可省略 | `{}` |
| --- baseDamage | 本次基础伤害，已含配装属性和随机浮动 | `900` |
| --- criticalBonus / weaponBonus / skillBonus / followUp | 暴击、武器、招式和追击各自增加的伤害 | `0` / `400` / `0` / `0` |
| --- weaponGuard / skillGuard | 受击方的武器和招式分别提供的减伤 | `0` / `0` |
| --- penetrated / minimumBonus | 实际穿透的减伤、最低伤害补正 | `0` / `0` |
| - season | 参与赛季的实装 PvP 战报才返回的赛季号 | `1` |

> 生命、伤害、治疗及其构成均使用百分之一 HP 的整数。最终伤害等于基础伤害加各项增伤，减去武器和招式减伤，再加实际穿透和下限补正。

> 随机匹配与好友约战双方共用同一战报 ID，服务端按查看者翻转宠物、装备、胜负、行动者及双方剩余生命。伤害构成始终以该行动的实际出手方和受击方为准。第三人访问返回 HTTP 404。后续强化、重新领养或改名不会修改已结算快照。

##### 使用历练材料强化武器

`POST /api/v3/me/pet/brawl/upgrade`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 第一方 Bearer，需 settings.write | Bearer ACCESS_TOKEN |
| Idempotency-Key | 请求头；必填，重试同一次强化时沿用原键 | UPGRADE_COMMAND_KEY |
| petId | 当前宠物 ID | `"1794000000000"` |
| weapon | 当前宠物可强化的武器 ID，取乱斗状态 | `"LOTUS"` |
| level | 当前武器强化等级，0 至 19 | `4` |
| version | 乱斗规则版本，取当前状态的 `version` | `2` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/upgrade' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: UPGRADE_COMMAND_KEY' \
  -H 'Content-Type: application/json' \
  -d '{"petId":"1794000000000","weapon":"LOTUS","level":4,"version":2}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 强化回执 | `{}` |
| - operation | 操作名 | `"brawl-upgrade"` |
| - petId | 当前宠物 ID | `"1794000000000"` |
| - committedAt | 提交时间（毫秒） | `1794700000000` |
| - level | 本次成功后的武器等级 | `5` |

> 费用读取状态接口的 `costs[level]`。当前等级已变化返回 HTTP 409 `brawl_stale_level`，规则已变化返回 HTTP 409 `brawl_version_changed`。收到成功回执后重读当前乱斗状态。强化会在之后开打的正式闯关、随机匹配与好友约战中生效。

##### 宠物乱斗实装 PvP

- `GET /api/v3/me/pet/brawl` 新增 `pvp:{enabled,revision,weapon,skill,remaining,received,receivedLimit}`。首次报名版本为 `""`。未报名时 weapon、skill 为 null。每日主动 3 场、被挑战 6 场，以北京时间计算。
- `PUT /api/v3/me/pet/brawl/profile` 接收 `{petId,weapon,skill,enabled,revision,version}`，保存当前出战配置；`enabled` 只控制是否参加随机匹配。回执包含 `operation:brawl-enroll,petId,committedAt`，成功后重读当前 `revision`。
- `POST /api/v3/me/pet/brawl/pvp` 接收 `{petId,revision,version}`，回执包含 `operation:brawl-match,petId,committedAt,matchId`。服务端优先相近等级，等级差限 5，使用报名武器及该武器开战时的强化等级。无对手返回 409 `brawl_no_opponent`。
- 宠物养成上限为 Lv.40，经验仍每 100 升一级。实装 PvP 的匹配等级按最高 Lv.30 计算，已保存的版本 1 报名仍有效，新报名和新对局写入使用当前版本。
- 实装 PvP 在原宠物等级范围内，依次尝试报名武器强化差不超过 4、不超过 8、其余符合条件的对手。同档按宠物等级差排序。
- 两个写入口都需要第一方本人 `settings.write` 及 `Idempotency-Key`，使用既有宠物账号风控。每账号配对每日只结算一次，匹配失败不消耗次数。

##### 查询好友约战邀请

`GET /api/v3/me/pet/brawl/invitations`

查询本人发出和收到的邀请。需要第一方 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| before | 可选，上一页返回的邀请游标 | `1794700000002` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/invitations' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 本人的约战邀请页 | `{}` |
| - list | 按邀请 ID 倒序，每页最多 20 条 | `[]` |
| -- id / outgoing | 邀请 ID、是否由本人发出 | `"1794700000002"` / `true` |
| -- petId / petName | 邀请中对方的宠物 ID 和发出邀请时的宠物昵称 | `"1794000000002"` / `"派小鱼"` |
| -- status | 邀请状态 | `pending`、`accepted`、`declined`、`cancelled`、`expired` |
| -- createdAt / expiresAt | 创建和过期时间（毫秒） | `1794700000000` / `1794786400000` |
| -- matchId | 已接受的邀请携带战报 ID | `"1794700000003"` |
| - next / serverNow | 下一页游标和当前服务器时间（毫秒）；末页 next 为 null | `null` / `1794700001000` |

##### 发起好友约战邀请

`POST /api/v3/me/pet/brawl/invitations`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| targetPetId | 对方当前领养的宠物 ID | `"1794000000002"` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/invitations' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: INVITE_COMMAND_KEY' \
  -H 'Content-Type: application/json' -d '{"targetPetId":"1794000000002"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 邀请创建回执 | `{}` |
| - operation / petId / committedAt | 操作名、本人宠物 ID、提交时间（毫秒） | `"brawl-invite"` / `"1794000000000"` / `1794700000000` |
| - inviteId | 创建的邀请 ID | `"1794700000002"` |

> 双方当前宠物均须达到 Lv.10。邀请有效期 24 小时，同一对账号同时只保留一条待处理且未过期的邀请。已有有效邀请时返回 HTTP 409 `brawl_invite_pending`。

##### 接受、拒绝或撤销好友约战

`POST /api/v3/me/pet/brawl/invitations/{id}/decision`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id（Path） | 邀请 ID | `1794700000002` |
| decision | 接收方可用 `accept`、`decline`，发起方可用 `cancel` | `"accept"` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/pet/brawl/invitations/1794700000002/decision' \
  -H 'Authorization: Bearer ACCESS_TOKEN' -H 'Idempotency-Key: INVITE_DECISION_KEY' \
  -H 'Content-Type: application/json' -d '{"decision":"accept"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 邀请决定回执 | `{}` |
| - operation / petId / committedAt | 操作名、邀请中的本人宠物 ID、提交时间（毫秒） | `"brawl-invite-decision"` / `"1794000000002"` / `1794700001000` |
| - inviteId / status | 邀请 ID 和新状态 | `"1794700000002"` / `"accepted"` |
| - matchId | 接受时已创建的战报 ID；拒绝或撤销时省略 | `"1794700000003"` |

> 接受时重新校验双方当前宠物并按双方最新配装结算，回执返回的 `matchId` 可直接查询战报。已处理、已过期或接受时宠物已更换分别返回 HTTP 409 `brawl_invite_closed`、`brawl_invite_expired`、`brawl_invite_pet_changed`。参与者执行与角色不符的决定返回 HTTP 403，第三人访问返回 HTTP 404。

> 约战无需开启随机报名，不计赛季分、不发材料、不占随机匹配次数。`pvp.friendlyWeapon` 与 `pvp.friendlySkill` 为当前保存的约战配装，未保存时使用小木勺和拍水花。可使用出战配置接口保存配装并保持随机报名关闭。

##### 宠物乱斗强化订单

- `POST /api/v3/me/pet/brawl/orders` 接收 `{petId,weapon,level,version,materials}`。level 是当前武器等级，materials 是选定要抵扣的份数。回执为 `operation:brawl-quote,petId,committedAt,orderId`。报价有效期 10 分钟。
- `GET /api/v3/me/pet/brawl/orders` 返回本人 `{list,next,balance}`，可带 `before` 游标。详情 `GET /api/v3/me/pet/brawl/orders/{id}` 将当前积分余额 `balance` 与订单字段平铺在 `data`。订单字段为 `id,petId,weapon,level,materials,points,version,createdAt,expiresAt,status`，进阶订单另有 `product`，完成后另有 `completedAt`。状态为 `pending/completed/expired`。
- `POST /api/v3/me/pet/brawl/orders/{id}/confirm` 接收 `{petId}`，返回 `operation:brawl-confirm,petId,committedAt,orderId`。确认时重验武器等级、宠物、规则版本、材料和余额。余额不足为 409 `insufficient_points`，结算结果可用订单 ID 查询。
- 读取要求第一方本人 `profile.read`，写入口要求 `settings.write` 和 `Idempotency-Key`。同一订单只完成一次，重复确认返回既有回执。版本 1 已完成订单按原值显示；未确认订单视为过期，重新报价后才能扣款。每份历练材料抵扣 10 积分，版本 2 武器强化全程需要 500 份材料，完全使用积分时为 5,000 积分。实际单级价格取当前 `costs`。

##### 宠物乱斗进阶配装

- `GET /api/v3/me/pet/brawl` 新增 `gear:{revision,weapons,ranks,catalog,bonuses}`。按武器保存神器、第二槽及两个镶嵌项。道具等级按当前账号保存。目录项为 `id,name,hp,attack,costs`，其中 `costs` 按项目当前等级索引。生命与基础伤害按百分之一 HP 表示；武器满 +20 后可进阶神器，单次增加 `hp=12`、`attack=2`，费用为 200 份材料或等值积分。
- `POST /api/v3/me/pet/brawl/orders` 可带 `product`。固定 ID 为 `ARTIFACT`、`SLOT`、`SOUL_VITAL`、`SOUL_EDGE`、`RUNE_GUARD`、`RUNE_SPARK`。传入的 `level` 为该项目现有等级，材料折抵继续沿用每份 10 积分。旧强化订单省略 product。
- `PUT /api/v3/me/pet/brawl/socket` 接收 `{petId,weapon,slot,item,version,revision}`。slot 为 `soul` 或 `rune`，item 为匹配类别的已拥有道具 ID，空字符串表示拆卸。需要本人 `settings.write` 和幂等键，成功后重新读取配装。
- 正式闯关、随机匹配和好友约战均在开战时应用出战武器及其进阶配装，增益反映在战报的 `gearHp`、`gearAttack`、`maxHp` 与 `attack`。

##### 宠物乱斗赛季

- `GET /api/v3/me/pet/brawl/season?season=1&p=1` 使用第一方本人 `profile.read`。省略赛季取当前，省略页码取第 1 页。每页 20 项，返回 `season,current,startsAt,endsAt,settled,page,hasNext,list,mine`。时间为毫秒，按北京时间零点划分。
- 榜单项仅含 `rank,rating,games,wins,name,nickname,mine`。停用账号隐藏用户名和昵称，保留已结算的名次。本人项含 `rank,rating,games,wins,opponents,reward,claimed`，未上榜的 rank 为 null。opponents 最多计到 5。
- `POST /api/v3/me/pet/brawl/season/{id}/claim` 接收空对象，要求第一方本人 `settings.write` 与 `Idempotency-Key`。回执为 `operation:brawl-season-claim,season,place,materials,claimedAt,committedAt`。同赛季已领过时返回原结果。尚未结算、未上榜、读取未来赛季分别返回 409 `brawl_season_open`、`brawl_season_unranked`、`brawl_season_future`。
- 启用后生成的 PvP 战报详情带整数 `season`。老战报和 NPC 战报原样读取。

#### 修仙洞府、巡猎与渡劫

本玩法使用网站第一方 Bearer。境界从 0（炼气）到 8（渡劫），丹药品质从 0（下品）到 4（神品），普通炼丹和药引最高为 3（极品）。修为、灵石和材料数量为整数，时间戳与药效剩余时间单位均为毫秒。灵石供修仙玩法消耗，游园币仍归养宠、停车与搭子经营使用。

##### 读取修仙目录

`GET /api/v3/cultivation/catalog`

使用 `profile.read`。目录供客户端展示丹方、材料产地、同阶五档药效、四档炼制概率和神器。

| Key | 说明 | 示例 |
| --- | --- | --- |
| path | 体法与仙魔解锁境界 disciplineRealm、oathRealm，levels 四重的等级、所需境界、招式百分比及本阶精修所需灵植、兽材、灵石；第一重随定主修习得 | `{"disciplineRealm":1,"oathRealm":4,"levels":[{"level":1,"realm":1,"percent":12,"herb":0,"beast":0,"stones":0}]}` |
| formation | 聚灵阵每日加速毫秒数 dailyMs。levels 按升阵顺序给出目标重数 level、最低人物境界 realm、累计自然修为加速百分数 percent 和本次所需灵石 cost。每次升一重，付费一次后永久保留 | `{"dailyMs":7200000,"levels":[{"level":1,"realm":0,"percent":3,"cost":1200}]}` |
| realms | 按顺序排列的九境，含编号、境界名称、地图、日修为、整境门槛、小层数、大突破基础成功率、引境丹名称、本图灵植、兽材、三味副材名称 reagents（dew 灵露、grit 灵砂、marrow 兽髓）及灵石基准 stoneRate | `[{"id":0,"name":"炼气","map":"青竹谷","daily":50000,"threshold":100000,"stages":9,"base":100,"entryName":"筑基丹","source":"青竹谷可得青节竹髓和青狼牙，区域精英有机会掉落高品药引。","herbName":"青节竹髓","beastName":"青狼牙","stoneRate":100,"reagents":{"dew":"竹叶清露","grit":"青溪细砂","marrow":"竹狼灵髓"}}]` |
| grades | 五档丹药品质名。神品仅通过凝霞丹瓶点化 | `["下品","中品","上品","极品","神品"]` |
| catalysts | 四档同阶药引名 | `["普通药引","精制药引","珍稀药引","极品药引"]` |
| recycle | 回收目录。maxGroups、maxQuantity 为每批组数和每组数量上限。realms 按境阶给出 realm 和 prices，后者以物品代号为键，数组下标是品级，值为单件回收所得灵石。无品级材料取下标 0。equipment 为 true 时支持按实例回收打造装备，价格见本人装备库存 | `{"maxGroups":24,"maxQuantity":1000000,"equipment":true,"realms":[{"realm":0,"prices":{"herb":[2],"qi":[20,30,40,50]}}]}` |
| pills | 丹药目录，含丹名、所需同阶灵植 herb、兽材 beast、炉费倍数 feeUnits、所需副材 reagents、可选地方方 variants、效果单位、五档数值和说明 | `[{"id":"qi","name":"聚气丹","reagents":{},"variants":[],"herb":6,"beast":2,"feeUnits":2,"unit":"本境门槛的百分比","effects":[0.25,0.5,0.75,1,1.25],"effectLabels":["增加本境门槛的 0.25% 修为","增加本境门槛的 0.5% 修为","增加本境门槛的 0.75% 修为","增加本境门槛的 1% 修为","增加本境门槛的 1.25% 修为"],"description":"立即增加修为"}]` |
| artifacts | 定向抽取的积分价、命中率分母、共用次数、两件神器目录 items、装备抽选目录 gearTargets（id、name、description、minRealm、kind，kind 为 relic 或 outfit）、丹瓶容量、单息恢复小时及点化灵石倍数。`drawPeriod` 为 `day` 时按日计数，缺省时为历史周额度。`weeklyLimit` 保留原字段名，按 `drawPeriod` 解释 | `{"drawPrice":256,"oddsDenominator":400,"drawPeriod":"day","weeklyLimit":5,"items":[{"id":"bottle","name":"凝霞丹瓶","description":"同阶点化神品丹"}],"bottleMaxCharges":3,"bottleChargeHours":24,"bottleFeeUnits":2}` |
| odds | 行按所用药引，列按普通炼制的四档成丹品质排列，每行总和为 100 | `[[80,18,2,0],[0,82,16,2],[0,0,85,15],[0,0,0,100]]` |
| synthesisRatio | 低一品药引合成上一品所需份数 | 4 |
| offlineHours | 一次离线巡猎最长累计小时数 | 24 |
| hunt | 每个有效整小时的灵植、兽材、普通药引，药脉概率及加成，寻珍追抽兽材数量、每份兽粮所需有效小时和当地灵露／灵砂的产出间隔 dewHours／gritHours | `{"herb":4,"beast":2,"common":1,"veinChance":12,"veinHerb":2,"veinCommon":1,"treasureBeast":3,"foodHours":8,"dewHours":2,"gritHours":4}` |
| rubbing | 每张拓印所需同阶灵植、兽材、普通药引及两种墨的灵石倍数 | `{"herb":48,"beast":24,"catalysts":12,"plainFeeUnits":12,"colorFeeUnits":30}` |
| gear | 装备与衣橱目录。pathItems 提供体法专属主手、法衣和四路本命，discipline 与 oath 是对应的永久路线要求。forgeRealm 指定首次打造必须使用的境阶。仅随机打造图纸提供 powerEffect，原样保留的 {power}% 表示该部位的同境主属性，用出炉范围或所持成品的 power 替换占位符（仅替换数字）。专属战技和词缀分别见 description 与 affixes。可打造图纸的 rolls 含品质 grade、chance（百分数）、数值区间 min、max；affixes 含 id、name、description、chance，为上／极品成品获得每种词缀的条件概率。accessoryItems 提供头冠 crown、护腕 bracer 和战靴 boots 的六件打造装备，字段同 items。drawItems 单独列出定向抽取物品（source 为 draw，字段同 items）；marks 列出青竹谷器纹的 id、name、slot、description、材料境阶 realm 和每次消耗的 cost（grit 灵砂、marrow 兽髓）。items 依次给出 id、name、slot、source、minRealm、price、revision、requires、description、technique。source 为 craft（炼器）、points（积分坊市）或 garden（染坊）。积分商品的 price 单位为社区积分，显示和购买都使用当前报价；requires 为空表示没有前置物品。herb、beast、feeUnits 给出炼器与逐阶重铸的材料份数及灵石倍数 | `{"items":[{"id":"tide-sword","name":"潮生剑","slot":"weapon","source":"points","minRealm":0,"price":512,"revision":1,"requires":"","description":"第三击附加剑气","technique":"tide-sword"}],"herb":12,"beast":8,"feeUnits":4}` |
| journey | 驿站路线与说明、地图染种 seeds、培育小时数 growHours。每张地图一种染种，region 对应 world.regions 的 id，dye 对应 gear.items 的配色 ID，swatch 为含井号的六位 RGB 色值 | `{"routes":[{"id":"foot","name":"步行","description":"徒步访山"}],"seeds":[{"region":0,"name":"青竹谷霜竹","dye":"mist-dye","swatch":"#87A9A2"}],"growHours":8}` |
| petSpecialties | 四种灵宠的 species、speciesName（物种中文名）、name（特长名）、normal、encounter、boss（三种场景说明）和 encounterOdds（herbs / ore / healer 的百分数）。旧服务可省略 | `[{"species":"momota","speciesName":"摸摸獭","name":"备料","normal":"可优先收集灵植","encounter":"擅找矿脉","boss":"第四击敲甲","encounterOdds":{"herbs":40,"ore":40,"healer":20}}]` |
| world.guildCreateRealm | 创立宗门所需的最低人物境界，2 为结丹。加入已有宗门不受此门槛限制 | 2 |
| world.guildStudy | 除本门方外，两张客方各需同门共建 `goal` 份才能开放。每份使用所选境阶的灵植 `herb`、兽材 `beast` 和 `feeUnits × stoneRate` 枚灵石。旧版服务可省略 | `{"goal":6,"herb":8,"beast":4,"feeUnits":2}` |
| world.regions[].encounter | 当地两条奇遇路线的名称。键 footprints 表示独行，scent 表示携宠；按钮显示名称，请求传键 | `{"footprints":"雾梯上的鹿蹄","scent":"松烟里的干草香"}` |
| world | regions 包含普通遇怪基础掉落与公共首领奖池 ordinaryLoot / eliteLoot，themes 列出宗门收藏费用；limits 是每日跨图额度，exploration 是三种探索的概率与奖励 | `{"limits":{"normal":6,"elite":2,"explore":3},"normalFoodChance":20,"eliteCatalystOdds":[55,33,10,2],"treasureBeast":3}` |

新版衣橱目录另提供 `gear.faceOptions`，其中 `shape`、`skin`、`hair`、`eyes` 分别是本服务可保存的脸型、肤色、发型与眼形 ID 数组。客户端可取目录与本地素材的交集供玩家保存。旧目录没有这个字段时沿用初版 36 种面容。`gear.customFaceColors` 为 true 时还可保存独立发色与瞳色，旧目录缺省时沿用发型与眼形自带的颜色。

炼丹每炉固定消耗一份指定品质的同阶药引，实际灵石费用为丹方的 `feeUnits × realms[境界].stoneRate`。聚灵丹、回春丹和寻珍丹另有地方方。客户端从 variants 读取每张方的完整材料和炉费；同一种丹药共用成品、四品概率和药效。当地每累计 2 个有效巡猎小时获得 1 份灵露，每 4 小时再得 1 份灵砂，每场有奖励的普通怪掉落 1 份兽髓。引境丹使用出发境界的材料和炉费。例如在筑基境炼聚气丹，花费卧云芝 6 份、云纹灵骨 2 份、药引 1 份及灵石 400 枚。

后台遇到的普通怪是本人的战斗，首领的基础奖池由所有参与者按有效伤害分配。普通怪有 20% 几率额外掉落一份兽粮。寻珍丹按普通怪各次有效伤害和出手时的药效结算，全队最多追加一包三份兽材。精英固定掉一份兽粮，另有 33% / 10% / 2% 几率掉一份精制 / 珍稀 / 极品药引。探索的 `stoneUnits`、宗门主题的 `feeUnits` 和拓印的费用倍数均乘所选地图的 `stoneRate`。

```bash
curl 'https://fishpi.cn/api/v3/cultivation/catalog' -H 'Authorization: Bearer {accessToken}'
```

##### 读取修为榜

`GET /api/v3/cultivation/ranking`

使用与修仙目录相同的 Bearer 授权，需要 `profile.read`。榜单按已保存的修行进度排名。已飞升的玩家并列第一，其余先比较大境界，同境界再比较本境修为。例如两人并列第 2 名，下一人排第 4 名。排名和并列标记在全榜计算，翻页后仍有效。读取榜单不会创建角色或结算离线收益。

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 可选，页码，从 1 开始，默认 1 | 1 |
| size | 可选，每页条数，默认 20，最多 50 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.list | 当前页榜单条目 | 数组 |
| data.me | 本人的同格式榜单条目，未上榜为 null。可在任意页读取 | 对象或 null |
| data.pagination | 当前页、每页条数、上榜人数、总页数 | `{"page":1,"pageSize":20,"total":21,"pageCount":2}` |

每个榜单条目包含以下字段：

| Key | 说明 | 示例 |
| --- | --- | --- |
| rank | 全榜名次，从 1 开始 | 2 |
| tied | 是否有其他玩家与其并列 | true |
| userId | 玩家 ID | 字符串 |
| userName | 用户名 | example-player |
| userNickname | 昵称，未设置时可为空字符串 | 示例道友 |
| realm | 大境界编号，0 至 8，飞升后仍为 8 | 2 |
| realmName | 显示用大境界名称 | 结丹 |
| stageName | 完整的小境界名称，飞升后为“已飞升” | 结丹初期一重 |
| xp | 当前大境界已结算修为，整数 | 120000 |
| ascended | 是否已经飞升 | false |

##### 读取本人修仙立绘款式

`GET /api/v3/me/cultivation/portrait-style`

网站第一方 Bearer 需要 `profile.read`。返回当前账号在衣橱和设置中共用的立绘款式，首次选择前默认为男款。尚未创建修仙角色也能读取。

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| variant | 立绘款式，`male` 男款或 `female` 女款 | `male` |

```bash
curl 'https://fishpi.cn/api/v3/me/cultivation/portrait-style' -H 'Authorization: Bearer <access_token>'
```

##### 保存本人修仙立绘款式

`PUT /api/v3/me/cultivation/portrait-style`

网站第一方 Bearer 需要 `settings.write`。发送 JSON 和必填的 `Idempotency-Key` 请求头。所选款式随账号保存，可随时切换；这项选择不改变个人资料性别、已拥有的时装或修行进度。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| variant | 必填字符串，`male` 男款或 `female` 女款 | `female` |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| variant | 本次保存的立绘款式。相同请求用原键重试会返回原结果；查询最新款式使用上面的 GET | `female` |

```bash
curl -X PUT 'https://fishpi.cn/api/v3/me/cultivation/portrait-style' -H 'Authorization: Bearer <access_token>' -H 'Idempotency-Key: <request_id>' -H 'Content-Type: application/json' --data '{"variant":"female"}'
```

##### 读取本人修仙状态

`GET /api/v3/me/cultivation`

使用 `profile.read`。新角色获炼气灵植 12、兽材 6、普通药引 4 和灵石 600。旧存档首次衔接时保留原巡猎基础收益，新地图事件从接入后开始。读取时结算有效历练时间、随机遇怪与奇遇、公共战利品、同图玩家和渡劫条件。普通遇怪与奇遇由服务端推进，切页和离线均可。单次离线最多累计 24 小时。随机产出按选定地图结算，每个北京时间自然日跨图共享 6 场普通怪、3 次奇遇、2 场首领奖励。服药应显示当前 `previews` 中对应丹名与品质的实际收益、单位及可用原因。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| facePalette | 可选整数查询参数。填 2 获取完整捏脸配置。省略时若本人保存了扩展面容，gear.face 和 gear.paperDoll 会省略，以便旧衣橱仅试穿。附近玩家使用扩展面容时只省略其搭配中的 face | 2 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| serverNow | 当前服务器时间戳 | 1800000000000 |
| artifacts | owned 为永久神器 ID（bottle、mirror）。抽中的装备和时装记录在 gear.owned。`drawPeriod=day` 时，兼容字段 weeklyUsed 表示所有目标今日合计已用次数，weekResetsAt 为下一个北京时间零点的毫秒时间戳。缺少 drawPeriod 时为历史周额度。bottleCharges 为当前瓶息，nextBottleChargeAt 为下一息恢复时间，未持有或已满为 0。mirrorAvailable 表示可预定，mirrorPending 为待兑现的地图与事件或 null | `{"owned":["mirror"],"drawPeriod":"day","weeklyUsed":1,"weekResetsAt":1796918400000,"bottleCharges":0,"nextBottleChargeAt":0,"mirrorAvailable":false,"mirrorPending":{"region":0,"event":"herbs"}}` |
| path | discipline 为 body（炼体）、qi（炼气）或空串，oath 为 immortal（仙）、demon（魔）或空串，level 是功法重数。未定主修为零，两次选择均永久，可暂缓后继续突破 | `{"discipline":"","oath":"","level":0}` |
| realm | 当前大境界编号 | 1 |
| realmName | 大境界展示名 | 筑基 |
| realmHistory | 本人已到达的境界，从炼气（0）至当前境界依次排列，飞升记为 9。reachedAt 是首次到达的毫秒时间戳；旧记录时间未知时为 null。旧服务可能省略此数组 | `[{"realm":0,"reachedAt":null},{"realm":1,"reachedAt":1800000000000}]` |
| stage | 当前小层，从 1 开始 | 1 |
| stageName | 完整小境界名 | 筑基初期一重 |
| xp | 本境已修修为 | 10000 |
| threshold | 本境总门槛 | 1600000 |
| daily | 当前角色连续修炼 24 小时的基础日修为。打坐与巡猎共用本境速率，聚灵阵额外加成见 formation。飞升后此值为 0，目录 realms[].daily 仍是各境的标准日修为 | 200000 |
| bonusUsed | 已使用的本境丹药额外修为 | 4000 |
| bonusLimit | 本境丹药额外修为额度 | 48000 |
| ascended | 已飞升 | false |
| stones | 九境共用的灵石余额 | 600 |
| hp | 当前气血 | 1000 |
| maxHp | 气血上限 | 1000 |
| formation | level 为当前阵法重数（0 表示尚未布阵），percent 为当前加速百分数，mode 为 idle（暂停）、hunt（巡猎）或 meditate（打坐）。remainingMs 为本账号在当前北京时间自然日剩余的阵时（阵法未建时为 0）；next 提供下一重的 level、所需 realm、percent、单次 cost、按当前人物境界用满两小时比现级多出的修为 dailyGain、是否满足境界 unlocked 及报价时的飞升状态 ascended。飞升后仍可升重更换外观，dailyGain 为 0。九重时 next 为 null。unlocked 只表示境界，余额见 stones | `{"level":2,"mode":"hunt","percent":5,"remainingMs":3600000,"next":{"level":3,"realm":2,"percent":7,"cost":19200,"dailyGain":1000,"unlocked":true,"ascended":false}}` |
| hunting | 是否正在后台历练 | true |
| expedition | 本次历练地点、路线、同行灵宠、普通战喂食设置、开始时间、有效历练时长、累计遇怪和奇遇次数、最近 16 条见闻。每条有奖见闻的可选 reward 记录实际掉落，材料名称按该条的 region 解释。旧服务可省略 | `{"region":0,"path":"footprints","companion":null,"feed":false,"startedAt":1800000000000,"elapsedMs":7200000,"battles":5,"encounters":2,"recent":[]}` |
| inventory | 按境界、丹名、品质堆叠的背包 | `[{"realm":1,"pill":"qi","grade":0,"quantity":2}]` |
| materials | 各境灵植、兽材、四档药引及副材 reagents。reagentProgressMs 为本地图四小时产材周期内累计的有效毫秒；切图保留各图进度。旧主材只可逐份抵扣灵植和兽材 | `[{"realm":0,"herb":12,"beast":6,"legacyMain":0,"catalysts":[4,0,0,0],"reagents":{"dew":1,"grit":0,"marrow":1},"reagentProgressMs":7200000}]` |
| food | 九图共用的灵宠兽粮数量 | 0 |
| rubbings | 各境本人已收藏的素墨 / 彩墨拓印张数 | `[{"realm":0,"plain":2,"color":1}]` |
| previews | 当前境界所有丹药品质的实际收益及是否能用。修为药效说明按本境门槛显示百分比，actual 保留整数修为 | `[{"pill":"qi","grade":0,"usable":true,"actual":4000,"unit":"修为","reason":"","detail":"立即增加修为（占本境门槛 0.25%）"}]` |
| buffs | spiritMs、treasureMs 为剩余有效巡猎毫秒。spiritDurationMs 为本颗药完整生效所需的有效巡猎毫秒，未生效为 0。spiritRealmPercent 为本颗聚灵丹完整药效占本境门槛的百分比，无新药时为 0。旧存档中已服的加速丹继续使用 spiritPct 表示原速度加成，直至到期。treasurePct 为寻珍丹额外抽取率。wardPercent 为下次本境首领反击的减伤百分数，forageHerb 为下次本境有奖奇遇额外采得的灵植份数；0 表示无药效 | `{"spiritMs":28800000,"spiritDurationMs":28800000,"treasureMs":0,"spiritRealmPercent":0.6,"spiritPct":0,"treasurePct":0,"wardPercent":0,"forageHerb":0}` |
| autoheal | 回春丹指定品质与自动使用气血百分比阈值，0 关闭 | `{"grade":0,"threshold":0}` |
| trial | 下次突破目标、基础率、失败加成、保底、调息截止时间及各护劫丹选项。`entryBonus` 为本次不使用护劫丹时，引境丹相对下品实际增加的成功率百分点。首次筑基与第四次保底均为 0。护劫丹选项的 consumes 表示选用后是否能提高本次成功率并消耗一枚 | `{"target":"结丹","base":85,"entryBonus":0,"failBonus":0,"failures":0,"chance":85,"guaranteed":false,"opened":false,"readyAt":0,"options":[]}` |
| gear | 每件持有物含图纸 id 与具体 instanceId。随机出炉的装备另有四档 grade、主属性百分数 power 及 affix。可回收的成品附 recycleStones，表示当前报价。equipped 保留按部位的图纸 ID；equippedInstances 给出所穿实例，activeInstance 为激活战技的实例。points 是当前社区积分；owned 是已获得物品及当前境阶，mark 为已刻器纹 ID（空串表示未刻，旧服务可省略）。equipped 列出武器 weapon、法衣 robe、本命法宝 relic、头冠 crown、护腕 bracer、战靴 boots、时装 outfit 及配色 dye；active 为当前共鸣的专属物品 ID，空串表示未选。永久装备、时装与配色可重复换装 | `{"points":1234,"owned":[{"id":"tide-sword","realm":0}],"equipped":{"weapon":"tide-sword","robe":"","relic":"","outfit":"","dye":""},"active":"tide-sword"}` |
| world.companion | 本人当前灵宠，含 id、name、species；尚未领养时为 null | `{"id":"1800000000000","name":"小竹","species":"yubingmiao"}` |
| world.encounterJournal | 九图奇遇手记，依首次收录时间排列，最多 18 页。region（0–8）和 path 共同标识一页。首次遇见即收录，当日奇遇奖励已满也可补页。title、story、at 及同行灵宠快照 companion 保留首次出游的值；旧青竹谷手记归入 region=0 | `[{"region":1,"path":"scent","title":"松烟里的干草香","story":"小竹循着干草香穿过山雾。","at":1800000000000,"companion":{"id":"1800000000000","name":"小竹","species":"yubingmiao"}}]` |
| world.groveJournal | 兼容原来的青竹谷手记。只含地区 0 的零至两页，仍返回 path、title、story、at、companion 五个字段 | `[{"path":"footprints","title":"溪边足印","story":"沿足印来到溪边。","at":1800000000000,"companion":null}]` |
| journey | 本人可邀请的搭子 partners、待处理的来邀 incoming 和发邀 outgoing、发邀答复 outgoingResult、手记 pages、装裱页 framed、种样 seeds 与灵圃 plot。每个 region 与 route 只收藏首张画页。邀请以 ticket 为标识，有效期和成熟时间均为 Unix 毫秒 | `{"partners":[],"incoming":[],"outgoing":null,"outgoingResult":null,"pages":[],"framed":"","seeds":[],"plot":null}` |
| journey.outgoingResult | 本人发出的这封邀请收到的答复，首次同行和重游均可读取。ticket 为原邀请编号，toName 为受邀搭子的展示名，region 和 route 为邀请的目的地和路线。status 为 accepted（接受）或 declined（婉拒） | `{"ticket":"{inviteTicket}","toName":"望潮","region":1,"route":"cart","status":"declined"}` |
| journey.supplies | 驿站补给。coins 为本人游园币余额，date 为北京时间日期，realm 是报价时的本人境阶。items 各项包含 id、每份数量 amount、每份价格 price、今天可买份数 remaining（0 或 1）。每账号每天每种限一份，升境不重置次数。 | `{"coins":300,"realm":1,"date":"2026-12-01","items":[{"id":"food","amount":3,"price":120,"remaining":1},{"id":"heal","amount":1,"price":180,"remaining":1},{"id":"ward","amount":1,"price":240,"remaining":0}]}` |
| journey.atelier | 可选，青竹谷装裱铺。coins 为本人游园币余额，prices.single / pair / bamboo 为单幅、双份、永久竹框的当前整数报价。bamboo 为本人是否已解锁竹框。mounted 为洞府挂起的作品编号，空串表示未挂装裱作品 | `{"coins":800,"prices":{"single":360,"pair":600,"bamboo":2400},"bamboo":false,"sources":[],"works":[],"gifts":[],"mounted":""}` |
| journey.atelier.sources[] | id 为原片编号，page 字段同 journey.pages[]，pairEligible 为本次可选双份。来源包括青竹谷首游、已存神器留影以及每条路线最近一次新行程。旧记录缺少同行账号依据时仅可选单幅 | `{"id":"原片编号","page":{"region":0,"route":"foot","story":"竹溪听雨","pet":"","mount":""},"pairEligible":false}` |
| journey.atelier.works[] / gifts[] | 本人已收藏 / 待领取的作品。id 和 source 分别为作品和原片编号；page 保存制作时的原片字段，frame 为 plain 或 bamboo，inscription 为 story 或 place，signature 为布尔值 | `{"id":"作品编号","source":"原片编号","page":{"region":0,"route":"foot","story":"竹溪听雨","pet":"","mount":""},"frame":"plain","inscription":"place","signature":true}` |
| journey.pages[].sourceId | 可选，青竹谷新行程的稳定原片编号，供画页直接选择对应的装裱原片。已装裱作品内的 page 也保留此编号 | 原片编号 |
| journey.pages[].authorName | 可选，新版青竹谷独行画页记录成行时的本人展示名。历史缺项不补录 | 青竹客 |
| journey.pages[].completedAt | 可选。首次旅程完成的 Unix 毫秒时间。独行取出发成功时，结伴取应邀成功时 | 1800000000000 |
| journey.pages[].travelers | 可选。成功应邀且取得双方展示名时记录，双方收到同一份同行快照；各自已有同路线画页时，优先保留各自首篇 | `{"hostName":"泊舟","guestName":"望潮"}` |
| journey.pages[].petName | 可选。灵宠路线在独行或发约时保存发起人灵宠的名字，pet 同时记录它的物种。驿车副驾仅记录 pet 物种 | 小竹 |
| journey.pages[].vehicle | 可选。驿车路线取发起人出发或发约时最近一次停车的已知车型，含车型 id 和当时的名称。pet 和 mount 分别对应同一单的副驾物种与坐骑外观。没有停车记录或车型未知时省略 vehicle | `{"id":"creek","name":"摸摸獭·溪岸皮卡"}` |
| gear.face | 本人上次保存的捏脸选择，首次选择前可省略。显式恢复原立绘后仍可在下次捏脸时使用，同图道友只能看到当前公开的纸娃娃 | `{"shape":"square","skin":"umber","hair":"silver","eyes":"keen"}` |
| gear.paperDoll | 当前纸娃娃的整套衣服、佩剑和可选捏脸。旧存档保留原有图层值，套装映射见 gear-look。null 时使用当前时装立绘，旧版服务可省略此字段 | `{"robe":true,"hat":true,"basket":true,"sword":true}` |
| expedition.preferHerbs | 摸摸獭是否优先收集灵植。勾选后仅从本人当场实际所得的兽材中取 1 份换 2 份同图灵植 | false |
| expedition.suppliesOnlyWhenRewarded | 默认 true。普通怪开战时若当天 6 次普通奖励已领满，保留自动回春丹、兽粮与派小鱼已蓄的水势。false 时按现有战斗设置使用补给。首领战使用自己的喂食选择和自动回春设置 | true |
| expedition.tideReady | 派小鱼是否存有一次有奖奇遇带来的水势，供同一只派小鱼下次允许使用补给的普通战或首领战使用，暂时独行可保留 | false |
| world.guilds | 可加入的宗门摘要，每项含宗门号 `id`、名称 `name`、本门主题 `theme` 及人数 `members`，不包含 `study` | `[{"id":"302","name":"望月","theme":2,"members":2}]` |
| world.guild | 本人所属宗门，未加入时为 null。成员可在摘要之外读取 `study`，旧版服务可省略该字段 | `{"id":"301","name":"云水","theme":0,"members":1,"study":{"contributedToday":false,"projects":[{"theme":0,"count":0,"unlocked":true},{"theme":1,"count":3,"unlocked":false},{"theme":2,"count":0,"unlocked":false}],"pages":[],"roster":[{"name":"青竹客","me":true,"realm":2,"ascended":false,"contributions":3}]}}` |
| world.guild.study.contributedToday | 本人今天是否已共建。每账号按北京时间每天一份，换宗不重置，日期取 `world.daily.date` | false |
| world.guild.study.projects[] | `theme` 对应目录的 `world.themes[].id`，`count` 为同门已交份数，`unlocked` 表示能否在宗门丹坊炼制。本门方始终开放，份数为 0 | `{"theme":1,"count":3,"unlocked":false}` |
| world.guild.study.pages[] | 全宗共享的九境宗谱，每个主题在每个境阶各收一页。`at` 是首次入谱时间，`author` 是首录者在当前名册中的展示名，不可见时为空字符串 | `{"theme":0,"realm":1,"at":1800000000000,"author":"青竹客"}` |
| world.guild.study.roster[] | 当前可见成员的展示名、是否本人、境阶、是否飞升、此次入宗以来的共建份数，按份数从高到低排列。退宗后该成员的份数清零，已完成的共建和首录留在未解散的宗门。判断是否最后一人应读取 `world.guild.members` | `{"name":"青竹客","me":true,"realm":2,"ascended":false,"contributions":3}` |
| world.collection[] | 个人收藏，退宗后保留。已收录的主题和境阶不能重复炼制，可将已开放主题的缺页免费补入宗谱 | `{"theme":0,"realm":1,"name":"青叶留香丹"}` |
| world.bossReports | 本人最近八场首领战报，独行和仅帮打均可留存。outcome 为 victory（首领被击败）或 exhausted（本人力竭）。remainingHp、maxHp 为本人最后一回合的气血与上限，monsterRemainingHp、monsterMaxHp 为终场首领气血与上限。力竭后队友完成击杀，补发奖励时仍保留本人退场血量。旧记录可缺省气血字段。petReport 为实际灵宠贡献，wardBlocked 为金甲丹累计实际减伤 | `[]` |
| world | 当前位置、同图玩家、共享首领的当前世代、随机坐标、本人的自动迎战标记 autoBattle 与本场模式 mode（尚未出手为 null）、按北京时间统计的当日已用次数 daily、攻击与探索冷却、已有游戏联动、宗门、收藏与所得战利品 | `{"region":0,"x":2,"y":2,"daily":{"date":"2026-11-27","normal":1,"elite":0,"explore":0},"nearby":[],"monsters":[],"guild":null,"guilds":[],"collection":[],"recent":[],"fusion":{"pet":false,"garage":false,"partners":false},"nextAttackAt":0,"nextExploreAt":0}` |
| recent | 最近 20 条个人操作与整小时巡猎记录，最新在前，result 为当次结果。新版巡猎结算的 formationXp 为阵法实际增加的修为，naturalXp 为基础修为，bonusXp 为丹药修为 | `[{"at":1800000000000,"action":"refine","result":{"action":"refine","at":1800000000000,"pill":"qi","realm":0,"grade":0,"quantity":1,"message":"炼成炼气阶·下品聚气丹"}}]` |

旧画页只含 `region`、`route`、`story`、`pet`、`mount` 也可直接展示。缺少的时间、人名、宠名和车型保持缺省。更新前已经发出、之后才成功应邀的邀请，会在完成时记录完成时间及能核实的双方展示名，宠物与车的信息沿用发约时已经保存的内容。

只有发起人能在自己的 `journey.outgoingResult` 中看到这封邀请的答复，可重复读取，直到成功发出下一封邀请。答复后结束搭班也会保留这份答复。待答、本人撤回、未经答复就到期、搭班关系在答复前结束，或没有发邀记录时，该字段为 `null`。搭子转手、解约或退社后，未答的邀请从双方驿站消失，发起人可以立即换发。再次请回同一位搭子也需要新邀请。已收藏路线的首张画页仍保留原貌。旧版服务可能省略该字段，升级前未保留的婉拒记录无法追溯。

```bash
curl 'https://fishpi.cn/api/v3/me/cultivation?facePalette=2' -H 'Authorization: Bearer {accessToken}'
```

战报的可选 `petReport` 含同行物种与宠名。opening、pursuit、armorBreak、wave 是先手、追击、甲缝和踏浪分别额外扣除的实际气血；blocked 是荷叶实际为主人保住的气血。convertedBeast 和 convertedHerb 为换出的兽材和得到的灵植份数，usedTide 表示用了奇遇预存的水势。数值已经包含在战报和实际到账奖励中。独行和历史战报可省略这些贡献。普通战看 `expedition.recent[].petReport`，首领看 `world.monsters[].petReport` 和 `world.bossReports`。

同一账号的 `world.companion.growth` 描述家园当前这只宠物，`expedition.companion.growth` 描述本段历练使用的成长。等级取家园总经验，六项技能取已领取的经验。combatSkill、fieldSkill 是主技能和奇遇技能 ID，combatExperience、fieldExperience 为各自经验，level 为宠级。combatBonus 和 fieldBonus 的单位是百分点，encounterOdds 是最终三类奇遇概率，nextTraining 提示下一档。旧版本、旧行程或未知物种可缺少 growth。首领首次出手锁定本代的成长。

`petReport.growthDamage` 与 `growthBlocked` 分别是当次特长实际伤害和挡伤中来自家园养成的部分。已确认没有额外收益时为 0，历史没有记录时可缺省。

有奖携宠历练会同步写入家园。普怪胜利加 1 点宠物总经验，有奖奇遇加 1 点总经验并尝试给奇遇技能加 1 点，获得首领个人奖励加 3 点总经验并尝试给战斗主技能加 1 点。沿用全图共享的每日普怪 6 次、奇遇 3 次和首领 2 次，以事件发生时的北京时间归日。每只宠物的每项技能，累计历练技能点上限为 `2 × floor(家园主动学习经验 / 10)`。主动学习取家园已领取的该项技能经验，扣除此前历练所得。

`expedition.recent[].homeGrowth`、`world.bossReports[].homeGrowth` 返回当次实际到账的家园回执。近期有奖收获 world.recent[] 也保留同一回执，长时间离线后仍可核对。旧行程的手动携宠 explore 也可返回 homeGrowth。旧行程指定路线探访时，rewarded 表示本次是否取得奖励；次数已满时仍可遇见故事、补录缺页，回执省略物资和经验。petId、petName 指这次的宠物，experience、skillExperience 为实际增加量，archived 表示结算时是否记入旧宠档案。skillId 仅在尝试巩固技能时返回。技能增加为 0 且当前仍需补学时，neededHomeExperience 表示距下个可用名额还差的主动经验。独行、仅帮打、试剑、无奖励及旧战报可省略整个回执。重复读取沿用同一份结算。

成长快照的可选 combatHomeExperience、fieldHomeExperience 分别记录当时已到账的两项主动学习经验，combatExperience、fieldExperience 包含已巩固的历练点。离线行程和首领按当时锁定的宠物与成长结算，发给已离家旧宠的经验不会计入新宠。

##### 试剑台对战比较

`GET /api/v3/me/cultivation/spar`

使用 `profile.read`。提供 scenario 时，以当前装备、人物满血、相同回春设置与背包副本，对比独行及四种灵宠。默认无预存水势，不喂兽粮。wounded 以首领最大气血的 25% 开战，其他场景从魔兽满血开始。省略 scenario 时比较装备，两组从满血出发，在本人当前境界面对同一只满血魔兽。已拥有的候选战斗装备用个人持有境阶；尚未拥有的积分装备用商品入门境阶，普通装备用当前境阶。候选专属装备自动激活其战技。自动回春按本人设置与库存副本结算，试打结束后背包、战利品、领奖次数均与开始前相同。

路线试修传 `comparison=path` 与 `discipline`，可用 scenario 和 region 选择目标。未定主修时预览基础功法，两组均借用同境试用主手。化神及以上可在自己的装配上预览仙魔，也可在确定主修前查看两种道途。正式定主修后只可体验本门。两场战报沿用相同同行宠物和耗材副本，current 使用当前功法，candidate 使用候选功法。试打不建立存档、不支出材料、不消耗每日领奖次数。战报中 pathReport 的 damage、blocked 和 triggers 分别是实际追加伤害、实际抵挡与触发次数。有效时 lastDamageHit 或 lastBlockCounter 提供最近一次对应出招或反击的序号。实战首领、普通遇怪和试剑的 `markDamage`、`markBlocked` 保留器纹贡献。

装备战报从第一击起记录 `powerDamage`、`powerBlocked`，分别表示成品主属性相对标准图纸的有效伤害和减伤差。两项允许为负，零表示在这场没有实际差别。`affixDamage`、`affixBlocked` 只记主属性之后、仍在原有 5% 共同上限和有效气血内的词缀收益，缺省按零展示。例如筑基阶 12% 主属性、没有词缀的青竹飞剑，十二击可以比标准图纸多打 12 点，词缀贡献为 0。

历史战报及升级前已出手的首领参与者整场沿用旧口径，均缺少 `powerDamage` 和 `powerBlocked`。如需显示这类记录的 `affixDamage`、`affixBlocked`，应标为「装备随机加成合计」。跨版本续战时，升级后单次出招的回执仍能逐项显示该回合的贡献。发生反击时，`counterattack.powerBlocked` 和 `counterattack.affixBlocked` 对应这一次反击。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| itemId | 装备试打时提供候选装备实例 ID 或未持有的图纸 ID，灵宠和功法比较时省略 | tide-sword |
| target | 装备比较时提供 normal（普通魔兽）或 elite（首领）。灵宠比较时可省略，传入时须与 scenario 相符 | elite |
| discipline | 路线试修时必填，body 炼体或 qi 炼气 | body |
| oath | 路线试修时可选，化神后可传 immortal 或 demon | immortal |
| comparison | 可选字符串。path 试修功法；mine 配合 scenario 对比当前领养宠物的物种基础与家园养成，即使当前独行也可试打 | mine |
| scenario | 可选字符串。normal、full、wounded 分别比较普通魔兽、满血首领和剩四分之一气血的首领 | wounded |
| region | 灵宠比较可选整数，已解锁的地图 0 至 8，省略取当前境界 | 0 |
| mark | 装备试打可选 edge（破锋）或 guard（守元）。与对应部位的 itemId、target 一同提交，两组均用同一候选装备，在青竹谷对比无纹与有纹 | edge |
| seal | 可选。归潮印蓄满后的使用方向，attack 攻击、guard 护身，默认 attack | attack |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| scenario | 灵宠比较时原样返回所选场景 | wounded |
| monsterMaxHp | 灵宠比较时返回魔兽气血上限，monsterHp 为本场开局气血 | 480 |
| companion | comparison=mine 时返回本人的家园灵宠和可选 growth。尚未领养时返回 null，此时省略 base 和 trained | null |
| discipline | 路线比较返回候选体法 | body |
| oath | 路线比较返回候选仙魔，未立道试用为空串 | immortal |
| level | 候选功法重数 | 1 |
| loanItem | 借用主手时返回其图纸 ID | bamboo-gauntlet |
| base | 本人灵宠按物种基础出战的战报，结构同 current | 见 current |
| trained | 同一宠物带当前家园成长出战的战报，结构同 current。与 base 使用相同装备、开局气血、空水势和各自的背包副本 | 见 current |
| reports | 省略 comparison 时，灵宠比较返回五行。species 为 solo 或目录中的物种代号，其他字段沿用战报，petReport 给出实际生效的特长。此处示例节选独行一行。装备比较返回 current 与 candidate | `[{"species":"solo","hits":5,"counters":4,"remainingHp":640,"monsterRemainingHp":0,"won":true,"totalDamage":120,"damageTaken":360}]` |
| itemId | 装备比较返回的候选装备 ID；器纹比较同时返回 mark，region 为 0 | tide-sword |
| region | 模拟地图境阶 | 0 |
| target | 模拟魔兽类型 | elite |
| monsterName | 模拟魔兽名 | 碧鬃狼王 |
| monsterHp | 模拟魔兽初始气血 | 480 |
| current | 当前装配的结果。hits、counters 为出招数、反击数，remainingHp、monsterRemainingHp 为人物与魔兽剩余气血，won 表示击败魔兽，totalDamage / damageTaken 为累计有效伤害 / 承伤。器纹比较时 current 为未刻纹；markDamage、markBlocked、markTriggers 为器纹实际追加伤害、挡伤和总触发次数，edgeTriggers 和 guardTriggers 分别计数，techniqueDamage、techniqueBlocked 为专属战技的实际追加伤害和挡伤。wardBlocked 为当前金甲丹在本场实际挡下的反击伤害，未触发时为 0。accessoryDamage、accessoryBlocked 是头冠、护腕和战靴直接贡献的有效增伤和实际挡伤 | `{"hits":12,"counters":12,"remainingHp":0,"monsterRemainingHp":192,"won":false,"totalDamage":288,"damageTaken":1000}` |
| candidate | 候选装配的同场比较，与 current 各字段单位相同 | `{"hits":12,"counters":12,"remainingHp":0,"monsterRemainingHp":156,"won":false,"totalDamage":324,"damageTaken":1000}` |

##### 查询上次修仙操作结果

`GET /api/v3/me/cultivation/{action}/receipt`

使用第一方 Bearer 和 `profile.read`。用本人的原幂等键查询当时的结果。查询只读取已完成的操作，不会重新提交、扣费或消耗材料。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| action | 路径参数，支持 `gear-buy`（坊市兑换）、`artifact-draw`（神器抽奖）、`trip-print`（装裱）、`trip-frame-buy`（购框）、`supply-buy`（驿站补给）、`recycle`（回收旧物）、`guild-contribute`（宗门共建）、`guild-craft`（宗门丹坊）和 `guild-publish`（宗谱补录） | guild-contribute |
| Idempotency-Key | 必填请求头，字符串，使用原写入请求的键 | payment-example-001 |

返回：

| Key | 说明 | 示例 |
| --- | --- | --- |
| status | 字符串，已完成为 `completed`，截至查询时尚无完成记录为 `not_found` | completed |
| receipt | 仅已完成时返回。包含原操作的 action、at（毫秒）、message 及该操作的实际结果。使用积分或游园币时另含 paidPoints 或 paidCoins | `{"action":"guild-contribute","at":1797048000000,"message":"已为沧浪凝珠丹共建一份，当前 3/6","guildId":"301","theme":1,"realm":0,"date":"2026-12-12","count":3,"cost":{"realm":0,"herb":8,"beast":4,"legacyMain":0,"stones":200}}` |

兑换回执另含商品 `item`、当时报价版本 `revision`、兑换单号 `id` 和积分流水编号 `transferId`。抽奖回执另含原目标 `artifact`、是否命中 `won` 和结算时本期累计次数 `weeklyUsed`。新回执的 `drawPeriod=day` 表示按天累计，旧周回执保持原样。未命中同样有回执。抽奖回执包含积分流水编号 `transferId`，早期回执可缺省该字段。

装裱回执另含原片 source、版本 edition、框样 frame、题签 inscription、落款开关 signature 和购买人得到的作品编号 work。购框回执含 paidCoins。补给回执含原商品 item、原订单的境阶 realm 和北京时间日期 date、实际发放数量 amount、每份报价 price 与实扣 paidCoins；丹药另含 grade（0，下品）。

宗门共建回执含当时的宗门号、目标主题、材料境阶、北京时间日期、该主题提交后的累计份数及实扣 `cost`。炼制回执含藏品 `item` 和实扣 `cost`，旧回执可能没有 `guildId`。补录回执含 `guildId` 和新增页数 `added`。

查无记录时，先重读本人状态，再由玩家按当前价格、次数或宗门进度重新确认。同一请求再次确认沿用原键。日期、宗门、目标主题或材料境阶改变时使用新键。查询出错时可用原键再次查询。

回收查询返回原批次的 `items` 和实收 `stones`。查无记录时按最新库存和报价重新确认，相同批次沿用原键。

```bash
curl 'https://fishpi.cn/api/v3/me/cultivation/guild-contribute/receipt' \
  -H 'Authorization: Bearer {accessToken}' -H 'Idempotency-Key: {requestKey}'
```

##### 执行修仙操作

`POST /api/v3/me/cultivation/{action}`

使用 `settings.write`，传入 `Idempotency-Key` 与 JSON 对象。炼丹、合成、服丹、渡劫、巡猎、自动服药、打坐和升阵可加 `realm` 指定确认时所在的境界，境界变化后需重新查看。网络中断时，坊市兑换、神器抽奖、游园币装裱、购框、驿站补给、旧物回收、宗门共建、宗门炼制与宗谱补录均使用上方的只读查询。其他操作使用原路径、键和请求体恢复。收到成功回执后，重新读取本人当前状态。

| action | JSON 字段 | 用途 |
| --- | --- | --- |
| path-discipline | discipline | 筑基后可选 body 或 qi，确定后永久生效并习得一重功法 |
| path-oath | oath | 已选主修且达到化神后可选 immortal 或 demon，永久生效 |
| path-refine | level | 指定下一重 2、3 或 4。分别在结丹、化神、合体解锁，按该境扣 12 灵植、8 兽材和四倍基准灵石，回执 cost 为实际扣费。成功后重读 path |
| refine | pill、grade，可选 recipe | 默认使用丹药目录的基础方；聚灵丹、回春丹和寻珍丹可传 `"recipe":"regional"` 选地方方。按选方一次扣除主材、副材、指定药引和炉费，回执 grade 为实际成丹品质 |
| synthesize | grade | 四份当前品质同阶药引换一份高一品药引；grade 为 0–2 |
| recycle | items、stones | 整批回收结算为灵石。旧境丹药与材料每组提供 realm、item、grade、quantity，item 取丹药代号或 `herb`、`beast`、`legacy`、`dew`、`catalyst`，丹药和药引 grade 为 0–3，无品级材料为 0。打造装备每件只传 instanceId。同一组库存或同一件装备只能选一次。stones 是确认时的总额。库存、装备可回收状态或报价变化返回 409。回执在 items 各行返回实收 stones，装备行另有实例编号、图纸 item、realm、quantity（1）及已有的 grade 和 affix。断线可用原键查询结果 |
| use | pill、grade | 服用当前境界指定丹药。消耗一枚引境丹开启突破，品质药力保留到过关。丹方目录列出品质的最大加成，服用回执 `actual` 给出本次不使用护劫丹时实际增加的百分点。首次筑基固定 100%，下品即可。护劫丹在渡劫时选择 |
| breakthrough | 空对象，或 guard、grade | 发起突破。guard 为 guard 或 violet，一次最多选一枚。成功率提高时消耗，裸渡已达 95% 或必过时保留 |
| hunt | active；配置路线时传 region、path，携宠时传 petId，可选 feed、preferHerbs、suppliesOnlyWhenRewarded | 摸摸獭的 preferHerbs 默认为 false，开启后以本人的 1 份兽材换回 2 份同图灵植。开启、变更或暂停同一趟后台历练。region 取已解锁的地图 0–8，footprints 为独行，scent 为携当前灵宠，feed 允许普通战使用一份兽粮。普通战补给保护 suppliesOnlyWhenRewarded 可随独行或携宠路线设置，省略时保留上次选择，首次默认 true。只传 active 时沿用已保存的设置 |
| meditate | active | true 开始打坐并结束巡猎，false 停止打坐。主动开始巡猎会离开打坐，两种活动共用每日阵时 |
| artifact-draw | artifact、price | artifact 为 bottle 凝霞丹瓶、mirror 山海留影镜、mist-bell 听澜铃（结丹）或 bamboo-traveler 青篁行者（炼气）。price 为确认时的社区积分价格。每抽 256 积分，独立命中所选目标的概率为 1/400，无保底。四件按账号共用每天 5 抽，北京时间零点刷新且次数不累积。已拥有的目标不能再抽。命中与未命中均返回 won、paidPoints、drawPeriod 及兼容字段 weeklyUsed（本日累计） |
| artifact-convert | realm、pill、grade | 持有凝霞丹瓶后可选已解锁境阶的一枚上品（2）或极品（3）丹，分别消耗 2、1 次瓶息，另付目标境阶两倍基准灵石，必得同丹同阶的神品（4）。首次获得满 3 息，此后每满 24 小时恢复 1 息，上限 3。回执 spentGrade 为原品级，chargesUsed 为花费瓶息，cost 为本次实付成本 |
| artifact-designate | region、event | 持镜者指定已解锁地图及 herbs（灵草药脉）、ore（灵石矿脉）、healer（山间药师）之一。该图下一次有奖奇遇兑现，沿用探索领奖额度。其他地图或无奖探索保留预约。每天至多兑现一次，按北京时间、实际事件时间结算；未兑现可跨天保留 |
| formation-upgrade | level、cost，可选 realm、ascended | 传回目标重数与本次灵石报价。建议同时传本人 realm 和 next.ascended，升阵前会重新核对境界和飞升状态。报价期间飞升会返回 409，须查看新的修为收益再确认 |
| autoheal | threshold、grade | 设置每场战斗至多服用一枚回春丹；气血阈值为 0–99 的整数百分比 |
| rubbing | realm、ink | 制作已解锁地图的图录，ink 取 plain（素墨）或 color（彩墨）；可重复制作 |
| gear-buy | item、revision、price | 按确认时的报价版本与整数价格兑换一件永久积分商品。境界、前置物品、余额与重复持有在结算时核对 |
| gear-forge | item、realm | item 为图纸。同一图纸可炼出多件，各自保存 instanceId、grade、power 和 affix。消耗指定地图的灵植、兽材及灵石打造普通装备 |
| gear-reforge | item、realm | item 为实例 ID。 将已拥有的战斗装备从现阶重铸至下一阶，realm 为目标境界 |
| gear-equip | slot、item | 穿戴指定部位，空 item 表示卸下。每个部位可独立换装。切换本命法宝用 slot=relic，切换 outfit 保留当前纸娃娃的捏脸和佩剑。配色依目录的前置条件使用，更换套装时自动卸下不适用的配色 |
| gear-look | robe、hat、basket、sword、可选 outfit（完整套装 ID），可选 face；或仅 `reset: true` | 一次提交整套衣服及独立的佩剑开关。前三项依次为 robe、hat、basket：全 false 为练功短衫，仅 robe 为 true 为素色道袍，全 true 为烟波钓客。穿青篁行者时传 outfit=bamboo-traveler，三项依次为 true、false、false。前两套免费，钓客服、青篁行者和佩剑须已持有。省略 face 保留捏脸。reset 恢复当前时装立绘，同图道友的 paperDoll 变为 null |
| gear-engrave | item、mark | 为已拥有的武器刻破锋（edge），或为法衣刻守元（guard）。消耗和适用部位取 gear.marks；回执含物品、器纹及实际材料消耗 cost。已有同纹时无法重复刻，重铸保留器纹 |
| gear-attune | item | 选择已穿戴的一件专属战斗装备激活战技，包括直购装备或听澜铃；空串解除共鸣 |
| trip-go | region、route | 选择已解锁的地图和路线，独自完成游记；route 为 foot、pet 或 cart |
| trip-invite | region、route、peer | 按搭子 ID 发出一份同行邀请 |
| trip-accept | ticket | 受邀人接受同行 |
| trip-cancel | ticket | 受邀人婉拒，或发起人撤回自己的邀请 |
| supply-buy | item、realm、price、date | 按 journey.supplies 报价购买一份。food 为兽粮 3 份 / 120 游园币，heal 为本人当境下品回春丹 1 枚 / 180 币，ward 为本人当境下品金甲丹 1 枚 / 240 币。当天已买该商品、余额不足或报价日期、境阶、价格发生变化时返回 409。断线后先用原键读取成交回执，支付前须重新确认最新报价。 |
| trip-print | source、edition、frame、inscription、signature、price | 用游园币装裱青竹谷原片。edition 为 single / pair，frame 为 plain / bamboo，inscription 为 story / place，signature 为布尔值，price 为确认的整数价格。可核实同行的双方可选双份，由购买方付款，同行方待领。每位玩家在同次行程最多获得一幅 |
| trip-frame-buy | price | 用已确认的整数价格永久购买青竹溪石框 |
| trip-print-claim | work | 免费领取本人待收的同行画 |
| trip-print-style | work、frame | 为已领取的作品免费更换已解锁的框样 |
| trip-print-hang | work | 在洞府展示本人已领取的作品；空串收起。与原画页共用一个展示位 |
| trip-frame | page | 将本人已获手记装裱；首游标识为 `region/route`，最近重游留影为 `mirror:region/route`，空串收起 |
| garden-gather、garden-plant | region | 采集对应地图种样，或在本人灵圃种植 |
| garden-harvest | 空对象 | 在成熟后收取染方，配色从衣橱选择 |
| travel | region、x、y | 移到已解锁地图格子，坐标从 0 开始 |
| attack | region、target、generation；可选 mode、feed、seal | 仅当前代首领（elite）。已参战且归潮印蓄满时可选攻印 attack 或护印 guard。普通遇怪由历练自动处理 |
| boss-join | region、generation；可选 mode、feed | 前往当前代首领所在地并参战。mode 为 reward（领奖）或 assist（仅助战），feed 允许携宠在首次反击时消耗一份兽粮。击败、力竭或撤出后结束本次迎战 |
| boss-leave | 空对象 | 撤出本次首领战 |
| explore | 旧行程传空对象或 path；走指定路线时可传 region，携宠必须传 petId | 仅适用于尚未配置后台历练的角色。空对象按当前地图普通探索；指定路线时 region 须为当前地图，省略仅适用于青竹谷。指定路线的首遇可在领满后收录。 |
| guild-create | name、theme | 人物达到结丹后可创建宗门并成为成员，theme 取目录的主题编号。境界不足返回 409 cultivation_world_conflict |
| guild-join | guildId | 加入有空位的宗门 |
| guild-leave | guildId、confirmDissolve | 传当前宗门 ID 和布尔值。普通退出传 false。仅在明确确认解散时传 true，且须为最后一人。成员情况或所属宗门变化时返回 409 guild_membership_changed，重读本人状态后重新确认。旧客户端的空对象仅可用于多人宗门的普通退出。 |
| guild-contribute | guildId、theme、realm、date | 为指定客方共建一份。date 取本人状态的 world.daily.date，realm 取已达到的材料境阶。按目录 world.guildStudy 扣料，六份后全宗开放该方。每账号按北京时间每天一份，两张客方共用，换宗也不重置 |
| guild-craft | 同时提供 guildId 和 theme，可选 realm | 在当前宗门炼制已开放的主题收藏。旧客户端同时省略宗门号和主题时只炼本门方。只传其中一项会返回 422 invalid_request。realm 默认当前境阶，可选已达到的旧境阶。每次消耗同阶灵植 48、兽材 24 和基准灵石 24 倍。每人每个主题在每个境阶限炼一次，炼成时自动补上宗谱缺页 |
| guild-publish | guildId | 免费将本人收藏中已开放主题的缺页一次性补入宗谱，保留个人藏品。没有可补录的页面时返回 409 cultivation_world_conflict |

宗门号使用字符串。共建、炼制和补录都核对当前宗门，退宗或与所传 `guildId` 不符时返回 409 `guild_membership_changed`。本门方无需共建。日期变化、今日已共建、目标已完成或目标丹方尚未开放就尝试炼制时，返回 409 `cultivation_world_conflict`，请重读本人状态。多人同时提交最后一份时，仅成功者扣料。其他成员仍能为个人收藏炼同主题同境的丹，但不会覆盖宗谱上的首录者。

旧版分件搭配中，`hat` 或 `basket` 任一为 true 即视为穿着整套烟波钓客。本人 `gear.equipped.outfit` 和同图道友的 `outfit` 均返回当前套装 ID。烟波钓客为 `fisher`，两套免费衣服均为空串，由 `paperDoll.robe` 区分。竹青与霞红只可搭配烟波钓客。

`gear-look.face` 需要同时提供四个造型字段。脸型 `shape` 支持 oval、square、round、heart。肤色 `skin` 支持 wheat、fair、umber、honey、rose。发型 `hair` 支持 knot、short、silver、twin、braid、pony、wave。眼形 `eyes` 支持 calm、keen、apricot、smile、peach。四类免费搭配共 700 种，实际可保存项以目录 `gear.faceOptions` 为准。旧像素搭配无 face 时依次显示 oval、wheat、knot、calm。

目录支持自定颜色时，face 可另带 `hairColor`（发色）、`irisColor`（瞳色）。每项独立处理。传 `"#35A8C2"` 这类六位十六进制颜色可覆盖原色，传 JSON `null` 可恢复当前造型原色，省略则保留该项上一次的选择。例如 `{"shape":"heart","skin":"rose","hair":"wave","eyes":"peach","hairColor":"#35A8C2","irisColor":null}` 会保留波浪发型、更新发色并恢复桃花眼本色。本人保存的 `gear.face` 和启用搭配的 `paperDoll.face` 以小写 `#rrggbb` 返回自定色，使用原色的项会省略。同图道友读取当前启用的搭配时使用相同结构。

首次有效出手锁定本人与该世代魔兽的主修、道途、功法重数、本命和装备，此后重连沿用同一进度。首领视图的 queuedSeal 表示预定的下次放印方向，未预定时为 null。technique、hits、counters、charge 分别表示已锁定的战技、有效出招数、反击数、归潮印蓄力。离场后重返同一世代延续进度。同图道友的 `world.nearby[].portraitVariant` 是该玩家已选的立绘款式（`male` 或 `female`），省略时按男款展示。固定穿搭仅有本人保留的捏脸记忆时，公开角色使用当前款式的默认脸。

同图道友的 `world.nearby[].paperDoll` 使用与本人相同的四个展示开关或 null，另有 outfit 与 dye 指定套装和配色。本人 gear.equipped.relic 与同图道友 world.nearby[].relic 分别表示各自穿戴的本命法宝，值为 wood-seal（青木印）、tide-seal（归潮印）、mist-bell（听澜铃）、mountain-bell（镇岳钟）、scarlet-fist（赤煞拳印）、water-mirror（照水灵镜）、ember-banner（烬魂幡）或空串（未穿戴）。搭配纸娃娃或使用固定立绘时均独立展示；切换共鸣及旧衣橱佩剑开关只改变各自对应的设置。旧版服务的同图行可省略 relic。

持有山海留影镜后，已完成过的路线再次成行会在本人 journey.reflections 保存最近一张重游留影，字段同 journey.pages。原首游画页保留。

报价变化后重读目录并再次确认；已拥有的永久商品不能重复兑换。归潮印和烟波钓客继续支持积分直购。装备从其入门境界开始，重铸逐阶花目标地图灵植 12、兽材 8 和四倍基准灵石。专属战技在随机普通战、首领战与试剑台按实际回合结算。

每个北京时间自然日，九图共用普通怪 6 场、精英 2 场、探索 3 次领奖机会。按击杀、探索发生的当日扣次。助战及额度耗尽者的战利品份额作废。兽粮只在有灵宠参战且实际触发反击时扣除，一场至多一份，先减免该次反击伤害的 25%（减免量向下取整），再判定回春丹。

聚灵阵按北京时间每天共享两个有效修炼小时，切换打坐与巡猎、升级阵法或突破境界均沿用当天剩余阵时。无阵时也可打坐。阵法与打坐只提供人物自然修为，满境后修为封顶，当天剩余阵时可在突破后继续使用。在首领战中请先结束战斗再开始打坐。丹药的本境 3% 额度单独结算；聚灵丹、寻珍丹、材料与历练事件仅随巡猎推进。单次离线最多结算 24 小时，重连后以本人状态为准。

`pill` 取 `qi`、`spirit`、`barrier`、`entry`、`guard`、`violet`、`recovery`、`heal`、`treasure`、`mend`、`ward`、`forage`。养元丹（mend）供战外调养，依品质回复最大气血的 15%／25%／35%／45%／65%，力竭时须先休整。金甲丹（ward）使下一次本境首领反击伤害降低 10%／20%／30%／40%／60%，实际减免见 counterattack.wardBlocked。采芝丹（forage）在下一次本境有奖奇遇额外获得 2／4／6／8／12 份当地灵植，reward.forageHerb 已计入 reward.herb；旧行程的手动 explore 回执将 forageHerb、herb 直接放在 data 下。两种待触发药效均可分别保留一份，成功突破时余效结束。普通与紫霄护劫丹的加成单位都是百分点。开关、炼丹、渡劫、服药成功后可从回执读取当次结果。服药回执和既往服药记录使用服药时的境界门槛显示修为比例。下品至极品聚灵丹分别在 8 个有效巡猎小时内释放本境门槛的 0.6%、1.2%、1.8%、2.4%。新服的神品聚灵丹在 6 个有效巡猎小时内释放 3%。此前已服的神品仍按原 8 小时结算。暂停保留剩余时长，离线按有效巡猎计，突破本境时余效结束。它与聚气丹和破障丹的额外修为共用本境 3% 额度；本境剩余修为及额度会限制实际所得。服药回执的 realmPercent 是整颗名义百分数，projectedBonusXp 是按当前状态预计可得的修为，服用时 xpGranted 为 0。历史加速丹回执使用 percent 记录原速度加成。破障丹单列升层后的额外增益。百分比向下取至小数点后两位，正收益低于 0.01% 时显示“不足 0.01%”。战斗物资和后来结算的连续巡猎药效可在状态中查看。请求内容已变化的旧键返回 409。

神品聚气丹立即补本境门槛的 2%。神品破障丹升一小层并额外补 1%，每境一次。神品引境丹开关时锁定 +10 个百分点，旧神品已开启的关卡保留 +8。神品护劫、紫霄护劫分别加 30、40 个百分点，同次限用一种；首次筑基必过，其余前三次最高 95%、第四次必过。神品归元缩短 85% 剩余调息，回春恢复 75% 最大气血，寻珍持续 4 个有效巡猎小时，每次普通兽材结算有 60% 概率多得 3 份。

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| action | 已结算的动作 | refine |
| at | 结算时间戳 | 1800000000000 |
| message | 可直接展示的结果 | 炼成炼气阶·下品聚气丹 |
| grove | 路线探索当次的故事，字段同 world.encounterJournal 的单项。首次完成写入手记，重走同一路线可看到本次故事。旧青竹谷回执读出时补 region=0；独行 companion 为 null，普通探索省略 grove | `{"region":0,"path":"footprints","title":"溪边足印","story":"沿足印来到溪边。","at":1800000000000,"companion":null}` |
| level | 升阵成功后的阵法重数，cost.stones 为此次扣费 | 3 |
| recipe | 选地方方炼丹时回传，基础方省略 | regional |
| forageHerb | 旧行程手动探索的当次采芝加成，已计入 herb | 4 |
| guildId | 建宗、入宗、共建、宗门炼制或补录时的宗门号，旧炼制回执可省略 | `"301"` |
| theme | 共建的目标主题编号。宗门炼制的主题在 item.theme | 1 |
| realm | 共建所用材料境阶。宗门炼制的境阶在 item.realm | 0 |
| date | 共建或购买补给时的北京时间日期 | 2026-12-12 |
| count | 本次共建后该主题累计的份数 | 3 |
| added | 本次免费补入宗谱的页数 | 2 |
| cost | 炼丹、共建或收藏时实扣的灵植、兽材、旧主材与灵石。reagents 按种类列出实际扣除的当地副材，消耗药引时还返回档次和份数 | `{"realm":0,"herb":6,"beast":2,"legacyMain":0,"stones":200,"catalystGrade":0,"catalystsUsed":1}` |
| item | 装备兑换、打造、重铸时为物品 ID；宗门制作时为藏品对象 | tide-sword |
| id | 积分兑换单号 | 1800000000000 |
| transferId | 对应的社区积分流水 ID | 1800000000001 |
| paidPoints | 兑换实际扣除的社区积分 | 512 |
| revision | 兑换时核验的报价版本 | 1 |
| extraDamage | 手动攻击本次实际造成的战技附加伤害 | 3 |
| counterattack | 如发生反击，gearBlocked 为所穿装备实际减伤，wardBlocked 为金甲丹在这次反击实际挡下的伤害 | `{"damage":90,"healed":0,"grade":0,"hp":910,"foodUsed":false,"blocked":0,"gearBlocked":0}` |
| grade | 炼丹为实际品质，点化为新丹品质 4，服丹为使用的品质 | 0 |
| actual | 服丹实际药效，含义按 unit 判定 | 4000 |
| success | 突破是否成功；操作成功但未过天劫时为 false | true |
| chance | 本次渡劫的最终成功率，整数百分比 | 71 |
| consumedGuard | 本次渡劫是否消耗护劫丹 | true |

```bash
curl 'https://fishpi.cn/api/v3/me/cultivation/refine' -H 'Authorization: Bearer {accessToken}' \
  -H 'Idempotency-Key: {requestKey}' -H 'Content-Type: application/json' \
  -d '{"realm":1,"pill":"qi","grade":2}'
```

例如，百草堂成员选择炼气阶材料，为听涛阁的沧浪凝珠丹共建一份。请将示例中的宗门号和日期换成本人状态中的实际值。

```bash
curl 'https://fishpi.cn/api/v3/me/cultivation/guild-contribute' -H 'Authorization: Bearer {accessToken}' \
  -H 'Idempotency-Key: {requestKey}' -H 'Content-Type: application/json' \
  -d '{"guildId":"301","theme":1,"realm":0,"date":"2026-12-12"}'
```

#### 摸鱼小镇

##### 读取我的小镇

`GET /api/v3/me/town`

需要网站第一方 Bearer 和 `profile.read`，无请求参数。只读本人的现有成果，不创建角色、收车、收菜、结算经营或代替搭子接单。日期按北京时间计算，时间戳为毫秒。旧玩法仍按各自原接口领取、应邀或切换布置。

响应字段

| Key | 说明 | 示例 |
| --- | --- | --- |
| revision | 小镇存档版本，尚未保存为 0 | 1 |
| serverNow | 当前时间 | 1797800400000 |
| day | 当前日期，农场联动原样传回 | 2026-12-21 |
| nextDay | 下一次日切 | 1797868800000 |
| season | 季节 | 冬 |
| weather | 农场天气 | sun |
| balance | 账号游园币，未开户为 null | 100 |
| pinwheel | 纸风车是否已摆放 | true |
| tune | 当前风铃路线，空串表示已收起 | foot |
| souvenirs | 已收藏音色的路线 | ["foot"] |
| stamps | 小镇纪念章，按盖章顺序排列。每项包括地点 stop 和首次盖章的北京时间日期 day。旧存档和新玩家初始为空数组 | [{"stop":"home","day":"2026-12-22"}] |
| recipes | 摊主练习单已做过的菜 | ["clear-cup"] |
| guide | 本人小镇导游，出发前 active 为 null，旧存档默认没有路线和手记 | {"active":null,"done":[],"pages":[]} |
| guide.active | 本趟三站、青竹谷画页及是否借样本。marks 按站序给已收的画签编号，signal 为当前风铃提示。三站走完后 signal 变为 null，detail 才给出要找的画签编号 | {"stops":["farm","valley","delivery"],"page":"foot","borrowed":true,"marks":[2],"signal":"WL","detail":null} |
| guide.done | 依首次走通顺序记录三站路线。相同顺序只算一次，与画页和借阅无关，最多 120 条 | [["farm","valley","delivery"]] |
| guide.pages | 最近走通的六条不同路线，重走会更新并排到末尾。found 是寻访到的地点，day 为完成时的北京时间日期 | [{"stops":["farm","valley","delivery"],"page":"foot","borrowed":true,"detail":2,"found":"farm","day":"2026-12-26"}] |
| host | 本人的一日东家。首次开席前 active 为 null，pages 为空数组，旧存档也会从本人已有的手记认出老客 | {"known":[],"active":null,"pages":[]} |
| host.known | 可选的老客桌。根据本人丰收夜市和换班掌勺已招待的客人，依 boat、post、herb 顺序去重。已开席或留有东家手记的老客桌仍可选 | ["boat","herb"] |
| host.active | 当前桌 group。未拟菜单时 menu 为 null，未出餐时 order 为 null，回访完成或撤桌后 active 为 null | {"group":"street","menu":["soup","pepper-skewer","cake"],"order":null} |
| host.pages | 东家手记。每桌每位回头客只留最近一次，按完成顺序排，最多十二页。guest 和 dish 是回头客和回访菜，day 为完成时的北京时间日期 | [{"group":"street","menu":["soup","pepper-skewer","cake"],"order":["boat","herb","post"],"guest":"herb","dish":"clear-cup","day":"2026-12-26"}] |
| fair | 本人的渡口花市。没有农场时可借花篮独自办展，未开始时 active 为 null | {"week":"2026-12-21","skills":[],"choices":[],"active":null,"pages":[],"visits":[]} |
| fair.week | 本周一的北京日期 | 2026-12-21 |
| fair.skills | 当前空闲伙伴已学会的可用本领。始终可以步行 | ["expression"] |
| fair.choices | 已留种的招牌，fresh 表示本周完成留种或亲手收过这个稳定品种 | [{"crop":"lettuce","variant":"奶油生菜","use":"青禾·奶香菜卷","fresh":true}] |
| fair.active | 依次记录选种时的 crop、来客 guest、当时的 fresh 和路线 route，送达后再有 destination、byCar，帮忙后增加 decoration、source。街坊帮忙时 source 为 null，搭子只记菜名、本人分工和星级 | {"crop":"","guest":"gardener","fresh":false,"route":"walk"} |
| fair.pages | 最近 12 张纪念照，后完成的在后面。除完整筹备记录外，另有图样 motif、是否染色 dye 和完成日期 day | [] |
| fair.visits | 最近 12 次本人回访，按周递增 | [{"week":"2026-12-21","day":"2026-12-24","crop":"lettuce","guest":"herb","style":"carry"}] |
| exhibit | 本人的三年小展。可同时保留一份草稿和一份定稿。两者初始均为 null | {"choices":[],"active":null,"edition":null} |
| exhibit.choices | 小镇和农场已有的展品，每类一件，最多十六件。荷塘小路和渡口点灯另从本人池塘选。piece 为来源，stop 为重访地点，day 为回忆日期，仅渡口开饭为 null | [{"piece":"stamp-home","stop":"home","day":"2026-12-24"},{"piece":"supper","stop":"pond","day":null}] |
| exhibit.active | 选件时保存的草稿。revisited 为 true 表示已完成重访，可以留题 | {"piece":"stamp-home","stop":"home","day":"2026-12-24","revisited":true} |
| exhibit.edition | 最近定稿。question 为从左到右的三件摆件，cover 为封面，boundDay 为定稿日，edition 为从 1 开始的版次 | {"piece":"stamp-home","stop":"home","day":"2026-12-24","question":["pinwheel","basket","bamboo"],"cover":"snow","boundDay":"2026-12-26","edition":1} |
| shift | 本人的换班掌勺。有别于丰收夜市的 harvest.shift。首次读取 active 为 null，pages 和 seals 为空数组 | {"active":null,"pages":[],"seals":[],"offers":[]} |
| shift.offers | 本人和搭子实际出餐留下的客单。ticket 为客单编号，role 是本人当时的分工，runner 跑堂，cook 掌勺。每种菜最多一项 | [{"ticket":"12345","dish":"clear-cup","role":"runner","stars":3}] |
| shift.active | 开摊时固定的选择和本轮题面。first 是交班时确认的排列，未交班为 null。source 为带入的分工、主菜、评价，不含客单号。与街坊开摊为 null | {"lead":"listen","pick":"boat","source":null,"first":null,"board":{"layout":"102","clues":[{"kind":"with","a":0,"b":0},{"kind":"without","a":1,"b":2}]}} |
| shift.pages | 第一列的招牌主菜、小食、客人、开局、北京时间日期和来源。按出餐顺序排，主菜和小食相同保留最近一页，最多九页 | [{"dish":"clear-cup","side":"cake","guest":"boat","lead":"listen","day":"2026-12-25","source":null}] |
| shift.seals | 带双人单完成换班，按本人原分工和主菜记首次印记，最多六枚 | [{"role":"runner","dish":"clear-cup","stars":3}] |
| post | 本人两岸通邮。无在途口信时 active 为 null，未收过信时 letters 为空数组 | {"active":null,"letters":[],"idleCar":null} |
| post.idleCar | 出发可用的自家车，优先最近用过的车，忙时按车库顺序选其他空闲车。无可用车为 null。不会更改 parking | {"id":"creek","name":"摸摸獭·溪岸皮卡","paint":""} |
| post.active | 当前口信、出发车型（步行为空串）、已盖戳岸数、两岸路图和问错过的街坊 | {"letter":"lantern","car":"","stamps":0,"banks":[{"entry":2,"exit":3,"tiles":"510324"},{"entry":3,"exit":3,"tiles":"323532"}],"misses":[]} |
| post.active.banks | 依次为西岸、东岸。entry 是左边入口行号，exit 是右边出口行号，均从 1 到 3。tiles 是六位方向串。已盖戳的岸返回玩家的走法，其余返回起始路图 | [{"entry":2,"exit":3,"tiles":"510324"},{"entry":3,"exit":3,"tiles":"323532"}] |
| post.letters | 从早到晚，每封口信的步行、驿车各留最近一封回信，共至多 18 封。day 是送达日 | [{"letter":"lantern","car":"","day":"2026-12-25"}] |
| window | 本人窗前小展。suppers 是已开张的菜单编号，active 是尚未寄出的展品，letters 依次保留每位游戏街坊每种题字最近一次回信，最多六封 | {"suppers":[],"active":null,"letters":[]} |
| album | 本账号唯一的冬日画册。尚未装订为 null，改版只保留最新版 | null |
| album.edition | 第一次装订为 1，每次改版加 1。写入时用小镇 revision | 1 |
| album.day | 本版装订的北京时间日期 | 2026-12-22 |
| album.snow | 雪伙伴 | cat |
| album.seat | 雪伙伴位置 | yard |
| album.note | 题字编号 | home |
| album.spring | 青竹谷画页。旧画页没有完成时间时 day 为 null，留白整页为 null | {"route":"foot","day":"2026-12-21"} |
| album.summer | 灯船或祝福灯。at 是原始毫秒时刻，祝福编号 wish 仅互动灯有值，留白为 null | {"lamp":"moon-foot","at":1797800400000,"wish":""} |
| album.autumn | 已做过的菜。仅丰收夜市有 guest、day，鱼丸菜谱对应空串和 null。仅联名菜有 1 至 3 星，其他为 0。留白为 null | {"recipe":"soup-tomato","guest":"boat","day":"2026-12-21","stars":0} |
| album.stamp | 已收集的纪念章和取得日期，未盖为 null | {"stop":"pond","day":"2026-12-21"} |
| harvest | 本人的丰收夜市，随时可以独立开摊 | {"rounds":0,"cartMs":60000,"carMs":30000,"banner":"","banners":[],"pages":[],"shift":null} |
| harvest.rounds | 三位客人都已招待的晚数 | 1 |
| harvest.cartMs | 免费手推车的到店间隔，毫秒 | 60000 |
| harvest.carMs | 自家车运料的到店间隔，毫秒 | 30000 |
| harvest.banner | 小院和餐车当前悬挂的摊旗，空串为收起 | boat |
| harvest.banners | 已获摊旗，前三面对应各自的客人，三类菜各端出过一种农家口味再得 koi | ["boat","post","herb","koi"] |
| harvest.pages | 按首次上菜顺序保存的食谱，每道菜每种口味只记一页，含客人、菜、作物和北京时间日期，至多 12 页 | [{"guest":"boat","dish":"soup","crop":"tomato","day":"2026-12-22"}] |
| harvest.shift | 最近一晚，未出过摊为 null。三单完成后保留到再次开摊 | null |
| harvest.shift.openedAt | 开摊时刻，毫秒 | 1797800400000 |
| harvest.shift.car | 运料车型，手推车为空串 | creek |
| harvest.shift.orders | 按招待顺序排列的三单。readyAt 为到摊时刻，单位为毫秒。crop 为 null 表示尚未上菜，空串表示已上原味菜，其他值为已上农家菜的作物编号 | [{"guest":"boat","dish":"soup","readyAt":1797800400000,"crop":""},{"guest":"post","dish":"bread","readyAt":1797800430000,"crop":"scallion"},{"guest":"herb","dish":"cake","readyAt":1797800460000,"crop":null}] |
| harvest.tables.active | 正在备菜或招待的席面，未接单或已结束时为 null | null |
| harvest.tables.active.story | swap 丰收换桌、taste 新客试菜、return 旧客回头，依次解锁 | swap |
| harvest.tables.active.harvest | 接单后最先收获的六块不同的田。plot 是从 1 开始的地号，crop 是收获的作物。分次收按入库顺序，一次收多块按地号升序 | [{"plot":2,"crop":"scallion"},{"plot":5,"crop":"lettuce"}] |
| harvest.tables.active.orders | 开席前为空数组。开席后两桌按招待顺序排列。guest 标明客人，courses 是头道、主菜、收尾各自可选的地号，served 为空数组或已端出的三个地号 | [{"guest":"boat","courses":[[1,2],[3,4],[5,6]],"served":[1,3,5]},{"guest":"post","courses":[[1,2],[4],[5,6]],"served":[]}] |
| harvest.tables.memories | 仅本人可见的已完成席面，字段同 active，另有完成时的北京日期 day。按完成顺序记录，每段每种先后只保留最近一席，最多六席 | [] |
| pet | 当前宠物、活动、口粮、摆件和布景，无宠物为 null | null |
| parking | 最近停过的车或首辆车，含配色和当前停车计费上限时刻，未开车库为 null | null |
| mountain | 青竹谷画页和灵圃进度，未入门为 null。旧画页未记录首游时间时 completedAt 为 null。散步人物使用当前对外搭配 look 和适用染色 wornDye（未使用时为空串）。dye 仍表示是否已掌握青竹霜 | null |
| market | 已加入搭子社、经营人数、最近保存的客单状态、鱼灯和已出餐的联名菜谱 | {} |
| farm | 农场版本、等级、成熟时间、仓库余量、可装箱品种与收购余量，未开垦为 null | null |
| farm.goods | 已解锁的原目录作物。每项包含 id、name、库存 stock 和整箱报价 total | [] |
| farm.extraGoods | 同样格式的已解锁扩展作物。合并两段列表后选配送品种 | [] |
| farm.workshop | 本人收藏与摆放，含 made、placed、windmill。只展示本人确认的陈列位置 | {"made":[],"placed":{},"windmill":""} |
| farm.preview | 已开垦时按地号展示 1～3 号田。育种株另有 strain，含义同农场。空地为 null，有作物的地块含 crop、plantedAt、readyAt 和 watered。farm.dates 仍包含整座农场已播种的田地 | [null,null,null] |
| farm.shopOrders | 开垦后返回老铺进度。completed 为已完成的不同订单数，total 为可出题总数，stage 为 choose 等待出题、first 等第一解或 second 等第二解 | {"completed":1,"total":487,"stage":"choose"} |
| farm.seedSeals | 已开垦时返回本人收集的种子印种类数，0 至 6，不显示题面 | 1 |
| farm.trial | 已开垦时提供本人的试种牌位置、田间食谱和当前主打菜。字段与农场 trial 相同，省略 previous | {"plot":0,"recipes":[],"featured":null,"rotation":{"recipes":[],"featured":null}} |
| delivery | 已取出货物的在途订单，包含发货时确定的总价和送达时间，没有则为 null | null |
| sentToday | 当天已发货，取回不返还次数 | false |
| exchangedToday | 当天已换口粮 | false |
| searchedToday | 当天已寻种 | false |
| boxSize | 每箱同种作物份数 | 3 |
| riceCost | 换一份口粮的水稻份数 | 2 |
| seeds | 寻种得到的萝卜种子份数 | 2 |
| walkMinutes | 步行分钟数 | 20 |
| carMinutes | 借用车库配送路线所需分钟数 | 5 |

```bash
curl https://fishpi.cn/api/v3/me/town -H 'Authorization: Bearer <访问令牌>'
```

##### 操作我的小镇

`POST /api/v3/me/town/{action}`

需要网站第一方 Bearer、`settings.write` 和 `Idempotency-Key`。JSON 必填整数 revision。关联农场的 dispatch、collect、recall、food、search、trial-serve 和以下四个 table- 操作还要带 day 和 farmRevision，分别取自 day 和 farm.revision。下表列其余必填字段。

| action | 额外字段 | 说明 |
| --- | --- | --- |
| pinwheel | place | 布尔值，放置或收起免费纸风车 |
| stamp | stop | 主动盖章。home 小院、farm 农场、valley 青竹谷、pond 渡口、delivery 驿站、market 夜市。每个地点每个账号一枚，无前置玩法、费用或奖励。日期由服务器记录。不接收坐标、轨迹或客户端日期。未知地点返回 422，重复盖章返回 409，原操作原键重试返回原回执 |
| cook | customer、first、second | 通勤客 commuter 用 broth 和 cup，乐手 musician 用 chili 和 skewer，渔夫 fisher 用 kelp 和 pot。备料顺序不限，分别收录 clear-cup、pepper-skewer、kelp-pot。选错返回 422，不消耗库存 |
| fair-visit | day、crop、farmRevision、style | 每周一次。选本人 fresh 为 true 的招牌，带走 carry 或点缀摊头 display。使用当日日期和当前农场版本，不消耗库存 |
| fair-start | day、crop、farmRevision、route、petId | 以当日日期选择已留种的招牌，传基础作物编号和农场版本。借花篮传空串和版本 0。步行 walk 的 petId 传空串，找种袋 exploration 或问花色 expression 传本人当前伙伴编号 |
| fair-send | destination、car | 送往石桥头 bridge 或夜市 market。步行 car 传空串，驿车传当前 post.idleCar.id。只在出发时检查，不占用车辆 |
| fair-help | decoration、ticket | 选摊饰 stall 或花形餐盒 box。请街坊帮忙传空串，引用本人双人摊已出餐的成果时传 shift.offers 中的 ticket |
| fair-finish | motif、dye | 选 sample 街坊花样，或本人青竹谷的 foot、pet、cart 画页。dye 为布尔值，true 需要已持有青竹染方。保留纪念照，不增加修仙收藏 |
| fair-cancel | 无 | 只收起本次未完成的花市，保留个人纪念照和回访记录 |
| guide-start | stops、page、borrowed | 按顺序选三个不同的散步地点，选一张本人已有的青竹谷画页。没有画页时可借街坊样本 |
| guide-ring | stop、tones | 当前站点和实际敲铃的顺序。答对后按站序收下一张画签 |
| guide-find | stop | 集齐三张后，回到画面线索对应的站点，完成本趟行程 |
| guide-cancel | 无 | 放弃未完成的行程，走通的路线和手记保留 |
| host-start | group | 选一桌。街坊桌 street 始终开放，老客桌从 host.known 中选 |
| host-menu | menu | 给三位客人各拟一道菜，按 boat、post、herb 的顺序提交菜名数组 |
| host-serve | order | 提交三位客人的出餐顺序，每人出现一次 |
| host-return | guest、dish | 找到回头客，端上同一口味的另一道菜，完成本桌 |
| host-cancel | 无 | 撤下未完成的一桌，保留之前的东家手记 |
| exhibit-start | piece，视来源另带 farmRevision 或 pondRevision | 用本人一件真实回忆开新草稿，原定稿保留 |
| exhibit-revisit | steps | 按发生顺序提交本次重访的三个片段 |
| exhibit-bind | question、cover | 重访后确认三件摆件的位置和封面，定稿并收起草稿 |
| exhibit-cancel | 无 | 丢弃当前草稿，原定稿保留 |
| shift-start | lead、pick、ticket | 开一班。listen 先选客人，cook 先选主菜。街坊传空串 ticket，双人传 offers 中的客单编号 |
| shift-pass | slots | 提交第一轮三个位置的排列，交班后第一轮不再变动 |
| shift-serve | slots | 提交换位后的第二轮排列，出餐后收录招牌，结束本班 |
| shift-cancel | 无 | 收起本班，保留手记、印记及双人摊原客单 |
| post-start | letter、car | 接一封口信，步行传空串，驿车传出发时空闲的自家车型编号 |
| post-stamp | bank、tiles | 先 west 再 east，提交当前岸的六位方向串，沿起始路块接通两端后盖戳 |
| post-give | recipient | 选本组的一位游戏街坊，问错后可继续选择 |
| post-cancel | 无 | 交还本趟口信，保留之前收集的所有回信 |
| window-show | piece、ribbon，视来源另带 farmRevision 或 pondRevision | 展出一件本人的真实回忆，替换当前未寄出的展品并从第一站重新出发。已收的回信保留 |
| window-step | sound、stop | 选择当前一股风和要去的地点。猜错也会更新版本，保留已走的站点 |
| window-mail | note | 三站都走对后，选 thanks 致谢或 invite 邀约。只生成游戏回信，不能指定玩家、正文或附件 |
| album-bind | snow、seat、note、route、lamp、lampAt、recipe、seal | 首次装订或完整替换本人的冬日画册。可只装订冬景。详情见下文 |
| harvest-open | car | 丰收夜市开摊。空串用免费手推车，或传未停车且没有在途配送的 parking.id。首位立即到摊，之后按开摊时的方式间隔到达，离线或跨日仍等候，不占用车辆 |
| harvest-serve | guest、dish、crop | 按 shift.orders 招待第一个 crop 为 null 的客人。boat 摆渡婆婆、post 小邮差、herb 采药人。上原味菜时传空串。客人未到或首次制作缺对应收成返回 409，菜品不符返回 422 |
| trial-serve | crop 或 rotationId | 两个字段只能传一个。水稻菜用 farm.trial.recipes 的 crop，其余用 farm.trial.rotation.recipes 的 id 作为 rotationId。首次招待记下 servedDay，每次切换主打菜。未解锁、已是主打或版本、日期过期返回 409 |
| table-prepare | story | 接单备菜。须已开垦农场且没有正在进行的席面。完成一段的两桌后解锁下一段 |
| table-open | story、guest | 收齐六块不同的田后，选择第一桌客人并开席。第一桌上菜前可改选另一位，两桌重新点菜 |
| table-serve | story、guest、starter、main、finish | 按次序给当前桌上菜。后三个字段是头道、主菜、收尾的整数地号。每道要符合当前桌的 courses，不得重复或占用第二桌必需的菜。两桌上完收席留念 |
| table-stop | story | 主动结束本席。清空本次收菜和上菜进度，保留地里作物、仓库和已完成的纪念 |
| harvest-banner | banner | 挂上已收到的 boat、post、herb 或 koi。传空串收起，保留收藏 |
| chime | route | foot、pet、cart 分别为步行、灵宠、驿车。首次挂铃须有对应青竹谷画页、青竹霜和至少一张单人或联名菜谱。已收藏可反复换，空串收起 |
| dispatch | crop、count、total、car | 从 farm.goods 选择 id 和 total，count 取 boxSize。步行 car 为空串，空闲车库用 parking.id。每日一箱，立即扣货，不改停车状态 |
| collect | 无 | 送达后取款，占用收款日的农场收购额度，额度不足时可等次日处理 |
| recall | 无 | 收款前可取回整箱，仓库不足时保留订单 |
| food | petId | 当天一次，用 riceCost 份水稻换一份口粮，写入宠物背包与日志 |
| search | petId | 当天一次，当前空闲宠物寻得 seeds 份萝卜种子 |

夜市常客与原来的三位客人分开招待。例如 `{"revision":2,"farmRevision":8,"day":"2026-12-23","crop":"scallion"}`。摊主免费备料，无需开摊，保留仓库、夜市队伍、原有食谱、摊旗和钱包。成功后小镇、农场版本各加 1，重读小镇取得当前主打菜。

丰收换桌每次接单都重新计数。本人正常播种或混种后，通过农场 harvest 实际收获才算，接单前种下但尚未收获的也算。同一地号补种不重复计入，仓库存货、好友照料、满仓未入库都不能凑数。六块地可种相同作物。正常收获入仓后，出售不抹去本席记录。换桌不额外扣库存、不发币，与原夜市摊位、常客、食谱和摊旗分别记录。

- swap 请 boat 和 post，taste 请 post 和 herb，return 请 herb 和 boat。先招待的客人先挑菜。回头客偏爱之前尝过的头道菜，没有同款也能通关。
- 每次写成功后重读小镇，取最新 revision、farm.revision 和 day。第一桌若选走第二桌唯一的菜会返回 409，可在同一席重新配菜。第二桌只用剩下的三份。跨天可续玩，日期或版本过期时重新读取。
- 例如当前点单如上表，第一桌已端出 1、3、5 号田。给小邮差上菜时向 table-serve 提交 `{"revision":8,"farmRevision":19,"day":"2026-12-25","story":"swap","guest":"post","starter":2,"main":4,"finish":6}`。只传地号，作物和点菜单由服务端核对。

小镇导游只写本人的小镇存档，按原小镇版本和幂等键提交。可随时续走，不替玩家盖章，不占用宠物或车辆，不扣物品，不发币。

- 出发示例 `{"revision":2,"stops":["farm","valley","delivery"],"page":"foot","borrowed":true}`。可选地点同 stamp。page 为 foot、pet 或 cart。若本人 mountain.pages 有画页，必须选已有的路线并传 borrowed=false。没有画页才传 true，三张样本任选。借阅不增加修仙收藏。出发后画页和借阅状态固定。
- 按 marks 的长度取 stops 中下一站。W 为溪水、L 为竹叶、B 为车铃。第一站按提示顺序敲，第二站倒着敲，第三站依次敲第二、第三、第一声。上表第二站示例传 `{"revision":4,"stop":"valley","tones":"LW"}`。
- 每张画页的画签按 0、1、2 编号。foot 依次是竹筒、水纹、石阶，pet 是狼崽、粉花、飞瀑，cart 是马车、吊桥、竹架。若 marks 为 [2,0,1]，detail 为 2，应选第一站 farm。地点或敲铃顺序不对返回 422。画页来源、进度或版本已变化时返回 409，请重读当前小镇。

一日东家只写本人小镇。新玩家可以先开街坊桌。老客桌取自本人的 harvest.pages 和 shift.pages，招待街坊不会解锁老客桌。可续玩、撤桌或重开，不改原摊位和订单，不扣库存、不发币。

- 每种口味在小食和鱼丸中二选一。热汤选 soup 香菇清汤或 kelp-pot 海带鱼丸锅，干食选 bread 金酥薄饼或 pepper-skewer 麻辣鱼丸串，轻口选 cake 桂花糕或 clear-cup 清汤鱼丸杯。菜单必须同时有小食和鱼丸。
- 三份菜固定对应 boat 摆渡婆婆、post 小邮差、herb 采药人。street 桌依次要热汤、干食、轻口，boat 先于 post。boat 桌要干食、轻口、热汤，boat 先于 herb。post 桌要轻口、热汤、干食，post 先于 boat。herb 桌要干食、热汤、轻口，herb 先于 post。
- 第二位吃到菜的客人会回访。比如上表的街坊桌，出餐用 `{"revision":4,"order":["boat","herb","post"]}`。采药人吃过桂花糕，回来想换另一道轻口菜，回访用 `{"revision":5,"guest":"herb","dish":"clear-cup"}`。每步成功后重读小镇取最新版本。选错返回 422，老客桌不可用、进度或版本已变化返回 409。

三年小展与窗前小展、冬日画册分别保存。十八种来源中有一件就能办展，新玩家可以先去散步盖章。四个操作都只写本人小镇，不扣物品、不发币。旧服务没有 exhibit 字段时隐藏入口。

- 小镇和农场从 exhibit.choices 选 piece。六枚印章为 stamp- 加地点 home、farm、valley、pond、delivery、market。小镇展品只传 revision 和 piece，例如 `{"revision":1,"piece":"stamp-home"}`。农场的 supper、tables、seeds、shop 另传当前 farm.revision 作为 farmRevision。
- 池塘的 trail 和 lights 不在 choices 中。读取本人 `GET /api/v3/me/town/pond`，对应的 trail.pages 或 lights.pages 非空时才可选。另传该池塘的 revision 作为 pondRevision，例如 `{"revision":1,"piece":"lights","pondRevision":6}`。stamp-pond 是小镇印章，无需池塘版本。
- 印章取首次盖章日。渡口开饭以渡口当前展示的已开张菜单为准，不区分开张先后，菜单没有日期，day 始终为 null。其余回忆取本人最近完成的记录。选件后保留当时的来源、地点和日期，原手记更新不影响这份草稿。恢复时按 active.revisited 决定重访或留题。重访只需小镇版本和 steps，例如 `{"revision":2,"steps":["walk","arrive","stamp"]}`。

| piece | 回忆 | stop | steps |
| --- | --- | --- | --- |
| stamp- 加地点 | 散步印章 | 对应地点 | ["walk","arrive","stamp"] |
| supper | 渡口开饭 | pond | ["sow","reap","open"] |
| trail | 荷塘小路 | pond | ["ask","search","return"] |
| tables | 丰收换桌 | market | ["reap","seat","serve"] |
| window | 窗前小展 | home | ["show","listen","send"] |
| seeds | 邻里种子会 | farm | ["pick","rotate","save"] |
| post | 两岸通邮 | delivery | ["collect","cross","deliver"] |
| shift | 换班掌勺 | market | ["choose","pass","serve"] |
| lights | 渡口点灯 | pond | ["color","arrange","light"] |
| shop | 老铺新传 | farm | ["order","solve","change"] |
| guide | 小镇导游 | 画签寻访地点 found | ["plan","ring","find"] |
| host | 一日东家 | market | ["invite","menu","welcome"] |
| album | 冬日画册 | home | ["select","decorate","bind"] |

- 定稿示例 `{"revision":3,"question":["pinwheel","basket","bamboo"],"cover":"snow"}`。question 从纸风车 pinwheel、菜篮 basket、竹风铃 bamboo、灯船 boat、家书 mail、汤碗 bowl 中选三件不同的摆件。cover 选初雪 snow、灯夜 lamp、松风 pine。定稿前可保留旧版，确认改版后只保存最新一版。来源、回忆日期、地点、摆件排列和封面全部相同则沿用原版次及定稿日，仍会收起草稿并更新小镇版本。
- 每步使用最新小镇 revision，版次不能代替它。成功回执仅含 action、message，重读小镇确认当前草稿和定稿。结果未知沿用原请求和幂等键核对。来源不可用、版本过期或进度不符返回 409，字段、重访顺序或题面不符返回 422。不要提交日期、版次、发布标记或自定义文字。
- 定稿仅本人可见。玩家主动分享时，客户端只用 cover 和 question 在本机生成无身份题卡与题码，拿到题码即可离线解题。题码由 `XZ-`、三位序号和一位抄写校验组成。按上述封面顺序，每种封面按摆件目录依次枚举左、中、右，跳过重复摆件，序号从 001 到 360。校验取百位加十位的 3 倍加个位的 7 倍之和的个位。示例定稿对应 `XZ-0017`。题码不含账号、回忆或日期，无公开读写或查码接口。

换班掌勺只写本人的小镇。原双人摊仍由跑堂递单、掌勺接单和出餐。成功后两人各自可在小镇带菜续玩。每道菜使用最近一次可用的出餐记录，旧摊位从最近结单和首次署名中取。邀请、接受、婉拒、取消或到期均不产生可用成果。开摊时服务器核对本人客单，之后的换搭子和出餐不影响这班。单人可收齐九道招牌。所有换班操作均不扣库存、不发币，不建立新邀请。

- 三份目录从 0 开始。客人依次是 boat、post、herb，主菜依次是 clear-cup、pepper-skewer、kelp-pot，小食依次是 soup、bread、cake。
- lead 为 listen 时 pick 是第一位客人，三位客人按目录从该处循环排列。先排主菜再配小食。lead 为 cook 时 pick 是第一道主菜，三道菜同样循环排列。先配小食，再排客人。带双人客单时，第一列的主菜须为这单的菜。
- board.layout 和 slots 为从左到右的三位字符串，每位取本轮目录下标且不重复。with 表示第 a 列放 b，without 表示该列不能放 b，列号从 0 开始。left 表示 a 在 b 左边，near 表示 a 与 b 相邻，后两条中 a 和 b 都是本轮目录下标。
- 例如上表题面，交换前两份后向 shift-pass 提交 `{"revision":1,"slots":"012"}`。每次成功后重读小镇。没有活动班次、顺序不对或客单已更新会返回 409，字段、选择或排列不合法返回 422。重试沿用原操作编号及原始内容。

两岸通邮只涉及本人小镇。口信与回信使用客户端的固定文案，不接受玩家 ID 或自由文本，也不发送站内消息。全年可以步行，不要求开农场或养宠物。旧服务没有 post 字段时隐藏入口。下表每行的三封口信与三位收信人按顺序一一对应。

| 寄信人 | letter | recipient |
| --- | --- | --- |
| 摆渡婆婆 | lantern 桥头灯、reed 芦苇湾、swallow 纸燕归来 | maker 灯匠棠姨、sailor 船工阿渡、kite 风筝师阿翎 |
| 小邮差 | patch 蓝布信袋、color 水的颜色、sequel 下回分解 | tailor 绣娘锦秋、painter 画师小墨、teller 说书人柳先生 |
| 采药人阿桂 | spring 新泉试茶、glaze 青瓷小罐、song 晚风一曲 | picker 采茶人青禾、potter 陶工小满、musician 笛师清和 |

- 出发示例为 `{"revision":0,"letter":"lantern","car":""}`。需要驿车时把 car 换成当前 post.idleCar.id。服务端在出发事务内重新选择本人空闲车并核对编号，排除停在外面或仍有配送单的车。停车计费结束但尚未收回的车仍须排除。出发后不会占用车辆，停车、换车、配送均不影响这趟口信。
- 路图两列三行，每行从左到右，先上后下。0 上下、1 左右、2 上右、3 右下、4 下左、5 左上。路块只能原地旋转，连通指定入口和出口即可。步行从西岸第 3 行过桥到东岸第 3 行，驿车从第 1 行绕行。每岸盖戳后保存，未盖戳的旋转只留在当前页面。
- 两岸均已盖戳才能交信。选同组的其他街坊会记入 misses，仍是一次成功写入，需重读最新版本才能再选。送对后 active 变为 null，回信追加到 letters 末尾。同一封口信重走相同邮路时替换旧回信，换车型仍算驿车。
- 参数不符、挪换路块、路线不通、跨组收信人返回 422。旧版本、车辆不空闲、跳步、重复询问等返回 409。回执只含 action、message，成功后重读小镇。结果不确定时用原请求和原键核对。已明确 town_changed 且重读成功后可以另选操作。四个操作均不改变钱包、库存或每日奖励额度。

窗前小展与冬日画册分开保存。任一项真实回忆即可开展，全年都能玩。三种操作均使用小镇 revision，成功后按回执提示重读小镇。只更新本人小镇，不改变农场、池塘、钱包、物品、印章或私信。旧服务未提供 window 时隐藏此玩法。

- window-show 的 ribbon 选 wheat 麦穗、wave 浪花、lantern 灯火。例 `{"revision":1,"piece":"stamp-home","ribbon":"wheat"}`。印章用 stamp- 加 stamps 的 stop，只传这三个字段。
- 菜单用 window.suppers 中的原值，如 supper-takeout-2。换桌从 harvest.tables.memories 取 tables-段落-首桌客人，如 tables-swap-boat。两者仅另加当前 farmRevision，读取本人的已完成记录，不提交 day。
- 小路从本人 GET /api/v3/me/town/pond 的 trail.pages 取 trail-故事-路线-同行方式。petName 非空用 pet，步行用 walk，例如 trail-basket-track-walk。仅另加 pondRevision。服务端冻结回忆来源和日期 fromDay，旧菜单无日期时为空串。
- active 的 steps 按顺序记下正确的站点，sounds 按进度分别有 1、2、1、0 种声音。岔路任选一种，决定最后遇到谁。window-step 如 `{"revision":2,"sound":"wheel","stop":"farm"}`。wheel 水车、leaves 竹叶、hooves 马蹄、oar 船桨、wok 炒锅。stop 可选 farm、valley、delivery、pond、market。走错时 miss 为没找对的声音，走对后清空。
- window-mail 完成后 active 变为 null，最新回信在 letters 末尾。最后一站 pond 是摆渡婆婆，delivery 是小邮差，valley 是采药人阿桂。回信只含展品编号、回忆日期、丝带、三站、题字和寄画日期 day。图片在本机生成。相同请求结果未知时按原幂等键核对。版本过期时重读对应存档。

冬日画册的 album-bind 每次传全八个选项和小镇 revision。每个账号保留一本，可反复改版。回执仅含 action、message，装订成功后重读小镇获取画册。留白也要传字段，不能传自定义文字、身份、日期、版次或图片。

- snow 选 rabbit 雪兔、cat 雪猫、bird 雪雀，seat 选 pond 池边、yard 院中、window 窗下，note 选 home 回家、bloom 看花、friends 友伴。
- route 取 mountain.pages 中的 foot、pet、cart，春页留白传空串。
- lamp 取池塘手记的 color（moon 或 sun）加连字符再加类别。lamps 有车用 cart、无车用 foot，memories 用 guest 送灯或 host 挂灯。lampAt 原样传该条手记的 at。也可沿用当前画册已存的 lamp 和 at。夏页留白传空串和 0。
- recipe 对应 harvest.pages 的 dish，农家口味追加连字符和 crop，如 soup-tomato。鱼丸摊单人菜用 solo- 加 recipes 中的菜名编号，联名菜用 joint- 加 market.recipes 的 dish，如 joint-clear-cup。秋页留白传空串。
- seal 取 stamps 中的 stop，不盖章传空串。印章、画页、食谱和灯船仅供选择，保持原物和原记录，不发币、不扣费。

只装订冬景时可发送 `{"revision":0,"snow":"cat","seat":"yard","note":"home","route":"","lamp":"","lampAt":0,"recipe":"","seal":""}`。非法选项返回 422。版本冲突、未收集、记录已更新或重复装订相同内容返回 409。未收到结果时用原内容与原键核对。导出由客户端在本地完成。

丰收夜市的 soup 热汤可选 lettuce、radish、tomato，bread 酥饼可选 scallion、wheat、goldrice，cake 甜点可选 rice、berry、apple。原味不要求开农场。首次端出农家口味时仓库需有对应的收成，已记录的口味可以一直重做。摊主提供食材，不扣库存、不发币，不改变练习单、搭子客单或停车状态。三项操作只需小镇版本和表中对应字段。

配送按整箱普通收购价加 10%（向下取整，至少 1 币），拥有青竹霜、已出餐的联名菜谱各加 1 币。发货后不变价。与普通卖菜合计每日最多 360 游园币，不重复计算停车收入、搭子收入、宠物兼职或每周首赚。交付到期不丢货。返回 action 和 message，成功后重读当前状态，结果未知时使用原请求和原键核对。首次收到 409 时重新读取并确认。

```bash
curl https://fishpi.cn/api/v3/me/town/dispatch -H 'Authorization: Bearer <访问令牌>' \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: <本次操作编号>' \
  -d '{"revision":1,"farmRevision":3,"day":"2026-12-21","crop":"scallion","count":3,"total":7,"car":""}'
```

#### 池塘来信

##### 读取池塘手记与渡口

`GET /api/v3/me/town/pond`

需要网站第一方 Bearer 和 `profile.read`。可独立开始，不要求先完成风铃。只读本人进度和渡口汇总，时间为 Unix 毫秒。夜航灯 moon 和晚霞灯 sun 的差别只在外观。纸船和灯笺仅使用三句祝福，wind 为一路顺风，harvest 为岁岁丰收，dream 为今夜好梦。

返回字段

| Key | 说明 | 示例 |
| --- | --- | --- |
| revision | 池塘手记版本，未保存为 0 | 3 |
| lights | 渡口点灯，仅本人可读，未玩过时没有灯阵和灯页 | {"active":null,"pages":[]} |
| - active | 当前灯阵，未开始或已结束为 null。initial 是开局时八盏灯的明暗，先上排后下排，每排从左到右，1 亮 0 暗 | {"color":"sun","pattern":"snake","initial":"11001001"} |
| - pages | 每种 color 和 pattern 组合保留最近完成的一页，按完成顺序排列，最多九页。at 为完成时间，contributed 只表示那次完成是否增加共建，本周以 ferry.contributed 为准 | [{"color":"moon","pattern":"grid","at":1797840000000,"contributed":true}] |
| trail | 荷塘小路，仅本人可读，好友来访不含此项 | {"pet":null,"active":null,"pages":[]} |
| - pet | 本人当前伙伴，未领养为 null。exploration 和 expression 表示学过相应本领，busy 表示正在休息或有未领取的活动，seat 表示船工给这只伙伴留了座 | {"id":"123456","name":"阿荷","species":"hexiaotun","busy":false,"exploration":true,"expression":false,"seat":false} |
| - active | 本次行程，未出发或已走完为 null。steps 按顺序列出已到地点，miss 记本步最近走错的地点，未走错时 miss 和 hint 为空串。同行暂不可用时 clue 为 null | {"story":"basket","route":"track","petId":"","steps":[],"miss":"","clue":"找找垂到水里的长枝。","hint":""} |
| - pages | 按完成顺序记录三站脚印。petName 为完成时的伙伴名字，步行为空串。每段每条路线分别保留最近一次步行和同行，最多十二页 | [] |
| supper | 本人在渡口展示的菜单，尚未开张为 null。只来自本人农场，不影响共建进度或池塘版本 | {"route":"takeout","round":1,"counts":{"scallion":2,"lettuce":2,"radish":2}} |
| serverNow | 服务器当前时间 | 1797840000000 |
| nextDay | 北京时间次日零点 | 1797868800000 |
| visits | 是否向同样开放池塘的互关好友开放来访和收信，默认关闭 | false |
| spots | 已经采好灯骨的地点，willow 柳岸、bridge 桥头、lotus 荷丛 | ["willow","bridge","lotus"] |
| pattern | 是否可照着已有芦苇或芦苇小舟描出灯骨，原物品保留 | true |
| dryMs | 灯纸晾干时间，毫秒 | 60000 |
| car | 可用车辆的 id、name、paint，无空闲车为 null | null |
| draft | 正在晾晒或可放出的灯，未制作时为 null | null |
| - color | 灯色 | moon |
| - readyAt | 到此时刻才可下水，离线有效 | 1797840060000 |
| - car | 车型编号，步行为空串 | creek |
| - carName | 车型名称，步行为空串 | 溪畔小车 |
| - returned | 好友是否已婉拒 | false |
| - offer | 未发邀请为 null，已失效只有 active=false，有效时另有 name 好友显示名和 expiresAt 截止时间 | {"active":false} |
| lamps | 本人手作纪念页，含 color、car、carName 和完成时间 at，每色分别保留步行与驿车最近一页 | [] |
| memories | 双人纪念页，含 color、wish、at 和 role。每色保留 guest 送灯与 host 挂灯各最近一页 | [] |
| placed | 自家灯船颜色，收起为空串 | moon |
| bank | 停靠柳岸 willow 或荷丛 lotus | willow |
| stall | 摊前挂出的祝福灯颜色，收起为空串 | sun |
| contributions | 本人累计共建次数 | 1 |
| craft | 余粮工坊在本人渡口的摆件，lettuce 野餐篮、berry 莓糕、sunflower 葵花环。没有时为空串 | lettuce |
| ferry | 渡口进度 | {} |
| ferry.scenery | 本月日期、本周一的北京日期、本人本周选择和最近有票的月份。没有选择时 choice 为空串 | {"month":"2026-12","week":"2026-12-21","choice":"","months":[]} |
| ferry.scenery.months | 最多 12 个有票月份，新的在前，只提供年月、花廊票数和河灯票数。本月无票时沿用最近一次月景 | [{"month":"2026-12","flowers":2,"lanterns":1}] |
| - total | 累计贡献次数 | 2 |
| - thisWeek | 本周参与人数 | 2 |
| - contributed | 本人本周是否已经记入 | true |
| - nextWeek | 下周一北京时间零点 | 1798387200000 |
| - goals | 修好栈桥、点亮路灯、开出小铺的累计目标 | [1,2,4] |
| - stage | 已完成阶段数，0 到 3 | 2 |

```bash
curl https://fishpi.cn/api/v3/me/town/pond -H 'Authorization: Bearer <访问令牌>'
```

##### 读取池塘来信与好友

`GET /api/v3/me/town/pond/friends?p=1&peerId=123456`

需要网站第一方 Bearer 和 `profile.read`。双方都开放池塘且互相关注时可见。只展示对方选择的摆设及发给本人的有效来信。任一方关闭后原灯笺失效。未开启或指定好友不能访问时返回 403。

返回字段

| Key | 说明 | 示例 |
| --- | --- | --- |
| page | 当前页码 | 1 |
| more | 是否还有下一页 | false |
| items | 好友列表 | [] |
| - id | 好友用户编号 | 123456 |
| - name | 好友显示名 | 小禾 |
| - placed | 展示的灯船颜色，未展示为空串 | sun |
| - bank | 停靠位置 | willow |
| - stall | 展示的祝福灯颜色，未展示为空串 | moon |
| - canWave | 是否可给这位好友放祝福纸船 | true |
| - canInvite | 对这位好友的灯笺间隔是否已到，发出前另需备好灯 | true |
| - wave | 对方放来的祝福纸船，含 wish 和 expiresAt，未收到或已过期为 null | null |
| - invite | 等待本人选择的灯笺，含 wish、color、expiresAt 和应答用的整数 ticket，无待处理灯笺为 null | null |

请求字段如下

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 页码，可选，默认为 1，每页 6 位 | 1 |
| peerId | 单独来访时传对方用户编号，只支持第 1 页。省略时按页读取好友列表 | 123456 |

```bash
curl 'https://fishpi.cn/api/v3/me/town/pond/friends?p=1' -H 'Authorization: Bearer <访问令牌>'
```

##### 操作池塘手记

`POST /api/v3/me/town/pond/{action}`

需要网站第一方 Bearer、`settings.write` 和 `Idempotency-Key`。JSON 必填本人池塘手记的整数 revision。只传所选操作的额外字段。

| action | 额外字段 | 说明 |
| --- | --- | --- |
| light-start | color、pattern | 点亮自家灯。color 选 sun 晚霞、moon 月光或 mix 双色。pattern 选 snake 游龙、ring 团圆或 grid 花窗。一次一组 |
| scenery | week、month、choice | 本周已计入共建后才可选景。从 ferry.scenery 取 week 和 month，choice 传 flowers 花廊或 lanterns 河灯。每人每周一次，跨月同一周不重置，投票不增加共建次数 |
| light-finish | switches | 用八位 0 或 1 的字符串提交每盏灯的按动次数奇偶性。全部点亮才收入灯册 |
| light-cancel | 无 | 收起未完成的灯阵，保留灯册和灯船，不增加共建。离开页面不需要调用 |
| trail-start | story、route、petId | 依次开放 basket 走丢的菜篮、letter 追船找信、rain 荷叶避雨。track 沿岸追踪，ask 找人打听。步行必须传空串 petId，同行传空闲伙伴编号 |
| trail-step | spot | 按当前线索选择 mill 水车、bridge 北桥、willow 柳岸、market 茶摊、pier 码头或 lotus 荷丛。走错会保存方位提示，走对三站自动收入回忆 |
| trail-walk | 无 | 改为步行并保留脚印，本次以步行完成 |
| trail-leave | 无 | 放弃本次未完成的行程，保留全部已完成回忆。临时离开页面无须调用 |
| gather | spot | 从 willow、bridge、lotus 各采一次，或在 pattern 为真时传 pattern 一次描好。灯骨可重复用 |
| fold | color、car | 选 moon 或 sun。步行带空串 car，驿车带当前空闲的车型 id。每次一盏，晾干后处理 |
| home | 无 | 收回可能在途的灯笺，将灯放在自己池塘并收入手记 |
| visits | allow | 布尔值，开启或关闭来访。关门同时收回本人发出的灯笺 |
| wave | peerId、wish | 在好友池塘放一艘纸船，祝福选 wind、harvest 或 dream |
| invite | peerId、wish | 给好友发送手里的灯笺，祝福选项同上。一次只能邀请一位 |
| withdraw | 无 | 收回灯笺，保留手里的灯 |
| accept | peerId、ticket | 使用当前灯笺的发件人编号及 ticket 应邀，祝福挂在自己摊前，原灯留在对方池塘，双方各获一页纪念 |
| decline | peerId、ticket | 婉拒当前灯笺，不消耗对方的灯 |
| place | slot、color | 把已收藏的灯船停在 willow 或 lotus，或将已接过的祝福挂在 stall。color 为空串时收起 |

渡口点灯可独自开始，和做灯船、邀约、荷塘小路互不影响。每排四盏，左右相邻都有绳。游龙仅第 4 列上下相连，团圆第 1、4 列相连，花窗四列都相连。按一盏时，它和直接连着的灯一起明暗互换。试按留在本页。switches 的顺序同 initial，按奇数次填 1，偶数次或没按填 0。例如游龙开局 11001001，按第 4、7 盏，提交 00010010。服务端按存档重新验算，未全亮返回 409。无需提交初始灯态或共建数。

荷塘小路无需先做灯或开通农场。任选路线走完一段即可开启下一段，已走完的可以重玩。两条路线都能步行。伙伴同行时，track 需要探索经验大于零，ask 需要表达经验大于零。以当前宠物已入账的经验为准。同行不占用活动位，途中伙伴变化时重读手记，等原伙伴回来或改为步行。小路不消耗物品、不发币，也不增加渡口贡献。

纸船和灯笺分别对同一位好友每 24 小时一次，各自有效 24 小时。对方未应邀、婉拒或已过期时，仍可选 home。放灯船、应邀共同挂灯和完成渡口点灯共用每人每周一次共建。按完成时间计算，北京时间周一零点换周，双人分别判断。已经记过仍可继续收集灯页。不会发放游园币或扣除旧物品。

成功返回 action 和 message，随后重读本人手记，来访期间同时重读好友。首次收到 409 重读进度，403 停止访问，422 检查字段。写入结果未知时保留原请求与原键核对。

```bash
curl https://fishpi.cn/api/v3/me/town/pond/fold -H 'Authorization: Bearer <访问令牌>' \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: <本次操作编号>' \
  -d '{"revision":3,"color":"moon","car":""}'
```

#### 溪畔农场

##### 读取我的农场

`GET /api/v3/me/farm`

需要网站第一方 Bearer 和 `profile.read`。无请求参数。首次返回开垦预览，只有提交 open 才建档，原有游园币余额保留。时间为毫秒时间戳，日期按北京时间计算。读取不会收获、交易或发币。

响应字段

| Key | 说明 | 示例 |
| --- | --- | --- |
| revision | 存档版本，0 表示尚未开垦 | 1 |
| balance | 游园币余额，钱包尚未开通时为 null | 24 |
| serverNow | 当前时间 | 1797800400000 |
| nextDay | 下一次日切 | 1797868800000 |
| season | 当前季节 | 冬 |
| weather | 天气，sun 晴、cloud 多云、rain 雨 | sun |
| tomorrow | 明天天气 | rain |
| level | 农场等级 | 1 |
| xp | 总经验 | 24 |
| startXp | 本级经验起点 | 0 |
| nextXp | 升级所需总经验，满级为 null | 32 |
| crops | 原九种作物及本人库存，按原顺序排列。扩展目录另见 nursery.extraCrops | [] |
| - id | 作物编号 | scallion |
| - name | 名称 | 小葱 |
| - minutes | 生长分钟数 | 10 |
| - buy | 单份种子价格 | 1 |
| - sell | 单份收购价 | 2 |
| - xp | 当前播种后每块地的收获经验 | 4 |
| - inSeason | 本季有经验加成 | false |
| - plots | 所需已开垦地块数 | 6 |
| - seeds | 种子份数 | 6 |
| - stock | 收获物份数 | 3 |
| nursery | 本人的土地与种子册。没有此字段时保持原版功能，不使用育种动作 | {} |
| nursery.version | 当前种子册协议版本 | 1 |
| nursery.week | 本周一的北京日期 | 2026-12-21 |
| nursery.slots | 试育和复种共用位置数。6 块地为 1，达到 12 块时为 2 | 1 |
| nursery.extraCrops | 39 种扩展作物，字段与 crops 的每一项一致。先拼到原目录后面，再统计库存、混种和估算仓库 | [] |
| nursery.lines | 48 条配方，以 crop 对应两段目录的 id。分别提供类别 family、等级 grade、当季 season、最低土质 soil、搭配作物 partner、变种名 variant 和用途 use | [] |
| - crop | 基础作物编号 | lettuce |
| - adjacent | true 在播种时看全场共边邻作，成熟未收也算。false 看本块田最近一次收获 | false |
| - unlocked | 当前能否买种和播种。五级新品另需完成一个同类变种的留种。金穗稻仍只需 24 块地 | true |
| - tries | 已成功入仓的试育次数，0 至 4。第一次试育入仓后无需再准备搭配作物 | 1 |
| - found | 已发现变种 | true |
| - grown | 发现后已复种并收获的次数，2 表示永久留种 | 1 |
| - fresh | 本周已完成留种或收获过这一稳定品种，可供本人花市回访 | false |
| nursery.soil | 按地号排列。rank 从 0 到 3 分别是普通土、沃土、红土、黑土。kinds 和 days 是改良所需累计种类、收获日，分别记至 6 和 18。previous 是前茬，sign 是私人地牌，两者无记录时为空串 | [] |
| - neighbors | 全景中与本块共边的已开垦地号，翻页不变 | [2,4] |
| - cost | 下一次改良所需肥料袋数 | 0 |
| - need | 未满足的养地条件，空串表示养地条件满足。仍需检查是否空地和肥料余量 | 先在这块地收获一次，首块免费 |
| nursery.workshop | made 是已经制作的纪念品作物编号，placed 按地点给出正在摆放的纪念品，windmill 是风车展示的留种品种或空串 | {"made":["lettuce"],"placed":{"yard":"lettuce"},"windmill":""} |
| tiers | 按顺序扩建的各阶段 | [] |
| - level | 要求等级 | 5 |
| - plots | 本阶段总块数 | 9 |
| - price | 本次扩建费用 | 60 |
| - capacity | 仓库容量 | 144 |
| - benefit | 设施说明 | 开放水井 |
| beds | 当前田地，按序编号，空地为 null | [] |
| - crop | 作物编号 | scallion |
| - strain | 普通播种省略。trial 试育，grow 复种，stable 留种后种植 | trial |
| - plantedAt | 播种时间 | 1797800400000 |
| - readyAt | 照料后的成熟时间，成熟后不会枯萎 | 1797801000000 |
| - xp | 本茬经验 | 4 |
| - watered | 已经浇水 | false |
| - fertilized | 已经施肥 | false |
| - weeded | 好友已除草 | false |
| fertilizer | 剩余肥料 | 6 |
| sales | 当日已用收购额度 | 10 |
| salesLimit | 每日收购额度，只计算售出金额 | 360 |
| waterPercent | 浇水缩短的原时长百分比 | 10 |
| boostPercent | 施肥缩短的原时长百分比 | 20 |
| visitable | 允许互关好友照料 | false |
| helpCount | 好友累计照料地块次数 | 0 |
| henReady | 今日鸡舍可喂食 | false |
| relief | 是否可领应急种子 | false |
| mix | 本人的混种和渡口开饭进度，旧存档读取时即提供空位和空进度 | {"plans":[null,null,null],"supper":{"journey":null,"opened":{},"display":null}} |
| trial | 本人的试验田和作物传承，老存档初次读取时仅展示空记录 | {"plot":0,"previous":[null,null,null,null,null,null],"recipes":[],"featured":null,"rotation":{"recipes":[],"featured":null}} |
| tablePrep | 本人丰收换桌的当前进度，未接单或收席后为 null。story 是当前席面，plots 是本席已记过的不同地号，最多六个。详细菜单与纪念见本人的小镇 harvest.tables | {"story":"swap","plots":[2,5]} |
| oldShop.weights | 本人老铺试排时每格的分量，单位为两，独立于种价 | {"scallion":1,"lettuce":2,"radish":3,"tomato":5,"wheat":8,"rice":12} |
| oldShop.menu | 按种类数 kinds 和两样必放的招牌 pair 分组。totals 是本组可选的分量，从轻到重。done 是本人交过两解的分量。示例列出一组 | [{"kinds":3,"pair":["scallion","lettuce"],"totals":[11,12,13,14,15,16,17,19,20,21,23,29],"done":[11]}] |
| oldShop.active | 本人的当前订单，无订单时为 null。total 是目标分量，first 是已交的第一解，未交时为 null | {"kinds":3,"pair":["scallion","lettuce"],"total":11,"first":{"scallion":4,"lettuce":1,"tomato":1}} |
| oldShop.pages | 最近六道不同订单的两解，旧到新，day 为北京时间日期。重玩完成时替换该单并移到末页，不重复计数 | [{"kinds":3,"pair":["scallion","lettuce"],"total":11,"first":{"scallion":4,"lettuce":1,"tomato":1},"second":{"scallion":3,"lettuce":1,"radish":2},"day":"2026-03-20"}] |
| seedFair.number、total | 当前街坊种袋序号、样本总数，由 1 开始。街坊过关后换袋，最后一袋之后从头开始 | 1、380 |
| seedFair.sample | 当前街坊种袋，六格从上排到下排，每排从左到右 | ["scallion","lettuce","radish","scallion","lettuce","radish"] |
| seedFair.active | 本人的试排，未选种时为 null。source 为 village、own 或 friend。plots 是原六格，floor 是整袋最低本钱。确认两格后返回 rotated 新六格和本轮最低本钱 budget，未确认时两者为 null。失效好友题只返回右侧两个字段 | {"source":"friend","expired":true} |
| seedFair.seals | 按换上的作物收集，最多六种，金印不降级 | [{"crop":"scallion","gold":true}] |
| seedFair.pages | 最近六页本人成果，旧到新，day 为北京时间日期。只保留新种法、留种位置、本钱和成色 | [{"plots":["scallion","lettuce","scallion","scallion","lettuce","scallion"],"top":1,"bottom":5,"cost":5,"gold":true,"day":"2026-12-25"}] |
| puzzles.sources | 题材按最近收齐的种法去重，最多 6 份，另可沿用渡口当前已完成的轮次和开张菜单。goals 仅含有解目标 | [{"counts":{"scallion":2,"lettuce":2,"radish":2},"goals":["cost","land"]}] |
| puzzles.pending | 每批合格混种还差几块收齐 | [4] |
| puzzles.practice | 三册练习当前题面。number 从 1 开始，total 为本册题数，completed 表示已通关过本册。hint 是最优解中可以换走的一种作物。通过才有 best | [{"goal":"cost","start":{"scallion":2,"lettuce":2,"radish":2},"target":11,"hint":"radish","answer":null,"number":1,"total":380,"completed":false}] |
| puzzles.post | 本人唯一的题目，未出题为 null。answer 是自己先试过的解法，shared 表示是否挂出 | {"goal":"cost","start":{"scallion":2,"lettuce":2,"radish":2},"target":11,"answer":{"scallion":2,"lettuce":3,"radish":1},"best":10,"shared":false} |
| trial.plot | 插牌的地号，从 1 开始。0 表示未插牌 | 1 |
| trial.previous | 与 beds 等长，按地号记录第一次插牌后各地最近一次成功收获的作物编号。未收过为 null | ["rice",null,null,null,null,null] |
| trial.recipes | 按发现顺序保存种法。crop 是水稻之后收获的小葱或番茄，plot 和 day 是首次发现的地号和北京日期。servedDay 是初次招待日期，还没招待为 null | [{"crop":"scallion","plot":1,"day":"2026-12-23","servedDay":null}] |
| trial.featured | 上次选用的水稻菜，尚未招待过水稻菜的常客为 null | scallion |
| trial.rotation.recipes | 另外 16 种轮作的记录。id 用连字符连接两次收获的作物编号。plot、day、servedDay 含义同上 | [{"id":"scallion-lettuce","plot":1,"day":"2026-12-24","servedDay":null}] |
| trial.rotation.featured | 当前选用的轮作菜。非空时优先显示这道菜，为 null 时显示 trial.featured，二者都为空表示尚未选菜 | scallion-lettuce |
| - plans | 依次对应 1 至 3 号种法，空位为 null | [{"rice":2,"lettuce":4},null,null] |
| - supper | 筹备、已开张的菜单和渡口布置 | {"journey":null,"opened":{},"display":null} |
| -- journey | 正在筹备的路线，未开始或已结束为 null | {"route":"takeout","rounds":[{"scallion":2,"lettuce":2,"radish":2}],"pending":null} |
| --- route | takeout 外带小摊、table 河边长桌 | takeout |
| --- rounds | 按完成顺序记录已收齐的种法，最多三茬 | [{"scallion":2,"lettuce":2,"radish":2}] |
| --- pending | 正在田里的本茬种法、尚未收获的地号和播种时间，无则为 null | {"counts":{"scallion":2,"lettuce":2,"radish":2},"plots":[3,4,5,6],"plantedAt":1797800400000} |
| -- opened | 每条已开张路线最近一次选中的轮次和种法 | {"table":{"round":1,"counts":{"wheat":2,"rice":2,"radish":2}}} |
| -- display | 正在展示的已开张路线，尚无为 null | table |

```bash
curl https://fishpi.cn/api/v3/me/farm -H 'Authorization: Bearer <访问令牌>'
```

##### 读取允许照料的互关农场

`GET /api/v3/me/farm/friends`

需要网站第一方 Bearer 和 `profile.read`。仅列出主动开放的互关农场，每页 12 位。

响应字段

| Key | 说明 | 示例 |
| --- | --- | --- |
| page | 当前页 | 1 |
| more | 有下一页 | false |
| items | 好友列表 | [] |
| - id | 好友编号 | 123456 |
| - name | 显示名 | 阿禾 |
| - revision | 对方的农场版本 | 12 |
| - level | 农场等级 | 5 |
| - count | 可照料的地块数 | 3 |

请求字段如下

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 可选页码，1 至 100000，默认 1 | 1 |

```bash
curl 'https://fishpi.cn/api/v3/me/farm/friends?p=1' -H 'Authorization: Bearer <访问令牌>'
```

##### 读取互关好友挂出的街坊题

`GET /api/v3/me/farm/challenges`

需要网站第一方 Bearer 和 `profile.read`。只列有效互关好友当前挂出的题，每页 12 题，与是否允许照料无关。没有按编号读取私题的接口。收回、失去互关或账号停用后不再列出。仅返回题面和读者自己交过的解法，不返回出题人的答案、进度、地块、库存或其他人的记录。

响应字段

| Key | 说明 | 示例 |
| --- | --- | --- |
| page | 当前页 | 1 |
| more | 有下一页 | false |
| items | 当前可答题目 | [] |
| - ownerId | 出题人编号 | 123456 |
| - name | 显示名 | 阿禾 |
| - issue | 每次挂出重新生成的编号，不代替互关校验 | e1e37b69-fecf-4a81-9cec-320cf2581c07 |
| - start | 六格原种法 | {"scallion":2,"lettuce":2,"radish":2} |
| - goal | cost 省种钱、time 少等待、land 少占地 | cost |
| - target | 出题人达到的数值，答题时不能超过 | 11 |
| - answer | 读者本人的最佳解法，没有则为 null | null |
| - best | 已通过时提供的理论最小值 | 10 |

请求字段如下

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 可选页码，1 至 100000，默认 1 | 1 |

```bash
curl 'https://fishpi.cn/api/v3/me/farm/challenges?p=1' -H 'Authorization: Bearer <访问令牌>'
```

##### 操作农场

`POST /api/v3/me/farm/{action}`

需要网站第一方 Bearer、`settings.write` 和 `Idempotency-Key`。JSON 必填整数 revision，help 用对方的版本，其余用本人的版本。下表只列额外字段。地块从 1 开始，播种、浇水、施肥、收获传 plot 为 0 时操作所有符合条件的地，种子、肥料或空间不足会整批取消。浇水与施肥每茬各一次，下雨或温室可自动浇水。卖菜不占用宠物兼职额度，也不计入游园周奖励。

| action | 额外字段 | 说明 |
| --- | --- | --- |
| open | 无 | 免费开垦并领取首批种子和肥料 |
| sow | plot、crop | 按块消耗指定种子，普通播种不会触发变异 |
| soil-upgrade | plot、rank、cost | 指定一块空地，传当前土质和所需肥料数。逐级改良，成功后永久保留 |
| plot-sign | plot、crop | 在黑土挂一个已留种品种的私人地牌，空串收起 |
| breed | plot、crop、mode | 用普通种子试育 trial、复种 grow 或种植稳定品种 stable。前两种必须指定单块地，stable 允许 plot 为 0 种满空地 |
| craft | crop、count | 确认交出 3 份普通库存。需先留种，仅 lettuce、berry、sunflower，每种限做一件，count 固定为 3 |
| place-craft | place、crop | 地点填 yard、stall 或 ferry，crop 传已制作的纪念品作物编号，空串收起。移到新位置时自动腾出旧位置，被替换的纪念品回到收藏 |
| windmill | crop | 24 块地后在风车展架摆放一种已留种的作物，空串收起 |
| puzzle-solve | goal、counts | 解本人该册当前练习，已通过只能提交更优解 |
| puzzle-next | goal | 通过后翻下一题，最后一题后回到第一题，保留通关标记 |
| puzzle-create | source、goal、counts | source 是当前 puzzles.sources 从 1 开始的序号。必须先试解，保存为私题。可覆盖私题，已挂出的要先收回 |
| puzzle-share | 无 | 挂出本人的题目，仅有效互关好友可见、可答 |
| puzzle-hide | 无 | 收回本人题目，旧挂出编号永久失效，私题保留 |
| puzzle-answer | ownerId、issue、counts | 用本人的农场版本提交，服务端重查挂出编号、对方状态和互关，仅在本人保留最近 24 个挂出编号的最佳解法 |
| shop-start | kinds、pair、total | 从 oldShop.menu 选 3 至 5 种、两样不同的招牌和本组可选分量。一次保留一张订单 |
| shop-first | counts | 提交符合当前订单的第一种六格配比，确认后可稍后再交第二解 |
| shop-finish | counts | 按同一张订单交另一种配比，至少一种作物的格数须改变，成功后结束本单 |
| shop-leave | 无 | 撤下当前订单及尚未配对的第一解。保留历次完成进度和手记 |
| seed-join | seedSource 及对应的来源字段 | village 只加 number，取当前 seedFair.number。own 只加 batch，取 puzzles.sources 从 1 开始的下标。friend 只加 ownerId 和 issue，取互关好友挂出的题面 |
| seed-rotate | firstPlot、firstCrop、secondPlot、secondCrop | 选两个不同的格号和各自的后茬。允许从原六格重新选两格，不可重复提交同一组结果 |
| seed-finish | top、bottom | 从上排 1 至 3 和下排 4 至 6 各留一格，两格不能同列。必须达到本轮最低本钱，成绩与印由服务端计算 |
| seed-leave | 无 | 结束当前试排。好友题失效也可结束，不删除已完成的手记和印 |
| trial-mark | plot | 在一块已开垦的田上插牌或移牌，传 0 收起。位置不变返回 409。已有作物和种法全部保留 |
| mix | counts | 按目录顺序从小到大填空地，可留空，不自动买种或卖菜 |
| plan-save | slot、counts | 保存或覆盖 1 至 3 号种法，保存时不要求有空地和足量种子 |
| plan-remove | slot | 删除指定种法，其他位置不变 |
| supper-sow | route、round、counts | 为指定路线播种第 1 至 3 茬，按实际收获的地块推进 |
| supper-open | route、round | 收齐三茬后选择其中一茬开张并展示，同路线重开替换该路线菜单 |
| supper-show | route | 在已开张的两种布置之间切换 |
| supper-stop | route | 放弃本次筹备，保留田地、收成和之前已开张的布置，不退种 |
| water、fertilize、harvest | plot、nurseryVersion | 浇水、消耗肥料或收获。识别 nursery.version 为 1 后传 nurseryVersion 为 1。旧版可省略，但选中的田里如有新品种或育种株会返回 409 |
| buy、sell | crop、count、price | 购买种子或卖出收获物，传 1 至 999 份及目录单价 |
| expand | plots、price | 确认下一阶段的总块数与价格 |
| compost | crop | 3 份同种收获物换 6 袋肥料 |
| hens | crop | 鸡舍每天一次，用 1 份小麦或水稻换 8 袋肥料 |
| visits | allow | 布尔值，是否开放好友照料 |
| help | ownerId | 为该互关好友浇水、除草，除草缩短 5% 原时长 |
| relief | 无 | 钱包、库存、种子和田地都空时免费领取 6 份小葱种子 |

首块地在本块第一次收获后免费升沃土，全场仅一次。其余地块收过两种作物、交 2 袋肥升沃土。升红土需要农场 10 级、该地收过 4 种作物、累计 7 个收获日、6 袋肥。升黑土需要农场 20 级、该地收过 6 种作物、累计 18 个收获日、农场已留种至少一个变种、12 袋肥。一天只记一次，无需连续。

试育和复种一、二级种子需要沃土，三、四级需要红土，五级需要黑土。更高土质可以种低级品种。同一品种一次只能培育一株。首次达成配方后播种，例如在收过小葱的沃土上提交 `breed` 的 `{"revision":4,"plot":1,"crop":"lettuce","mode":"trial"}`。试育生菜第一次收获必定发现奶油生菜，其他品种前三次各有 25% 机会，第四次必得。发现后再成功复种两次即可留种。普通收成照常入仓，留种后可在普通土种植，价格、经验与产量不变。满仓或尚未成熟不计次数。原试种牌可以同时生效。

counts 为非空对象，键限已解锁的作物编号，值为 1 至 24 的整数，总数不超过已开垦地块。省略未选的作物。例如 `{"revision":1,"route":"takeout","round":1,"counts":{"scallion":2,"lettuce":2,"radish":2}}`。只传各动作规定的字段，请求体上限 1024 字节。实际播种按当前库存逐种扣种，空地或种子不足整批取消。收支预览不会锁定收购额度，按卖出或配送到账当日结算。

街坊出题从免费开垦后可用。用 mix 或 supper-sow 一次播下六格基础作物，逐格按播种批次收齐才记作题材。私人种法槽、单格播种和未收完的批次不能出题。三册练习和好友试排不需要真实库存，不动地块、种子、经验和钱包。没有额外奖励。

答案 counts 只能用 scallion、lettuce、radish、tomato、wheat、rice。每种保留数取原数和答案数的较小值，六减去保留数之和必须为 1 或 2，调换顺序无效。作物种类至少为原种类数和 3 中的小者，按目录 sell 合计至少保留原值的八成。cost 比较 buy 总价，time 比较未加速时最慢作物的分钟数，这两项要种满六格。land 比较占地，允许只种四或五格。得分须低于原种法且不高于 target，出题时按本人解法确定 target。服务端独立枚举可达目标。无解或伪造参数返回 422，过期版本返回 409。交卷时不再互关或挂出编号已失效统一返回 403。已提交的相同键仅重放原回执，不重新写入。

老铺新传开垦后可玩。两次都只试排，不占田、不动库存、经验或钱包。订单、配比与手记仅本人可见。两样招牌不分先后，返回时按基础作物目录排列。只有至少能配出两解的分量可选。每解只提交用到的基础作物和各自的正整数格数，合计六格，包含两样招牌，作物种类数正好等于 kinds。按 oldShop.weights 计算的合计分量须正好等于 total，单纯对调位置不算新解。条件或配比不符返回 422。农场版本或订单阶段变化返回 409，需重读本人农场确认进度。

例如小葱和生菜必放，三种合计十一两。按 shop-start、shop-first、shop-finish 顺序分别提交以下三个对象。每次从最新农场读取 revision，使用独立幂等键。结果未确认时沿用原内容和原键核对。

```json
[
  {"revision":1,"kinds":3,"pair":["scallion","lettuce"],"total":11},
  {"revision":2,"counts":{"scallion":4,"lettuce":1,"tomato":1}},
  {"revision":3,"counts":{"scallion":3,"lettuce":1,"radish":2}}
]
```

邻里种子会只在纸上试排。开垦后可选一袋，种袋按 scallion、lettuce、radish、tomato、wheat、rice 的顺序逐列由上到下放入，格号顺序为 1、4、2、5、3、6。每格可选下表中对应的后茬，只使用这六种基础作物，不要求先发现菜谱。留种的两格免费，另外四格按本次作物目录的 buy 相加。本钱等于 budget 就过关，等于 floor 时给换上的作物盖金印。不会播种、消耗库存、解锁菜谱、发放经验或产生游园币收支。

第一袋可依次向 seed-join、seed-rotate、seed-finish 提交下列内容。每次使用独立幂等键，并重读农场的最新 revision。

```json
[
  {"revision":1,"seedSource":"village","number":1},
  {"revision":2,"firstPlot":3,"firstCrop":"scallion","secondPlot":6,"secondCrop":"scallion"},
  {"revision":3,"top":1,"bottom":5}
]
```

好友只提供当前公开给互关好友的原种法，不使用任何人的解法。接题、读回进度、轮作和结算都重新核验出题人状态、当前互关与本次挂出编号。失效后不能继续，写入返回 409，重读后可用 seed-leave 结束。收回再挂会换编号。完成的手记和印仅本人可见，不含出题人、编号、原题或改种位置，收回和取消互关不会删除成果。本操作不交卷，也不改变对方农场。

试验田从开垦六块地起可用。第一次插牌后，每块地各自记录上一茬。同一块田连续两次收获的作物符合下表，且第二次收获时该地有牌，就能学会对应菜谱。中途收获其他作物会更新前茬，换地或收牌保留已经发现的菜谱。单种、混种和渡口备菜都能触发。满仓失败整批回滚。种子、入库品种、价格和经验沿用原作物，无额外奖励。

| 前茬作物 | 可接的两种后茬与菜谱 |
| --- | --- |
| rice 水稻 | scallion 葱香饭团、tomato 番茄米汤 |
| scallion 小葱 | lettuce 葱香菜卷、wheat 葱油烙饼 |
| lettuce 生菜 | radish 凉拌萝卜丝、tomato 翡翠番茄盏 |
| radish 萝卜 | scallion 萝卜丝饼、rice 砂锅萝卜饭 |
| tomato 番茄 | wheat 番茄汤面、berry 双红冰沙 |
| wheat 小麦 | radish 萝卜酥角、goldrice 金穗蒸糕 |
| berry 草莓 | lettuce 莓香鲜蔬盏、apple 莓心烤苹果 |
| apple 苹果树 | berry 苹果草莓串、goldrice 桂香苹果粥 |
| goldrice 金穗稻 | rice 双稻荷叶饭、apple 金米苹果酥 |

例如在 1 号田先收小葱再收生菜，学会葱香菜卷。招待常客时向小镇 trial-serve 发送 `{"revision":3,"farmRevision":6,"day":"2026-12-24","rotationId":"scallion-lettuce"}`。水稻接小葱的葱香饭团仍用 `"crop":"scallion"`。切回水稻菜时 trial.rotation.featured 清空。招待不消耗收成，不发币，也不影响普通夜市或画册。

渡口开饭每茬用起步六种中的六块地。饼料为小葱和小麦，汤菜为生菜、萝卜和番茄。只有本轮 supper-sow 登记的六块地都正常收获后才记录种法。普通播种不计入，分批收获有效，无时限。收成仍然入库，开张、换布置不收取物品或游园币，也不发币。每次只筹备一条路线。

| 轮次 | takeout 外带小摊 | table 河边长桌 |
| --- | --- | --- |
| 1 | 恰好三种，饼料、汤菜各至少两块，原生长时间均不超过 60 分钟 | 恰好三种，饼料、汤菜、水稻各至少两块 |
| 2 | 两块小葱、两块生菜，萝卜与番茄共两块 | 两块水稻、两块饼料、两种汤菜各一块 |
| 3 | 比第二茬换入 1 至 4 块，水稻数量不变，去葱，恰好两块饼料，至少一块番茄 | 与外带相同，换入量按各品种新增份数之和计算，与地号无关 |

返回 action 和 message。收到回执后重新读取。结果未知时以原操作、原请求体和原键核对，首次收到 409 时刷新状态并重新确认。

```bash
curl https://fishpi.cn/api/v3/me/farm/sow -H 'Authorization: Bearer <访问令牌>' \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: <本次操作编号>' \
  -d '{"revision":1,"plot":1,"crop":"scallion"}'
```

#### 游园中心（第一方本人游戏）

##### 读取游园页面

`GET /api/v3/me/garden/{section}`

需要网站第一方 Bearer 和 `profile.read`。金额均为整数游园币，时间戳为毫秒，日期按北京时间。未开户的账号可浏览钱包。查询不会自动领取或结算其他游戏的收益。

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| section | 页面类型，可选 wallet、commission、market、envelope、sect、garage | wallet |
| p | 可选整数，范围 1 至 100000，钱包和交易页默认 1 | 1 |
| id | 仅红包页可选，分享链接中的红包编号 | 0123456789abcdef0123456789abcdef |

- `wallet` 返回 balance、serverNow、days（含今天的七天日期 date、收入 income、支出 expense）、sources（近七天入账 operation 与 amount）、ledger（每页 20 笔，id、operation、带正负号的 amount、createdAt）、page、pageCount、petRemaining（今日宠物兼职剩余额度）、weekStart、weekIncome、bonusPaid、bonusAvailable。本周宠物兼职、停车、搭子营业的实收合计前 500 额外 30%，接下来 1000 额外 10%，按累计值向下取整，每周最多 250。手动领取差额，每周一零点重新计算。交易、退款和奖励不参与本周基础收入。
- `commission`、`market` 返回 hasPet、materials（id、name、quantity、采集点 place、委托价 fee、集市单价 min/max）、orders、mine、page、pageCount。公开单每页 12 笔，本人单含未结束和最近十笔历史。订单有 id、itemId、quantity、总价 price、实收 payout、mine、assigned、ready、expiresAt、state（open、accepted、done、cancelled）。委托另有 doneToday、earnedWeek。过去七个完整自然日三项基础收入不足 1200 的账号可优先接取新委托五分钟。
- `envelope` 返回 serverNow、hasSect、claimedToday、本人最近发出和领取的 list（至多 20，待结清优先）、detail（未指定 id 为 null）。红包有 id、kind、amount、count、fee、remainingCount、remainingAmount、mine、本人已领金额 received、expiresAt 和 returned。
- `sect` 返回宗门 guild（无宗门为 null）、累计建设金额 total、个人贡献 mine、称号 title、顺序工程 projects（id、name、price）。
- `garage` 返回 joined、catalog（id、name、price、slot）、owned、按位置记录的 equipped 和自定义车牌 plate。外观不影响停车收益。

##### 提交游园操作

`POST /api/v3/me/garden/{action}`

需要网站第一方 Bearer、`settings.write` 和 `Idempotency-Key`。提交 JSON，金额与数量使用整数。成功返回 data.action 和 data.id（订单、红包、工程所属宗门、商品编号或奖励周起始日期）。收到回执后重新查询当前状态。未确认时保留原动作、完整请求和原键恢复，报价或状态变化返回 409 时先刷新。

| action | JSON 字段 | 规则 |
| --- | --- | --- |
| wallet-claim | weekStart、amount | 确认页面的周起始日期和当前可领差额 |
| commission-post | itemId、price | 按材料目录价托管两件材料的悬赏，每人最多五个在途委托 |
| commission-accept | id、price | 不可自接，一次一单。接单后两小时内开始对应宠物探索并领取 |
| commission-deliver | id | 扣交两件材料，接单者实收 80%。每天三笔、每周实收最多 1200，同一对玩家每日一次 |
| commission-cancel | id | 接单人可放弃，发布者在未接或过期后可取消，悬赏退给发布者 |
| market-post | itemId、quantity、unitPrice | 托管芦苇、森林种子或海贝 1 至 10 件，限价取目录，每人最多五笔在售 |
| market-buy | id、price | 按总价整单买入，卖方承担向上取整的 10% 手续费 |
| market-cancel | id | 卖方下架取回材料 |
| envelope-send | kind、amount、count、fee | 总额 10 至 2000，1 至 20 份，每份至少 1，另付 10% 手续费向上取整。normal 均分须整除，lucky 拼手气、festival 节日、sect 宗门随机分配，最多同时五个未结清 |
| envelope-claim | id | 首次成功领取时自动开通空钱包，只入账本次份额。每天三个，不可自领或重复领取，宗门红包仅限指定宗门成员 |
| envelope-refund | id | 24 小时后发送人手动取回未领部分，手续费不退 |
| sect-donate | guildId、project、amount | 限当前宗门的当前工程，至少 1，不得超过剩余金额 |
| garage-buy | item、price | 领车后按目录价永久解锁，未自动装备 |
| garage-equip | item、enabled、按需 plate | 免费切换已拥有外观。启用 custom 时传 3 至 6 位大写字母或数字车牌 |

#### 抢车位（第一方本人游戏）

`GET /api/v3/me/parking` 使用第一方 Bearer 和 `profile.read`。返回服务器时间戳 `serverNow`、整数游园币余额 `coins`、车型目录 `catalog`、本人已拥有的车型 ID `owned`、正在出停和占用本人车位的记录 `driving/occupant`（空闲为 null）、本人最近五次结算 `recent`，以及可选车位 `spaces`。每页最多 20 个车位，非空的 `next` 作为下一次读取的 `after`。

支持喷漆的版本另有 `paintShop`。其中 `catalog[]` 提供每款车漆的车型 ID `car`、车漆 ID `paint`、展示名 `name` 和游园币售价 `price`。`owned[]` 和 `equipped[]` 中每项都包含 `car`、`paint`。前者表示本人已永久解锁；后者列出当前使用特殊车漆的车型，其余车型使用原厂漆。停车中的 `driving.paint`、`occupant.paint` 随车主当前配色变化，空串为原厂漆。

当前十四款车型各有四款专属漆。夜鳐 GT（`nightray`）、青鸾 S（`qingluan`）、焰鲤 RS（`flamekoi`）和云鲸 V（`cloudwhale`）均为非初始车，默认售价 18,888 游园币，每小时 105 币，单次停车最多计费 8 小时，默认上限 840 币。实际售价和费率以服务端目录为准。

上述四款车的专属漆每款 2,000 游园币，其余车型每款 360 游园币。展示与购买时按 `car` 与 `paint` 的组合识别，提交该组合的目录报价。例如夜鳐的 `glacier` 为霜刃极光，绯红八六（`scarlet`）的 `glacier` 为冰川双线，各自独立解锁。

`POST /api/v3/me/parking/{action}` 使用第一方 Bearer、`settings.write` 和 `Idempotency-Key`。按动作提交以下 JSON 字段。

| action | 字段 | 效果 |
|---|---|---|
| starter | car | 免费领取三款初始车之一并开放一个车位 |
| buy | car、可选 expectedPrice | expectedPrice 为确认时看到的售价，价格变化须重新确认。旧客户端省略 expectedPrice 时，夜鳐 GT 仍按旧价 6,000 核对，其他车按各自默认价核对 |
| paint-buy | car、paint、expectedPrice | 先拥有车辆，按确认时的整数报价永久解锁并换上此漆；已解锁时不能重复扣费 |
| paint-equip | car、paint | 免费换上本车已解锁的车漆；paint 空串恢复原厂漆 |
| park | car、hostId，可选 note、petId | 驾驶已拥有的车停入其他玩家的空位，可留预设便签或携带宠物副驾 |
| collect | sessionId | 车主收回该次停车 |
| ticket | sessionId | 车位主人结束该次停车 |
| pardon | sessionId | 车位主人对本单放行，到八小时计费期满前不能再贴条；车主可随时收车 |

停车每账号限同时出停一辆，按开始时的小时费率计满整数，最多累计八小时。两种结束方式都只向车主入账，独立于宠物兼职每日额度。回执包含 action、amount，有停车记录时包含 sessionId。车漆回执另含 car、paint，amount 为实际游园币变化。买漆断线时先重读当前状态，已解锁的漆可免费换上；仍未解锁时由玩家重新确认后才提交原单。其他操作结果未知时用原动作、原输入及原键恢复，确认后重读当前状态。停车要求人机验证时返回 `parking_verification_required`，使用既有宠物验证接口、操作名 `parking-start` 与原键，验证后继续原请求。

车位列表可传 `scope=following` 只看自己关注的鱼友，或传 `host`（用户 ID）查看指定车位及空闲标记 `free`。未开放的车位返回空列表。车型的 `enabled` 为在售状态；已购车辆下架后仍可出停。出车时冻结费率、当前装备的有效座驾外观及便签。便签值为 `hello`（来串个门）、`thanks`（谢谢你的车位）、`coffee`（请你喝杯咖啡）。本人车位与出停车记录附带 `mountStyle`、`note`、`pardoned`。

##### 停车周榜

`GET /api/v3/me/parking/weekly`

需要第一方 Bearer 和 `profile.read`。按北京时间本周已实际结算的正收益排名，最多 50 人。同收益按用户 ID 稳定排序。

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/me/parking/weekly' -H 'Authorization: Bearer <token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| weekStart | 本周一零点的毫秒时间戳 | 1794758400000 |
| list | 顺序排列的车主及游园币收入 | `[{"userName":"example","name":"车友","income":192}]` |

#### 宠物副驾


读取本人车库时，`availablePet` 表示可选的副驾，值为 `{"id":"宠物编号","speciesId":"hexiaotun"}` 或 `null`。出车可选传 `petId`，例如 `{"car":"punch","hostId":"123","petId":"456"}`。服务端检验宠物仍属于本人，选择失效返回 HTTP 409 和 `passenger_changed`。同键恢复须原样保留请求体。

车主的 `driving` 和车位主人的 `occupant` 包含可空的 `passengerSpecies`。显示出发时的物种，不公开宠物昵称或编号。未携带副驾和旧停车单均为 `null`。副驾只作展示。

#### 抢搭子

第一方 Bearer。游园币共用账号钱包，搭子收入按北京时间独立计算。

- `GET /api/v3/me/partners` 使用 `profile.read`，自动结清本人的营业收入。返回 `joined/revision/coins/today/holderName/slots/list/next`。每个已购位置含 `peer/name（有搭子时）/rate/today/usedMs`。零点重置位置的八小时额度。页内最多二十张其他已加入用户的名片，下一页传 `after=next`。
- `POST /api/v3/me/partners/{action}` 使用 `settings.write` 和 `Idempotency-Key`。加入 `join` 传空对象；开位 `unlock`、退出 `leave` 传本人最近读取的整数 `revision`；请人 `hire` 传目标用户 ID `peer` 与目标名片的 `revision`；放手 `release` 传 `peer` 与本人 `revision`。成功回执仅含 `action`，随后重读。名片变化返回 409，需要查看最新标价；未知结果使用原命令原键。
- 首签 100，每次转手加 20，成交 200 后本轮满价。转手退上任成交本金并另给 14，搭子分 4，回收 2。放手或退出只退 100。退出结束双向所有关系，保留已购位置及当日计时。默认营业收入按实际成交价每小时 40 至 50，本人搭班另计每小时 2。跨日离线按日累计，在打开玩法或相关交易时自动入账。

- 服务暂不可用时返回 HTTP 503（`partner_busy`）。读取可稍后重试，写入请用原操作、请求体和 `Idempotency-Key` 核对结果。无效或已撤销的令牌返回 401，权限不足返回 403。

##### 双人鱼丸摊

搭子大厅的 `stallAvailable` 表示支持夜市。跑堂从当前搭班鱼友中选择掌勺，留下客单和两张不同的备料牌。接单前变更搭班关系会让旧邀请失效；接单后由原两位继续，顾客评价和首次菜谱分别保存在两人自己的摊位。夜市出餐没有营业收入。

- `GET /api/v3/me/partners/stall` 使用第一方 `profile.read`。返回摊位、可搭班的 `peers`、当前客单 `active`、最近结果 `last`、首次做过的 `recipes`、钱包和主题报价。参与者名与 ID 留在客单上；选人用本次关系标识 `relation`。
- 写入沿用 `POST /api/v3/me/partners/{action}` 的第一方 `settings.write` 和 `Idempotency-Key`。`stall-invite` 提交 `{peer,relation,customer,cards}`；`stall-accept/stall-decline/stall-cancel` 提交 `{order}`；`stall-serve` 提交 `{order,dish}`。装饰购买 `stall-decor-buy` 提交已确认的 `{price}`，以游园币结算。免费切换已拥有的外观 `stall-decor-equip` 提交 `{theme}`。客单写回执含 `action,order`。购置回执含 `action,paidCoins`。
- `GET /api/v3/me/partners/stall/receipt` 用第一方 `profile.read` 和原 `Idempotency-Key` 查询本人上次购置摊幌的结果。返回 `{status:"completed",receipt}` 或 `{status:"not_found"}`。查询不会扣款。

##### 搭子名片和本人动态

- 会员页 `GET /api/v3/me/partners/card/{用户ID}` 使用第一方 Bearer 和 `profile.read`。只读开放、账号正常的名片，当前未开放返回 `{"card":null}`。名片与大厅共用展示身价、请人费用、满价、本人关系及版本字段，点击入口后按新的名片版本确认。
- 大厅可传 `sort=following` 优先返回本人关注的鱼友，名片的 `following` 标记只在此排序下有意义。后续页将服务端的 `next` 原样作为 `after` 并保留排序参数。省略排序沿用原编号游标。传 `peer=用户ID` 只查看这一位其他鱼友，不与翻页组合。
- `GET /api/v3/me/partners/activity?kind=events|wallet` 使用相同鉴权，仅按当前访问者读取，每页最近 20 条，后续页可传 `before=next`。返回 `list/next`，记录含 `oId/createdAt/amount`。动态另含纯文本 `summary` 和成交价 `price`（解约为 0）；钱包记录另含原流水类型 `operation`。动态的金额是本人本次关系变更的现金收支，另行结算的按时营业收入见钱包。
- 参与者动态和交易同时提交；幂等重放继续返回原回执。升级前的金额只在本人收支中展示，不补造交易参与人。

##### 营业费率

默认基础时薪 40 币，成交价每增加 20 币，时薪增加 2 币。名片新增 `rate`（本次成交时薪）和 `rateVersion`。请人时原样传入 `rateVersion`，版本过期会返回 409，需刷新报价再确认。旧客户端省略版本时，仅在其显示的默认时薪仍准确时成交。已成交的位置按原时薪结算。

##### 搭子展示身价

大厅名片和单张名片返回 `displayValue`（十进制整数字符串），大厅顶层也返回当前账号的展示身价，尚未加入过的账号省略该字段。身价为 10000 ×（有效转手次数 + 1）的平方。使用已记录的成交，排除首次请人，同一买家与同一搭子在北京时间同一天只计一次。放手或退出保留记录。请人费用仍取 `price`，营业时薪取 `rate`。

### 管理接口

#### 官方评选管理

仅限拥有后台访问权限的第一方网站管理员（`adminRole` 且具有 `menuAdmin`）。响应表列出成功响应 `data` 内的字段。时间均为 Unix 毫秒时间戳。写入需发送不超过 64 KiB 的 JSON 对象及 `Idempotency-Key`，网络重试应保留原键和原请求体。更换操作或修改内容时使用新键。遇到版本冲突请先重新读取数据，再让用户确认。

##### 创建官方评选

`POST /api/v3/admin/contests`

创建即公告。普通选项投票由管理员提供选项，其余活动接受用户投稿。示例日期请替换为将来时间。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` 和管理员权限 | Bearer ACCESS_TOKEN |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| title | 必填，活动标题，1 至 80 字符 | 社区意见征集 |
| description | 必填，规则说明，1 至 2000 字符 | 选出下期主题 |
| format | 必填，TEXT、IMAGE、MIXED 或 OPTION | OPTION |
| groupSize | 必填，每组选 2 至 12 件供评选，OPTION 时等于选项数量 | 3 |
| maxChoices | 必填，最多可选数量，至少 1 且小于 groupSize | 1 |
| minReviews | 每件最低有效参评次数，1 至 10000，默认 30 | 30 |
| accountDays | 最低注册天数，0 至 3650，默认 30 | 30 |
| activeDays | 公告前 30 个完整自然日内的最低活跃天数，0 至 30，默认 5 | 5 |
| submitUntil | 必填，征集活动的投稿截止时间，应晚于当前时间并早于开票时间，OPTION 固定为 0 | 0 |
| voteFrom | 必填，开票时间，应晚于当前时间 | 1800086400000 |
| voteUntil | 必填，投票截止时间，应晚于开票时间 | 1800691200000 |
| extensionDays | 样本不足时可延期 0 至 14 天，默认 3 天，0 禁用延期 | 3 |
| award | 奖项说明，最多 200 字符，默认空字符串 | 社区创意奖 |
| winners | 设奖名额，1 至 20，默认 1，普通投票不得超过选项数 | 1 |
| options | 仅 OPTION 必填，2 至 12 个不同的选项，每项 1 至 80 字符 | ["音乐","摄影","阅读"] |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/admin/contests' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"title":"社区意见征集","description":"选出下期主题","format":"OPTION","groupSize":3,"maxChoices":1,"submitUntil":0,"voteFrom":1800086400000,"voteUntil":1800691200000,"options":["音乐","摄影","阅读"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 读取评选管理记录

`GET /api/v3/admin/contests/{contestId}`

按栏目分别查看稿件、选票复核信息和操作历史。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `profile.read` 和管理员权限 | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| section | 查询参数，entries 稿件、ballots 选票或 audit 历史，默认 entries | ballots |
| p | 查询参数，页码从 1 开始，默认 1，每页 20 条 | 1 |

请求示例：

```bash
curl -X GET 'https://fishpi.cn/api/v3/admin/contests/1734567890123?section=ballots&p=1' \
  -H 'Authorization: Bearer ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contest | 活动信息，字段见评选列表 | {} |
| eligibleCount | 本次具备投票资格的账号数 | 200 |
| approvedCount | 已通过的作品数 | 36 |
| requiredBallots | 达到最低参评次数所需的理论最少有效票数 | 180 |
| list | 所选栏目记录，三种结构见下文 | [] |
| pagination | 分页信息 | {} |
| - p | 当前页码 | 1 |
| - size | 每页条数 | 20 |
| - total | 总条数 | 42 |
| - pageCount | 总页数 | 3 |

> `entries` 的每项为稿件字段及作者名 `authorName`。`ballots` 每项包含选票编号 `id`、投票人 `voterName`、状态 `status`、提示列表 `flags`、处理理由 `reason`、申诉说明 `appeal`、处理状态 `appealResolved` 和版本号 `version`，不含所选作品。`audit` 每项包含时间 `at`、操作员 `operatorName`、操作 `action`、目标编号 `targetId` 和理由 `reason`。

##### 审核评选作品

`POST /api/v3/admin/contests/{contestId}/review`

开票前审核作品，不能审核自己的稿件。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` 和管理员权限 | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| entryId | 必填，稿件编号，字符串 | 1734567890987 |
| version | 必填，最近读取的版本号，版本冲突时应刷新后重新确认 | 1 |
| approve | 必填，是否通过 | false |
| reason | 驳回时必填，审核说明最多 300 字符 | 请移除署名后重新提交 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/admin/contests/1734567890123/review' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"entryId":"1734567890987","version":1,"approve":false,"reason":"请移除署名后重新提交"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 复核选票及处理申诉

`POST /api/v3/admin/contests/{contestId}/moderate`

投票期或复核期可作废、恢复选票，不能裁决本人选票。处理申诉时，true 表示维持作废，false 表示恢复。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` 和管理员权限 | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| ballotId | 必填，选票编号，原样传回 | 1734567890123:1734567890456 |
| version | 必填，最近读取的版本号，版本冲突时应刷新后重新确认 | 1 |
| voided | 必填，true 作废或维持作废，false 恢复 | false |
| reason | 必填，处理原因，1 至 300 字符 | 已核实申诉材料 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/admin/contests/1734567890123/moderate' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"ballotId":"1734567890123:1734567890456","version":1,"voided":false,"reason":"已核实申诉材料"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 结算评选并揭榜

`POST /api/v3/admin/contests/{contestId}/settle`

截止后发送空 JSON 对象。待处理申诉会阻止揭榜，未申诉的作废选票需留出至少 24 小时。参评次数不足且作品可组成选票时按预设延期一次，仍不足则仅展示结果。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 必填，第一方网站 Bearer，需 `settings.write` 和管理员权限 | Bearer ACCESS_TOKEN |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/admin/contests/1734567890123/settle' \
  -H 'Authorization: Bearer ACCESS_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |
| extended | 本次是否延期。为 true 时先继续投票，新截止时间后再用新幂等键结算 | false |

#### API v3 管理后台（能力、工作台、举报与用户）

##### 读取当前登录用户的后台能力矩阵

`GET /api/v3/admin/capabilities`

需要网站第一方有效 Bearer accessToken 和 `profile.read`；返回角色标识、特殊操作员标记、指定认证审核员标记、图床开关、权限明细及九大一级入口可见性。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/capabilities' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 权限与菜单能力矩阵 | {} |
| - canAccessAdmin | 是否具备基础后台入口权限 `menuAdmin` | true |
| - canEnterConsole | 是否允许进入后台或独立认证审核工作台 | true |
| - userId / userName / userNickname / avatarUrl | 当前操作者基础身份信息 | 1630399192600 / admin |
| - roleId / roleName | 当前角色 ID 与名称 | adminRole / 管理员 |
| - isAdmin / isSecurityOperator / isIdentityReviewer / rhypicEnabled | 管理员、社区安全面板访问资格（管理员角色且具有后台与杂项菜单权限）、指定认证审核员与图床启用标记 | true / true / true / false |
| - permissions | 各细粒度后台与用户权限布尔字典 | {} |
| - menus | 九大一级菜单可见性字典 | {} |
| - actions | 各管理写操作授权布尔字典 | {} |
| - fetchedAt | 服务端采样毫秒时间戳 | 1763100000000 |

> 仅管理前端依赖该矩阵控制导航与按钮显隐，服务端仍会在每次请求时重新查库鉴权；第三方 OAuth 令牌一律返回 403。

##### 读取管理后台工作台概览

`GET /api/v3/admin/dashboard`

需要网站第一方有效 Bearer accessToken、`profile.read` 以及 `menuAdmin` 或指定审核员身份。返回真实待办数量、社区基础统计和最近操作审计记录。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/dashboard' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 工作台汇总数据 | {} |
| - capabilities | 最新后台权限与菜单矩阵 | {} |
| - todos | 待办计数，无权或缺失数据源时为 `null` | `{"pendingReports":3,"pendingIdentityApplications":1}` |
| - communityStats | 社区基础统计项，缺少数据源时为 `null` | {} |
| - frontendUsage | 网页活跃账号日报。权限不足、尚无首笔记录或数据不可用时为 `null` | {} |
| -- timezone | 自然日使用的时区 | Asia/Shanghai |
| -- since | 两端中最早采集到已登录账号的日期 | 2026-12-01 |
| -- days | 最近七个自然日，从新到旧。只含采集开始日及之后的日期 | [] |
| --- date | 统计日期，今天的数字随采集更新 | 2026-12-02 |
| --- modern | 当天使用新版网页的去重账号数 | 5 |
| --- classic | 当天使用经典网页的去重账号数 | 4 |
| --- both | 当天在两端都出现的账号数，已分别包含在前两项中 | 2 |
| --- total | 当天使用任一网页的去重账号数 | 7 |
| - recentOperations | 最近 10 条管理操作审计记录 | `[]` |
| - meta | 数据来源与说明摘要 | {} |

> 缺省指标返回 `null`，前端应展示“未知”而非填零或使用演示数据。

##### 分页检索举报列表

`GET /api/v3/admin/reports`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 及 `menuAdminReports` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| status | 处理状态筛选：`all`、`pending`（默认）、`handled`、`ignored` | pending |
| dataType | 目标类型筛选：`all`（默认）、`0`（文章）、`1`（评论）、`2`（用户）、`3`（聊天消息）、`4`（复读内容） | all |
| p / size | 页码（默认 1）/ 每页条数（默认 20，最多 50） | 1 / 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/reports?status=pending&dataType=all&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页数据 | {} |
| - list | 举报记录列表，含安全清洗后的对象上下文 `target` 与是否本人举报 `isOwnReport` | `[]` |
| - pagination | `p`、`size`、`total`、`pageCount` | {} |

##### 标记举报为已处理

`POST /api/v3/admin/reports/{reportId}/handle`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin` 与 `menuAdminReports` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次处理的幂等键 | report-handle-001 |
| reportId（Path） | 举报记录 ID | 1763100000001 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/reports/1763100000001/handle' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: report-handle-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 更新结果（`reportId`、`reportHandled=1`、`updatedAt`） | {} |

> 禁止处理自己提交的举报（HTTP 422 `self_report_forbidden`）；若举报已被处理或忽略返回 HTTP 409 `report_state_conflict`。“标记已处理”“忽略”“移除复读机内容”为相互独立的动作。

##### 标记举报为已忽略

`POST /api/v3/admin/reports/{reportId}/ignore`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin` 与 `menuAdminReports` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次忽略的幂等键 | report-ignore-001 |
| reportId（Path） | 举报记录 ID | 1763100000001 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/reports/1763100000001/ignore' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: report-ignore-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 更新结果（`reportId`、`reportHandled=2`、`updatedAt`） | {} |

##### 移除被举报复读机内容

`POST /api/v3/admin/repeater/{id}/remove`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin` 与 `menuAdminReports` 权限。独立于举报状态流转。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次移除的幂等键 | repeater-remove-001 |
| id（Path） | 复读机内容 ID | 1763100000002 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/repeater/1763100000002/remove' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: repeater-remove-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 移除结果（`repeaterId`、`status=1`、`removedAt`） | {} |

##### 分页查询管理用户列表

`GET /api/v3/admin/users`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminUsers` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| keyword | 可选搜索关键字（用户名、昵称、UID、编号、邮箱、最近登录 IP），最多 64 字符 | admin |
| status | 状态筛选：`all`（默认）、`0`（正常）、`1`（封禁）、`2`（未验证）、`3`（登录失效）、`4`（永久停用） | all |
| roleId | 可选角色 ID 筛选或 `all` | all |
| p / size | 页码（默认 1）/ 每页条数（默认 20，最多 50） | 1 / 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/users?status=all&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页数据，包含管理用户列表 `list`、分页 `pagination` 与角色选项 `roleOptions` | {} |

> 返回字段不返回密码哈希、`secret2fa` 或各类令牌，`userPhone` 做掩码处理；对具备 `menuAdminUsers` 权限的管理员，保留返回 `userEmail` 与 `userLatestLoginIP`（与旧版后台一致）。

##### 查询管理用户详情

`GET /api/v3/admin/users/{userId}`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminUsers` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| userId（Path） | 用户 ID | 1630399192600 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/users/1630399192600' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 用户详情对象，含管理档案 `user`（剔除密码/MFA 密钥/令牌并对 `userPhone` 掩码，具备 `menuAdminUsers` 权限时保留 `userEmail` 与 `userLatestLoginIP`）、最近审计操作 `recentOperations`（仅具备 `menuAdmin` 权限时填充，否则为空数组）、可选角色 `roleOptions`、背包摘要 `bagItems` 与勋章摘要 `medals` | {} |

##### 更新用户资料与状态

`PUT /api/v3/admin/users/{userId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminUsers` 及对应字段修改权限（`userUpdateUserBasic` 或 `userUpdateUserAdvanced`）。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次修改的幂等键 | user-update-001 |
| userId（Path） | 目标用户 ID | 1630399192600 |
| userNickname / userURL / userIntro / userTags / userEmail | 基础资料字段（需 `userUpdateUserBasic`） | 昵称 |
| userStatus / userCommentStatus / userPointStatus / userRole | 高级状态与角色字段（需 `userUpdateUserAdvanced`；调整角色另需管理员或 OP，且仅管理员可任免 `adminRole`） | 0 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/admin/users/1630399192600' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: user-update-001' \
  --header 'Content-Type: application/json' \
  --data '{"userNickname":"测试昵称","userStatus":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 修改结果回执与最新重读的完整详情 `detail` | {} |

> 已永久停用账号（`userStatus=4`）禁止通过该接口编辑或恢复；禁止在常规编辑中设为状态 `4`，且禁止管理员将自身改为非正常状态或更改自身角色。

##### 永久停用用户账号

`POST /api/v3/admin/users/{userId}/deactivate`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin` 与**管理员角色（`adminRole`）**。永久停用后匿名化账号资料、清除关联活跃与通知数据并吊销全部 V3 令牌。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次停用的幂等键 | user-deactivate-001 |
| userId（Path） | 目标用户 ID | 1630399192601 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/users/1630399192601/deactivate' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: user-deactivate-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 停用结果与最新重读的用户详情 `detail` | {} |

> 严格禁止永久停用当前登录管理员本人（HTTP 422 `cannot_deactivate_self`），亦不可直接停用 `adminRole` 账号或重复停用已停用账号。

##### 清除用户两步验证（MFA）

`POST /api/v3/admin/users/{userId}/remove-mfa`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin` 与 `userRemoveMFA` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次清除的幂等键 | user-mfa-001 |
| userId（Path） | 目标用户 ID | 1630399192601 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/users/1630399192601/remove-mfa' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: user-mfa-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 操作结果（`userId`、`hasMfa=false`、`updatedAt`）及最新 `detail` | {} |

##### 分页查询管理文章列表

`GET /api/v3/admin/articles`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminArticles` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| p（Query） | 页码（从 1 开始） | 1 |
| size（Query） | 每页条数（1-50，默认 20） | 20 |
| keyword（Query） | 可选关键字，匹配文章 ID、标题、标签或作者用户名/昵称 | 前端 |
| status（Query） | 可选状态筛选：`all`、`0`（正常）、`1`（已封禁）、`2`（已锁定） | all |
| type（Query） | 可选类型筛选：`all`、`0`、`1`、`2`、`3`、`5`、`6` | all |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/articles?status=all&type=all&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data.list | 文章摘要列表（含作者与长文专栏章节摘要） | [] |
| data.pagination | 分页信息 | {} |

##### 管理员新建文章

`POST /api/v3/admin/articles`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminArticles` 与 `articleAddArticle` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次发文的幂等键 | article-add-001 |
| userName | 必填作者用户名 | alice |
| articleTitle | 必填文章标题（最长 255 字符） | 社区规范 |
| articleContent | 必填文章正文（Markdown） | 正文内容 |
| articleRewardContent | 可选打赏可见内容 | 感谢支持 |
| articleTags | 可选标签列表（逗号分隔） | 公告,反馈 |
| articleType | 可选类型：`0` 普通、`1` 讨论、`2` 广播、`3` 思绪、`5` 问答、`6` 长文 | 0 |
| articleRewardPoint | 可选打赏积分 | 0 |
| articleQnAOfferPoint | 可选悬赏积分 | 0 |
| articleShowInList | 可选列表可见性：`1` 可见、`0` 隐藏 | 1 |
| articleStatement | 可选版权声明：`0`、`1` | 0 |
| articleCommentable | 可选是否允许评论 | true |
| columnId | 可选长文专栏 ID 或 `__NEW__` | 字符串 |
| columnTitle | 可选新建专栏标题 | 示例专栏 |
| columnCoverURL | 可选专栏封面 URL（http/https） | https://example.com/cover.png |
| chapterNo | 可选长文章节序号，接受 1 至 100000 的整数或数字字符串；null 或空字符串由服务端按未指定处理 | |
| time | 可选自定义发布毫秒时间戳 | 1731571200000 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/articles' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: article-add-001' \
  --header 'Content-Type: application/json' \
  --data '{"userName":"alice","articleTitle":"新文章","articleContent":"正文","articleTags":"日常","articleType":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `oId`、`articleId`、`articlePermalink`、`createdAt`、`replayed` 及重读详情 `detail` | {} |

##### 查询管理文章详情

`GET /api/v3/admin/articles/{articleId}`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminArticles` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| articleId（Path） | 文章 ID | 1731571200000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/articles/1731571200000' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 完整文章字段、作者长文专栏列表 `authorColumns`、当前章节 `longArticleChapter` 与 `recentOperations` | {} |

##### 编辑管理文章

`PUT /api/v3/admin/articles/{articleId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminArticles` 与 `articleUpdateArticleBasic` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次编辑的幂等键 | article-edit-001 |
| articleId（Path） | 文章 ID | 1731571200000 |
| articleTitle | 可选新标题 | 修订标题 |
| articleContent | 可选新正文 | 修订正文 |
| articleRewardContent | 可选新打赏正文 | 补充阅读内容 |
| articleTags | 可选新标签（`articleStatus=1` 时后端强制归档为 `回收站`） | 公告 |
| articleStatus | 可选状态：`0` 正常、`1` 已封禁、`2` 已锁定 | 0 |
| articleType | 可选类型：`0`、`1`、`2`、`3`、`5`、`6` | 0 |
| articlePerfect | 可选优选标识：`0` 普通、`1` 优选 | 0 |
| articleStatement | 可选声明标识：`0`、`1` | 0 |
| articleShowInList | 可选列表显示：`0`、`1` | 1 |
| articleCommentable | 可选允许评论 | true |
| articleRewardPoint | 可选打赏积分 | 0 |
| articleQnAOfferPoint | 可选悬赏积分 | 0 |
| articlePushOrder | 可选推送排序 | 0 |
| articleViewCount | 可选浏览数 | 100 |
| articleGoodCnt | 可选点赞数 | 5 |
| articleBadCnt | 可选点踩数 | 0 |
| articleCollectCnt | 可选收藏数 | 2 |
| articleWatchCnt | 可选关注数 | 1 |
| columnId | 可选长文专栏 ID 或 `__NEW__` | 字符串 |
| columnTitle | 可选新建专栏标题 | 示例专栏 |
| columnCoverURL | 可选专栏封面 URL（http/https） | https://example.com/cover.png |
| chapterNo | 可选长文章节序号，接受 1 至 100000 的整数或数字字符串；null 或空字符串由服务端按未指定处理 | |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/admin/articles/1731571200000' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: article-edit-001' \
  --header 'Content-Type: application/json' \
  --data '{"articleTitle":"修订标题","articleStatus":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `articleId`、`updatedAt`、`replayed` 及最新 `detail` | {} |

##### 置顶文章

`POST /api/v3/admin/articles/{articleId}/stick`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminArticles` 与 `articleStickArticle` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次置顶的幂等键 | article-stick-001 |
| articleId（Path） | 文章 ID | 1731571200000 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/articles/1731571200000/stick' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: article-stick-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `articleId`、`articleStick`、`replayed` 及最新 `detail` | {} |

##### 取消置顶文章

`POST /api/v3/admin/articles/{articleId}/cancel-stick`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminArticles` 与 `articleCancelStickArticle` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次取消置顶的幂等键 | article-unstick-001 |
| articleId（Path） | 文章 ID | 1731571200000 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/articles/1731571200000/cancel-stick' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: article-unstick-001' \
  --header 'Content-Type: application/json' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 取消置顶回执 | {} |
| - oId | 文章 ID | 1731571200000 |
| - articleId | 文章 ID | 1731571200000 |
| - articleStick | 整数，取消置顶后固定为 0 | 0 |
| - updatedAt | 原操作更新时间，Unix 毫秒时间戳 | 1731571200000 |
| - replayed | 是否重放同一次操作的回执 | false |
| - detail | 最新文章管理详情 | {} |

##### 移除管理文章

`DELETE /api/v3/admin/articles/{articleId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminArticles` 与 `articleRemoveArticle` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次移除的幂等键 | article-remove-001 |
| articleId（Path） | 文章 ID | 1731571200000 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/admin/articles/1731571200000' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: article-remove-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `articleId`、`deleted=true`、`removedAt` 与 `replayed` | {} |

##### 分页查询管理评论列表

`GET /api/v3/admin/comments`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminComments` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| p（Query） | 页码（从 1 开始） | 1 |
| size（Query） | 每页条数（1-50，默认 20） | 20 |
| keyword（Query） | 可选关键字，匹配评论 ID、文章 ID、正文、作者或所属文章标题 | 违规 |
| status（Query） | 可选状态筛选：`all`、`0`（正常）、`1`（已封禁） | all |
| articleId（Query） | 可选所属文章 ID | 1731571200000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/comments?status=all&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data.list | 评论列表（含评论者信息与所属文章标题/永久链接） | [] |
| data.pagination | 分页信息 | {} |

##### 查询管理评论详情

`GET /api/v3/admin/comments/{commentId}`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminComments` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| commentId（Path） | 评论 ID | 1731571200100 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/comments/1731571200100' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 完整评论详情、段落信息及 `recentOperations` | {} |

##### 编辑管理评论

`PUT /api/v3/admin/comments/{commentId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminComments` 与 `commentUpdateCommentBasic` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次编辑的幂等键 | comment-edit-001 |
| commentId（Path） | 评论 ID | 1731571200100 |
| commentContent | 可选评论正文 | 更新后的评论 |
| commentStatus | 可选状态：`0` 正常、`1` 已封禁 | 0 |
| commentGoodCnt | 可选点赞数 | 0 |
| commentBadCnt | 可选点踩数 | 0 |
| commentVisible | 可选可见范围：`0` 所有人、`1` 仅作者 | 0 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/admin/comments/1731571200100' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: comment-edit-001' \
  --header 'Content-Type: application/json' \
  --data '{"commentStatus":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `commentId`、`updatedAt`、`replayed` 及最新 `detail` | {} |

##### 移除管理评论

`DELETE /api/v3/admin/comments/{commentId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminComments` 与 `commentRemoveComment` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次移除的幂等键 | comment-remove-001 |
| commentId（Path） | 评论 ID | 1731571200100 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/admin/comments/1731571200100' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: comment-remove-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `commentId`、`deleted=true`、`removedAt` 与 `replayed` | {} |

##### 分页查询清风明月列表

`GET /api/v3/admin/breezemoons`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminBreezemoons` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| p（Query） | 页码（从 1 开始） | 1 |
| size（Query） | 每页条数（1-50，默认 20） | 20 |
| keyword（Query） | 可选关键字，匹配 ID、正文或作者用户名/昵称 | 摸鱼 |
| status（Query） | 可选状态筛选：`all`、`0`（正常）、`1`（已封禁） | all |
| authorId（Query） | 可选作者用户 ID | 1630399192600 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/breezemoons?status=all&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data.list | 清风明月列表（含作者资料） | [] |
| data.pagination | 分页信息 | {} |

##### 查询清风明月详情

`GET /api/v3/admin/breezemoons/{breezemoonId}`

需要网站第一方有效 Bearer accessToken、`profile.read`、`menuAdmin` 与 `menuAdminBreezemoons` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| breezemoonId（Path） | 清风明月 ID | 1731571200200 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/breezemoons/1731571200200' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 清风明月完整信息与 `recentOperations` | {} |

##### 编辑清风明月

`PUT /api/v3/admin/breezemoons/{breezemoonId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminBreezemoons` 与 `breezemoonUpdateBreezemoon` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次编辑的幂等键 | bm-edit-001 |
| breezemoonId（Path） | 清风明月 ID | 1731571200200 |
| breezemoonContent | 可选清风明月正文 | 今日天气不错 |
| breezemoonStatus | 可选状态：`0` 正常、`1` 已封禁 | 0 |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/admin/breezemoons/1731571200200' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: bm-edit-001' \
  --header 'Content-Type: application/json' \
  --data '{"breezemoonStatus":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `breezemoonId`、`updatedAt`、`replayed` 及最新 `detail` | {} |

##### 移除清风明月

`DELETE /api/v3/admin/breezemoons/{breezemoonId}`

需要网站第一方有效 Bearer accessToken、`settings.write`、`Idempotency-Key`、`menuAdmin`、`menuAdminBreezemoons` 与 `breezemoonRemoveBreezemoon` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| Idempotency-Key（Header） | 本次移除的幂等键 | bm-remove-001 |
| breezemoonId（Path） | 清风明月 ID | 1731571200200 |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/admin/breezemoons/1731571200200' \
  --header 'Authorization: Bearer {accessToken}' \
  --header 'Idempotency-Key: bm-remove-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 包含 `breezemoonId`、`deleted=true`、`removedAt` 与 `replayed` | {} |

##### 查询全站管理操作审计日志

`GET /api/v3/admin/audit-logs`

需要网站第一方有效 Bearer accessToken、`profile.read` 与 `menuAdmin` 权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization（Header） | 网站第一方 Bearer accessToken | Bearer {accessToken} |
| p（Query） | 页码（从 1 开始） | 1 |
| size（Query） | 每页条数（1-50，默认 20） | 20 |
| operator（Query） | 可选操作者过滤（用户 ID、用户名或昵称） | alice |
| code（Query） | 可选操作编码（`all` 或整数操作码 `0-999`） | all |
| dataId（Query） | 可选目标对象 ID（精确或模糊匹配） | 1731571200000 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/audit-logs?code=all&p=1&size=20' \
  --header 'Authorization: Bearer {accessToken}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data.list | 真实 `operation` 审计记录（含 `operationUserNickname`、`operationUA`、`targetType`） | [] |
| data.pagination | 分页信息 | {} |
| data.codeOptions | 系统支持的操作编码与中文标签字典 | [] |
| data.auditNote | 真实字段范围说明（不伪造字段级前后快照） | "" |

##### 管理后台三期运营接口

需要网站第一方有效 Bearer accessToken、`profile.read`（读接口）或 `settings.write` 与 `Idempotency-Key`（写接口），并按接口要求校验对应菜单权限或管理员角色。

###### 角色与邀请码

- `GET /api/v3/admin/roles`（`size` 最大 50，使用返回的 pagination 分页）：分页查询角色列表与绑定用户数（需 `menuAdminRoles`）
- `POST /api/v3/admin/roles`：新增角色（需 `menuAdminRoles`）
- `DELETE /api/v3/admin/roles/{roleId}`：删除非内置且无绑定用户的角色（需 `menuAdminRoles`）
- `GET /api/v3/admin/roles/{roleId}/permissions`：查看角色权限矩阵（需 `menuAdminRoles`）
- `PUT /api/v3/admin/roles/{roleId}/permissions`：更新角色权限矩阵，隔离非管理员对管理员/高危权限的越权修改（需 `menuAdminRoles`）
- `GET /api/v3/admin/invitecodes`（兼容字段 `time=0` 表示生成时间未记录，`useTime` 为真实使用时间）：分页查询邀请码列表（支持 `status` `0/1/2` 与 `keyword` 筛选，需 `menuAdminIcs`）
- `POST /api/v3/admin/invitecodes/generate`：批量生成邀请码（需 `menuAdminIcs`）
- `PUT /api/v3/admin/invitecodes/{invitecodeId}`：更新邀请码状态与备注（需 `menuAdminIcs`）

###### VIP 与优惠券

- `GET /api/v3/admin/vip/levels`：查询 VIP 等级配置列表（需管理员）
- `POST /api/v3/admin/vip/levels`：新增 VIP 等级（需管理员）。套餐字段为 `lvCode`、`lvName`、`price`、`durationType`、`durationValue`、`benefits`（JSON 对象字符串）；`durationValue` 沿现有服务按天计，`durationType` 使用已有业务类型代码。PUT 支持同组字段；GET 返回模型原字段并按 `lvCode / durationType / oId` 排序。管理端权益表单需保留未知扩展键与布尔、数值等类型。
- `PUT /api/v3/admin/vip/levels/{levelId}`：更新 VIP 等级（需管理员）
- `DELETE /api/v3/admin/vip/levels/{levelId}`：删除 VIP 等级（需管理员）
- `GET /api/v3/admin/vip/users`：分页查询用户 VIP 实例（需管理员）
- `POST /api/v3/admin/vip/users`：管理员免费授予用户 VIP 并发放初始礼包（需管理员）
- `PUT /api/v3/admin/vip/users/{userId}`：修改用户 VIP 等级、状态、到期时间与配置（需管理员）
- `POST /api/v3/admin/vip/users/{userId}/extend`：按天数延长用户 VIP 有效期（需管理员）
- `POST /api/v3/admin/vip/users/{userId}/refund`：按剩余天数折算退还积分并停用 VIP（需管理员）
- `GET /api/v3/admin/coupons`：查询优惠券列表（需管理员）
- `POST /api/v3/admin/coupons`：创建优惠券（`times = -1` 表示无限次，需管理员）
- `PUT /api/v3/admin/coupons/{couponId}`：更新优惠券可用次数（需管理员）
- `DELETE /api/v3/admin/coupons/{couponId}`：删除优惠券（需管理员）

###### 勋章管理

- `GET /api/v3/admin/medals`：分页或按关键词查询勋章定义列表（需管理员或 `userGiveMetal` / `userRemoveMetal`）
- `POST /api/v3/admin/medals`：新增勋章定义（需管理员）
- `PUT /api/v3/admin/medals/{medalId}`：更新勋章定义（需管理员）
- `DELETE /api/v3/admin/medals/{medalId}`：删除勋章定义（需管理员）
- `POST /api/v3/admin/medals/sponsor/reorder`：由服务端重排全部赞助勋章展示顺序。请求体可省略或传 `{}`（需管理员）
- `GET /api/v3/admin/medals/{medalId}/owners`：查询勋章持有者列表
- `GET /api/v3/admin/medals/users/{target}`：查询指定用户持有勋章列表
- `POST /api/v3/admin/medals/hold-check`：批量检测目标用户是否已持有指定勋章
- `POST /api/v3/admin/medals/grant`：单个授予勋章（`expireTime = 0` 表示永久，需管理员或 `userGiveMetal`）
- `POST /api/v3/admin/medals/revoke`：单个回收勋章（需管理员或 `userRemoveMetal`）
- `POST /api/v3/admin/medals/batch-grant`：批量授予勋章并返回逐条成功/失败结果（需管理员或 `userGiveMetal`）

###### 积分、工资与背包

- `POST /api/v3/admin/points/charge`：积分充值（支持 `sponsor` 金额折算与 `direct` 直接入账，需管理员或 `userAddPoint`）
- `POST /api/v3/admin/points/deduct`：扣除违规积分（需管理员或 `userDeductPoint`）
- `POST /api/v3/admin/points/init`：初始化用户积分（需管理员或 `userAddPoint`）
- `POST /api/v3/admin/points/exchange`：积分兑换扣减（需管理员或 `userExchangePoint`）
- `POST /api/v3/admin/salary/pay`：批量发放工资并返回逐条结果明细（需管理员）。成功入账时一并写入对应积分变动通知，重放不会再次入账或新增通知。
- `POST /api/v3/admin/bags/adjust`：调整用户背包道具数量（需管理员或 `userAdjustBag`）

###### 鱼游、大事记与图片审核

- `GET /api/v3/admin/fish-games`：分页查询鱼游投稿、待审修改与列表（需管理员或 `menuAdminMisc`）
- `POST /api/v3/admin/fish-games`：后台手工新增鱼游（需管理员或 `menuAdminMisc`）
- `PUT /api/v3/admin/fish-games/{gameId}`：后台直接编辑鱼游（需管理员或 `menuAdminMisc`）
- `POST /api/v3/admin/fish-games/{gameId}/review`：审核鱼游投稿或待审修改（需管理员）
- `GET /api/v3/admin/milestones`：分页查询大事记列表（审核中心与日常维护共用数据源，需管理员或 `menuManageMilestone`）
- `PUT /api/v3/admin/milestones/{milestoneId}`：审核状态变更或编辑大事记（需管理员或 `menuManageMilestone`）
- `DELETE /api/v3/admin/milestones/{milestoneId}`：删除大事记（需管理员或 `menuManageMilestone`）

后台新增和编辑鱼游时，图标通过 `fishGameIconUrl` 提交完整 HTTPS URL。旧字段 `fishGameIcon` 仍可使用，同时提交两个字段时以 `fishGameIconUrl` 为准。重试时沿用原请求体及原 `Idempotency-Key`。

###### 导出鱼游

`GET /api/v3/admin/fish-games/export`

导出鱼游 JSON（需管理员或 `menuAdminMisc`）

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.items | 导出的鱼游记录数组 | [] |

###### 批量导入鱼游

`POST /api/v3/admin/fish-games/import`

批量导入鱼游 JSON（需管理员或 `menuAdminMisc`）

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Idempotency-Key | 必填。本次操作的幂等键；结果不明时沿用原键和原请求体 | operation-example-001 |
| items | 必填。鱼游记录数组，最多 200 条 | 数组 |
| - fishGameName | 名称 | 示例鱼游 |
| - fishGameDescription | 简介 | 示例游戏说明 |
| - fishGameUrl | 游戏地址 | https://example.com/game |
| - fishGameIconUrl | 图标地址 | https://example.com/icon.png |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.imported | 本次导入的记录数 | 1 |
| data.skipped | 因地址重复而跳过的记录数 | 0 |
| data.legacyReceipt | 匹配到旧版历史回执时返回 true | true |
| data.replayed | 返回旧版历史回执时为 true | true |

###### 查询待审核图片

`GET /api/v3/admin/images`

查询 45 天内待审核公开上传图片（仅管理员且 `RHPIC_ENABLED == false` 时可用）

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 页码 | 1 |
| size | 每页条数，最多 100 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.items | 当前页待审核图片 | [] |
| - oId | 图片记录 ID | 字符串 |
| - type | 上传类型 | 字符串 |
| - userName | 上传者用户名 | example_user |
| - time | 上传时间，Unix 毫秒时间戳 | 整数 |
| - path | 图片地址 | https://example.com/image.png |
| - public | 是否公开 | true |
| - reviewed | 列表内记录尚未完成审核，值为 0 | 0 |
| - reviewStatus | PENDING 待处理、IN_PROGRESS 处理中、UNKNOWN 结果待核对 | PENDING |
| data.pagination | 分页信息 | {} |
| - page | 页码 | 1 |
| - pageSize | 每页条数 | 20 |
| - total | 总条数 | 1 |
| - totalPages | 总页数 | 1 |

###### 提交图片审核结果

`POST /api/v3/admin/images/{imageId}/review`

标记图片为 `normal` 或 `illegal`（仅管理员且 `RHPIC_ENABLED == false` 时可用）

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Idempotency-Key | 必填。本次操作的幂等键；结果不明时沿用原键和原请求体 | operation-example-001 |
| imageId | 图片记录 ID，路径参数 | 字符串 |
| decision | 必填。normal 为正常，illegal 为违规 | normal |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.oId | 图片记录 ID | 字符串 |
| data.decision | 本次审核决定 | normal |
| data.reviewed | 已完成为 1，结果待核对为 0 | 1 |
| data.status | SUCCEEDED 或 UNKNOWN；旧版已完成回执可能省略 | SUCCEEDED |

###### 领域、标签、保留词与广告位

- `GET /api/v3/admin/domains`：分页查询领域及已绑定标签（需 `menuAdminDomains`）
- `POST /api/v3/admin/domains`：新增领域（需 `menuAdminDomains`）
- `PUT /api/v3/admin/domains/{domainId}`：更新领域（需 `menuAdminDomains`）
- `DELETE /api/v3/admin/domains/{domainId}`：删除领域（需 `menuAdminDomains`）
- `POST /api/v3/admin/domains/{domainId}/tags`：为领域绑定标签（需 `menuAdminDomains`）
- `DELETE /api/v3/admin/domains/{domainId}/tags/{tagId}`：解绑领域标签（需 `menuAdminDomains`）
- `GET /api/v3/admin/tags`：分页查询标签列表（需 `menuAdminTags`）
- `POST /api/v3/admin/tags`：新增标签（需 `menuAdminTags`）
- `PUT /api/v3/admin/tags/{tagId}`：更新标签（需 `menuAdminTags`）
- `POST /api/v3/admin/tags/remove-unused`：清理未使用标签。请求体可省略或传 `{}`（需 `menuAdminTags`）
- `GET /api/v3/admin/reserved-words`：查询保留词列表（需 `menuAdminRWs`）
- `POST /api/v3/admin/reserved-words`：新增保留词（需 `menuAdminRWs`）
- `POST /api/v3/admin/reserved-words/remove`：删除保留词（需 `menuAdminRWs`）
- `GET /api/v3/admin/ads`：读取侧边广告与顶栏横幅配置（需 `menuAdminAD`）
- `PUT /api/v3/admin/ads`：更新侧边广告与顶栏横幅配置（需 `menuAdminAD`）

##### 管理后台四期专项与迁移收尾接口

以下接口沿用管理后台第一方 `website_v3` Bearer accessToken、`Idempotency-Key`（系统/安全/索引写接口）与服务端权限校验。

###### 宠物风控日志（严格只读）

- `GET /api/v3/admin/pets/logs`：分页查询宠物活动与风控日志（仅管理员，`tab=activity|risk`，不提供改币或重置操作）

###### IP 管理、站点设置、安全监控与索引维护

- `GET /api/v3/admin/ips`：查询防火墙与验证码盾运行状态摘要（需 `ipManage`）
- `POST /api/v3/admin/ips`：批量封禁或解封 IP（`action=ban|unban`，需 `ipManage`）
- `GET /api/v3/admin/security/monitor`：查询安全监控、爬虫统计、近期事件与当前开关状态（仅管理员分组）。事件的 `ip` 是来源；`userStatus` 可标注匹配租约的账号，但不代表访客本人已认证。
- `GET /api/v3/admin/security/self-check`：执行安全自检（仅管理员分组）
- `POST /api/v3/admin/security/switches`：保存临时安全开关（仅管理员分组且仅开发模式可写，生产模式只读返回 403）
- `POST /api/v3/admin/articles/reindex`：异步重建全站文章搜索索引并写审计日志（需 `articleReindexArticlesIndex`）
- `POST /api/v3/admin/articles/{articleId}/reindex`：重建单篇文章搜索索引并写审计日志（需 `articleReindexArticleIndex`）

社区安全的三个接口另需第一方 Bearer 及 `menuAdmin`、`menuAdminMisc` 权限；读取需要 `profile.read`，提交需要 `settings.write`。

###### 读取站点杂项配置

`GET /api/v3/admin/settings`

读取站点杂项配置列表（需 `menuAdminMisc`）

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.options | 当前杂项配置列表 | [] |
| - oId | 配置项标识 | 字符串 |
| - optionValue | 当前配置值 | 字符串 |
| - writable | 当前账号是否可编辑此项 | true |
| - allowedValues | 允许提交的值列表 | [] |

###### 更新站点杂项配置

`PUT /api/v3/admin/settings`

更新站点杂项配置并记录审计日志。除了后台入口和 `menuAdminMisc`，还需要对应配置项权限。GET 每项的 `writable`、`allowedValues` 指明可编辑性和允许值。PUT 仅提交要修改的值，值采用枚举字符串，非法字段或值返回 422，逐项权限不足返回 403。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Idempotency-Key | 必填。本次操作的幂等键；结果不明时沿用原键和原请求体 | operation-example-001 |
| options | 必填。对象的键是要变更的配置项标识，值是该项 allowedValues 中的字符串 | {} |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.updatedCount | 原操作更新的配置项数 | 1 |
| data.updatedAt | 原操作更新时间，Unix 毫秒时间戳 | 整数 |
| data.replayed | 是否返回此前提交的回执 | false |
| data.options | 当前杂项配置列表 | [] |
| - oId | 配置项标识 | 字符串 |
| - optionValue | 当前配置值 | 字符串 |
| - writable | 当前账号是否可编辑此项 | true |
| - allowedValues | 允许提交的值列表 | [] |

###### 职业配置工作台（仅管理员）

- `GET /api/v3/admin/professions/catalog`：读取全部职业定义、版本、等级方案与自动化规则
- `GET /api/v3/admin/professions/catalog-summary`：分页摘要查询职业目录
- `GET /api/v3/admin/professions/{professionId}`：读取单个职业完整版本树与操作员名称
- `GET /api/v3/admin/professions/{professionId}/schemes/{schemeId}/impact`：预估等级方案变更影响人数
- `GET /api/v3/admin/professions/config/export`：导出全部或单个职业配置 JSON
- `GET /api/v3/admin/professions/definition/metadata`：读取职业定义展示元数据
- `GET /api/v3/admin/professions/automation/metadata`：读取自动化规则编辑器元数据
- `POST /api/v3/admin/professions/config/precheck`：配置 JSON 导入预检
- `POST /api/v3/admin/professions/config/import`：执行配置 JSON 导入
- `POST /api/v3/admin/professions/catalog/order`：重排职业目录顺序
- `POST /api/v3/admin/professions/definition/draft`：创建职业定义草稿
- `POST /api/v3/admin/professions/definition/publish`：发布职业定义版本
- `POST /api/v3/admin/professions/definition/retire`：停用/归档职业定义
- `POST /api/v3/admin/professions/definition/copy`：复制历史版本为新草稿
- `POST /api/v3/admin/professions/definition/rollback`：回滚职业定义至历史版本
- `POST /api/v3/admin/professions/scheme/draft`：创建等级方案草稿
- `POST /api/v3/admin/professions/scheme/publish`：发布等级方案
- `POST /api/v3/admin/professions/scheme/retire`：停用等级方案
- `POST /api/v3/admin/professions/scheme/copy`：复制等级方案为新草稿
- `POST /api/v3/admin/professions/scheme/rollback`：回滚等级方案至历史版本
- `POST /api/v3/admin/professions/automation/draft`：创建自动化规则草稿
- `POST /api/v3/admin/professions/automation/publish`：发布自动化规则版本
- `POST /api/v3/admin/professions/automation/retire`：停用自动化规则
- `POST /api/v3/admin/professions/automation/copy`：复制自动化规则为新草稿
- `POST /api/v3/admin/professions/automation/rollback`：回滚自动化规则至历史版本
- `POST /api/v3/admin/professions/automation/test`：测试/模拟自动化规则配置

职业配置写入使用 JSON 请求体。预检和导入提交 `configJson` 字符串，目录排序提交 `professionIds` 字符串数组。定义与自动化的发布、复制提交 `revisionId`，方案的发布、复制、停用提交 `schemeId`。回滚同时提交所属定义或规则的 ID 及需要恢复的版本或方案 ID。草稿等完整字段见 V3 OpenAPI。

#### 第一方管理后台授权

管理后台通过同一授权页使用内置客户端 `website_v3`，携带 `state`、PKCE S256 和第一方网页登录所用的 scope。生产回调固定为 `https://new.fishpi.cn/manage/oauth/callback`。开发环境仅接受回环 HTTP 来源和同一路径，默认端口 5173，也可使用后端已配置的 `rhythm.dev.websiteOrigin`。

该客户端仅使用 `authorization_code`。换码请求的浏览器 Origin 必须与已绑定的回调来源一致，摸鱼派网页会话也须属于批准授权的账号。普通 OAuth JSON 中的 `access_token`、`token_type`、`expires_in`、`scope` 仍返回，刷新凭据通过第一方 HttpOnly Cookie 交付。后续续期及退出复用 `/api/v3/auth/refresh` 和 `/api/v3/auth/logout`。后台入口随后查询 `/api/v3/admin/capabilities`，业务接口仍各自校验账号权限。

#### API v3 OAuth 客户端管理

##### 读取客户端列表

`GET /api/v3/admin/oauth/clients`

管理员读取已登记的第三方客户端，需要网站第一方 Bearer accessToken 和 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，网站第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/oauth/clients?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 分页结果 | `{...}` |
| - list | 第三方客户端列表 | `[]` |
| -- clientId | 客户端标识 | app_YOUR_CLIENT_ID |
| -- name | 名称 | 示例客户端 |
| -- scope | 已登记权限，空格分隔 | content.read profile.read |
| -- status | 0 启用，1 停用 | 0 |
| - pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

##### 读取客户端详情

`GET /api/v3/admin/oauth/clients/{clientId}`

管理员读取一个第三方客户端及其分页回调地址，需要网站第一方 Bearer accessToken 和 settings.write。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，网站第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| clientId | 路径参数，客户端标识 | app_YOUR_CLIENT_ID |
| p | 回调列表页码，默认 1 | 1 |
| size | 回调每页条数，默认 20，最大 50 | 20 |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/oauth/clients/app_YOUR_CLIENT_ID?p=1&size=20' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 客户端详情 | `{...}` |
| - clientId | 客户端标识 | app_YOUR_CLIENT_ID |
| - name | 名称 | 示例客户端 |
| - scope | 已登记权限，空格分隔 | content.read profile.read |
| - status | 0 启用，1 停用 | 0 |
| - redirects | 回调分页结果 | `{...}` |
| -- list | 回调列表 | `[]` |
| --- uri | 完整回调地址 | https://app.example/callback |
| --- status | 0 启用，1 停用 | 0 |
| -- pagination | 分页信息，含 p、size、total、pageCount | `{...}` |

> 不提供网站内置客户端的管理详情。目标不存在或不属于可管理范围时返回 HTTP 404。

##### 登记第三方客户端

`POST /api/v3/admin/oauth/clients`

管理员登记已批准的第三方客户端，需要网站第一方 Bearer accessToken、settings.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，网站第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次登记的幂等键 | oauth-client-001 |
| name | 客户端名称，1–128 个 UTF-16 单位，保存时去除首尾空白 | 示例客户端 |
| scope | 已实现的权限范围，空格分隔，最多 255 字符 | content.read profile.read |
| redirectUris | 1–20 个完整回调地址，每个最多 2048 字符，不允许重复 | `["https://app.example/callback"]` |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/api/v3/admin/oauth/clients' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: oauth-client-001' \
  --header 'Content-Type: application/json' \
  --data '{"name":"示例客户端","scope":"content.read profile.read","redirectUris":["https://app.example/callback"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 登记结果 | `{...}` |
| - clientId | 服务端分配的客户端标识 | app_YOUR_CLIENT_ID |
| - name | 登记名称 | 示例客户端 |
| - scope | 规范化后的权限范围 | content.read profile.read |
| - status | 初始为启用 | 0 |
| - redirectUris | 已登记的完整回调地址 | `["https://app.example/callback"]` |

> 回调支持 HTTPS；开发环境允许 HTTP 回环地址；原生客户端可登记专用的反向域名 scheme。回调必须精确匹配登记值，禁止用户凭据、片段和预置 OAuth 响应参数。无效字段或回调返回 HTTP 422。
>
> 普通用户或第三方应用令牌不能管理客户端。相同幂等键和请求恢复原登记结果，不重复创建；同键更换内容返回 HTTP 409。响应中断后请使用原键和原请求重试。

##### 修改第三方客户端

`PUT /api/v3/admin/oauth/clients/{clientId}`

完整替换登记名称、权限和回调地址，需要网站第一方管理员 Bearer accessToken、settings.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，网站第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次修改的幂等键 | oauth-update-001 |
| clientId | 路径参数，第三方客户端标识 | app_YOUR_CLIENT_ID |
| name | 必填，名称1–128个UTF-16单位，去除首尾空白 | 示例客户端 |
| scope | 必填，已实现权限，空格分隔，最多255字符 | content.read profile.read |
| redirectUris | 必填，1–20个完整回调，每个最多2048字符，禁止重复 | `["https://app.example/callback"]` |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/api/v3/admin/oauth/clients/app_YOUR_CLIENT_ID' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: oauth-update-001' \
  --header 'Content-Type: application/json' \
  --data '{"name":"示例客户端","scope":"content.read profile.read","redirectUris":["https://app.example/callback"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0表示成功 | 0 |
| data | 修改结果 | `{...}` |
| - clientId | 客户端标识 | app_YOUR_CLIENT_ID |
| - name | 规范化后的名称 | 示例客户端 |
| - scope | 规范化后的权限范围 | content.read profile.read |
| - status | 保留当前状态，0启用、1停用 | 0 |
| - redirectUris | 完整回调地址集合 | `["https://app.example/callback"]` |

> 回调格式与登记接口一致。权限集合或回调地址集合改变后，该应用全部已有令牌、旧授权码和待确认授权失效，用户必须重新授权；仅名称修改、回调顺序或权限顺序变化不撤销授权。已停用客户端修改后仍停用；网站内置客户端不可修改。
>
> 同键同请求恢复原结果，不覆盖后续修改；同键更换内容返回409。无效字段或回调返回422，目标不存在或不可管理返回404。

##### 停用第三方客户端

`DELETE /api/v3/admin/oauth/clients/{clientId}`

管理员停用已登记第三方客户端并撤销其已有令牌，需要网站第一方 Bearer accessToken、settings.write 和 Idempotency-Key。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | 请求头，网站第一方 Bearer accessToken | Bearer YOUR_ACCESS_TOKEN |
| Idempotency-Key | 请求头，本次停用的幂等键 | oauth-disable-001 |
| clientId | 路径参数，第三方客户端标识 | app_YOUR_CLIENT_ID |

请求示例：

```bash
curl --request DELETE 'https://fishpi.cn/api/v3/admin/oauth/clients/app_YOUR_CLIENT_ID' \
  --header 'Authorization: Bearer YOUR_ACCESS_TOKEN' \
  --header 'Idempotency-Key: oauth-disable-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 表示成功 | 0 |
| data | 停用结果 | `{...}` |
| - clientId | 客户端标识 | app_YOUR_CLIENT_ID |
| - status | 1 表示停用 | 1 |

> 无需请求体，或提交 application/json 空对象 `{}`；请求体最多1024字节。超限返回413，额外字段返回422。客户端登记资料和回调保留，已有令牌失效，不能继续授权或换码；网站内置客户端不可停用。目标不存在或不可管理时返回404。
>
> 同键同目标恢复原结果，不重复停用；同键更换目标返回409。已停用目标使用新键仍返回成功。原键不会覆盖后续状态，如需再次执行新的停用操作请使用新键。未提供重新启用接口。

#### V3 后台任务与兼容说明

##### 提交 IP 操作、安全开关与索引维护

`POST /api/v3/admin/ips`

`POST /api/v3/admin/security/switches`

`POST /api/v3/admin/articles/{articleId}/reindex`

这些操作返回任务受理结果，客户端应继续查询任务状态，不应把 `accepted=true` 显示为操作完成。使用 V3 Bearer 凭据及原接口所需管理权限。

两条重建索引接口均无需请求体；单篇重建直接从路径读取 `articleId`。下表中的 JSON 字段只适用于 IP 操作和安全开关。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | V3 Bearer 凭据 | `Bearer <access_token>` |
| Idempotency-Key | 请求头；必填，本次操作的幂等键 | `admin-operation-001` |
| action | IP 操作：`ban` 或 `unban` | `ban` |
| ipList | IP 操作：IPv4/IPv6 地址数组，最多 500 项，不接受主机名、网段或区域标识；重复地址合并 | `["192.0.2.1"]` |
| threshold | 开关操作：正整数 | `100` |
| firewallEnabled | 开关操作：布尔值，必须提供 | `true` |
| verificationEnabled | 开关操作：布尔值，必须提供 | `true` |
| firstVisitCaptchaEnabled | 开关操作：布尔值，必须提供 | `true` |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/admin/articles/1234567890123/reindex' \
  -H 'Authorization: Bearer <access_token>' \
  -H 'Idempotency-Key: article-index-001'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 受理结果 | |
| - accepted | 已受理，不表示外部操作完成 | `true` |
| - taskId | 任务编号 | `1234567890123` |
| - statusUrl | 查询地址 | `/api/v3/admin/tasks/1234567890123` |
| - triggeredAt | 受理时间，毫秒 | `1794700000000` |
| - replayed | 是否复用了同一幂等键的受理记录 | `false` |

> IP 与开关客户端须改为读取任务结果；不再以原同步响应中的计数或开关值判断执行完成。相同幂等键返回同一任务；搜索任务明确失败后，原键重试可重新调度。`PARTIAL`、`UNKNOWN` 必须先核实结果，不能直接自动重发。历史版本回执若没有任务编号，返回 `status=LEGACY_UNVERIFIED`，需人工确认原操作结果。

##### 重建全站文章搜索索引

`POST /api/v3/admin/articles/reindex`

使用第一方 Bearer，需要 `settings.write` 和原索引管理权限。发送以下两个请求头即可，成功返回上文的后台任务受理结果。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Authorization | V3 Bearer 凭据 | `Bearer <access_token>` |
| Idempotency-Key | 请求头；必填，重试同一次索引重建时沿用原键 | `all-articles-index-001` |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/v3/admin/articles/reindex' \
  -H 'Authorization: Bearer <access_token>' \
  -H 'Idempotency-Key: all-articles-index-001'
```

##### 查询后台任务

`GET /api/v3/admin/tasks/{taskId}`

读取任务执行状态及逐项结果。需要 V3 Bearer 凭据和对应操作的管理权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| taskId | 任务编号 | `1234567890123` |
| Authorization | V3 Bearer 凭据 | `Bearer <access_token>` |

请求示例：

```bash
curl 'https://fishpi.cn/api/v3/admin/tasks/1234567890123' \
  -H 'Authorization: Bearer <access_token>'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data | 任务详情 | |
| - taskId | 任务编号 | `1234567890123` |
| - kind | `IP`、`SWITCHES`、`REINDEX_ONE`、`REINDEX_ALL` | `IP` |
| - status | `QUEUED`、`RUNNING`、`SUCCEEDED`、`FAILED`、`PARTIAL`、`UNKNOWN` | `PARTIAL` |
| - createdAt | 受理时间，毫秒 | `1794700000000` |
| - updatedAt | 最近进度时间，毫秒 | `1794700001000` |
| - result | 执行结果 | |
| -- processedCount | 已确认处理的 IP/文章数量 | `1` |
| -- items | IP 任务逐项结果 | |
| --- ip | 规范化后的地址 | `192.0.2.1` |
| --- status | 该项状态；未确认完成的项不能当成成功 | `SUCCEEDED` |
| -- switches | 已完成的开关设置，只有开关任务返回 | {} |
| -- skipped | 单篇索引因文章类型无需索引时返回 | `true` |
| -- error | 任务失败代码 | `operation_failed` |

> `UNKNOWN` 表示完成情况暂不能确认，需人工核实后处理；它不是失败或成功的同义词。

##### 职业配置输入、图片字段和鱼游查询

- `POST /api/v3/admin/professions/*` 使用严格 JSON 对象，请求体上限 16 MiB；字符串、整数、布尔值、数组不进行类型转换。拒绝非法 JSON、重复键和非法编码。配置文本 `configJson` 也须是合法 JSON 对象字符串。
- `GET /api/v3/admin/images` 每项返回 `oId`、`type`、`userName`、`time`、`path`、`public`、`reviewed` 和 `reviewStatus`。列表状态为 `PENDING`、`IN_PROGRESS` 或 `UNKNOWN`。
- 图片审核响应保留 `oId`、`decision`、`reviewed`。新增 `status`，`SUCCEEDED` 时 `reviewed=1`，`UNKNOWN` 时 `reviewed=0`，表示云端结果待核对。客户端应保持原请求记录。
- 鱼游导入、VIP 新增、勋章创建、编辑及发放采用完整有效请求字段判断幂等冲突。历史回执只有在新增字段为空或默认值、能够确认是原请求重试时才返回原结果，并带 `legacyReceipt=true`、`replayed=true`；历史回执缺少关键输入且本次带有实际新内容时返回 HTTP 409、`legacy_receipt_unverifiable`，请核对原操作后使用新的幂等键，不会自动重做。旧操作只有占位回执时返回 HTTP 409、`operation_outcome_unknown`，保留原键并核对现有业务记录。
- `GET /api/v3/admin/fish-games` 的 `keyword` 匹配鱼游名称和描述，不提供标签匹配。
- `POST /api/v3/admin/articles/{articleId}/stick` 为管理员永久置顶，与旧后台一致；取消置顶仍使用 `cancel-stick`。

#### 聊天气泡管理

- `GET /api/v3/admin/appearance/bubbles?p=1&size=20` 需要第一方管理员身份、后台菜单权限和 `profile.read`，返回标准分页。列表元素为 `{id,revision,publishedRevision,active,hasDraftChanges,draft}`。
- `PUT /api/v3/admin/appearance/bubbles/{id}` 需要相同的管理员权限、`settings.write` 及 `Idempotency-Key`。请求为 `{action,revision,draft?}`，动作包括 `save`、`publish`、`unpublish`。新建用 0，保存需给完整 `draft`。其余动作仅带当前 `revision`。发布增加 `publishedRevision`，保存只改草稿。获取方式发布后固定，可复制为新气泡。成功回执结构与列表元素相同。
- 草稿含 `name,access,price7,price30,style`。获取方式为 `free`、`vip`、`points`。免费和 VIP 的两项价格均为 0。积分气泡的 7 天价格为正整数，30 天价格为 0 时该时长不可购买，服务端返回 409 `duration_unavailable`。样式可选 `shape`（`memo-v1`、`lotus-v1`、`cat-v1` 或 `fish-v1`），没有该字段时保持原圆角。现有 `image` 可用作异形气泡的装饰贴纸，仍仅接受指定 RhyPic HTTPS 地址和栅格格式，样式不接受 CSS 或脚本。

#### 下载目录管理

管理端使用第一方管理员凭据：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/v3/admin/client-downloads?p=1&size=20` | `profile.read`，标准分页，包含原链接和 `revision` |
| PUT | `/api/v3/admin/client-downloads/{id}` | `settings.write` 与 `Idempotency-Key`，提交 `{revision,client}`，新建时 `revision=0` |

`client` 是完整配置，含 `name,icon,group,status,authors,links,recommended,sortOrder`；`authors` 最多 4 项（`name,userName`），`links` 最多 5 项（`label,href`）。下载接受 HTTPS 或站内 `/article/{id}`。上架时至少一个链接，只有上架状态可以推荐。下架后管理侧保留原链接，便于重新上架。保存成功返回 `{clientId,revision}`，旧修订返回 409。

#### 复读机内容管理

##### 读取后台添加的复读记录

`GET /api/v3/admin/repeater/items`

需要第一方管理员凭据与 `profile.read`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 页码 | 1 |
| size | 每页条数 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.list | 当前页记录 | [] |
| - id | 复读记录 ID | 字符串 |
| - type | 分类，可为 joke、kfc 或 fish | joke |
| - createdTime | 创建时间，Unix 毫秒时间戳 | 整数 |
| - content | 纯文本正文 | 示例正文 |
| - status | 记录状态编号 | 整数 |
| data.pagination | 分页信息 | {} |
| - p | 页码 | 1 |
| - size | 每页条数 | 20 |
| - total | 总条数 | 1 |
| - pageCount | 总页数 | 1 |

##### 添加复读记录

`POST /api/v3/admin/repeater/items`

需要第一方管理员凭据与 `settings.write`。正文采用与投稿相同的规范化和审核；有效内容可参与公开排行及随机读取，后台添加不触发投稿职业奖励。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Idempotency-Key | 必填。结果不明时沿用原键和原请求体 | operation-example-001 |
| type | 必填。分类，可为 joke、kfc 或 fish | joke |
| content | 必填。纯文本正文 | 示例正文 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 复读记录 ID | 字符串 |
| data.type | 分类，可为 joke、kfc 或 fish | joke |
| data.createdTime | 创建时间，Unix 毫秒时间戳 | 整数 |
| data.repeaterId | 复读记录 ID，与 id 相同 | 字符串 |

#### 后台修仙经济报表

`GET /api/v3/admin/cultivation/economy`

第一方管理端凭据，需 `profile.read` 和后台管理员权限。日期按北京时间计算。返回区间内的实际入账收支，以及读取时已保存角色的大圆满未开关人数。历史日期仅筛选收支。

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| from | 可选，开始日期 YYYY-MM-DD；默认区间共七天 | 2026-11-22 |
| to | 可选，结束日期 YYYY-MM-DD，含该日；默认今天，不能取未来日期，区间最多 31 天 | 2026-11-28 |
| realm | 可选，境界编号 0～8；省略取所有境界 | 1 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.from | 查询起始日 | 2026-11-22 |
| data.to | 查询结束日 | 2026-11-28 |
| data.realm | 查询境界，所有境界时为 null | 1 |
| data.trackingSince | 开始记录收支的 Unix 毫秒时间；仅此后的入账有统计 | 1800000000000 |
| data.asOf | 当前快照的 Unix 毫秒时间 | 1800000009999 |
| data.flows | 按入账日、材料境阶、来源、收支方向汇总。数量均为正数或零。catalysts 依次为普通、精制、珍稀、极品药引。reagents 按 dew、grit、marrow 汇总副材的实际收支，修行境和巡猎地图不同时，副材计入实际地图；丹方来源带丹名 ID，例如 refine:entry。聚灵阵升级的灵石支出使用 formation-upgrade | `[{"date":"2026-11-28","realm":1,"source":"refine:entry","direction":"expense","stones":1600,"herb":16,"beast":8,"reagents":{"dew":0,"grit":0,"marrow":0},"legacyMain":0,"catalysts":[1,0,0,0]}]` |
| data.gates | 按境界统计已修满且未开关的角色。分别列出已持引境丹、可以开炉和缺灵植、兽材、药引、灵石的人数；同一人可能缺多种材料 | `[{"realm":1,"waiting":2,"hasPill":0,"canRefine":1,"shortHerb":1,"shortBeast":0,"shortCatalyst":0,"shortStones":1}]` |

#### 后台修仙抽奖积分

`GET /api/v3/admin/cultivation/draws`

仅限第一方管理端，需管理员身份及 `profile.read`。只读查询已扣社区积分的抽奖。实扣积分、抽数、不同玩家数和已确认中奖数按全部筛选结果汇总。查询原回执不会增加金额或次数。

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| from | 可选，北京时间起始日 YYYY-MM-DD，与 to 一起传。省略两者查询累计 | 2026-12-01 |
| to | 可选，北京时间结束日，含当日。区间最多 31 天，不能晚于今天 | 2026-12-01 |
| player | 可选，玩家 ID 或完整用户名 | example-player |
| target | 可选，定向奖品 ID，可从 targets 获取 | bottle |
| result | 可选，won 已抽中，missed 未抽中，unknown 历史结果未知 | won |
| view | 可选，detail 逐笔明细（默认），player 按玩家汇总 | detail |
| page | 可选，从 1 开始的页码，默认 1 | 1 |
| pageSize | 可选，每页数量，默认 20，最多 100 | 20 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.view | 当前视图 | detail |
| data.asOf | 本次读取的 Unix 毫秒时间 | 1800000000000 |
| data.targets | 可用于筛选的奖品目录 | `[{"id":"bottle","name":"凝霞丹瓶"}]` |
| data.summary | 同条件的实扣积分、付费抽数、参与人数、已确认中奖数 | `{"spentPoints":512,"drawCount":2,"playerCount":1,"winCount":1}` |
| data.pagination | 页码、每页数量、结果条数和总页数 | `{"page":1,"pageSize":20,"total":2,"pageCount":1}` |
| data.items | 明细按时间倒序，含流水号 transferId、时间 at（毫秒）、玩家 userId/userName、定向奖品 target/targetName、结果 result 和实扣 spentPoints。缺失的名称或目标可为空。汇总按实扣降序，返回 userId、userName、drawCount、winCount、unknownCount 和 spentPoints | 数组 |

已确认中奖时，实际获得的奖品就是本笔的定向目标。历史扣款缺少能唯一对应的结果时标为 unknown，仍计入支出与抽数。

#### 后台宠物管理


`GET /api/v3/admin/pets?q=&p=1&size=20` 需要第一方管理员与 `profile.read`。查询当前宠物，支持按宠物 ID、主人 UID、宠物昵称、主人用户名或昵称筛选，返回分页及公开识别字段。

`PUT /api/v3/admin/pets/{petId}/moderate-name` 需要第一方管理员、`settings.write` 及 `Idempotency-Key`。提交 `{expectedName}`，服务端将该昵称改成「违规昵称」加宠物 ID 末六位，并记录审计。当前名字与请求不一致时返回 409（`pet_name_changed`）。已替换为系统名的记录返回同一处理结果，不重复写审计。回执为 `{petId,moderatedName}`。

#### 宠物咖啡管理

##### 读取咖啡配置

`GET /api/v3/admin/pets/coffee`

需要第一方管理员凭据与 `profile.read`。

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.product | 商品类别，固定为 coffee | coffee |
| data.enabled | 当前是否上架 | true |
| data.price | 积分价格 | 64 |
| data.version | 报价版本 | 1 |

##### 保存咖啡配置

`PUT /api/v3/admin/pets/coffee`

需要第一方管理员凭据与 `settings.write`。实际更新会递增版本并记录后台审计。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Idempotency-Key | 必填。结果不明时沿用原键和原请求体 | operation-example-001 |
| enabled | 必填。是否上架 | true |
| price | 必填。1 至 100000 的站点积分 | 64 |
| version | 必填。最近读取的报价版本 | 1 |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.product | 商品类别，固定为 coffee | coffee |
| data.enabled | 当前是否上架 | true |
| data.price | 积分价格 | 64 |
| data.version | 报价版本 | 1 |

#### 宠物后台分析

##### 导出脱敏宠物分析

`GET /admin/pet-logs/export`

从旧版后台宠物日志页下载脱敏分析 ZIP，用于查看乱斗对局、匹配、消费及日常操作趋势。需要有效的管理员网页登录会话。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| from | 可选，开始日期，默认取结束日期往前 6 天 | `2026-11-11` |
| to | 可选，结束日期，默认为当前北京时间日期 | `2026-11-17` |

请求示例：

```bash
curl --get 'https://fishpi.cn/admin/pet-logs/export' \
  --cookie '<本地管理员会话 Cookie 文件>' --output pet-analytics.zip \
  --data-urlencode 'from=2026-11-11' --data-urlencode 'to=2026-11-17'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Content-Type | 成功响应类型 | `application/zip` |
| Content-Disposition | 附件文件名 | `pet-analytics-2026-11-11-2026-11-17.zip` |
| body | ZIP 二进制，包含导出说明及脱敏表 | `manifest.json`、`battles.csv`、`match_attempts.csv`、`orders.csv`、`invitations.csv`、`pet_commands.csv`、`pet_risk.csv`、`pet_signals.csv` |

> 日期按北京时间计算，首尾均包含，最多 31 天。未登录返回 HTTP 401，权限不足返回 HTTP 403，日期无效返回 HTTP 400，导出暂不可用返回 HTTP 503。此接口使用文件下载格式，与 V3 JSON 信封独立。操作信号用于人工复核。

#### 后台车行与流水

`GET /api/v3/admin/parking/models` 读取车行目录与配置版本。需要第一方管理员和 `profile.read`。

`PUT /api/v3/admin/parking/models/{model}` 保存指定车型，需第一方管理员、`settings.write` 及 `Idempotency-Key`。请求字段如下。

| Key | 说明 | 示例 |
| --- | --- | --- |
| price | 购车价，1 至 1000000 游园币 | 600 |
| rate | 每小时收益，1 至 10000 游园币 | 24 |
| enabled | 在售标记 | true |
| version | 读取目录时的版本 | 1 |

请求示例：

```bash
curl -X PUT 'https://fishpi.cn/api/v3/admin/parking/models/punch' \
  -H 'Authorization: Bearer <token>' -H 'Idempotency-Key: <key>' \
  -H 'Content-Type: application/json' -d '{"price":600,"rate":24,"enabled":true,"version":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| parkingModel | 更新的车型 | punch |
| version | 保存后的目录版本 | 2 |

`GET /api/v3/admin/parking/ledger` 分页读取停车结算、购车和购买车漆的流水，需第一方管理员和 `profile.read`。可传 `userId` 精确筛选，分页参数为 `p`、`size`。返回 `list` 和 `pagination`；每笔包含 `oId`、`userId`、`operation`、`referenceId`、`coinDelta`、`createdAt`。停车结算关联停车单号，购车关联车型 ID，购买车漆的 `parking-paint` 流水关联 `车型ID/车漆ID`。

#### 近七日停车指标

`GET /api/v3/admin/parking/metrics` 需要第一方管理员和 `profile.read`。返回 `from`、`asOf` 毫秒时间戳，范围为北京时间六天前零点至当前时刻。比率返回整数分子 `hits` 和分母 `samples`，分母为零表示暂无样本。

| 字段 | 统计口径 |
| --- | --- |
| `firstPark` | 新版领取初始车后，首次提交有效停车业务请求的车主中成功的比例。验证、鉴权和限流不计入，同一命令恢复仅算一笔。 |
| `emptySearch` | 有车且当前能出停的玩家，在全部或关注范围每天各自首次读取首页时找不到空位的比例。指定车位及翻页不计入。 |
| `upgrade` | 在窗口内首次购入非初始车型的新版车主，从初次领车至购车的平均毫秒数 `meanMs` 和人数 `samples`。未购车不参与平均，无样本为 null。 |
| `nextDay` | 被贴条车主在次日打开停车场的比例。同一车主同日多张贴条算一次，需完整经过次日。 |
| `repeatPairs` | 窗口内双方各停入对方车位至少两次时，该组合的订单数占全部出停单的比例。包含窗口内迁移前已有订单。 |

除互停订单外，观测从启用本版起累计，不补写历史估算值。

#### 搭子运营管理

以下接口要求管理员身份。两个 GET 使用 `profile.read`，PUT 使用 `settings.write` 和 `Idempotency-Key`。

- `GET /api/v3/admin/partners/report` 返回当前加入人数、用满已购邀请位的人数，以及最近七个北京时间自然日的实际营业收入、有收入的用户人日数、净投放、转手总数和半小时内反向转手次数。净投放为实际营业收入减开位费及每次转手回收的 2 币。同一搭子连续两次转手的买卖双方刚好互换才算一次反向转手。交易观察从本批迁移时的 `policy.sinceAt` 起积累，无样本时不计算比例。
- `GET /api/v3/admin/partners/ledger` 可组合 `userId`、`referenceId`，使用原钱包的带符号金额、交易单号和标准 `p/size` 分页，包含升级前的流水。
- `PUT /api/v3/admin/partners/rate` 提交整数 `baseRate`（1～1000）、`stepRate`（0～100）和当前 `version`。同版本并发修改只有一次成功。未知结果用原键、原请求核对，成功后重新读取报表。

## 旧版及兼容 API

### 接入与鉴权

#### 经典网页使用记录

`POST /api/website/frontend-usage`

经典网页在已登录并实际展示时登记当天使用。使用当前网页的登录 Cookie 和 `csrfToken` 请求头，同源发送，无请求体。成功时返回 `code: 0` 和 `data.date`（北京时间的 `YYYY-MM-DD`）。同一账号在当日多次打开经典网页只计一次。

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.date | 本次成功记录的北京时间自然日（字符串） | 2026-12-02 |

#### 注意事项

* 请求请携带标识客户端的 User-Agent。
* 按需请求，避免频繁轮询。
* 所有WebSocket频道设计时必须有断开自动重连机制

#### 鉴权

本节旧版接口使用 `apiKey`。请按各接口指定的位置传入，避免在日志或分享的链接中保留凭据。

> 注意：凡是 POST 请求，请求体必须是 JSON 格式，例如：`{ "nameOrEmail":"","userPassword":"" }`

##### 获取 apiKey

`POST` `/api/getKey`

用于 API 获取摸鱼派的通用密钥，`Key` 即身份。请将密钥作为不透明字符串保存，不依赖固定长度。修改安全凭据或重置密码后，既有密钥会失效，需重新获取；建议配合 `/api/user` 定期检测是否仍有效。

请求:

| Key          | 说明                               | 示例                             |
| ------------ | ---------------------------------- | -------------------------------- |
| nameOrEmail  | 用户名或邮箱地址                   | username                         |
| userPassword | 密码的 32 位小写 MD5 摘要*             | PASSWORD_MD5 |
| mfaCode      | 两步认证一次性密码（如未设置留空） | VERIFICATION_CODE |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/getKey' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--data-raw '{
 "nameOrEmail":"username",
 "userPassword":"PASSWORD_MD5",
 "mfaCode":"VERIFICATION_CODE"
}'
```

> <sup>*</sup> 注意：这里不支持直接传递明文，必须是密码的 32 位小写 MD5 摘要

响应：

| Key  | 说明                           | 示例                             |
| ---- | ------------------------------ | -------------------------------- |
| Key  | API 通用密钥，用于用户身份识别 | YOUR_API_KEY |
| msg  | 错误信息                       | 密码错误                         |
| code | 0 为请求成功，-1 失败          | -1                               |

##### 查询用户信息

`GET` `/api/user?apiKey=<Key>`

通过指定的 API Key 查询用户信息（可以用来定期验证 API Key 是否有效）

请求:

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/user?apiKey=YOUR_API_KEY'
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key                  | 说明                                                                  | 示例                                              |
| -------------------- | --------------------------------------------------------------------- | ------------------------------------------------- |
| code                 | 为0则密钥有效，为-1则密钥无效                                         | 0                                                 |
| msg                  | 错误信息                                                              | Invalid Api Key.                                  |
| data*                | 对应用户详细信息                                                      | `{ ... }`                                         |
| - oId                | Id                                                                    | 1630512345670                                     |
| - userNo             | 用户序号                                                              | 26                                                |
| - userName           | 用户名                                                                | example_user |
| - userRole           | 用户组                                                                | OP                                                |
| - userNickname       | 昵称                                                                  | 示例用户 |
| - userAvatarURL      | 头像地址                                                              | https://example.com/avatar.png |
| - userCity           | 最近所在城市，根据用户 IP 确定                                        | 深圳                                              |
| - userOnlineFlag     | 是否在线                                                              | true                                              |
| - onlineMinute       | 在线时长，单位分钟                                                    | 85467                                             |
| - userPoint          | 积分                                                                  | 183939                                            |
| - userAppRole        | 角色                                                                  | 0 = 黑客，1 = 画家                                |
| - userGuideStep      | 新人引导步骤：0 已完成，1 上传头像，2 关注标签，3 关注用户，4 Star 项目，-1 未开始 | -1                                                |
| - userIntro          | 签名                                                                  | 示例简介 |
| - userURL            | URL                                                                   | https://example.com/profile |
| - cardBg             | 卡片背景                                                              | https://...                                       |
| - followingUserCount | 关注用户                                                              | 5                                                 |
| - sysMetal           | 徽章列表, JSON**字符串**                                              | `{ ... }`                                         |
| -- list              | 徽章列表数据                                                          | `[ ... ]`                                         |
| --- attr             | 徽章数据，包含徽章图地址`url`, 背景色 `backcolor`, 前景色 `fontcolor` | url=https://...&backcolor=b91c22&fontcolor=ffffff |
| --- name             | 徽章名称                                                              | Operator                                          |
| --- description      | 徽章描述                                                              | 摸鱼派官方开发组成员                              |
| --- data             | 徽章数据                                                              | 无                                                |

> <sup>*</sup> 注意：若密钥无效，无 `data` 项目

##### 重置密码元数据

`GET /api/reset-pwd/meta?code=<code>`

忘记密码短信验证后，用重置码换取用户 Id，供后续 `POST /reset-pwd` 提交新密码使用。

请求：

| Key  | 说明     | 示例   |
| ---- | -------- | ------ |
| code | 重置码   | xxxx   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/reset-pwd/meta?code=xxxx'
```

响应：

| Key          | 说明                             | 示例                  |
| ------------ | -------------------------------- | --------------------- |
| code         | 0 成功，-1 失败                  | 0                     |
| msg          | 错误信息                         | 验证码已过期          |
| data         | 响应数据                         | `{ ... }`             |
| - userId     | 用户 Id                          | 1630000000000         |
| -- code      | 重置码                           | xxxx                  |

##### 提交新密码

`POST /reset-pwd`

使用重置密码元数据返回的用户 ID 和找回密码短信验证码提交新密码，成功后建立登录状态。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userId | 元数据返回的用户 ID | 1630000000000 |
| code | 当前手机号收到的找回密码验证码，6位数字 | VERIFICATION_CODE |
| userPassword | 新密码的 MD5 | PASSWORD_MD5 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/reset-pwd' \
  --header 'Content-Type: application/json' \
  --cookie-jar cookies.txt \
  --data '{"userId":"1630000000000","code":"VERIFICATION_CODE","userPassword":"PASSWORD_MD5"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 成功，-1 失败 | 0 |
| msg | 失败原因 | 验证码无效或已失效 |

> 验证码须属于该用户的当前手机号及找回密码用途，并在有效期内；仅成功后失效，不能重复使用。如收到HTTP 302，请按Location完成页面交互，再向原接口重新提交请求。成功请求字段及登录行为保持，已有 v3 访问令牌、刷新令牌及尚未完成的授权需要重新获取。

##### 注册用户

以下关于注册用户接口的内容我以提供注册思路为导向进行编写，方便大家对接。

**第一步** 获取一个图形验证码，要求用户识别并填写，带入到第二步的请求中

获取图形验证码可访问 `GET /captcha`

**第二步** 向摸鱼派请求获取短信验证码

`POST /register`

请求:

| Key        | 说明                                                                                                                                             | 示例        |
| ---------- | ------------------------------------------------------------------------------------------------------------------------------------------------ | ----------- |
| userName   | 用户名                                                                                                                                           | example_user |
| userPhone  | 手机号                                                                                                                                           | PHONE_NUMBER |
| invitecode | 邀请码（选填，无则留空，必须提供让用户填写邀请人的输入框，如果用户留空，可以将作者作为邀请人，但如果用户主动填写了邀请人，则必须按用户输入请求） | INVITE_CODE |
| captcha    | 第一步的验证码（大小写不敏感）                                                                                                                   | abcd        |

> 邀请码为当前手机号预留一天；同手机号可重发，其他手机号在有效预留期间申请将返回原JSON错误格式。正常字段及成功响应保持。如收到HTTP 302，请按Location完成页面交互后返回原入口重试；不要自动反复发送短信。

**第三步** 验证短信验证码是否正确

`GET /verify?code=<code>`

请求：

| Key  | 说明       | 示例   |
| ---- | ---------- | ------ |
| code | 短信验证码 | VERIFICATION_CODE |

返回结果后请验证返回 JSON 中 code 的值是否为 0，如为 0 则验证码正确，**并记录下返回的userId**。

**第四步** 设定密码和邮箱

`POST /register2?r=<r>`

**请注意！请将密码在本地MD5加密后再放到 userPassword 中！不接受明文密码！**

| Key          | 说明                                   | 示例                             |
| ------------ | -------------------------------------- | -------------------------------- |
| userAppRole  | 角色（0为黑客，1为画家）               | 0                                |
| userPassword | 密码的 32 位小写 MD5 摘要 *                | PASSWORD_MD5 |
| userId       | 请填写第三步返回的userId               | 1652062402334                    |
| code         | 必填，第三步验证的6位注册短信验证码；须仍在有效期内 | VERIFICATION_CODE |
| r            | 邀请人的用户名（选填，无邀请人则留空） | csfwff                           |

code 返回 0 则注册成功！

> 旧客户端第四步必须新增 code 字段。如收到HTTP 302，请按Location完成页面交互，再向原接口重新提交请求。验证码须绑定该用户的当前手机号和注册用途，成功后一次消费。正常角色、奖励、成功字段及成功后登录保持；错误、过期或其他用途的验证码不能激活账号，失败不消费有效验证码。

#### OAuth 用户资源

##### OAuth 授权范围

`GET /openid/login`

第三方登录时可通过 `fishpi.scope` 请求用户资源权限。用户授权后，`POST /openid/verify` 成功响应会追加 `access_token` 和 `refresh_token`。

请求：

| Key          | 说明                         | 示例                         |
| ------------ | ---------------------------- | ---------------------------- |
| fishpi.scope | 授权范围，空格或逗号分隔     | profile.read profile.detail.read membership.read |

> 可用范围：`profile.read` 基础信息，`profile.detail.read` 详细资料，`points.read` 积分信息，`articles.read` 发帖信息，`membership.read` VIP 信息。

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/openid/login?openid.ns=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0&openid.mode=checkid_setup&openid.return_to=https%3A%2F%2Fexample.com%2Fcallback&openid.realm=https%3A%2F%2Fexample.com&openid.claimed_id=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.identity=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&fishpi.scope=profile.read%20profile.detail.read%20membership.read'
```

响应：

| Key          | 说明                         | 示例                         |
| ------------ | ---------------------------- | ---------------------------- |
| scope        | 用户最终授权范围             | profile.read profile.detail.read membership.read |
| token_type   | 令牌类型                     | Bearer                       |
| access_token | OAuth 用户资源访问令牌       | xxx                          |
| expires_in   | 有效期，单位秒               | 604800                       |
| refresh_token | OAuth 续签令牌              | xxx                          |
| refresh_expires_in | 续签令牌空闲有效期，单位秒 | 31104000                     |

> `profile.read` 为基础权限；站点请求的权限为必选，用户可额外勾选更多权限。

##### 续签 OAuth 访问令牌

`POST /openid/token`

使用 `refresh_token` 续签 OAuth 访问令牌。不接受 `apiKey`。

请求：
| Key           | 说明                         | 示例          |
| ------------- | ---------------------------- | ------------- |
| grant_type    | 固定为 `refresh_token`        | refresh_token |
| refresh_token | OAuth 续签令牌                | xxx           |

请求示例：
```bash
curl --location --request POST 'https://fishpi.cn/openid/token' \
--header 'Content-Type: application/json' \
--data-raw '{
  "grant_type": "refresh_token",
  "refresh_token": "xxx"
}'
```

响应：
| Key                    | 说明                         | 示例                     |
| ---------------------- | ---------------------------- | ------------------------ |
| code                   | 0 为成功，-1 为失败           | 0                        |
| msg                    | 错误消息                     |                          |
| data                   | 响应数据                     |                          |
| - token_type           | 令牌类型                     | Bearer                   |
| - access_token         | OAuth 用户资源访问令牌       | xxx                      |
| - expires_in           | 访问令牌有效期，单位秒       | 604800                   |
| - refresh_token        | 新 OAuth 续签令牌            | xxx                      |
| - refresh_expires_in   | 续签令牌空闲有效期，单位秒   | 31104000                 |
| - scope                | 用户最终授权范围             | profile.read profile.detail.read membership.read |

> 每次续签都会返回新的 `refresh_token`，旧 `refresh_token` 会立即失效；续签令牌最长不超过首次授权后 720 天；请不要把 `refresh_token` 暴露到前端页面或日志中。

##### 查询 OAuth 用户信息

`GET /openid/user/profile`

查询当前 OAuth 授权用户的基础信息。需要 `profile.read` 权限。

请求：

| Key           | 说明             | 示例         |
| ------------- | ---------------- | ------------ |
| Authorization | Bearer 访问令牌  | Bearer xxx   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/openid/user/profile' \
--header 'Authorization: Bearer xxx'
```

响应：

| Key              | 说明                 | 示例                          |
| ---------------- | -------------------- | ----------------------------- |
| code             | 0 为成功，-1 为失败  | 0                             |
| msg              | 错误消息             |                               |
| data             | 响应数据             |                               |
| - userId         | 用户 oId             | 1659430635383                 |
| - userName       | 用户名               | example_user |
| - userNickname   | 昵称                 | 示例用户 |
| - userAvatarURL  | 头像                 | https://example.com/avatar.png |

##### 查询 OAuth 用户详细信息

`GET /openid/user/detail`

查询当前 OAuth 授权用户的详细资料。需要 `profile.detail.read` 权限。

请求：

| Key           | 说明             | 示例         |
| ------------- | ---------------- | ------------ |
| Authorization | Bearer 访问令牌  | Bearer xxx   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/openid/user/detail' \
--header 'Authorization: Bearer xxx'
```

响应：

| Key                    | 说明                 | 示例                         |
| ---------------------- | -------------------- | ---------------------------- |
| code                   | 0 为成功，-1 为失败  | 0                            |
| msg                    | 错误消息             |                              |
| data                   | 响应数据             |                              |
| - userName             | 用户名               | example_user |
| - userOnlineFlag       | 是否在线             | true                         |
| - onlineMinute         | 在线分钟数           | 1000                         |
| - userURL              | 个人链接             | https://example.com/profile |
| - userNickname         | 昵称                 | 示例用户 |
| - userCity             | 公开城市             | 北京                         |
| - userAvatarURL        | 头像                 | https://example.com/avatar.png |
| - userPoint            | 当前积分             | 183939                       |
| - userIntro            | 简介                 | 示例简介 |
| - oId                  | 用户 oId             | 1659430635383                |
| - userNo               | 用户编号             | 1                            |
| - userAppRole          | 站内身份             | 0                            |
| - sysMetal             | 展示勋章             | {"list":[]}                  |
| - followerCount        | 粉丝数               | 10                           |
| - followingUserCount   | 关注数               | 5                            |
| - userRole             | 角色名               | 普通用户                     |
| - cardBg               | 卡片背景             |                              |

> 本接口不接受 `apiKey`，只返回当前 Bearer token 所属用户；不会返回邮箱、手机号、QQ、登录 IP、密码、2FA 密钥、token/key 或完整用户对象。`userCity` 仅在用户公开地理位置时返回。

##### 查询 OAuth 用户 VIP 信息

`GET /openid/user/membership`

查询当前 OAuth 授权用户的 VIP 状态。需要 `membership.read` 权限。

请求：

| Key           | 说明             | 示例         |
| ------------- | ---------------- | ------------ |
| Authorization | Bearer 访问令牌  | Bearer xxx   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/openid/user/membership' \
--header 'Authorization: Bearer xxx'
```

响应：

| Key          | 说明                 | 示例          |
| ------------ | -------------------- | ------------- |
| code         | 0 为成功，-1 为失败  | 0             |
| msg          | 错误消息             |               |
| data         | 响应数据             |               |
| - active     | VIP 是否有效         | true          |
| - state      | 会员状态             | 1             |
| - lvCode     | VIP 等级编码         | VIP1          |
| - expiresAt  | 到期时间，毫秒；0 为永久 | 1760000000000 |
| - configJson | 用户 VIP 配置        | {}            |

> 本接口不接受 `apiKey`，只返回当前 Bearer token 所属用户；非 VIP 或已过期时返回 `active=false`、`state=0`、`lvCode=""`、`expiresAt=0`、`configJson=""`。不会返回价格、支付、退款或后台维护记录。

##### 查询 OAuth 用户积分记录

`GET /openid/user/points`

分页查询当前 OAuth 授权用户的积分余额和积分记录。需要 `points.read` 权限。

请求：

| Key           | 说明                         | 示例       |
| ------------- | ---------------------------- | ---------- |
| Authorization | Bearer 访问令牌              | Bearer xxx |
| p             | 页码，默认 1                 | 1          |
| size          | 每页数量，默认 20，最大 200  | 20         |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/openid/user/points?p=1&size=20' \
--header 'Authorization: Bearer xxx'
```

响应：

| Key                              | 说明                 | 示例          |
| -------------------------------- | -------------------- | ------------- |
| code                             | 0 为成功，-1 为失败  | 0             |
| msg                              | 错误消息             |               |
| data                             | 响应数据             |               |
| - userId                         | 用户 oId             | 1659430635383 |
| - userPoint                      | 当前积分             | 183939        |
| - records                        | 积分记录列表         |               |
| -- oId                           | 记录 oId             | 1760000000000 |
| -- fromId                        | 支出用户 oId         | 1659430635383 |
| -- toId                          | 收入用户 oId         | sys           |
| -- sum                           | 积分数量             | 20            |
| -- type                          | 记录类型             | 8             |
| -- time                          | 记录时间             | 1760000000000 |
| -- dataId                        | 关联数据             | 1760000000000 |
| -- memo                          | 备注                 | hello         |
| -- sourceAppName                 | 来源应用名称         | 小冰游戏      |
| -- sourceScene                   | 来源场景             | point_issue   |
| -- operation                     | 收支方向             | +             |
| -- balance                       | 操作后余额           | 183939        |
| -- displayType                   | 类型名称             | 活动收益      |
| -- description                   | 记录描述             | 签到奖励      |
| - pagination                     | 分页信息             |               |
| -- paginationCurrentPageNum      | 当前页               | 1             |
| -- paginationPageSize            | 每页数量             | 20            |
| -- paginationRecordCount         | 总记录数             | 100           |
| -- paginationPageCount           | 总页数               | 5             |
| -- paginationPageNums            | 页码列表             | [1,2,3,4,5]   |

##### 查询 OAuth 用户发帖记录

`GET /openid/user/articles`

分页查询当前 OAuth 授权用户的公开发帖记录。需要 `articles.read` 权限。

请求：

| Key           | 说明                         | 示例       |
| ------------- | ---------------------------- | ---------- |
| Authorization | Bearer 访问令牌              | Bearer xxx |
| p             | 页码，默认 1                 | 1          |
| size          | 每页数量，默认 20，最大 100  | 20         |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/openid/user/articles?p=1&size=20' \
--header 'Authorization: Bearer xxx'
```

响应：

| Key                              | 说明                 | 示例          |
| -------------------------------- | -------------------- | ------------- |
| code                             | 0 为成功，-1 为失败  | 0             |
| msg                              | 错误消息             |               |
| data                             | 响应数据             |               |
| - userId                         | 用户 oId             | 1659430635383 |
| - articles                       | 发帖记录列表         |               |
| -- oId                           | 帖子 oId             | 1760000000000 |
| -- articleTitle                  | 标题                 | 示例文章 |
| -- articlePermalink              | 链接                 | /article/1760000000000 |
| -- articleTags                   | 标签                 | 摸鱼,生活     |
| -- articleCreateTime             | 创建时间             | 1760000000000 |
| -- articleUpdateTime             | 更新时间             | 1760000000000 |
| -- articleCommentCount           | 回帖数               | 3             |
| -- articleViewCount              | 浏览数               | 100           |
| -- articleType                   | 帖子类型             | 0             |
| -- articlePerfect                | 是否优选             | 0             |
| - pagination                     | 分页信息             |               |
| -- paginationCurrentPageNum      | 当前页               | 1             |
| -- paginationPageSize            | 每页数量             | 20            |
| -- paginationRecordCount         | 总记录数             | 100           |
| -- paginationPageCount           | 总页数               | 5             |
| -- paginationPageNums            | 页码列表             | [1,2,3,4,5]   |

> 发帖记录只返回公开、非匿名、未删除发帖，不包含正文、草稿、IP、UA。

#### 通用

##### 通过API累计用户的在线时间

`wss://fishpi.cn/user-channel?apiKey=<Key>`

客户端开发者请注意，如果想让用户在使用客户端时也能累计在线时间，请将客户端在后台长期连接到此Websocket。此Websocket不会给你发送任何消息，你也不用给他发送任何消息，只需要挂着这个连接就可以了。

此Websocket在 `首次连接`时开始累计在线时间，直到 `最后一个该用户的user-channel会话断开`才会结算。期间如果你获取在线时间是不会动态变化的，你可以在客户端的前端做一个60秒的循环，每60秒把在线时间+1，这样在用户观感上在线时间就是动态的了。

注意：为确保计算准确，必须**有**断开自动重连机制，但请**不要**发送心跳包，Websocket会每15分钟断开一次。

##### 查询成员信息

`GET` `/user/<username>?apiKey=<Key>`

查询某个成员的信息

请求:

| Key      | 说明      | 示例                             |
| -------- | --------- | -------------------------------- |
| username | 用户名    | example_user |
| apiKey   | 通用密钥* | YOUR_API_KEY |

> <sup>*</sup> 选填，填写后 `canFollow` 返回值可以显示是否已经关注该用户

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/user/example_user?apiKey=YOUR_API_KEY'\
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key                | 说明                                                                  | 示例                                              |
| ------------------ | --------------------------------------------------------------------- | ------------------------------------------------- |
| oId                | Id                                                                    | 1630512345670                                     |
| userNo             | 用户序号                                                              | 26                                                |
| userName           | 用户名                                                                | example_user |
| userRole           | 用户组                                                                | OP                                                |
| userNickname       | 昵称                                                                  | 示例用户 |
| userAvatarURL      | 头像地址                                                              | https://example.com/avatar.png |
| userCity           | 最近所在城市，根据用户 IP 确定                                        | 深圳                                              |
| userOnlineFlag     | 是否在线                                                              | true                                              |
| onlineMinute       | 在线时长，单位分钟                                                    | 85467                                             |
| userPoint          | 积分                                                                  | 183939                                            |
| canFollow          | 是否可以关注                                                          | no/yes/hide                                       |
| userAppRole        | 角色                                                                  | 0 = 黑客，1 = 画家                                |
| userIntro          | 签名                                                                  | 示例简介 |
| userURL            | URL                                                                   | https://example.com/profile |
| cardBg             | 卡片背景                                                              | https://...                                       |
| followingUserCount | 关注用户                                                              | 5                                                 |
| sysMetal           | 徽章列表, JSON**字符串**                                              | `{ ... }`                                         |
| - list             | 徽章列表数据                                                          | `[ ... ]`                                         |
| -- attr            | 徽章数据，包含徽章图地址`url`, 背景色 `backcolor`, 前景色 `fontcolor` | url=https://...&backcolor=b91c22&fontcolor=ffffff |
| -- name            | 徽章名称                                                              | Operator                                          |
| -- description     | 徽章描述                                                              | 摸鱼派官方开发组成员                              |
| -- data            | 徽章数据                                                              | 无                                                |

##### 用户名联想

`POST /users/names`

通过现有的字符串推断完整的用户名（列表）

请求:

| Key  | 说明           | 示例 |
| ---- | -------------- | ---- |
| name | 不完整的用户名 | ad   |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/users/names' \
--header 'Content-Type: application/json' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--data-raw '{
 "name":"ad"
}'
```

响应：

| Key             | 说明                          | 示例        |
| --------------- | ----------------------------- | ----------- |
| code            | 为0则密钥有效，为-1则密钥无效 | 0           |
| msg             | 错误信息                      |             |
| data            | 用户列表                      | `[ ... ]`   |
| - userAvatarURL | 头像                          | https://example.com/avatar.png |
| - userName      | 用户名                        | example_user |

##### 用户常用表情

`GET /users/emotions?apiKey=<Key>`

获取用户常用表情

请求:

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/users/emotions?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key              | 说明                              | 示例              |
| ---------------- | --------------------------------- | ----------------- |
| code             | 为0则密钥有效，为-1则密钥无效     | 0                 |
| msg              | 错误信息                          |                   |
| data             | 表情列表                          | `[ ... ]`         |
| -`<<`emoji name> | Key 为 emoji 代码，值为对应 emoji | "smile":":smile:" |

##### 获取活跃度

`GET /user/liveness?apiKey=<Key>`

获取用户活跃度

> **警告:warning:️️️️️️️️️️️️️️️️️️**:
> 本接口负载较大，请至少将请求间隔延长至**10 分钟**，如间隔小于 10 分钟，接口将会返回 500！

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/user/liveness?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key      | 说明   | 示例  |
| -------- | ------ | ----- |
| liveness | 活跃度 | 80.20 |

##### 获取签到状态

`GET /user/checkedIn?apiKey=<Key>`

获取用户是否签到

请求:

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/user/checkedIn?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key       | 说明     | 示例 |
| --------- | -------- | ---- |
| checkedIn | 是否签到 | true |

##### 获取签到综合状态

`GET /api/checkin/status?apiKey=<Key>`

一次返回签到状态、活跃度、自动签到门槛与当前连续签到天数。需要 apiKey。

请求：

| Key    | 说明     | 示例         |
| ------ | -------- | ------------ |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/checkin/status?apiKey=YOUR_API_KEY'
```

响应：

| Key          | 说明                                   | 示例     |
| ------------ | -------------------------------------- | -------- |
| code         | 0 成功，-1 失败                        | 0        |
| msg          | 错误信息                               |          |
| data         | 响应数据                               | `{ ... }`|
| - checkedIn  | 今日是否已签到                         | true     |
| - liveness   | 活跃度百分比                           | 12.50    |
| - userId     | 当前用户 ID 字符串                     | `"123"`   |
| - date       | 站点日期，yyyyMMdd                      | 20261215 |
| - points     | 今日活跃分，包含游戏贡献                | 111      |
| - maxPoints  | 每日活跃分上限                          | 888      |
| - gamePoints | 今日游园活跃分                          | 15       |
| - gameLimit  | 游戏共用每日上限                        | 60       |
| - threshold  | 活跃度达标自动签到门槛（百分比）       | 10       |
| - streak     | 当前连续签到天数                       | 12       |

##### 查询用户背包

`GET /api/user/bag?apiKey=<Key>`

获取当前用户的背包数据。需要 apiKey。

请求：

| Key    | 说明     | 示例         |
| ------ | -------- | ------------ |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/user/bag?apiKey=YOUR_API_KEY'
```

响应：

| Key                | 说明                         | 示例      |
| ------------------ | ---------------------------- | --------- |
| code               | 0 成功，-1 失败              | 0         |
| data               | 背包数据                     | `{ ... }` |
| - checkin1day      | 单日免签卡数量               | 0         |
| - checkin2days     | 两日免签卡数量               | 0         |
| - nameCard         | 改名卡数量                   | 0         |
| - patchCheckinCard | 补签卡数量                   | 0         |
| - sysCheckinRemain | 系统自动签到剩余天数         | 0         |

##### 使用道具（API）

`GET /api/bag/1dayCheckin`、`GET /api/bag/2dayCheckin`、`GET /api/bag/patchCheckin`、`POST /api/bag/nameCard`

通过 API 使用背包道具。需要 apiKey。

> 补签卡按平台自然日补一天，今天已签到且补签条件满足时使用；能连接已有连续记录时接回。校验或保存失败保留卡片和补签记录，不额外发放签到积分。

`POST /api/bag/nameCard` 请求：

> 改名与消耗一张改名卡一并保存，校验或保存失败不扣卡。正常成功字段保持；apiKey 支持 query 参数或 JSON body。
>
> 若返回“操作结果暂未确认”或连接中断，请先重新读取资料与背包确认结果；不要更换用户名后直接重试，以免再次消耗卡片。

| Key      | 说明                                     | 示例         |
| -------- | ---------------------------------------- | ------------ |
| apiKey   | 通用密钥                                 | YOUR_API_KEY |
| userName | 新用户名，规则同注册：1-64 位字母数字-   | example_user |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/bag/patchCheckin?apiKey=YOUR_API_KEY'
```

响应：

| Key          | 说明                                 | 示例                       |
| ------------ | ------------------------------------ | -------------------------- |
| code         | 0 成功，-1 失败                      | 0                          |
| msg          | 结果说明                             | 补签卡使用成功！           |
| data         | 使用道具后的最新背包快照             | `{ ... }`                  |

##### 领取昨日活跃奖励

`GET /activity/yesterday-liveness-reward-api?apiKey=<Key>`

领取昨日活跃奖励

请求示例:

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/activity/yesterday-liveness-reward-api?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key | 说明                        | 示例 |
| --- | --------------------------- | ---- |
| sum | 领取到的积分，-1 表示已领取 | 300  |

##### 查询昨日奖励领取状态

`GET /api/activity/is-collected-liveness`

查询昨日活跃奖励是否已被领取

请求示例:

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/api/activity/is-collected-liveness?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key                                | 说明            | 示例 |
| ---------------------------------- | --------------- | ---- |
| isCollectedYesterdayLivenessReward | true 表示已领取 | true |

##### 举报

`POST /report`

举报内容接口
**请注意！** 该接口为复用接口，请确保 `Content-Type` 为 `application/x-www-form-urlencoded` 而非JSON，否则将无法请求成功

请求：

| Key            | 说明         | 示例                                                                                              |
| -------------- | ------------ | ------------------------------------------------------------------------------------------------- |
| apiKey         | 通用密钥     | YOUR_API_KEY |
| reportDataId   | 举报 Id      | 1651126540998                                                                                     |
| reportDataType | 举报数据类型 | 0:文章,1:评论,2:用户,3:聊天消息                                                                   |
| reportType     | 举报类型     | 0:垃圾广告,1: H,2:违规,3:侵权,4:人身攻击,5:冒充他人账号,6:垃圾广告账号,7:违规泄露个人信息,49:其他 |
| reportMemo     | 举报理由     | 该用户涉嫌发送违规内容                                                                            |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/report' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--header 'Content-Type: application/json' \
--data-raw '{
 "apiKey":"YOUR_API_KEY",
 "reportDataId":"1651126540998",
 "reportDataType":3,
 "reportType":49,
 "reportMemo":""，
}'
```

响应：

| Key  | 说明                              | 示例 |
| ---- | --------------------------------- | ---- |
| code | 为 0 则密钥有效，为 -1 则密钥无效 | 0    |
| msg  | 错误消息                          |      |

##### 查询最近注册的20个用户

`GET /api/user/recentReg`

##### 转账

`POST /point/transfer`

请求：

| Key      | 说明     | 示例                             |
| -------- | -------- | -------------------------------- |
| apiKey   | 通用密钥 | YOUR_API_KEY |
| userName | 收款人   | example_user |
| amount   | 转账金额 | 100                              |
| memo     | 转账备注 | hello                            |

##### 关注用户

`POST /follow/user`

请求：

| Key         | 说明          | 示例                             |
| ----------- | ------------- | -------------------------------- |
| apiKey      | 通用密钥      | YOUR_API_KEY |
| followingId | 关注对象的oId | 1659430635383                    |

##### 取关用户

`POST /unfollow/user`

请求：

| Key         | 说明          | 示例                             |
| ----------- | ------------- | -------------------------------- |
| apiKey      | 通用密钥      | YOUR_API_KEY |
| followingId | 关注对象的oId | 1659430635383                    |

##### 修改用户信息

`POST /api/settings/profiles`

请求：

| Key          | 说明                             | 示例                             |
| ------------ | -------------------------------- | -------------------------------- |
| apiKey       | 通用密钥                         | YOUR_API_KEY |
| userNickname | 用户昵称                         | 示例用户 |
| userTags     | 用户标签，多个标签用英文逗号分隔 | 标签1,标签2                      |
| userURL      | 用户URL                          | https://example.com/profile |
| userIntro    | 个性签名                         | 示例简介 |
| mbti         | 用户的MBTI                       | ENFJ-A                           |

##### 修改用户头像

`POST /api/settings/avatar`

请求：

| Key           | 说明        | 示例                                   |
| ------------- | ----------- | -------------------------------------- |
| apiKey        | 通用密钥    | YOUR_API_KEY |
| userAvatarURL | 用户头像URL | https://example.com/avatar.png |

##### 查询用户积分余额

`GET /user/{用户名}/point`

##### 查询用户勋章

`GET /user/{用户名}/medal`

##### 签到排行

获取连续签到天数排行榜。

`GET /api/top/checkin`

请求：

| Key    | 说明             | 示例         |
| ------ | ---------------- | ------------ |
| apiKey | 通用密钥（可选） | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/top/checkin' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key            | 说明                            | 示例    |
| -------------- | ------------------------------- | ------- |
| code           | 0 为请求成功                    | 0       |
| msg            | 错误消息                        |         |
| data           | 榜单数据                        | `{...}` |
| - list         | 排行用户列表（固定数量）        | `[...]` |
| - totalData    | 汇总数据（无汇总时为空对象）    | `{}`    |
| - type         | 榜单类型标识                    | checkin |

> 注意：返回固定数量的榜单数据（服务端配置），不支持 `p`/`size` 分页参数。

##### 在线排行

获取在线时长排行榜。

`GET /api/top/online`

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/top/online' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应结构与"签到排行"一致，`type` 为 `online`。

##### 其他排行榜

以下排行榜接口的响应结构与"签到排行"一致（`data.list` + `data.totalData` + `data.type`），均为匿名可读，可携带 `apiKey`：

| 接口                        | 说明                                   |
| --------------------------- | -------------------------------------- |
| `GET /api/top/balance`      | 财富排行（积分余额）                   |
| `GET /api/top/consumption`  | 消费排行（积分消耗）                   |
| `GET /api/top/perfect`      | 优选帖子排行                           |
| `GET /api/top/invite`       | 邀请排行                               |
| `GET /api/top/donate`       | 捐赠排行（`totalData` 含累计捐赠金额与支撑天数） |
| `GET /api/top/adr`          | ADR 游戏排行                           |
| `GET /api/top/mofish`       | 摸鱼游戏排行                           |
| `GET /api/top/smallmofish`  | 小摸鱼游戏排行                         |
| `GET /api/top/lifeRestart`  | 人生重开游戏排行                       |
| `GET /api/top/evolve`       | Evolve 游戏排行，`?type=` 指定子榜（默认 achievement） |
| `GET /api/top/emoji`        | 表情包游戏排行                         |
| `GET /api/top/xiaoice`      | 小冰游戏排行，`?type=` 指定子榜（默认 0） |
| `GET /api/top/any?types=...` | 多榜单合并查询，`types` 逗号分隔，子榜用 `\|` 分隔（如 `evolve|knowledge`）；响应 `data` 为 `{type, data}` 数组 |

> 兼容性提示：2026-10 起以上接口的 `data` 由"数组"统一调整为对象 `{list, totalData, type}`，旧客户端请改用 `data.list` 读取榜单列表。

##### 获取广告位配置

获取站点广告位配置的 HTML 内容。

`GET /api/ads?slot=<广告位>`

请求：

| Key  | 说明                                                          | 示例       |
| ---- | ------------------------------------------------------------- | ---------- |
| slot | 广告位（可选）：`sideFull` 侧栏广告，`headerBanner` 顶部横幅 | sideFull   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/ads?slot=sideFull' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key                   | 说明                                       | 示例       |
| --------------------- | ------------------------------------------ | ---------- |
| code                  | 0 为请求成功                               | 0          |
| msg                   | 错误消息                                   |            |
| data.slots            | 广告位内容 map（带 `slot` 参数时只含该位） | `{...}`    |
| - sideFull            | 侧栏广告 HTML，未配置为空字符串            | `<div>...` |
| - headerBanner        | 顶部横幅 HTML，未配置为空字符串            |            |

> 注意：返回的是管理员配置的原始 HTML 片段，第三方客户端渲染时请注意 XSS 防护与样式适配。

### 帖子与专栏

#### 帖子

##### 查询文章草稿列表

`GET /api/article-drafts?apiKey=<Key>`

查询当前登录用户的文章草稿列表，最多返回 50 条。普通文章草稿和长文章草稿共用本接口，通过 `articleDraftType` 区分。列表项不包含正文、思绪正文和打赏区正文。

请求:

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/article-drafts?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key                        | 说明                     | 示例          |
| -------------------------- | ------------------------ | ------------- |
| code                       | 0成功/-1失败             | 0             |
| msg                        | 错误信息                 | 草稿不存在    |
| data                       | 响应数据                 | `{...}`       |
| - drafts                   | 草稿列表                 | `[ ... ]`     |
| -- oId                     | 草稿 Id                  | 1770000000000 |
| -- articleDraftTitle       | 标题                     | 今天摸鱼了吗  |
| -- articleDraftSummary     | 正文摘要                 | 摘要内容      |
| -- articleDraftTags        | 标签，英文逗号分隔       | 摸鱼,日常     |
| -- articleDraftType        | 帖子类型，`6` 表示长文章 | 6             |
| -- articleDraftColumnId    | 长文章专栏 Id            | 1760000000000 |
| -- articleDraftColumnTitle | 长文章专栏名称           | 我的专栏      |
| -- articleDraftChapterNo   | 长文章章节号             | 1             |
| -- articleDraftUpdatedTime | 更新时间戳               | 1770000000000 |

##### 保存文章草稿

`POST /api/article-drafts`

新建或更新当前登录用户的文章草稿。传入 `articleDraftId` 时更新已有草稿，不传则新建草稿。普通文章草稿和长文章草稿共用本接口，长文章请传 `articleType=6`。

请求:

| Key                        | 说明                             | 示例                             |
| -------------------------- | -------------------------------- | -------------------------------- |
| apiKey                     | 通用密钥                         | YOUR_API_KEY |
| articleDraftId             | 草稿 Id，更新时填写              | 1770000000000                    |
| articleTitle               | 标题，最长 255 字符              | 示例文章 |
| articleContent             | 正文，最长 1024000 字符          | 正文内容                         |
| articleDraftThoughtContent | 思绪正文，最长 1024000 字符      | 思绪内容                         |
| articleTags                | 标签，最长 255 字符              | 摸鱼,日常                        |
| articleType                | 帖子类型，`6` 表示长文章         | 6                                |
| columnId                   | 长文章专栏 Id，最长 19 字符      | 1760000000000                    |
| columnTitle                | 新建长文章专栏名称，最长 64 字符 | 我的专栏                         |
| chapterNo                  | 长文章章节号，最长 32 字符       | 1                                |
| articleRewardContent       | 打赏区正文，最长 102400 字符     | 打赏可见内容                     |
| articleRewardPoint         | 打赏积分                         | 10                               |
| articleQnAOfferPoint       | 问答悬赏积分                     | 20                               |
| articleCommentable         | 是否允许评论                     | true                             |
| articleAnonymous           | 是否匿名                         | false                            |
| articleNotifyFollowers     | 是否通知关注者                   | false                            |
| articleShowInList          | 是否在列表展示，1展示/0不展示    | 1                                |
| articleStatement           | 声明类型                         | 0                                |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/article-drafts' \
--header 'Content-Type: application/json' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--data-raw '{
  "apiKey":"YOUR_API_KEY",
  "articleTitle":"今天摸鱼了吗",
  "articleContent":"正文内容",
  "articleTags":"摸鱼,日常",
  "articleType":6,
  "columnId":"1760000000000",
  "chapterNo":"1"
}'
```

响应：

| Key                        | 说明                                                       | 示例                        |
| -------------------------- | ---------------------------------------------------------- | --------------------------- |
| code                       | 0成功/-1失败                                               | 0                           |
| msg                        | 错误信息                                                   | 标题长度不能超过 255 个字符 |
| data                       | 响应数据                                                   | `{...}`                     |
| - draft                    | 已保存的草稿信息，保存响应不包含正文、思绪正文和打赏区正文 | `{...}`                     |
| -- oId                     | 草稿 Id                                                    | 1770000000000               |
| -- articleDraftTitle       | 标题                                                       | 今天摸鱼了吗                |
| -- articleDraftSummary     | 正文摘要                                                   | 正文内容                    |
| -- articleDraftType        | 帖子类型，`6` 表示长文章                                   | 6                           |
| -- articleDraftUpdatedTime | 更新时间戳                                                 | 1770000000000               |

##### 查询文章草稿详情

`GET /api/article-drafts/{id}?apiKey=<Key>`

查询当前登录用户的指定草稿详情。

请求:

| Key    | 说明                       | 示例                             |
| ------ | -------------------------- | -------------------------------- |
| id     | 草稿 Id，本参数为 URL 参数 | 1770000000000                    |
| apiKey | 通用密钥                   | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/article-drafts/1770000000000?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key                            | 说明                     | 示例          |
| ------------------------------ | ------------------------ | ------------- |
| code                           | 0成功/-1失败             | 0             |
| msg                            | 错误信息                 | 草稿不存在    |
| data                           | 响应数据                 | `{...}`       |
| - draft                        | 草稿详情                 | `{...}`       |
| -- oId                         | 草稿 Id                  | 1770000000000 |
| -- articleDraftTitle           | 标题                     | 今天摸鱼了吗  |
| -- articleDraftContent         | 正文                     | 正文内容      |
| -- articleDraftThoughtContent  | 思绪正文                 | 思绪内容      |
| -- articleDraftTags            | 标签                     | 摸鱼,日常     |
| -- articleDraftType            | 帖子类型，`6` 表示长文章 | 6             |
| -- articleDraftColumnId        | 长文章专栏 Id            | 1760000000000 |
| -- articleDraftColumnTitle     | 长文章专栏名称           | 我的专栏      |
| -- articleDraftChapterNo       | 长文章章节号             | 1             |
| -- articleDraftRewardContent   | 打赏区正文               | 打赏可见内容  |
| -- articleDraftRewardPoint     | 打赏积分                 | 10            |
| -- articleDraftQnAOfferPoint   | 问答悬赏积分             | 20            |
| -- articleDraftCommentable     | 是否允许评论             | true          |
| -- articleDraftAnonymous       | 是否匿名                 | false         |
| -- articleDraftNotifyFollowers | 是否通知关注者           | false         |
| -- articleDraftShowInList      | 是否在列表展示           | 1             |
| -- articleDraftStatement       | 声明类型                 | 0             |
| -- articleDraftUpdatedTime     | 更新时间戳               | 1770000000000 |

##### 删除文章草稿

`DELETE /api/article-drafts/{id}?apiKey=<Key>`

删除当前登录用户的指定草稿。

请求:

| Key    | 说明                       | 示例                             |
| ------ | -------------------------- | -------------------------------- |
| id     | 草稿 Id，本参数为 URL 参数 | 1770000000000                    |
| apiKey | 通用密钥                   | YOUR_API_KEY |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/api/article-drafts/1770000000000?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key  | 说明            | 示例          |
| ---- | --------------- | ------------- |
| code | 0成功/-1失败    | 0             |
| msg  | 错误信息        | 草稿不存在    |
| data | 响应数据        | `{...}`       |
| - id | 已删除的草稿 Id | 1770000000000 |

##### 发贴

`POST /article`

发表帖子

请求：

| Key      | 说明         | 示例                             |
| -------- | ------------ | -------------------------------- |
| apiKey   | 通用密钥     | YOUR_API_KEY |
| articleBypassCensor | 免审发帖，布尔值；仅管理员、OP、超级会员分组可用 | true |
| 其它参数 | 自行发帖抓包 |                                  |

> `articleType=3` 的思绪新增已关闭，历史思绪仍可通过读取接口访问。
>
> `articleBypassCensor=true` 时跳过内容审核和敏感词过滤；服务端按用户分组校验，未授权用户传入该字段会返回失败。

> 发布或编辑返回操作过于频繁时，请稍后重试，避免并发重复提交。

> 发布时会核对余额是否同时满足发帖条件和全部实际费用。正文保存或扣款失败时，不会保留部分发帖扣款；匿名发布仍沿用原积分门槛与费用规则。请求参数及成功响应字段保持不变。

> 符合周报规则的奖励随帖子发布成功后生效；发布失败不会保留该次周报奖励。周报日期、发布时间和正文要求保持不变。

##### 更新贴子

`PUT /article/<id>`

更新帖子

> 编辑内容与对应费用一并保存；任一步失败时，不会保留部分编辑扣款。原五分钟编辑规则、打赏启用费用、悬赏只能增加及匿名规则保持不变。

请求：

| Key      | 说明         | 示例                             |
| -------- | ------------ | -------------------------------- |
| id       | 帖子 Id      | ...                              |
| apiKey   | 通用密钥     | YOUR_API_KEY |
| articleBypassCensor | 免审保存，布尔值；仅管理员、OP、超级会员分组可用 | true |
| 其它参数 | 自行发帖抓包 |                                  |

> `articleBypassCensor=true` 时跳过内容审核和敏感词过滤；服务端按用户分组校验，未授权用户传入该字段会返回失败。

##### 帖子列表

###### 特别注意

所有帖子列表API都支持翻页功能，可在请求后加入参数 `?p=<Page>`自定义页码。

所有帖子列表APi都支持定义每页显示文章数量，可在请求后加入参数 `?size=<Size>`自定义数量。

帖子列表类接口均已开放匿名访问，`apiKey` 为可选参数：不传时匿名返回公开帖子；传入有效 `apiKey` 时识别用户身份并返回与该用户相关的状态。

###### 最近

* 最近帖子列表：`GET /api/articles/recent`
* 热门帖子列表：`GET /api/articles/recent/hot`
* 点赞帖子列表：`GET /api/articles/recent/good`
* 最近回复帖子列表：`GET /api/articles/recent/reply`
* 最新长篇帖子列表：`GET /api/articles/recent/long`

请求参数（以上接口通用）：

- `apiKey`：用户 API Key（可选，匿名访问可省略）
- `p`：页码（可选，默认 1）
- `size`：每页数量（可选，默认使用系统值，最大 100）

响应：

- 与“帖子列表通用响应”一致（`code`、`msg`、`data.pagination`、`data.articles`）

说明：

- `/api/articles/recent` 系列默认不再包含长篇文章（`articleType=6`）。
- 长篇文章请使用 `/api/articles/recent/long`。
- 匿名访问时返回的均为公开帖子，机要帖（讨论帖）等受限内容不会出现在列表中。

###### 问答

* 最新问答列表：`GET /api/articles/qna`
* 未回答问答列表：`GET /api/articles/qna/unanswered`
* 悬赏问答列表：`GET /api/articles/qna/reward`
* 热门问答列表：`GET /api/articles/qna/hot`

请求参数（以上接口通用）：

- `apiKey`：可选，匿名访问可省略
- `p`：页码（可选，默认 1）
- `size`：每页数量（可选，默认使用系统值，最大 100）

响应：

| Key               | 说明           | 示例   |
| ----------------- | -------------- | ------ |
| code              | 0 为请求成功   | 0      |
| msg               | 错误消息       |        |
| data.articles     | 问答帖子列表 | `[...]` |
| data.pagination   | 分页信息       | `{...}` |

###### 优选

* 优选帖子列表：`GET /api/articles/perfect`

请求参数：

- `apiKey`：可选，匿名访问可省略
- `p`：页码（可选，默认 1）
- `size`：每页数量（可选，默认使用系统值，最大 100）

响应结构与“问答”一致（`data.articles` + `data.pagination`）。

###### 按标签

* 列出帖子：`GET /api/articles/tag/<标签URI>`
* 按热门程度列出帖子：`GET /api/articles/tag/<标签URI>/hot`
* 按点赞列出帖子：`GET /api/articles/tag/<标签URI>/good`
* 按最近回复列出帖子：`GET /api/articles/tag/<标签URI>/reply`
* 按优选列出帖子：`GET /api/articles/tag/<标签URI>/perfect`

注：标签URI可在点开某个标签的页面后，在URL中提取，例如[系统公告](https://fishpi.cn/tag/announcement)的标签URI为 `announcement`。该系列接口支持匿名访问，`apiKey` 可选。

###### 按领域

* 列出帖子：`GET /api/articles/domain/<领域URI>`

注：领域URI与标签URI同理，都可以从领域的页面的URL中提取。该接口支持匿名访问，`apiKey` 可选。

##### 搜索帖子

按关键字搜索公开帖子的标题与正文。

`GET /api/search?q=<关键字>&p=<Page>&size=<Size>`

请求：

| Key  | 说明                                     | 示例   |
| ---- | ---------------------------------------- | ------ |
| q    | 搜索关键字（也可用 `key` 参数，二选一） | 摸鱼   |
| p    | 页码（可选，默认 1）                     | 1      |
| size | 每页数量（可选，默认 20，最大 50）       | 20     |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/search?q=%E6%91%B8%E9%B1%BC&p=1&size=20' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key                | 说明                           | 示例             |
| ------------------ | ------------------------------ | ---------------- |
| code               | 0 为请求成功，-1 为请求失败    | 0                |
| msg                | 错误消息                       |                  |
| data.key           | 实际使用的搜索关键字（已转义） | 摸鱼             |
| data.total         | 命中总数 | 128           |
| data.pagination    | 分页信息                       | `{...}`          |
| data.articles      | 命中帖子列表 | `[...]`      |
| -- oId             | 帖子 ID                        | 1636516552191    |
| -- articleTitle    | 帖子标题                       | 示例文章 |
| -- articleTags     | 帖子标签                       | 摸鱼派,API       |
| -- articlePermalink| 帖子固定链接                   | /article/1636516552191 |
| -- articlePreviewContent | 命中内容预览             | `...`            |
| -- articleAuthor   | 作者公开信息                   | example_user |

> 注意：搜索服务不可用时返回 `code=-1`。命中结果不包含机要帖、思绪帖等受限内容，返回字段为白名单内的公开字段。

##### 标签目录

分页返回全站标签目录，按引用数降序排列，仅包含被帖子引用的标签。

`GET /api/tags?p=<Page>&size=<Size>`

请求：

| Key  | 说明                               | 示例 |
| ---- | ---------------------------------- | ---- |
| p    | 页码（可选，默认 1）               | 1    |
| size | 每页数量（可选，默认 50，最大 100） | 50   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/tags?p=1&size=50' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key                 | 说明                     | 示例               |
| ------------------- | ------------------------ | ------------------ |
| code                | 0 为请求成功             | 0                  |
| msg                 | 错误消息                 |                    |
| data.total          | 标签总数                 | 582                |
| data.pagination     | 分页信息                 | `{...}`            |
| data.tags           | 标签列表                 | `[...]`            |
| - tagTitle          | 标签名                   | 有趣               |
| - tagURI            | 标签 URI                 | %e6%9c%89%e8%b6%a3 |
| - tagDescription    | 标签描述                 |                    |
| - tagReferenceCount | 引用计数                 | 15                 |
| - tagIconPath       | icon 图地址              | `https://...`      |

##### 领域目录

返回全站领域目录及各领域公开帖数。

`GET /api/domains`

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/domains' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key               | 说明                     | 示例         |
| ----------------- | ------------------------ | ------------ |
| code              | 0 为请求成功             | 0            |
| msg               | 错误消息                 |              |
| data.domains      | 领域列表                 | `[...]`      |
| - domainURI       | 领域 URI                 | evildoer     |
| - domainTitle     | 领域名                   | 程序员的折腾 |
| - domainDescription | 领域简介               |              |
| - domainIconPath  | 领域 icon 图地址         | `https://...`|
| - domainTagCnt    | 领域内标签数             | 13           |
| - articleCnt      | 领域内公开帖数           | 186          |

##### 获取指定帖子

获取指定帖子的评论、文章内容、目录、点赞数量等。

`GET /api/article/<文章ID>?apiKey=<Key>`

请求:

| Key    | 说明                                   | 示例         |
| ------ | -------------------------------------- | ------------ |
| apiKey | 通用密钥（可选，匿名访问可省略）       | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/article/1636516552191?apiKey=YOUR_API_KEY'
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

> 注意：匿名访问（不带 `apiKey`）时返回公开内容，`isFollowing`、`isWatching`、`isMyArticle`、`thanked` 等与“我”相关的字段统一为未登录状态；作者设置为“不允许匿名浏览”的帖子匿名请求返回 JSON `code=401`，带有效 `apiKey` 后可正常访问。讨论帖（机要帖）正文与评论对未受邀用户不可见。

响应：

| Key                             | 说明                                                           | 示例                               |
| ------------------------------- | -------------------------------------------------------------- | ---------------------------------- |
| code                            | 为 0 则请求成功，为 -1 则请求失败（密钥无效或帖子不可读）      | 0                                  |
| msg                             | 错误消息                                                       |                                    |
| data                            | 帖子数据                                                       | `{...}`                            |
| - article                       | 帖子数据                                                       | `{...}`                            |
| -- articleTitleEmoj             | 文章标题                                                       | 示例文章 |
| -- articleTitleEmojUnicode      | 文章标题                                                       | 示例文章 |
| -- articleTitle                 | 文章标题                                                       | 示例文章 |
| -- articleCreateTimeStr         | 文章创建时间字符串                                             | 2021-11-10 11:55:52                |
| -- articleCreateTime            | 文章创建时间                                                   | Wed Nov 10 11:55:52 CST 2021       |
| -- articlePermalink             | 文章固定链接                                                   | /article/1636516552191             |
| -- timeAgo                      | 发布时间简写                                                   | 5 个月前                           |
| -- articleUpdateTimeStr         | 最后更新时间                                                   | 2022-04-28 18:11:30                |
| -- articleUpdateTime            | 文章更新时间                                                   | Thu Apr 28 18:11:30 CST 2022       |
| -- articleLatestCmtTime         | 文章最后修改时间                                               | Thu Apr 28 14:32:40 CST 2022       |
| -- articleType                  | 文章类型，0 = 帖子，1 = 机要，2 = 同城广播，3 = 思绪，5 = 问答 | 0                                  |
| -- articleStickRemains          | 置顶序号                                                       | 0                                  |
| -- articleStick                 | 是否置顶                                                       | 0                                  |
| -- articleViewCount             | 文章浏览数                                                     | 2176                               |
| -- articleThankCnt              | 文章感谢数                                                     | 7                                  |
| -- thankedCnt                   | 文章感谢数                                                     | 7                                  |
| -- articleCommentCount          | 文章评论数                                                     | 27                                 |
| -- articleBadCnt                | 反对数                                                         | 0                                  |
| -- articleGoodCnt               | 赞同数                                                         | 3                                  |
| -- articleWatchCnt              | 关注数                                                         | 1                                  |
| -- articleCollectCnt            | 收藏数                                                         | 2                                  |
| -- articleHeat                  | 文章点击数                                                     | 1                                  |
| -- articleAnonymousView         | 文章匿名浏览量                                                 | 0                                  |
| -- articleViewCntDisplayFormat  | 文章浏览量简写                                                 | 2.2K                               |
| -- articleShowInList            | 是否在列表展示                                                 | 1                                  |
| -- articlePerfect               | 文章是否优选                                                   | 0                                  |
| -- articleCommentable           | 文章是否启用评论                                               | true                               |
| -- rewarded                     | 是否开启打赏                                                   | false                              |
| -- rewardedCnt                  | 打赏人数                                                       | 0                                  |
| -- articleRewardPoint           | 文章打赏积分                                                   | 0                                  |
| -- articleQnAOfferPoint         | 悬赏积分                                                       | 0                                  |
| -- offered                      | 是否悬赏                                                       | false                              |
| -- articleAnonymous             | 是否匿名                                                       | 0                                  |
| -- articleAuthorName            | 作者用户名                                                     | example_user |
| -- isFollowing                  | 是否已关注                                                     | false                              |
| -- isWatching                   | 是否关注                                                       | false                              |
| -- isMyArticle                  | 是否是我的文章                                                 | false                              |
| -- thanked                      | 是否感谢                                                       | true                               |
| -- articleEditorType            | 编辑器类型                                                     | 0                                  |
| -- articleAudioURL              | 文章音频地址                                                   |                                    |
| -- articleToC                   | 文章目录渲染后的 HTML                                          | `...`                              |
| -- articlePreviewContent        | 文章预览内容                                                   | `...`                              |
| -- articleContent               | 文章内容 HTML                                                  | `<...>`                            |
| -- articleThumbnailURL          | 文章缩略图                                                     |                                    |
| -- articleImg1URL               | 第一张图片地址                                                 |                                    |
| -- articleVote                  | 文章点赞数                                                     | 0                                  |
| -- articleRandomDouble          | 文章随机数                                                     | 0.33495039072745036                |
| -- articleAuthorIntro           | 作者签名                                                       | 示例简介 |
| -- articleCity                  | 发布地址                                                       | 北京                               |
| -- articleAuthorId              | 发布者Id                                                       | "1630399192600"                    |
| -- articleAuthorURL             | 作者首页地址                                                   | https://example.com/profile |
| -- articleAuthor                | 作者用户信息                                                   | example_user |
| -- articleAuthorThumbnailURL210 | 作者头像缩略图                                                 | https://example.com/avatar.png |
| -- articleAuthorThumbnailURL48  | 作者头像缩略图                                                 | https://example.com/avatar.png |
| -- articleAuthorThumbnailURL20  | 作者头像缩略图                                                 | https://example.com/avatar.png |
| -- articlePushOrder             | 推送 Email 推送顺序                                            | 0                                  |
| -- articleTags                  | 文章标签                                                       | 系统公告,摸鱼派,API                |
| -- oId                          | 文章id                                                         | 1636516552191                      |
| -- articleTagObjs               | 文章标签信息                                                   | `[...]`                            |
| -- articleRewardContent         | 打赏内容                                                       | `<...>`                            |
| -- redditScore                  | reddit分数                                                     | 6283.477121254719                  |
| -- articleStatus                | 文章状态， 0 = 正常，1 = 封禁，2 = 锁定                        | 0                                  |
| -- pagination                   | 分页信息                                                       | `{...}`                            |
| --- paginationPageCount         | 评论分页数                                                     | 1                                  |
| --- paginationPageNums          | 建议分页页码                                                   | `[ 1 ]`                            |
| -- discussionViewable           | 评论是否可见                                                   | true                               |
| -- articleRevisionCount         | 文章修改次数                                                   | 37                                 |
| -- articleLatestCmterName       | 文章最后评论者                                                 | iwpz                               |
| -- cmtTimeAgo                   | 最后评论时间简写                                               | 5 天前                             |
| -- articleLatestCmtTimeStr      | 文章最后评论时间                                               | 2022-04-28 14:32:40                |
| -- articleComments              | 文章的评论                                                     | `[...]`                            |
| -- articleNiceComments          | 文章最佳评论                                                   | `[...]`                            |

**标签信息**

| Key               | 说明                          | 示例               |
| ----------------- | ----------------------------- | ------------------ |
| oId               | 标签 ID                       | 1630652039941      |
| tagTitle          | 标签名                        | 有趣               |
| tagDescription    | 标签描述                      |                    |
| tagStatus         | 标签状态， 0 = 正常，1 = 封禁 | 0                  |
| tagURI            | 标签地址                      | %e6%9c%89%e8%b6%a3 |
| tagIconPath       | icon 图地址                   | `https://...`      |
| tagCommentCount   | 回帖计数                      | 164                |
| tagReferenceCount | 引用计数                      | 15                 |
| tagFollowerCount  | 关注数                        | 477                |
| tagBadCnt         | 反对数                        | 0                  |
| tagGoodCnt        | 点赞数                        | 0                  |
| tagLinkCount      | 标签相关链接计数              | 0                  |
| tagSeoTitle       | 标签 SEO 标题                 | 有趣               |
| tagSeoDesc        | 标签 SEO 描述                 |                    |
| tagSeoKeywords    | 标签关键字                    | 有趣               |
| tagCSS            | 标签自定义 CSS                |                    |
| tagAd             | 标签广告内容                  |                    |
| tagShowSideAd     | 是否展示广告，0 = 是，1 = 否  | 0                  |
| tagRandomDouble   | 标签随机数                    | 0.9355077930993895 |

**评论与作者用户信息**

| Key                           | 说明                                      | 示例          |
| ----------------------------- | ----------------------------------------- | ------------- |
| userOnlineFlag                | 用户是否在线                              | false         |
| onlineMinute                  | 用户在线时长                              | 651           |
| userPointStatus               | 是否公开积分列表， 0 = 公开，1 = 不公开   | 0             |
| userFollowerStatus            | 是否公开关注者列表， 0 = 公开，1 = 不公开 | 0             |
| userCommentStatus             | 是否公开回帖列表， 0 = 公开，1 = 不公开   | 0             |
| userOnlineStatus              | 是否公开资料在线状态（不影响聊天室名单），0 = 公开，1 = 不公开 | 0             |
| userUAStatus                  | 是否公开 UA 信息， 0 = 公开，1 = 不公开   | 0             |
| userWatchingArticleStatus     | 是否公开关注帖子列表                      | 0             |
| userFollowingTagStatus        | 是否公开关注标签列表                      | 0             |
| userJoinPointRank             | 是否加入积分排行                          | 0             |
| userJoinUsedPointRank         | 是否加入消费排行                          | 0             |
| userFollowingArticleStatus    | 是否公开收藏帖子列表                      | 0             |
| userArticleStatus             | 是否公开帖子列表                          | 0             |
| userBreezemoonStatus          | 是否公开清风明月列表                      | 0             |
| userKeyboardShortcutsStatus   | 是否启用键盘快捷键                        | 1             |
| chatRoomPictureStatus         | 是否聊天室图片自动模糊                    | 1             |
| userForwardPageStatus         | 是否启用站外链接跳转页面                  | 1             |
| userCommentViewMode           | 回帖浏览模式                              | 1             |
| userGuideStep                 | 用户完成新手指引步数                      | 0             |
| userCurrentCheckinStreakStart | 上次登录日期                              | 20220413      |
| userTags                      | 用户标签                                  | `...,...`     |
| sysMetal                      | 用户徽章                                  | `[...]`       |
| userTimezone                  | 用户时区                                  | Asia/Shanghai |
| userURL                       | 用户个人主页                              | https://example.com/profile |
| userIndexRedirectURL          | 自定义首页跳转地址                        |               |
| userLatestArticleTime         | 最近发帖时间                              | 1646191348504 |
| userTagCount                  | 标签计数                                  | 0             |
| userNickname                  | 昵称                                      | 示例用户 |
| userListViewMode              | 回帖浏览模式， 0 = 传统， 1 = 实时        | 1             |
| userLongestCheckinStreak      | 最长连续签到                              | 4             |
| userAvatarType                | 用户头像类型                              | 2             |
| userSubMailSendTime           | 用户确认邮件发送时间                      | 1645580075949 |
| userUpdateTime                | 用户最后更新时间                          | 1650763072011 |
| userSubMailStatus             | 用户邮箱绑定状态                          | 0             |
| userLatestLoginTime           | 用户最后登录时间                          | 1650763072011 |
| userAppRole                   | 应用角色                                  | 0             |
| userAvatarViewMode            | 头像查看模式                              | 0             |
| userStatus                    | 用户状态                                  | 0             |
| userLongestCheckinStreakEnd   | 用户上次最长连续签到日期                  | 20220226      |
| userLatestCmtTime             | 上次回帖时间                              | 1651195288787 |
| userProvince                  | 用户省份                                  | 河北省        |
| userCurrentCheckinStreak      | 用户当前连续签到计数                      | 1             |
| userNo                        | 用户编号                                  | 4611          |
| userAvatarURL                 | 用户头像                                  | https://example.com/avatar.png |
| userLanguage                  | 用户语言                                  | zh_CN         |
| userCurrentCheckinStreakEnd   | 上次签到日期                              | 20220413      |
| userReplyWatchArticleStatus   | 是否回帖后自动关注帖子                    | 1             |
| userCheckinTime               | 用户上次签到时间                          | 1649835297813 |
| userUsedPoint                 | 用户消费积分                              | 805           |
| userPoint                     | 用户积分                                  | 5264          |
| userCommentCount              | 用户回帖数量                              | 41            |
| userIntro                     | 用户个性签名                              |               |
| userMobileSkin                | 移动端主题                                | mobile        |
| userListPageSize              | 分页每页条目                              | 60            |
| oId                           | 用户 ID                                   | 1645580042349 |
| userName                      | 用户Id                                    | example_user |
| userGeoStatus                 | 是否公开 IP 地理信息                      | 0             |
| userLongestCheckinStreakStart | 最长连续签到起始日                        | 20220223      |
| userSkin                      | 用户主题                                  | classic       |
| userNotifyStatus              | 是否启用 Web 通知                         | 0             |
| userFollowingUserStatus       | 公开关注用户列表                          | 0             |
| userArticleCount              | 文章数                                    | 3             |
| userRole                      | 用户角色                                  | 1630553360689 |

**评论信息**

| Key                       | 说明              | 示例                                       |
| ------------------------- | ----------------- | ------------------------------------------ |
| commentCreateTimeStr      | 评论日期          | 2021-12-02 22:01:15                        |
| commentAuthorId           | 评论作者 Id       | 1630586509670                              |
| commentScore              | 评论分数          | 0.549092369988321                          |
| commentCreateTime         | 评论创建时间      | Thu Dec 02 22:01:15 CST 2021               |
| commentAuthorURL          | 评论作者 URL      | https://example.com/profile |
| commentVote               | 评论点赞数        | -1                                         |
| timeAgo                   | 评论日期简写      | 4 个月前                                   |
| commentOriginalCommentId  | 评论原始oId       |                                            |
| sysMetal                  | 徽章              | `[...]`                                    |
| commentGoodCnt            | 点赞数            | 2                                          |
| commentVisible            | 评论是否可见      | 0                                          |
| commentOnArticleId        | 评论在文章中的 ID | 1638373310692                              |
| rewardedCnt               | 感谢数            | 3                                          |
| commentThankLabel         | 感谢文案          | 确定赠送 15 积分给 imlinhanchao 以表谢意？ |
| commentSharpURL           | 固定连接          | /article/1638373310692#1638453675866       |
| commentAnonymous          | 是否匿名          | 0                                          |
| commentReplyCnt           | 回复数            | 0                                          |
| oId                       | 评论ID            | 1638453675866                              |
| commentContent            | 评论内容          | `<...>`                                    |
| commentStatus             | 评论状态          | 0                                          |
| commenter                 | 评论者用户信息    | `{...}`                                    |
| paginationCurrentPageNum  | 评论所在页码      | 1                                          |
| commentAuthorName         | 评论者用户名      | example_user |
| commentThankCnt           | 感谢数            | 3                                          |
| commentBadCnt             | 反对数            | 0                                          |
| rewarded                  | 是否感谢了        | false                                      |
| commentAuthorThumbnailURL | 评论作者头像      | https://example.com/avatar.png |
| commentAudioURL           | 评论音频地址      |                                            |
| commentQnAOffered         | 是否被采纳        | 0                                          |

##### 获取指定用户的帖子列表

`GET /api/user/{userName}/articles`

请求：

| Key      | 说明                                                                               | 示例  |
| -------- | ---------------------------------------------------------------------------------- | ----- |
| p        | 页码（第几页）                                                                     | 1     |
| size     | 每页显示多少条结果（可能由于部分用户权限设置，最终显示条数低于该结果，属正常情况） | 20    |
| userName | 用户名（本参数为URL参数，请注意）                                                  | example_user |

##### 置顶帖子（API）

`POST /api/article/stick`

置顶自己的帖子，置顶成功会扣除置顶积分（余额不足返回错误）。需要 apiKey。

请求：

| Key       | 说明      | 示例                             |
| --------- | --------- | -------------------------------- |
| apiKey    | 通用密钥  | YOUR_API_KEY |
| articleId | 帖子 Id   | 1645002736006                    |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/article/stick' \
--header 'Content-Type: application/json' \
--data-raw '{"apiKey":"YOUR_API_KEY","articleId":"1645002736006"}'
```

响应：

| Key  | 说明                 | 示例                 |
| ---- | -------------------- | -------------------- |
| code | 0 成功，-1 失败      | 0                    |
| msg  | 结果或错误信息       | 置顶成功             |

> 仅帖子作者本人可操作；置顶按次扣积分，存在置顶数量上限时会先取消最早的置顶。

##### 给文章点赞

`POST /vote/up/article`

给文章点赞，再次点赞会取消。需要 apiKey；切换赞踩时同步更新计数，保存失败不改变投票结果。

请求：

| Key    | 说明      | 示例                             |
| ------ | --------- | -------------------------------- |
| apiKey | 通用密钥  | YOUR_API_KEY |
| dataId | 文章的oId | 1645002736006                    |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/vote/up/article' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","dataId":"1645002736006"}'
```

响应：

| Key  | 说明                                                | 示例 |
| ---- | --------------------------------------------------- | ---- |
| code | 为0则成功                                           | 0    |
| type | 操作前的投票：-1 为未投票，0 为赞，1 为踩；原为赞时此次取消，原为踩时改赞 | -1 |

##### 给文章点踩

`POST /vote/down/article`

给文章点踩，再次点踩会取消。需要 apiKey；切换赞踩时同步更新计数，保存失败不改变投票结果。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| dataId | 文章 ID | 1645002736006 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/vote/down/article' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","dataId":"1645002736006"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 为 0 则成功 | 0 |
| type | 操作前的投票：-1 为未投票，0 为赞，1 为踩；原为踩时此次取消，原为赞时改踩 | -1 |

##### 感谢文章

`POST /article/thank?articleId={文章oId}`

> articleId 在 URL 中传入，apiKey 可放在 JSON 请求体或 URL 查询参数。

感谢他人文章，需要 apiKey，亦支持 URL 查询参数 apiKey。重复感谢不会再次扣费或增加次数，保存失败不扣款；费用和匿名免转账规则保持。

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/article/thank?articleId=1645002736006' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY"}'
```

响应：

| Key  | 说明      | 示例 |
| ---- | --------- | ---- |
| code | 为0则成功 | 0    |

##### 打赏文章（旧）

`POST /article/reward?articleId={文章oId}`

需要 apiKey，按文章当前设定的价格打赏并返回打赏正文 HTML。已有购买记录或本人读取时不再次扣款；匿名文章沿用免转账规则。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| articleId | 文章 ID，URL 查询参数，1～32 位数字 | 1645002736006 |
| apiKey | 通用密钥，支持 JSON 请求体或 URL 查询参数 | YOUR_API_KEY |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/article/reward?articleId=1645002736006' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY"}'
```

响应：

| Key | 说明 |
| --- | --- |
| code | 为 0 则成功 |
| msg | 失败提示 |
| articleRewardContent | 成功时返回打赏正文 HTML |

> 仅文章当前可阅读、已启用打赏，且本次购买成功、已有购买记录或本人读取时返回正文。账户或作者不可用、未受邀讨论、余额不足等失败不返回正文；未完成的购买不扣款。正常成功字段与费用保持不变。需要编辑本人未启用打赏的原始内容时，请使用本人文章编辑源码接口。

##### 获取帖子的评论列表（旧）

获取指定帖子的评论列表。

获取第一页时，data中会有 `articleNiceComment`，即优质回帖。

`GET /api/comment/<文章ID>?apiKey=<Key>&p=<页数>`

请求:

| Key       | 说明     | 示例                             |
| --------- | -------- | -------------------------------- |
| apiKey    | 通用密钥 | YOUR_API_KEY |

##### 获取评论线程根评论列表（新）

`POST /comment/thread/parents`

获取指定帖子的线程根评论列表，并返回每条根评论的少量回复预览。

请求:

| Key                      | 说明                                      | 示例                             |
| ------------------------ | ----------------------------------------- | -------------------------------- |
| apiKey                   | 通用密钥，访问禁止匿名查看的帖子时必填    | YOUR_API_KEY |
| articleId                | 帖子 Id                                   | 1636516552191                    |
| paginationCurrentPageNum | 页码，默认 1                              | 1                                |
| userCommentViewMode      | 评论查看模式，默认传统模式                | 0                                |
| sort                     | 排序方式，`hot` 表示热门排序              | hot                              |
| author                   | 填`1` 表示只看楼主                        | 1                                |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/comment/thread/parents' \
--header 'Content-Type: application/json' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--data-raw '{
  "articleId":"1636516552191",
  "paginationCurrentPageNum":1,
  "sort":"hot"
}'
```

响应：

| Key                        | 说明                                                   | 示例                 |
| -------------------------- | ------------------------------------------------------ | -------------------- |
| code                       | 0成功/-1失败                                           | 0                    |
| msg                        | 错误信息                                               | 文章不存在或不可查看 |
| commentThreadParents       | 线程根评论列表                                         | `[ ... ]`            |
| - oId                      | 评论 Id                                                | 1645002736006        |
| - commentId                 | 评论 Id                                                | 1645002736006        |
| - commentContent           | 评论内容，格式为 HTML                                  | `牛蛙牛蛙`           |
| - commentAuthorName        | 评论作者用户名                                         | example_user |
| - commentAuthorId          | 评论作者 Id                                            | 1630512345670        |
| - commentAuthorNickName    | 评论作者昵称                                           | 示例用户 |
| - commentAuthorThumbnailURL | 评论作者头像                                           | https://example.com/avatar.png |
| - commenter                 | 评论者公开信息，仅包含 `userName/userNickname/userUAStatus` | `{...}`              |
| - commentIsArticleAuthor   | 评论作者是否为楼主                                     | true                 |
| - commentIsCurrentUser     | 评论作者是否为当前用户                                 | false                |
| - commentVisible           | 可见范围                                               | 0                    |
| - commentThankCnt          | 感谢数                                                 | 1                    |
| - rewardedCnt              | 感谢数                                                 | 1                    |
| - rewarded                 | 当前登录用户是否已感谢                                 | false                |
| - commentVote              | 当前登录用户投票状态                                   | -1                   |
| - commentThankLabel        | 感谢确认文案                                           | 确定赠送 15 积分给 adlered 以表谢意？ |
| - commentThreadReplies     | 回复预览列表                                           | `[ ... ]`            |
| -- commentRevisionCount    | 预览回复历史版本数量                                   | 2                    |
| - commentThreadReplyCount  | 该线程回复总数                                         | 3                    |
| - commentThreadHasMore     | 是否还有更多回复                                       | true                 |
| - reactionSummary          | 该评论当前的表情汇总                                   | `[ ... ]`            |
| - currentUserReaction      | 当前登录用户在该评论上已选择的表情值，没有则为空字符串 | heart                |
| pagination                 | 分页信息                                               | `{...}`              |
| - paginationCurrentPageNum | 当前页码                                               | 1                    |
| - paginationPageCount      | 总页数                                                 | 5                    |
| - paginationPageSize       | 每页数量                                               | 20                   |
| - paginationRecordCount    | 总记录数                                               | 100                  |

> 响应允许返回公开作者 Id；不返回 `commentIP`、`commentUA`、`articleIP`、`articleUA`、密码、邮箱、手机号、QQ、2FA 密钥、token/key、完整 `Article` 或完整 `commenter` 对象。只看楼主请使用 `author=1`，不支持按任意 `commentAuthorId` 过滤。
> 该接口会按目标帖子的匿名访问设置和讨论帖权限判断可见性；无权访问时返回 `文章不存在或不可查看`。

##### 获取评论线程回复列表（新）

`POST /comment/thread/replies`

获取指定评论所属线程的回复列表。传入任意子回复 Id 时，会自动定位到该线程根评论。

> 单个线程回复过多时会返回 `评论回复过多，请进入原评论查看`。

请求:

| Key                      | 说明                                      | 示例                             |
| ------------------------ | ----------------------------------------- | -------------------------------- |
| apiKey                   | 通用密钥，访问禁止匿名查看的帖子时必填    | YOUR_API_KEY |
| commentId                | 评论 Id                                   | 1645002736006                    |
| paginationCurrentPageNum | 页码，优先使用该字段                      | 1                                |
| page                     | 页码，兼容字段                            | 1                                |
| anchorCommentId          | 锚点评论 Id，填写后自动定位到该评论所在页 | 1645002736007                    |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/comment/thread/replies' \
--header 'Content-Type: application/json' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--data-raw '{
  "commentId":"1645002736006",
  "paginationCurrentPageNum":1
}'
```

响应：

| Key                        | 说明                                                   | 示例                 |
| -------------------------- | ------------------------------------------------------ | -------------------- |
| code                       | 0成功/-1失败                                           | 0                    |
| msg                        | 错误信息                                               | 评论不存在或不可查看 |
| commentThreadReplies       | 线程回复列表                                           | `[ ... ]`            |
| - oId                      | 回复 Id                                                | 1645002736007        |
| - commentId                 | 回复 Id                                                | 1645002736007        |
| - commentThreadRootId      | 线程根评论 Id                                          | 1645002736006        |
| - commentThreadDepth       | 回复深度，从 0 开始                                    | 0                    |
| - commentAuthorName        | 回复作者用户名                                         | example_user |
| - commentAuthorId          | 回复作者 Id                                            | 1630512345670        |
| - commentAuthorNickName    | 回复作者昵称                                           | 示例用户 |
| - commentAuthorThumbnailURL | 回复作者头像                                           | https://example.com/avatar.png |
| - commenter                 | 回复者公开信息，仅包含 `userName/userNickname/userUAStatus` | `{...}`              |
| - commentIsArticleAuthor   | 回复作者是否为楼主                                     | false                |
| - commentIsCurrentUser     | 回复作者是否为当前用户                                 | true                 |
| - commentOriginalCommentId | 被回复的评论 Id                                        | 1645002736006        |
| - commentOriginalAuthorName | 被回复评论作者用户名                                   | adlered              |
| - commentOriginalAuthorNickName | 被回复评论作者昵称                                | 示例用户 |
| - commentContent           | 回复内容，格式为 HTML                                  | `牛蛙牛蛙`           |
| - commentVisible           | 可见范围                                               | 0                    |
| - commentRevisionCount     | 回复历史版本数量                                       | 2                    |
| - commentThankCnt          | 感谢数                                                 | 1                    |
| - rewardedCnt              | 感谢数                                                 | 1                    |
| - rewarded                 | 当前登录用户是否已感谢                                 | false                |
| - commentVote              | 当前登录用户投票状态                                   | 1                    |
| - commentThankLabel        | 感谢确认文案                                           | 确定赠送 15 积分给 adlered 以表谢意？ |
| - reactionSummary          | 该回复当前的表情汇总                                   | `[ ... ]`            |
| - currentUserReaction      | 当前登录用户在该回复上已选择的表情值，没有则为空字符串 | heart                |
| commentThreadReplyCount    | 线程回复总数                                           | 3                    |
| commentThreadRootId        | 线程根评论 Id                                          | 1645002736006        |
| pagination                 | 分页信息                                               | `{...}`              |
| - paginationCurrentPageNum | 当前页码                                               | 1                    |
| - paginationPageCount      | 总页数                                                 | 1                    |
| - paginationPageSize       | 每页数量                                               | 20                   |
| - paginationRecordCount    | 总记录数                                               | 3                    |

> 响应允许返回公开作者 Id；不返回 `commentIP`、`commentUA`、`articleIP`、`articleUA`、密码、邮箱、手机号、QQ、2FA 密钥、token/key、完整 `Article` 或完整 `commenter` 对象。
> 该接口会按目标帖子的匿名访问设置和讨论帖权限判断可见性；无权访问时返回 `评论不存在或不可查看`。

##### 评论/回复

> 实时新增评论消息中，匿名评论的 commentAuthorId 保留为空字符串；本人状态使用 commentIsCurrentUser，楼主状态使用 commentIsArticleAuthor。有权阅读私密正文的规则不变。

`POST /comment`

发表评论或回复，需要 apiKey；apiKey 可放在 JSON 请求体或 URL 查询参数中。

请求：

| Key                      | 说明                                                              | 示例                             |
| ------------------------ | ----------------------------------------------------------------- | -------------------------------- |
| apiKey                   | 通用密钥                                                          | YOUR_API_KEY |
| articleId                | 文章的oId                                                         | 1645002736006                    |
| commentAnonymous         | 是否匿名评论，是填写true，否填写false                             | false                            |
| commentVisible           | 是否仅楼主可见，是填写true，否填写false                           | false                            |
| commentContent           | 评论原文（Markdown格式）                                          | hello world                      |
| commentOriginalCommentId | （选填）如果是回复某个评论，传递此参数并填写值为要回复的评论的oId | 1646216549324                    |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/comment' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","articleId":"1645002736006","commentContent":"评论正文","commentAnonymous":false,"commentVisible":false}'
```

响应：

| Key | 说明 |
| --- | --- |
| code | 0 表示成功 |
| msg | 操作提示；失败时说明原因 |

> 发布成功后，积分、通知状态和自动订阅按账号设置及相应规则更新。

##### 长篇段评

`POST /comment/paragraph`

为长篇正文指定段落发表评论或回复。旧的 `POST /comment` 继续创建章评。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥，可选 | YOUR_API_KEY |
| articleId | 长篇文章 Id | 1645002736006 |
| paragraphId | 服务端生成的段落 Id | `64 位小写 SHA-256` |
| commentContent | 评论原文（Markdown 格式） | 这一段写得很好 |
| commentAnonymous | 是否匿名评论 | false |
| commentVisible | 是否仅楼主可见 | false |
| commentOriginalCommentId | 回复时填写段评 Id，可选 | 1646216549324 |

请求示例：

```bash
curl -X POST "https://fishpi.cn/comment/paragraph" \
  -H "Content-Type: application/json" \
  -d '{"apiKey":"YOUR_API_KEY","articleId":"1645002736006","paragraphId":"64 位小写 SHA-256","commentContent":"这一段写得很好","commentAnonymous":false,"commentVisible":false}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | 0 |
| commentId | 新评论 Id | 1646216549324 |

> 仅支持 `articleType=6`。段落类型、顺序和文本快照由服务端校验并保存，客户端不能伪造。新增根评论必须关联当前有效段落；回复必须属于同一文章和同一段评线程，原段落已修改的线程仍可继续回复。

##### 获取长篇段评摘要

`POST /comment/paragraph/summary`

获取长篇当前有效段落的评论数量，数量包含根评论和回复。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 访问受限文章时填写 | YOUR_API_KEY |
| articleId | 长篇文章 Id | 1645002736006 |

请求示例：

```bash
curl -X POST "https://fishpi.cn/comment/paragraph/summary" \
  -H "Content-Type: application/json" \
  -d '{"articleId":"1645002736006"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | 0 |
| paragraphComments | 段落评论数量 | `[...]` |
| - paragraphId | 段落 Id | `64 位小写 SHA-256` |
| - commentCount | 段评总数 | 3 |

##### 获取长篇段评线程

`POST /comment/paragraph/thread/parents`

获取指定段落的评论线程根评论。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 访问受限文章时填写 | YOUR_API_KEY |
| articleId | 长篇文章 Id | 1645002736006 |
| paragraphId | 段落 Id | `64 位小写 SHA-256` |
| paginationCurrentPageNum | 页码，默认 1 | 1 |
| sort | `hot` 表示热门排序 | hot |

请求示例：

```bash
curl -X POST "https://fishpi.cn/comment/paragraph/thread/parents" \
  -H "Content-Type: application/json" \
  -d '{"articleId":"1645002736006","paragraphId":"64 位小写 SHA-256","paginationCurrentPageNum":1,"sort":"hot"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | 0 |
| commentThreadParents | 段评线程根评论，字段与线程接口一致 | `[...]` |
| paragraphId | 当前段落 Id | `64 位小写 SHA-256` |
| paragraphSnapshot | 当前段落摘要 | 这一段写得很好 |
| pagination | 分页信息 | `{...}` |

> 段评接口遵循文章匿名访问、讨论帖权限和评论可见性校验；响应不返回评论 IP、UA、联系方式、密钥或完整用户对象。文章编辑后无法匹配的段评会保留为“原段落已修改”，不会丢失。

##### 更新评论

`PUT /comment/{id}`

修改本人评论，需要 apiKey；apiKey 可放在 JSON 请求体或 URL 查询参数中。

请求：

| Key              | 说明                                    | 示例                             |
| ---------------- | --------------------------------------- | -------------------------------- |
| id               | 本人评论 ID，路径参数                   | 1646216549324                    |
| apiKey           | 通用密钥                                | YOUR_API_KEY |
| articleId        | 文章的oId                               | 1645002736006                    |
| commentAnonymous | 是否匿名评论，是填写true，否填写false   | false                            |
| commentVisible   | 是否仅楼主可见，是填写true，否填写false | false                            |
| commentContent   | 评论原文（Markdown格式）                | hello world                      |

请求示例：

```bash
curl --request PUT 'https://fishpi.cn/comment/1646216549324' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","commentContent":"更新后的评论正文","commentVisible":false}'
```

响应：

| Key                  | 说明                                      | 示例      |
| -------------------- | ----------------------------------------- | --------- |
| code                 | `0` 表示成功                              | 0         |
| commentContent       | 更新后的评论内容，格式为 HTML             | `<p>...</p>` |
| commentRevisionCount | 更新后的历史版本数量；小于 2 时没有历史记录 | 2         |

##### 给评论点赞

`POST /vote/up/comment`

给评论点赞，再次点赞会取消。需要 apiKey；切换赞踩时同步更新计数，保存失败不改变投票结果。

请求：

| Key    | 说明      | 示例                             |
| ------ | --------- | -------------------------------- |
| apiKey | 通用密钥  | YOUR_API_KEY |
| dataId | 评论的oId | 1645002736006                    |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/vote/up/comment' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","dataId":"1645002736006"}'
```

响应：

| Key  | 说明                                                | 示例 |
| ---- | --------------------------------------------------- | ---- |
| code | 为0则成功                                           | 0    |
| type | 操作前的投票：-1 为未投票，0 为赞，1 为踩；原为赞时此次取消，原为踩时改赞 | -1 |

##### 给评论点踩

`POST /vote/down/comment`

给评论点踩，再次点踩会取消。需要 apiKey；切换赞踩时同步更新计数，保存失败不改变投票结果。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| dataId | 评论 ID | 1645002736006 |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/vote/down/comment' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","dataId":"1645002736006"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 为 0 则成功 | 0 |
| type | 操作前的投票：-1 为未投票，0 为赞，1 为踩；原为踩时此次取消，原为赞时改踩 | -1 |

##### 感谢评论

`POST /comment/thank`

**注意**：不能给自己点感谢！会报错，记得做处理哦。

感谢不能取消。普通评论会扣除15积分送给对方，匿名评论保留免转账规则；重复感谢不重复扣费，保存失败时不扣款。

请求：

| Key       | 说明      | 示例                             |
| --------- | --------- | -------------------------------- |
| apiKey    | 通用密钥  | YOUR_API_KEY |
| commentId | 评论的oId | 1645002736006                    |

请求示例：

```bash
curl --request POST 'https://fishpi.cn/comment/thank' \
  --header 'Content-Type: application/json' \
  --data '{"apiKey":"YOUR_API_KEY","commentId":"1645002736006"}'
```

响应：

| Key  | 说明      | 示例 |
| ---- | --------- | ---- |
| code | 为0则成功 | 0    |

##### 删除评论

`POST /comment/{评论的oId}/remove`

删除满足条件的本人评论，需要 apiKey。成功时收取原有删除费用；删除被拒绝或保存失败时不扣款。

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/comment/1636516552191/remove' \
  -H 'Content-Type: application/json' \
  -d '{"apiKey":"YOUR_API_KEY"}'
```

响应：

| Key  | 说明      | 示例 |
| ---- | --------- | ---- |
| code | 为0则成功 | 0    |
| commentId | 成功删除的评论 ID | 1636516552191 |

> 存在回复、赞踩、感谢或已被采纳的评论不能自行删除，积分不足时也会拒绝删除。

##### 获取帖子当前正在阅读的人数

`POST /api/article/heat/{articleId}`

> 注意：如果你注意到了 `/article-channel` 频道中有 `{"articleId":"1631779202219","type":"articleHeat","operation":"+"}` 这种消息的时候，operation是加号代表又来了一个阅读的人，减号代表走了一个阅读的人，可以和本API进行结合，实时展示共同阅读人数

请求：

| Key       | 说明      | 示例          |
| --------- | --------- | ------------- |
| articleId | 文章的oId | 1636516552191 |

响应：

| Key         | 说明     | 示例 |
| ----------- | -------- | ---- |
| articleHeat | 阅读人数 | 1    |

##### 获取帖子的Markdown原文

`GET /api/article/md/{articleId}`

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

获取文章接口返回的是渲染好的HTML，如果你需要渲染数学公式或者有更多样式要求，建议获取Markdown原文进行处理。

#### 模块：帖子历史版本

##### 获取帖子历史版本列表

`GET /article/<id>/revisions/list?apiKey=<Key>`

获取指定帖子的历史版本列表。该接口只返回版本 Id、时间、作者等元数据，不返回标题和正文。

请求：

| Key    | 说明                       | 示例                             |
| ------ | -------------------------- | -------------------------------- |
| id     | 帖子 Id，本参数为 URL 参数 | 1636516552191                    |
| apiKey | 通用密钥                   | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/article/1636516552191/revisions/list?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0'
```

响应：

| Key                          | 说明                                    | 示例                |
| ---------------------------- | --------------------------------------- | ------------------- |
| code                         | 为 0 则成功                             | 0                   |
| msg                          | 错误信息                                | 文章不存在          |
| revisions                    | 历史版本列表                            | `[ ... ]`           |
| revisions[].revisionId       | 历史版本 Id，`current` 表示当前帖子内容 | 1636516552191       |
| revisions[].revisionTime     | 历史版本时间戳，单位毫秒                | 1636516552191       |
| revisions[].revisionTimeStr  | 历史版本时间                            | 2021-11-10 11:55:52 |
| revisions[].revisionAuthorId | 修改者用户 Id                           | 1630512345670       |
| revisions[].revisionIndex    | 历史版本序号                            | 1                   |
| revisions[].current          | 是否为当前帖子内容                      | false               |

响应示例：

```json
{
  "code": 0,
  "revisions": [
    {
      "revisionId": "1636516552191",
      "revisionTime": 1636516552191,
      "revisionTimeStr": "2021-11-10 11:55:52",
      "revisionAuthorId": "1630512345670",
      "revisionIndex": 1,
      "current": false
    },
    {
      "revisionId": "current",
      "revisionTime": 1636519999999,
      "revisionTimeStr": "2021-11-10 12:53:19",
      "revisionAuthorId": "1630512345670",
      "revisionIndex": 2,
      "current": true
    }
  ]
}
```

##### 获取帖子指定历史版本

`GET /article/<id>/revisions/<revisionId>?apiKey=<Key>`

获取指定帖子的某个历史版本标题和正文。

请求：

| Key        | 说明                                                              | 示例                             |
| ---------- | ----------------------------------------------------------------- | -------------------------------- |
| id         | 帖子 Id，本参数为 URL 参数                                        | 1636516552191                    |
| revisionId | 历史版本 Id，取自历史版本列表接口；传`current` 可读取当前帖子内容 | 1636516552191                    |
| apiKey     | 通用密钥                                                          | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/article/1636516552191/revisions/1636516552191?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0'
```

响应：

| Key                                  | 说明                     | 示例                        |
| ------------------------------------ | ------------------------ | --------------------------- |
| code                                 | 为 0 则成功              | 0                           |
| msg                                  | 错误信息                 | 历史版本不存在              |
| revision                             | 历史版本内容             | `{ ... }`                   |
| revision.revisionId                  | 历史版本 Id              | 1636516552191               |
| revision.revisionTime                | 历史版本时间戳，单位毫秒 | 1636516552191               |
| revision.revisionTimeStr             | 历史版本时间             | 2021-11-10 11:55:52         |
| revision.revisionData                | 历史版本数据             | `{ ... }`                   |
| revision.revisionData.articleTitle   | 帖子标题                 | 摸鱼派社区开放 API 使用文档 |
| revision.revisionData.articleContent | 帖子正文                 | Markdown 或 HTML 内容       |

响应示例：

```json
{
  "code": 0,
  "revision": {
    "revisionId": "1636516552191",
    "revisionTime": 1636516552191,
    "revisionTimeStr": "2021-11-10 11:55:52",
    "revisionData": {
      "articleTitle": "摸鱼派社区开放 API 使用文档",
      "articleContent": "帖子正文内容"
    }
  }
}
```

#### 模块：评论历史版本

##### 获取评论历史版本

`GET /comment/<id>/revisions?apiKey=<Key>`

获取指定评论的历史版本列表。该接口一次返回该评论的所有历史正文。

请求：

| Key    | 说明                       | 示例                             |
| ------ | -------------------------- | -------------------------------- |
| id     | 评论 Id，本参数为 URL 参数 | 1636516552191                    |
| apiKey | 通用密钥                   | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/comment/1636516552191/revisions?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0'
```

响应：

| Key                                     | 说明                       | 示例          |
| --------------------------------------- | -------------------------- | ------------- |
| code                                    | 为 0 则成功                | 0             |
| revisions                               | 历史版本列表               | `[ ... ]`     |
| revisions[].oId                         | 历史版本 Id                | 1636516552191 |
| revisions[].revisionDataId              | 评论 Id                    | 1636516552191 |
| revisions[].revisionDataType            | 历史版本类型，`1` 表示评论 | 1             |
| revisions[].revisionAuthorId            | 修改者用户 Id              | 1630512345670 |
| revisions[].revisionData                | 历史版本数据               | `{ ... }`     |
| revisions[].revisionData.commentContent | 评论正文                   | 评论内容      |

响应示例：

```json
{
  "code": 0,
  "revisions": [
    {
      "oId": "1636516552191",
      "revisionDataId": "1636516552191",
      "revisionDataType": 1,
      "revisionAuthorId": "1630512345670",
      "revisionData": {
        "commentContent": "第一版评论内容"
      }
    },
    {
      "oId": "1636516666666",
      "revisionDataId": "1636516552191",
      "revisionDataType": 1,
      "revisionAuthorId": "1630512345670",
      "revisionData": {
        "commentContent": "第二版评论内容"
      }
    }
  ]
}
```

说明：

- 该接口需要登录权限，也支持通过 `apiKey` 调用。
- 仅目标文章和评论可见范围均允许当前用户查看时返回历史内容；讨论帖还会校验参与权限。
- 当当前评论内容与最后一个已存历史版本不一致时，响应末尾可能追加当前评论内容。

#### 专栏

##### 最新专栏

`GET /api/columns/latest?size=12`

获取首页「最新专栏」货架，按专栏更新时间倒序。

请求：

| Key    | 说明                       | 示例         |
| ------ | -------------------------- | ------------ |
| size   | 返回条数，默认 12，最大 12 | 12           |
| apiKey | 通用密钥（可选）           | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/columns/latest?size=12'
```

响应：

| Key                         | 说明                       | 示例        |
| --------------------------- | -------------------------- | ----------- |
| code                        | 0 成功，-1 失败            | 0           |
| data                        | 专栏卡片数组               | `[ ... ]`   |
| - columnId                  | 专栏 Id                    | 1770000...  |
| - columnTitle               | 专栏名称                   | 我的专栏    |
| - columnCoverURL            | 封面图地址                 | https://..  |
| - columnHasCover            | 是否设置自定义封面         | true        |
| - columnAuthorName          | 专栏作者用户名             | imlinha...  |
| - columnArticleCount        | 专栏章节数                 | 19          |
| - columnUpdateTimeStr       | 最近更新时间               | 2026-10-07  |
| - latestChapter             | 最新章节                   | `{ ... }`   |
| -- articleId                | 章节帖子 Id                | 1630...     |
| -- articlePermalink         | 章节帖子链接               | /article/x  |
| -- chapterNo                | 章节序号                   | 19          |
| -- articleTitle             | 章节标题                   | 示例文章 |
| - secondLatestChapter       | 第二新章节，结构同上       | `{ ... }`   |

##### 热门专栏

`GET /api/columns/hot?size=12`

获取首页「热门专栏」货架，按章节数和点赞活跃度排序。参数与响应结构同最新专栏。

##### 我的专栏

`GET /api/columns/mine?size=100&apiKey=<Key>`

获取当前用户自己的专栏列表，用于长文章发帖页选择专栏和专栏管理。需要 apiKey。

请求：

| Key    | 说明                         | 示例         |
| ------ | ---------------------------- | ------------ |
| size   | 返回条数，默认 100，最大 100 | 100          |
| apiKey | 通用密钥                     | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/columns/mine?apiKey=YOUR_API_KEY'
```

响应：

| Key                   | 说明                 | 示例       |
| --------------------- | -------------------- | ---------- |
| code                  | 0 成功，-1 失败      | 0          |
| data                  | 专栏数组             | `[ ... ]`  |
| - oId                 | 专栏 Id              | 1770000... |
| - columnTitle         | 专栏名称             | 我的专栏   |
| - columnArticleCount  | 章节数               | 5          |
| - columnCoverURL      | 封面图地址           | https://.. |
| - columnHasCover      | 是否设置自定义封面   | true       |

##### 专栏详情

`GET /api/columns/{columnId}`

获取专栏详情：名称、简介、章节数和作者信息。

请求：

| Key      | 说明                     | 示例         |
| -------- | ------------------------ | ------------ |
| columnId | 专栏 Id，本参数为 URL 参数 | 1770000000000 |
| apiKey   | 通用密钥（可选）         | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/columns/1770000000000'
```

响应：

| Key                  | 说明                 | 示例        |
| -------------------- | -------------------- | ----------- |
| code                 | 0 成功，-1 失败      | 0           |
| msg                  | 错误信息             | 专栏不存在  |
| data                 | 专栏详情             | `{ ... }`   |
| - columnId           | 专栏 Id              | 1770000...  |
| - columnTitle        | 专栏名称             | 我的专栏    |
| - columnDescription  | 专栏简介（暂不支持） |             |
| - columnArticleCount | 章节数               | 19          |
| - author             | 作者信息             | `{ ... }`   |
| -- userName          | 用户名               | example_user |
| -- userNickname      | 昵称                  | 示例用户 |
| -- userAvatarURL     | 头像地址             | https://example.com/avatar.png |

##### 专栏章节列表

`GET /api/columns/{columnId}/articles?p=1&size=20`

分页获取专栏下的章节帖子，按章节序号正序。

请求：

| Key      | 说明                       | 示例          |
| -------- | -------------------------- | ------------- |
| columnId | 专栏 Id，本参数为 URL 参数 | 1770000000000 |
| p        | 页码，默认 1               | 1             |
| size     | 每页条数，默认 20，最大 100 | 20           |
| apiKey   | 通用密钥（可选）           | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/columns/1770000000000/articles?p=1&size=20'
```

响应：

| Key                             | 说明                     | 示例       |
| ------------------------------- | ------------------------ | ---------- |
| code                            | 0 成功，-1 失败          | 0          |
| data                            | 章节列表与分页           | `{ ... }`  |
| - articles                      | 章节数组                 | `[ ... ]`  |
| -- articleId                    | 帖子 Id                  | 1630...    |
| -- articlePermalink             | 帖子链接                 | /article/x |
| -- chapterNo                    | 章节序号                 | 1          |
| -- articleTitle                 | 章节标题                 | 示例文章 |
| -- articleCreateTime            | 发布时间                 | 2026-10-01 |
| - pagination                    | 分页信息                 | `{ ... }`  |
| -- paginationPageCount          | 总页数                   | 1          |
| -- paginationRecordCount        | 总记录数                 | 19         |

> 超出范围的页码返回空数组。

##### 更新专栏封面

`POST /api/columns/{columnId}/cover`

专栏作者更新自己专栏的封面图地址。传空字符串会清空封面，清空后页面使用默认封面。

请求：

| Key            | 说明                                             | 示例                             |
| -------------- | ------------------------------------------------ | -------------------------------- |
| columnId       | 专栏 Id，本参数为 URL 参数                       | 1770000000000                    |
| apiKey         | 通用密钥                                         | YOUR_API_KEY |
| columnCoverURL | 封面图地址，支持站内路径或 HTTP/HTTPS，最长 1024 | https://example.com/image.png  |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/columns/1770000000000/cover' \
--header 'Content-Type: application/json' \
--data-raw '{"apiKey":"YOUR_API_KEY","columnCoverURL":"https://example.com/image.png"}'
```

响应：

| Key                | 说明                 | 示例                       |
| ------------------ | -------------------- | -------------------------- |
| code               | 0成功/-1失败         | 0                          |
| msg                | 错误信息             | 专栏不存在或无权限操作     |
| data               | 响应数据             | `{...}`                    |
| - column           | 更新后的专栏数据     | `{...}`                    |
| -- oId             | 专栏 Id              | 1770000000000              |
| -- columnTitle     | 专栏名称             | 我的专栏                   |
| -- columnCoverURL  | 封面图地址           | https://example.com/image.png |
| -- columnHasCover  | 是否设置了自定义封面 | true                       |

#### 专栏管理

均需 apiKey，仅专栏作者本人可操作。

##### 重命名专栏

`POST /api/columns/{columnId}/rename`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| columnId | 专栏 Id，本参数为 URL 参数 | 1770000000000 |
| columnTitle | 新专栏名称，1-64 字符 | 我的新专栏 |

响应：`code` 为 0 时 `data.column` 为更新后的专栏。

##### 调整专栏顺序

`POST /api/columns/order`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| columnIds | 本人的全部专栏 Id，按期望顺序排列 | `["1770000000001","1770000000000"]` |

响应：通用 `code/msg`。排序后 `GET /api/columns/mine` 按新顺序返回。

##### 删除专栏

`POST /api/columns/{columnId}/remove`

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| columnId | 专栏 Id，本参数为 URL 参数 | 1770000000000 |

响应：通用 `code/msg`。

> 专栏下还有章节时拒绝删除，需先把章节移出专栏。

#### 清风明月

##### 获取清风明月列表

`GET /api/breezemoons`

请求：

| Key  | 说明                                                                               | 示例 |
| ---- | ---------------------------------------------------------------------------------- | ---- |
| p    | 页码（第几页）                                                                     | 1    |
| size | 每页显示多少条结果（可能由于部分用户权限设置，最终显示条数低于该结果，属正常情况） | 20   |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/breezemoons?p=1&size=20' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应：

| Key                              | 说明                               | 示例      |
| -------------------------------- | ---------------------------------- | --------- |
| code                             | 为0则获取成功                      | 0         |
| breezemoons                      | 数据列表                           | `[ ... ]` |
| - breezemoonAuthorName           | 发布者用户名                       |           |
| - breezemoonUpdated              | 最后更新时间                       |           |
| - oId                            | 清风明月ID                         |           |
| - breezemoonCreated              | 创建时间                           |           |
| - breezemoonAuthorThumbnailURL48 | 发布者头像URL                      |           |
| - timeAgo                        | 发布时间                           |           |
| - breezemoonContent              | 正文（渲染后 HTML）              |           |
| - breezemoonContentRaw           | 正文原始 Markdown（新增）        |           |
| - breezemoonCreateTime           | 创建时间                           |           |
| - breezemoonCity                 | 发布城市（可能为空，请注意做判断） |           |

##### 发布清风明月

`POST /breezemoon`

请求：

| Key               | 说明         | 示例                             |
| ----------------- | ------------ | -------------------------------- |
| apiKey            | 通用密钥     | YOUR_API_KEY |
| breezemoonContent | 清风明月正文 | helloworld                       |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/breezemoon' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--header 'Content-Type: application/json' \
--data-raw '{
 "apiKey":"YOUR_API_KEY",
 "breezemoonContent":"helloworld"
}'
```

响应：

| Key  | 说明        | 示例 |
| ---- | ----------- | ---- |
| code | 为 0 则成功 | 0    |
| msg  | 错误消息    |      |

##### 获取指定用户的清风明月列表

`GET /api/user/{userName}/breezemoons`

请求：

| Key      | 说明                                                                               | 示例    |
| -------- | ---------------------------------------------------------------------------------- | ------- |
| p        | 页码（第几页）                                                                     | 1       |
| size     | 每页显示多少条结果（可能由于部分用户权限设置，最终显示条数低于该结果，属正常情况） | 20      |
| userName | 用户名（本参数为URL参数，请注意）                                                  | example_user |

#### 帖子与聊天室表情回应


20260421更新功能：你可以在帖子、评论、聊天室消息里面贴emoji，该功能同时支持第三方客户端，相关的API全部在此分类中。

##### Emoji Reaction 返回结构说明

以下涉及 reaction 的读取接口和写入接口，都会用到同一套返回结构。

响应中的 **reactionSummary** 每一项结构如下：

| Key           | 说明                         | 示例                           |
| ------------- | ---------------------------- | ------------------------------ |
| value         | 表情值                       | **thumbsup**                   |
| emoji         | 表情字符                     | **:+1:**                       |
| count         | 该表情当前总数               | **1**                          |
| selected      | 当前登录用户是否已选中该表情 | **true**                       |
| users         | 点过该表情的用户显示名列表   | **["阿达 (adlered)"]**         |
| userDetails   | 点过该表情的用户详情列表     | **[{...}]**                    |
| - userName    | 用户名                       | **adlered**                    |
| - displayName | 显示名                       | **阿达 (adlered)**             |
| - avatarURL   | 头像地址                     | **https://example.com/image.png |

**currentUserReaction** 表示当前登录用户自己选中的表情值，没有则为空字符串 **""**。

注意：再次发送相同的 **value** 表示取消该表情；发送不同的 **value** 表示切换到新的表情。

##### 帖子：获取指定帖子（补充）

**GET /api/article/{articleId}**

匿名可读；仅当作者关闭"匿名查看"时匿名请求返回错误，携带 `apiKey` 不受影响。评论排序支持 query 参数 `m`：`0` 按时间正序（默认）、`1` 按时间倒序；不传时沿用登录用户偏好。

响应中的 **data** 新增以下字段：

| Key               | 说明                                          | 示例        |
| ----------------- | --------------------------------------------- | ----------- |
| relevantArticles  | 相关帖子列表（轻量字段：oId、标题、链接等）   | **[ ... ]** |
| previousArticle   | 上一篇（`{oId, articleId, articleTitle, articlePermalink}`，无则为 null） | `{ ... }` |
| nextArticle       | 下一篇（结构同上，无则为 null）               | `{ ... }`   |

响应中的 **data.article** 新增以下字段：

| Key                 | 说明                                                   | 示例         |
| ------------------- | ------------------------------------------------------ | ------------ |
| reactionSummary     | 帖子当前的表情汇总                                     | **[ ... ]**  |
| currentUserReaction | 当前登录用户在该帖子上已选择的表情值，没有则为空字符串 | **thumbsup** |

##### 帖子：获取帖子的评论列表（补充）

**GET /api/comment/{articleId}?p=<page>**

接口本身不变，响应中的每个评论对象新增以下字段：

| Key                 | 说明                                                   | 示例        |
| ------------------- | ------------------------------------------------------ | ----------- |
| reactionSummary     | 该评论当前的表情汇总                                   | **[ ... ]** |
| currentUserReaction | 当前登录用户在该评论上已选择的表情值，没有则为空字符串 | **heart**   |

##### 帖子：给帖子添加表情

**POST /article/reaction**

给指定帖子添加一个表情 reaction。

请求：

| Key       | 说明                               | 示例                                 |
| --------- | ---------------------------------- | ------------------------------------ |
| apiKey    | 通用密钥                           | **YOUR_API_KEY** |
| articleId | 帖子的 oId                         | **1636516552191**                    |
| groupType | reaction 分组，目前固定为**emoji** | **emoji**                            |
| value     | 表情值                             | **thumbsup**                         |

响应：

| Key                   | 说明                                           | 示例                 |
| --------------------- | ---------------------------------------------- | -------------------- |
| code                  | 为**0** 则成功，为 **-1** 则失败               | **0**                |
| msg                   | 错误信息                                       | **暂不支持该 emoji** |
| data                  | 操作结果                                       | **{ ... }**          |
| - targetId            | 目标对象 oId                                   | **1636516552191**    |
| - targetType          | 目标类型                                       | **article**          |
| - groupType           | reaction 分组                                  | **emoji**            |
| - currentUserReaction | 当前登录用户最终选中的表情值，没有则为空字符串 | **thumbsup**         |
| - summary             | 当前帖子最新的表情汇总                         | **[ ... ]**          |

##### 帖子：给评论添加表情

**POST /comment/reaction**

给指定评论添加一个表情 reaction。

请求：

| Key       | 说明                               | 示例                                 |
| --------- | ---------------------------------- | ------------------------------------ |
| apiKey    | 通用密钥                           | **YOUR_API_KEY** |
| commentId | 评论的 oId                         | **1645002736006**                    |
| groupType | reaction 分组，目前固定为**emoji** | **emoji**                            |
| value     | 表情值                             | **heart**                            |

响应：

| Key                   | 说明                                           | 示例              |
| --------------------- | ---------------------------------------------- | ----------------- |
| code                  | 为**0** 则成功，为 **-1** 则失败               | **0**             |
| msg                   | 错误信息                                       | **评论不存在**    |
| data                  | 操作结果                                       | **{ ... }**       |
| - targetId            | 目标对象 oId                                   | **1645002736006** |
| - targetType          | 目标类型                                       | **comment**       |
| - groupType           | reaction 分组                                  | **emoji**         |
| - currentUserReaction | 当前登录用户最终选中的表情值，没有则为空字符串 | **heart**         |
| - summary             | 当前评论最新的表情汇总                         | **[ ... ]**       |

##### 聊天室：聊天历史消息（补充）

**GET /chat-room/more?page=<page>&type=<type>**

接口本身不变，响应中的每条聊天消息对象新增以下字段：

| Key                 | 说明                                                       | 示例        |
| ------------------- | ---------------------------------------------------------- | ----------- |
| reactionSummary     | 该聊天消息当前的表情汇总                                   | **[ ... ]** |
| currentUserReaction | 当前登录用户在该聊天消息上已选择的表情值，没有则为空字符串 | **hundred** |

##### 聊天室：给聊天室消息添加表情

**POST /chat-room/reaction**

给指定聊天室消息添加一个表情 reaction。

请求：

| Key       | 说明                               | 示例                                 |
| --------- | ---------------------------------- | ------------------------------------ |
| apiKey    | 通用密钥                           | **YOUR_API_KEY** |
| oId       | 聊天消息的 oId                     | **1776756136925**                    |
| groupType | reaction 分组，目前固定为**emoji** | **emoji**                            |
| value     | 表情值                             | **fire**                             |

响应：

| Key                   | 说明                                           | 示例               |
| --------------------- | ---------------------------------------------- | ------------------ |
| code                  | 为**0** 则成功，为 **-1** 则失败               | **0**              |
| msg                   | 错误信息                                       | **聊天消息不存在** |
| data                  | 操作结果                                       | **{ ... }**        |
| - targetId            | 目标对象 oId                                   | **1776756136925**  |
| - targetType          | 目标类型                                       | **chat**           |
| - groupType           | reaction 分组                                  | **emoji**          |
| - currentUserReaction | 当前登录用户最终选中的表情值，没有则为空字符串 | **fire**           |
| - summary             | 当前聊天消息最新的表情汇总                     | **[ ... ]**        |

##### 可用 emoji 值

当前服务端支持以下 **value**：

| value         | emoji                  | 含义               |
| ------------- | ---------------------- | ------------------ |
| `thumbsup`    | :+1:                   | 赞                 |
| `plus`        | :heavy_plus_sign:1️⃣ | +1 / 同意 / 我也是 |
| `thumbsdown`  | :-1:                   | 反对 / 不喜欢      |
| `check`       | :white_check_mark:     | 对 / 正确 / 通过   |
| `cross`       | :x:                    | 错 / 否 / 不通过   |
| `star`        | :star:️               | 收藏 / 亮眼 / 很棒 |
| `heart`       | :heart:️️            | 喜欢 / 支持        |
| `fire`        | :fire:                 | 热门 / 很强        |
| `party`       | :tada:                 | 庆祝               |
| `laugh`       | :joy:                  | 好笑               |
| `wow`         | :open_mouth:           | 惊讶               |
| `clap`        | :clap:                 | 鼓掌 / 认可        |
| `hundred`     | :100:                  | 满分 / 非常认可    |
| `rocket`      | :rocket:               | 起飞 / 冲          |
| `salute`      | :vulcan_salute:        | 致意 / 打招呼      |
| `handshake`   | :handshake:            | 握手 / 达成一致    |
| `raisedhands` | :raised_hands:         | 赞成 / 欢呼        |
| `mindblown`   | :exploding_head:       | 震惊 / 太强了      |
| `thinking`    | :thinking:             | 思考 / 存疑        |
| `eyes`        | :eyes:                 | 围观 / 关注        |
| `cry`         | :cry:                  | 难过 / 共情        |
| `angry`       | :rage:                 | 生气 / 不满        |
| `pray`        | :pray:                 | 祈祷 / 拜托 / 感谢 |
| `brokenheart` | :broken_heart:         | 破防 / 难受        |
| `heartonfire` | :heart:️️‍:fire:    | 上头 / 强烈喜欢    |
| `skull`       | :skull:                | 笑死 / 绝了        |
| `clown`       | :clown_face:           | 小丑 / 离谱        |
| `poop`        | :hankey:               | 拉胯 / 吐槽        |

##### 聊天室 WebSocket 新增消息类型

已连接聊天室 WebSocket 的客户端，除了现有消息外，还会收到一个新的消息类型：

**type = chatReaction**

响应：

| Key           | 说明                                               | 示例              |
| ------------- | -------------------------------------------------- | ----------------- |
| type          | 固定为**chatReaction**                             | **chatReaction**  |
| oId           | 聊天消息的 oId                                     | **1776756136925** |
| targetType    | 目标类型                                           | **chat**          |
| groupType     | reaction 分组                                      | **emoji**         |
| summary       | 该聊天消息最新的表情汇总                           | **[ ... ]**       |
| actorUserId   | 本次触发操作的用户 id                              | **1776745143000** |
| actorReaction | 该用户本次操作后最终选中的表情值，没有则为空字符串 | **fire**          |

##### 帖子页 **/article-channel** 新增消息类型

`WSS /article-channel`

如果客户端已经接入文章页 WebSocket 频道 **/article-channel**，还需要额外处理以下两种增量消息。

第一种：

**type = articleReaction**

响应：

| Key           | 说明                                               | 示例                |
| ------------- | -------------------------------------------------- | ------------------- |
| type          | 固定为**articleReaction**                          | **articleReaction** |
| articleId     | 帖子的 oId                                         | **1636516552191**   |
| targetId      | 目标对象 oId                                       | **1636516552191**   |
| targetType    | 目标类型                                           | **article**         |
| groupType     | reaction 分组                                      | **emoji**           |
| summary       | 当前帖子最新的表情汇总                             | **[ ... ]**         |
| actorUserId   | 本次触发操作的用户 id                              | **1776745143000**   |
| actorReaction | 该用户本次操作后最终选中的表情值，没有则为空字符串 | **thumbsup**        |

第二种：

**type = commentReaction**

响应：

| Key           | 说明                                               | 示例                |
| ------------- | -------------------------------------------------- | ------------------- |
| type          | 固定为**commentReaction**                          | **commentReaction** |
| articleId     | 所属帖子的 oId                                     | **1636516552191**   |
| commentId     | 评论的 oId                                         | **1645002736006**   |
| targetId      | 目标对象 oId                                       | **1645002736006**   |
| targetType    | 目标类型                                           | **comment**         |
| groupType     | reaction 分组                                      | **emoji**           |
| summary       | 当前评论最新的表情汇总                             | **[ ... ]**         |
| actorUserId   | 本次触发操作的用户 id                              | **1776745143000**   |
| actorReaction | 该用户本次操作后最终选中的表情值，没有则为空字符串 | **heart**           |

未适配的旧客户端可以直接忽略 **chatReaction**、**articleReaction**、**commentReaction** 这三种新增消息类型，不会影响现有消息收发。

### 消息与聊天室

#### 聊天室

##### 获取发送弹幕的价格

`GET /chat-room/barrager/get`

##### 连接聊天室

##### 请注意：连接聊天室的内容已被废弃，请跳转至：https://fishpi.cn/article/1733591297543

`WSS /chat-room-channel?apiKey=<Key>`

聊天室接收消息的WebSocket

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

事件处理：

| Event   | 说明                                       |
| ------- | ------------------------------------------ |
| open    | 连接打开，定时每 3 分钟发送`-hb-`          |
| close   | 连接关闭                                   |
| error   | 连接出错，需重新连接                       |
| message | 收到消息，内容为 JSON 字符串，需自行序列号 |

消息结构：

| Key                       | 所属类型        | 说明                                                                                                   | 示例                                              |
| ------------------------- | --------------- | ------------------------------------------------------------------------------------------------------ | ------------------------------------------------- |
| type                      | all             | 消息类型online(在线) / discussChanged(话题变更) / revoke(撤回) / msg(聊天) / redPacketStatus(红包领取) | msg                                               |
| 在线消息                  |                 |                                                                                                        |                                                   |
| onlineChatCnt             | online          | 本次广播的有效在线账号数，按账号去重，包含有效的 V3 聊天订阅                                                 | 35                                                |
| users                     | online          | 本次广播的在线用户列表，不受资料在线状态设置影响                                                           | `[ ... ]`                                         |
| - homePage                | online          | 用户首页                                                                                               | https://fishpi.cn/member/...                      |
| - userAvatarURL           | online          | 用户头像                                                                                               | https://...                                       |
| - userName                | online          | 用户名                                                                                                 | adlered                                           |
| 话题变更                  |                 |                                                                                                        |                                                   |
| - newDiscuss              | discussChanged  | 新的话题内容                                                                                           | 今天上班吗                                        |
| 聊天消息                  |                 |                                                                                                        |                                                   |
| oId                       | msg             | 消息 Id                                                                                                | 1640074796395                                     |
| time                      | msg             | 发布时间                                                                                               | 2021-12-21 16:19:56                               |
| client                    | msg             | 客户端来源                                                                                             | Web/Latest                                        |
| userName                  | msg             | 用户名                                                                                                 | adlered                                           |
| userNickname              | msg             | 昵称                                                                                                   | 陈辉                                              |
| userAvatarURL             | msg             | 用户头像                                                                                               | https://...                                       |
| sysMetal                  | msg             | 徽章列表, JSON**字符串**                                                                               | `{ ... }`                                         |
| - list                    | msg - sysMetal  | 徽章列表数据                                                                                           | `[ ... ]`                                         |
| -- attr                   | msg - sysMetal  | 徽章数据，包含徽章图地址`url`, 背景色 `backcolor`, 前景色 `fontcolor`                                  | url=https://...&backcolor=b91c22&fontcolor=ffffff |
| -- name                   | msg - sysMetal  | msg                                                                                                    | 徽章名称                                          |
| -- description - sysMetal | 徽章描述        | 摸鱼派官方开发组成员                                                                                   |                                                   |
| -- data                   | msg - sysMetal  | 徽章数据                                                                                               | 无                                                |
| content                   | msg             | 消息内容，HTML 格式，如果是红包，则是 JSON                                                             | `+1` 或 `{...}`                                   |
| - msg                     | msg - redPacket | 红包祝福语                                                                                             | 摸鱼者，事竟成！                                  |
| - recivers                | msg - redPacket | 红包接收者用户名，专属红包有效                                                                         | [ ... ]                                           |
| - msgType                 | msg - redPacket | 固定 redPacket                                                                                         | redPacket                                         |
| - money                   | msg - redPacket | 红包积分                                                                                               | 32                                                |
| - count                   | msg - redPacket | 红包个数                                                                                               | 2                                                 |
| - type                    | msg - redPacket | 红包类型                                                                                               | random                                            |
| - got                     | msg - redPacket | 已领取个数                                                                                             | 1                                                 |
| - who                     | msg - redPacket | 已领取者信息                                                                                           | `[ ... ]`                                         |
| -- userName               | msg - redPacket | 用户名                                                                                                 | dannio                                            |
| -- avatar                 | msg - redPacket | 用户头像                                                                                               | https://...                                       |
| -- userMoney - redPacket  | msg             | 领取到的积分                                                                                           | 23                                                |
| -- time                   | msg - redPacket | 领取时间                                                                                               | 2021-12-21 16:26:43                               |
| md                        | msg             | 消息内容，Markdown 格式，红包消息无此栏位                                                              | `![image.png](https://...)`                       |
| 撤回消息                  |                 |                                                                                                        |                                                   |
| oId                       | revoke          | 撤回消息的 Id                                                                                          | 1640076642484                                     |
| 红包领取消息              |                 |                                                                                                        |                                                   |
| oId                       | redPacketStatus | 消息 Id                                                                                                | 1640075201124                                     |
| count                     | redPacketStatus | 红包个数                                                                                               | 2                                                 |
| got                       | redPacketStatus | 已领取个数                                                                                             | 1                                                 |
| whoGive                   | redPacketStatus | 发送者用户名                                                                                           | adlered                                           |
| whoGot                    | redPacketStatus | 领取者用户名                                                                                           | hewei                                             |

##### 聊天历史消息

`GET /chat-room/more?apiKey=<Key>&page=<page>`

获取更多聊天信息

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| page   | 頁碼     | 1                                |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/chat-room/more?page=1&apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key             | 说明                                                                  | 示例                                              |
| --------------- | --------------------------------------------------------------------- | ------------------------------------------------- |
| code            | 为 0 则密钥有效，为 -1 则密钥无效                                     | 0                                                 |
| msg             | 错误信息                                                              |                                                   |
| data            | 消息列表                                                              | `[ ... ]`                                         |
| - oId           | 消息 Id                                                               | 1640074796395                                     |
| - time          | 发布时间                                                              | 2021-12-21 16:19:56                               |
| - userName      | 用户名                                                                | example_user |
| - userNickname  | 昵称                                                                  | 示例用户 |
| - userAvatarURL | 用户头像                                                              | https://example.com/avatar.png |
| - client        | 客户端来源                                                            | Web/Latest                                        |
| - sysMetal      | 徽章列表, JSON**字符串**                                              | `{ ... }`                                         |
| -- list         | 徽章列表数据                                                          | `[ ... ]`                                         |
| --- attr        | 徽章数据，包含徽章图地址`url`, 背景色 `backcolor`, 前景色 `fontcolor` | url=https://...&backcolor=b91c22&fontcolor=ffffff |
| --- name        | 徽章名称                                                              | Operator                                          |
| --- description | 徽章描述                                                              | 摸鱼派官方开发组成员                              |
| --- data        | 徽章数据                                                              | 无                                                |
| - content       | 消息内容，HTML 格式，如果是红包，则是 JSON                            | `+1` 或 `{...}`                                   |
| -- msg          | 红包祝福语                                                            | 摸鱼者，事竟成！                                  |
| -- recivers     | 红包接收者用户名，专属红包有效                                        | [ ... ]                                           |
| -- msgType      | 固定 redPacket                                                        | redPacket                                         |
| -- money        | 红包积分                                                              | 32                                                |
| -- count        | 红包个数                                                              | 2                                                 |
| -- type         | 红包类型                                                              | random                                            |
| -- got          | 已领取个数                                                            | 1                                                 |
| -- who          | 已领取者信息                                                          | `[ ... ]`                                         |
| --- userName    | 用户名                                                                | example_user |
| --- avatar      | 用户头像                                                              | https://...                                       |
| --- userMoney   | 领取到的积分                                                          | 23                                                |
| --- time        | 领取时间                                                              | 2021-12-21 16:26:43                               |

`GET /chat-room/getMessage`

通过聊天消息的oId获取前后消息，避免重复的问题，也可以用于快捷跳转至某条消息

**注意：使用本接口必须已经登录或填写正确的apiKey，否则将返回401**

请求：

| Key    | 说明                                                                                          | 示例                             |
| ------ | --------------------------------------------------------------------------------------------- | -------------------------------- |
| apiKey | 通用密钥                                                                                      | YOUR_API_KEY |
| oId    | 消息oId                                                                                       | 1650609438569                    |
| size   | 显示消息个数（不包括当mode为0时实际个数乘以2）                                                | 25                               |
| mode   | mode = 0 显示本条及之前、之后的消息mode = 1 显示本条及之前的消息mode = 2 显示本条及之后的消息 | 0                                |

响应：

| Key             | 说明                                                                  | 示例                                              |
| --------------- | --------------------------------------------------------------------- | ------------------------------------------------- |
| code            | 为 0 则密钥有效，为 -1 则密钥无效                                     | 0                                                 |
| msg             | 错误信息                                                              |                                                   |
| data            | 消息列表                                                              | `[ ... ]`                                         |
| - oId           | 消息 Id                                                               | 1640074796395                                     |
| - time          | 发布时间                                                              | 2021-12-21 16:19:56                               |
| - userName      | 用户名                                                                | example_user |
| - userNickname  | 昵称                                                                  | 示例用户 |
| - userAvatarURL | 用户头像                                                              | https://example.com/avatar.png |
| - sysMetal      | 徽章列表, JSON**字符串**                                              | `{ ... }`                                         |
| -- list         | 徽章列表数据                                                          | `[ ... ]`                                         |
| --- attr        | 徽章数据，包含徽章图地址`url`, 背景色 `backcolor`, 前景色 `fontcolor` | url=https://...&backcolor=b91c22&fontcolor=ffffff |
| --- name        | 徽章名称                                                              | Operator                                          |
| --- description | 徽章描述                                                              | 摸鱼派官方开发组成员                              |
| --- data        | 徽章数据                                                              | 无                                                |
| - content       | 消息内容，HTML 格式，如果是红包，则是 JSON                            | `+1` 或 `{...}`                                   |
| -- msg          | 红包祝福语                                                            | 摸鱼者，事竟成！                                  |
| -- recivers     | 红包接收者用户名，专属红包有效                                        | [ ... ]                                           |
| -- msgType      | 固定 redPacket                                                        | redPacket                                         |
| -- money        | 红包积分                                                              | 32                                                |
| -- count        | 红包个数                                                              | 2                                                 |
| -- type         | 红包类型                                                              | random                                            |
| -- got          | 已领取个数                                                            | 1                                                 |
| -- who          | 已领取者信息                                                          | `[ ... ]`                                         |
| --- userName    | 用户名                                                                | example_user |
| --- avatar      | 用户头像                                                              | https://...                                       |
| --- userMoney   | 领取到的积分                                                          | 23                                                |
| --- time        | 领取时间                                                              | 2021-12-21 16:26:43                               |

> 旧版 `/chat-room/more` 和 `/chat-room/getMessage` 的消息可包含已保存的 `petStatus` 和 `tail` 对象，字段与 V3 消息中的同名字段一致。旧版 WebSocket 的普通 `msg` 消息也可携带这些字段。旧版发送可记录宠物快照，但小尾巴只由 V3 发送生成。旧版只读取并显示已保存的小尾巴，正文和 `md` 保持独立。

##### 发送消息

`POST /chat-room/send`

发送聊天室消息

> 普通消息确认保存成功后才返回成功；保存出错或连接中断时，请先刷新聊天记录确认结果，避免直接重发造成重复消息。

请求：

> <sup>*</sup> 如果是发送红包，则需要发送 `[redpacket]{...}[/redpacket]`的格式

| Key        | 说明                                                                                                                                                                                                                                                                                            | 示例                                     |
| ---------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------- |
| apiKey     | 通用密钥                                                                                                                                                                                                                                                                                        | YOUR_API_KEY |
| client     | 格式：`标识/版本`，标识支持 `Web`、`PC`、`Mobile`、`CLI`、`uTools`、`Windows`、`macOS`、`Linux`、`IceNet`、`ElvesOnline`、`iOS`、`Android`、`Extension`、`IDEA`、`Chrome`、`Edge`、`VSCode`、`Python`、`Golang`、`Bird`、`Dart`、`Harmony`、`Rust`、`Deepseek Harness`、`Codex`、`WPS`、`Other`；版本允许使用中文、英文、数字、英文句号、英文横线和空格，最大32字符，超过则自动截断 | Codex/1.0 |
| content    | 消息正文（支持Markdown格式）。                                                                                                                                                                                                                                                                  | `...` 或 `[redpacket]{...}[/redpacket]`* |
| - msg      | 红包祝福语                                                                                                                                                                                                                                                                                      | 摸鱼者，事竟成！                         |
| - money    | 红包包含积分，如果是平分红包，则是单个红包积分                                                                                                                                                                                                                                                  | 32                                       |
| - count    | 红包个数                                                                                                                                                                                                                                                                                        | 2                                        |
| - recivers | 接收者用户名列表，专属红包有效                                                                                                                                                                                                                                                                  | `[ ... ]`                                |
| - type     | 红包类型，random(拼手气红包), average(平分红包)，specify(专属红包)，heartbeat(心跳红包)，rockPaperScissors(猜拳红包)                                                                                                                                                                            | random                                   |
| - gesture  | 猜拳红包必须参数，表示发送者出招，0 = 石头，1 = 剪刀，2 = 布                                                                                                                                                                                                                                    | 0                                        |

响应：

| Key  | 说明                              | 示例 |
| ---- | --------------------------------- | ---- |
| code | 为 0 则密钥有效，为 -1 则密钥无效 | 0    |

##### 撤回消息

`DELETE /chat-room/revoke/<oId>`

撤回聊天室消息，需要 apiKey。普通用户每天可撤回多次，当天费用依次为 0、32、64……积分。红包消息不可撤回；本次费用与结果以服务端提示为准。

> 与 v3 撤回接口共享每日计次，首次启用共享计次时从零开始，之后改名或服务重启不再清零。归属按消息作者 ID 判断，改名后仍可撤回本人历史消息，不能因用户名相同而撤回他人的历史消息。原有管理角色的撤回权限与免费规则保留。
>
> 未提交成功的撤回不扣款、不增加计次；撤回后该消息的 emoji reaction 一并移除。操作报错或连接中断时，请先刷新记录并核对积分后再决定是否重试。

> 撤回后消息不再对外可读，平台保留非公开的撤回记录用于管理核查。保存记录失败时撤回不生效，不会部分扣款或删除消息。

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| oId    | 消息 Id  | 1640078407444                    |

请求示例：

```bash
curl --location --request DELETE 'https://fishpi.cn/chat-room/revoke/1640078407444' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--header 'Content-Type: application/json' \
--data-raw '{
 "apiKey":"YOUR_API_KEY"
}'
```

响应：

| Key  | 说明                              | 示例       |
| ---- | --------------------------------- | ---------- |
| code | 0 为成功，-1 为失败 | 0          |
| msg  | 错误消息                          | 撤回成功。 |

##### 获取消息 Markdown

`GET /cr/raw/<oId>`

查看聊天室消息的 Markdown 原文，引用时使用。

请求：

| Key | 说明    | 示例          |
| --- | ------- | ------------- |
| oId | 消息 Id | 1641290717190 |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/cr/raw/1641290717190' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
```

响应示例：

```markdown
:trollface:

<!-- Generated by Rhythm (https://github.com/csfwff/rhythm) in 1ms, 2022/01/04 18:07:36 -->
```

##### 打开红包

`POST /chat-room/red-packet/open`

拆开聊天室红包

> 旧接口兼容未传 riskAccepted 的领取请求。心跳可能扣除积分，猜拳需提交出拳且猜错可能扣除积分。显式传 riskAccepted 时必须为布尔值 true，并使用 application/json。只查看可传 viewOnly=true，不会领取。旧历史红包规则保持；发送者出拳只在本人查看或结算后返回。

> viewOnly、riskAccepted、expectedUserId仅适用于新核心红包，其他目标会返回错误。

请求：

| Key     | 说明                                 | 示例                             |
| ------- | ------------------------------------ | -------------------------------- |
| apiKey  | 通用密钥                             | YOUR_API_KEY |
| oId     | 消息 Id                              | 1640078407444                    |
| gesture | 猜拳领取者出招，0 石头、1 剪刀、2 布。省略 riskAccepted 时也兼容这三个值的字符串形式 | 0 |
| riskAccepted | 新核心心跳/猜拳可选，传入时必须为布尔值 true | true |
| viewOnly | 新核心红包可选，只读取详情而不领取 | true |
| expectedUserId | 新核心红包可选，预期当前用户ID；不一致拒绝操作 | 123 |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/chat-room/red-packet/open' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--header 'Content-Type: application/json' \
--data-raw '{
 "apiKey":"YOUR_API_KEY",
 "oId":"1640075201124"
}'
```

响应：

| Key             | 说明                                                     | 示例                |
| --------------- | -------------------------------------------------------- | ------------------- |
| recivers        | 红包接收者用户名列表，专属红包有效                       | `[ ... ]`           |
| who             | 已打开红包的用户                                         | `[ ... ]`           |
| - userName      | 用户名                                                   | example_user |
| - avatar        | 用户头像                                                 | https://...         |
| - userMoney     | 领取到的积分                                             | 23                  |
| - time          | 领取时间                                                 | 2021-12-21 16:26:43 |
| info            | 红包信息                                                 | `{ ... }`           |
| - msg           |                                                          | 玩的就是心跳！      |
| - userName      | 发送者用户名                                             | example_user |
| - userAvatarURL | 发送者头像                                               | https://example.com/avatar.png |
| - userAvatarURL48 | 新核心红包的头像兼容字段 | https://example.com/avatar.png |
| - gesture | 新核心猜拳发送者出拳，仅本人查看或结算后返回 | 0 |
| - count         | 红包个数                                                 | 2                   |
| - got           | 已领取个数                                               | 2                   |
| - gesture       | 猜拳红包参数，表示发送者出招，0 = 石头，1 = 剪刀，2 = 布 | 0                   |

##### 获取表情包（已废弃）

> 该方法已废弃，请参阅表情包V2章节，对接新版表情包API。

`POST /api/cloud/get`

从云获取指定 Key 内容，这里用于获取用户表情包

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| gameId | 数据 Id  | emojis                           |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/cloud/get' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--header 'Content-Type: application/json' \
--data-raw '{
 "apiKey":"YOUR_API_KEY",
 "gameId":"emojis"
}'
```

响应：

| Key  | 说明                                             | 示例               |
| ---- | ------------------------------------------------ | ------------------ |
| code | 为 0 则密钥有效，为 -1 则密钥无效                | 0                  |
| data | 数据字符串，表情包内容为表情地址列表 JSON 字符串 | `["url1", "url2"]` |

##### 同步表情包（已废弃）

> 该方法已废弃，请参阅表情包V2章节，对接新版表情包API。

`POST /api/cloud/sync`

同步指定 Key 数据到云，这里用于同步用户表情包

请求：

| Key    | 说明                                             | 示例                             |
| ------ | ------------------------------------------------ | -------------------------------- |
| apiKey | 通用密钥                                         | YOUR_API_KEY |
| gameId | 数据 Id                                          | emojis                           |
| data*  | 数据字符串，表情包内容为表情地址列表 JSON 字符串 | `["url1", "url2"]`               |

> *此处数据需确保符合格式，否则会影响其他客户端正常解析数据。
> *列表为覆盖式上传，请自行获取旧表情包列表，追加提交。

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/cloud/get' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36' \
--header 'Content-Type: application/json' \
--data-raw '{
 "apiKey":"YOUR_API_KEY",
 "gameId":"emojis",
 "data":"[\"url1\", \"url2\"]"
}'
```

响应：

| Key  | 说明                              | 示例 |
| ---- | --------------------------------- | ---- |
| code | 为 0 则密钥有效，为 -1 则密钥无效 | 0    |
| msg  | 错误消息                          |      |

##### 获取禁言中成员列表（思过崖）

`GET /chat-room/si-guo-list`

#### 通知

##### 通知计数

`GET /notifications/unread/count`

获取用户未阅读的通知计数

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| apiKey | 通用密钥 | YOUR_API_KEY |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/notifications/unread/count?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

响应：

| Key                              | 说明                              | 示例 |
| -------------------------------- | --------------------------------- | ---- |
| code                             | 为 0 则密钥有效，为 -1 则密钥无效 | 0    |
| userNotifyStatus                 | 是否启用 Web 通知                 | 0    |
| unreadNotificationCnt            | 未读通知数                        | 0    |
| unreadReplyNotificationCnt       | 未读回复通知数                    | 0    |
| unreadPointNotificationCnt       | 未读积分通知数                    | 0    |
| unreadAtNotificationCnt          | 未读 @ 通知数                     | 0    |
| unreadBroadcastNotificationCnt   | 未读同城通知数                    | 0    |
| unreadSysAnnounceNotificationCnt | 未读系统通知数                    | 0    |
| unreadNewFollowerNotificationCnt | 未读关注者通知数                  | 0    |
| unreadFollowingNotificationCnt   | 未读关注通知数                    | 0    |
| unreadCommentedNotificationCnt   | 未读评论通知数                    | 0    |

##### 通知详情

`GET /api/getNotifications?apiKey=<Key>&type=<type>[&page=<page>]`

获取详细通知列表

请求：

| Key    | 说明              | 示例                             |
| ------ | ----------------- | -------------------------------- |
| apiKey | 通用密钥          | YOUR_API_KEY |
| type   | 要获取的通知类型  | point                            |
| p      | 页数可选，默认为1 | 1                                |

通知类型：

| Type         | 说明       |
| ------------ | ---------- |
| point        | 积分       |
| commented    | 收到的回帖 |
| reply        | 收到的回复 |
| at           | 提及我的   |
| following    | 我关注的   |
| broadcast    | 同城       |
| sys-announce | 系统       |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/api/getNotifications?apiKey=YOUR_API_KEY&type=point' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

积分(point)通知响应：

| Key           | 说明                          | 示例                                                              |
| ------------- | ----------------------------- | ----------------------------------------------------------------- |
| code          | 为0则密钥有效，为-1则密钥无效 | 0                                                                 |
| msg           | 错误信息                      |                                                                   |
| data          | 通知数据列表                  | `[ ... ]`                                                         |
| - hasRead     | 是否已读                      | true                                                              |
| - createTime  | 创建时间                      | Tue Dec 21 11:33:31 CST 2021                                      |
| - description | 通知描述，格式为 HTML         | `PickerFinsh 已通过你的邀请链接注册，感谢你对社区的贡献 :hearts:` |

收到的回帖/回复(commented/reply)通知响应：

| Key                         | 说明                          | 示例                                         |
| --------------------------- | ----------------------------- | -------------------------------------------- |
| code                        | 为0则密钥有效，为-1则密钥无效 | 0                                            |
| msg                         | 错误信息                      |                                              |
| data                        | 通知数据列表                  | `[ ... ]`                                    |
| - hasRead                   | 是否已读                      | true                                         |
| - commentAuthorName         | 回帖作者                      | example_user |
| - commentAuthorThumbnailURL | 回帖作者头像缩略图            | https://example.com/avatar.png |
| - commentCreateTime         | 回帖时间                      | Sun Dec 19 09:57:03 CST 2021                 |
| - commentSharpURL           | 回帖地址                      | /article/1637143985245?p=1&m=1#1639879022994 |
| - commentContent            | 回帖内容，内容为 HTML         | `牛蛙牛蛙`                                   |
| - commentArticleType        | 回帖的文章类型                | 0                                            |
| - commentArticleTitle       | 回帖文章标题                  | 示例文章 |
| - commentArticlePerfect     | 是否精选的文章                | 1                                            |

收到的 @ (at) 通知响应：

| Key             | 说明                          | 示例                                                  |
| --------------- | ----------------------------- | ----------------------------------------------------- |
| code            | 为0则密钥有效，为-1则密钥无效 | 0                                                     |
| msg             | 错误信息                      |                                                       |
| data            | 通知数据列表                  | `[ ... ]`                                             |
| - hasRead       | 是否已读                      | true,                                                 |
| - userName      | 发起 @ 用户                   | example_user |
| - userAvatarURL | 发起 @ 用户头像               | https://example.com/avatar.png |
| - deleted       | 是否已删除                    | false,                                                |
| - createTime"   | 创建时间                      | Mon Dec 20 10:00:56 CST 2021",                        |
| - content       | @ 的内容                      | @imlinhanchao 大佬一直在线 还可以看直播"              |

我关注的(following) 通知响应：

| Key                   | 说明                          | 示例                                    |
| --------------------- | ----------------------------- | --------------------------------------- |
| code                  | 为0则密钥有效，为-1则密钥无效 | 0                                       |
| msg                   | 错误信息                      |                                         |
| data                  | 通知数据列表                  | `[ ... ]`                               |
| - hasRead             | 是否已读                      | true                                    |
| - articleTitle        | 文章标题                      | 示例文章 |
| - isComment           | 是否评论                      | false                                   |
| - articleTags         | 文章标签                      | 摸鱼派,熊孩子                           |
| - url                 | 文章地址                      | https://fishpi.cn/article/1639719358591 |
| - articleType         | 文章类型                      | 0                                       |
| - createTime          | 创建时间                      | Fri Dec 17 13:35:58 CST 2021            |
| - authorName          | 文章作者                      | adlered                                 |
| - articlePerfect      | 是否精选文章                  | 0                                       |
| - thumbnailURL        | 作者头像缩略图                | https://...                             |
| - articleCommentCount | 文章评论数                    | 17                                      |

| 系统(sys-announce)通知响应： |                               |                                                                                                                    |

| Key           | 说明                          | 示例                                                     |
| ------------- | ----------------------------- | -------------------------------------------------------- |
| code          | 为0则密钥有效，为-1则密钥无效 | 0                                                        |
| msg           | 错误信息                      |                                                          |
| data          | 通知数据列表                  | `[ ... ]`                                                |
| - hasRead     | 是否已读                      | true                                                     |
| - createTime  | 创建日期                      | Mon Dec 13 11:43:38 CST 2021"                            |
| - description | 通知描述                      | `【12.13 国家公祭日】南京大屠杀 - 勿忘历史，吾辈自强！`" |

##### 批量已读类型的通知

`GET /notifications/make-read/<type>?apiKey=<Key>`

将制定类型的通知标记为已读

请求：

| Key    | 说明             | 示例                             |
| ------ | ---------------- | -------------------------------- |
| apiKey | 通用密钥         | YOUR_API_KEY |
| type   | 要已读的通知类型 | point                            |

| 通知类型：   |            |

| Type         | 说明       |
| ------------ | ---------- |
| point        | 积分       |
| commented    | 收到的回帖 |
| reply        | 收到的回复 |
| at           | 提及我的   |
| following    | 我关注的   |
| broadcast    | 同城       |
| sys-announce | 系统       |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/notifications/make-read/point?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

##### 已读所有消息

`GET /notifications/all-read?apiKey=<Key>`

将全部通知标记为已读

请求：

| Key    | 说明             | 示例                             |
| ------ | ---------------- | -------------------------------- |
| apiKey | 通用密钥         | YOUR_API_KEY |
| type   | 要已读的通知类型 | point                            |

请求示例:

```bash
curl --location --request GET 'https://fishpi.cn/notifications/all-read?apiKey=YOUR_API_KEY' \
--header 'User-Agent: Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36'
```

#### 私信（兼容接口）

> 旧私信发送、已读的请求和正常响应字段保持。发生存储错误或响应中断时，先查询当前历史及未读状态，再决定是否重试。

##### 撤回本人私信

`GET /chat/revoke`

撤回本人发送的私信，需要 apiKey。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥，可放在query或JSON请求体中 | YOUR_API_KEY |
| oId | query中的消息ID | 1792450000000 |

请求示例：

```bash
curl --get 'https://fishpi.cn/chat/revoke' \
  --data-urlencode 'apiKey=YOUR_API_KEY' \
  --data-urlencode 'oId=1792450000000'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| result | 0成功、-1失败；未鉴权为Unauthorized | 0 |
| msg | 失败时的提示 | 撤回暂不可用，请稍后重试 |

> 请求字段与正常成功格式保持。撤回只清理准确关联的本条消息未读，保留其他消息和无法归属的历史未读，不再清空该发送者的全部未读；依赖旧清理行为的客户端应改为明确调用已读接口。消息、相关未读及会话最新消息共同更新，未完成时不部分删除；撤回推送失败不会把已完成的撤回改报为失败。本接口没有幂等回执，响应中断时先查询消息是否仍存在，再决定是否重试。

新版私信见[私信（API v3）](#私信api-v3)。

#### 表情包 V2

##### 接口列表

1. **获取分组列表**
   `GET /api/emoji/groups`
   Body 可选：`{"apiKey":"YOUR_API_KEY"}`
   说明：缺少“全部”分组会自动创建后返回。
2. **获取分组内表情**
   `GET /api/emoji/group/emojis?groupId={groupId}`
   Body 可选：`{"apiKey":"YOUR_API_KEY"}`
3. **上传 URL 到“全部”分组**
   `POST /api/emoji/upload`
   Body：`{"apiKey":"YOUR_API_KEY","url":"https://.../a.png"}`
4. **创建分组**
   `POST /api/emoji/group/create`
   Body：`{"apiKey":"YOUR_API_KEY","name":"我的包","sort":0}`
5. **更新分组**
   `POST /api/emoji/group/update`
   Body：`{"apiKey":"YOUR_API_KEY","groupId":"g1","name":"新名字","sort":5}`
6. **删除分组**
   `POST /api/emoji/group/delete`
   Body：`{"apiKey":"YOUR_API_KEY","groupId":"g1"}`
7. **分组添加已有表情**
   `POST /api/emoji/group/add-emoji`
   Body：`{"apiKey":"YOUR_API_KEY","groupId":"g1","emojiId":"e1","sort":0,"name":"可选名称"}`
   说明：若目标分组不是“全部”，会自动同步到“全部”分组。
8. **分组添加 URL 表情**
   `POST /api/emoji/group/add-url-emoji`
   Body：`{"apiKey":"YOUR_API_KEY","groupId":"g1","url":"https://.../a.png","sort":0,"name":"可选名称"}`
   说明：自动同步到“全部”，`sort<=0` 时追加到末尾。
9. **从分组移除表情**
   `POST /api/emoji/group/remove-emoji`
   Body：`{"apiKey":"YOUR_API_KEY","groupId":"g1","emojiId":"e1"}`
   说明：若 `groupId` 为“全部”，会同时从所有分组移除。
10. **更新表情项（重命名/排序）**
    `POST /api/emoji/emoji/update`
    Body：`{"apiKey":"YOUR_API_KEY","oId":"item1","groupId":"g1","name":"新名称","sort":10}`
11. **迁移旧表情到 v2**
    `POST /api/emoji/emoji/migrate`
    Body：`{"apiKey":"YOUR_API_KEY"}`
12. **错误示例**
    ```json
    { "code": -1, "msg": "未找到分组" }
    ```

##### Curl 示例

```bash
# 获取分组
curl -X GET -H "Content-Type: application/json" \
  -d '{"apiKey":"YOUR_API_KEY"}' \
  "${SERVE_PATH}/api/emoji/groups"

# 将远程图片收藏到指定分组
curl -X POST -H "Content-Type: application/json" \
  -d '{"apiKey":"YOUR_API_KEY","groupId":"g1","url":"https://example.com/image.png","name":"demo","sort":0}' \
  "${SERVE_PATH}/api/emoji/group/add-url-emoji"

# 迁移旧表情
curl -X POST -H "Content-Type: application/json" \
  -d '{"apiKey":"YOUR_API_KEY"}' \
  "${SERVE_PATH}/api/emoji/emoji/migrate"
```

### 用户与社区

#### 经典站游园红包

仅供经典站聊天室在当前页面查看和领取分享的游园币红包。两个请求均须从本站同源页面发出，使用本人登录 Cookie 和页面提供的账号编号。遇到 `401` 或 `403 garden_session_changed` 时清除当前红包信息并刷新页面。红包金额单位为游园币，时间戳为 Unix 毫秒，按北京时间计算每日领取次数。

##### 查看单个游园红包

`GET /api/garden/envelopes/{envelopeId}`

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| envelopeId | 路径参数，分享的红包编号，32 位小写十六进制字符串 | 0123456789abcdef0123456789abcdef |
| X-Garden-Actor | 必填请求头，页面当前登录账号的编号 | `"123"` |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为 0 | 0 |
| msg | 提示信息 | `""` |
| data | 仅此红包的信息 | {} |
| - serverNow | 服务器时间 | 1797332400000 |
| - claimedToday | 本人今天已领取的红包数 | 1 |
| - detail | 红包详情 | {} |
| -- id | 红包编号 | 0123456789abcdef0123456789abcdef |
| -- kind | 均分 normal、拼手气 lucky、节日 festival、宗门 sect | normal |
| -- amount | 红包总额 | 100 |
| -- fee | 发送人另付手续费 | 10 |
| -- count | 总份数 | 5 |
| -- remainingAmount | 剩余金额 | 80 |
| -- remainingCount | 剩余份数 | 4 |
| -- mine | 是否由本人发出 | false |
| -- received | 本人已领金额，未领为 0 | 0 |
| -- expiresAt | 过期时间 | 1797418800000 |
| -- returned | 余款是否已退还 | false |

请求示例：

```bash
curl 'https://fishpi.cn/api/garden/envelopes/0123456789abcdef0123456789abcdef' \
  --cookie 'SESSION_COOKIE' -H 'Referer: https://fishpi.cn/cr' -H 'X-Garden-Actor: 123'
```

##### 在聊天室领取游园红包

`POST /api/garden/envelopes/{envelopeId}/claim`

每天至多领取三个，与新版共用额度。不可自领或重复领取，宗门红包仅限指定宗门成员。首次成功领取会自动开通空钱包，只入账本次份额。请求结果未确认时使用同一幂等键和原请求重试。成功后重新读取详情，以 `data.detail.received` 为准。

请求参数：

| Key | 说明 | 示例 |
| --- | --- | --- |
| envelopeId | 路径参数，红包编号 | 0123456789abcdef0123456789abcdef |
| X-Garden-Actor | 必填请求头，页面当前登录账号的编号 | `"123"` |
| csrfToken | 必填请求头，页面提供的令牌 | CSRF_TOKEN |
| Idempotency-Key | 必填请求头，本次操作的幂等键 | GARDEN_CLAIM_KEY |
| id | 必填，JSON 请求体仅含此字段，须与路径中的红包编号一致 | 0123456789abcdef0123456789abcdef |

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 成功为 0 | 0 |
| msg | 提示信息 | `""` |
| data | 领取回执 | {} |
| - action | 操作名称 | envelope-claim |
| - id | 红包编号 | 0123456789abcdef0123456789abcdef |

请求示例：

```bash
curl 'https://fishpi.cn/api/garden/envelopes/0123456789abcdef0123456789abcdef/claim' \
  --cookie 'SESSION_COOKIE' -H 'Origin: https://fishpi.cn' -H 'X-Garden-Actor: 123' \
  -H 'csrfToken: CSRF_TOKEN' -H 'Idempotency-Key: GARDEN_CLAIM_KEY' -H 'Content-Type: application/json' \
  -d '{"id":"0123456789abcdef0123456789abcdef"}'
```

#### 经典站官方评选

仅供经典站登录页面使用。读取需要本人网页会话，写入还需同源并携带页面提供的 `csrfToken`。管理操作要求 `adminRole` 且具有 `menuAdmin`。时间均为 Unix 毫秒时间戳。写入需发送不超过 64 KiB 的 JSON 对象及 `Idempotency-Key`，网络重试应保留原键和原请求体。更换操作或修改内容时使用新键。遇到版本冲突请先重新读取数据，再让用户确认。

##### 经典站评选列表

`GET /api/contests`

按阶段浏览评选，管理员查看活动清单也使用此接口。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| p | 查询参数，页码从 1 开始，默认 1，每页 20 条 | 1 |
| phase | 查询参数，默认 ALL，可选 SUBMIT、REVIEW、VOTING、VERIFY、PUBLISHED | VOTING |

请求示例：

```bash
curl -X GET 'https://fishpi.cn/api/contests?p=1&phase=VOTING' \
  --cookie 'SESSION_COOKIE'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.list | 本页活动列表 | [] |
| - id | 活动编号，字符串 | 1734567890123 |
| - title | 活动标题 | 社区图标设计 |
| - description | 评选说明和规则 | 为新活动选择图标 |
| - format | TEXT 文字、IMAGE 图片、MIXED 图文、OPTION 普通选项 | IMAGE |
| - phase | SUBMIT 征集、REVIEW 待开票、VOTING 投票、VERIFY 待复核、PUBLISHED 已揭榜 | VOTING |
| - groupSize | 每张选票固定展示的作品或选项数量 | 6 |
| - maxChoices | 每张选票至多可选的数量 | 2 |
| - minReviews | 排名所需的每件作品最低有效参评次数 | 30 |
| - accountDays | 要求的最低注册天数 | 30 |
| - activeDays | 公告前 30 个完整自然日内所需活跃天数 | 5 |
| - submitUntil | 投稿截止时间，普通选项为 0 | 1800000000000 |
| - voteFrom | 开票时间 | 1800086400000 |
| - voteUntil | 当前投票截止时间，延期后以新值为准 | 1800691200000 |
| - extensionDays | 样本不足时的延期天数，0 表示不延期 | 3 |
| - extended | 活动是否已延期 | false |
| - award | 奖项说明，无则空字符串 | 社区创意奖 |
| - winners | 设奖名额 | 1 |
| - createdAt | 活动公告时间 | 1799800000000 |
| data.pagination | 分页信息 | {} |
| - p | 当前页码 | 1 |
| - size | 每页条数 | 20 |
| - total | 总条数 | 42 |
| - pageCount | 总页数 | 3 |

##### 经典站评选详情与本人选票

`GET /api/contests/{contestId}`

查看本人投稿、作品展示、参评资格、选票及揭榜结果。投稿和审核期间，登录用户均可浏览已通过审核的作品，无需领取选票。改稿后需重新通过审核才会再次展示。开票后按本人选票展示作品。支持率为有效支持票数除以有效参评次数，参评次数为 0 时不计算百分比。支持率相同的作品并列，零支持不授奖。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |

请求示例：

```bash
curl -X GET 'https://fishpi.cn/api/contests/1734567890123' \
  --cookie 'SESSION_COOKIE'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.contest | 活动信息，字段见评选列表 | {} |
| data.eligible | 本人是否具备本次投票资格 | true |
| data.showcase | 匿名作品数组，最多 200 件。仅非 OPTION 的 SUBMIT、REVIEW 阶段返回，无过审作品时为空数组 | [] |
| - title | 作品标题 | 浪花 |
| - content | 纯文本正文或作品说明 | 以海浪为灵感 |
| - imageUrl | 作品图片地址，无图时为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| data.myEntry | 本人稿件，未投稿时为 null | {} |
| - id | 本人稿件的编号，字符串 | 1734567890987 |
| - title | 作品标题 | 浪花 |
| - content | 纯文本正文或说明 | 以海浪为灵感 |
| - imageUrl | 作品图片地址，无则为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| - status | PENDING 待审、APPROVED 通过、REJECTED 驳回 | PENDING |
| - reason | 审核说明 | 空字符串 |
| - version | 稿件版本号 | 1 |
| data.ballot | 本人选票，未领取时为 null | {} |
| - status | DRAWN 已领取、VOTED 已投、ABSTAIN 已弃权、VOID 已作废 | VOTED |
| - version | 当前选票版本号 | 2 |
| - reason | 复核原因 | 空字符串 |
| - appeal | 本人提交的申诉理由 | 空字符串 |
| - appealResolved | 是否已经处理申诉 | false |
| - choices | 已选位置，从 0 开始，仅投票期内未作废的选票提供 | [0,2] |
| - items | 固定顺序的候选作品，仅投票期内未作废的选票提供 | [] |
| -- title | 作品标题 | 浪花 |
| -- content | 纯文本正文或说明 | 以海浪为灵感 |
| -- imageUrl | 作品图片地址，无则为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| data.results | 揭榜结果，公布前为 null | {} |
| - ranked | 是否公布排名 | true |
| - validBallots | 有效投票人数，不含弃权和已作废选票 | 180 |
| - items | 参评作品汇总 | [] |
| -- title | 作品标题 | 浪花 |
| -- content | 纯文本正文或说明 | 以海浪为灵感 |
| -- imageUrl | 作品图片地址，无则为空字符串 | https://file.fishpi.cn/f/2026/12/01/123.png |
| -- authorName | 作者名，普通选项没有参赛作者 | 示例作者 |
| -- supports | 获得的有效支持票数 | 42 |
| -- reviews | 有效参评次数 | 60 |
| -- rank | 按支持率排名，未排名为 0 | 1 |
| -- winner | 是否获奖 | true |

##### 经典站提交或修改作品

`POST /api/contests/{contestId}/entry`

在征集期提交，每人每场一件。改稿需重新审核，每场最多审核通过 200 件。普通选项活动不开放投稿。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |
| title | 必填，作品标题，1 至 80 字符 | 浪花 |
| content | 纯文本，最多 12000 字符，TEXT、MIXED 必填 | 以海浪为灵感 |
| imageUrl | 站内图床上传返回的 HTTPS 文件地址，支持标准路径和个性名路径，保存为标准路径。最长 512 字符，限 png、gif、jpeg、jpg、webp，不带查询串或片段。IMAGE、MIXED 必填，TEXT 不填 | https://file.fishpi.cn/f/2026/12/01/123.png |
| version | 必填，首次投稿为 0，修改时传当前稿件版本号 | 0 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/contests/1734567890123/entry' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"title":"浪花","content":"以海浪为灵感","imageUrl":"https://file.fishpi.cn/f/2026/12/01/123.png","version":0}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站领取选票

`POST /api/contests/{contestId}/draw`

具备投票资格时，在投票期内发送空 JSON 对象领取固定选票。排除本人作品后数量不足一组时无法领票。领取后读取详情查看作品和选票版本。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/contests/1734567890123/draw' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站提交选票或改票

`POST /api/contests/{contestId}/ballot`

截止前可改票。选择的是本人选票中作品的位置，数组为空表示主动弃权。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |
| choices | 必填，不重复的整数位置，数量不超过 maxChoices | [0,2] |
| version | 必填，最近读取的版本号，版本冲突时应刷新后重新确认 | 1 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/contests/1734567890123/ballot' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"choices":[0,2],"version":1}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站申诉已作废选票

`POST /api/contests/{contestId}/appeal`

选票作废后可在揭榜前申诉一次。未申诉时至少保留 24 小时，申诉处理完成后可提前揭榜。通过详情中的 appealResolved 查询处理进度。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |
| reason | 必填，申诉说明，1 至 300 字符 | 请重新核对我的选票 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/contests/1734567890123/appeal' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"reason":"请重新核对我的选票"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站创建官方评选

`POST /api/admin/contests`

创建即公告。普通选项投票由管理员提供选项，其余活动接受用户投稿。示例日期请替换为将来时间。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |
| title | 必填，活动标题，1 至 80 字符 | 社区意见征集 |
| description | 必填，规则说明，1 至 2000 字符 | 选出下期主题 |
| format | 必填，TEXT、IMAGE、MIXED 或 OPTION | OPTION |
| groupSize | 必填，每组选 2 至 12 件供评选，OPTION 时等于选项数量 | 3 |
| maxChoices | 必填，最多可选数量，至少 1 且小于 groupSize | 1 |
| minReviews | 每件最低有效参评次数，1 至 10000，默认 30 | 30 |
| accountDays | 最低注册天数，0 至 3650，默认 30 | 30 |
| activeDays | 公告前 30 个完整自然日内的最低活跃天数，0 至 30，默认 5 | 5 |
| submitUntil | 必填，征集活动的投稿截止时间，应晚于当前时间并早于开票时间，OPTION 固定为 0 | 0 |
| voteFrom | 必填，开票时间，应晚于当前时间 | 1800086400000 |
| voteUntil | 必填，投票截止时间，应晚于开票时间 | 1800691200000 |
| extensionDays | 样本不足时可延期 0 至 14 天，默认 3 天，0 禁用延期 | 3 |
| award | 奖项说明，最多 200 字符，默认空字符串 | 社区创意奖 |
| winners | 设奖名额，1 至 20，默认 1，普通投票不得超过选项数 | 1 |
| options | 仅 OPTION 必填，2 至 12 个不同的选项，每项 1 至 80 字符 | ["音乐","摄影","阅读"] |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/admin/contests' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"title":"社区意见征集","description":"选出下期主题","format":"OPTION","groupSize":3,"maxChoices":1,"submitUntil":0,"voteFrom":1800086400000,"voteUntil":1800691200000,"options":["音乐","摄影","阅读"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站读取评选管理记录

`GET /api/admin/contests/{contestId}`

按栏目分别查看稿件、选票复核信息和操作历史。 需要管理员权限。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| section | 查询参数，entries 稿件、ballots 选票或 audit 历史，默认 entries | ballots |
| p | 查询参数，页码从 1 开始，默认 1，每页 20 条 | 1 |

请求示例：

```bash
curl -X GET 'https://fishpi.cn/api/admin/contests/1734567890123?section=ballots&p=1' \
  --cookie 'SESSION_COOKIE'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.contest | 活动信息，字段见评选列表 | {} |
| data.eligibleCount | 本次具备投票资格的账号数 | 200 |
| data.approvedCount | 已通过的作品数 | 36 |
| data.requiredBallots | 达到最低参评次数所需的理论最少有效票数 | 180 |
| data.list | 所选栏目记录，三种结构见下文 | [] |
| data.pagination | 分页信息 | {} |
| - p | 当前页码 | 1 |
| - size | 每页条数 | 20 |
| - total | 总条数 | 42 |
| - pageCount | 总页数 | 3 |

> `entries` 的每项为稿件字段及作者名 `authorName`。`ballots` 每项包含选票编号 `id`、投票人 `voterName`、状态 `status`、提示列表 `flags`、处理理由 `reason`、申诉说明 `appeal`、处理状态 `appealResolved` 和版本号 `version`，不含所选作品。`audit` 每项包含时间 `at`、操作员 `operatorName`、操作 `action`、目标编号 `targetId` 和理由 `reason`。

##### 经典站审核评选作品

`POST /api/admin/contests/{contestId}/review`

开票前审核作品，不能审核自己的稿件。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |
| entryId | 必填，稿件编号，字符串 | 1734567890987 |
| version | 必填，最近读取的版本号，版本冲突时应刷新后重新确认 | 1 |
| approve | 必填，是否通过 | false |
| reason | 驳回时必填，审核说明最多 300 字符 | 请移除署名后重新提交 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/admin/contests/1734567890123/review' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"entryId":"1734567890987","version":1,"approve":false,"reason":"请移除署名后重新提交"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站复核选票及处理申诉

`POST /api/admin/contests/{contestId}/moderate`

投票期或复核期可作废、恢复选票，不能裁决本人选票。处理申诉时，true 表示维持作废，false 表示恢复。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |
| ballotId | 必填，选票编号，原样传回 | 1734567890123:1734567890456 |
| version | 必填，最近读取的版本号，版本冲突时应刷新后重新确认 | 1 |
| voided | 必填，true 作废或维持作废，false 恢复 | false |
| reason | 必填，处理原因，1 至 300 字符 | 已核实申诉材料 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/admin/contests/1734567890123/moderate' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{"ballotId":"1734567890123:1734567890456","version":1,"voided":false,"reason":"已核实申诉材料"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |

##### 经典站结算评选并揭榜

`POST /api/admin/contests/{contestId}/settle`

截止后发送空 JSON 对象。待处理申诉会阻止揭榜，未申诉的作废选票需留出至少 24 小时。参评次数不足且作品可组成选票时按预设延期一次，仍不足则仅展示结果。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| contestId | 必填，路径参数，活动编号，字符串 | 1734567890123 |
| Idempotency-Key | 必填，请求头，同一操作重试沿用原值 | contest-command-01 |
| csrfToken | 必填，经典站页面提供的请求头 | FORM_TOKEN |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/admin/contests/1734567890123/settle' \
  --cookie 'SESSION_COOKIE' \
  -H 'Origin: https://fishpi.cn' \
  -H 'csrfToken: FORM_TOKEN' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: contest-command-01' \
  --data '{}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| data.id | 活动编号，成功后按此编号重新读取最新状态 | 1734567890123 |
| data.extended | 本次是否延期。为 true 时先继续投票，新截止时间后再用新幂等键结算 | false |

#### 用户主页子列表

以 `/api/user/{userName}/...` 形式提供个人主页各子页数据。`userName` 为路径参数。除标注"仅本人"的接口外均可匿名访问；目标用户在隐私设置中关闭对应列表时，仅本人或管理员可见（其他请求返回 `code != 0`，`msg` 为"对方设置了隐私权限"）。分页参数 `p`（默认 1）、`size`（默认 20，最大 50）；分页接口统一返回 `data.pagination = {paginationPageCount, paginationRecordCount}`。

| 接口 | 说明 |
| --- | --- |
| `GET /api/user/{userName}/comments` | 该用户的评论列表（分页，`data.comments`） |
| `GET /api/user/{userName}/comments/anonymous` | 匿名评论列表（**仅本人**，分页） |
| `GET /api/user/{userName}/articles/anonymous` | 匿名帖子列表（**仅本人**，分页，`data.articles`） |
| `GET /api/user/{userName}/long` | 长文章列表（分页，`data.articles`） |
| `GET /api/user/{userName}/watching` | 关注动态聚合，`data.followingUserArticles` + `data.followingTagArticles` |
| `GET /api/user/{userName}/following/articles` | 关注用户发布的帖子（分页，`data.articles`） |
| `GET /api/user/{userName}/following/tags` | 关注的标签（分页，`data.tags`） |
| `GET /api/user/{userName}/following/users` | 关注的用户（分页，`data.users`） |
| `GET /api/user/{userName}/followers` | 粉丝列表（分页，`data.users`） |
| `GET /api/user/{userName}/points` | 积分流水（**仅本人**，分页，`data.points`，含 `time`、`sum`、`type`、`operation`、`balance`、`displayType`、`description`） |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/user/adlered/comments?p=1&size=20&apiKey=YOUR_API_KEY'
```

响应：

| Key  | 说明 | 示例 |
| --- | --- | --- |
| code | 0 成功，-1 失败 | 0 |
| msg | 错误信息 | 用户不存在 |
| data | 列表数据与分页 | `{...}` |

> 标注"仅本人"的接口只能使用目标用户自己的 apiKey 调用，用他人 apiKey 返回错误。

#### 关注动态

均需 apiKey。分页参数 `p`（默认 1）、`size`（默认 20，最大 50）。

| 接口 | 说明 |
| --- | --- |
| `GET /api/watch/tags/articles` | 我关注的标签下的帖子（分页，`data.articles`） |
| `GET /api/watch/users/articles` | 我关注的用户发布的帖子（分页，`data.articles`） |
| `GET /api/watch/breezemoons` | 我关注的用户的清风明月（分页，`data.breezemoons`，每条含 `breezemoonContentRaw` 原始 Markdown） |

> 未关注任何人或关注的人没有清风明月时，返回空列表（`data.breezemoons` 为空数组）。

#### 同城

##### 获取同城用户

`GET /api/city/{cityName}`

返回指定城市中公开了位置的用户，分页。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| cityName | 城市名，本参数为 URL 参数 | 北京 |
| p | 页码，默认 1 | 1 |
| size | 每页条数，默认 20，最大 50 | 20 |
| apiKey | 通用密钥（可选） | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/city/%E5%8C%97%E4%BA%AC?p=1&size=20'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0 成功 | 0 |
| data | 结果 | `{...}` |
| - city | 城市名 | 北京 |
| - users | 用户列表（`oId`、`userName`、`userNickname`、`userAvatarURL`、`userNo`、`userIntro`、`userOnlineFlag`） | `[...]` |
| - pagination | 分页信息 | `{...}` |

#### 大事记与统计

##### 获取大事记时间线

`GET /api/milestones`

返回站点大事记列表，字段含 `id`、`title`、`date`、`end_date`、`content`、`media`、`link` 等，与页面 `/milestones` 一致。可携带 `apiKey`（可选）。

##### 获取站点统计

`GET /api/statistic`

返回站点统计：`statisticMemberCount`（用户数）、`statisticArticleCount`（帖子数）、`statisticCmtCount`（评论数）、`statisticDomainCount`、`statisticTagCount`、`statisticLinkCount`、`statisticMaxOnlineVisitorCount`（历史最高在线）、`onlineVisitorCnt`（当前在线访客）、`onlineMemberCnt`（当前在线会员）等。可携带 `apiKey`（可选）。

#### 职业成长

##### 读取当前职业设置

`GET /api/profession/me`

读取当前登录用户的主职业、已累计职业、可选择职业和职业隐私设置。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥，页面登录态可省略 | YOUR_API_KEY |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/me?apiKey=YOUR_API_KEY'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 职业设置 | `{...}` |
| - primaryProfessionId | 主职业 ID，未设置时为空 | `1760000000000000000` |
| - progress | 已累计职业 | `[{"professionId":"...","totalExperience":120}]` |
| - availableProfessions | 当前可选择职业 | `[{"displayName":"著述家"}]` |
| - growthGuides | 按职业 ID 分组的已发布升级来源 | `{"1760000000000000000":["article.published"]}` |

##### 查询我的职业详情

`GET /api/profession/me/{professionId}/detail`

读取指定职业的当前等级、等级路线、稀有度和贡献统计。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| professionId | 职业 ID，路径参数 | `1760000000000000000` |
| dark | 是否读取深色展示样式，默认 `false` | `true` |
| apiKey | 通用密钥，页面登录态可省略 | YOUR_API_KEY |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/me/1760000000000000000/detail?dark=true&apiKey=YOUR_API_KEY'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 职业详情 | `{...}` |
| - profession | 当前职业与等级展示 | `{"displayName":"著述家","totalExperience":120}` |
| - levels | 当前等级方案的等级路线 | `[{"displayName":"入门","requiredExperience":0}]` |
| - rarity | 稀有度与排行 | `{"rank":12,"surpassedPercent":80}` |
| - contributions | 各贡献动作的次数与经验汇总 | `[{"eventCount":12,"experienceSum":120}]` |

##### 查询我的职业记录

`GET /api/profession/me/{professionId}/records`

读取指定职业最近 90 天的经验变化记录，按发生时间倒序分页。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| professionId | 职业 ID，路径参数 | `1760000000000000000` |
| beforeOccurredAt | 下一页游标中的发生时间，首次请求省略 | `1760000000000` |
| beforeEffectId | 下一页游标中的记录 ID，首次请求省略 | `1760000000000000001` |
| limit | 返回数量，`1` 至 `100`，默认 `30` | `30` |
| apiKey | 通用密钥，页面登录态可省略 | YOUR_API_KEY |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/me/1760000000000000000/records?limit=30&apiKey=YOUR_API_KEY'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 职业记录分页 | `{...}` |
| - records | 职业经验记录 | `[{"experienceDelta":20,"afterExperience":120}]` |
| -- actionCode | 贡献动作编码 | `article.publish` |
| -- sourceLabel | 经验来源说明 | 发布帖子 |
| -- experienceDelta | 本次经验变化，可为负数 | `20` |
| -- beforeExperience | 变化前累计经验 | `100` |
| -- afterExperience | 变化后累计经验 | `120` |
| -- occurredAt | 发生时间，毫秒时间戳 | `1760000000000` |
| - nextCursor | 下一页游标，没有更多记录时省略 | `{"beforeOccurredAt":1760000000000,"beforeEffectId":"..."}` |

##### 更新主职业与隐私

`POST /api/profession/me/primary`

设置主职业，其他职业的经验和等级不会清除。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| professionId | 已发布职业 ID | `1760000000000000000` |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/profession/me/primary' \
--header 'Content-Type: application/json' \
--header 'csrfToken: 页面 CSRF Token' \
--header 'Cookie: sym-ce=登录凭证' \
--data-raw '{"professionId":"1760000000000000000"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 更新后的职业设置 | `{...}` |

> `POST /api/profession/me/skip` 使用相同登录和 CSRF 要求，可结束首次选择提示。`POST /api/profession/me/privacy` 请求体为 `preset`，可选值为 `ALL_PUBLIC`、`LEVEL_ONLY`、`PRIMARY_ONLY`、`SELF_ONLY`、`FULLY_HIDDEN` 或 `CUSTOM`。`CUSTOM` 必须同时提交完整的 `moduleVisibility` 对象。

##### 结束首次选择提示

`POST /api/profession/me/skip`

请求体为空对象，使用登录态和页面 `csrfToken`。调用后停止首页首次选择弹窗，用户仍可在个人设置中重新打开选择页。

```bash
curl --request POST 'https://fishpi.cn/api/profession/me/skip' \
--header 'Content-Type: application/json' \
--header 'csrfToken: 页面 CSRF Token' \
--header 'Cookie: sym-ce=登录凭证' \
--data '{}'
```

##### 更新职业隐私

`POST /api/profession/me/privacy`

请求体：`preset` 可选 `ALL_PUBLIC`、`LEVEL_ONLY`、`PRIMARY_ONLY`、`SELF_ONLY`、`FULLY_HIDDEN`、`CUSTOM`；使用 `CUSTOM` 时必须同时提交完整的 `moduleVisibility` 对象。

```bash
curl --request POST 'https://fishpi.cn/api/profession/me/privacy' \
--header 'Content-Type: application/json' \
--header 'csrfToken: 页面 CSRF Token' \
--header 'Cookie: sym-ce=登录凭证' \
--data-raw '{"preset":"CUSTOM","moduleVisibility":{"professions":true,"experience":false,"contributions":true,"activity":false,"ranking":false}}'
```

##### 查询公开职业资料

`GET /api/user/{userName}/profession`

按用户隐私设置读取公开职业资料。完全隐藏或没有任何公开模块时返回 `404`。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| userName | 用户名 | `adlered` |
| position | 展示位置：`homeProfile`、`userCard`、`professionPage`、`ranking`、`compactMobile`，默认 `homeProfile` | `professionPage` |
| dark | 是否读取深色展示样式，默认 `false` | `true` |
| apiKey | 通用密钥，页面登录态可省略 | YOUR_API_KEY |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/user/adlered/profession?position=professionPage&dark=true'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 经隐私过滤后的职业资料 | `{...}` |
| - primaryProfession | 主职业摘要 | `{"displayName":"著述家","levelCode":"writer.2"}` |
| - professions | 已公开职业列表 | `[{...}]` |
| - majorContributions | 已公开主要贡献 | `[{"actionCode":"experience"}]` |
| - contributionStats | 贡献统计摘要 | `[{"eventCount":12}]` |
| - activityFeed | 最近 90 天职业动态摘要 | `[{"sourceLabel":"发布帖子"}]` |
| - levelHistory | 最近 90 天等级变化 | `[{"afterLevelCode":"writer.2"}]` |
| - rewards | 已发放的等级奖励摘要 | `[{"rewardType":"POINT"}]` |
| - ranking | 各职业排行摘要 | `[{"rank":12,"surpassedPercent":80}]` |

> `LEVEL_ONLY` 仅公开主职业及当前等级，不公开经验值。职业动态会再次检查来源内容是否仍可公开访问；`sourceLabel` 只说明来源类型，不包含内容标题、内部来源事件、请求编号、IP、UA 或密钥。

##### 查询职业排行

`GET /api/profession/ranking`

读取指定职业的公开榜单。仅展示已允许当前查看者读取“排行信息”的用户；经验值也遵从各用户的展示范围。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| professionId | 已发布职业 ID；省略时返回首个已发布职业 | `1760000000000000000` |
| dark | 是否读取深色展示样式，默认 `false` | `true` |
| apiKey | 通用密钥，页面登录态可省略 | YOUR_API_KEY |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/ranking?professionId=1760000000000000000&apiKey=YOUR_API_KEY'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 榜单数据 | `{...}` |
| - selectedProfession | 当前职业 | `{"displayName":"著述家"}` |
| - professions | 可切换的已发布职业 | `[{"professionId":"...","displayName":"著述家"}]` |
| - entries | 可见榜单条目 | `[{"rank":1,"userName":"adlered"}]` |
| -- rank | 该职业的总排名 | `1` |
| -- userName | 用户名 | `adlered` |
| -- userNickname | 用户昵称 | `阿达` |
| -- userAvatarURL48 | 48 像素头像地址 | `https://...` |
| -- professionName | 职业名称 | `著述家` |
| -- levelName | 当前等级名称 | `成章` |
| -- totalExperience | 仅在经验可见时返回 | `101` |

> 该接口需要登录或 `apiKey`，不返回用户 ID、联系方式、IP、UA、职业流水或内部来源事件。

##### 获取自动化编辑元数据

`GET /api/profession/admin/automation/metadata`

读取职业管理界面可用的触发器、字段、条件、计算器和执行器。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/admin/automation/metadata' \
--header 'Cookie: sym-ce=管理员登录凭证'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 自动化编辑元数据 | `{"triggers":[...],"calculatorTypes":[...]}` |

> 内置触发器包含长篇阅读结算、发布帖子、发表评论、发布清风明月、发布复读机内容和聊天室发言。聊天室发言仅采集普通文本消息，条件字段为 `messageId`、`authorUserId`、`messageType`、`contentLength`、`sentAt`；不会写入消息正文、聊天室标识、IP、UA 或原始请求载荷。撤回消息后会同步回退关联效果。

> `actions` 现包含“增加职业经验”“记录贡献”和“发送系统通知”。“记录贡献”会累计职业贡献次数，不改变经验和等级；撤销来源内容后会同步回退。系统通知执行器使用 `notificationContent` 配置正文，支持 `{职业}`、`{等级}`、`{经验}`、`{变化}`、`{奖励}`；`notificationWhen` 可选 `ALWAYS` 或 `LEVEL_UP`。职业效果生效后发送通知，不会写入职业经验或奖励记录。

> 此接口仅管理员可访问，不提供职业管理写入能力给金手指或第三方应用。

##### 获取职业展示元数据

`GET /api/profession/admin/definition/metadata`

管理员页面读取职业展示位置和可用预设。展示位置包括 `default`、`selectionCard`、`homeProfile`、`userCard`、`professionPage`、`ranking`、`levelUpDialog`、`compactMobile`；颜色、边框、阴影、进度条和升级动画字段由服务端校验。

##### 读取完整职业目录

`GET /api/profession/admin/catalog`

读取完整职业目录，返回定义、等级方案和自动化配置。日常列表建议使用分页的 `catalog-summary`，编辑单个职业使用 `catalog-detail/{professionId}`。

##### 读取职业库摘要

`GET /api/profession/admin/catalog-summary`

按名称或代号检索职业库摘要。此接口不返回历史版本、等级明细或自动化配置。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| keyword | 可选；职业名称或代号关键词，最多 64 个字符 | `著述` |
| status | 可选；`DRAFT`、`PUBLISHED` 或 `RETIRED` | `PUBLISHED` |
| sort | 可选；`recent`、`manual` 或 `name`，默认 `recent` | `recent` |
| page | 可选；页码，最小 `1`，默认 `1` | `1` |
| pageSize | 可选；每页数量，`1` 至 `50`，默认 `24` | `24` |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/admin/catalog-summary?keyword=%E8%91%97%E8%BF%B0&status=PUBLISHED&sort=recent&page=1&pageSize=24' \
--header 'Cookie: sym-ce=管理员登录凭证'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 职业库分页结果 | `{...}` |
| - items | 职业摘要列表 | `[{"displayName":"著述家","levelCount":12}]` |
| -- defaultPresentationJson | 当前职业展示样式 | `{"imageUrl":"..."}` |
| -- levelCount | 当前等级方案中的等级数量 | `12` |
| -- automationCount | 经验规则数量 | `4` |
| - total | 匹配职业总数 | `18` |
| - page | 当前页码 | `1` |
| - pageSize | 每页数量 | `24` |

##### 读取职业管理详情

`GET /api/profession/admin/catalog-detail/{professionId}`

按需读取单个职业的职业版本、等级方案、等级和自动化配置，供编辑和历史查看使用。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| professionId | 职业 ID，路径参数 | `1760000000000000000` |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/admin/catalog-detail/1760000000000000000' \
--header 'Cookie: sym-ce=管理员登录凭证'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 单个职业的完整管理数据 | `{"revisions":[...],"schemes":[...],"automations":[...]}` |
| - operatorNames | 历史记录操作人 ID 与用户名映射 | `{"1630399192600":"adlered"}` |

> 两个接口只接受管理员页面登录态，不支持 `apiKey`，不返回用户职业进度、来源事件、请求编号、IP、UA 或密钥。

##### 预览等级方案影响

`GET /api/profession/admin/scheme-impact/{professionId}/{schemeId}`

在启用等级方案前，统计会发生等级变化的用户数量。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| professionId | 职业 ID，路径参数 | `1760000000000000000` |
| schemeId | 等级方案 ID，路径参数 | `1760000000000000001` |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/admin/scheme-impact/1760000000000000000/1760000000000000001' \
--header 'Cookie: sym-ce=管理员登录凭证'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 影响统计 | `{"totalCount":120,"upgradeCount":81,"downgradeCount":3}` |
| - totalCount | 会重新计算等级的用户数 | `120` |
| - upgradeCount | 等级提升的用户数 | `81` |
| - downgradeCount | 等级降低的用户数 | `3` |

##### 导出职业配置

`GET /api/profession/admin/config/export`

导出单个或全部职业的定义、等级方案、展示样式、等级奖励和经验规则。导出文件不包含用户职业、经验、贡献、来源事件、奖励发放或排行数据。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| professionId | 可选；指定时仅导出该职业 | `1760000000000000000` |

请求示例：

```bash
curl --location 'https://fishpi.cn/api/profession/admin/config/export?professionId=1760000000000000000' \
--header 'Cookie: sym-ce=管理员登录凭证'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 职业配置文件 | `{...}` |
| - format | 固定为 `fishpi.profession-config` | `fishpi.profession-config` |
| - formatVersion | 文件格式版本 | `1` |
| - scope | `SINGLE` 或 `ALL` | `SINGLE` |
| - professions | 职业配置列表 | `[{"professionCode":"longform_author"}]` |

> 导出的内部编号会被移除；导入时会生成新的编号。

##### 导入职业配置

`POST /api/profession/admin/config/import`

导入职业配置文件。任一职业代号已存在时整批导入失败，已有职业保持原样。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| csrfToken | 请求头中的页面 CSRF 凭证 | `页面提供的 csrfToken` |
| configJson | 导出文件的完整 JSON 字符串，最大 16 MB | `{"format":"fishpi.profession-config",...}` |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/profession/admin/config/import' \
--header 'Content-Type: application/json' \
--header 'csrfToken: 页面提供的 csrfToken' \
--header 'Cookie: sym-ce=管理员登录凭证' \
--data-raw '{"configJson":"{\\"format\\":\\"fishpi.profession-config\\",\\"formatVersion\\":1,\\"scope\\":\\"SINGLE\\",\\"professions\\":[...]}"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 导入结果 | `{"importedCount":1}` |
| - importedCount | 成功写入的职业数 | `1` |

> 此接口仅管理员页面可用，不支持金手指或第三方应用调用。

##### 预检查职业配置

`POST /api/profession/admin/config/precheck`

校验导入文件格式，并列出可导入职业与代号冲突。此接口不写入数据。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| csrfToken | 请求头中的页面 CSRF 凭证 | `页面提供的 csrfToken` |
| configJson | 导出文件的完整 JSON 字符串，最大 16 MB | `{"format":"fishpi.profession-config",...}` |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/profession/admin/config/precheck' \
--header 'Content-Type: application/json' \
--header 'csrfToken: 页面提供的 csrfToken' \
--header 'Cookie: sym-ce=管理员登录凭证' \
--data-raw '{"configJson":"{\\"format\\":\\"fishpi.profession-config\\",\\"formatVersion\\":1,\\"scope\\":\\"SINGLE\\",\\"professions\\":[...]}"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 预检查结果 | `{"valid":true,"ready":[...],"conflicts":[]}` |
| - valid | 文件格式是否有效 | `true` |
| - ready | 可导入的职业代号 | `[{"professionCode":"longform_author"}]` |
| - conflicts | 与现有职业冲突的代号 | `[{"professionCode":"longform_author","reason":"职业代号已存在"}]` |
| - error | `valid=false` 时的格式错误说明 | `职业历史不能为空` |

##### 保存职业展示顺序

`POST /api/profession/admin/catalog/order`

按完整职业 ID 列表保存职业展示顺序。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| Cookie | 管理员登录凭证 | `sym-ce=...` |
| csrfToken | 请求头中的页面 CSRF 凭证 | `页面提供的 csrfToken` |
| professionIds | 当前全部职业 ID，按展示顺序排列 | `["1760000000000000000"]` |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/profession/admin/catalog/order' \
--header 'Content-Type: application/json' \
--header 'csrfToken: 页面提供的 csrfToken' \
--header 'Cookie: sym-ce=管理员登录凭证' \
--data-raw '{"professionIds":["1760000000000000000","1760000000000000001"]}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 空对象 | `{}` |

> `professionIds` 必须包含当前全部职业且不能重复；职业库在保存期间发生变化时，接口会拒绝写入并要求重新读取。

##### 创建职业定义草稿

`POST /api/profession/admin/definition/draft`

请求体：`professionCode`、`displayName`、`shortName`、`description`、`defaultPresentationJson`。接口返回新草稿的 `revisionId`。

##### 发布职业定义

`POST /api/profession/admin/definition/publish`

请求体：`{"revisionId":"<revisionId>"}`。发布后职业可被用户选择和累计经验。

##### 停用职业定义

`POST /api/profession/admin/definition/retire`

请求体：`{"professionId":"<professionId>"}`。停用保留用户经验、贡献和历史记录，并向受影响用户发送通知。

##### 复制职业定义

`POST /api/profession/admin/definition/copy`

请求体：`{"revisionId":"<revisionId>"}`。复制指定历史版本为新草稿。

##### 回滚职业定义

`POST /api/profession/admin/definition/rollback`

请求体：`{"professionId":"<professionId>","revisionId":"<revisionId>"}`。回滚不清除用户经验。

##### 创建等级方案草稿

`POST /api/profession/admin/scheme/draft`

请求体包含 `professionId`、`professionRevisionId`、`migrationPolicy`、`rewardMigrationPolicy`、`migrationConfigJson` 和 `levels`。每个等级至少包含 `levelCode`、`sortOrder`、`requiredTotalExperience`、`displayName`、`description`、`achievementDescription`、`isTopLevel`，可选 `presentations` 与 `rewards`。

等级奖励类型为 `POINT` 或 `MEDAL`：积分配置为 `{"amount":5000,"memo":"职业升级奖励"}`；勋章配置为 `{"medalId":"<medalId>","durationMillis":0,"data":""}`。

##### 发布等级方案

`POST /api/profession/admin/scheme/publish`

请求体：`{"schemeId":"<schemeId>"}`。降低经验门槛导致跨越多个等级时，系统按等级顺序分别执行一次幂等奖励和升级通知，不回放历史来源事件。

##### 停用等级方案

`POST /api/profession/admin/scheme/retire`

请求体：`{"schemeId":"<schemeId>"}`。

##### 复制等级方案

`POST /api/profession/admin/scheme/copy`

请求体：`{"schemeId":"<schemeId>"}`。

##### 回滚等级方案

`POST /api/profession/admin/scheme/rollback`

请求体：`{"professionId":"<professionId>","schemeId":"<schemeId>"}`。

##### 创建自动化草稿

`POST /api/profession/admin/automation/draft`

请求体：`professionId`、`automationCode`、`configurationJson`。配置必须包含一个已注册 `trigger`、可选的 `condition` 和至少一个 `actions` 执行器。执行器类型为 `profession.experience.adjust`、`profession.contribution.record` 或 `profession.system.notify`。

##### 发布自动化

`POST /api/profession/admin/automation/publish`

请求体：`{"revisionId":"<revisionId>"}`。

##### 停用自动化

`POST /api/profession/admin/automation/retire`

请求体：`{"automationId":"<automationId>"}`。

##### 复制自动化

`POST /api/profession/admin/automation/copy`

请求体：`{"revisionId":"<revisionId>"}`。

##### 回滚自动化

`POST /api/profession/admin/automation/rollback`

请求体：`{"automationId":"<automationId>","revisionId":"<revisionId>"}`。

##### 测试自动化

`POST /api/profession/admin/automation/test`

只计算规则，不写入经验、奖励、通知或来源事件。请求体：`{"configurationJson":"{...}","payloadJson":"{...}"}`。

#### 新版勋章系统（Medal v2）

新版勋章系统全部为 `POST` JSON 请求。

**注意：** 管理侧接口需要管理员权限。普通用户可用 `apiKey` 调用用户侧接口。
**金手指：** 新版勋章系统也支持金手指方式鉴权（分为 `medal-admin-read`类型金手指，用于读取勋章信息操作类API，开放申请；`medal-admin-write`类型金手指，用于勋章的写入、修改、删除操作类API），该密钥**必须申请才有**。

##### 用户侧 API（需要登录）

> 路径以 `/api/medal/my/*`、`/api/medal/user/*` 开头

###### 用户侧：读取当前登录用户的所有勋章列表

`POST /api/medal/my/list`

请求:

| Key    | 说明     | 示例 |
| ------ | -------- | ---- |
| apiKey | 通用密钥 | 省略 |

响应：

| Key  | 说明                          | 示例      |
| ---- | ----------------------------- | --------- |
| code | 0成功/-1失败                  | 0         |
| msg  | 错误信息                      |           |
| data | 勋章列表（已做描述-变量渲染） | `[ ... ]` |

---

###### 用户侧：调整单个勋章顺序（上移/下移）

`POST /api/medal/my/reorder`

请求:

| Key       | 说明                | 示例   |
| --------- | ------------------- | ------ |
| apiKey    | 通用密钥            | 省略   |
| medalId   | 勋章ID（medal\_id） | `"0"`  |
| direction | `"up"` 或 `"down"`  | `"up"` |

响应：通用 `code/msg`

---

###### 用户侧：调整当前登录用户隐藏/显示指定勋章

`POST /api/medal/my/display`

请求:

| Key     | 说明                | 示例   |
| ------- | ------------------- | ------ |
| apiKey  | 通用密钥            | 省略   |
| medalId | 勋章ID（medal\_id） | `"0"`  |
| display | 是否展示            | `true` |

响应：通用 `code/msg`

---

###### 用户侧：读取指定用户当前展示中的勋章列表（用于主页展示）

`POST /api/medal/user/list`

请求（二选一）：

| Key      | 说明             | 示例              |
| -------- | ---------------- | ----------------- |
| apiKey   | 通用密钥         | 省略              |
| userId   | 用户 oId（可选） | `"1630512345670"` |
| userName | 用户名（可选）   | `"adlered"`       |

响应：

| Key  | 说明                                                                     | 示例      |
| ---- | ------------------------------------------------------------------------ | --------- |
| code | 0成功/-1失败                                                             | 0         |
| msg  | 错误信息                                                                 |           |
| data | 勋章列表（仅 display=true 且未过期，按 display\_order 排序，已渲染变量） | `[ ... ]` |

##### 管理侧 API（需要管理员/金手指权限）

> 路径统一以 `/api/medal/admin/*` 开头

###### 管理侧：分页读取全部勋章列表

` POST /api/medal/admin/list`

请求:

| Key                   | 说明                                           | 示例 |
| --------------------- | ---------------------------------------------- | ---- |
| apiKey或goldFingerKey | 管理员的apikey或`medal-admin-read`类型的金手指 | 省略 |
| page                  | 页码，从1开始                                  | 1    |
| pageSize              | 每页条数                                       | 20   |

请求示例：

<pre node="[object Object]"><div class="CodeBlockWrapper-gyXzFg FcwJh code-block"><div class="CodeHeader-kOSpft jgkqBC"><BASH></div><div class="StickyWrapper-eCgLUr cqxvZD"><div class="Box-hYgUQy Stack-cgmguR HStack-dsNZQB ToolbarWrapper-bbbaaS ennsCW kMXibF iUMlyp cVIYwQ code-toolbar"></div></div><div class="SplitViewWrapper-beRizf kNYYkF split-view-wrapper"><div class="shiki houston code-viewer source-view shiki-dark" tabindex="0"><div class="ScrollContainer-kgAkoh lfEYGP shiki-scroller"><div class="shiki-list"><div><div data-index="0"><div class="line"><span class="line-content"><span>curl</span><span> </span><span>--location</span><span> </span><span>--request</span><span> </span><span>POST</span><span> </span><span>'https://fishpi.cn/api/medal/admin/list'</span><span> \</span></span></div></div><div data-index="1"><div class="line"><span class="line-content"><span>--header </span><span>'Content-Type: application/json'</span><span> \</span></span></div></div><div data-index="2"><div class="line"><span class="line-content"><span>--header </span><span>'User-Agent: Mozilla/5.0 ... Chrome/69.0.3497.100 Safari/537.36'</span><span> \</span></span></div></div><div data-index="3"><div class="line"><span class="line-content"><span>--data-raw </span><span>'{</span></span></div></div><div data-index="4"><div class="line"><span class="line-content"><span>  "apiKey":"YOUR_API_KEY",</span></span></div></div><div data-index="5"><div class="line"><span class="line-content"><span>  "page":1,</span></span></div></div><div data-index="6"><div class="line"><span class="line-content"><span>  "pageSize":20</span></span></div></div><div data-index="7"><div class="line"><span class="line-content"><span>}'</span></span></div></div></div></div></div></div></div></div></pre>

响应：

| Key  | 说明         | 示例      |
| ---- | ------------ | --------- |
| code | 0成功/-1失败 | 0         |
| msg  | 错误信息     |           |
| data | 勋章列表     | `[ ... ]` |

---

###### 管理侧：按关键字搜索勋章列表

`POST /api/medal/admin/search`

说明：在 `medal_id、medal_name、medal_description` 中模糊匹配。

请求:

| Key                   | 说明                                               | 示例         |
| --------------------- | -------------------------------------------------- | ------------ |
| apiKey或goldFingerKey | 通用密钥（管理员）或`medal-admin-read`类型的金手指 | 省略         |
| keyword               | 关键词                                             | `"Operator"` |

响应：

| Key  | 说明         | 示例      |
| ---- | ------------ | --------- |
| code | 0成功/-1失败 | 0         |
| msg  | 错误信息     |           |
| data | 勋章列表     | `[ ... ]` |

---

###### 管理侧：读取指定勋章详细信息

`POST /api/medal/admin/detail`

请求:

| Key                   | 说明                                               | 示例  |
| --------------------- | -------------------------------------------------- | ----- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`medal-admin-read`类型的金手指 | 省略  |
| medalId               | 勋章ID（medal\_id）                                | `"0"` |

响应：

| Key  | 说明         | 示例      |
| ---- | ------------ | --------- |
| code | 0成功/-1失败 | 0         |
| msg  | 错误信息     |           |
| data | 勋章信息     | `{ ... }` |

---

###### 管理侧：删除指定勋章

`POST /api/medal/admin/delete`

请求:

| Key                   | 说明                                                | 示例  |
| --------------------- | --------------------------------------------------- | ----- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`metal-admin-write`类型的金手指 | 省略  |
| medalId               | 勋章ID（medal\_id）                                 | `"0"` |

响应：通用 `code/msg`

---

###### 管理侧：编辑指定勋章

`POST /api/medal/admin/edit`

请求:

| Key                   | 说明                                                               | 示例                                          |
| --------------------- | ------------------------------------------------------------------ | --------------------------------------------- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`metal-admin-write`类型的金手指                | 省略                                          |
| medalId               | 勋章ID（medal\_id）                                                | `"0"`                                         |
| name                  | 勋章名称                                                           | `"测试勋章"`                                  |
| type                  | 勋章类型（默认普通，支持普通、精良、稀有、史诗、传说、神话、限定） | `"普通"`                                      |
| description           | 勋章描述（支持变量）                                               | `"累计捐助{var1}元"`                          |
| attr                  | 勋章属性串                                                         | `"url=...&backcolor=0000ff&fontcolor=ffffff"` |

响应：通用 `code/msg`

---

###### 管理侧：新建勋章

`POST /api/medal/admin/create`

请求:

| Key                   | 说明                                                               | 示例                                          |
| --------------------- | ------------------------------------------------------------------ | --------------------------------------------- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`metal-admin-write`类型的金手指                | 省略                                          |
| name                  | 勋章名称                                                           | `"测试勋章"`                                  |
| type                  | 勋章类型（默认普通，支持普通、精良、稀有、史诗、传说、神话、限定） | `"普通"`                                      |
| description           | 勋章描述                                                           | `"XXX活动奖励勋章"`                           |
| attr                  | 勋章属性串                                                         | `"url=...&backcolor=0000ff&fontcolor=ffffff"` |

响应：

| Key  | 说明         | 示例            |
| ---- | ------------ | --------------- |
| code | 0成功/-1失败 | 0               |
| msg  | 文案         | `"created"`     |
| data | 创建结果     | `{"oId":"..."}` |

---

###### 管理侧：给指定用户发指定勋章

`POST /api/medal/admin/grant`

请求:

| Key                   | 说明                                                | 示例                  |
| --------------------- | --------------------------------------------------- | --------------------- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`metal-admin-write`类型的金手指 | 省略                  |
| goldFingerKey         | `metal`金手指密钥（可选）                           | 省略                  |
| userId                | 用户 oId                                            | `"1630512345670"`     |
| medalId               | 勋章ID（medal\_id）                                 | `"0"`                 |
| expireTime            | 过期时间戳（毫秒），0=永久                          | `0`                   |
| data                  | 勋章数据（用于渲染变量）                            | `"50;adlered;管理员"` |

响应：通用 `code/msg`

---

###### 管理侧：查询用户是否持有指定勋章

`POST /api/medal/admin/holds`

说明：`userId` 适用于单个用户，`userIds` 适用于用户列表；两个字段可以同时传入，重复用户 ID 会去重并保持首次出现的顺序。单次最多查询 100 个用户。已过期记录返回 `held=false`、`expired=true`。

请求：

| Key                   | 说明                                               | 示例                                  |
| --------------------- | -------------------------------------------------- | ------------------------------------- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`medal-admin-read`类型的金手指 | 省略                                  |
| userId                | 单个用户 oId，与 `userIds` 至少填写一个            | `"1630512345670"`                     |
| userIds               | 用户 oId 列表，与 `userId` 至少填写一个            | `["1630512345670", "1630512345671"]` |
| medalId               | 勋章 ID（medal\_id）                               | `"0"`                                 |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/medal/admin/holds' \
--header 'Content-Type: application/json' \
--data-raw '{
  "apiKey":"YOUR_API_KEY",
  "userIds":["1630512345670","1630512345671"],
  "medalId":"0"
}'
```

响应：

| Key          | 说明                    | 示例              |
| ------------ | ----------------------- | ----------------- |
| code         | 0成功/-1失败            | 0                 |
| msg          | 错误信息                | `""`              |
| data         | 持有状态列表            | `[...]`           |
| - userId     | 用户 oId                | `"1630512345670"` |
| - held       | 当前是否持有            | true              |
| - expired    | 是否存在已过期记录      | false             |
| - expireTime | 过期时间戳，0 表示永久  | 0                 |
| - permanent  | 是否永久有效            | true              |
| - data       | 勋章数据                | `"50;adlered"`    |

---

###### 管理侧：批量发放指定勋章

`POST /api/medal/admin/grant-batch`

说明：`userId` 适用于单个用户，`userIds` 适用于用户列表；两个字段可以同时传入，重复用户 ID 会去重。单次最多处理 100 个用户。勋章不存在、任一用户不存在或任一写入失败时，整批操作失败。用户已经持有该勋章时更新 `expireTime` 和 `data`。

请求：

| Key                   | 说明                                                | 示例                                  |
| --------------------- | --------------------------------------------------- | ------------------------------------- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`medal-admin-write`类型的金手指 | 省略                                  |
| userId                | 单个用户 oId，与 `userIds` 至少填写一个             | `"1630512345670"`                     |
| userIds               | 用户 oId 列表，与 `userId` 至少填写一个             | `["1630512345670", "1630512345671"]` |
| medalId               | 勋章 ID（medal\_id）                                | `"0"`                                 |
| expireTime            | 未来的毫秒时间戳，0 表示永久                        | 0                                     |
| data                  | 勋章数据，最多 128 个字符                           | `"50;adlered;管理员"`                 |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/medal/admin/grant-batch' \
--header 'Content-Type: application/json' \
--data-raw '{
  "apiKey":"YOUR_API_KEY",
  "userIds":["1630512345670","1630512345671"],
  "medalId":"0",
  "expireTime":0,
  "data":"50;adlered;管理员"
}'
```

响应：

| Key                 | 说明             | 示例               |
| ------------------- | ---------------- | ------------------ |
| code                | 0成功/-1失败     | 0                  |
| msg                 | 错误信息         | `""`               |
| data                | 发放结果         | `{...}`            |
| - grantedCount      | 实际处理用户数量 | 2                  |

---

###### 管理侧：给指定用户移除指定勋章

`POST /api/medal/admin/revoke`

请求:

| Key                   | 说明                                                | 示例              |
| --------------------- | --------------------------------------------------- | ----------------- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`metal-admin-write`类型的金手指 | 省略              |
| userId                | 用户 oId                                            | `"1630512345670"` |
| medalId               | 勋章ID（medal\_id）                                 | `"0"`             |

响应：通用 `code/msg`

---

###### 管理侧：读取指定勋章拥有的用户和拥有总数（分页）

`POST /api/medal/admin/owners`

说明：接口会自动清理已过期的 `user_medal` 记录。

请求:

| Key                   | 说明                                               | 示例  |
| --------------------- | -------------------------------------------------- | ----- |
| apiKey或goldFingerKey | 通用密钥（管理员）或`medal-admin-read`类型的金手指 | 省略  |
| medalId               | 勋章ID（medal\_id）                                | `"0"` |
| page                  | 页码，从1开始                                      | 1     |
| pageSize              | 每页条数                                           | 20    |

响应：

| Key               | 说明               | 示例        |
| ----------------- | ------------------ | ----------- |
| code              | 0成功/-1失败       | 0           |
| msg               | 错误信息           |             |
| data              | 数据               | `{...}`     |
| - total           | 总数（已过滤过期） | 123         |
| - items           | 拥有者列表         | `[ ... ]`   |
| -- user\_id       | 用户 oId           | `"..."`     |
| -- medal\_id      | 勋章ID             | `"0"`       |
| -- expire\_time   | 过期时间           | 0           |
| -- display        | 是否展示           | true        |
| -- display\_order | 顺序               | 0           |
| -- data           | 勋章数据           | `""`        |
| -- userName       | 用户名（附带）     | `"adlered"` |

##### description / data（变量渲染说明补充）

`medal_description（勋章描述）` 支持 `{var1} {var2} ...` 零个或多个变量占位符；

`data（用户勋章数据）` 使用英文分号 `;` 分隔，每一段依次替换 `{var1}`、`{var2}`……

示例：

`description`：累计捐助{var1}元，用户名{var2}，我是{var3}
`data`：50;adlered;管理员
最终效果：累计捐助50元，用户名adlered，我是管理员

##### 勋章生成页（SVG）

> 该接口为页面渲染，用于“显示某个勋章”的展示页（非 JSON API）。

###### 通过勋章 ID 显示勋章

`GET /gen?id={medalId}`

请求：

| Key     | 说明                                         | 示例 |
| ------- | -------------------------------------------- | ---- |
| medalId | 勋章 ID（medal\_id）                         | 0    |
| apiKey  | 填写当前登录用户的apiKey，否则勋章将返回空白 | 省略 |

示例：

`https://fishpi.cn/gen?id=0`

---

###### 通过勋章名称显示勋章

`GET /gen?name={medalName}`

请求：

| Key       | 说明                                         | 示例     |
| --------- | -------------------------------------------- | -------- |
| medalName | 勋章名称（medal\_name）                      | Operator |
| apiKey    | 填写当前登录用户的apiKey，否则勋章将返回空白 | 省略     |

示例：

`https://fishpi.cn/gen?name=Operator`

#### 经典站文章和游戏

##### 经典站阅读进度

`POST /article/{articleId}/reading-start`

`POST /article/{articleId}/reading-progress`

仅在已登录的经典站长篇正文使用。两个请求均发送 JSON 和当前页面的 csrfToken 请求头。登记时提交空对象。登记返回文章编号与 recorded，重复登记也可以开始计时。达标后提交 visibleSeconds 与 progress，条件与 v3 长篇阅读一致，返回文章编号与 counted。

##### 经典站小游戏结算

`POST /activity/eating-snake/start`

`POST /activity/eating-snake/collect`

`POST /activity/gobang/start`

`POST /api/games/emojiPair/score`

`POST /api/games/adarkroom/share`

使用经典站登录会话和 csrfToken 请求头。新局使用游园币。贪吃蛇开局发送 currency 值 garden、已确认费用 fee 和 32 位小写十六进制 roundId。领取时提交同一个 roundId 和本局 score。结果未知时保留原局号和原参数。五子棋提交 currency 值 garden、已确认费用 fee，使用返回的 match 参加匹配，匹配成功才扣费。表情配对提交 founds，A Dark Room 提交 score，结算返回的 coins 单位为游园币。


#### 金手指

##### 注意注意注意注意注意:warning:️️️️️️️️️️️️️️️️️️️️️️️️

金手指接口用于将摸鱼派某些敏感接口提供给第三方接入，主要用于向摸鱼派上传游戏成绩、验证用户数据、给用户颁发勋章等功能。

这些接口**普通用户**无法使用！**必须有专用的密钥才可以使用**！如没有金手指使用权限，请跳过阅读此部分内容（申请金手指密钥请联系 @adlered ）。

##### 上传摸鱼大闯关与小闯关关卡数据

`POST /api/games/mofish/score`

`POST /api/games/smallmofish/score`

两种玩法继续使用积分。stage 和 time 必须为正整数。同一账号、同一玩法、同一通关时间戳只发一次奖励。结果未知时原样重复提交，已登记的通关时间不能改成绩。

请求：

| Key           | 说明                         | 示例          |
| ------------- | ---------------------------- | ------------- |
| goldFingerKey | `game`类型的金手指密钥       | 省略          |
| userName      | 用户在摸鱼派的用户名         | adlered       |
| stage         | 关卡数                       | 10            |
| time          | 通过此关时间（毫秒级时间戳） | 1654486459786 |

##### 查询用户最近登录的IP地址

`POST /user/query/latest-login-ip`

请求：

| Key           | 说明                    | 示例    |
| ------------- | ----------------------- | ------- |
| goldFingerKey | `query`类型的金手指密钥 | 省略    |
| userName      | 用户在摸鱼派的用户名    | adlered |

##### 添加勋章（已废弃）

此接口已废弃，请对接下方的新版勋章系统（Medal v2）

`POST /user/edit/give-metal`

请求：

| Key           | 说明                                                                       | 示例                                            |
| ------------- | -------------------------------------------------------------------------- | ----------------------------------------------- |
| goldFingerKey | `metal`类型的金手指密钥                                                    | 省略                                            |
| userName      | 用户在摸鱼派的用户名                                                       | adlered                                         |
| name          | 勋章名称                                                                   | 测试勋章                                        |
| description   | 勋章描述                                                                   | XXX活动奖励勋章                                 |
| attr          | 勋章属性（请严格按照示例填写属性，backcolor为背景色，fontcolor为文字颜色） | url=[图标URL]&backcolor=0000ff&fontcolor=ffffff |
| data          | 勋章数据（如果要发带变量的勋章，请按照下方的要求来）                       | 请留空                                          |

POST /user/edit/give-metal

`其它参数省略...`

`description`  累计捐助{var1}元，用户名{var2}，我是{var3}

`data`            50;adlered;管理员

最终效果：累计捐助50元，用户名adlered，我是管理员

##### 移除勋章（已废弃）

此接口已废弃，请对接下方的新版勋章系统（Medal v2）

`POST /user/edit/remove-metal`

请求：

| Key           | 说明                    | 示例     |
| ------------- | ----------------------- | -------- |
| goldFingerKey | `metal`类型的金手指密钥 | 省略     |
| userName      | 用户在摸鱼派的用户名    | adlered  |
| name          | 勋章名称                | 测试勋章 |

##### 移除勋章（通过userId）（已废弃）

此接口已废弃，请对接下方的新版勋章系统（Medal v2）

`POST /user/edit/remove-metal-by-user-id`

请求：

| Key           | 说明                    | 示例          |
| ------------- | ----------------------- | ------------- |
| goldFingerKey | `metal`类型的金手指密钥 | 省略          |
| userId        | 用户在摸鱼派的oId       | 1636516552191 |
| name          | 勋章名称                | 测试勋章      |

##### 查询用户背包

`POST /user/query/items`

请求：

| Key           | 说明                   | 示例    |
| ------------- | ---------------------- | ------- |
| goldFingerKey | `item`类型的金手指密钥 | 省略    |
| userName      | 用户在摸鱼派的用户名   | adlered |

##### 调整用户背包

`POST /user/edit/items`

请求：

| Key           | 说明                                                                                                            | 示例         |
| ------------- | --------------------------------------------------------------------------------------------------------------- | ------------ |
| goldFingerKey | `item`类型的金手指密钥                                                                                          | 省略         |
| userName      | 用户在摸鱼派的用户名                                                                                            | adlered      |
| item          | 物品名称                                                                                                        | checkin2days |
| sum           | 物品数量，填写正数（如10）则发放指定数量物品，填写负数（如-10）则从背包中扣除指定数量物品，如物品数量不足则归零 | 10           |

##### 调整用户积分

`POST /user/edit/points`

由可信积分平台调整用户积分。扣款不得超过可用余额。

- 用户编号和用户名二选一。按编号结算时，改名后仍使用相同的 `userId`，并提供 `sourceAppId`、`sourceAppName`、`sourceScene`、`requestId` 四个非空字符串。
- 游戏结算也须提供以上四个字符串。`game_reward` 为正数奖励，`game_payment` 为负数扣款，`game_refund` 为正数退款。
- 一次扣款、入账或退款分别使用独立请求编号。同一应用内重复提交已成功的请求时，参数一致则返回首次交易编号，用户、积分、备注、应用名或场景不同则拒绝。结果未知时请先核对，重试须沿用原编号和参数。
- 旧版用户名请求可省略全部来源字段。这类请求无法按订单重放，请先核对流水。

请求：

| Key           | 说明                                                                                 | 示例                              |
| ------------- | ------------------------------------------------------------------------------------ | --------------------------------- |
| goldFingerKey | `point` 类型的金手指密钥                                                             | 省略                              |
| userId        | 用户编号，1～19 位十进制数字字符串，不能以 0 开头                                    | `"1760000000000"`                 |
| userName      | 用户名，最大 64 字                                                                   | adlered                           |
| point         | 非零整数，绝对值不超过 2147483647，正数增加积分，负数扣除积分                                           | 100                               |
| memo          | 交易备注，1～255 字                                                                  | 新手任务奖励                      |
| sourceAppId   | 来源应用编号，1～64 字；应用来源字段必须同时提供                                     | app_0123456789abcdef0123456789abcd |
| sourceAppName | 来源应用名称，1～40 字；由可信积分平台从应用资料中读取                               | 小冰游戏                          |
| sourceScene   | 来源场景可选 `payment`、`point_issue`、`refund`、`transfer`、`game_reward`、`game_payment`、`game_refund`| point_issue                       |
| requestId     | 幂等请求编号，1～128 字；相同请求重复提交不会再次操作积分                            | order:123:point_issue_credit      |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/user/edit/points' \
--header 'Content-Type: application/json' \
--data-raw '{
  "goldFingerKey": "省略",
  "userId": "1760000000000",
  "point": 100,
  "memo": "新手任务奖励",
  "sourceAppId": "app_0123456789abcdef0123456789abcd",
  "sourceAppName": "小冰游戏",
  "sourceScene": "point_issue",
  "requestId": "order:123:point_issue_credit"
}'
```

响应：

| Key | 说明                          | 示例                              |
| --- | ----------------------------- | --------------------------------- |
| code | 0 为成功，-1 为失败 | 0 |
| msg | 操作结果。用户名请求成功时包含交易编号 | 积分调整成功。 |
| data.userId | 用户编号 | `"1760000000000"` |
| data.requestId | 本次请求编号 | order:123:point_issue_credit |
| data.point | 带正负号的积分变动 | 100 |
| data.applied | 是否已记账 | true |
| data.transferId | 成功时返回的交易编号 | `"1760000000001"` |
| data.reason | 余额不足时的原因 | insufficient_points |

按编号结算时，成功或确认余额不足才有 `data`。核对用户编号、请求编号和积分变动与请求一致后，按以下规则处理。

- 成功时 `code=0`、`applied=true`，并返回 `transferId`。
- 余额不足时 `code=-1`、`applied=false`、`reason=insufficient_points`，没有交易编号，本次未扣款。
- 其他响应或未收到回执时请核对交易，切勿直接按未记账处理。

OAuth 积分记录仅展示来源应用名称和场景，不显示应用编号或请求编号。

##### 写入职业经验

`POST /api/gold-finger/profession/experience`

向指定用户的已发布职业写入经验。请求先写入可审计来源事件，再异步应用职业效果；同一来源应用和请求编号只会生效一次。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| goldFingerKey | `profession` 类型金手指密钥 | 省略 |
| sourceAppId | 来源应用编号，1～64 位小写字母、数字、`.`、`_`、`-` | `book-reader` |
| requestId | 幂等请求编号，1～128 位 | `read:20260801:42` |
| sourceScene | 来源场景，最多 64 字 | `chapter_complete` |
| userName | 用户名 | `adlered` |
| professionId | 已发布职业 ID | `1760000000000000000` |
| experienceDelta | 正整数经验值，不得超过 `profession.external.maxExperience` | `20` |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/gold-finger/profession/experience' \
--header 'Content-Type: application/json' \
--data-raw '{
  "goldFingerKey":"省略",
  "sourceAppId":"book-reader",
  "requestId":"read:20260801:42",
  "sourceScene":"chapter_complete",
  "userName":"adlered",
  "professionId":"1760000000000000000",
  "experienceDelta":20
}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示已受理 | `0` |
| data | 受理信息 | `{"eventId":"...","accepted":true,"duplicate":false}` |
| - duplicate | 相同请求是否已受理 | `false` |

> 每个 `sourceAppId` 的一分钟请求上限由 `profession.external.requestsPerMinute` 配置。金手指密钥只允许放在 JSON 请求体，不要写入查询参数或前端代码。

##### 查询用户公开职业资料

`POST /api/gold-finger/profession/query`

查询用户已公开的职业资料，返回字段和公开职业资料接口一致。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| goldFingerKey | `profession` 类型金手指密钥 | 省略 |
| userName | 用户名 | `adlered` |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/gold-finger/profession/query' \
--header 'Content-Type: application/json' \
--data-raw '{"goldFingerKey":"省略","userName":"adlered"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | `0` 表示成功 | `0` |
| data | 经隐私过滤后的职业资料 | `{...}` |

> 用户未公开职业资料时请求失败，不返回隐藏职业的存在状态、经验或贡献。

##### 获取用户活跃度

`POST /user/liveness`

获取指定用户的活跃度

请求：

| Key           | 说明                       | 示例    |
| ------------- | -------------------------- | ------- |
| goldFingerKey | `liveness`类型的金手指密钥 | 省略    |
| userName      | 用户名                     | adlered |

响应：

| Key      | 说明   | 示例  |
| -------- | ------ | ----- |
| liveness | 活跃度 | 80.20 |

##### 领取指定用户的昨日活跃奖励

`POST /activity/yesterday-liveness-reward-api`

为指定用户领取他的昨日活跃奖励

请求：

| Key           | 说明                       | 示例    |
| ------------- | -------------------------- | ------- |
| goldFingerKey | `liveness`类型的金手指密钥 | 省略    |
| userName      | 用户名                     | adlered |

响应：

| Key | 说明           | 示例 |
| --- | -------------- | ---- |
| sum | 领取了多少积分 | 80   |

##### 发送指定用户系统通知

`POST /user/edit/notification`

给指定用户发送“系统通知”，适合扩展审核通过、人工处理结果通知等场景。

请求：

| Key           | 说明                           | 示例                                                          |
| ------------- | ------------------------------ | ------------------------------------------------------------- |
| goldFingerKey | `notification`类型的金手指密钥 | 省略                                                          |
| userName      | 用户名                         | adlered                                                       |
| notification  | 通知内容，支持markdown插入链接 | 请查看[这篇帖子](https://fishpi.cn/article/123)\n有问题再回复 |

#### 用户管理

##### 永久停用用户

`POST /admin/user/{userId}/deactivate`

永久停用指定用户，匿名化账号资料并清空绑定手机号。仅管理员分组可操作，不支持停用当前管理员账号。

请求：

| Key       | 说明                         | 示例                |
| --------- | ---------------------------- | ------------------- |
| userId    | 用户 ID，路径参数            | 1471298152875       |
| csrfToken | CSRF 令牌，通过请求头传入     | CSRF_TOKEN |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/admin/user/1471298152875/deactivate' \
  -H 'csrfToken: a1B2c3D4e5F6' \
  -H 'Referer: https://fishpi.cn/admin/user/1471298152875' \
  -H 'Cookie: sym-ce=登录凭证'
```

响应：

| Key  | 说明                  | 示例                         |
| ---- | --------------------- | ---------------------------- |
| code | `0` 表示成功          | 0                            |
| msg  | 操作结果              | 账号已永久停用，手机号已清空 |

> 本接口仅支持管理员页面登录态，不支持 `apiKey`。操作不可恢复。

### 鱼游与工具

#### 鱼游

##### 获取已审核鱼游列表

`GET /api/fish-games?p=1&size=20`

获取鱼游广场中已审核通过的鱼游列表。

请求：

| Key    | 说明             | 示例         |
| ------ | ---------------- | ------------ |
| p      | 页码，默认 1     | 1            |
| size   | 每页条数，默认 20，最大 50 | 20   |
| apiKey | 通用密钥（可选） | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/fish-games?p=1&size=20'
```

响应：

| Key           | 说明                 | 示例       |
| ------------- | -------------------- | ---------- |
| code          | 0 成功，-1 失败      | 0          |
| data          | 鱼游数组             | `[ ... ]`  |
| - oId         | 鱼游 Id              | 1630...    |
| - name        | 鱼游名称             | 大鱼吃小鱼 |
| - description | 简介                 | 一款小游戏 |
| - url         | 游戏地址             | https://.. |
| - iconURL     | 图标地址             | https://.. |
| - authorName  | 作者用户名           | adler      |
| - upCount     | 点赞数               | 11         |
| - downCount   | 点踩数               | 0          |
| - createTime  | 提交时间             | 2026-10-01 |

> 鱼游的投稿、投票、评论等写接口将在后续批次补充文档。

##### 获取鱼游列表

`GET /activities`

展示通过审核的鱼游，按点赞数与踩数之和降序排列；点赞数用于并列时排序，踩数只记录不在公开页面显示。

##### 投稿鱼游

`POST /api/fish-games`

提交一条待审核鱼游。投稿需登录，不需要提交 OAuth 说明材料；管理员人工审核后公开。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| fishGameName | 名称，1-80 字符 | `元素纪元` |
| fishGameDescription | 描述，1-1000 字符 | `元素主题放置游戏` |
| fishGameUrl | 目标网址，HTTPS | `https://example.com/game` |
| fishGameIconUrl | 图标网址，HTTPS | `https://example.com/icon.png` |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/fish-games' \
  -H 'Content-Type: application/json' \
  -d '{"apiKey":"YOUR_API_KEY","fishGameName":"元素纪元","fishGameDescription":"元素主题放置游戏","fishGameUrl":"https://example.com/game","fishGameIconUrl":"https://example.com/icon.png"}'
```

响应：返回 `code`、`msg` 和新建鱼游 `data`，新投稿状态为待审核。

##### 申请编辑鱼游

`POST /api/fish-games/{id}/edit`

作者提交与投稿相同字段，审核通过后替换公开内容。已有待审核修改时不能重复提交。

请求：字段同 `POST /api/fish-games`。仅鱼游作者可以提交。

##### 鱼游投票

`POST /api/fish-games/{id}/vote`

请求：`fishGameVoteValue` 取 `like` 或 `dislike`。每位用户每个鱼游保留一个投票，可再次点击取消或切换；踩会记录并参与排名，但公开页面不展示踩数量。

请求示例：

```bash
curl -X POST 'https://fishpi.cn/api/fish-games/1770000000000/vote' \
  -H 'Content-Type: application/json' \
  -d '{"apiKey":"YOUR_API_KEY","fishGameVoteValue":"like"}'
```

##### 鱼游评论

`GET /api/fish-games/{id}/comments` 获取评论；`POST /api/fish-games/{id}/comments` 新增评论，请求字段 `content`，最多 500 字符。

响应：评论接口返回 `comments` 数组；评论内容为纯文本并经过清洗。

##### 管理鱼游

`GET /admin/fish-games`、`GET /api/admin/fish-games`、`POST /api/admin/fish-games`、`GET /api/admin/fish-games/export`、`POST /api/admin/fish-games/import`、`POST /api/admin/fish-games/{id}/review`、`POST /api/admin/fish-games/{id}/edit`

仅管理员可用。管理员可手动添加、编辑资料、审核通过/拒绝、停用投稿，并导入导出 JSON。

`GET /api/admin/fish-games`

请求：管理员登录态，无请求体。

响应：`data.games` 为全部记录，包含待审核与已停用状态。

`POST /api/admin/fish-games`

请求：字段同 `POST /api/fish-games`。管理员添加的记录直接进入已审核状态。

响应：返回已创建鱼游对象。

`GET /api/admin/fish-games/export`

请求：管理员登录态，无请求体。

响应：

```json
{"version":1,"games":[{"fishGameName":"元素纪元","fishGameDescription":"元素主题放置游戏","fishGameUrl":"https://example.com/game","fishGameIconUrl":"https://example.com/icon.png","fishGameStatus":1}]}
```

`POST /api/admin/fish-games/import`

请求：提交导出格式 JSON，`games` 数组最多 200 条。导入记录直接按已审核处理。

```bash
curl -X POST 'https://fishpi.cn/api/admin/fish-games/import?apiKey=YOUR_API_KEY' \
  -H 'Content-Type: application/json' \
  --data-binary @activities-legacy.json
```

响应：返回 `data.imported`（新增数量）和 `data.skipped`（因目标网址重复而跳过的数量）。

`POST /api/admin/fish-games/{id}/review`

请求：`fishGameStatus` 取 `1`（通过）、`2`（拒绝）或 `3`（停用）。

响应：返回更新后的状态。

`POST /api/admin/fish-games/{id}/edit`

请求：字段同 `POST /api/fish-games`，保存后沿用当前审核状态。

响应：返回更新后的鱼游对象。

> 投稿不要求提交 OAuth 资格材料，由管理员人工审核目标网站。接口变更后请同步更新网站 API 文档文章。

#### 复读机转录站

##### 查询转录内容列表

`GET /api/repeater/items`

按类型查询复读机转录内容。传入 `apiKey` 时，响应会包含当前用户的点赞状态。

请求：

| Key                 | 说明                                      | 示例                             |
| ------------------- | ----------------------------------------- | -------------------------------- |
| repeaterContentType | 内容类型：`joke`/`kfc`/`fish`，不传查全部 | joke                             |
| apiKey              | 通用密钥，可选                            | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/repeater/items?repeaterContentType=joke&apiKey=YOUR_API_KEY'
```

响应：

| Key                              | 说明                         | 示例          |
| -------------------------------- | ---------------------------- | ------------- |
| code                             | 0成功/-1失败                 | 0             |
| msg                              | 错误信息                     | 类型不合法    |
| data                             | 响应数据                     | `{...}`       |
| - items                          | 转录内容列表                 | `[ ... ]`     |
| -- oId                           | 内容 Id                      | 1770000000000 |
| -- repeaterContentType           | 内容类型                     | joke          |
| -- repeaterContentTypeLabel      | 类型名称                     | 段子          |
| -- repeaterContent               | 正文                         | 转录内容      |
| -- repeaterContentAuthorId       | 作者 Id，系统种子内容为空    | 1770000000000 |
| -- repeaterContentAuthorName     | 作者用户名，系统种子内容为空 | fishpi        |
| -- repeaterContentSource         | 来源：`user`/`seed`          | user          |
| -- repeaterContentLikeCount      | 点赞数                       | 10            |
| -- repeaterContentLiked          | 当前用户是否已点赞           | true          |
| -- repeaterContentCreatedTime    | 创建时间戳                   | 1770000000000 |
| -- repeaterContentUpdatedTime    | 更新时间戳                   | 1770000000000 |

##### 随机获取转录内容

`GET /api/repeater/next`

按类型从全部有效内容中随机获取一条。传入 `excludeId` 或 `excludeIds` 排除已看内容；`excludeIds` 非空时优先使用它。无候选时返回空对象。

> 匿名调用无需登录。如果站点要求先完成人机验证，请完成验证后再重试。

请求：

| Key                 | 说明                                      | 示例                             |
| ------------------- | ----------------------------------------- | -------------------------------- |
| repeaterContentType | 内容类型：`joke`/`kfc`/`fish`，不传查全部 | joke                             |
| excludeId           | 需要排除的内容 Id，可选                   | 1770000000000                    |
| excludeIds          | 本轮已看内容 Id，逗号分隔，最多 250 个，可选 | 1770000000000,1770000000001 |
| apiKey              | 通用密钥，可选                            | YOUR_API_KEY |

请求示例：

```bash
curl --location --request GET 'https://fishpi.cn/api/repeater/next?repeaterContentType=fish&excludeId=1770000000000'
```

响应：

| Key    | 说明                         | 示例    |
| ------ | ---------------------------- | ------- |
| code   | 0成功/-1失败                 | 0       |
| msg    | 错误信息                     |         |
| data   | 响应数据                     | `{...}` |
| - item | 单条转录内容，字段同列表接口 | `{...}` |

##### 上传转录内容

`POST /api/repeater`

上传一条复读机转录内容，需要 apiKey。正文保留换行，审核通过后发布；审核未通过或暂不可用时不发布。

请求：

| Key                 | 说明                                  | 示例                             |
| ------------------- | ------------------------------------- | -------------------------------- |
| apiKey              | 通用密钥                              | YOUR_API_KEY |
| repeaterContentType | 内容类型：`joke`/`kfc`/`fish`         | kfc                              |
| repeaterContent     | 正文，2 到 500 字符，清理 HTML 标签并保留换行 | 今天疯狂星期四                   |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/repeater' \
--header 'Content-Type: application/json' \
--data-raw '{"apiKey":"YOUR_API_KEY","repeaterContentType":"kfc","repeaterContent":"今天疯狂星期四"}'
```

响应：

| Key    | 说明                         | 示例    |
| ------ | ---------------------------- | ------- |
| code   | 0成功/-1失败                 | 0       |
| msg    | 错误信息                     | 内容太短 |
| data   | 响应数据                     | `{...}` |
| - item | 已保存的转录内容，字段同列表 | `{...}` |

##### 点赞转录内容

`POST /api/repeater/{id}/like`

登录用户点赞或取消点赞一条转录内容。

请求：

| Key    | 说明                       | 示例                             |
| ------ | -------------------------- | -------------------------------- |
| id     | 内容 Id，本参数为 URL 参数 | 1770000000000                    |
| apiKey | 通用密钥                   | YOUR_API_KEY |

请求示例：

```bash
curl --location --request POST 'https://fishpi.cn/api/repeater/1770000000000/like' \
--header 'Content-Type: application/json' \
--data-raw '{"apiKey":"YOUR_API_KEY"}'
```

响应：

| Key                        | 说明                 | 示例 |
| -------------------------- | -------------------- | ---- |
| code                       | 0成功/-1失败         | 0    |
| msg                        | 错误信息             |      |
| data                       | 响应数据             | `{...}` |
| - liked                    | 操作后是否已点赞     | true |
| - repeaterContentLikeCount | 操作后的点赞数       | 11   |

##### 查询单条转录内容

`GET /api/repeater/items/{id}`

读取指定的有效转录内容。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| id | 内容 Id，URL 参数 | 1770000000000 |
| apiKey | 通用密钥（可选） | YOUR_API_KEY |

请求示例：

```bash
curl 'https://fishpi.cn/api/repeater/items/1770000000000?apiKey=YOUR_API_KEY'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0成功/-1失败 | 0 |
| msg | 错误信息 | 内容不存在 |
| data | 响应数据 | `{...}` |
| - item | 单条转录内容，字段同列表接口 | `{...}` |

##### 查询复读排行榜

`GET /api/repeater/leaderboard`

返回有效内容的作者累计点赞榜和单条点赞榜，各前 20 条；删除内容不计入累计赞数。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥（可选） | YOUR_API_KEY |

请求示例：

```bash
curl 'https://fishpi.cn/api/repeater/leaderboard'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0成功/-1失败 | 0 |
| msg | 错误信息 | |
| data | 响应数据 | `{...}` |
| - authors | 作者累计点赞榜 | `[...]` |
| -- authorId | 作者 Id | 1770000000000 |
| -- authorName | 作者名 | fishpi |
| -- likeCount | 作者有效内容累计点赞数 | 20 |
| - items | 单条点赞榜 | `[...]` |
| -- id | 内容 Id，可用于查询单条内容 | 1770000000000 |
| -- content | 纯文本正文，保留换行 | `第一行\n第二行` |
| -- likeCount | 当前点赞数 | 10 |
| -- authorId | 作者 Id，无可显示作者时为空 | 1770000000000 |
| -- authorName | 作者名，无可显示作者时为空 | fishpi |

##### 举报复读内容

`POST /report`

举报复读内容，需要 apiKey。不能举报自己的内容；同一用户对同一内容的待处理举报不会重复创建。

请求：

| Key | 说明 | 示例 |
| --- | --- | --- |
| apiKey | 通用密钥 | YOUR_API_KEY |
| reportDataId | 复读内容 Id | 1770000000000 |
| reportDataType | 目标类型，复读内容为 `4` | 4 |
| reportType | 0垃圾广告、1低俗色情、2违法违规、3涉嫌侵权、4人身攻击、49其他 | 0 |
| reportMemo | 补充说明，可选，最多10240字符 | 广告内容 |

请求示例：

```bash
curl -X POST 'https://fishpi.cn/report' \
  -H 'Content-Type: application/json' \
  -d '{"apiKey":"YOUR_API_KEY","reportDataId":"1770000000000","reportDataType":4,"reportType":0,"reportMemo":"广告内容"}'
```

响应：

| Key | 说明 | 示例 |
| --- | --- | --- |
| code | 0成功/-1失败 | 0 |
| msg | 错误信息 | 不能举报自己的内容 |

#### 图床

> **【接口停用预告】** 站点图床已切换为新的 **RhyPic 韵图** 图床，本页所述旧上传接口 `POST /upload` 将在不久后**彻底停用**。请第三方客户端开发者尽快改用 RhyPic 韵图的新上传接口完成适配，接口说明见 **[《RhyPic 韵图对接文档》](https://fishpi.cn/article/1790518451759)**。

##### 上传图片

`POST /upload`

上传图片或视频

###### 限制

* **大小**：<=20M，
* **文件格式**：jpg, jpeg, png, gif, mp4
* **请求类型**：multipart/form-data

请求：

| Key    | 说明     | 示例                             |
| ------ | -------- | -------------------------------- |
| file[] | 文件     |                                  |
| apiKey | 通用密钥 | YOUR_API_KEY |

响应：

| Key          | 说明                              | 示例               |
| ------------ | --------------------------------- | ------------------ |
| code         | 为 0 则密钥有效，为 -1 则密钥无效 | 0                  |
| msg          | 错误消息                          |                    |
| data         | 上传结果                          | `{ ... }`          |
| - errFiles   | 上传失败的文件名列表              | `[ '文件名.jpg' ]` |
| - succMap    | 上传成功的文件信息                | `{ ... }`          |
| --`<文件名>` | 文件地址                          | https://...        |
