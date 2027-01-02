package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** A teacher's trial match: who sits in it, that it starts and plays without a host, and that nothing stays behind. */
class GamePracticeTest {

    private final ObjectMapper mapper = new ObjectMapper();
    // Seeded: on free dice a machine player got every question right in about 1 of 25 runs.
    private long seed = 7;
    private final Supplier<RandomGenerator> dice = () -> new Random(seed++);
    private final GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), mapper,
            mock(GameSnapshotStore.class), mock(GameResultWriter.class), dice);
    private final GamePractice practice = new GamePractice(manager, mapper);
    private final UserAccessContext teacher = new UserAccessContext("t1", "tenant", List.of(), List.of(), null, null);
    private final List<JsonNode> received = new ArrayList<>();
    private long now = 5_000_000L;
    private Conn conn;

    @BeforeEach
    void clock() {
        manager.clock = () -> now;
        practice.random = dice;
    }

    private Room enter(String type) {
        Room room = practice.open(teacher, type);
        conn = manager.connect(new RealtimeSink() {
            @Override
            public void send(String frameJson) {
                received.add(mapper.readTree(frameJson));
            }

            @Override
            public void close() { }
        }, room, "t1");
        return room;
    }

    private void pass(Room room, long ms) {
        for (long end = now + ms; now < end; now += 50) {
            practice.tick();
            if (room.gameType.equals(PopEngine.TYPE) && room.status == Status.RUNNING) manager.locked(room, at -> manager.popStep(room, at));
            if (now % 250 == 0) manager.locked(room, at -> manager.tick(room, at));
        }
    }

    @ParameterizedTest
    @CsvSource({"CLIMB,1", "SWING,1", "DIG,1", "HACK,4", "TOWN,4", "POP,4", "SEA,2"})
    void theTeacherStartsTheMatchThemselvesAndTheMachinePlayersPlayIt(String type, int players) {
        Room room = enter(type);
        pass(room, 1_000);
        assertThat(room.status).as("the rules are read first").isEqualTo(Status.LOBBY);
        assertThat(room.players).hasSize(players);
        manager.onMessage(room, conn, "host.start", mapper.createObjectNode());
        pass(room, 8 * 60_000L);
        assertThat(room.status).isEqualTo(Status.RUNNING);
        for (Player bot : room.players.values()) {
            if (bot.userId.equals("t1")) continue;
            assertThat(bot.answered).as(bot.displayName + " answers").isGreaterThan(5);
            assertThat(bot.correct).as(bot.displayName + " is right sometimes").isPositive().isLessThan(bot.answered);
            assertThat(bot.total()).as(bot.displayName + " has points").isPositive();
        }
        if (type.equals("TOWN")) {
            assertThat(room.town.get(1).plots).hasSizeGreaterThan(3);
            assertThat(room.town.get(1).order).as("the teacher rolls first").startsWith("t1");
        }
        if (type.equals("SEA")) assertThat(room.sea.get(1).level).isGreaterThan(2);
        if (type.equals("POP")) {
            String fresh = new String(room.pop.get(1).cells);
            assertThat(fresh.chars().filter(cell -> cell == PopEngine.CRATE).count()).as("crates left").isLessThan(45);
            assertThat(room.pop.get(1).pawns.values().stream().filter(pawn -> !pawn.id.equals("t1"))).allMatch(pawn -> pawn.moved || !pawn.up());
        }
        pass(room, 3 * 60_000L);
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(received.getLast().path("type").asString("")).isEqualTo("room.ended");
    }

    @ParameterizedTest
    @ValueSource(strings = {"host.pause", "host.end", "host.settings"})
    void startingIsTheOnlyThingOfAHostTheTeacherDoes(String type) {
        Room room = enter("CLIMB");
        manager.onMessage(room, conn, type, mapper.createObjectNode());
        assertThat(received.getLast().path("data").path("code").asString("")).isEqualTo("HOST_ONLY");
        assertThat(room.status).isEqualTo(Status.LOBBY);
    }

    @Test
    void aNewMatchTakesThePlaceOfTheOldOneAndAnAbandonedOneIsClosed() {
        Room first = enter("SEA");
        Room second = enter("TOWN");
        assertThat(manager.get(first.id)).isNull();
        assertThat(manager.get(second.id)).isSameAs(second);
        pass(second, GamePractice.ABANDONED_MS * 2);
        assertThat(manager.get(second.id)).as("open as long as the teacher is there").isNotNull();
        manager.disconnect(second, conn);
        pass(second, GamePractice.ABANDONED_MS / 2);
        assertThat(manager.get(second.id)).as("a reload is not the end").isNotNull();
        pass(second, GamePractice.ABANDONED_MS);
        assertThat(manager.get(second.id)).isNull();
    }

    @Test
    void itHasNoCodeAndLeavesNothingInTheDatabase() {
        Room room = enter("HACK");
        assertThat(room.code).isEmpty();
        assertThat(manager.byCode("")).isNull();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        new GameResultWriter(jdbc, mapper, transactions).enqueue(room);
        verifyNoInteractions(jdbc, transactions);
    }

    @Test
    void anUnknownGameIsRefused() {
        assertThatThrownBy(() -> practice.open(teacher, "CHESS")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> practice.open(teacher, null)).isInstanceOf(BadRequestException.class);
        assertThat(manager.all()).isEmpty();
    }
}
