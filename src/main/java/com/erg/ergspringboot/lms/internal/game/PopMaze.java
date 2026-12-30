package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.PopEngine.CHEST;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.CRATE;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.FLOOR;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.H;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.W;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.WALL;

import java.util.random.RandomGenerator;

/** The mazes of Đại Chiến Bóng Nước ({@link PopEngine}): where walls, crates and seats are when a round starts. */
final class PopMaze {

    static final int LAYOUTS = 4;

    static final int[][] SEAT_SPOTS = {{0, 0}, {W - 1, H - 1}, {W - 1, 0}, {0, H - 1}, {W / 2, 0}, {W / 2, H - 1}};
    /** The two golden chests of a layout: mirror images, off the corridors that join the halves of the maze. */
    static final int[][][] CHEST_SPOTS = {{{4, 5}, {8, 5}}, {{4, 5}, {8, 5}}, {{4, 5}, {8, 5}}, {{3, 3}, {9, 7}}};
    /** Share of the free squares that start with a crate, by layout: enough left open for rivals to meet early. */
    private static final double[] CRATE_SHARE = {0.38, 0.32, 0.36, 0.30};

    private PopMaze() { }

    /** Fills the squares with the walls of the round's layout and freshly scattered crates. */
    static void lay(char[] cells, int round, RandomGenerator random) {
        int layout = round % LAYOUTS;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                char cell = wall(layout, x, y) ? WALL : FLOOR;
                if (cell == FLOOR && !nearSeat(x, y) && random.nextDouble() < CRATE_SHARE[layout]) cell = CRATE;
                cells[y * W + x] = cell;
            }
        }
        for (int[] spot : CHEST_SPOTS[layout]) cells[spot[1] * W + spot[0]] = CHEST;
    }

    /** Four mazes that take turns, so two rounds in a row never play alike. */
    static boolean wall(int layout, int x, int y) {
        return switch (layout) {
            case 0 -> x % 2 == 1 && y % 2 == 1;
            case 1 -> x % 2 == 1 && y % 2 == 1 && (x + y) % 4 == 0;
            case 2 -> ((y == 3 || y == 7) && x % 5 != 1) || (y == 5 && (x == 3 || x == 9));
            default -> (x == 6 && y >= 2 && y <= 8 && y != 5) || (y == 5 && ((x >= 2 && x <= 4) || (x >= 8 && x <= 10)))
                    || (x % 4 == 1 && y % 4 == 1);
        };
    }

    /**
     * No crate within {@link PopEngine#START_REACH} + 1 steps of a seat: a first balloon dropped right there, as a
     * beginner does, always leaves a square round a corner or past its reach to run to.
     */
    private static boolean nearSeat(int x, int y) {
        for (int[] spot : SEAT_SPOTS) {
            if (Math.abs(spot[0] - x) + Math.abs(spot[1] - y) <= PopEngine.START_REACH + 1) return true;
        }
        return false;
    }
}
