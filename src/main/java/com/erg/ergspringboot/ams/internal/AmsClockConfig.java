package com.erg.ergspringboot.ams.internal;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Server clock; tests replace it with {@code Clock.fixed}. */
@Configuration(proxyBeanMethods = false)
class AmsClockConfig {

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }
}
