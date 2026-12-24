<#assign auditPath = moderationPath + "/audit">
<#assign auditSuggestions = {"PASS":"通过", "BLOCK":"拒绝", "REVIEW":"存疑", "FAILED":"机审失败", "SKIPPED":"未送审"}>
<#assign auditActions = {"PASS":"通过", "REJECT":"拒绝", "REVIEW":"放行并复核", "RETRY":"拒绝并提示重试"}>
<#assign auditFailures = {"TIMEOUT":"网络超时", "NETWORK":"网络连接异常", "PROVIDER":"服务商异常", "INVALID_RESPONSE":"响应无法识别", "UNKNOWN":"原因未知", "EMPTY_INPUT":"未送审 · 内容为空"}>
<#assign auditSceneLabels = {}>
<#list auditScenes as source><#assign auditSceneLabels = auditSceneLabels + {source.id: source.label}></#list>
<#assign query = "?scene=" + auditFilters.scene?url("UTF-8") + "&suggestion=" + auditFilters.suggestion?url("UTF-8")
    + "&decision=" + auditFilters.decision?url("UTF-8") + "&from=" + auditFilters.from?url("UTF-8") + "&to=" + auditFilters.to?url("UTF-8")>
<#assign pageUrl = auditPath + query + "&before=" + auditCursor?url("UTF-8")>

<#macro machine row>
    <#if row.failure == "NONE">${auditSuggestions[row.suggestion]?html} · ${categories[row.category]?html}<#elseif row.failure == "EMPTY_INPUT">${auditFailures[row.failure]?html}<#else>机审失败 · ${auditFailures[row.failure]?html}</#if>
</#macro>

<div class="content admin moderation-center">
    <section class="module moderation-center__panel" aria-labelledby="moderation-audit-title">
        <div class="moderation-center__heading">
            <h1 id="moderation-audit-title">审核日志</h1>
            <div class="moderation-center__actions">
                <a class="btn" href="${moderationPath?html}">返回复核列表</a>
                <a class="btn" href="${moderationPath?html}/rules">审核规则</a>
            </div>
        </div>
        <form class="moderation-center__filters" action="${auditPath?html}" method="get">
            <label>开始日期 <input type="date" name="from" value="${auditFilters.from?html}"></label>
            <label>结束日期 <input type="date" name="to" value="${auditFilters.to?html}"></label>
            <label>来源 <select name="scene"><option value="">全部</option>
                <#list auditScenes as source><option value="${source.id?html}"<#if auditFilters.scene == source.id> selected</#if>>${source.label?html}</option></#list>
            </select></label>
            <label>机审结论 <select name="suggestion"><option value="">全部</option>
                <#list auditSuggestions as key, label><option value="${key?html}"<#if auditFilters.suggestion == key> selected</#if>>${label?html}</option></#list>
            </select></label>
            <label>站内处置 <select name="decision"><option value="">全部</option>
                <#list auditActions as key, label><option value="${key?html}"<#if auditFilters.decision == key> selected</#if>>${label?html}</option></#list>
            </select></label>
            <button type="submit" class="btn green">筛选</button>
        </form>
        <ul class="moderation-center__queue">
            <#list auditEntries as row>
                <li><a href="${(pageUrl + '&entry=' + row.oId?url('UTF-8'))?html}#audit-detail">
                    <span class="moderation-center__row-meta"><strong>${auditSceneLabels[row.scene]?html}</strong>
                        <time>${row.createdAt?number_to_datetime?string("yyyy-MM-dd HH:mm:ss")}</time></span>
                    <span class="moderation-center__meta">提交人：${(row.submitter!"未记录")?html}</span>
                    <span class="moderation-center__summary"><#if (row.summary!"")?has_content>${row.summary?html}<#else>未留存摘要</#if></span>
                    <span class="moderation-center__row-meta moderation-center__audit-outcomes"><span>机审：<@machine row=row/></span>
                        <span>站内：${auditActions[row.decision]?html}</span></span>
                </a></li>
            <#else>
                <li class="moderation-center__empty">暂无审核日志</li>
            </#list>
        </ul>
        <#if auditCursor?has_content || auditNext??>
            <nav class="moderation-center__actions" aria-label="日志分页">
                <#if auditCursor?has_content><a class="btn" href="${(auditPath + query)?html}">回到最新</a></#if>
                <#if auditNext??><a class="btn" href="${(auditPath + query + '&before=' + auditNext?url('UTF-8'))?html}">更早记录</a></#if>
            </nav>
        </#if>
    </section>
    <#if auditDetail??>
        <dialog class="moderation-center__dialog" id="audit-detail" aria-labelledby="audit-detail-title" data-moderation-initial>
            <header class="moderation-center__dialog-head">
                <h2 id="audit-detail-title">${auditSceneLabels[auditDetail.scene]?html} · 审核详情</h2>
                <a class="moderation-center__close" href="${pageUrl?html}" aria-label="关闭" data-moderation-exit>×</a>
            </header>
            <div class="moderation-center__audit-summary">
                <h3>送审摘要</h3>
                <#if (auditDetail.fields![])?has_content>
                    <dl class="moderation-center__comparison">
                        <#list auditDetail.fields as field><div><dt>${field.label?html}</dt><dd>${field.value?html}</dd></div></#list>
                    </dl>
                <#elseif (auditDetail.summary!"")?has_content><p>${auditDetail.summary?html}</p>
                <#else><p class="moderation-center__meta">未留存摘要</p></#if>
            </div>
            <dl class="moderation-center__comparison">
                <div><dt>提交人</dt><dd>${(auditDetail.submitter!"未记录")?html}</dd></div>
                <div><dt>时间</dt><dd>${auditDetail.createdAt?number_to_datetime?string("yyyy-MM-dd HH:mm:ss")}</dd></div>
                <div><dt>机审</dt><dd><@machine row=auditDetail/></dd></div>
                <div><dt>站内处置</dt><dd>${auditActions[auditDetail.decision]?html}</dd></div>
                <div><dt>预设</dt><dd>${auditPreset?html}<#if auditPresetRevision gt 0> · v${auditPresetRevision?c}</#if></dd></div>
                <div><dt>规则版本</dt><dd>${auditDetail.policyRevision?c}</dd></div>
                <div><dt>日志编号</dt><dd>${auditDetail.oId?html}</dd></div>
            </dl>
            <#if auditDetail.reviewId?has_content || auditContentPath?has_content>
                <footer class="moderation-center__dialog-actions">
                    <#if auditContentPath?has_content><a class="btn" href="${(servePath + auditContentPath)?html}">查看原文</a></#if>
                    <#if auditDetail.reviewId?has_content><a class="btn green" href="${moderationPath?html}?entry=${auditDetail.reviewId?url('UTF-8')}#moderation-detail">查看复核</a></#if>
                </footer>
            </#if>
        </dialog>
        <script defer src="${staticServePath}/js/moderation-presets${miniPostfix}.js?${staticResourceVersion}&amp;presets-ui=1"></script>
    </#if>
</div>
