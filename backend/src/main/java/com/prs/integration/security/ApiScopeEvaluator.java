package com.prs.integration.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Evaluates explicit API key scopes when a request is authenticated via X-API-Key / prs_live_ token.
 * Interactive JWT user principals (non-API_CLIENT) are authorized through RBAC role guards.
 */
@Component("apiScope")
public class ApiScopeEvaluator {

    public boolean has(String... requiredScopes) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }

        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        if (!authorities.contains("ROLE_API_CLIENT")) {
            return true; // Human user principal; role-based PreAuthorize applies directly
        }

        if (authorities.contains("SCOPE_*") || authorities.contains("SCOPE_admin")) {
            return true;
        }

        for (String scope : requiredScopes) {
            if (authorities.contains("SCOPE_" + scope)) {
                return true;
            }
        }
        return false;
    }
}
