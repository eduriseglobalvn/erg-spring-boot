package com.erg.ergspringboot.lms.internal.game;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import tools.jackson.databind.ObjectMapper;

/**
 * What one game uses of the shared engine, read from {@code resources/games/<TYPE>.json}. A new game whose rules fit
 * these blocks is a new file: no new engine, entity or table.
 *
 * @param questionKinds kinds the game can show; null for every kind that can be graded
 * @param rounds        questions come in sets the client asks for: name of the set to its size. Null: one question
 *                      after another, each right one followed by a loot pick
 * @param levels        questions in a set for each value of the host's option {@code level}; a set of one question stays one. Null: no levels
 * @param progress      the client reports how far the player got, and the best is the score; null when it does not
 * @param modes         ways to play; a mode with {@code sizes} plays in random groups, the first size is the default
 * @param options       choices of the host, read by the clients (and {@code level} here): name to allowed values, the first is the default
 * @param turns         the groups sit at tables and play in rounds under {@link TownEngine}; absent in the other games
 */
public record GameDefinition(String type, Set<String> questionKinds, Map<String, Integer> rounds, Map<String, Integer> levels,
                             Progress progress, Map<String, Mode> modes, Map<String, List<String>> options, Boolean turns) {

    public static final String SOLO = "SOLO";

    /** A cheating client gains at most {@code perSecond}, after {@code burst} for launches and lost connections. */
    public record Progress(double perSecond, int burst) { }

    public record Mode(List<Integer> sizes) { }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, GameDefinition> LOADED = new ConcurrentHashMap<>();

    /** Null when there is no such game. */
    public static GameDefinition of(String type) {
        return type == null || !type.matches("[A-Z_]{1,32}") ? null : LOADED.computeIfAbsent(type, GameDefinition::load);
    }

    private static GameDefinition load(String type) {
        try (InputStream in = GameDefinition.class.getResourceAsStream("/games/" + type + ".json")) {
            return in == null ? null : JSON.readValue(in, GameDefinition.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public boolean turnBased() {
        return Boolean.TRUE.equals(turns);
    }

    public boolean plays(String questionKind) {
        return questionKinds == null || questionKinds.contains(questionKind);
    }

    /** Questions in the set {@code kind} on the level the host chose; null when the game has no such set. */
    public Integer roundSize(String kind, String level) {
        Integer size = rounds == null ? null : rounds.get(kind);
        return size == null || size == 1 || levels == null || level == null ? size : levels.getOrDefault(level, size);
    }

    /** Group sizes to choose from; empty when everybody plays alone. */
    public List<Integer> sizes(String mode) {
        Mode found = modes.get(mode);
        return found == null || found.sizes() == null ? List.of() : found.sizes();
    }
}
