package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.ReassignPreview;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.Assignment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Re-assigning a package to a class it was already given to creates a separate assignment (02/12/2026): the new one is
 * "&lt;title&gt; n+1" and, when it is the second, the first is renamed "&lt;title&gt; 1". Runs inside the create transaction,
 * under a transaction-scoped advisory lock per tenant + class + quiz, so two concurrent creates never get the same number.
 */
@Component
class AssignmentReassignNaming {
    @PersistenceContext
    private EntityManager entityManager;

    /** The kind the quiz implies ("training"/"testing"), used when the teacher sent none. */
    String quizKind(String tenantId, String quizId) {
        List<String> kinds = entityManager.createQuery(
                        "select q.kind from Quiz q where q.tenantId = :tenantId and q.id = :quizId", String.class)
                .setParameter("tenantId", tenantId).setParameter("quizId", quizId).getResultList();
        return Assignment.kindOf(kinds.isEmpty() ? null : kinds.getFirst());
    }

    /**
     * Numbers {@code assignment} (not yet saved) against earlier assignments of the same quiz to the same class that students
     * can still see: a draft or archived one takes no number and is never renamed (deleted ones are gone from the table).
     */
    void number(Assignment assignment) {
        if (assignment.getAcademicClassId() == null || assignment.getQuizId() == null) return;
        entityManager.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .setParameter("key", "lms-assignment-name:" + assignment.getTenantId() + ":" + assignment.getAcademicClassId()
                        + ":" + assignment.getQuizId())
                .getSingleResult();
        List<Assignment> earlier = earlier(assignment.getTenantId(), assignment.getAcademicClassId(), assignment.getQuizId());
        if (earlier.isEmpty()) return;
        applyNumbers(assignment, earlier, assignment.getTitle() != null ? assignment.getTitle() : quizTitle(assignment));
    }

    /**
     * What {@link #number} would do now, without writing: how many visible assignments of the quiz the class has, the
     * title the next one gets and the new title of the first one when it is renamed. No lock: a concurrent create can
     * still take the number, the create itself numbers under the lock.
     */
    ReassignPreview preview(String tenantId, String classId, String quizId, String title) {
        List<Assignment> earlier = earlier(tenantId, classId, quizId);
        Assignment next = new Assignment();
        next.setTenantId(tenantId);
        next.setQuizId(quizId);
        next.setTitle(title == null || title.isBlank() ? null : title.trim());
        // Detached copies: applyNumbers renames the first one in place.
        List<Assignment> copies = earlier.stream().map(e -> {
            Assignment copy = new Assignment();
            copy.setTitle(e.getTitle());
            return copy;
        }).toList();
        String base = next.getTitle() != null ? next.getTitle() : quizTitle(next);
        applyNumbers(next, copies, base);
        String renamed = copies.size() == 1 && !java.util.Objects.equals(copies.getFirst().getTitle(), earlier.getFirst().getTitle())
                ? copies.getFirst().getTitle() : null;
        return new ReassignPreview(earlier.size(), earlier.isEmpty() ? null : next.getTitle(), renamed);
    }

    private List<Assignment> earlier(String tenantId, String classId, String quizId) {
        return entityManager.createQuery("""
                        select a from Assignment a
                        where a.tenantId = :tenantId and a.academicClassId = :classId and a.quizId = :quizId
                          and lower(a.status) in :visible
                        order by a.createdAt asc, a.id asc""", Assignment.class)
                .setParameter("tenantId", tenantId)
                .setParameter("classId", classId)
                .setParameter("quizId", quizId)
                .setParameter("visible", LmsStatePolicy.visibleAssignmentStates())
                .getResultList();
    }

    /** Pure numbering rule; the first assignment is renamed only while it still carries the plain (or no) title. */
    static void applyNumbers(Assignment assignment, List<Assignment> earlier, String base) {
        if (base == null || base.isBlank() || earlier.isEmpty()) return;
        String title = base.trim();
        if (earlier.size() == 1) {
            Assignment first = earlier.getFirst();
            if (first.getTitle() == null || first.getTitle().trim().equals(title)) first.setTitle(title + " 1");
        }
        // An archived "<base> 1" no longer counts, so a visible "<base> 2" can outnumber the count: never reuse a number.
        int next = earlier.size() + 1;
        for (Assignment e : earlier) {
            String t = e.getTitle() == null ? "" : e.getTitle().trim();
            if (t.startsWith(title + " ") && t.substring(title.length() + 1).matches("[0-9]{1,6}")) {
                next = Math.max(next, Integer.parseInt(t.substring(title.length() + 1)) + 1);
            }
        }
        String suffix = " " + next;
        assignment.setTitle(title.endsWith(suffix) ? title : title + suffix);
    }

    private String quizTitle(Assignment assignment) {
        List<String> titles = entityManager.createQuery(
                        "select q.title from Quiz q where q.tenantId = :tenantId and q.id = :quizId", String.class)
                .setParameter("tenantId", assignment.getTenantId()).setParameter("quizId", assignment.getQuizId())
                .getResultList();
        return titles.isEmpty() || titles.getFirst() == null || titles.getFirst().isBlank() ? null : titles.getFirst().trim();
    }
}
