package com.smartattendance.modules.identity_tenant.internal.domain;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class IdentityAccessPolicyTest {

    @Test
    void enforcesWebAdminRbacAndHrProvisioningLimits() {
        assertThat(IdentityAccessPolicy.isAllowedOnWebAdmin("OWNER")).isTrue();
        assertThat(IdentityAccessPolicy.isAllowedOnWebAdmin("MANAGER")).isTrue();
        assertThat(IdentityAccessPolicy.isAllowedOnWebAdmin("EMPLOYEE")).isFalse();

        assertThat(IdentityAccessPolicy.canProvisionTargetRole("OWNER", "ADMIN")).isTrue();
        assertThat(IdentityAccessPolicy.canProvisionTargetRole("HR", "EMPLOYEE")).isTrue();
        assertThat(IdentityAccessPolicy.canProvisionTargetRole("HR", "MANAGER")).isTrue();
        assertThat(IdentityAccessPolicy.canProvisionTargetRole("HR", "OWNER")).isFalse();
        assertThat(IdentityAccessPolicy.canProvisionTargetRole("HR", "ADMIN")).isFalse();
        assertThat(IdentityAccessPolicy.canProvisionTargetRole("MANAGER", "EMPLOYEE")).isFalse();
    }

    @Test
    void enforcesBranchAbacForManagers() {
        UUID branchA = UUID.randomUUID();
        UUID branchB = UUID.randomUUID();

        assertThat(IdentityAccessPolicy.canManagerAccessBranch("OWNER", branchA, branchB)).isTrue();
        assertThat(IdentityAccessPolicy.canManagerAccessBranch("HR", branchA, branchB)).isTrue();
        assertThat(IdentityAccessPolicy.canManagerAccessBranch("MANAGER", branchA, branchA)).isTrue();
        assertThat(IdentityAccessPolicy.canManagerAccessBranch("MANAGER", branchA, branchB)).isFalse();
    }

    @Test
    void parsesValidEcP256SpkiInBase64UrlAndStandardBase64() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
        kpg.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = kpg.generateKeyPair();
        byte[] encoded = kp.getPublic().getEncoded();

        String b64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(encoded);
        String b64Std = Base64.getEncoder().encodeToString(encoded);

        Optional<ECPublicKey> parsedUrl = IdentityAccessPolicy.parseEcP256PublicKey(b64Url);
        Optional<ECPublicKey> parsedStd = IdentityAccessPolicy.parseEcP256PublicKey(b64Std);

        assertThat(parsedUrl).isPresent();
        assertThat(parsedStd).isPresent();
        assertThat(parsedUrl.get().getEncoded()).isEqualTo(encoded);
        assertThat(IdentityAccessPolicy.parseEcP256PublicKey("not-a-valid-key")).isEmpty();
    }
}
