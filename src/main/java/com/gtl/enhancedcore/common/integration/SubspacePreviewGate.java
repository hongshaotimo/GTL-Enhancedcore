package com.gtl.enhancedcore.common.integration;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.io.InputStream;
/** The fix1/3.6.10 SubSpace edition is one known incompatible pair. Never claim a future release. */
public final class SubspacePreviewGate {
    private SubspacePreviewGate() {}
    public static final String WIDGET="com.gtladd.gtladditions.mixin.gtlcore.client.PatternPreviewWidgetMixin";
    public static final String ACCESSOR="com.gtladd.gtladditions.mixin.gtlcore.client.PatternPreviewPatternAccessor";
    public static final boolean ACTIVE=detected();
    private static boolean detected(){
        var cl=SubspacePreviewGate.class.getClassLoader();
        return cl.getResource("com/gtladd/gtladditions/common/machine/multiblock/controller/SubspaceCorridorNexusIndustrialArray.class")!=null
            && matches("org.gtlcore.gtlcore.api.gui.PatternPreviewWidget","fedccd118559d0b598a890c4a79589a6b8405652b4785a535ab6e96eeee6c018")
            && matches(WIDGET,"95d6b7fe03fad94b102ec9b063f05a5d57c9b94ea359db975357ca5b443a5132")
            && matches(ACCESSOR,"8fedaef064a585711cfd9b2263e1e820c9b1f42561b7911cc9342ab9a3e29b74");
    }
    private static boolean matches(String cl,String digest) {
        try(InputStream in=SubspacePreviewGate.class.getClassLoader().getResourceAsStream(cl.replace('.','/')+".class")) {
            return in!=null && digest.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes())));
        } catch(Exception e){return false;}
    }
}