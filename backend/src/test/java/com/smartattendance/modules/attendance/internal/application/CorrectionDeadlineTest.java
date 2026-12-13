package com.smartattendance.modules.attendance.internal.application;

import com.smartattendance.modules.attendance.contracts.*;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.*;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import java.security.Principal;
import java.security.interfaces.ECPublicKey;
import java.time.*;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CorrectionDeadlineTest {
    @ParameterizedTest
    @ValueSource(longs={-1,0,1})
    void deadlineUsesFirstNoticeAndNotTheScheduledEnd(long offsetMillis) {
        var tenant=UUID.randomUUID();
        var user=UUID.randomUUID();
        var device=UUID.randomUUID();
        var shift=UUID.randomUUID();
        var photo=UUID.randomUUID();
        Principal actor=()->"fixture";
        var platform=mock(BiometricPlatformPort.class);
        var context=mock(AttendanceContextPort.class);
        var workflow=mock(AttendanceCorrectionWorkflow.class);
        var ledger=mock(CorrectionsLedger.class);
        var notice=Instant.parse("2026-12-08T08:00:00Z");
        var end=notice.minusSeconds(7200);
        var clock=Clock.fixed(notice.plus(Duration.ofHours(48)).plusMillis(offsetMillis),ZoneOffset.UTC);
        var service=new AttendanceCorrections(ledger,mock(AttendanceLedger.class),Optional.of(platform),
                Optional.of(context),Optional.of(workflow),clock);
        when(platform.authenticatedActor(actor)).thenReturn(Optional.of(new BiometricPlatformPort.Actor(tenant,user)));
        when(platform.activeDeviceKey(tenant,user,device)).thenReturn(Optional.of(mock(ECPublicKey.class)));
        when(context.assignedShift(tenant,user,shift)).thenReturn(Optional.of(new AttendanceContextPort.Shift(
                shift,UUID.randomUUID(),end.minusSeconds(3600),end,"NONE",null,null,false,false)));
        when(workflow.ownsPhoto(tenant,user,photo)).thenReturn(true);
        when(ledger.noticeTime(tenant,user,shift)).thenReturn(Optional.of(notice));
        var key=UUID.randomUUID();
        var regular=new Request(shift,null,null,end,"missing",Kind.OTHER,photo,List.of(),null);
        if (offsetMillis>0) {
            assertThatThrownBy(()->service.submit(actor,device,key,regular))
                    .isInstanceOf(AttendanceFailure.class).hasMessage("INVALID_REQUEST");
            verify(workflow,never()).enqueue(any());
            var late=new Request(shift,null,null,end,"missing",Kind.OTHER,photo,List.of(),"device lost");
            assertThat(service.submit(actor,device,key,late).status()).isEqualTo("PENDING");
        } else {
            assertThat(service.submit(actor,device,key,regular).status()).isEqualTo("PENDING");
        }
        verify(workflow).enqueue(any());
    }
}
