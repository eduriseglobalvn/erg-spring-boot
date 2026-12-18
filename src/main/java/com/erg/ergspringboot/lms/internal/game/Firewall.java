package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameModel.Action;
import com.erg.ergspringboot.lms.internal.game.GameModel.Door;
import com.erg.ergspringboot.lms.internal.game.GameModel.Hole;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Theft;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Rules of the firewall game (type HACK). Every point comes from a question answered right: a new one (DECODE), one
 * answered wrong before (PATCH), the lock of another machine (HACK), an old one to store the points (STORE), a stolen
 * one to get the points back (RECOVER) and, in the last minutes, the locks of the class's server (SERVER).
 */
final class Firewall {

    static final String SYSTEM = "SYSTEM";
    static final List<String> KINDS = List.of("DECODE", "PATCH", "HACK", "STORE", "RECOVER", "SERVER");
    private static final int MAX_TARGETS = 5;

    private final GameBalance balance;

    Firewall(GameBalance balance) {
        this.balance = balance;
    }

    static boolean plays(Room room) {
        return room.definition().rounds() == null;
    }

    /** Back on the machine: no question on screen, new targets. */
    void home(Room room, Player p, long now) {
        p.current = -1;
        p.action = null;
        p.screen = Screen.PLAYING;
        p.targets = targets(room, p, now);
    }

    /** Puts the question of the chosen action on screen. */
    void act(Room room, Player p, String kind, String target, int door, int item, long now) {
        if (p.screen != Screen.PLAYING) throw new GameEngine.GameException("NOT_ON_MACHINE", "Finish the question on screen first");
        boolean full = p.holes.size() >= balance.getMaxHoles();
        int q;
        switch (kind) {
            case "DECODE" -> {
                if (full) throw fail("TOO_MANY_HOLES", "Patch a hole first");
                if (p.queue.isEmpty()) p.queue.addAll(allQuestions(room));
                q = p.queue.remove(0);
                target = null;
            }
            case "PATCH" -> {
                Player owner = self(room, p, target);
                if (item < 0 || item >= owner.holes.size()) throw fail("BAD_ITEM", "No such hole");
                boolean any = owner.holes.stream().anyMatch(h -> owner.answered >= h.after());
                Hole hole = owner.holes.get(item);
                boolean oldest = item == 0 && !any && owner.holes.size() >= balance.getMaxHoles();
                if (owner.answered < hole.after() && !oldest) throw fail("NOT_YET", "This hole comes back later");
                q = hole.q();
                target = owner.userId;
            }
            case "HACK" -> {
                if (full) throw fail("TOO_MANY_HOLES", "Patch a hole first");
                if (SYSTEM.equals(target)) {
                    List<Integer> missed = mostMissed(room, 3);
                    q = missed.get(Math.floorMod(door, missed.size()));
                    item = -1;
                } else {
                    Player victim = room.players.get(target);
                    if (victim == null || victim == p || sameTeam(p, victim)) throw fail("BAD_TARGET", "Not a machine you can hack");
                    if (victim.shieldUntil > now) throw fail("SHIELDED", "This machine was just hacked");
                    if (door >= 0) {
                        if (door > 2 || victim.doors.get(door).q < 0 || victim.doors.get(door).broken) throw fail("BAD_ITEM", "This door is open");
                        q = victim.doors.get(door).q;
                        item = -1;
                    } else {
                        if (item < 0 || item >= victim.holes.size()) throw fail("BAD_ITEM", "No such hole");
                        q = victim.holes.get(item).q();
                    }
                }
            }
            case "STORE" -> {
                if (p.coins <= 0 || p.solved.isEmpty()) throw fail("NOTHING_TO_STORE", "Nothing to store");
                q = p.solved.get(0);
                target = null;
            }
            case "RECOVER" -> {
                Player owner = self(room, p, target);
                if (item < 0 || item >= owner.thefts.size()) throw fail("BAD_ITEM", "Nothing stolen there");
                q = owner.thefts.get(item).q();
                target = owner.userId;
            }
            case "SERVER" -> {
                if (now < room.endsAt - balance.getFinaleMs()) throw fail("NOT_YET", "The server opens in the last minutes");
                openServer(room);
                List<Integer> open = new ArrayList<>();
                for (int i = 0; i < room.serverLocks.size(); i++) if (!room.serverBroken.contains(i)) open.add(i);
                if (open.isEmpty()) throw fail("SERVER_DOWN", "The server is already broken");
                item = open.get(p.answered % open.size());
                q = room.serverLocks.get(item);
                target = SYSTEM;
            }
            default -> throw fail("BAD_ACTION", "Unknown action");
        }
        p.action = new Action(kind, target, door, item, q);
        p.current = q;
        p.screen = Screen.QUESTION;
        p.questionShownAt = now;
    }

    /** Applies the answer to the action; returns {gained, outcome}. */
    Map<String, Object> resolve(Room room, Player p, boolean correct, long now) {
        Action a = p.action;
        int gained = 0;
        String outcome;
        if (!correct) {
            outcome = "MISSED";
            switch (a.kind()) {
                case "PATCH" -> {
                    Player owner = room.players.get(a.target());
                    int i = indexOfHole(owner, a.q());
                    if (i >= 0) owner.holes.set(i, new Hole(a.q(), owner.answered + balance.getRequeueAfter()));
                    if (owner != p) owner.refresh = true;
                }
                case "HACK" -> {
                    gained = -Math.min(balance.getHackMiss(), p.coins);
                    p.coins += gained;
                    addHole(p, a.q());
                }
                case "STORE" -> {
                    p.solved.remove(Integer.valueOf(a.q()));
                    addHole(p, a.q());
                }
                default -> addHole(p, a.q());
            }
        } else {
            switch (a.kind()) {
                case "DECODE" -> {
                    gained = balance.getDecode();
                    p.coins += gained;
                    solved(p, a.q());
                    lock(p, a.q());
                    outcome = "LOCKED";
                }
                case "PATCH" -> {
                    Player owner = room.players.get(a.target());
                    int i = indexOfHole(owner, a.q());
                    if (i >= 0) owner.holes.remove(i);
                    if (owner == p) solved(p, a.q());
                    else owner.refresh = true;
                    gained = balance.getPatch();
                    p.coins += gained;
                    outcome = "PATCHED";
                }
                case "HACK" -> {
                    gained = hack(room, p, a, now);
                    p.coins += gained;
                    outcome = "HACKED";
                }
                case "STORE" -> {
                    gained = p.coins;
                    p.stars += p.coins;
                    p.coins = 0;
                    p.solved.remove(Integer.valueOf(a.q()));
                    p.solved.add(a.q());
                    outcome = "STORED";
                }
                case "RECOVER" -> {
                    Player owner = room.players.get(a.target());
                    Theft theft = owner.thefts.stream().filter(t -> t.q() == a.q()).findFirst().orElse(null);
                    if (theft != null) {
                        owner.thefts.remove(theft);
                        owner.coins += theft.amount();
                        gained = theft.amount();
                        Door door = owner.doors.get(theft.door());
                        if (door.q == theft.q()) door.broken = false;
                    }
                    if (owner != p) owner.refresh = true;
                    outcome = "RECOVERED";
                }
                default -> {
                    gained = balance.getServer();
                    p.coins += gained;
                    if (!room.serverBroken.contains(a.item())) room.serverBroken.add(a.item());
                    if (!room.serverBreakers.contains(p.userId)) room.serverBreakers.add(p.userId);
                    if (room.serverBroken.size() == room.serverLocks.size()) {
                        for (String id : room.serverBreakers) room.players.get(id).stars += balance.getServerAll();
                        GameEngine.feed(room, now, "Cả lớp đã phá máy chủ tổng", "server");
                        room.players.values().forEach(o -> o.refresh = true);
                    }
                    outcome = "SERVER";
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gained", gained);
        out.put("outcome", outcome);
        out.put("action", a.kind());
        return out;
    }

    private int hack(Room room, Player p, Action a, long now) {
        if (SYSTEM.equals(a.target())) return balance.getHackLock();
        Player victim = room.players.get(a.target());
        if (a.door() < 0) {
            victim.shieldUntil = Math.max(victim.shieldUntil, now + balance.getShieldMs());
            victim.refresh = true;
            return balance.getHackHole();
        }
        int points = strong(room, a.q()) ? balance.getHackStrong() : balance.getHackLock();
        Door door = victim.doors.get(a.door());
        // Several may hack the same door at once: each gets the points, the owner loses only once.
        if (door.q == a.q() && !door.broken) {
            int taken = Math.min(balance.getSteal(), victim.coins);
            victim.coins -= taken;
            door.broken = true;
            if (taken > 0) victim.thefts.add(new Theft(p.userId, p.displayName, a.q(), taken, a.door()));
            victim.shieldUntil = now + balance.getShieldMs();
            victim.lastAttacker = p.userId;
            victim.refresh = true;
            room.hacks++;
            GameEngine.feed(room, now, p.displayName + " phá khóa máy của " + victim.displayName, "hack");
        }
        return points;
    }

    /** What a player sees of their machine, their targets, their teammates and the server. */
    Map<String, Object> machine(Room room, Player p, long now) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("banked", p.stars);
        m.put("unsaved", p.coins);
        m.put("doors", doors(room, p));
        List<Map<String, Object>> holes = new ArrayList<>();
        boolean any = p.holes.stream().anyMatch(h -> p.answered >= h.after());
        for (int i = 0; i < p.holes.size(); i++) {
            boolean ready = p.answered >= p.holes.get(i).after()
                    || (i == 0 && !any && p.holes.size() >= balance.getMaxHoles());
            holes.add(Map.of("index", i, "ready", ready));
        }
        m.put("holes", holes);
        List<Map<String, Object>> thefts = new ArrayList<>();
        for (Theft t : p.thefts) thefts.add(Map.of("byName", t.byName(), "amount", t.amount()));
        m.put("thefts", thefts);
        m.put("shieldUntil", p.shieldUntil);
        List<Map<String, Object>> targets = new ArrayList<>();
        for (String id : p.targets) {
            Player o = room.players.get(id);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("playerId", id);
            row.put("displayName", o == null ? "Máy phụ hệ thống" : o.displayName);
            row.put("total", o == null ? 0 : o.total());
            row.put("team", o == null ? 0 : o.team);
            row.put("doors", o == null ? List.of("LOCKED", "LOCKED", "LOCKED") : doors(room, o));
            row.put("holes", o == null ? 0 : o.holes.size());
            row.put("shielded", o != null && o.shieldUntil > now);
            targets.add(row);
        }
        m.put("targets", targets);
        List<Map<String, Object>> mates = new ArrayList<>();
        for (Player o : room.players.values()) {
            if (o == p || !sameTeam(o, p)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("playerId", o.userId);
            row.put("displayName", o.displayName);
            row.put("total", o.total());
            row.put("online", room.connections.containsKey(o.userId));
            List<Map<String, Object>> mateHoles = new ArrayList<>();
            for (int i = 0; i < o.holes.size(); i++) mateHoles.add(Map.of("index", i, "ready", o.answered >= o.holes.get(i).after()));
            row.put("holes", mateHoles);
            row.put("thefts", o.thefts.size());
            mates.add(row);
        }
        m.put("mates", mates);
        m.put("finale", Map.of("opensAt", room.endsAt == 0 ? 0 : room.endsAt - balance.getFinaleMs(),
                "locks", room.serverLocks.size(), "broken", room.serverBroken.size()));
        m.put("maxHoles", balance.getMaxHoles());
        m.put("canDecode", p.holes.size() < balance.getMaxHoles());
        m.put("canStore", p.coins > 0 && !p.solved.isEmpty());
        if (p.action != null) m.put("action", Map.of("kind", p.action.kind(), "target", Objects.requireNonNullElse(p.action.target(), "")));
        return m;
    }

    private static List<String> doors(Room room, Player p) {
        List<String> out = new ArrayList<>();
        for (Door d : p.doors) out.add(d.q < 0 ? "EMPTY" : d.broken ? "BROKEN" : strong(room, d.q) ? "STRONG" : "LOCKED");
        return out;
    }

    /** Machines worth hacking, nearest in points first; the last one who hacked this player is always there. */
    List<String> targets(Room room, Player p, long now) {
        List<Player> open = new ArrayList<>();
        for (Player o : room.players.values()) if (hackable(o, p, now)) open.add(o);
        open.sort(Comparator.comparingInt(o -> Math.abs(o.total() - p.total())));
        List<String> ids = new ArrayList<>();
        Player last = room.players.get(Objects.requireNonNullElse(p.lastAttacker, ""));
        if (last != null && open.contains(last)) ids.add(last.userId);
        for (Player o : open) {
            if (ids.size() >= MAX_TARGETS) break;
            if (!ids.contains(o.userId)) ids.add(o.userId);
        }
        if (ids.isEmpty()) ids.add(SYSTEM);
        return ids;
    }

    private static boolean hackable(Player o, Player p, long now) {
        if (o == p || sameTeam(o, p) || o.shieldUntil > now || o.screen == Screen.LOBBY) return false;
        return !o.holes.isEmpty() || o.doors.stream().anyMatch(d -> d.q >= 0 && !d.broken);
    }

    static boolean sameTeam(Player a, Player b) {
        return a.team != 0 && a.team == b.team;
    }

    /** Most of the class gets it wrong. */
    static boolean strong(Room room, int q) {
        int[] stats = room.questionStats.get(room.questions.get(q).id);
        return stats != null && stats[0] >= 4 && stats[1] * 2 > stats[0];
    }

    /** Locks of the server: the questions the class got wrong most, more of them when more play. */
    private void openServer(Room room) {
        if (!room.serverLocks.isEmpty()) return;
        long online = room.players.values().stream().filter(o -> room.connections.containsKey(o.userId)).count();
        int count = (int) Math.min(room.questions.size(), Math.clamp(Math.ceilDiv(online, 4), 3, 12));
        room.serverLocks.addAll(mostMissed(room, count));
    }

    private static List<Integer> mostMissed(Room room, int count) {
        List<Integer> all = allQuestions(room);
        all.sort(Comparator.comparingInt((Integer q) -> {
            int[] s = room.questionStats.get(room.questions.get(q).id);
            return s == null ? 0 : -s[1];
        }));
        return new ArrayList<>(all.subList(0, Math.min(count, all.size())));
    }

    private static List<Integer> allQuestions(Room room) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < room.questions.size(); i++) all.add(i);
        return all;
    }

    /** The player or a teammate; null target means the player. */
    private static Player self(Room room, Player p, String target) {
        if (target == null || target.isBlank() || target.equals(p.userId)) return p;
        Player mate = room.players.get(target);
        if (mate == null || !sameTeam(p, mate)) throw fail("BAD_TARGET", "Only your own or a teammate's machine");
        return mate;
    }

    private void addHole(Player p, int q) {
        if (indexOfHole(p, q) < 0) p.holes.add(new Hole(q, p.answered + balance.getRequeueAfter()));
    }

    private static int indexOfHole(Player p, int q) {
        for (int i = 0; i < p.holes.size(); i++) if (p.holes.get(i).q() == q) return i;
        return -1;
    }

    private static void solved(Player p, int q) {
        if (!p.solved.contains(q)) p.solved.add(q);
    }

    /** A new lock: on an empty door, else on a broken one, else in turn. */
    private static void lock(Player p, int q) {
        for (Door d : p.doors) if (d.q == q && !d.broken) return;
        Door door = p.doors.stream().filter(d -> d.q < 0).findFirst()
                .or(() -> p.doors.stream().filter(d -> d.broken).findFirst())
                .orElse(p.doors.get(p.correct % p.doors.size()));
        door.q = q;
        door.broken = false;
    }

    private static GameEngine.GameException fail(String code, String message) {
        return new GameEngine.GameException(code, message);
    }
}
