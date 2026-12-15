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
<html>
    <head>
        <#if !article??><#assign postTitle = addLongArticleLabel><#else><#assign postTitle = updateArticleLabel></#if>
        <@head title="${postTitle} - ${symphonyLabel}">
        <meta name="robots" content="none" />
        </@head>
        <link rel="stylesheet" href="${staticServePath}/css/home.css?${staticResourceVersion}" />
    </head>
    <body>
        <#include "../header.ftl">
        <div class="main post long-article-post-page" style="padding-bottom: 20px">
            <div class="fn-flex-1 fn-clear">
                <input type="text" id="articleTitle" autocomplete="off" tabindex="1"<#if requisite> readonly disabled</#if>
                       value="<#if article??>${article.articleTitle}</#if>" placeholder="${titleLabel}" />
                <div class="post-article-content">
                    <div id="articleContent"
                         data-placeholder="${addLongArticleEditorPlaceholderLabel}"></div>
                    <textarea class="fn-none"><#if article??>${article.articleContent?html}</#if><#if at??>@${at}</#if></textarea>
                </div>

                <#assign selectedColumnId = longArticleColumnId!"">
                <#assign selectedColumnTitle = longArticleColumnTitle!"">
                <#assign longArticleColumnList = longArticleColumns![]>
                <#assign showCreateColumnInput = (selectedColumnId == "__NEW__")>
                <#assign showChapterInput = selectedColumnId?has_content>
                <div class="long-article-column-form">
                    <div class="tip">专栏设置（可选）：可将长文归入已有专栏，或新建专栏进行章节连载。</div>
                    <div class="form">
                        <label for="longArticleColumnId">所属专栏</label>
                        <select id="longArticleColumnId">
                            <option value="">不归属专栏（独立长文）</option>
                            <#list longArticleColumnList as longColumn>
                                <option value="${longColumn.oId}"<#if selectedColumnId == longColumn.oId> selected</#if>>
                                    ${longColumn.columnTitle}<#if longColumn.columnArticleCount??>（${longColumn.columnArticleCount} 章）</#if>
                                </option>
                            </#list>
                            <option value="__NEW__"<#if selectedColumnId == "__NEW__"> selected</#if>>+ 新建专栏</option>
                        </select>
                        <input type="hidden" id="longArticleColumnCoverURL"
                               value="<#if longArticleColumnCoverURL??>${longArticleColumnCoverURL?html}</#if>"/>
                        <a class="long-article-column-manage" id="longArticleColumnManage"
                           href="javascript:void(0)"
                           <#if !selectedColumnId?has_content> style="display:none"</#if>>封面管理</a>
                        <div id="longArticleColumnCoverData" class="fn-none">
                            <#list longArticleColumnList as longColumn>
                                <span data-column-id="${longColumn.oId}"
                                      data-cover-url="${(longColumn.columnCoverURL!'')?html}"
                                      data-has-cover="${(longColumn.columnHasCover!false)?c}"></span>
                            </#list>
                        </div>
                    </div>
                    <div class="form" id="longArticleColumnTitleWrap"<#if !showCreateColumnInput> style="display:none"</#if>>
                        <label for="longArticleColumnTitle">新专栏名称</label>
                        <input type="text" id="longArticleColumnTitle" maxlength="64" value="${selectedColumnTitle}" placeholder="请输入专栏名称（例如：《三体》）"/>
                    </div>
                    <div class="form" id="longArticleChapterWrap"<#if !showChapterInput> style="display:none"</#if>>
                        <label for="longArticleChapterNo">章节号</label>
                        <input type="number" min="1" id="longArticleChapterNo"<#if !showChapterInput> disabled</#if> value="<#if longArticleChapterNo??>${longArticleChapterNo}</#if>" placeholder="可选，留空自动排在该专栏末尾"/>
                    </div>
                    <div class="tip">同一专栏按章节号排序，阅读页将自动显示章节目录与上下章跳转。</div>
                </div>

                <div class="wrapper">
                    <br>
                    <#if requisite>
                        <div class="tip error">
                            <ul>
                                <li>${requisiteMsg}</li>
                            </ul>
                        </div>
                    <#else>
                        <div class="tip" id="addArticleTip"></div>
                    </#if>
                </div>
                <div class="tip" style="margin:12px 8px;padding:12px 14px;border-radius:10px;background:linear-gradient(135deg,#f8fbff 0%,#f1f6ff 100%);border:1px solid #dce8ff;color:#304050;box-shadow:0 6px 20px rgba(0,40,120,0.06);">
                    <div style="font-weight:600;font-size:14px;margin-bottom:6px;">长文章奖励提示</div>
                    <div style="line-height:1.6;font-size:13px;">
                        · 长文章默认标记为好帖。每天首篇符合规则的非匿名好帖计入当日活跃度，次日可领取昨日活跃奖励。<br>
                        · 如为非原创或 AI 生成，审核后将撤回奖励并降级为普通帖子
                    </div>
                </div>
                <div class="article-post-actions">
                    <#if article??>
                        <#if permissions["commonRemoveArticle"].permissionGrant>
                            <button class="red article-remove-action" tabindex="11" onclick="AddArticle.remove('${csrfToken}', this)">${removeArticleLabel}</button>
                        </#if>
                        <#if permissions["commonUpdateArticle"].permissionGrant>
                            <#if articleBypassCensorAvailable>
                                <button type="button" class="article-draft-action article-bypass-action" tabindex="10"<#if requisite> readonly disabled</#if>
                                        onclick="AddArticle.confirmBypassAdd('${csrfToken}', this)">免审保存</button>
                            </#if>
                            <button class="green article-publish-action" id="addArticleBtn" tabindex="10"<#if requisite> readonly disabled</#if>
                                    onclick="AddArticle.add('${csrfToken}', this)">${submitLabel}</button>
                        </#if>
                    <#elseif permissions["commonAddArticle"].permissionGrant>
                        <button type="button" class="article-draft-action article-draft-box-action" tabindex="12"
                                onclick="AddArticle.openDraftBox('${csrfToken}')">草稿箱</button>
                        <button type="button" class="article-draft-action article-save-draft-action" tabindex="11"
                                onclick="AddArticle.saveDraft('${csrfToken}', this)">存草稿</button>
                        <#if articleBypassCensorAvailable>
                            <button type="button" class="article-draft-action article-bypass-action" tabindex="10"<#if requisite> readonly disabled</#if>
                                    onclick="AddArticle.confirmBypassAdd('${csrfToken}', this)">免审发帖</button>
                        </#if>
                        <button class="green article-publish-action" id="addArticleBtn" tabindex="10"<#if requisite> readonly disabled</#if>
                                onclick="AddArticle.confirmAdd('${csrfToken}', this)">${postLabel}</button>
                    </#if>
                </div>
            </div>
        </div>
        <#include "../footer.ftl">
        <script>
            Label.articleTitleErrorLabel = "${articleTitleErrorLabel}";
            Label.articleContentErrorLabel = "${articleContentErrorLabel}";
            Label.tagsErrorLabel = "${tagsErrorLabel}";
            Label.userName = "${currentUser.userName}";
            Label.recordDeniedLabel = "${recordDeniedLabel}";
            Label.recordDeviceNotFoundLabel = "${recordDeviceNotFoundLabel}";
            Label.uploadLabel = "${uploadLabel}";
            Label.audioRecordingLabel = '${audioRecordingLabel}';
            Label.uploadingLabel = '${uploadingLabel}';
            Label.articleRewardPointErrorLabel = '${articleRewardPointErrorLabel}';
            Label.addBoldLabel = '${addBoldLabel}';
            Label.addItalicLabel = '${addItalicLabel}';
            Label.insertQuoteLabel = '${insertQuoteLabel}';
            Label.addBulletedLabel = '${addBulletedLabel}';
            Label.addNumberedListLabel = '${addNumberedListLabel}';
            Label.addLinkLabel = '${addLinkLabel}';
            Label.undoLabel = '${undoLabel}';
            Label.redoLabel = '${redoLabel}';
            Label.previewLabel = '${previewLabel}';
            Label.helpLabel = '${helpLabel}';
            Label.fullscreenLabel = '${fullscreenLabel}';
            Label.uploadFileLabel = '${uploadFileLabel}';
            Label.discussionLabel = '${discussionLabel}';
            Label.insertEmojiLabel = '${insertEmojiLabel}';
            Label.commonAtUser = '${permissions["commonAtUser"].permissionGrant?c}';
            Label.requisite = ${requisite?c};
            <#if article??>Label.articleOId = '${article.oId}' ;</#if>
            Label.articleType = 6;
            Label.confirmRemoveLabel = '${confirmRemoveLabel}';
        </script>
        <script src="${staticServePath}/js/lib/jquery/file-upload/jquery.fileupload.min.js"></script>
        <script src="${staticServePath}/js/add-article${miniPostfix}.js?${staticResourceVersion}"></script>
        <script src="${staticServePath}/js/long-article-cover-dialog${miniPostfix}.js?${staticResourceVersion}"></script>
        <script src="${staticServePath}/js/lib/sweetalert2.all.min.js"></script>
    </body>
</html>
