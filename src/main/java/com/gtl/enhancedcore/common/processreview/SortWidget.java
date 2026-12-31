package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.SortData.*;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.processreview.SortOverlay;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.gui.texture.*;
import com.lowdragmc.lowdraglib.gui.widget.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** The original server menu, never a coordinate sent by the client, owns the target and the one-use preview. */
public final class SortWidget extends WidgetGroup {
    private static final int COMMAND=42,RESPONSE=43;
    private final MESuperPatternBufferPartMachine machine;
    private SortPlan preview;
    private Page displayed;
    private int revision;
    private int last,operations;
    public SortWidget(int x,int y,MESuperPatternBufferPartMachine machine) {
        super(x,y,32,13);
        this.machine=machine;
        setId("enhancedcore.super_sort");
        var open=new ButtonWidget(0,0,32,13,new GuiTextureGroup(GuiTextures.VANILLA_BUTTON,
                new TextTexture(()->ReviewData.tr("sort.open").getString()).setWidth(30)
                        .setColor(0xff303030).setDropShadow(false)),click->{
            if (click.isRemote) SortOverlay.open(this);
        });
        open.setClientSideWidget();
        open.setHoverTooltips(ReviewData.tr("sort.open.hint"));
        addWidget(open);
    }
    public void request(Action action,long token,int value) {
        writeClientAction(COMMAND,b->{ b.writeEnum(action);b.writeLong(token);b.writeVarInt(value); });
    }
    @Override public void readUpdateInfo(int id,FriendlyByteBuf b) {
        if (id==RESPONSE) SortOverlay.receive(this,Page.read(b));
        else super.readUpdateInfo(id,b);
    }
    private static long nonce() { return ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE); }
    private void respond(Page page) {
        displayed=page;
        writeUpdateInfo(RESPONSE,page::write);
    }
    private void failed(Result reason) {
        preview=null;
        respond(new Page(0,Mode.PRODUCT,false,false,false,false,reason,0,0,0,0,List.of()));
    }
    @Override public void handleClientAction(int id,FriendlyByteBuf b) {
        if (id!=COMMAND) { super.handleClientAction(id,b);return; }
        var action=b.readEnum(Action.class);
        long token=b.readLong();int value=b.readVarInt();
        if (gui==null || !(gui.entityPlayer instanceof ServerPlayer player)) return;
        int tick=player.server.getTickCount();
        if (last!=tick) { last=tick;operations=0; }
        if (++operations>3) { failed(Result.DENIED);return; }
        try {
            var state=BufferSorting.of(machine);
            if (!state.permitted(player)) { failed(Result.DENIED);return; }
            int page=0;
            var draft=state.options.copy();
            Result status=Result.PREVIEW;
            if (action!=Action.OPEN) {
                if (displayed==null || token==0 || token!=displayed.token() || preview==null)
                    { failed(Result.CHANGED);return; }
                var old=displayed;
                displayed=null; // consume before any callbacks, including a failed commit
                page=old.page();
                if (revision!=state.revision) status=Result.CHANGED;
                else {
                    draft=preview.options.copy();
                    switch(action) {
                        case MODE -> draft.mode=Mode.values()[Math.floorMod(value,Mode.values().length)];
                        case ORDER -> draft.descending=!draft.descending;
                        case COMPACT -> draft.compact=!draft.compact;
                        case AUTO -> draft.auto=!draft.auto;
                        case LOCK -> {
                            var visible=old.rows().stream().filter(row->row.from()==value).findFirst().orElse(null);
                            if (visible==null || visible.lock()!=Lock.NONE && visible.lock()!=Lock.MANUAL)
                                { failed(Result.CHANGED);return; }
                            draft.locked.flip(value);
                        }
                        case PAGE -> {
                            respond(preview.page(nonce(),value,old.result(),state.pending));
                            return;
                        }
                        case SAVE -> {
                            state.configure(draft,false);status=Result.SAVED;
                        }
                        case APPLY -> {
                            if (old.result()!=Result.PREVIEW && old.result()!=Result.SAVED) status=Result.CHANGED;
                            else status=SortTransaction.apply(state,preview);
                            if (status==Result.COMPLETE) state.configure(draft,true);
                        }
                        case RECOVER -> status=old.result()==Result.RECOVER?SortTransaction.recover(state):Result.CHANGED;
                        default -> {}
                    }
                }
            }
            if (status==Result.PREVIEW) status=state.guard(false);
            preview=new SortPlan(state,draft);
            if (preview.indexing && (status==Result.PREVIEW || status==Result.SAVED)) status=Result.INDEXING;
            revision=state.revision;
            respond(preview.page(nonce(),page,status,state.pending));
        } catch (RuntimeException error) {
            GTLEnhancedcore.LOGGER.warn("Pattern sort menu rejected operation at {}",machine.getPos(),error);
            failed(Result.FAULT);
        }
    }
}
