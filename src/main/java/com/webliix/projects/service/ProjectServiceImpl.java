package com.webliix.projects.service;

import com.webliix.crm.customer.entity.Customer;
import com.webliix.crm.customer.repository.CustomerRepository;
import com.webliix.projects.dto.*;
import com.webliix.projects.entity.*;
import com.webliix.projects.enums.ProjectStatus;
import com.webliix.projects.enums.ProjectTaskStatus;
import com.webliix.projects.repository.*;
import com.webliix.shared.exceptions.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectServiceImpl implements ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final ProjectMilestoneRepository milestoneRepository;
    private final ProjectTaskRepository taskRepository;
    private final ProjectCommentRepository commentRepository;
    private final CustomerRepository customerRepository;
    private final ProjectCodeGenerator codeGenerator;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final com.webliix.finance.repository.InvoiceRepository invoiceRepository;
    private final com.webliix.security.repository.UserRepository userRepository;
    private final com.webliix.hr.paymentsubmission.repository.PaymentSubmissionRepository paymentSubmissionRepository;
    private final com.webliix.hr.employee.repository.EmployeeRepository employeeRepository;

    @Override
    public ProjectResponse createProject(CreateProjectRequest request) {
        Project project = ProjectMapper.toEntity(request);
        project.setProjectCode(codeGenerator.generateNextProjectCode());
        project.setCreatedAt(LocalDateTime.now());
        project.setUpdatedAt(LocalDateTime.now());
        project.setProgressPercentage(0);

        if (request.getCustomerId() != null) {
            Customer customer = customerRepository.findById(request.getCustomerId())
                    .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + request.getCustomerId()));
            project.setCustomer(customer);
            if (request.getCurrency() == null || request.getCurrency().isBlank()) {
                project.setCurrency(com.webliix.crm.customer.service.CustomerMapper.resolveCurrency(
                        customer.getPreferredCurrency(),
                        customer.getCountry()
                ));
            }
        }

        Project saved = projectRepository.save(project);

        if (request.getAutoGeneratePhases() == null || Boolean.TRUE.equals(request.getAutoGeneratePhases())) {
            generateDefaultPhases(saved);
        } else if (request.getInitialMilestones() != null && !request.getInitialMilestones().isEmpty()) {
            for (CreateProjectMilestoneRequest mReq : request.getInitialMilestones()) {
                if (mReq.getTitle() != null && !mReq.getTitle().isBlank()) {
                    addProjectMilestone(saved.getId(), mReq);
                }
            }
        }

        if (request.getInitialTasks() != null && !request.getInitialTasks().isEmpty()) {
            for (CreateProjectTaskRequest tReq : request.getInitialTasks()) {
                if (tReq.getTitle() != null && !tReq.getTitle().isBlank()) {
                    addProjectTask(saved.getId(), tReq);
                }
            }
        }

        if (request.getInitialMemberEmployeeIds() != null && !request.getInitialMemberEmployeeIds().isEmpty()) {
            for (Long empId : request.getInitialMemberEmployeeIds()) {
                if (empId != null) {
                    try {
                        CreateProjectMemberRequest mReq = new CreateProjectMemberRequest();
                        mReq.setEmployeeId(empId);
                        mReq.setRoleInProject("MEMBER");
                        mReq.setAssignedDate(LocalDate.now());
                        addProjectMember(saved.getId(), mReq);
                    } catch (Exception ex) {
                        // ignore duplicate or non-fatal assignment error
                    }
                }
            }
        }

        if (saved.getCustomer() != null && saved.getCustomer().getEmail() != null) {
            eventPublisher.publishEvent(new com.webliix.notifications.event.ProjectCreatedEvent(
                    this,
                    saved.getId(),
                    saved.getProjectName(),
                    saved.getCustomer().getId(),
                    saved.getCustomer().getEmail()
            ));
        }

        return ProjectMapper.toResponse(saved);
    }

    @Override
    public ProjectResponse getProject(Long id, org.springframework.security.core.Authentication auth) {
        Project project = findProjectById(id);
        if (isCustomer(auth) || !isStaff(auth)) {
            String email = auth != null ? auth.getName() : "";
            boolean isOwner = project.getCustomer() != null
                    && project.getCustomer().getEmail() != null
                    && project.getCustomer().getEmail().trim().equalsIgnoreCase(email.trim());

            boolean isAssignedMember = false;
            if (auth != null && email != null) {
                var callerUser = userRepository.findByEmail(email.trim().toLowerCase())
                        .or(() -> userRepository.findByEmail(email.trim()));
                if (callerUser.isPresent()) {
                    Long currentUserId = callerUser.get().getId();
                    isAssignedMember = memberRepository.findByProjectId(id).stream().anyMatch(m ->
                            m.getUserId() != null && m.getUserId().equals(currentUserId)
                    );
                }
            }
            if (!isOwner && !isAssignedMember) {
                throw new org.springframework.security.access.AccessDeniedException("Access denied: You can only view your own customer projects.");
            }
        }
        return ProjectMapper.toResponse(project);
    }

    @Override
    public Page<ProjectResponse> getAllProjects(Pageable pageable, org.springframework.security.core.Authentication auth) {
        return getAllProjects(null, pageable, auth);
    }

    @Override
    public Page<ProjectResponse> getAllProjects(Long customerId, Pageable pageable, org.springframework.security.core.Authentication auth) {
        if (isCustomer(auth)) {
            String email = auth != null ? auth.getName() : "";
            return projectRepository.findByCustomerEmail(email, pageable).map(ProjectMapper::toResponse);
        }
        if (isStaff(auth)) {
            if (customerId != null) {
                return projectRepository.findByCustomerId(customerId, pageable).map(ProjectMapper::toResponse);
            }
            if (pageable == null || !pageable.getSort().isSorted()) {
                return projectRepository.findAllOrderedByActiveStatus(pageable).map(ProjectMapper::toResponse);
            }
            return projectRepository.findAll(pageable).map(ProjectMapper::toResponse);
        }

        // Non-staff caller:
        String email = auth != null ? auth.getName() : "";
        if (email != null && !email.isBlank()) {
            var cust = customerRepository.findByEmail(email.trim().toLowerCase())
                    .or(() -> customerRepository.findByEmail(email.trim()));
            if (cust.isPresent()) {
                return projectRepository.findByCustomerEmail(email, pageable).map(ProjectMapper::toResponse);
            }
        }
        return Page.empty(pageable);
    }

    @Override
    public ProjectResponse updateProject(Long id, CreateProjectRequest request) {
        Project project = findProjectById(id);
        ProjectMapper.updateEntity(project, request);
        if (request.getCustomerId() != null) {
            Customer customer = customerRepository.findById(request.getCustomerId())
                    .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + request.getCustomerId()));
            project.setCustomer(customer);
            if (request.getCurrency() == null || request.getCurrency().isBlank()) {
                project.setCurrency(com.webliix.crm.customer.service.CustomerMapper.resolveCurrency(
                        customer.getPreferredCurrency(),
                        customer.getCountry()
                ));
            }
        }
        project.setUpdatedAt(LocalDateTime.now());
        Project updated = projectRepository.save(project);
        return ProjectMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void deleteProject(Long id) {
        if (!projectRepository.existsById(id)) {
            throw new ResourceNotFoundException("Project not found with id: " + id);
        }
        deleteCommentsByProject(id);
        deleteTasksByProject(id);
        deleteMilestonesByProject(id);
        deleteMembersByProject(id);

        // Safely unlink any existing invoices before deleting project to avoid FK constraint error
        List<com.webliix.finance.entity.Invoice> invoices = invoiceRepository.findByProjectIdOrderByCreatedAtDesc(id);
        for (com.webliix.finance.entity.Invoice inv : invoices) {
            inv.setProject(null);
            invoiceRepository.save(inv);
        }

        projectRepository.deleteById(id);
    }

    @Override
    public Page<ProjectResponse> searchProjects(String keyword, Pageable pageable, org.springframework.security.core.Authentication auth) {
        if (isCustomer(auth) || !isStaff(auth)) {
            String email = auth != null ? auth.getName() : "";
            return projectRepository.findByCustomerEmailWithSearch(email, keyword, pageable)
                    .map(ProjectMapper::toResponse);
        }
        return projectRepository.findByProjectNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(keyword, keyword, pageable)
                .map(ProjectMapper::toResponse);
    }

    private boolean isStaff(org.springframework.security.core.Authentication auth) {
        if (auth == null) return false;
        return auth.getAuthorities().stream().anyMatch(a -> {
            String authName = a.getAuthority().toUpperCase();
            return "ROLE_ADMIN".equals(authName) || "ADMIN".equals(authName)
                    || "ROLE_SUPER_ADMIN".equals(authName) || "SUPER_ADMIN".equals(authName)
                    || "ROLE_MANAGER".equals(authName) || "MANAGER".equals(authName)
                    || "ROLE_HR".equals(authName) || "HR".equals(authName)
                    || "ROLE_EMPLOYEE".equals(authName) || "EMPLOYEE".equals(authName)
                    || "*".equals(authName) || "ALL".equals(authName);
        });
    }

    private boolean isCustomer(org.springframework.security.core.Authentication auth) {
        if (auth == null) return false;
        if (isStaff(auth)) return false;
        boolean hasCustomerAuthority = auth.getAuthorities().stream().anyMatch(a -> {
            String authName = a.getAuthority().toUpperCase();
            return "ROLE_USER".equals(authName) || "USER".equals(authName)
                    || "ROLE_CUSTOMER".equals(authName) || "CUSTOMER".equals(authName)
                    || "ROLE_CLIENT".equals(authName) || "CLIENT".equals(authName);
        });
        if (hasCustomerAuthority) return true;

        String email = auth.getName();
        if (email != null && !email.isBlank()) {
            return customerRepository.findByEmail(email.trim().toLowerCase()).isPresent()
                    || customerRepository.findByEmail(email.trim()).isPresent();
        }
        return false;
    }

    @Override
    public ProjectMemberResponse addProjectMember(Long projectId, CreateProjectMemberRequest request) {
        Project project = findProjectById(projectId);
        Long userId = request.getUserId();
        Long employeeId = request.getEmployeeId();

        if (userId == null && employeeId != null) {
            com.webliix.hr.employee.entity.Employee emp = employeeRepository.findById(employeeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + employeeId));
            if (emp.getUser() != null) {
                userId = emp.getUser().getId();
            } else if (emp.getEmail() != null) {
                com.webliix.security.entity.User u = userRepository.findByEmail(emp.getEmail().trim().toLowerCase()).orElse(null);
                if (u != null) {
                    emp.setUser(u);
                    employeeRepository.save(emp);
                    userId = u.getId();
                }
            }
            if (userId == null) {
                userId = emp.getId();
            }
        }

        if (userId == null) {
            throw new IllegalArgumentException("Either userId or employeeId must be provided");
        }

        if (memberRepository.existsByProjectIdAndUserId(project.getId(), userId)) {
            throw new IllegalArgumentException("User/Employee is already a member of this project");
        }

        ProjectMember member = new ProjectMember();
        member.setProjectId(project.getId());
        member.setUserId(userId);
        member.setRoleInProject(request.getRoleInProject() != null && !request.getRoleInProject().isBlank() ? request.getRoleInProject() : "MEMBER");
        member.setAssignedDate(request.getAssignedDate() != null ? request.getAssignedDate() : LocalDate.now());
        ProjectMember saved = memberRepository.save(member);
        return enrichMemberResponse(saved);
    }

    @Override
    public List<ProjectMemberResponse> getProjectMembers(Long projectId) {
        findProjectById(projectId);
        return memberRepository.findByProjectId(projectId).stream()
                .map(this::enrichMemberResponse)
                .collect(Collectors.toList());
    }

    private ProjectMemberResponse enrichMemberResponse(ProjectMember member) {
        ProjectMemberResponse res = ProjectMapper.toResponse(member);
        if (member.getUserId() != null) {
            com.webliix.hr.employee.entity.Employee emp = employeeRepository.findByUserId(member.getUserId()).orElse(null);
            if (emp == null) {
                emp = employeeRepository.findById(member.getUserId()).orElse(null);
            }
            if (emp != null) {
                res.setEmployeeId(emp.getId());
                res.setEmployeeName(emp.getFirstName() + " " + emp.getLastName());
                res.setEmployeeEmail(emp.getEmail());
                res.setEmployeeCode(emp.getEmployeeCode());
                if (emp.getDesignation() != null) {
                    res.setDesignationName(emp.getDesignation().getDesignationName());
                }
                if (emp.getDepartment() != null) {
                    res.setDepartmentName(emp.getDepartment().getDepartmentName());
                }
            } else {
                userRepository.findById(member.getUserId()).ifPresent(u -> {
                    res.setEmployeeName(u.getFirstName() + " " + u.getLastName());
                    res.setEmployeeEmail(u.getEmail());
                });
            }
        }
        return res;
    }

    @Override
    @Transactional
    public void removeProjectMember(Long projectId, Long memberId) {
        // 1. Try finding by project_members.id and verify project match
        ProjectMember member = memberRepository.findById(memberId).orElse(null);
        if (member != null && !member.getProjectId().equals(projectId)) {
            member = null;
        }

        // 2. If not found by primary key, check if memberId matches userId in this project
        if (member == null) {
            member = memberRepository.findByProjectId(projectId).stream()
                    .filter(m -> m.getUserId() != null && m.getUserId().equals(memberId))
                    .findFirst()
                    .orElse(null);
        }

        // 3. If still not found, check if memberId is employeeId
        if (member == null) {
            final Long empId = memberId;
            com.webliix.hr.employee.entity.Employee emp = employeeRepository.findById(empId).orElse(null);
            if (emp != null) {
                if (emp.getUser() != null) {
                    Long uid = emp.getUser().getId();
                    member = memberRepository.findByProjectId(projectId).stream()
                            .filter(m -> m.getUserId() != null && m.getUserId().equals(uid))
                            .findFirst()
                            .orElse(null);
                }
                if (member == null) {
                    member = memberRepository.findByProjectId(projectId).stream()
                            .filter(m -> m.getUserId() != null && m.getUserId().equals(emp.getId()))
                            .findFirst()
                            .orElse(null);
                }
            }
        }

        if (member == null) {
            throw new ResourceNotFoundException("Project member not found with identifier: " + memberId);
        }

        memberRepository.delete(member);
    }

    @Override
    public ProjectMilestoneResponse addProjectMilestone(Long projectId, CreateProjectMilestoneRequest request) {
        Project project = findProjectById(projectId);
        ProjectMilestone milestone = ProjectMapper.toEntity(request);
        milestone.setProjectId(project.getId());
        ProjectMilestone saved = milestoneRepository.save(milestone);
        return ProjectMapper.toResponse(saved);
    }

    @Override
    public List<ProjectMilestoneResponse> getProjectMilestones(Long projectId) {
        Project project = findProjectById(projectId);
        ensureClientProjectAccess(project);
        return milestoneRepository.findByProjectId(projectId).stream()
                .map(ProjectMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public ProjectMilestoneResponse updateProjectMilestone(Long projectId, Long milestoneId, CreateProjectMilestoneRequest request) {
        ProjectMilestone milestone = milestoneRepository.findById(milestoneId)
                .orElseThrow(() -> new ResourceNotFoundException("Milestone not found with id: " + milestoneId));
        if (!milestone.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Milestone does not belong to project id: " + projectId);
        }
        ProjectMapper.updateEntity(milestone, request);
        ProjectMilestone updated = milestoneRepository.save(milestone);
        return ProjectMapper.toResponse(updated);
    }

    @Override
    public void deleteProjectMilestone(Long projectId, Long milestoneId) {
        ProjectMilestone milestone = milestoneRepository.findById(milestoneId)
                .orElseThrow(() -> new ResourceNotFoundException("Milestone not found with id: " + milestoneId));
        if (!milestone.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Milestone does not belong to project id: " + projectId);
        }
        milestoneRepository.delete(milestone);
    }

    @Override
    public ProjectTaskResponse addProjectTask(Long projectId, CreateProjectTaskRequest request) {
        Project project = findProjectById(projectId);
        ProjectTask task = ProjectMapper.toEntity(request);
        task.setProjectId(project.getId());
        ProjectTask saved = taskRepository.save(task);
        recalculateProgress(project);
        return ProjectMapper.toResponse(saved);
    }

    @Override
    public List<ProjectTaskResponse> getProjectTasks(Long projectId) {
        Project project = findProjectById(projectId);
        ensureClientProjectAccess(project);
        return taskRepository.findByProjectId(projectId).stream()
                .map(ProjectMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public ProjectTaskResponse updateProjectTask(Long projectId, Long taskId, CreateProjectTaskRequest request) {
        Project project = findProjectById(projectId);
        ProjectTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
        if (!task.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Task does not belong to project id: " + projectId);
        }
        ProjectMapper.updateEntity(task, request);
        ProjectTask updated = taskRepository.save(task);
        recalculateProgress(project);
        return ProjectMapper.toResponse(updated);
    }

    @Override
    public void deleteProjectTask(Long projectId, Long taskId) {
        Project project = findProjectById(projectId);
        ProjectTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
        if (!task.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Task does not belong to project id: " + projectId);
        }
        taskRepository.delete(task);
        recalculateProgress(project);
    }

    @Override
    public ProjectCommentResponse addProjectComment(Long projectId, Long taskId, CreateProjectCommentRequest request) {
        Project project = findProjectById(projectId);
        ensureClientProjectAccess(project);
        ProjectTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
        if (!task.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Task does not belong to project id: " + projectId);
        }
        ProjectComment comment = ProjectMapper.toEntity(request);
        comment.setProjectId(projectId);
        comment.setTaskId(taskId);
        ProjectComment saved = commentRepository.save(comment);
        return ProjectMapper.toResponse(saved);
    }

    @Override
    public List<ProjectCommentResponse> getProjectComments(Long projectId, Long taskId) {
        Project project = findProjectById(projectId);
        ensureClientProjectAccess(project);
        ProjectTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + taskId));
        if (!task.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Task does not belong to project id: " + projectId);
        }
        return commentRepository.findByProjectIdAndTaskId(projectId, taskId).stream()
                .map(ProjectMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public ProjectCommentResponse addProjectInstructionOrUpdate(Long projectId, CreateProjectCommentRequest request, org.springframework.security.core.Authentication auth) {
        Project project = findProjectById(projectId);
        ensureClientProjectAccess(project, auth);
        ProjectComment comment = ProjectMapper.toEntity(request);
        comment.setProjectId(projectId);

        boolean isCust = isCustomer(auth) || "CLIENT".equalsIgnoreCase(request.getAuthorRole());
        if (comment.getMessage() == null || comment.getMessage().isBlank()) {
            comment.setMessage(request.getComment());
        }
        if (isCust) {
            comment.setAuthorRole("CLIENT");
            if (comment.getAuthorName() == null || comment.getAuthorName().isEmpty()) {
                comment.setAuthorName(project.getCustomer() != null ? project.getCustomer().getContactPerson() : "Client");
            }
        } else {
            comment.setAuthorRole("ADMIN");
            if (comment.getAuthorName() == null || comment.getAuthorName().isEmpty() || "Webliix Project Lead".equals(comment.getAuthorName())) {
                if (auth != null && auth.getName() != null) {
                    String email = auth.getName().trim().toLowerCase();
                    userRepository.findByEmail(email).or(() -> userRepository.findByEmail(auth.getName())).ifPresentOrElse(
                            u -> {
                                String name = (u.getFirstName() != null ? u.getFirstName() : "") + (u.getLastName() != null ? " " + u.getLastName() : "");
                                comment.setAuthorName(name.isBlank() ? u.getEmail() : name.trim());
                                comment.setAuthorId(u.getId());
                            },
                            () -> comment.setAuthorName(request.getAuthorName() != null ? request.getAuthorName() : "Team Member")
                    );
                } else {
                    comment.setAuthorName(request.getAuthorName() != null ? request.getAuthorName() : "Webliix Project Lead");
                }
            }
        }

        ProjectComment saved = commentRepository.save(comment);

        if ("ADMIN".equalsIgnoreCase(saved.getAuthorRole()) && project.getCustomer() != null && project.getCustomer().getEmail() != null) {
            eventPublisher.publishEvent(new com.webliix.notifications.event.ProjectUpdateEvent(
                    this,
                    project.getId(),
                    project.getProjectName(),
                    project.getCustomer().getEmail(),
                    "New Project Update: " + project.getProjectName(),
                    request.getMessage(),
                    project.getProgressPercentage(),
                    project.getStatus() != null ? project.getStatus().name() : "IN_PROGRESS"
            ));
        }

        return ProjectMapper.toResponse(saved);
    }

    @Override
    public List<ProjectCommentResponse> getProjectInstructionsAndUpdates(Long projectId) {
        Project project = findProjectById(projectId);
        ensureClientProjectAccess(project);
        return commentRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .map(ProjectMapper::toResponse)
                .collect(Collectors.toList());
    }

    private void ensureClientProjectAccess(Project project) {
        ensureClientProjectAccess(project, org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication());
    }

    private void ensureClientProjectAccess(Project project, org.springframework.security.core.Authentication auth) {
        if (auth == null || isStaff(auth)) {
            return;
        }
        String email = auth.getName() != null ? auth.getName().trim() : "";
        boolean isOwner = project.getCustomer() != null
                && project.getCustomer().getEmail() != null
                && project.getCustomer().getEmail().trim().equalsIgnoreCase(email);
        if (!isOwner) {
            throw new org.springframework.security.access.AccessDeniedException("Access denied: You can only access your own projects.");
        }
    }

    @Override
    public ProjectResponse updateProjectProgress(Long projectId, Integer progressPercentage, ProjectStatus status, String updateNote) {
        Project project = findProjectById(projectId);
        if (progressPercentage != null) {
            project.setProgressPercentage(progressPercentage);
        }
        if (status != null) {
            project.setStatus(status);
        }
        project.setUpdatedAt(LocalDateTime.now());
        Project updated = projectRepository.save(project);

        if (updateNote != null && !updateNote.trim().isEmpty()) {
            ProjectComment updateComment = ProjectComment.builder()
                    .projectId(projectId)
                    .authorName("Super Admin / Project Lead")
                    .authorRole("ADMIN")
                    .message("Progress Updated to " + (progressPercentage != null ? progressPercentage : project.getProgressPercentage()) + "%: " + updateNote)
                    .createdAt(LocalDateTime.now())
                    .build();
            commentRepository.save(updateComment);
        }

        if (updated.getCustomer() != null && updated.getCustomer().getEmail() != null) {
            eventPublisher.publishEvent(new com.webliix.notifications.event.ProjectUpdateEvent(
                    this,
                    updated.getId(),
                    updated.getProjectName(),
                    updated.getCustomer().getEmail(),
                    "Project Status & Progress Updated: " + updated.getProjectName(),
                    updateNote != null ? updateNote : ("Project progress is now " + updated.getProgressPercentage() + "% (" + updated.getStatus() + ")."),
                    updated.getProgressPercentage(),
                    updated.getStatus() != null ? updated.getStatus().name() : "IN_PROGRESS"
            ));
        }

        return ProjectMapper.toResponse(updated);
    }

    private void generateDefaultPhases(Project project) {
        LocalDate start = project.getStartDate() != null ? project.getStartDate() : LocalDate.now();
        LocalDate end = project.getExpectedEndDate() != null ? project.getExpectedEndDate() : start.plusDays(45);
        long totalDays = java.time.temporal.ChronoUnit.DAYS.between(start, end);
        if (totalDays <= 0) totalDays = 45;

        createMilestoneHelper(project.getId(), "Phase 1: Discovery & Architecture Blueprint", 
                "System requirements gathering, data schema definition, and API contract design.", start.plusDays((long) (totalDays * 0.15)));
        createMilestoneHelper(project.getId(), "Phase 2: UI/UX & Interactive Prototyping", 
                "Wireframing, design system layout, and frontend component architecture.", start.plusDays((long) (totalDays * 0.35)));
        createMilestoneHelper(project.getId(), "Phase 3: Core Engineering & Backend Integration", 
                "Database migrations, core business services, REST endpoints, and security layer.", start.plusDays((long) (totalDays * 0.70)));
        createMilestoneHelper(project.getId(), "Phase 4: Quality Assurance & Security Hardening", 
                "End-to-end integration testing, performance optimization, and vulnerability scans.", start.plusDays((long) (totalDays * 0.90)));
        createMilestoneHelper(project.getId(), "Phase 5: Production Deployment & Client Handover", 
                "Cloud infrastructure provisioning, domain & SSL mapping, documentation, and user onboarding.", end);
    }

    private void createMilestoneHelper(Long projectId, String title, String description, LocalDate dueDate) {
        ProjectMilestone milestone = ProjectMilestone.builder()
                .projectId(projectId)
                .title(title)
                .description(description)
                .dueDate(dueDate)
                .completed(false)
                .build();
        milestoneRepository.save(milestone);
    }

    @Override
    public ProjectDashboardResponse getDashboard() {
        ProjectDashboardResponse response = new ProjectDashboardResponse();
        response.setTotalProjects(projectRepository.count());
        response.setPlanningProjects(projectRepository.countByStatus(ProjectStatus.PLANNING));
        response.setInProgressProjects(projectRepository.countByStatus(ProjectStatus.IN_PROGRESS));
        response.setCompletedProjects(projectRepository.countByStatus(ProjectStatus.COMPLETED));
        response.setCancelledProjects(projectRepository.countByStatus(ProjectStatus.CANCELLED));
        response.setOverdueProjects(projectRepository.countByExpectedEndDateBeforeAndStatusNot(LocalDate.now(), ProjectStatus.COMPLETED));
        response.setTotalTasks(taskRepository.count());
        response.setCompletedTasks(taskRepository.countByStatus(ProjectTaskStatus.DONE));
        response.setOverdueTasks(taskRepository.countByDueDateBeforeAndStatusNot(LocalDate.now(), ProjectTaskStatus.DONE));
        response.setActiveMilestones(milestoneRepository.countByDueDateBeforeAndCompletedFalse(LocalDate.now()));
        return response;
    }

    private Project findProjectById(Long id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + id));
    }

    private void recalculateProgress(Project project) {
        long totalTasks = taskRepository.countByProjectId(project.getId());
        if (totalTasks == 0) {
            project.setProgressPercentage(0);
            projectRepository.save(project);
            return;
        }
        long completed = taskRepository.countByProjectIdAndStatus(project.getId(), ProjectTaskStatus.DONE);
        int progress = (int) ((completed * 100) / totalTasks);
        project.setProgressPercentage(progress);
        project.setUpdatedAt(LocalDateTime.now());
        projectRepository.save(project);
    }

    private void deleteTasksByProject(Long projectId) {
        List<ProjectTask> tasks = taskRepository.findByProjectId(projectId);
        taskRepository.deleteAll(tasks);
    }

    private void deleteMilestonesByProject(Long projectId) {
        List<ProjectMilestone> milestones = milestoneRepository.findByProjectId(projectId);
        milestoneRepository.deleteAll(milestones);
    }

    private void deleteMembersByProject(Long projectId) {
        List<ProjectMember> members = memberRepository.findByProjectId(projectId);
        memberRepository.deleteAll(members);
    }

    private void deleteCommentsByProject(Long projectId) {
        List<ProjectComment> comments = commentRepository.findByProjectId(projectId);
        commentRepository.deleteAll(comments);
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectBillingResponse getProjectBilling(Long projectId, org.springframework.security.core.Authentication auth) {
        Project project = findProjectById(projectId);
        validateBillingAccess(project, auth);

        List<com.webliix.finance.entity.Invoice> invoices = invoiceRepository.findByProjectIdOrderByCreatedAtDesc(projectId);
        List<com.webliix.hr.paymentsubmission.entity.PaymentSubmission> submissions = paymentSubmissionRepository.findByProjectIdOrderByCreatedAtDesc(projectId);

        BigDecimal budget = project.getBudget() != null ? project.getBudget() : BigDecimal.ZERO;
        BigDecimal totalBilled = invoices.stream()
                .filter(i -> i.getStatus() != com.webliix.finance.enums.InvoiceStatus.CANCELLED)
                .map(com.webliix.finance.entity.Invoice::getTotalAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalPaid = invoices.stream()
                .filter(i -> i.getStatus() != com.webliix.finance.enums.InvoiceStatus.CANCELLED)
                .map(com.webliix.finance.entity.Invoice::getPaidAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal pendingDueOnInvoices = invoices.stream()
                .filter(i -> i.getStatus() != com.webliix.finance.enums.InvoiceStatus.CANCELLED)
                .map(com.webliix.finance.entity.Invoice::getPendingAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remainingProjectBalance;
        if (budget.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal budgetRemaining = budget.compareTo(totalPaid) > 0 ? budget.subtract(totalPaid) : BigDecimal.ZERO;
            remainingProjectBalance = budgetRemaining.max(pendingDueOnInvoices);
        } else {
            remainingProjectBalance = pendingDueOnInvoices;
        }

        BigDecimal unbilledContractAmount = budget.compareTo(totalBilled) > 0
                ? budget.subtract(totalBilled)
                : BigDecimal.ZERO;

        String billingCurrency = project.getCurrency();
        if ((billingCurrency == null || billingCurrency.isBlank()) && project.getCustomer() != null) {
            billingCurrency = com.webliix.crm.customer.service.CustomerMapper.resolveCurrency(
                    project.getCustomer().getPreferredCurrency(), project.getCustomer().getCountry());
        }
        if (billingCurrency == null || billingCurrency.isBlank()) billingCurrency = "INR";

        return ProjectBillingResponse.builder()
                .projectId(project.getId())
                .projectCode(project.getProjectCode())
                .projectName(project.getProjectName())
                .customerId(project.getCustomer() != null ? project.getCustomer().getId() : null)
                .customerName(project.getCustomer() != null ? project.getCustomer().getContactPerson() : null)
                .customerCompanyName(project.getCustomer() != null ? project.getCustomer().getCompanyName() : null)
                .currency(billingCurrency.trim().toUpperCase())
                .budget(budget)
                .totalBilled(totalBilled)
                .totalPaid(totalPaid)
                .pendingDueOnInvoices(pendingDueOnInvoices)
                .remainingProjectBalance(remainingProjectBalance)
                .unbilledContractAmount(unbilledContractAmount)
                .invoices(invoices.stream().map(com.webliix.finance.mapper.InvoiceMapper::toResponse).collect(Collectors.toList()))
                .paymentSubmissions(submissions.stream().map(this::toPaymentSubmissionResponse).collect(Collectors.toList()))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.webliix.finance.dto.InvoiceResponse> getProjectInvoices(Long projectId, org.springframework.security.core.Authentication auth) {
        Project project = findProjectById(projectId);
        validateBillingAccess(project, auth);
        return invoiceRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .map(com.webliix.finance.mapper.InvoiceMapper::toResponse)
                .collect(Collectors.toList());
    }

    private void validateBillingAccess(Project project, org.springframework.security.core.Authentication auth) {
        if (auth == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required to access project billing.");
        }
        if (isCustomer(auth)) {
            String email = auth.getName();
            if (project.getCustomer() == null || project.getCustomer().getEmail() == null
                    || !project.getCustomer().getEmail().equalsIgnoreCase(email)) {
                throw new org.springframework.security.access.AccessDeniedException("Access denied: You do not own this project.");
            }
            return;
        }

        boolean isAdminOrManager = auth.getAuthorities().stream().anyMatch(a -> {
            String role = a.getAuthority().toUpperCase();
            return role.contains("ADMIN") || role.contains("MANAGER") || role.contains("HR");
        });
        if (isAdminOrManager) {
            return;
        }

        boolean isEmployee = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().toUpperCase().contains("EMPLOYEE"));
        if (isEmployee) {
            return;
        }

        throw new org.springframework.security.access.AccessDeniedException("Access denied: You do not have permission to view billing for this project.");
    }

    private com.webliix.hr.paymentsubmission.dto.PaymentSubmissionResponse toPaymentSubmissionResponse(com.webliix.hr.paymentsubmission.entity.PaymentSubmission s) {
        com.webliix.hr.paymentsubmission.dto.PaymentSubmissionResponse res = new com.webliix.hr.paymentsubmission.dto.PaymentSubmissionResponse();
        res.setId(s.getId());
        if (s.getEmployee() != null) {
            res.setEmployeeId(s.getEmployee().getId());
            res.setEmployeeName(s.getEmployee().getFirstName() + " " + s.getEmployee().getLastName());
        }
        if (s.getProject() != null) {
            res.setProjectId(s.getProject().getId());
            res.setProjectName(s.getProject().getProjectName());
        }
        if (s.getCustomer() != null) {
            res.setCustomerId(s.getCustomer().getId());
            res.setCustomerName(s.getCustomer().getCompanyName());
        }
        res.setAmount(s.getAmount());
        res.setCurrency(s.getCurrency());
        res.setPaymentDate(s.getPaymentDate());
        res.setPaymentMethod(s.getPaymentMethod());
        res.setReferenceNumber(s.getReferenceNumber());
        res.setNotes(s.getNotes());
        res.setStatus(s.getStatus());
        res.setReviewedBy(s.getReviewedBy());
        res.setReviewNotes(s.getReviewNotes());
        res.setReviewedAt(s.getReviewedAt());
        if (s.getLinkedInvoice() != null) {
            res.setLinkedInvoiceId(s.getLinkedInvoice().getId());
            res.setLinkedInvoiceNumber(s.getLinkedInvoice().getInvoiceNumber());
        }
        res.setCreatedAt(s.getCreatedAt());
        res.setUpdatedAt(s.getUpdatedAt());
        return res;
    }
}


