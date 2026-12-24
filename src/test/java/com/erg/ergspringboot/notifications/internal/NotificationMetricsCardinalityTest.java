package com.erg.ergspringboot.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.notifications.persistence.NotificationDeviceRegistrationRepository;
import com.erg.ergspringboot.notifications.persistence.NotificationOutboxRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** C12: free-form event types, portals and provider codes must not create unbounded meter series. */
class NotificationMetricsCardinalityTest {

    @Test
    void unknownTagValuesCollapseIntoOther() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("registry", registry);
        NotificationMetrics metrics = new NotificationMetrics(beans.getBeanProvider(io.micrometer.core.instrument.MeterRegistry.class),
                mock(NotificationOutboxRepository.class), mock(NotificationDeviceRegistrationRepository.class));

        for (int i = 0; i < 50; i++) {
            metrics.created("RANDOM_" + i, "portal-" + i, 1, 1);
            metrics.sendResult("kind-" + i, "provider says " + i, false, 5);
        }
        metrics.created("schedule_published", "LMS", 1, 0);
        metrics.sendResult("registration_token", "HTTP_503", false, 5);

        assertThat(registry.find("notifications.created.count").counters()).hasSize(2);
        assertThat(registry.find("notifications.created.count").tag("eventType", "other").tag("portal", "other").counter())
                .isNotNull();
        assertThat(registry.find("notifications.created.count").tag("eventType", "SCHEDULE_PUBLISHED").tag("portal", "lms")
                .counter()).isNotNull();
        assertThat(registry.find("notifications.send.count").counters()).hasSize(2);
        assertThat(NotificationMetrics.errorCodeTag("HTTP_503")).isEqualTo("HTTP_503");
        assertThat(NotificationMetrics.errorCodeTag("WEB_PUSH_HTTP_403")).isEqualTo("WEB_PUSH_HTTP_403");
        assertThat(NotificationMetrics.errorCodeTag("WEB_PUSH_TIMEOUT")).isEqualTo("WEB_PUSH_TIMEOUT");
        assertThat(NotificationMetrics.errorCodeTag("unregistered")).isEqualTo("UNREGISTERED");
        assertThat(NotificationMetrics.errorCodeTag("<html>boom</html>")).isEqualTo("other");
    }

    @Test
    void deadRowsAreCountedPerReasonAndAReasonThatIsGoneDisappears() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("registry", registry);
        NotificationOutboxRepository outbox = mock(NotificationOutboxRepository.class);
        NotificationMetrics metrics = new NotificationMetrics(beans.getBeanProvider(io.micrometer.core.instrument.MeterRegistry.class),
                outbox, mock(NotificationDeviceRegistrationRepository.class));
        when(outbox.countDeadByErrorCode()).thenReturn(
                List.of(dead("WEB_PUSH_HTTP_403", 4), dead("odd one", 1), dead("odd two", 2)), List.of(dead(null, 3)));

        metrics.refreshDeadByReason();
        assertThat(deadGauge(registry, "WEB_PUSH_HTTP_403")).isEqualTo(4);
        assertThat(deadGauge(registry, "other")).isEqualTo(3);

        metrics.refreshDeadByReason();
        assertThat(registry.find("notifications.outbox.dead.by.reason").gauges()).hasSize(1);
        assertThat(deadGauge(registry, "none")).isEqualTo(3);
    }

    private static double deadGauge(SimpleMeterRegistry registry, String errorCode) {
        return registry.get("notifications.outbox.dead.by.reason").tag("errorCode", errorCode).gauge().value();
    }

    private static NotificationOutboxRepository.ErrorCodeCount dead(String errorCode, long total) {
        return new NotificationOutboxRepository.ErrorCodeCount() {
            @Override
            public String getErrorCode() {
                return errorCode;
            }

            @Override
            public long getTotal() {
                return total;
            }
        };
    }
}
