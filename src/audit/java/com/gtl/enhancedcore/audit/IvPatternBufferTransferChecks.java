package com.gtl.enhancedcore.audit;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtl.enhancedcore.common.patterncut.PatternCutPaste;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferMethods;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferTransfer;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.common.recipe.iv.IvSlotAccess;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import java.util.Map;
import java.util.UUID;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;

/** Runs against an empty, real formed IV assembly. Only the opt-in audit helper contains this class. */
public final class IvPatternBufferTransferChecks {
    private static int checks;
    private IvPatternBufferTransferChecks() {}

    // The real cutter now sends a server-owned record view; PatternCutClientChecks covers the
    // player/network route. This fixture checks the IV mixin on the native replacement methods.
    public static int run(Object controller, Object part) throws Exception {
        int start = checks;
        var machine = (WorkableElectricMultiblockMachine) controller;
        var buffer = (MEPatternBufferPartMachine) part;
        var state = IvBuffers.state(buffer);
        check(machine.isFormed() && IvBuffers.bind((MESuperPatternBufferPartMachine) buffer, machine), "Probe requires an exclusive formed IV assembly");
        check(IvBufferTransfer.allowPaste(buffer, new CompoundTag()), "Probe requires drained storage");
        for (int i = 0; i < buffer.getPatternInventory().getSlots(); i++)
            check(buffer.getPatternInventory().getStackInSlot(i).isEmpty(), "Probe cannot alter existing patterns");
        CompoundTag originalState = state.save();
        String originalName = buffer.getCustomName();
        String originalMessage = state.message;
        var key = AEItemKey.of(new ItemStack(Items.APPLE));
        ItemStack pattern = PatternDetailsHelper.encodeProcessingPattern(new GenericStack[]{new GenericStack(key, 1)},
                new GenericStack[]{new GenericStack(AEItemKey.of(new ItemStack(Items.GOLD_INGOT)), 1)});
        PatternQuickUploadMetadata.writeRecipeTypeId(pattern, machine.getRecipeTypes()[0].registryName);
        try {
            buffer.getPatternInventory().setStackInSlot(0, pattern.copy());
            ((IvBufferMethods) buffer).iv$patternChanged(0);
            UUID identity = state.identity;
            String owner = state.owner;
            state.accepting = false;
            GTRecipe recipe = GTRecipeBuilder.of(new ResourceLocation("gtl_enhancedcore", "transfer_guard"), machine.getRecipeTypes()[0])
                    .inputItems(new ItemStack(Items.APPLE)).outputItems(new ItemStack(Items.GOLD_INGOT)).duration(400).EUt(32).buildRawRecipe();
            IvJob job = new IvJob(0, recipe, pattern.save(new CompoundTag()), Map.of(key, 5L), Map.of(), 5L);
            state.jobs.add(job);
            CompoundTag ledger = state.save();
            check(!buffer.cutToTag(new CompoundTag()).contains("cut") && ledger.equals(state.save()),
                    "Busy cut moved or changed the ledger");
            check("gtl_enhancedcore.diagnostic.iv_cut".equals(state.message), "Missing busy-cut reason");
            check(ItemStack.isSameItemSameTags(pattern, buffer.getPatternInventory().getStackInSlot(0)), "Rejected cut cleared the pattern");
            check(!buffer.pasteFromTag(new CompoundTag()), "Busy target accepted paste");
            check(ledger.equals(state.save()), "Rejected paste changed the ledger");
            state.jobs.clear();

            CompoundTag healthy = state.save();
            // An absent ledger and an explicit empty tag both mean a new buffer, not corruption.
            var explicitEmpty = new CompoundTag();
            explicitEmpty.put(IvBuffers.SAVE_KEY, new CompoundTag());
            for (var outer : java.util.List.of(new CompoundTag(), explicitEmpty)) {
                state.load(outer.getCompound(IvBuffers.SAVE_KEY));
                check(state.healthy() && state.accepting && state.owner.isEmpty() && state.jobs.isEmpty(),
                        "Uninitialized ledger must start clean");
            }
            var unsupported = healthy.copy();
            unsupported.putInt("version", Integer.MAX_VALUE);
            var incomplete = healthy.copy();
            incomplete.remove("identity");
            for (var malformed : java.util.List.of(unsupported, incomplete)) {
                state.load(healthy);
                check(state.healthy() && healthy.equals(state.save()), "Healthy non-empty ledger failed round-trip");
                state.load(malformed);
                check(!state.healthy() && malformed.equals(state.save()), "Malformed ledger must be quarantined unchanged");
                check(!buffer.cutToTag(new CompoundTag()).contains("cut") && !buffer.pasteFromTag(new CompoundTag()),
                        "Quarantined ledger moved");
                check(!state.healthy() && malformed.equals(state.save()), "Transfer guard cleared or altered quarantine");
            }
            state.load(healthy);
            check(state.healthy() && healthy.equals(state.save()), "Healthy ledger not recovered");
            Object slot = ((Object[]) buffer.getInternalInventory())[0];
            // ADD exposes a projected inventory. For this synthetic legacy-stock fixture
            // only, seed the actual inherited legacy map read by IvSlotAccess.iv$hasStock().
            var legacyField = slot.getClass().getSuperclass().getSuperclass().getDeclaredField("itemInventory");
            legacyField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var slotItems = (Object2LongMap<AEItemKey>) legacyField.get(slot);
            slotItems.put(key, 7L);
            check(!buffer.cutToTag(new CompoundTag()).contains("cut") && !buffer.pasteFromTag(new CompoundTag()), "Legacy input was exposed by transfer");
            check(slotItems.getLong(key) == 7, "Rejected transfer consumed legacy input");
            slotItems.clear();
            // H regression: ADD keeps real Int128 inputs outside both legacy maps.
            // This test inserts into an empty synthetic slot only. Retrieve through ADD's public
            // material handler, never by clearing/replacing the inventory or wideInputs() map.
            var wide = (com.gtladd.gtladditions.api.machine.IWidePatternSlot) slot;
            check(wide.wideInputs().isEmpty(), "Wide probe requires a fresh input slot");
            var baseSlot = slot.getClass().getSuperclass();
            var addItem = baseSlot.getMethod("add", appeng.api.stacks.AEKey.class, long.class);
            var takeItem = baseSlot.getMethod("handleItemInternal", Object2LongMap.class, int.class, boolean.class);
            addItem.invoke(slot, key, 7L);
            check(wide.wideInputs().size() == 1 && wide.wideInputs().containsKey(key)
                    && wide.wideInputs().get(key).longValueExact() == 7L, "Seven real ADD inputs");
            CompoundTag beforeWide = state.save();
            check(((IvSlotAccess) slot).iv$hasStock(), "Wide inputs must count as stock");
            check(!IvBufferTransfer.allowCut(buffer), "Wide stock bypassed cut guard");
            check(!IvBufferTransfer.allowPaste(buffer, new CompoundTag()), "Wide stock bypassed paste guard");
            check(!buffer.cutToTag(new CompoundTag()).contains("cut"), "Native cut exported a busy ADD slot");
            check(!buffer.pasteFromTag(new CompoundTag()), "Native paste replaced a busy ADD slot");
            check(wide.wideInputs().size() == 1 && wide.wideInputs().containsKey(key)
                    && wide.wideInputs().get(key).longValueExact() == 7L && beforeWide.equals(state.save())
                    && ItemStack.isSameItemSameTags(pattern, buffer.getPatternInventory().getStackInSlot(0)),
                    "Rejected transfer changed ADD inputs, pattern or ledger");
            var ingredients = new it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap<net.minecraft.world.item.crafting.Ingredient>();
            ingredients.put(net.minecraft.world.item.crafting.Ingredient.of(Items.APPLE), 7L);
            check((boolean) takeItem.invoke(slot, ingredients, -1, false) && wide.wideInputs().isEmpty(),
                    "Normal ADD ingredient withdrawal must use the seven apples");
            check(!((IvSlotAccess) slot).iv$hasStock() && IvBufferTransfer.allowCut(buffer)
                    && IvBufferTransfer.allowPaste(buffer, new CompoundTag()), "Drained ADD slot still blocks configuration");
            buffer.getBuffer().put(key, 11L);
            check(!buffer.cutToTag(new CompoundTag()).contains("cut") && !buffer.pasteFromTag(new CompoundTag()), "Legacy output was exposed by transfer");
            check(buffer.getBuffer().getLong(key) == 11, "Rejected transfer consumed legacy output");
            buffer.getBuffer().clear();

            buffer.getSharedCatalystInventory().setStackInSlot(0, new ItemStack(Items.DIAMOND, 7));
            buffer.getSharedCatalystTank().setFluidInTank(0, FluidStack.create(Fluids.WATER, 37));
            buffer.getSharedCircuitInventory().setStackInSlot(0, new ItemStack(Items.REDSTONE));
            check(!buffer.pasteFromTag(new CompoundTag()), "Paste overwrote shared physical stock");
            check(buffer.getSharedCatalystInventory().getStackInSlot(0).getCount() == 7
                    && buffer.getSharedCatalystTank().getFluidInTank(0).getAmount() == 37,
                    "Rejected paste changed shared stock");
            var payload = buffer.cutToTag(new CompoundTag()).getCompound("cut");
            check(!payload.isEmpty(), "Idle formed source could not cut");
            check(!payload.contains(IvBuffers.SAVE_KEY), "Tool copied the isolated ledger");
            check(buffer.getPatternInventory().getStackInSlot(0).isEmpty()
                    && buffer.getSharedCatalystInventory().getStackInSlot(0).isEmpty()
                    && buffer.getSharedCatalystTank().getFluidInTank(0).isEmpty()
                    && buffer.getSharedCircuitInventory().getStackInSlot(0).isEmpty(), "Cut did not remove exactly the transferred contents");
            check(buffer.getAvailablePatterns().isEmpty(), "Cut kept publishing the old route");
            check(identity.equals(state.identity) && owner.equals(state.owner) && !state.accepting, "Cut changed source identity/owner/admission state");

            CompoundTag proxyPayload = payload.copy();
            proxyPayload.putLongArray("proxies", new long[]{buffer.getPos().asLong()});
            check(!buffer.pasteFromTag(proxyPayload), "IV target accepted a proxy binding");
            CompoundTag ledgerPayload = payload.copy();
            ledgerPayload.put(IvBuffers.SAVE_KEY, healthy);
            check(!buffer.pasteFromTag(ledgerPayload), "IV target accepted a ledger payload");
            CompoundTag held = payload.copy();
            buffer.getSharedCatalystInventory().setStackInSlot(0, new ItemStack(Items.EMERALD, 3));
            check(!buffer.pasteFromTag(payload), "Native replacement must not overwrite existing stock");
            check("gtl_enhancedcore.diagnostic.iv_paste".equals(state.message), "Missing blocked-paste reason");
            check(PatternCutPaste.prepare(buffer, payload).ready(), "Additive paste cannot merge compatible stock");
            check(held.equals(payload), "Rejected replacement or uncommitted plan changed the payload");
            var untouched = buffer.getSharedCatalystInventory().getStackInSlot(0);
            check(untouched.is(Items.EMERALD) && untouched.getCount() == 3, "Simulation changed target stock");
            buffer.getSharedCatalystInventory().setStackInSlot(0, ItemStack.EMPTY);
            check(buffer.pasteFromTag(payload), "Idle native target did not accept the transfer");
            check(machine.isFormed(), "Configuration transfer broke formation");
            check(ItemStack.isSameItemSameTags(pattern, buffer.getPatternInventory().getStackInSlot(0)), "Paste lost pattern metadata");
            check(buffer.getSharedCatalystInventory().getStackInSlot(0).getCount() == 7
                    && buffer.getSharedCatalystTank().getFluidInTank(0).getAmount() == 37
                    && buffer.getSharedCircuitInventory().getStackInSlot(0).is(Items.REDSTONE), "Paste did not conserve shared catalysts/circuit");
            check(identity.equals(state.identity) && owner.equals(state.owner) && !state.accepting && state.jobs.isEmpty(),
                    "Paste imported controller ownership, identity, admission or orders");
            return checks - start;
        } finally {
            state.jobs.clear();
            for (int i = 0; i < buffer.getPatternInventory().getSlots(); i++) buffer.getPatternInventory().setStackInSlot(i, ItemStack.EMPTY);
            for (Object slot : buffer.getInternalInventory()) ((IvSlotAccess) slot).iv$discardStock();
            buffer.getBuffer().clear();
            for (int i = 0; i < buffer.getSharedCatalystInventory().getSlots(); i++) buffer.getSharedCatalystInventory().setStackInSlot(i, ItemStack.EMPTY);
            for (int i = 0; i < buffer.getSharedCatalystTank().getTanks(); i++) buffer.getSharedCatalystTank().setFluidInTank(i, FluidStack.empty());
            for (int i = 0; i < buffer.getSharedCircuitInventory().getSlots(); i++) buffer.getSharedCircuitInventory().setStackInSlot(i, ItemStack.EMPTY);
            state.load(originalState);
            state.message = originalMessage;
            buffer.setCustomName(originalName);
            ((IvBufferMethods) buffer).iv$refreshPatterns();
            buffer.markDirty();
        }
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
