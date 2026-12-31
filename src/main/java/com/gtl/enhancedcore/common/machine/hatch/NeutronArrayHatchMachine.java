package com.gtl.enhancedcore.common.machine.hatch;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IDropSaveMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredPartMachine;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gtl.enhancedcore.common.gui.GuiStyle;
import com.gtl.enhancedcore.common.machine.NeutronControlFactoryMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib.gui.texture.GuiTextureGroup;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ImageWidget;
import com.lowdragmc.lowdraglib.gui.widget.SlotWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.misc.ItemStackTransfer;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Supplier;

public final class NeutronArrayHatchMachine extends TieredPartMachine implements IDropSaveMachine, IMachineLife {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(NeutronArrayHatchMachine.class, MANAGED_FIELD_HOLDER);
    private static final String ITEM_LEVEL = "NeutronArrayLevel";
    private static final String BLOCK_NAME = "block.gtl_enhancedcore.neutron_array_hatch";
    private static final String GUI = "gui.gtl_enhancedcore.neutron_array.";
    private static final int[] COST_COUNTS = {2, 4};

    private enum Stage {
        I(4096, GTValues.ZPM, List.of()),
        II(8192, GTValues.LuV, List.of(() -> GTItems.FIELD_GENERATOR_LuV.get(), () -> GTItems.EMITTER_LuV.get())),
        III(16384, GTValues.UV, List.of(() -> GTItems.FIELD_GENERATOR_UV.get(), () -> GTItems.EMITTER_UV.get())),
        IV(32768, GTValues.UHV, List.of(() -> GTItems.FIELD_GENERATOR_UHV.get(), () -> GTItems.EMITTER_UHV.get()));

        private static final Stage[] LEVELS = values();
        private final int bonus;
        private final int materialTier;
        private final List<Supplier<Item>> ingredients;

        Stage(int bonus, int materialTier, List<Supplier<Item>> ingredients) {
            this.bonus = bonus;
            this.materialTier = materialTier;
            this.ingredients = ingredients;
        }

        static Stage of(int level) {
            return LEVELS[Math.clamp(level, 1, LEVELS.length) - 1];
        }
    }

    @Persisted
    @DescSynced
    private int arrayLevel = 1;

    @Persisted
    private final ItemStackTransfer materials = new ItemStackTransfer(COST_COUNTS.length) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return arrayLevel < Stage.LEVELS.length && stack.is(Stage.of(arrayLevel + 1).ingredients.get(slot).get());
        }

        @Override
        public int getSlotLimit(int slot) {
            return COST_COUNTS[slot];
        }
    };

    public NeutronArrayHatchMachine(IMachineBlockEntity holder) {
        super(holder, GTValues.ZPM);
        materials.setOnContentsChanged(this::markDirty);
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public boolean canShared() { return false; }
    @Override public boolean replacePartModelWhenFormed() { return false; }
    @Override public boolean savePickClone() { return false; }

    @Override
    public void saveToItem(CompoundTag tag) {
        if (arrayLevel > 1) tag.putInt(ITEM_LEVEL, arrayLevel);
    }

    @Override
    public void loadFromItem(CompoundTag tag) {
        arrayLevel = Stage.of(tag.getInt(ITEM_LEVEL)).ordinal() + 1;
    }

    @Override
    public void onMachineRemoved() {
        if (!isRemote()) clearInventory(materials);
    }

    public int parallelBonus() {
        return Stage.of(arrayLevel).bonus;
    }

    public Component stageInfo() {
        return displayStage(Stage.of(arrayLevel));
    }

    public static Component stackInfo(ItemStack stack) {
        return Component.translatable("tooltip.gtl_enhancedcore.neutron_array_hatch.intro",
                String.format(java.util.Locale.ROOT, "%,d", itemStage(stack).bonus)).withStyle(ChatFormatting.DARK_AQUA);
    }

    private static Stage itemStage(ItemStack stack) {
        var tag = stack.getTag();
        return Stage.of(tag == null ? 1 : tag.getInt(ITEM_LEVEL));
    }

    private static Component displayStage(Stage stage) {
        return Component.translatable(GUI + "stage", stage.name(), stage.bonus);
    }

    private void upgrade() {
        if (arrayLevel >= Stage.LEVELS.length) return;
        for (int i = 0; i < COST_COUNTS.length; i++) {
            var stack = materials.getStackInSlot(i);
            if (!materials.isItemValid(i, stack) || stack.getCount() < COST_COUNTS[i]) return;
        }
        for (int i = 0; i < COST_COUNTS.length; i++) materials.extractItem(i, COST_COUNTS[i], false);
        arrayLevel++;
        markDirty();
        for (var controller : getControllers()) {
            if (controller instanceof NeutronControlFactoryMachine factory) factory.getRecipeLogic().markLastRecipeDirty();
        }
    }

    @Override
    public ModularUI createUI(Player player) {
        var panel = new WidgetGroup(0, 0, 232, 222);
        panel.setBackground(GuiTextures.BACKGROUND);
        panel.addWidget(new ComponentPanelWidget(9, 8, text -> text.add(Component.translatable(BLOCK_NAME)
                .withStyle(style -> style.withColor(GuiStyle.LIGHT_TEXT)))).setMaxWidthLimit(214));
        panel.addWidget(new ImageWidget(8, 23, 216, 100, new ColorRectTexture(GuiStyle.DARK_PANEL)));
        panel.addWidget(new ImageWidget(8, 23, 2, 100, new ColorRectTexture(GuiStyle.DARK_ACCENT)));
        panel.addWidget(new ComponentPanelWidget(16, 29, this::upgradeDetails).setSpace(3).setMaxWidthLimit(196));
        for (int i = 0; i < materials.getSlots(); i++) {
            panel.addWidget(new SlotWidget(materials, i, 16 + i * 20, 100, true, true)
                    .setBackgroundTexture(GuiTextures.SLOT));
        }
        panel.addWidget(new ButtonWidget(133, 100, 83, 18,
                new GuiTextureGroup(GuiTextures.BUTTON, new TextTexture(GUI + "upgrade").setColor(GuiStyle.LIGHT_TEXT)),
                click -> { if (!click.isRemote) upgrade(); }));
        panel.addWidget(new ComponentPanelWidget(35, 128, text -> text.add(Component.translatable("container.inventory")
                .withStyle(style -> style.withColor(GuiStyle.LIGHT_TEXT)))));
        for (int col = 0; col < 9; col++) {
            int x = 35 + col * GuiStyle.SLOT;
            for (int row = 0; row < 3; row++) {
                panel.addWidget(new SlotWidget(player.getInventory(), col + 9 + row * 9, x, 140 + row * GuiStyle.SLOT, true, true)
                        .setLocationInfo(true, false).setBackgroundTexture(GuiTextures.SLOT));
            }
            panel.addWidget(new SlotWidget(player.getInventory(), col, x, 198, true, true)
                    .setLocationInfo(true, true).setBackgroundTexture(GuiTextures.SLOT));
        }
        return new ModularUI(panel, this, player);
    }

    private void upgradeDetails(List<Component> text) {
        text.add(stageInfo().copy().withStyle(style -> style.withColor(GuiStyle.DARK_ACCENT)));
        if (arrayLevel >= Stage.LEVELS.length) {
            text.add(Component.translatable(GUI + "max").withStyle(ChatFormatting.GRAY));
            return;
        }
        Stage target = Stage.of(arrayLevel + 1);
        text.add(Component.translatable(GUI + "target", target.name(), GTValues.VN[target.materialTier], target.bonus));
        for (int i = 0; i < COST_COUNTS.length; i++) {
            var stack = materials.getStackInSlot(i);
            int count = materials.isItemValid(i, stack) ? stack.getCount() : 0;
            text.add(Component.translatable(GUI + "material", i + 1, target.ingredients.get(i).get().getDescription(), count, COST_COUNTS[i])
                    .withStyle(count >= COST_COUNTS[i] ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        text.add(Component.translatable(GUI + "consume").withStyle(ChatFormatting.YELLOW));
    }

    public static final class ArrayItem extends MetaMachineItem {
        public ArrayItem(IMachineBlock block, Properties properties) { super(block, properties); }

        @Override
        public Component getName(ItemStack stack) {
            return Component.translatable(GUI + "name", super.getName(stack), itemStage(stack).name());
        }
    }
}
