package com.erg.ergspringboot.lms;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Public, persistence-free audience lookup for notifications triggered by LMS events. */
public interface LmsNotificationProjection {

    Optional<AssignmentAudience> assignmentAudience(String tenantId, String assignmentId);

    /** Same lookup without the recipient list, for events that need only the title and the assigning teacher. */
    Optional<AssignmentSummary> assignmentSummary(String tenantId, String assignmentId);

    /**
     * The student with the class they handed in for: {@code classId} when the assignment targets a class, otherwise
     * the student's current class.
     */
    Optional<Submitter> submitter(String tenantId, String studentId, String classId);

    /** Login ids of the teachers in charge of a class (homeroom plus "Gán lớp phụ trách"); empty for a null class. */
    List<String> classManagers(String tenantId, String classId);

    /** Open assignments of every tenant due in {@code (from, to]}; call under the maintenance tenant context. */
    List<DueAssignment> openAssignmentsDueBetween(OffsetDateTime from, OffsetDateTime to);

    /**
     * Recipients and how many handed in, per assignment: saved recipient rows, otherwise the class roster
     * (the homework list's rule). Assignments with nobody to hand in are left out.
     */
    Map<String, HandIn> handIns(String tenantId, Collection<String> assignmentIds);

    record DueAssignment(String tenantId, String assignmentId, String title, String classId, String assignedBy) {
    }

    record HandIn(long total, long submitted) {
        public long missing() {
            return Math.max(0, total - submitted);
        }
    }

    /** {@code studentUserIds} holds only recipients linked to a login account. */
    record AssignmentAudience(
            String assignmentId,
            String title,
            String classId,
            String assignedBy,
            List<String> studentUserIds
    ) {
        public AssignmentAudience {
            studentUserIds = studentUserIds == null ? List.of() : List.copyOf(studentUserIds);
        }
    }

    record AssignmentSummary(String assignmentId, String title, String classId, String assignedBy) {
    }

    /**
     * {@code userId} is the student's login account ({@code users.id}); null when none is linked. Class and school
     * fields are null when unknown.
     */
    record Submitter(String fullName, String userId, String classId, String className, String schoolName) {
    }
}
