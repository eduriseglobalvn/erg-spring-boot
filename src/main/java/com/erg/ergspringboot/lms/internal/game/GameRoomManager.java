package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.FeedItem;
import com.erg.ergspringboot.lms.internal.game.GameModel.Out;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Owns every live room: the in-memory map, the fan-out to the {@code game:<roomId>} topic, the 250 ms clock and the Redis snapshots.
 *
 * <p>Each room is handled one message at a time under its own lock; messages are only collected under the lock
 * and written after it is released, so a slow client cannot stall a room. Postgres is never touched here.
 *
 * <p>shortcut: one backend instance holds all rooms; with several instances move to Redis pub/sub plus sticky
 * sessions by roomId.
 */
@Component
public class GameRoomManager {

    private static final Logger LOG = LoggerFactory.getLogger(GameRoomManager.class);
    private static final long ENDED_KEEP_MS = 10 * 60_000L;
    private static final long SNAPSHOT_EVERY_MS = 3_000L;
    private static final long PLAYERS_EVERY_MS = 500L;
    /** Kernels pop and caught players come back on this clock; only running POP rooms are looked at. */
    private static final long POP_TICK_MS = 100L;

    private final Map<String, Room> rooms = new ConcurrentHashMap<>();
    private final Map<String, String> codes = new ConcurrentHashMap<>();
    private final GameEngine engine;
    // Not ThreadLocalRandom.current(): beaches are dug from socket threads, not the one that builds this bean.
    private final DigEngine dig = new DigEngine(new java.util.Random());
    // Not ThreadLocalRandom.current(): the mazes are dealt by the ticker thread, not the one that builds this bean.
    private final PopEngine pop = new PopEngine(new java.util.Random());
    // Not ThreadLocalRandom.current(): the groups are moved by the ticker thread, not the one that builds this bean.
    private final SeaEngine sea = new SeaEngine(new java.util.Random());
    private final TownEngine town;
    private final GameBalance balance;
    private final ObjectMapper mapper;
    private final GameSnapshotStore store;
    private final GameResultWriter writer;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "game-ticker");
        thread.setDaemon(true);
        return thread;
    });
    LongSupplier clock = System::currentTimeMillis;

    public GameRoomManager(
            GradingEngine grading,
            GameBalance balance,
            ObjectMapper mapper,
            GameSnapshotStore store,
            GameResultWriter writer
    ) {
        this.balance = balance;
        this.engine = new GameEngine(balance, grading::grade, ThreadLocalRandom.current());
        // Not ThreadLocalRandom.current(): the tables are moved by the ticker thread, not the one that builds this bean.
        this.town = new TownEngine(grading::grade, new java.util.Random());
        this.mapper = mapper;
        this.store = store;
        this.writer = writer;
    }

    @PostConstruct
    void start() {
        restore();
        ticker.scheduleWithFixedDelay(this::tickAll, 250, 250, TimeUnit.MILLISECONDS);
        ticker.scheduleWithFixedDelay(this::popTick, POP_TICK_MS, POP_TICK_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        ticker.shutdownNow();
    }

    // ---- registry -------------------------------------------------------------------------------------------

    /** Assigns a 4-digit code unique among open rooms and registers the room. */
    public Room register(Room room) {
        if (!room.practice && openCount() >= balance.getMaxOpenRooms()) throw new ConflictException("Too many open game rooms");
        GameDefinition game = room.definition();
        if (!game.modes().containsKey(room.mode)) {
            // A game without playing alone starts in its first mode, at that mode's first group size.
            room.mode = game.modes().keySet().iterator().next();
            room.groupSize = game.sizes(room.mode).isEmpty() ? 0 : game.sizes(room.mode).get(0);
        }
        if (room.practice) {
            room.code = "";
            rooms.put(room.id, room);
            return room;
        }
        for (int attempt = 0; attempt < 100; attempt++) {
            String code = String.format("%04d", ThreadLocalRandom.current().nextInt(10_000));
            if (codes.putIfAbsent(code, room.id) == null) {
                room.code = code;
                rooms.put(room.id, room);
                room.stateDirty = true;
                return room;
            }
        }
        throw new ConflictException("No free room code, try again shortly");
    }

    public Room get(String roomId) {
        return roomId == null ? null : rooms.get(roomId);
    }

    public Room byCode(String code) {
        String id = code == null ? null : codes.get(code);
        return id == null ? null : rooms.get(id);
    }

    public Collection<Room> all() {
        return rooms.values();
    }

    private long openCount() {
        return rooms.values().stream().filter(room -> room.open() && !room.practice).count();
    }

    /** Runs {@code body} under the room lock, then writes the messages it queued. */
    public void locked(Room room, LongConsumer body) {
        List<Out> out;
        room.lock.lock();
        try {
            body.accept(clock.getAsLong());
        } finally {
            out = room.outbox;
            room.outbox = new ArrayList<>();
            for (Out message : out) message.conn().pending().add(message);
            room.lock.unlock();
        }
        for (Out message : out) message.conn().flush();
    }

    // ---- sockets --------------------------------------------------------------------------------------------

    /** Attaches a subscriber; a newer connection of the same user replaces (kicks) the older one. */
    public Conn connect(RealtimeSink sink, Room room, String userId) {
        boolean host = userId.equals(room.hostUserId);
        Conn conn = new Conn(userId, host, sink);
        locked(room, now -> {
            try {
                if (!host) engine.join(room, userId, now);
            } catch (GameException rejected) {
                send(room, conn, "error", error(rejected));
                room.outbox.add(new Out(conn, null));
                return;
            }
            Conn old = room.connections.put(userId, conn);
            if (old != null) {
                send(room, old, "error", Map.of("code", "REPLACED", "message", "Opened on another device"));
                room.outbox.add(new Out(old, null));
            }
            engine.presenceChanged(room);
            send(room, conn, "room.state", state(room, conn, now));
            digTell(room, conn);
            room.lobbyDirty = true;
        });
        return conn;
    }

    public void disconnect(Room room, Conn conn) {
        locked(room, now -> {
            if (!room.connections.remove(conn.userId(), conn)) return;
            engine.presenceChanged(room);
            room.lobbyDirty = true;
        });
    }

    public void onMessage(Room room, Conn conn, String type, JsonNode data) {
        locked(room, now -> {
            try {
                handle(room, conn, type, data, now);
                sendTables(room, now);
            } catch (GameException rejected) {
                send(room, conn, "error", error(rejected));
            } catch (RuntimeException failure) {
                LOG.warn("Game message failed in room {}: {}", room.id, failure.toString());
                send(room, conn, "error", Map.of("code", "BAD_MESSAGE", "message", "Could not process the message"));
            }
        });
    }

    private void handle(Room room, Conn conn, String type, JsonNode data, long now) {
        switch (type) {
            case "resume" -> {
                send(room, conn, "room.state", state(room, conn, now));
                digTell(room, conn);
            }
            case "answer" -> {
                Player p = player(room, conn);
                Map<String, Object> result = engine.answer(room, p, data.path("questionId").asString(""),
                        mapper.convertValue(data.path("answer"), Object.class), now);
                send(room, conn, "answer.result", result);
                if (p.screen == Screen.LOOT_PICK) send(room, conn, "loot.offer", Map.of("slots", 3));
                dig.answered(room, p, Boolean.TRUE.equals(result.get("correct")));
                digTell(room, conn);
                seaStep(room, now);
            }
            case "loot.pick" -> {
                Player p = player(room, conn);
                send(room, conn, "loot.result", engine.pick(room, p, data.path("slot").asInt(-1), now));
            }
            case "password" -> {
                engine.password(room, player(room, conn), data.path("word").asString(""));
                send(room, conn, "room.state", state(room, conn, now));
            }
            case "hack.aim" -> send(room, conn, "hack.aimed",
                    engine.hackAim(room, player(room, conn), data.path("playerId").asString(""), now));
            case "hack.guess" -> {
                Map<String, Object> result = engine.hackGuess(room, player(room, conn), data.path("option").asInt(-1), now);
                send(room, conn, "hack.result", result);
                Conn victim = room.connections.get(String.valueOf(result.get("targetId")));
                Player robbed = room.players.get(String.valueOf(result.get("targetId")));
                if (victim != null && robbed != null) {
                    String by = player(room, conn).displayName;
                    if (Boolean.TRUE.equals(result.get("correct"))) {
                        send(room, victim, "hacked", Map.of("by", by, "amount", result.get("amount"), "me", GameViews.playerState(room, robbed)));
                    } else {
                        send(room, victim, "hack.warned", Map.of("by", by));
                    }
                }
            }
            case "next" -> {
                Player p = player(room, conn);
                if (engine.next(room, p, now)) {
                    if (p.screen == Screen.PLAYING) send(room, conn, "round", GameViews.round(p.round));
                    else if (p.screen == Screen.QUESTION) send(room, conn, "question", GameViews.questionMessage(room, p));
                    else send(room, conn, "room.state", state(room, conn, now));
                }
            }
            case "round.request" -> {
                Player p = player(room, conn);
                engine.openRound(room, p, data.path("kind").asString(""), now);
                if (p.screen == Screen.QUESTION) send(room, conn, "question", GameViews.questionMessage(room, p));
                else send(room, conn, "room.state", state(room, conn, now));
            }
            case "progress" -> engine.progress(room, player(room, conn), data.path("value").asInt(0),
                    data.path("stage").asInt(0), data.path("lives").asInt(0), data.path("activity").asString(""), now);
            case "team" -> {
                // Passed on as it is: only the clients of one group know what it means.
                Player from = player(room, conn);
                if (!engine.relay(room, from, now)) return;
                for (Player mate : room.players.values()) {
                    Conn to = mate == from || mate.team != from.team ? null : room.connections.get(mate.userId);
                    if (to != null) send(room, to, "team", Map.of("from", from.userId, "data", data));
                }
            }
            case "town.roll" -> town.roll(room, player(room, conn), now);
            case "town.reroll" -> town.reroll(room, player(room, conn), now);
            case "town.go" -> town.go(room, player(room, conn), data.path("nudge").asInt(0), now);
            case "town.shield" -> town.shield(room, player(room, conn));
            case "town.fly" -> town.fly(room, player(room, conn), data.path("tile").asInt(-1), now);
            case "town.answer" -> send(room, conn, "town.answered",
                    town.answer(room, player(room, conn), mapper.convertValue(data.path("answer"), Object.class), now));
            case "town.bid" -> town.bid(room, player(room, conn), data.path("amount").asInt(0), now);
            case "town.deal" -> town.deal(room, player(room, conn), data.path("level").asInt(-1), now);
            case "town.card" -> town.card(room, player(room, conn), data.path("card").asString(""), data.path("to").asString(""), now);
            case "town.bail" -> town.bail(room, player(room, conn));
            case "town.sell" -> town.sell(room, player(room, conn), data.path("tile").asInt(-1), now);
            case "town.offer" -> town.offer(room, player(room, conn), data.path("to").asString(""), tiles(data.path("give")),
                    tiles(data.path("want")), data.path("cash").asInt(0), now);
            case "town.reply" -> town.reply(room, player(room, conn), data.path("id").asLong(-1), data.path("yes").asBoolean(false), now);
            case "town.pet" -> town.pet(room, player(room, conn), data.path("species").asString(""), data.path("stage").asInt(0));
            case "host.settings" -> {
                requireHost(conn);
                Map<String, String> options = new LinkedHashMap<>();
                data.path("options").properties().forEach(e -> options.put(e.getKey(), e.getValue().asString("")));
                engine.settings(room, data.path("mode").asString(""), data.path("groupSize").asInt(0),
                        data.path("minutes").asInt(0), options);
                broadcast(room, "room.settings", GameViews.settings(room));
            }
            case "host.shuffle" -> {
                requireHost(conn);
                engine.shuffleTeams(room);
            }
            case "host.move" -> {
                requireHost(conn);
                engine.moveToTeam(room, data.path("playerId").asString(""), data.path("team").asInt(0));
            }
            case "host.time" -> {
                requireHost(conn);
                engine.addMinutes(room, data.path("minutes").asInt(0), now);
                broadcast(room, "room.phase", GameViews.phase(room));
            }
            case "host.start" -> {
                if (!room.practice) requireHost(conn);
                engine.startCountdown(room, now);
                broadcast(room, "room.countdown", Map.of("startsAt", room.countdownEndsAt, "serverNow", now));
                broadcast(room, "room.phase", GameViews.phase(room));
            }
            case "dig.move" -> {
                dig.move(room, player(room, conn), data.path("from").asInt(-1), data.path("to").asInt(-1));
                digTell(room, conn);
            }
            case "dig.next" -> {
                dig.next(room, player(room, conn));
                digTell(room, conn);
            }
            case "sea.fire" -> {
                sea.fire(room, player(room, conn), data.path("target").asString(""), data.path("cell").asInt(-1),
                        data.path("big").asBoolean(false));
                seaStep(room, now);
            }
            case "sea.radar" -> {
                sea.radar(room, player(room, conn), data.path("target").asString(""), data.path("cell").asInt(-1));
                seaStep(room, now);
            }
            case "sea.place" -> {
                List<SeaEngine.Berth> berths = new ArrayList<>();
                data.path("ships").forEach(ship -> berths.add(new SeaEngine.Berth(ship.path("cell").asInt(-1), ship.path("across").asBoolean(false))));
                sea.place(room, player(room, conn), berths, data.path("ready").asBoolean(false));
                seaStep(room, now);
            }
            case "sea.pet" -> sea.pet(room, player(room, conn), data.path("look").asString(""));
            case "host.pause" -> {
                requireHost(conn);
                engine.pause(room, now);
                broadcast(room, "room.phase", GameViews.phase(room));
            }
            case "host.resume" -> {
                requireHost(conn);
                engine.resume(room, now);
                broadcast(room, "room.phase", GameViews.phase(room));
            }
            case "host.end" -> {
                requireHost(conn);
                engine.requestEnd(room, now);
                closeOut(room, now);
            }
            case "pop.move" -> {
                Player p = player(room, conn);
                boolean stepped = pop.move(room, p, data.path("x").asInt(-1), data.path("y").asInt(-1), now);
                Map<String, Object> spot = stepped ? null : pop.spot(room, p);
                if (spot != null) send(room, conn, "pop.fix", spot);
                popStep(room, now);
            }
            case "pop.drop" -> {
                pop.drop(room, player(room, conn), now);
                popStep(room, now);
            }
            case "pop.pet" -> pop.pet(room, player(room, conn), data.path("look").asString(""));
            case "pop.sync" -> {
                popStep(room, now);
                Map<String, Object> table = pop.view(room, player(room, conn));
                if (table != null) send(room, conn, "pop", table);
            }
            default -> throw new GameException("UNKNOWN_TYPE", "Unknown message type");
        }
    }

    /** Tells a DIG player what they see of their beach; the layout it was made from stays here. */
    private void digTell(Room room, Conn conn) {
        Player p = conn.host() ? null : room.players.get(conn.userId());
        DigEngine.Beach beach = dig.beach(room, p);
        if (beach != null) send(room, conn, "dig", DigEngine.view(beach, p));
    }

    private Map<String, Object> state(Room room, Conn conn, long now) {
        return GameViews.state(room, conn, now, sea.view(room, room.players.get(conn.userId())));
    }

    private Player player(Room room, Conn conn) {
        Player p = room.players.get(conn.userId());
        if (conn.host() || p == null) throw new GameException("NOT_A_PLAYER", "Only players can do this");
        return p;
    }

    private static void requireHost(Conn conn) {
        if (!conn.host()) throw new GameException("HOST_ONLY", "Only the host can do this");
    }

    private static Map<String, Object> error(GameException e) {
        return Map.of("code", e.code(), "message", String.valueOf(e.getMessage()));
    }

    // ---- clock ----------------------------------------------------------------------------------------------

    private void tickAll() {
        for (Room room : rooms.values()) {
            try {
                locked(room, now -> tick(room, now));
            } catch (RuntimeException failure) {
                LOG.error("Game tick failed for room {}", room.id, failure);
            }
        }
    }

    private void popTick() {
        for (Room room : rooms.values()) {
            if (!PopEngine.TYPE.equals(room.gameType) || room.status != Status.RUNNING) continue;
            try {
                locked(room, now -> popStep(room, now));
            } catch (RuntimeException failure) {
                LOG.error("Pop tick failed for room {}", room.id, failure);
            }
        }
    }

    /** Moves the mazes of a POP room on and tells the players of every table what changed on it. */
    void popStep(Room room, long now) {
        pop.advance(room, now);
        for (PopEngine.Table table : room.pop.values()) {
            List<Map<String, Object>> events = PopEngine.drain(table);
            if (!table.fresh && events.isEmpty()) continue;
            String json = table.fresh ? envelope(room, "pop", pop.view(room, table)) : envelope(room, "pop.ev", Map.of("events", events));
            table.fresh = false;
            for (String id : table.members()) {
                Conn to = room.connections.get(id);
                if (to != null) room.outbox.add(new Out(to, json));
            }
        }
    }

    void tick(Room room, long now) {
        if (!room.open()) {
            if (now - room.endedAt > ENDED_KEEP_MS) evict(room);
            return;
        }
        if (engine.tick(room, now)) {
            if (room.status == Status.RUNNING) {
                broadcast(room, "room.phase", GameViews.phase(room));
                for (Conn c : room.connections.values()) send(room, c, "room.state", state(room, c, now));
                for (Conn c : room.connections.values()) digTell(room, c);
            } else if (room.status == Status.ENDING) {
                closeOut(room, now);
            }
        }
        if (!room.open()) return;
        if (room.definition().turnBased()) {
            town.tick(room, now);
            sendTables(room, now);
        }
        if (room.lobbyDirty) {
            room.lobbyDirty = false;
            for (Conn c : room.connections.values()) send(room, c, "room.lobby", GameViews.lobby(room, c.host()));
        }
        boolean grouped = room.definition().modes().size() > 1 || room.groupSize > 0;
        if (grouped && room.teamsDirty) {
            room.teamsDirty = false;
            broadcast(room, "teams", Map.of("teams", GameViews.teams(room)));
        }
        boolean live = room.status == Status.RUNNING || room.status == Status.PAUSED;
        Conn host = room.connections.get(room.hostUserId);
        boolean reports = live && host != null && (room.definition().progress() != null || room.definition().turnBased());
        if (reports && room.playersDirty && now - room.lastPlayersAt >= PLAYERS_EVERY_MS) {
            room.playersDirty = false;
            room.lastPlayersAt = now;
            send(room, host, "players", Map.of("players", GameViews.players(room)));
        }
        if (live && room.boardDirty && now - room.lastBoardAt >= 1000) {
            room.boardDirty = false;
            room.lastBoardAt = now;
            sendLeaderboards(room);
        }
        if (!room.feed.isEmpty() && now - room.lastFeedAt >= 1000) {
            room.lastFeedAt = now;
            // A busy class: the newest item and a count, so the feed never runs behind.
            List<FeedItem> batch = room.feed.size() <= 2 ? new ArrayList<>(room.feed)
                    : List.of(room.feed.getLast(), new FeedItem(now, "+" + (room.feed.size() - 1) + " tin khác", "info"));
            room.feed.clear();
            List<Map<String, Object>> items = new ArrayList<>();
            for (FeedItem item : batch) items.add(Map.of("at", item.at(), "text", item.text(), "tone", item.tone()));
            broadcast(room, "feed", Map.of("items", items));
        }
        if (live && now - room.lastStatsAt >= 2000) {
            room.lastStatsAt = now;
            for (Conn c : room.connections.values()) {
                if (c.host()) send(room, c, "class.stats", GameViews.classStats(room, (int) room.connections.values().stream().filter(p -> !p.host()).count()));
            }
        }
        seaStep(room, now);
        if (room.stateDirty && now - room.lastSnapshotAt >= SNAPSHOT_EVERY_MS) snapshot(room, now);
    }

    /** Moves the groups of a SEA room on and tells every player whose group changed what they may see of it. */
    private void seaStep(Room room, long now) {
        if (!SeaEngine.TYPE.equals(room.gameType)) return;
        sea.advance(room, now);
        for (SeaEngine.Table table : room.sea.values()) {
            if (!table.dirty) continue;
            table.dirty = false;
            for (String id : table.order) {
                Conn to = room.connections.get(id);
                if (to != null) send(room, to, "sea", sea.view(room, room.players.get(id)));
            }
        }
    }

    /** ENDING (or cancelled) to the final result: broadcasts phases and {@code room.ended}, queues the DB write. */
    private void closeOut(Room room, long now) {
        if (room.status == Status.ENDING) {
            broadcast(room, "room.phase", GameViews.phase(room));
            pop.close(room, now);
            engine.finish(room, now);
        }
        if (room.status != Status.ENDED && room.status != Status.CANCELLED) return;
        broadcast(room, "room.phase", GameViews.phase(room));
        for (Conn c : room.connections.values()) send(room, c, "room.ended", GameViews.ended(room, c));
        codes.remove(room.code, room.id);
        if (!room.persisted) {
            room.persisted = true;
            writer.enqueue(room);
        }
        snapshot(room, now);
    }

    void evict(Room room) {
        rooms.remove(room.id);
        codes.remove(room.code, room.id);
        for (Conn c : room.connections.values()) room.outbox.add(new Out(c, null));
        store.delete(room.id);
    }

    private void snapshot(Room room, long now) {
        room.lastSnapshotAt = now;
        room.stateDirty = false;
        store.save(room);
    }

    private void restore() {
        for (Room room : store.loadAll()) {
            rooms.put(room.id, room);
            if (room.open()) codes.put(room.code, room.id);
            room.persisted = !room.open();
        }
    }

    // ---- message building -----------------------------------------------------------------------------------

    private String envelope(Room room, String type, Object data) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("topic", topic(room));
        message.put("type", type);
        message.put("seq", ++room.seq);
        message.put("data", data);
        return mapper.writeValueAsString(message);
    }

    static String topic(Room room) {
        return GameRealtimeChannel.PREFIX + ":" + room.id;
    }

    private void send(Room room, Conn conn, String type, Object data) {
        room.outbox.add(new Out(conn, envelope(room, type, data)));
    }

    private void broadcast(Room room, String type, Object data) {
        String json = envelope(room, type, data);
        for (Conn c : room.connections.values()) room.outbox.add(new Out(c, json));
    }

    private static List<Integer> tiles(JsonNode list) {
        List<Integer> tiles = new ArrayList<>();
        list.forEach(tile -> tiles.add(tile.asInt(-1)));
        return tiles;
    }

    /** Every table that changed goes to the players sitting at it, to each as they may see it. */
    private void sendTables(Room room, long now) {
        for (TownTable.Table table : room.town.values()) {
            if (!table.dirty) continue;
            table.dirty = false;
            for (String id : table.order) {
                Conn to = room.connections.get(id);
                if (to != null) send(room, to, "town", TownTable.view(room, table, id, now));
            }
        }
    }

    private void sendLeaderboards(Room room) {
        List<Map<String, Object>> hostTop = GameViews.top(room, GameViews.HOST_TOP);
        List<Map<String, Object>> studentTop = hostTop.subList(0, Math.min(GameViews.STUDENT_TOP, hostTop.size()));
        for (Conn c : room.connections.values()) {
            Player p = room.players.get(c.userId());
            if (!c.host() && (!room.rules.showLeaderboard() || p == null)) continue;
            send(room, c, "leaderboard", GameViews.leaderboard(room, p, c.host() ? hostTop : studentTop));
        }
    }

}
