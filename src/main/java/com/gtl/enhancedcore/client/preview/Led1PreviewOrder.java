package com.gtl.enhancedcore.client.preview;
import com.gtl.enhancedcore.client.renderer.Led1ScenePass;
public final class Led1PreviewOrder{
 private static final ThreadLocal<Led1ScenePass> PASS=new ThreadLocal<>();
 public static void with(Led1ScenePass p,Runnable draw){var old=PASS.get();PASS.set(p);try{draw.run();}finally{if(old==null)PASS.remove();else PASS.set(old);}}
 public static void before(){var p=PASS.get();if(p!=null)p.led1$beforeGlass();}
}
