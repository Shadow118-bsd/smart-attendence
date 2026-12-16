package com.smartattendance.modules.payroll.internal.application;

import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.contracts.PayrollAccess.Actor;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.modules.payroll.internal.domain.Payslip;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort.Session;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort.Entry;
import com.smartattendance.modules.payroll.internal.application.Ledger.*;
import com.smartattendance.modules.payroll.internal.domain.*;
import com.smartattendance.modules.payroll.internal.domain.WorkIntervals.Span;
import com.smartattendance.shared.TimeOrderedUuid;
import static com.smartattendance.modules.payroll.internal.domain.WorkIntervals.*;

final class Calculation {
    record Issue(UUID shiftId,String reason) {}
    private final ZoneId zone;
    private final Cycle cycle;
    private final Span period;
    private final List<Rate> rates;
    private final List<Entry> entries=new ArrayList<>();
    private final List<Span> scheduled=new ArrayList<>(), worked=new ArrayList<>();
    private final List<Payslip.Line> lines=new ArrayList<>();
    private final Map<String,BigDecimal> totals=new LinkedHashMap<>();
    private final Map<Bucket,Long> paidMillis=new LinkedHashMap<>();
    // The query contract exposes whole seconds. Carry fractions separately for each total.
    private final Seconds regularSeconds=new Seconds(), overtimeSeconds=new Seconds(), nightSeconds=new Seconds();
    private static final class Seconds {
        private long remainder;
        long take(long millis) {
            long sum=millis+remainder;
            remainder=sum%1000;
            return sum/1000;
        }
    }
    private final Map<UUID,Long> wholeGroup=new HashMap<>(), beforePeriod=new HashMap<>();
    final List<Issue> issues=new ArrayList<>();
    List<Entry> provisional() { return List.copyOf(entries); }
    private record Bucket(Rate rate,UUID group,long standard) {}

    Calculation(ZoneId zone,Cycle cycle,List<Rate> rates) {
        this.zone=zone;
        this.cycle=cycle;
        this.rates=rates;
        period=new Span(cycle.from().atStartOfDay(zone).toInstant(),cycle.to().plusDays(1).atStartOfDay(zone).toInstant());
    }
    private void block(UUID id,String reason) { issues.add(new Issue(id,reason)); }
    Saved calculate(Map<UUID,Session> sessions,String revision) {
        cycle.blockers().forEach(reason->block(null,reason));
        if (cycle.managingBranch()==null) block(null,"MISSING_BRANCH");
        if (cycle.adjustments()==null) block(null,"UNCONFIRMED_AMOUNTS");
        if (cycle.shifts().isEmpty()) block(null,"NO_STANDARD");
        for (Shift s:cycle.shifts()) {
            s.blockers().forEach(reason->block(s.id(),reason));
            evaluate(s,sessions.get(s.id()));
        }
        if (paidMillis.isEmpty()) block(null,"NO_WORK_IN_PERIOD");
        if (!issues.isEmpty()) return null;
        for (var item:paidMillis.entrySet()) {
            var b=item.getKey();
            var p=b.rate.policy();
            long paid=item.getValue();
            BigDecimal amount;
            if (p.employmentType()==Mode.MONTHLY_FIXED) amount=MonthlyFixedPay.amount(p.baseRate(),paid,b.standard);
            else amount=groupAmount(b,paid);
            totals.merge("Lương cơ bản/"+b.rate.id()+"@"+b.rate.version(),amount,BigDecimal::add);
        }
        totals.forEach((key,value)->lines.add(new Payslip.Line(key.split("/")[0],key,value,false)));
        Set<Adjustment> seen=new HashSet<>();
        for (Adjustment a:cycle.adjustments()) {
            if (a.source()==null || a.source().isBlank() || a.amount()==null || a.amount().signum()<0
                    || a.label()==null || a.label().isBlank()) {
                block(null,"UNCONFIRMED_AMOUNTS");
                return null;
            }
            if (!seen.add(new Adjustment(a.source(),a.label(),a.amount().stripTrailingZeros(),a.deduction()))) {
                block(null,"DUPLICATE_ADJUSTMENT");
                return null;
            }
            lines.add(new Payslip.Line(a.label(),a.source(),a.amount(),a.deduction()));
        }
        return new Saved(TimeOrderedUuid.create(Instant.now()),cycle.user(),cycle.managingBranch(),cycle.from(),
            cycle.to(),cycle.employmentType(),paidMillis.keySet().iterator().next().rate.policy().baseRate(),
            entries,new Payslip(lines),revision);
    }
    // Allocate the whole shift once. Cumulative rounding also conserves one flat fee across week boundaries.
    private BigDecimal groupAmount(Bucket b,long paid) {
        if (paid==0) return BigDecimal.ZERO;
        var p=b.rate.policy();
        long total=wholeGroup.get(b.group);
        long before=beforePeriod.getOrDefault(b.group,0L);
        var amount=p.roundingRule()==Rule.PER_SHIFT_FLAT ? HourlyShiftPay.flat(p.baseRate(),total,b.standard)
                : HourlyShiftPay.hourlyMillis(p.baseRate(),total,p.roundingRule()==Rule.ROUND_15_MIN);
        if (paid==total) return amount;
        return Payslip.round(MonthlyFixedPay.amount(amount,before+paid,total))
                .subtract(Payslip.round(MonthlyFixedPay.amount(amount,before,total)));
    }
    private List<Span> windows(Shift s,Kind kind) {
        return union(s.windows().stream().filter(w->w.kind()==kind).map(w->new Span(w.start(),w.end())).toList());
    }
    private void evaluate(Shift s,Session session) {
        var planned=new Span(s.start(),s.end());
        if (scheduled.stream().anyMatch(planned::overlaps)) block(s.id(),"OVERLAP");
        scheduled.add(planned);
        if (session!=null && (!session.user().equals(cycle.user()) || !session.branch().equals(s.branch())))
            throw new SecurityException();
        if (session==null && !s.excused()) { block(s.id(),"MISSING_MARK"); return; }
        if (session!=null && session.issue()!=null) { block(s.id(),session.issue()); return; }
        if (session!=null && s.excused()) { block(s.id(),"CONFLICTING_ATTENDANCE"); return; }
        List<Span> excluded=new ArrayList<>(windows(s,Kind.UNPAID));
        var overtime=windows(s,Kind.OT);
        List<Span> actual=new ArrayList<>();
        if (session!=null) {
            var presence=new Span(session.start(),session.end());
            for (var i:session.intervals())
                if (s.unpaidBreaks() || "VERIFIED_EXCLUSION".equals(i.kind())) excluded.add(new Span(i.start(),i.end()));
            actual.addAll(subtract(presence,excluded));
            if (actual.stream().anyMatch(a->worked.stream().anyMatch(a::overlaps))) block(s.id(),"OVERLAP");
            worked.addAll(actual);
        }
        for (var ot:overtime) if (!subtract(ot,actual).isEmpty()) block(s.id(),"UNVERIFIED_OT");
        var regular=new ArrayList<Span>();
        for (var a:actual) for (var r:subtract(a,overtime)) {
            // FR-004: pre-shift presence only earns pay through a verified OT window.
            if (!r.end().isAfter(planned.start())) continue;
            if (r.start().isBefore(planned.start())) r = new Span(planned.start(), r.end());
            if (!s.flexible() && !r.equals(r.intersect(planned)))
                block(s.id(),"VERIFY_EXTRA_TIME");
            regular.add(r);
        }
        List<Span> credited=new ArrayList<>(windows(s,Kind.CREDIT));
        credited.addAll(windows(s,Kind.PAID_LEAVE));
        var occupied=new ArrayList<>(actual);
        occupied.addAll(excluded);
        var leave=union(credited).stream().map(planned::intersect).filter(Objects::nonNull)
                .flatMap(a->subtract(a,occupied).stream()).toList();
        if (leave.stream().anyMatch(l->worked.stream().anyMatch(l::overlaps))) block(s.id(),"OVERLAP");
        worked.addAll(leave);
        long paid=regular.stream().mapToLong(Span::millis).sum()+leave.stream().mapToLong(Span::millis).sum();
        wholeGroup.merge(s.group(),paid,Long::sum);
        for (var spans:List.of(regular,leave)) for (var span:spans) {
            if (span.start().isBefore(period.start())) beforePeriod.merge(s.group(),
                    Math.min(span.millis(),Duration.between(span.start(),period.start()).toMillis()),Long::sum);
        }
        long plannedMillis=Math.multiplyExact(s.segmentSeconds(),1000);
        if (plannedMillis<=0 || paid<plannedMillis && !s.confirmedShortfall() && !s.excused())
            block(s.id(),"VERIFY_SHORTFALL");
        if (s.flexible() && paid>plannedMillis) block(s.id(),"VERIFY_EXTRA_TIME");
        int before=entries.size();
        int late=session==null?0:session.lateMinutes();
        for (var list:List.of(regular,leave,overtime)) {
            for (Span span:list) {
                Span part=span.intersect(period);
                if (part==null) continue;
                for (var cut:split(part,zone)) {
                    add(s,cut,list==overtime,list==leave,late);
                    late=0;
                }
            }
        }
        if (entries.size()==before && planned.overlaps(period)) add(s,planned.intersect(period),false,true,late,true);
    }
    private void add(Shift s,Span cut,boolean ot,boolean leave,int late) { add(s,cut,ot,leave,late,false); }
    private void add(Shift s,Span cut,boolean ot,boolean leave,int late,boolean absent) {
        var date=cut.start().atZone(zone).toLocalDate();
        var found=rates.stream().filter(r->!date.isBefore(r.policy().effectiveFrom()) &&
            !date.isAfter(r.policy().effectiveTo())).toList();
        if (found.size()!=1 || !found.get(0).policy().employmentType().name().equals(cycle.employmentType())) {
            block(s.id(),"POLICY_MISMATCH"); return;
        }
        var rate=found.get(0);
        var p=rate.policy();
        boolean monthly=p.employmentType()==Mode.MONTHLY_FIXED;
        long standard=monthly?s.monthSeconds():p.roundingRule()==Rule.PER_SHIFT_FLAT?s.groupSeconds():3600;
        if (standard<=0 || !monthly && s.group()==null) { block(s.id(),"NO_STANDARD"); return; }
        long n=absent?0:cut.millis();
        boolean night=!leave && cut.night(zone);
        paidMillis.merge(new Bucket(rate,monthly?null:s.group(),Math.multiplyExact(standard,1000)),ot?0L:n,Long::sum);
        entries.add(new Entry(date,s.id(),s.branch(),cut.start(),cut.end(),ot?0:regularSeconds.take(n),
                ot?overtimeSeconds.take(n):0,night?nightSeconds.take(n):0,late,
                rate.id(),rate.version(),absent?"ABSENT":ot?"OT":leave?"CREDIT":"WORK"));
        if (!ot && !night) return;
        var days=s.days().stream().filter(d->d.date().equals(date)).toList();
        if (days.size()!=1 || s.premiumHourlyRate()==null || s.premiumHourlyRate().signum()<=0) {
            block(s.id(),"MISSING_PREMIUM_BASIS"); return;
        }
        var day=days.get(0);
        var type=Arrays.stream(PremiumPay.Day.values()).filter(d->d.name().equals(day.dayType())).findFirst();
        if (type.isEmpty()) { block(s.id(),"MISSING_DAY_TYPE"); return; }
        int min=PremiumPay.percent(type.get(),ot,night,day.previousDaytimeOvertime());
        int percent=Math.max(min,ot?(night?day.nightOvertimePercent():day.overtimePercent()):day.nightPercent());
        totals.merge((ot?"Tăng ca ":"Phụ cấp đêm ")+percent+"%/"+rate.id()+"@"+rate.version(),
                PremiumPay.amountMillis(s.premiumHourlyRate(),n,percent),BigDecimal::add);
    }
}
