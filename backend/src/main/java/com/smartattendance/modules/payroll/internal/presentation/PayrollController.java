package com.smartattendance.modules.payroll.internal.presentation;

import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort.Entry;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort.Slip;
import com.smartattendance.modules.payroll.internal.application.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.shared.ApiEnvelope;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import static com.smartattendance.modules.payroll.internal.application.PayrollRunService.minutes;

@RestController
@Profile("!dev-stub")
@RequestMapping("/api/v1/payroll")
@PreAuthorize("isAuthenticated()")
public class PayrollController {
    private final Optional<PayrollRunService> service;
    public PayrollController(Optional<PayrollRunService> service) { this.service=service; }
    private PayrollRunService payroll() { return service.orElseThrow(IllegalStateException::new); }
    private <T> ApiEnvelope<T> ok(T data) { return ApiEnvelope.ok(data,"LIVE"); }
    private UUID device(String value) {
        if (value==null) throw new SecurityException();
        return Commands.key(value);
    }
    @PostMapping("/runs/preview")
    public ApiEnvelope<PayrollRunService.Preview> preview(@RequestBody Run r) { return ok(payroll().preview(r)); }

    @GetMapping("/runs")
    public ApiEnvelope<List<Ledger.RunHeader>> runs() { return ok(payroll().listRuns()); }

    @PostMapping("/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiEnvelope<PayrollRunService.Result> close(@RequestBody Run r,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        UUID id=Commands.key(key);
        return ok(payroll().close(r,id));
    }
    @PostMapping("/runs/{id}/pay")
    public ApiEnvelope<PayrollRunService.Result> markPaid(@PathVariable UUID id) {
        return ok(payroll().markPaid(id));
    }
    @PutMapping("/policies/{id}")
    public ApiEnvelope<PayrollRunService.Updated> policy(@PathVariable UUID id,@RequestBody Policy p,
                                 @RequestHeader(value="Idempotency-Key",required=false) String key) {
        UUID request=Commands.key(key);
        return ok(payroll().policy(id,p,request));
    }
    @GetMapping("/my-payslips")
    public ApiEnvelope<List<Slip>> slips(@RequestHeader(value="X-Device-Id",required=false) String id) {
        return ok(payroll().slips(device(id)));
    }
    record Item(String label,String amountLabel,String tone) {}
    record Detail(String periodLabel,String mode,String netAmountLabel,String summaryLine,List<Item> items) {}
    @GetMapping("/my-payslip-details")
    public ApiEnvelope<List<Detail>> details(@RequestHeader(value="X-Device-Id",required=false) String id) {
        return ok(payroll().mine(device(id)).stream().map(h->{
            var s=h.saved();
            var items=s.payslip().lines().stream().map(l->new Item(l.label(),
                (l.deduction()?"-":"+")+l.amount().toPlainString()+" đ",l.deduction()?"NEGATIVE":"POSITIVE")).toList();
            return new Detail(s.from()+" – "+s.to(),s.mode(),s.payslip().net().toPlainString()+" đ",
                    minutes(s.entries(),Entry::regularSeconds)+" phút thường, "+minutes(s.entries(),Entry::otSeconds)
                    +" phút OT, "+minutes(s.entries(),Entry::nightSeconds)+" phút đêm",items);
        }).toList());
    }
    record Summary(String periodLabel,String employmentType,long totalShifts,int regularMinutes,int otMinutes,
                   int nightMinutes,int lateMinutes,String status) {}
    @GetMapping("/my-timesheets")
    public ApiEnvelope<Summary> sheet(@RequestHeader(value="X-Device-Id",required=false) String id) {
        var s=payroll().sheet(device(id));
        var rows=s.entries();
        return ok(new Summary(s.periodLabel(),s.employmentType(),rows.stream().map(Entry::shift).distinct().count(),
            minutes(rows,Entry::regularSeconds),minutes(rows,Entry::otSeconds),minutes(rows,Entry::nightSeconds),
            rows.stream().mapToInt(Entry::lateMinutes).sum(),s.status()));
    }
    record Row(String dateAndShift,String timeBreakdown,String badgeLabel,String badgeTone,String hoursLabel) {}
    record Times(String periodLabel,String workDaysLabel,String totalHoursLabel,int warningCount,List<Row> entries,String status) {}
    private String hours(long seconds) { return String.format(Locale.ROOT,"%.2f h",seconds/3600.0); }

    @GetMapping("/my-timesheet-details")
    public ApiEnvelope<Times> times(@RequestHeader(value="X-Device-Id",required=false) String id) {
        var s=payroll().sheet(device(id));
        var rows=s.entries().stream().map(e->new Row(e.date()+" • "+e.kind(),
            e.start().atZone(s.zone()).toLocalTime()+" – "+e.end().atZone(s.zone()).toLocalTime(),
            s.status().equals("DRAFT")?"Tạm tính":"Đã chốt","NORMAL",hours(e.regularSeconds()+e.otSeconds()))).toList();
        return ok(new Times(s.periodLabel(),s.entries().stream().filter(e->e.regularSeconds()+e.otSeconds()>0)
            .map(Entry::date).distinct().count()+" ngày",hours(s.entries().stream().mapToLong(e->e.regularSeconds()+e.otSeconds()).sum()),
            s.warnings(),rows,s.status()));
    }
}
