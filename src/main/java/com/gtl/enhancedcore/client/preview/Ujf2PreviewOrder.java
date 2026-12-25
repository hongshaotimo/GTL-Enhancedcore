package com.gtl.enhancedcore.client.preview;
import com.gtl.enhancedcore.client.renderer.Ujf2ScenePass;
public final class Ujf2PreviewOrder{
 private static final ThreadLocal<Ujf2ScenePass> PASS=new ThreadLocal<>();
 public static void with(Ujf2ScenePass p,Runnable draw){var old=PASS.get();PASS.set(p);try{draw.run();}finally{if(old==null)PASS.remove();else PASS.set(old);}}
 public static void before(){var p=PASS.get();if(p!=null)p.ujf2$beforeGlass();}
}
