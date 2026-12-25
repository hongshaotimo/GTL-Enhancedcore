package com.gtl.enhancedcore.client.config;

import com.gtl.enhancedcore.common.config.*;
import com.gtl.enhancedcore.common.data.machine.InfinitySingularityRecipeLoader;
import com.gtl.enhancedcore.client.AEPinnedKeysStore;
import java.nio.file.Files;
import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;

/** All live files have an editor and an explicit application boundary. State files are labelled separately. */
final class ConfigFilesScreen extends ConfigPage {
    private boolean server;
    private int page, pages;
    ConfigFilesScreen(Screen parent) { super(parent, "all_files"); }

    static void openPreview(ConfigPage parent) {
        parent.attempt(() -> {
            var file = new EditableConfigFile(PreviewLayerConfig.directory().resolve(PreviewLayerConfig.FILE));
            var kind = ConfigCatalog.PREVIEW;
            String text = file.exists() ? file.text() : PreviewLayerConfig.serialize(true);
            net.minecraft.client.Minecraft.getInstance().setScreen(new ConfigRulesScreen(parent,kind,text,result -> {
                kind.validate(result);
                file.save(result);
                PreviewLayerConfig.initialize();
            }));
        });
    }

    @Override protected void init() {
        super.init();
        int half = (bodyWidth - 6) / 2;
        var local = button("home.local", left, 30, half, () -> { server = false; page=0; rebuildWidgets(); });
        local.active=server;
        var remote = button("home.server",left+half+6,30,half, () -> { server=true; page=0; rebuildWidgets(); });
        boolean connected = minecraft.getConnection()!=null;
        remote.active=!server && connected;
        remote.setTooltip(Tooltip.create(tr(connected?"scope_hint":"server_unavailable")));
        var entries=Arrays.stream(ConfigCatalog.values())
                .filter(k -> k!=ConfigCatalog.TIPS && (!server || k.server)).toList();
        int rows=Math.max(1,(height-124)/23);
        pages=Math.max(1,(entries.size()+rows-1)/rows);
        page=Math.min(page,pages-1);
        for(int i=0;i<rows && page*rows+i<entries.size();i++){
            var kind=entries.get(page*rows+i);
            var label=tr(kind.key());
            var path=net.minecraft.network.chat.Component.literal(kind.file).withStyle(net.minecraft.ChatFormatting.GRAY);
            var full=label.copy().append("   ").append(path);
            var entry=button(font.width(full)<bodyWidth-16?full:label, left, 56+i*23,bodyWidth,
                    () -> attempt(() -> open(kind)));
            var tip=path.copy().append("\n").append(tr("effect."+kind.effect)
                    .copy().withStyle(net.minecraft.ChatFormatting.WHITE));
            if (kind == ConfigCatalog.COMMON && !server)
                tip.append("\n").append(tr("home.common_sky").copy().withStyle(net.minecraft.ChatFormatting.AQUA));
            entry.setTooltip(Tooltip.create(tip));
        }
        if (pages > 1) {
            int column=(bodyWidth-62)/2;
            button("previous",left,height-65,column,() -> { page--; rebuildWidgets(); }).active=page>0;
            button("next",left+bodyWidth-column,height-65,column,() -> { page++; rebuildWidgets(); }).active=page+1<pages;
        }
        button("back",left,height-26,bodyWidth,this::onClose);
    }
    private void open(ConfigCatalog kind) throws Exception {
        // A singleplayer world has a real server thread too; never mutate its config on the render thread.
        if (kind.server && (server || minecraft.hasSingleplayerServer())) {
            minecraft.setScreen(new RemoteConfigScreen(this, kind)); return;
        }
        if (kind == ConfigCatalog.COPY_KEYS) { minecraft.setScreen(new CopyKeysScreen(this)); return; }
        if (kind == ConfigCatalog.PREVIEW) { openPreview(this); return; }
        var path = EnhancedConfigScreen.directory().resolve(kind.file);
        if (!Files.exists(path)) {
            String initial = switch (kind) {
                case STARTUP -> StartupConfig.serialize(StartupConfig.defaults());
                case DISMANTLE -> TerminalDismantleConfig.defaultText();
                case GALAXY -> GalaxyConnectionConfig.defaultText();
                case COMMON -> "[claim_replacement_terminal]\nenabled=true\nreplace_interval_ticks=1\n";
                case PINS -> "[]\n";
                case SEEN -> "";
                default -> null;
            };
            if (kind == ConfigCatalog.CHANGELOG) ChangelogConfig.get();
            if (kind == ConfigCatalog.SINGULARITY) InfinitySingularityRecipeLoader.ensureDefaultConfig();
            if (initial != null) ConfigFiles.writeAtomically(path, initial);
        }
        var file = new EditableConfigFile(path);
        TextConfigScreen.Saver saver = text -> {
            kind.validate(text);
            if (kind == ConfigCatalog.SINGULARITY) InfinitySingularityRecipeLoader.validate(text);
            if (kind == ConfigCatalog.PINS) AEPinnedKeysStore.validate(text);
            file.save(text);
            switch (kind) {
                case COMMON -> ServerConfigEditor.applyCommon(text);
                case CHANGELOG -> ChangelogConfig.reload();
                case PINS -> AEPinnedKeysStore.applyEdited(text);
                default -> { }
            }
            notice(tr("saved_effect", tr("effect." + kind.effect)));
        };
        if (kind == ConfigCatalog.STARTUP || kind == ConfigCatalog.COMMON)
            minecraft.setScreen(new ConfigRulesScreen(this, kind, file.text(), saver));
        else minecraft.setScreen(new TextConfigScreen(this, kind.key(), "effect." + kind.effect, file.text(), saver));
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        super.render(g, x, y, partial);
        int half=(bodyWidth-6)/2, start=server ? left+half+6 : left;
        g.fill(start+1,48,start+half-1,50,0xff8ed8e6);
        if (pages>1) g.drawCenteredString(font,(page+1)+" / "+pages,width/2,height-59,0xd1e6f3);
    }
}
