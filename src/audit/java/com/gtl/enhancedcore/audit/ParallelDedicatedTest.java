package com.gtl.enhancedcore.audit;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.chance.boost.ChanceBoostFunction;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import com.gtl.enhancedcore.common.recipe.iv.LongAllocation;
import java.lang.reflect.*;
import java.util.List;
import java.util.Map;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import org.gtlcore.gtlcore.api.recipe.chance.LongChanceLogic;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;

@Mod("enhancedcore_audit")
public final class ParallelDedicatedTest {
    public ParallelDedicatedTest() { MinecraftForge.EVENT_BUS.addListener(this::server); }
    private void protocol() throws Exception {
        var c = Class.forName("com.gtl.enhancedcore.common.parallelcheck.ParallelComponents");
        var wr = c.getDeclaredMethod("write",FriendlyByteBuf.class,Component.class);
        var rd = c.getDeclaredMethod("read",FriendlyByteBuf.class);
        wr.setAccessible(true); rd.setAccessible(true);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            String prefix="gtl_enhancedcore.parallel_check.";
            for (var label:List.of(Component.literal("测试"),Component.translatable(prefix+"headline","123,456",
                    Component.translatable(prefix+"reason.share_orders")),Component.literal("styled").withStyle(net.minecraft.ChatFormatting.GRAY),
                    Component.translatable(prefix+"gap","9,999,999","1,000",Component.translatable(prefix+"mb")))) {
                wr.invoke(null,b,label);
                var restored=(Component)rd.invoke(null,b);
                if(!label.equals(restored)||b.isReadable())throw new AssertionError("roundtrip "+label+" / "+restored);
            }
            wr.invoke(null,b,Component.literal("大".repeat(1400)));
            if(!Component.translatable(prefix+"partial").equals(rd.invoke(null,b)))throw new AssertionError("oversize");
            for (byte[] bad:List.of(new byte[]{0,4,1},new byte[]{0,1,5},new byte[]{0,3,1,0,12})) {
                b.clear(); b.writeBytes(bad);
                try {rd.invoke(null,b);throw new AssertionError("malformed accepted");} catch (InvocationTargetException expected) {
                    if(!(expected.getCause() instanceof RuntimeException)) throw expected;
                }
            }
            var panel=Class.forName("com.gtl.enhancedcore.common.parallelcheck.ParallelPanel");
            var frame=Class.forName(panel.getName()+"$Frame");
            var parse=panel.getDeclaredMethod("readFrame",FriendlyByteBuf.class);
            var send=panel.getDeclaredMethod("writeFrame",FriendlyByteBuf.class,frame);
            parse.setAccessible(true); send.setAccessible(true);
            b.clear();
            b.writeByte(4).writeShort(2).writeBoolean(true).writeInt(0).writeShort(0).writeByte(1);
            b.writeByte(2).writeByte(32);
            wr.invoke(null,b,Component.translatable(prefix+"quantity","16","1,024",Component.translatable(prefix+"mb")));
            b.writeShort(0).writeShort(0); b.writeUtf("minecraft:ice");
            var item=parse.invoke(null,b);
            if(item==null||b.isReadable())throw new AssertionError("frame");
            b.clear();send.invoke(null,b,item);
            if(!item.equals(parse.invoke(null,b)))throw new AssertionError("frame roundtrip");
            int last=b.writerIndex()-1;
            // ADD rows are type icons, valid only as task picks in the thread list.
            b.readerIndex(0); b.setByte(0,2); b.setByte(11,7);
            var admission=parse.invoke(null,b);
            if (admission==null || b.isReadable()) throw new AssertionError("admission frame");
            b.readerIndex(0); b.setByte(0,4);
            if (parse.invoke(null,b)!=null) throw new AssertionError("admission outside threads");
            b.setByte(11,2);
            // Wrong mode, page, unknown controls, incomplete reference, missing target, too many rows,
            // invalid role, unknown action, out-of-bounds row, invalid resource, extra payload.
            for (int[] edit:List.of(new int[]{0,0},new int[]{1,16},new int[]{7,1},new int[]{6,8},new int[]{6,14},
                    new int[]{10,7},new int[]{11,8},new int[]{12,31},new int[]{12,38},new int[]{last,32})) {
                b.readerIndex(0);
                int old=b.getUnsignedByte(edit[0]);
                b.setByte(edit[0],edit[1]);
                if(parse.invoke(null,b)!=null)throw new AssertionError("malformed frame "+java.util.Arrays.toString(edit));
                b.setByte(edit[0],old);
            }
            b.readerIndex(0); b.writeByte(1);
            if(parse.invoke(null,b)!=null)throw new AssertionError("trailing frame");
            System.out.println("[ParallelFrame] round-trip 1, malformed 11 OK, ADD role + wrong context OK");
        } finally {b.release();}
        System.out.println("[ParallelCodec] round-trip 4, oversize, malformed 3 OK");
    }
    // Only when explicitly enabled on the isolated disposable test server. The real machines
    // also exercise the cached chance path. A null cache here selects GTL's random path.
    private void randomTrial(ServerStartedEvent e) {
        if (!Boolean.getBoolean("gtl.parallel.disposableChance")) return;
        if (!e.getServer().isDedicatedServer() || e.getServer().getPlayerCount() != 0)
            throw new AssertionError("dedicated empty test server required");
        var cap = ItemRecipeCapability.CAP;
        var raw = LongIngredient.create(Ingredient.of(Items.APPLE), 1L);
        var entry = new Content(raw, 3700, 10000, 0, null, null);
        var input = List.of(entry);
        var recipe = Map.<com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability<?>,List<Content>>of(cap, input);
        var held = Map.<AEKey,Long>of(AEItemKey.of(Items.APPLE), 1L);
        var proof = new LongAllocation.Proof<AEKey>();
        String[] sequence = new String[2];
        int[] next = new int[2];
        for (int mode=0; mode<2; mode++) {
            GTValues.RNG.setSeed(2026123102L);
            var bits = new StringBuilder(256);
            for (int i=0; i<256; i++) {
                proof.clear();
                if (IvRecipeInputs.maxParallel(recipe, held, Map.of(), 32, mode==0 ? null : proof) != 1
                        || mode==1 && (proof.size()!=1 || !proof.chanced(0))) throw new AssertionError("probability input");
                var result = LongChanceLogic.OR.roll(input, ChanceBoostFunction.NONE, 0, 0, null, 1L, cap);
                bits.append(result == null || result.isEmpty() ? '0' : '1');
            }
            sequence[mode] = bits.toString();
            next[mode] = GTValues.RNG.nextInt();
        }
        if (!sequence[0].equals(sequence[1]) || !sequence[0].contains("00") || !sequence[0].contains("11")
                || next[0] != next[1]) throw new AssertionError("uncached GTL output or RNG state changed");
        System.out.println("[ParallelRandom] PASS seed=2026123102 chance=3700/10000 trials=256 next="+next[0]
                +" hits="+sequence[0].chars().filter(i->i=='1').count()+" sequence="+sequence[0]);
    }
    private void checkMultiplier() throws Exception {
        var hooks = com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic.class.getDeclaredMethods();
        var matched = java.util.Arrays.stream(hooks).filter(m -> m.getName().contains("parallelCheck$copy")).count();
        var recipe = com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder.of(
                new net.minecraft.resources.ResourceLocation("enhancedcore_audit", "fixed_multiplier"),
                com.gregtechceu.gtceu.common.data.GTRecipeTypes.WIREMILL_RECIPES)
                .duration(200).EUt(120).buildRawRecipe();
        var scaled = recipe.copy(org.gtlcore.gtlcore.api.recipe.IAdvancedContentModifier.preciseMultiplier(64),false);
        var read = Class.forName("com.gtl.enhancedcore.common.parallelcheck.OrdinaryParallel")
                .getDeclaredMethod("fixedPower",com.gregtechceu.gtceu.api.recipe.GTRecipe.class);
        read.setAccessible(true);
        long unit=(long)read.invoke(null,recipe), total=(long)read.invoke(null,scaled);
        System.out.println("[ParallelFixed] hooks="+matched+" unit="+unit+" total="+total+" duration="+scaled.duration);
        if (matched!=1 || unit!=120 || total!=7680 || scaled.duration!=200) throw new AssertionError("GT fixed copy");
    }
    private void server(ServerStartedEvent e) {
        try {
            int count = 0;
            for (var path : List.of("parallelcheck.ParallelTab","parallelcheck.ParallelPanel",
                    "parallelcheck.ParallelComponents","parallelcheck.ParallelDirectory",
                    "parallelcheck.ParallelCheckAccess","parallelcheck.ParallelSignals","parallelcheck.ParallelRecord",
                    "parallelcheck.ParallelDecision","parallelcheck.ParallelText","parallelcheck.ParallelSheets",
                    "parallelcheck.OrdinaryParallel","parallelcheck.ParallelEvents","parallelcheck.ParallelQueries",
                    "parallelcheck.ParallelWindow","parallelcheck.MaterialBound","parallelcheck.FaultShortage",
                    "ordertrace.ParallelTrace","productiondiag.DiagnosticQuery","recipe.iv.IvNativeEngine","recipe.iv.IvRecipeLogic",
                    "faulthistory.FaultTab","faulthistory.FaultPanel","faulthistory.FaultSession",
                    "faulthistory.FaultHistoryAccess","production.ProductionNetwork","ordertrace.TraceNetwork",
                    "materialtrace.MaterialTraceAccess","materialtrace.MaterialNetwork","materialtrace.MaterialSessions",
                    "materialtrace.MaterialView")) {
                var c=Class.forName("com.gtl.enhancedcore.common."+path,true,getClass().getClassLoader());
                c.getDeclaredConstructors(); c.getDeclaredFields(); c.getDeclaredMethods(); count++;
            }
            protocol();
            checkMultiplier();
            randomTrial(e);
            System.out.println("[ParallelDedicatedTest] PASS "+count+" initialized classes with server signatures");
        } catch (Throwable t) { System.out.println("[ParallelDedicatedTest] FAIL");t.printStackTrace(); }
    }
}
