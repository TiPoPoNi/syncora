package com.prs.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Normalizes platform and workspace roles into Spring Security authorities,
 * treating WORKER and TEAM_MEMBER symmetrically for seamless RBAC compatibility.
 */
public final class RoleAuthorityMapper {

    private RoleAuthorityMapper() {}

    public static Set<GrantedAuthority> expandRoleAuthorities(String rawRole) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        if (rawRole == null || rawRole.isBlank()) {
            return authorities;
        }
        String normalized = rawRole.trim().toUpperCase();
        String roleName = normalized.startsWith("ROLE_") ? normalized.substring(5) : normalized;
        authorities.add(new SimpleGrantedAuthority("ROLE_" + roleName));

        if ("WORKER".equals(roleName)) {
            authorities.add(new SimpleGrantedAuthority("ROLE_TEAM_MEMBER"));
        } else if ("TEAM_MEMBER".equals(roleName)) {
            authorities.add(new SimpleGrantedAuthority("ROLE_WORKER"));
        }
        return authorities;
    }

    public static Set<GrantedAuthority> mergeWithWorkspaceRole(
            Collection<? extends GrantedAuthority> baseAuthorities,
            String workspaceRole) {
        Set<GrantedAuthority> merged = new LinkedHashSet<>();
        if (baseAuthorities != null) {
            merged.addAll(baseAuthorities);
        }
        merged.addAll(expandRoleAuthorities(workspaceRole));
        return merged;
    }
}
