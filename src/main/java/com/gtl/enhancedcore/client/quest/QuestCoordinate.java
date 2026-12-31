package com.gtl.enhancedcore.client.quest;

import dev.ftb.mods.ftblibrary.config.DoubleConfig;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import net.minecraft.network.chat.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.function.Consumer;

/** Only X and Y in FTB's quest, quest link and chapter image editors. */
public final class QuestCoordinate extends DoubleConfig {
    public QuestCoordinate(double min, double max) {
        super(min, max);
    }

    @Override
    protected String formatValue(Double value) {
        return Double.isFinite(value) ? BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
                : super.formatValue(value);
    }

    @Override
    public boolean parse(Consumer<Double> callback, String input) {
        String number = input.strip().replace('。', '.').replace('．', '.').replace('，', '.').replace(',', '.');
        if (number.isEmpty() || number.equals("-") || number.equals("+")
                || number.equals(".") || number.equals("-.") || number.equals("+.")) {
            return okValue(callback, 0d);
        }
        try {
            double value = Double.parseDouble(number);
            return Double.isFinite(value) && value >= min && value <= max && okValue(callback, value);
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    @Override
    public Optional<Double> scrollValue(Double current, boolean up) {
        if (!Double.isFinite(current)) return Optional.empty();
        double next = offset(current, up ? .01 : -.01);
        return next != current && next >= min && next <= max ? Optional.of(next) : Optional.empty();
    }

    public static double offset(double value, double delta) {
        if (delta == 0 || !Double.isFinite(value)) return value;
        return BigDecimal.valueOf(value).add(BigDecimal.valueOf(delta)).doubleValue();
    }

    /** Move the group once on drop. Preserve authored decimal offsets without quantizing to a grid. */
    public static double translate(double value, double origin, double target) {
        if (value == origin) return target;
        if (target == origin || !Double.isFinite(value) || !Double.isFinite(origin) || !Double.isFinite(target))
            return value;
        return BigDecimal.valueOf(value).subtract(BigDecimal.valueOf(origin))
                .add(BigDecimal.valueOf(target)).doubleValue();
    }

    @Override
    public void addInfo(TooltipList list) {
        super.addInfo(list);
        list.add(Component.translatable("gtl_enhancedcore.quest.position.input"));
        list.add(Component.translatable("gtl_enhancedcore.quest.position.snap"));
        list.add(Component.translatable("gtl_enhancedcore.quest.position.keys"));
    }
}
