package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort.*;

class PayrollInputsTest {
    @Test void missingAndPendingNeverBecomePaidTime() {
        var now = Instant.EPOCH;
        UUID id = UUID.randomUUID();
        assertEquals("MISSING_MARK", new Session(id,id,id,now,null,"PENDING_CORRECTION",0,0,false,List.of()).issue());
        assertEquals("PENDING", new Session(id,id,id,now,now.plusSeconds(30),"CHECKED_OUT",1,0,true,List.of()).issue());
        assertNull(new Session(id,id,id,now,now.plusSeconds(30),"CHECKED_OUT",2,20,false,List.of()).issue());
    }
}
