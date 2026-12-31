package com.erg.ergspringboot.elearning.internal.engagement;

/**
 * The SQL of the rank's facts (first hand-ins, redos, self-study), shared by the rank, the PET and the wallet so all three
 * read the same hand-ins.
 */
final class RankFacts {

    private RankFacts() {
    }

    private static final String ONE_OR_ALL = "(cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))";

    private static final java.util.regex.Pattern ONE_OR_ALL_FILTER = java.util.regex.Pattern.compile(
            "cast\\(:studentId as varchar\\) is null or ((?:a\\.student_id|r\\.student_id|s\\.id) = cast\\(:studentId as varchar\\))");
    private static final java.util.Map<String, String> OF_STUDENT = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, String> OF_TENANT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * {@code facts} for one student ({@code studentId} given) or for the whole tenant (null), as two different statements. The shared
     * "is null or student_id = ..." text cannot be an index condition once PostgreSQL switches the prepared statement to a generic plan:
     * measured on production 30/12/2026, FACTS for one student then read 47,009 blocks in 32.9 ms through (tenant_id, submitted_at),
     * against 1,122 blocks in 2.8 ms with the plain equality (REDOS 23.2 ms to 0.8 ms, PRACTICES 22.6 ms to 0.4 ms).
     */
    static String of(String facts, String studentId) {
        return studentId == null
                ? OF_TENANT.computeIfAbsent(facts, sql -> ONE_OR_ALL_FILTER.matcher(sql).replaceAll("true"))
                : OF_STUDENT.computeIfAbsent(facts, sql -> ONE_OR_ALL_FILTER.matcher(sql).replaceAll("$1"));
    }

    /**
     * {@link #REDOS} for the whole tenant from :from on. Its window functions number the hand-ins of one student and assignment, so only
     * the pairs with a hand-in since :from are read, each through its index.
     */
    static String redosOfRecent() {
        return ofRecent(REDOS, "student_id, w.assignment_id", "s.student_id = r.student_id and s.assignment_id = r.assignment_id");
    }

    /** {@link #PRACTICES} for the whole tenant from :from on: only the self-study of the students who handed some in since then. */
    static String practicesOfRecent() {
        return ofRecent(PRACTICES, "student_id", "s.assignment_id is null and s.student_id = r.student_id");
    }

    /**
     * {@code offset 0} keeps the planner on this order. The hand-ins of the last hours are newer than the table's statistics, which then
     * promise one row, so with a plain "student_id in (...)" the reads depended on the plan of the moment (erg-system#655: 377,000 blocks
     * a sweep on production before it, 3.1 million after).
     */
    private static String ofRecent(String facts, String keys, String match) {
        String table = "from lms_attempts a\n";
        if (!facts.contains(table)) throw new IllegalStateException("No hand-ins to narrow down");
        return of(facts.replace(table, """
                from (select distinct w.%s from lms_attempts w where w.tenant_id = :tenantId
                        and w.submitted_at >= cast(:from as timestamptz) and w.submitted_at < cast(:to as timestamptz)) r
                cross join lateral (select * from lms_attempts s where s.tenant_id = :tenantId and %s offset 0) a
                """.formatted(keys, match)), null);
    }

    /**
     * Params tenantId, studentId (nullable = all), from, to, states. Kind SUBMIT: the first hand-in of each assignment, once
     * it no longer awaits a manual grade. MISSED: a deadline without any hand-in (needs_review included) by due + 15 minutes,
     * for a student assigned before the due time. {@code late}: past the due time and flagged late at the hand-in, so a
     * due time pulled forward while the student was working (their own deadline stands) takes no XP. Both windows are on indexed columns (V213).
     */
    static final String FACTS = """
            select a.tenant_id, a.student_id, a.assignment_id, 'SUBMIT' as kind, a.submitted_at as at, a.started_at, a.score,
                   a.max_score, a.percent, a.total_questions,
                   (a.late and asg.due_at is not null and a.submitted_at > asg.due_at
                       and not exists (select 1 from engagement_pause p where p.tenant_id = asg.tenant_id and p.scope = 'RANK'
                       and asg.due_at >= p.starts_at and (p.ends_at is null or asg.due_at < p.ends_at))) as late,
                   asg.max_duration_minutes, coalesce(asg.start_at, asg.created_at) as opened_at,
                   tally.correct_count, tally.answer_count,
                   asg.quiz_id
            from lms_attempts a
            join lms_assignments asg on asg.tenant_id = a.tenant_id and asg.id = a.assignment_id
            left join lateral (select count(*) filter (where ans.correct) as correct_count, count(*) as answer_count from attempt_answers ans
                               where ans.tenant_id = a.tenant_id and ans.attempt_id = a.id) tally on true
            where a.tenant_id = :tenantId
              and (cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))
              and a.submitted_at >= cast(:from as timestamptz) and a.submitted_at < cast(:to as timestamptz)
              and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
              and lower(a.status) not in ('needs_review', 'review_required')
              and not exists (select 1 from lms_attempts e
                              where e.tenant_id = a.tenant_id and e.assignment_id = a.assignment_id and e.student_id = a.student_id
                                and e.submitted_at is not null and lower(e.status) in (:states) and coalesce(e.submitted_count, 0) > 0
                                and (e.submitted_at < a.submitted_at or (e.submitted_at = a.submitted_at and e.id < a.id)))

            union all

            select x.tenant_id, x.student_id, x.assignment_id, 'MISSED' as kind, x.missed_at as at, cast(null as timestamptz),
                   cast(null as double precision), cast(null as double precision), cast(null as double precision), cast(null as integer),
                   false, cast(null as integer), cast(null as timestamptz), cast(null as bigint), cast(null as bigint),
                   cast(null as varchar)
            from (
                with due as (
                    select asg.tenant_id, asg.id, asg.academic_class_id, asg.recipient_mode, asg.due_at,
                           asg.due_at + interval '15 minutes' as missed_at
                    from lms_assignments asg
                    where asg.tenant_id = :tenantId and asg.due_at is not null
                      and lower(asg.status) in ('assigned', 'active', 'published')
                      and asg.due_at >= cast(:from as timestamptz) - interval '15 minutes'
                      -- RankEngine drops a MISSED before PENALTY_START; filtered here too so pending() does not list it every sweep
                      and asg.due_at + interval '15 minutes' >= cast(:penaltyStart as timestamptz)
                      and asg.due_at < least(cast(:to as timestamptz), now()) - interval '15 minutes'
                )
                select d.tenant_id, d.id as assignment_id, d.due_at, d.missed_at, r.student_id, r.created_at as assigned_at
                from due d
                join assignment_recipients r on r.tenant_id = d.tenant_id and r.assignment_id = d.id
                where cast(:studentId as varchar) is null or r.student_id = cast(:studentId as varchar)
                union all
                select d.tenant_id, d.id, d.due_at, d.missed_at, s.id,
                       coalesce((select max(e.created_at) from lms_student_enrollments e
                                 where e.tenant_id = d.tenant_id and e.student_id = s.id and e.class_id = d.academic_class_id
                                   and upper(e.status) = 'ENROLLED'), s.created_at)
                from due d
                join lms_students s on s.tenant_id = d.tenant_id and s.academic_class_id = d.academic_class_id
                where lower(coalesce(d.recipient_mode, 'class')) = 'class'
                  and (cast(:studentId as varchar) is null or s.id = cast(:studentId as varchar))
                  and not exists (select 1 from assignment_recipients r where r.tenant_id = d.tenant_id and r.assignment_id = d.id)
            ) x
            join lms_students s on s.tenant_id = x.tenant_id and s.id = x.student_id
            where (s.status is null or lower(s.status) in ('active', 'enrolled')) and x.assigned_at < x.due_at
              and not exists (select 1 from lms_attempts a
                              where a.tenant_id = x.tenant_id and a.assignment_id = x.assignment_id and a.student_id = x.student_id
                                and a.submitted_at is not null and a.submitted_at < x.missed_at
                                and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0)
            """;

    /**
     * Same params as {@link #FACTS} plus rankStart, with FACTS' SUBMIT columns plus attempt_id. Kind REDO (owner, 10/12/2026):
     * per student and training assignment first handed in from rankStart on, every later graded hand-in; {@code better}: it beats the
     * best score of the hand-ins before it, or (from redoDailyStart, owner 18/12/2026, like self-study) it is the first hand-in of its
     * VN day or beats that day's best. One that does not earns nothing, so a mastered assignment cannot be farmed within a day; from
     * rulesStart on it is still listed, for a 0 XP row that tells the student why. {@code improved}: beats the all-time best (coins).
     */
    static final String REDOS = """
            select h.tenant_id, h.student_id, h.assignment_id, h.id as attempt_id, 'REDO' as kind, h.at, h.started_at, h.score,
                   h.n as run, h.ratio > h.best_before as improved,
                   (h.ratio > h.best_before or (h.at >= cast(:redoDailyStart as timestamptz)
                       and h.at < cast(:v3Start as timestamptz)
                       and (h.day_best_before is null or h.ratio > h.day_best_before))) as better, h.best_before, h.paid_before, h.quiz_id,
                   h.max_score, h.percent, h.total_questions, (h.late and h.due_at is not null and h.at > h.due_at
                       and not exists (select 1 from engagement_pause p where p.tenant_id = h.tenant_id and p.scope = 'RANK'
                       and h.due_at >= p.starts_at and (p.ends_at is null or h.due_at < p.ends_at))) as late, h.max_duration_minutes,
                   tally.correct_count, tally.answer_count
            from (
                select a.tenant_id, a.student_id, a.assignment_id, a.id, a.submitted_at as at, a.started_at, a.score, a.max_score,
                       a.percent, a.total_questions, a.late, asg.due_at, asg.max_duration_minutes, lower(a.status) as status, asg.quiz_id,
                       row_number() over w as n,
                       first_value(lower(a.status)) over w as first_status,
                       case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end as ratio,
                       max(case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end)
                           over (w rows between unbounded preceding and 1 preceding) as best_before,
                       -- the best the ledger paid for: from v6 on a hand-in below half earned nothing, so a redo is paid from 0
                       coalesce(max(case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end)
                           filter (where a.submitted_at < cast(:v6Start as timestamptz) or 0.5 <=
                               case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end)
                           over (w rows between unbounded preceding and 1 preceding), 0) as paid_before,
                       max(case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end)
                           over (partition by a.student_id, a.assignment_id, (a.submitted_at at time zone 'Asia/Ho_Chi_Minh')::date
                                 order by a.submitted_at, a.id rows between unbounded preceding and 1 preceding) as day_best_before
                from lms_attempts a
                join lms_assignments asg on asg.tenant_id = a.tenant_id and asg.id = a.assignment_id
                where a.tenant_id = :tenantId and lower(coalesce(asg.kind, 'training')) <> 'testing'
                  and (cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))
                  and a.submitted_at >= cast(:rankStart as timestamptz) and a.submitted_at < cast(:to as timestamptz)
                  and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
                  and not exists (select 1 from lms_attempts e
                                  where e.tenant_id = a.tenant_id and e.assignment_id = a.assignment_id and e.student_id = a.student_id
                                    and e.submitted_at < cast(:rankStart as timestamptz)
                                    and lower(e.status) in (:states) and coalesce(e.submitted_count, 0) > 0)
                window w as (partition by a.student_id, a.assignment_id order by a.submitted_at, a.id)
            ) h
            left join lateral (select count(*) filter (where ans.correct) as correct_count, count(*) as answer_count from attempt_answers ans
                               where ans.tenant_id = h.tenant_id and ans.attempt_id = h.id) tally on true
            -- the redo waits for the first hand-in's grade: its SUBMIT must be in the ledger first, or the retry lands out of order
            where h.n > 1 and (h.ratio > h.best_before or h.at >= cast(:rulesStart as timestamptz)) and h.status not in ('needs_review', 'review_required')
              and h.first_status not in ('needs_review', 'review_required')
              and h.at >= cast(:from as timestamptz)
            """;

    /**
     * Same params as {@link #FACTS}. Kind PRACTICE (BUG-016): each graded self-practice hand-in (an attempt without assignment)
     * from rankStart on, with its correct answers, question count, quiz and part; the ledger keeps the attempt id in assignment_id.
     * A part done before (same quiz and part) counts only when its percent beats the best before it, as a retry (owner, 10/12/2026).
     */
    /**
     * Self-study for the rank: per Vietnam day (BUG-106) the first run of a part counts again and a retry that day must beat
     * that day's best.
     */
    static final String PRACTICES = practices("""
            , date_trunc(case when a.submitted_at >= cast(:v3Start as timestamptz) then 'week' else 'day' end,
                         a.submitted_at at time zone 'Asia/Ho_Chi_Minh')""");
    /** Self-study for the wallet: the all-time best of a part, as before BUG-106, so the day split adds no coins. */
    static final String WALLET_PRACTICES = practices("");

    private static String practices(String dayPartition) {
        return """
            select p.tenant_id, p.student_id, p.id as assignment_id, p.at, p.started_at, p.total_questions, p.n > 1 as retry, p.quiz_id, p.part, p.percent,
                   p.run, (p.n = 1 or p.percent > p.best_before) as better, coalesce(p.best_before, 0) / 100.0 as best_before,
                   tally.correct_count, tally.answer_count
            from (
                select a.tenant_id, a.student_id, a.id, a.submitted_at as at, a.started_at, a.total_questions, lower(a.status) as status,
                       a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0) as part,
                       coalesce(a.percent, 0) as percent,
                       row_number() over w as n,
                       -- times the part was done this school year (1 Sep - 31 Aug)
                       row_number() over (partition by a.student_id, a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0),
                           extract(year from (a.submitted_at at time zone 'Asia/Ho_Chi_Minh') - interval '8 months')
                           order by a.submitted_at, a.id) as run,
                       max(coalesce(a.percent, 0)) over (w rows between unbounded preceding and 1 preceding) as best_before
                from lms_attempts a
                where a.tenant_id = :tenantId and a.assignment_id is null
                  and (cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))
                  and a.submitted_at < cast(:to as timestamptz)
                  and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
                window w as (partition by a.student_id, a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0)%s
                             order by a.submitted_at, a.id)
            ) p
            left join lateral (select count(*) filter (where ans.correct) as correct_count, count(*) as answer_count from attempt_answers ans
                               where ans.tenant_id = p.tenant_id and ans.attempt_id = p.id) tally on true
            where p.status not in ('needs_review', 'review_required')
              and p.at >= greatest(cast(:from as timestamptz), cast(:rankStart as timestamptz))
              and (p.n = 1 or p.percent > p.best_before or p.at >= cast(:rulesStart as timestamptz))
            """.formatted(dayPartition);
    }
}
