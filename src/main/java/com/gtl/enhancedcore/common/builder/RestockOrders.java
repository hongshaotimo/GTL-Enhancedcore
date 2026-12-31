package com.gtl.enhancedcore.common.builder;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingCPU;

import java.lang.reflect.Field;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** Durable receipts, not reservations. A standalone job always returns to its own ME network. */
public final class RestockOrders {
    private final BuilderBlockEntity builder;
    private final List<Ticket> tickets=new ArrayList<>();
    private static final ThreadLocal<Receipt> CURRENT=new ThreadLocal<>();
    private static final class Receipt {
        final BuilderSupply.Network net;
        final ICraftingPlan plan;
        ICraftingLink link;
        Receipt(BuilderSupply.Network net,ICraftingPlan plan) { this.net=net; this.plan=plan; }
    }
    private static final class Ticket {
        UUID id;
        AEItemKey key;
        String network, project;
        Component name;
        long submitted;
        ICraftingLink link;
        boolean uncertain;
    }
    record Balance(long waiting,boolean uncertain) {}
    private record Job(ICraftingLink link,AEKey key,long remaining) {}
    private record Fields(Field job,Field remaining) {}
    // The GTL job type is package-private. Both pinned CPU families store the still-undelivered
    // final quantity separately from the finalOutput (total), elapsed time and ingredient progress.
    private static final ClassValue<Optional<Fields>> FIELDS=new ClassValue<>() {
        @Override protected Optional<Fields> computeValue(Class<?> type) {
            try {
                var job=type.getDeclaredField("job");
                var remaining=job.getType().getDeclaredField("remainingAmount");
                if (job.trySetAccessible() && remaining.trySetAccessible()) return Optional.of(new Fields(job,remaining));
            } catch (NoSuchFieldException ignored) {}
            return Optional.empty();
        }
    };
    RestockOrders(BuilderBlockEntity builder) { this.builder=builder; }
    public static void accepted(IGrid grid,ICraftingPlan plan,IActionSource source,ICraftingLink link) {
        var receipt=CURRENT.get();
        if (receipt!=null && receipt.net.grid()==grid && receipt.net.actor()==source && receipt.plan==plan)
            receipt.link=link;
    }
    static String project(BuilderPlan plan) {
        var c=plan.controller;
        return c.getDefinition().getId()+" @ "+c.getPos().toShortString()+" "+c.getFrontFacing().getName()+"/"+c.getUpwardsFacing().getName()+(c.isFlipped()?" ↔":"");
    }

    static Component projectLabel(String key) {
        int at=key.indexOf(" @ ");
        if (at<0) return Component.literal(key);
        var id=net.minecraft.resources.ResourceLocation.tryParse(key.substring(0,at));
        var block=id==null?null:net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(id);
        if (block==null) return Component.literal(key);
        int end=key.lastIndexOf(' ');
        if (key.endsWith(" ↔")) end=key.lastIndexOf(' ',end-1);
        return block.getName().copy().append(end>at+3?key.substring(at,end):key.substring(at));
    }

    String submit(BuilderSupply.Network net,ICraftingPlan plan,String project,Component name) {
        if (!(plan.finalOutput().what() instanceof AEItemKey key) || plan.simulation() || plan.finalOutput().amount()<=0) return "ingredients";
        if (tickets.size()>=128 || CURRENT.get()!=null) return "audit_orders";
        var ticket=new Ticket();
        ticket.key=key; ticket.project=project; ticket.network=net.identity(); ticket.name=name;
        ticket.submitted=plan.finalOutput().amount();
        var receipt=new Receipt(net,plan);
        CURRENT.set(receipt);
        try {
            var result=net.grid().getCraftingService().submitJob(plan,null,null,true,net.actor());
            if (!result.successful()) return switch (result.errorCode()) {
                case MISSING_INGREDIENT,INCOMPLETE_PLAN -> "ingredients";
                case CPU_OFFLINE -> "cpu_offline";
                case CPU_TOO_SMALL -> "cpu_size";
                default -> "cpu_busy";
            };
            ticket.link=receipt.link!=null?receipt.link:result.link();
        } catch (RuntimeException ex) {
            com.gtl.enhancedcore.GTLEnhancedcore.LOGGER.warn("Uncertain builder submission at {}",builder.getBlockPos(),ex);
            ticket.link=receipt.link;
        } finally { CURRENT.remove(); }
        if (ticket.link!=null) ticket.id=ticket.link.getCraftingID();
        ticket.uncertain=ticket.id==null;
        links().track(ticket.id);
        tickets.add(ticket); builder.setChanged();
        return ticket.uncertain?"audit_orders":"submitted";
    }

    private RestockLinks links() { return RestockLinks.of(builder.getLevel().getServer()); }
    void forget() {
        if (!tickets.isEmpty() && builder.getLevel() instanceof net.minecraft.server.level.ServerLevel) {
            var links=links();
            tickets.forEach(t->links.forget(t.id));
        }
    }

    private static long remaining(Object logic, long finalAmount) {
        var fields=FIELDS.get(logic.getClass()).orElse(null);
        if (fields!=null) try {
            var job=fields.job.get(logic);
            if (job!=null) return fields.remaining.getLong(job);
            // GTL's graph path has no legacy job. Its finalOutput() reads
            // GraphJobRuntime.remainingDelivery(), including products held inside the CPU.
            if (logic instanceof org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingLogic
                    || logic instanceof org.gtlcore.gtlcore.integration.ae2.graph.GraphCpuAccess access
                    && access.gtlcore$graphController()!=null && access.gtlcore$graphController().ownsTask())
                return finalAmount;
        } catch (IllegalAccessException ignored) {}
        return -1;
    }

    Map<AEItemKey,Balance> reconcile(BuilderSupply source,String project) {
        Map<AEItemKey,Balance> result=new HashMap<>();
        if (!(source instanceof BuilderSupply.Network n) || tickets.isEmpty()) return result;
        Map<UUID,Job> active=new HashMap<>();
        for (var cpu:n.grid().getCraftingService().getCpus()) {
            if (!cpu.isBusy()) continue;
            ICraftingLink link;
            Object logic;
            if (cpu instanceof CraftingCPUCluster cluster) {
                logic=cluster.craftingLogic; link=cluster.craftingLogic.getLastLink();
            } else if (cpu instanceof TransfiniteCraftingCPU t) {
                logic=t.getCraftingLogic();link=t.getCraftingLogic().getLastLink();
            } else continue;
            var status=cpu.getJobStatus();
            if (link!=null && status!=null && status.crafting()!=null)
                active.put(link.getCraftingID(),new Job(link,status.crafting().what(),remaining(logic,status.crafting().amount())));
        }
        var ledger=links();
        var it=tickets.iterator();
        while (it.hasNext()) {
            Ticket t=it.next();
            var job=active.get(t.id);
            if (job==null && (ledger.closed(t.id) || t.link!=null && (t.link.isDone() || t.link.isCanceled()))) {
                ledger.forget(t.id); it.remove(); builder.setChanged(); continue;
            }
            boolean known=job!=null && t.key.equals(job.key) && job.remaining>=0 && job.remaining<=t.submitted;
            if (known) { t.link=job.link;ledger.track(t.id); }
            // Seeing this exact link on the selected grid is stronger evidence than a cable
            // position or wireless frequency, either of which can be reconnected elsewhere.
            t.uncertain=!known;
            if (!t.project.equals(project)) continue;
            var old=result.getOrDefault(t.key,new Balance(0,false));
            result.put(t.key,new Balance(old.waiting+(known?job.remaining:0),old.uncertain || !known));
        }
        return result;
    }

    boolean any() { return !tickets.isEmpty(); }
    void notifyDestinations(ServerPlayer player) {
        if (player==null) return;
        for (var t:tickets) player.sendSystemMessage(tr("destination",t.key.getDisplayName(),t.submitted,t.name,projectLabel(t.project)));
    }

    void rows(com.gtl.enhancedcore.common.builddesk.DeskPage page,boolean release) {
        for (var t:List.copyOf(tickets)) {
            var row=page.row(null,tr("destination",t.key.getDisplayName(),t.submitted,t.name,projectLabel(t.project)),
                    tr(t.uncertain?"audit_orders":"to_grid",t.id==null?"–":t.id.toString()),false,
                    release && t.uncertain?()->{
                        if (!t.uncertain || t.link!=null && !t.link.isDone() && !t.link.isCanceled()) return;
                        links().forget(t.id); tickets.remove(t);builder.setChanged();
                    }:null);
            row.putString("item",String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(t.key.getItem())));
        }
    }

    ListTag save() {
        ListTag result=new ListTag();
        for (var t:tickets) {
            var data=new CompoundTag();
            if (t.id!=null) data.putUUID("id",t.id);
            data.put("key",t.key.toTagGeneric());data.putLong("submitted",t.submitted);
            data.putString("network",t.network); data.putString("sourceLabel",Component.Serializer.toJson(t.name)); data.putString("project",t.project);
            result.add(data);
        }
        return result;
    }

    void read(ListTag list) {
        tickets.clear();
        for (var value:list) {
            var data=(CompoundTag)value;
            if (!(AEKey.fromTagGeneric(data.getCompound("key")) instanceof AEItemKey key)) continue;
            var ticket=new Ticket();
            ticket.key=key;ticket.submitted=data.getLong("submitted");ticket.uncertain=true;
            ticket.id=data.hasUUID("id")?data.getUUID("id"):null;
            ticket.network=data.getString("network");ticket.name=data.contains("sourceLabel")?Component.Serializer.fromJson(data.getString("sourceLabel")):Component.literal(data.getString("name"));
            if (ticket.name==null) ticket.name=tr("offline");ticket.project=data.getString("project");
            tickets.add(ticket);
        }
    }
}
