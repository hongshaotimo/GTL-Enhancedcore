package com.gtl.enhancedcore.mixin.lcp;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import com.gtl.enhancedcore.common.structure.GtlMegastructurePatterns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=GtlMegastructurePatterns.class,remap=false)
public abstract class Lcp1ManifestMixin {
 @Inject(method="readManifest",at=@At("RETURN"),require=1)
 private static void lcp1$ownManifest(CallbackInfoReturnable<JsonObject> ci){
    var whole=ci.getReturnValue();
    try(var in=Lcp1ManifestMixin.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/large_chemical_plant.json")){
      if(in==null)throw new IOException("LCP-1 missing own manifest");
      var entries=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
      var spec=entries.getAsJsonObject("large_chemical_plant");
      if(entries.size()!=1||spec==null||!"gtceu".equals(spec.get("namespace").getAsString())||whole.has("large_chemical_plant"))
        throw new IOException("LCP-1 manifest scope");
      whole.add("large_chemical_plant",spec);
    }catch(IOException ex){throw new UncheckedIOException(ex);}
 }
}
