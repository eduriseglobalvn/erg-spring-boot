package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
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

    /** Types the command the right answer unlocked; the player then stands before the next question. */
    private Map<String, Object> breakLayer(Room room, Player p) {
        return event(type(room, p, p.hack.command), 0);
    }

    private List<HackEngine.Notice> type(Room room, Player p, String line) {
        now += 200;
        return engine.hackTyped(room, p, line, now);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> event(List<HackEngine.Notice> notices, int index) {
        return (Map<String, Object>) notices.get(index).data().get("event");
    }

    @Test
    void aRightAnswerUnlocksACommandAndTypingItBreaksTheLayer() {
        Room room = room(10, "LESSON");
        Player p = started(room);
        assertThat(p.hack.code).isEqualTo("m01");
        assertThat(answer(room, p, "ok")).containsEntry("starsGained", 0);
        assertThat(p.coins).as("a right answer pays nothing by itself").isZero();
        assertThat(p.screen).isEqualTo(Screen.HACK_TYPE);
        assertThat(p.hack.command).matches("quet \\d\\d");
        assertThat(event(type(room, p, "quet"), 0)).containsEntry("kind", "TYPO");
        assertThat(p.screen).as("a slip of the finger costs nothing").isEqualTo(Screen.HACK_TYPE);
        // Capitals, accents and stray spaces are what the keyboard made of it, not what the player meant.
        String sloppy = "  " + p.hack.command.replace("quet", "QUÉT").replace(" ", "   ");
        assertThat(event(type(room, p, sloppy), 0)).containsEntry("kind", "LAYER").containsEntry("layer", 0).containsEntry("gain", 30);
        assertThat(p.coins).as("layer 25 + one right answer in a row 5").isEqualTo(30);
        assertThat(p.hack.layer).isEqualTo(1);
        assertThat(p.screen).isEqualTo(Screen.QUESTION);
        assertThat(p.stars).isZero();
    }

    @Test
    void aWrongAnswerKeepsTheLayerAndTakesNothing() {
        Room room = room(10, "LESSON");
        Player p = started(room);
        answer(room, p, "ok");
        breakLayer(room, p);
        int before = p.coins;
        Map<String, Object> wrong = answer(room, p, "no");
        assertThat(p.streak).isZero();
        assertThat(p.coins).as("a wrong answer never takes data").isEqualTo(before);
        assertThat(p.hack.layer).isEqualTo(1);
        assertThat(p.screen).isEqualTo(Screen.EXPLAIN);
        assertThat(wrong).containsEntry("correct", false).containsEntry("requeueAfter", 3);
        assertThat(event(type(room, p, "vuot 10"), 0)).as("the terminal is not a way round the question").containsEntry("kind", "TYPO");
        assertThat(p.coins).isEqualTo(before);
    }

    @Test
    void multiPartAnswerCountsOnlyWhenEverythingIsRight() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        assertThat(answer(room, p, "part")).containsEntry("correct", false).containsEntry("starsGained", 0);
        assertThat(p.coins).isZero();
    }

    @Test
    void wrongQuestionComesBackAfterThreeOthers() {
        Room room = room(10, "LESSON");
        Player p = started(room);
        assertThat(p.current).isZero();
        answer(room, p, "no");
        assertThat(p.screen).isEqualTo(Screen.EXPLAIN);
        engine.next(room, p, now);
        for (int expected = 1; expected <= 3; expected++) {
            assertThat(p.current).isEqualTo(expected);
            answer(room, p, "ok");
            breakLayer(room, p);
        }
        assertThat(p.current).as("question 0 returns after three others").isZero();
    }

    @Test
    void questionsComeRoundAgainSoNobodyWaitsForTheClock() {
        Room room = room(2, "LESSON");
        Player p = started(room);
        for (int expected : new int[] {0, 1, 0, 1, 0}) {
            assertThat(p.screen).isEqualTo(Screen.QUESTION);
            assertThat(p.current).isEqualTo(expected);
            answer(room, p, "ok");
            breakLayer(room, p);
        }
    }

    @Test
    void theVaultFollowsItsTable() {
        Room room = room(3, "LESSON");
        Player p = started(room);
        Map<String, Integer> packs = new HashMap<>();
        int n = 20_000;
        for (int i = 0; i < n; i++) {
            p.hack.layer = 2;
            p.streak = 0;
            p.screen = Screen.QUESTION;
            p.lastAnswerAt = 0;
            p.hack.lastTypedAt = 0;
            now = T0 + 10_000;
            answer(room, p, "ok");
            assertThat(p.hack.command).matches("tai \\d\\d");
            p.streak = 0;
            int before = p.coins;
            Map<String, Object> vault = breakLayer(room, p);
            assertThat(vault).containsEntry("kind", "VAULT");
            String pack = (String) vault.get("pack");
            assertThat(p.coins - before).isEqualTo(balance.vaultDataOf(pack));
            packs.merge(pack, 1, Integer::sum);
        }
        assertThat(p.hack.servers).isEqualTo(n);
        assertThat(packs.get("SMALL") / (double) n).isBetween(0.37, 0.43);
        assertThat(packs.get("MEDIUM") / (double) n).isBetween(0.32, 0.38);
        assertThat(packs.get("BIG") / (double) n).isBetween(0.15, 0.21);
        assertThat(packs.get("RARE") / (double) n).isBetween(0.05, 0.09);
    }

    @Test
    void theLastMinuteDoublesEveryGain() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        now = room.endsAt - balance.getRushMs();
        answer(room, p, "ok");
        assertThat(breakLayer(room, p)).containsEntry("rush", true).containsEntry("gain", 60);
    }

    @Test
    void answersAreRateLimitedToOnePerSecond() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        now += 1100;
        engine.answer(room, p, "q0", "no", now);
        engine.next(room, p, now);
        assertThatThrownBy(() -> engine.answer(room, p, room.questions.get(p.current).id, "ok", now + 200))
                .isInstanceOf(GameException.class).hasMessageContaining("Too many");
    }

    @Test
    void timeUpEndsTheGameAndLateLinesDoNotCount() {
        Room room = room(5, "LESSON");
        Player p = started(room);
        answer(room, p, "ok");
        long endsAt = room.endsAt;
        assertThat(endsAt).isEqualTo(T0 + balance.getCountdownMs() + 10 * 60_000L);
        assertThat(engine.tick(room, endsAt - 1)).isFalse();
        assertThat(engine.tick(room, endsAt)).isTrue();
        assertThat(room.status).isEqualTo(Status.ENDING);
        engine.finish(room, endsAt);
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(room.finalRows).hasSize(1);
        assertThatThrownBy(() -> engine.hackTyped(room, p, p.hack.command, endsAt + 1)).isInstanceOf(GameException.class);
        assertThat(p.coins).isZero();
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

    /** A running room where u1 just broke a vault; the others are connected and hold {@code coins[i]} data. */
    private Player[] raid(Room room, int... coins) {
        room.rules = new Rules(true, false, true, true, true, "LESSON");
        Player[] players = new Player[coins.length + 1];
        for (int i = 0; i <= coins.length; i++) {
            String id = "u" + (i + 1);
            room.roster.putIfAbsent(id, "Hoc sinh " + (i + 1));
            players[i] = engine.join(room, id, T0);
            room.connections.put(id, new Conn(id, false, null));
        }
        engine.startCountdown(room, T0);
        engine.tick(room, T0 + balance.getCountdownMs());
        for (int i = 0; i < coins.length; i++) players[i + 1].coins = coins[i];
        return players;
    }

    private Map<String, Object> breakVault(Room room, Player p) {
        p.hack.layer = 2;
        answer(room, p, "ok");
        return breakLayer(room, p);
    }

    @Test
    void aBrokenVaultOffersTheRichestClassmatesAndTypingACodeAttacks() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000, 0, 30, 40, 50, 60);
        breakVault(room, p[0]);
        assertThat(p[0].screen).isEqualTo(Screen.HACK_TARGET);
        assertThat(p[0].hack.targets).as("richest first, nobody without data").containsExactly("u2", "u7", "u6", "u5");
        assertThat(event(type(room, p[0], "m03"), 0)).as("not offered").containsEntry("kind", "TYPO");
        assertThat(engine.next(room, p[0], now)).as("only the terminal leaves the prompt").isFalse();
        List<HackEngine.Notice> sent = type(room, p[0], "M02");
        assertThat(sent).extracting(HackEngine.Notice::userId).containsExactly("u1", "u2", null);
        assertThat(event(sent, 0)).containsEntry("kind", "SENT").containsEntry("code", "m02");
        assertThat(event(sent, 1)).containsEntry("kind", "ALERT").containsEntry("code", "m01");
        assertThat(sent.get(2).type()).isEqualTo("hack.attack");
        assertThat(p[0].screen).as("the attacker does not wait for the outcome").isEqualTo(Screen.QUESTION);
        assertThat(p[1].hack.incomingCode).matches("chan \\d{4}");
        assertThat(p[1].coins).as("nothing moves until the attack is settled").isEqualTo(1000);
    }

    @Test
    void theBlockCodeTypedInTimeKeepsTheDataAndPaysABonus() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000);
        int had = breakVaultAndAttack(room, p);
        assertThat(event(type(room, p[1], "chan 0000"), 0)).containsEntry("kind", "TYPO");
        List<HackEngine.Notice> blocked = type(room, p[1], p[1].hack.incomingCode);
        assertThat(event(blocked, 0)).containsEntry("kind", "BLOCKED").containsEntry("gain", 30);
        assertThat(event(blocked, 1)).containsEntry("kind", "FAILED");
        assertThat(blocked.get(1).userId()).isEqualTo("u1");
        assertThat(p[1].coins).isEqualTo(1030);
        assertThat(p[0].coins).isEqualTo(had);
        assertThat(room.hackWins).isZero();
        assertThat(engine.hackTick(room, now + balance.getDefendMs())).as("the attack is over").isEmpty();
        assertThat(p[1].hack.immuneUntil).isEqualTo(now + balance.getImmuneMs());
    }

    private int breakVaultAndAttack(Room room, Player[] p) {
        breakVault(room, p[0]);
        type(room, p[0], p[1].hack.code);
        assertThat(p[1].hack.incomingBy).isEqualTo("u1");
        return p[0].coins;
    }

    @Test
    void anAttackNobodyBlockedTakesAFifthWhenTheTimeIsUp() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000);
        int had = breakVaultAndAttack(room, p);
        long due = p[1].hack.incomingEndsAt;
        assertThat(due).isEqualTo(now + balance.getDefendMs());
        assertThat(engine.hackTick(room, due - 1)).isEmpty();
        List<HackEngine.Notice> through = engine.hackTick(room, due);
        assertThat(event(through, 0)).containsEntry("kind", "ROBBED").containsEntry("amount", 200);
        assertThat(event(through, 1)).containsEntry("kind", "STOLE").containsEntry("amount", 200);
        assertThat(p[1].coins).isEqualTo(800);
        assertThat(p[0].coins).isEqualTo(had + 200);
        assertThat(room.hackWins).isEqualTo(1);
        // Resting after an attack: the next vault of the attacker finds nobody to go for and moves on.
        now = due;
        breakVault(room, p[0]);
        assertThat(p[0].screen).isEqualTo(Screen.QUESTION);
        now = due + balance.getImmuneMs();
        breakVault(room, p[0]);
        assertThat(p[0].screen).isEqualTo(Screen.HACK_TARGET);
    }

    @Test
    void aPauseStopsTheClockOfAnOpenAttack() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000);
        breakVaultAndAttack(room, p);
        long due = p[1].hack.incomingEndsAt;
        engine.pause(room, now + 1000);
        assertThat(engine.hackTick(room, due + 60_000)).as("nothing is settled while the teacher holds the game").isEmpty();
        engine.resume(room, now + 61_000);
        assertThat(p[1].hack.incomingEndsAt).isEqualTo(due + 60_000);
        assertThat(p[1].coins).isEqualTo(1000);
    }

    @Test
    void groupsNeverAttackTheirOwnAndAbsentPlayersAreLeftAlone() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000, 500, 5);
        p[0].team = 1;
        p[1].team = 1;
        p[2].team = 2;
        p[3].team = 2;
        room.groupSize = 4;
        room.connections.remove("u3");
        breakVault(room, p[0]);
        assertThat(p[0].hack.targets).containsExactly("u4");
        assertThat(GameViews.teamTotals(room)).containsExactly(Map.of("no", 1, "total", p[0].total() + p[1].total()), Map.of("no", 2, "total", 505));
        assertThat(event(type(room, p[0], "bo qua"), 0)).containsEntry("kind", "SKIPPED");
        assertThat(p[0].screen).isEqualTo(Screen.QUESTION);
        assertThat(p[3].hack.incomingBy).isNull();
    }

    @Test
    void withAttacksOffAVaultOnlyPays() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000);
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        breakVault(room, p[0]);
        assertThat(p[0].screen).isEqualTo(Screen.QUESTION);
    }

    @Test
    void theTerminalTakesAFewLinesASecondAndThePlayerSeesOnlyTheirOwnCodes() {
        Room room = room(5, "LESSON");
        Player[] p = raid(room, 1000);
        breakVaultAndAttack(room, p);
        String block = p[1].hack.incomingCode;
        assertThat(GameViews.playerState(room, p[0]).toString()).as("the attacker never gets the block code").doesNotContain(block);
        assertThat(GameViews.playerState(room, p[1]).toString()).contains(block);
        type(room, p[1], "chan");
        assertThatThrownBy(() -> engine.hackTyped(room, p[1], block, now + 50)).as("no guessing the code by machine")
                .isInstanceOf(GameException.class).extracting("code").isEqualTo("RATE_LIMITED");
        assertThat(p[1].hack.incomingBy).isEqualTo("u1");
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
