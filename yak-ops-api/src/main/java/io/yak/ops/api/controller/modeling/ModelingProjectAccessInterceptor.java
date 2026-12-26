package io.yak.ops.api.controller.modeling;

import io.yak.ops.api.service.ModelReviewService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import org.springframework.web.method.HandlerMethod;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.context.ProjectCodeContext;
import io.yak.ops.dao.entity.User;

import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Validates project access and activates workspace-level SQL isolation for
 * every modeling endpoint.
 */
@Component
public class ModelingProjectAccessInterceptor implements HandlerInterceptor {

    private final ModelReviewService reviews;

    private final ProjectService projectService;

    public ModelingProjectAccessInterceptor(ProjectService projectService, ModelReviewService reviews) {
        this.reviews = reviews;
        this.projectService = projectService;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(
                             HttpServletRequest request, HttpServletResponse response, Object handler) {
        ProjectCodeContext.clear();
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map)) {
            return true;
        }

        String rawProjectCode = ((Map<String, String>) variables).get("projectCode");
        if (rawProjectCode == null) {
            return true;
        }

        long projectCode = Long.parseLong(rawProjectCode);
        Object userAttribute = request.getAttribute(Constants.SESSION_USER);
        if (!(userAttribute instanceof User)) {
            throw new IllegalStateException("Authenticated user is required for data modeling");
        }

        User loginUser = (User) userAttribute;
        String method = request.getMethod();
        String requestPath = String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        boolean readOnlyPost = "POST".equalsIgnoreCase(method)
                && (requestPath.endsWith("/page")
                        || requestPath.endsWith("/tree")
                        || requestPath.endsWith("/all")
                        || requestPath.endsWith("/option"));
        boolean writeOperation = "PUT".equalsIgnoreCase(method)
                || "PATCH".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method)
                || requestPath.contains("/loadall/related-domain/")
                || ("POST".equalsIgnoreCase(method) && !readOnlyPost);

        if (writeOperation) {
            projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
            if (requestPath.contains("/modeling/") && !allowsMemberWrite(handler)
                    && !reviews.access(loginUser, projectCode).get("admin")) {
                throw new ServiceException(Status.USER_NO_OPERATION_PERM);
            }
        } else {
            projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null);
        }

        ProjectCodeContext.setProjectCode(projectCode);
        return true;
    }

    private boolean allowsMemberWrite(Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return false;
        }
        HandlerMethod method = (HandlerMethod) handler;
        return method.hasMethodAnnotation(ModelAssetWrite.class);
    }

    @Override
    public void afterCompletion(
                                HttpServletRequest request,
                                HttpServletResponse response,
                                Object handler,
                                Exception ex) {
        ProjectCodeContext.clear();
    }
}
