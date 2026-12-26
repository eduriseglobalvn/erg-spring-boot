package com.erg.ergspringboot.lms.internal.game;

import java.util.List;

/**
 * The ten levels of the SEA game. Each brings one new thing; names, colours and explanations are the client's
 * ({@code sea-levels.ts}, by level number).
 */
final class SeaLevels {

    /**
     * @param side      squares along a sea shared by two
     * @param ships     lengths of the ships, longest first
     * @param rocks     squares of every sea that no ship and no shell can take
     * @param chests    squares with a treasure in the open water of every fleet
     * @param radars    looks at 3 x 3 squares each player has for the level
     * @param bigShells shells that fall on 2 x 2 squares each player has for the level
     * @param bonus     further shells for every right answer
     * @param again     a hit brings the shell back, a few times a turn
     * @param lightning strikes one square of every sea before each question
     * @param times     what a hit, a sunk ship and a sunk fleet are multiplied by
     */
    record Level(int side, List<Integer> ships, int rocks, int chests, int radars, int bigShells, int bonus,
                 boolean again, boolean lightning, int times) { }

    private static final List<Integer> SMALL = List.of(4, 3, 2);
    private static final List<Integer> FULL = List.of(5, 4, 3, 2);

    private static final List<Level> ALL = List.of(
            new Level(6, SMALL, 0, 0, 0, 0, 0, false, false, 1),
            new Level(6, SMALL, 3, 0, 0, 0, 0, false, false, 1),
            new Level(7, FULL, 0, 0, 1, 0, 0, false, false, 1),
            new Level(8, FULL, 0, 5, 1, 0, 0, false, false, 1),
            new Level(8, FULL, 0, 0, 0, 1, 0, false, false, 1),
            new Level(8, FULL, 6, 0, 1, 1, 0, false, false, 1),
            new Level(8, FULL, 4, 0, 1, 0, 1, false, false, 1),
            new Level(8, FULL, 0, 0, 1, 1, 0, true, false, 1),
            new Level(8, FULL, 0, 4, 1, 1, 0, false, true, 1),
            new Level(8, FULL, 4, 4, 2, 2, 0, false, false, 2));

    static final int LAST = ALL.size();

    static Level of(int no) {
        return ALL.get(Math.clamp(no, 1, LAST) - 1);
    }

    private SeaLevels() { }
}
