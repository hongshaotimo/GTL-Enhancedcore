package com.gtl.enhancedcore.mixin.ftbquests;

import com.gtl.enhancedcore.integration.ftbquests.QuestRelay;
import dev.ftb.mods.ftblibrary.snbt.SNBTCompoundTag;
import dev.ftb.mods.ftbquests.quest.TeamData;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TeamData.class, remap = false)
public abstract class RelayHistoryMixin implements QuestRelay.History {
    @Unique private final Map<Long, CompoundTag> enhanced$seenTasks = new LinkedHashMap<>();

    @Override public Map<Long, CompoundTag> enhanced$pending() { return enhanced$seenTasks; }

    @Inject(method = "serializeNBT", at = @At("RETURN"), require = 1)
    private void enhanced$saveTasks(CallbackInfoReturnable<SNBTCompoundTag> cir) {
        if (enhanced$seenTasks.isEmpty()) return;
        var list = new ListTag();
        enhanced$seenTasks.forEach((id, entry) -> {
            var copy = entry.copy();
            copy.putLong("Task", id);
            copy.putBoolean("Actual", true);
            list.add(copy);
        });
        cir.getReturnValue().put("gtle_relay_pending", list);
    }

    @Inject(method = "deserializeNBT", at = @At("TAIL"), require = 1)
    private void enhanced$loadTasks(SNBTCompoundTag data, CallbackInfo ci) {
        enhanced$seenTasks.clear();
        var list = data.getList("gtle_relay_pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            // Older entries could originate from an unfulfilled plan, even one cancelled immediately.
            if (entry.getBoolean("Actual")) enhanced$seenTasks.put(entry.getLong("Task"), entry);
        }
    }
}
