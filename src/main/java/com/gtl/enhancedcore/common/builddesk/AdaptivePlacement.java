package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import org.gtlcore.gtlcore.integration.ae2.wireless.CuriosCompat;
import com.hepdd.gtmthings.utils.TeamUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** AH fix10+. All binding decisions are server-local and expire with the current placement.
 * The optional addon isn't on the core Gradle class path. Player-private preferences store only identity,
 * never a grant or flash; shareable presets stay network-free. */
public final class AdaptivePlacement {
    private static final String API = "com.xingmot.gtmadvancedhatch.api.adaptivenet.";
    private static final String OWNER = "adaptive_net_uuid", FREQ = "adaptive_net_frequency";
    private static final String PREFERENCES = "EnhancedAdaptivePortPreferences";
    private static final UUID PUBLIC = new UUID(0,0);
    private static final List<String> PORTS = List.of("energy_output","energy_input","laser_source","laser_target","parallel","thread");
    private static final ThreadLocal<OverrideStick> SCOPE = new ThreadLocal<>();
    record Stick(String place, int slot, UUID owner, long frequency) {}
    record Grant(Stick key, ItemStack flash, String state, int amount, int tier, int value, String access, String name, MetaMachine terminal) {
        boolean online() { return "online".equals(state); }
        boolean permitted() { return online() || "unbound".equals(state); }
        Component label(int slot) {
            return tr("grant",slot+1, amount, tr(state),tierName(tier),value,slot<4 ? "A" : "×");
        }
        boolean unchanged(Grant now) {
            return now != null && terminal==now.terminal && key.equals(now.key) && state.equals(now.state) && amount==now.amount
                    && tier==now.tier && value==now.value && ItemStack.matches(flash,now.flash);
        }
    }
    static final Stick NONE = new Stick("unbound",0,PUBLIC,0);
    private static final class OverrideStick {
        final ServerPlayer player;
        final ItemStack stick;
        int calls;
        OverrideStick(ServerPlayer player,ItemStack stick) { this.player=player; this.stick=stick; }
    }

    public static void choose(Player p, Consumer<ItemStack> use) {
        OverrideStick scope = SCOPE.get();
        if (scope == null || scope.player != p) return;
        if (++scope.calls != 1) throw new IllegalStateException("Repeated adaptive placement");
        use.accept(scope.stick.isEmpty() ? null : scope.stick);
    }

    static int slot(Block block) {
        var id = ForgeRegistries.BLOCKS.getKey(block);
        if (id != null && id.getNamespace().equals("gtmadvancedhatch")) {
            for (int i=0;i<PORTS.size();i++) if (id.getPath().equals("adaptive_net_"+PORTS.get(i)+"_hatch")) return i;
        }
        return -1;
    }

    static String tierName(int tier) {
        return tier < 0 || tier >= GTValues.VN.length ? "–" : GTValues.VN[tier];
    }

    static Map<Stick,ItemStack> sticks(ServerPlayer p) {
        var found = new LinkedHashMap<Stick,ItemStack>();
        add(found,p.getOffhandItem(),"offhand",0);
        var inv = p.getInventory();
        add(found,p.getMainHandItem(),"mainhand",0);
        int n=0;
        // GTLCore's inventory-handler scan only sees contents of equipped containers.
        // Directly equipped network sticks are real inventory, not container contents.
        for (var equipped : CuriosCompat.getCurioSlots(p)) add(found,equipped.stack(),"curio",++n);
        for (var handler : TerminalBuildPatternAccessor.enhanced$curios(p)) {
            for (int i=0;i<handler.getSlots();i++) add(found,handler.getStackInSlot(i),"curio",++n);
        }
        for (int i=0;i<inv.items.size();i++) if (i!=inv.selected) add(found,inv.items.get(i),"bag",i+1);
        return found;
    }

    private static void add(Map<Stick,ItemStack> out,ItemStack s,String where,int index) {
        if (s.isEmpty() || !String.valueOf(ForgeRegistries.ITEMS.getKey(s.getItem())).equals("gtmadvancedhatch:net_data_stick")) return;
        var tag=s.getTag();
        if (tag!=null && tag.hasUUID(OWNER) && tag.getLong(FREQ)!=0)
            out.put(new Stick(where,index,tag.getUUID(OWNER),tag.getLong(FREQ)),s.copy());
    }

    private static CompoundTag preferences(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(PREFERENCES);
    }

    private static void storePreferences(ServerPlayer p, CompoundTag prefs) {
        var data=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        data.put(PREFERENCES,prefs);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,data);
    }

    static boolean hasPreference(ServerPlayer p,int slot) {
        return slot>=0 && slot<PORTS.size() && preferences(p).contains(PORTS.get(slot),10);
    }

    /** Persist an explicit, currently valid selection. A saved identity is not a grant. */
    static boolean remember(ServerPlayer p,int slot,Stick key) {
        if (slot<0 || slot>=PORTS.size() || key==null || key.equals(NONE)) return false;
        var grant=check(p,slot,key);
        if (grant==null || !grant.online()) return false;
        var prefs=preferences(p);
        var entry=new CompoundTag();
        entry.putUUID(OWNER,key.owner());
        entry.putLong(FREQ,key.frequency());
        prefs.put(PORTS.get(slot),entry);
        storePreferences(p,prefs);
        return true;
    }

    static void forget(ServerPlayer p,int slot) {
        if (!hasPreference(p,slot)) return;
        var prefs=preferences(p);
        prefs.remove(PORTS.get(slot));
        storePreferences(p,prefs);
    }

    /** Re-resolve a moved flash by logical network identity in deterministic inventory order.
     * A missing, revoked, or changed selection must not silently select a different network. */
    static Stick remembered(ServerPlayer p,int slot) {
        if (!hasPreference(p,slot)) return null;
        var entry=preferences(p).getCompound(PORTS.get(slot));
        if (!entry.hasUUID(OWNER) || entry.getLong(FREQ)==0) return null;
        for (var key:sticks(p).keySet()) if (entry.getUUID(OWNER).equals(key.owner()) && entry.getLong(FREQ)==key.frequency()) {
            var grant=check(p,slot,key);
            if (grant!=null && grant.online()) return key;
        }
        return null;
    }

    static Grant check(ServerPlayer p, int slot, Stick key) {
        if (key==null) return null;
        if (key.equals(NONE)) return new Grant(key,ItemStack.EMPTY,"unbound",0,-1,0,"unbound","",null);
        ItemStack flash=sticks(p).get(key);
        if (flash==null) return null;
        String access=key.owner.equals(PUBLIC)?"public":key.owner.equals(p.getUUID())?"personal":"team";
        if (access.equals("team") && !key.owner.equals(TeamUtil.getTeamUUID(p.getUUID())))
            return new Grant(key,flash,"denied",0,-1,0,access,"",null);
        String name=flash.getTag().getString("adaptive_net_name");
        try {
            Object master = Class.forName(API+"NetMasterRegistry").getMethod("get",String.class,long.class,UUID.class)
                    .invoke(null,"energy",key.frequency,key.owner);
            if (master instanceof MetaMachine machine && !bool(master,"isSlave") && bool(master,"isRegisteredMaster")
                    && !bool(master,"isEndpointRemoved") && key.owner.equals(call(master,"getUUID"))
                    && (long)call(master,"getFrequency")==key.frequency && machine.getLevel() instanceof net.minecraft.server.level.ServerLevel world
                    && world.getServer()==p.getServer() && DeskAccess.loaded(world,machine.getPos())
                    && MetaMachine.getMachine(world,machine.getPos())==master) {
                Object handler=slot<4 ? ((Object[])call(master,"getNetEnergyInventory"))[slot]
                        : call(master,slot==4?"getNetParallelInventory":"getNetThreadInventory");
                Object storage=handler.getClass().getField("storage").get(handler);
                var stack=(ItemStack)storage.getClass().getMethod("getStackInSlot",int.class).invoke(storage,0);
                var data=(CompoundTag)((Supplier<?>)call(master,"getData")).get();
                int tier=slot<4 ? data.getCompound("data"+slot).getInt("setTier") : data.getInt(slot==4?"parallelTier":"threadTier");
                int value=slot<4 ? data.getCompound("data"+slot).getInt("amps") : data.getInt(slot==4?"parallel":"threads");
                boolean full=stack.getCount()==64 || slot<4 && (boolean)Class.forName(API+"AdaptiveTerminalBehaviour")
                        .getMethod("isAnyTag",ItemStack.class).invoke(null,stack);
                return new Grant(key,flash,!full?"slot_short":value>0?"online":"inactive",stack.getCount(),
                        full?tier:-1,full?value:0,access,name,machine);
            }
            return new Grant(key,flash,"offline",0,-1,0,access,name,null);
        } catch (ReflectiveOperationException ex) {
            return new Grant(key,flash,"api",0,-1,0,access,name,null);
        }
    }

    private static Object call(Object o,String name) throws ReflectiveOperationException {
        return o.getClass().getMethod(name).invoke(o);
    }
    private static boolean bool(Object o,String method) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(call(o,method));
    }

    static boolean place(ServerPlayer p,int slot,Grant grant,Runnable setPlacedBy) {
        if (slot<0) { setPlacedBy.run(); return true; }
        if (SCOPE.get()!=null || grant==null || !grant.permitted() || !grant.unchanged(check(p,slot,grant.key))) return false;
        var scope=new OverrideStick(p,grant.flash);
        SCOPE.set(scope);
        try { setPlacedBy.run(); return scope.calls==1; }
        finally { SCOPE.remove(); }
    }

    static boolean connected(MetaMachine machine,int slot,Grant grant) {
        if (grant==null || !grant.online() || !bound(machine,slot,grant,false)) return false;
        try {
            return (int)call(machine,"configurationSlot")==slot && call(machine,"linkedTerminal")==grant.terminal;
        } catch (NoSuchMethodException fix10) {
            try {
                if (slot==5) return bool(machine,"threadOnline");
                var connected=machine.getClass().getDeclaredField("isConnect");
                connected.setAccessible(true);
                return connected.getBoolean(machine);
            } catch (ReflectiveOperationException missing) { return false; }
        } catch (ReflectiveOperationException ex) { return false; }
    }

    static boolean bound(MetaMachine machine,int slot,Grant grant,boolean requireEffective) {
        if (slot<0) return true;
        if (machine==null || grant==null) return false;
        try {
            long frequency=(long)call(machine,"getFrequency");
            if (grant.key.equals(NONE)) return frequency==0 && !requireEffective;
            if (frequency!=grant.key.frequency || !grant.key.owner.equals(call(machine,slot==5?"getUUID":"getNet_uuid"))) return false;
            if (!requireEffective) return true;
            if (!connected(machine,slot,grant)) return false;
            try {
                return (int)call(machine,"grantedTier")==grant.tier && (int)call(machine,"grantedAmount")==grant.value;
            } catch (NoSuchMethodException fix10) {
                if (slot==5) return (int)call(machine,"getAsInt")==grant.value;
                if ((int)call(machine,"getTier")!=grant.tier) return false;
                if (slot==4) return (int)call(machine,"getCurrentParallel")==grant.value;
                var amps=machine.getClass().getDeclaredField("amps");
                amps.setAccessible(true);
                return amps.getInt(machine)==grant.value;
            }
        } catch (ReflectiveOperationException ex) { return false; }
    }
}
