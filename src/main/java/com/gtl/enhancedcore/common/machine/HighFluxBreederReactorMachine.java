package com.gtl.enhancedcore.common.machine;

import com.gtl.enhancedcore.common.recipe.ThreadLimitedRecipeLogic;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.gui.TitledMultiblockUIWidget;
import com.gtladd.gtladditions.api.machine.multiblock.GTLAddWorkableElectricParallelHatchMultipleRecipesMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.world.entity.player.Player;

/**
 * 临界增殖反应堆（UHV）：走 GTLAdditions 官方跨配方并行体系，非本模组 IV 隔离订单。
 *
 * <ul>
 *   <li>机器基类 {@link GTLAddWorkableElectricParallelHatchMultipleRecipesMachine}：并行由
 *       <b>并行控制仓</b>提供（{@code getMaxParallel()} 取并行仓当前并行），与用户指定的
 *       「支持并行控制仓」一致；不使用本模组的 IV 超级总成隔离。</li>
 *   <li>跨配方线程固定 {@value #CROSS_RECIPE_THREADS} 条（用户指定），经
 *       {@link ThreadLimitedRecipeLogic#getMultipleThreads()} 生效。
 *       总并行 = 并行仓并行 × 跨配方线程。</li>
 *   <li>配方类型为 GTLCore 的裂变反应堆（{@code GTLRecipeTypes.FISSION_REACTOR_RECIPES}），
 *       在注册端用 {@code .recipeTypes(...)} 声明。</li>
 *   <li>仓室：维护仓、输入/输出仓、并行控制仓、激光靶仓、能源仓；仓室面基础方块为
 *       {@code gtlcore:fission_reactor_casing}（结构谓词见注册端）。</li>
 * </ul>
 */
public final class HighFluxBreederReactorMachine extends GTLAddWorkableElectricParallelHatchMultipleRecipesMachine {

    /** 跨配方线程（用户指定，勿改）。 */
    public static final int CROSS_RECIPE_THREADS = 512;

    public HighFluxBreederReactorMachine(IMachineBlockEntity holder, Object... args) {
        super(holder, args);
    }

    @Override
    public RecipeLogic createRecipeLogic(Object... args) {
        return new FixedThreadRecipeLogic(this);
    }

    /**
     * Keep this distinct logic type so that the stellar independent engine does not also
     * claim these orders. Check combined outputs before paying the batch at setup.
     */
    private static final class FixedThreadRecipeLogic extends ThreadLimitedRecipeLogic {
        private FixedThreadRecipeLogic(GTLAddWorkableElectricParallelHatchMultipleRecipesMachine machine) {
            super(machine, () -> (int) Math.min(Integer.MAX_VALUE,
                    (long) CROSS_RECIPE_THREADS + Math.max(0, machine.getAdditionalThread())));
        }

        @Override
        public void serverTick() {
            tickAddEngine();
        }
    }

    @Override
    public ModularUI createUI(Player player) {
        return TitledMultiblockUIWidget.create(this, player);
    }
}
