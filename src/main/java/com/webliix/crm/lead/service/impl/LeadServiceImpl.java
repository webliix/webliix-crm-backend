package com.webliix.crm.lead.service.impl;

import com.webliix.crm.lead.dto.CreateLeadRequest;
import com.webliix.crm.lead.dto.LeadResponse;
import com.webliix.crm.lead.dto.PublicLeadRequest;
import com.webliix.crm.lead.dto.PublicLeadResponse;
import com.webliix.crm.lead.entity.Lead;
import com.webliix.crm.lead.enums.LeadSource;
import com.webliix.crm.lead.enums.LeadStatus;
import com.webliix.crm.lead.mapper.LeadMapper;
import com.webliix.crm.lead.repository.LeadRepository;
import com.webliix.crm.lead.service.LeadService;
import com.webliix.notifications.event.LeadCreatedEvent;
import com.webliix.notifications.service.EmailService;
import com.webliix.security.scoping.DataScope;
import com.webliix.security.scoping.DataScopeService;
import com.webliix.security.scoping.ScopeSpecs;
import com.webliix.shared.exceptions.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class LeadServiceImpl implements LeadService {

    private final LeadRepository leadRepository;
    private final EmailService emailService;
    private final com.webliix.notifications.service.EmailTemplateService emailTemplateService;
    private final ApplicationEventPublisher eventPublisher;
    private final DataScopeService dataScopeService;

    @Override
    public LeadResponse createLead(CreateLeadRequest request) {
        DataScope scope = dataScopeService.resolve("LEADS_CREATE");
        Lead lead = LeadMapper.toEntity(request);
        if (scope.getUserId() != null) {
            lead.setCreatedByUserId(scope.getUserId());
            lead.setDepartmentId(scope.getDepartmentId());
        }
        Lead saved = leadRepository.save(lead);
        eventPublisher.publishEvent(new LeadCreatedEvent(this, saved.getId(), saved.getContactPerson(), saved.getEmail()));
        return LeadMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public PublicLeadResponse createPublicLead(PublicLeadRequest request) {
        String cleanName = sanitize(request.getName());
        if (cleanName != null && cleanName.length() > 250) {
            cleanName = cleanName.substring(0, 250);
        }
        String cleanEmail = sanitize(request.getEmail()).toLowerCase();
        if (cleanEmail != null && cleanEmail.length() > 250) {
            cleanEmail = cleanEmail.substring(0, 250);
        }
        String cleanPhone = request.getPhone() != null ? sanitize(request.getPhone()) : null;
        if (cleanPhone != null && cleanPhone.length() > 48) {
            cleanPhone = cleanPhone.substring(0, 48);
        }
        String companyName = request.getCompanyName() != null && !request.getCompanyName().isBlank()
                ? sanitize(request.getCompanyName())
                : cleanName;
        if (companyName != null && companyName.length() > 250) {
            companyName = companyName.substring(0, 250);
        }

        String fullMessage = (request.getRequirements() != null && !request.getRequirements().isBlank())
                ? sanitize(request.getRequirements())
                : (request.getServiceRequested() != null && !request.getServiceRequested().isBlank()
                    ? "Inquiry regarding " + sanitize(request.getServiceRequested())
                    : "Project consultation inquiry");

        StringBuilder metaBuilder = new StringBuilder();
        if (request.getServiceRequested() != null && !request.getServiceRequested().isBlank()) {
            metaBuilder.append("Service: ").append(sanitize(request.getServiceRequested()));
        }
        if (request.getSource() != null && !request.getSource().isBlank()) {
            if (metaBuilder.length() > 0) metaBuilder.append(" | ");
            metaBuilder.append("Form: ").append(sanitize(request.getSource()));
        }
        if (request.getPage() != null && !request.getPage().isBlank()) {
            if (metaBuilder.length() > 0) metaBuilder.append(" | ");
            metaBuilder.append("Page: ").append(sanitize(request.getPage()));
        }
        if (request.getUtmSource() != null && !request.getUtmSource().isBlank()) {
            if (metaBuilder.length() > 0) metaBuilder.append(" | ");
            metaBuilder.append("UTM Source: ").append(sanitize(request.getUtmSource()));
        }
        if (request.getUtmCampaign() != null && !request.getUtmCampaign().isBlank()) {
            if (metaBuilder.length() > 0) metaBuilder.append(" | ");
            metaBuilder.append("UTM Campaign: ").append(sanitize(request.getUtmCampaign()));
        }
        if (request.getReferrer() != null && !request.getReferrer().isBlank()) {
            if (metaBuilder.length() > 0) metaBuilder.append(" | ");
            metaBuilder.append("Referrer: ").append(sanitize(request.getReferrer()));
        }
        String attributionNotes = metaBuilder.toString().trim();

        LeadSource resolvedSource = LeadSource.WEBSITE;
        if (request.getSource() != null && !request.getSource().isBlank()) {
            String srcUpper = request.getSource().trim().toUpperCase();
            if (srcUpper.contains("VEYTABLE")) {
                resolvedSource = LeadSource.VEYTABLE;
            } else if (srcUpper.contains("WHATSAPP")) {
                resolvedSource = LeadSource.WHATSAPP;
            } else if (srcUpper.contains("FACEBOOK")) {
                resolvedSource = LeadSource.FACEBOOK;
            } else if (srcUpper.contains("INSTAGRAM")) {
                resolvedSource = LeadSource.INSTAGRAM;
            } else if (srcUpper.contains("REFERRAL")) {
                resolvedSource = LeadSource.REFERRAL;
            } else {
                try {
                    resolvedSource = LeadSource.valueOf(srcUpper);
                } catch (IllegalArgumentException ignored) {
                    resolvedSource = LeadSource.WEBSITE;
                }
            }
        }

        Lead lead = Lead.builder()
                .companyName(companyName)
                .contactPerson(cleanName)
                .email(cleanEmail)
                .phone(cleanPhone)
                .requirements(fullMessage)
                .notes(attributionNotes.isBlank() ? null : attributionNotes)
                .estimatedValue(request.getEstimatedBudget())
                .source(resolvedSource)
                .status(LeadStatus.NEW)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        Lead saved = leadRepository.save(lead);

        // Generate optional WhatsApp connect URL for response payload
        String rawPhone = cleanPhone != null ? cleanPhone.replaceAll("[^0-9]", "") : "";
        String whatsappUrl = null;
        if (!rawPhone.isEmpty()) {
            String previewReq = fullMessage.length() > 300 ? fullMessage.substring(0, 297) + "..." : fullMessage;
            String greetingText = URLEncoder.encode(
                    "Hello " + cleanName + ", thank you for reaching out to Webliix! We received your inquiry: \"" + previewReq + "\". Our team will be happy to assist you.",
                    StandardCharsets.UTF_8
            );
            whatsappUrl = "https://wa.me/" + rawPhone + "?text=" + greetingText;
        }

        // Publish domain event for decoupled email and internal notification processing
        eventPublisher.publishEvent(new com.webliix.crm.lead.event.PublicLeadSubmittedEvent(
                this,
                saved.getId(),
                saved.getContactPerson(),
                saved.getCompanyName(),
                saved.getEmail(),
                saved.getPhone(),
                fullMessage,
                request.getServiceRequested(),
                saved.getEstimatedValue(),
                request.getSource(),
                request.getPage(),
                saved.getCreatedAt()
        ));

        return PublicLeadResponse.builder()
                .leadId(saved.getId())
                .contactPerson(saved.getContactPerson())
                .companyName(saved.getCompanyName())
                .email(saved.getEmail())
                .phone(saved.getPhone())
                .status(saved.getStatus().name())
                .whatsappConnectUrl(whatsappUrl)
                .message("Thank you for contacting Webliix! We have received your inquiry and sent a confirmation email.")
                .createdAt(saved.getCreatedAt())
                .build();
    }

    @Override
    @Transactional
    public com.webliix.crm.lead.dto.VeytableLeadResponse createVeytableLead(com.webliix.crm.lead.dto.VeytableLeadRequest request) {
        if (!Boolean.TRUE.equals(request.getAgreedToContact())) {
            throw new IllegalArgumentException("You must agree to be contacted by Veytable regarding this enquiry.");
        }

        String cleanRestaurant = sanitize(request.getRestaurantName());
        if (cleanRestaurant.length() > 250) cleanRestaurant = cleanRestaurant.substring(0, 250);

        String cleanName = sanitize(request.getYourName());
        if (cleanName.length() > 250) cleanName = cleanName.substring(0, 250);

        String cleanEmail = sanitize(request.getWorkEmail()).toLowerCase();
        if (cleanEmail.length() > 250) cleanEmail = cleanEmail.substring(0, 250);

        String cleanPhone = request.getPhoneNumber() != null ? sanitize(request.getPhoneNumber()) : null;
        if (cleanPhone != null && cleanPhone.length() > 48) cleanPhone = cleanPhone.substring(0, 48);

        String cleanHelp = request.getHowCanWeHelp() != null ? sanitize(request.getHowCanWeHelp()) : "";

        String fullRequirements = "Source: veytable.webliix.com | Restaurant: " + cleanRestaurant
                + (cleanHelp.isBlank() ? "" : " | Notes: " + cleanHelp);

        Lead lead = Lead.builder()
                .companyName(cleanRestaurant)
                .contactPerson(cleanName)
                .email(cleanEmail)
                .phone(cleanPhone)
                .requirements(fullRequirements)
                .notes("Inquiry received from veytable.webliix.com contact form.")
                .source(LeadSource.VEYTABLE)
                .status(LeadStatus.NEW)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        Lead saved = leadRepository.save(lead);
        log.info("Veytable public lead captured successfully. ID: {}, Restaurant: {}, Email: {}", saved.getId(), cleanRestaurant, cleanEmail);

        // 1. Dispatch Automated Thank You Email using CRM Template
        boolean emailSent = false;
        try {
            java.util.Map<String, String> variables = new java.util.HashMap<>();
            variables.put("NAME", cleanName);
            variables.put("YOUR_NAME", cleanName);
            variables.put("RESTAURANT_NAME", cleanRestaurant);
            variables.put("EMAIL", cleanEmail);
            variables.put("PHONE", cleanPhone != null ? cleanPhone : "Not provided");
            variables.put("MESSAGE", !cleanHelp.isBlank() ? cleanHelp : "General restaurant inquiry / demo request");
            variables.put("DATE", java.time.LocalDate.now().toString());

            emailService.sendTemplatedEmail("veytable-lead-thank-you", cleanEmail, variables);
            emailSent = true;
            log.info("Automated thank-you email queued for {}", cleanEmail);
        } catch (Exception ex) {
            log.error("Failed to send Veytable automated thank-you email to {}: {}", cleanEmail, ex.getMessage());
        }

        // 2. Publish Internal Notification for CRM Staff / Admins
        try {
            eventPublisher.publishEvent(new com.webliix.crm.lead.event.PublicLeadSubmittedEvent(
                    this,
                    saved.getId(),
                    saved.getContactPerson(),
                    saved.getCompanyName(),
                    saved.getEmail(),
                    saved.getPhone(),
                    saved.getRequirements(),
                    "Veytable Restaurant Inquiry",
                    null,
                    "veytable.webliix.com",
                    "/contact",
                    saved.getCreatedAt()
            ));
        } catch (Exception ex) {
            log.error("Failed to publish domain event for Veytable lead ID {}: {}", saved.getId(), ex.getMessage());
        }

        return com.webliix.crm.lead.dto.VeytableLeadResponse.builder()
                .leadId(saved.getId())
                .restaurantName(saved.getCompanyName())
                .contactPerson(saved.getContactPerson())
                .email(saved.getEmail())
                .phone(saved.getPhone())
                .status(saved.getStatus().name())
                .emailSent(emailSent)
                .message("Thank you for contacting Veytable! We have received your inquiry and sent a confirmation email.")
                .createdAt(saved.getCreatedAt())
                .build();
    }

    private String sanitize(String input) {
        if (input == null) return "";
        return input.replaceAll("(?i)</?[a-z][a-z0-9]*(?:\\s[^>]*)?>", "").trim();
    }

    @Override
    public LeadResponse getLead(Long id) {
        Lead lead = leadRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Lead not found with id: " + id));
        DataScope scope = dataScopeService.resolve("LEADS_VIEW");
        if (!scope.isAll() && lead.getAssignedTo() != null && !lead.getAssignedTo().equals(scope.getUserId())) {
            throw new org.springframework.security.access.AccessDeniedException("Access denied to this lead");
        }
        return LeadMapper.toResponse(lead);
    }

    @Override
    public Page<LeadResponse> getAllLeads(Pageable pageable) {
        DataScope scope = dataScopeService.resolve("LEADS_VIEW");
        Pageable effectivePageable = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : org.springframework.data.domain.PageRequest.of(
                        pageable != null ? pageable.getPageNumber() : 0,
                        pageable != null ? pageable.getPageSize() : 20,
                        org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt")
                );
        return leadRepository.findAll(ScopeSpecs.leadScope(scope), effectivePageable).map(LeadMapper::toResponse);
    }

    @Override
    public LeadResponse updateLead(Long id, CreateLeadRequest request) {
        Lead lead = leadRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Lead not found with id: " + id));
        LeadMapper.updateEntity(lead, request);
        Lead updated = leadRepository.save(lead);
        return LeadMapper.toResponse(updated);
    }

    @Override
    public void deleteLead(Long id) {
        if (!leadRepository.existsById(id)) {
            throw new ResourceNotFoundException("Lead not found with id: " + id);
        }
        leadRepository.deleteById(id);
    }

    @Override
    public Page<LeadResponse> searchLeads(String keyword, Pageable pageable) {
        return leadRepository.searchLeads(keyword, pageable)
                .map(LeadMapper::toResponse);
    }

    @Override
    @Transactional
    public LeadResponse assignLead(Long id, Long assignedToUserId) {
        Lead lead = leadRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Lead not found with id: " + id));
        lead.setAssignedTo(assignedToUserId);
        lead.setUpdatedAt(LocalDateTime.now());
        Lead saved = leadRepository.save(lead);
        return LeadMapper.toResponse(saved);
    }

    @Override
    public void sendEmailToLead(Long id, com.webliix.crm.lead.dto.SendLeadEmailRequest request) {
        Lead lead = leadRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Lead not found with id: " + id));

        String recipient = request.getRecipientEmail() != null && !request.getRecipientEmail().isBlank()
                ? request.getRecipientEmail().trim()
                : lead.getEmail();

        if (recipient == null || recipient.isBlank()) {
            throw new IllegalArgumentException("Lead does not have a registered email address. Please provide a recipient email.");
        }

        String leadName = request.getRecipientName() != null && !request.getRecipientName().isBlank()
                ? request.getRecipientName().trim()
                : (lead.getContactPerson() != null && !lead.getContactPerson().isBlank()
                    ? lead.getContactPerson()
                    : (lead.getCompanyName() != null ? lead.getCompanyName() : "Prospective Client"));

        sendLeadEmailInternal(recipient, leadName, request.getSubject(), request.getMessage(), request.getCtaText(), request.getCtaUrl(), request.getTemplateKey());
    }

    @Override
    public void sendDirectEmail(com.webliix.crm.lead.dto.SendLeadEmailRequest request) {
        String recipient = request.getRecipientEmail();
        if (recipient == null || recipient.isBlank()) {
            throw new IllegalArgumentException("Recipient email address is required.");
        }

        String recipientName = request.getRecipientName() != null && !request.getRecipientName().isBlank()
                ? request.getRecipientName().trim()
                : "Valued Client";

        sendLeadEmailInternal(recipient.trim(), recipientName, request.getSubject(), request.getMessage(), request.getCtaText(), request.getCtaUrl(), request.getTemplateKey());
    }

    private void sendLeadEmailInternal(String recipient, String recipientName, String subject, String message, String ctaText, String ctaUrl, String requestedTemplateKey) {
        String templateKey = (requestedTemplateKey != null && !requestedTemplateKey.isBlank())
                ? requestedTemplateKey.trim()
                : "lead-direct-message";

        java.util.Map<String, String> vars = new java.util.HashMap<>();
        vars.put("LEAD_NAME", recipientName);
        vars.put("CLIENT_NAME", recipientName);
        vars.put("NAME", recipientName);
        vars.put("COMPANY_NAME", recipientName);
        vars.put("TITLE", subject);
        vars.put("SUBJECT", subject);
        vars.put("MESSAGE", com.webliix.notifications.service.EmailTemplateRenderer.toEmailBodyHtml(message));
        vars.put("CTA_TEXT", ctaText != null && !ctaText.isBlank() ? ctaText : "Discuss Your Project");
        vars.put("CTA_URL", ctaUrl != null && !ctaUrl.isBlank() ? ctaUrl : "https://webliix.com/contact");

        emailService.sendTemplatedEmail(templateKey, recipient, subject, vars);
        log.info("Direct lead email successfully dispatched to {} using template '{}' with subject '{}'", recipient, templateKey, subject);
    }
}
