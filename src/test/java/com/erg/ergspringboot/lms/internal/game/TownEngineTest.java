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

/** The turn-based rules of Phố Tri Thức, with the dice told what to show. */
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

    /** Lets the time run until the next player may roll. */
    private void toNextRoll(Room room) {
        for (int step = 0; step < 8 && (step == 0 || !table(room).phase.equals("ROLL")); step++) pass(room, 30_000);
        table(room).deadline = now + TownEngine.ROLL_MS;
    }

    /** The player whose turn it is throws these dice and walks. */
    private void roll(Room room, String user, int first, int second) {
        dice.add(first);
        dice.add(second);
        engine.roll(room, room.players.get(user), now);
    }

    private void answer(Room room, String user, boolean right) {
        engine.answer(room, room.players.get(user), right ? "ok" : "no", now);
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
    void theBuyerChoosesWhatToBuildOrLeavesTheSquareToTheAuction() {
        Room room = room("u1", "u2");
        roll(room, "u1", 1, 2);
        answer(room, "u1", true);
        answer(room, "u2", true);
        assertThat(table(room).plots).as("nothing is bought before the choice").isEmpty();
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("DEAL");
        assertThatThrownBy(() -> engine.deal(room, room.players.get("u2"), 1, now)).as("not their turn").isInstanceOf(GameException.class);
        assertThatThrownBy(() -> engine.deal(room, room.players.get("u1"), 4, now)).isInstanceOf(GameException.class);

        engine.deal(room, room.players.get("u1"), 3, now);
        assertThat(table(room).plots.get(3).level).isEqualTo(3);
        assertThat(seat(room, "u1").cash).as("100 for the square, 50 a level").isEqualTo(600);
        assertThat(table(room).phase).isEqualTo("ROLL");

        // The next player answers right too, and does not want the square: the table bids for it.
        roll(room, "u2", 2, 3);
        pass(room, TownEngine.ROLLED_MS);
        answer(room, "u1", false);
        answer(room, "u2", true);
        pass(room, TownEngine.RESULT_MS);
        engine.deal(room, room.players.get("u2"), 0, now);
        assertThat(table(room).phase).isEqualTo("AUCTION");
        assertThat(table(room).auction.tile).isEqualTo(5);
    }

    @Test
    void anOwnerBuildsHigherOnlyWhenTheyComeByAndAnswerRight() {
        Room room = room("u1", "u2");
        give(room, 3, "u1", 1);
        roll(room, "u1", 1, 2);
        assertThat(table(room).ask.purpose).isEqualTo("UPGRADE");
        answer(room, "u1", true);
        answer(room, "u2", false);
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("DEAL");
        pass(room, TownDeals.DEAL_MS);
        assertThat(table(room).plots.get(3).level).as("time ran out: one step").isEqualTo(2);
        assertThat(seat(room, "u1").cash).as("the bonus of a right answer, less half the square's price for the level")
                .isEqualTo(800 + TownEngine.BONUS - 50);
    }

    @Test
    void aRightAnswerOnARivalsSquareLetsThePlayerTakeItForTwiceItsWorth() {
        Room room = room("u1", "u2");
        give(room, 3, "u2", 2);
        roll(room, "u1", 1, 2);
        answer(room, "u1", true);
        answer(room, "u2", false);
        assertThat(seat(room, "u1").cash).as("rent 50, 5% off").isEqualTo(800 - 47);
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("DEAL");
        assertThat(table(room).deal.kind).isEqualTo("TAKEOVER");

        engine.deal(room, room.players.get("u1"), 1, now);
        assertThat(table(room).plots.get(3).owner).isEqualTo("u1");
        assertThat(table(room).plots.get(3).level).isEqualTo(2);
        assertThat(seat(room, "u1").cash).as("twice 150").isEqualTo(800 - 47 - 300);
        assertThat(seat(room, "u2").cash).isEqualTo(800 + 47 + 300);
    }

    @Test
    void aRightAnswerBuysTheSquareAndTheTurnPassesOn() {
        Room room = room("u1", "u2");
        roll(room, "u1", 1, 2);
        assertThat(table(room).phase).isEqualTo("QUESTION");
        assertThat(table(room).ask.purpose).isEqualTo("BUY");

        answer(room, "u1", true);
        assertThat(table(room).phase).as("the table waits for u2").isEqualTo("QUESTION");
        answer(room, "u2", true);

        assertThat(table(room).phase).isEqualTo("RESULT");
        assertThat(seat(room, "u2").energy).as("a right answer charges anybody").isEqualTo(1);
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).as("the buyer may choose a building").isEqualTo("DEAL");

        pass(room, TownDeals.DEAL_MS);
        assertThat(table(room).plots.get(3).owner).as("no choice made: the stall").isEqualTo("u1");
        assertThat(seat(room, "u1").cash).isEqualTo(700);
        assertThat(room.players.get("u1").score).as("the square counts at its price").isEqualTo(800);
        assertThat(table(room).phase).isEqualTo("ROLL");
        assertThat(table(room).order.get(table(room).turn)).isEqualTo("u2");
        assertThatThrownBy(() -> roll(room, "u1", 1, 1)).isInstanceOf(GameException.class);
    }

    @Test
    void aSquareNobodyBoughtIsAuctionedToTheTable() {
        Room room = room("u1", "u2");
        roll(room, "u1", 1, 2);
        answer(room, "u1", false);
        answer(room, "u2", false);
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("AUCTION");
        assertThat(table(room).auction.bid).as("bids start at half the price").isEqualTo(50);

        engine.bid(room, room.players.get("u2"), 50, now);
        assertThatThrownBy(() -> engine.bid(room, room.players.get("u1"), 55, now)).isInstanceOf(GameException.class);
        engine.bid(room, room.players.get("u1"), 60, now);
        engine.bid(room, room.players.get("u2"), 90, now);
        // A bid near the end gives the others a few seconds more, but never past the auction's limit.
        now += TownEngine.AUCTION_MS - 1000;
        engine.bid(room, room.players.get("u2"), 100, now);
        assertThat(table(room).auction.deadline - table(room).auction.latest)
                .isEqualTo(TownEngine.BID_EXTENDS_MS - 1000 - TownEngine.AUCTION_MAX_MS + TownEngine.AUCTION_MS);
        now = room.clockZero + table(room).auction.latest - 1;
        engine.bid(room, room.players.get("u1"), 110, now);
        engine.bid(room, room.players.get("u2"), 120, now);
        assertThat(table(room).auction.deadline).isEqualTo(table(room).auction.latest);
        pass(room, 1);

        assertThat(table(room).plots.get(3).owner).isEqualTo("u2");
        assertThat(seat(room, "u2").cash).isEqualTo(680);
        assertThat(table(room).phase).isEqualTo("ROLL");
    }

    @Test
    void aRightAnswerTakesALittleOffTheRentAndTheOwnerEarnsForTheirs() {
        Room room = room("u1", "u2");
        give(room, 3, "u2", 2);
        assertThat(TownTable.rent(table(room), 3)).as("level 2 of a 100 square").isEqualTo(50);

        roll(room, "u1", 1, 2);
        assertThat(table(room).ask.purpose).isEqualTo("RENT");
        answer(room, "u1", true);
        answer(room, "u2", true);

        assertThat(seat(room, "u1").cash).as("5% off for a single choice").isEqualTo(800 - 47);
        assertThat(seat(room, "u2").cash).isEqualTo(800 + 47 + TownEngine.OWNER_BONUS);

        // A question that takes more than one click takes 10% off.
        room.questions.forEach(q -> q.kind = "fill_blank");
        toNextRoll(room);
        seat(room, "u1").pos = 0;
        table(room).turn = 0;
        roll(room, "u1", 1, 2);
        pass(room, TownEngine.ROLLED_MS);
        answer(room, "u1", true);
        answer(room, "u2", false);
        assertThat(events(room)).contains("rent");
        assertThat(table(room).events.getLast().get("amount")).isEqualTo(45);
    }

    @Test
    void theWholeGroupDoublesTheRentAndBusStopsCountTogether() {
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
    }

    @Test
    void whoCannotPaySellsAndIsNeverOutOfTheGame() {
        Room room = room("u1", "u2");
        give(room, 31, "u2", 3);
        give(room, 32, "u2", 1);
        give(room, 35, "u2", 1);
        give(room, 1, "u1", 2);
        seat(room, "u1").cash = 100;
        seat(room, "u1").pos = 28;
        assertThat(TownTable.rent(table(room), 31)).isEqualTo(680);

        roll(room, "u1", 1, 2);
        answer(room, "u1", false);
        answer(room, "u2", false);

        // 100 in hand, a level sold for 25 and the square for 50: 175 of the 680 is all there is.
        assertThat(table(room).plots).doesNotContainKey(1);
        assertThat(seat(room, "u1").cash).isZero();
        assertThat(seat(room, "u2").cash).isEqualTo(800 + 175);
        assertThat(events(room)).contains("sold", "rent");

        pass(room, TownEngine.RESULT_MS);
        roll(room, "u2", 1, 2);
        answer(room, "u1", false);
        answer(room, "u2", false);
        pass(room, TownEngine.RESULT_MS);
        pass(room, TownEngine.AUCTION_MS);
        assertThat(table(room).order.get(table(room).turn)).isEqualTo("u1");
        assertThat(seat(room, "u1").cash).as("relief at the start of the turn").isEqualTo(TownEngine.RELIEF);
    }

    @Test
    void recessSendsThePlayerToDetentionAndOnlyADoubleLetsThemOut() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 25;
        roll(room, "u1", 2, 3);
        assertThat(seat(room, "u1").pos).isEqualTo(TownBoard.DETENTION);
        assertThat(seat(room, "u1").detained).isTrue();
        assertThat(events(room)).contains("detained");
        toNextRoll(room);

        roll(room, "u2", 1, 2);
        toNextRoll(room);
        int cash = seat(room, "u1").cash;
        roll(room, "u1", 1, 2);
        assertThat(seat(room, "u1").pos).as("a plain roll keeps them in").isEqualTo(TownBoard.DETENTION);
        assertThat(seat(room, "u1").cash).as("no salary, nothing asked").isEqualTo(cash);
        assertThat(events(room)).contains("stayed");
        assertThat(table(room).order.get(table(room).turn)).isEqualTo("u2");
        table(room).deadline = now + TownEngine.ROLL_MS;

        roll(room, "u2", 1, 2);
        toNextRoll(room);
        roll(room, "u1", 2, 3);
        assertThat(seat(room, "u1").pos).as("one turn out, then free").isEqualTo(TownBoard.DETENTION + 5);
    }

    @Test
    void aDoubleLeavesDetentionAtOnceButGivesNoExtraTurn() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 25;
        roll(room, "u1", 2, 3);
        toNextRoll(room);
        roll(room, "u2", 1, 2);
        toNextRoll(room);
        roll(room, "u1", 3, 3);
        assertThat(events(room)).contains("freed");
        assertThat(seat(room, "u1").detained).isFalse();
        assertThat(seat(room, "u1").pos).isEqualTo(TownBoard.DETENTION + 6);
        toNextRoll(room);
        assertThat(table(room).order.get(table(room).turn)).isEqualTo("u2");
    }

    @Test
    void detentionLeavesAnOrdinaryVisitToTheCanteenAlone() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 5;
        roll(room, "u1", 2, 3);
        assertThat(seat(room, "u1").pos).isEqualTo(TownBoard.DETENTION);
        assertThat(seat(room, "u1").detained).isFalse();
        assertThat(events(room)).contains("canteen");
    }

    @Test
    void doublesGiveAnotherTurnButNotForEver() {
        Room room = room("u1", "u2");
        for (int extra = 0; extra < 2; extra++) {
            roll(room, "u1", 6, 6);
            toNextRoll(room);
            assertThat(table(room).order.get(table(room).turn)).isEqualTo("u1");
        }
        roll(room, "u1", 6, 6);
        toNextRoll(room);
        assertThat(table(room).order.get(table(room).turn)).isEqualTo("u2");
    }

    @Test
    void aTableThatWaitsMovesOnByItself() {
        Room room = room("u1", "u2");
        dice.addAll(List.of(1, 2));
        pass(room, TownEngine.ROLL_MS);
        assertThat(table(room).phase).as("rolled for the player").isEqualTo("QUESTION");
        assertThat(seat(room, "u1").pos).isEqualTo(3);

        pass(room, TownEngine.ANSWER_MS + 3_000);
        assertThat(table(room).phase).as("nobody answered: the square stays free").isEqualTo("RESULT");
        assertThat(table(room).plots).isEmpty();

        // An empty chair rolls at once.
        room.connections.remove("u2");
        pass(room, TownEngine.RESULT_MS);
        assertThat(table(room).phase).isEqualTo("AUCTION");
        pass(room, TownEngine.AUCTION_MS);
        assertThat(table(room).order.get(table(room).turn)).isEqualTo("u2");
        assertThat(table(room).deadline - now).isEqualTo(TownEngine.AWAY_MS);
        // And nobody waits for its answer.
        dice.addAll(List.of(1, 1));
        pass(room, TownEngine.AWAY_MS);
        answer(room, "u1", true);
        assertThat(table(room).phase).isEqualTo("RESULT");
    }

    @Test
    void energyBuysAShieldAndAFewSquaresMore() {
        Room room = room("u1", "u2");
        give(room, 7, "u2", 1);
        seat(room, "u1").energy = 3;

        engine.shield(room, room.players.get("u1"));
        assertThat(seat(room, "u1").energy).isEqualTo(1);
        roll(room, "u1", 2, 3);
        assertThat(table(room).phase).as("with energy the player may still change the throw").isEqualTo("ROLLED");
        assertThatThrownBy(() -> engine.go(room, room.players.get("u1"), 4, now)).isInstanceOf(GameException.class);
        engine.go(room, room.players.get("u1"), 2, now);
        assertThat(seat(room, "u1").pos).as("5 thrown, 2 further").isEqualTo(7);
        assertThat(seat(room, "u1").energy).isZero();

        answer(room, "u1", false);
        answer(room, "u2", false);
        assertThat(seat(room, "u1").cash).as("the shield paid the rent").isEqualTo(800);
        assertThat(seat(room, "u1").shield).isFalse();
    }

    @Test
    void energyBuysOneSecondThrow() {
        Room room = room("u1", "u2");
        seat(room, "u1").energy = 2;
        roll(room, "u1", 1, 2);
        dice.addAll(List.of(2, 3));
        engine.reroll(room, room.players.get("u1"), now);
        assertThat(table(room).phase).as("energy left: still time to choose").isEqualTo("ROLLED");
        assertThatThrownBy(() -> engine.reroll(room, room.players.get("u1"), now)).isInstanceOf(GameException.class);
        pass(room, TownEngine.ROLLED_MS);
        assertThat(seat(room, "u1").pos).as("the second throw counts").isEqualTo(5);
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
        assertThat(table(room).bell).isEqualTo("GOLD");
        seat(room, "u1").pos = 38;
        roll(room, "u1", 1, 1);
        assertThat(seat(room, "u1").cash).as("past the gate").isEqualTo(800 + 2 * TownEngine.SALARY);
        answer(room, "u1", true);
        assertThat(seat(room, "u1").cash).isEqualTo(800 + 2 * TownEngine.SALARY + 2 * TownEngine.BONUS);
    }

    @Test
    void theExpressBusTakesThePlayerToASquareOfTheirChoice() {
        Room room = room("u1", "u2");
        seat(room, "u1").pos = 17;
        roll(room, "u1", 1, 2);
        assertThat(table(room).phase).isEqualTo("FLY");
        assertThatThrownBy(() -> engine.fly(room, room.players.get("u2"), 31, now)).isInstanceOf(GameException.class);
        engine.fly(room, room.players.get("u1"), 31, now);
        assertThat(table(room).ask.purpose).isEqualTo("BUY");
        assertThat(table(room).ask.tile).isEqualTo(31);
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

        String active = first.path("active").asString("");
        manager.onMessage(room, active.equals("s0") ? s0 : room.connections.get(active), "town.roll", mapper.createObjectNode());
        JsonNode rolled = seen.reversed().stream().filter(n -> n.path("type").asString("").equals("town")).findFirst().orElseThrow().path("data");
        assertThat(rolled.path("phase").asString("")).isNotEqualTo("ROLL");
        assertThat(rolled.path("events").get(0).path("type").asString("")).isEqualTo("rolled");
    }
}
