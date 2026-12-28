package com.erg.ergspringboot.lms.internal.practice;

import java.util.List;

/** REST shapes of the holiday looks of the ERG Practice desktop app. Dates are {@code yyyy-MM-dd}, colors {@code #RRGGBB}. */
public final class AppThemeDtos {

    private AppThemeDtos() { }

    /** {@code theme} is null on an ordinary day. */
    public record CurrentAppTheme(AppTheme theme) { }

    /** For a yearly look, startDate and endDate are the occurrence that holds the asked date. */
    public record AppTheme(String code, String name, String greeting, String motif, List<String> colors, String startDate,
                        String endDate) { }

    public record AppThemeDetail(String id, String code, String name, String greeting, String motif, List<String> colors,
                             String startDate, String endDate, boolean repeatYearly, boolean enabled, int priority) { }

    /** {@code repeatYearly} defaults to false, {@code enabled} to true, {@code priority} to 0. */
    public record AppThemeRequest(String code, String name, String greeting, String motif, List<String> colors, String startDate,
                               String endDate, Boolean repeatYearly, Boolean enabled, Integer priority) { }
}
