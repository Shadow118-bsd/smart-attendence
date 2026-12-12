package com.smartattendance.shared;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/** Generates UUIDv7 identifiers with a millisecond timestamp and 74 random bits. */
public final class TimeOrderedUuid {
    private static final SecureRandom RANDOM = new SecureRandom();

    private TimeOrderedUuid() {}

    public static UUID create(Instant timestamp) {
        long most = (timestamp.toEpochMilli() << 16) | 0x7000L | (RANDOM.nextLong() & 0x0fffL);
        long least = (RANDOM.nextLong() & 0x3fff_ffff_ffff_ffffL) | 0x8000_0000_0000_0000L;
        return new UUID(most, least);
    }
}
