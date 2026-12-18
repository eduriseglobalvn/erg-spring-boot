package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GameEngineTest {

    private static final long T0 = 1_000_000L;

    private final GameBalance balance = new GameBalance();
    /** "ok" is right, "part" is partly right (multi-part answer), anything else is wrong. */
    private final GameEngine engine = new GameEngine(balance, (kind, raw, key, max) -> switch (String.valueOf(raw)) {
        case "ok" -> new GradeResult(true, false, max, false);
        case "part" -> new GradeResult(false, true, max.divide(BigDecimal.TWO), false);
        default -> new GradeResult(false, false, BigDecimal.ZERO, false);
    }, new Random(42));

    private Room room(int questionCount, String order) {
        Room room = new Room();
        room.id = "r1";
        room.code = "1234";
        room.durationMinutes = 10;
        room.rules = new Rules(false, false, true, true, true, order);
        for (int i = 0; i < questionCount; i++) {
            Question q = new Question();
            q.id = "q" + i;
            q.kind = "single_choice";
            q.title = "Question " + i;
            q.points = BigDecimal.ONE;
            q.answerKey = Map.of("correctChoiceId", "a");
            q.payload = Map.of("id", q.id);
            room.questions.add(q);
        }
        room.roster.put("u1", "An");
        room.roster.put("u2", "Binh");
        return room;
    }

    /** Joins u1, starts the game and moves the clock to the first question. */
    private Player started(Room room) {
        Player p = engine.join(room, "u1", T0);
        engine.startCountdown(room, T0);
        engine.tick(room, T0 + balance.getCountdownMs());
        assertThat(room.status).isEqualTo(Status.RUNNING);
        return p;
    }

    private long now = T0 + 10_000;

    private Map<String, Object> answer(Room room, Player p, String raw) {
        now += 1100;
        return engine.answer(room, p, room.questions.get(p.current).id, raw, now);
    }

    private void act(Room room, Player p, String kind, String target, int door, int item) {
        now += 10;
        engine.act(room, p, kind, target, door, item, now);
    }

    /** Chooses an action, answers its question and goes back to the machine. */
    private Map<String, Object> play(Room room, Player p, String kind, String target, int door, int item, String raw) {
        act(room, p, kind, target, door, item);
        Map<String, Object> result = answer(room, p, raw);
        engine.next(room, p, now);
        return result;
    }

    private Map<String, Object> decode(Room room, Player p, String raw) {
        return play(room, p, "DECODE", null, -1, -1, raw);
    }

    @Test
    void decodeLocksADoorAndPaysCoins() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        assertThat(p.screen).isEqualTo(Screen.PLAYING);
        act(room, p, "DECODE", null, -1, -1);
        assertThat(p.current).isZero();
        assertThat(answer(room, p, "ok")).containsEntry("gained", 100).containsEntry("outcome", "LOCKED");
        assertThat(p.screen).isEqualTo(Screen.EXPLAIN);
        engine.next(room, p, now);
        assertThat(p.screen).isEqualTo(Screen.PLAYING);
        assertThat(p.coins).isEqualTo(100);
        assertThat(p.doors.get(0).q).isZero();
        assertThat(p.stars).isZero();
    }

    @Test
    void wrongQuestionBecomesAHoleThatComesBackAfterThreeOthers() {
        Room room = room(10, "LESSON");
        Player p = started(room);
        Map<String, Object> wrong = decode(room, p, "no");
        assertThat(wrong).containsEntry("correct", false).containsEntry("requeueAfter", 3).containsEntry("gained", 0);
        assertThat(p.holes).hasSize(1);
        assertThatThrownBy(() -> act(room, p, "PATCH", null, -1, 0)).extracting("code").isEqualTo("NOT_YET");
        for (int i = 0; i < 3; i++) decode(room, p, "ok");
        act(room, p, "PATCH", null, -1, 0);
        assertThat(p.current).isZero();
        assertThat(answer(room, p, "ok")).containsEntry("gained", 150).containsEntry("outcome", "PATCHED");
        assertThat(p.holes).isEmpty();
    }

    @Test
    void threeHolesStopDecodingUntilTheOldestIsPatched() {
        Room room = room(10, "LESSON");
        Player p = started(room);
        for (int i = 0; i < 3; i++) decode(room, p, "no");
        assertThatThrownBy(() -> act(room, p, "DECODE", null, -1, -1)).extracting("code").isEqualTo("TOO_MANY_HOLES");
        assertThatThrownBy(() -> act(room, p, "PATCH", null, -1, 1)).extracting("code").isEqualTo("NOT_YET");
        play(room, p, "PATCH", null, -1, 0, "ok");
        assertThat(p.holes).hasSize(2);
        act(room, p, "DECODE", null, -1, -1);
    }

    @Test
    void hackingADoorBreaksItStealsOnceShieldsTheOwnerAndCanBeRecovered() {
        Room room = room(5, "LESSON");
        Player a = started(room);
        Player b = engine.join(room, "u2", T0);
        decode(room, a, "ok");
        Map<String, Object> hacked = play(room, b, "HACK", "u1", 0, -1, "ok");
        assertThat(hacked).containsEntry("gained", 150).containsEntry("outcome", "HACKED");
        assertThat(a.coins).isZero();
        assertThat(a.doors.get(0).broken).isTrue();
        assertThat(a.thefts).hasSize(1);
        assertThat(a.shieldUntil).isGreaterThan(now);
        assertThat(room.hacks).isEqualTo(1);
        assertThatThrownBy(() -> act(room, b, "HACK", "u1", 1, -1)).extracting("code").isEqualTo("SHIELDED");
        assertThat(play(room, a, "RECOVER", null, -1, 0, "ok")).containsEntry("gained", 100);
        assertThat(a.coins).isEqualTo(100);
        assertThat(a.thefts).isEmpty();
        assertThat(a.doors.get(0).broken).isFalse();
    }

    @Test
    void aMissedHackCostsCoinsAndLeavesAHole() {
        Room room = room(5, "LESSON");
        Player a = started(room);
        Player b = engine.join(room, "u2", T0);
        decode(room, a, "ok");
        decode(room, b, "ok");
        assertThat(play(room, b, "HACK", "u1", 0, -1, "no")).containsEntry("gained", -50);
        assertThat(b.coins).isEqualTo(50);
        assertThat(b.holes).hasSize(1);
        assertThat(a.coins).as("the owner loses nothing").isEqualTo(100);
    }

    @Test
    void teammatesCannotHackEachOtherButCanPatchForEachOther() {
        Room room = room(10, "LESSON");
        Player a = started(room);
        Player b = engine.join(room, "u2", T0);
        a.team = 1;
        b.team = 1;
        decode(room, a, "ok");
        assertThatThrownBy(() -> act(room, b, "HACK", "u1", 0, -1)).extracting("code").isEqualTo("BAD_TARGET");
        decode(room, a, "no");
        a.holes.set(0, new GameModel.Hole(a.holes.get(0).q(), 0));
        play(room, b, "PATCH", "u1", -1, 0, "ok");
        assertThat(a.holes).isEmpty();
        assertThat(b.coins).isEqualTo(150);
        assertThat(engine.machine(room, b, now).get("targets")).asList().extracting("playerId").containsExactly("SYSTEM");
    }

    @Test
    void storeBanksTheUnsavedCoins() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        decode(room, p, "ok");
        assertThat(play(room, p, "STORE", null, -1, -1, "ok")).containsEntry("gained", 100).containsEntry("outcome", "STORED");
        assertThat(p.stars).isEqualTo(100);
        assertThat(p.coins).isZero();
        assertThatThrownBy(() -> act(room, p, "STORE", null, -1, -1)).extracting("code").isEqualTo("NOTHING_TO_STORE");
    }

    @Test
    void theServerOpensInTheLastMinutesAndPaysEveryoneWhoBrokeIt() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        assertThatThrownBy(() -> act(room, p, "SERVER", null, -1, -1)).extracting("code").isEqualTo("NOT_YET");
        now = room.endsAt - balance.getFinaleMs() + 1;
        for (int i = 0; i < 3; i++) assertThat(play(room, p, "SERVER", null, -1, -1, "ok")).containsEntry("gained", 150);
        assertThat(room.serverBroken).hasSize(3);
        assertThat(p.stars).isEqualTo(300);
        assertThatThrownBy(() -> act(room, p, "SERVER", null, -1, -1)).extracting("code").isEqualTo("SERVER_DOWN");
    }

    @Test
    void machineViewShowsDoorsHolesAndTargets() {
        Room room = room(5, "LESSON");
        Player a = started(room);
        Player b = engine.join(room, "u2", T0);
        decode(room, a, "ok");
        decode(room, b, "no");
        Map<String, Object> view = engine.machine(room, b, now);
        assertThat(view).containsKeys("banked", "unsaved", "doors", "holes", "thefts", "targets", "mates", "finale", "canDecode", "canStore");
        assertThat(view.get("doors")).isEqualTo(java.util.List.of("EMPTY", "EMPTY", "EMPTY"));
        assertThat(view.get("targets")).asList().extracting("playerId").containsExactly("u1");
        assertThat(engine.machine(room, a, now).get("doors")).isEqualTo(java.util.List.of("LOCKED", "EMPTY", "EMPTY"));
    }
    @Test
    void multiPartAnswerCountsOnlyWhenEverythingIsRight() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        act(room, p, "DECODE", null, -1, -1);
        assertThat(answer(room, p, "part")).containsEntry("correct", false).containsEntry("gained", 0);
        assertThat(p.coins).isZero();
        assertThat(p.holes).hasSize(1);
    }

    @Test
    void answersAreRateLimitedToOnePerSecond() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        now += 1100;
        act(room, p, "DECODE", null, -1, -1);
        engine.answer(room, p, "q0", "no", now);
        engine.next(room, p, now);
        act(room, p, "DECODE", null, -1, -1);
        assertThatThrownBy(() -> engine.answer(room, p, room.questions.get(p.current).id, "ok", now + 200))
                .isInstanceOf(GameException.class).hasMessageContaining("Too many");
    }

    @Test
    void timeUpEndsTheGameAndLateAnswersDoNotCount() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        act(room, p, "DECODE", null, -1, -1);
        answer(room, p, "ok");
        long endsAt = room.endsAt;
        assertThat(endsAt).isEqualTo(T0 + balance.getCountdownMs() + 10 * 60_000L);
        assertThat(engine.tick(room, endsAt - 1)).isFalse();
        assertThat(engine.tick(room, endsAt)).isTrue();
        assertThat(room.status).isEqualTo(Status.ENDING);
        engine.finish(room, endsAt);
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(room.finalRows).hasSize(1);
        assertThatThrownBy(() -> engine.act(room, p, "DECODE", null, -1, -1, endsAt + 1)).isInstanceOf(GameException.class);
        assertThat(p.answered).isEqualTo(1);
    }

    @Test
    void pauseFreezesTheClockAndResumeRestoresIt() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        long pausedAt = room.startedAt + 60_000;
        engine.pause(room, pausedAt);
        assertThat(room.pausedRemainingMs).isEqualTo(9 * 60_000L);
        assertThat(engine.tick(room, pausedAt + 3_600_000L)).isFalse();
        assertThatThrownBy(() -> engine.answer(room, p, "q0", "ok", pausedAt + 5000))
                .isInstanceOf(GameException.class).extracting("code").isEqualTo("ROOM_PAUSED");
        long resumedAt = pausedAt + 120_000;
        engine.resume(room, resumedAt);
        assertThat(room.endsAt).isEqualTo(resumedAt + 9 * 60_000L);
    }

    @Test
    void rankingIsStarsPlusCoins() {
        Room room = room(5, "LESSON");
        Player a = started(room);
        Player b = engine.join(room, "u2", T0);
        a.stars = 100;
        b.stars = 100;
        b.coins = 50;
        assertThat(GameViews.rank(room, b)).isEqualTo(1);
        assertThat(GameViews.rank(room, a)).isEqualTo(2);
    }

    @Test
    void nonMembersCannotJoinAndGradingEngineNeedsNoDatabase() {
        Room room = room(2, "LESSON");
        assertThatThrownBy(() -> engine.join(room, "stranger", T0)).isInstanceOf(GameException.class);
        // GradingEngine is a plain object over static strategies: it runs with no Spring context or DB.
        GradeResult graded = new GradingEngine().grade("single_choice", Map.of("choiceId", "a"),
                Map.of("correctChoiceId", "a"), BigDecimal.ONE);
        assertThat(graded.correct()).isTrue();
    }
}
