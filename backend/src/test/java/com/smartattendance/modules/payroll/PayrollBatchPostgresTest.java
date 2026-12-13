package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.attendance.internal.infrastructure.JdbcPayrollAttendance;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.internal.application.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.modules.payroll.internal.infrastructure.*;
import org.junit.jupiter.api.condition.EnabledIf;
import com.smartattendance.m3.M3TestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.sql.Timestamp;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.smartattendance.modules.payroll.internal.presentation.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIf("com.smartattendance.m3.M3TestDatabase#enabled")
class PayrollBatchPostgresTest {
    @EnableTransactionManagement(proxyTargetClass=true)
    static class Transactions {}

    @Test void authenticatedHttpRequestsUseRealTransactionAndPersonalHistory() throws Exception {
        prepare(1);
        when(ctx.personal(eq(actor),any())).thenReturn(new Snapshot("self",ZoneOffset.UTC,true,roster));
        try (var beans=new AnnotationConfigApplicationContext()) {
            beans.register(Transactions.class,PayrollConfiguration.class,PayrollController.class);
            beans.registerBean(DataSourceTransactionManager.class,()->new DataSourceTransactionManager(db.getDataSource()));
            beans.registerBean(PayrollRunService.class,()->new PayrollRunService(store,attendance,ctx,access,
                    Clock.fixed(Instant.parse("2026-12-15T00:00:00Z"),ZoneOffset.UTC)));
            beans.refresh();
            var mvc=MockMvcBuilders.standaloneSetup(beans.getBean(PayrollController.class))
                    .setControllerAdvice(new PayrollErrors()).build();
            String path="/api/v1/payroll/";
            mvc.perform(get(path+"my-payslips").header("X-Device-Id",device)).andExpect(status().isUnauthorized());
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated("fixture",null,List.of()));
            var mapper=new ObjectMapper().findAndRegisterModules();
            var p=new Policy("monthly",Mode.MONTHLY_FIXED,BigDecimal.valueOf(12000000),Rule.ACTUAL_MINUTES,from,to,users,0L);
            var policyId=UUID.randomUUID();
            var policyKey=UUID.randomUUID();
            for (int i=0;i<2;i++)
                mvc.perform(put(path+"policies/"+policyId).header("Idempotency-Key",policyKey)
                        .contentType("application/json").content(mapper.writeValueAsBytes(p)))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
            verify(ctx,times(1)).audit(eq(tenant),eq(actor.user()),eq("PAYROLL_POLICY"),eq(policyId),any(),eq("SUCCESS"),any());
            mvc.perform(get(path+"my-timesheets").header("X-Device-Id",device))
                    .andExpect(jsonPath("$.data.status").value("DRAFT")).andExpect(jsonPath("$.data.regularMinutes").value(960));
            mvc.perform(get(path+"my-payslips").header("X-Device-Id",device)).andExpect(jsonPath("$.data").isEmpty());
            mvc.perform(post(path+"runs/preview").contentType("application/json").content(mapper.writeValueAsBytes(month)))
                    .andExpect(jsonPath("$.data.previewVersion").isNotEmpty()).andExpect(jsonPath("$.data.employees[0].issues").isEmpty());
            var runKey=UUID.randomUUID();
            doThrow(new IllegalStateException("sensitive")).doNothing().when(ctx).enqueue(eq(tenant),any(),any());
            mvc.perform(post(path+"runs").header("Idempotency-Key",runKey)
                    .contentType("application/json").content(mapper.writeValueAsBytes(month)))
                    .andExpect(status().isServiceUnavailable()).andExpect(content().string(org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString("sensitive"))));
            assertEquals(0,db.queryForObject("select count(*) from payroll_runs",Integer.class));
            mvc.perform(post(path+"runs").header("Idempotency-Key",runKey)
                    .contentType("application/json").content(mapper.writeValueAsBytes(month)))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.payslipCount").value(1));
            mvc.perform(get(path+"my-timesheet-details").header("X-Device-Id",device))
                    .andExpect(jsonPath("$.data.status").value("LOCKED")).andExpect(jsonPath("$.data.entries.length()").value(2));
            mvc.perform(get(path+"my-payslips").header("X-Device-Id",device))
                    .andExpect(jsonPath("$.data[0].netAmount").value(12000000));
            mvc.perform(get(path+"my-payslip-details").header("X-Device-Id",device))
                    .andExpect(jsonPath("$.data[0].mode").value("MONTHLY_FIXED"));
            mvc.perform(get(path+"my-payslips").header("X-Device-Id",UUID.randomUUID())).andExpect(status().isForbidden());
        } finally { SecurityContextHolder.clearContext(); }
    }
    final UUID tenant=UUID.randomUUID(), a=UUID.randomUUID(), b=UUID.randomUUID(), device=UUID.randomUUID();
    final LocalDate from=LocalDate.of(2026,12,1), to=from.plusDays(30);
    final Run month=new Run(from,to,null,null,null);
    final JdbcTemplate db=spy(PayrollStoragePostgresTest.database());
    final TransactionTemplate tx=new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource()));
    final PayrollContextPort ctx=mock(PayrollContextPort.class);
    final PayrollAccess access=mock(PayrollAccess.class);
    final JdbcPayrollAttendance attendance=new JdbcPayrollAttendance(new NamedParameterJdbcTemplate(db));
    final Vault vault=spy(new Vault(new ObjectMapper().findAndRegisterModules(),Base64.getEncoder().encodeToString(new byte[32])));
    final PayrollStore store=new PayrollStore(db,vault);
    final PayrollRunService payroll=new PayrollRunService(store,attendance,ctx,access);
    final List<Cycle> roster=new ArrayList<>();
    final List<UUID> users=new ArrayList<>();
    PayrollAccess.Actor actor;

    void prepare(int count) {
        db.update("insert into organizations(id,name,org_type) values (?,'fixture','OFFICE')",tenant);
        for (UUID branch:List.of(a,b))
            db.update("insert into branches(id,tenant_id,name,latitude,longitude,branch_type) values (?,?,?,1,1,'OFFICE')",
                    branch,tenant,branch.toString());
        List<Object[]> people=new ArrayList<>(), shifts=new ArrayList<>(), sessions=new ArrayList<>();
        for (int i=0;i<count;i++) {
            UUID user=UUID.randomUUID();
            users.add(user);
            people.add(new Object[]{user,tenant,a,"u"+i,"u"+i+"@example.test"});
            var work=new ArrayList<Shift>();
            for (int d=0;d<2;d++) {
                UUID branch=d==0?a:b;
                UUID shift=UUID.randomUUID();
                var start=from.plusDays(d).atTime(8,0).toInstant(ZoneOffset.UTC);
                var end=start.plusSeconds(28800);
                shifts.add(new Object[]{shift,tenant,branch,user,Timestamp.from(start),Timestamp.from(end)});
                sessions.add(new Object[]{UUID.randomUUID(),tenant,shift,user,branch,Timestamp.from(start),
                    Timestamp.from(end),Timestamp.from(start),Timestamp.from(end),Timestamp.from(end)});
                work.add(new Shift(shift,shift,branch,start,end,57600,28800,28800,false,false,false,
                        false,null,List.of(),List.of(),List.of()));
            }
            roster.add(new Cycle(user,a,from,to,to,"MONTHLY_FIXED",work,List.of(),List.of()));
        }
        db.batchUpdate("""
            insert into users(id,tenant_id,default_branch_id,employee_code,full_name,email,password_hash,role,employment_type)
            values (?,?,?,?,'test',?,'fixture','EMPLOYEE','MONTHLY_FIXED')
            """,people);
        db.batchUpdate("""
            insert into work_shifts(id,tenant_id,branch_id,user_id,scheduled_start_at,scheduled_end_at,status)
            values (?,?,?,?,?,?,'SCHEDULED')
            """,shifts);
        db.batchUpdate("""
            insert into attendance_sessions(id,tenant_id,work_shift_id,user_id,branch_id,status,check_in_at,check_out_at,
                scheduled_start_at,scheduled_end_at,break_policy,last_event_at)
            values (?,?,?,?,?,'CHECKED_OUT',?,?,?,?,'NONE',?)
            """,sessions);
        actor=new PayrollAccess.Actor(tenant,users.get(0),"ADMIN",Set.of(a,b),device);
        when(access.current(anyBoolean())).thenReturn(actor);
        when(ctx.branchesForAssignments(eq(tenant),anySet(),eq(from),eq(to))).thenReturn(Set.of(a,b));
        when(ctx.load(any(),eq(from),eq(to),isNull(),anyBoolean())).thenAnswer(inv->new Snapshot("1",ZoneOffset.UTC,true,roster));
    }
    void assign(List<UUID> ids,Mode mode,long amount) {
        var policy=new Policy("base",mode,BigDecimal.valueOf(amount),Rule.ACTUAL_MINUTES,from,to,ids,0L);
        tx.executeWithoutResult(x->payroll.policy(UUID.randomUUID(),policy,UUID.randomUUID()));
    }

    @Test void sharedPolicyReadOnceForBatch() {
        prepare(100);
        long start=System.nanoTime();
        assign(users,Mode.MONTHLY_FIXED,12000000);
        long assigned=System.nanoTime();
        var preview=tx.execute(x->payroll.preview(month));
        long viewed=System.nanoTime();
        assertEquals(100,preview.employees().size());
        assertTrue(preview.employees().stream().allMatch(e->e.issues().isEmpty()));
        var result=tx.execute(x->payroll.close(month,UUID.randomUUID()));
        long closed=System.nanoTime();
        assertEquals(100,result.payslipCount());
        assertEquals(3100,db.queryForObject("select count(*) from payroll_locked_days",Integer.class));
        assertEquals(200,db.queryForObject("select count(*) from timesheets",Integer.class));
        System.out.printf("Payroll 100 people / 200 shifts: assign=%d ms preview=%d ms close=%d ms%n",
                (assigned-start)/1000000,(viewed-assigned)/1000000,(closed-viewed)/1000000);
        verify(vault,times(2)).open(anyString(),any(byte[].class),eq(Policy.class));
        verify(db,times(1)).batchUpdate(contains("INSERT INTO timesheets"),anyList());
        verify(db,times(1)).batchUpdate(contains("INSERT INTO payroll_lines"),anyList());
        verify(db,times(1)).batchUpdate(contains("INSERT INTO payslips"),anyList());
    }
    @Test void concurrentMonthlyClosingsWithIndependentKeysCannotDoublePay() throws Exception {
        prepare(20);
        assign(users,Mode.MONTHLY_FIXED,12000000);
        var gate=new CyclicBarrier(8);
        var pool=Executors.newFixedThreadPool(8);
        try {
            Callable<Long> attempt=()->{
                gate.await(15,TimeUnit.SECONDS);
                try {
                    return tx.execute(x->payroll.close(month,UUID.randomUUID()).payslipCount());
                } catch (Ledger.Blocked | Ledger.Changed rejected) { return 0L; }
            };
            long start=System.nanoTime();
            var results=pool.invokeAll(Collections.nCopies(8,attempt),45,TimeUnit.SECONDS);
            long slips=0;
            for (var result:results) slips+=result.get();
            assertEquals(20,slips);
            assertEquals(1,db.queryForObject("select count(*) from payroll_runs",Integer.class));
            assertEquals(20,db.queryForObject("select count(*) from payslips",Integer.class));
            assertEquals(620,db.queryForObject("select count(*) from payroll_locked_days",Integer.class));
            verify(ctx,times(1)).audit(eq(tenant),eq(actor.user()),eq("PAYROLL_RUN"),any(),any(),any(),any());
            verify(ctx,times(20)).enqueue(eq(tenant),any(),any());
            System.out.printf("M3 concurrent payroll: 20 employees, 8 requests, %d ms%n",(System.nanoTime()-start)/1_000_000);
        } finally { pool.shutdownNow(); }
    }

    @Test void pendingCorrectionWithoutSessionCannotBeSettledAsConfirmedAbsence() {
        prepare(1);
        assign(users,Mode.MONTHLY_FIXED,12000000);
        var first=roster.get(0).shifts().get(0);
        db.update("delete from attendance_sessions where tenant_id=? and work_shift_id=?",tenant,first.id());
        var absence=new Shift(first.id(),first.group(),a,first.start(),first.end(),57600,28800,28800,
                true,false,false,true,null,List.of(),List.of(),List.of());
        roster.set(0,new Cycle(actor.user(),a,from,to,to,"MONTHLY_FIXED",
                List.of(absence,roster.get(0).shifts().get(1)),List.of(),List.of()));
        var correction=UUID.randomUUID();
        db.update("""
            insert into attendance_corrections(id,tenant_id,work_shift_id,user_id,branch_id,reason,status)
            values (?,?,?,?,?,'test','PENDING')
            """,correction,tenant,first.id(),actor.user(),a);
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->payroll.close(month,UUID.randomUUID())));
        db.update("update attendance_corrections set status='REJECTED' where id=?",correction);
        assertEquals(1,tx.execute(x->payroll.close(month,UUID.randomUUID())).payslipCount());
        assertEquals(6000000,payroll.slips(device).get(0).netAmount().intValueExact());
    }

    @Test void onlyVerifiedLateExceptionIsNonBlockingWithOrWithoutSessionReference() {
        prepare(1);
        assign(users,Mode.MONTHLY_FIXED,12000000);
        var shift=roster.get(0).shifts().get(0);
        var id=UUID.randomUUID();
        db.update("""
            insert into attendance_corrections(id,tenant_id,user_id,branch_id,work_shift_id,session_id,
                reason,status,late_submission_reason,notification_visible_at,created_at)
            select ?,tenant_id,user_id,branch_id,work_shift_id,id,'test','PENDING','late',
                current_timestamp-interval '48 hours',current_timestamp from attendance_sessions where work_shift_id=?
            """,id,shift.id());
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->payroll.close(month,UUID.randomUUID())));
        db.update("update attendance_corrections set created_at=created_at+interval '1 millisecond' where id=?",id);
        assertTrue(payroll.preview(month).employees().get(0).issues().isEmpty());
        db.update("update attendance_corrections set session_id=null where id=?",id);
        db.update("delete from attendance_sessions where work_shift_id=?",shift.id());
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->payroll.close(month,UUID.randomUUID())));
        var absence=new Shift(shift.id(),shift.group(),a,shift.start(),shift.end(),57600,28800,28800,
                true,false,false,true,null,List.of(),List.of(),List.of());
        roster.set(0,new Cycle(actor.user(),a,from,to,to,"MONTHLY_FIXED",
                List.of(absence,roster.get(0).shifts().get(1)),List.of(),List.of()));
        db.update("update attendance_corrections set late_submission_reason=null where id=?",id);
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->payroll.close(month,UUID.randomUUID())));
        db.update("update attendance_corrections set late_submission_reason='verified' where id=?",id);
        assertEquals(1,tx.execute(x->payroll.close(month,UUID.randomUUID())).payslipCount());
        assertEquals(6000000,payroll.slips(device).get(0).netAmount().intValueExact());
        assertEquals("PENDING",db.queryForObject("select status from attendance_corrections where id=?",String.class,id));
    }

    @Test void duplicateSourceCycleIsFlaggedBeforeConfirmation() {
        prepare(1);
        assign(users,Mode.MONTHLY_FIXED,12000000);
        roster.add(roster.get(0));
        var preview=tx.execute(x->payroll.preview(month));
        assertEquals(1,preview.employees().size());
        assertFalse(preview.employees().get(0).issues().isEmpty());
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->payroll.close(month,UUID.randomUUID())));
    }

    @Test void monthlyAndHourlyTogetherWithLeastPrivilegeAndWeeklyReconciliation() {
        prepare(2);
        assign(List.of(users.get(0)),Mode.MONTHLY_FIXED,12000000);
        assign(List.of(users.get(1)),Mode.HOURLY_SHIFT,40000);
        var week=new Cycle(users.get(1),a,from.minusDays(1),from.plusDays(5),from.plusDays(6),
                "HOURLY_SHIFT",roster.get(1).shifts(),List.of(),List.of());
        roster.set(1,week);
        when(access.current(false)).thenReturn(new PayrollAccess.Actor(tenant,users.get(0),"MANAGER",Set.of(a),null));
        assertThrows(SecurityException.class,()->tx.execute(x->payroll.preview(month)));
        when(access.current(false)).thenReturn(actor);
        var run=tx.execute(x->payroll.close(month,UUID.randomUUID()));
        assertEquals(2,run.payslipCount());
        var report=payroll.report(week.from(),to,null);
        assertEquals(12640000,report.stream().mapToLong(r->r.completeSlip().netAmount().longValueExact()).sum());
        assertEquals(2,payroll.report(from,to,a).stream().filter(r->r.entries().size()==1 && r.completeSlip()==null).count());
        assertTrue(tx.execute(x->payroll.preview(month)).employees().isEmpty());
        var other=new PayrollAccess.Actor(UUID.randomUUID(),actor.user(),"ADMIN",Set.of(a,b),device);
        when(access.current(anyBoolean())).thenReturn(other);
        assertTrue(payroll.report(from,to,null).isEmpty());
        assertTrue(payroll.slips(device).isEmpty());
        assertEquals(Boolean.FALSE,tx.execute(x->payroll.locked(other.tenant(),actor.user(),roster.get(0).shifts().get(0).id())));
    }

    @Test void approvalOrCheckoutHoldingAttendanceLockInvalidatesPreview() throws Exception {
        prepare(1);
        assign(users,Mode.MONTHLY_FIXED,12000000);
        var preview=tx.execute(x->payroll.preview(month));
        var chosen=new Run(from,to,null,preview.previewVersion(),users);
        var pool=Executors.newSingleThreadExecutor();
        var started=new CountDownLatch(1);
        when(ctx.load(eq(actor),eq(from),eq(to),isNull(),eq(false))).thenAnswer(inv->{
            started.countDown();
            return new Snapshot("1",ZoneOffset.UTC,true,roster);
        });
        try {
            var future=tx.execute(x->{
                attendance.lock(tenant,actor.user());
                var task=pool.submit(()->tx.execute(y->payroll.close(chosen,UUID.randomUUID())));
                try { assertTrue(started.await(5,TimeUnit.SECONDS)); }
                catch (InterruptedException ex) { throw new AssertionError(ex); }
                db.update("update attendance_sessions set version=version+1 where tenant_id=?",tenant);
                return task;
            });
            var error=assertThrows(ExecutionException.class,()->future.get(10,TimeUnit.SECONDS));
            assertInstanceOf(Ledger.Changed.class,error.getCause());
            assertEquals(0,db.queryForObject("select count(*) from payroll_runs",Integer.class));
        } finally { pool.shutdownNow(); }
    }
    @Test void receiptCleanupPreservesLocksAndSnapshotSurvivesKeyRotation() {
        prepare(1);
        assign(users,Mode.MONTHLY_FIXED,12000000);
        tx.executeWithoutResult(x->payroll.close(month,UUID.randomUUID()));
        assertEquals(2,tx.execute(x->store.expire(Instant.now().plusSeconds(1))).intValue());
        assertThrows(Ledger.Blocked.class,()->tx.execute(x->payroll.close(month,UUID.randomUUID())));
        var raw=new byte[32];
        var oldKey=Base64.getEncoder().encodeToString(raw);
        new java.security.SecureRandom().nextBytes(raw);
        var current=Base64.getEncoder().encodeToString(raw);
        var mapper=new ObjectMapper().findAndRegisterModules();
        var fresh=new PayrollStore(db,new Vault(mapper,current));
        assertThrows(IllegalStateException.class,()->fresh.history(tenant,actor.user(),from,to));
        var rotated=new PayrollStore(db,new Vault(mapper,current+","+oldKey));
        var restored=rotated.history(tenant,actor.user(),from,to);
        assertEquals(12000000,restored.get(0).saved().payslip().net().intValueExact());
    }
}
