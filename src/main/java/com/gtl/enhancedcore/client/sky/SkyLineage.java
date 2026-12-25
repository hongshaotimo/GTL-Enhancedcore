package com.gtl.enhancedcore.client.sky;

import java.util.Locale;
import java.util.function.LongUnaryOperator;

/** A team's existing quest history supplies the ballot. No client writes or real-time timers. */
enum SkyLineage {
    COMMON, INDUSTRY, SOLAR, EXPLORATION;

    final String id = name().toLowerCase(Locale.ROOT);

    // Each row compares one production, power and space project from a similar part of the pack.
    // A common prerequisite like the first rocket cannot decide a civilisation on its own.
    private static final long[][] PROJECTS = {
        {0x1FACFECB6C5962E3L, 0x365298DB6520227AL, 0x36F5A40D3976E512L}, // IV factories, fission, fifth rocket
        {0x4CDCF542F45205EBL, 0x118FDF6D9F868002L, 0x67784DEB22D18308L}, // chemical plant, fusion, sixth rocket
        {0x71C7130610E0294DL, 0x43A83C00715285B5L, 0x7FD1D1D8ED72D40CL}, // blast furnace, compressed fusion, seventh
        {0x36A2AF68AE67C70AL, 0x44B2996AEFA0306BL, 0x7A7C73D046390488L}, // component line, breeder, space elevator
        {0x72B80ADFE77198DDL, 0x548E8FA4B1004534L, 0x7370721CB75472C1L}, // suprachronal line, hyper reactor, drone II
        {0x0991031579C4CAA7L, 0x25F672CF48091CECL, 0x670D8EB2CE915FD5L}, // ore processor, upgraded reactor, drone IV
        {0x67588B6F4C26CF4CL, 0x5F304D82574BA2D8L, 0x74D84A4928FA0A35L}, // mass fabrication, stellar fusion, probes
        {0x3428828EB3CCF6CEL, 0x0610CD9378D8B0ADL, 0x63D47FFCCD8CE12EL} // infinity press, annihilation, cosmic receivers
    };

    static SkyLineage fromHistory(LongUnaryOperator completed) {
        int[] count = new int[3], points = new int[3];
        long[] times = new long[3], first = {Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE};
        for (var row : PROJECTS) {
            long earliest = Long.MAX_VALUE;
            for (int k = 0; k < 3; k++) {
                long t = times[k] = completed.applyAsLong(row[k]);
                if (t <= 0) continue;
                first[k] = Math.min(first[k], t);
                earliest = Math.min(earliest, t);
                count[k]++;
                points[k] += 3;
            }
            for (int k = 0; k < 3; k++) if (times[k] == earliest) points[k] += 2;
        }
        int lead = -1;
        for (int k = 0; k < 3; k++) {
            if (count[k] < 2) continue;
            if (lead < 0 || points[k] > points[lead] || (points[k] == points[lead] && first[k] < first[lead])) lead = k;
        }
        if (lead < 0) return COMMON;
        // Simultaneous bulk completions contain no evidence of preference.
        for (int k = 0; k < 3; k++)
            if (k != lead && points[k] == points[lead] && first[k] == first[lead]) return COMMON;
        return values()[lead + 1];
    }

    SkyCalendar.Kind operation(boolean wonder) {
        return switch (this) {
            case INDUSTRY -> wonder ? SkyCalendar.Kind.HOMECOMING : SkyCalendar.Kind.SMELT;
            case SOLAR -> wonder ? SkyCalendar.Kind.CORONATION : SkyCalendar.Kind.CONVERGE;
            case EXPLORATION -> wonder ? SkyCalendar.Kind.DEPARTURE : SkyCalendar.Kind.SURVEY;
            default -> SkyCalendar.Kind.NONE;
        };
    }

    SkyCalendar.Kind exhibition() {
        return switch (this) {
            case INDUSTRY -> SkyCalendar.Kind.FOUNDRY;
            case SOLAR -> SkyCalendar.Kind.HELIX;
            case EXPLORATION -> SkyCalendar.Kind.BEACON;
            default -> SkyCalendar.Kind.NONE;
        };
    }

    static String defines() {
        var text = new StringBuilder();
        for (var path : values())
            text.append("#define PATH_").append(path.name()).append(' ').append(path.ordinal()).append('\n');
        return text.toString();
    }
}
