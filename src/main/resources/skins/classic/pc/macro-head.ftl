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
<#macro head title>
<#include "/classic/shared/frontend-usage.ftl">
<meta charset="utf-8" />
<meta http-equiv="X-UA-Compatible" content="IE=edge">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=0" />
<meta name="applicable-device" content="pc,mobile" />
<#if hasSystemTitle>
<title>${systemTitle}</title>
<#else>
<title>${title}</title>
</#if>
<#nested>
<link rel="preconnect" href="${staticServePath}">
<meta name="copyright" content="B3log" />
<meta http-equiv="Window-target" content="_top" />
<link rel="stylesheet" href="${staticServePath}/css/responsive.css?${staticResourceVersion}" />
<link rel="stylesheet" href="${staticServePath}/css/base.css?${staticResourceVersion}" />
<link rel="stylesheet" href="${staticServePath}/css/frontend-switch.css?${staticResourceVersion}-first-switch" />
<script defer src="${staticServePath}/js/frontend-switch${miniPostfix}.js?${staticResourceVersion}-first-switch"></script>
<link rel="stylesheet" href="${staticServePath}/css/profession.css?${staticResourceVersion}&amp;profession-ui-v20260804c" />
<link rel="icon" type="image/png" href="${iconURL}" />
<link rel="apple-touch-icon" href="${staticServePath}/images/faviconH.png">
<link rel="search" type="application/opensearchdescription+xml" title="Rym" href="/opensearch.xml">
<link rel="stylesheet" href="${staticServePath}/js/lib/tooltips/tooltips.min.css?${staticResourceVersion}">
<#--<link rel="stylesheet" href="${staticServePath}/css/theme/dark.css?${staticResourceVersion}" />-->
${siteVisitStatCode}
<script type="text/javascript" charset="UTF-8" src="https://cdn.wwads.cn/js/makemoney.js"></script>
<meta name="baidu-site-verification" content="codeva-wF3TNphcy6" />
<script src="https://file.fishpi.cn/darkreader.js?${staticResourceVersion}-svg-batch"></script>
<script src="${staticServePath}/js/color-mode.min.js?${staticResourceVersion}"></script>
<script>
    (function () {
        var loadEmbedScript = function () {
            if (document.getElementById('adventext-embed-script')) {
                return;
            }

            var script = document.createElement('script');
            script.id = 'adventext-embed-script';
            script.src = 'https://room.adventext.fun/embed.min.js?${staticResourceVersion}';
            script.async = true;
            document.head.appendChild(script);
        };

        var scheduleLoad = function () {
            if ('requestIdleCallback' in window) {
                window.requestIdleCallback(loadEmbedScript, {timeout: 3000});
                return;
            }
            window.setTimeout(loadEmbedScript, 0);
        };

        if (document.readyState === 'complete') {
            scheduleLoad();
            return;
        }

        window.addEventListener('load', scheduleLoad, {once: true});
    })();
</script>
<#if isLoggedIn && currentUser?? && currentUser.oId??>
<script>
    (function () {
        var extensionLoaded = false;

        var loadExtensionScript = function () {
            if (extensionLoaded) {
                return;
            }

            extensionLoaded = true;
            import('https://ext.adventext.fun/api/items/${currentUser.oId}/loader.js').catch(function () {
                console.warn('Adventext extension loader failed');
            });
        };

        var scheduleLoad = function () {
            if ('requestIdleCallback' in window) {
                window.requestIdleCallback(loadExtensionScript, {timeout: 3000});
                return;
            }
            window.setTimeout(loadExtensionScript, 1000);
        };

        if (document.readyState !== 'loading') {
            scheduleLoad();
            return;
        }

        document.addEventListener('DOMContentLoaded', scheduleLoad, {once: true});
    })();
</script>
</#if>
</#macro>
