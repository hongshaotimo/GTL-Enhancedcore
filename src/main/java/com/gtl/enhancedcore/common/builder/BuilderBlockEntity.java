package com.gtl.enhancedcore.common.builder;

import appeng.api.stacks.AEItemKey;

import appeng.api.networking.GridFlags;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.util.AECableType;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static com.gtl.enhancedcore.common.builder.BuilderMenu.*;
import static com.gtl.enhancedcore.common.builder.BuilderMotion.*;

public final class BuilderBlockEntity extends BlockEntity implements MenuProvider, IInWorldGridNodeHost, IActionHost {
    private static final AtomicLong SHOW_IDS = new AtomicLong();
    private final IManagedGridNode node = GridHelper.createManagedNode(this, (holder, ignored) -> holder.setChanged())
            .setInWorldNode(true).setFlags(GridFlags.REQUIRE_CHANNEL).setIdlePowerUsage(2);
    private final Map<AEItemKey, Integer> airborne = new LinkedHashMap<>(), recovery = new LinkedHashMap<>();
    private Direction containerSide = Direction.UP;
    private BlockPos container;
    private UUID owner, wireless;
    private int form, tempo = 100, radarTicks;
    private long scanStart;
    private boolean preview, radarRead, packedOnRemoval;
    private BlockPos previewAnchor;
    private Phase phase = Phase.IDLE;
    private Component status = text("idle");
    private BuilderPlan.Radar radar;
    private BuilderPlan plan, previousPlan;
    private BuilderRun run;
    final RestockOrders orders = new RestockOrders(this);
    private RestockWatch watch;

    void restock(ServerPlayer p) {
        if (phase!=Phase.READY || run!=null || plan==null || !plan.stillCurrent(p)) return;
        var desk=com.gtl.enhancedcore.common.builddesk.BuildDesk.begin(p);
        desk.show(new RestockPanel(desk,this,plan));
    }

    boolean runningRestocked() { return run!=null; }
    boolean selected(BuilderPlan expected) { return plan==expected && phase==Phase.READY && run==null; }
    boolean auto() { return watch!=null && watch.auto; }
    void watch(ServerPlayer p,boolean auto) {
        watch=new RestockWatch(this,p,plan,auto);
    }
    void disarm(boolean explain) {
        watch=null;
        if (explain && orders.any()) orders.notifyDestinations(ownerOnline());
    }
    void refreshPlan(BuilderPlan checked, ServerPlayer p) {
        disarm(false);
        clearPreview();
        plan=checked;
        needs=p.isCreative()?List.of():BuilderRun.missing(BuilderSupply.select(this,p),outstanding(plan));
        status=com.gtl.enhancedcore.common.builddesk.DeskPage.tr("plan_review");
    }
    void ready(BuilderPlan checked,ServerPlayer p) {
        plan=checked;
        needs=List.of();
        watch=null;
        start(p);
    }
    void reminder(Component message) {
        status=message;
        var player=ownerOnline();
        if (player!=null) player.sendSystemMessage(message);
    }
    Map<AEItemKey,Integer> outstanding(BuilderPlan current) {
        var remaining=new LinkedHashMap<AEItemKey,Integer>();
        var held=new LinkedHashMap<>(recovery);
        current.materials.forEach((item,n)->{
            int needed=n-useHeld(held,item,n,null);
            if (needed>0) remaining.put(item,needed);
        });
        return remaining;
    }
    private List<BuilderWire.Need> needs = List.of();

    public BuilderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        var sides = EnumSet.allOf(Direction.class);
        sides.remove(Direction.UP);
        node.setExposedOnSides(sides).setVisualRepresentation(BuilderRegistration.BLOCK.get());
    }

    IManagedGridNode node() { return node; }
    BlockPos container() { return container; }
    Direction containerSide() { return containerSide; }
    UUID wireless() { return wireless; }
    private static int useHeld(Map<AEItemKey,Integer> available, AEItemKey item, int count,
                               Map<AEItemKey,Integer> into) {
        int used=0;
        for (AEItemKey key=item;key!=null && used<count;key=BuilderSupply.bareEquivalent(key)) {
            int n=Math.min(count-used,available.getOrDefault(key,0));
            if (n==0) continue;
            available.compute(key,(k,left)->left==n?null:left-n);
            if (into!=null) into.merge(key,n,Integer::sum);
            used+=n;
        }
        return used;
    }
    boolean configurable() { return run == null && phase != Phase.SCAN && phase != Phase.PLAN; }
    void wireless(ServerPlayer player, UUID id) {
        if (!configurable() || id != null && !BuilderWireless.accessible(player, id)) return;
        disarm(true);
        wireless = id;
        resetShortage();
        setChanged();
    }

    private void resetShortage() {
        if (!needs.isEmpty()) {
            needs = List.of();
            if (plan != null) status = text("planned", plan.size(), plan.unresolved());
        }
    }

    int form() { return form; }
    int scale(int ticks) { return (ticks * tempo + 99) / 100; }

    @Override public IGridNode getGridNode(Direction side) { return side == Direction.UP ? null : node.getNode(); }
    @Override public IGridNode getActionableNode() { return node.getNode(); }
    @Override public AECableType getCableConnectionType(Direction side) { return side == Direction.UP ? AECableType.NONE : AECableType.GLASS; }
    @Override public Component getDisplayName() { return BuilderRegistration.BLOCK.get().getName(); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return new BuilderMenu(id, worldPosition, this); }

    void claim(ServerPlayer player) {
        if (owner == null) {
            owner = player.getUUID();
            node.setOwningPlayer(player);
            setChanged();
        }
    }

    boolean owns(ServerPlayer player) { return player.getUUID().equals(owner); }
    boolean usable(ServerPlayer player) {
        return !isRemoved() && player.level() == level && owns(player)
                && BuilderSupply.allowed(player.serverLevel(), player, worldPosition, false)
                && player.serverLevel().getBlockEntity(worldPosition) == this;
    }

    ServerPlayer ownerOnline() { return owner == null ? null : ((ServerLevel) level).getServer().getPlayerList().getPlayer(owner); }

    void replay(ServerPlayer player, long id, long stream) {
        if (run != null && run.id == id) run.replay(player, stream);
    }

    void tick() {
        var world = (ServerLevel) level;
        if (!node.isReady()) node.create(world, worldPosition);
        if (watch != null) watch.tick();
        if (phase == Phase.IDLE && getBlockState().getValue(BlockStateProperties.LIT)) active(false);
        if (phase != Phase.SCAN && phase != Phase.PLAN && run == null && !preview) return;
        var player = ownerOnline();
        if (player == null || !usable(player)) { stop(text("owner_left"), List.of(), true); return; }
        long now = world.getGameTime();
        if (phase == Phase.SCAN) {
            if (!radarRead) radarRead = radar.tick(world, player);
            if (radarRead && now >= scanStart + radarTicks) {
                phase = Phase.SELECT;
                active(false);
                status = radar.targets.isEmpty() ? text("empty_scan") : text("choose");
            }
        } else if (phase == Phase.PLAN) {
            if (!plan.stillCurrent(player)) { stop(text("target_changed"), List.of(), true); return; }
            if (plan.tick()) {
                phase = plan.size() == 0 ? Phase.SELECT : Phase.READY;
                status = text("planned", plan.size(), plan.unresolved());
                if (previousPlan!=null) {
                    var old=previousPlan;
                    previousPlan=null;
                    if (phase==Phase.READY && plan.equivalent(old)) start(player);
                    else refreshPlan(plan,player);
                }
            }
        } else if (run != null) {
            run.tick(player, now);
        } else if (preview && (!plan.stillCurrent(player) || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 160 * 160)) {
            clearPreview();
        } else if (preview && now % 16 == 0 && player.blockPosition().distSqr(previewAnchor) >= 16) {
            showPreview(player);
        }
    }

    void bind(ServerPlayer player, BlockPos pos, Direction side) {
        if (run != null || pos.equals(worldPosition) || pos.distSqr(worldPosition) > 64 * 64
                || !BuilderSupply.allowed(player.serverLevel(), player, pos, false)
                || BuilderSupply.inventory(player.serverLevel(), pos, side) == null) {
            player.displayClientMessage(text("bind_invalid"), true);
            return;
        }
        disarm(true);
        container = pos.immutable();
        containerSide = side;
        resetShortage();
        setChanged();
        player.displayClientMessage(text("bound", pos.toShortString()), true);
    }

    void action(ServerPlayer player, int button) {
        if (button==CANCEL && watch!=null) disarm(true);
        if (button == CANCEL && (phase == Phase.SCAN || phase == Phase.PLAN || run != null || preview)) {
            stop(text(airborne.isEmpty() ? "canceled_empty" : "canceled"), List.of(), true);
            return;
        }
        if (!configurable()) return;
        if (button >= FORM_BASE && button <= FORM_BASE + Form.values().length) {
            form = button - FORM_BASE;
            setChanged();
            return;
        }
        switch (button) {
            case SCAN -> scan();
            case RUN -> {
                if (plan == null || plan.size()==0 || phase!=Phase.READY || !plan.stillCurrent(player)) return;
                previousPlan=plan;
                plan=new BuilderPlan(player.serverLevel(),previousPlan.controller);
                phase=Phase.PLAN;
                needs=List.of();
                status=text("planning",0);
                clearPreview();
                disarm(false);
            }
            case PREVIEW -> {
                if (preview) clearPreview();
                else if (plan != null && plan.size() != 0 && (phase == Phase.READY || !needs.isEmpty()) && plan.stillCurrent(player)) showPreview(player);
            }
            case SLOWER, FASTER -> { tempo = Mth.clamp(tempo + (button == SLOWER ? 25 : -25), 25, 400); setChanged(); }
            case BIND -> { BuilderBinding.arm(player, this); player.closeContainer(); player.displayClientMessage(text("bind_prompt"), false); }
            case UNBIND -> { disarm(true); container = null; setChanged(); status = text("unbound"); needs = List.of(); }
            case COLLECT -> collect(player);
        }
    }

    void select(ServerPlayer player, int index) {
        if (radar == null || run != null || phase == Phase.SCAN || phase == Phase.PLAN || index >= radar.targets.size()) return;
        var pos = radar.targets.get(index).pos();
        var world = player.serverLevel();
        if (!BuilderSupply.allowed(world, player, pos, false) || !(MetaMachine.getMachine(world, pos) instanceof MultiblockControllerMachine machine)) {
            status = text("target_changed");
            return;
        }
        clearPreview();
        needs = List.of();
        disarm(true);
        if (machine.isFormed()) { plan = null; phase = Phase.SELECT; status = text("formed"); return; }
        plan = new BuilderPlan(world, machine);
        phase = Phase.PLAN;
        status = text("planning", 0);
    }

    private void scan() {
        disarm(true);
        clearPreview();
        plan = null;
        needs = List.of();
        radar = new BuilderPlan.Radar(worldPosition);
        radarRead = false;
        radarTicks = scale(BuilderConfig.RADAR.get());
        scanStart = level.getGameTime();
        phase = Phase.SCAN;
        status = text("scanning");
        active(true);
        cue(null);
    }

    private void start(ServerPlayer player) {
        if (!plan.stillCurrent(player)) { stop(text("target_changed"), List.of(), true); return; }
        boolean creative = player.isCreative();
        if (!creative) {
            var supply = BuilderSupply.select(this, player);
            needs = BuilderRun.missing(supply, outstanding(plan));
            if (!needs.isEmpty()) { status = text("shortage"); return; }
            var shortfall = new ArrayList<BuilderWire.Need>();
            plan.materials.forEach((item, count) -> {
                int held=useHeld(recovery,item,count,airborne);
                int taken=held+(held==count?0:supply.extract(item,count-held,false,
                        (key,n)->airborne.merge(key,n,Integer::sum)));
                if (taken < count) shortfall.add(new BuilderWire.Need(item, count - taken));
            });
            if (!shortfall.isEmpty()) { stop(text("shortage"), shortfall, true); return; }
            setChanged();
        }
        needs = List.of();
        clearPreview();
        watch=null;
        run = new BuilderRun(this, player.serverLevel(), plan, creative, SHOW_IDS.incrementAndGet());
        phase = Phase.SUMMON;
        active(true);
        run.send(phase, level.getGameTime());
        cue(null);
    }

    private void active(boolean value) {
        if (getBlockState().getValue(BlockStateProperties.LIT) != value)
            level.setBlock(worldPosition, getBlockState().setValue(BlockStateProperties.LIT, value), 3);
    }

    void stop(Component message, List<BuilderWire.Need> missing, boolean canceled) {
        if (run != null) run.send(canceled ? Phase.CANCEL : Phase.DONE, level.getGameTime());
        // A stopped plan may be stale, including any already-finished placements. Rescan or reselect it.
        watch=null;
        run = null;
        plan = null;
        previousPlan = null;
        clearPreview();
        airborne.forEach((item, count) -> recovery.merge(item, count, Integer::sum));
        airborne.clear();
        setChanged();
        phase = canceled ? Phase.CANCEL : Phase.DONE;
        needs = missing;
        status = message;
        active(false);
    }

    void cue(Form form) {
        SoundEvent cue = form == null ? SoundEvents.AMETHYST_BLOCK_CHIME : switch (form) {
            case RUNE -> SoundEvents.ENCHANTMENT_TABLE_USE;
            case LATTICE -> SoundEvents.AMETHYST_BLOCK_RESONATE;
            case TOWER -> SoundEvents.BEACON_ACTIVATE;
            case CLOUD -> SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM;
            case ALTAR -> SoundEvents.COPPER_HIT;
            case GATE -> SoundEvents.ENDERMAN_TELEPORT;
            case HEXAGRAM -> SoundEvents.ENCHANTMENT_TABLE_USE;
            case ASTROLABE -> SoundEvents.BEACON_POWER_SELECT;
            case LOTUS -> SoundEvents.SPORE_BLOSSOM_PLACE;
            case ECLIPSE -> SoundEvents.RESPAWN_ANCHOR_CHARGE;
            case MANDALA -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case KNOT -> SoundEvents.CHORUS_FLOWER_GROW;
        };
        level.playSound(null, worldPosition, cue, SoundSource.BLOCKS, .37f, form == Form.GATE ? .68f : 1f);
    }

    boolean wasInterrupted(BuilderRun expected) { return run != expected || isRemoved(); }

    boolean release(AEItemKey item, boolean refund) {
        Integer count = airborne.get(item);
        if (count == null) {
            item = BuilderSupply.bareEquivalent(item);
            if (item != null) count = airborne.get(item);
        }
        if (count == null) return false;
        if (count == 1) airborne.remove(item); else airborne.put(item, count - 1);
        if (refund) recovery.merge(item, 1, Integer::sum);
        return true;
    }

    private void collect(ServerPlayer player) {
        var iterator = recovery.entrySet().iterator();
        boolean changed = false;
        while (iterator.hasNext()) {
            var entry = iterator.next();
            int original = entry.getValue(), remaining = original;
            while (remaining > 0) {
                var stack = entry.getKey().toStack(Math.min(remaining, entry.getKey().getMaxStackSize()));
                int offer = stack.getCount();
                player.getInventory().add(stack);
                remaining -= offer - stack.getCount();
                if (!stack.isEmpty()) break;
            }
            if (remaining == 0) iterator.remove(); else entry.setValue(remaining);
            changed |= remaining != original;
        }
        if (changed) setChanged();
        status = text(recovery.isEmpty() ? "collected" : "inventory_full");
    }

    boolean carriesMaterials() { return packedOnRemoval || !airborne.isEmpty() || !recovery.isEmpty(); }

    void removedByBlockChange() {
        disarm(true);
        orders.forget();
        if (run != null) run.send(Phase.CANCEL, level.getGameTime());
        run = null;
        clearPreview();
        if (!carriesMaterials()) return;
        // A bulk extraction must not turn into tens of thousands of item entities on breakage.
        var data = new CompoundTag();
        data.put("HeldMaterials", heldMaterials());
        var stack = BuilderRegistration.BLOCK.asStack();
        BlockItem.setBlockEntityData(stack, getType(), data);
        packedOnRemoval = true;
        airborne.clear();
        recovery.clear();
        Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
    }

    @Override public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel) {
            watch=null;
            node.destroy();
            clearPreview();
        }
    }

    private void showPreview(ServerPlayer player) {
        preview = true;
        previewAnchor = player.blockPosition();
        BuilderWire.preview(player, new BuilderWire.Preview(worldPosition, plan.ghosts(previewAnchor)));
    }

    private void clearPreview() {
        if (!preview) return;
        preview = false;
        var player = ownerOnline();
        if (player != null) BuilderWire.preview(player, new BuilderWire.Preview(worldPosition, List.of()));
    }

    private List<BuilderWire.Need> visibleNeeds(ServerPlayer player) {
        return plan != null && player.isCreative() ? List.of() : needs;
    }

    int pages(ServerPlayer player) {
        var visibleNeeds = visibleNeeds(player);
        int rows = !visibleNeeds.isEmpty() ? visibleNeeds.size() : radar == null ? 0 : radar.targets.size();
        return Math.max(1, (rows + ROWS - 1) / ROWS);
    }

    Component sourceLine(ServerPlayer player) {
        if (run != null ? run.creative() : player.isCreative()) return text("source.creative");
        var kind = BuilderSupply.select(this, player).kind();
        Component source = switch (kind) {
            case WIRELESS -> text("source.wireless", BuilderWireless.name(player, wireless));
            case ME -> text("source.me");
            case CONTAINER -> text("source.container", container.toShortString());
            case NONE -> container == null ? text("source.none") : text("source.offline", container.toShortString());
        };
        return wireless != null && kind != BuilderSupply.Kind.WIRELESS ? text("source.fallback", source) : source;
    }

    BuilderWire.View view(ServerPlayer player, int menu, int page, Component line) {
        Phase visiblePhase = run == null ? phase : run.phase();
        int progress = run != null ? run.progress() : phase == Phase.SCAN
                ? Mth.clamp((int) ((level.getGameTime() - scanStart) * 100 / radarTicks), 0, 99)
                : phase == Phase.PLAN ? plan.progress() : phase == Phase.DONE ? 100 : 0;
        var visibleNeeds = visibleNeeds(player);
        Component message = run != null ? text("phase." + visiblePhase.name().toLowerCase(java.util.Locale.ROOT), run.placed(), plan.size())
                : phase == Phase.PLAN ? text("planning", progress) : !needs.isEmpty() && visibleNeeds.isEmpty() ? text("planned", plan.size(), plan.unresolved()) : status;
        var rows = new ArrayList<BuilderWire.Row>();
        int first = page * ROWS;
        if (!visibleNeeds.isEmpty()) {
            for (int i = first; i < Math.min(visibleNeeds.size(), first + ROWS); i++) {
                var missing = visibleNeeds.get(i);
                rows.add(new BuilderWire.Row(missing.label(), text("amount", missing.count()), -1, false));
            }
        } else if (radar != null) {
            for (int i = first; i < Math.min(radar.targets.size(), first + ROWS); i++) {
                var target = radar.targets.get(i);
                rows.add(new BuilderWire.Row(target.name(), target.formed() ? text("tag.formed", target.pos().toShortString())
                        : Component.literal(target.pos().toShortString()), ROW + i - first, plan != null && target.pos().equals(plan.controller.getPos())));
            }
        }
        return new BuilderWire.View(menu, visiblePhase, progress, tempo, run == null ? form : run.form().ordinal() + 1, line, message, page, pages(player),
                radar == null ? 0 : radar.targets.size(), preview, recovery.values().stream().mapToInt(Integer::intValue).sum(), rows);
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (owner != null) tag.putUUID("Owner", owner);
        if (wireless != null) tag.putUUID("WirelessME", wireless);
        if (container != null) { tag.putLong("Container", container.asLong()); tag.putByte("Side", (byte) containerSide.get3DDataValue()); }
        tag.putInt("Form", form);
        tag.putInt("Tempo", tempo);
        tag.put("HeldMaterials", heldMaterials());
        tag.put("RestockOrders",orders.save());
        node.saveToNBT(tag);
    }

    private ListTag heldMaterials() {
        var stored = new LinkedHashMap<>(recovery);
        airborne.forEach((item, count) -> stored.merge(item, count, Integer::sum));
        var list = new ListTag();
        stored.forEach((item, count) -> {
            var itemTag = item.toStack().save(new CompoundTag());
            itemTag.putInt("Amount", count);
            list.add(itemTag);
        });
        return list;
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        wireless = tag.hasUUID("WirelessME") ? tag.getUUID("WirelessME") : null;
        container = tag.contains("Container", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("Container")) : null;
        containerSide = Direction.from3DDataValue(tag.getByte("Side"));
        form = Mth.clamp(tag.getInt("Form"), 0, Form.values().length);
        tempo = Mth.clamp(tag.contains("Tempo", Tag.TAG_INT) ? tag.getInt("Tempo") : 100, 25, 400);
        recovery.clear();
        var list = tag.getList("HeldMaterials", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var itemTag = list.getCompound(i);
            var stack = ItemStack.of(itemTag);
            int count = itemTag.getInt("Amount");
            if (!stack.isEmpty() && count > 0) recovery.merge(AEItemKey.of(stack), count, Integer::sum);
        }
        orders.read(tag.getList("RestockOrders",Tag.TAG_COMPOUND));
        node.loadFromNBT(tag);
    }
}
