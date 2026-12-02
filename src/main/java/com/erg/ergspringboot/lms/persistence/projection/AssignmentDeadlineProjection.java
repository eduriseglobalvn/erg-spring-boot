package com.erg.ergspringboot.lms.persistence.projection;

/** An open assignment whose due time has passed; read across tenants by the deadline notification job. */
public record AssignmentDeadlineProjection(
        String tenantId,
        String assignmentId,
        String title,
        String academicClassId,
        String assignedBy
) {
}
