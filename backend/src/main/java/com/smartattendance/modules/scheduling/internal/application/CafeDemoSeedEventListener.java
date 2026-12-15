package com.smartattendance.modules.scheduling.internal.application;

import com.smartattendance.modules.identity_tenant.contracts.CafeDemoSeedRequestedEvent;
import com.smartattendance.modules.scheduling.internal.application.port.SchedulingStorePort;
import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.ShiftTemplate;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;

/**
 * Seeds standard F&B Coffee Shop shift templates when a CAFE organization is onboarded
 * with seedDemoData=true. Keeps module boundary acyclic (identity_tenant -> event -> scheduling).
 */
@Component
@Profile("!dev-stub")
public class CafeDemoSeedEventListener {

    private final SchedulingStorePort store;
    private final Clock clock;

    public CafeDemoSeedEventListener(SchedulingStorePort store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @EventListener
    public void onCafeDemoSeedRequested(CafeDemoSeedRequestedEvent event) {
        Instant now = Instant.now(clock);
        saveCafeTemplate(event, "Ca Sáng", "ROTATING", LocalTime.of(6, 30), LocalTime.of(14, 30), false, now);
        saveCafeTemplate(event, "Ca Chiều", "ROTATING", LocalTime.of(14, 0), LocalTime.of(22, 0), false, now);
        saveCafeTemplate(event, "Ca Tối", "ROTATING", LocalTime.of(18, 0), LocalTime.of(23, 0), false, now);
        saveCafeTemplate(event, "Ca Đêm (+30%)", "ROTATING", LocalTime.of(22, 0), LocalTime.of(6, 0), true, now);
        saveCafeTemplate(event, "Ca Gãy (2 khung giờ)", "SPLIT_SHIFT", LocalTime.of(7, 0), LocalTime.of(11, 0), false, now);
    }

    private void saveCafeTemplate(
            CafeDemoSeedRequestedEvent event,
            String name,
            String pattern,
            LocalTime start,
            LocalTime end,
            boolean crossesMidnight,
            Instant now
    ) {
        store.saveTemplate(new ShiftTemplate(
                TimeOrderedUuid.create(now),
                event.tenantId(),
                null,
                "CAFE",
                name,
                pattern,
                480,
                start,
                end,
                crossesMidnight,
                "NONE",
                null,
                null,
                0,
                true,
                3,
                5,
                5,
                15,
                null,
                now
        ));
    }
}
