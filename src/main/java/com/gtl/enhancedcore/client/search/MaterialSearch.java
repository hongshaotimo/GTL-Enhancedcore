package com.gtl.enhancedcore.client.search;

import appeng.api.stacks.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Per-language client index. Never install the other language or mutate a component's decomposition. */
public final class MaterialSearch {
    private static Language language;
    private static Map<String,String> other;
    private static final Map<AEKey,PhoneticSearchMatcher.SearchText> names = new LinkedHashMap<>(256,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<AEKey,PhoneticSearchMatcher.SearchText> e) {
            return size()>16384;
        }
    };
    private final PhoneticSearchMatcher[] words;

    public MaterialSearch(String query) {
        if (language != Language.getInstance()) {
            language = Language.getInstance();
            names.clear();
            other = null;
        }
        words = Arrays.stream(query.strip().split("\\s+")).filter(s->!s.isBlank())
                .map(PhoneticSearchMatcher::compile).toArray(PhoneticSearchMatcher[]::new);
    }
    private static String alternate(Component component) {
        String value="";
        if(component.getContents() instanceof TranslatableContents t) {
            if(other==null) {
                var mc=Minecraft.getInstance();
                var manager=mc.getResourceManager();
                String path="lang/"+("zh_cn".equals(mc.options.languageCode)?"en_us":"zh_cn")+".json";
                other=new HashMap<>();
                for(String ns:manager.getNamespaces()) {
                    var id=new net.minecraft.resources.ResourceLocation(ns,path);
                    for(var resource:manager.getResourceStack(id)) {
                        try(var in=resource.open()) {
                            Language.loadFromJson(in,other::put);
                        } catch(java.io.IOException|com.google.gson.JsonParseException ignored) {
                            // The active language and registry ID remain available for malformed add-on dictionaries.
                        }
                    }
                }
            }
            value=other.getOrDefault(t.getKey(),"");
            if(t.getArgs().length>0) {
                var args=Arrays.stream(t.getArgs()).map(o->o instanceof Component c?alternate(c):String.valueOf(o)).toArray();
                try { value=String.format(Locale.ROOT,value,args); }
                catch(IllegalFormatException ignored) { value+=" "+Arrays.toString(args); }
            }
        } else value=component.getContents().visit(Optional::of).orElse("");
        for(var sibling:component.getSiblings()) value+=alternate(sibling);
        return value;
    }
    public static Component display(AEKey key) {
        // AEKey may retain a display component across a language switch.
        return key instanceof AEItemKey item ? item.toStack().getHoverName()
                : key instanceof AEFluidKey fluid ? fluid.getFluid().getFluidType().getDescription(fluid.toStack(1))
                : key.getDisplayName();
    }
    public boolean matches(AEKey key) {
        if(words.length==0)return true;
        var handle=names.computeIfAbsent(key,k->{
            var name=display(k);
            String id=k.getId().toString();
            return PhoneticSearchMatcher.prepare(name.getString()+" "+alternate(name)+" "+id+" "+id.replace('_',' '));
        });
        for(var word:words)if(!word.matches(handle))return false;
        return true;
    }
    public boolean matches(String text) {
        var handle=PhoneticSearchMatcher.prepare(text);
        for(var word:words)if(!word.matches(handle))return false;
        return true;
    }
}
