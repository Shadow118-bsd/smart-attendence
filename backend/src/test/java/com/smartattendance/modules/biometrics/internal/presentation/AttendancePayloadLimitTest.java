package com.smartattendance.modules.biometrics.internal.presentation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.shared.M3PayloadLimit;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class AttendancePayloadLimitTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"POST,runs","POST,runs/preview","PUT,policies/01234567-89ab-cdef-0123-456789abcdef"})
    void payrollBoundaryIncludesStreamedRequests(String method,String route) throws Exception {
        var filter=new M3PayloadLimit(new ObjectMapper());
        String path="/api/v1/payroll/"+route;
        for (boolean streamed:new boolean[]{false,true}) for (int size:new int[]{65536,65537}) {
            var request=new MockHttpServletRequest(method,path) {
                @Override public long getContentLengthLong() { return streamed?-1:super.getContentLengthLong(); }
            };
            request.setServletPath(path);
            request.setContent(new byte[size]);
            var response=new MockHttpServletResponse();
            filter.doFilter(request,response,(req,res)->assertThat(req.getInputStream().readAllBytes()).hasSize(size));
            assertThat(response.getStatus()).isEqualTo(size==65536?200:413);
            if (size>65536) assertThat(response.getContentAsString()).contains("PAYLOAD_TOO_LARGE","requestId");
        }
    }
    @Test
    void supplementAndCheckInShareThe64KiBBoundary() throws Exception {
        var filter = new M3PayloadLimit(new ObjectMapper());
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
