package com.gtl.enhancedcore.audit;

import com.google.gson.Gson;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.io.*;
import java.util.zip.GZIPOutputStream;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.config.DoubleConfig;
import dev.ftb.mods.ftblibrary.config.ui.EditStringConfigOverlay;
import dev.ftb.mods.ftblibrary.ui.ScreenWrapper;
import dev.ftb.mods.ftblibrary.ui.TextBox;
import dev.ftb.mods.ftblibrary.ui.input.Key;
import dev.ftb.mods.ftblibrary.ui.input.KeyModifiers;
import dev.ftb.mods.ftblibrary.ui.input.MouseButton;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestButton;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestPanel;
import dev.ftb.mods.ftbquests.net.EditObjectMessage;
import dev.ftb.mods.ftbquests.net.ForceSaveMessage;
import dev.ftb.mods.ftbquests.net.ToggleEditingModeMessage;
import net.minecraft.client.gui.GuiGraphics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("enhancedcore_audit")
public final class ChapterBookClientChecks {
    private List<String> requests;
    private int index;
    private static final String WORLD = "chapter-render";
    private boolean created, done;
    private int ticks;
    private QuestScreen book;
    private java.util.concurrent.CompletableFuture<Void> loading;
    private int frame;
    private int readyTicks, previewErrors;
    private boolean openedEditor;

    public ChapterBookClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.chapters.audit")) return;
        var mc = Minecraft.getInstance();
        Path root = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(root.resolve("chapters.marker"))) return;
        try {
            if (!created) {
                if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
                if (Files.exists(root.resolve("saves").resolve(WORLD))) throw new IllegalStateException("Fresh world required");
                created = true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,
                        Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261218L,false,false),r -> r.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.player == null || mc.getOverlay() != null || ClientQuestFile.INSTANCE == null) return;
            var file = ClientQuestFile.INSTANCE;
            if (++ticks < 45) return;
            if (requests == null) {
                requests = Files.readAllLines(root.resolve("chapters.txt"));
                var items = new TreeMap<String, String>();
                ForgeRegistries.ITEMS.forEach(item -> items.put(ForgeRegistries.ITEMS.getKey(item).toString(),
                        item.getDescription().getString()));
                Files.writeString(root.resolve("items.json"), new Gson().toJson(items));
            }
            if (index == requests.size()) {
                done = true;
                Files.writeString(root.resolve("chapters.json"),new Gson().toJson(Map.of(
                        "status", previewErrors == 0 ? "PASS" : "FAIL", "checked", index, "previewErrors", previewErrors)));
                mc.stop();
                return;
            }
            String[] parts = requests.get(index).split(" ");
            if (parts[0].equals("edit_xy")) {
                testPlacement(mc, root, file, parts);
                return;
            }
            if (parts[0].contains(":")) {
                export(root,parts[0]);
                index++;
                return;
            }
            if (loading != null) {
                if (!loading.isDone()) return;
                loading.join();
                loading = null;
                book = null;
            }
            if (parts[0].equals("viewport")) {
                var window = mc.getWindow();
                int width = Integer.parseInt(parts[1]), height = Integer.parseInt(parts[2]);
                int scale = Integer.parseInt(parts[3]);
                if (frame == 0) {
                    mc.options.guiScale().set(scale);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(window.getWindow(), width, height);
                    org.lwjgl.glfw.GLFW.glfwPollEvents();
                    mc.resizeDisplay();
                }
                if (++frame < 12) return;
                if (window.getWidth() != width || window.getHeight() != height || window.getGuiScale() != scale)
                    throw new IllegalStateException("Chapter test viewport mismatch");
                frame = 0;
                index++;
                return;
            }
            if (parts[0].equals("texts")) {
                var strings = new LinkedHashMap<String, Object>();
                var widths = new LinkedHashMap<String, Object>();
                var glyphs = new TreeMap<String, Integer>();
                for (var line : Files.readAllLines(root.resolve("quest-ids.txt"))) {
                    var quest = Objects.requireNonNull(file.getQuest(Long.parseLong(line, 16)), line);
                    var sub = quest.getSubtitle();
                    var body = quest.getDescription().stream().map(c -> c.getString()).toList();
                    strings.put(line, List.of(quest.getTitle().getString(), sub == null ? "" : sub.getString(), body));
                    var rows = new ArrayList<List<Integer>>();
                    for (String paragraph : body) {
                        var lengths = new ArrayList<Integer>();
                        for (String row : paragraph.split("\\n", -1)) {
                            lengths.add(mc.font.width(row));
                            row.codePoints().forEach(cp -> glyphs.computeIfAbsent(Character.toString(cp), mc.font::width));
                        }
                        rows.add(lengths);
                    }
                    widths.put(line, rows);
                }
                String locale = mc.getLanguageManager().getSelected();
                Files.writeString(root.resolve(locale + "-quests.json"), new Gson().toJson(strings));
                Files.writeString(root.resolve(locale + "-widths.json"), new Gson().toJson(widths));
                Files.writeString(root.resolve(locale + "-glyphs.json"), new Gson().toJson(glyphs));
                index++;
                return;
            }
            if (parts[0].equals("recipes")) {
                var ingredients = new TreeMap<String, Object>();
                for (var recipe : mc.level.getRecipeManager().getRecipes()) {
                    if (!(recipe instanceof GTRecipe gt)) continue;
                    for (var output : gt.getOutputContents(ItemRecipeCapability.CAP)) {
                        var stacks = ItemRecipeCapability.CAP.of(output.content).getItems();
                        if (stacks.length == 0) continue;
                        var name = Objects.toString(ForgeRegistries.ITEMS.getKey(stacks[0].getItem()));
                        if (!name.startsWith("sgjourney:") && !name.equals("minecraft:command_block")
                                && !name.equals("gtl_enhancedcore:causality_terminal")) continue;
                        var inputs = new ArrayList<String>();
                        for (var input : gt.getInputContents(ItemRecipeCapability.CAP)) {
                            var choices = ItemRecipeCapability.CAP.of(input.content).getItems();
                            if (choices.length > 0) inputs.add(ForgeRegistries.ITEMS.getKey(choices[0].getItem())
                                    + " x" + choices[0].getCount());
                        }
                        ingredients.put(name + " " + recipe.getId(), inputs);
                    }
                }
                Files.writeString(root.resolve("gate-recipes.json"), new Gson().toJson(ingredients));
                index++;
                return;
            }
            if (parts[0].equals("ingredients")) {
                recipeExamples(mc, root);
                index++;
                return;
            }
            if (parts[0].equals("vanilla") || parts[0].equals("english") || parts[0].equals("contrast")) {
                if (parts[0].equals("vanilla")) {
                    var packs = mc.getResourcePackRepository();
                    packs.setSelected(packs.getSelectedIds().stream().filter(id -> !id.startsWith("file/")).toList());
                } else if (parts[0].equals("contrast")) {
                    var packs = mc.getResourcePackRepository();
                    packs.reload();
                    var selected = new ArrayList<>(packs.getSelectedIds());
                    selected.add("file/quest-check");
                    packs.setSelected(selected);
                    if (!packs.getSelectedIds().contains("file/quest-check"))
                        throw new IllegalStateException("Missing test resource pack");
                } else {
                    mc.getLanguageManager().setSelected("en_us");
                }
                loading = mc.reloadResourcePacks();
                index++;
                return;
            }
            if (book == null) book = ClientQuestFile.openGui();
            if (frame == 1 && book.isViewingQuest()) book.closeQuest();
            if (frame == 3) book.selectChapter(file.getChapterOrThrow(Long.parseLong(parts[1],16)));
            if (frame == 5) book.addZoom((Integer.parseInt(parts[2])-book.getZoom())/4.0);
            if (frame == 7) {
                if (parts[3].equals("native")) {
                    book.questPanel.resetScroll();
                    file.getChapterOrThrow(Long.parseLong(parts[1],16)).getAutofocus().ifPresent(book::scrollTo);
                } else {
                    book.questPanel.scrollTo(Double.parseDouble(parts[3]), Double.parseDouble(parts[4]));
                }
            }
            if (frame == 12 && Files.exists(root.resolve("measure-centers.marker"))) {
                measureCenters(book, root, parts[0]);
            }
            boolean preview = parts.length == 6 && parts[5].contains(":");
            if (frame == 12 && parts.length > 5 && !preview) {
                var quest = Objects.requireNonNull(file.getQuest(Long.parseLong(parts[5], 16)));
                book.viewQuest(quest);
                Files.writeString(root.resolve("quest-text.txt"), parts[0]+" "+quest.getTitle().getString()+" "
                        + quest.getDescription().stream().map(c -> c.getString()).toList()+"\n",
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            }
            frame++;
            if (preview) {
                if (frame < 13) return;
                // A valid chapter and a screenshot can both exist when only the fallback item was drawn.
                // Await this specific machine, including after the atlas has been reloaded.
                var type = Class.forName("com.gtl.enhancedcore.client.preview.QuestMachinePreview");
                var cache = (Map<?, ?>) field(type, null, "CACHE");
                var mesh = cache.get(new ResourceLocation(parts[5]));
                if (mesh == null && frame < 450) return;
                if (++readyTicks < 3) return;
                int vertices = mesh == null ? 0 : (int) field(mesh.getClass(), mesh, "count");
                int total = (int) field(type, null, "vertices");
                boolean pass = vertices > 0 && total >= vertices && total <= 262_144 && cache.size() <= 6;
                if (!pass) previewErrors++;
                Files.writeString(root.resolve("previews.tsv"),
                        String.join("\t", parts[0], parts[5], ""+vertices, ""+total, ""+cache.size(), ""+frame,
                                pass ? "PASS" : "FAIL") + "\n",
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                readyTicks = 0;
            }
            if (preview || frame == 39) {
                frame = 0;
                shot(mc,parts[0]);
                index++;
            }
        } catch (Throwable ex) {
            done = true;
            ex.printStackTrace();
            mc.stop();
        }
    }

    private static void measureCenters(QuestScreen screen, Path root, String tag) throws IOException {
        var xs = new HashMap<Double, Integer>();
        var ys = new HashMap<Double, Integer>();
        int count = 0;
        for (var widget : screen.questPanel.getWidgets()) {
            if (!(widget instanceof QuestButton button)) continue;
            var position = button.getPosition();
            int x = button.posX * 2 + button.width, y = button.posY * 2 + button.height;
            if (xs.getOrDefault(position.x(), x) != x || ys.getOrDefault(position.y(), y) != y) {
                throw new IllegalStateException("Unequal widget centers at " + tag + " " + position);
            }
            xs.put(position.x(), x);
            ys.put(position.y(), y);
            count++;
        }
        if (count == 0) throw new IllegalStateException("Empty chapter " + tag);
        Files.writeString(root.resolve("centers.tsv"), tag + "\t" + screen.getZoom() + "\t" + count
                + "\t" + xs.size() + "\t" + ys.size() + "\n", java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND);
    }

    private static DoubleConfig coordinate(ConfigGroup root, String key) {
        for (var value : root.getValues()) {
            if (key.equals(value.id) && value instanceof DoubleConfig option) return option;
        }
        for (var child : root.getSubgroups()) {
            var found = coordinate(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private void typeCoordinate(DoubleConfig option, String input, String scrolled) throws Exception {
        var accepted = new boolean[1];
        var dialog = new EditStringConfigOverlay<>(book, option, ok -> accepted[0] = ok);
        book.pushModalPanel(dialog);
        var box = (TextBox) field(EditStringConfigOverlay.class, dialog, "textBox");
        box.setFocused(true);
        box.setCursorPosition(box.getText().length());
        box.setSelectionPos(0);
        for (char c : input.toCharArray()) box.charTyped(c, KeyModifiers.NONE);
        if (!input.equals(box.getText()) || !box.mouseScrolled(1) || !scrolled.equals(box.getText())
                || !box.mouseScrolled(-1) || !input.equals(box.getText()))
            throw new IllegalStateException("FTB decimal input/scroll failed: " + box.getText() + " for " + input);
        box.onEnterPressed();
        if (!accepted[0] || option.getValue() != Double.parseDouble(input))
            throw new IllegalStateException("FTB did not accept " + input);
        option.applyValue();
    }

    // Only invoked for an explicit edit_xy request in the new, marker-guarded chapter-render world.
    // Supply a node with neighbours on both axes, inside the viewport.
    private void testPlacement(Minecraft mc, Path root, ClientQuestFile file, String[] parts) throws Exception {
        var node = file.getQuest(Long.parseUnsignedLong(parts[1], 16));
        double x = Double.parseDouble(parts[2]), y = Double.parseDouble(parts[3]);
        var otherNode = parts.length == 7 ? file.getQuest(Long.parseUnsignedLong(parts[4], 16)) : null;
        int finish = otherNode == null ? 96 : 144;
        var trace = root.resolve("edit-xy.tsv");
        int step = frame++;
        if (step == 0) {
            openedEditor = !file.canEdit();
            if (openedEditor) new ToggleEditingModeMessage().sendToServer();
        }
        if (step < 16) return;
        if (step > finish) {
            if (step < finish + 15) return;
            if (file.canEdit() == openedEditor) throw new IllegalStateException("Unexpected final editing mode");
            index++;
            frame = 0;
            book = null;
            return;
        }
        if (!file.canEdit()) throw new IllegalStateException("Missing FTB editor permission");
        if (mc.screen instanceof ScreenWrapper wrapper && wrapper.getGui() instanceof QuestScreen current) book = current;
        else book = ClientQuestFile.openGui();
        if (step == 16) book.selectChapter(node.getChapter());
        if (step == 20) book.addZoom((23 - book.getZoom()) / 4d);
        if (step == 24) book.questPanel.scrollTo(x + 1.5, y + 1);
        if (step == 32) {
            if (node.getX() != x || node.getY() != y) throw new IllegalStateException("Unexpected original position");
            var group = new ConfigGroup("ftbquests");
            node.fillConfigGroup(node.createSubGroup(group));
            var horizontal = Objects.requireNonNull(coordinate(group, "x"));
            var vertical = Objects.requireNonNull(coordinate(group, "y"));
            if (Double.parseDouble(horizontal.getStringForGUI().getString()) != x
                    || Double.parseDouble(vertical.getStringForGUI().getString()) != y
                    || horizontal.parse(null, "NaN") || vertical.parse(null, "Infinity")
                    || horizontal.scrollValue(-4.8125, true).orElseThrow() != -4.8025
                    || vertical.scrollValue(-0.7538, false).orElseThrow() != -0.7638)
                throw new IllegalStateException("Decimal coordinate editor failed");
            typeCoordinate(horizontal, "-4.8125", "-4.8025");
            typeCoordinate(vertical, "-0.7538", "-0.7438");
            Files.writeString(trace, "input\t" + horizontal.getValue() + "\t" + vertical.getValue() + "\tFTB+scroll\n");
            new EditObjectMessage(node).sendToServer();
        }
        if (step == 45 || step == 64 || step == 96) {
            var server = Objects.requireNonNull(mc.getSingleplayerServer());
            var remote = server.submit(() -> {
                var other = dev.ftb.mods.ftbquests.quest.ServerQuestFile.INSTANCE.getQuest(node.getId());
                return List.of(other.getX(), other.getY());
            }).join();
            var expected = step == 45 ? List.of(-4.8125, -0.7538)
                    : step == 64 ? List.of(-4.8025, -0.7538) : List.of(x, y);
            Files.writeString(trace, step + "\t" + node.getX() + "\t" + node.getY() + "\t" + remote + "\n",
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            if (!remote.equals(expected) || !remote.equals(List.of(node.getX(), node.getY())))
                throw new IllegalStateException("Unexpected coordinate at step " + step + ": " + remote);
            if (step == 45) new ForceSaveMessage().sendToServer();
        }
        if (step == 54) {
            book.toggleSelected(node);
            if (!book.keyPressed(new Key(262, 0, 3))) throw new IllegalStateException("Ctrl+Shift+Right not handled");
        }
        if (otherNode != null && step == 97) {
            if (!book.getSelectedQuests().isEmpty()) throw new IllegalStateException("Selection after drop");
            book.toggleSelected(node);
            book.toggleSelected(otherNode);
            if (!book.keyPressed(new Key(262, 0, 2))) throw new IllegalStateException("Ctrl+Right not handled");
        }
        if (otherNode != null && (step == 110 || step == 144)) {
            double x2 = Double.parseDouble(parts[5]), y2 = Double.parseDouble(parts[6]);
            var dx = step == 110 ? java.math.BigDecimal.valueOf(.1) : java.math.BigDecimal.ZERO;
            var expected = List.of(java.math.BigDecimal.valueOf(x).add(dx).doubleValue(), y,
                    java.math.BigDecimal.valueOf(x2).add(dx).doubleValue(), y2);
            var local = List.of(node.getX(), node.getY(), otherNode.getX(), otherNode.getY());
            var remote = Objects.requireNonNull(mc.getSingleplayerServer()).submit(() -> {
                var server = dev.ftb.mods.ftbquests.quest.ServerQuestFile.INSTANCE;
                var left = server.getQuest(node.getId());
                var right = server.getQuest(otherNode.getId());
                return List.of(left.getX(), left.getY(), right.getX(), right.getY());
            }).join();
            Files.writeString(trace, "group-" + step + "\t" + local + "\t" + remote + "\n",
                    java.nio.file.StandardOpenOption.APPEND);
            if (!expected.equals(local) || !expected.equals(remote))
                throw new IllegalStateException("Group placement at step " + step + " expected " + expected);
        }
        if (step == 67 || step == 114) {
            book.selectChapter(node.getChapter());
            book.questPanel.scrollTo(x + 1.5, y + 1);
            book.initiateMoving(node);
            if (step == 114) book.toggleSelected(otherNode);
        }
        if (step == 78 || step == 125) {
            var panel = book.questPanel;
            double stride = book.getQuestButtonSpacing() + book.getQuestButtonSize();
            int mx = (int) Math.round(panel.getX() - panel.getScrollX() +
                    (x - (double) field(QuestPanel.class, panel, "questMinX")) * stride) + 1;
            int my = (int) Math.round(panel.getY() - panel.getScrollY() +
                    (y - (double) field(QuestPanel.class, panel, "questMinY")) * stride) - 1;
            var gui = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            Objects.requireNonNull(mc.screen).render(gui, mx, my, 0);
            gui.flush();
            var method = QuestScreen.class.getDeclaredMethod("getSnappedXY");
            method.setAccessible(true);
            var paste = (com.mojang.datafixers.util.Pair<?, ?>) method.invoke(book);
            double gx = (double) field(QuestPanel.class, panel, "questX");
            double gy = (double) field(QuestPanel.class, panel, "questY");
            Files.writeString(trace, "ghost\t" + gx + "\t" + gy + "\t" + paste + "\n",
                    java.nio.file.StandardOpenOption.APPEND);
            if (gx != x || gy != y || !paste.getFirst().equals(x) || !paste.getSecond().equals(y)
                    || !panel.mousePressed(MouseButton.LEFT)) throw new IllegalStateException("Placement failed " + paste);
        }
        if (step == finish) {
            new ForceSaveMessage().sendToServer();
            if (openedEditor) new ToggleEditingModeMessage().sendToServer();
        }
    }

    private static Object field(Class<?> type, Object instance, String name) throws ReflectiveOperationException {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }

    private static void export(Path root, String id) throws Exception {
        var key = new ResourceLocation(id);
        if (!(GTRegistries.MACHINES.get(key) instanceof MultiblockMachineDefinition definition)) return;
        try {
            long start = System.nanoTime();
            var shapes = definition.getMatchingShapes();
            if (shapes.isEmpty()) return;
            var cells = shapes.get(0).getBlocks();
            double elapsed = (System.nanoTime()-start)/1e6;
            int w=cells.length,h=cells[0].length,d=cells[0][0].length;
            var palette = new LinkedHashMap<String,Integer>();
            int count=0;
            try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(
                    root.resolve(key.getPath()+".cells.gz"))))) {
                out.writeInt(w); out.writeInt(h); out.writeInt(d);
                for (var column:cells) for (var row:column) for (var entry:row) {
                    if (entry==null || entry.getBlockState().isAir()) { out.writeShort(0); continue; }
                    count++;
                    out.writeShort(palette.computeIfAbsent(BlockStateParser.serialize(entry.getBlockState()), k->palette.size()+1));
                }
                out.writeInt(palette.size());
                for (String state:palette.keySet()) out.writeUTF(state);
            }
            Files.writeString(root.resolve("shapes.txt"),id+" "+w+"x"+h+"x"+d+" "+count+" "+palette.size()+" "+elapsed+"\n",java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
        } catch (RuntimeException failure) {
            System.err.println("Unavailable chapter shape "+id+" "+failure);
        }
    }

    // Read the synced recipes instead of inferring costs from a similarly named machine.
    // Examples show the first accepted stack. A tool/catalyst is never counted as a consumed input.
    private static void recipeExamples(Minecraft mc, Path root) throws IOException {
        var requested = new HashSet<>(Files.readAllLines(root.resolve("recipe-focus.txt")));
        var records = new TreeMap<String, Object>();
        for (var recipe : mc.level.getRecipeManager().getRecipes()) {
            var inputs = new ArrayList<String>();
            var outputs = new ArrayList<String>();
            long power = 0;
            int ticks = 0;
            if (recipe instanceof GTRecipe gt) {
                for (var c : gt.getOutputContents(ItemRecipeCapability.CAP)) {
                    var stacks = ItemRecipeCapability.CAP.of(c.content).getItems();
                    if (stacks.length != 0) outputs.add(example(stacks[0]) + " @" + c.chance);
                }
                for (var c : gt.getOutputContents(FluidRecipeCapability.CAP)) {
                    var fluid = FluidRecipeCapability.CAP.of(c.content);
                    var stacks = fluid.getStacks();
                    if (stacks.length > 0) outputs.add(BuiltInRegistries.FLUID.getKey(stacks[0].getFluid())
                            + " " + fluid.getAmount() + "mB @" + c.chance);
                }
                if (outputs.stream().noneMatch(out -> requested.contains(out.substring(0, out.indexOf(' '))))) continue;
                power = RecipeHelper.getInputEUt(gt);
                ticks = gt.duration;
                for (var c : gt.getInputContents(ItemRecipeCapability.CAP)) {
                    var stacks = ItemRecipeCapability.CAP.of(c.content).getItems();
                    if (stacks.length != 0) inputs.add(example(stacks[0]) + (c.chance == 0 ? " keep" : ""));
                }
                for (var c : gt.getInputContents(FluidRecipeCapability.CAP)) {
                    var fluid = FluidRecipeCapability.CAP.of(c.content);
                    var stacks = fluid.getStacks();
                    if (stacks.length > 0) inputs.add(BuiltInRegistries.FLUID.getKey(stacks[0].getFluid())
                            + " " + fluid.getAmount() + "mB" + (c.chance == 0 ? " keep" : ""));
                }
            } else if (recipe instanceof net.minecraft.world.item.crafting.CraftingRecipe crafting) {
                var result = crafting.getResultItem(mc.level.registryAccess());
                if (result.isEmpty() || !requested.contains(BuiltInRegistries.ITEM.getKey(result.getItem()).toString())) continue;
                outputs.add(example(result));
                for (var item : crafting.getIngredients()) {
                    if (item.getItems().length > 0) inputs.add(example(item.getItems()[0]));
                }
            } else continue;
            records.put(recipe.getId().toString(), List.of(inputs, outputs, power, ticks));
        }
        Files.writeString(root.resolve("recipe-examples.json"), new Gson().toJson(records));
    }

    private static String example(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()) + " " + stack.getCount()
                + (stack.hasTag() ? " " + stack.getTag() : "");
    }

    private static void shot(Minecraft mc, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(name + ".png"));
        }
    }
}
