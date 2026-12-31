package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.ClaimReplacementTerminalMachine;
import net.minecraft.network.chat.Component;

import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** A broken or inaccessible controller must never strand this player's paid reserve. */
final class CoilRecovery implements BuildDesk.Panel {
    private final BuildDesk desk;
    private final ClaimReplacementTerminalMachine station;
    private final CoilLedger ledger;
    private CoilLedger.Order selected;
    private boolean confirm;

    CoilRecovery(BuildDesk desk, ClaimReplacementTerminalMachine station) {
        this.desk=desk;
        this.station=station;
        ledger=CoilLedger.of(desk.level);
    }

    private boolean own(CoilLedger.Order order) {
        return order!=null && order.active() && order.player.equals(desk.player.getUUID());
    }
    boolean any() { return ledger.orders.values().stream().anyMatch(this::own); }

    @Override public boolean valid() {
        return station.getLevel()==desk.level && !station.isReplacing() && station.canOperate(desk.player)
                && desk.player.distanceToSqr(station.getPos().getCenter())<=64
                && DeskAccess.allowed(desk.player,station.getPos(),false)
                && MetaMachine.getMachine(desk.level,station.getPos())==station;
    }

    @Override public DeskPage view() {
        var v=new DeskPage("coils",tr("coil_ledger"));
        for (var order:ledger.orders.values()) {
            if (!own(order)) continue;
            var name=Component.literal(order.origin.toShortString()+"   "+order.machine);
            v.row(null,name,tr("account",order.paid,order.cells.size(),order.left(),order.pending()),selected==order,()->{
                selected=order;confirm=false;
            });
        }
        if (own(selected)) {
            if (selected.uncertain!=null)
                v.row(null,tr("inspect",selected.uncertain.toShortString()),tr("retained"),false,null);
            selected.held.forEach((id,n)->{ if (n>0) v.row(CoilLedger.block(id),tr("unused",id,n),tr("inventory"),false,null); });
            selected.returns.forEach((id,n)->{ if (n>0) v.row(CoilLedger.block(id),tr("removed",id,n),tr("inventory"),false,null); });
        }
        v.note(confirm?"confirm_settle":"recover_hint");
        v.button("choose_again",()->desk.selectCoils(station));
        v.primary(confirm?"settle_confirm":"settle",!own(selected)?null:()->{
            if (!own(selected)) return;
            if (!confirm) { confirm=true;return; }
            selected.settle(desk.player,null);
            if (!selected.active()) desk.fail("settled",selected.paid);
            else desk.player.sendSystemMessage(tr("return_space"));
        });
        return v;
    }
}
