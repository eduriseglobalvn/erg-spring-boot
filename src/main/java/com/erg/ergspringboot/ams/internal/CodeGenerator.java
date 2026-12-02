package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.persistence.AmsCodeCounterRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Human codes (ERG-PC-0301, PN-2026-020, IT-2026-014) from per-tenant counters. */
@Component
class CodeGenerator {

    private final AmsCodeCounterRepository counters;

    CodeGenerator(AmsCodeCounterRepository counters) {
        this.counters = counters;
    }

    /** Joins the transaction of the caller: a rolled-back batch gives its numbers back. */
    List<String> assetCodes(String tenantId, String categoryCode, int count) {
        long last = counters.reserve(IdGenerator.newId(), tenantId, "asset", categoryCode, count);
        List<String> codes = new ArrayList<>(count);
        for (long n = last - count + 1; n <= last; n++) codes.add("ERG-%s-%04d".formatted(categoryCode, n));
        return codes;
    }

    String yearly(String tenantId, String kind, String prefix, int year) {
        long n = counters.reserve(IdGenerator.newId(), tenantId, kind, String.valueOf(year), 1);
        return "%s-%d-%03d".formatted(prefix, year, n);
    }
}
