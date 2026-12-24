<form class="frontend-switch" method="post" action="/__frontend/modern">
    <input type="hidden" name="next" value="/">
    <button type="submit" class="frontend-switch__button">
        <svg viewBox="0 0 20 20" aria-hidden="true" focusable="false">
            <path d="M3 7h13m-4-4 4 4m1 6H4m4 4-4-4"/>
        </svg>
        <span>切换新版</span>
    </button>
    <dialog class="frontend-switch__dialog" aria-labelledby="frontend-switch-title">
        <div class="frontend-switch__notice">
            <header class="frontend-switch__brand">
                <img src="${staticServePath}/images/favicon.png" width="36" height="36" alt="">
                <h2 id="frontend-switch-title">切换到新版？</h2>
            </header>
            <div class="frontend-switch__content">
                <ol class="frontend-switch__details">
                    <li><strong>首页自动跳转</strong><p>切换后，在此浏览器打开 fishpi.cn 首页，会自动前往新版 <b>new.fishpi.cn</b>。</p></li>
                    <li><strong>其他链接照常打开</strong><p>直接访问经典版的帖子、聊天室等链接，不会自动跳转。</p></li>
                    <li><strong>随时切回</strong><p>在新版同一位置点「切回经典版」，就会取消首页自动跳转。</p></li>
                </ol>
                <div class="frontend-switch__actions">
                    <button type="button" class="frontend-switch__cancel" autofocus>暂不切换</button>
                    <button type="submit" class="frontend-switch__confirm">前往新版 <span aria-hidden="true">→</span></button>
                </div>
            </div>
        </div>
    </dialog>
</form>
