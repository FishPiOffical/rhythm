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
<main id="contest" class="main contest" data-admin="${voteAdmin?c}">
    <header class="ct-head">
        <a href="${servePath}/<#if voteAdmin>admin<#else>activities</#if>" class="ct-back">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 12H4m7 7-7-7 7-7"/></svg>
            <#if voteAdmin>返回后台<#else>活动中心</#if>
        </a>
        <div class="ct-actions">
            <#if voteAdmin>
                <a href="${servePath}/vote">评选大厅</a>
                <a class="ct-button ct-primary ct-create" href="?new=1">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5v14M5 12h14"/></svg>发起评选
                </a>
            <#elseif isLoggedIn && "adminRole" == currentUser.userRole && permissions["menuAdmin"].permissionGrant>
                <a href="${servePath}/admin/vote">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h9m5 0h2M4 17h2m5 0h9"/><circle cx="15.5" cy="7" r="2.5"/><circle cx="8.5" cy="17" r="2.5"/></svg>
                    评选管理
                </a>
            </#if>
        </div>
    </header>
    <div id="contest-notice" role="status" aria-live="polite" hidden></div>
    <div id="contest-view" aria-busy="true"><p class="ct-loading">正在读取活动…</p></div>
    <dialog id="contest-dialog" aria-labelledby="contest-dialog-title">
        <div class="ct-row">
            <h2 id="contest-dialog-title"></h2>
            <button type="button" class="ct-button ct-close" aria-label="关闭" data-action="close">
                <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 6 12 12M6 18 18 6"/></svg>
            </button>
        </div>
        <div id="contest-dialog-body"></div>
    </dialog>
    <noscript>请启用 JavaScript 后参与评选。</noscript>
</main>
