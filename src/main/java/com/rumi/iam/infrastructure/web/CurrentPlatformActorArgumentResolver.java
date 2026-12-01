package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformAccessDeniedException;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.domain.model.Role;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.Arrays;
import java.util.UUID;

/**
 * Resolves the parameters annotated with {@link CurrentPlatformActor}.
 */
public class CurrentPlatformActorArgumentResolver implements HandlerMethodArgumentResolver {

    static final String ROLE_HEADER = "X-Role";

    private final CurrentUserIdArgumentResolver userIds = new CurrentUserIdArgumentResolver();

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentPlatformActor.class)
                && PlatformActor.class.equals(parameter.getParameterType());
    }

    @Override
    public PlatformActor resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                         NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        UUID userId = userIds.resolveArgument(parameter, mavContainer, webRequest, binderFactory);
        String header = webRequest.getHeader(ROLE_HEADER);
        Role role = Arrays.stream(Role.values())
                .filter(candidate -> candidate.name().equals(header == null ? "" : header.trim()))
                .findFirst()
                .filter(Role::isPlatform)
                .orElseThrow(() -> new PlatformAccessDeniedException("Only the staff of Rumi reaches the platform"));
        return new PlatformActor(userId, role);
    }
}
