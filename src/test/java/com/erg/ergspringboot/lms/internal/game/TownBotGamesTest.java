package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Whole games of Phố Tri Thức between machine players: they never get stuck, and stay a contest. */
class TownBotGamesTest {

    private static final int GAMES = 100;
    private static final long MINUTE = 60_000;

    private record Game(int rounds, List<Integer> atFive, List<Integer> atEnd, boolean leaderChanged, int detained, int broke) { }

    private static Game play(int seed) {
        Random random = new Random(seed);
        TownEngine engine = new TownEngine((kind, raw, key, max) -> new GradeResult(!((Map<?, ?>) raw).isEmpty(), false, BigDecimal.ZERO, false), random);
        Room room = new Room();
        room.id = "bots";
        room.gameType = "TOWN";
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        room.status = Status.RUNNING;
        room.endsAt = 15 * MINUTE;
        for (int i = 0; i < 20; i++) {
            Question q = new Question();
            q.id = "q" + i;
            q.kind = "single_choice";
            q.points = BigDecimal.ONE;
            q.answerKey = Map.of("correctChoiceId", "a");
            q.payload = Map.of("id", q.id);
            room.questions.add(q);
        }
        List<PracticeBot> bots = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Player p = new Player();
            p.userId = "b" + i;
            p.displayName = p.userId;
            p.team = 1;
            room.players.put(p.userId, p);
            Conn conn = new Conn(p.userId, false, null);
            room.connections.put(p.userId, conn);
            bots.add(new PracticeBot(conn, i, random));
        }
        List<Integer> five = List.of();
        String leader = "";
        int detained = 0;
        int broke = 0;
        long seen = 0;
        for (long now = 0; now < room.endsAt; now += 250) {
            engine.tick(room, now);
            for (PracticeBot bot : bots) {
                PracticeBot.Say say = bot.next(room, now);
                if (say != null) say(engine, room, room.players.get(bot.conn().userId()), say, now);
            }
            TownTable.Table t = room.town.get(1);
            for (Map<String, Object> event : t.events) {
                if ((long) event.get("seq") <= seen) continue;
                if (event.get("type").equals("detained")) detained++;
                if (event.get("type").equals("forgiven")) broke++;
            }
            seen = t.eventSeq;
            for (TownTable.Seat seat : t.seats.values()) assertThat(seat.cash).isNotNegative();
            if (now == 5 * MINUTE) {
                five = scores(room);
                leader = leader(room);
            }
        }
        return new Game(room.town.get(1).round, five, scores(room), !leader.equals(leader(room)), detained, broke);
    }

    private static List<Integer> scores(Room room) {
        return room.players.values().stream().map(p -> (int) p.score).sorted(Comparator.reverseOrder()).toList();
    }

    private static String leader(Room room) {
        return room.players.values().stream().max(Comparator.comparingDouble(p -> p.score)).orElseThrow().userId;
    }

    private static void say(TownEngine engine, Room room, Player p, PracticeBot.Say say, long now) {
        Map<String, Object> data = say.data();
        try {
            switch (say.type()) {
                case "town.pet" -> engine.pet(room, p, (String) data.get("species"), (int) data.get("stage"));
                case "town.roll" -> engine.roll(room, p, now);
                case "town.go" -> engine.go(room, p, (int) data.get("nudge"), now);
                case "town.fly" -> engine.fly(room, p, (int) data.get("tile"), now);
                case "town.answer" -> engine.answer(room, p, data.get("answer"), now);
                case "town.bid" -> engine.bid(room, p, (int) data.get("amount"), now);
                case "town.deal" -> engine.deal(room, p, (int) data.get("level"), now);
                case "town.card" -> engine.card(room, p, (String) data.get("card"), (String) data.get("to"), now);
                case "town.bail" -> engine.bail(room, p);
                case "town.sell" -> engine.sell(room, p, (int) data.get("tile"), now);
                case "town.reply" -> engine.reply(room, p, (long) data.get("id"), (boolean) data.get("yes"), now);
                default -> throw new IllegalStateException(say.type());
            }
        } catch (GameException tooLate) {
            // Like a student's click that comes a moment late.
        }
    }

    @Test
    void aHundredGamesRunToTheEndAndStayOpen() {
        List<Game> games = new ArrayList<>();
        for (int seed = 0; seed < GAMES; seed++) games.add(play(seed));
        double rounds = games.stream().mapToInt(Game::rounds).average().orElseThrow();
        long runaway = games.stream().filter(g -> g.atFive().get(0) > 2 * g.atFive().get(1)).count();
        long changed = games.stream().filter(Game::leaderChanged).count();
        System.out.printf("rounds %.1f, runaway at 5 min %d, leader changed after 5 min %d, detained/game %.1f, broke/game %.2f%n", rounds, runaway, changed,
                games.stream().mapToInt(Game::detained).average().orElseThrow(), games.stream().mapToInt(Game::broke).average().orElseThrow());
        for (int place = 0; place < 4; place++) {
            int at = place;
            System.out.printf("place %d: %.0f at 5 min, %.0f at the end%n", place + 1, games.stream().mapToInt(g -> g.atFive().get(at)).average().orElseThrow(),
                    games.stream().mapToInt(g -> g.atEnd().get(at)).average().orElseThrow());
        }
        assertThat(rounds).as("a round takes about half a minute").isGreaterThan(24);
        assertThat(runaway).as("nobody owns twice as much as the next after five minutes").isZero();
        assertThat(changed).as("the game is open after five minutes").isGreaterThan(GAMES / 4);
    }
}
