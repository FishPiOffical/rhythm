<#assign moderationPath = servePath + "/admin/content-moderation">
<#assign scenes = {"ARTICLE":"文章", "COMMENT":"评论", "PARAGRAPH":"段评", "BREEZEMOON":"清风明月"}>
<#assign states = {"pending":"待复核", "approved":"已通过", "removed":"已下架", "stale":"已失效"}>
<#assign reasons = {"REVIEW":"存疑", "UNAVAILABLE":"审核不可用"}>
<#assign parts = {"TITLE_TAGS":"标题和标签", "BODY":"正文", "REWARD":"付费正文", "COMMENT":"评论", "BREEZEMOON":"清风明月"}>
<#assign suggestions = {"PASS":"通过", "BLOCK":"拒绝", "REVIEW":"存疑", "UNKNOWN":"未知"}>
<#assign categories = {"NORMAL":"正常", "SPAM":"垃圾信息", "ADVERTISING":"广告", "POLITICS":"涉政", "TERRORISM":"暴恐", "ABUSE":"辱骂", "PORNOGRAPHY":"色情", "FLOOD":"灌水", "CONTRABAND":"违禁", "MEANINGLESS":"无意义", "UNKNOWN":"未知"}>
<#assign decisions = {"PASS":"通过", "REJECT":"拒绝", "REVIEW":"放行并复核", "UNAVAILABLE":"审核不可用，放行并复核"}>

<#macro reviewStatus value>
    <span class="moderation-center__badge moderation-center__badge--${value?html}">${(states[value]!value)?html}</span>
</#macro>

<#macro outcome data>
    <li>
        <strong>${(parts[data.part]!data.part)?html}</strong>
        <span>机审：${(suggestions[data.suggestion]!data.suggestion)?html} · ${(categories[data.category]!data.category)?html}</span>
        <span>站内：${(decisions[data.decision]!data.decision)?html}</span>
    </li>
</#macro>

<#if rulePage??>
    <#include "content-moderation-rules.ftl">
<#elseif auditPage??>
    <#include "content-moderation-audit.ftl">
<#else>
<#assign filters = "status=" + status + "&amp;scene=" + scene + "&amp;reason=" + reason>
<div class="content admin moderation-center<#if moderationDetail??> moderation-center--with-detail</#if>">
    <section class="module moderation-center__panel" aria-labelledby="moderation-title">
        <div class="moderation-center__heading">
            <h1 id="moderation-title">审核中心</h1>
            <div class="moderation-center__actions">
                <a class="btn" href="${moderationPath?html}/audit">审核日志</a>
                <a class="btn" href="${moderationPath?html}/rules">审核规则</a>
            </div>
        </div>
        <form class="moderation-center__filters" action="${moderationPath?html}" method="get">
            <label>状态 <select name="status"><#list states as key, label><option value="${key}"<#if status == key> selected</#if>>${label}</option></#list></select></label>
            <label>场景 <select name="scene"><option value="">全部</option><#list scenes as key, label><option value="${key}"<#if scene == key> selected</#if>>${label}</option></#list></select></label>
            <label>原因 <select name="reason"><option value="">全部</option><#list reasons as key, label><option value="${key}"<#if reason == key> selected</#if>>${label}</option></#list></select></label>
            <button type="submit" class="btn">筛选</button>
        </form>
        <ul class="moderation-center__queue">
            <#list entries as entry>
                <li>
                    <a href="${moderationPath?html}?${filters}&amp;p=${page?c}&amp;entry=${entry.id?html}#moderation-detail"<#if moderationDetail?? && moderationDetail.id == entry.id> aria-current="true"</#if>>
                        <span class="moderation-center__row-meta">
                            <span>${(scenes[entry.scene]!entry.scene)?html} · ${(reasons[entry.reason]!entry.reason)?html}</span>
                            <@reviewStatus value=entry.status/>
                        </span>
                        <#if entry.title?has_content><strong class="moderation-center__row-title">${entry.title?html}</strong></#if>
                        <#if entry.summary?has_content>
                            <span class="moderation-center__summary">${entry.summary?html}</span>
                        <#elseif !entry.hasContent>
                            <span class="moderation-center__summary moderation-center__meta">原版本不可预览</span>
                        <#elseif !entry.title?has_content>
                            <span class="moderation-center__summary moderation-center__meta">无文字摘要</span>
                        </#if>
                    </a>
                </li>
            <#else>
                <li class="moderation-center__empty">暂无记录</li>
            </#list>
        </ul>
        <#if page gt 1 || hasNext>
            <nav class="moderation-center__actions" aria-label="分页">
                <#if page gt 1><a class="btn" href="${moderationPath?html}?${filters}&amp;p=${(page - 1)?c}">上一页</a></#if>
                <#if hasNext><a class="btn" href="${moderationPath?html}?${filters}&amp;p=${(page + 1)?c}">下一页</a></#if>
            </nav>
        </#if>
    </section>
    <#if moderationDetail??>
        <section class="module moderation-center__panel" id="moderation-detail" aria-labelledby="moderation-detail-title">
            <div class="moderation-center__heading">
                <h2 id="moderation-detail-title">${(scenes[moderationDetail.scene]!moderationDetail.scene)?html} <span class="moderation-center__meta">#${moderationDetail.target?html}</span></h2>
                <@reviewStatus value=moderationDetail.status/>
            </div>
            <ul class="moderation-center__outcomes"><#list moderationDetail.evidence as item><@outcome data=item/></#list></ul>
            <#if moderationDetail.body??>
                <div class="moderation-center__body">
                    <#if moderationDetail.title??>
                        <h3>${moderationDetail.title?html}</h3>
                        <#if moderationDetail.tags?has_content><span class="moderation-center__meta">${moderationDetail.tags?html}</span></#if>
                    </#if>
                    <label>正文 <textarea readonly rows="8">${moderationDetail.body?html}</textarea></label>
                    <#if moderationDetail.reward?has_content>
                        <label>付费正文 <textarea readonly rows="5">${moderationDetail.reward?html}</textarea></label>
                    </#if>
                </div>
                <#if moderationDetail.status == "pending">
                    <form class="moderation-center__actions moderation-center__actions--review" action="${moderationPath?html}/${moderationDetail.id?html}/review" method="post">
                        <input type="hidden" name="reviewCsrf" value="${reviewCsrf?html}">
                        <button class="btn green" type="submit" name="decision" value="approved">通过</button>
                        <button class="btn red" type="submit" name="decision" value="removed">下架</button>
                    </form>
                </#if>
            <#elseif moderationDetail.status == "pending" || moderationDetail.status == "stale">
                <p class="moderation-center__body moderation-center__meta">原版本已变化或不存在</p>
            </#if>
        </section>
    </#if>
</div>
</#if>
