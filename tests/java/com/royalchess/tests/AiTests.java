package com.royalchess.tests;

import com.royalchess.engine.AiEngine;
import com.royalchess.engine.Move;
import com.royalchess.engine.Position;
import java.util.List;

/** JVM tests for the offline AI engine. */
public class AiTests {
    static int failed = 0;
    static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + " | " + detail);
        if (!ok) failed++;
    }

    public static void main(String[] args) {
        for (int level = 0; level < 5; level++) {
            Position p = new Position();
            AiEngine ai = new AiEngine();
            long t0 = System.currentTimeMillis();
            Move m = ai.chooseMove(p, level);
            long ms = System.currentTimeMillis() - t0;
            boolean legal = false;
            for (Move lm : p.legalMoves()) if (lm.equals(m)) legal = true;
            check("level " + level + " legal move", legal && m != null,
                    "move=" + (m == null ? "null" : m) + " " + ms + "ms depth=" + ai.getStats().depth
                            + " nodes=" + ai.getStats().nodes);
        }

        Position mate = new Position();
        mate.fromFen("6k1/Q7/6K1/8/8/8/8/8 w - - 0 1"); // Qg7# is mate in one
        AiEngine ai = new AiEngine();
        Move m = ai.chooseMove(mate, 3);
        boolean isMate = false;
        if (m != null) { mate.makeMove(m); isMate = mate.result() == Position.Result.CHECKMATE; mate.unmakeMove(m); }
        check("AI finds mate in 1", isMate,
                "move=" + (m == null ? "null" : m) + " san=" + (m == null ? "-" : mate.toSan(m)));

        Position hang = new Position();
        hang.fromFen("4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1"); // free queen on d5
        Move cap = ai.chooseMove(hang, 3);
        check("AI takes free queen", cap != null && cap.from == Position.sq(3,0) && cap.to == Position.sq(3,4),
                "move=" + (cap == null ? "null" : cap));

        // Short self-play game: all moves legal, no crash, bounded time.
        Position game = new Position();
        int plies = 0;
        long t0 = System.currentTimeMillis();
        for (; plies < 80; plies++) {
            if (game.result() != Position.Result.ONGOING) break;
            AiEngine local = new AiEngine();
            Move mv = local.chooseMove(game, 1);
            if (mv == null) break;
            List<Move> legal = game.legalMoves();
            boolean ok = false;
            for (Move lm : legal) if (lm.equals(mv)) ok = true;
            if (!ok) { check("self-play legality at ply " + plies, false, mv.toString()); break; }
            game.makeMove(mv);
        }
        check("AI self-play", plies >= 20, plies + " plies in " + (System.currentTimeMillis() - t0) + "ms, result=" + game.result());
        System.out.println("FAILED_TOTAL=" + failed);
        if (failed > 0) System.exit(1);
    }
}
