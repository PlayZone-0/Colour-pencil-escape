package com.colorpencil.escape.engine;

import java.util.ArrayList;
import java.util.List;

/** Puzzle board with collision detection. A pencil escapes iff every cell in front of its tip, to the edge, is empty. */
public final class Board {
    public final int rows, cols;
    private final List<Pencil> pencils = new ArrayList<>();
    private final int[][] grid;            // pencil id or -1
    private final List<Boolean> alive = new ArrayList<>();
    private int aliveCount;

    public Board(int rows, int cols) {
        this.rows = rows; this.cols = cols;
        grid = new int[rows][cols];
        for (int[] g : grid) java.util.Arrays.fill(g, -1);
    }

    /** Adds a pencil; returns false (and changes nothing) if out of bounds or overlapping. */
    public boolean add(int row, int col, int len, Dir dir, int color) {
        Pencil p = new Pencil(pencils.size(), row, col, len, dir, color);
        if (len < 2) return false;
        for (int i = 0; i < len; i++) {
            int r = p.cellRow(i), c = p.cellCol(i);
            if (r < 0 || c < 0 || r >= rows || c >= cols || grid[r][c] != -1) return false;
        }
        for (int i = 0; i < len; i++) grid[p.cellRow(i)][p.cellCol(i)] = p.id;
        pencils.add(p); alive.add(true); aliveCount++;
        return true;
    }

    public int size() { return pencils.size(); }
    public Pencil get(int id) { return pencils.get(id); }
    public boolean isAlive(int id) { return alive.get(id); }
    public int remaining() { return aliveCount; }
    public boolean isComplete() { return aliveCount == 0; }
    public int idAt(int r, int c) { return (r < 0 || c < 0 || r >= rows || c >= cols) ? -1 : grid[r][c]; }

    /** Pencils currently on the board that block pencil id (in the cells ahead of its tip). Empty list = it can escape. */
    public List<Integer> blockers(int id) {
        List<Integer> out = new ArrayList<>();
        Pencil p = pencils.get(id);
        int r = p.tipRow() + p.dir.dr, c = p.tipCol() + p.dir.dc;
        while (r >= 0 && c >= 0 && r < rows && c < cols) {
            int o = grid[r][c];
            if (o != -1 && !out.contains(o)) out.add(o);
            r += p.dir.dr; c += p.dir.dc;
        }
        return out;
    }

    public boolean canEscape(int id) { return alive.get(id) && blockers(id).isEmpty(); }

    /** Tries to escape a pencil. Returns true if it left the board. Blocked pencils are never moved. */
    public boolean escape(int id) {
        if (!canEscape(id)) return false;
        setAlive(id, false);
        return true;
    }

    /** Undo support. Always legal because pencils can only be restored in reverse order of removal. */
    public void restore(int id) { if (!alive.get(id)) setAlive(id, true); }

    private void setAlive(int id, boolean a) {
        Pencil p = pencils.get(id);
        for (int i = 0; i < p.len; i++) grid[p.cellRow(i)][p.cellCol(i)] = a ? id : -1;
        alive.set(id, a);
        aliveCount += a ? 1 : -1;
    }

    public List<Integer> escapable() {
        List<Integer> out = new ArrayList<>();
        for (Pencil p : pencils) if (canEscape(p.id)) out.add(p.id);
        return out;
    }

    public Board copy() {
        Board b = new Board(rows, cols);
        for (Pencil p : pencils) b.add(p.row, p.col, p.len, p.dir, p.color);
        for (Pencil p : pencils) if (!alive.get(p.id)) b.setAlive(p.id, false);
        return b;
    }
}
