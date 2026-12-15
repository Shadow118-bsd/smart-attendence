package com.smartattendance.m3;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections;
import com.smartattendance.modules.attendance.internal.application.AttendanceService;
import com.smartattendance.modules.biometrics.internal.application.BiometricsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RestController;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes=M3OpenApiTest.Api.class, properties={
        "app.biometrics.enabled=true", "springdoc.api-docs.version=OPENAPI_3_0",
        "springdoc.paths-to-match=/api/v1/attendance/**,/api/v1/biometrics/**,/api/v1/payroll/**",
        "springdoc.writer-with-order-by-keys=true"})
@AutoConfigureMockMvc(addFilters=false)
class M3OpenApiTest {
    @Configuration(proxyBeanMethods=false)
    @EnableAutoConfiguration(exclude=DataSourceAutoConfiguration.class)
    @ComponentScan(basePackages={"com.smartattendance.modules.attendance","com.smartattendance.modules.biometrics",
            "com.smartattendance.modules.payroll"}, useDefaultFilters=false,
            includeFilters=@ComponentScan.Filter(RestController.class))
    static class Api {}

    @MockBean AttendanceCorrections corrections;
    @MockBean AttendanceService attendance;
    @MockBean BiometricsService biometrics;

    @Test void exportContract(@Autowired MockMvc mvc, @Autowired ObjectMapper mapper) throws Exception {
        var response=mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse();
        var api=(ObjectNode) mapper.readTree(response.getContentAsByteArray());
        assertThat(api.path("paths").size()).isGreaterThanOrEqualTo(14);
        assertThat(api.at("/components/schemas/ApiEnvelopeObject").isMissingNode()).isTrue();
        var info=(ObjectNode)api.get("info");
        info.put("title","SmartAttendance M3").put("version","v1")
                .put("description","Biometrics, Attendance and Payroll. See docs/API_CONTRACTS.md for domain rules.");
        info.putObject("contact").put("name","SmartAttendance M3");
        api.putArray("servers").addObject().put("url","/");
        api.putArray("security").addObject().putArray("bearerAuth");
        var components=(ObjectNode)api.get("components");
        components.putObject("securitySchemes").putObject("bearerAuth").put("type","http")
                .put("scheme","bearer").put("bearerFormat","JWT");
        var error=components.putObject("responses").putObject("Error");
        error.put("description","Request failed. See error.code and error.retryable.");
        error.putObject("content").putObject("application/json").putObject("schema")
                .put("$ref","#/components/schemas/ApiEnvelopeVoid");
        var tags=new java.util.TreeSet<String>();
        api.path("paths").fields().forEachRemaining(route -> route.getValue().fields().forEachRemaining(entry -> {
            var operation=(ObjectNode)entry.getValue();
            var path=route.getKey();
            var verb=entry.getKey();
            tags.add(operation.path("tags").get(0).asText());
            operation.put("description",verb.toUpperCase(java.util.Locale.ROOT)+" "+path+" (docs/API_CONTRACTS.md)");
            var responses=(ObjectNode)operation.get("responses");
            responses.putObject("default").put("$ref","#/components/responses/Error");
            if (path.startsWith("/api/v1/payroll/")) {
                // Payroll validates these headers inside the handler to preserve its error envelope.
                operation.path("parameters").forEach(p -> {
                    if ("header".equals(p.path("in").asText())) {
                        ((ObjectNode)p).put("required",true);
                        ((ObjectNode)p.path("schema")).put("format","uuid");
                    }
                });
            }
        }));
        var declared=api.putArray("tags");
        tags.forEach(tag -> declared.addObject().put("name",tag).put("description",tag.replace("-controller","")));
        mapper.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/m3-openapi.json").toFile(),api);
    }
}
