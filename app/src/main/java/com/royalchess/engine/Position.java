package com.royalchess.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Full chess rules implementation using 0x88 board representation.
 * No Android dependencies: the same code runs in the app and in JVM tests.
 */
public class Position {
    public static final int EMPTY = 0, PAWN = 1, KNIGHT = 2, BISHOP = 3,
            ROOK = 4, QUEEN = 5, KING = 6;

    public static final int WK_RIGHT = 1, WQ_RIGHT = 2, BK_RIGHT = 4, BQ_RIGHT = 8;
    public static final String[] LETTER = {"", "P", "N", "B", "R", "Q", "K"};

    public enum Result { ONGOING, CHECKMATE, STALEMATE, DRAW_FIFTY, DRAW_THREEFOLD, DRAW_MATERIAL }

    public final int[] board = new int[128];
    public boolean whiteToMove = true;
    public int castling = 15;
    public int ep = -1;
    public int halfmove = 0;
    public int fullmove = 1;

    private static final class Undo {
        int capSq, captured, castling, ep, halfmove, fullmove, hash;
        long hashLong;
    }

    private final ArrayList<Undo> undoStack = new ArrayList<>();
    private final ArrayList<Long> hashHistory = new ArrayList<>();
    /** For each hash entry: true when the move leading to it was irreversible. */
    private final ArrayList<Boolean> irreversibleFlags = new ArrayList<>();
    private long hash;

    private static final long[][][] ZOB = new long[2][7][128];
    private static final long Z_SIDE = rand();
    private static final long[] Z_CASTLE = new long[16];
    private static final long[] Z_EP = new long[8];

    static {
        long seed = 0x9E3779B97F4A7C15L;
        for (int c = 0; c < 2; c++)
            for (int p = 0; p < 7; p++)
                for (int s = 0; s < 128; s++) ZOB[c][p][s] = nextRandom(seed = mix(seed));
        for (int i = 0; i < 16; i++) Z_CASTLE[i] = nextRandom(seed = mix(seed));
        for (int i = 0; i < 8; i++) Z_EP[i] = nextRandom(seed = mix(seed));
    }

    private static long mix(long x) {
        x ^= x >>> 12; x ^= x << 25; x ^= x >>> 27;
        return x * 0x2545F4914F6CDD1DL;
    }
    private static long nextRandom(long x) { return mix(x); }
    private static long rand() { return mix(0x123456789ABCDEFL); }

    public Position() { reset(); }

    public final void reset() {
        for (int i = 0; i < 128; i++) board[i] = 0;
        int[] back = {ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK};
        for (int f = 0; f < 8; f++) {
            board[f] = back[f];                 // white rank 1
            board[16 + f] = PAWN;
            board[96 + f] = -PAWN;
            board[112 + f] = -back[f];          // black rank 8
        }
        whiteToMove = true;
        castling = 15;
        ep = -1;
        halfmove = 0;
        fullmove = 1;
        undoStack.clear();
        hashHistory.clear();
        irreversibleFlags.clear();
        hash = computeHash();
        hashHistory.add(hash);
        irreversibleFlags.add(false); // initial position is the first history entry
    }

    // ---------- square helpers ----------
    public static boolean valid(int sq) { return (sq & 0x88) == 0; }
    public static int file(int sq) { return sq & 7; }
    public static int rank(int sq) { return sq >> 4; }
    public static int sq(int file, int rank) { return rank * 16 + file; }
    public static String squareName(int sq) {
        if (!valid(sq)) return "-";
        return "" + (char) ('a' + file(sq)) + (char) ('1' + rank(sq));
    }
    public static int square(String name) {
        int f = name.charAt(0) - 'a', r = name.charAt(1) - '1';
        return sq(f, r);
    }
    public static int sign(int piece) { return piece > 0 ? 1 : piece < 0 ? -1 : 0; }
    public static int type(int piece) { return piece < 0 ? -piece : piece; }

    // ---------- FEN ----------
    public void fromFen(String fen) {
        reset();
        for (int i = 0; i < 128; i++) board[i] = 0;
        String[] parts = fen.trim().split("\\s+");
        int r = 7, f = 0;
        for (char ch : parts[0].toCharArray()) {
            if (ch == '/') { r--; f = 0; }
            else if (ch >= '1' && ch <= '8') f += ch - '0';
            else {
                int t;
                switch (Character.toLowerCase(ch)) {
                    case 'p': t = PAWN; break;
                    case 'n': t = KNIGHT; break;
                    case 'b': t = BISHOP; break;
                    case 'r': t = ROOK; break;
                    case 'q': t = QUEEN; break;
                    case 'k': t = KING; break;
                    default: t = 0;
                }
                if (valid(sq(f, r))) board[sq(f, r)] = Character.isUpperCase(ch) ? t : -t;
                f++;
            }
        }
        whiteToMove = parts.length < 2 || !parts[1].startsWith("b");
        castling = 0;
        if (parts.length > 2) {
            for (char c : parts[2].toCharArray()) {
                if (c == 'K') castling |= WK_RIGHT;
                else if (c == 'Q') castling |= WQ_RIGHT;
                else if (c == 'k') castling |= BK_RIGHT;
                else if (c == 'q') castling |= BQ_RIGHT;
            }
        }
        ep = (parts.length > 3 && !parts[3].equals("-")) ? square(parts[3]) : -1;
        halfmove = parts.length > 4 ? Integer.parseInt(parts[4]) : 0;
        fullmove = parts.length > 5 ? Integer.parseInt(parts[5]) : 1;
        hash = computeHash();
        hashHistory.clear();
        irreversibleFlags.clear();
        hashHistory.add(hash);
        irreversibleFlags.add(false);
    }

    public String toFen() {
        StringBuilder sb = new StringBuilder();
        for (int r = 7; r >= 0; r--) {
            int empty = 0;
            for (int f = 0; f < 8; f++) {
                int p = board[sq(f, r)];
                if (p == 0) empty++;
                else {
                    if (empty > 0) { sb.append(empty); empty = 0; }
                    char c = LETTER[type(p)].charAt(0);
                    sb.append(p > 0 ? c : Character.toLowerCase(c));
                }
            }
            if (empty > 0) sb.append(empty);
            if (r > 0) sb.append('/');
        }
        sb.append(whiteToMove ? " w " : " b ");
        if (castling == 0) sb.append('-');
        else {
            if ((castling & WK_RIGHT) != 0) sb.append('K');
            if ((castling & WQ_RIGHT) != 0) sb.append('Q');
            if ((castling & BK_RIGHT) != 0) sb.append('k');
            if ((castling & BQ_RIGHT) != 0) sb.append('q');
        }
        sb.append(' ').append(ep >= 0 ? squareName(ep) : "-");
        sb.append(' ').append(halfmove).append(' ').append(fullmove);
        return sb.toString();
    }

    public Position copy() {
        Position p = new Position();
        System.arraycopy(board, 0, p.board, 0, 128);
        p.whiteToMove = whiteToMove;
        p.castling = castling;
        p.ep = ep;
        p.halfmove = halfmove;
        p.fullmove = fullmove;
        p.hash = hash;
        p.hashHistory.addAll(hashHistory);
        p.irreversibleFlags.addAll(irreversibleFlags);
        return p;
    }

    // ---------- hashing ----------
    private long computeHash() {
        long h = 0;
        for (int s = 0; s < 128; s++) {
            int p = board[s];
            if (p != 0) h ^= ZOB[p > 0 ? 0 : 1][type(p)][s];
        }
        if (whiteToMove) h ^= Z_SIDE;
        h ^= Z_CASTLE[castling];
        if (ep >= 0) h ^= Z_EP[file(ep)];
        return h;
    }
    public long getHash() { return hash; }

    // ---------- attack detection ----------
    private static final int[] KNIGHT_D = {33, 31, 18, 14, -33, -31, -18, -14};
    private static final int[] KING_D = {17, 16, 15, 1, -17, -16, -15, -1};
    private static final int[] BISHOP_D = {17, 15, -17, -15};
    private static final int[] ROOK_D = {16, 1, -16, -1};

    public boolean isAttacked(int sq, int byColor) {
        if (!valid(sq)) return false;
        int pdir = byColor == 1 ? -16 : 16; // from pawn to target square
        for (int df : new int[]{-1, 1}) {
            int s = sq + pdir + df;
            if (valid(s) && board[s] == byColor * PAWN) return true;
        }
        for (int d : KNIGHT_D) {
            int s = sq + d;
            if (valid(s) && board[s] == byColor * KNIGHT) return true;
        }
        for (int d : KING_D) {
            int s = sq + d;
            if (valid(s) && board[s] == byColor * KING) return true;
        }
        for (int d : BISHOP_D) {
            int s = sq + d;
            while (valid(s)) {
                int q = board[s];
                if (q != 0) {
                    if (q * byColor > 0 && (type(q) == BISHOP || type(q) == QUEEN)) return true;
                    break;
                }
                s += d;
            }
        }
        for (int d : ROOK_D) {
            int s = sq + d;
            while (valid(s)) {
                int q = board[s];
                if (q != 0) {
                    if (q * byColor > 0 && (type(q) == ROOK || type(q) == QUEEN)) return true;
                    break;
                }
                s += d;
            }
        }
        return false;
    }

    public boolean inCheck(int color) {
        for (int s = 0; s < 128; s++)
            if (valid(s) && board[s] == color * KING) return isAttacked(s, -color);
        return false;
    }
    public boolean sideInCheck() { return inCheck(whiteToMove ? 1 : -1); }

    // ---------- move generation ----------
    private void addMove(List<Move> out, int from, int to, int piece, int captured, int promo, int flags) {
        out.add(new Move(from, to, piece, captured, promo, flags));
    }

    public List<Move> pseudoMoves(boolean capturesOnly) {
        List<Move> out = new ArrayList<>(64);
        int us = whiteToMove ? 1 : -1;
        int dir = us * 16;
        int startRank = us == 1 ? 1 : 6;
        int promoRank = us == 1 ? 6 : 1;
        for (int r = 0; r < 8; r++) {
            for (int f = 0; f < 8; f++) {
                int s = sq(f, r);
                int p = board[s];
                if (p * us <= 0) continue;
                int t = type(p);
                if (t == PAWN) {
                    int one = s + dir;
                    if (valid(one) && board[one] == 0) {
                        if (r == promoRank) {
                            if (!capturesOnly) for (int pt : new int[]{QUEEN, ROOK, BISHOP, KNIGHT})
                                addMove(out, s, one, p, 0, pt, 0);
                        } else if (!capturesOnly) addMove(out, s, one, p, 0, 0, 0);
                        if (r == startRank && valid(one + dir) && board[one + dir] == 0 && !capturesOnly)
                            addMove(out, s, one + dir, p, 0, 0, Move.FLAG_DOUBLE);
                    }
                    for (int df : new int[]{-1, 1}) {
                        int to = s + dir + df;
                        if (!valid(to)) continue;
                        int victim = board[to];
                        if (victim * us < 0 && victim != 0) {
                            if (r == promoRank) for (int pt : new int[]{QUEEN, ROOK, BISHOP, KNIGHT})
                                addMove(out, s, to, p, victim, pt, 0);
                            else addMove(out, s, to, p, victim, 0, 0);
                        } else if (to == ep && victim == 0) {
                            int capSq = to - dir;
                            if (board[capSq] == -us * PAWN)
                                addMove(out, s, to, p, -us * PAWN, 0, Move.FLAG_EP);
                        }
                    }
                } else if (t == KNIGHT) {
                    for (int d : KNIGHT_D) {
                        int to = s + d;
                        if (!valid(to)) continue;
                        int v = board[to];
                        if (v * us < 0 && v != 0) addMove(out, s, to, p, v, 0, 0);
                        else if (v == 0 && !capturesOnly) addMove(out, s, to, p, 0, 0, 0);
                    }
                } else if (t == KING) {
                    for (int d : KING_D) {
                        int to = s + d;
                        if (!valid(to)) continue;
                        int v = board[to];
                        if (v * us < 0 && v != 0) addMove(out, s, to, p, v, 0, 0);
                        else if (v == 0 && !capturesOnly) addMove(out, s, to, p, 0, 0, 0);
                    }
                    if (!capturesOnly) {
                        if (us == 1) {
                            if ((castling & WK_RIGHT) != 0 && s == sq(4, 0) && board[s] == KING
                                    && board[sq(7, 0)] == ROOK && board[sq(5, 0)] == 0 && board[sq(6, 0)] == 0
                                    && !isAttacked(sq(4, 0), -1) && !isAttacked(sq(5, 0), -1)
                                    && !isAttacked(sq(6, 0), -1))
                                addMove(out, s, sq(6, 0), p, 0, 0, Move.FLAG_CASTLE);
                            if ((castling & WQ_RIGHT) != 0 && s == sq(4, 0) && board[s] == KING
                                    && board[sq(0, 0)] == ROOK && board[sq(1, 0)] == 0
                                    && board[sq(2, 0)] == 0 && board[sq(3, 0)] == 0
                                    && !isAttacked(sq(4, 0), -1) && !isAttacked(sq(3, 0), -1)
                                    && !isAttacked(sq(2, 0), -1))
                                addMove(out, s, sq(2, 0), p, 0, 0, Move.FLAG_CASTLE);
                        } else {
                            if ((castling & BK_RIGHT) != 0 && s == sq(4, 7) && board[s] == -KING
                                    && board[sq(7, 7)] == -ROOK && board[sq(5, 7)] == 0 && board[sq(6, 7)] == 0
                                    && !isAttacked(sq(4, 7), 1) && !isAttacked(sq(5, 7), 1)
                                    && !isAttacked(sq(6, 7), 1))
                                addMove(out, s, sq(6, 7), p, 0, 0, Move.FLAG_CASTLE);
                            if ((castling & BQ_RIGHT) != 0 && s == sq(4, 7) && board[s] == -KING
                                    && board[sq(0, 7)] == -ROOK && board[sq(1, 7)] == 0
                                    && board[sq(2, 7)] == 0 && board[sq(3, 7)] == 0
                                    && !isAttacked(sq(4, 7), 1) && !isAttacked(sq(3, 7), 1)
                                    && !isAttacked(sq(2, 7), 1))
                                addMove(out, s, sq(2, 7), p, 0, 0, Move.FLAG_CASTLE);
                        }
                    }
                } else {
                    int[] dirs = t == BISHOP ? BISHOP_D : t == ROOK ? ROOK_D : null;
                    if (dirs == null) dirs = new int[]{17, 16, 15, 1, -17, -16, -15, -1};
                    for (int d : dirs) {
                        int to = s + d;
                        while (valid(to)) {
                            int v = board[to];
                            if (v == 0) {
                                if (!capturesOnly) addMove(out, s, to, p, 0, 0, 0);
                            } else {
                                if (v * us < 0) addMove(out, s, to, p, v, 0, 0);
                                break;
                            }
                            to += d;
                        }
                    }
                }
            }
        }
        return out;
    }

    public List<Move> legalMoves() {
        List<Move> pseudo = pseudoMoves(false);
        List<Move> legal = new ArrayList<>(pseudo.size());
        int mover = whiteToMove ? 1 : -1;
        for (Move m : pseudo) {
            makeMove(m);
            boolean ok = !inCheck(mover);
            unmakeMove(m);
            if (ok) legal.add(m);
        }
        return legal;
    }
    public List<Move> legalCaptures() {
        List<Move> pseudo = pseudoMoves(true);
        List<Move> legal = new ArrayList<>(pseudo.size());
        int mover = whiteToMove ? 1 : -1;
        for (Move m : pseudo) {
            makeMove(m);
            boolean ok = !inCheck(mover);
            unmakeMove(m);
            if (ok) legal.add(m);
        }
        return legal;
    }

    // ---------- make / unmake ----------
    public void makeMove(Move m) {
        Undo u = new Undo();
        u.castling = castling; u.ep = ep; u.halfmove = halfmove;
        u.fullmove = fullmove; u.hashLong = hash;
        int us = m.piece > 0 ? 1 : -1;
        u.capSq = m.to;
        u.captured = board[m.to];
        if (m.isEnPassant()) {
            u.capSq = m.to - us * 16;
            u.captured = board[u.capSq];
        }
        board[u.capSq] = 0;
        board[m.from] = 0;
        board[m.to] = m.promotion != 0 ? us * m.promotion : m.piece;
        if (m.isCastle()) {
            if (us == 1) {
                if (m.to == sq(6, 0)) { board[sq(5, 0)] = ROOK; board[sq(7, 0)] = 0; }
                else { board[sq(3, 0)] = ROOK; board[sq(0, 0)] = 0; }
            } else {
                if (m.to == sq(6, 7)) { board[sq(5, 7)] = -ROOK; board[sq(7, 7)] = 0; }
                else { board[sq(3, 7)] = -ROOK; board[sq(0, 7)] = 0; }
            }
        }
        int t = type(m.piece);
        if (t == KING) castling &= us == 1 ? ~(WK_RIGHT | WQ_RIGHT) : ~(BK_RIGHT | BQ_RIGHT);
        if (t == ROOK) {
            if (m.from == sq(0, 0)) castling &= ~WQ_RIGHT;
            if (m.from == sq(7, 0)) castling &= ~WK_RIGHT;
            if (m.from == sq(0, 7)) castling &= ~BQ_RIGHT;
            if (m.from == sq(7, 7)) castling &= ~BK_RIGHT;
        }
        if (m.to == sq(0, 0)) castling &= ~WQ_RIGHT;
        if (m.to == sq(7, 0)) castling &= ~WK_RIGHT;
        if (m.to == sq(0, 7)) castling &= ~BQ_RIGHT;
        if (m.to == sq(7, 7)) castling &= ~BK_RIGHT;
        ep = m.isDoublePush() ? (m.from + m.to) / 2 : -1;
        halfmove = (t == PAWN || u.captured != 0) ? 0 : halfmove + 1;
        if (!whiteToMove) fullmove++;
        whiteToMove = !whiteToMove;
        hash = computeHash();
        hashHistory.add(hash);
        irreversibleFlags.add(t == PAWN || u.captured != 0 || castling != u.castling);
        undoStack.add(u);
    }

    public void unmakeMove(Move m) {
        Undo u = undoStack.remove(undoStack.size() - 1);
        hashHistory.remove(hashHistory.size() - 1);
        irreversibleFlags.remove(irreversibleFlags.size() - 1);
        board[m.from] = m.piece;
        board[m.to] = 0;
        board[u.capSq] = u.captured;
        if (m.isCastle()) {
            if (m.piece > 0) {
                if (m.to == sq(6, 0)) { board[sq(7, 0)] = ROOK; board[sq(5, 0)] = 0; }
                else { board[sq(0, 0)] = ROOK; board[sq(3, 0)] = 0; }
            } else {
                if (m.to == sq(6, 7)) { board[sq(7, 7)] = -ROOK; board[sq(5, 7)] = 0; }
                else { board[sq(0, 7)] = -ROOK; board[sq(3, 7)] = 0; }
            }
        }
        castling = u.castling; ep = u.ep; halfmove = u.halfmove;
        fullmove = u.fullmove; hash = u.hashLong;
        whiteToMove = !whiteToMove;
    }

    // ---------- game status ----------
    public boolean insufficientMaterial() {
        int minors = 0, majors = 0, pawns = 0;
        for (int s = 0; s < 128; s++) {
            int p = board[s];
            if (!valid(s) || p == 0) continue;
            int t = type(p);
            if (t == PAWN) pawns++;
            else if (t == BISHOP || t == KNIGHT) minors++;
            else if (t != KING) majors++;
        }
        return pawns == 0 && majors == 0 && minors <= 1;
    }

    /**
     * FIDE threefold: count occurrences of the exact position hash (side to move,
     * castling rights and en-passant state included) since the last irreversible
     * move. Reversible moves may be separated by other reversible moves.
     */
    public int repetitionCount() {
        // hashHistory already contains the current hash as its last entry.
        if (hashHistory.isEmpty()) return 1;
        int count = 0;
        for (int i = hashHistory.size() - 1; i >= 0; i--) {
            if (hashHistory.get(i).longValue() == hash) count++;
            if (i < irreversibleFlags.size() && Boolean.TRUE.equals(irreversibleFlags.get(i))) break;
        }
        return Math.max(1, count);
    }

    public Result result() {
        List<Move> moves = legalMoves();
        if (moves.isEmpty()) return sideInCheck() ? Result.CHECKMATE : Result.STALEMATE;
        if (halfmove >= 100) return Result.DRAW_FIFTY;
        if (repetitionCount() >= 3) return Result.DRAW_THREEFOLD;
        if (insufficientMaterial()) return Result.DRAW_MATERIAL;
        return Result.ONGOING;
    }

    public String resultText(boolean fa) {
        switch (result()) {
            case CHECKMATE: return fa ? "کیش و مات" : "Checkmate";
            case STALEMATE: return fa ? "پات" : "Stalemate";
            case DRAW_FIFTY: return fa ? "تساوی ( fifty move rule)" : "Draw (50-move rule)";
            case DRAW_THREEFOLD: return fa ? "تساوی (تکرار وضعیت)" : "Draw (threefold repetition)";
            case DRAW_MATERIAL: return fa ? "تساوی (مهره کافی نیست)" : "Draw (insufficient material)";
            default: return sideInCheck() ? (fa ? "کیش" : "Check") : (fa ? "در جریان" : "Playing");
        }
    }

    // ---------- SAN ----------
    public String toSan(Move m) {
        String san;
        int t = type(m.piece);
        if (m.isCastle()) san = m.to > m.from ? "O-O" : "O-O-O";
        else {
            StringBuilder sb = new StringBuilder();
            if (t != PAWN) sb.append(LETTER[t]);
            else if (m.isCapture()) sb.append((char) ('a' + file(m.from)));
            if (t != PAWN) {
                StringBuilder dis = new StringBuilder();
                boolean sameFile = false, sameRank = false, conflict = false;
                for (Move o : legalMoves()) {
                    if (o.from == m.from || o.to != m.to || type(o.piece) != t) continue;
                    conflict = true;
                    if (file(o.from) == file(m.from)) sameFile = true;
                    if (rank(o.from) == rank(m.from)) sameRank = true;
                }
                if (conflict) {
                    if (sameFile && sameRank) dis.append(squareName(m.from));
                    else if (sameFile) dis.append((char) ('1' + rank(m.from)));
                    else if (sameRank) dis.append((char) ('a' + file(m.from)));
                    else dis.append(squareName(m.from));
                }
                sb.append(dis);
            }
            if (m.isCapture()) sb.append('x');
            sb.append(squareName(m.to));
            if (m.promotion != 0) sb.append('=').append(LETTER[m.promotion]);
            san = sb.toString();
        }
        makeMove(m);
        boolean check = sideInCheck();
        boolean mate = check && legalMoves().isEmpty();
        unmakeMove(m);
        return san + (mate ? "#" : check ? "+" : "");
    }

    public Move findBySan(String input) {
        String clean = input.replaceAll("[+#?！!]+$", "").trim();
        for (Move m : legalMoves()) {
            String s = toSan(m).replaceAll("[+#]+$", "");
            if (s.equals(clean)) return m;
        }
        return null;
    }

    public Move findByUci(String uci) {
        if (uci == null || uci.length() < 4) return null;
        int from = square(uci.substring(0, 2)), to = square(uci.substring(2, 4));
        int promo = uci.length() > 4 ? typeFromLetter(uci.charAt(4)) : 0;
        for (Move m : legalMoves())
            if (m.from == from && m.to == to && m.promotion == promo) return m;
        return null;
    }

    public static int typeFromLetter(char c) {
        switch (Character.toLowerCase(c)) {
            case 'p': return PAWN; case 'n': return KNIGHT; case 'b': return BISHOP;
            case 'r': return ROOK; case 'q': return QUEEN; case 'k': return KING;
            default: return 0;
        }
    }
}
