package com.webliix.careers;

import com.webliix.careers.dto.JobApplicationDto;
import com.webliix.careers.dto.SendJobApplicantEmailRequest;
import com.webliix.careers.dto.SubmitJobApplicationRequest;
import com.webliix.careers.entity.JobApplication;
import com.webliix.careers.entity.JobOpening;
import com.webliix.careers.repository.JobApplicationRepository;
import com.webliix.careers.repository.JobOpeningRepository;
import com.webliix.careers.service.impl.JobServiceImpl;
import com.webliix.notifications.dto.CreateNotificationRequest;
import com.webliix.notifications.dto.NotificationResponse;
import com.webliix.notifications.enums.ReferenceType;
import com.webliix.notifications.service.EmailService;
import com.webliix.notifications.service.NotificationService;
import com.webliix.settings.service.SettingsCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobServiceImplTest {

    @Mock
    private JobOpeningRepository jobOpeningRepository;

    @Mock
    private JobApplicationRepository jobApplicationRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private SettingsCacheService settingsCacheService;

    @InjectMocks
    private JobServiceImpl jobService;

    @Test
    void careerApplicationUsesCareerTemplateAndJobNotification() {
        JobOpening opening = JobOpening.builder()
                .id(5L)
                .title("Frontend React Engineer")
                .department("Engineering")
                .type("Full-Time")
                .location("Remote")
                .active(true)
                .build();
        when(jobOpeningRepository.findById(5L)).thenReturn(Optional.of(opening));
        when(jobApplicationRepository.save(any(JobApplication.class))).thenAnswer(inv -> {
            JobApplication app = inv.getArgument(0);
            app.setId(101L);
            return app;
        });
        when(notificationService.createNotification(any())).thenReturn(NotificationResponse.builder().id(1L).build());

        SubmitJobApplicationRequest req = SubmitJobApplicationRequest.builder()
                .jobOpeningId(5L)
                .jobTitle("Frontend React Engineer")
                .applicationType("job")
                .name("Aarav Sharma")
                .email("aarav@example.com")
                .phone("+91 9876543210")
                .location("Delhi")
                .experience("2-4 Years")
                .portfolioUrl("https://github.com/aarav")
                .resumeLink("https://drive.google.com/resume")
                .message("Full portfolio and React experience notes.")
                .build();

        JobApplicationDto dto = jobService.submitApplication(req);

        assertEquals(101L, dto.getId());
        assertEquals("https://drive.google.com/resume", dto.getResumeLink());
        assertEquals("https://github.com/aarav", dto.getPortfolioUrl());

        ArgumentCaptor<CreateNotificationRequest> notifCaptor = ArgumentCaptor.forClass(CreateNotificationRequest.class);
        verify(notificationService).createNotification(notifCaptor.capture());
        assertEquals(ReferenceType.JOB_APPLICATION.name(), notifCaptor.getValue().getReferenceType());
        assertEquals(101L, notifCaptor.getValue().getReferenceId());

        ArgumentCaptor<Map<String, String>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(emailService).sendTemplatedEmail(eq("job-application-received"), eq("aarav@example.com"), varsCaptor.capture());
        assertEquals("https://drive.google.com/resume", varsCaptor.getValue().get("RESUME_LINK"));
        assertEquals("https://github.com/aarav", varsCaptor.getValue().get("PORTFOLIO_URL"));
    }

    @Test
    void partnerApplicationUsesDistinctPartnerTemplateAndPreservesAccountFields() {
        when(jobApplicationRepository.save(any(JobApplication.class))).thenAnswer(inv -> {
            JobApplication app = inv.getArgument(0);
            app.setId(202L);
            return app;
        });
        when(notificationService.createNotification(any())).thenReturn(NotificationResponse.builder().id(2L).build());

        SubmitJobApplicationRequest req = SubmitJobApplicationRequest.builder()
                .jobTitle("Strategic Growth Partner")
                .applicationType("partner")
                .name("Riya Kapoor")
                .email("riya@partner.com")
                .phone("+91 9988776655")
                .location("Mumbai")
                .payoutMethod("Direct Bank Transfer / UPI")
                .payoutDetails("riya@oksbi")
                .clientLead("Retail chain seeking custom e-commerce platform")
                .agreementAccepted(true)
                .build();

        JobApplicationDto dto = jobService.submitApplication(req);

        assertEquals("partner", dto.getApplicationType());
        assertEquals("riya@oksbi", dto.getPayoutDetails());
        assertEquals("Retail chain seeking custom e-commerce platform", dto.getClientLead());
        assertTrue(Boolean.TRUE.equals(dto.getAgreementAccepted()));

        ArgumentCaptor<CreateNotificationRequest> notifCaptor = ArgumentCaptor.forClass(CreateNotificationRequest.class);
        verify(notificationService).createNotification(notifCaptor.capture());
        assertEquals(ReferenceType.JOB_APPLICATION.name(), notifCaptor.getValue().getReferenceType());

        ArgumentCaptor<Map<String, String>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(emailService).sendTemplatedEmail(eq("partner-application-received"), eq("riya@partner.com"), varsCaptor.capture());
        assertEquals("riya@oksbi", varsCaptor.getValue().get("PAYOUT_DETAILS"));
        assertTrue(varsCaptor.getValue().get("CLIENT_LEAD").contains("Retail chain"));
    }

    @Test
    void sendEmailToApplicantDispatchesDirectJobEmail() {
        JobApplication app = JobApplication.builder()
                .id(303L)
                .jobTitle("UI/UX Designer")
                .applicationType("job")
                .name("Kabir Verma")
                .email("kabir@example.com")
                .build();
        when(jobApplicationRepository.findById(303L)).thenReturn(Optional.of(app));

        jobService.sendEmailToApplicant(303L, SendJobApplicantEmailRequest.builder()
                .subject("Interview Invitation")
                .message("We would love to schedule a 30-min portfolio walkthrough.")
                .build());

        verify(emailService).sendTemplatedEmail(
                eq("job-direct-message"),
                eq("kabir@example.com"),
                eq("Interview Invitation"),
                anyMap()
        );
    }
}
