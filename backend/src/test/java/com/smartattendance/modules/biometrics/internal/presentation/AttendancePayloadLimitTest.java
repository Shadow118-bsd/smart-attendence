package com.smartattendance.modules.biometrics.internal.presentation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class AttendancePayloadLimitTest {
    @Test
    void supplementAndCheckInShareThe64KiBBoundary() throws Exception {
        var filter = new BiometricPayloadLimit(new ObjectMapper());
        for (String path : new String[]{"/api/v1/attendance/check-in", "/api/v1/attendance/corrections/123/supplement"}) {
            for (int length : new int[]{65536,65537}) {
                var request = new MockHttpServletRequest("POST",path);
                request.setServletPath(path);
                request.setContent(new byte[length]);
                var response = new MockHttpServletResponse();
                filter.doFilter(request,response,(req,res) -> assertThat(req.getInputStream().readAllBytes()).hasSize(length));
                assertThat(response.getStatus()).isEqualTo(length==65536 ? 200 : 413);
            }
        }
    }
}
