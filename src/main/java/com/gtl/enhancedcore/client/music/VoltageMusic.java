package com.gtl.enhancedcore.client.music;

import com.gtl.enhancedcore.GTLEnhancedcore;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.fml.ModList;

/** Resolve the team's highest unlocked stage once per song, including after a long menu session. */
public final class VoltageMusic {
    private enum Tier {
        ULV(0x5F5F348E3A34827EL), // Bronze ingot, then the five voltage checkmarks
        LV(0x51B9A72C19F84F0EL),
        MV(0x7296C57805F5DC96L),
        HV(0x1A48D2DB936FF632L),
        EV(0x1E7344C133C99565L),
        IV(0x38480A52A13DA157L),
        // The later book uses the first 2 A energy input of each voltage.
        // UEV, UIV and MAX are in the preceding chapter. File order includes unrelated branches.
        LuV(0x00B9091E4824D78CL),
        ZPM(0x5D980DBF92017008L),
        UV(0x2719D88ECD353F24L),
        UHV(0x0936769874A5F740L),
        UEV(0x78F0147BABE80DDDL),
        UIV(0x31AA3CEE0C967212L),
        UXV(0x17F6AFC430A15CDAL),
        OpV(0x06795792E774476FL),
        MAX(0x1DA72A668D70950EL),
        OVER(0x62574D1D7095A62CL); // 01 · 星门工程

        final long questId;
        final String prefix;

        Tier(long questId) {
            this.questId = questId;
            prefix = "music.voltage." + name().toLowerCase(Locale.ROOT) + ".";
        }
    }

    private static final Tier[] TIERS = Tier.values();
    private static final String[] ORDERS = {"abc", "acb", "bac", "bca", "cab", "cba"};
    private final Round[] rounds = new Round[TIERS.length];

    public SoundEvent select() {
        Minecraft mc = Minecraft.getInstance();
        Tier tier = mc.player != null && mc.level != null && ModList.get().isLoaded("ftbquests")
                ? Book.highestUnlocked() : Tier.ULV;
        SoundEvent track = choose(tier, mc);
        return track == SoundEvents.EMPTY && tier != Tier.ULV ? choose(Tier.ULV, mc) : track;
    }

    // Keep optional quest classes out of the entry point's signatures and static initializers.
    private static final class Book {
        static Tier highestUnlocked() {
            var file = ClientQuestFile.INSTANCE;
            if (file == null || file.selfTeamData == null) return Tier.ULV;
            var team = file.selfTeamData;
            for (int i = TIERS.length - 1; i >= 0; i--) {
                Tier tier = TIERS[i];
                var gate = file.getQuest(tier.questId);
                if (gate == null) continue;
                // Flexible task progress alone must not unlock a chapter.
                if (team.isCompleted(gate) || (team.areDependenciesComplete(gate) && team.canStartTasks(gate)))
                    return tier;
            }
            return Tier.ULV;
        }
    }

    private SoundEvent choose(Tier tier, Minecraft mc) {
        int index = tier.ordinal();
        Round round = rounds[index];
        if (round == null) rounds[index] = round = new Round();
        // If a resource pack hides tracks, try the rest of this round and one full round at most.
        int attempts = round.remaining() + 3;
        for (int i = 0; i < attempts; i++) {
            ResourceLocation id = GTLEnhancedcore.id(tier.prefix + round.next());
            var event = mc.getSoundManager().getSoundEvent(id);
            if (event != null && event.getWeight() > 0) return SoundEvent.createVariableRangeEvent(id);
        }
        return SoundEvents.EMPTY;
    }

    private static final class Round {
        private String order = "";
        private int cursor;

        int remaining() {
            return order.length() - cursor;
        }

        char next() {
            if (cursor == order.length()) {
                String previous = order;
                do {
                    order = ORDERS[ThreadLocalRandom.current().nextInt(ORDERS.length)];
                } while (order.equals(previous) || previous.endsWith(order.substring(0, 1)));
                cursor = 0;
            }
            return order.charAt(cursor++);
        }
    }
}
