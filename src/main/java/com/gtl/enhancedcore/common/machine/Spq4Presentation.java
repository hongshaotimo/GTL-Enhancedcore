package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.gtl.enhancedcore.common.structure.Spc21Clock;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.resources.ResourceLocation;

/** Original paid-work hook, now feeding only the verified SPC-2.1 display. */
public final class Spq4Presentation extends MachineTrait {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","super_particle_collider");
    public static final int X=149,Y=5,Z=203,W=299,H=180,D=207;
    private static final String SOURCE="/data/gtl_enhancedcore/structures/gtl/super_particle_collider.pattern.gz";
    private static final String SOURCE_SHA="d342b8a90f28ca52ac1da104a13aa8c44d8e5b577eef9de5312d8427ed9d2777";
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(Spq4Presentation.class);
    private final Spc21Clock clock=new Spc21Clock();

    public interface Access {Spq4Presentation enhanced$spq4Presentation();}
    public Spq4Presentation(WorkableMultiblockMachine m){super(m);}
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    public static boolean target(ResourceLocation id){return ID.equals(id);}
    public static boolean enabled(){return MachineOverrideConfig.current().replaceOriginalStructures()&&Geometry.PRESENT;}
    public static boolean selected(MultiblockControllerMachine m) {
        return target(m.getDefinition().getId())&&enabled()&&StructurePatterns.usesReplacement(m.getDefinition());
    }
    private static final class Geometry {
        static final boolean PRESENT=approved();
        private static boolean approved(){
            try(var in=Spq4Presentation.class.getResourceAsStream(SOURCE)){
                if(in==null)return false;
                var bytes=in.readNBytes(1_048_577);
                return bytes.length<=1_048_576&&SOURCE_SHA.equals(HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(bytes)));
            }catch(IOException|NoSuchAlgorithmException ex){return false;}
        }
    }
    public static Spq4Presentation of(WorkableMultiblockMachine m){return m instanceof Access a?a.enhanced$spq4Presentation():null;}
    public Spc21Clock clock(){return clock;}
    public void formed(){clear();}
    public void clear(){clock.reset();}
    public static void stop(MetaMachine machine){
        if(!(machine instanceof WorkableMultiblockMachine m)||!target(m.getDefinition().getId())
                ||m.getLevel()==null||m.isRemote())return;
        var s=of(m);if(s!=null)s.clock.interrupt(m.getLevel().getGameTime());
    }
    /** This remains downstream of native payment and progress in all registered engines. */
    public static void paidAdvance(MetaMachine machine){
        if(!(machine instanceof WorkableMultiblockMachine m)||!target(m.getDefinition().getId())
                ||m.getLevel()==null||m.isRemote()||!m.isFormed())return;
        var s=of(m);if(s!=null&&selected(m))s.clock.paid(m.getLevel().getGameTime());
    }
}
