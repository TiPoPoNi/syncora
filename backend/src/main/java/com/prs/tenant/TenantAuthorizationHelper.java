package com.prs.tenant;

import com.prs.entity.Organization;
import com.prs.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Centralized fail-closed multi-tenant authorization helper.
 * Prevents unrestricted fallback queries for authenticated non-admin users and ensures
 * consistent organization boundary checks across repositories and services.
 */
@Component
@RequiredArgsConstructor
public class TenantAuthorizationHelper {

    private final OrganizationRepository organizationRepository;

    /**
     * Returns the authorized tenant scope for collection queries:
     * - Active tenant ID when present in TenantContext.
     * - Empty ONLY for global platform administrators without an active workspace header,
     *   or non-HTTP background execution with no authenticated principal.
     * - Throws TenantAccessDeniedException (fail closed) for ordinary authenticated users
     *   lacking an active organization context.
     */
    public Optional<Long> resolveAuthorizedTenantId() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId != null) {
            return Optional.of(tenantId);
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return Optional.empty();
        }

        if (isGlobalAdmin(auth)) {
            return Optional.empty();
        }

        throw new TenantAccessDeniedException(
                "Active organization context is required. Please select or switch into an active workspace.");
    }

    /**
     * Returns the mandatory Organization entity for creating or scoping tenant-owned resources.
     * Never falls back to arbitrary organizations for non-admin users.
     */
    public Organization requireActiveOrganization() {
        Organization org = TenantContext.getOrganization();
        if (org != null) {
            return org;
        }
        Long tenantId = TenantContext.getTenantId();
        if (tenantId != null) {
            return organizationRepository.findById(tenantId)
                    .orElseThrow(() -> new TenantAccessDeniedException("Active organization not found."));
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            if (isGlobalAdmin(auth)) {
                return organizationRepository.findAll().stream().findFirst()
                        .orElseThrow(() -> new IllegalStateException("No organization configured in workspace."));
            }
            throw new TenantAccessDeniedException(
                    "Active organization context is required to create or mutate tenant resources.");
        }

        return organizationRepository.findAll().stream().findFirst().orElse(null);
    }

    /**
     * Validates that an existing entity belongs to the active tenant context.
     * Fails closed whenever an active tenant exists and the target entity has no organization or a mismatched one.
     */
    public void assertEntityBelongsToActiveTenant(Organization entityOrg, String resourceType) {
        Long tenantId = TenantContext.getTenantId();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isHttpUser = auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal());

        if (tenantId == null) {
            if (isHttpUser && !isGlobalAdmin(auth)) {
                throw new TenantAccessDeniedException(
                        "Access denied: Active organization context is required to access " + resourceType + ".");
            }
            return;
        }

        if (entityOrg == null || entityOrg.getId() == null || !entityOrg.getId().equals(tenantId)) {
            throw new TenantAccessDeniedException(
                    "Access denied: " + resourceType + " does not belong to active organization.");
        }
    }

    public boolean isGlobalAdmin(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        Set<String> roles = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        return roles.contains("ROLE_ADMIN");
    }
}
