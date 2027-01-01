// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.registration.RetiredMachines;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

public final class StructureSchematicExporter {
    private static final long MAX_CELLS = 13000000L;

    private StructureSchematicExporter() {
    }

    public static StructureSchematicExporter.Result exportToDesktop() throws IOException {
        return exportToDesktop(null);
    }

    public static StructureSchematicExporter.Result exportMissingToDesktop() throws IOException {
        Path root = exportRoot();

        Path previous;
        try (Stream<Path> folders = Files.list(root)) {
            previous = folders.filter(x$0 -> Files.isDirectory(x$0))
                .max(Comparator.comparing(path -> path.getFileName().toString()))
                .orElseThrow(() -> new IOException("No previous structure export was found"));
        }

        Path report = previous.resolve("导出清单.txt");
        if (!Files.isRegularFile(report)) {
            throw new IOException("Previous export manifest is missing");
        } else {
            Set<ResourceLocation> targets = new HashSet<>();
            boolean readingSkipped = false;

            for (String line : Files.readAllLines(report)) {
                if (line.equals("未导出的结构：")) {
                    readingSkipped = true;
                } else if (readingSkipped && !line.isBlank()) {
                    Matcher matcher = Pattern.compile("^\\s*([a-z0-9_.-]+:[a-z0-9_./-]+)").matcher(line);
                    if (matcher.find()) {
                        ResourceLocation id = ResourceLocation.tryParse(matcher.group(1));
                        if (id != null) {
                            targets.add(id);
                        }
                    }
                }
            }

            if (targets.isEmpty()) {
                throw new IOException("The previous export has no skipped structures");
            } else {
                return exportToDesktop(targets);
            }
        }
    }

    public static StructureSchematicExporter.Result exportOne(ResourceLocation target) throws IOException {
        return exportToDesktop(Set.of(target));
    }

    private static Path exportRoot() {
        Path desktop = Path.of(System.getProperty("user.home"), "Desktop");
        return Files.isDirectory(desktop) ? desktop.resolve("GTL结构导出") : FMLPaths.GAMEDIR.get().resolve("gtl_structure_exports");
    }

    private static StructureSchematicExporter.Result exportToDesktop(Set<ResourceLocation> targets) throws IOException {
        Path root = exportRoot();
        Files.createDirectories(root);
        Path output = createRunDirectory(root);
        List<StructureSchematicExporter.Exported> exported = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<ResourceLocation> seen = new HashSet<>();

        for (Block block : ForgeRegistries.BLOCKS.getValues()) {
            if (block instanceof IMachineBlock machineBlock
                && machineBlock.getDefinition() instanceof MultiblockMachineDefinition definition
                && seen.add(definition.getId())
                && !AddStructureOwnership.isLegacy(definition.getId())
                && !RetiredMachines.contains(definition.getId().toString())) {
                ResourceLocation id = definition.getId();
                if (targets == null || targets.contains(id)) {
                    try {
                        Supplier<BlockPattern> patternFactory = definition.getPatternFactory();
                        if (patternFactory == null) {
                            skipped.add(id + "\t结构图案工厂为空");
                        } else {
                            BlockPattern pattern = patternFactory.get();
                            if (pattern == null) {
                                skipped.add(id + "\t结构图案为空");
                            } else {
                                int[] repetitions = NativeStructureHollowing.minimumRepetitions(pattern.aisleRepetitions);
                                TraceabilityPredicate[][][] matches = ((BlockPatternAccessor)pattern).gtlEnhancedcore$getBlockMatches();
                                long repeatedDepth = 0L;

                                for (int repetition : repetitions) {
                                    repeatedDepth += repetition;
                                }

                                long estimatedCells = (long)matches[0].length * matches[0][0].length * repeatedDepth;
                                if (estimatedCells > 13000000L) {
                                    skipped.add(id + "\t超出单图上限: " + estimatedCells + " 格");
                                } else {
                                    BlockInfo[][][] preview = pattern.getPreview(repetitions);
                                    StructureSchematicExporter.Dimensions dimensions = dimensions(preview);
                                    if (dimensions.volume() > 13000000L) {
                                        skipped.add(id + "\t超出单图上限: " + dimensions.volume() + " 格");
                                    } else {
                                        String displayName = definition.getBlock().getName().getString();
                                        if (displayName.isBlank() || displayName.startsWith("block.")) {
                                            displayName = fallbackName(id);
                                        }

                                        String safeName = displayName.replaceAll("[\\\\/:*?\"<>|]", "_");
                                        String fileName = safeName + "_" + id.getNamespace() + "__" + id.getPath().replace('/', '_') + ".schem";
                                        writeSchematic(output.resolve(fileName), id, preview, dimensions);
                                        exported.add(new StructureSchematicExporter.Exported(id, displayName, fileName, dimensions));
                                    }
                                }
                            }
                        }
                    } catch (LinkageError | RuntimeException var24) {
                        skipped.add(id + "\t" + var24.getClass().getSimpleName() + ": " + safeMessage(var24));
                    }
                }
            }
        }

        exported.sort(
            Comparator.<StructureSchematicExporter.Exported>comparingLong(itemx -> itemx.dimensions().volume()).thenComparing(itemx -> itemx.id().toString())
        );
        List<String> report = new ArrayList<>();
        report.add("GTL Enhanced 当前注册多方块结构导出");
        report.add("来源：当前运行实例中 GTCEu、GTLCore、GTLAdditions 及 GTL-Enhancedcore 的注册结构");
        report.add("格式：WorldEdit Sponge schematic v2；按当前结构预览的首选方块候选导出；重复结构取最小重复数。");
        report.add("已导出：" + exported.size() + "；未导出：" + skipped.size());
        report.add("");
        report.add("从小到大：");

        for (int i = 0; i < exported.size(); i++) {
            StructureSchematicExporter.Exported item = exported.get(i);
            String rankedName = String.format(Locale.ROOT, "%04d_%s", i + 1, item.fileName());
            Files.move(output.resolve(item.fileName()), output.resolve(rankedName));
            report.add(
                String.format(
                    Locale.ROOT,
                    "%04d\t%s\t%s\t%dx%dx%d\t%d 格\t%s",
                    i + 1,
                    item.displayName(),
                    item.id(),
                    item.dimensions().width(),
                    item.dimensions().height(),
                    item.dimensions().length(),
                    item.dimensions().volume(),
                    rankedName
                )
            );
        }

        if (!skipped.isEmpty()) {
            report.add("");
            report.add("未导出的结构：");
            report.addAll(skipped);
        }

        Files.write(output.resolve("导出清单.txt"), report);
        return new StructureSchematicExporter.Result(output, exported.size(), skipped.size());
    }

    private static Path createRunDirectory(Path root) throws IOException {
        String base = "导出-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        int suffix = 0;

        while (true) {
            Path candidate = root.resolve(suffix == 0 ? base : base + "-" + suffix);

            try {
                return Files.createDirectory(candidate);
            } catch (FileAlreadyExistsException var5) {
                suffix++;
            }
        }
    }

    private static StructureSchematicExporter.Dimensions dimensions(BlockInfo[][][] blocks) throws IOException {
        if (blocks.length != 0 && blocks[0].length != 0 && blocks[0][0].length != 0) {
            int width = blocks.length;
            int height = blocks[0].length;
            int length = blocks[0][0].length;
            long volume = (long)width * height * length;
            if (width <= 32767 && height <= 32767 && length <= 32767 && volume <= 2147483647L) {
                for (BlockInfo[][] plane : blocks) {
                    if (plane.length != height) {
                        throw new IOException("Ragged preview height");
                    }

                    for (BlockInfo[] row : plane) {
                        if (row.length != length) {
                            throw new IOException("Ragged preview length");
                        }
                    }
                }

                return new StructureSchematicExporter.Dimensions(width, height, length, volume);
            } else {
                throw new IOException("Unsupported dimensions");
            }
        } else {
            throw new IOException("Empty preview");
        }
    }

    private static void writeSchematic(Path path, ResourceLocation id, BlockInfo[][][] blocks, StructureSchematicExporter.Dimensions dimensions) throws IOException {
        LinkedHashMap<String, Integer> palette = new LinkedHashMap<>();
        palette.put("minecraft:air", 0);
        ByteArrayOutputStream blockData = new ByteArrayOutputStream((int)dimensions.volume());

        for (int y = 0; y < dimensions.height(); y++) {
            for (int z = 0; z < dimensions.length(); z++) {
                for (int x = 0; x < dimensions.width(); x++) {
                    BlockInfo info = blocks[x][y][z];
                    BlockState state = info == null ? null : info.getBlockState();
                    String stateName = state == null ? "minecraft:air" : stateName(state);
                    writeVarint(blockData, palette.computeIfAbsent(stateName, ignored -> palette.size()));
                }
            }
        }

        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        root.putShort("Width", (short)dimensions.width());
        root.putShort("Height", (short)dimensions.height());
        root.putShort("Length", (short)dimensions.length());
        root.putIntArray("Offset", new int[]{0, 0, 0});
        CompoundTag metadata = new CompoundTag();
        metadata.putString("Name", id.toString());
        root.put("Metadata", metadata);
        CompoundTag encodedPalette = new CompoundTag();
        palette.forEach(encodedPalette::putInt);
        root.put("Palette", encodedPalette);
        root.putInt("PaletteMax", palette.size());
        root.putByteArray("BlockData", blockData.toByteArray());
        ListTag blockEntities = new ListTag();

        for (int y = 0; y < dimensions.height(); y++) {
            for (int z = 0; z < dimensions.length(); z++) {
                for (int x = 0; x < dimensions.width(); x++) {
                    BlockInfo info = blocks[x][y][z];
                    if (info != null && info.hasBlockEntity()) {
                        BlockEntity entity = info.getBlockEntity(new BlockPos(x, y, z));
                        if (entity != null) {
                            blockEntities.add(spongeEntity(entity.saveWithFullMetadata(), x, y, z));
                        }
                    }
                }
            }
        }

        root.put("BlockEntities", blockEntities);
        writeSponge(root, path);
    }

    static CompoundTag spongeEntity(CompoundTag tag, int x, int y, int z) {
        String id = tag.getString("id");
        if (id.isEmpty()) {
            throw new IllegalArgumentException("Missing block entity type");
        } else {
            tag.remove("id");
            tag.remove("x");
            tag.remove("y");
            tag.remove("z");
            tag.putString("Id", id);
            tag.putIntArray("Pos", new int[]{x, y, z});
            return tag;
        }
    }

    static void writeSponge(CompoundTag root, Path path) throws IOException {
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), ".gtl-export-", ".tmp");

        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary))))) {
                out.writeByte(10);
                out.writeUTF("Schematic");
                root.write(out);
            }

            Files.move(temporary, path);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String stateName(BlockState state) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return state.getValues().isEmpty()
            ? blockId.toString()
            : blockId
                + "["
                + state.getValues()
                    .entrySet()
                    .stream()
                    .sorted(Comparator.comparing(entry -> ((Property)entry.getKey()).getName()))
                    .map(entry -> propertyText((Property)entry.getKey(), (Comparable)entry.getValue()))
                    .reduce((left, right) -> left + "," + right)
                    .orElse("")
                + "]";
    }

    private static String propertyText(Property property, Comparable value) {
        return property.getName() + "=" + property.getName(value);
    }

    private static void writeVarint(ByteArrayOutputStream output, int value) {
        while ((value & -128) != 0) {
            output.write(value & 127 | 128);
            value >>>= 7;
        }

        output.write(value);
    }

    private static String safeMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null ? "无详细信息" : message.replace('\n', ' ').replace('\r', ' ');
    }

    private static String fallbackName(ResourceLocation id) {
        if (id.equals(new ResourceLocation("gtceu", "charcoal_pile_igniter"))) {
            return "木炭堆点火器";
        } else if (id.equals(new ResourceLocation("gtladditions", "arcanic_astrograph"))) {
            return "奥术星图";
        } else {
            return id.equals(new ResourceLocation("gtladditions", "heart_of_the_universe")) ? "宇宙之心" : id.getPath();
        }
    }

    private record Dimensions(int width, int height, int length, long volume) {
    }

    private record Exported(ResourceLocation id, String displayName, String fileName, StructureSchematicExporter.Dimensions dimensions) {
    }

    public record Result(Path directory, int exported, int skipped) {
    }
}
