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
<#if isLoggedIn && currentUser?? && currentUser.oId??>
    <a id="garden-envelope-send" data-garden-actor="${currentUser.oId?html}"
       href="https://new.fishpi.cn/garden?tab=envelope" target="_blank" rel="noopener noreferrer"
       title="在新版发游园红包" style="display:inline-block;vertical-align:top;line-height:30px;font-size:13px;margin:0 4px">发游园红包 ↗</a>
</#if>
