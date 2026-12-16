package com.smartattendance.modules.biometrics.internal.presentation;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import org.springframework.boot.jackson.JsonMixin;

import java.io.IOException;

// Implements: BR-001. Reject coercion before reconstructing the signed message.
@JsonMixin(FaceEvidence.class)
abstract class FaceEvidenceMixin {
    @JsonDeserialize(using = StrictLiveness.class)
    abstract Boolean livenessPassed();

    @JsonDeserialize(using = StrictPose.class)
    abstract Integer maxAbsPoseDegrees();

    static final class StrictLiveness extends JsonDeserializer<Boolean> {
        @Override
        public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            return parser.getBooleanValue();
        }
    }

    static final class StrictPose extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected integer degrees");
            }
            return parser.getIntValue();
        }
    }
}
