package com.erg.ergspringboot.lms.internal.monitoring;

import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.TrainingMonitor;
import com.erg.ergspringboot.platform.cache.CacheDescriptor;
import com.erg.ergspringboot.platform.cache.CacheDescriptorContributor;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Figures of every school at once: heavy to add up and fine to be two minutes old, so nothing evicts them earlier. */
@Component
class TrainingMonitorCache implements CacheDescriptorContributor {

    static final String NAME = "lmsTrainingMonitor";
    private static final Duration TTL = Duration.ofMinutes(2);

    @Override
    public List<CacheDescriptor<?>> descriptors(ObjectMapper mapper) {
        return List.of(new CacheDescriptor<>(NAME, mapper.constructType(TrainingMonitor.class), TTL, TTL,
                32L * 1024 * 1024, 1024 * 1024, true, false));
    }
}
