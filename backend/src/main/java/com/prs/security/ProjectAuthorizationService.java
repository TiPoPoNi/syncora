package com.prs.security;

import com.prs.entity.Project;
import com.prs.entity.Task;
import com.prs.entity.TaskAssignment;
import com.prs.repository.TaskAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Enforces project-level ownership and task assignment authorization
 * across management and team-member workflows.
 */
@Service
@RequiredArgsConstructor
public class ProjectAuthorizationService {

    private final TaskAssignmentRepository taskAssignmentRepository;

    public void assertCanManageProject(Project project) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return; // Internal/background context (e.g. startup schedule recalculation)
        }

        Set<String> roles = extractRoles(auth);
        if (hasAnyAdminPrivilege(roles)) {
            return;
        }

        if (roles.contains("ROLE_PROJECT_MANAGER")) {
            if (project != null && project.getManager() != null
                    && !project.getManager().getUsername().equalsIgnoreCase(auth.getName())) {
                throw new AccessDeniedException(
                        "Access denied: Only the assigned project manager or an administrator can modify this project.");
            }
            return;
        }

        throw new AccessDeniedException("Access denied: Management privileges required for this project operation.");
    }

    public void assertCanUpdateTask(Task task) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return;
        }

        Set<String> roles = extractRoles(auth);
        if (hasAnyAdminPrivilege(roles)) {
            return;
        }

        if (roles.contains("ROLE_PROJECT_MANAGER")) {
            assertCanManageProject(task.getProject());
            return;
        }

        if (roles.contains("ROLE_TEAM_MEMBER") || roles.contains("ROLE_WORKER")) {
            List<TaskAssignment> assignments = taskAssignmentRepository.findByTaskId(task.getId());
            String username = auth.getName();
            boolean isAssigned = assignments.stream().anyMatch(a ->
                    a.getWorker() != null && a.getWorker().getUser() != null
                            && a.getWorker().getUser().getUsername().equalsIgnoreCase(username)
            );
            if (!isAssigned) {
                throw new AccessDeniedException(
                        "Access denied: Team members can only update tasks directly assigned to them.");
            }
            return;
        }

        throw new AccessDeniedException("Access denied: Insufficient permissions to update this task.");
    }

    private boolean hasAnyAdminPrivilege(Set<String> roles) {
        return roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_ORGANIZATION_OWNER")
                || roles.contains("ROLE_ORGANIZATION_ADMIN")
                || roles.contains("ROLE_API_CLIENT");
    }

    private Set<String> extractRoles(Authentication auth) {
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
