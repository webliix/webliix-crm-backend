package com.webliix.notifications.service;

import com.webliix.notifications.dto.*;

import java.util.List;
import java.util.Map;

public interface EmailTemplateService {
    List<EmailTemplateResponse> getAllTemplates();
    EmailTemplateResponse getTemplateById(Long id);
    EmailTemplateResponse getTemplateByKey(String templateKey);
    EmailTemplateResponse createTemplate(CreateEmailTemplateRequest request);
    EmailTemplateResponse updateTemplate(Long id, UpdateEmailTemplateRequest request);
    EmailTemplateResponse toggleTemplate(Long id);
    String previewTemplate(Long id, PreviewEmailTemplateRequest request);
    boolean testSendTemplate(Long id, TestSendEmailTemplateRequest request);
    EmailTemplateResponse resetTemplateToDefault(Long id);
    void seedTemplatesIfEmpty();

    GlobalEmailLayoutDto getGlobalLayout();
    GlobalEmailLayoutDto updateGlobalLayout(GlobalEmailLayoutDto dto);
    EmailLayoutsResponse getAllLayouts();
    GlobalEmailLayoutDto updateCategoryLayout(String category, GlobalEmailLayoutDto dto);
    String renderTemplateWithLayout(String templateKey, Map<String, String> variables);

    NotificationRulesResponse getNotificationRules();
    NotificationRulesResponse updateNotificationRules(UpdateNotificationRulesRequest request);
}
