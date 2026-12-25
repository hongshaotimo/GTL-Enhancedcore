package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.OrbitalModel",remap=false)
public abstract class Wfc2ClearanceMixin {
    @Inject(method="samplerAir",at=@At("HEAD"),cancellable=true,require=1)
    private static void wfc2$clearance(@Coerce Object assets,String name,CallbackInfoReturnable<BlockPos[]> ci)throws IOException {
        if (!name.equals("large_fragment_world_collection_machine"))return;
        try(var r=new InputStreamReader(((ResourceProvider)assets).open(GTLEnhancedcore.id("formed_metadata/"+name+".clearance.json")),StandardCharsets.UTF_8)) {
            var obj=JsonParser.parseReader(r).getAsJsonObject();
            var anchor=obj.getAsJsonArray("origin");var cells=obj.getAsJsonArray("cells");
            if(!"WFC-2".equals(obj.get("revision").getAsString())||anchor.size()!=3||anchor.get(0).getAsInt()!=6||anchor.get(1).getAsInt()!=3||anchor.get(2).getAsInt()!=0||cells.size()!=416)
                throw new IOException("Invalid WFC-2 clearance");
            var air=new BlockPos[cells.size()];var seen=new HashSet<BlockPos>();
            for(int i=0;i<air.length;i++) {
                var row=cells.get(i).getAsJsonArray();if(row.size()!=3)throw new IOException("Invalid clearance vector");
                int x=row.get(0).getAsInt(),y=row.get(1).getAsInt(),z=row.get(2).getAsInt();
                air[i]=new BlockPos(x,y,z);
                if(x < -6||x > 6||y < -3||y > 13||z < 0||z > 10||!seen.add(air[i]))throw new IOException("Invalid WFC-2 clearance position");
            }
            ci.setReturnValue(air);
        }
    }
}
