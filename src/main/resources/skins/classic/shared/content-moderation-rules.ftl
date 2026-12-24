<#assign actions = {"PASS":"通过", "REVIEW":"放行并复核", "REJECT":"拒绝", "RETRY":"拒绝并提示重试"}>
<#assign suggestions = suggestions + {"UNKNOWN":"建议未知"}>
<#assign rulesPath = moderationPath + "/rules">
<#macro formContext>
    <input type="hidden" name="reviewCsrf" value="${reviewCsrf?html}">
    <input type="hidden" name="revision" value="${policyRevision?c}">
</#macro>

<div class="content admin moderation-center">
    <section class="module moderation-center__panel" aria-labelledby="moderation-rules-title">
        <div class="moderation-center__heading">
            <h1 id="moderation-rules-title">审核规则</h1>
            <div class="moderation-center__actions">
                <a class="btn" href="${moderationPath?html}">返回复核列表</a>
                <a class="btn" href="#rule-history" data-moderation-open>应用记录</a>
                <a class="btn green" href="#preset-manager" data-moderation-open>预设管理</a>
            </div>
        </div>
        <#if ruleNotice??><p class="moderation-center__notice" role="status">${ruleNotice?html}</p></#if>
        <table class="moderation-center__sources" aria-labelledby="moderation-rules-title">
            <thead><tr><th scope="col">来源</th><th scope="col">当前预设</th><th scope="col">操作</th></tr></thead>
            <tbody>
            <#list policySources as source>
                <tr>
                    <th scope="row">${source.label?html}</th>
                    <td>${source.name?html}<#if source.revision gt 0><span class="moderation-center__meta"> · v${source.revision?c}</span></#if></td>
                    <td><a class="moderation-center__link" href="#change-${source.id?html}" data-moderation-open aria-label="更换${source.label?html}预设">更换</a></td>
                </tr>
            </#list>
            </tbody>
        </table>
    </section>

    <#list policySources as source>
        <dialog class="moderation-center__dialog" id="change-${source.id?html}" aria-labelledby="change-${source.id?html}-title">
            <header class="moderation-center__dialog-head">
                <h2 id="change-${source.id?html}-title">更换预设 · ${source.label?html}</h2>
                <a href="#moderation-rules-title" class="moderation-center__close" data-moderation-close aria-label="关闭">×</a>
            </header>
            <form class="moderation-center__body" action="${rulesPath?html}/apply" method="post">
                <@formContext/>
                <input type="hidden" name="ruleScene" value="${source.id?html}">
                <fieldset class="moderation-center__preset-options">
                    <legend>预设</legend>
                    <#list source.choices as preset>
                        <#assign unavailable = preset.reasons?has_content>
                        <#assign reasonId = "reason-" + source.id + "-" + preset?index?c>
                        <label class="moderation-center__preset-option">
                            <input type="radio" name="presetChoice" value="${preset.key?html}:${preset.revision?c}"
                                   <#if preset.current || unavailable>disabled<#else>required</#if><#if unavailable> aria-describedby="${reasonId?html}"</#if>>
                            <span class="moderation-center__preset-info">
                                <span>${preset.name?html}<#if preset.revision gt 0><span class="moderation-center__meta"> · v${preset.revision?c}</span></#if></span>
                                <#if unavailable>
                                    <span id="${reasonId?html}" class="moderation-center__meta"><#list preset.reasons as reason>${reason?html}<#sep>；</#list></span>
                                </#if>
                            </span>
                            <#if preset.current><span class="moderation-center__badge">使用中</span>
                            <#elseif unavailable><span class="moderation-center__badge">不可用</span></#if>
                        </label>
                    </#list>
                </fieldset>
                <footer class="moderation-center__dialog-actions">
                    <a class="btn" href="#moderation-rules-title" data-moderation-close>取消</a>
                    <#if source.canChange><button class="btn green" type="submit" name="confirmApply" value="yes">确认更换</button>
                    <#else><a class="btn green" href="#preset-manager" data-moderation-open>管理预设</a></#if>
                </footer>
            </form>
        </dialog>
    </#list>

    <dialog class="moderation-center__dialog" id="preset-manager" aria-labelledby="moderation-presets-title">
        <header class="moderation-center__dialog-head">
            <h2 id="moderation-presets-title">预设管理</h2>
            <a href="#moderation-rules-title" class="moderation-center__close" data-moderation-close aria-label="关闭">×</a>
        </header>
        <div class="moderation-center__body">
            <#if presetSaved!false><p class="moderation-center__notice" role="status">预设已保存，当前绑定不变</p></#if>
            <ul class="moderation-center__bindings">
                <#list policyPresets as preset>
                    <li>
                        <div><strong>${preset.name?html}</strong><div class="moderation-center__meta"><#if preset.builtIn>默认 · </#if>v${preset.revision?c}</div></div>
                        <a class="moderation-center__link" href="${rulesPath?html}?preset=${preset.key?html}#preset-editor"><#if preset.builtIn>复制<#else>编辑</#if></a>
                    </li>
                </#list>
            </ul>
        </div>
        <footer class="moderation-center__dialog-actions">
            <a class="btn green" href="${rulesPath?html}?ruleScene=ARTICLE#preset-editor">新建预设</a>
        </footer>
    </dialog>

    <#if rulePage.scene??>
        <dialog class="moderation-center__dialog moderation-center__dialog--wide" id="preset-editor" aria-labelledby="moderation-editor-title" data-moderation-initial>
            <header class="moderation-center__dialog-head">
                <h2 id="moderation-editor-title"><#if rulePage.editorKey?has_content>编辑预设<#elseif rulePage.storedPreset??>复制 · ${rulePage.storedPreset.name?html}<#else>新建预设</#if></h2>
                <a href="${rulesPath?html}#preset-manager" class="moderation-center__close" aria-label="关闭并返回预设管理" data-moderation-exit>×</a>
            </header>
            <form class="moderation-center__body" action="${moderationPath?html}/preview#preset-editor" method="post" data-moderation-preview>
                <@formContext/>
                <input type="hidden" name="ruleScene" value="${rulePage.scene?html}">
                <input type="hidden" name="preset" value="${rulePage.sourcePreset?html}">
                <input type="hidden" name="editorPreset" value="${rulePage.editorKey?html}">
                <input type="hidden" name="presetRevision" value="${rulePage.editorRevision?c}">
                <label>预设名称 <input type="text" name="presetName" maxlength="64" value="${rulePage.editorName?html}" required></label>
                <details class="moderation-center__rule-group">
                <summary>分类规则</summary>
                <div class="moderation-center__rule-body">
                <#list rulePage.groups as group>
                    <details class="moderation-center__advanced" data-rule-group>
                        <summary>机审：${suggestions[group.suggestion]?html}</summary>
                        <ul class="moderation-center__rule-summary" data-rule-summary>
                            <#list group.summary as action, labels>
                                <li><strong>${actions[action]?html}</strong><span><#list labels as category>${categories[category]?html}<#sep>、</#list></span></li>
                            </#list>
                        </ul>
                            <div class="moderation-center__matrix">
                                <#list group.cells as cell>
                                    <label>${categories[cell.category]?html}
                                        <select name="rule.${cell.key?html}" data-rule-category="${categories[cell.category]?html}">
                                            <#list cell.actions as action>
                                                <option value="${action?html}"<#if cell.value == action> selected</#if>>${actions[action]?html}</option>
                                            </#list>
                                        </select>
                                    </label>
                                </#list>
                            </div>
                    </details>
                </#list>
                </div>
                </details>
                <details class="moderation-center__rule-group"<#if rulePage.result??> open</#if>>
                <summary>试跑规则</summary>
                <div class="moderation-center__rule-body">
                <span class="moderation-center__meta">对照：${rulePage.sceneLabel?html}</span>
                <div class="moderation-center__filters">
                    <label>机审建议 <select name="sampleSuggestion"><#list suggestions as key, label><option value="${key}"<#if rulePage.result?? && rulePage.result.suggestion == key> selected</#if>>${label}</option></#list></select></label>
                    <label>分类 <select name="sampleCategory"><#list categories as key, label><option value="${key}"<#if rulePage.result?? && rulePage.result.category == key> selected</#if>>${label}</option></#list></select></label>
                    <button class="btn" type="submit" name="mode" value="fixed" formnovalidate>模拟结果</button>
                </div>
                <label>测试文本 <textarea name="sample" rows="3" maxlength="4096">${rulePage.sample?html}</textarea></label>
                <div class="moderation-center__actions"><button class="btn" type="submit" name="mode" value="provider" formnovalidate>调用七牛试跑</button></div>
                <div data-preview-status role="status"></div>
                <dl class="moderation-center__comparison" data-preview-result aria-live="polite"<#if !rulePage.result??> hidden</#if>>
                    <div><dt>机审</dt><dd data-result-signal><#if rulePage.result??><#if !rulePage.result.verified>审核不可用 · </#if>${suggestions[rulePage.result.suggestion]?html} · ${categories[rulePage.result.category]?html}</#if></dd></div>
                    <div><dt>当前规则</dt><dd data-result-current><#if rulePage.result??>${actions[rulePage.result.current]?html}</#if></dd></div>
                    <div><dt>预设草稿</dt><dd data-result-draft><#if rulePage.result??>${actions[rulePage.result.draft]?html}</#if></dd></div>
                </dl>
                </div>
                </details>
                <footer class="moderation-center__dialog-actions">
                    <a class="btn" href="${rulesPath?html}#preset-manager" data-moderation-exit>取消</a>
                    <button class="btn green" type="submit" formaction="${rulesPath?html}/save"><#if rulePage.editorKey?has_content>保存新版本<#else>保存为新预设</#if></button>
                </footer>
            </form>
        </dialog>
    </#if>
    <dialog class="moderation-center__dialog" id="rule-history" aria-labelledby="rule-history-title">
        <header class="moderation-center__dialog-head">
            <h2 id="rule-history-title">应用记录</h2>
            <a href="#moderation-rules-title" class="moderation-center__close" data-moderation-close aria-label="关闭">×</a>
        </header>
        <ul class="moderation-center__outcomes">
            <#list policyHistory as item>
                <li>
                    <strong>版本 ${item.revision?c}</strong>
                    <#if item.revision == policyRevision><span class="moderation-center__badge">生效中</span></#if>
                    <#if item.revision == 0><span>初始规则</span><#else>
                        <time>${item.createdAt?number_to_datetime?string("yyyy-MM-dd HH:mm:ss")}</time>
                        <span class="moderation-center__meta">管理员 #${item.actorId?html}</span>
                        <#if item.restoredFrom gte 0><span>恢复自版本 ${item.restoredFrom?c}</span></#if>
                    </#if>
                </li>
            </#list>
        </ul>
        <form class="moderation-center__body" action="${rulesPath?html}/restore" method="post">
            <@formContext/>
            <details class="moderation-center__rule-group">
                <summary>恢复全部规则</summary>
                <div class="moderation-center__rule-body">
                    <label>恢复到版本 <input type="text" name="targetRevision" inputmode="numeric" maxlength="19" pattern="[0-9]+" required></label>
                    <label class="moderation-center__check"><input type="checkbox" name="confirmRestore" value="yes" required> 确认恢复全部来源</label>
                    <footer class="moderation-center__dialog-actions"><button class="btn green" type="submit">恢复全部规则</button></footer>
                </div>
            </details>
        </form>
    </dialog>
    <script defer src="${staticServePath}/js/moderation-presets${miniPostfix}.js?${staticResourceVersion}&amp;presets-ui=1"></script>
</div>
