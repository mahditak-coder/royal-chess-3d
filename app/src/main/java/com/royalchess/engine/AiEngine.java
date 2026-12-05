package com.royalchess.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * Fully local chess AI: iterative-deepening negamax with alpha-beta, quiescence,
 * transposition table, killer moves and bounded time/depth. No network, no native binary.
 */
public class AiEngine {
    public static final String[] LEVEL_NAMES_FA = {"مبتدی", "آسان", "متوسط", "سخت", "حرفهای"};
    public static final String[] LEVEL_NAMES_EN = {"Beginner", "Easy", "Medium", "Hard", "Expert"};

    private static final int VALUE[] = {0, 100, 320, 330, 500, 900, 20000};
    private static final int MATE = 30000;
    private static final int INF = 100000;
    private static final int MAX_Q_PLY = 8;

    private static final int[] PST_PAWN = {
        0,0,0,0,0,0,0,0,
        50,50,50,50,50,50,50,50,
        10,10,20,30,30,20,10,10,
        5,5,10,25,25,10,5,5,
        0,0,0,20,20,0,0,0,
        5,-5,-10,0,0,-10,-5,5,
        5,10,10,-20,-20,10,10,5,
        0,0,0,0,0,0,0,0
    };
    private static final int[] PST_KNIGHT = {
        -50,-40,-30,-30,-30,-30,-40,-50,
        -40,-20,0,0,0,0,-20,-40,
        -30,0,10,15,15,10,0,-30,
        -30,5,15,20,20,15,5,-30,
        -30,0,15,20,20,15,0,-30,
        -30,5,10,15,15,10,5,-30,
        -40,-20,0,5,5,0,-20,-40,
        -50,-40,-30,-30,-30,-30,-40,-50
    };
    private static final int[] PST_BISHOP = {
        -20,-10,-10,-10,-10,-10,-10,-20,
        -10,0,0,0,0,0,0,-10,
        -10,0,5,10,10,5,0,-10,
        -10,5,5,10,10,5,5,-10,
        -10,0,10,10,10,10,0,-10,
        -10,10,10,10,10,10,10,-10,
        -10,5,0,0,0,0,5,-10,
        -20,-10,-10,-10,-10,-10,-10,-20
    };
    private static final int[] PST_ROOK = {
        0,0,0,0,0,0,0,0,
        5,10,10,10,10,10,10,5,
        -5,0,0,0,0,0,0,-5,
        -5,0,0,0,0,0,0,-5,
        -5,0,0,0,0,0,0,-5,
        -5,0,0,0,0,0,0,-5,
        -5,0,0,0,0,0,0,-5,
        0,0,0,5,5,0,0,0
    };
    private static final int[] PST_QUEEN = {
        -20,-10,-10,-5,-5,-10,-10,-20,
        -10,0,0,0,0,0,0,-10,
        -10,0,5,5,5,5,0,-10,
        -5,0,5,5,5,5,0,-5,
        0,0,5,5,5,5,0,-5,
        -10,5,5,5,5,5,0,-10,
        -10,0,5,0,0,0,0,-10,
        -20,-10,-10,-5,-5,-10,-10,-20
    };
    private static final int[] PST_KING = {
        20,30,10,0,0,10,30,20,
        20,20,0,0,0,0,20,20,
        -10,-20,-20,-20,-20,-20,-20,-10,
        -20,-30,-30,-40,-40,-30,-30,-20,
        -30,-40,-40,-50,-50,-40,-40,-30,
        -30,-40,-40,-50,-50,-40,-40,-30,
        -30,-40,-40,-50,-50,-40,-40,-30,
        -30,-40,-40,-50,-50,-40,-40,-30
    };
    private static final int[][] PST = {null, PST_PAWN, PST_KNIGHT, PST_BISHOP, PST_ROOK, PST_QUEEN, PST_KING};

    private static class TTEntry {
        int depth, flag, score;
        Move move;
        TTEntry(int d, int f, int s, Move m) { depth = d; flag = f; score = s; move = m; }
    }
    public static class Stats {
        public long nodes;
        public int depth;
        public long millis;
        public int score;
    }
    private static class Scored { Move move; int score; Scored(Move m, int s) { move = m; score = s; } }

    private final HashMap<Long, TTEntry> tt = new HashMap<>();
    private final int[][] killers = new int[64][2];
    private final Random random = new Random();
    private volatile boolean stop = false;
    private long deadline;
    private long nodeCap;
    private final Stats stats = new Stats();

    public Stats getStats() { return stats; }
    public void stop() { stop = true; }

    /** level 0..4: beginner..expert */
    public Move chooseMove(Position pos, int level) {
        stop = false;
        tt.clear();
        for (int[] k : killers) { k[0] = 0; k[1] = 0; }
        List<Move> root = pos.legalMoves();
        if (root.isEmpty()) return null;
        if (root.size() == 1) return root.get(0);

        int maxDepth = new int[]{2, 3, 4, 5, 6}[Math.max(0, Math.min(4, level))];
        long timeLimit = new long[]{80, 200, 450, 1000, 2200}[Math.max(0, Math.min(4, level))];
        nodeCap = new long[]{4000, 15000, 60000, 180000, 400000}[Math.max(0, Math.min(4, level))];
        deadline = System.currentTimeMillis() + timeLimit;
        stats.nodes = 0;
        stats.depth = 0;
        stats.score = 0;

        Move best = root.get(0);
        List<Scored> lastScores = null;
        long t0 = System.currentTimeMillis();
        for (int depth = 1; depth <= maxDepth; depth++) {
            if (stop || System.currentTimeMillis() > deadline || stats.nodes > nodeCap) break;
            List<Scored> scored = new ArrayList<>(root.size());
            Move iterationBest = null;
            int bestScore = -INF;
            for (Move m : orderMoves(pos, root, null, 0)) {
                if (stop || stats.nodes > nodeCap || System.currentTimeMillis() > deadline) break;
                pos.makeMove(m);
                int score = -negamax(pos, depth - 1, -INF, INF, 1);
                pos.unmakeMove(m);
                scored.add(new Scored(m, score));
                if (score > bestScore) { bestScore = score; iterationBest = m; }
            }
            if (iterationBest != null && !stop && stats.nodes <= nodeCap
                    && System.currentTimeMillis() <= deadline) {
                best = iterationBest;
                lastScores = scored;
                stats.depth = depth;
                stats.score = bestScore;
            }
        }
        stats.millis = System.currentTimeMillis() - t0;

        // Lower levels intentionally pick among near-best moves, never a random blunder at high levels.
        int tolerance = new int[]{70, 40, 15, 0, 0}[Math.max(0, Math.min(4, level))];
        if (tolerance > 0 && lastScores != null && lastScores.size() > 1 && !stop) {
            List<Move> candidates = new ArrayList<>();
            int top = -INF;
            for (Scored s : lastScores) top = Math.max(top, s.score);
            for (Scored s : lastScores) if (s.score >= top - tolerance) candidates.add(s.move);
            if (!candidates.isEmpty()) best = candidates.get(random.nextInt(candidates.size()));
        }
        return best;
    }

    private boolean outOfTime() {
        return stop || stats.nodes > nodeCap || (stats.nodes & 255) == 0 && System.currentTimeMillis() > deadline;
    }

    private int evaluate(Position p) {
        int score = 0;
        int bishopsW = 0, bishopsB = 0;
        for (int s = 0; s < 128; s++) {
            if (!Position.valid(s)) continue;
            int pc = p.board[s];
            if (pc == 0) continue;
            int t = Position.type(pc);
            int f = Position.file(s), r = Position.rank(s);
            int pstIndex = pc > 0 ? r * 8 + f : (7 - r) * 8 + f;
            int v = VALUE[t] + PST[t][pstIndex];
            if (t == Position.BISHOP) { if (pc > 0) bishopsW++; else bishopsB++; }
            if (t == Position.PAWN) {
                // Passed pawn bonus
                boolean passed = true;
                int dir = pc > 0 ? 1 : -1;
                for (int rr = r + dir; rr >= 0 && rr < 8; rr += dir) {
                    for (int ff = Math.max(0, f - 1); ff <= Math.min(7, f + 1); ff++) {
                        int q = p.board[Position.sq(ff, rr)];
                        if (q == -pc) { passed = false; break; }
                    }
                    if (!passed) break;
                }
                if (passed) v += (r == (pc > 0 ? 6 : 1)) ? 60 : 12;
            }
            score += pc > 0 ? v : -v;
        }
        if (bishopsW >= 2) score += 30;
        if (bishopsB >= 2) score -= 30;
        return p.whiteToMove ? score : -score;
    }

    private int negamax(Position p, int depth, int alpha, int beta, int ply) {
        stats.nodes++;
        if (outOfTime()) return evaluate(p);
        if (ply > 0 && (p.halfmove >= 100 || p.repetitionCount() >= 3)) return 0;
        if (depth <= 0) return quiesce(p, alpha, beta, ply);

        long key = p.getHash();
        TTEntry ttEntry = tt.get(key);
        Move hashMove = null;
        if (ttEntry != null) {
            hashMove = ttEntry.move;
            if (ttEntry.depth >= depth) {
                if (ttEntry.flag == 0) return ttEntry.score;
                if (ttEntry.flag == 1 && ttEntry.score >= beta) return ttEntry.score;
                if (ttEntry.flag == 2 && ttEntry.score <= alpha) return ttEntry.score;
            }
        }

        List<Move> moves = p.legalMoves();
        if (moves.isEmpty()) return p.sideInCheck() ? -MATE + ply : 0;
        int originalAlpha = alpha;
        Move bestMove = null;
        int best = -INF;
        for (Move m : orderMoves(p, moves, hashMove, ply)) {
            p.makeMove(m);
            int score = -negamax(p, depth - 1, -beta, -alpha, ply + 1);
            p.unmakeMove(m);
            if (outOfTime()) break;
            if (score > best) { best = score; bestMove = m; }
            if (score > alpha) alpha = score;
            if (alpha >= beta) {
                if (!m.isCapture() && m.promotion == 0) {
                    killers[ply][1] = killers[ply][0];
                    killers[ply][0] = m.from * 128 + m.to;
                }
                break;
            }
        }
        if (!outOfTime()) {
            int flag = best <= originalAlpha ? 2 : best >= beta ? 1 : 0;
            tt.put(key, new TTEntry(depth, flag, best, bestMove));
            if (tt.size() > 180000) tt.clear();
        }
        return best;
    }

    private int quiesce(Position p, int alpha, int beta, int ply) {
        stats.nodes++;
        if (outOfTime() || ply > MAX_Q_PLY) return evaluate(p);
        int stand = evaluate(p);
        if (stand >= beta) return stand;
        if (stand > alpha) alpha = stand;
        List<Move> caps = p.legalCaptures();
        for (Move m : orderCaptures(caps)) {
            p.makeMove(m);
            int score = -quiesce(p, -beta, -alpha, ply + 1);
            p.unmakeMove(m);
            if (outOfTime()) break;
            if (score >= beta) return score;
            if (score > alpha) alpha = score;
        }
        return alpha;
    }

    private List<Move> orderMoves(Position p, List<Move> moves, Move hashMove, int ply) {
        List<Move> out = new ArrayList<>(moves.size());
        for (Move m : moves) {
            if (hashMove != null && m.equals(hashMove)) continue;
            out.add(m);
        }
        // insertion sort by score (small lists, no comparator allocation)
        int[] score = new int[out.size()];
        for (int i = 0; i < out.size(); i++) score[i] = moveScore(p, out.get(i), ply);
        for (int i = 1; i < out.size(); i++) {
            int s = score[i]; Move m = out.get(i);
            int j = i - 1;
            while (j >= 0 && score[j] < s) { score[j + 1] = score[j]; out.set(j + 1, out.get(j)); j--; }
            score[j + 1] = s; out.set(j + 1, m);
        }
        if (hashMove != null) for (Move m : moves) if (m.equals(hashMove)) { out.add(0, m); break; }
        return out;
    }

    private List<Move> orderCaptures(List<Move> moves) {
        int[] score = new int[moves.size()];
        for (int i = 0; i < moves.size(); i++) {
            Move m = moves.get(i);
            int victim = m.isEnPassant() ? Position.PAWN : Position.type(m.captured);
            score[i] = VALUE[victim] * 10 - Position.type(m.piece);
        }
        for (int i = 1; i < moves.size(); i++) {
            int s = score[i]; Move m = moves.get(i);
            int j = i - 1;
            while (j >= 0 && score[j] < s) { score[j + 1] = score[j]; moves.set(j + 1, moves.get(j)); j--; }
            score[j + 1] = s; moves.set(j + 1, m);
        }
        return moves;
    }

    private int moveScore(Position p, Move m, int ply) {
        int s = 0;
        if (m.isCapture()) {
            int victim = m.isEnPassant() ? Position.PAWN : Position.type(m.captured);
            s = 100000 + VALUE[victim] * 10 - Position.type(m.piece);
        }
        if (m.promotion != 0) s += 90000 + VALUE[m.promotion];
        int encoded = m.from * 128 + m.to;
        if (ply < 64 && (killers[ply][0] == encoded || killers[ply][1] == encoded)) s += 50000;
        return s;
    }
}
