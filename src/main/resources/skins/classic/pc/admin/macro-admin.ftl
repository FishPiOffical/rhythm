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
        <@head title="${commentAdminLabel} - ${symphonyLabel}">
        </@head>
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
        <#if type == "ip">
            <@head title="IP 管理 - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "milestones">
            <@head title="大事记管理 - ${symphonyLabel}"></@head>
        </#if>
        <#if type == "vipManage">
            <@head title="VIP 管理 - ${symphonyLabel}"></@head>
        </#if>
        <link rel="stylesheet" href="${staticServePath}/css/home.css?${staticResourceVersion}" />
    </head>
    <body>
        <#include "../header.ftl">
        <div class="main">
            <div class="wrapper">
                <#nested>
                <div class="side">
                    <div class="module">
                        <div class="module-panel fn-oh">
                            <nav class="home-menu">
                                <#if permissions["menuAdmin"].permissionGrant>
                                <a href="${servePath}/admin"<#if type == "index"> class="current"</#if>>${consoleIndexLabel}</a>
                                </#if>
                                <#if permissions["menuAdminUsers"].permissionGrant>
                                <a href="${servePath}/admin/users"<#if type == "users" || type == "addUser"> class="current"</#if>>${userAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminArticles"].permissionGrant>
                                <a href="${servePath}/admin/articles"<#if type == "articles" || type == "addArticle"> class="current"</#if>>${articleAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminComments"].permissionGrant>
                                <a href="${servePath}/admin/comments"<#if type == "comments"> class="current"</#if>>${commentAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminBreezemoons"].permissionGrant>
                                <a href="${servePath}/admin/breezemoons"<#if type == "breezemoons"> class="current"</#if>>${breezemoonAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminDomains"].permissionGrant>
                                <a href="${servePath}/admin/domains"<#if type == "domains" || type == "addDomain"> class="current"</#if>>${domainAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminTags"].permissionGrant>
                                <a href="${servePath}/admin/tags"<#if type == "tags" || type == "addTag"> class="current"</#if>>${tagAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminRWs"].permissionGrant>
                                <a href="${servePath}/admin/reserved-words"<#if type == "reservedWords" || type == "addReservedWord"> class="current"</#if>>${reservedWordAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminIcs"].permissionGrant>
                                <a href="${servePath}/admin/invitecodes"<#if type == "invitecodes"> class="current"</#if>>${invitecodeAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminAD"].permissionGrant>
                                <a href="${servePath}/admin/ad"<#if type == "ad"> class="current"</#if>>${adAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminRoles"].permissionGrant>
                                <a href="${servePath}/admin/roles"<#if type == "roles"> class="current"</#if>>${rolesAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminReports"].permissionGrant>
                                <a href="${servePath}/admin/reports"<#if type == "reports"> class="current"</#if>>${reportsAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdminMisc"].permissionGrant>
                                <a href="${servePath}/admin/misc"<#if type == "misc"> class="current"</#if>>${miscAdminLabel}</a>
                                </#if>
                                <#if permissions["menuAdmin"].permissionGrant>
                                <a href="${servePath}/admin/auditlog"<#if type == "auditlog"> class="current"</#if>>${auditlogLabel}</a>
                                </#if>
                                <#if permissions["menuAdmin"].permissionGrant>
                                    <#if !(rhypicEnabled!false)>
                                    <a href="${servePath}/admin/pic"<#if type == "pic"> class="current"</#if>>图片审核</a>
                                    </#if>
                                    <a href="${servePath}/admin/fish-games"<#if type == "fishGames"> class="current"</#if>>鱼游管理</a>
                                </#if>
                                <#if permissions["ipManage"].permissionGrant>
                                    <a href="${servePath}/admin/ip"<#if type == "ip"> class="current"</#if>>IP 管理</a>
                                </#if>
                                <#if isLoggedIn && "adminRole" == currentUser.userRole>
                                <a href="${servePath}/admin/emoji-market"<#if type == "emoji-market"> class="current"</#if>>表情包目录审核</a>
                                <a href="${servePath}/admin/content-moderation"<#if type == "content-moderation"> class="current"</#if>>审核中心</a>
                                <a href="${servePath}/admin/medal" target="_blank">勋章管理</a>
                                <#if permissions["menuAdmin"].permissionGrant>
                                    <a href="${servePath}/admin/vote" target="_blank" rel="noopener">评选管理</a>
                                </#if>
                                <a href="${servePath}/admin/pet-logs"<#if type == "petLogs"> class="current"</#if>>宠物日志</a>
                                <a href="${servePath}/admin/profession" target="_blank">职业管理</a>
                                </#if>
                                <a href="${servePath}/admin/vip"<#if type == "vipManage"> class="current"</#if>>VIP 管理</a>
                                <#if permissions["menuAdminMilestone"].permissionGrant>
                                    <a href="${servePath}/admin/milestones"<#if type == "milestones" || type == "milestone"> class="current"</#if>>大事记管理</a>
                                </#if>
                            </nav>
                        </div>
                    </div>
                </div>
            </div>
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
        <#elseif type == 'auditlog'>
        <script>
            $('.auditlogUA').each(function () {
                var ua = $(this).data('ua'),
                        name = Util.getDeviceByUa(ua)
                if (name !== '') {
                    $(this).html('via ' + name)
                }
            })
        </script>
        </#if>
    </body>
</html>
</#macro>
