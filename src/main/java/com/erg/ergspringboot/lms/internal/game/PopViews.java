package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Kernel;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Pawn;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Table;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What {@link PopEngine} sends to the screens of a table: nothing on a table is hidden from its players. */
final class PopViews {

    private PopViews() {}

    static Map<String, Object> pawn(Room room, Pawn pawn) {
        Player p = room.players.get(pawn.id);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", pawn.id);
        view.put("name", p == null ? "" : p.displayName);
        view.put("seat", pawn.seat);
        view.put("x", pawn.x);
        view.put("y", pawn.y);
        view.put("kernels", pawn.kernels);
        view.put("reach", pawn.reach);
        view.put("speed", pawn.speed);
        view.put("trap", pawn.trapUntil);
        view.put("down", pawn.downUntil);
        view.put("chest", pawn.chest >= 0);
        view.put("safe", pawn.safeUntil);
        view.put("away", pawn.away);
        view.put("score", p == null ? 0 : p.score);
        view.put("round", pawn.roundScore);
        view.put("catches", pawn.catches);
        view.put("look", pawn.look);
        return view;
    }

    /** A balloon on the floor; seat -1 is one that fell with the rain. */
    static Map<String, Object> kernel(Table table, Kernel kernel) {
        Pawn owner = table.pawns.get(kernel.owner);
        return Map.of("k", "b", "id", kernel.id, "cell", kernel.cell, "seat", owner == null ? -1 : owner.seat,
                "reach", kernel.reach, "at", kernel.at);
    }

    static Map<String, Object> table(Room room, Table table) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("table", table.no);
        view.put("round", table.round);
        view.put("w", PopEngine.W);
        view.put("h", PopEngine.H);
        view.put("cells", new String(table.cells));
        view.put("pawns", table.pawns.values().stream().map(pawn -> pawn(room, pawn)).toList());
        view.put("kernels", table.kernels.stream().map(kernel -> kernel(table, kernel)).toList());
        List<List<Object>> items = new ArrayList<>();
        table.items.forEach((cell, item) -> items.add(List.of(cell, item)));
        view.put("items", items);
        view.put("best", table.best);
        view.put("rules", Map.of("introMs", PopEngine.INTRO_MS, "playMs", PopEngine.PLAY_MS, "rainMs", PopEngine.RAIN_MS,
                "fuseMs", PopEngine.FUSE_MS, "blastMs", PopEngine.BLAST_MS, "trapMs", PopEngine.TRAP_MS,
                "soakMs", PopEngine.SOAK_MS, "stepMs", PopEngine.STEP_MS, "seats", PopMaze.SEAT_SPOTS));
        return view;
    }
}
