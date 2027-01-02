package com.erg.ergspringboot.common.response.elearning;

import java.time.OffsetDateTime;
import java.util.List;

public final class StudentEngagementResponses {

    private StudentEngagementResponses() {
    }

    public record StudentDiscussionFeedResponse(
            List<StudentDiscussionPostResponse> items,
            int page,
            int size,
            long totalItems,
            boolean hasNext
    ) {
    }

    public record StudentDiscussionPostResponse(
            String id,
            String authorId,
            String authorName,
            String authorInitials,
            String academicClassId,
            String className,
            String title,
            String content,
            OffsetDateTime createdAt,
            List<String> attachmentIds,
            String assignmentId,
            List<StudentDiscussionReactionCountResponse> reactions,
            String viewerReaction,
            List<StudentDiscussionCommentResponse> comments,
            boolean hidden,
            String subject,
            boolean pinned,
            String acceptedReplyId,
            boolean following,
            int commentCount,
            boolean hasMoreComments,
            /** The author has no student row: a teacher or admin. */
            boolean authorIsTeacher,
            OffsetDateTime latestActivityAt
    ) {
        public static StudentDiscussionPostResponse empty(String id) {
            return new StudentDiscussionPostResponse(
                    id, null, null, null, null, null, null, null, null, List.of(), null, List.of(), null, List.of(), false, null, false, null, false,
                    0, false, false, null
            );
        }
    }

    public record StudentDiscussionCommentResponse(
            String id,
            String parentId,
            String authorId,
            String authorName,
            String authorInitials,
            String content,
            OffsetDateTime createdAt,
            List<String> attachmentIds,
            List<StudentDiscussionReactionCountResponse> reactions,
            String viewerReaction,
            List<StudentDiscussionCommentResponse> replies,
            boolean hidden,
            int replyCount,
            boolean hasMoreReplies,
            /** A teacher deleted it: content is null and clients show the placeholder line. */
            boolean deleted,
            /** The author has no student row: a teacher or admin. */
            boolean authorIsTeacher
    ) {
    }

    /** One page of a post's top-level comments, or of the replies of one of them. */
    public record StudentDiscussionCommentPageResponse(List<StudentDiscussionCommentResponse> items, int page, int size,
                                                       long totalItems, boolean hasNext) {
    }

    /** One Hộp thư message; {@code mine} is true for the viewer's own side. */
    public record QuestionMessageResponse(String id, String senderId, String senderName, String senderRole, boolean mine,
                                          String body, List<String> attachmentIds, OffsetDateTime createdAt) {
    }

    /**
     * Student-to-teacher thread tied to one question ({@code questionIndex} is 1-based).
     * {@code correctAnswerText} is null unless the quiz lets the student see answers and they handed in.
     */
    public record QuestionThreadResponse(String id, String assignmentId, String assignmentTitle, String subjectName,
                                         String className, int questionIndex, String questionPrompt, String studentAnswerText,
                                         String correctAnswerText, String teacherId, String teacherName,
                                         String teacherGender, String studentName, String status, OffsetDateTime lastMessageAt, String lastMessagePreview,
                                         List<QuestionMessageResponse> messages, boolean unread) {
    }

    public record StudentDiscussionReactionCountResponse(String reaction, int count) {
    }

    public record StudentDiscussionReactionResponse(
            String targetType,
            String targetId,
            String viewerReaction,
            List<StudentDiscussionReactionCountResponse> reactions
    ) {
    }

    /** schoolName: tells same-named classes of different schools apart in the admin picker; null for the teacher list. */
    public record StudentDiscussionModerationClassResponse(String id, String name, String schoolName, int postCount, int hiddenCount) {
    }

    public record StudentDiscussionModerationResponse(String targetType, String targetId, boolean hidden, boolean deleted) {
    }

    /**
     * {@code enabled == false} for a student means the teacher switched the board off: entries are empty.
     * {@code periodEndsAt}: when the period's board closes (ISO-8601).
     */
    public record ClassLeaderboardResponse(String classId, String className, boolean enabled, String period,
                                           String scope, String periodEndsAt, boolean viewerHidden,
                                           List<ClassLeaderboardEntryResponse> entries, LeaderboardMeResponse me) {
    }

    /**
     * The viewer's standing for the "Thứ hạng của bạn" strip. {@code rank}/{@code size}: in the requested scope
     * ({@code size} = students listed, rank is null with no XP); {@code gradeRank}/{@code gradeSize}: the whole grade.
     * {@code xpToNextRank}: XP to pass the student ranked just above; null at rank 1 or without a rank.
     */
    public record LeaderboardMeResponse(Integer rank, int size, int xp, Integer gradeRank, int gradeSize,
                                        Integer xpToNextRank, String nextRankName) {
    }

    /** {@code rank} is null with no XP in the period (listed last); {@code rankChange} &gt; 0 means moved up since the previous period,
     * {@code rankDelta} &gt; 0 since yesterday (null when unranked yesterday). {@code lp}: XP in the division; {@code standing}: what the
     * board is ordered by (the whole rank climb on the school-year board, else the period's XP). */
    public record ClassLeaderboardEntryResponse(Integer rank, String studentId, String studentName, int xp,
                                                int streakDays, Integer rankChange, boolean isViewer,
                                                Integer rankDelta, int submittedInPeriod, int xpToday,
                                                String tierKey, Integer division, String frameKey, boolean hidden,
                                                boolean challenger, boolean grandmaster, Integer lp, int standing) {
    }

    /** grade: the class's khối (null when unset), for the teacher's grade filter (BUG-099). schoolName: null on the student board. */
    public record LeaderboardClassResponse(String id, String name, boolean leaderboardEnabled, String grade, String academicYear,
                                           String schoolName) {
    }

    /** Dates are ISO yyyy-MM-dd strings (the schema has no Date scalar). */
    // "protected" is a serialized-only alias of protectedFromDrop (GraphQL name): ignore it when the cache reads the value back.
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(value = "protected", allowGetters = true)
    public record MyTierResponse(String tierKey, Integer division, Integer gradeRank, Integer gradeSize, int courseXp,
                                 boolean eligible, int submittedCount, boolean protectedFromDrop, TierStepResponse nextDivision,
                                 TierStepResponse nextTier, TierPromotionResponse pendingPromotion) {
        /** GraphQL field {@code protected}: a Java record cannot have a component with that name. */
        public boolean getProtected() {
            return protectedFromDrop;
        }
    }

    /** Cached cutoff cells of one school/grade cohort ({@code division} null for the top tier). */
    public record TierCutoffsResponse(List<TierCutoffCell> cells) {
    }

    public record TierCutoffCell(String tierKey, Integer division, int rankFrom, int rankTo, int minXp) {
    }

    public record TierStepResponse(String tierKey, Integer division, int minXp, int studentsToPass) {
    }

    public record TierPromotionResponse(String weekStart, String fromKey, Integer fromDivision, String toKey, Integer toDivision,
                                        int studentsPassed, int gradePercentile) {
    }

    public record TierTableRowResponse(String tierKey, String share, int seats, List<TierCellResponse> divisions) {
    }

    public record TierCellResponse(Integer division, int rankFrom, int rankTo, int minXp) {
    }

    public record FrameResponse(String tierKey, boolean unlocked, String unlockedAt, String schoolYear, Integer studentsToPass) {
    }

    public record MyFramesResponse(String selected, List<FrameResponse> frames) {
    }

    // ---- LP rank (V213) ----

    public record RankSeasonResponse(String key, String label, String startsOn, String endsOn) {
    }

    public record RankLpReasonResponse(String reason, int delta) {
    }

    public record RankLpChangeResponse(String id, int delta, List<RankLpReasonResponse> reasons, String assignmentId, String assignmentTitle,
                                       String at, int lpAfter, String tierKey, Integer division, String kind, Integer run,
                                       Integer correctCount, Integer questionCount, Integer retryPct, Integer tierPct, String note, String actorName) {
    }

    public record RankMoveResponse(String id, String kind, String fromKey, Integer fromDivision, String toKey, Integer toDivision, String at) {
    }

    /** lp: the XP in the division (0-100; ct uncapped). seriesGamesLeft: 0 outside a promotion series. gradeRank null when not on the board. */
    public record StudentRankResponse(String tierKey, Integer division, int lp, boolean inSeries, int seriesWins, int seriesLosses,
                                      int seriesGamesLeft, boolean challenger, Integer gradeRank,
                                      int gradeSize, int shieldRemaining, RankSeasonResponse season, List<RankLpChangeResponse> recentChanges,
                                      RankMoveResponse pendingMove, int placementRemaining, int placementWins,
                                      RankResetResponse nextReset, List<RankEventResponse> events, boolean paused,
                                      boolean grandmaster, int seriesGames) {
    }

    /** A rank reset set by the admin (BUG-100): a new season starts on startsOn (yyyy-MM-dd, Vietnam day) with 5 placement games. */
    public record RankResetResponse(String startsOn, String name, String announcement) {
    }

    /**
     * An admin's event between startsAt and endsAt (multiplier 1 = announcement only). kind: XP multiplies XP gains, EGG_LEGEND the
     * S chance of a random egg, EGG_SPEED the warmth of a correct answer, EGG_SPECIES the weight of {@code species} in an egg added.
     */
    public record RankEventResponse(String id, String title, String note, String startsAt, String endsAt, double multiplier, String kind,
                                    String species) {
    }

    /** rankPaused, petPaused: the admin's switch is on now (exam weeks); nothing is earned or lost while on. */
    public record RankSettingsResponse(List<RankResetResponse> resets, List<RankEventResponse> events, boolean rankPaused, boolean petPaused) {
    }

    /** A student's whole rank ledger (every season, newest first) for their teacher (BUG-099). */
    public record StudentRankHistoryResponse(String studentId, String name, String tierKey, Integer division, int lp, int placementRemaining,
                                             int placementWins, RankSeasonResponse season, List<RankLpChangeResponse> changes,
                                             List<RankMoveResponse> moves) {
    }

    /** hidden: a student who hid their name, shown to others without name, id, frame, school or class. */
    public record RankBoardEntryResponse(int rank, String studentId, String name, String tierKey, Integer division, int lp, boolean challenger,
                                         boolean isViewer, String frameKey, String schoolName, String className, boolean hidden,
                                         boolean grandmaster) {
    }

    /**
     * Most XP the first hand-in of an assignment can earn (RankEngine rules). counts: false once a hand-in was made (a retake earns none).
     * deadlineXp: ON_TIME, or LATE (negative) once the deadline passed. timeLimitMinutes null: secondsPerQuestion per question.
     */
    public record AssignmentXpPreviewResponse(boolean counts, int accuracyXp, int speedXp, int speedMinAccuracyPct, Integer timeLimitMinutes,
                                              int secondsPerQuestion, int deadlineXp, String dueAt, int maxXp, int retryPct, int tierPct) {
    }

    /** Self-practice: XP per correct answer at the learner's tier, the daily cap, XP earned from it today (Vietnam day) and the quizzes. */
    public record SelfPracticeCatalogResponse(int xpPerCorrect, int dailyCap, int earnedToday, List<SelfPracticeQuizResponse> quizzes) {
    }

    /** levelName is the curriculum Module; topicNumber the N of "Chủ đề N" in assignment names; parts are "Phần 1..n" of at most 30 questions. */
    public record SelfPracticeQuizResponse(String quizId, String title, String subjectName, String levelName, String topicName,
                                           Integer topicNumber, int questionCount, List<SelfPracticePartResponse> parts) {
    }

    /** bestPercent: the learner's best submitted percent on this part this week, null before the first; weekXpLeft of weekXpMax: still to earn this week. */
    public record SelfPracticePartResponse(int part, int questionCount, Double bestPercent, int runsThisWeek, int weekXpMax, int weekXpLeft) {
    }

    /** BUG-050 admin row: a curriculum topic, its Tự ôn bank questions and parts, and whether students see it in Tự ôn. */
    public record SelfPracticeTopicResponse(String subjectId, String subjectName, String levelId, String levelName, String topicId,
                                            String topicName, int questionCount, int partCount, boolean visible) {
    }

    public record RankReasonCountResponse(String reason, int count, int delta) {
    }

    /** A class member's rank this season, with this week's XP, reasons and latest move (teacher view; hidden students included). */
    public record ClassRankStudentResponse(String studentId, String name, String tierKey, Integer division, int lp, boolean challenger,
                                           Integer gradeRank, int gradeSize, int weekXp, List<RankReasonCountResponse> weekReasons,
                                           RankMoveResponse weekMove, boolean inSeries, int seriesWins, int seriesLosses,
                                           boolean grandmaster, int seriesGames) {
    }

    /** companion: the species raised now, resting: the one swapped out; species: every one ever hatched, oldest first (teacher view). */
    public record PetRosterStudentResponse(String studentId, String name, String classId, String companion, String resting,
                                           List<PetRosterSpeciesResponse> species, List<PetRosterEggResponse> eggs, String lastWarmAt) {
    }

    /** An egg not hatched yet, as the student sees it; rarity null: the first egg, whose species the student picks. */
    public record PetRosterEggResponse(String rarity, int warmth, int need, boolean incubating) {
    }

    public record PetRosterSpeciesResponse(String species, String firstAt) {
    }

    public record AnnouncementReadResponse(String announcementId, boolean read, OffsetDateTime readAt) {
    }

    /**
     * stage 1-6 from growth; nextStageAt null at the last stage; bonusPct: the LP bonus now (0 before the hatch, while sad or hungry).
     * streak: hand-in days in a row now (0 once broken); streakDays: local days (yyyy-MM-dd) with a hand-in in the last 7;
     * hungryDays: days in a row ended at 0% fullness (3 = the PET leaves); leftPet: the PET that left last, if any.
     * eggElement, eggRarity: the companion's egg, null on the first one; eggs: the bought ones; weekly*: the shop's egg of the week.
     * shown: the companion is on screen; kept: the other PETs, oldest first; restingPet: the first of them, for older clients.
     */
    public record StudentPetResponse(int warmth, boolean hatched, String hatchedAt, String species, String name, int growth, int stage,
                                     int stageFrom, Integer nextStageAt, int bonusPct, int seeds, int fullness, boolean sad,
                                     PetHatchStatsResponse hatchStats, List<PetEventResponse> recent, int streak, List<String> streakDays,
                                     int hungryDays, PetLeftResponse leftPet, int hatchWarmth, boolean firstPick, boolean paused,
                                     String eggElement, String eggRarity, List<PetEggResponse> eggs, RestingPetResponse restingPet,
                                     String weeklyEggElement, int weeklyEggDaysLeft, int answerBank,
                                     List<String> collected, boolean shown, List<KeptPetResponse> kept) {
    }

    /** A hatched PET that is not the companion. */
    public record KeptPetResponse(String id, String species, String name, int growth, int stage, boolean shown) {
    }

    /** warmth: degrees so far, of need; at need it can be opened. */
    public record PetEggResponse(String id, String element, String rarity, int warmth, int need, boolean incubating, boolean climbs,
                                 boolean tet) {
    }

    public record RestingPetResponse(String species, String name, int growth, int stage) {
    }

    /** days: from the hatch to the leaving day. */
    /** earnedToday of dailyCap: coins from hand-ins today. owned, worn: WalletEngine.ITEMS keys. */
    public record StudentWalletResponse(int coins, int gems, int earnedToday, int dailyCap, List<String> owned, List<String> worn,
                                        List<WalletEventResponse> recent) {
    }

    /** kind: EARN, REDO, STREAK or BUY. */
    public record WalletEventResponse(String id, String kind, String assignmentTitle, String item, int coinsDelta, int gemsDelta, String at,
                                      String zeroReason) {
    }

    public record PetLeftResponse(String species, String name, int stage, int days, String at) {
    }

    /** The hand-ins up to the hatch. */
    public record PetHatchStatsResponse(int onTime, Double averageScore, int early) {
    }

    public record PetEventResponse(String id, String kind, String assignmentId, String assignmentTitle, int warmthDelta, int growthDelta,
                                   int seedsDelta, int bonusPct, String at, Integer streak) {
    }
}
