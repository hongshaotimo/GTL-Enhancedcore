package com.gtl.enhancedcore.common.builder;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

import static com.gtl.enhancedcore.common.builder.BuilderMotion.Form;

final class BuilderForms extends SavedData {
    private static final Form[] FORMS = Form.values();
    private static final int ALL = (1 << FORMS.length) - 1;
    private int used;
    private int last = -1;

    static Form choose(ServerLevel level, MultiblockControllerMachine controller, Map<Item, Integer> materials, int override) {
        var history = level.getServer().overworld().getDataStorage().computeIfAbsent(BuilderForms::read, BuilderForms::new,
                GTLEnhancedcore.MOD_ID + "_builder_forms");
        int selected = override - 1;
        int unused = ALL & ~history.used;
        if (unused == 0) { history.used = 0; unused = ALL & ~(1 << history.last); }
        if (selected < 0) {
            int[] score = new int[FORMS.length];
            var controllerId = controller.getDefinition().getId();
            score[style(controllerId.getPath(), controllerId.hashCode())] += 60;
            long total = materials.values().stream().mapToLong(Integer::longValue).sum();
            materials.forEach((item, count) -> {
                var id = ForgeRegistries.ITEMS.getKey(item);
                score[style(id.getPath(), id.hashCode())] += Math.round(110f * count / total);
            });
            // Break equal scores by controller identity rather than always preferring old ordinals.
            int first = Math.floorMod(controllerId.hashCode(), FORMS.length);
            for (int j = 0; j < FORMS.length; j++) {
                int i = (first + j) % FORMS.length;
                if ((unused & (1 << i)) != 0 && (selected < 0 || score[i] > score[selected])) selected = i;
            }
        }
        history.used |= 1 << selected;
        history.last = selected;
        history.setDirty();
        return FORMS[selected];
    }

    private static int style(String name, int salt) {
        if (name.matches(".*(solar|eclipse|corona|photon|black_hole).*")) return Form.ECLIPSE.ordinal();
        if (name.matches(".*(orbit|astral|planet|stellar|satellite).*")) return Form.ASTROLABE.ordinal();
        if (name.matches(".*(bio|plant|flower|botan|organic|greenhouse).*")) return Form.LOTUS.ordinal();
        if (name.matches(".*(matrix|wafer|processor|optical|lens).*")) return Form.MANDALA.ordinal();
        if (name.matches(".*(cable|wire|fiber|thread|polymer).*")) return Form.KNOT.ordinal();
        if (name.matches(".*(thaum|alchemy|hexagram|sigil|enchant).*")) return Form.HEXAGRAM.ordinal();
        if (name.matches(".*(dimension|teleport|portal|quantum|space).*")) return Form.GATE.ordinal();
        if (name.matches(".*(fusion|coil|furnace|energy|thermal|blast).*")) return Form.TOWER.ordinal();
        if (name.matches(".*(star|cloud|dust|glass|cosmic).*")) return Form.CLOUD.ordinal();
        if (name.matches(".*(gear|steel|mechanic|assembler|motor|factory).*")) return Form.ALTAR.ordinal();
        if (name.matches(".*(circuit|crystal|frame|lattice|grid|comput).*")) return Form.LATTICE.ordinal();
        if (name.matches(".*(magic|rune|arcane|obsidian|amethyst).*")) return Form.RUNE.ordinal();
        return Math.floorMod(salt, FORMS.length);
    }

    static BuilderForms read(CompoundTag tag) {
        var forms = new BuilderForms();
        forms.used = tag.getInt("Used");
        forms.last = tag.getInt("Last");
        return forms;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putInt("Used", used);
        tag.putInt("Last", last);
        return tag;
    }
}
