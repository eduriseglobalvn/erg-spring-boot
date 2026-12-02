package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.AssetFilter;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** The list filters of the asset screen as one query. */
final class AssetSpecs {

    static final int EXPIRING_DAYS = 90;
    private static final char ESCAPE = '\\';

    private AssetSpecs() {}

    /** {@code schoolIdsMatchingQ}: schools whose name contains the search text (assets only hold the school id). */
    static Specification<AmsAsset> of(String tenantId, AssetFilter f, Collection<String> schoolIdsMatchingQ, LocalDate today) {
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(root.get("tenantId"), tenantId));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + escape(f.q().trim().toLowerCase(Locale.ROOT)) + "%";
                List<Predicate> any = new ArrayList<>(List.of(
                        cb.like(cb.lower(root.get("code")), like, ESCAPE),
                        cb.like(cb.lower(root.get("model")), like, ESCAPE),
                        cb.like(cb.lower(root.get("serial")), like, ESCAPE)));
                if (!schoolIdsMatchingQ.isEmpty()) any.add(root.get("schoolId").in(schoolIdsMatchingQ));
                all.add(cb.or(any.toArray(Predicate[]::new)));
            }
            eq(all, cb, root.get("status"), f.status());
            eq(all, cb, root.get("categoryId"), f.categoryId());
            eq(all, cb, root.get("schoolId"), f.schoolId());
            eq(all, cb, root.get("roomId"), f.roomId());
            eq(all, cb, root.get("lotId"), f.lotId());
            eq(all, cb, root.get("ownership"), f.ownership());
            if (f.warranty() != null && !f.warranty().isBlank()) {
                Path<LocalDate> until = root.get("warrantyUntil");
                switch (f.warranty()) {
                    case "none" -> all.add(cb.isNull(until));
                    case "expired" -> all.add(cb.lessThan(until, today));
                    case "expiring" -> all.add(cb.between(until, today, today.plusDays(EXPIRING_DAYS)));
                    case "active" -> all.add(cb.greaterThanOrEqualTo(until, today));
                    default -> throw AmsException.invalid("Bộ lọc bảo hành không hợp lệ: " + f.warranty());
                }
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    private static void eq(List<Predicate> all, CriteriaBuilder cb, Path<?> path, String value) {
        if (value != null && !value.isBlank()) all.add(cb.equal(path, value.trim()));
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
