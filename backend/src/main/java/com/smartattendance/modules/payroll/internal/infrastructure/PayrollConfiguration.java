package com.smartattendance.modules.payroll.internal.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.internal.application.PayrollRunService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@Configuration(proxyBeanMethods=false)
@Profile("!dev-stub")
@EnableMethodSecurity
public class PayrollConfiguration {
    @Bean
    @ConditionalOnProperty(name="app.payroll.enabled",havingValue="true")
    PayrollRunService payrollRunService(JdbcTemplate db,ObjectMapper mapper,AttendancePayrollPort attendance,
            PayrollContextPort context,PayrollAccess access,@Value("${app.payroll.key}") String key) {
        return new PayrollRunService(new PayrollStore(db,new Vault(mapper,key)),attendance,context,access);
    }
}
