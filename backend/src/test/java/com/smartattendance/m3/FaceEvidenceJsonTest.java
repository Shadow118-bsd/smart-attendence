package com.smartattendance.m3;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

import static org.assertj.core.api.Assertions.*;

@JsonTest
class FaceEvidenceJsonTest {
    @Autowired ObjectMapper json;

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"maxAbsPoseDegrees\":30.5}", "{\"maxAbsPoseDegrees\":\"30\"}",
            "{\"maxAbsPoseDegrees\":2147483648}", "{\"maxAbsPoseDegrees\":1e1}",
            "{\"livenessPassed\":\"true\"}", "{\"livenessPassed\":1}", "{\"livenessPassed\":[]}"
    })
    void malformedSignedFieldsCannotBeCoerced(String body) {
        assertThatThrownBy(() -> json.readValue(body, FaceEvidence.class))
                .isInstanceOf(JsonProcessingException.class);
    }

    @Test
    void preserveDomainDecisionsForFalseMissingAndNull() throws Exception {
        var face = json.readValue("{\"livenessPassed\":false,\"maxAbsPoseDegrees\":31}", FaceEvidence.class);
        assertThat(face.livenessPassed()).isFalse();
        assertThat(face.maxAbsPoseDegrees()).isEqualTo(31);
        var absent = json.readValue("{\"livenessPassed\":null}", FaceEvidence.class);
        assertThat(absent.livenessPassed()).isNull();
        assertThat(absent.maxAbsPoseDegrees()).isNull();
    }
}
