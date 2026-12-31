package com.gtl.enhancedcore.audit;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferTransfer;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.common.recipe.iv.IvSlotAccess;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import io.netty.buffer.Unpooled;
import java.math.BigInteger;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.common.data.GTLItems;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** For the two fresh, unpowered fixtures in DualCoreChecks. Never used in the player instance. */
final class DualCoreRefundChecks {
    private DualCoreRefundChecks() {}

    static ClickData serverClick() {
        var bytes = new FriendlyByteBuf(Unpooled.buffer(3));
        ClickData click;
        try {
            bytes.writeVarInt(0).writeBoolean(false).writeBoolean(false);
            click = ClickData.readFromBuf(bytes);
        } finally {
            bytes.release();
        }
        require(!click.isRemote, "expected server click");
        return click;
    }

    static void check(MEPatternBufferPartMachine normal, MESuperPatternBufferPartMachine wide,
                      ServerPlayer player) throws Exception {
        var click = serverClick();
        offlineRefund(normal, click);
        offlineRefund(wide, click);
        isolatedOrder(wide, player, click);
    }

    private static void offlineRefund(MEPatternBufferPartMachine buffer, ClickData click) throws Exception {
        var patterns = buffer.getTerminalPatternInventory();
        Object[] slots = buffer.getInternalInventory();
        var slot = (IvSlotAccess) slots[0];
        require(!buffer.getMainNode().isActive() && !PatternBufferAccess.hasPendingOutputs(buffer)
                && !slot.iv$hasStock() && patterns.getStackInSlot(0).isEmpty(), "expected empty offline fixture");
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var add = slot.getClass().getMethod("add", AEKey.class, long.class);
        add.setAccessible(true);
        var pattern = PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(iron, 1L)},
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.IRON_NUGGET), 9L)});
        try {
            patterns.setItemDirect(0, pattern);
            add.invoke(slot, iron, 17L);
            refund(buffer, click);
            require(!slot.iv$hasStock() && PatternBufferAccess.hasPendingOutputs(buffer), "refund left no queue");
            add.invoke(slot, iron, 6L);
            if (buffer instanceof MESuperPatternBufferPartMachine wide) {
                wide.wideSlot(0).wideInputs().get(iron).add(Int128.fromBigInteger(BigInteger.ONE.shiftLeft(80)));
            }
            patterns.setItemDirect(0, ItemStack.EMPTY);
            require(!slot.iv$hasStock(), "removing pattern kept refunded input");
            var saved = new CompoundTag();
            buffer.saveCustomPersistedData(saved, false);
            var list = saved.getList("buffer", Tag.TAG_COMPOUND);
            require(list.size() == 1 && iron.equals(AEKey.fromTagGeneric(list.getCompound(0))), "wrong refund key");
            if (buffer instanceof MESuperPatternBufferPartMachine wide) {
                var expected = BigInteger.ONE.shiftLeft(80).add(BigInteger.valueOf(23));
                var quantity = list.getCompound(0).getLongArray("quantity");
                require(quantity.length == 2 && new Int128(quantity[0], quantity[1]).toBigInteger().equals(expected)
                        && wide.widePending().get(iron).toBigInteger().equals(expected), "wide refund total");
                var state = IvBuffers.state(wide);
                require(state != null && !state.dedicated(), "unexpected owner");
                String message = state.message;
                try {
                    state.owner = "refund-check";
                    require("gtl_enhancedcore.diagnostic.iv_pack.outputs".equals(IvBufferTransfer.cutBlocker(wide))
                            && !IvBufferTransfer.allowCut(wide), "wide output escaped cut protection");
                    require(!IvBufferTransfer.allowPaste(wide, new CompoundTag()), "paste over pending output");
                } finally {
                    state.owner = "";
                    state.message = message;
                }
            } else {
                require(buffer.getBuffer().getLong(iron) == 23L && list.getCompound(0).getLong("real") == 23L,
                        "ordinary refund total");
            }
        } finally {
            if (!patterns.getStackInSlot(0).isEmpty()) patterns.setItemDirect(0, ItemStack.EMPTY);
            buffer.getBuffer().removeLong(iron);
            if (buffer instanceof MESuperPatternBufferPartMachine wide) {
                wide.wideSlot(0).wideInputs().remove(iron);
                wide.widePending().remove(iron);
            } else if (slot.iv$hasStock()) {
                var items = slot.getClass().getMethod("getItemInventory");
                items.setAccessible(true);
                ((Map<?, ?>) items.invoke(slot)).remove(iron);
            }
        }
        require(!PatternBufferAccess.hasPendingOutputs(buffer), "refund fixture cleanup");
    }

    private static void isolatedOrder(MESuperPatternBufferPartMachine wide, ServerPlayer player,
                                      ClickData click) throws Exception {
        var state = IvBuffers.state(wide);
        require(state != null && state.healthy() && !state.dedicated() && state.jobs.isEmpty(), "IV fixture");
        var saved = state.save();
        String message = state.message;
        var recipe = player.serverLevel().getRecipeManager().getRecipes().stream().filter(GTRecipe.class::isInstance)
                .map(GTRecipe.class::cast).findFirst().orElseThrow();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var order = new IvJob(0, recipe, new CompoundTag(), Map.of(iron, 11L), Map.of(), 1L);
        try {
            state.owner = "refund-check";
            state.jobs.add(order);
            require("gtl_enhancedcore.diagnostic.iv_pack.jobs".equals(IvBufferTransfer.cutBlocker(wide)),
                    "wrong busy order message");
            state.message = "";
            rejectTape(wide, player);
            require(state.jobs.size() == 1 && order.inventory.get(iron) == 11L
                    && "gtl_enhancedcore.diagnostic.iv_cut".equals(state.message), "tape touched order");
            refund(wide, click);
            require(!state.accepting && order.cancelled && order.inventory.isEmpty() && order.refunds.get(iron) == 11L
                    && !PatternBufferAccess.hasPendingOutputs(wide), "IV refund bypassed isolated ledger");
        } finally {
            state.load(saved);
            state.message = message;
        }
    }

    private static void rejectTape(MESuperPatternBufferPartMachine wide, ServerPlayer player) {
        var hand = InteractionHand.MAIN_HAND;
        var held = player.getItemInHand(hand);
        boolean sneaking = player.isShiftKeyDown();
        var tape = GTLItems.PATTERN_TAPE.asStack();
        var before = tape.copy();
        var pos = wide.getPos();
        try {
            player.setShiftKeyDown(true);
            player.setItemInHand(hand, tape);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            var result = tape.getItem().useOn(new UseOnContext(player, hand, hit));
            require(result == InteractionResult.FAIL && ItemStack.matches(before, player.getItemInHand(hand))
                    && MetaMachine.getMachine(player.serverLevel(), pos) == wide, "tape failed to reject busy buffer");
        } finally {
            player.setItemInHand(hand, held);
            player.setShiftKeyDown(sneaking);
        }
    }

    static void refund(MEPatternBufferPartMachine buffer, ClickData click) throws Exception {
        var method = MEPatternBufferPartMachineBase.class.getDeclaredMethod("refundAll", ClickData.class);
        method.setAccessible(true);
        method.invoke(buffer, click);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
