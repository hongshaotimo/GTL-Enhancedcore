package com.gtl.enhancedcore.common.world.campus;

import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WaterlilyBlock;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Static scenery with vanilla support rules. No block entity, random growth or scheduled work. */
public final class CampusGardenBlocks {
    public static final String LOTUS = "pond_lotus";
    public static final String LITTER = "fallen_maple_leaves";

    private CampusGardenBlocks() {}

    public static WaterlilyBlock lotus(Properties properties) {
        return new WaterlilyBlock(properties.mapColor(MapColor.PLANT).instabreak().sound(SoundType.LILY_PAD)
                .noOcclusion().noLootTable().pushReaction(PushReaction.DESTROY));
    }

    public static CarpetBlock litter(Properties properties) {
        return new CarpetBlock(properties.mapColor(MapColor.COLOR_ORANGE).instabreak().sound(SoundType.GRASS)
                .noOcclusion().noCollission().noLootTable().pushReaction(PushReaction.DESTROY));
    }
}
