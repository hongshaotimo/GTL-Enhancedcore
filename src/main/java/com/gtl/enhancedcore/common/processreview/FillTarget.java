package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.FillData.Reason;

import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.*;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** A real, directly attached inventory. Active mirrors and multi-controller parts cannot own a plan. */
final class FillTarget {
    final ReviewScanner scan;
    final WorkableMultiblockMachine host;
    final ReviewAccess.Source source;
    final MEPatternBufferPartMachine buffer;
    final boolean isolated;
    private final boolean keepByproducts;
    private final Map<ReviewAccess.Source, AEItemKey[]> snapshots = new LinkedHashMap<>();
    final Map<GTRecipe, ReviewScanner.Entry> deployed = new IdentityHashMap<>();
    final Set<FillRecipe.Published> visible = new HashSet<>();
    final List<Seat> free = new ArrayList<>();
    record Seat(int slot, PatternRead supplies) {}

    static boolean attached(ReviewScanner scan, WorkableMultiblockMachine host, ReviewAccess.Source source) {
        if (!(source.owner() instanceof MEPatternBufferPartMachine buffer) || source.level() != host.getLevel()
                || !source.readable(scan.player, scan.hand, scan.grid) || buffer.getMainNode().getNode() != source.node()
                || buffer.getTerminalPatternInventory() != source.inventory()) return false;
        return dedicated(host, buffer);
    }

    static boolean dedicated(WorkableMultiblockMachine host, MEPatternBufferPartMachine buffer) {
        if (!host.isFormed() || host.getLevel()!=buffer.getLevel() || !buffer.getBoundProxyPositions().isEmpty()
                || !host.getParts().contains(buffer)) return false;
        var positions = ((MultiblockPartControllerPositionsAccessor) buffer).enhancedcore$getControllerPositions();
        return positions.size() == 1 && positions.contains(host.getPos());
    }

    FillTarget(ReviewScanner scan, WorkableMultiblockMachine host, List<ReviewAccess.Source> destinations, int choice) {
        this.scan = scan;
        this.host = host;
        this.source = destinations.get(choice);
        buffer = (MEPatternBufferPartMachine) source.owner();
        isolated = IvBuffers.isolated(buffer);
        keepByproducts = ((PatternCutBufferAccess)buffer).enhancedcore$keepByProduct();
        for (var dest : destinations) snapshots.put(dest, new AEItemKey[dest.inventory().size()]);
    }

    Reason available() {
        if (!scan.canService(host) || !attached(scan, host, source) || isolated != IvBuffers.isolated(buffer)
                || keepByproducts != ((PatternCutBufferAccess)buffer).enhancedcore$keepByProduct()) return Reason.CHANGED;
        if (BufferSorting.blocked(buffer) || com.gtl.enhancedcore.common.item.PatternGeneratorTransfer.writing(
                source.level().getBlockEntity(source.pos()))) return Reason.BUSY;
        if (buffer instanceof IvBufferAccess bridge && bridge.iv$isFoaEnabled()) return Reason.MODE;
        var state = IvBuffers.state(buffer);
        if (isolated && (state == null || !state.healthy() || !state.accepting || !state.dedicated()
                || !state.owner.equals(IvBuffers.ownerKey(host)) || IvBuffers.controller(buffer) != host)) return Reason.BUSY;
        if (buffer.isBusy() || !buffer.getBuffer().isEmpty() || !IvBuffers.jobs(buffer).isEmpty()
                || buffer instanceof MESuperPatternBufferPartMachine wide && !wide.widePending().isEmpty()) return Reason.BUSY;
        for (int i=1; i<buffer.getSharedCircuitInventory().getSlots(); i++)
            if (!buffer.getSharedCircuitInventory().getStackInSlot(i).isEmpty()) return Reason.CIRCUIT;
        for (Object slot : buffer.getInternalInventory()) if (((IvSlotAccess) slot).iv$hasStock()) return Reason.BUSY;
        return Reason.OK;
    }

    /** Record exactly the pattern slots in this scan, including empty ones and other attached buffers. */
    boolean snapshot() {
        for (var entry : scan.entries) {
            var keys = snapshots.get(entry.source());
            if (keys == null) continue;
            keys[entry.slot()] = entry.pattern();
            var finding = entry.finding();
            if (finding.current() != null && finding.state() == ReviewData.State.MATCH) {
                if (entry.source() == source) deployed.put(finding.current(), entry);
                else deployed.putIfAbsent(finding.current(), entry);
            }
        }
        if (!unchanged()) return false;
        for (var pattern : buffer.getAvailablePatterns()) {
            var value = FillRecipe.Published.read(pattern);
            if (value != null) visible.add(value);
        }
        int slots = source.inventory().size();
        Object[] internal = buffer.getInternalInventory();
        if (slots > internal.length || slots > buffer.getPatternInventory().getSlots()) return false;
        var shared = new PatternRead();
        shared.readShared(buffer);
        record Config(Map<AEKey, Long> local, Set<AEKey> virtual) {}
        var configurations = new HashMap<Config, PatternRead>();
        for (int i=0; i<slots; i++) if (snapshots.get(source)[i] == null) {
            var read = PatternRead.slotSupplies(buffer, i);
            var same = configurations.putIfAbsent(new Config(read.local, read.virtualInSlot), read);
            if (same == null) read.shared.putAll(shared.shared);
            free.add(new Seat(i, same == null ? read : same));
        }
        return true;
    }

    boolean unchanged() {
        for (var saved : snapshots.entrySet()) {
            var dest = saved.getKey();
            var keys = saved.getValue();
            if (!attached(scan, host, dest) || keys.length != dest.inventory().size()) return false;
            for (int i=0; i<keys.length; i++) {
                ItemStack actual = dest.inventory().getStackInSlot(i);
                if (keys[i] == null ? !actual.isEmpty() : !keys[i].matches(actual) || actual.getCount() != 1) return false;
            }
        }
        return true;
    }

    /** Called for every selected slot before the first write and again immediately before its own write. */
    Reason validate(FillRecipe recipe, Seat seat, ItemStack pattern) {
        int slot = seat.slot();
        Object[] internal = buffer.getInternalInventory();
        if (!source.inventory().getStackInSlot(slot).isEmpty() || !buffer.getPatternInventory().getStackInSlot(slot).isEmpty()
                || ((IvSlotAccess)internal[slot]).iv$hasStock()) return Reason.CHANGED;
        var now = PatternRead.supplies(buffer, slot);
        if (!now.local.equals(seat.supplies.local) || !now.shared.equals(seat.supplies.shared)
                || !now.virtualInSlot.equals(seat.supplies.virtualInSlot)) return Reason.CHANGED;
        Reason check = recipe.eligible(scan.player, host, buffer);
        if (check != Reason.OK) return check;
        var ready = recipe.check(now, isolated);
        if (ready.reason() != Reason.OK) return ready.reason();
        if (pattern.isEmpty() || !source.inventory().isItemValid(slot, pattern)
                || !source.inventory().insertItem(slot, pattern.copy(), true).isEmpty()) return Reason.REJECTED;
        return Reason.OK;
    }

    /** Insertion uses the terminal's native setItemDirect callback, including circuit/cache updates. */
    boolean insert(Seat seat, ItemStack pattern) {
        int slot = seat.slot();
        var inv = source.inventory();
        if (!inv.getStackInSlot(slot).isEmpty()) return false;
        AEItemKey expected = AEItemKey.of(pattern.copy());
        if (!inv.insertItem(slot, pattern.copy(), false).isEmpty()) return false;
        var actual = inv.getStackInSlot(slot);
        if (actual.getCount() != 1 || !expected.matches(actual)) return false;
        snapshots.get(source)[slot] = expected;
        buffer.markDirty();
        GridGeneration.changed(scan.grid);
        ICraftingProvider.requestUpdate(buffer.getMainNode());
        return true;
    }

    boolean published(FillRecipe recipe, int slot) {
        if (recipe.program != null && !recipe.program.equals(AEItemKey.of(buffer.getCircuitForRecipe(slot)))) return false;
        for (var pattern : buffer.getAvailablePatterns()) {
            if (isolated) {
                var tag = pattern.getDefinition().getTag();
                if (tag == null || !tag.contains(IvBuffers.ROUTE_KEY)
                        || tag.getCompound(IvBuffers.ROUTE_KEY).getInt("slot") != slot) continue;
            }
            if (recipe.published.equals(FillRecipe.Published.read(pattern))) return true;
        }
        return false;
    }
}
