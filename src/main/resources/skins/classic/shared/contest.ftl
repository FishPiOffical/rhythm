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
        <div>
            <a href="${servePath}/<#if voteAdmin>admin<#else>activities</#if>" class="ct-back">← <#if voteAdmin>返回后台<#else>活动中心</#if></a>
            <h1>${voteAdmin?string("评选管理", "鱼派评选")}</h1>
        </div>
        <div class="ct-actions">
            <#if voteAdmin>
                <a class="ct-button" href="${servePath}/vote">评选大厅</a>
                <a class="ct-button ct-primary" href="?new=1">发起评选</a>
            <#elseif isLoggedIn && "adminRole" == currentUser.userRole && permissions["menuAdmin"].permissionGrant>
                <a class="ct-button" href="${servePath}/admin/vote">评选管理</a>
            </#if>
        </div>
    </header>
    <div id="contest-notice" role="status" aria-live="polite" hidden></div>
    <div id="contest-view" aria-busy="true">正在读取活动…</div>
    <dialog id="contest-dialog" aria-labelledby="contest-dialog-title">
        <div class="ct-row">
            <h2 id="contest-dialog-title"></h2>
            <button type="button" class="ct-button" data-action="close">关闭</button>
        </div>
        <div id="contest-dialog-body"></div>
    </dialog>
    <noscript>请启用 JavaScript 后参与评选。</noscript>
</main>
