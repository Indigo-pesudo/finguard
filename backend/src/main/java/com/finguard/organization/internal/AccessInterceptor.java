package com.finguard.organization.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.organization.OrganizationAccess;
import com.finguard.organization.RequiresPermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Checks membership and role before any endpoint of a business runs, whichever module it is in. */
@Configuration(proxyBeanMethods = false)
class AccessInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    static final String BUSINESS_PATHS = "/api/v1/organizations/*/**";

    private final OrganizationAccess access;

    AccessInterceptor(OrganizationAccess access) {
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns(BUSINESS_PATHS);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true; // No endpoint matched, so Spring answers 404.
        }
        var required = method.getMethodAnnotation(RequiresPermission.class);
        if (required == null) {
            throw new IllegalStateException("Missing @RequiresPermission on " + method);
        }
        var userId = ((CurrentUser) ((Authentication) request.getUserPrincipal()).getPrincipal()).id();
        access.require(organizationId(request), userId, required.value());
        return true;
    }

    private static UUID organizationId(HttpServletRequest request) {
        var variables = (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        try {
            return UUID.fromString((String) variables.get("organizationId"));
        } catch (IllegalArgumentException e) {
            throw MembershipAccess.notFound();
        }
    }
}
