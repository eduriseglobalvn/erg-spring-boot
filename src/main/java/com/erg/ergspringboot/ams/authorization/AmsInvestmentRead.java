package com.erg.ergspringboot.ams.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/** Money totals per school, category and year: the same right as the money charts. */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'ams.chart.cost', 'ams.cost.read', 'ams.finance', '*')")
public @interface AmsInvestmentRead {
}
