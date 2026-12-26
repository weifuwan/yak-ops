package io.yak.ops.api.controller.modeling;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ModelReviewService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.context.ProjectCodeContext;
import io.yak.ops.dao.entity.User;

import java.util.Collections;
import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

@ExtendWith(MockitoExtension.class)
class ModelingProjectAccessInterceptorTest {

    @Mock private ProjectService projects;
    @Mock private ModelReviewService reviews;
    @Mock private HttpServletRequest request;
    @InjectMocks private ModelingProjectAccessInterceptor interceptor;
    private final User user = new User();

    private void post(String path) {
        when(request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE))
                .thenReturn(Collections.singletonMap("projectCode", "42"));
        when(request.getAttribute(Constants.SESSION_USER)).thenReturn(user);
        when(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))
                .thenReturn("/projects/{projectCode}/" + path);
        when(request.getMethod()).thenReturn("POST");
    }

    @AfterEach
    void clear() {
        ProjectCodeContext.clear();
    }

    @Test
    void writableMemberCannotPublishOrChangeSharedAssets() {
        when(reviews.access(user, 42L)).thenReturn(Collections.singletonMap("admin", false));
        for (String path : new String[]{"dimensions/{id}/publish", "business-type", "field-standards",
                "reviews/{type}/{id}/decide"}) {
            post("modeling/" + path);
            assertThrows(ServiceException.class, () -> interceptor.preHandle(request, null, new Object()));
            assertFalse(ProjectCodeContext.isActive());
        }
    }

    @Test
    void dataQualityUsesOnlyProjectWritePermission() {
        post("data-quality/monitors");
        assertTrue(interceptor.preHandle(request, null, new Object()));
        verify(projects).checkHasProjectWritePermissionThrowException(user, 42L);
        verifyNoInteractions(reviews);
        interceptor.afterCompletion(request, null, null, null);
        assertFalse(ProjectCodeContext.isActive());
    }

    @ModelAssetWrite
    public void saveDraft() {
    }

    @Test
    void memberMayReachAssetLevelChecks() throws Exception {
        post("modeling/dimensions");
        HandlerMethod handler = new HandlerMethod(this, getClass().getMethod("saveDraft"));
        assertTrue(interceptor.preHandle(request, null, handler));
        verify(projects).checkHasProjectWritePermissionThrowException(user, 42L);
        verifyNoInteractions(reviews);
    }
}
