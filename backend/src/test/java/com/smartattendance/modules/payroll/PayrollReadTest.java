package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.smartattendance.modules.payroll.internal.infrastructure.Vault;
import com.fasterxml.jackson.databind.ObjectMapper;

class PayrollReadTest {
    @Test void rotatingKeysAlwaysWritesWithActiveKeyAndRejectsTampering() {
        var bytes=new byte[32];
        var first=Base64.getEncoder().encodeToString(bytes);
        bytes[0]=9;
        var second=Base64.getEncoder().encodeToString(bytes);
        var mapper=new ObjectMapper();
        var old=new Vault(mapper,first);
        var both=new Vault(mapper,second+","+first);
        var current=new Vault(mapper,second);
        assertEquals("old",both.open("ref",old.seal("ref","old"),String.class));
        var encrypted=both.seal("ref","new");
        assertEquals("new",current.open("ref",encrypted,String.class));
        assertThrows(IllegalStateException.class,()->old.open("ref",encrypted,String.class));
        encrypted[12]^=1;
        assertThrows(IllegalStateException.class,()->both.open("ref",encrypted,String.class));
    }
    @Test void ciphertextBoundToResourceAndExternalKey() {
        var mapper=new ObjectMapper();
        byte[] key=new byte[32];
        var vault=new Vault(mapper,Base64.getEncoder().encodeToString(key));
        var bytes=vault.seal("tenant/slip","12000000");
        assertEquals("12000000",vault.open("tenant/slip",bytes,String.class));
        assertThrows(IllegalStateException.class,()->vault.open("other/slip",bytes,String.class));
        key[0]=1;
        var other=new Vault(mapper,Base64.getEncoder().encodeToString(key));
        assertThrows(IllegalStateException.class,()->other.open("tenant/slip",bytes,String.class));
    }
}
