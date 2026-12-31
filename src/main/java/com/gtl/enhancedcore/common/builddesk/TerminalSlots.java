package com.gtl.enhancedcore.common.builddesk;

import com.lowdragmc.lowdraglib.LDLib;
import com.lowdragmc.lowdraglib.gui.ingredient.IGhostIngredientTarget;
import com.lowdragmc.lowdraglib.gui.ingredient.Target;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static com.gtl.enhancedcore.common.builddesk.TerminalLoadout.*;
import static com.gtl.enhancedcore.common.builddesk.TerminalMenu.*;

/** An inventory mirror, deliberately without container slots. Even a cancelled drag never picks up an item. */
final class TerminalSlots extends Widget implements IGhostIngredientTarget {
    private static final int OPEN = 41, EDIT = 42, TOGGLE = 43, APPLY = 44, FINE = 45, SETTINGS = 46, TIER = 47, PAIR = 48;
    final TerminalMenu menu;
    final Player player;
    private final ItemStack tool;
    private final Function<ItemStack,AutoBuildSetting> settings;
    final TerminalLoadout loadout;
    int page;
    ItemStack drag = ItemStack.EMPTY;
    private int from = -1;
    String feedback;
    private int ticks;

    TerminalSlots(TerminalMenu menu, Player player, Function<ItemStack,AutoBuildSetting> settings) {
        super(0,0,200,HEIGHT);
        this.menu = menu;
        this.player = player;
        tool = player.getMainHandItem();
        this.settings = settings;
        loadout = new TerminalLoadout(tool);
    }

    private void send(FriendlyByteBuf buf) {
        buf.writeBoolean(loadout.paused);
        buf.writeBoolean(loadout.singleInput);
        for (int i = 0; i < SIZE; i++) {
            var e = loadout.slots[i];
            if (e == null) continue;
            buf.writeByte(i);
            buf.writeVarInt(e.count());
            buf.writeResourceLocation(ForgeRegistries.BLOCKS.getKey(e.block()));
        }
        buf.writeByte(255);
    }

    private void receive(FriendlyByteBuf buf) {
        loadout.paused = buf.readBoolean();
        loadout.singleInput = buf.readBoolean();
        Arrays.fill(loadout.slots,null);
        for (int n = 0; n <= SIZE; n++) {
            int i = buf.readUnsignedByte();
            if (i >= SIZE) break;
            int count = buf.readVarInt();
            var block = ForgeRegistries.BLOCKS.getValue(buf.readResourceLocation());
            if (block != null) loadout.slots[i] = new Entry(block,count);
        }
    }

    @Override public void writeInitialData(FriendlyByteBuf buf) { super.writeInitialData(buf); send(buf); }
    @Override public void readInitialData(FriendlyByteBuf buf) { super.readInitialData(buf); receive(buf); }
    @Override public void readUpdateInfo(int id, FriendlyByteBuf buf) {
        if (id == EDIT) receive(buf);
        else if (id == TIER) {
            int type = buf.readUnsignedByte(), i = buf.readVarInt();
            if (menu.tiers.valid(type,i)) menu.tiers.current[type] = i;
        } else super.readUpdateInfo(id,buf);
    }

    @Override public void handleClientAction(int id, FriendlyByteBuf buf) {
        if (id < OPEN || id > PAIR) { super.handleClientAction(id,buf); return; }
        if (!(player instanceof ServerPlayer p) || !(p.containerMenu instanceof ModularUIContainer container)
                || container.getModularUI() != gui || p.getMainHandItem() != tool || !p.isAlive() || p.isSpectator()
                || !UltimateTerminalBehavior.isUltimateTerminal(tool)) return;
        if (id == OPEN) {
            int view = buf.readUnsignedByte();
            if (view < View.values().length) menu.view(View.values()[view]);
        } else if (id == TIER && menu.view == View.TIERS) {
            int type = buf.readUnsignedByte(), i = buf.readVarInt();
            if (!menu.tiers.select(type,i)) return;
            player.getInventory().setChanged();
            writeUpdateInfo(TIER,b -> { b.writeByte(type); b.writeVarInt(i); });
        } else if (id == SETTINGS && menu.view == View.HOME) {
            BuildDesk.ultimate(p,false,settings);
        } else if (menu.view == View.PORTS) {
            if (id == APPLY || id == FINE) {
                BuildDesk.ultimate(p,true,settings,id == APPLY && loadout.total() > 0);
                return;
            }
            if (id == TOGGLE) loadout.paused = !loadout.paused;
            else if (id == PAIR) loadout.singleInput = !loadout.singleInput;
            else if (id == EDIT) {
                int index = buf.readUnsignedByte(), change = buf.readShort();
                var name = net.minecraft.resources.ResourceLocation.tryParse(buf.readUtf(256));
                if (name == null || !loadout.edit(index,ForgeRegistries.BLOCKS.getValue(name),change)) return;
            } else return;
            loadout.save(tool);
            player.getInventory().setChanged();
            writeUpdateInfo(EDIT, this::send);
        }
    }

    private void open(View next) {
        drag = ItemStack.EMPTY;
        feedback = null;
        menu.view(next);
        writeClientAction(OPEN,b -> b.writeByte(next.ordinal()));
    }

    private void hint(String key) { feedback = key; ticks = 50; }
    @Override public void updateScreen() {
        super.updateScreen();
        if (ticks > 0 && --ticks == 0) feedback = null;
    }

    static int bagIndex(int x, int y) {
        if (x < 19 || x >= 181) return -1;
        if (y >= HOTBAR && y < HOTBAR+18) return (x-19)/18;
        if (y < BAG_TOP || y >= BAG_TOP+54) return -1;
        return 9 + (y-BAG_TOP)/18*9 + (x-19)/18;
    }

    int slot(int x, int y) {
        if (x < 19 || x >= 181 || y < LIST_TOP || y >= LIST_TOP+36) return -1;
        return PAGE*page + (y-LIST_TOP)/18*9 + (x-19)/18;
    }

    private void change(int index, Block block, int delta) {
        if (block == null) { hint("kit_invalid"); return; }
        int old = loadout.find(block);
        if (old >= 0) index = old;
        else if (index < 0 || loadout.slots[index] != null) {
            index = page*PAGE;
            while (index < SIZE && loadout.slots[index] != null) index++;
            if (index == SIZE) {
                index = 0;
                while (index < SIZE && loadout.slots[index] != null) index++;
            }
        }
        if (index >= SIZE) { hint("kit_full"); return; }
        if (delta > 0 && old >= 0 && loadout.slots[old].count() >= LIMIT) { hint("kit_limit"); return; }
        int destination = index;
        page = destination/PAGE;
        feedback = null;
        writeClientAction(EDIT,b -> {
            b.writeByte(destination);
            b.writeShort(delta);
            b.writeUtf(HatchCatalog.id(block),256);
        });
    }

    private static Block ingredient(Object raw) {
        if (LDLib.isJeiLoaded() && raw instanceof ITypedIngredient<?> typed) raw = typed.getIngredient();
        if (raw instanceof Ingredient in && in.getItems().length > 0) raw = in.getItems()[0];
        return raw instanceof ItemStack stack ? part(stack) : null;
    }

    @Override public List<Target> getPhantomTargets(Object ingredient) {
        if (menu.view != View.PORTS || !isVisible() || !isActive() || ingredient(ingredient) == null) return List.of();
        List<Target> targets = new ArrayList<>(PAGE);
        for (int i = 0; i < PAGE; i++) {
            int spot = i;
            targets.add(new Target() {
                @Override public Rect2i getArea() {
                    return new Rect2i(getPosition().x+19+spot%9*18,getPosition().y+LIST_TOP+spot/9*18,18,18);
                }
                @Override public void accept(Object value) {
                    if (menu.view == View.PORTS) change(page*PAGE+spot,ingredient(value),1);
                }
            });
        }
        return targets;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (!isMouseOverElement(mx,my) || button > 1) return false;
        int x = (int) mx-getPosition().x, y = (int) my-getPosition().y;
        if (menu.view != View.HOME && BACK.has(x,y)) open(View.HOME);
        else if (menu.view == View.HOME) {
            if (PORTS.has(x,y)) open(View.PORTS);
            else if (TIERS.has(x,y)) open(View.TIERS);
            else if (COPY.has(x,y)) writeClientAction(SETTINGS,b -> {});
            else return false;
        } else if (menu.view == View.PORTS) {
            int i = slot(x,y), bag = bagIndex(x,y);
            if (BOOST.has(x,y)) writeClientAction(PAIR,b -> {});
            else if (PREV.has(x,y)) page = Math.floorMod(page-1,SIZE/PAGE);
            else if (NEXT.has(x,y)) page = (page+1)%(SIZE/PAGE);
            else if (ADVANCED.has(x,y)) writeClientAction(FINE,b -> {});
            else if (USE.has(x,y)) {
                if (loadout.total() == 0) hint("kit_drag");
                else writeClientAction(APPLY,b -> {});
            } else if (ENABLE.has(x,y)) writeClientAction(TOGGLE,b -> {});
            else if (bag >= 0 && button == 0) {
                from = bag;
                drag = player.getInventory().getItem(bag).copy();
                if (!drag.isEmpty() && part(drag) == null) { drag = ItemStack.EMPTY; hint("kit_invalid"); }
            } else if (i >= 0) {
                var entry = loadout.slots[i];
                var carried = player.containerMenu.getCarried();
                if (button == 0 && !carried.isEmpty()) change(i,part(carried),1);
                else if (entry != null) change(i,entry.block(),button == 0 ? Screen.hasShiftDown()?8:1
                        : Screen.hasShiftDown()?-LIMIT:-1);
            }
        } else if (menu.view == View.TIERS) {
            var t = menu.tiers;
            if (TerminalTiers.PREV.has(x,y)) t.turn(-1);
            else if (TerminalTiers.NEXT.has(x,y)) t.turn(1);
            for (int i=0;i<TerminalTiers.TYPES.length;i++) {
                if (TerminalTiers.tab(i).has(x,y)) t.open(i);
            }
            for (int r=0;r<TerminalTiers.ROWS;r++) {
                int index = t.page*TerminalTiers.ROWS+r;
                if (TerminalTiers.row(r).has(x,y) && t.valid(t.type,index)) {
                    int type = t.type;
                    writeClientAction(TIER,b -> { b.writeByte(type); b.writeVarInt(index); });
                }
            }
        } else return false;
        return true;
    }

    @Override public boolean mouseWheelMove(double mx, double my, double amount) {
        if (menu.view == View.TIERS && isMouseOverElement(mx,my) && amount != 0) {
            menu.tiers.turn(amount > 0 ? -1 : 1);
            return true;
        }
        if (menu.view != View.PORTS) return false;
        int i = slot((int)mx-getPosition().x,(int)my-getPosition().y);
        if (i < 0 || loadout.slots[i] == null || amount == 0) return false;
        change(i,loadout.slots[i].block(),amount > 0 ? 1 : -1);
        return true;
    }

    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        return !drag.isEmpty();
    }

    @Override public boolean mouseReleased(double mx,double my,int button) {
        if (drag.isEmpty() || button != 0) return false;
        int x = (int)mx-getPosition().x, y = (int)my-getPosition().y;
        int i = slot(x,y);
        if (menu.view == View.PORTS && (i >= 0 || bagIndex(x,y) == from)) change(i,part(drag),1);
        drag = ItemStack.EMPTY;
        return true;
    }

    @Override public void drawInBackground(GuiGraphics g, int mx, int my, float partial) {
        TerminalView.draw(this,g,mx,my);
    }
}
