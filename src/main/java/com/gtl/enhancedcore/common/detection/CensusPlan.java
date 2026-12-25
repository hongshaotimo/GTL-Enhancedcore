package com.gtl.enhancedcore.common.detection;

import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Geometry only. The published pattern arrays are immutable after construction;
 * neither this worker nor any completed plan holds a world, controller, or predicate results.
 * Native predicate evaluation remains at each live non-ANY position on the server thread. */
final class CensusPlan {
 static final int MAX_RANGES=1_048_576, MAX_PLANS=8;
 static final WeakHashMap<TraceabilityPredicate[][][],CompletableFuture<CensusPlan>> CACHE=new WeakHashMap<>();
 static ThreadPoolExecutor worker;
 final int width,height;
 final int[][] spans;
 final int[] count;
 final long compiledNanos;
 private CensusPlan(int width,int height,int[][] spans,int[] count,long ns){this.width=width;this.height=height;this.spans=spans;this.count=count;compiledNanos=ns;}
 static CompletableFuture<CensusPlan> request(TraceabilityPredicate[][][] grid){
  var hit=CACHE.get(grid);if(hit!=null)return hit;
  // A running scan may still keep its future when a cached entry is evicted.
  if(CACHE.size()>=MAX_PLANS){var it=CACHE.entrySet().iterator();while(it.hasNext()){if(it.next().getValue().isDone()){it.remove();break;}}}
  if(CACHE.size()>=MAX_PLANS)return CompletableFuture.completedFuture(null);
  if(worker==null)worker=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(MAX_PLANS),r->{Thread t=new Thread(r,"GTL structure index");t.setDaemon(true);return t;});
  worker.allowCoreThreadTimeOut(true);
  CompletableFuture<CensusPlan> f;
  try{f=CompletableFuture.supplyAsync(()->build(grid),worker).exceptionally(e->null);}catch(RejectedExecutionException ex){return CompletableFuture.completedFuture(null);}
  CACHE.put(grid,f);return f;
 }
 static void reset(){if(worker!=null){worker.shutdownNow();worker=null;}CACHE.clear();}
 static CensusPlan build(TraceabilityPredicate[][][] grid){
  long start=System.nanoTime();int h=grid[0].length,w=grid[0][0].length;
  if(w<=0||h<=0||(long)w*h>Integer.MAX_VALUE)return null;
  int[][] spans=new int[grid.length][];int[] count=new int[grid.length];
  int ranges=0;
  TraceabilityPredicate remembered=null;boolean active=false;
  for(int z=0;z<grid.length;z++){
   if(Thread.currentThread().isInterrupted())return null;
   var a=new IntArrayList();int startRange=-1,idx=0;
   for(var row:grid[z]){
    for(var t:row){
     if(t!=remembered){remembered=t;active=t!=null&&!t.isAny();}
     if(active){if(startRange<0)startRange=idx;count[z]++;}
     else if(startRange>=0){a.add(startRange);a.add(idx);startRange=-1;}
     idx++;
    }
   }
   if(startRange>=0){a.add(startRange);a.add(idx);}
   ranges+=a.size()/2;if(ranges>MAX_RANGES)return null;
   spans[z]=a.toIntArray();
  }
  return new CensusPlan(w,h,spans,count,System.nanoTime()-start);
 }
 long cells(int[] order){long total=0;for(int z:order)total+=count[z];return total;}
}
