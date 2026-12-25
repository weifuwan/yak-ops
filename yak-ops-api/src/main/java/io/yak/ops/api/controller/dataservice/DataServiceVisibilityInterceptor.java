package io.yak.ops.api.controller.dataservice;

import io.yak.ops.api.service.ProjectService;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.service.DataServiceApiService;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** Enforces data service PRIVATE visibility for management endpoints. */
@Component
public class DataServiceVisibilityInterceptor implements HandlerInterceptor {

    private final ProjectService projectService;
    private final DataServiceApiService apiService;

    public DataServiceVisibilityInterceptor(ProjectService projectService,
                                            DataServiceApiService apiService) {
        this.projectService = projectService;
        this.apiService = apiService;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map)) {
            return true;
        }
        Map<String, String> pathVariables = (Map<String, String>) variables;
        String rawProjectCode = pathVariables.get("projectCode");
        if (rawProjectCode == null) {
            return true;
        }
        Long apiId = parseLong(pathVariables.get("id"));
        if (apiId == null) {
            apiId = parseLong(request.getParameter("apiId"));
        }
        if (apiId == null) {
            return true;
        }
        Object userAttribute = request.getAttribute(Constants.SESSION_USER);
        if (!(userAttribute instanceof User)) {
            return true;
        }
        User loginUser = (User) userAttribute;
        long projectCode = Long.parseLong(rawProjectCode);
        boolean projectAdmin = projectService.hasProjectWritePermission(loginUser, projectCode);
        if (!apiService.isApiVisible(projectCode, apiId, loginUser.getUserName(), projectAdmin)) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return true;
    }

    private Long parseLong(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
