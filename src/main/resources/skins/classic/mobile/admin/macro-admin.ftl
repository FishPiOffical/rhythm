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
<#macro admin type>
<#include "../macro-head.ftl">
<!DOCTYPE html>
<html>
    <head>
        <#if type == "index">
        <@head title="${consoleIndexLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "users">
        <@head title="${userAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "addUser">
        <@head title="${addUserLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "articles">
        <@head title="${articleAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "comments">
        <@head title="${commentAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "breezemoons">
        <@head title="${breezemoonAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "addDomain">
        <@head title="${addDomainLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "domains">
        <@head title="${domainAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "tags">
        <@head title="${tagAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "addTag">
        <@head title="${addTagLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "reservedWords">
        <@head title="${reservedWordAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "addReservedWord">
        <@head title="${allReservedWordLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "addArticle">
        <@head title="${addArticleLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "invitecodes">
        <@head title="${invitecodeAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "ad">
        <@head title="${adAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "misc">
        <@head title="${miscAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "roles">
            <@head title="${rolesAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "reports">
            <@head title="${reportsAdminLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "petLogs">
            <@head title="宠物日志 - ${symphonyLabel}"></@head>
            <link rel="stylesheet" href="${staticServePath}/css/pet-admin-logs.css?${staticResourceVersion}" />
        </#if>
        <#if type == "emoji-market">
            <@head title="表情包目录审核 - ${symphonyLabel}"></@head>
            <link rel="stylesheet" href="${staticServePath}/css/emoji-market-admin.css?${staticResourceVersion}" />
        </#if>
        <#if type == "content-moderation">
            <@head title="审核中心 - ${symphonyLabel}"></@head>
            <link rel="stylesheet" href="${staticServePath}/css/content-moderation-admin.css?${staticResourceVersion}&amp;presets-ui=4" />
        </#if>
        <#if type == "auditlog">
            <@head title="${auditlogLabel} - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "pic">
            <@head title="图片审核 - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "milestones">
            <@head title="大事记管理 - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "ip">
            <@head title="IP 管理 - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "vipManage">
            <@head title="VIP 管理 - ${symphonyLabel}"></@head>
        </#if>

    </head>
    <body>
        <#include "../header.ftl">
        <div class="main">
            <div class="tab-current fn-clear">
                <div class="fn-hr5"></div>
                <div onclick="$(this).next().next().slideToggle()">
                    <#if type == "index" && permissions["menuAdmin"].permissionGrant>
                    ${consoleIndexLabel}
                    </#if>
                    <#if (type == "users" || type == "addUser") && permissions["menuAdminUsers"].permissionGrant>
                    ${userAdminLabel}
                    </#if>
                    <#if (type == "articles" || type == "addArticle") && permissions["menuAdminArticles"].permissionGrant>
                    ${articleAdminLabel}
                    </#if>
                    <#if type == "comments" && permissions["menuAdminComments"].permissionGrant>
                    ${commentAdminLabel}
                    </#if>
                    <#if type == "breezemoons" && permissions["menuAdminBreezemoons"].permissionGrant>
                    ${breezemoonAdminLabel}
                    </#if>
                    <#if (type == "domains" || type == "addDomain") && permissions["menuAdminDomains"].permissionGrant>
                    ${domainAdminLabel}
                    </#if>
                    <#if (type == "tags" || type == "addTag") && permissions["menuAdminTags"].permissionGrant>
                    ${tagAdminLabel}
                    </#if>
                    <#if (type == "reservedWords" || type == "addReservedWord") && permissions["menuAdminRWs"].permissionGrant>
                    ${reservedWordAdminLabel}
                    </#if>
                    <#if type == "invitecodes" && permissions["menuAdminIcs"].permissionGrant>
                    ${invitecodeAdminLabel}
                    </#if>
                    <#if type == "ad" && permissions["menuAdminAD"].permissionGrant>
                    ${adAdminLabel}
                    </#if>
                    <#if type == "roles" && permissions["menuAdminRoles"].permissionGrant>
                    ${rolesAdminLabel}
                    </#if>
                    <#if type == "reports" && permissions["menuAdminReports"].permissionGrant>
                    ${reportsAdminLabel}
                    </#if>
                    <#if type == "misc"  && permissions["menuAdminMisc"].permissionGrant>
                    ${miscAdminLabel}
                    </#if>
                    <#if type == "petLogs">宠物日志</#if>
                    <#if type == "emoji-market">表情包目录审核</#if>
                    <#if type == "content-moderation">审核中心</#if>
                    <#if type == "auditlog"  && permissions["menuAdmin"].permissionGrant>
                        ${auditlogLabel}
                    </#if>
                    <#if !(rhypicEnabled!false)>
                    <#if type == "pic"  && permissions["menuAdmin"].permissionGrant>
                        图片审核
                    </#if>
                    </#if>
                    <#if type == "fishGames" && permissions["menuAdmin"].permissionGrant>
                        鱼游管理
                    </#if>
                    <#if type == "ip"  && permissions["ipManage"].permissionGrant>
                        IP 管理
                    </#if>
                    <#if type == "milestones"  && permissions["menuAdminMilestone"].permissionGrant>
                        大事记管理
                    </#if>
                    <#if type == "vipManage">
                        VIP 管理
                    </#if>
                    <svg class="fn-right"><use xlink:href="#chevron-down"></use></svg>
                </div>
                <div class="fn-hr5"></div>
                <ul class="tab fn-clear fn-none">
                    <#if permissions["menuAdmin"].permissionGrant>
                    <li<#if type == "index"> class="fn-none"</#if>><a href="${servePath}/admin">${consoleIndexLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminUsers"].permissionGrant>
                    <li<#if type == "users" || type == "addUser"> class="fn-none"</#if>><a href="${servePath}/admin/users">${userAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminArticles"].permissionGrant>
                    <li<#if type == "articles" || type == "addArticle"> class="fn-none"</#if>><a href="${servePath}/admin/articles">${articleAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminComments"].permissionGrant>
                    <li<#if type == "comments"> class="fn-none"</#if>><a href="${servePath}/admin/comments">${commentAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminBreezemoons"].permissionGrant>
                    <li<#if type == "breezemoons"> class="fn-none"</#if>><a href="${servePath}/admin/breezemoons">${breezemoonAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminDomains"].permissionGrant>
                    <li<#if type == "domains" || type == "addDomain"> class="fn-none"</#if>><a href="${servePath}/admin/domains">${domainAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminTags"].permissionGrant>
                    <li<#if type == "tags" || type == "addTag"> class="fn-none"</#if>><a href="${servePath}/admin/tags">${tagAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminRWs"].permissionGrant>
                    <li<#if type == "reservedWords" || type == "addReservedWord"> class="fn-none"</#if>><a href="${servePath}/admin/reserved-words">${reservedWordAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminIcs"].permissionGrant>
                    <li<#if type == "invitecodes"> class="fn-none"</#if>><a href="${servePath}/admin/invitecodes">${invitecodeAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminAD"].permissionGrant>
                    <li<#if type == "ad"> class="fn-none"</#if>><a href="${servePath}/admin/ad">${adAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminRoles"].permissionGrant>
                    <li<#if type == "roles"> class="fn-none"</#if>><a href="${servePath}/admin/roles">${rolesAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminReports"].permissionGrant>
                    <li<#if type == "reports"> class="fn-none"</#if>><a href="${servePath}/admin/reports">${reportsAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdminMisc"].permissionGrant>
                    <li<#if type == "misc"> class="fn-none"</#if>><a href="${servePath}/admin/misc">${miscAdminLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdmin"].permissionGrant>
                    <li<#if type == "auditlog"> class="fn-none"</#if>><a href="${servePath}/admin/auditlog">${auditlogLabel}</a></li>
                    </#if>
                    <#if permissions["menuAdmin"].permissionGrant>
                        <#if !(rhypicEnabled!false)>
                        <li<#if type == "pic"> class="fn-none"</#if>><a href="${servePath}/admin/pic">图片审核</a></li>
                        </#if>
                        <li<#if type == "fishGames"> class="fn-none"</#if>><a href="${servePath}/admin/fish-games">鱼游管理</a></li>
                    </#if>
                    <#if permissions["ipManage"].permissionGrant>
                    <li<#if type == "ip"> class="fn-none"</#if>><a href="${servePath}/admin/ip">IP 管理</a></li>
                    </#if>
                    <#if isLoggedIn && "adminRole" == currentUser.userRole>
                                <a href="${servePath}/admin/emoji-market"<#if type == "emoji-market"> class="current"</#if>>表情包目录审核</a>
                    <li<#if type == "content-moderation"> class="fn-none"</#if>><a href="${servePath}/admin/content-moderation">审核中心</a></li>
                    <li><a href="${servePath}/admin/medal" target="_blank">勋章管理</a></li>
                    <#if permissions["menuAdmin"].permissionGrant>
                        <li><a href="${servePath}/admin/vote" target="_blank" rel="noopener">评选管理</a></li>
                    </#if>
                    <li<#if type == "petLogs"> class="fn-none"</#if>><a href="${servePath}/admin/pet-logs">宠物日志</a></li>
                    <li><a href="${servePath}/admin/profession" target="_blank">职业管理</a></li>
                    </#if>
                    <li<#if type == "vipManage"> class="fn-none"</#if>><a href="${servePath}/admin/vip">VIP 管理</a></li>
                    <#if permissions["menuAdminMilestone"].permissionGrant>
                        <li<#if type == "pic"> class="fn-none"</#if>><a href="${servePath}/admin/milestones">大事记管理</a></li>
                    </#if>
                </ul>
            </div>
            <div class="fn-hr10"></div>
            <#nested>
        </div>
        <#include "../footer.ftl">
    <#if type == "comments">
        <script src="${staticServePath}/js/settings${miniPostfix}.js?${staticResourceVersion}"></script>
        <script>
            Util.parseHljs()
            Util.parseMarkdown()
        </script>
    <#elseif type == "users">
        <script src="${staticServePath}/js/admin-user${miniPostfix}.js?${staticResourceVersion}"></script>
    <#elseif type == 'reports'>
        <script>
            AdminReportHandled = function (it, id) {
                var $btn = $(it);
                $btn.attr('disabled', 'disabled').css('opacity', '0.3');
                $.ajax({
                    url: '/admin/report/' + id,
                    cache: false,
                    success: function() {
                        window.location.reload();
                    },
                    complete: function() {
                        $btn.removeAttr('disabled').css('opacity', '1');
                    },
                });
            }
            AdminReportCancel = function (it, id) {
                var $btn = $(it);
                $btn.attr('disabled', 'disabled').css('opacity', '0.3');
                $.ajax({
                    url: '/admin/report/ignore/' + id,
                    cache: false,
                    success: function() {
                        window.location.reload();
                    },
                    complete: function() {
                        $btn.removeAttr('disabled').css('opacity', '1');
                    },
                });
            }
            AdminRepeaterRemove = function (it, id, token) {
                if (it.disabled || !window.confirm('确认删除这条复读内容？')) return;
                it.disabled = true;
                $.ajax({
                    url: '/admin/repeater/' + encodeURIComponent(id) + '/remove',
                    type: 'POST',
                    headers: {'csrfToken': token},
                    cache: false,
                    success: function (result) {
                        if (result && result.code === 0) window.location.reload();
                        else Util.alert(result && result.msg ? result.msg : '删除失败');
                    },
                    error: function () { Util.alert('删除失败'); },
                    complete: function () { it.disabled = false; },
                });
            }
        </script>
    </#if>
    </body>
</html>
</#macro>
