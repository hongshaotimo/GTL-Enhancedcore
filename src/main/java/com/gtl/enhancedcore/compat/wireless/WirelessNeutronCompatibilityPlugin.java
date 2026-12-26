package com.gtl.enhancedcore.compat.wireless;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** The optional fix only targets the actual upstream methods for which it was verified.
 * Read the original mod resources without loading a Mixin target during bootstrap. */
public final class WirelessNeutronCompatibilityPlugin implements IMixinConfigPlugin {
    private static final Logger LOG=LoggerFactory.getLogger("GTL-Enhancedcore/WirelessNeutron");
    private boolean matched;
    @Override public void onLoad(String pkg) {
        try {
            matched=matches("gtmthings","com/hepdd/gtmthings/common/cover/WirelessEnergyReceiveCover","49af01c95b29f6734c7549888ee8615782c0c15a51b2bedcc59e2800b1fcf6ea")
                && matches("gtlcore","org/gtlcore/gtlcore/mixin/gtmt/WirelessEnergyReceiveCoverMixin","53f9edb4eb14ed8c228c4e7839f92553ff985b9a3f59270d66109a6335d7a288")
                && matches("gtlcore","org/gtlcore/gtlcore/common/machine/multiblock/part/NeutronAcceleratorPartMachine","3f700e433ca33522f02b0bc59469239a2bd25a943c4d9127f801b01ebdf56ce0")
                && matches("gtceu","com/gregtechceu/gtceu/api/machine/trait/NotifiableEnergyContainer","e8eb6ed20d106d1c618c243710f678fb8f3152b680f13a71adc2be38db295d29");
        } catch (Exception | LinkageError e) { matched=false; LOG.warn("Cannot verify upstream neutron wireless signatures",e); }
        LOG.info("Neutron receiver settlement: {} (exact upstream classes)",matched?"enabled":"skipped");
    }
    private static boolean matches(String mod,String name,String expected) throws Exception {
        var list=FMLLoader.getLoadingModList(); if(list==null)return false;
        var info=list.getModFileById(mod);if(info==null)return false;
        var p=info.getFile().findResource((name+".class").split("/"));
        return Files.isRegularFile(p) && expected.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p))));
    }
    @Override public boolean shouldApplyMixin(String target,String mixin){return matched && target.equals("com.hepdd.gtmthings.common.cover.WirelessEnergyReceiveCover");}
    @Override public String getRefMapperConfig(){return null;}
    @Override public void acceptTargets(Set<String> targets,Set<String> other){}
    @Override public List<String> getMixins(){return null;}
    @Override public void preApply(String a,ClassNode b,String c,IMixinInfo d){}
    @Override public void postApply(String a,ClassNode b,String c,IMixinInfo d){}
}