package com.erg.ergspringboot.users;

/**
 * Immutable, persistence-neutral view of an education unit (system, center, school) for modules
 * that only read the organization directory. It carries no JPA associations, so a caller cannot
 * reach the users aggregate through it.
 */
public record EducationUnitView(
        String id,
        String tenantId,
        String name,
        String slug,
        String type,
        String parentId,
        String logoUrl,
        String description,
        String status) {
}
