<#if (isLoggedIn!false) && (currentUser.oId)?has_content && csrfToken?has_content && !.main_template_name?matches("(.*/)?admin/.*")>
<script defer src="${staticServePath}/js/frontend-usage${miniPostfix}.js?${staticResourceVersion}"
        data-user="${currentUser.oId?html}" data-csrf="${csrfToken?html}"
        data-endpoint="${servePath}/api/website/frontend-usage"></script>
</#if>
