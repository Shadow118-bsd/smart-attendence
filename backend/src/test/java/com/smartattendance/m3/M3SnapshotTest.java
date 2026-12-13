package com.smartattendance.m3;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort.Branch;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort.Review;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort;
import com.smartattendance.modules.attendance.internal.application.AttendanceLedger;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.Request;
import com.smartattendance.modules.attendance.internal.infrastructure.JdbcPayrollAttendance;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.contracts.PayrollAccess;
import com.smartattendance.modules.payroll.internal.application.Ledger;
import com.smartattendance.modules.payroll.internal.infrastructure.Vault;
import com.smartattendance.modules.payroll.internal.application.Commands;
import com.smartattendance.modules.payroll.internal.application.PayrollRunService;
import com.smartattendance.modules.payroll.internal.infrastructure.PayrollStore;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.AuditEntry;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import com.smartattendance.modules.biometrics.internal.application.BiometricLedger;
import com.smartattendance.modules.biometrics.internal.application.FaceEncryption.Encrypted;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class M3SnapshotTest {
    @Test void missingRequiredPortsAreRejectedAtConstruction() {
        var vault=mock(Vault.class);
        var ledger=mock(Ledger.class);
        var attendance=mock(AttendancePayrollPort.class);
        var access=mock(PayrollAccess.class);
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new JdbcPayrollAttendance(null)),
                () -> assertThrows(NullPointerException.class, () -> new PayrollStore(null, vault)),
                () -> assertThrows(NullPointerException.class, () -> new PayrollRunService(ledger, attendance, null, access)));
    }

    @Test void evidenceAndEmployeeSelectionsStayIndependentOfTheirInput() {
        UUID main=UUID.randomUUID(), other=UUID.randomUUID();
        var ids=new ArrayList<>(List.of(main,other));
        var run=new Commands.Run(null,null,null,null,ids);
        var policy=new Commands.Policy(null,null,null,null,null,null,ids,null);
        ids.add(other);
        var request=new Request(null,null,null,null,null,null,main,ids,null);
        ids.clear();
        assertEquals(List.of(other),request.additionalEvidenceIds());
        assertThrows(UnsupportedOperationException.class,()->request.additionalEvidenceIds().clear());
        for (var selection:List.of(run.employeeIds(),policy.employeeIds())) {
            assertEquals(List.of(main,other),selection);
            assertThrows(UnsupportedOperationException.class,selection::clear);
        }
        assertNull(new Commands.Run(null,null,null,null,null).employeeIds());
        assertNull(new Commands.Policy(null,null,null,null,null,null,null,null).employeeIds());
    }

    @Test void payrollPreservesUnconfirmedAndConfirmedInputs() {
        assertNull(new Snapshot(null,null,false,null).cycles());
        assertNull(new Cycle(null,null,null,null,null,null,List.of(),null,List.of()).adjustments());
        var changes=new ArrayList<Adjustment>();
        var cycle=new Cycle(null,null,null,null,null,null,List.of(),changes,List.of());
        var cycles=new ArrayList<>(List.of(cycle));
        var snapshot=new Snapshot(null,null,true,cycles);
        cycles.clear();
        changes.add(new Adjustment("test","test",java.math.BigDecimal.ONE,false));
        assertEquals(List.of(cycle),snapshot.cycles());
        assertEquals(List.of(),cycle.adjustments());
        assertThrows(UnsupportedOperationException.class,()->snapshot.cycles().clear());
        assertThrows(UnsupportedOperationException.class,()->cycle.adjustments().add(changes.get(0)));
    }

    @Test void malformedVectorsRemainAvailableForDomainValidation() {
        assertNull(new FaceEvidence(null,null,null,null,null,null,null).embedding());
        var vector=Arrays.asList(1f,null);
        var face=new FaceEvidence(null,null,null,vector,null,null,null);
        vector.set(1,0f);
        assertNull(face.embedding().get(1));
        assertThrows(UnsupportedOperationException.class,()->face.embedding().set(1,0f));
    }

    @Test void ciphertextAndReceiptDigestsDoNotAliasMutableBuffers() {
        var bytes=new byte[]{1,2};
        var sealed=new Encrypted("fixture",bytes);
        var profile=new BiometricLedger.Profile(null,"fixture",Instant.EPOCH,1,true,"k",bytes);
        var proof=new BiometricLedger.Receipt("ENROLL",null,null,null,bytes,null,"fixture",Instant.EPOCH);
        var receipt=new AttendanceLedger.Receipt(null,null,bytes,null);
        bytes[0]=3;
        for (var getter:List.<java.util.function.Supplier<byte[]>>of(sealed::bytes,profile::ciphertext,
                proof::proofDigest,receipt::fingerprint)) {
            getter.get()[1]=4;
            assertArrayEquals(new byte[]{1,2},getter.get());
        }
        assertNull(new AttendanceLedger.Receipt(null,null,null,null).fingerprint());
    }

    @Test void faceAndAuditCannotChangeAfterCapture() {
        var vector=new ArrayList<>(List.of(1f,0f));
        var face=new FaceEvidence(UUID.randomUUID(),Instant.EPOCH,"fixture",vector,true,0,"signature");
        var context=new HashMap<>(Map.of("test","value"));
        var audit=new AuditEntry(null,"action",null,Instant.EPOCH,"success",context);
        vector.clear();
        context.clear();
        assertEquals(List.of(1f,0f),face.embedding());
        assertEquals("value",audit.context().get("test"));
        assertThrows(UnsupportedOperationException.class,()->face.embedding().clear());
        assertThrows(UnsupportedOperationException.class,()->audit.context().clear());
    }

    @Test void branchAndEvidenceListsAreSnapshots() {
        var wifi=new HashSet<>(Set.of("aa:bb:cc:dd:ee:ff"));
        var branch=new Branch(0,0,100,wifi);
        var ids=new ArrayList<>(List.of(UUID.randomUUID()));
        var review=new Review(null,null,"PENDING",0,false,null,null,null,null,"test",null,ids,null,Instant.EPOCH,null);
        wifi.clear();
        ids.clear();
        assertEquals(1,branch.activeBssids().size());
        assertEquals(1,review.evidenceIds().size());
        assertThrows(UnsupportedOperationException.class,()->branch.activeBssids().clear());
        assertThrows(UnsupportedOperationException.class,()->review.evidenceIds().clear());
    }
}
