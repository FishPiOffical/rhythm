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
<#if isLoggedIn>
<nav aria-label="新版游园" style="margin:16px 0">
    <div style="margin-bottom:6px"><strong>新版游园中心 ↗</strong>　<small>在新标签页打开</small></div>
    <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(clamp(80px,25vw,112px),1fr));line-height:2.6">
        <a href="https://new.fishpi.cn/garden" target="_blank" rel="noopener noreferrer">收支中心</a>
        <a href="https://new.fishpi.cn/garden?tab=commission" target="_blank" rel="noopener noreferrer">委托大厅</a>
        <a href="https://new.fishpi.cn/garden?tab=market" target="_blank" rel="noopener noreferrer">游园集市</a>
        <a href="https://new.fishpi.cn/garden?tab=envelope" target="_blank" rel="noopener noreferrer">游园红包</a>
        <a href="https://new.fishpi.cn/garden?tab=sect" target="_blank" rel="noopener noreferrer">宗门建设</a>
        <a href="https://new.fishpi.cn/garden?tab=garage" target="_blank" rel="noopener noreferrer">豪华车库</a>
    </div>
    <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(clamp(80px,25vw,112px),1fr));line-height:2.6">
        <a href="https://new.fishpi.cn/parking" target="_blank" rel="noopener noreferrer">抢车位</a>
        <a href="https://new.fishpi.cn/partners" target="_blank" rel="noopener noreferrer">抢搭子</a>
        <a href="https://new.fishpi.cn/pets" target="_blank" rel="noopener noreferrer">宠物家园</a>
        <a href="https://new.fishpi.cn/cultivation" target="_blank" rel="noopener noreferrer">灵宠修仙</a>
        <a href="https://new.fishpi.cn/pets/brawl" target="_blank" rel="noopener noreferrer">宠物乱斗</a>
        <a href="https://new.fishpi.cn/top/parking" target="_blank" rel="noopener noreferrer">车位周榜</a>
    </div>
</nav>
</#if>
