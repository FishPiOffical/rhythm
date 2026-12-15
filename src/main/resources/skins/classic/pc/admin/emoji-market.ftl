<#--

    Rhythm - A modern community (forum/BBS/SNS/blog) platform written in Java.
    Modified version from Symphony, Thanks Symphony :)
    Copyright (C) 2012-present, b3log.org

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.

-->
<#include "macro-admin.ftl">
<@admin "emoji-market">
<div class="content admin">
    <div class="module">
        <div class="module-header"><h2>表情包目录审核</h2></div>
        <div class="module-panel">
            <p>
                <a href="${servePath}/admin/emoji-market">待审核</a> ·
                <a href="${servePath}/admin/emoji-market?status=approved">已上架</a> ·
                <a href="${servePath}/admin/emoji-market?status=rejected">已拒绝</a> ·
                <a href="${servePath}/admin/emoji-market?status=withdrawn">已撤回</a>
            </p>
            <#if pack??>
                <h3>${pack.name?html}（${pack.count?c} 张）</h3>
                <#list pack.items as image>
                    <img src="${image.url?html}" alt="${image.name?html}" width="76" loading="lazy" referrerpolicy="no-referrer">
                </#list>
                <#if pack.status == "pending" || pack.status == "approved">
                    <form action="${servePath}/admin/emoji-market/${pack.id?html}" method="post">
                        <input type="hidden" name="reviewCsrf" value="${reviewCsrf?html}">
                        <input type="hidden" name="previous" value="${pack.status?html}">
                        <#if pack.status == "pending"><button type="submit" name="decision" value="approved">通过并上架</button></#if>
                        <button type="submit" name="decision" value="rejected"><#if pack.status == "approved">下架<#else>拒绝</#if></button>
                    </form>
                </#if>
            <#else>
                <ul>
                    <#list packs as listing>
                        <li><a href="${servePath}/admin/emoji-market?status=${status?html}&amp;p=${pageNumber?c}&amp;pack=${listing.id?html}">${listing.name?html}</a> · ${listing.count?c} 张</li>
                    <#else>
                        <li>暂无表情包。</li>
                    </#list>
                </ul>
                <#if pageNumber gt 1><a href="${servePath}/admin/emoji-market?status=${status?html}&amp;p=${(pageNumber - 1)?c}">上一页</a></#if>
                <#if pageNumber lt pageCount><a href="${servePath}/admin/emoji-market?status=${status?html}&amp;p=${(pageNumber + 1)?c}">下一页</a></#if>
            </#if>
        </div>
    </div>
</div>
</@admin>
