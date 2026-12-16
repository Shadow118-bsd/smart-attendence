package com.smartattendance.modules.payroll.internal.infrastructure;

import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.contracts.PayrollAccess.Actor;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.modules.payroll.internal.domain.Payslip;
import com.smartattendance.modules.payroll.internal.application.Ledger;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.security.MessageDigest;

public final class PayrollStore implements Ledger {
    private final JdbcOperations db;
    private final Vault vault;
    public PayrollStore(JdbcOperations db,Vault vault) {
        this.db = Objects.requireNonNull(db, "db");
        this.vault = Objects.requireNonNull(vault, "vault");
    }

    public String fingerprint(Object value) { return HexFormat.of().formatHex(vault.digest(value)); }
    private String ref(Request r) {
        return r.actor().tenant()+"/"+r.actor().user()+"/"+r.operation()+"/"+r.key();
    }
    public Receipt replay(Request r) {
        db.query("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",rs -> null,ref(r));
        return db.query("""
            SELECT fingerprint,sealed FROM payroll_receipts WHERE tenant_id=? AND actor_id=? AND operation=? AND request_key=?
            """,(rs,i)->{
                if (!MessageDigest.isEqual(vault.digest(r.body()),rs.getBytes(1))) throw new Changed();
                var receipt=vault.open(ref(r),rs.getBytes(2),Receipt.class);
                r.actor().web(receipt.branches(),r.operation().startsWith("policy/"));
                return receipt;
            },r.actor().tenant(),r.actor().user(),r.operation(),r.key()).stream().findFirst().orElse(null);
    }
    public void remember(Request r,Receipt result) {
        db.update("""
            INSERT INTO payroll_receipts(tenant_id,actor_id,operation,request_key,fingerprint,sealed) VALUES (?,?,?,?,?,?)
            """,r.actor().tenant(),r.actor().user(),r.operation(),r.key(),vault.digest(r.body()),vault.seal(ref(r),result));
    }
    /** Cutoff supplied by the platform after the agreed retry horizon. */
    public int expire(Instant cutoff) {
        return db.update("""
            DELETE FROM payroll_receipts WHERE ctid IN
            (SELECT ctid FROM payroll_receipts WHERE created_at<? ORDER BY created_at LIMIT 500 FOR UPDATE SKIP LOCKED)
            """,java.sql.Timestamp.from(cutoff));
    }
    public Policy existing(UUID tenant,UUID id) {
        return db.query("SELECT sealed FROM pay_policies WHERE tenant_id=? AND id=? FOR UPDATE",
            (rs,i)->vault.open(tenant+"/policy/"+id,rs.getBytes(1),Policy.class),tenant,id).stream().findFirst().orElse(null);
    }
    public void assign(UUID tenant,UUID id,Policy p) {
        byte[] sealed=vault.seal(tenant+"/policy/"+id,p);
        if (p.version()==0) {
            db.update("""
                INSERT INTO pay_policies(id,tenant_id,name,employment_type,base_rate,rounding_rule,version,sealed)
                VALUES (?,?,'Encrypted',?,0,?,1,?)
                """,id,tenant,p.employmentType().name(),p.roundingRule().name(),sealed);
        } else {
            if (db.update("""
                UPDATE pay_policies SET sealed=?,version=version+1,employment_type=?,rounding_rule=?
                WHERE tenant_id=? AND id=? AND version=?
                """,sealed,p.employmentType().name(),p.roundingRule().name(),tenant,id,p.version())!=1) throw new Changed();
            db.update("DELETE FROM payroll_assignments WHERE tenant_id=? AND policy_id=?",tenant,id);
        }
        var sql=new NamedParameterJdbcTemplate(db);
        var params=Map.of("t",tenant,"ids",p.employeeIds(),"policy",id,"from",p.effectiveFrom(),"to",p.effectiveTo());
        if (Boolean.TRUE.equals(sql.queryForObject("""
            SELECT EXISTS(SELECT FROM payroll_assignments WHERE tenant_id=:t AND user_id IN (:ids)
                AND valid_from<=:to AND valid_to>=:from)
            """,params,Boolean.class))) throw new Changed();
        sql.update("""
            INSERT INTO payroll_assignments(tenant_id,user_id,policy_id,valid_from,valid_to)
            SELECT :t,uid,:policy,:from,:to FROM unnest(ARRAY[:ids]::uuid[]) AS uid
            """,params);
    }
    public Map<UUID,List<Rate>> rates(UUID tenant,Set<UUID> users,LocalDate from,LocalDate to) {
        Map<UUID,List<Rate>> result=new TreeMap<>();
        if (users.isEmpty()) return result;
        new NamedParameterJdbcTemplate(db).query("""
            SELECT array_agg(a.user_id),p.id,p.version,p.sealed FROM payroll_assignments a JOIN pay_policies p
            ON p.tenant_id=a.tenant_id AND p.id=a.policy_id
            WHERE a.tenant_id=:t AND a.user_id IN (:users) AND a.valid_from<=:end AND a.valid_to>=:start
            GROUP BY p.id ORDER BY min(a.valid_from),p.id
            """,Map.of("t",tenant,"users",users,"start",from,"end",to),rs->{
                UUID id=rs.getObject(2,UUID.class);
                var policy=vault.open(tenant+"/policy/"+id,rs.getBytes(4),Policy.class);
                var rate=new Rate(id,rs.getLong(3),policy);
                var assigned=Set.copyOf(policy.employeeIds());
                for (UUID user:(UUID[])rs.getArray(1).getArray()) {
                    if (!assigned.contains(user)) throw new IllegalStateException();
                    result.computeIfAbsent(user,k->new ArrayList<>()).add(rate);
                }
            });
        return result;
    }
    public List<History> history(UUID tenant,UUID user,LocalDate from,LocalDate to) {
        String filter=user==null?"":" AND p.user_id=?";
        Object[] args=user==null?new Object[]{tenant,to,from}:new Object[]{tenant,to,from,user};
        return db.query("""
            SELECT p.id,p.user_id,p.sealed,r.status FROM payslips p JOIN payroll_runs r
            ON r.tenant_id=p.tenant_id AND r.id=p.payroll_run_id
            WHERE p.tenant_id=? AND p.period_start<=? AND p.period_end>=? AND r.status IN ('LOCKED','PAID')
            """+filter+" ORDER BY p.period_end DESC,p.id",(rs,i)->{
                var saved=vault.open(tenant+"/slip/"+rs.getObject(2)+"/"+rs.getObject(1),rs.getBytes(3),Saved.class);
                return new History(saved,rs.getString(4));
            },args);
    }
    public Set<UUID> reserved(UUID tenant,Set<UUID> users,LocalDate from,LocalDate to) {
        if (users.isEmpty()) return Set.of();
        return new HashSet<>(new NamedParameterJdbcTemplate(db).queryForList("""
            SELECT DISTINCT slip_id FROM payroll_locked_days WHERE tenant_id=:t AND user_id IN (:users)
            AND work_date BETWEEN :start AND :end
            UNION
            SELECT p.id FROM payslips p JOIN payroll_runs r ON r.tenant_id=p.tenant_id AND r.id=p.payroll_run_id
            WHERE p.tenant_id=:t AND p.user_id IN (:users) AND p.sealed IS NULL AND r.status IN ('LOCKED','PAID')
            AND r.period_start<=:end AND r.period_end>=:start
            """,Map.of("t",tenant,"users",users,"start",from,"end",to),UUID.class));
    }
    public boolean locked(UUID tenant,UUID user,UUID shift) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM timesheets WHERE tenant_id=? AND user_id=? AND shift_id=?)
            """,Boolean.class,tenant,user,shift));
    }
    @Override
    public List<RunHeader> runs(UUID tenant) {
        return db.query("""
            SELECT r.id,r.period_start,r.period_end,r.status,
                   (SELECT count(*) FROM payslips p WHERE p.tenant_id=r.tenant_id AND p.payroll_run_id=r.id) AS slip_count,
                   r.version,r.created_at
            FROM payroll_runs r
            WHERE r.tenant_id=?
            ORDER BY r.period_end DESC, r.created_at DESC
            """,(rs,i)->new RunHeader(
                rs.getObject(1,UUID.class),
                rs.getObject(2,LocalDate.class),
                rs.getObject(3,LocalDate.class),
                rs.getString(4),
                rs.getLong(5),
                rs.getLong(6),
                rs.getTimestamp(7).toInstant()
            ),tenant);
    }
    @Override
    public RunHeader markPaid(UUID tenant,UUID runId) {
        int updated = db.update("""
            UPDATE payroll_runs SET status='PAID', version=version+1
            WHERE tenant_id=? AND id=? AND status='LOCKED'
            """,tenant,runId);
        if (updated != 1) throw new Blocked();
        return db.query("""
            SELECT r.id,r.period_start,r.period_end,r.status,
                   (SELECT count(*) FROM payslips p WHERE p.tenant_id=r.tenant_id AND p.payroll_run_id=r.id) AS slip_count,
                   r.version,r.created_at
            FROM payroll_runs r
            WHERE r.tenant_id=? AND r.id=?
            """,(rs,i)->new RunHeader(
                rs.getObject(1,UUID.class),
                rs.getObject(2,LocalDate.class),
                rs.getObject(3,LocalDate.class),
                rs.getString(4),
                rs.getLong(5),
                rs.getLong(6),
                rs.getTimestamp(7).toInstant()
            ),tenant,runId).stream().findFirst().orElseThrow(Blocked::new);
    }
    public void save(UUID tenant,UUID run,Run period,List<Saved> slips) {
        db.update("""
            INSERT INTO payroll_runs(id,tenant_id,period_start,period_end,status) VALUES (?,?,?,?,'LOCKED')
            """,run,tenant,period.periodStart(),period.periodEnd());
        for (int i=0;i<slips.size();i+=100) {
            writeBatch(tenant,run,slips.subList(i,Math.min(i+100,slips.size())));
        }
    }
    private void writeBatch(UUID tenant,UUID run,List<Saved> slips) {
        List<Object[]> headers=new ArrayList<>(), days=new ArrayList<>(), rows=new ArrayList<>(), lines=new ArrayList<>();
        for (var s:slips) {
            String ref=tenant+"/slip/"+s.user()+"/"+s.id();
            headers.add(new Object[]{s.id(),tenant,run,s.user(),s.from(),s.to(),vault.seal(ref,s)});
            days.add(new Object[]{tenant,s.user(),s.from(),s.id(),s.to(),s.from()});
            for (var entry:s.entries()) {
                UUID id=TimeOrderedUuid.create(Instant.now());
                rows.add(new Object[]{id,tenant,s.user(),s.id(),entry.branch(),entry.shift(),entry.date(),vault.seal(ref+"/"+id,entry)});
            }
            for (var line:s.payslip().lines()) {
                UUID id=TimeOrderedUuid.create(Instant.now());
                lines.add(new Object[]{id,tenant,s.user(),s.id(),vault.seal(ref+"/"+id,line)});
            }
        }
        db.batchUpdate("""
            INSERT INTO payslips(id,tenant_id,payroll_run_id,user_id,period_start,period_end,sealed)
            VALUES (?,?,?,?,?,?,?)
            """,headers);
        db.batchUpdate("""
            INSERT INTO payroll_locked_days SELECT ?,?,?::date+n,? FROM generate_series(0,?::date-?::date) AS n
            """,days);
        db.batchUpdate("""
            INSERT INTO timesheets(id,tenant_id,user_id,slip_id,branch_id,shift_id,work_date,sealed)
            VALUES (?,?,?,?,?,?,?,?)
            """,rows);
        db.batchUpdate("INSERT INTO payroll_lines(id,tenant_id,user_id,slip_id,sealed) VALUES (?,?,?,?,?)",lines);
    }
}
