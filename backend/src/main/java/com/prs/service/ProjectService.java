package com.prs.service;

import com.prs.dto.ProjectDto;
import com.prs.entity.Client;
import com.prs.entity.Organization;
import com.prs.entity.Project;
import com.prs.entity.Task;
import com.prs.entity.User;
import com.prs.repository.ClientRepository;
import com.prs.repository.OrganizationMembershipRepository;
import com.prs.repository.OrganizationRepository;
import com.prs.repository.ProjectRepository;
import com.prs.repository.TaskRepository;
import com.prs.repository.UserRepository;
import com.prs.security.ProjectAuthorizationService;
import com.prs.tenant.TenantAuthorizationHelper;
import com.prs.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {
    private final ProjectRepository projectRepository;
    private final ClientRepository clientRepository;
    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final TaskRepository taskRepository;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final TenantAuthorizationHelper tenantAuthorizationHelper;

    public List<ProjectDto> getAllProjects() {
        Optional<Long> authorizedTenant = tenantAuthorizationHelper.resolveAuthorizedTenantId();
        List<Project> projects = authorizedTenant
                .map(projectRepository::findByOrganizationId)
                .orElseGet(projectRepository::findAll);
        return projects.stream().map(this::mapToDto).collect(Collectors.toList());
    }

    public Page<ProjectDto> searchProjects(
            com.prs.entity.ProjectStatus status,
            com.prs.entity.Priority priority,
            String query,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        String needle = (query == null || query.isBlank()) ? null : query.trim().toLowerCase();

        List<ProjectDto> filtered = getAllProjects().stream()
                .filter(p -> status == null || p.getStatus() == status)
                .filter(p -> priority == null || p.getPriority() == priority)
                .filter(p -> needle == null
                        || (p.getName() != null && p.getName().toLowerCase().contains(needle))
                        || (p.getDescription() != null && p.getDescription().toLowerCase().contains(needle)))
                .collect(Collectors.toList());

        Comparator<ProjectDto> comparator = resolveProjectComparator(sortBy);
        if ("desc".equalsIgnoreCase(sortDir)) {
            comparator = comparator.reversed();
        }
        filtered.sort(comparator);

        int fromIdx = Math.min(safePage * safeSize, filtered.size());
        int toIdx = Math.min(fromIdx + safeSize, filtered.size());
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        return new PageImpl<>(
                filtered.subList(fromIdx, toIdx),
                PageRequest.of(safePage, safeSize, Sort.by(direction, sortBy == null ? "id" : sortBy)),
                filtered.size()
        );
    }

    private Comparator<ProjectDto> resolveProjectComparator(String sortBy) {
        if ("name".equalsIgnoreCase(sortBy)) {
            return Comparator.comparing(p -> p.getName() != null ? p.getName().toLowerCase() : "");
        }
        if ("deadline".equalsIgnoreCase(sortBy)) {
            return Comparator.comparing(ProjectDto::getDeadline, Comparator.nullsLast(Comparator.naturalOrder()));
        }
        if ("priority".equalsIgnoreCase(sortBy)) {
            return Comparator.comparing(p -> p.getPriority() != null ? p.getPriority().ordinal() : Integer.MAX_VALUE);
        }
        return Comparator.comparing(ProjectDto::getId, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    public ProjectDto getProjectById(Long id) {
        Project project = projectRepository.findById(id).orElseThrow();
        validateTenantAccess(project);
        return mapToDto(project);
    }

    @Transactional
    public ProjectDto createProject(ProjectDto projectDto) {
        Organization org = tenantAuthorizationHelper.requireActiveOrganization();

        validateProjectData(projectDto, org != null ? org.getId() : null, null);

        Project project = new Project();
        BeanUtils.copyProperties(projectDto, project, "id", "createdAt", "updatedAt");
        project.setName(projectDto.getName().trim());
        if (projectDto.getDescription() != null) {
            project.setDescription(projectDto.getDescription().trim());
        }
        project.setOrganization(org);

        if (projectDto.getClientId() != null) {
            Client client = clientRepository.findById(projectDto.getClientId())
                    .orElseThrow(() -> new IllegalArgumentException("Client not found: " + projectDto.getClientId()));
            if (org != null && client.getOrganization() != null 
                    && !client.getOrganization().getId().equals(org.getId())) {
                throw new IllegalArgumentException("Cannot assign client belonging to another organization.");
            }
            project.setClient(client);
        } else {
            project.setClient(null);
        }

        if (projectDto.getManagerId() != null) {
            User manager = userRepository.findById(projectDto.getManagerId())
                    .orElseThrow(() -> new IllegalArgumentException("Project manager not found: " + projectDto.getManagerId()));
            if (org != null && !membershipRepository.existsByUserIdAndOrganizationId(manager.getId(), org.getId())) {
                throw new IllegalArgumentException("Selected project manager is not a member of this workspace.");
            }
            project.setManager(manager);
        } else {
            project.setManager(null);
        }
        
        Project saved = projectRepository.save(project);
        log.info("Created project '{}' (ID: {}) in org '{}'", saved.getName(), saved.getId(), org != null ? org.getName() : "None");
        return mapToDto(saved);
    }

    @Transactional
    public ProjectDto updateProject(Long id, ProjectDto projectDto) {
        Project project = projectRepository.findById(id).orElseThrow();
        validateTenantAccess(project);
        projectAuthorizationService.assertCanManageProject(project);

        Long orgId = project.getOrganization() != null ? project.getOrganization().getId() : TenantContext.getTenantId();
        validateProjectData(projectDto, orgId, id);

        BeanUtils.copyProperties(projectDto, project, "id", "createdAt", "updatedAt", "client", "manager", "organization");
        project.setName(projectDto.getName().trim());
        if (projectDto.getDescription() != null) {
            project.setDescription(projectDto.getDescription().trim());
        } else {
            project.setDescription(null);
        }
        
        if (projectDto.getClientId() != null) {
            Client client = clientRepository.findById(projectDto.getClientId())
                    .orElseThrow(() -> new IllegalArgumentException("Client not found: " + projectDto.getClientId()));
            if (project.getOrganization() != null && client.getOrganization() != null
                    && !client.getOrganization().getId().equals(project.getOrganization().getId())) {
                throw new IllegalArgumentException("Cannot assign client belonging to another organization.");
            }
            project.setClient(client);
        } else {
            project.setClient(null);
        }

        if (projectDto.getManagerId() != null) {
            User manager = userRepository.findById(projectDto.getManagerId())
                    .orElseThrow(() -> new IllegalArgumentException("Project manager not found: " + projectDto.getManagerId()));
            if (project.getOrganization() != null && !membershipRepository.existsByUserIdAndOrganizationId(manager.getId(), project.getOrganization().getId())) {
                throw new IllegalArgumentException("Selected project manager is not a member of this workspace.");
            }
            project.setManager(manager);
        } else {
            project.setManager(null);
        }
        
        Project saved = projectRepository.save(project);
        log.info("Updated project '{}' (ID: {})", saved.getName(), saved.getId());
        return mapToDto(saved);
    }

    @Transactional
    public void deleteProject(Long id) {
        Project project = projectRepository.findById(id).orElseThrow();
        validateTenantAccess(project);
        projectAuthorizationService.assertCanManageProject(project);

        // Safe cleanup: delete associated tasks to prevent foreign key constraint violations
        List<Task> tasks = taskRepository.findByProjectId(id);
        if (!tasks.isEmpty()) {
            log.info("Deleting {} associated task(s) for project ID {}", tasks.size(), id);
            taskRepository.deleteAll(tasks);
        }

        projectRepository.delete(project);
        log.info("Deleted project '{}' (ID: {})", project.getName(), id);
    }

    private void validateProjectData(ProjectDto dto, Long orgId, Long excludeProjectId) {
        if (dto.getName() == null || dto.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Project name is required.");
        }
        String trimmedName = dto.getName().trim();
        if (trimmedName.length() > 100) {
            throw new IllegalArgumentException("Project name cannot exceed 100 characters.");
        }
        if (dto.getDescription() != null && dto.getDescription().length() > 2000) {
            throw new IllegalArgumentException("Description cannot exceed 2000 characters.");
        }

        // Duplicate name validation within same organization
        if (orgId != null) {
            Optional<Project> dup = projectRepository.findByOrganizationIdAndNameIgnoreCase(orgId, trimmedName);
            if (dup.isPresent() && (excludeProjectId == null || !dup.get().getId().equals(excludeProjectId))) {
                throw new IllegalArgumentException("A project named '" + trimmedName + "' already exists in this workspace.");
            }
        }

        // Date validation
        if (dto.getStartDate() != null && dto.getDeadline() != null) {
            if (dto.getDeadline().isBefore(dto.getStartDate())) {
                throw new IllegalArgumentException("Contract deadline cannot be earlier than start date.");
            }
        }

        // Progress validation
        if (dto.getProgress() == null) {
            dto.setProgress(0);
        }
        if (dto.getProgress() < 0 || dto.getProgress() > 100) {
            throw new IllegalArgumentException("Progress must be between 0% and 100%.");
        }

        // Status & progress consistency
        if (dto.getStatus() == com.prs.entity.ProjectStatus.COMPLETED) {
            dto.setProgress(100);
        } else if (dto.getProgress() == 100 && dto.getStatus() == com.prs.entity.ProjectStatus.PLANNED) {
            dto.setStatus(com.prs.entity.ProjectStatus.COMPLETED);
        }
    }

    private void validateTenantAccess(Project project) {
        tenantAuthorizationHelper.assertEntityBelongsToActiveTenant(project.getOrganization(), "Project");
    }

    private ProjectDto mapToDto(Project project) {
        ProjectDto dto = new ProjectDto();
        BeanUtils.copyProperties(project, dto);
        if (project.getClient() != null) {
            dto.setClientId(project.getClient().getId());
            dto.setClientName(project.getClient().getName());
        }
        if (project.getManager() != null) {
            dto.setManagerId(project.getManager().getId());
            dto.setManagerName(project.getManager().getFullName() != null && !project.getManager().getFullName().isBlank()
                    ? project.getManager().getFullName()
                    : project.getManager().getUsername());
        }
        return dto;
    }
}
