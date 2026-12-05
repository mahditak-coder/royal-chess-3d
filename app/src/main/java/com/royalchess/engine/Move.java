package com.royalchess.engine;

/** A chess move. Pieces are signed: positive = white, negative = black. */
public final class Move {
    public static final int FLAG_NONE = 0;
    public static final int FLAG_EP = 1;
    public static final int FLAG_CASTLE = 2;
    public static final int FLAG_DOUBLE = 4;

    public final int from, to;
    public final int piece;       // signed moving piece
    public final int captured;    // signed captured piece (0 for quiet)
    public final int promotion;   // absolute piece type or 0
    public final int flags;

    public Move(int from, int to, int piece, int captured, int promotion, int flags) {
        this.from = from;
        this.to = to;
        this.piece = piece;
        this.captured = captured;
        this.promotion = promotion;
        this.flags = flags;
    }

    public boolean isCapture() { return captured != 0 || (flags & FLAG_EP) != 0; }
    public boolean isEnPassant() { return (flags & FLAG_EP) != 0; }
    public boolean isCastle() { return (flags & FLAG_CASTLE) != 0; }
    public boolean isDoublePush() { return (flags & FLAG_DOUBLE) != 0; }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Move)) return false;
        Move m = (Move) o;
        return from == m.from && to == m.to && promotion == m.promotion;
    }

    @Override
    public int hashCode() { return (from * 128 + to) * 8 + promotion; }

    @Override
    public String toString() {
        return Position.squareName(from) + Position.squareName(to)
                + (promotion != 0 ? String.valueOf(promotion) : "");
    }
}
