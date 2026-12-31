package com.gtl.enhancedcore.common.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.GsonBuilder;
import com.gtl.enhancedcore.GTLEnhancedcore;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 更新公告配置（GTL-Enhancedcore，2026-09-02）。
 *
 * 单独一份 JSON 配置：{@code config/GTL-Enhancedcore/changelog.json}，与 common.toml 分开，
 * 因为公告是长文本 + 多段结构，TOML 表达起来很难看，且整合包作者每版都要改这一处。
 *
 * <p>结构示例（首次启动生成当前整合包的默认公告）：
 * <pre>
 * {
 *   "enabled": true,          // 总开关
 *   "version": "1.1",         // 公告版本号；改了它，"不再提示"的记录自动失效，公告会重新弹一次
 *   "title": "GregTech Leisure-增强版：1.1",
 *   "sections": [             // 分段；每段一个小标题 + 若干行
 *     { "heading": "问题修复", "lines": ["...", "..."] }
 *   ]
 * }
 * </pre>
 *
 * <p>"不再提示" 记录写在 {@code config/GTL-Enhancedcore/changelog_seen.txt}（存的是版本号），
 * 不写进本配置，避免玩家点了按钮就把整合包作者的配置文件改脏。
 */
public final class ChangelogConfig {

    private static final Path CONFIG_FILE = FMLPaths.CONFIGDIR.get()
            .resolve("GTL-Enhancedcore").resolve("changelog.json");
    private static final Path SEEN_FILE = FMLPaths.CONFIGDIR.get()
            .resolve("GTL-Enhancedcore").resolve("changelog_seen.txt");

    /** 写出默认配置用的格式化 Gson（不转义中文）。 */
    private static final com.google.gson.Gson GSON = new GsonBuilder()
            .setPrettyPrinting().disableHtmlEscaping().create();

    private static ChangelogConfig loaded;

    private final boolean enabled;
    private final String version;
    private final String title;
    private final List<Section> sections;

    private ChangelogConfig(boolean enabled, String version, String title, List<Section> sections) {
        this.enabled = enabled;
        this.version = version;
        this.title = title;
        this.sections = sections;
    }

    /** 公告一段：小标题 + 正文行。 */
    public record Section(String heading, List<String> lines) {}

    public boolean isEnabled() {
        return this.enabled;
    }

    public String getVersion() {
        return this.version;
    }

    public String getTitle() {
        return this.title;
    }

    public List<Section> getSections() {
        return this.sections;
    }

    /** 公告是否有实际内容（标题或任意一段非空）。 */
    public boolean hasContent() {
        if (!this.title.isBlank()) {
            return true;
        }
        for (Section section : this.sections) {
            if (!section.heading().isBlank() || !section.lines().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** 读取配置（懒加载并缓存）；文件不存在时写出 1.1 示例。 */
    public static ChangelogConfig get() {
        if (loaded == null) {
            loaded = load();
        }
        return loaded;
    }

    /** Called after a validated in-game edit; the next announcement uses the current file. */
    public static void reload() {
        loaded = load();
    }

    /** 是否该在本次启动弹出公告：总开关开 + 有内容 + 当前版本未被"不再提示"。 */
    public static boolean shouldShow() {
        ChangelogConfig config = get();
        if (!config.isEnabled() || !config.hasContent()) {
            return false;
        }
        return !config.getVersion().equals(readSeenVersion());
    }

    /** 记录"不再提示"：把当前公告版本号写入 seen 文件。 */
    public static void markSeen() {
        ChangelogConfig config = get();
        try {
            Files.createDirectories(SEEN_FILE.getParent());
            ConfigFiles.writeAtomically(SEEN_FILE, config.getVersion());
        } catch (IOException exception) {
            GTLEnhancedcore.LOGGER.error("[Changelog] 写入不再提示标记失败: {}", SEEN_FILE, exception);
        }
    }

    private static String readSeenVersion() {
        try {
            if (Files.exists(SEEN_FILE)) {
                return Files.readString(SEEN_FILE, StandardCharsets.UTF_8).trim();
            }
        } catch (IOException exception) {
            GTLEnhancedcore.LOGGER.error("[Changelog] 读取不再提示标记失败: {}", SEEN_FILE, exception);
        }
        return "";
    }

    private static ChangelogConfig load() {
        try {
            if (!Files.exists(CONFIG_FILE)) {
                writeDefault();
                return defaults();
            }
            JsonObject root = JsonParser.parseString(
                    Files.readString(CONFIG_FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            boolean enabled = !root.has("enabled") || root.get("enabled").getAsBoolean();
            String version = root.has("version") ? root.get("version").getAsString() : "";
            String title = root.has("title") ? root.get("title").getAsString() : "";
            List<Section> sections = new ArrayList<>();
            if (root.has("sections")) {
                for (JsonElement element : root.getAsJsonArray("sections")) {
                    JsonObject object = element.getAsJsonObject();
                    String heading = object.has("heading") ? object.get("heading").getAsString() : "";
                    List<String> lines = new ArrayList<>();
                    if (object.has("lines")) {
                        for (JsonElement line : object.getAsJsonArray("lines")) {
                            lines.add(line.getAsString());
                        }
                    }
                    sections.add(new Section(heading, Collections.unmodifiableList(lines)));
                }
            }
            return new ChangelogConfig(enabled, version, title, Collections.unmodifiableList(sections));
        } catch (Exception exception) {
            GTLEnhancedcore.LOGGER.error("[Changelog] 读取 {} 失败，改用内置示例", CONFIG_FILE, exception);
            return defaults();
        }
    }

    private static void writeDefault() {
        try {
            Files.createDirectories(CONFIG_FILE.getParent());
            ConfigFiles.writeAtomically(CONFIG_FILE, toJson(defaults()));
            GTLEnhancedcore.LOGGER.info("[Changelog] 已生成默认更新公告配置: {}", CONFIG_FILE);
        } catch (IOException exception) {
            GTLEnhancedcore.LOGGER.error("[Changelog] 生成默认配置失败: {}", CONFIG_FILE, exception);
        }
    }

    private static String toJson(ChangelogConfig config) {
        JsonObject root = new JsonObject();
        root.addProperty("enabled", config.isEnabled());
        root.addProperty("version", config.getVersion());
        root.addProperty("title", config.getTitle());
        JsonArray sections = new JsonArray();
        for (Section section : config.getSections()) {
            JsonObject object = new JsonObject();
            object.addProperty("heading", section.heading());
            JsonArray lines = new JsonArray();
            for (String line : section.lines()) {
                lines.add(line);
            }
            object.add("lines", lines);
            sections.add(object);
        }
        root.add("sections", sections);
        return GSON.toJson(root);
    }

    /** 4.4 正式版，外置配置缺失时使用。 */
    private static ChangelogConfig defaults() {
        List<Section> sections = List.of(
                new Section("更新公告", List.of()),
                new Section("【一、问题修复】", List.of("• 修复电力高炉等本地跨配方线程机器在不同配方的最低炉温均已满足时仍无法同批加工的问题，同时优化已安装线程仓且未锁定配方的机器对新订单的检查，避免后续到达的配方长时间等待。",
                        "• 修复普通太空电梯的新旧实体模型重复绘制的问题，成型、解体及 JEI 结构预览均不再绘制旧模型，不影响太空电梯 MKII。",
                        "• 修复超维度等离子锻炉在高安培激光供电时无法充分超频的问题，保持三种配方表的正常超频规则及供电不足保护；修复连接星璇号时配方运行但未实际扣除无线电网能源的问题，确保能耗显示、结算与实际扣除一致。",
                        "• 修复终极终端仓室配置中带全机数量限制的可替换线圈被错误填满的问题；自动搭建按结构实际要求选择合法线圈位置，保留已安装的合规线圈，不改变其他仓室及线圈数量规则。",
                        "• 修复 JEI 样板来源查询无法识别 GTLCore 无线网络绑定工具所绑定的 ME 网络，以及 AE 菜单网络查询异常的问题，正确显示当前有权限网络中的样板供应器、样板总成及对应位置和槽位。",
                        "• 修复超级样板总成和超级增广输出总成连续遇到多种 ME 网络无法接收的物料时，后续物料也一直积压的问题。暂时无法入网的物料留在总成内等待重试，其他物料可继续输出。",
                        "• 修复样板总成进入休眠后，更换样板或手动退料只尝试一次的问题。普通和超级样板总成在 ME 网络恢复接收后会继续退料，无需重新开机。",
                        "• 修复普通样板总成和超级样板总成在匹配配方、扣料和输出时可能混用同种流体不同 NBT 标签的问题。增广 ME 输出总成和超级增广输出总成也会保留产出流体的标签。",
                        "• 修复增广 ME 输出总成及其异步型号在待输出数量超过 64 位有符号整数上限后，列表中的数量不再增长的问题。",
                        "• 修复样板总成剪切工具可能把样板粘贴到总成未开放槽位的问题。粘贴时只计算已开放且可用的空位，空位不足时保留原剪贴记录。",
                        "• 修复超级样板总成还有待输出物料时，可能被误判为空闲并允许绑定 IV 订单或剪切的问题。使用样板打包胶带时，若有订单未完成、物料未退回或镜像未解绑，会保留总成并提示具体原因。",
                        "• 修复超级样板总成使用退料按钮时可能绕过 IV 订单处理的问题。未完成的订单按原取消规则处理，暂时退不回的物料继续保留。",
                        "• 修复核心更新后木化工厂和中子漩涡合成配方加载时的无效材料报错，原有合成消耗不变。",
                        "• 修复部分合金没有对应流体时，水的来源提示中误列合金冶炼炉的问题。",
                        "• 修复大量流体无法存入 ME 网络时，同一输出总成内的物品也要长时间等待的问题。物品盘写满时，新到的流体同样可以优先尝试入网。",
                        "• 修复增广 ME 输出总成回传物料时，若缓存被清空又放入同种物料，可能把新放入的部分一起扣除的问题。",
                        "• 修复客户端启动加载贴图和模型时，同时注册渲染器可能导致游戏崩溃的问题。",
                        "• 修复部分多方块机器（包括密藏之匣、IV 工厂）使用自适配能源输入仓时，若机器区块先于供能终端加载，重新进入游戏后可能长期停留在 ULV、无法供电的问题。终端恢复在线后自动重新识别实际电压与电流，无需拆放能源仓；断网、无绑定或余额不足时仍拒绝供电。",
                        "• 进一步修复大型采矿机（EV、IV、LuV）及洁净室使用自适配能源输入仓时，重新载入后本机独立能源缓存未随终端恢复而更新的问题。合法供电恢复后重新计算原有电压、采矿超频与洁净室能源能力，无需拆放能源仓。")),
                new Section("【二、物品添加】", List.of()),
                new Section("【三、功能更新】", List.of("• 优化终极终端的自适配仓室配置：支持饰品栏直接携带的网络配置闪存，并按玩家及仓室类型记住已选择的网络，重复搭建和重新进入存档后无需再次选择。放置时仍会校验闪存、网络绑定及授权，记忆可重新配置或清除。",
                        "• ME 矿石处理中心新增“退回并拉黑”和“全部退回并拉黑”：可将选中原矿或本机全部实存原矿退回已绑定的 ME 网络并禁止再次拉取；网络未连接或容量不足时，未退回的矿物保留在本机等待重试。",
                        "• 结构升级页支持从已绑定的 AE 网络补齐背包材料，也可按当前等级的实际缺口直接下合成订单；现货和已有同类订单不会重复下单。合成品回到 AE 后可再次补料，解锁与升级条件不变。",
                        "• 私人维度创建器支持单机和服务器玩家自行选择园区或自定义地皮，创建后即可进入。单机无需重启客户端，服务器无需管理员预先设置模板，每位玩家仍可拥有一个独立维度。",
                        "• 新放置的 GT 多方块主控首次成型时会按需临时加载缺失区块，成型后自动为队伍圈地。主控正常强加载，功能部件区块保持方块运算，纯结构区块仅驻留。可在 FTB 圈地地图查看分级标记，拆机后保留领地和手动强加载。结构外的供电和 AE 网络仍需单独加载。",
                        "• GTLCore 更新至 1.2.3.4-fix2。超级增广输出总成适配新版输出列表，可查看 ME 网络状态及待输出的物品、流体和数量，保留原有传输上限设置。",
                        "• 标签显示元件的白名单和黑名单支持从 JEI 拖入物品或流体，选择对应标签后即可用于过滤。",
                        "• 无限物品磁盘和高速无限磁盘适配新版大容量存取。仅查询库存或模拟存取时，不会创建新的磁盘记录。",
                        "• 优化多方块机器查找配方和样板总成筛选可用槽位的过程，减少临时内存占用，保留原有配方匹配顺序及跨配方类型并行规则。",
                        "• 优化样板生成器批量填仓、批量修改编程电路、样板剪切与粘贴，以及超级样板总成整理。一次处理多张样板时，减少对整个仓室的重复刷新。",
                        "• AE2 合成状态界面新增订单全链路追踪，自动标记异常订单和受影响的物料。点击标记可查看受阻工序、缺料数量和停机原因，直接打开对应的主控或样板总成界面，也可传送至机器旁。遇到配方循环时可逐步查看涉及的样板，区分正常回流、缺少启动材料和工序互相等待。",
                        "• ME 终端和无线吞吐量监控终端新增“查看物料去向”功能，可查看哪些订单和机器占用了物品或流体，统计近期产量、消耗量及主要来源，并设置低库存和预计耗尽提醒。即使库存为零，也可从 JEI 选中物料，开启“追踪下一次取料”，查看取料方和实际取走的数量。",
                        "• 机器主控新增“实际并行”分析，可查看本批 AE 派单数量、各线程占用的并行数及供电情况，区分配方限制、原料不足、多个任务分摊并行和订单收尾等情况。缺料时可查看具体缺口，ME 生产测试仪还可查看近一分钟内限制并行的主要原因。",
                        "• 机器主控新增“运行记录”，可查看机器运行率，故障恢复后仍能回看当时的配方、实际并行、加工进度、受阻原因和持续时间，并可跳转至关联的 AE 订单。ME 生产测试仪新增“近期异常”排行，可按停机时长、故障次数或最近发生时间排序。单个任务受阻时，若其他线程仍在工作，不计入整机停机时间。",
                        "• 优化大型 ME 网络的存储盘检查。写入时跳过类型不匹配的普通盘，优先查找已有同种物料的盘时减少重复模拟提取。存储优先级和分区设置保持不变。",
                        "• ME 网络恢复接收后，同一网络上积压大量物料的总成会分批回传，减轻集中写入时的卡顿。每台总成的传输上限不变，大量积压可能需要更长时间才能清空。",
                        "• 优化普通样板总成和超级样板总成的批量配方查找。超级样板总成一次读取同槽的物品和流体。IV 隔离订单先按产物筛选配方，再核对原料、催化剂和数量，同时减少批量估算剩余时间的开销。",
                        "• 优化多层工厂内大量多方块机器同时启停时的结构检查。外壳亮灭时跳过无关楼层，拆装方块仍会正常检查结构。",
                        "• 减少批量保存样板槽位和空催化剂储罐时的临时内存占用，降低大型工厂存档时的负担。")),
                new Section("【项目说明与支持】", List.of("增强版的开发开销我一个人有点扛不住了。有余力、愿意支持后续开发的朋友，可以来这里：",
                        "https://afdian.com/a/hstmdpg",
                        "本项目是 GregTech Leisure 的非官方二改。赞助仅用于支持增强版的维护、测试和原创开发。原版及第三方内容归各自作者。")));
        return new ChangelogConfig(true, "4.4", "GregTech Leisure 增强版 4.4", sections);
    }
}
