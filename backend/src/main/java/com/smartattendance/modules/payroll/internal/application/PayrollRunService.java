package com.smartattendance.modules.payroll.internal.application;

import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.contracts.PayrollAccess.Actor;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.modules.payroll.internal.domain.Payslip;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort.*;
import com.smartattendance.modules.payroll.internal.application.Ledger.*;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.transaction.annotation.*;
import java.util.stream.Collectors;

@Transactional
public class PayrollRunService implements PayrollQueryPort {
    private final Ledger ledger;
    private final AttendancePayrollPort attendance;
    private final PayrollContextPort context;
    private final PayrollAccess access;
    private final Clock clock;

    public PayrollRunService(Ledger ledger,AttendancePayrollPort attendance,PayrollContextPort context,PayrollAccess access) {
        this(ledger,attendance,context,access,Clock.systemUTC());
    }
    public PayrollRunService(Ledger ledger,AttendancePayrollPort attendance,PayrollContextPort context,PayrollAccess access,Clock clock) {
        this(new Dependencies(ledger, attendance, context, access, clock));
    }

    private record Dependencies(Ledger ledger, AttendancePayrollPort attendance, PayrollContextPort context,
                                PayrollAccess access, Clock clock) {
        private Dependencies {
            Objects.requireNonNull(context, "context");
            Objects.requireNonNull(ledger, "ledger");
            Objects.requireNonNull(attendance, "attendance");
            Objects.requireNonNull(access, "access");
            Objects.requireNonNull(clock, "clock");
        }
    }

    private PayrollRunService(Dependencies dependencies) {
        this.clock = dependencies.clock();
        this.ledger = dependencies.ledger();
        this.attendance = dependencies.attendance();
        this.context = dependencies.context();
        this.access = dependencies.access();
    }
    public record Result(UUID payrollRunId,LocalDate periodStart,LocalDate periodEnd,long payslipCount,String status) {}
    public record Updated(UUID id,long version) {}
    public record Employee(UUID employeeId,LocalDate due,List<Calculation.Issue> issues) {
        public Employee { issues=List.copyOf(issues); }
    }
    public record Preview(String previewVersion,List<Employee> employees) {
        public Preview { employees=List.copyOf(employees); }
    }
    private record Batch(Preview preview,List<Saved> ready,Set<UUID> branches) {}
    private record Period(UUID user,LocalDate start,LocalDate end) {
        Period(Cycle c) { this(c.user(),c.from(),c.to()); }
    }

    private Actor web(UUID branch,boolean policy) {
        Actor actor=access.current(false);
        actor.web(branch==null?Set.of():Set.of(branch),policy);
        return actor;
    }
    private Set<UUID> scope(Actor actor,Policy p) {
        var branches=context.branchesForAssignments(actor.tenant(),Set.copyOf(p.employeeIds()),p.effectiveFrom(),p.effectiveTo());
        if (branches==null || branches.isEmpty()) throw new SecurityException();
        actor.web(branches,true);
        return branches;
    }
    public Updated policy(UUID id,Policy p,UUID key) {
        Actor actor=web(null,true);
        p.validate();
        var branches=new HashSet<>(scope(actor,p));
        var request=new Request(actor,"policy/"+id,Objects.requireNonNull(key),p);
        var replay=ledger.replay(request);
        if (replay!=null) return new Updated(id,replay.count());
        var old=ledger.existing(actor.tenant(),id);
        if (old!=null) branches.addAll(scope(actor,old));
        if ((old==null)!=(p.version()==0)) throw new Changed();
        var users=new TreeSet<>(p.employeeIds());
        if (old!=null) users.addAll(old.employeeIds());
        users.forEach(u->attendance.lock(actor.tenant(),u));
        for (var policy:old==null?List.of(p):List.of(old,p))
            if (!ledger.reserved(actor.tenant(),Set.copyOf(policy.employeeIds()),policy.effectiveFrom(),policy.effectiveTo())
                    .isEmpty()) throw new Changed();
        ledger.assign(actor.tenant(),id,p);
        context.audit(actor.tenant(),actor.user(),"PAYROLL_POLICY",id,clock.instant(),"SUCCESS","version="+(p.version()+1));
        ledger.remember(request,new Receipt(branches,id,p.version()+1));
        return new Updated(id,p.version()+1);
    }
    public Preview preview(Run run) {
        run.validate(true);
        return evaluate(web(run.branchId(),false),run,false).preview;
    }
    private Snapshot source(Actor actor,Run r,boolean lock) {
        var snapshot=context.load(actor,r.periodStart(),r.periodEnd(),r.branchId(),lock);
        if (snapshot==null || !snapshot.complete() || snapshot.revision()==null || snapshot.zone()==null
                || snapshot.cycles()==null) throw new IllegalStateException();
        return snapshot;
    }
    private Set<UUID> users(Snapshot snapshot) {
        return snapshot.cycles().stream().map(Cycle::user).collect(Collectors.toCollection(TreeSet::new));
    }
    private Batch evaluate(Actor actor,Run r,boolean lock) {
        Snapshot snapshot=source(actor,r,false);
        var users=users(snapshot);
        if (lock) {
            users.forEach(u->attendance.lock(actor.tenant(),u));
            var current=source(actor,r,true);
            if (!snapshot.equals(current)) throw new Changed();
            snapshot=current;
        }
        Set<UUID> branches=new TreeSet<>(),shifts=new TreeSet<>();
        LocalDate from=r.periodStart(),to=r.periodEnd();
        for (var c:snapshot.cycles()) {
            if (c.managingBranch()!=null) branches.add(c.managingBranch());
            for (var s:c.shifts()) { branches.add(s.branch()); shifts.add(s.id()); }
            if (c.from().isAfter(r.periodEnd()) || c.to().isBefore(r.periodStart()) || c.due()==null) throw new IllegalStateException();
            if (c.from().isBefore(from)) from=c.from();
            if (c.to().isAfter(to)) to=c.to();
        }
        actor.web(branches,false);
        var sessions=new TreeMap<>(attendance.sessions(actor.tenant(),shifts));
        var rates=ledger.rates(actor.tenant(),users,from,to);
        var history=ledger.history(actor.tenant(),null,from,to).stream().map(History::saved)
                .filter(h->users.contains(h.user())).toList();
        if (!ledger.reserved(actor.tenant(),users,from,to).equals(history.stream().map(Saved::id).collect(Collectors.toSet())))
            throw new Changed();
        // A shared policy can contain the entire roster. Hash its contents only once per revision.
        Map<UUID,String> policies=new TreeMap<>();
        Map<UUID,List<UUID>> assignments=new TreeMap<>();
        rates.forEach((user,values)->assignments.put(user,values.stream().map(rate->{
            policies.computeIfAbsent(rate.id(),id->ledger.fingerprint(rate));
            return rate.id();
        }).toList()));
        var version=ledger.fingerprint(List.of(actor.tenant(),actor.user(),snapshot,sessions,policies,assignments,
                history.stream().map(Saved::id).toList(),r.periodStart(),r.periodEnd(),Optional.ofNullable(r.branchId()).map(UUID::toString).orElse("")));
        List<Employee> employees=new ArrayList<>();
        List<Saved> ready=new ArrayList<>();
        var byUser=history.stream().collect(Collectors.groupingBy(Saved::user));
        var counts=snapshot.cycles().stream().collect(Collectors.groupingBy(Period::new,Collectors.counting()));
        Set<Period> flagged=new HashSet<>();
        for (var c:snapshot.cycles()) {
            var period=new Period(c);
            if (counts.get(period)>1) {
                if (flagged.add(period))
                    employees.add(new Employee(c.user(),c.due(),List.of(new Calculation.Issue(null,"DUPLICATE_CYCLE"))));
                continue;
            }
            boolean monthly="MONTHLY_FIXED".equals(c.employmentType());
            if (monthly ? c.from().getDayOfMonth()!=1 || !YearMonth.from(c.from()).atEndOfMonth().equals(c.to())
                    || !c.from().equals(r.periodStart()) || !c.to().equals(r.periodEnd())
                    : !"HOURLY_SHIFT".equals(c.employmentType()) || c.from().getDayOfWeek()!=DayOfWeek.MONDAY
                    || !c.to().equals(c.from().plusDays(6))) throw new Blocked();
            var previous=byUser.getOrDefault(c.user(),List.of()).stream().filter(h->
                    !h.from().isAfter(c.to()) && !h.to().isBefore(c.from())).toList();
            if (!previous.isEmpty()) {
                if (previous.size()!=1 || !previous.get(0).from().equals(c.from()) || !previous.get(0).to().equals(c.to()))
                    throw new Changed();
                continue;
            }
            var calc=new Calculation(snapshot.zone(),c,rates.getOrDefault(c.user(),List.of()));
            var saved=calc.calculate(sessions,version);
            employees.add(new Employee(c.user(),c.due(),calc.issues));
            if (saved!=null) ready.add(saved);
        }
        return new Batch(new Preview(version,employees),ready,branches);
    }
    public Result close(Run r,UUID key) {
        r.validate(false);
        var actor=web(r.branchId(),false);
        var request=new Request(actor,"run",Objects.requireNonNull(key),r);
        var receipt=ledger.replay(request);
        if (receipt==null) {
            var batch=evaluate(actor,r,true);
            if (r.previewVersion()!=null && !batch.preview.previewVersion.equals(r.previewVersion())) throw new Changed();
            var ids=batch.preview.employees.stream().map(Employee::employeeId).collect(Collectors.toSet());
            if (r.employeeIds()!=null) {
                if (!ids.containsAll(r.employeeIds())) throw new Changed();
                ids.retainAll(r.employeeIds());
            }
            if (ids.isEmpty() || batch.preview.employees.stream().anyMatch(e->ids.contains(e.employeeId)&&!e.issues.isEmpty()))
                throw new Blocked();
            var slips=batch.ready.stream().filter(s->ids.contains(s.user())).toList();
            var now=clock.instant();
            UUID id=TimeOrderedUuid.create(now);
            ledger.save(actor.tenant(),id,r,slips);
            context.audit(actor.tenant(),actor.user(),"PAYROLL_RUN",id,now,"SUCCESS","count="+slips.size());
            for (var slip:slips) context.enqueue(actor.tenant(),slip.user(),slip.id());
            receipt=new Receipt(batch.branches,id,slips.size());
            ledger.remember(request,receipt);
        }
        return new Result(receipt.id(),r.periodStart(),r.periodEnd(),receipt.count(),"LOCKED");
    }
    public List<Ledger.RunHeader> listRuns() {
        var actor=web(null,false);
        return ledger.runs(actor.tenant());
    }
    public Result markPaid(UUID runId) {
        var actor=web(null,true);
        if (!Set.of("OWNER","ACCOUNTANT").contains(actor.role())) throw new SecurityException();
        var updated=ledger.markPaid(actor.tenant(),Objects.requireNonNull(runId));
        context.audit(actor.tenant(),actor.user(),"PAYROLL_PAID",updated.id(),clock.instant(),"SUCCESS","status=PAID");
        return new Result(updated.id(),updated.periodStart(),updated.periodEnd(),updated.payslipCount(),updated.status());
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean locked(UUID tenant,UUID user,UUID shift) {
        attendance.lock(tenant,user);
        return ledger.locked(tenant,user,shift);
    }
    private Slip slip(History h) {
        var s=h.saved();
        var p=s.payslip();
        return new Slip(s.id(),s.from()+" – "+s.to(),s.mode(),s.base(),
            minutes(s.entries(),Entry::regularSeconds),minutes(s.entries(),Entry::otSeconds),minutes(s.entries(),Entry::nightSeconds),
            p.gross(),p.deductions(),p.net(),h.status());
    }
    public static int minutes(List<Entry> entries,java.util.function.ToLongFunction<Entry> fn) {
        return Math.toIntExact(entries.stream().mapToLong(fn).sum()/60);
    }
    public List<Report> report(LocalDate from,LocalDate to,UUID branch) {
        var actor=web(branch,false);
        return ledger.history(actor.tenant(),null,from,to).stream()
                .filter(h->branch==null || h.saved().branches().contains(branch))
                .filter(h->actor.branches().containsAll(h.saved().branches()))
                .map(h->{
                    var s=h.saved();
                    var rows=s.entries().stream().filter(e->!e.date().isBefore(from) && !e.date().isAfter(to))
                            .filter(e->branch==null || branch.equals(e.branch())).toList();
                    boolean full=!s.from().isBefore(from) && !s.to().isAfter(to) && rows.size()==s.entries().size();
                    return new Report(s.user(),s.managingBranch(),s.id(),full?slip(h):null,rows);
                }).filter(row->!row.entries().isEmpty()).toList();
    }
    public List<History> mine(UUID device) {
        var actor=access.current(true);
        actor.mobile(device);
        return ledger.history(actor.tenant(),actor.user(),LocalDate.MIN,LocalDate.MAX);
    }
    public List<Slip> slips(UUID device) { return mine(device).stream().map(this::slip).toList(); }
    public record Sheet(String periodLabel,String employmentType,List<Entry> entries,String status,int warnings,ZoneId zone) {
        public Sheet { entries=List.copyOf(entries); }
    }
    public Sheet sheet(UUID device) {
        var actor=access.current(true);
        actor.mobile(device);
        var now=clock.instant();
        var source=context.personal(actor,now);
        if (source==null || !source.complete()) throw new IllegalStateException();
        var month=YearMonth.from(now.atZone(source.zone()));
        var from=month.atDay(1);
        var to=month.atEndOfMonth();
        var entries=new ArrayList<Entry>();
        var history=ledger.history(actor.tenant(),actor.user(),from,to);
        history.forEach(h->entries.addAll(h.saved().entries()));
        var ids=new HashSet<UUID>();
        for (var c:source.cycles()) {
            if (!actor.user().equals(c.user())) throw new SecurityException();
            c.shifts().forEach(s->ids.add(s.id()));
        }
        var sessions=attendance.sessions(actor.tenant(),ids);
        var rates=ledger.rates(actor.tenant(),Set.of(actor.user()),from.minusDays(6),to.plusDays(6));
        int warnings=0;
        boolean draft=history.isEmpty();
        for (var c:source.cycles()) {
            if (history.stream().anyMatch(h->h.saved().from().equals(c.from()) && h.saved().to().equals(c.to()))) continue;
            draft=true;
            var calc=new Calculation(source.zone(),c,rates.getOrDefault(actor.user(),List.of()));
            calc.calculate(sessions,source.revision());
            entries.addAll(calc.provisional());
            warnings+=calc.issues.size();
        }
        String mode=source.cycles().isEmpty() ? history.isEmpty()?"":history.get(0).saved().mode()
                : source.cycles().get(0).employmentType();
        entries.removeIf(e->!YearMonth.from(e.date()).equals(month));
        entries.sort(Comparator.comparing(Entry::start));
        return new Sheet(month.toString(),mode,entries,draft?"DRAFT":"LOCKED",warnings,source.zone());
    }
}
