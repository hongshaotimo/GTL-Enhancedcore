package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import com.gtl.enhancedcore.common.throne.ThroneRitual;
import com.gtl.enhancedcore.common.throne.ThroneRitual.Issue;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ForgeOfTheAntichrist;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

final class ThroneAltar {
    private static final ResourceLocation CHEST = new ResourceLocation(ThronePlan.REWARD);
    private static final ThronePlan.Offset OUTPUT = new ThronePlan.Offset(0, 5, -25);
    private ThroneAltar() {}
    private static Vec3 vec(BlockPos axis) { return Vec3.atLowerCornerOf(axis); }
    static boolean available(ServerLevel level, Placement p) {
        var item = ForgeRegistries.ITEMS.getValue(CHEST);
        if (item == null || item == Items.AIR || p.y().getY() != 1) return false;
        var a = ThroneHooks.at(p, ThronePlan.altar(0));
        var b = ThroneHooks.at(p, ThronePlan.altar(3));
        return level.hasChunksAt(Math.min(a.getX(), b.getX()) - 1, a.getY()-1, Math.min(a.getZ(), b.getZ()) - 1,
                Math.max(a.getX(), b.getX()) + 1, b.getY()+2, Math.max(a.getZ(), b.getZ()) + 1);
    }
    private static int site(Placement p, ItemEntity drop) {
        Vec3 v = drop.position().subtract(p.center());
        return ThronePlan.offerSite(-v.dot(vec(p.x())), v.dot(vec(p.y())), -v.dot(vec(p.z())));
    }
    private static String key(ItemStack stack) {
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "" : id.toString();
    }
    static void collect(ServerLevel level, ForgeOfTheAntichrist host, Placement p, ThroneRitual r) {
        for (int j=0; j<4; j++) {
            if (r.used(j)) continue;
            int slot = j;
            Vec3 c = Vec3.atCenterOf(ThroneHooks.at(p, ThronePlan.altar(j)));
            var box = new AABB(c.add(-1.5, -.501, -1.5), c.add(1.5, 1.35, 1.5));
            for (var drop : level.getEntitiesOfClass(ItemEntity.class, box)) {
                if (!drop.isAlive() || site(p,drop) != slot) continue;
                String item = key(drop.getItem());
                if (r.offer(slot, item, true, () -> {
                    var stack = drop.getItem();
                    if (!drop.isAlive() || drop.level() != level || stack.isEmpty() || site(p,drop) != slot ||
                        !item.equals(key(stack)) || !ThroneHooks.alive(host) || !host.canStarRitualStart()) return false;
                    if (stack.getCount() == 1) drop.discard();
                    else {
                        ItemStack rest = stack.copy();
                        rest.shrink(1);
                        drop.setItem(rest);
                    }
                    return true;
                })) {
                    host.markDirty();
                    break;
                }
            }
        }
    }
    static Issue issue(ServerLevel level, ForgeOfTheAntichrist host, Placement p, UUID id) {
        if (!ThroneHooks.alive(host) || !host.canStarRitualStart() || !available(level, p)) return Issue.RETRY;
        var item = ForgeRegistries.ITEMS.getValue(CHEST);
        if (item == null || item == Items.AIR) return Issue.RETRY;
        var existing = level.getEntity(id);
        if (existing != null) {
            if (!(existing instanceof ItemEntity drop) || !drop.isAlive() || !drop.getItem().is(item))
                return Issue.RETRY;
            ThroneReward.mark(drop);
            return Issue.EXISTING;
        }
        var xyz = Vec3.atCenterOf(ThroneHooks.at(p, OUTPUT)).add(0, .1, 0);
        var chest = new ItemEntity(level, xyz.x, xyz.y, xyz.z, new ItemStack(item), 0, 0, 0);
        chest.setUUID(id);
        chest.setDefaultPickUpDelay();
        if (!level.noCollision(chest, chest.getBoundingBox())) return Issue.RETRY;
        ThroneReward.mark(chest);
        return level.addFreshEntity(chest) ? Issue.CREATED : Issue.RETRY;
    }
    static void award(ServerLevel level, Placement p, int milestones) {
        if (milestones == 0) return;
        Vec3 center = Vec3.atCenterOf(ThroneHooks.at(p, OUTPUT));
        for (var player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            boolean platform = player.position().distanceToSqr(center) <= 24*24;
            if (!platform && player.position().distanceToSqr(p.center()) > 20*20) continue;
            for (int j=0; j<4; j++) {
                if ((milestones & 1 << j) == 0 || (j == 3 && !platform)) continue;
                var key = GTLEnhancedcore.id("forge/" + ThronePlan.EVENTS.get(j));
                var advancement = level.getServer().getAdvancements().getAdvancement(key);
                if (advancement != null && !player.getAdvancements().getOrStartProgress(advancement).isDone())
                    player.getAdvancements().award(advancement, "event");
            }
        }
    }
}
