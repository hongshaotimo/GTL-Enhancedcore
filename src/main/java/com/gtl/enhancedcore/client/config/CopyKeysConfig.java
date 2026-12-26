package com.gtl.enhancedcore.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.config.ConfigFiles;
import com.gtl.enhancedcore.common.config.FileRefresh;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * 「复制 ID / 复制配方」按键功能的开关配置，支持热重载。
 *
 * <p>配置文件 {@code config/GTL-Enhancedcore/copy_keys.json}：
 * <pre>
 * {
 *   "copyItemId": true,     // 按 0 复制悬停物品 ID
 *   "copyFluidId": true,    // 按 0 复制悬停流体 ID（原 mod 没有的功能）
 *   "copyRecipe": true,     // 按 . 复制 JEI 当前配方
 *   "liveGenerateRecipe": true  // 数据包读不到配方时实时生成（覆盖代码生成的配方）
 * }
 * </pre>
 *
 * <p>热重载：{@link #tick()} 每 20 tick 比对文件修改时间，变化即重读；另有
 * {@code /gtlenhancedcore copykeys reload} 与配置界面按钮手动重载。
 * 文件不存在时写出默认值；解析失败保留上一份有效配置并记录原因，不抛异常打断客户端。
 */
public final class CopyKeysConfig {
    private static final String FILE_NAME = "copy_keys.json";

    /** 按 0 复制物品 ID。 */
    private static volatile boolean copyItemId = true;
    /** 按 0 复制流体 ID。 */
    private static volatile boolean copyFluidId = true;
    /** 按 . 复制当前查看的配方。 */
    private static volatile boolean copyRecipe = true;
    /** 数据包原始 JSON 读不到时，用配方对象实时生成 JSON。 */
    private static volatile boolean liveGenerateRecipe = true;

    private record Switches(boolean item, boolean fluid, boolean recipe, boolean live) {}
    private static FileRefresh<Switches> watcher;
    private static long lastCheck;
    private static String error = "";

    private CopyKeysConfig() {}

    public static boolean copyItemId() { return copyItemId; }
    public static boolean copyFluidId() { return copyFluidId; }
    public static boolean copyRecipe() { return copyRecipe; }
    public static boolean liveGenerateRecipe() { return liveGenerateRecipe; }
    public static String error() { return error; }

    public static Path path() {
        return FMLPaths.CONFIGDIR.get().resolve("GTL-Enhancedcore").resolve(FILE_NAME);
    }

    private static FileRefresh<Switches> watcher() {
        if (watcher == null) watcher = new FileRefresh<>(path(), CopyKeysConfig::read, null);
        return watcher;
    }

    /** 每 20 tick 委托 I/O 线程检查一次，客户端只接收已完成的结果。 */
    public static void tick() {
        try {
            Switches loaded = watcher().take();
            if (loaded != null) apply(loaded);
            if (++lastCheck % 20 == 0) watcher.request(Util.ioPool());
        } catch (IOException | RuntimeException failure) {
            String description = failure.toString();
            if (!description.equals(error)) {
                error = description;
                GTLEnhancedcore.LOGGER.error("Cannot hot-reload {}; keeping previous switches", FILE_NAME, failure);
            }
        }
    }

    /** 手动重载（配置界面按钮 / 命令）。 */
    public static void reload() throws IOException {
        Path file = path();
        if (Files.notExists(file)) FileRefresh.createDefault(file, text(true, true, true, true));
        apply(watcher().readNow());
    }

    public static void initialize() {
        try {
            reload();
        } catch (IOException | RuntimeException failure) {
            error = failure.toString();
            GTLEnhancedcore.LOGGER.error("Cannot load {}; using defaults", FILE_NAME, failure);
        }
    }

    private static Switches read(Path file, long size) throws IOException {
        if (size < 0) return new Switches(true, true, true, true);
        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        return new Switches(flag(json, "copyItemId"), flag(json, "copyFluidId"),
                flag(json, "copyRecipe"), flag(json, "liveGenerateRecipe"));
    }

    private static void apply(Switches loaded) {
        copyItemId = loaded.item;
        copyFluidId = loaded.fluid;
        copyRecipe = loaded.recipe;
        liveGenerateRecipe = loaded.live;
        error = "";
    }

    private static boolean flag(JsonObject json, String key) {
        if (!json.has(key)) return true;
        if (json.get(key).isJsonPrimitive()) {
            String value = json.get(key).getAsString();
            if ("true".equalsIgnoreCase(value)) return true;
            if ("false".equalsIgnoreCase(value)) return false;
        }
        throw new IllegalArgumentException(key + " must be true or false");
    }

    /** 写入用户可编辑的开关（配置界面用）；随后立即生效并刷新修改时间戳。 */
    public static void save(boolean item, boolean fluid, boolean recipe, boolean live) throws IOException {
        ConfigFiles.writeAtomically(path(), text(item, fluid, recipe, live));
        apply(new Switches(item, fluid, recipe, live));
        watcher().saved();
    }

    private static String text(boolean item, boolean fluid, boolean recipe, boolean live) {
        // 手写格式化输出：这个文件是给玩家直接编辑的，逐行更易读（并带注释说明每个开关）。
        return "{\n"
                + "  \"_comment\": \"按 0 复制物品/流体 ID，按 . 复制 JEI 当前配方；改完自动热重载，或执行 /gtlenhancedcore copykeys reload\",\n"
                + "  \"copyItemId\": " + item + ",\n"
                + "  \"copyFluidId\": " + fluid + ",\n"
                + "  \"copyRecipe\": " + recipe + ",\n"
                + "  \"liveGenerateRecipe\": " + live + "\n"
                + "}\n";
    }
}
