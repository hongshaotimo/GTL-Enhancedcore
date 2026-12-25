package com.gtl.enhancedcore.client.config;

import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.client.sky.SkyOptions;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.fml.loading.FMLPaths;

/** Root of the Forge Mods config. Every shortcut shares the existing editor and save path. */
public final class EnhancedConfigScreen extends ConfigPage {
    public EnhancedConfigScreen(Screen parent) { super(parent, "home.title"); }
    static Path directory() { return FMLPaths.CONFIGDIR.get().resolve("GTL-Enhancedcore"); }

    @Override protected void init() {
        super.init();
        int half = (bodyWidth - 6) / 2, right = left + half + 6;
        var sky = SkyOptions.active();
        var state = tr(!sky.enabled() ? "sky.off" : "sky.stage." + sky.scene());
        button(tr("home.sky",state),left,51,bodyWidth, () -> minecraft.setScreen(new SkyOptionsScreen(this)))
                .setTooltip(Tooltip.create(tr("home.sky_hint")));
        button("copy_keys",left,76,half, () -> minecraft.setScreen(new CopyKeysScreen(this)));
        button("home.preview",right,76,half, () -> ConfigFilesScreen.openPreview(this));
        button("all_files",left,126,bodyWidth, () -> minecraft.setScreen(new ConfigFilesScreen(this)));
        button("preview_changelog",left,151,half, () -> ChangelogScreen.open(this));
        button("open_folder",right,151,half, () -> attempt(() -> {
            Files.createDirectories(directory());
            Util.getPlatform().openFile(directory().toFile());
        }));
        button("back",left,height-27,bodyWidth,this::onClose);
    }

    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        super.render(g,x,y,partial);
        section(g,"home.personal",34);
        section(g,"home.files",109);
    }

    private void section(GuiGraphics g,String key,int y) {
        var caption=tr(key);
        g.drawString(font,caption,left+1,y,0xbadcec);
        g.fill(left+font.width(caption)+10,y+4,left+bodyWidth,y+5,0x78688193);
    }
}
