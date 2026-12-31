package com.gtl.enhancedcore.common.parallelcheck;

import java.util.UUID;
import java.math.BigInteger;

/** Observed bounds are independent. No grant or estimate is a start. */
final class ParallelDecision {
    enum Reason {
        UNKNOWN, IDLE, PAUSED, FULL, EXEMPT, TAIL, DISPATCH, DEMAND, PASSIVE, ROTATION,
        SHARE_ORDERS, SHARE_TASKS, MATERIAL, JOINT, FIXED, RECIPE, CAPACITY, THREADS,
        MODIFIER, POWER_LIMIT, POWER_SLOW, POWER, RESERVE, OFFLINE, VOLTAGE, LOCK, CONDITION,
        COMPUTATION, REJECTED, DELIVERY, HALTED, CANCELLED, FURNACE, TIME_LIMIT, ORDINARY, TEMPERATURE, RESEARCH, CHAMBER,
        OBSERVED;

        boolean expected() {
            return switch (this) {
                case IDLE, PAUSED, FULL, EXEMPT, TAIL, DISPATCH, DEMAND, PASSIVE, ROTATION,
                        SHARE_ORDERS, SHARE_TASKS, ORDINARY, CANCELLED, CHAMBER, OBSERVED -> true;
                default -> false;
            };
        }
        boolean demand() { return this != IDLE && this != UNKNOWN && this != PAUSED && this != CANCELLED && this != OBSERVED; }
    }

    enum Stage { QUEUED, SELECTED, MATCHED, GRANTED, PREPARING, REJECTED, RUNNING, BLOCKED, OUTPUT, FINISHED }
    enum Mode { ISOLATED, NATIVE, CHEMICAL, FURNACE, ORDINARY }
    enum Supply { LOCAL, GRID, STELLAR, WIRELESS, FURNACE }
    static final long MISSING = Long.MIN_VALUE; // internal sentinel, never exposed
    static Long known(long n) { return n < 0 ? null : n; }

    /** Keep the common case allocation-free. A restored or exempt batch may exceed a long in aggregate. */
    static BigInteger plus(BigInteger wide, long current, long increment) {
        if (wide != null) return wide.add(BigInteger.valueOf(increment));
        return increment > Long.MAX_VALUE - current ? BigInteger.valueOf(current).add(BigInteger.valueOf(increment)) : null;
    }

    static final class Round {
        long number = MISSING, at, pool = MISSING, free = MISSING, occupied = MISSING;
        BigInteger wideOccupied;
        int threads = -1, slots = -1, selected, requesting;
        UUID firstOrder;
        boolean twoOrders;

        void reset(long id, long now, long capacity, long available, int all, int slots, long used) {
            number = id; at = now; pool = capacity; free = available; occupied = used;
            threads = all; this.slots = slots;
            selected = requesting = 0; firstOrder = null; twoOrders = false;
        }
        void candidate(UUID order, long want) {
            selected++;
            if (want <= 0) return;
            if (++requesting == 1) firstOrder = order;
            twoOrders = requesting == 2 && firstOrder != null && order != null && !firstOrder.equals(order);
        }
    }

    static final class Bounds {
        long pool, free, occupied, number, time;
        BigInteger wideOccupied;
        int threads, slots, competitors;
        boolean differentOrders, precision, freePath, placed, overlaps;
        long before, completed, cap, limit, fit, want, grant, modified, shares, reserved, actual;
        Reason clipped;
        void reset(Round r, long remaining, long done, boolean dispatched) {
            pool = r.pool; free = r.free; occupied = r.occupied; number = r.number; time = r.at;
            wideOccupied = r.wideOccupied;
            threads = r.threads; slots = r.slots; competitors = -1;
            differentOrders = precision = freePath = overlaps = false;
            before = remaining; completed = done; placed = dispatched;
            cap = limit = fit = want = grant = modified = shares = reserved = actual = MISSING;
            clipped = null;
        }
        void allocated(Round r, long wanted, long given) {
            competitors = r.requesting; differentOrders = r.twoOrders;
            want = wanted; grant = given;
        }
        Reason direct() {
            if (actual < 0) return Reason.UNKNOWN;
            if (clipped != null && actual < grant) return clipped;
            if (actual < grant) return Reason.MODIFIER;
            if (!freePath && grant < want && competitors > 1)
                return differentOrders ? Reason.SHARE_ORDERS : Reason.SHARE_TASKS;
            if (fit >= 0 && fit < limit && actual >= fit) return overlaps ? Reason.JOINT : Reason.MATERIAL;
            if (freePath && completed <= 0) return Reason.EXEMPT;
            if (actual >= before && before > 0 && (freePath || before < free && (cap < 0 || before < cap))) {
                if (completed > 0) return Reason.TAIL;
                return placed ? Reason.DISPATCH : Reason.DEMAND;
            }
            if (precision && before > 1 && actual == 1) return Reason.FIXED;
            if (freePath) return Reason.EXEMPT;
            if (before > actual && cap > 0 && actual == cap && cap < free) return Reason.RECIPE;
            if (before > actual && reserved == free && free >= 0) return Reason.CAPACITY;
            return actual >= before || reserved == free ? Reason.FULL : Reason.UNKNOWN;
        }
        Reason companion(Reason first) {
            if (slots == 0 && free == 0 && first == Reason.THREADS) return Reason.CAPACITY;
            if (first == Reason.FIXED && free == 1) return Reason.CAPACITY;
            if (first == Reason.CAPACITY && cap == free && cap > 0 && cap < pool && !precision) return Reason.RECIPE;
            if (grant >= 0 && want > grant && competitors > 1 && first != Reason.SHARE_TASKS && first != Reason.SHARE_ORDERS)
                return differentOrders ? Reason.SHARE_ORDERS : Reason.SHARE_TASKS;
            if (fit >= 0 && fit < limit && first != Reason.MATERIAL && first != Reason.JOINT)
                return overlaps ? Reason.JOINT : Reason.MATERIAL;
            return null;
        }
    }

    /** Only for a witnessed fixed-duration GT preciseMultiplier copy, in its original range. */
    static BigInteger sameTierDemand(long unit, long actual, BigInteger required, long target, long limit) {
        if (unit <= 0 || actual < 2 || actual > limit || target < 1 || target > limit
                || required == null || unit > Long.MAX_VALUE / actual || unit > Long.MAX_VALUE / target
                || !BigInteger.valueOf(unit * actual).equals(required)) return null;
        return BigInteger.valueOf(unit * target);
    }
    static Reason advanced(Reason started, BigInteger required, BigInteger paid) {
        if (paid != null && required != null && paid.signum() > 0 && paid.compareTo(required) < 0) return Reason.POWER_SLOW;
        return started == null ? Reason.UNKNOWN : started;
    }
    static Reason refused(String key) {
        return switch (key) {
            case "gtl_enhancedcore.diagnostic.iv_lock" -> Reason.LOCK;
            case "gtl_enhancedcore.diagnostic.iv_threads" -> Reason.THREADS;
            case "gtl_enhancedcore.diagnostic.iv_parallel" -> Reason.CAPACITY;
            case "gtl_enhancedcore.diagnostic.iv_catalyst" -> Reason.MATERIAL;
            case "gtl_enhancedcore.diagnostic.iv_ae", "gtl_enhancedcore.diagnostic.output" -> Reason.DELIVERY;
            case "gtl_enhancedcore.diagnostic.voltage" -> Reason.VOLTAGE;
            case "gtl_enhancedcore.dt3.temperature" -> Reason.TEMPERATURE;
            case "gtl_enhancedcore.diagnostic.iv_failure" -> Reason.HALTED;
            case "gtl_enhancedcore.diagnostic.power" -> Reason.POWER;
            case "gtl_enhancedcore.diagnostic.start_rejected" -> Reason.REJECTED;
            default -> Reason.CONDITION;
        };
    }
}
