package com.webliix.careers.service.impl;

import com.webliix.careers.dto.*;
import com.webliix.careers.entity.JobApplication;
import com.webliix.careers.entity.JobOpening;
import com.webliix.careers.repository.JobApplicationRepository;
import com.webliix.careers.repository.JobOpeningRepository;
import com.webliix.careers.service.JobService;
import com.webliix.notifications.dto.CreateNotificationRequest;
import com.webliix.notifications.enums.NotificationChannel;
import com.webliix.notifications.enums.ReferenceType;
import com.webliix.notifications.service.EmailService;
import com.webliix.notifications.service.EmailTemplateRenderer;
import com.webliix.notifications.service.NotificationService;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.service.SettingsCacheService;
import com.webliix.shared.exceptions.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobServiceImpl implements JobService {

    private final JobOpeningRepository jobOpeningRepository;
    private final JobApplicationRepository jobApplicationRepository;
    private final EmailService emailService;
    private final NotificationService notificationService;
    private final SettingsCacheService settingsCacheService;

    @Override
    @Transactional(readOnly = true)
    public List<JobOpeningDto> getActiveOpenings() {
        return jobOpeningRepository.findByActiveTrueOrderByDisplayOrderAscCreatedAtDesc()
                .stream()
                .map(this::toOpeningDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobOpeningDto> getAllOpenings() {
        return jobOpeningRepository.findAllByOrderByDisplayOrderAscCreatedAtDesc()
                .stream()
                .map(this::toOpeningDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public JobOpeningDto getOpeningById(Long id) {
        JobOpening opening = jobOpeningRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job opening not found with id: " + id));
        return toOpeningDto(opening);
    }

    @Override
    @Transactional
    public JobOpeningDto createOpening(CreateJobOpeningRequest request) {
        String normalizedType = normalizeApplicationType(request.getApplicationType(), request.getTitle(), request.getType());
        JobOpening opening = JobOpening.builder()
                .title(request.getTitle().trim())
                .department(request.getDepartment().trim())
                .type(request.getType().trim())
                .location(request.getLocation().trim())
                .experience(request.getExperience())
                .description(request.getDescription())
                .requirements(request.getRequirements())
                .applicationType(normalizedType)
                .compensation(request.getCompensation())
                .displayOrder(request.getDisplayOrder() != null ? request.getDisplayOrder() : 0)
                .active(request.getActive() != null ? request.getActive() : true)
                .build();
        return toOpeningDto(jobOpeningRepository.save(opening));
    }

    @Override
    @Transactional
    public JobOpeningDto updateOpening(Long id, CreateJobOpeningRequest request) {
        JobOpening opening = jobOpeningRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job opening not found with id: " + id));

        opening.setTitle(request.getTitle().trim());
        opening.setDepartment(request.getDepartment().trim());
        opening.setType(request.getType().trim());
        opening.setLocation(request.getLocation().trim());
        opening.setExperience(request.getExperience());
        opening.setDescription(request.getDescription());
        opening.setRequirements(request.getRequirements());
        if (request.getApplicationType() != null) {
            opening.setApplicationType(normalizeApplicationType(request.getApplicationType(), request.getTitle(), request.getType()));
        }
        opening.setCompensation(request.getCompensation());
        if (request.getDisplayOrder() != null) {
            opening.setDisplayOrder(request.getDisplayOrder());
        }
        if (request.getActive() != null) {
            opening.setActive(request.getActive());
        }

        return toOpeningDto(jobOpeningRepository.save(opening));
    }

    @Override
    @Transactional
    public JobOpeningDto toggleOpeningActive(Long id) {
        JobOpening opening = jobOpeningRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job opening not found with id: " + id));
        opening.setActive(!Boolean.TRUE.equals(opening.getActive()));
        return toOpeningDto(jobOpeningRepository.save(opening));
    }

    @Override
    @Transactional
    public void deleteOpening(Long id) {
        if (!jobOpeningRepository.existsById(id)) {
            throw new ResourceNotFoundException("Job opening not found with id: " + id);
        }
        jobOpeningRepository.deleteById(id);
    }

    @Override
    @Transactional
    public JobApplicationDto submitApplication(SubmitJobApplicationRequest request) {
        String normalizedType = normalizeApplicationType(request.getApplicationType(), request.getJobTitle(), null);
        boolean isPartner = "partner".equals(normalizedType);

        String resolvedDepartment = "Engineering & Operations";
        if (request.getJobOpeningId() != null) {
            resolvedDepartment = jobOpeningRepository.findById(request.getJobOpeningId())
                    .map(JobOpening::getDepartment)
                    .orElse(isPartner ? "Growth & Partnerships" : resolvedDepartment);
        } else if (isPartner) {
            resolvedDepartment = "Growth & Partnerships";
        }

        JobApplication application = JobApplication.builder()
                .jobOpeningId(request.getJobOpeningId())
                .jobTitle(request.getJobTitle().trim())
                .applicationType(normalizedType)
                .name(request.getName().trim())
                .email(request.getEmail().trim().toLowerCase(Locale.ROOT))
                .phone(request.getPhone())
                .location(request.getLocation())
                .experience(request.getExperience())
                .portfolioUrl(request.getPortfolioUrl())
                .resumeLink(request.getResumeLink())
                .message(request.getMessage())
                .payoutMethod(request.getPayoutMethod())
                .payoutDetails(request.getPayoutDetails())
                .clientLead(request.getClientLead())
                .agreementAccepted(Boolean.TRUE.equals(request.getAgreementAccepted()))
                .status("NEW")
                .build();

        JobApplication saved = jobApplicationRepository.save(application);

        // 1. Dispatch CRM in-app notification strictly to Jobs/HR (NEVER Leads)
        String ruleKey = isPartner ? "notify.partner.application" : "notify.career.application";
        if (isRuleChannelEnabled(ruleKey, true)) {
            try {
                String notifTitle = (isPartner ? "New Partner Registration: " : "New Job Application: ")
                        + saved.getName() + " (" + saved.getJobTitle() + ")";
                StringBuilder msg = new StringBuilder();
                msg.append(isPartner ? "Partner Program applicant " : "Candidate ")
                        .append(saved.getName())
                        .append(" (").append(saved.getEmail())
                        .append(StringUtils.hasText(saved.getPhone()) ? ", " + saved.getPhone() : "")
                        .append(") applied for ").append(saved.getJobTitle()).append(".");
                if (isPartner && StringUtils.hasText(saved.getClientLead())) {
                    msg.append("\nLead / Pitch: ").append(saved.getClientLead());
                } else if (StringUtils.hasText(saved.getMessage())) {
                    msg.append("\nNote: ").append(saved.getMessage());
                }

                notificationService.createNotification(CreateNotificationRequest.builder()
                        .title(notifTitle)
                        .message(msg.toString())
                        .recipient("ROLE_ADMIN")
                        .recipientType("ADMIN")
                        .channel(NotificationChannel.IN_APP)
                        .referenceType(ReferenceType.JOB_APPLICATION.name())
                        .referenceId(saved.getId())
                        .build());
            } catch (Exception ex) {
                log.warn("Failed to create JOB_APPLICATION notification for id {}: {}", saved.getId(), ex.getMessage());
            }
        }

        // 2. Dispatch automated confirmation email using distinct template for Career vs Partner
        if (isRuleChannelEnabled(ruleKey, false)) {
            try {
                String templateKey = isPartner ? "partner-application-received" : "job-application-received";
                Map<String, String> vars = buildApplicationTemplateVars(saved, resolvedDepartment);
                emailService.sendTemplatedEmail(templateKey, saved.getEmail(), vars);
                log.info("Queued '{}' confirmation email for applicant {} ({})", templateKey, saved.getEmail(), saved.getId());
            } catch (Exception ex) {
                log.error("Failed to send application confirmation email to {}: {}", saved.getEmail(), ex.getMessage());
            }
        }

        return toApplicationDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobApplicationDto> getApplications(String status, String search) {
        List<JobApplication> list = jobApplicationRepository.findAllByOrderByCreatedAtDesc();

        return list.stream()
                .filter(a -> !StringUtils.hasText(status) || a.getStatus().equalsIgnoreCase(status.trim()))
                .filter(a -> {
                    if (!StringUtils.hasText(search)) return true;
                    String q = search.trim().toLowerCase(Locale.ROOT);
                    return (a.getName() != null && a.getName().toLowerCase(Locale.ROOT).contains(q))
                            || (a.getEmail() != null && a.getEmail().toLowerCase(Locale.ROOT).contains(q))
                            || (a.getJobTitle() != null && a.getJobTitle().toLowerCase(Locale.ROOT).contains(q))
                            || (a.getLocation() != null && a.getLocation().toLowerCase(Locale.ROOT).contains(q))
                            || (a.getApplicationType() != null && a.getApplicationType().toLowerCase(Locale.ROOT).contains(q));
                })
                .map(this::toApplicationDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public JobApplicationDto getApplicationById(Long id) {
        JobApplication app = jobApplicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job application not found with id: " + id));
        return toApplicationDto(app);
    }

    @Override
    @Transactional
    public JobApplicationDto updateApplicationStatus(Long id, UpdateJobApplicationStatusRequest request) {
        JobApplication app = jobApplicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job application not found with id: " + id));

        app.setStatus(request.getStatus().toUpperCase(Locale.ROOT));
        if (request.getNotes() != null) {
            app.setNotes(request.getNotes());
        }

        return toApplicationDto(jobApplicationRepository.save(app));
    }

    @Override
    public void sendEmailToApplicant(Long applicationId, SendJobApplicantEmailRequest request) {
        JobApplication app = jobApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Job application not found with id: " + applicationId));

        String recipient = StringUtils.hasText(request.getRecipientEmail())
                ? request.getRecipientEmail().trim()
                : app.getEmail();
        if (!StringUtils.hasText(recipient)) {
            throw new IllegalArgumentException("Applicant email address is required.");
        }

        String recipientName = StringUtils.hasText(request.getRecipientName())
                ? request.getRecipientName().trim()
                : app.getName();

        String templateKey = StringUtils.hasText(request.getTemplateKey())
                ? request.getTemplateKey().trim()
                : "job-direct-message";

        boolean isPartner = "partner".equalsIgnoreCase(app.getApplicationType());
        Map<String, String> vars = buildApplicationTemplateVars(app, isPartner ? "Growth & Partnerships" : "Talent Acquisition");
        vars.put("NAME", recipientName);
        vars.put("LEAD_NAME", recipientName);
        vars.put("CLIENT_NAME", recipientName);
        vars.put("COMPANY_NAME", recipientName);
        vars.put("POSITION", app.getJobTitle() != null ? app.getJobTitle() : "Webliix Opportunity");
        vars.put("APPLICATION_TYPE", isPartner ? "Partner Program" : "Career Application");
        vars.put("SUBJECT", request.getSubject().trim());
        vars.put("TITLE", request.getSubject().trim());
        vars.put("MESSAGE", EmailTemplateRenderer.toEmailBodyHtml(request.getMessage()));
        vars.put("CTA_TEXT", StringUtils.hasText(request.getCtaText()) ? request.getCtaText().trim() : "Explore Webliix Careers");
        vars.put("CTA_URL", StringUtils.hasText(request.getCtaUrl()) ? request.getCtaUrl().trim() : "https://webliix.com/careers");

        emailService.sendTemplatedEmail(templateKey, recipient, request.getSubject().trim(), vars);
        log.info("Dispatched direct email from Jobs section to {} (Application ID {}) via template '{}'",
                recipient, applicationId, templateKey);
    }

    @Override
    @Transactional
    public void deleteApplication(Long id) {
        if (!jobApplicationRepository.existsById(id)) {
            throw new ResourceNotFoundException("Job application not found with id: " + id);
        }
        jobApplicationRepository.deleteById(id);
    }

    private Map<String, String> buildApplicationTemplateVars(JobApplication app, String department) {
        Map<String, String> vars = new HashMap<>();
        String title = app.getJobTitle() != null ? app.getJobTitle() : "General Role";
        String msgText = StringUtils.hasText(app.getMessage())
                ? EmailTemplateRenderer.toEmailBodyHtml(app.getMessage())
                : "No additional notes provided.";
        String clientLeadText = StringUtils.hasText(app.getClientLead())
                ? EmailTemplateRenderer.toEmailBodyHtml(app.getClientLead())
                : (StringUtils.hasText(app.getMessage())
                    ? EmailTemplateRenderer.toEmailBodyHtml(app.getMessage())
                    : "Partner network registration (no initial project lead attached).");

        vars.put("NAME", app.getName() != null ? app.getName() : "Applicant");
        vars.put("DESIGNATION", title);
        vars.put("JOB_TITLE", title);
        vars.put("POSITION", title);
        vars.put("DEPARTMENT", StringUtils.hasText(department) ? department : "Webliix Team");
        vars.put("EXPERIENCE", StringUtils.hasText(app.getExperience()) ? app.getExperience() : "Not specified");
        vars.put("LOCATION", StringUtils.hasText(app.getLocation()) ? app.getLocation() : "Remote");
        vars.put("PORTFOLIO_URL", StringUtils.hasText(app.getPortfolioUrl()) ? app.getPortfolioUrl() : "Not provided");
        vars.put("RESUME_LINK", StringUtils.hasText(app.getResumeLink()) ? app.getResumeLink() : "Not provided");
        vars.put("PAYOUT_METHOD", StringUtils.hasText(app.getPayoutMethod()) ? app.getPayoutMethod() : "Direct Bank Transfer / UPI");
        vars.put("PAYOUT_DETAILS", StringUtils.hasText(app.getPayoutDetails()) ? app.getPayoutDetails() : "To be verified");
        vars.put("CLIENT_LEAD", clientLeadText);
        vars.put("MESSAGE", msgText);
        vars.put("DATE", LocalDate.now().toString());
        return vars;
    }

    private String normalizeApplicationType(String rawType, String title, String employmentType) {
        if (StringUtils.hasText(rawType)) {
            String lower = rawType.trim().toLowerCase(Locale.ROOT);
            if (lower.contains("partner")) return "partner";
            if (lower.equals("job") || lower.contains("career") || lower.contains("intern")) return "job";
        }
        if (StringUtils.hasText(title) && title.toLowerCase(Locale.ROOT).contains("partner")) {
            return "partner";
        }
        if (StringUtils.hasText(employmentType) && employmentType.toLowerCase(Locale.ROOT).contains("partner")) {
            return "partner";
        }
        return "job";
    }

    private boolean isRuleChannelEnabled(String baseKey, boolean inApp) {
        try {
            String globalKey = inApp ? "notify.global.inapp_enabled" : "notify.global.email_enabled";
            if (!readBooleanSetting(globalKey, true)) return false;
            return readBooleanSetting(baseKey + (inApp ? ".inapp" : ".email"), true);
        } catch (Exception ex) {
            return true;
        }
    }

    private boolean readBooleanSetting(String key, boolean defaultValue) {
        SystemSetting setting = settingsCacheService.getByKey(key);
        if (setting != null && setting.getSettingValue() != null) {
            return "true".equalsIgnoreCase(setting.getSettingValue().trim());
        }
        return defaultValue;
    }

    private JobOpeningDto toOpeningDto(JobOpening o) {
        return JobOpeningDto.builder()
                .id(o.getId())
                .title(o.getTitle())
                .department(o.getDepartment())
                .type(o.getType())
                .location(o.getLocation())
                .experience(o.getExperience())
                .description(o.getDescription())
                .requirements(o.getRequirements())
                .applicationType(StringUtils.hasText(o.getApplicationType()) ? o.getApplicationType() : "job")
                .compensation(o.getCompensation())
                .displayOrder(o.getDisplayOrder() != null ? o.getDisplayOrder() : 0)
                .active(o.getActive())
                .createdAt(o.getCreatedAt())
                .updatedAt(o.getUpdatedAt())
                .build();
    }

    private JobApplicationDto toApplicationDto(JobApplication a) {
        return JobApplicationDto.builder()
                .id(a.getId())
                .jobOpeningId(a.getJobOpeningId())
                .jobTitle(a.getJobTitle())
                .applicationType(a.getApplicationType())
                .name(a.getName())
                .email(a.getEmail())
                .phone(a.getPhone())
                .location(a.getLocation())
                .experience(a.getExperience())
                .portfolioUrl(a.getPortfolioUrl())
                .resumeLink(a.getResumeLink())
                .message(a.getMessage())
                .payoutMethod(a.getPayoutMethod())
                .payoutDetails(a.getPayoutDetails())
                .clientLead(a.getClientLead())
                .agreementAccepted(a.getAgreementAccepted())
                .status(a.getStatus())
                .notes(a.getNotes())
                .createdAt(a.getCreatedAt())
                .updatedAt(a.getUpdatedAt())
                .build();
    }
}
