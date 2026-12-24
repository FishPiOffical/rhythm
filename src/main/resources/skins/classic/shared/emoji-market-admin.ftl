<#assign emojiMarketPath = servePath + "/admin/emoji-market">
<#assign emojiMarketStatuses = {"pending": "待审核", "approved": "已上架", "rejected": "已拒绝", "withdrawn": "已撤回"}>
<div class="content admin">
    <section class="module emoji-market-admin" aria-labelledby="emoji-market-title">
        <h1 id="emoji-market-title">表情包目录审核</h1>
        <nav class="emoji-market-admin__tabs" aria-label="审核状态">
            <#list emojiMarketStatuses as state, label>
                <a href="${emojiMarketPath}<#if state != 'pending'>?status=${state}</#if>"<#if status == state> aria-current="page"</#if>>${label}</a>
            </#list>
        </nav>
        <#if pack??>
            <div class="emoji-market-admin__detail">
                <h2>${pack.name?html}</h2>
                <span class="emoji-market-admin__count">${pack.count?c} 张</span>
            </div>
            <div class="emoji-market-admin__preview">
                <#list pack.items as image>
                    <img src="${image.url?html}" alt="${image.name?html}" width="76" loading="lazy" referrerpolicy="no-referrer">
                </#list>
            </div>
            <#if pack.status == "pending" || pack.status == "approved">
                <form class="emoji-market-admin__actions" action="${emojiMarketPath}/${pack.id?html}" method="post">
                    <input type="hidden" name="reviewCsrf" value="${reviewCsrf?html}">
                    <input type="hidden" name="previous" value="${pack.status?html}">
                    <#if pack.status == "pending">
                        <button class="btn green" type="submit" name="decision" value="approved">通过并上架</button>
                    </#if>
                    <button class="btn red" type="submit" name="decision" value="rejected"><#if pack.status == "approved">下架<#else>拒绝</#if></button>
                </form>
            </#if>
        <#else>
            <#list packs>
                <ul class="emoji-market-admin__list">
                    <#items as listing>
                        <li><a href="${emojiMarketPath}?status=${status?html}&amp;p=${pageNumber?c}&amp;pack=${listing.id?html}">
                            <span>${listing.name?html}</span>
                            <span class="emoji-market-admin__count">${listing.count?c} 张</span>
                        </a></li>
                    </#items>
                </ul>
            <#else>
                <p class="emoji-market-admin__empty">暂无表情包。</p>
            </#list>
            <#if pageNumber gt 1 || pageNumber lt pageCount>
                <nav class="emoji-market-admin__pages" aria-label="分页">
                    <#if pageNumber gt 1><a href="${emojiMarketPath}?status=${status?html}&amp;p=${(pageNumber - 1)?c}">上一页</a></#if>
                    <#if pageNumber lt pageCount><a href="${emojiMarketPath}?status=${status?html}&amp;p=${(pageNumber + 1)?c}">下一页</a></#if>
                </nav>
            </#if>
        </#if>
    </section>
</div>
