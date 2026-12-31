package com.gtl.enhancedcore.common.processreview;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEItemKey;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.me.service.CraftingService;
import com.google.common.hash.Hashing;
import com.gtl.enhancedcore.mixin.processreview.BufferRouteAccess;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** A locator, never a second copy of an encoded item. A different pattern in the same slot must not inherit a rule. */
record RouteSite(Address address, String fingerprint) {
    record Address(String dimension, BlockPos pos, int side, int slot) {
        static Address of(ReviewScanner.Entry entry) {
            var s = entry.source();
            return new Address(s.level().dimension().location().toString(),s.pos(),s.side(),entry.slot());
        }
    }

    record Live(ServerLevel level, PatternContainer container, ICraftingProvider provider, IGrid grid,
                IPatternDetails pattern, AEItemKey original) {}

    static RouteSite of(ReviewScanner.Entry entry) {
        return new RouteSite(Address.of(entry),digest(entry.source().owner(),entry.pattern().toStack()));
    }

    static String digest(PatternContainer owner, ItemStack stack) {
        String value = owner.getClass().getName() + "|" + stack.save(new CompoundTag());
        return Hashing.sha256().hashString(value, StandardCharsets.UTF_8).toString();
    }

    boolean matches(ReviewScanner.Entry entry) {
        return address.equals(Address.of(entry)) && fingerprint.equals(digest(entry.source().owner(),entry.pattern().toStack()));
    }

    /** World maintenance never generates chunks or holds tickets. */
    Live resolve(MinecraftServer server, Live prior) {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION,new ResourceLocation(address.dimension)));
        var pos = address.pos;
        if (level == null || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        Object owner = ReviewAccess.machine(level,pos);
        if (owner == null) {
            var block = level.getBlockEntity(pos);
            owner = address.side < 0 ? block : block instanceof IPartHost parts ? parts.getPart(Direction.from3DDataValue(address.side)) : null;
        }
        if (!(owner instanceof PatternContainer container) || !container.isVisibleInTerminal()) return null;
        var inventory = container.getTerminalPatternInventory();
        if (address.slot < 0 || address.slot >= inventory.size()) return null;
        ItemStack stack = inventory.getStackInSlot(address.slot);
        if (stack.isEmpty() || stack.getCount()!=1) return null;
        boolean unchanged = prior != null && prior.container==container && prior.original.matches(stack);
        if (!unchanged && !fingerprint.equals(digest(container,stack))) return null;
        ICraftingProvider provider;
        IPatternDetails pattern;
        IGrid grid;
        if (container instanceof MEPatternBufferPartMachine buffer) {
            var node = buffer.getMainNode().getNode();
            if (node == null || !node.isActive() || node.getOwner()!=owner || !buffer.getBoundProxyPositions().isEmpty()) return null;
            grid = node.getGrid();
            provider = node.getService(ICraftingProvider.class);
            pattern = ((BufferRouteAccess)buffer).enhancedcore$patternsBySlot().get(address.slot);
        } else if (container instanceof PatternProviderLogicHost host) {
            provider = host.getLogic();
            grid = host.getGrid();
            pattern = unchanged ? prior.pattern : PatternDetailsHelper.decodePattern(stack.copy(),level);
            if (pattern == null || !provider.getAvailablePatterns().contains(pattern)) return null;
        } else return null;
        if (grid == null || provider == null || pattern == null) return null;
        return new Live(level,container,provider,grid,pattern,unchanged ? prior.original : AEItemKey.of(stack.copy()));
    }

    /** Equal patterns share one AE planning entry. Never hide another provider that was absent from the preview. */
    static boolean allProviders(CraftingService service, IPatternDetails pattern, Collection<Live> sites) {
        var remaining = Collections.newSetFromMap(new IdentityHashMap<ICraftingProvider,Boolean>());
        for (var site:sites) {
            if (!pattern.equals(site.pattern)) return false;
            remaining.add(site.provider);
        }
        boolean known = true;
        // AE iterates a rotating list. Finish the iteration even on a mismatch to preserve round-robin order.
        for (var provider:service.getProviders(pattern)) if (!remaining.remove(provider)
                && sites.stream().noneMatch(s -> s.provider==provider)) known=false;
        return known && remaining.isEmpty();
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("dim",address.dimension); tag.putLong("pos",address.pos.asLong());
        tag.putInt("side",address.side); tag.putInt("slot",address.slot); tag.putString("pattern",fingerprint);
        return tag;
    }

    static RouteSite load(CompoundTag tag) {
        String dim=tag.getString("dim"), hash=tag.getString("pattern");
        int side=tag.getInt("side"), slot=tag.getInt("slot");
        if (ResourceLocation.tryParse(dim)==null || !tag.contains("pos") || !tag.contains("slot")
                || slot<0 || side < -1 || side>5 || hash.length()!=64) throw new IllegalArgumentException("Invalid route site");
        return new RouteSite(new Address(dim,BlockPos.of(tag.getLong("pos")),side,slot),hash);
    }
}
