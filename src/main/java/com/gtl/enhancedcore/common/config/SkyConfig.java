package com.gtl.enhancedcore.common.config;

import net.minecraftforge.common.ForgeConfigSpec;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Part of GTLConfig.COMMON_SPEC. Only the local client consumes these preferences. */
public final class SkyConfig {
    public enum Layer {
        CLOUDS("自绘云层"), HAZE("地表至高空的大气薄雾"), AURORA("极光与极光风暴"),
        STARS("夜空星点"), GALAXY("银河"), METEORS("流星与流星暴"),
        SUN("自绘太阳"), MOON("自绘月亮"), PLANET("环形行星"),
        PORT("星港及文明分支主体"), RING("环带与施工架"), TRAFFIC("巡航舰船"),
        SATELLITES("人造卫星"), SAILS("集能帆阵"), IGNITION("人造恒星"), GATE("星门彼岸的星系"),
        PHENOMENA("随机天象"), ACTIVITIES("文明活动与分支奇观"),
        SHOWS("阶段提升演出"), AUDIO("天象与文明音效"), RESONANCE("天地联动。云层、远雾与露天受光随天象变化，部分光影支持天光反射"),
        DEFENSE("文明应答。星港阶段起，已形成分支的文明会应对碎星潮"),
        ORBITAL_LIGHT("巨构受光。天象与文明活动照亮轨道设施和舰船，凌日时收暗"),
        ORBITAL_TWILIGHT("轨道晨昏。地影随太阳掠过高空设施，文明灯火随当地日照变化");

        public final int bit = 1 << ordinal();
        private final String caption;
        Layer(String caption) { this.caption = caption; }
    }

    public static final String[] PHENOMENA = {"eclipse","comet","nova","conjunction","aurora","lens",
            "meteors","pulsar","prominence","shatter"};
    public static final String[] ACTIVITIES = {"launch","reentry","freight","assembly","train",
            "service","sail","expedition","harvest","visitor"};
    public static final String[] BRANCHES = {"smelt","foundry","homecoming","converge","helix",
            "coronation","survey","beacon","departure"};

    public final ForgeConfigSpec.BooleanValue enabled;
    public final ForgeConfigSpec.IntValue quality, scene, volume;
    public final Map<Layer, ForgeConfigSpec.BooleanValue> layers = new EnumMap<>(Layer.class);
    public final Map<String, ForgeConfigSpec.BooleanValue> events = new LinkedHashMap<>();

    SkyConfig(ForgeConfigSpec.Builder b) {
        b.comment("文明天空。仅本机生效，服务器不下发。光影包自行控制其云层、日月与雾效。").push("civilization_sky");
        enabled = b.comment("总开关。关闭后保留以下选择。").define("enabled",true);
        quality = b.comment("画质 0 轻量，1 标准，2 极致").defineInRange("quality",1,0,2);
        scene = b.comment("观赏进度 -1 跟随队伍，0 至 10 固定阶段").defineInRange("scene",-1,-1,10);
        volume = b.comment("天空音量百分比，同时受主音量与环境音量影响").defineInRange("volume",50,0,100);
        b.push("layers");
        for (Layer layer : Layer.values())
            layers.put(layer,b.comment(layer.caption).define(layer.name().toLowerCase(Locale.ROOT), true));
        b.pop();
        add(b,"phenomena", PHENOMENA, "凌日", "彗星", "超新星", "双月", "极光风暴", "引力透镜",
                "狮火流星暴", "脉冲星", "日冕爆发", "碎星潮");
        add(b,"activities", ACTIVITIES, "发射", "再入", "货运", "吊装", "列车", "检修", "光帆展开", "远征", "恒星采集", "星际访客");
        add(b,"branches", BRANCHES, "星港熔铸", "铸星出坞", "万舰归港", "群镜汇流", "日珥之舞",
                "恒星加冕", "深空测绘", "深空回响", "远征启航");
        b.pop();
    }
    private void add(ForgeConfigSpec.Builder b, String section, String[] ids, String... captions) {
        b.push(section);
        for (int i=0; i<ids.length; i++)
            events.put(ids[i], b.comment(captions[i]).define(ids[i],true));
        b.pop();
    }
}
