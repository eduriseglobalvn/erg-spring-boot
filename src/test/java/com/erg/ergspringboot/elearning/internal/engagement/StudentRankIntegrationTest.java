package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankBoardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpReasonResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.WalletEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticePartResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentWalletResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankResponse;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * XP rank (V218) against the real schema: hand-in XP, LATE, REDO and MISSED from the LMS tables, the idempotent replay, the
 * grade board with hidden students, and moves shown once. Times are hours before the fixed {@link #NOW} (and the PET reads that
 * same clock), so the numbers never depend on when the suite runs. They are those of {@link RankEngine#V3_START} on.
 */
@ActiveProfiles("test")
@SpringBootTest
@Transactional
class StudentRankIntegrationTest {

    private static final String TENANT = "tenant-rank";
    private static final String CLASS_ID = "class-rank";
    /** 10:10 on the day V3 opened, 10 hours after 00:10: the whole history is one VN day under V3, whatever the real time. */
    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 22, 10, 10, 0, 0, ZoneOffset.ofHours(7));
    /** A deadline still ahead. The MISSED query also looks at the clock of the database, so a date near NOW would pass one day. */
    private static final OffsetDateTime LATER = NOW.plusYears(50);

    /** The PET reads "today" from the clock; every other rank input is dated from {@link #NOW} above. */
    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock rankTestClock() {
            return Clock.fixed(NOW.toInstant(), LeaderboardXp.ZONE);
        }
    }

    @Autowired
    private StudentRankService ranks;

    @Autowired
    private StudentRankReader reader;

    @Autowired
    private StudentRankJob job;

    @Autowired
    private StudentPetService pets;

    @Autowired
    private StudentWalletService wallets;

    @Autowired
    private RankSettingsService settings;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    private int attempts;

    @AfterEach
    void resetServices() {
        reader.keepBoards(true);
        wallets.coinStart(RankEngine.RANK_START); // the service is a singleton: a test failing midway must not move the start for the rest
    }

    @BeforeEach
    void seed() {
        reader.keepBoards(false); // ranks change between two reads of a test
        EducationUnit school = new EducationUnit();
        school.setId("school-rank"); school.setTenantId(TENANT); school.setName("Rank School"); school.setType("school");
        entityManager.persist(school);
        user("usr-teacher-rank");
        Classroom classroom = new Classroom();
        classroom.setId(CLASS_ID); classroom.setTenantId(TENANT); classroom.setSchoolId("school-rank"); classroom.setName(CLASS_ID);
        classroom.setGrade("11"); classroom.setAcademicYear("2026"); classroom.setStatus("active"); classroom.setHomeroomTeacherId("usr-teacher-rank");
        entityManager.persist(classroom);
        for (String a : List.of("p1", "p2", "p3")) assignment(a, LATER);
        assignment("x4", NOW.minusHours(5));
        assignment("m5", NOW.minusHours(2));
        student("s-a", "An");
        student("s-b", "Bình");
        student("s-h", "Hạnh");
        // An: 10, 10, 9 on time; x4 handed in 5 minutes late with 8/10, then redone at 10/10; m5 never handed in.
        attempt("s-a", "p1", 10, NOW.minusHours(10));
        attempt("s-a", "p2", 10, NOW.minusHours(9));
        attempt("s-a", "p3", 9, NOW.minusHours(8));
        attempt("s-a", "x4", 8, NOW.minusMinutes(295)); // late, but inside the 15 minutes before MISSED
        attempt("s-a", "x4", 10, NOW.minusHours(3)); // a better retry: one REDO, run 2 (80% of the whole hand-in)
        for (String a : List.of("p1", "p2", "p3")) attempt("s-b", a, 4, NOW.minusHours(7));
        for (String a : List.of("p1", "p2", "p3")) attempt("s-h", a, 6, NOW.minusHours(7));
        entityManager.flush();
        // Students existed before the deadlines; Hạnh hides from the boards.
        jdbc.update("update lms_students set created_at = now() - interval '30 days' where tenant_id = ?", TENANT);
        jdbc.update("update lms_students set leaderboard_hidden = true where tenant_id = ? and id = 's-h'", TENANT);
    }

    @Test
    void handInsLateRedoAndMissedWriteTheLedgerAndTheMoves() {
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        StudentRankResponse rank = reader.myRank(TENANT, "usr-s-a");

        // Rules V3, no quiz in the curriculum (topic XP 100): ACCURACY is the topic XP times the accuracy gained over the best before,
        // plus the topic XP once more at the first 100%. From go 4 / 0 (20 minutes for 10 questions: no speed bonus): p1 100 + 100 + 20
        // ON_TIME = 220 -> go 3 / 20, p2 +220 -> go 2 / 40, p3 90 + 20 -> 150; x4 at 8/10 80 LATE -40 -> 190; its retry at 10/10 gains 0.2
        // of the topic and the first 100%: +120 and no ON_TIME or LATE on a redo -> go 1 / 110; m5 MISSED -100 -> go 1 / 10.
        assertThat(rank.tierKey()).isEqualTo("go");
        assertThat(rank.division()).isEqualTo(1);
        assertThat(rank.lp()).isEqualTo(10);
        assertThat(rank.inSeries()).isFalse();
        assertThat(rank.seriesGamesLeft()).isZero();
        assertThat(rank.season().key()).isEqualTo(Season.at(NOW.toInstant()).key());
        assertThat(rank.recentChanges()).hasSize(6);
        assertThat(rank.recentChanges().get(0).reasons()).containsExactly(new RankLpReasonResponse("MISSED", -100));
        assertThat(rank.recentChanges().get(0).assignmentTitle()).isEqualTo("Bài m5");
        assertThat(rank.recentChanges().get(1).reasons()).containsExactly(new RankLpReasonResponse("ACCURACY", 120));
        assertThat(rank.recentChanges().get(1).delta()).isEqualTo(120);
        // What the numbers came from, for the student's own check (no answer rows to count; V3 has no retry or tier percent).
        assertThat(rank.recentChanges().get(1)).extracting("kind", "run", "correctCount", "questionCount", "retryPct", "tierPct")
                .containsExactly("REDO", 2, null, null, null, null);
        assertThat(rank.recentChanges().get(2).reasons()).containsExactly(new RankLpReasonResponse("ACCURACY", 80), new RankLpReasonResponse("LATE", -40));
        assertThat(rank.recentChanges().get(2).delta()).isEqualTo(40);
        assertThat(rank.recentChanges().get(5).reasons()).containsExactly(new RankLpReasonResponse("ACCURACY", 200), new RankLpReasonResponse("ON_TIME", 20));
        assertThat(rank.pendingMove()).isNotNull();
        assertThat(rank.pendingMove().kind()).isEqualTo("PROMOTED");
        assertThat(rank.pendingMove().fromKey()).isEqualTo("go");
        assertThat(rank.pendingMove().toKey()).isEqualTo("go");
        assertThat(jdbc.queryForList("select tier_key from student_frame where tenant_id = ? and student_id = 's-a' order by tier_key", String.class, TENANT))
                .containsExactly("go");

        assertThat(reader.myHistory(TENANT, "usr-s-a").changes()).usingRecursiveComparison().isEqualTo(rank.recentChanges());

        // Seen once; a recompute keeps the ids, so the move stays seen. Written LP is final: archiving m5 changes nothing.
        assertThat(reader.acknowledgeMove(TENANT, "usr-s-a", rank.pendingMove().id())).isTrue();
        assertThat(reader.acknowledgeMove(TENANT, "usr-s-b", rank.pendingMove().id())).isFalse();
        assertThat(reader.myRank(TENANT, "usr-s-a").pendingMove()).isNull();
        jdbc.update("update lms_assignments set status = 'archived' where tenant_id = ? and id = 'm5'", TENANT);
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        StudentRankResponse again = reader.myRank(TENANT, "usr-s-a");
        assertThat(again.pendingMove()).isNull();
        assertThat(again.recentChanges()).usingRecursiveComparison().isEqualTo(rank.recentChanges());
    }

    /** #201: the topic of the class has two more assignments; the series moves only with the last of them, and keeps the win it had. */
    @Test
    void fromV7ASeriesGameIsTheWholeAssignedTopic() {
        OffsetDateTime day = OffsetDateTime.ofInstant(RankTopicGames.V7_START, ZoneOffset.ofHours(7));
        ranks.recompute(TENANT, "s-b", NOW.toInstant());
        jdbc.update("update student_rank set tier_key = 'bk', division = 1, lp = 1500, in_series = true, series_wins = 1, series_losses = 0 "
                + "where tenant_id = ? and student_id = 's-b'", TENANT);
        assignment("t1", LATER);
        assignment("t2", LATER);
        entityManager.flush();
        jdbc.update("update lms_assignments set created_at = ?, start_at = null where tenant_id = ? and id in ('t1', 't2')", NOW, TENANT);
        attempt("s-b", "t1", 10, day.plusHours(8));
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", day.plusHours(8).toInstant());
        String series = "select series_wins || '-' || series_losses from student_rank where tenant_id = ? and student_id = 's-b' and in_series";
        assertThat(jdbc.queryForList(series, String.class, TENANT)).as("t2 is still open").containsExactly("1-0");
        attempt("s-b", "t2", 6, day.plusHours(9));
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", day.plusHours(9).toInstant());
        assertThat(jdbc.queryForObject("select tier_key from student_rank where tenant_id = ? and student_id = 's-b'", String.class, TENANT))
                .as("the topic averages 8: the second win").isEqualTo("lb");
    }

    @Test
    void aReplayNeverRefoldsTheSeasonOrMovesTheRank() {
        Season season = Season.at(NOW.toInstant());
        job.replay(TENANT, season, NOW.toInstant());
        int lp = jdbc.queryForObject("select lp from student_rank where tenant_id = ? and student_id = 's-a' and season_key = ?",
                Integer.class, TENANT, season.key());
        // The ledger written under older rules gave 7 XP less than today's rules would: a replay leaves it as written.
        jdbc.update("""
                update student_rank_lp_change set delta = delta - 7 where id = (select id from student_rank_lp_change
                    where tenant_id = ? and student_id = 's-a' and kind = 'SUBMIT' order by at limit 1)
                """, TENANT);
        jdbc.update("delete from student_rank_replay where tenant_id = ?", TENANT);
        job.replay(TENANT, season, NOW.toInstant());

        assertThat(jdbc.queryForObject("select count(*) from student_rank_lp_change where tenant_id = ? and kind = 'RULES'",
                Integer.class, TENANT)).isZero();
        assertThat(jdbc.queryForObject("select lp from student_rank where tenant_id = ? and student_id = 's-a' and season_key = ?",
                Integer.class, TENANT, season.key())).isEqualTo(lp);
    }

    @Test
    void aTestNotReleasedYetKeepsItsResultOutOfTheStudentsOwnHistory() {
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        entityManager.flush();
        String handedIn = jdbc.queryForObject("select assignment_id from student_rank_lp_change where tenant_id = ? and student_id = 's-a' "
                + "and kind = 'SUBMIT' order by at desc limit 1", String.class, TENANT);
        jdbc.update("update lms_assignments set kind = 'testing', due_at = now() + interval '1 hour' where tenant_id = ? and id = ?", TENANT, handedIn);
        assertThat(reader.myHistory(TENANT, "usr-s-a").changes()).filteredOn(change -> handedIn.equals(change.assignmentId()))
                .isNotEmpty().allSatisfy(change -> {
                    assertThat(change.reasons()).isEmpty();
                    assertThat(change.correctCount()).isNull();
                    assertThat(change.questionCount()).isNull();
                });
        // The teacher sees everything, and so does the student once the window is over.
        assertThat(reader.history(TENANT, "s-a", null, true).changes()).filteredOn(change -> handedIn.equals(change.assignmentId()))
                .allSatisfy(change -> assertThat(change.reasons()).isNotEmpty());
        jdbc.update("update lms_assignments set due_at = now() - interval '2 minutes' where tenant_id = ? and id = ?", TENANT, handedIn);
        assertThat(reader.myHistory(TENANT, "usr-s-a").changes()).filteredOn(change -> handedIn.equals(change.assignmentId()))
                .allSatisfy(change -> assertThat(change.reasons()).isNotEmpty());
    }

    @Test
    void aRetryBelowTheBestIsListedWithZeroXp() {
        practiceQuiz();
        String worse = attempt("s-a", "p1", 6, NOW.minusHours(1));
        entityManager.flush();
        answers(worse, 6);
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        assertThat(reader.myRank(TENANT, "usr-s-a").recentChanges()).filteredOn(change -> change.delta() == 0).singleElement()
                .satisfies(change -> {
                    assertThat(change.reasons()).containsExactly(new RankLpReasonResponse("NOT_BETTER", 0));
                    assertThat(change).extracting("assignmentTitle", "run", "correctCount", "questionCount").containsExactly("Bài p1", 2, 6, 10);
                });
    }

    @Test
    void repeatedSelfStudyPaysOnlyWhatBeatsTheWeeksBestOfThePart() {
        practiceQuiz();
        practice("s-b", 1, 6, NOW.minusHours(6)); // topic XP 100 (module unknown): 60
        practice("s-b", 1, 6, NOW.minusHours(5)); // same score again: nothing
        practice("s-b", 1, 10, NOW.minusHours(4)); // 40 more, and 100 for the first 100%
        practice("s-b", 1, 10, NOW.minusHours(3)); // spamming a perfect part: nothing
        practice("s-b", 1, 10, NOW.minusHours(2));
        String noRows = practiceWithoutAnswers("s-b", 2, 7, NOW.minusHours(1)); // no answer rows: the score stands in
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", NOW.toInstant());
        assertThat(jdbc.queryForList("select delta from student_rank_lp_change where tenant_id = ? and student_id = 's-b' and kind = 'PRACTICE' order by at",
                Integer.class, TENANT)).containsExactly(60, 0, 140, 0, 0, 70);
        assertThat(kinds("s-b", noRows)).containsExactly("PRACTICE");
    }

    @Test
    void aTierChangeDropsTheChosenFrameEvenWhenTheNewFrameWasOpenBefore() {
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        var key = new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("t", TENANT).addValue("s", "s-a");
        for (String tier : List.of("sat", "go")) {
            jdbc.update("insert into student_frame (tenant_id, student_id, tier_key, unlocked_at, school_year) values (?, 's-a', ?, current_date, '2026') on conflict do nothing",
                    TENANT, tier);
        }
        jdbc.update("insert into student_frame_choice (tenant_id, student_id, tier_key) values (?, 's-a', 'go')", TENANT);
        var up = new RankEngine.Move("PROMOTED", "go", 1, "sat", 4, NOW.toInstant(), 0);
        ranks.settle(key, null, new RankEngine.Result(RankEngine.State.of("sat", 4, 0), List.of(), List.of(up), java.util.Set.of("sat"),
                RankEngine.Placement.NONE), NOW.toInstant());
        assertThat(jdbc.queryForObject("select count(*) from student_frame_choice where tenant_id = ?", Integer.class, TENANT)).isZero();
    }

    @Test
    void theXpPreviewFollowsV3ForAFirstHandInAndForARetry() {
        assignment("v1", LATER); // no hand-in yet: topic XP 100 (module unknown), speed and on-time on top
        assignment("v2", LATER);
        attempt("s-b", "v2", 6, NOW.minusHours(1)); // best 60%: a retry can still earn 100 * 0.4 + 100 at the first 100%
        assignment("v3", LATER);
        attempt("s-b", "v3", 10, NOW.minusHours(1)); // already 100%: nothing left to earn
        entityManager.flush();
        var first = reader.assignmentXpPreview(TENANT, "usr-s-b", "v1");
        var retry = reader.assignmentXpPreview(TENANT, "usr-s-b", "v2");
        var done = reader.assignmentXpPreview(TENANT, "usr-s-b", "v3");
        assertThat(first.counts()).isTrue();
        assertThat(first.accuracyXp()).isEqualTo(200);
        assertThat(first.maxXp()).isEqualTo(200 + first.speedXp() + first.deadlineXp());
        assertThat(retry.counts()).isTrue();
        assertThat(retry.maxXp()).isEqualTo(140);
        assertThat(retry.speedXp()).isZero();
        assertThat(done.counts()).isFalse();
        assertThat(done.maxXp()).isZero();
        assertThat(List.of(first.retryPct(), first.tierPct(), retry.retryPct(), retry.tierPct())).containsOnly(100);
    }

    @Test
    void aRedoAtTheSameScoreEarnsNothingUnderV3() {
        assignment("d1", LATER);
        attempt("s-b", "d1", 10, NOW.minusDays(1)); // perfect first hand-in yesterday
        attempt("s-b", "d1", 10, NOW.minusHours(2)); // today's first redo, same score: V3 pays only what was gained, nothing
        attempt("s-b", "d1", 10, NOW.minusHours(1)); // today's second redo: nothing either
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", NOW.toInstant());
        // V3 pays only the accuracy gained over the best before, so a redo at the same score earns 0 (the daily rule ended at V3_START).
        assertThat(reader.myRank(TENANT, "usr-s-b").recentChanges()).filteredOn(change -> "Bài d1".equals(change.assignmentTitle())
                && "REDO".equals(change.kind())).extracting(change -> change.run() + ":" + change.delta())
                .containsExactlyInAnyOrder("2:0", "3:0");
        // Coins keep the old rule: only a redo above the all-time best pays.
        wallets.myWallet(TENANT, "usr-s-b");
        assertThat(walletRows("s-b")).extracting(row -> row.get("kind")).doesNotContain("REDO");
    }

    @Test
    void aRedoAfterAHandInBelowHalfIsPaidFromZeroUnderV6() {
        OffsetDateTime v6 = OffsetDateTime.ofInstant(RankTopicXp.V6_START, NOW.getOffset());
        assignment("w1", v6.plusDays(10)); // both hand-ins under v6: 4/10 earned nothing, so 8/10 pays all of its 80
        attempt("s-b", "w1", 4, v6.plusHours(1));
        attempt("s-b", "w1", 8, v6.plusHours(2));
        assignment("w2", v6.plusDays(10)); // the 4/10 of the day before v6 was paid: the redo pays the other 40 only
        attempt("s-b", "w2", 4, v6.minusHours(2));
        attempt("s-b", "w2", 8, v6.plusHours(3));
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", v6.plusHours(4).toInstant());
        assertThat(jdbc.queryForList("select assignment_id || ':' || kind || ':' || delta from student_rank_lp_change "
                + "where tenant_id = ? and student_id = 's-b' and assignment_id in ('w1', 'w2')", String.class, TENANT))
                .containsExactlyInAnyOrder("w1:SUBMIT:0", "w1:REDO:80", "w2:SUBMIT:60", "w2:REDO:40");
    }

    @Test
    void aHandInWithMoreThanHalfWrongDoesNotWarmTheEgg() {
        OffsetDateTime day = OffsetDateTime.ofInstant(PetEngine.SHARED_CAP_START, NOW.getOffset()).plusHours(8);
        pets.myPet(TENANT, "usr-s-b");
        for (int i = 0; i < 2; i++) assignment("half" + i, day.plusDays(5));
        attempt("s-b", "half0", 4, day);
        attempt("s-b", "half1", 5, day.plusHours(1));
        entityManager.flush();
        pets.myPet(TENANT, "usr-s-b");
        assertThat(jdbc.queryForList("select assignment_id || ':' || warmth_delta from student_pet_ledger where tenant_id = ? and student_id = 's-b' "
                + "and assignment_id in ('half0', 'half1') order by assignment_id", String.class, TENANT)).containsExactly("half0:0", "half1:1");
    }

    @Test
    void theDailyWarmthCapHoldsForAssignmentsAcrossCalls() {
        OffsetDateTime day = OffsetDateTime.ofInstant(PetEngine.SHARED_CAP_START, NOW.getOffset()).plusHours(8);
        int before = pets.myPet(TENANT, "usr-s-b").warmth();
        for (int i = 0; i < 2; i++) {
            assignment("cap" + i, day.plusDays(5));
            attempt("s-b", "cap" + i, 6, day.plusHours(i));
        }
        entityManager.flush();
        int streak = pets.myPet(TENANT, "usr-s-b").warmth() - before - 2; // 1 when the day keeps the streak
        for (int i = 2; i < 5; i++) {
            assignment("cap" + i, day.plusDays(5));
            attempt("s-b", "cap" + i, 6, day.plusHours(i));
        }
        entityManager.flush();
        assertThat(pets.myPet(TENANT, "usr-s-b").warmth()).isEqualTo(before + 3 + streak);
    }

    @Test
    void decemberRedosThePastRulePaidZeroAreMadeUpOnce() {
        Season season = Season.at(NOW.toInstant());
        OffsetDateTime first = OffsetDateTime.of(2026, 12, 9, 10, 0, 0, 0, NOW.getOffset());
        assumeTrue(!first.toInstant().isBefore(season.countedFrom().toInstant()), "needs 9/12 inside the counted season");
        assignment("r1", LATER);
        attempt("s-b", "r1", 10, first); // perfect first hand-in
        attempt("s-b", "r1", 10, first.plusDays(1)); // the day's first redo at the same score: the past rule paid 0, now owed
        attempt("s-b", "r1", 10, first.plusDays(1).plusHours(1)); // the day's second redo: owed nothing
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", NOW.toInstant());

        int made = ranks.backfillRedos(TENANT, "s-b", season);
        assertThat(made).isPositive();
        assertThat(jdbc.queryForList(
                "select delta, run_no from student_rank_lp_change where tenant_id = ? and student_id = 's-b' and kind = 'REDO_BACKFILL'", TENANT))
                .extracting(row -> row.get("delta") + ":" + row.get("run_no")).containsExactly(made + ":1");
        assertThat(ranks.backfillRedos(TENANT, "s-b", season)).isZero(); // once only
    }

    @Test
    void theReplayMarkerCommitsOnItsOwn() throws NoSuchMethodException {
        // This class runs inside a test transaction, so it cannot see the rollback: the pool has auto-commit off and a marker
        // written outside a transaction was dropped on prod, replaying every student every 15 minutes.
        assertThat(StudentRankService.class.getMethod("markReplayed", String.class, String.class, Season.class, int.class)
                .isAnnotationPresent(Transactional.class)).isTrue();
    }

    @Test
    void theSweepFindsMissedDeadlinesAndTheReplayIsIdempotent() {
        Season season = Season.at(NOW.toInstant());
        assertThat(ranks.pending(TENANT, season, NOW.toInstant(), StudentRankJob.SWEEP_DAYS)).containsExactlyInAnyOrder("s-a", "s-b", "s-h");

        assertThat(job.replay(TENANT, season, NOW.toInstant())).isEqualTo(3);
        List<Map<String, Object>> first = ledger();
        assertThat(job.replay(TENANT, season, NOW.toInstant())).isEqualTo(3);
        assertThat(ledger()).isEqualTo(first);
        assertThat(jdbc.queryForObject("select students from student_rank_replay where tenant_id = ? and name = ?", Integer.class,
                TENANT, StudentRankJob.REPLAY)).isEqualTo(3);
        assertThat(ranks.pending(TENANT, season, NOW.toInstant(), StudentRankJob.SWEEP_DAYS)).isEmpty();
        // The replay also opened the wallet of each student with a hand-in; the wallet replay covers every student and marks it.
        assertThat(jdbc.queryForObject("select count(*) from student_wallet where tenant_id = ?", Integer.class, TENANT)).isGreaterThanOrEqualTo(3);
        int students = jdbc.queryForObject("select count(*) from lms_students where tenant_id = ?", Integer.class, TENANT);
        assertThat(job.replayWallets(TENANT, season)).isEqualTo(students);
        assertThat(jdbc.queryForObject("select count(*) from student_wallet where tenant_id = ?", Integer.class, TENANT)).isEqualTo(students);
        assertThat(jdbc.queryForObject("select students from student_rank_replay where tenant_id = ? and name = ?", Integer.class,
                TENANT, StudentRankJob.WALLET_REPLAY)).isEqualTo(students);

        // Bình: three 4/10 on time (40 + 20 each) -> go 4 / 180; x4 MISSED -> 80; m5 MISSED stops at the go 4 floor.
        StudentRankResponse binh = reader.myRank(TENANT, "usr-s-b");
        assertThat(binh.tierKey()).isEqualTo("go");
        assertThat(binh.lp()).isZero();
        assertThat(binh.recentChanges().get(0).delta()).isEqualTo(-100);
    }

    @Test
    void aHandInAwaitingReviewCountsOnceGradedAndLateComesFromTheDueDate() {
        assignment("r6", NOW.minusHours(1));
        assignment("e7", NOW.plusDays(1));
        String review = attempt("s-a", "r6", 7, NOW.minusMinutes(90));
        String early = attempt("s-a", "e7", 7, NOW.minusMinutes(30));
        entityManager.flush();
        jdbc.update("update lms_attempts set status = 'needs_review' where id = ?", review);
        jdbc.update("update lms_attempts set late = true where id = ?", early);

        // Awaiting review: neither a SUBMIT nor a MISSED for r6.
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        assertThat(kinds("s-a", "r6")).isEmpty();
        // The late flag is ignored: e7 was handed in before its due date.
        assertThat(jdbc.queryForObject("select reasons from student_rank_lp_change where tenant_id = ? and student_id = 's-a' and assignment_id = 'e7'",
                String.class, TENANT)).doesNotContain("LATE");

        jdbc.update("update lms_attempts set status = 'graded' where id = ?", review);
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        assertThat(kinds("s-a", "r6")).containsExactly("SUBMIT");
    }

    @Test
    void theSweepFindsARedoOfOldWorkAndAPracticeRunTheHooksMissed() {
        practiceQuiz();
        assignment("old", LATER);
        attempt("s-a", "old", 4, NOW.minusDays(4));
        String redo = attempt("s-a", "old", 9, NOW.minusHours(1)); // the first run is outside the day the sweep looks at
        practice("s-b", 1, 4, NOW.minusDays(4));
        practice("s-b", 1, 9, NOW.minusHours(1));
        Season season = Season.at(NOW.toInstant());
        for (String student : List.of("s-a", "s-b", "s-h")) ranks.recompute(TENANT, student, NOW.toInstant());
        assertThat(ranks.pending(TENANT, season, NOW.toInstant(), StudentRankJob.DAY_SWEEP_DAYS)).isEmpty();

        assertThat(jdbc.update("delete from student_rank_lp_change where tenant_id = ? and attempt_id = ?", TENANT, redo)).isOne();
        assertThat(ranks.pending(TENANT, season, NOW.toInstant(), StudentRankJob.DAY_SWEEP_DAYS)).containsExactly("s-a");

        assertThat(jdbc.update("delete from student_rank_lp_change where tenant_id = ? and student_id = 's-b' and kind = 'PRACTICE' and at > ?",
                TENANT, NOW.minusDays(1))).isOne();
        assertThat(ranks.pending(TENANT, season, NOW.toInstant(), StudentRankJob.DAY_SWEEP_DAYS)).containsExactlyInAnyOrder("s-a", "s-b");
    }

    @Test
    void aStudentAssignedAfterTheDeadlineIsNotMissed() {
        student("s-n", "Nam");
        entityManager.flush();
        jdbc.update("update lms_students set created_at = ? where tenant_id = ? and id = 's-n'", NOW.minusHours(1), TENANT);
        assertThat(ranks.pending(TENANT, Season.at(NOW.toInstant()), NOW.toInstant(), StudentRankJob.SWEEP_DAYS)).doesNotContain("s-n");
        ranks.recompute(TENANT, "s-n", NOW.toInstant());
        assertThat(jdbc.queryForObject("select count(*) from student_rank_lp_change where tenant_id = ? and student_id = 's-n'",
                Integer.class, TENANT)).isZero();
    }

    @Test
    void challengerHasExactlyTenSeatsEvenWithTies() {
        Season season = Season.at(NOW.toInstant());
        for (int i = 0; i < 11; i++) student("s-c" + i, "Cao " + i);
        entityManager.flush();
        for (int i = 0; i < 11; i++) {
            jdbc.update("insert into student_rank (tenant_id, student_id, season_key, tier_key, lp) values (?, ?, ?, 'ct', 300)",
                    TENANT, "s-c" + i, season.key());
        }
        List<RankBoardEntryResponse> board = reader.gradeRankBoard(TENANT, "usr-s-c0", null, null);
        assertThat(board).hasSize(11).allMatch(entry -> entry.rank() == 1);
        assertThat(board).filteredOn(RankBoardEntryResponse::challenger).hasSize(10);
        assertThat(board.getLast().studentId()).isEqualTo("s-c9"); // ties broken by student id: "s-c10" sorts before "s-c2"
    }

    @Test
    void daiCaoThuHoldsTheSeats11To50AlsoOnTheClassBoard() {
        Season season = Season.at(NOW.toInstant());
        for (int i = 10; i < 61; i++) student("s-c" + i, "Cao " + i);
        entityManager.flush();
        for (int i = 10; i < 61; i++) { // s-c10 is seat 1, s-c60 seat 51
            jdbc.update("insert into student_rank (tenant_id, student_id, season_key, tier_key, lp) values (?, ?, ?, 'ct', ?)",
                    TENANT, "s-c" + i, season.key(), 1000 - i);
        }
        for (String scope : new String[] {null, "CLASS"}) {
            List<RankBoardEntryResponse> board = reader.gradeRankBoard(TENANT, "usr-s-c60", 200, scope);
            assertThat(board).filteredOn(RankBoardEntryResponse::grandmaster).hasSize(40)
                    .first().extracting(RankBoardEntryResponse::studentId).isEqualTo("s-c20");
            assertThat(board.getLast()).extracting(RankBoardEntryResponse::studentId, RankBoardEntryResponse::challenger,
                    RankBoardEntryResponse::grandmaster).containsExactly("s-c60", false, false);
        }
        assertThat(reader.myRank(TENANT, "usr-s-c20").grandmaster()).isTrue();
        assertThat(reader.myRank(TENANT, "usr-s-c19").grandmaster()).isFalse();
    }

    @Test
    void aDueTimePulledForwardAfterTheHandInTakesNoXp() {
        // x4 was in time when An handed it in; the teacher moved the due time before it afterwards.
        jdbc.update("update lms_attempts set late = false where tenant_id = ? and student_id = 's-a' and assignment_id = 'x4'", TENANT);

        ranks.recompute(TENANT, "s-a", NOW.toInstant());

        assertThat(jdbc.queryForList("select reasons from student_rank_lp_change where tenant_id = ? and student_id = 's-a' and assignment_id = 'x4'",
                String.class, TENANT)).isNotEmpty().noneMatch(reasons -> reasons.contains("LATE"));
    }

    @Test
    void theEggWarmsWithEveryHandInAndAHatchedPetAddsItsBonusToTheRank() {
        // Bình: three on-time 4/10 hand-ins within a day of the assignment opening (1 degree and 2 seeds each, one streak
        // day), then x4 and m5 MISSED (nothing on an egg).
        StudentPetResponse egg = pets.myPet(TENANT, "usr-s-b");
        assertThat(egg).extracting(StudentPetResponse::warmth, StudentPetResponse::hatched, StudentPetResponse::seeds, StudentPetResponse::streak,
                StudentPetResponse::hatchWarmth, StudentPetResponse::firstPick).containsExactly(3, false, 6, 1, 20, true);
        assertThat(egg.recent()).hasSize(5);
        assertThat(egg.streakDays()).hasSize(1);

        // An's PET hatched long ago. b8 (10/10, on time, early): +200 ACCURACY (V3: topic 100 + 100 at the first 100%) +20 ON_TIME and 5% of 220 at stage 2 (58 EXP by then).
        assignment("b8", NOW.plusDays(2));
        attempt("s-a", "b8", 10, NOW.minusHours(6));
        entityManager.flush();
        jdbc.update("insert into student_pet (tenant_id, student_id, warmth, hatched_at, fed_at) values (?, 's-a', 30, ?, ?)", TENANT,
                NOW.minusDays(30), NOW.minusDays(30));
        ranks.recompute(TENANT, "s-a", NOW.toInstant());
        assertThat(jdbc.queryForObject("select reasons from student_rank_lp_change where tenant_id = ? and student_id = 's-a' and assignment_id = 'b8'",
                String.class, TENANT)).isEqualTo("ACCURACY:200,ON_TIME:20,PET_BONUS:11");
        // EXP is the first hand-in's score x 2: p1 20, p2 20, p3 18, b8 20 and x4 16; then m5 MISSED makes it sad.
        StudentPetResponse pet = pets.myPet(TENANT, "usr-s-a");
        assertThat(pet).extracting(StudentPetResponse::stage, StudentPetResponse::sad, StudentPetResponse::bonusPct, StudentPetResponse::seeds,
                StudentPetResponse::fullness).containsExactly(2, true, 0, 12, 100); // 94 EXP: stage 2 from 50
        assertThat(pet.growth()).isEqualTo(94);

        // BUG-097: the first pick is one of the four starters.
        assertThatThrownBy(() -> pets.choose(TENANT, "usr-s-a", "robot", null)).hasMessageContaining("species");
        assertThatThrownBy(() -> pets.choose(TENANT, "usr-s-a", "cu", null)).hasMessageContaining("species");
        assertThatThrownBy(() -> pets.choose(TENANT, "usr-s-a", null, null)).hasMessageContaining("species");
        assertThat(pets.choose(TENANT, "usr-s-a", "hotrang", "  Cú ")).extracting(StudentPetResponse::species, StudentPetResponse::name,
                StudentPetResponse::firstPick).containsExactly("hotrang", "Cú", false);
        assertThatThrownBy(() -> pets.choose(TENANT, "usr-s-a", "meo", null)).hasMessageContaining("already");
        assertThatThrownBy(() -> pets.choose(TENANT, "usr-s-b", "hotrang", null)).hasMessageContaining("not hatched");
        // A species cleared by V232: choosing again keeps the name.
        jdbc.update("update student_pet set species = null where tenant_id = ? and student_id = 's-a'", TENANT);
        assertThat(pets.choose(TENANT, "usr-s-a", "sutu", null)).extracting(StudentPetResponse::species, StudentPetResponse::name)
                .containsExactly("sutu", "Cú");
        // A seed: +25% up to 100, no growth.
        jdbc.update("update student_pet set fullness = 80 where tenant_id = ? and student_id = 's-a'", TENANT);
        StudentPetResponse fed = pets.feed(TENANT, "usr-s-a");
        assertThat(fed).extracting(StudentPetResponse::fullness, StudentPetResponse::seeds, StudentPetResponse::growth)
                .containsExactly(100, 11, pet.growth());
        assertThat(fed.recent().getFirst().kind()).isEqualTo("FEED");

        // A later egg's species is drawn on the server from its element and rarity; the client's species is ignored.
        jdbc.update("update student_pet set species = null, egg_element = 'sam', egg_rarity = 'A' where tenant_id = ? and student_id = 's-a'", TENANT);
        assertThat(pets.choose(TENANT, "usr-s-a", "kylan", null).species()).isEqualTo("hotrang");
    }

    /** An's PET with every earlier fact written, {@code fullness} full and settled up to {@code settled}. */
    private void hatchedPet(int fullness, java.time.LocalDate settled) {
        jdbc.update("insert into student_pet (tenant_id, student_id, warmth, hatched_at, species) values (?, 's-a', 30, ?, 'hotrang')", TENANT,
                NOW.minusDays(30));
        pets.myPet(TENANT, "usr-s-a");
        jdbc.update("update student_pet set fullness = ?, sad = false, seeds = 3, hungry_days = 0, hunger_day = ? where tenant_id = ? "
                + "and student_id = 's-a'", fullness, settled, TENANT);
    }

    private void openedAt(String assignmentId, OffsetDateTime at) {
        entityManager.flush();
        jdbc.update("update lms_assignments set start_at = ? where id = ?", at, assignmentId);
    }

    @Test
    void feedingTakesYesterdaysHungerFirstSoTheFullnessShownDoesNotDropAfterwards() {
        // The page was open since yesterday: nothing has settled that day, which ended with open work.
        hatchedPet(80, NOW.toLocalDate().minusDays(2));
        assignment("open", LATER);
        openedAt("open", NOW.minusDays(1));

        StudentPetResponse fed = pets.feed(TENANT, "usr-s-a");

        assertThat(fed).extracting(StudentPetResponse::fullness, StudentPetResponse::seeds).containsExactly(85, 2);
        assertThat(pets.myPet(TENANT, "usr-s-a").fullness()).isEqualTo(85);
        // The student sees what took it: one row for the day, written once.
        assertThat(fed.recent().stream().filter(e -> "HUNGER".equals(e.kind())).map(e -> e.at().substring(0, 10)))
                .containsExactly(NOW.toLocalDate().minusDays(1).toString());
    }

    @Test
    void aMissedDueDayCostsFullnessOnce() {
        hatchedPet(80, NOW.toLocalDate().minusDays(2));
        assignment("gone", NOW.minusDays(1).withHour(20));
        openedAt("gone", NOW.minusDays(1).withHour(8));

        StudentPetResponse pet = pets.myPet(TENANT, "usr-s-a");

        assertThat(pet).extracting(StudentPetResponse::fullness, StudentPetResponse::sad).containsExactly(60, true);
    }

    @Test
    void theTopPlayerOfAMatchOfPhoTriThucEarnsAGemAndAClassGivesTenAWeek() {
        int binh = wallets.myWallet(TENANT, "usr-s-b").gems();
        int an = wallets.myWallet(TENANT, "usr-s-a").gems();
        // Monday to Tuesday of one week: Bình tops eleven matches, then An tops one. Only the class's first ten pay.
        for (int i = 11; i >= 1; i--) townRoom("town-" + i, NOW.minusMinutes(10L * i), "usr-s-b", "usr-s-a");
        townRoom("town-late", NOW.minusMinutes(1), "usr-s-a", "usr-s-b");
        // The week before has its own ten.
        townRoom("town-before", NOW.minusDays(5), "usr-s-a", "usr-s-b");
        assertThat(wallets.myWallet(TENANT, "usr-s-b").gems()).isEqualTo(binh + 10);
        assertThat(wallets.myWallet(TENANT, "usr-s-b").gems()).isEqualTo(binh + 10); // a second read pays nothing again
        assertThat(wallets.myWallet(TENANT, "usr-s-a").gems()).isEqualTo(an + 1);
    }

    private void townRoom(String id, OffsetDateTime endedAt, String top, String second) {
        jdbc.update("""
                insert into game_room (id, tenant_id, game_type, join_code, quiz_version_id, class_id, host_user_id, status,
                    duration_minutes, question_count, created_at, ended_at, mode)
                values (?, ?, 'TOWN', 'CODE', 'qv', ?, 'usr-teacher-rank', 'ENDED', 15, 10, ?, ?, 'GROUP')
                """, id, TENANT, CLASS_ID, endedAt, endedAt);
        String player = "insert into game_player (room_id, user_id, display_name, correct_count, score, rank, team_no) values (?, ?, ?, 3, ?, ?, 1)";
        jdbc.update(player, id, top, top, 900, 1);
        jdbc.update(player, id, second, second, 700, 2);
    }

    @Test
    void boughtEggsFillTheSlotsEveryHatchedPetIsKeptAndAStarvedPetSleepsUntilAHandIn() {
        pets.myPet(TENANT, "usr-s-b"); // an unhatched first egg takes one of the five slots
        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet set coins = 1300, gems = 5 where tenant_id = ? and student_id = 's-b'", TENANT);
        assertThatThrownBy(() -> wallets.buyEgg(TENANT, "usr-s-b", "egg_s")).hasMessageContaining("Unknown");
        PetEggResponse epic = wallets.buyEgg(TENANT, "usr-s-b", "egg_a");
        assertThat(epic).extracting(PetEggResponse::rarity, PetEggResponse::need, PetEggResponse::warmth, PetEggResponse::element, PetEggResponse::climbs)
                .containsExactly("A", 40, 0, "", false);
        assertThatThrownBy(() -> wallets.buyEgg(TENANT, "usr-s-b", "egg_a")).hasMessageContaining("Not enough");
        assertThatThrownBy(() -> pets.incubateEgg(TENANT, "usr-s-b", epic.id())).hasMessageContaining("first");
        assertThatThrownBy(() -> wallets.buyEgg(TENANT, "usr-s-b", "egg_week")).hasMessageContaining("Unknown");
        PetEggResponse rare = wallets.buyEgg(TENANT, "usr-s-b", "egg_b");
        assertThat(rare).extracting(PetEggResponse::element, PetEggResponse::rarity).containsExactly("", "B");
        assertThat(wallets.myWallet(TENANT, "usr-s-b")).extracting(StudentWalletResponse::coins, StudentWalletResponse::gems).containsExactly(400, 0);

        // The companion hatched: the degrees now go to the incubating egg, whichever the student picked last.
        jdbc.update("update student_pet set hatched_at = now(), species = 'sutu', name = 'Na', growth = 300 where tenant_id = ? and student_id = 's-b'", TENANT);
        pets.incubateEgg(TENANT, "usr-s-b", rare.id());
        pets.incubateEgg(TENANT, "usr-s-b", epic.id());
        assertThatThrownBy(() -> pets.incubateEgg(TENANT, "usr-s-a", epic.id())).hasMessageMatching(".*(first|not found).*");
        assignment("w9", NOW.plusDays(2));
        attempt("s-b", "w9", 7, NOW.minusMinutes(20));
        entityManager.flush();
        assertThat(pets.myPet(TENANT, "usr-s-b").eggs()).extracting(PetEggResponse::rarity, PetEggResponse::warmth, PetEggResponse::incubating)
                .containsExactlyInAnyOrder(tuple("A", 1, true), tuple("B", 0, false));
        assertThat(pets.myPet(TENANT, "usr-s-b").eggs()).extracting(PetEggResponse::warmth).containsExactlyInAnyOrder(1, 0); // once

        assertThatThrownBy(() -> pets.openEgg(TENANT, "usr-s-b", epic.id(), null)).hasMessageContaining("not ready");
        jdbc.update("update student_pet_egg set warmth = need where tenant_id = ?", TENANT);
        StudentPetResponse opened = pets.openEgg(TENANT, "usr-s-b", epic.id(), " Bơ ");
        assertThat(opened.eggs()).hasSize(1);
        assertThat(opened.restingPet()).extracting("name", "growth", "stage").containsExactly("Bơ", 0, 1);
        assertThat(PetEngine.TIERS.get("A")).contains(opened.restingPet().species());
        // Shown beside the companion, under its egg's id; the next one finds two on screen and stays hidden.
        assertThat(opened.shown()).isTrue();
        assertThat(opened.kept()).extracting("id", "shown").containsExactly(tuple(epic.id(), true));
        StudentPetResponse third = pets.openEgg(TENANT, "usr-s-b", rare.id(), "Mun");
        assertThat(third.eggs()).isEmpty();
        assertThat(third.kept()).extracting("id", "shown").containsExactlyInAnyOrder(tuple(epic.id(), true), tuple(rare.id(), false));
        assertThatThrownBy(() -> pets.show(TENANT, "usr-s-b", rare.id(), true)).hasMessageContaining("already shown");
        assertThatThrownBy(() -> pets.show(TENANT, "usr-s-a", rare.id(), true)).hasMessageContaining("not found");
        assertThatThrownBy(() -> pets.raisePet(TENANT, "usr-s-a", rare.id())).hasMessageMatching(".*(first|not found).*");
        assertThat(pets.show(TENANT, "usr-s-b", null, false).shown()).isFalse();
        assertThat(pets.show(TENANT, "usr-s-b", rare.id(), true).kept()).extracting("shown").containsOnly(true);
        assertThat(pets.show(TENANT, "usr-s-b", rare.id(), true).kept()).hasSize(2); // a repeat changes nothing
        assertThatThrownBy(() -> pets.show(TENANT, "usr-s-b", null, true)).hasMessageContaining("already shown");
        // Raising a hidden PET shows it; the shown companion before it steps off when two are on screen.
        pets.show(TENANT, "usr-s-b", rare.id(), false);
        pets.show(TENANT, "usr-s-b", null, true);
        StudentPetResponse raised = pets.raisePet(TENANT, "usr-s-b", rare.id());
        assertThat(raised).extracting(StudentPetResponse::name, StudentPetResponse::shown).containsExactly("Mun", true);
        assertThat(raised.kept()).extracting("name", "shown").containsExactlyInAnyOrder(tuple("Bơ", true), tuple("Na", false));
        String na = raised.kept().stream().filter(k -> "Na".equals(k.name())).findFirst().orElseThrow().id();
        assertThat(pets.raisePet(TENANT, "usr-s-b", na)).extracting(StudentPetResponse::name, StudentPetResponse::growth)
                .containsExactly("Na", opened.growth());
        jdbc.update("delete from student_pet_kept where tenant_id = ? and name = 'Mun'", TENANT);
        jdbc.update("delete from student_pet_species where tenant_id = ? and student_id = 's-b' and species <> ?", TENANT,
                opened.restingPet().species());

        StudentPetResponse swapped = pets.swap(TENANT, "usr-s-b");
        assertThat(swapped).extracting(StudentPetResponse::name, StudentPetResponse::growth).containsExactly("Bơ", 0);
        assertThat(swapped.restingPet()).extracting("species", "name", "growth").containsExactly("sutu", "Na", opened.growth());

        // Three hungry days at 0%: Bơ sleeps and keeps its place (owner 24/12/2026: a PET no longer leaves).
        jdbc.update("update student_pet set hungry_days = 3, fullness = 0, hunger_day = current_date - 5, streak_day = ? "
                + "where tenant_id = ? and student_id = 's-b'", NOW.toLocalDate().minusDays(10), TENANT);
        StudentPetResponse asleep = pets.myPet(TENANT, "usr-s-b");
        assertThat(asleep).extracting(StudentPetResponse::name, StudentPetResponse::leftPet).containsExactly("Bơ", null);
        assertThat(asleep.hungryDays()).isGreaterThanOrEqualTo(PetEngine.SLEEP_AFTER_DAYS);
        assertThat(asleep.restingPet().name()).isEqualTo("Na");
        // The next hand-in wakes it; ten days after the last one, it also brings the comeback egg into a free slot.
        assignment("w10", NOW.plusDays(2));
        attempt("s-b", "w10", 8, NOW.minusMinutes(5));
        entityManager.flush();
        StudentPetResponse awake = pets.myPet(TENANT, "usr-s-b");
        assertThat(awake).extracting(StudentPetResponse::name, StudentPetResponse::hungryDays, StudentPetResponse::fullness)
                .containsExactly("Bơ", 0, PetEngine.WAKE_FULLNESS);
        assertThat(awake.eggs()).hasSize(1);
        assertThat(awake.recent()).extracting("kind").contains("GIFT");
        assertThat(pets.myPet(TENANT, "usr-s-b").eggs()).hasSize(1); // once
        assertThat(awake.collected()).containsExactly(awake.species());
    }

    @Test
    void theComebackHandInThatHatchesTheFirstEggFreesItsSlotForTheGift() {
        pets.myPet(TENANT, "usr-s-b");
        for (String id : List.of("gift-1", "gift-2", "gift-3", "gift-4")) {
            jdbc.update("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need) values (?, ?, 's-b', 'gio', 'C', 60)", id, TENANT);
        }
        jdbc.update("update student_pet set warmth = 19, streak_day = ? where tenant_id = ? and student_id = 's-b'",
                NOW.toLocalDate().minusDays(10), TENANT);
        assignment("w11", NOW.plusDays(2));
        attempt("s-b", "w11", 8, NOW.minusMinutes(5));
        entityManager.flush();

        StudentPetResponse back = pets.myPet(TENANT, "usr-s-b");
        assertThat(back.hatched()).isTrue();
        assertThat(back.recent()).extracting("kind").contains("GIFT");
        assertThat(back.eggs()).hasSize(5);
    }

    @Test
    void eggEventsChangeTheEggsAndNeverTheRankXp() {
        String from = NOW.minusHours(8).toString();
        String to = NOW.plusHours(1).toString();
        settings.saveEvent(TENANT, "admin", "speed", "Ấp nhanh", null, from, to, 2.0, "EGG_SPEED", null);
        settings.saveEvent(TENANT, "admin", "legend-2", "Huyền thoại x2", null, from, to, 2.0, "EGG_LEGEND", null);
        settings.saveEvent(TENANT, "admin", "legend-3", "Huyền thoại x3", null, from, to, 3.0, "EGG_LEGEND", null);
        settings.saveEvent(TENANT, "admin", "legend-over", "Đã hết", null, from, NOW.minusHours(1).toString(), 3.0, "EGG_LEGEND", null);

        // Bình's three 4/10 hand-ins, 7 hours ago: 3 degrees, twice the warmth.
        assertThat(pets.myPet(TENANT, "usr-s-b").warmth()).isEqualTo(6);
        ranks.recompute(TENANT, "s-b", NOW.toInstant());
        String reasons = "select string_agg(reasons, ',') from student_rank_lp_change where tenant_id = ? and student_id = ?";
        assertThat(jdbc.queryForObject(reasons, String.class, TENANT, "s-b")).contains("ACCURACY").doesNotContain("EVENT_BONUS");

        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet set coins = 900 where tenant_id = ? and student_id = 's-b'", TENANT);
        PetEggResponse random = wallets.buyEgg(TENANT, "usr-s-b", "egg_random");
        PetEggResponse common = wallets.buyEgg(TENANT, "usr-s-b", "egg_c");
        String legend = "select legend_event_id from student_pet_egg where id = ?";
        assertThat(jdbc.queryForObject(legend, String.class, random.id())).isEqualTo("legend-3");
        assertThat(jdbc.queryForObject(legend, String.class, common.id())).isNull();
        // The common egg costs less than the random one (erg-system#331): 900 - 400 - 250.
        assertThat(jdbc.queryForObject("select coins from student_wallet where tenant_id = ? and student_id = 's-b'", Integer.class, TENANT)).isEqualTo(250);

        // An event without a kind is an XP one, as before.
        assertThat(settings.saveEvent(TENANT, "admin", "xp", "XP x2", null, from, to, 2.0, null, null).kind()).isEqualTo("XP");
        ranks.recompute(TENANT, "s-h", NOW.toInstant());
        assertThat(jdbc.queryForObject(reasons, String.class, TENANT, "s-h")).contains("EVENT_BONUS");
    }

    @Test
    void anEggKeepsTheSpeciesItWasBoughtWithAndTheEventSpeciesIsValidated() {
        String from = NOW.minusHours(1).toString();
        String to = NOW.plusHours(1).toString();
        assertThatThrownBy(() -> settings.saveEvent(TENANT, "admin", null, "x", null, from, to, 2.0, "EGG_SPECIES", null)).hasMessageContaining("species");
        assertThatThrownBy(() -> settings.saveEvent(TENANT, "admin", null, "x", null, from, to, 2.0, "EGG_SPECIES", "robot")).hasMessageContaining("species");
        assertThatThrownBy(() -> settings.saveEvent(TENANT, "admin", null, "x", null, from, to, 2.0, "EGG_SPEED", "cuuvi")).hasMessageContaining("species");
        assertThatThrownBy(() -> settings.saveEvent(TENANT, "admin", null, "x", null, from, to, 2.0, "OTHER", null)).hasMessageContaining("kind");
        settings.saveEvent(TENANT, "admin", "fox", "Cửu vĩ", null, from, to, 2.0, "EGG_SPECIES", "cuuvi");
        settings.saveEvent(TENANT, "admin", "fox-3", "Cửu vĩ", null, from, to, 3.0, "EGG_SPECIES", "cuuvi");
        // A client that does not know kinds edits the title: the kind and the species stay.
        assertThat(settings.saveEvent(TENANT, "admin", "fox", "Tên mới", null, from, to, 2.0, null, null))
                .extracting("title", "kind", "species").containsExactly("Tên mới", "EGG_SPECIES", "cuuvi");
        assertThat(reader.events(TENANT, false)).extracting("id", "kind", "species")
                .containsExactlyInAnyOrder(tuple("fox", "EGG_SPECIES", "cuuvi"), tuple("fox-3", "EGG_SPECIES", "cuuvi"));

        pets.myPet(TENANT, "usr-s-b");
        jdbc.update("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, warmth) values ('full', ?, 's-b', 'lua', 'S', 100, 100)", TENANT);
        assertThat(pets.openEgg(TENANT, "usr-s-b", "full", null).restingPet().species()).isIn("cuuvi", "phuonghoang"); // stored before V255

        jdbc.update("delete from student_pet_kept where tenant_id = ?", TENANT);
        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet set coins = 900 where tenant_id = ? and student_id = 's-b'", TENANT);
        PetEggResponse bought = wallets.buyEgg(TENANT, "usr-s-b", "egg_c");
        String inside = jdbc.queryForObject("select species from student_pet_egg where id = ?", String.class, bought.id());
        assertThat(PetEngine.TIERS.get("C")).contains(inside);
        assertThat(bought.element()).isEmpty();
        jdbc.update("update student_pet_egg set warmth = need where id = ?", bought.id());
        assertThat(pets.openEgg(TENANT, "usr-s-b", bought.id(), null).restingPet().species()).isEqualTo(inside);
    }

    @Test
    void aRandomEggClimbsAsItWarmsAndNeverTellsWhatItHolds() {
        pets.myPet(TENANT, "usr-s-b");
        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet set coins = 900 where tenant_id = ? and student_id = 's-b'", TENANT);
        PetEggResponse bought = wallets.buyEgg(TENANT, "usr-s-b", "egg_random");
        assertThat(bought).extracting(PetEggResponse::rarity, PetEggResponse::need, PetEggResponse::element, PetEggResponse::climbs)
                .containsExactly("C", 20, "", true);

        // Whatever it rolled, make it a legendary one at 25 degrees: it shows the second step and is not ready.
        jdbc.update("update student_pet_egg set rarity = 'S', element = 'lua', species = 'phuonghoang', need = 60, warmth = 25 where id = ?", bought.id());
        assertThat(pets.myPet(TENANT, "usr-s-b").eggs()).singleElement().extracting(PetEggResponse::rarity, PetEggResponse::need, PetEggResponse::warmth)
                .containsExactly("B", 30, 25);
        assertThatThrownBy(() -> pets.openEgg(TENANT, "usr-s-b", bought.id(), null)).hasMessageContaining("not ready");
        // The bank pours to the need it really has, past the steps shown.
        jdbc.update("update student_pet set hatched_at = now(), species = 'sutu', answer_bank = 50 where tenant_id = ? and student_id = 's-b'", TENANT);
        wallets.buyEgg(TENANT, "usr-s-b", "egg_c");
        assertThat(pets.myPet(TENANT, "usr-s-b").eggs()).extracting(PetEggResponse::rarity, PetEggResponse::warmth, PetEggResponse::need)
                .containsExactlyInAnyOrder(tuple("S", 60, 60), tuple("C", 15, 20));
        assertThat(pets.openEgg(TENANT, "usr-s-b", bought.id(), null).restingPet().species()).isEqualTo("phuonghoang");
    }

    @Test
    void theTetEggIsSoldOnlyOnItsDaysAndSaysWhereItCameFrom() {
        pets.myPet(TENANT, "usr-s-b");
        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet set coins = 1000 where tenant_id = ? and student_id = 's-b'", TENANT);
        assertThatThrownBy(() -> wallets.buyEgg(TENANT, "usr-s-b", "egg_tet")).hasMessageContaining("not on sale");
        assertThat(jdbc.queryForObject("select coins from student_wallet where tenant_id = ? and student_id = 's-b'", Integer.class, TENANT)).isEqualTo(1000);

        Clock firstDay = Clock.fixed(PetEngine.TET_FROM.atStartOfDay(LeaderboardXp.ZONE).toInstant(), LeaderboardXp.ZONE);
        PetEggResponse egg = new StudentPetService(null, jdbc, firstDay).addEgg(TENANT, "s-b", true, null);
        assertThat(egg).extracting(PetEggResponse::rarity, PetEggResponse::climbs, PetEggResponse::tet).containsExactly("C", true, true);
        assertThat(PetEngine.TET_SPECIES).contains(jdbc.queryForObject("select species from student_pet_egg where id = ?", String.class, egg.id()));
        assertThat(wallets.buyEgg(TENANT, "usr-s-b", "egg_random").tet()).isFalse();
    }

    @Test
    void aFullShelfTakesNoEggAndSelfStudyWarmsTheFirstOne() {
        practiceQuiz();
        practice("s-b", 1, 9, NOW.minusHours(6));
        practice("s-b", 1, 10, NOW.minusHours(5)); // a retry in the same week warms nothing
        entityManager.flush();
        assertThat(pets.myPet(TENANT, "usr-s-b").warmth()).isEqualTo(3 + 1);
        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet set coins = 1650 where tenant_id = ? and student_id = 's-b'", TENANT);
        wallets.buyEgg(TENANT, "usr-s-b", "egg_random");
        for (int i = 0; i < 3; i++) wallets.buyEgg(TENANT, "usr-s-b", "egg_c");
        assertThatThrownBy(() -> wallets.buyEgg(TENANT, "usr-s-b", "egg_c")).hasMessageContaining("full");
    }

    @Test
    void selfStudyWithoutAnswerRowsUsesTheScoreAndOnlyOldZeroRowsAreToppedUpOnce() {
        practiceQuiz();
        jdbc.update("insert into student_pet (tenant_id, student_id, warmth, hatched_at, fed_at) values (?, 's-b', 30, ?, ?)", TENANT,
                NOW.minusDays(30), NOW.minusDays(30));
        String fresh = practiceWithoutAnswers("s-b", 1, 7, NOW.minusHours(6));
        String old = practiceWithoutAnswers("s-b", 2, 6, NOW.minusHours(5));
        entityManager.flush();
        // A row the code before the fallback wrote: 0 warmth and no correct count.
        jdbc.update("insert into student_pet_ledger (id, tenant_id, student_id, assignment_id, kind, at) values ('old-prac', ?, 's-b', ?, 'PRACTICE', ?)",
                TENANT, old, NOW.minusHours(5));
        pets.myPet(TENANT, "usr-s-b");
        pets.myPet(TENANT, "usr-s-b");
        // The hatched PET's 0 warmth is legitimate for the fresh run: it is marked with its 7 correct answers and never topped up again.
        assertThat(jdbc.queryForList("select cast(score10 as integer) from student_pet_ledger where tenant_id = ? and assignment_id = ? and kind = 'PRACTICE'",
                Integer.class, TENANT, fresh)).containsExactly(7);
        assertThat(jdbc.queryForList("select assignment_id from student_pet_ledger where tenant_id = ? and kind = 'PRACFIX'", String.class, TENANT))
                .containsExactly(old);
    }

    /** The companion's third hungry day is already behind it: the next read settles the leaving. */
    private List<String> kinds(String studentId, String assignmentId) {
        return jdbc.queryForList("select kind from student_rank_lp_change where tenant_id = ? and student_id = ? and assignment_id = ?",
                String.class, TENANT, studentId, assignmentId);
    }

    @Test
    void theGradeBoardHidesHiddenStudentsAndMarksChallengers() {
        Season season = Season.at(NOW.toInstant());
        job.replay(TENANT, season, NOW.toInstant());
        // An go 3 / 150, Hạnh go 4 / 50 (80 x 3 -> go 3 / 40, MISSED -> go 4 / 150, MISSED -> 50), Bình go 4 / 0.
        List<RankBoardEntryResponse> board = reader.gradeRankBoard(TENANT, "usr-s-a", null, null);
        assertThat(board).extracting(RankBoardEntryResponse::studentId).containsExactly("s-a", "s-b");
        assertThat(board).extracting(RankBoardEntryResponse::rank).containsExactly(1, 3);
        assertThat(board.getFirst().isViewer()).isTrue();
        assertThat(board.getFirst().frameKey()).isEqualTo("go");
        assertThat(reader.gradeRankBoard(TENANT, "usr-s-h", 50, null)).singleElement()
                .satisfies(entry -> assertThat(entry).extracting(RankBoardEntryResponse::studentId, RankBoardEntryResponse::rank,
                        RankBoardEntryResponse::tierKey, RankBoardEntryResponse::division).containsExactly("s-h", 2, "go", 4));
        assertThat(reader.gradeRankBoard(TENANT, "usr-s-b", 1, null)).extracting(RankBoardEntryResponse::studentId).containsExactly("s-a", "s-b");

        StudentRankResponse an = reader.myRank(TENANT, "usr-s-a");
        assertThat(an.gradeRank()).isEqualTo(1);
        assertThat(an.gradeSize()).isEqualTo(3);
        assertThat(an.challenger()).isFalse();

        jdbc.update("update student_rank set tier_key = 'ct', division = null, lp = 300 where tenant_id = ? and student_id = 's-b' and season_key = ?",
                TENANT, season.key());
        assertThat(reader.gradeRankBoard(TENANT, "usr-s-a", null, null).getFirst())
                .extracting(RankBoardEntryResponse::studentId, RankBoardEntryResponse::challenger).containsExactly("s-b", true);
        assertThat(reader.myRank(TENANT, "usr-s-b").challenger()).isTrue();
    }

    @Test
    void classAndSystemScopesNarrowOrWidenTheGradeBoard() {
        job.replay(TENANT, Season.at(NOW.toInstant()), NOW.toInstant());
        // Bình moves to the same grade in another school: gone from An's class and school boards, still on the system board.
        EducationUnit other = new EducationUnit();
        other.setId("school-other"); other.setTenantId(TENANT); other.setName("Other School"); other.setType("school");
        entityManager.persist(other);
        Classroom elsewhere = new Classroom();
        elsewhere.setId("class-other"); elsewhere.setTenantId(TENANT); elsewhere.setSchoolId("school-other"); elsewhere.setName("11B");
        elsewhere.setGrade("11"); elsewhere.setAcademicYear("2026"); elsewhere.setStatus("active"); elsewhere.setHomeroomTeacherId("usr-teacher-rank");
        entityManager.persist(elsewhere);
        entityManager.flush();
        jdbc.update("update lms_students set academic_class_id = 'class-other', school_id = 'school-other' where tenant_id = ? and id = 's-b'", TENANT);

        assertThat(reader.gradeRankBoard(TENANT, "usr-s-a", null, "CLASS")).extracting(RankBoardEntryResponse::studentId).containsExactly("s-a");
        assertThat(reader.gradeRankBoard(TENANT, "usr-s-a", null, "SCHOOL")).extracting(RankBoardEntryResponse::studentId).containsExactly("s-a");
        assertThat(reader.gradeRankBoard(TENANT, "usr-s-a", null, "SYSTEM")).extracting(RankBoardEntryResponse::studentId, RankBoardEntryResponse::schoolName)
                .containsExactly(tuple("s-a", "Rank School"), tuple("s-b", "Other School"));
    }

    @Test
    void aStudentWithoutHandInsStartsAtGoFourAndOthersCannotReadIt() {
        StudentRankResponse fresh = reader.myRank(TENANT, "usr-s-a");
        assertThat(fresh).extracting(StudentRankResponse::tierKey, StudentRankResponse::division, StudentRankResponse::lp,
                StudentRankResponse::inSeries).containsExactly("go", 4, 0, false);
        assertThat(fresh.gradeRank()).isNull();
        assertThat(fresh.recentChanges()).isEmpty();
        assertThatThrownBy(() -> reader.myRank(TENANT, "usr-teacher-rank")).hasMessageContaining("student");
        assertThatThrownBy(() -> reader.gradeRankBoard("other-tenant", "usr-s-a", null, null)).hasMessageContaining("student");
    }

    @Test
    void handInsEarnCoinsOnceAndTheShopSpendsThem() {
        // Bình: three on-time 4/10 hand-ins of 10 questions: 3 x (4 x 2 + 3 before the deadline).
        StudentWalletResponse wallet = wallets.myWallet(TENANT, "usr-s-b");
        assertThat(wallet).extracting(StudentWalletResponse::coins, StudentWalletResponse::gems, StudentWalletResponse::dailyCap)
                .containsExactly(33, 0, 100);
        assertThat(wallet.recent()).hasSize(3).allMatch(row -> row.kind().equals("EARN") && row.coinsDelta() == 11);
        assertThat(wallets.myWallet(TENANT, "usr-s-b").coins()).isEqualTo(33); // a second read appends nothing

        // An: x4 8/10 then redone at 10/10: the redo earns only the 2 answers above (unless the day's cap cut it).
        wallets.myWallet(TENANT, "usr-s-a");
        assertThat(jdbc.queryForList("select kind || ':' || correct from student_wallet_ledger "
                + "where tenant_id = ? and student_id = 's-a' and kind <> 'STREAK' order by at",
                String.class, TENANT)).containsExactly("EARN:10", "EARN:10", "EARN:9", "EARN:8", "REDO:10");
        assertThat(jdbc.queryForObject("select sum(coins_delta) from student_wallet_ledger where tenant_id = ? and student_id = 's-a' and kind <> 'STREAK'",
                Integer.class, TENANT)).isBetween(100, 117);

        assertThatThrownBy(() -> wallets.buy(TENANT, "usr-s-b", "bow")).hasMessageContaining("Not enough");
        assertThatThrownBy(() -> wallets.buy(TENANT, "usr-s-b", "robot")).hasMessageContaining("Unknown");
        jdbc.update("update student_wallet set coins = 200 where tenant_id = ? and student_id = 's-b'", TENANT);
        StudentWalletResponse bought = wallets.buy(TENANT, "usr-s-b", "scarf");
        assertThat(bought.coins()).isEqualTo(130);
        assertThat(bought.owned()).containsExactly("scarf");
        assertThat(bought.recent().getFirst()).extracting("kind", "item", "coinsDelta").containsExactly("BUY", "scarf", -70);
        assertThatThrownBy(() -> wallets.buy(TENANT, "usr-s-b", "scarf")).hasMessageContaining("already");
        assertThatThrownBy(() -> wallets.buy(TENANT, "usr-s-b", "crown")).hasMessageContaining("Not enough");
        assertThatThrownBy(() -> wallets.buy(TENANT, "usr-s-b", "food")).hasMessageContaining("not hatched"); // still an egg

        assertThat(wallets.wear(TENANT, "usr-s-b", List.of("scarf")).worn()).containsExactly("scarf");
        assertThatThrownBy(() -> wallets.wear(TENANT, "usr-s-b", List.of("len"))).hasMessageContaining("not owned");
        assertThat(wallets.wear(TENANT, "usr-s-b", List.of()).worn()).isEmpty();

        jdbc.update("update student_pet set hatched_at = now(), fullness = 50 where tenant_id = ? and student_id = 's-b'", TENANT);
        assertThat(wallets.buy(TENANT, "usr-s-b", "food").coins()).isEqualTo(120);
        assertThat(jdbc.queryForObject("select fullness from student_pet where tenant_id = ? and student_id = 's-b'", Integer.class, TENANT))
                .isEqualTo(75);
    }

    @Test
    void movingTheCoinStartBackAddsOnlyTheOlderHandInsOnce() {
        // The wallet as written with the old start: only x4 (late 8/10, then the 10/10 redo).
        wallets.coinStart(NOW.minusMinutes(300).toInstant());
        wallets.myWallet(TENANT, "usr-s-a");
        List<Map<String, Object>> before = walletRows("s-a");
        assertThat(before).filteredOn(row -> !"STREAK".equals(row.get("kind"))).extracting(row -> row.get("kind") + ":" + row.get("correct"))
                .containsExactly("EARN:8", "REDO:10");

        // Back to the rank start: p1..p3 are added; the x4 rows keep their ids and coins, nothing doubles.
        wallets.coinStart(RankEngine.RANK_START);
        StudentWalletResponse wallet = wallets.myWallet(TENANT, "usr-s-a");
        List<Map<String, Object>> after = walletRows("s-a");
        assertThat(after).filteredOn(row -> !"STREAK".equals(row.get("kind"))).extracting(row -> row.get("kind") + ":" + row.get("correct"))
                .containsExactlyInAnyOrder("EARN:10", "EARN:10", "EARN:9", "EARN:8", "REDO:10");
        assertThat(after).containsAll(before);
        assertThat(after.stream().mapToInt(row -> ((Number) row.get("coins_delta")).intValue()).sum()).isEqualTo(wallet.coins());
        assertThat(wallets.myWallet(TENANT, "usr-s-a").coins()).isEqualTo(wallet.coins());
    }

    @Test
    void theDailyCapHoldsOnEachPastDay() {
        // Bình: four perfect early hand-ins three days ago (4 x 33, capped at 100 that day) plus today's 3 x 11.
        for (int k = 1; k <= 4; k++) {
            assignment("h" + k, LATER);
            attempt("s-b", "h" + k, 10, NOW.minusDays(3).plusMinutes(k));
        }
        entityManager.flush();
        // Streak coins (every 2nd day from 16/12/2026) depend on the run date and sit outside the daily cap.
        int coins = wallets.myWallet(TENANT, "usr-s-b").coins(); // writes the ledger rows read below
        Integer streakCoins = jdbc.queryForObject("""
                select coalesce(sum(coins_delta), 0) from student_wallet_ledger
                where tenant_id = ? and student_id = 's-b' and kind = 'STREAK'
                """, Integer.class, TENANT);
        assertThat(coins - streakCoins).isEqualTo(133);
        assertThat(jdbc.queryForObject("""
                select max(total) from (select sum(coins_delta) as total from student_wallet_ledger
                where tenant_id = ? and student_id = 's-b' and kind <> 'STREAK' group by day) d
                """, Integer.class, TENANT)).isEqualTo(100);
    }

    @Test
    void selfStudyEarnsCoinsAndABetterRetryNinetyPercent() {
        practiceQuiz();
        practice("s-b", 1, 6, NOW.minusHours(6)); // 6 x 2 = 12
        practice("s-b", 1, 9, NOW.minusHours(5)); // a better retry: 90% of (9 x 2 + 5) = 21
        practice("s-b", 1, 8, NOW.minusHours(5).plusMinutes(10)); // not above the best: no row
        practice("s-b", 2, 10, NOW.minusHours(4)); // another part, perfect: 20 + 10, no early bonus
        entityManager.flush();

        StudentWalletResponse wallet = wallets.myWallet(TENANT, "usr-s-b");
        assertThat(jdbc.queryForList("""
                select kind || ':' || correct || ':' || coins_delta from student_wallet_ledger
                where tenant_id = ? and student_id = 's-b' and kind = 'PRACTICE' order by at
                """, String.class, TENANT)).containsExactly("PRACTICE:6:12", "PRACTICE:9:21", "PRACTICE:10:30");
        assertThat(wallet.coins()).isEqualTo(33 + 63);
        assertThat(wallet.recent()).filteredOn(row -> row.kind().equals("PRACTICE")).allMatch(row -> "Tự ôn".equals(row.assignmentTitle()));
        assertThat(wallets.myWallet(TENANT, "usr-s-b").coins()).isEqualTo(96);
    }

    @Test
    void aStudentWithSelfStudyOnlyHasAWallet() {
        practiceQuiz();
        student("s-self", "Tự học"); // no assignment at all, so no hand-in to look a due date up for
        practice("s-self", 1, 6, NOW.minusHours(6));
        entityManager.flush();

        assertThat(wallets.myWallet(TENANT, "usr-s-self").coins()).isEqualTo(12);
    }

    private List<Map<String, Object>> walletRows(String studentId) {
        return jdbc.queryForList("select id, kind, correct, coins_delta from student_wallet_ledger where tenant_id = ? and student_id = ? order by at",
                TENANT, studentId);
    }

    /** "Tự ôn" shows the N of "Chủ đề N" that assignment names carry: hidden topics keep their place, archived ones have none. */
    @Test
    void selfPracticeCatalogNumbersTopicsLikeAssignmentNames() {
        jdbc.update("insert into curriculum_subjects (id, tenant_id, code, name, created_at, updated_at) values ('sub-num', ?, 'NUM', 'Tin học', now(), now())", TENANT);
        jdbc.update("insert into curriculum_levels (id, tenant_id, subject_id, code, name, created_at, updated_at) values ('lvl-num', ?, 'sub-num', 'NUM', 'Module 1', now(), now())", TENANT);
        curriculumTopicWithQuiz("t-archived", 0, "archived", false);
        curriculumTopicWithQuiz("t-first", 1, "active", false);
        curriculumTopicWithQuiz("t-hidden", 2, "active", true);
        curriculumTopicWithQuiz("t-third", 3, "active", false);

        assertThat(reader.selfPracticeCatalog(TENANT, "usr-s-a").quizzes()).extracting("topicName", "topicNumber")
                .containsExactly(tuple("t-archived", null), tuple("t-first", 1), tuple("t-third", 3));
    }

    private void curriculumTopicWithQuiz(String id, int sortOrder, String status, boolean hidden) {
        jdbc.update("""
                insert into curriculum_topics (id, tenant_id, level_id, code, name, status, sort_order, self_practice_hidden, created_at, updated_at)
                values (?, ?, 'lvl-num', ?, ?, ?, ?, ?, now(), now())
                """, id, TENANT, id, id, status, sortOrder, hidden);
        jdbc.update("""
                insert into lms_quizzes (id, created_at, updated_at, tenant_id, title, kind, settings, status, subject_id, level_id, category_id)
                values (?, now(), now(), ?, ?, 'train', cast('{}' as jsonb), 'published', 'sub-num', 'lvl-num', ?)
                """, "qz-" + id, TENANT, id, id);
        jdbc.update("""
                insert into quiz_versions (id, created_at, updated_at, quiz_id, tenant_id, version_label, version_number, is_active)
                values (?, now(), now(), ?, ?, 'v1', 1, true)
                """, "ver-" + id, "qz-" + id, TENANT);
    }

    /** The catalog counts by the real clock (this week), so its hand-ins are dated from now. */
    @Test
    void theSelfStudyCatalogShowsTheWeeksRunsAndTheXpLeftOnAPart() {
        practiceQuiz();
        jdbc.update("insert into curriculum_subjects (id, tenant_id, code, name, created_at, updated_at) values ('sub-r', ?, 'sub-r', 'S', now(), now())", TENANT);
        jdbc.update("insert into curriculum_levels (id, tenant_id, subject_id, code, name, created_at, updated_at) values ('lev-r', ?, 'sub-r', 'lev-r', 'L', now(), now())", TENANT);
        jdbc.update("insert into curriculum_topics (id, tenant_id, level_id, code, name, created_at, updated_at) values ('top-r', ?, 'lev-r', 'top-r', 'T', now(), now())", TENANT);
        jdbc.update("update lms_quizzes set subject_id = 'sub-r', level_id = 'lev-r', category_id = 'top-r' where id = 'qz-self'");
        jdbc.update("update quiz_versions set is_active = true where id = 'qz-self-v1'");
        int max = RankTopicXp.practiceWeekMax(10, 10, Instant.now()); // the only quiz of its Module: all 1500 XP, from 28/12 twice
        assertThat(part()).extracting(p -> p.runsThisWeek(), p -> p.weekXpMax(), p -> p.weekXpLeft()).containsExactly(0, max, max);

        OffsetDateTime now = OffsetDateTime.now();
        practice("s-b", 1, 4, now.minusSeconds(3));
        practice("s-b", 1, 4, now.minusSeconds(2)); // no better: a run without XP
        practice("s-b", 1, 6, now.minusSeconds(1));
        entityManager.flush();
        ranks.recompute(TENANT, "s-b", now.toInstant());
        assertThat(part()).extracting(p -> p.runsThisWeek(), p -> p.bestPercent(), p -> p.weekXpLeft()).containsExactly(3, 60.0, max - 900);
    }

    /** erg-system#590: a topic made from 04/01/2027 has parts of up to 50; older ones, and old quizzes moved into it, keep 30. */
    @Test
    void onlyNewTopicsHaveTheLargerSelfStudyParts() {
        practiceQuiz();
        for (int i = 10; i < 45; i++) practiceQuestion(i);
        jdbc.update("insert into curriculum_subjects (id, tenant_id, code, name, created_at, updated_at) values ('sub-r', ?, 'sub-r', 'S', now(), now())", TENANT);
        jdbc.update("insert into curriculum_levels (id, tenant_id, subject_id, code, name, created_at, updated_at) values ('lev-r', ?, 'sub-r', 'lev-r', 'L', now(), now())", TENANT);
        jdbc.update("insert into curriculum_topics (id, tenant_id, level_id, code, name, created_at, updated_at) values ('top-r', ?, 'lev-r', 'top-r', 'T', now(), now())", TENANT);
        jdbc.update("update lms_quizzes set subject_id = 'sub-r', level_id = 'lev-r', category_id = 'top-r' where id = 'qz-self'");
        jdbc.update("update quiz_versions set is_active = true where id = 'qz-self-v1'");

        assertThat(partSizes("2027-01-03 23:59+07", "2027-01-03 23:59+07")).containsExactly(23, 22);
        assertThat(partSizes("2027-01-04 00:00+07", "2027-01-03 23:59+07")).containsExactly(23, 22);
        assertThat(partSizes("2027-01-04 00:00+07", "2027-01-04 00:00+07")).containsExactly(45);
    }

    /** The catalog's parts, checked against the questions the player gets. */
    private List<Integer> partSizes(String topicMade, String quizMade) {
        jdbc.update("update curriculum_topics set created_at = cast(? as timestamptz) where id = 'top-r'", topicMade);
        jdbc.update("update lms_quizzes set created_at = cast(? as timestamptz) where id = 'qz-self'", quizMade);
        List<SelfPracticePartResponse> parts = reader.selfPracticeCatalog(TENANT, "usr-s-b").quizzes().getFirst().parts();
        assertThat(parts).allSatisfy(p -> assertThat(reader.selfPracticePartQuestionIds(TENANT, "usr-s-b", "qz-self", p.part())).hasSize(p.questionCount()));
        return parts.stream().map(SelfPracticePartResponse::questionCount).toList();
    }

    private SelfPracticePartResponse part() {
        return reader.selfPracticeCatalog(TENANT, "usr-s-b").quizzes().getFirst().parts().getFirst();
    }

    private void practiceQuiz() {
        jdbc.update("""
                insert into lms_quizzes (id, created_at, updated_at, tenant_id, title, kind, settings, status)
                values ('qz-self', now(), now(), ?, 'Tự ôn', 'practice', cast('{}' as jsonb), 'PUBLISHED')
                """, TENANT);
        jdbc.update("""
                insert into quiz_versions (id, created_at, updated_at, quiz_id, tenant_id, version_label, version_number)
                values ('qz-self-v1', now(), now(), 'qz-self', ?, 'v1', 1)
                """, TENANT);
        for (int i = 0; i < 10; i++) practiceQuestion(i);
    }

    private void practiceQuestion(int i) {
        jdbc.update("""
                insert into quiz_version_questions (id, created_at, updated_at, quiz_version_id, tenant_id, runtime_question_id,
                  kind, order_index, body, answer_key)
                values (?, now(), now(), 'qz-self-v1', ?, ?, 'single_choice', ?, cast('{}' as jsonb), cast('{}' as jsonb))
                """, "qz-self-q" + i, TENANT, "rq" + i, i);
    }

    /** A graded self-study hand-in (no assignment) of 10 questions with `correct` right answers. */
    private void practice(String studentId, int part, int correct, OffsetDateTime submittedAt) {
        String id = attempt(studentId, null, correct, submittedAt);
        entityManager.flush();
        jdbc.update("update lms_attempts set quiz_id = 'qz-self', quiz_version_id = 'qz-self-v1', policy_snapshot = cast(? as jsonb) where id = ?",
                "{\"part\": " + part + "}", id);
        answers(id, correct);
    }

    /** A self-study hand-in of 10 questions scored {@code correct}/10 with no per-answer rows. */
    private String practiceWithoutAnswers(String studentId, int part, int correct, OffsetDateTime submittedAt) {
        String id = attempt(studentId, null, correct, submittedAt);
        entityManager.flush();
        jdbc.update("update lms_attempts set quiz_id = 'qz-self', quiz_version_id = 'qz-self-v1', policy_snapshot = cast(? as jsonb) where id = ?",
                "{\"part\": " + part + "}", id);
        return id;
    }

    /** 10 answers of {@link #practiceQuiz}, {@code correct} of them right. */
    private void answers(String attemptId, int correct) {
        for (int i = 0; i < 10; i++) {
            jdbc.update("insert into attempt_answers (attempt_id, quiz_version_question_id, tenant_id, correct) values (?, ?, ?, ?)",
                    attemptId, "qz-self-q" + i, TENANT, i < correct);
        }
    }

    private List<Map<String, Object>> ledger() {
        return jdbc.queryForList("""
                select c.id, c.student_id, c.kind, c.delta, c.reasons, c.lp_after, c.tier_key, c.division, r.tier_key as now_tier, r.lp as now_lp
                from student_rank_lp_change c join student_rank r on r.tenant_id = c.tenant_id and r.student_id = c.student_id and r.season_key = c.season_key
                where c.tenant_id = ? order by c.id
                """, TENANT);
    }

    private void user(String id) {
        User user = new User();
        user.setId(id); user.setTenantId(TENANT); user.setEmail(id + "@example.test"); user.setFullName(id); user.setStatus("active");
        user.setAccountType("student"); user.setMustChangePassword(false); user.setIsProfileCompleted(true); user.setRecoveryEmailVerified(false);
        entityManager.persist(user);
    }

    private void assignment(String id, OffsetDateTime dueAt) {
        Assignment assignment = new Assignment();
        assignment.setId(id); assignment.setTenantId(TENANT); assignment.setAcademicClassId(CLASS_ID); assignment.setQuizId("qz_math_g6_base");
        assignment.setSubjectId("sub_math"); assignment.setDueAt(dueAt); assignment.setStatus("active"); assignment.setTitle("Bài " + id);
        assignment.setAssignedBy("usr-teacher-rank"); assignment.setRecipientMode("CLASS");
        entityManager.persist(assignment);
    }

    private void student(String id, String name) {
        user("usr-" + id);
        Student student = new Student();
        student.setId(id); student.setTenantId(TENANT); student.setSchoolId("school-rank"); student.setAcademicClassId(CLASS_ID);
        student.setStudentCode(id.toUpperCase()); student.setFullName(name); student.setUsername(id); student.setAuthUserId("usr-" + id);
        student.setStatus("active");
        entityManager.persist(student);
    }

    private String attempt(String studentId, String assignmentId, double score10, OffsetDateTime submittedAt) {
        Assignment assignment = assignmentId == null ? null : entityManager.find(Assignment.class, assignmentId);
        // As the hand-in itself records it.
        boolean late = assignment != null && assignment.getDueAt() != null && submittedAt.isAfter(assignment.getDueAt());
        Attempt attempt = new Attempt();
        attempt.setId("att-rank-" + (++attempts)); attempt.setTenantId(TENANT); attempt.setAssignmentId(assignmentId);
        attempt.setQuizId("qz_math_g6_base"); attempt.setStudentId(studentId); attempt.setStatus("submitted");
        attempt.setTotalQuestions(10); attempt.setSubmittedCount(10); attempt.setLate(late); attempt.setPercent(score10 * 10);
        attempt.setScore(score10); attempt.setMaxScore(10.0D); attempt.setPassed(score10 >= 5);
        attempt.setStartedAt(submittedAt.minus(Duration.ofMinutes(20))); attempt.setSubmittedAt(submittedAt); attempt.setUpdatedAt(submittedAt);
        entityManager.persist(attempt);
        return attempt.getId();
    }

    /** erg-system#645: classmates share one ranked board; hiding or a test student never leaks into it. */
    @Test
    void theGradeSharesOneBoardUntilSomeoneHides() {
        reader.keepBoards(true);
        for (String id : List.of("s-a", "s-b", "s-h")) ranks.recompute(TENANT, id, NOW.toInstant());
        Integer rank = reader.myRank(TENANT, "usr-s-b").gradeRank();
        jdbc.update("update student_rank set lp = lp + 90, tier_key = 'ct', division = null where tenant_id = ? and student_id = 's-b'", TENANT);
        assertThat(reader.myRank(TENANT, "usr-s-b").gradeRank()).as("the kept board").isEqualTo(rank);
        assertThat(reader.myRank(TENANT, "usr-s-b").tierKey()).as("the own tier is always live").isEqualTo("ct");

        jdbc.update("update lms_students set leaderboard_hidden = true where tenant_id = ? and id = 's-b'", TENANT);
        reader.evictBoards(TENANT);
        assertThat(reader.myRank(TENANT, "usr-s-b").gradeRank()).isEqualTo(1);
        assertThat(reader.gradeRankBoard(TENANT, "usr-s-a", 50, "GRADE")).extracting(RankBoardEntryResponse::studentId).doesNotContain("s-b");

        jdbc.update("update lms_students set preview = true where tenant_id = ? and id = 's-b'", TENANT);
        reader.evictBoards(TENANT);
        assertThat(reader.myRank(TENANT, "usr-s-b").gradeRank()).as("a test student sees itself").isEqualTo(1);
        assertThat(reader.myRank(TENANT, "usr-s-a").gradeRank()).as("and never on the shared board").isEqualTo(1);
    }

    @Test
    void aPenaltyTheNewRushedRuleWouldNotGiveIsPaidBackOnceInXpAndCoins() {
        practiceQuiz();
        OffsetDateTime at = OffsetDateTime.of(2026, 12, 18, 10, 0, 0, 0, NOW.getOffset());
        Season season = Season.at(NOW.toInstant());
        for (String id : List.of("f1", "f2")) assignment(id, LATER);
        String fair = attempt("s-b", "f1", 6, at); // 10 questions in 90 s: rushed under 15 s a question, fine under 3 s
        String mashed = attempt("s-b", "f2", 2, at.plusHours(1)); // 20 s and 2/10: still rushed
        entityManager.flush();
        jdbc.update("update lms_attempts set started_at = submitted_at - interval '90 seconds' where id = ?", fair);
        jdbc.update("update lms_attempts set started_at = submitted_at - interval '20 seconds' where id = ?", mashed);
        answers(fair, 6);
        answers(mashed, 2);
        ranks.recompute(TENANT, "s-b", NOW.toInstant());
        String rushed = "select assignment_id from student_rank_lp_change where tenant_id = ? and student_id = 's-b' and reasons like '%RUSHED:%' order by 1";
        assertThat(jdbc.queryForList(rushed, String.class, TENANT)).containsExactly("f1", "f2");

        assertThat(ranks.refundRushed(TENANT, "s-b", season)).isEqualTo(20);
        assertThat(ranks.refundRushed(TENANT, "s-b", season)).isZero();
        assertThat(kinds("s-b", "f1")).contains("RUSHED_REFUND");
        assertThat(kinds("s-b", "f2")).doesNotContain("RUSHED_REFUND");

        // Coins the way the old rule left them: 0 for both. Only the fair one gets its 6 x 2 + 3 early, once.
        wallets.myWallet(TENANT, "usr-s-b");
        jdbc.update("update student_wallet_ledger set coins_delta = 0 where tenant_id = ? and student_id = 's-b' and assignment_id in ('f1', 'f2')", TENANT);
        int before = wallets.myWallet(TENANT, "usr-s-b").coins();
        // f2 stays at 0 and says why (erg-system#338).
        assertThat(wallets.myWalletHistory(TENANT, "usr-s-b")).filteredOn(row -> row.zeroReason() != null)
                .extracting(WalletEventResponse::zeroReason).containsOnly("RUSHED");
        String coins = "select coalesce(sum(coins_delta), 0) from student_wallet_ledger where tenant_id = ? and student_id = 's-b' and assignment_id = ?";
        assertThat(jdbc.queryForObject(coins, Integer.class, TENANT, "f1")).isEqualTo(15);
        assertThat(jdbc.queryForObject(coins, Integer.class, TENANT, "f2")).isZero();
        assertThat(wallets.myWallet(TENANT, "usr-s-b").coins()).isEqualTo(before);
        // The refund has its own label, and the history goes past the 20 rows the wallet carries.
        assertThat(wallets.myWalletHistory(TENANT, "usr-s-b")).filteredOn(row -> row.kind().equals("RUSHFIX")).singleElement()
                .satisfies(row -> assertThat(row.coinsDelta()).isEqualTo(15));
        jdbc.update("insert into student_wallet_ledger (id, tenant_id, student_id, kind, coins_delta, gems_delta, day, at) "
                + "select 'old-' || n, ?, 's-b', 'BUY', 0, 0, date '2026-10-01', timestamptz '2026-10-01 10:00+07' from generate_series(1, 25) n", TENANT);
        assertThat(wallets.myWallet(TENANT, "usr-s-b").recent()).hasSize(20);
        assertThat(wallets.myWalletHistory(TENANT, "usr-s-b")).filteredOn(row -> row.id().startsWith("old-")).hasSize(25);
    }

    /** erg-system#343: a tab left open before the admin paused the PET could still feed, hatch and change it. */
    @Test
    void everyPetActionIsRefusedWhileThePetIsPaused() {
        pets.myPet(TENANT, "usr-s-b");
        jdbc.update("update student_pet set hatched_at = now(), species = 'rong', fullness = 20, seeds = 3 where tenant_id = ? and student_id = 's-b'", TENANT);
        jdbc.update("insert into student_wallet (tenant_id, student_id, coins) values (?, 's-b', 500) on conflict (tenant_id, student_id) do update set coins = 500", TENANT);
        jdbc.update("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, warmth, species) values ('egg-p', ?, 's-b', 'lua', 'C', 20, 20, 'tho')", TENANT);
        int coins = wallets.myWallet(TENANT, "usr-s-b").coins(); // settles earlier hand-ins first
        jdbc.update("insert into engagement_pause (tenant_id, scope, starts_at) values (?, 'PET', now() - interval '1 hour')", TENANT);

        List<org.assertj.core.api.ThrowableAssert.ThrowingCallable> actions = List.of(
                () -> pets.feed(TENANT, "usr-s-b"), () -> pets.incubateEgg(TENANT, "usr-s-b", "egg-p"),
                () -> pets.openEgg(TENANT, "usr-s-b", "egg-p", null), () -> pets.raisePet(TENANT, "usr-s-b", "egg-p"),
                () -> pets.show(TENANT, "usr-s-b", null, false), () -> pets.choose(TENANT, "usr-s-b", "ronglua", null),
                () -> wallets.buy(TENANT, "usr-s-b", "food"), () -> wallets.buy(TENANT, "usr-s-b", "len"),
                () -> wallets.buyEgg(TENANT, "usr-s-b", "egg_c"), () -> wallets.wear(TENANT, "usr-s-b", List.of()));
        assertThat(actions).allSatisfy(action -> assertThatThrownBy(action).hasMessageContaining("paused"));
        assertThat(wallets.myWallet(TENANT, "usr-s-b").coins()).isEqualTo(coins);

        jdbc.update("update engagement_pause set ends_at = now() - interval '1 minute' where tenant_id = ?", TENANT);
        assertThat(pets.openEgg(TENANT, "usr-s-b", "egg-p", null).collected()).contains("tho");
    }
}
