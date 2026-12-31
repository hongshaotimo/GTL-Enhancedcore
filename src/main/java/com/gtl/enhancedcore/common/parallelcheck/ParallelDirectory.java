package com.gtl.enhancedcore.common.parallelcheck;

import java.util.HashMap;
import java.util.UUID;

/**
 * Sparse views of a large dispatch queue. Populated in the controller's existing traversal.
 * The next pass copies at most four task IDs per requested page. IDs are not access grants.
 */
final class ParallelDirectory {
    static final int ROWS = 4, MAX_PAGE = 4095, MAX_PAGES = 8, MAX_TARGETS = 16;
    private static final int TTL = 40;

    static final class Page {
        final UUID[] tasks = new UUID[ROWS];
        int index, until;
        long round;
        Page(int index) { this.index = index; }
    }

    private final byte[] slots = new byte[MAX_PAGE + 1];
    private final Page[] pages = new Page[MAX_PAGES + 1];
    private final HashMap<UUID, Integer> targeted = new HashMap<>();
    private int expires, active, waiting, output;
    private long turn;

    boolean begin(int tick, long turn, int running, int queued) {
        if (tick > expires) return false;
        this.turn = turn;
        active = 0; waiting = running; output = running + queued;
        return true;
    }
    // Stable queue order within each state. No ItemStacks nor recipe graphs are copied.
    int visit(UUID task, boolean running, boolean pending, int tick) {
        int rank = running ? active++ : pending ? output++ : waiting++;
        int index = rank / ROWS;
        Page page = index <= MAX_PAGE ? pages[slots[index]] : null;
        if (page != null && page.index == index && page.until >= tick) {
            if (page.round != turn) {
                java.util.Arrays.fill(page.tasks, null);
                page.round = turn;
            }
            page.tasks[rank % ROWS] = task;
            return rank;
        }
        Integer activeUntil = targeted.isEmpty() ? null : targeted.get(task);
        return activeUntil != null && activeUntil >= tick ? rank : ~rank;
    }
    Page page(int page, int tick) {
        if (page < 0 || page > MAX_PAGE) return null;
        var p = pages[slots[page]];
        if (p == null || p.until < tick) {
            byte slot = slots[page];
            if (slot == 0) {
                slot = 1;
                for (byte i = 1; i <= MAX_PAGES; i++) {
                    if (pages[i] == null || pages[i].until < tick) { slot = i; break; }
                    if (pages[i].until < pages[slot].until) slot = i;
                }
                if (pages[slot] != null) slots[pages[slot].index] = 0;
            }
            slots[page] = slot;
            pages[slot] = p = new Page(page);
        }
        expires = p.until = tick + TTL;
        return p;
    }
    void target(UUID task, int tick) {
        if (task == null) return;
        if (!targeted.containsKey(task) && targeted.size() >= MAX_TARGETS) {
            targeted.values().removeIf(limit -> limit < tick);
            if (targeted.size() >= MAX_TARGETS) return;
        }
        targeted.put(task, tick + TTL);
        expires = tick + TTL;
    }
}
