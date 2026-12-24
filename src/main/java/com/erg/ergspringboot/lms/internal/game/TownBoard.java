package com.erg.ergspringboot.lms.internal.game;

import java.util.List;

/**
 * The board of the TOWN game (Phố Tri Thức) as the rules see it: what each of the 32 squares is and what it costs.
 * Names and pictures live in the frontend ({@code town/engine/town-board.ts}), square by square in the same order.
 */
final class TownBoard {

    private TownBoard() { }

    enum Kind { GATE, CANTEEN, EXPRESS, RECESS, PLOT, BUS, BOX, FEE, STAGE }

    /** {@code group} from 1 for plots, 0 otherwise; {@code price} is the fee on a fee square. */
    record Tile(Kind kind, int group, int price) { }

    /** A mystery-box card: money for the player, money from (or to, when negative) each other player, energy. */
    record Card(int cash, int fromEach, int energy, boolean toGate) { }

    static final int SIZE = 32;
    static final int EXPRESS = 16;
    static final int BUS_PRICE = 150;

    private static Tile plot(int group, int price) {
        return new Tile(Kind.PLOT, group, price);
    }

    private static Tile of(Kind kind) {
        return new Tile(kind, 0, kind == Kind.BUS ? BUS_PRICE : 0);
    }

    static final List<Tile> TILES = List.of(
            of(Kind.GATE), plot(1, 100), of(Kind.BOX), plot(1, 100), of(Kind.BUS), plot(1, 120), new Tile(Kind.FEE, 0, 80), plot(2, 140),
            of(Kind.CANTEEN), plot(2, 140), plot(2, 160), of(Kind.BOX), of(Kind.BUS), plot(3, 180), plot(3, 180), plot(3, 200),
            of(Kind.EXPRESS), plot(4, 220), of(Kind.STAGE), plot(4, 220), of(Kind.BUS), plot(4, 240), plot(5, 260), plot(5, 260),
            of(Kind.RECESS), plot(5, 280), of(Kind.BOX), plot(6, 300), of(Kind.BUS), plot(6, 300), new Tile(Kind.FEE, 0, 100), plot(6, 340));

    /** In the order the frontend words them. */
    static final List<Card> CARDS = List.of(
            new Card(100, 0, 0, false), new Card(60, 0, 0, false), new Card(-60, 0, 0, false), new Card(0, 0, 2, false),
            new Card(0, 0, 0, true), new Card(0, 30, 0, false), new Card(0, -20, 0, false), new Card(-40, 0, 1, false));

    static Tile tile(int index) {
        return TILES.get(index);
    }
}
