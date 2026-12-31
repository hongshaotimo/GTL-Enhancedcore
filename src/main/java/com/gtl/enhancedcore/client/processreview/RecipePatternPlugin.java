package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.gtl.enhancedcore.GTLEnhancedcore;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;
import mezz.jei.api.registration.IAdvancedRegistration;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.CraftingRecipe;

/** Native JEI side buttons reserve their own space next to transfer and bookmark, including paged GT cards. */
@JeiPlugin
public final class RecipePatternPlugin implements IModPlugin, IRecipeButtonControllerFactory {
    @Override public ResourceLocation getPluginUid() { return new ResourceLocation(GTLEnhancedcore.MOD_ID,"recipe_patterns"); }
    @Override public void registerAdvanced(IAdvancedRegistration registration) { registration.addRecipeButtonFactory(this); }
    @Override public <T> IIconButtonController createButtonController(IRecipeLayoutDrawable<T> layout) {
        Object recipe=layout.getRecipe();
        Key key=switch(recipe) {
            case GTRecipeWrapper wrapper -> Key.gt(wrapper.recipe);
            case GTRecipe gt -> Key.gt(gt);
            case CraftingRecipe craft when craft.getId()!=null -> new Key(Kind.CRAFT,"minecraft:crafting",craft.getId().toString());
            default -> Key.UNKNOWN;
        };
        return new Badge(key);
    }

    private record Badge(Key key) implements IIconButtonController, IDrawable {
        @Override public void initState(IButtonState button) { button.setVisible(true); button.setActive(true); button.setIcon(this); }
        @Override public int getWidth() { return 10; }
        @Override public int getHeight() { return 10; }
        @Override public void draw(GuiGraphics g,int x,int y) {
            var result=PatternCards.visible(key);
            int color=switch(result.status()) {
                case PRESENT -> 0xff126245;
                case ABSENT -> 0xff943325;
                case STORED -> 0xff633a96;
                case VERIFY, INCOMPLETE -> 0xff955900;
                case SCANNING -> 0xff20597b;
                default -> 0xff42434a;
            };
            String glyph=switch(result.status()) {
                case PRESENT -> "         #   # # #   #   ";
                case ABSENT -> "  #    #  #####  #    #  ";
                case STORED -> " # #  # #  # #  # #  # # ";
                case VERIFY, INCOMPLETE -> "  #    #    #         #  ";
                case SCANNING -> "##### # #   #   # # #####";
                case UNKNOWN -> " ###     #  ##        #  ";
                default -> "#   # # #   #   # # #   #";
            };
            g.fill(x,y,x+10,y+10,color);
            for (int row=0;row<5;row++) for(int col=0;col<5;col++)
                if (glyph.charAt(5*row+col)=='#') g.fill(x+2+col,y+2+row,x+4+col,y+3+row,0xfff5ffff);
        }
        @Override public void getTooltips(ITooltipBuilder tip) {
            var result=PatternCards.result(key);
            tip.add(PatternCards.status(result.status()).withStyle(ChatFormatting.AQUA));
            tip.add(PatternCards.network().label());
            tip.add(PatternCards.why(result.basis()));
            if (result.basis()!=result.use()) tip.add(PatternCards.why(result.use()));
            tip.add(tr(result.partial()?"net.partial":"net.sources",result.available(),result.sources()));
            tip.add(tr("net.hint").withStyle(ChatFormatting.GRAY));
        }
        @Override public boolean onPress(IJeiUserInput input) {
            if (!input.isSimulate()) {
                var mc=Minecraft.getInstance();
                if (input.getKey().getValue()==1) PatternCards.refresh(true);
                else if (mc.screen!=null) mc.setScreen(new PatternSourceScreen(mc.screen,key));
            }
            return true;
        }
    }
}
