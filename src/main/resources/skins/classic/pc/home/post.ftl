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
        <#if !article??><#assign postTitle = addArticleLabel><#else><#assign postTitle = updateArticleLabel></#if>
        <@head title="${postTitle} - ${symphonyLabel}">
        <meta name="robots" content="none" />
        </@head>
        <link rel="stylesheet" href="${staticServePath}/css/home.css?${staticResourceVersion}" />
    </head>
    <body>
        <#include "../header.ftl">
        <div class="main post" style="padding-bottom: 20px">
            <div class="fn-flex-1 fn-clear">
                <input type="text" id="articleTitle" autocomplete="off" tabindex="1"<#if requisite> readonly disabled</#if>
                       value="<#if article??>${article.articleTitle}</#if>" placeholder="${titleLabel}" />
                <div class="post-article-content">
                    <div id="articleContent"
                         data-placeholder="<#if !article?? && 1 == articleType>${addDiscussionEditorPlaceholderLabel}</#if>${addArticleEditorPlaceholderLabel}"></div>
                    <textarea class="fn-none"><#if article??>${article.articleContent?html}</#if><#if at??>@${at}</#if></textarea>
                </div>
                <div class="tags-wrap tag_selection">
                    <div class="tags-input fn-flex"><span class="tags-selected"></span>
                    <input class="fn-flex-1" id="articleTags" type="text" tabindex="3"<#if requisite> readonly disabled</#if>
                           value="<#if article??>${article.articleTags}<#else>${tags}</#if>" placeholder="${tagLabel}（${tagSeparatorTipLabel}）" autocomplete="off" />
                    </div>
                    <#if addArticleDomains?size != 0>
                    <div class="domains-tags">
                        <#list addArticleDomains as domain>
                            <#if domain.domainTags?size gt 0>
                                <span data-id="${domain.oId}" class="btn small<#if 0 == domain_index> current green</#if>">${domain.domainTitle}</span>&nbsp;
                            </#if>
                        </#list>
                        <#list addArticleDomains as domain>
                            <#if domain.domainTags?size gt 0>
                            <div id="tags${domain.oId}" class="domain-tags<#if 0 != domain_index> fn-none</#if>">
                                <#list domain.domainTags as tag>
                                <span class="tag">${tag.tagTitle}</span>
                                </#list>
                            </div>
                            </#if>
                        </#list>
                    </div>
                    </#if>
                </div>
                <#if (!article?? && 5 == articleType) || (article?? && article.articleType == 5)>
                 <input id="articleAskPoint"
                        value="<#if article??>${article.articleQnAOfferPoint}</#if>"
                        type="number" tabindex="5" min="1" placeholder="${qnaOfferPointLabel}"/>
                <#else>
                <button id="showReward" class="fn-ellipsis"<#if requisite> readonly disabled</#if>
                onclick="$(this).next().show(); $(this).hide()">
                    ${rewardEditorPlaceholderLabel} &dtrif;
                </button>
                <div class="fn-none">
                    <div class="fn-clear article-reward-content">
                        <div id="articleRewardContent"
                                  data-placeholder="${rewardEditorPlaceholderLabel}"></div>
                        <textarea class="fn-none"><#if article??>${article.articleRewardContent}</#if></textarea>
                    </div>
                    <div>
                        <input id="articleRewardPoint" type="number" tabindex="5" min="1"
                        <#if article?? && 0 < article.articleRewardPoint>data-orval="${article.articleRewardPoint}"</#if>
                        value="<#if article?? && 0 < article.articleRewardPoint>${article.articleRewardPoint?c}</#if>" placeholder="${rewardPointLabel}" />
                    </div>
                </div>
                </#if>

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
                <div class="fn-clear fn-none">
                    <#if !article??>
                    <label> &nbsp;
                        <input tabindex="6" type="radio" name="articleType" <#if 0 == articleType>checked="checked"</#if> value="0"/>
                               ${articleLabel}
                    </label>
                    <label> &nbsp;
                        <input tabindex="7" type="radio" name="articleType" <#if 1 == articleType>checked="checked"</#if> value="1"/>
                               ${discussionLabel}
                    </label>
                    <label> &nbsp;
                        <input tabindex="8" type="radio" name="articleType" <#if 2 == articleType>checked="checked"</#if> value="2"/>
                               ${cityBroadcastLabel}
                    </label>
                    <label> &nbsp;
                        <input type="radio" name="articleType" <#if 5 == articleType>checked="checked"</#if>
                               value="5"/>
                        ${qnaLabel}
                    </label>
                    <#else>
                    <input class="fn-none" type="radio" name="articleType" value="${article.articleType}" checked="checked"/>
                    </#if>
                </div>
                <br/>
                <div class="fn-clear wrapper">
                    <#if !articleType??>
                    <#assign articleType=article.articleType>
                    </#if>
                    <#if 0 == articleType>
                        <svg class="post__info"><use xlink:href="#article"></use></svg> ${articleLabel}
                        <span class="ft-gray">${addNormalArticleTipLabel}</span>
                    <#elseif 1 == articleType>
                        <svg class="post__info"><use xlink:href="#locked"></use></svg> ${discussionLabel}
                        <span class="ft-gray">${addDiscussionArticleTipLabel}</span>
                    <#elseif 2 == articleType>
                        <svg class="post__info"><use xlink:href="#feed"></use></svg> ${cityBroadcastLabel}
                        <span class="ft-gray">${addCityArticleTipLabel} <i>${broadcastPoint}</i> ${pointLabel}</span>
                    <#elseif 3 == articleType>
                        <svg class="post__info"><use xlink:href="#video"></use></svg> ${thoughtLabel}
                        <span class="ft-gray">${addThoughtArticleTipLabel}
                        <a href="${servePath}/about" target="_blank">(?)</a></span>
                    <#elseif 5 == articleType>
                        <svg class="post__info">
                            <use xlink:href="#iconAsk"></use>
                        </svg> ${qnaLabel}
                        <span class="ft-gray">${addAskArticleTipLabel}</span>
                    </#if>
                    <div class="article-settings">
                        <div class="article-settings__options">
                        <label class="article-anonymous article-settings__statement">${statementLabel}
                            <select id="articleStatement" name="articleStatement">
                                <option value="0" <#if article?? && 0 == article.articleStatement>selected</#if>>${statementNoneLabel}</option>
                                <option value="1" <#if article?? && 1 == article.articleStatement>selected</#if>>${statementAILabel}</option>
                                <option value="2" <#if article?? && 2 == article.articleStatement>selected</#if>>${statementSpoilersLabel}</option>
                                <option value="3" <#if article?? && 3 == article.articleStatement>selected</#if>>${statementImaginaryLabel}</option>
                            </select>
                        </label>
                        <#if permissions["commonAddArticleAnonymous"].permissionGrant && articleType != 2 && articleType != 5>
                        <label class="article-anonymous">${anonymousLabel}<input<#if requisite> readonly disabled</#if>
                                <#if article??> disabled="disabled"<#if 1 == article.articleAnonymous> checked</#if></#if>
                                type="checkbox" id="articleAnonymous"></label>
                        </#if>
                        <label class="article-anonymous">${showInListLabel}<input
                                <#if (article?? && (1 == article.articleShowInList)) || !article??> checked="checked"</#if> type="checkbox" id="articleShowInList"></label>
                        <label class="article-anonymous">${commentableLabel}<input
                                <#if (article?? && article.articleCommentable) || !article??> checked="checked"</#if> type="checkbox" id="articleCommentable"></label>
                        <label class="article-anonymous">${notifyFollowersLabel}<input type="checkbox" id="articleNotifyFollowers"></label>
                        </div>
                        <div class="article-settings__actions article-post-actions">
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
                            <span class="article-good-post">
                                <label class="article-good-post__label" for="articleGoodPost">
                                    <input type="checkbox" id="articleGoodPost">
                                    <span>这是好帖（每日首篇非匿名好帖计入活跃度）</span>
                                </label>
                                <button type="button" class="article-good-post__help" aria-label="查看好帖奖励说明"
                                        title="查看好帖奖励说明" onclick="AddArticle.showGoodArticleInfo()">?</button>
                            </span>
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
            </div>
        </div>
        <#include "../footer.ftl">
        <script src="${staticServePath}/js/lib/sound-recorder/SoundRecorder.js"></script>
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
            Label.articleType = ${articleType};
            Label.confirmRemoveLabel = '${confirmRemoveLabel}';
        </script>
        <#if 3 == articleType>
        <script src="${staticServePath}/js/lib/diff2html/diff.min.js"></script>
        </#if>
        <script src="${staticServePath}/js/add-article${miniPostfix}.js?${staticResourceVersion}-liveness"></script>
        <script src="${staticServePath}/js/lib/sweetalert2.all.min.js"></script>
    </body>
</html>
