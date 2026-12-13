package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.condition.EnabledIf;
import com.smartattendance.m3.M3TestDatabase;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataIntegrityViolationException;

@EnabledIf("com.smartattendance.m3.M3TestDatabase#enabled")
class PayrollStoragePostgresTest {
    static JdbcTemplate database() {
        String schema="pay_"+UUID.randomUUID().toString().replace("-","");
        var url=M3TestDatabase.url();
        var ds=new DriverManagerDataSource(url+(url.contains("?")?"&":"?")+"currentSchema="+schema,
                M3TestDatabase.user(),M3TestDatabase.password());
        Flyway.configure().dataSource(ds).schemas(schema).target("6").load().migrate();
        Flyway.configure().dataSource(ds).schemas(schema).load().migrate();
        return new JdbcTemplate(ds);
    }
    @Test void upgradeAndTenantKeys() {
        var db=database();
        assertEquals(1,db.queryForObject("select count(*) from flyway_schema_history where version='7' and success",Integer.class));
        UUID tenant=UUID.randomUUID(), other=UUID.randomUUID(), run=UUID.randomUUID();
        db.update("insert into organizations(id,name,org_type) values (?,'a','OFFICE'),(?,'b','OFFICE')",tenant,other);
        db.update("insert into payroll_runs(id,tenant_id,period_start,period_end,status) values (?,?,current_date,current_date,'LOCKED')",run,tenant);
        var user=UUID.randomUUID();
        db.update("""
            insert into users(id,tenant_id,employee_code,full_name,email,password_hash,role,employment_type)
            values (?,?,'user','test','test@example.test','test','EMPLOYEE','MONTHLY_FIXED')
            """,user,other);
        assertThrows(DataIntegrityViolationException.class,()->db.update("""
            insert into payslips(id,tenant_id,payroll_run_id,user_id) values (?,?,?,?)
            """,UUID.randomUUID(),other,run,user));
    }
}
