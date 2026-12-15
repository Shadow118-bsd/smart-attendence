package com.smartattendance.modules.payroll;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.payroll.contracts.PayrollAccess;
import com.smartattendance.modules.payroll.internal.application.Commands;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PayrollContractTest {
    @Test void previewAndConfirmationDoNotRetainMutableInputs() {
        var employees=new ArrayList<>(List.of(UUID.randomUUID()));
        var run=new Commands.Run(null,null,null,"version",employees);
        employees.clear();
        assertEquals(1,run.employeeIds().size());
        assertThrows(UnsupportedOperationException.class,()->run.employeeIds().clear());
        var cycles=new ArrayList<com.smartattendance.modules.payroll.contracts.PayrollContextPort.Cycle>();
        var snapshot=new com.smartattendance.modules.payroll.contracts.PayrollContextPort.Snapshot(
                "v",java.time.ZoneOffset.UTC,true,cycles);
        assertThrows(UnsupportedOperationException.class,()->snapshot.cycles().clear());
    }
    @Test void legacyBodyAndSelection() throws Exception {
        var mapper = new ObjectMapper().findAndRegisterModules();
        String body = "{\"periodStart\":\"2026-12-01\",\"periodEnd\":\"2026-12-31\"}";
        var request = mapper.readValue(body, Commands.Run.class);
        request.validate(false);
        assertThrows(Exception.class, () -> mapper.readValue(body.replace("}",",\"tenantId\":123}"), Commands.Run.class));
        assertThrows(IllegalArgumentException.class, () -> Commands.key(null));
        assertThrows(IllegalArgumentException.class, () -> new Commands.Run(request.periodStart(),request.periodEnd(),
                null,null,List.of(UUID.randomUUID())).validate(false));
    }

    @Test void scopeAndDevice() {
        UUID branch = UUID.randomUUID(), device = UUID.randomUUID();
        var actor = new PayrollAccess.Actor(UUID.randomUUID(), UUID.randomUUID(), "MANAGER", Set.of(branch), device);
        actor.web(Set.of(branch),false);
        assertThrows(SecurityException.class, () -> actor.web(Set.of(branch, UUID.randomUUID()),false));
        assertThrows(SecurityException.class, () -> actor.web(Set.of(branch),true));
        assertThrows(SecurityException.class, () -> actor.mobile(UUID.randomUUID()));
        actor.mobile(device);
        assertThrows(SecurityException.class, () -> new PayrollAccess.Actor(actor.tenant(),actor.user(),
                "EMPLOYEE",Set.of(branch),device).web(Set.of(branch),false));
    }
}
