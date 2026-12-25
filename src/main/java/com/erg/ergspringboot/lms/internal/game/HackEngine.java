package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of the HACK game: a pretend attack on a pretend server. A right answer unlocks a short command the player
 * types to break one layer; a broken vault pays a random data pack and an attack on a classmate, who has a few
 * seconds to type a block code. Everything a player types is made up here and checked here.
 *
 * <p>The words are invented, without accents, and avoid the keys Vietnamese input methods turn into marks
 * (s f r x j w, doubled vowels), so a line reads the same with any keyboard setting.
 */
final class HackEngine {

    /** Something to tell one connection; the caller sends it after the rules ran. */
    record Notice(String userId, String type, Map<String, Object> data) { }

    /** Shows the next question of a player; the shared engine owns the question queue. */
    @FunctionalInterface
    interface Next {
        void show(Room room, Player player, long now);
    }

    /** What a player of this game carries besides the shared score. Public mutable fields: snapshotted as JSON. */
    public static final class State {
        /** How the player is addressed in an attack: "m07". */
        public String code;
        /** Servers broken so far. */
        public int servers;
        /** Layer of the current server the player stands before, from 0. */
        public int layer;
        /** The line to type while on {@link Screen#HACK_TYPE}. */
        public String command;
        /** Whom the player may attack while on {@link Screen#HACK_TARGET}, by user id. */
        public List<String> targets = new ArrayList<>();
        /** An attack on this player that is still open: who, the code that blocks it, and until when. */
        public String incomingBy;
        public String incomingCode;
        public long incomingEndsAt;
        public long immuneUntil;
        public long lastTypedAt;
    }

    /** Layers of every server, outermost first; the last one is the vault. */
    static final List<String> LAYERS = List.of("SCAN", "FIREWALL", "VAULT");
    /** The word that breaks each layer: quét, vượt, tải. */
    private static final List<String> VERBS = List.of("quet", "vuot", "tai");
    private static final String BLOCK_VERB = "chan";
    static final String SKIP = "bo qua";
    private static final int TYPE_INTERVAL_MS = 150;
    private static final int MAX_LINE = 24;

    private final GameBalance balance;
    private final RandomGenerator random;
    private final Next next;

    HackEngine(GameBalance balance, RandomGenerator random, Next next) {
        this.balance = balance;
        this.random = random;
        this.next = next;
    }

    static boolean plays(Room room) {
        return GameModel.GAME_TYPE_HACK.equals(room.gameType);
    }

    /** A player enters the match: a machine number in the order of joining. */
    void begin(Room room, Player player) {
        if (player.hack != null) return;
        player.hack = new State();
        player.hack.code = String.format("m%02d", new ArrayList<>(room.players.keySet()).indexOf(player.userId) + 1);
    }

    /** A right answer found the way in: the layer falls once its command is typed. */
    void unlocked(Player player) {
        player.hack.command = VERBS.get(player.hack.layer) + " " + (10 + random.nextInt(90));
        player.screen = Screen.HACK_TYPE;
    }

    /** One line from the player's terminal. The block code of an open attack counts wherever the player is. */
    List<Notice> typed(Room room, Player player, String text, long now) {
        State s = player.hack;
        if (s == null) throw new GameException("UNKNOWN_TYPE", "This game has no terminal");
        if (now - s.lastTypedAt < TYPE_INTERVAL_MS) throw new GameException("RATE_LIMITED", "Too many lines");
        s.lastTypedAt = now;
        String line = normalize(text);
        List<Notice> out = new ArrayList<>();
        if (s.incomingBy != null && line.equals(s.incomingCode)) {
            resolve(room, player, true, now, out);
        } else if (player.screen == Screen.HACK_TYPE && line.equals(s.command)) {
            breakLayer(room, player, now, out);
        } else if (player.screen == Screen.HACK_TARGET && !line.isEmpty()) {
            aim(room, player, line, now, out);
        } else {
            out.add(event(room, player, "TYPO", Map.of()));
        }
        room.stateDirty = true;
        return out;
    }

    private void breakLayer(Room room, Player player, long now, List<Notice> out) {
        State s = player.hack;
        int layer = s.layer;
        boolean vault = layer == LAYERS.size() - 1;
        String pack = vault ? rollVault() : null;
        boolean rush = room.endsAt - now <= balance.getRushMs();
        int gain = (vault ? balance.vaultDataOf(pack) : balance.getLayerData())
                + balance.getStreakData() * Math.min(player.streak, balance.getStreakCap());
        if (rush) gain *= 2;
        player.coins += gain;
        s.command = null;
        s.layer = vault ? 0 : layer + 1;
        if (vault) s.servers++;
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("layer", layer);
        detail.put("gain", gain);
        detail.put("rush", rush);
        if (vault) detail.put("pack", pack);
        if (vault && "RARE".equals(pack)) GameEngine.feed(room, now, player.displayName + " lấy được gói dữ liệu hiếm +" + gain + " MB", "loot");
        List<Player> targets = vault && room.rules.allowHack() ? targets(room, player, now) : List.of();
        if (targets.isEmpty()) {
            next.show(room, player, now);
        } else {
            s.targets = targets.stream().map(p -> p.userId).toList();
            player.screen = Screen.HACK_TARGET;
        }
        out.add(event(room, player, vault ? "VAULT" : "LAYER", detail));
        room.boardDirty = true;
    }

    /** The player typed a machine code (or gave the attack up) on the target prompt. */
    private void aim(Room room, Player player, String line, long now, List<Notice> out) {
        State s = player.hack;
        if (line.equals(SKIP)) {
            s.targets = new ArrayList<>();
            next.show(room, player, now);
            out.add(event(room, player, "SKIPPED", Map.of()));
            return;
        }
        Player victim = s.targets.stream().map(room.players::get)
                .filter(p -> p != null && p.hack.code.equals(line)).findFirst().orElse(null);
        if (victim == null) {
            out.add(event(room, player, "TYPO", Map.of()));
            return;
        }
        if (!open(room, victim, now)) {
            // Somebody else got there first: the list is drawn again, and with nobody left the player moves on.
            List<Player> again = targets(room, player, now);
            s.targets = again.stream().map(p -> p.userId).toList();
            if (again.isEmpty()) next.show(room, player, now);
            out.add(event(room, player, "BUSY", Map.of("code", victim.hack.code, "name", victim.displayName)));
            return;
        }
        victim.hack.incomingBy = player.userId;
        victim.hack.incomingCode = BLOCK_VERB + " " + (1000 + random.nextInt(9000));
        victim.hack.incomingEndsAt = now + balance.getDefendMs();
        s.targets = new ArrayList<>();
        next.show(room, player, now);
        out.add(event(room, player, "SENT", Map.of("code", victim.hack.code, "name", victim.displayName)));
        out.add(event(room, victim, "ALERT", Map.of("code", s.code, "name", player.displayName)));
        out.add(new Notice(room.hostUserId, "hack.attack", Map.of("from", player.userId, "to", victim.userId, "state", "SENT")));
    }

    /** Closes the open attack on {@code victim}: blocked by the code, or through because the time ran out. */
    private void resolve(Room room, Player victim, boolean blocked, long now, List<Notice> out) {
        State s = victim.hack;
        Player attacker = room.players.get(s.incomingBy);
        int amount = blocked ? 0 : victim.coins * balance.getStealPercent() / 100;
        victim.coins += blocked ? balance.getBlockBonus() : -amount;
        s.incomingBy = null;
        s.incomingCode = null;
        s.incomingEndsAt = 0;
        s.immuneUntil = now + balance.getImmuneMs();
        String attackerName = attacker == null ? "" : attacker.displayName;
        String attackerCode = attacker == null ? "" : attacker.hack.code;
        if (blocked) {
            out.add(event(room, victim, "BLOCKED", Map.of("code", attackerCode, "name", attackerName, "gain", balance.getBlockBonus())));
        } else {
            room.hackWins++;
            out.add(event(room, victim, "ROBBED", Map.of("code", attackerCode, "name", attackerName, "amount", amount)));
        }
        if (attacker != null) {
            attacker.coins += amount;
            out.add(event(room, attacker, blocked ? "FAILED" : "STOLE", Map.of("code", s.code, "name", victim.displayName, "amount", amount)));
            out.add(new Notice(room.hostUserId, "hack.attack", Map.of("from", attacker.userId, "to", victim.userId,
                    "state", blocked ? "BLOCKED" : "STOLE", "amount", amount)));
        }
        GameEngine.feed(room, now, blocked ? victim.displayName + " chặn được " + attackerName
                : attackerName + " lấy " + amount + " MB của " + victim.displayName, blocked ? "block" : "hack");
        room.boardDirty = true;
        room.stateDirty = true;
    }

    /** Attacks nobody blocked in time go through. */
    List<Notice> tick(Room room, long now) {
        List<Notice> out = new ArrayList<>();
        if (room.status != Status.RUNNING) return out;
        for (Player p : room.players.values()) {
            if (p.hack != null && p.hack.incomingBy != null && now >= p.hack.incomingEndsAt) resolve(room, p, false, now, out);
        }
        return out;
    }

    /** The match went on after a pause of {@code pausedMs}: open attacks and rests keep the time they had left. */
    void resumed(Room room, long pausedMs) {
        for (Player p : room.players.values()) {
            if (p.hack == null) continue;
            if (p.hack.incomingBy != null) p.hack.incomingEndsAt += pausedMs;
            if (p.hack.immuneUntil > 0) p.hack.immuneUntil += pausedMs;
        }
    }

    /**
     * Whom an attack may go for, richest first: connected classmates outside the player's group who have data,
     * are not under attack and not resting after one.
     */
    List<Player> targets(Room room, Player attacker, long now) {
        List<Player> found = new ArrayList<>();
        for (Player p : GameViews.ranking(room)) {
            boolean other = p != attacker && (attacker.team == 0 || p.team != attacker.team);
            if (other && p.coins > 0 && open(room, p, now)) found.add(p);
            if (found.size() == balance.getTargetChoices()) break;
        }
        return found;
    }

    private static boolean open(Room room, Player p, long now) {
        return p.hack != null && p.hack.incomingBy == null && now >= p.hack.immuneUntil && room.connections.containsKey(p.userId);
    }

    private String rollVault() {
        int total = 0;
        for (String kind : GameBalance.VAULT_ORDER) total += balance.vaultWeight(kind);
        int roll = random.nextInt(total);
        for (String kind : GameBalance.VAULT_ORDER) {
            roll -= balance.vaultWeight(kind);
            if (roll < 0) return kind;
        }
        return GameBalance.VAULT_ORDER[0];
    }

    /** Lower case, no accents, single spaces: what the player meant, whatever the keyboard made of it. */
    static String normalize(String text) {
        String cut = text == null ? "" : text.length() > MAX_LINE ? text.substring(0, MAX_LINE) : text;
        return Normalizer.normalize(cut, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replace('đ', 'd').replaceAll("\\s+", " ").trim();
    }

    private static Notice event(Room room, Player to, String kind, Map<String, Object> detail) {
        Map<String, Object> body = new LinkedHashMap<>(detail);
        body.put("kind", kind);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("event", body);
        data.put("me", GameViews.playerState(room, to));
        return new Notice(to.userId, "hack.event", data);
    }

    // ---- views ---------------------------------------------------------------------------------------------

    /** The player's own terminal: where they stand, what to type, and the attack on them if one is open. */
    static Map<String, Object> view(Room room, Player p) {
        State s = p.hack;
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("code", s.code);
        view.put("servers", s.servers);
        view.put("layer", s.layer);
        view.put("layers", LAYERS);
        view.put("command", p.screen == Screen.HACK_TYPE ? s.command : null);
        List<Map<String, Object>> targets = new ArrayList<>();
        if (p.screen == Screen.HACK_TARGET) {
            for (String id : s.targets) {
                Player t = room.players.get(id);
                if (t != null) targets.add(Map.of("code", t.hack.code, "displayName", t.displayName, "coins", t.coins));
            }
        }
        view.put("targets", targets);
        Player by = s.incomingBy == null ? null : room.players.get(s.incomingBy);
        view.put("incoming", s.incomingBy == null ? null : Map.of("code", by == null ? "" : by.hack.code,
                "name", by == null ? "" : by.displayName, "block", s.incomingCode, "endsAt", s.incomingEndsAt));
        view.put("immuneUntil", s.immuneUntil);
        return view;
    }

    /** Every machine of the room, for the host's attack map. */
    static List<Map<String, Object>> map(Room room) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Player p : room.players.values()) {
            if (p.hack == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("playerId", p.userId);
            row.put("code", p.hack.code);
            row.put("displayName", p.displayName);
            row.put("coins", p.coins);
            row.put("servers", p.hack.servers);
            row.put("layer", p.hack.layer);
            row.put("online", room.connections.containsKey(p.userId));
            row.put("alarm", p.hack.incomingBy != null);
            row.put("team", p.team);
            rows.add(row);
        }
        return rows;
    }
}
