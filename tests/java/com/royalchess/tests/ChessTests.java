package com.royalchess.tests;

import com.royalchess.engine.Move;
import com.royalchess.engine.Position;
import java.util.List;

/** JVM test harness for the chess rules engine. No Android dependencies. */
public class ChessTests {
    static int passed = 0, failed = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name + (detail.isEmpty() ? "" : " | " + detail)); }
        else { failed++; System.out.println("FAIL " + name + " | " + detail); }
    }

    static long perft(Position p, int depth) {
        List<Move> moves = p.legalMoves();
        if (depth <= 1) return moves.size();
        long nodes = 0;
        for (Move m : moves) {
            p.makeMove(m);
            nodes += perft(p, depth - 1);
            p.unmakeMove(m);
        }
        return nodes;
    }

    public static void main(String[] args) {
        Position p = new Position();
        check("start FEN", p.toFen().equals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"), p.toFen());
        long[] start = {20, 400, 8902, 197281};
        for (int d = 1; d <= 4; d++) {
            long n = perft(p, d);
            check("perft start " + d, n == start[d - 1], "got " + n + " expected " + start[d - 1]);
        }

        Position k = new Position();
        k.fromFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        long[] kp = {48, 2039, 97862};
        for (int d = 1; d <= 3; d++) {
            long n = perft(k, d);
            check("perft Kiwipete " + d, n == kp[d - 1], "got " + n + " expected " + kp[d - 1]);
        }

        Position p3 = new Position();
        p3.fromFen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1");
        long[] p3v = {14, 191, 2812, 43238};
        for (int d = 1; d <= 4; d++) {
            long n = perft(p3, d);
            check("perft pos3 " + d, n == p3v[d - 1], "got " + n + " expected " + p3v[d - 1]);
        }

        Position p5 = new Position();
        p5.fromFen("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8");
        long[] p5v = {44, 1486, 62379};
        for (int d = 1; d <= 3; d++) {
            long n = perft(p5, d);
            check("perft pos5 " + d, n == p5v[d - 1], "got " + n + " expected " + p5v[d - 1]);
        }

        // Castling (both sides, both wings)
        Position c = new Position();
        c.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        Move wk = c.findByUci("e1g1");
        c.makeMove(wk);
        check("white O-O", c.board[Position.sq(6,0)] == Position.KING && c.board[Position.sq(5,0)] == Position.ROOK, c.toFen());
        Move bq = c.findByUci("e8c8");
        c.makeMove(bq);
        check("black O-O-O", c.board[Position.sq(2,7)] == -Position.KING && c.board[Position.sq(3,7)] == -Position.ROOK, c.toFen());
        c.unmakeMove(bq); c.unmakeMove(wk);

        // En passant
        Position ep = new Position();
        ep.fromFen("8/8/8/3pP3/8/8/8/K6k w - d6 0 1");
        Move epMove = ep.findByUci("e5d6");
        ep.makeMove(epMove);
        check("en passant removes pawn", ep.board[Position.sq(3,4)] == 0 && ep.board[Position.sq(3,5)] == Position.PAWN, ep.toFen());
        ep.unmakeMove(epMove);
        check("en passant unmake restores", ep.board[Position.sq(3,4)] == -Position.PAWN, ep.toFen());

        // Promotion (including underpromotion availability)
        Position pr = new Position();
        pr.fromFen("8/P7/8/8/8/8/8/K6k w - - 0 1");
        List<Move> pm = pr.legalMoves();
        int promotions = 0;
        for (Move m : pm) if (m.promotion != 0) promotions++;
        check("promotion has 4 choices", promotions == 4, "count=" + promotions);
        Move q = pr.findByUci("a7a8q");
        pr.makeMove(q);
        check("promotion to queen", pr.board[Position.sq(0,7)] == Position.QUEEN, pr.toFen());

        // Checkmate / stalemate / draw endpoints
        Position mate = new Position();
        mate.fromFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3");
        check("fool's mate", mate.result() == Position.Result.CHECKMATE, mate.result().toString());
        Position stale = new Position();
        stale.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
        check("stalemate", stale.result() == Position.Result.STALEMATE, stale.result().toString());
        Position fifty = new Position();
        fifty.fromFen("7k/8/6K1/8/8/8/8/R7 w - - 100 80");
        check("50-move draw", fifty.result() == Position.Result.DRAW_FIFTY, fifty.result().toString());
        Position material = new Position();
        material.fromFen("8/8/6K1/8/8/8/8/6nk w - - 0 1");
        check("insufficient material handled", material.result() == Position.Result.ONGOING || material.result() == Position.Result.DRAW_MATERIAL, material.result().toString());

        // SAN / PGN round trip
        Position s = new Position();
        String[] moves = {"e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Bxc6", "dxc6"};
        StringBuilder pgn = new StringBuilder();
        for (int i = 0; i < moves.length; i++) {
            Move m = s.findBySan(moves[i]);
            if (m == null) { check("SAN " + moves[i], false, "not found"); break; }
            String san = s.toSan(m);
            check("SAN " + moves[i], san.equals(moves[i]), "generated " + san);
            if (i % 2 == 0) pgn.append((i / 2 + 1)).append(". ");
            pgn.append(san).append(' ');
            s.makeMove(m);
        }
        String fenAfter = s.toFen();
        Position reload = new Position();
        for (String token : pgn.toString().trim().split("\\s+")) {
            if (token.matches("\\d+\\.|\\.\\.\\.")) continue;
            Move m = reload.findBySan(token);
            if (m == null) { check("PGN reload", false, "bad token " + token); break; }
            reload.makeMove(m);
        }
        check("PGN round trip", reload.toFen().equals(fenAfter), reload.toFen());

        // Illegal move rejected
        Position ill = new Position();
        check("illegal move rejected", ill.findByUci("e2e5") == null, "e2e5 must not be legal");

        System.out.println("TOTAL passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
