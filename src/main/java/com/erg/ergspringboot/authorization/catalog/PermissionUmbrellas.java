package com.erg.ergspringboot.authorization.catalog;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Older wide permission names and the switches they stand for. Endpoints accept the wide name OR the fine one, so a
 * role that holds a wide name already has every switch it covers, and taking one of those switches away has to
 * replace the wide name by the fine names that remain; otherwise the switch would be off and the door still open.
 * {@code PermissionUmbrellasTest} reads the endpoint rules and fails when a wide name covers more than is listed.
 */
public final class PermissionUmbrellas {

    private static final Map<String, Set<String>> COVERS = covers();

    private PermissionUmbrellas() {
    }

    public static Map<String, Set<String>> all() {
        return COVERS;
    }

    /** True when the set holds the name itself, a wide name that covers it, or {@code *}. */
    public static boolean holds(Set<String> permissions, String name) {
        if (permissions.contains("*") || permissions.contains(name)) return true;
        return COVERS.entrySet().stream()
                .anyMatch(entry -> entry.getValue().contains(name) && permissions.contains(entry.getKey()));
    }

    public static boolean holdsAll(Set<String> permissions, Collection<String> names) {
        return names.stream().allMatch(name -> holds(permissions, name));
    }

    /** The set plus every fine name its wide names stand for. */
    public static Set<String> expand(Collection<String> permissions) {
        Set<String> result = new TreeSet<>(permissions);
        permissions.forEach(name -> result.addAll(COVERS.getOrDefault(name, Set.of())));
        return result;
    }

    /** The set without {@code name}: a wide name that covers it is replaced by the other names it stood for. */
    public static Set<String> without(Collection<String> permissions, String name) {
        Set<String> result = new TreeSet<>(permissions);
        COVERS.forEach((wide, covered) -> {
            if (covered.contains(name) && result.remove(wide)) result.addAll(covered);
        });
        result.remove(name);
        return result;
    }

    private static Map<String, Set<String>> covers() {
        Map<String, Set<String>> map = new LinkedHashMap<>();
        map.put("lms.manage", Set.of(
                "lms.school.read", "lms.school.update", "lms.class.read", "lms.attendance.read", "lms.attendance.write",
                "lms.class_log.read", "lms.class_log.report.read", "lms.class_log.write", "lms.grade.read", "lms.grade.write", "lms.attempt.grade",
                "lms.assignment.read", "lms.assignment.progress.read", "lms.report.read",
                "lms.progress.read",
                "lms.schedule.read", "lms.schedule.read_self", "lms.schedule.create", "lms.schedule.update",
                "lms.schedule.delete", "lms.schedule.publish", "lms.schedule.manage",
                "lms.quiz.read", "lms.quiz.create", "lms.exercise.read", "lms.exercise.create"));
        map.put("content.manage", Set.of(
                "lms.resource.read", "lms.resource.create", "lms.resource.update", "lms.resource.delete",
                "lms.resource.share", "lms.exercise.read", "lms.quiz.read", "lms.quiz.publish", "curriculum.read", "curriculum.manage",
                "content.lifecycle.submit", "content.lifecycle.approve", "content.lifecycle.publish",
                "content.lifecycle.archive", "content.lifecycle.rollback",
                "cms.categories.create", "cms.categories.update", "cms.categories.delete",
                "cms.posts.create", "cms.posts.update", "cms.posts.delete", "media.upload", "media.delete"));
        map.put("content.resource.read", Set.of("lms.resource.read"));
        map.put("ams.read", Set.of(
                "ams.asset.read", "ams.lot.read", "ams.movement.read", "ams.incident.read", "ams.inventory.read",
                "ams.site.read", "ams.contract.read", "ams.chart.status"));
        map.put("ams.manage", Set.of(
                "ams.asset.read", "ams.lot.read", "ams.movement.read", "ams.incident.read", "ams.inventory.read",
                "ams.site.read", "ams.contract.read", "ams.chart.status", "ams.asset.manage", "ams.lot.manage",
                "ams.label.manage", "ams.movement.manage", "ams.incident.report", "ams.incident.resolve",
                "ams.inventory.run", "ams.site.manage", "ams.contract.manage"));
        map.put("ams.delete", Set.of(
                "ams.asset.delete", "ams.site.delete", "ams.contract.delete"));
        map.put("ams.finance", Set.of(
                "ams.cost.read", "ams.cost.edit", "ams.depreciation.read", "ams.depreciation.close", "ams.chart.cost"));
        map.put("ams.admin", Set.of(
                "ams.depreciation.export", "ams.settings.manage", "ams.activity.read"));
        return Map.copyOf(map);
    }
}
