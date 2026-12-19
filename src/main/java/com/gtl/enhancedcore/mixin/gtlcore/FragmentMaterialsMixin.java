package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.recipe.SpaceRecipeMaterials;
import java.util.function.Supplier;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets = "org.gtlcore.gtlcore.data.recipe.processing.SkyTearsAndGregHeart", remap = false)
public abstract class FragmentMaterialsMixin {
    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/utils/Registries;getItem(Ljava/lang/String;)Lnet/minecraft/world/item/Item;"), require = 3)
    private static String enhancedcore$rocket(String item) { return SpaceRecipeMaterials.resolve(item); }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;notConsumable(Ljava/util/function/Supplier;)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"), require = 5)
    private static Supplier<?> enhancedcore$catalyst(Supplier<?> item) { return SpaceRecipeMaterials.material(item); }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;outputItems(Ljava/util/function/Supplier;I)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"), index = 0, require = 5)
    private static Supplier<?> enhancedcore$stone(Supplier<?> item) { return SpaceRecipeMaterials.material(item); }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/ItemStack;<init>(Lnet/minecraft/world/level/ItemLike;I)V"), index = 0, require = 1)
    private static ItemLike enhancedcore$shard(ItemLike item) { return SpaceRecipeMaterials.material(item); }
}
