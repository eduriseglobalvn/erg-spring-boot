package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.game.TownTable.Plot;
import com.erg.ergspringboot.lms.internal.game.TownTable.Seat;
import com.erg.ergspringboot.lms.internal.game.TownTable.Table;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The rules of Phố Tri Thức, played in rounds, with the dice told what to show. */
class TownEngineTest {

    /** Dice come from here, one value per die; everything else random is its first choice. */
    private final Deque<Integer> dice = new ArrayDeque<>();
    private final RandomGenerator random = new RandomGenerator() {
        @Override
        public long nextLong() {
            return 0;
        }

        @Override
        public int nextInt(int bound) {
            return bound == 6 && !dice.isEmpty() ? dice.poll() - 1 : 0;
        }
    };
    /** "ok" is the right answer. */
    private final TownEngine engine = new TownEngine((kind, raw, key, max) ->
            new GradeResult("ok".equals(raw), false, BigDecimal.ZERO, false), random);
    private long now;

    private Room room(String... users) {
        Room room = new Room();
        room.id = "town-1";
        room.gameType = "TOWN";
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        room.status = Status.RUNNING;
        for (int i = 0; i < 3; i++) {
            Question q = new Question();
            q.id = "q" + i;
            q.kind = "single_choice";
            q.points = BigDecimal.ONE;
            q.answerKey = Map.of("correctChoiceId", "a");
            q.payload = Map.of("id", q.id);
            room.questions.add(q);
        }
        for (String user : users) {
            Player p = new Player();
            p.userId = user;
            p.displayName = user;
            p.team = 1;
            room.players.put(user, p);
            room.connections.put(user, new Conn(user, false, null));
        }
        engine.tick(room, now);
        // The sums of these tests were worked out for 800 in hand.
        if (table(room) != null) table(room).seats.values().forEach(seat -> seat.cash = 800);
        return room;
    }

    private static Table table(Room room) {
        return room.town.get(1);
    }

    private static Seat seat(Room room, String user) {
        return table(room).seats.get(user);
    }

    private void pass(Room room, long ms) {
        now += ms;
        engine.tick(room, now);
    }

    private Player player(Room room, String user) {
        return room.players.get(user);
    }

    /** Everybody throws, in the order of the table: two dice each, those of the first player first. The pieces arrive. */
    private void round(Room room, int... values) {
        for (int value : values) dice.add(value);
        for (Seat seat : List.copyOf(table(room).seats.values())) if (!seat.detained) engine.roll(room, player(room, seat.id), now);
        if (table(room).phase.equals("ROLL") || table(room).phase.equals("ROLLED")) pass(room, TownEngine.ROLL_MS);
        if (table(room).phase.equals("ROLLED")) pass(room, TownEngine.ROLLED_MS);
        assertThat(table(room).phase).isEqualTo("WALK");
    }

    private void arrive(Room room) {
        pass(room, TownEngine.WALK_MS);
        assertThat(table(room).phase).isEqualTo("QUESTION");
    }

    /** Answers one after the other, a tenth of a second apart. */
    private void answer(Room room, String user, boolean right) {
        now += 100;
        engine.answer(room, player(room, user), right ? "ok" : "no", now);
    }

    /** Lets the time run until the next round may be thrown for. */
    private void toNextRoll(Room room) {
        int round = table(room).round;
        for (int step = 0; step < 12 && table(room).round == round; step++) {
            now = room.clockZero + table(room).deadline;
            engine.tick(room, now);
        }
        assertThat(table(room).phase).isEqualTo("ROLL");
    }

    private static void give(Room room, int tile, String owner, int level) {
        Plot plot = new Plot();
        plot.owner = owner;
        plot.level = level;
        table(room).plots.put(tile, plot);
    }

    private static List<String> events(Room room) {
        return table(room).events.stream().map(e -> String.valueOf(e.get("type"))).toList();
    }

    @Test
    void everybodyWalksAtOnceAndAnswersForTheirOwnSquare() {
        Room room = room("u1", "u2");
        round(room, 1, 2, 2, 3);
        assertThat(seat(room, "u1").pos).isEqualTo(3);
        assertThat(seat(room, "u2").pos).isEqualTo(5);
        arrive(room);
        assertThat(seat(room, "u1").ask.purpose).isEqualTo("BUY");
        assertThat(seat(room, "u2").ask.tile).isEqualTo(5);
        assertThat(seat(room, "u2").ask.question).isNotEqualTo(seat(room, "u1").ask.question);

        answer(room, "u1", true);
        assertThat(table(room).phase).as("the table waits for u2").isEqualTo("QUESTION");
        assertThatThrownBy(() -> answer(room, "u1", true)).isInstanceOf(GameException.class);
        answer(room, "u2", false);
        assertThat(table(room).phase).isEqualTo("RESULT");
        assertThat(seat(room, "u1").energy).isEqualTo(1);

        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("DEAL");
        assertThatThrownBy(() -> engine.deal(room, player(room, "u2"), 1, now)).as("answered wrong").isInstanceOf(GameException.class);
        assertThatThrownBy(() -> engine.deal(room, player(room, "u1"), 3, now)).as("a tower needs the whole group").isInstanceOf(GameException.class);
        engine.deal(room, player(room, "u1"), 2, now);
        assertThat(table(room).plots.get(3).level).isEqualTo(2);
        assertThat(seat(room, "u1").cash).as("100 for the square, 50 for the level").isEqualTo(650);
        assertThat(room.players.get("u1").score).isEqualTo(800);
        assertThat(table(room).phase).as("nobody else chooses: the next round").isEqualTo("ROLL");
        assertThat(table(room).round).isEqualTo(2);
        assertThat(table(room).plots).doesNotContainKey(5);
    }

    @Test
    void aRoundGoesOnByItselfInAboutHalfAMinute() {
        Room room = room("u1", "u2", "u3", "u4");
        long began = now;
        dice.addAll(List.of(1, 2, 2, 3, 3, 4, 4, 4));
        toNextRoll(room);
        assertThat(seat(room, "u3").pos).as("thrown for the player").isEqualTo(7);
        assertThat(now - began).isLessThanOrEqualTo(35_000);
        // An empty chair keeps nobody waiting for its answer.
        room.connections.remove("u2");
        for (String user : List.of("u1", "u3", "u4")) engine.roll(room, player(room, user), now);
        assertThat(table(room).phase).isEqualTo("WALK");
        arrive(room);
        for (String user : List.of("u1", "u3", "u4")) answer(room, user, false);
        assertThat(table(room).phase).isEqualTo("RESULT");
    }

    @Test
    void theFastestRightAnswerWinsAFreeSquareTwoPlayersCameTo() {
        Room room = room("u1", "u2");
        round(room, 1, 2, 1, 2);
        arrive(room);
        assertThat(seat(room, "u1").ask.question).isEqualTo(seat(room, "u2").ask.question);
        assertThat(seat(room, "u1").ask.with).containsExactly("u2");
        answer(room, "u2", true);
        answer(room, "u1", true);
        assertThat(seat(room, "u1").cash).as("right but slower").isEqualTo(800 + TownEngine.BONUS);
        assertThat(seat(room, "u1").deal).isNull();
        assertThat(seat(room, "u2").deal.kind).isEqualTo("BUILD");
        toNextRoll(room);
        assertThat(table(room).plots.get(3).owner).as("no choice made: the stall").isEqualTo("u2");
        assertThat(seat(room, "u2").cash).isEqualTo(700);
    }

    @Test
    void aSquareBothPlayersMissedIsAuctioned() {
        Room room = room("u1", "u2");
        round(room, 1, 2, 1, 2);
        arrive(room);
        answer(room, "u1", false);
        answer(room, "u2", false);
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("AUCTION");
        assertThat(table(room).auction.bid).as("bids start at half the price").isEqualTo(50);

        engine.bid(room, player(room, "u2"), 50, now);
        assertThatThrownBy(() -> engine.bid(room, player(room, "u1"), 55, now)).isInstanceOf(GameException.class);
        engine.bid(room, player(room, "u1"), 60, now);
        now = room.clockZero + table(room).auction.deadline - 1000;
        engine.bid(room, player(room, "u2"), 100, now);
        assertThat(table(room).auction.deadline - now).as("a late bid gives the others a moment").isEqualTo(TownEngine.BID_EXTENDS_MS);
        now = room.clockZero + table(room).auction.latest - 1;
        engine.bid(room, player(room, "u1"), 110, now);
        assertThat(table(room).auction.deadline).as("but not for ever").isEqualTo(table(room).auction.latest);
        pass(room, 1);
        assertThat(table(room).plots.get(3).owner).isEqualTo("u1");
        assertThat(seat(room, "u1").cash).isEqualTo(690);
        assertThat(table(room).phase).isEqualTo("ROLL");
    }

    @Test
    void playersWhoMeetElsewhereDuelAndStillSettleTheSquare() {
        Room room = room("u1", "u2", "u3");
        give(room, 3, "u3", 1);
        round(room, 1, 2, 1, 2, 3, 4);
        arrive(room);
        answer(room, "u1", true);
        answer(room, "u2", true);
        answer(room, "u3", false);
        assertThat(events(room)).contains("duel", "rent");
        assertThat(seat(room, "u1").cash).as("won the duel, paid the rent of 20 less 5%").isEqualTo(800 + TownEngine.DUEL - 19);
        assertThat(seat(room, "u2").cash).isEqualTo(800 - TownEngine.DUEL - 19);
        assertThat(seat(room, "u3").cash).isEqualTo(800 + 38);
    }

    @Test
    void aRightAnswerOnARivalsSquareLetsThePlayerTakeItForTwiceItsWorth() {
        Room room = room("u1", "u2");
        give(room, 3, "u2", 2);
        round(room, 1, 2, 2, 3);
        arrive(room);
        answer(room, "u2", false);
        answer(room, "u1", true);
        assertThat(seat(room, "u1").cash).as("rent 50, 5% off").isEqualTo(800 - 47);
        pass(room, TownEngine.RESULT_MS);
        engine.deal(room, player(room, "u1"), 1, now);
        assertThat(table(room).plots.get(3).owner).isEqualTo("u1");
        assertThat(seat(room, "u1").cash).as("twice 150").isEqualTo(800 - 47 - 300);
        assertThat(seat(room, "u2").cash).isEqualTo(800 + 47 + 300);
    }

    @Test
    void aTowerNeedsTheWholeGroup() {
        Room room = room("u1", "u2");
        give(room, 3, "u1", 2);
        assertThat(TownTable.maxLevel(table(room), 3, "u1")).isEqualTo(2);
        round(room, 1, 2, 2, 3);
        arrive(room);
        assertThat(seat(room, "u1").ask.purpose).as("nothing left to build").isEqualTo("BONUS");
        give(room, 1, "u1", 1);
        give(room, 5, "u1", 1);
        assertThat(TownTable.maxLevel(table(room), 3, "u1")).isEqualTo(3);
        assertThat(TownTable.maxLevel(table(room), 4, "u1")).as("a bus stop is never built on").isEqualTo(1);
    }

    @Test
    void theWholeGroupAndTheLastMinutesDoubleTheRent() {
        Room room = room("u1", "u2");
        give(room, 1, "u1", 1);
        give(room, 3, "u1", 1);
        assertThat(TownTable.rent(table(room), 1)).isEqualTo(20);
        give(room, 5, "u1", 3);
        assertThat(TownTable.rent(table(room), 1)).isEqualTo(40);
        assertThat(TownTable.rent(table(room), 5)).as("120 at level 3, doubled").isEqualTo(240);
        give(room, 4, "u2", 1);
        give(room, 14, "u2", 1);
        assertThat(TownTable.rent(table(room), 4)).isEqualTo(80);

        room.endsAt = now + TownEngine.RUSH_MS + 1;
        engine.tick(room, now);
        assertThat(table(room).rush).isFalse();
        pass(room, 1);
        assertThat(TownTable.rent(table(room), 5)).isEqualTo(480);
        assertThat(events(room)).contains("rush");
    }

    // ---- detention ----

    @Test
    void threeRightAnswersInARowOpenDetention() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 25;
        round(room, 2, 3, 1, 2);
        assertThat(seat(room, "u1").pos).isEqualTo(TownBoard.DETENTION);
        assertThat(seat(room, "u1").detained).isTrue();
        arrive(room);
        answer(room, "u1", true);
        answer(room, "u1", false);
        assertThat(seat(room, "u1").freeStreak).as("a wrong one starts over").isZero();
        answer(room, "u1", true);
        assertThatThrownBy(() -> answer(room, "u1", true)).as("three questions a round").isInstanceOf(GameException.class);
        assertThatThrownBy(() -> engine.roll(room, player(room, "u1"), now)).isInstanceOf(GameException.class);
        toNextRoll(room);
        assertThat(seat(room, "u1").freeStreak).as("the row goes on in the next round").isEqualTo(1);

        assertThatThrownBy(() -> engine.roll(room, player(room, "u1"), now)).as("no throw from detention").isInstanceOf(GameException.class);
        round(room, 1, 1);
        arrive(room);
        answer(room, "u1", true);
        answer(room, "u1", true);
        assertThat(seat(room, "u1").detained).isFalse();
        toNextRoll(room);
        round(room, 1, 2, 1, 2);
        assertThat(seat(room, "u1").pos).isEqualTo(TownBoard.DETENTION + 3);
    }

    @Test
    void aFifthOfEverythingBuysThePlayerOutInTimeToThrow() {
        Room room = room("u1", "u2");
        give(room, 1, "u1", 1);
        TownSquares.detain(table(room), seat(room, "u1"), "RECESS");
        engine.bail(room, player(room, "u1"));
        assertThat(seat(room, "u1").cash).as("a fifth of 800 and a square of 100").isEqualTo(800 - 180);
        round(room, 1, 2, 1, 2);
        assertThat(seat(room, "u1").pos).isEqualTo(TownBoard.DETENTION + 3);

        TownSquares.detain(table(room), seat(room, "u2"), "RECESS");
        seat(room, "u2").cash = 0;
        give(room, 3, "u2", 1);
        toNextRoll(room);
        assertThatThrownBy(() -> engine.bail(room, player(room, "u2"))).as("not enough in hand").isInstanceOf(GameException.class);
    }

    @Test
    void sixWrongAnswersInARowLeadToDetentionAndARightOneStartsTheCountAgain() {
        Room room = room("u1", "u2");
        seat(room, "u1").wrongs = 5;
        seat(room, "u2").wrongs = 5;
        round(room, 1, 2, 2, 3);
        arrive(room);
        answer(room, "u1", false);
        answer(room, "u2", true);
        assertThat(seat(room, "u1").detained).isTrue();
        assertThat(seat(room, "u1").wrongs).isZero();
        assertThat(seat(room, "u2").detained).isFalse();
        assertThat(seat(room, "u2").wrongs).isZero();
    }

    @Test
    void detentionEarnsNoRentAndEndsAfterFiveRounds() {
        Room room = room("u1", "u2");
        give(room, 3, "u1", 1);
        TownSquares.detain(table(room), seat(room, "u1"), "RECESS");
        round(room, 1, 2);
        arrive(room);
        answer(room, "u2", false);
        toNextRoll(room);
        assertThat(events(room)).contains("norent").doesNotContain("rent");
        for (int round = 1; round < TownEngine.DETENTION_ROUNDS; round++) {
            assertThat(seat(room, "u1").detained).isTrue();
            toNextRoll(room);
        }
        assertThat(seat(room, "u1").detained).isTrue();
        toNextRoll(room);
        assertThat(seat(room, "u1").detained).isFalse();
    }

    @Test
    void walkingOntoTheDetentionSquareIsOnlyAVisit() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 5;
        round(room, 2, 3, 1, 2);
        assertThat(seat(room, "u1").detained).isFalse();
        assertThat(seat(room, "u1").energy).isEqualTo(TownEngine.MAX_ENERGY);
    }

    // ---- cards, debts, trades ----

    @Test
    void cardsFromTheHandActBeforeTheThrow() {
        Room room = room("u1", "u2", "u3");
        seat(room, "u1").hand.add("SUMMON");
        seat(room, "u1").hand.add("SWAP");
        seat(room, "u2").hand.add("PARDON");
        engine.card(room, player(room, "u1"), "SUMMON", "u2", now);
        assertThat(seat(room, "u2").detained).as("the pardon plays itself").isFalse();
        assertThat(seat(room, "u2").hand).isEmpty();
        assertThatThrownBy(() -> engine.card(room, player(room, "u1"), "SWAP", "u2", now)).as("one card a round").isInstanceOf(GameException.class);

        toNextRoll(room);
        seat(room, "u1").pos = 4;
        seat(room, "u3").pos = 14;
        engine.card(room, player(room, "u1"), "SWAP", "u3", now);
        assertThat(seat(room, "u1").pos).isEqualTo(14);
        assertThat(seat(room, "u3").pos).isEqualTo(4);

        toNextRoll(room);
        seat(room, "u1").hand.add("COLLECT");
        table(room).plots.clear();
        give(room, 3, "u2", 1);
        seat(room, "u3").pos = 0;
        List.of("u1", "u2", "u3").forEach(user -> seat(room, user).cash = 800);
        seat(room, "u1").pos = 20;
        seat(room, "u2").pos = 5;
        engine.card(room, player(room, "u1"), "COLLECT", "u2", now);
        round(room, 1, 2, 1, 1, 1, 2);
        arrive(room);
        List.of("u1", "u2", "u3").forEach(user -> answer(room, user, false));
        assertThat(seat(room, "u1").cash).as("the rent u3 owed u2").isEqualTo(820);
        assertThat(seat(room, "u2").cash).isEqualTo(800);
    }

    @Test
    void whoCannotPayChoosesWhatToSellAndTheRestIsForgiven() {
        Room room = room("u1", "u2");
        give(room, 31, "u2", 2);
        give(room, 1, "u1", 2);
        give(room, 7, "u1", 1);
        seat(room, "u1").cash = 100;
        seat(room, "u1").pos = 28;
        assertThat(TownTable.rent(table(room), 31)).isEqualTo(170);
        round(room, 1, 2, 2, 3);
        arrive(room);
        answer(room, "u1", false);
        answer(room, "u2", false);
        assertThat(TownTable.debt(seat(room, "u1"))).isEqualTo(70);
        assertThat(seat(room, "u2").cash).isEqualTo(900);
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("DEAL");
        assertThatThrownBy(() -> engine.sell(room, player(room, "u1"), 31, now)).as("not theirs").isInstanceOf(GameException.class);
        engine.sell(room, player(room, "u1"), 7, now);
        assertThat(seat(room, "u1").debts).isEmpty();
        assertThat(seat(room, "u1").cash).isZero();
        assertThat(seat(room, "u2").cash).isEqualTo(970);
        assertThat(table(room).plots).doesNotContainKey(7).containsKey(1);
        assertThat(table(room).phase).isEqualTo("ROLL");

        // Nobody chooses: everything goes, and what is missing is forgiven.
        TownTable.pay(table(room), seat(room, "u1"), seat(room, "u2"), 500);
        TownTable.sellOut(table(room), seat(room, "u1"));
        assertThat(table(room).plots).doesNotContainKey(1);
        assertThat(seat(room, "u2").cash).as("a level for 25 and the square for 50").isEqualTo(970 + 75);
        assertThat(seat(room, "u1").debts).isEmpty();
        assertThat(events(room)).contains("forgiven");
    }

    @Test
    void playersTradeSquaresAndMoney() {
        Room room = room("u1", "u2", "u3");
        give(room, 1, "u1", 1);
        give(room, 3, "u1", 1);
        give(room, 5, "u2", 1);
        give(room, 11, "u1", 1);
        assertThatThrownBy(() -> engine.offer(room, player(room, "u1"), "u2", List.of(5), List.of(), 0, now)).as("not theirs").isInstanceOf(GameException.class);
        assertThatThrownBy(() -> engine.offer(room, player(room, "u1"), "u2", List.of(), List.of(5), 900, now)).as("too much").isInstanceOf(GameException.class);
        assertThatThrownBy(() -> engine.offer(room, player(room, "u1"), "u2", List.of(11, 11), List.of(5), 0, now)).isInstanceOf(GameException.class);
        engine.offer(room, player(room, "u1"), "u2", List.of(11), List.of(5), 100, now);
        long id = table(room).offers.getFirst().id;
        assertThatThrownBy(() -> engine.offer(room, player(room, "u1"), "u3", List.of(1), List.of(), 0, now)).as("one a round").isInstanceOf(GameException.class);
        assertThatThrownBy(() -> engine.reply(room, player(room, "u3"), id, true, now)).as("not to them").isInstanceOf(GameException.class);
        engine.reply(room, player(room, "u2"), id, true, now);
        assertThat(table(room).plots.get(5).owner).isEqualTo("u1");
        assertThat(table(room).plots.get(11).owner).isEqualTo("u2");
        assertThat(seat(room, "u2").cash).isEqualTo(900);
        assertThat(events(room)).contains("traded", "group");

        engine.offer(room, player(room, "u2"), "u1", List.of(11), List.of(), -100, now);
        assertThat(table(room).offers).hasSize(1);
        table(room).deadline = Long.MAX_VALUE;
        pass(room, TownDeals.OFFER_MS);
        assertThat(table(room).offers).as("nobody answered").isEmpty();
    }

    @Test
    void aChoiceOutlivesATradeThatTookItsGroundAway() {
        Room room = room("u1", "u2");
        give(room, 1, "u1", 1);
        give(room, 3, "u1", 2);
        give(room, 5, "u1", 1);
        round(room, 1, 2, 2, 5);
        arrive(room);
        answer(room, "u1", true);
        answer(room, "u2", false);
        assertThat(seat(room, "u1").deal.kind).isEqualTo("BUILD");
        engine.offer(room, player(room, "u1"), "u2", List.of(5), List.of(), 0, now);
        engine.reply(room, player(room, "u2"), table(room).offers.getFirst().id, true, now);
        toNextRoll(room);
        assertThat(table(room).plots.get(3).level).as("no tower without the group").isEqualTo(2);
    }

    // ---- energy, bells, express ----

    @Test
    void energyBuysAShieldAFewSquaresMoreOrASecondThrow() {
        Room room = room("u1", "u2");
        give(room, 7, "u2", 1);
        seat(room, "u1").energy = 3;
        engine.shield(room, player(room, "u1"));
        dice.addAll(List.of(2, 3, 1, 2));
        engine.roll(room, player(room, "u1"), now);
        assertThatThrownBy(() -> engine.go(room, player(room, "u1"), 4, now)).isInstanceOf(GameException.class);
        engine.go(room, player(room, "u1"), 2, now);
        assertThat(table(room).phase).as("u2 has not thrown yet").isEqualTo("ROLL");
        engine.roll(room, player(room, "u2"), now);
        assertThat(seat(room, "u1").pos).as("5 thrown, 2 further").isEqualTo(7);
        arrive(room);
        answer(room, "u1", false);
        answer(room, "u2", false);
        assertThat(seat(room, "u1").cash).as("the shield paid the rent").isEqualTo(800);
        toNextRoll(room);

        seat(room, "u1").energy = 2;
        seat(room, "u1").pos = 0;
        dice.addAll(List.of(1, 2, 1, 2, 3, 5));
        engine.roll(room, player(room, "u1"), now);
        engine.roll(room, player(room, "u2"), now);
        assertThat(table(room).phase).as("a moment to change the throw").isEqualTo("ROLLED");
        engine.reroll(room, player(room, "u1"), now);
        assertThatThrownBy(() -> engine.reroll(room, player(room, "u1"), now)).isInstanceOf(GameException.class);
        pass(room, TownEngine.ROLLED_MS);
        assertThat(seat(room, "u1").pos).as("the second throw counts").isEqualTo(8);
    }

    @Test
    void theBellRingsEveryThreeMinutesAndTheGoldOneDoublesTheSalary() {
        assertThat(TownEngine.bell(0)).isEmpty();
        assertThat(TownEngine.bell(TownEngine.BELL_EVERY_MS)).isEqualTo("GOLD");
        assertThat(TownEngine.bell(TownEngine.BELL_EVERY_MS + TownEngine.BELL_LASTS_MS)).isEmpty();
        assertThat(TownEngine.bell(2 * TownEngine.BELL_EVERY_MS + 1)).isEqualTo("MARKET");
        assertThat(TownEngine.bell(3 * TownEngine.BELL_EVERY_MS + 1)).isEqualTo("ORAL");

        Room room = room("u1");
        table(room).deadline = Long.MAX_VALUE;
        now = TownEngine.BELL_EVERY_MS;
        engine.tick(room, now);
        seat(room, "u1").pos = 38;
        round(room, 1, 1);
        assertThat(seat(room, "u1").cash).as("past the gate").isEqualTo(800 + 2 * TownEngine.SALARY);
        arrive(room);
        answer(room, "u1", true);
        assertThat(seat(room, "u1").cash).isEqualTo(800 + 2 * TownEngine.SALARY + 2 * TownEngine.BONUS);
    }

    @Test
    void theExpressBusTakesThePlayerToASquareOfTheirChoice() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 17;
        round(room, 1, 2, 1, 2);
        assertThatThrownBy(() -> engine.fly(room, player(room, "u2"), 31, now)).isInstanceOf(GameException.class);
        engine.fly(room, player(room, "u1"), 31, now);
        pass(room, TownEngine.WALK_MS);
        assertThat(seat(room, "u1").ask.purpose).isEqualTo("BUY");
        assertThat(seat(room, "u1").ask.tile).isEqualTo(31);
    }

    @Test
    void aPlayerSeesOnlyTheirOwnQuestionAndHand() {
        Room room = room("u1", "u2");
        seat(room, "u1").hand.add("SWAP");
        round(room, 1, 2, 2, 3);
        arrive(room);
        answer(room, "u1", true);
        Map<String, Object> seen = TownTable.view(room, table(room), "u2", now);
        assertThat(seen.get("hand")).isEqualTo(List.of());
        assertThat(((Map<?, ?>) seen.get("ask")).get("question")).isEqualTo(room.questions.get(seat(room, "u2").ask.question).payload);
        assertThat(((Map<?, ?>) ((List<?>) seen.get("seats")).getFirst()).get("right")).as("told only with the result").isNull();
    }

    @Test
    void theBoardHasTwentyFourPlotsInEightGroupsAndABusStopOnEverySide() {
        assertThat(TownBoard.TILES).hasSize(TownBoard.SIZE);
        for (int group = 1; group <= 8; group++) {
            int wanted = group;
            assertThat(TownBoard.TILES.stream().filter(t -> t.group() == wanted)).hasSize(3);
        }
        assertThat(List.of(4, 14, 24, 34)).allMatch(i -> TownBoard.tile(i).kind() == TownBoard.Kind.BUS);
        assertThat(TownBoard.tile(TownBoard.EXPRESS).kind()).isEqualTo(TownBoard.Kind.EXPRESS);
    }

    /** Over the socket: a room of this game starts in tables, and each player gets their table. */
    @Test
    void overTheSocketEveryPlayerGetsTheirTable() {
        ObjectMapper mapper = new ObjectMapper();
        GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), mapper,
                mock(GameSnapshotStore.class), mock(GameResultWriter.class));
        long[] clock = {5_000_000L};
        manager.clock = () -> clock[0];
        Room room = room();
        room.town.clear();
        room.status = Status.LOBBY;
        room.hostUserId = "teacher";
        room.durationMinutes = 5;
        room.roster.put("s0", "An");
        room.roster.put("s1", "Binh");
        manager.register(room);
        assertThat(room.mode).isEqualTo("TEAM");
        assertThat(room.groupSize).isEqualTo(4);

        List<JsonNode> seen = new ArrayList<>();
        RealtimeSink sink = new RealtimeSink() {
            @Override
            public void send(String frameJson) {
                seen.add(mapper.readTree(frameJson));
            }

            @Override
            public void close() { }
        };
        manager.connect(mock(RealtimeSink.class), room, "teacher");
        Conn s0 = manager.connect(sink, room, "s0");
        manager.connect(mock(RealtimeSink.class), room, "s1");
        manager.onMessage(room, manager.connect(mock(RealtimeSink.class), room, "teacher"), "host.start", mapper.createObjectNode());
        clock[0] += 3_100;
        manager.locked(room, at -> manager.tick(room, at));
        assertThat(room.status).isEqualTo(Status.RUNNING);
        clock[0] += 250;
        manager.locked(room, at -> manager.tick(room, at));

        JsonNode first = seen.reversed().stream().filter(n -> n.path("type").asString("").equals("town")).findFirst().orElseThrow().path("data");
        assertThat(first.path("seats")).hasSize(2);
        assertThat(first.path("phase").asString("")).isEqualTo("ROLL");

        manager.onMessage(room, s0, "town.roll", mapper.createObjectNode());
        JsonNode rolled = seen.reversed().stream().filter(n -> n.path("type").asString("").equals("town")).findFirst().orElseThrow().path("data");
        assertThat(rolled.path("seats").findValues("rolled").stream().filter(JsonNode::asBoolean)).hasSize(1);
        assertThat(rolled.path("events").get(0).path("type").asString("")).isEqualTo("rolled");
    }
}
