package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.internal.application.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.modules.payroll.internal.infrastructure.*;
import com.smartattendance.modules.attendance.internal.infrastructure.JdbcPayrollAttendance;
import org.junit.jupiter.api.condition.EnabledIf;
import com.smartattendance.m3.M3TestDatabase;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.util.concurrent.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@EnabledIf("com.smartattendance.m3.M3TestDatabase#enabled")
class PayrollRunPostgresTest {
    @Test void previewRollbackConcurrentReplayAndHistory() throws Exception {
        var db=PayrollStoragePostgresTest.database();
        var tx=new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource()));
        UUID t=UUID.randomUUID(), b=UUID.randomUUID(), u=UUID.randomUUID(), s=UUID.randomUUID(), device=UUID.randomUUID();
        var actor=new PayrollAccess.Actor(t,u,"ADMIN",Set.of(b),device);
        db.update("insert into organizations(id,name,org_type) values (?,'fixture','OFFICE')",t);
        db.update("insert into branches(id,tenant_id,name,latitude,longitude,branch_type) values (?,?,'b',1,1,'OFFICE')",b,t);
        db.update("""
            insert into users(id,tenant_id,default_branch_id,employee_code,full_name,email,password_hash,role,employment_type)
            values (?,?,?,'u','test','test@example.test','fixture','ADMIN','MONTHLY_FIXED')
            """,u,t,b);
        var a=Instant.parse("2026-12-01T08:00:00Z");
        var z=a.plusSeconds(28800);
        db.update("""
            insert into work_shifts(id,tenant_id,branch_id,user_id,scheduled_start_at,scheduled_end_at,status)
            values (?,?,?,?,?,?,'SCHEDULED')
            """,s,t,b,u,Timestamp.from(a),Timestamp.from(z));
        db.update("""
            insert into attendance_sessions(id,tenant_id,work_shift_id,user_id,branch_id,status,check_in_at,check_out_at,
              scheduled_start_at,scheduled_end_at,break_policy,last_event_at)
            values (?,?,?,?,?,'CHECKED_OUT',?,?,?,?,'NONE',?)
            """,UUID.randomUUID(),t,s,u,b,Timestamp.from(a),Timestamp.from(z),Timestamp.from(a),Timestamp.from(z),Timestamp.from(z));
        var ctx=mock(PayrollContextPort.class);
        var from=LocalDate.parse("2026-12-01");
        var to=from.plusDays(30);
        var shift=new Shift(s,s,b,a,z,28800,28800,28800,false,false,false,false,null,List.of(),List.of(),List.of());
        var cycle=new Cycle(u,b,from,to,to,"MONTHLY_FIXED",List.of(shift),List.of(),List.of());
        when(ctx.load(eq(actor),eq(from),eq(to),isNull(),anyBoolean())).thenReturn(new Snapshot("v1",ZoneOffset.UTC,true,List.of(cycle)));
        when(ctx.branchesForAssignments(t,Set.of(u),from,to)).thenReturn(Set.of(b));
        var access=mock(PayrollAccess.class);
        when(access.current(anyBoolean())).thenReturn(actor);
        var mapper=new ObjectMapper().findAndRegisterModules();
        var store=new PayrollStore(db,new Vault(mapper,Base64.getEncoder().encodeToString(new byte[32])));
        var service=new PayrollRunService(store,new JdbcPayrollAttendance(new NamedParameterJdbcTemplate(db)),ctx,access);
        var policy=new Policy("base",Mode.MONTHLY_FIXED,BigDecimal.valueOf(12000000),Rule.ACTUAL_MINUTES,from,to,List.of(u),0L);
        UUID id=UUID.randomUUID();
        tx.executeWithoutResult(x -> service.policy(id,policy,UUID.randomUUID()));
        assertThrows(RuntimeException.class,()->tx.executeWithoutResult(x -> service.policy(id,policy,UUID.randomUUID())));
        var request=new Run(from,to,null,null,null);
        UUID second=UUID.randomUUID(), nextShift=UUID.randomUUID();
        db.update("""
            insert into users(id,tenant_id,default_branch_id,employee_code,full_name,email,password_hash,role,employment_type)
            values (?,?,?,'second','test','second@example.test','fixture','EMPLOYEE','MONTHLY_FIXED')
            """,second,t,b);
        db.update("""
            insert into work_shifts(id,tenant_id,branch_id,user_id,scheduled_start_at,scheduled_end_at,status)
            values (?,?,?,?,?,?,'SCHEDULED')
            """,nextShift,t,b,second,Timestamp.from(a),Timestamp.from(z));
        when(ctx.branchesForAssignments(t,Set.of(second),from,to)).thenReturn(Set.of(b));
        var nextPolicy=new Policy("second",Mode.MONTHLY_FIXED,BigDecimal.valueOf(8000000),Rule.ACTUAL_MINUTES,
                from,to,List.of(second),0L);
        tx.executeWithoutResult(x->service.policy(UUID.randomUUID(),nextPolicy,UUID.randomUUID()));
        var next=new Shift(nextShift,nextShift,b,a,z,28800,28800,28800,false,false,false,false,null,List.of(),List.of(),List.of());
        var pending=new Cycle(second,b,from,to,to,"MONTHLY_FIXED",List.of(next),List.of(),List.of());
        var blocked=new Snapshot("pending",ZoneOffset.UTC,true,List.of(cycle,pending));
        when(ctx.load(eq(actor),eq(from),eq(to),isNull(),anyBoolean())).thenReturn(blocked);
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->service.close(request,UUID.randomUUID())));
        var preview=tx.execute(x->service.preview(request));
        assertTrue(preview.employees().get(0).issues().isEmpty());
        assertFalse(preview.employees().get(1).issues().isEmpty());
        var selected=new Run(from,to,null,preview.previewVersion(),List.of(u));
        db.update("update attendance_sessions set version=version+1 where user_id=?",u);
        assertThrows(Ledger.Changed.class,()->tx.execute(x->service.close(selected,UUID.randomUUID())));
        db.update("update attendance_sessions set version=version-1 where user_id=?",u);
        UUID key=UUID.randomUUID();
        doThrow(new IllegalStateException()).doNothing().when(ctx).audit(eq(t),eq(u),eq("PAYROLL_RUN"),any(),any(),any(),any());
        assertThrows(IllegalStateException.class,()->tx.execute(x->service.close(selected,key)));
        assertEquals(0,db.queryForObject("select count(*) from payslips",Integer.class));
        verify(ctx,never()).enqueue(any(),any(),any());
        var pool=Executors.newFixedThreadPool(2);
        try {
            Callable<Object> job=()->tx.execute(x->service.close(selected,key));
            var results=pool.invokeAll(List.of(job,job));
            assertEquals(results.get(0).get(),results.get(1).get());
        } finally { pool.shutdownNow(); }
        verify(ctx,times(1)).enqueue(eq(t),eq(u),any());
        assertThrows(RuntimeException.class,()->tx.execute(x->service.close(request,key)));
        assertThrows(RuntimeException.class,()->tx.execute(x->service.close(request,UUID.randomUUID())));
        assertEquals(31,db.queryForObject("select count(*) from payroll_locked_days",Integer.class));
        assertEquals(1,db.queryForObject("select count(*) from payslips where net_amount=0",Integer.class));
        assertEquals(12000000,service.slips(device).get(0).netAmount().intValueExact());
        assertEquals(1,service.report(from,to,b).size());
        assertTrue(service.report(from.plusDays(1),to,b).isEmpty());
        db.update("""
            insert into attendance_sessions(id,tenant_id,work_shift_id,user_id,branch_id,status,check_in_at,check_out_at,
              scheduled_start_at,scheduled_end_at,break_policy,last_event_at)
            values (?,?,?,?,?,'CHECKED_OUT',?,?,?,?,'NONE',?)
            """,UUID.randomUUID(),t,nextShift,second,b,Timestamp.from(a),Timestamp.from(z),Timestamp.from(a),Timestamp.from(z),Timestamp.from(z));
        var extra=tx.execute(x->service.preview(request));
        assertEquals(List.of(second),extra.employees().stream().map(PayrollRunService.Employee::employeeId).toList());
        var race=Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> closeRemaining=()->{
                try {
                    return tx.execute(x->Math.toIntExact(service.close(request,UUID.randomUUID()).payslipCount()));
                } catch (Ledger.Blocked | Ledger.Changed rejected) { return 0; }
            };
            var outcomes=race.invokeAll(List.of(closeRemaining,closeRemaining));
            assertEquals(1,outcomes.get(0).get()+outcomes.get(1).get());
        } finally { race.shutdownNow(); }
        verify(ctx,times(1)).enqueue(eq(t),eq(second),any());
        assertEquals(2,service.report(from,to,b).size());
        assertEquals(1,service.slips(device).size());
        assertEquals(62,db.queryForObject("select count(*) from payroll_locked_days",Integer.class));
        assertThrows(SecurityException.class,()->service.report(from,to,UUID.randomUUID()));
        assertThrows(org.springframework.dao.DuplicateKeyException.class,()->db.update("""
            insert into payroll_locked_days select * from payroll_locked_days limit 1
            """));
        var secondBranch=UUID.randomUUID();
        when(access.current(false)).thenReturn(new PayrollAccess.Actor(t,u,"MANAGER",Set.of(secondBranch),null));
        assertThrows(SecurityException.class,()->tx.execute(x->service.close(selected,key)));
        assertTrue(service.report(from,to,null).isEmpty());
        assertThrows(SecurityException.class,()->service.slips(UUID.randomUUID()));
        assertTrue(tx.execute(x->service.locked(t,u,s)) == Boolean.TRUE);
        db.update("update payroll_runs set status='DRAFT'");
        when(access.current(false)).thenReturn(actor);
        assertTrue(service.slips(device).isEmpty());
        assertThrows(Ledger.Changed.class,()->tx.execute(x->service.close(request,UUID.randomUUID())));
    }
}
