package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.ReassignPreview;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.Assignment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Assignment names (owner rule 10/12/2026, replaces "&lt;title&gt; 1 / 2" of 02/12): the name students see is the topic of
 * the first quiz (the teacher no longer types one). One assignment of a topic to a target is the plain topic name; giving
 * the same topic to the same target again, or several copies in one create, numbers them "&lt;topic&gt; (2)", "(3)"... and
 * a create of N &gt; 1 copies to a target that has none starts at "(1)". Earlier assignments are never renamed. Runs inside the
 * create transaction under an advisory lock per tenant + class + name, so two concurrent creates never take the same number.
 */
@Component
class AssignmentReassignNaming {
    private static final Pattern TOPIC_NUMBERED = Pattern.compile("^chủ đề\\s*\\d", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NUMBERED = Pattern.compile("^(.*) \\(([0-9]{1,6})\\)$");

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
     * Names the unsaved copies of one create (same quiz, class and recipients) against earlier visible assignments of the
     * same name to the same target: a draft or archived one takes no number (deleted ones are gone from the table).
     */
    void number(List<Assignment> batch) {
        if (batch.isEmpty()) return;
        Assignment first = batch.getFirst();
        String base = base(first.getTenantId(), first.getQuizId(), first.getTitle());
        if (base == null || first.getAcademicClassId() == null) return;
        entityManager.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .setParameter("key", "lms-assignment-name:" + first.getTenantId() + ":" + first.getAcademicClassId() + ":" + base)
                .getSingleResult();
        applyNumbers(batch, earlier(first, base), base);
    }

    /**
     * What {@link #number} would do now for one copy given to the whole class, without writing: how many visible
     * assignments of the name the class has and the name the next one gets. No lock: the create itself numbers under it.
     */
    ReassignPreview preview(String tenantId, String classId, String quizId, String title) {
        String base = base(tenantId, quizId, title);
        if (base == null) return new ReassignPreview(0, null, null);
        Assignment next = new Assignment();
        next.setTenantId(tenantId);
        next.setAcademicClassId(classId);
        next.setRecipientMode("class");
        List<Assignment> earlier = earlier(next, base);
        long count = earlier.stream().filter(e -> numberOf(e.getTitle(), base) > 0).count();
        if (count == 0) return new ReassignPreview(0, null, null);
        applyNumbers(List.of(next), earlier, base);
        return new ReassignPreview((int) count, next.getTitle(), null);
    }

    /**
     * The title an API caller sent, else "Chủ đề N: &lt;topic&gt;" of the first quiz (BUG-060: N is the topic's place in its level,
     * as the score sheet and "Tự ôn", StudentRankReader.selfPracticeCatalog, number it), else the quiz title; null when none resolves.
     */
    String base(String tenantId, String quizId, String title) {
        if (title != null && !title.isBlank()) return title.trim();
        if (quizId == null) return null;
        List<Object[]> rows = entityManager.createQuery("""
                        select topic.name, topic.id, topic.levelId, q.title
                        from Quiz q
                        left join CurriculumTopic topic on topic.tenantId = q.tenantId and topic.id = q.categoryId
                        where q.tenantId = :tenantId and q.id = :quizId""", Object[].class)
                .setParameter("tenantId", tenantId).setParameter("quizId", quizId).getResultList();
        if (rows.isEmpty()) return null;
        Object[] row = rows.getFirst();
        String topic = trimToNull((String) row[0]);
        if (topic == null) return trimToNull((String) row[3]);
        if (row[2] == null) return topic;
        List<String> order = entityManager.createQuery("""
                        select t.id from CurriculumTopic t
                        where t.tenantId = :tenantId and t.levelId = :levelId and lower(coalesce(t.status, '')) <> 'archived'
                        order by t.sortOrder asc nulls last, t.code asc""", String.class)
                .setParameter("tenantId", tenantId).setParameter("levelId", row[2]).getResultList();
        return topicTitle(order.indexOf((String) row[1]) + 1, topic);
    }

    /** "Chủ đề N: &lt;name&gt;", unless N is unknown (0) or the name already starts "Chủ đề &lt;digit&gt;". */
    static String topicTitle(int number, String name) {
        if (number <= 0 || TOPIC_NUMBERED.matcher(name).find()) return name;
        return "Chủ đề " + number + ": " + name;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private List<Assignment> earlier(Assignment target, String base) {
        String like = base.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + " (%)";
        return entityManager.createQuery("""
                        select a from Assignment a
                        where a.tenantId = :tenantId and a.academicClassId = :classId
                          and lower(a.status) in :visible
                          and (a.title = :base or a.title like :like escape '\\')
                        order by a.createdAt asc, a.id asc""", Assignment.class)
                .setParameter("tenantId", target.getTenantId())
                .setParameter("classId", target.getAcademicClassId())
                .setParameter("visible", LmsStatePolicy.visibleAssignmentStates())
                .setParameter("base", base)
                .setParameter("like", like)
                .getResultList()
                .stream().filter(e -> sameTarget(target, e)).toList();
    }

    /** Same recipients: the whole class, or (group / picked students) the same set of students. */
    static boolean sameTarget(Assignment a, Assignment b) {
        String mode = mode(a);
        if (!mode.equals(mode(b))) return false;
        return "class".equals(mode) || Objects.equals(
                new HashSet<>(a.getStudentIds() == null ? List.of() : a.getStudentIds()),
                new HashSet<>(b.getStudentIds() == null ? List.of() : b.getStudentIds()));
    }

    private static String mode(Assignment a) {
        return a.getRecipientMode() == null ? "class" : a.getRecipientMode().trim().toLowerCase(Locale.ROOT);
    }

    /** Pure numbering rule: the plain name for a lone first assignment, otherwise "(n)" after the highest number taken. */
    static void applyNumbers(List<Assignment> batch, List<Assignment> earlier, String base) {
        if (base == null || base.isBlank() || batch.isEmpty()) return;
        String title = base.trim();
        int last = 0;
        for (Assignment e : earlier) last = Math.max(last, numberOf(e.getTitle(), title));
        if (last == 0 && batch.size() == 1) {
            batch.getFirst().setTitle(title);
            return;
        }
        for (Assignment a : batch) a.setTitle(title + " (" + ++last + ")");
    }

    /** 1 for the plain name (it is the first of its kind), n for "&lt;base&gt; (n)", 0 for anything else. */
    static int numberOf(String title, String base) {
        if (title == null) return 0;
        String t = title.trim();
        if (t.equals(base)) return 1;
        Matcher m = NUMBERED.matcher(t);
        return m.matches() && m.group(1).equals(base) ? Integer.parseInt(m.group(2)) : 0;
    }
}
