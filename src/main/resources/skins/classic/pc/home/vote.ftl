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
<#include "../macro-head.ftl">
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <@head title="${voteAdmin?string('评选管理','鱼派评选')} - ${symphonyLabel}"></@head>
    <link rel="stylesheet" href="${staticServePath}/css/contest.css?${staticResourceVersion}"/>
</head>
<body>
<#include "../header.ftl">
<#include "/classic/shared/contest.ftl">
<#include "../footer.ftl">
<script src="${staticServePath}/js/contest${miniPostfix}.js?${staticResourceVersion}&amp;rev=f21b6d8ee863"></script>
</body>
</html>
