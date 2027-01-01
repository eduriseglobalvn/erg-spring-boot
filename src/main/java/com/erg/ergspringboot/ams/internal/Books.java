package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AssetOwnership;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Which assets still count as ours and what they are worth. A lost, retired or sold asset leaves the books on its
 * disposal day: depreciation is charged through that month and it drops out of every total afterwards.
 */
final class Books {

    static final int DEFAULT_LIFE_MONTHS = 36;

    private Books() {}

    /** Still ours: not lost, not retired, not sold. */
    static boolean owned(AmsAsset a) {
        return !gone(a.getStatus()) && !AssetOwnership.SOLD.wire().equals(a.getOwnership());
    }

    static boolean gone(String status) {
        return AssetStatus.LOST.wire().equals(status) || AssetStatus.RETIRED.wire().equals(status);
    }

    /** Sets the disposal day when the asset has just left the books, clears it when it is ours again. */
    static void syncDisposal(AmsAsset a, LocalDate today) {
        if (owned(a)) {
            a.setDisposedOn(null);
        } else if (a.getDisposedOn() == null) {
            a.setDisposedOn(today);
        }
    }

    static int life(AmsAsset a, AmsCategory category) {
        if (a.getDepreciationMonths() != null) return a.getDepreciationMonths();
        return category != null ? category.getUsefulLifeMonths() : DEFAULT_LIFE_MONTHS;
    }

    /** The last month depreciation is charged for, seen from {@code asOf}. */
    static YearMonth through(AmsAsset a, YearMonth asOf) {
        if (a.getDisposedOn() == null) return asOf;
        YearMonth disposed = YearMonth.from(a.getDisposedOn());
        return disposed.isBefore(asOf) ? disposed : asOf;
    }

    /** Depreciation charged through {@code asOf}; 0 without a cost. */
    static long accumulated(AmsAsset a, AmsCategory category, YearMonth asOf) {
        if (a.getCost() == null) return 0;
        return Depreciation.accumulated(a.getCost(), life(a, category),
                Depreciation.startMonth(a.getAcceptanceDate(), a.getPurchaseDate()), through(a, asOf));
    }

    /** Null without a cost. For a disposed asset: what was left when it went. */
    static Long bookValue(AmsAsset a, AmsCategory category, YearMonth asOf) {
        return a.getCost() == null ? null : a.getCost() - accumulated(a, category, asOf);
    }
}
