package com.gtl.enhancedcore.common.detection;

import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.WeakHashMap;
import java.util.LinkedHashMap;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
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
 static final WeakHashMap<StructureTierLayout,LinkedHashMap<Integer,CompletableFuture<CensusPlan>>> TIER_CACHE=new WeakHashMap<>();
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
  ensureWorker();
  CompletableFuture<CensusPlan> f;
  try{f=CompletableFuture.supplyAsync(()->build(grid),worker).exceptionally(e->null);}catch(RejectedExecutionException ex){return CompletableFuture.completedFuture(null);}
  CACHE.put(grid,f);return f;
 }
 static void ensureWorker(){
  if(worker==null)worker=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(MAX_PLANS),r->{Thread t=new Thread(r,"GTL structure index");t.setDaemon(true);return t;});
  worker.allowCoreThreadTimeOut(true);
 }
 static CompletableFuture<CensusPlan> tier(CensusTierTarget target,TraceabilityPredicate[][][] grid){
  var layout=target.layout();int from=target.firstStage(),to=target.lastStage(),key=(from<<16)|to;
  var cache=TIER_CACHE.get(layout);if(cache!=null){var hit=cache.get(key);if(hit!=null){if(!hit.isCompletedExceptionally())return hit;cache.remove(key);}}
  // A bounded native-tier cache and the same pure geometry worker used by giant structures.
  if(cache==null){
   if(TIER_CACHE.size()>=MAX_PLANS){var it=TIER_CACHE.entrySet().iterator();while(it.hasNext()){if(it.next().getValue().values().stream().allMatch(CompletableFuture::isDone)){it.remove();break;}}}
   cache=new LinkedHashMap<>();
   if(TIER_CACHE.size()<MAX_PLANS)TIER_CACHE.put(layout,cache);
  }
  if(cache.size()>=MAX_PLANS){var it=cache.entrySet().iterator();while(it.hasNext()){if(it.next().getValue().isDone()){it.remove();break;}}}
  ensureWorker();CompletableFuture<CensusPlan> f;
  try{f=CompletableFuture.supplyAsync(()->buildTier(layout,from,to,grid),worker);}catch(RejectedExecutionException ex){f=CompletableFuture.failedFuture(ex);}
  if(cache.size()<MAX_PLANS)cache.put(key,f);return f;
 }
 static CensusPlan buildTier(StructureTierLayout layout,int from,int to,TraceabilityPredicate[][][] grid){
  long start=System.nanoTime();int w=grid[0][0].length,h=grid[0].length;
  if((long)w*h>Integer.MAX_VALUE)throw new IllegalArgumentException("tier grid too wide");
  var codec=StructureTierLayout.Companion;IntArrayList[] layers=new IntArrayList[grid.length];
  for(int stage=from;stage<=to;stage++)for(int packed:layout.cells(stage)){
   int z=codec.aisle(packed),y=codec.row(packed),x=codec.column(packed);
   if(z<0||z>=grid.length||x<0||x>=w||y<0||y>=h)throw new IllegalStateException("tier cell outside grid");
   if(grid[z][y][x]==null||grid[z][y][x].isAny())throw new IllegalStateException("tier index disagreement");
   if(layers[z]==null)layers[z]=new IntArrayList();layers[z].add(y*w+x);
  }
  int[][] spans=new int[grid.length][];int[] count=new int[grid.length];int ranges=0;
  for(int z=0;z<grid.length;z++){
   if(Thread.currentThread().isInterrupted())throw new IllegalStateException("interrupted");
   if(layers[z]==null){spans[z]=new int[0];continue;}
   var a=layers[z];a.sort(null);int startRange=-1,previous=-2;IntArrayList r=new IntArrayList();
   for(int i=0;i<a.size();i++){
    int flat=a.getInt(i);if(flat==previous)throw new IllegalStateException("duplicate native tier cell");
    if(flat!=previous+1){if(startRange>=0){r.add(startRange);r.add(previous+1);}startRange=flat;}
    previous=flat;
   }
   if(startRange>=0){r.add(startRange);r.add(previous+1);}
   ranges+=r.size()/2;if(ranges>MAX_RANGES)throw new IllegalStateException("tier index too fragmented");
   spans[z]=r.toIntArray();count[z]=a.size();
  }
  return new CensusPlan(w,h,spans,count,System.nanoTime()-start);
 }
 boolean contains(int z,int flat){
  int[] a=spans[z];int lo=0,hi=a.length/2-1;
  while(lo<=hi){int m=(lo+hi)>>>1;int i=m*2;if(flat<a[i])hi=m-1;else if(flat>=a[i+1])lo=m+1;else return true;}
  return false;
 }
 static void reset(){if(worker!=null){worker.shutdownNow();worker=null;}CACHE.clear();TIER_CACHE.clear();}
 static CensusPlan build(TraceabilityPredicate[][][] grid){
  long start=System.nanoTime();int h=grid[0].length,w=grid[0][0].length;
  if(w<=0||h<=0||(long)w*h>Integer.MAX_VALUE)return null;
  int[][] spans=new int[grid.length][];int[] count=new int[grid.length];
  int ranges=0;
  TraceabilityPredicate remembered=null;boolean active=false;
  TraceabilityPredicate[] emptyRow=null;
  for(int z=0;z<grid.length;z++){
   if(Thread.currentThread().isInterrupted())return null;
   var a=new IntArrayList();int startRange=-1,idx=0;
   for(var row:grid[z]){
    // The pattern factory shares immutable rows. A repeated empty row can
    // close a span from the preceding row but contributes no active cells.
    if(row==emptyRow){
     if(startRange>=0){a.add(startRange);a.add(idx);startRange=-1;}
     idx+=row.length;
     continue;
    }
    int before=count[z];
    for(var t:row){
     if(t!=remembered){remembered=t;active=t!=null&&!t.isAny();}
     if(active){if(startRange<0)startRange=idx;count[z]++;}
     else if(startRange>=0){a.add(startRange);a.add(idx);startRange=-1;}
     idx++;
    }
    if(before==count[z])emptyRow=row;
   }
   if(startRange>=0){a.add(startRange);a.add(idx);}
   ranges+=a.size()/2;if(ranges>MAX_RANGES)return null;
   spans[z]=a.toIntArray();
  }
  return new CensusPlan(w,h,spans,count,System.nanoTime()-start);
 }
 long cells(int[] order){long total=0;for(int z:order)total+=count[z];return total;}
}
