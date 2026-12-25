package com.gtl.enhancedcore.common.detection;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;

/** ADD's actual paid/active levels, never the terminal's variable-aisle repetition count.
 * The unformed repair target and formed expansion mirror ADD's own autoBuild range.
 * A formed downgraded machine remains valid; its higher unlocked stages are a separate expansion check. */
record CensusTierTarget(StructureTierTrait trait,StructureTierLayout layout,int active,int unlocked,int rawActive,boolean formedAtStart) {
 static CensusTierTarget of(IMultiController c){
  if(!(c.self() instanceof IStructureTierMachine m))return null;
  StructureTierTrait t=m.getStructureTierTrait();StructureTierLayout l=t.getLayout();
  int u=t.getUnlockedTier(),a=t.getStructureTier();
  if(u<l.getMinTier()||u>l.getMaxTier()||a<0||a>u)throw new IllegalStateException("Invalid structure tier state");
  boolean formed=c.isFormed()&&a>=l.getMinTier();
  return new CensusTierTarget(t,l,formed?a:0,u,a,formed);
 }
 boolean expansion(){return formedAtStart&&active<unlocked;}
 boolean onlyFormed(){return formedAtStart&&!expansion();}
 int firstStage(){return expansion()?active+1:0;}
 int lastStage(){return unlocked;}
 boolean stillCurrent(IMultiController c){
  return c.self() instanceof IStructureTierMachine m&&m.getStructureTierTrait()==trait
    &&trait.getUnlockedTier()==unlocked&&trait.getStructureTier()==rawActive
    &&c.isFormed()==formedAtStart;
 }
}
