package com.gtl.enhancedcore.client.preview;
import com.gtl.enhancedcore.client.renderer.Coal1ScenePass;
public final class Coal1PreviewOrder{
 private static final ThreadLocal<Coal1ScenePass> PASS=new ThreadLocal<>();
 public static void with(Coal1ScenePass p,Runnable draw){var old=PASS.get();PASS.set(p);try{draw.run();}finally{if(old==null)PASS.remove();else PASS.set(old);}}
 public static void before(){var p=PASS.get();if(p!=null)p.coal1$beforeGlass();}
}
