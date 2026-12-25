package com.gtl.enhancedcore.common.machine.ore;

import java.util.random.RandomGenerator;

/** Exact binomial splitting for large GT batches. Work scales logarithmically with the parallel count. */
final class OreRolls {
    private OreRolls() {}
    static long hits(RandomGenerator rng,long n,double p) {
        if(n<=0 || p<=0)return 0;
        if(p>=1)return n;
        if(p>.5)return n-hits(rng,n,1-p);
        if(n*p<24){
            long count=0;
            double log=Math.log1p(-p);
            while(n>0){
                double skip=Math.floor(Math.log1p(-rng.nextDouble())/log);
                if(skip>=n)break;
                n-=(long)skip+1;count++;
            }
            return count;
        }
        // The kth order statistic of n uniform trials has law Beta(k,n+1-k).
        long k=n/2;
        double a=gamma(rng,k),b=gamma(rng,n+1-k),pivot=a/(a+b);
        return p<pivot?hits(rng,k-1,p/pivot):k+hits(rng,n-k,(p-pivot)/(1-pivot));
    }
    private static double gamma(RandomGenerator r,long shape) {
        double d=shape-1d/3, c=1/Math.sqrt(9*d);
        while(true) {
            double x=r.nextGaussian(),v=1+c*x;
            if(v<=0)continue;
            v=v*v*v;
            if(Math.log(r.nextDouble())<x*x*.5+d*(1-v+Math.log(v)))return d*v;
        }
    }
    static long rounded(RandomGenerator r,long amount,int percent) {
        long rem=(amount%100)*percent;
        return Math.addExact(Math.multiplyExact(amount/100,percent),rem/100+(rem%100!=0&&r.nextInt(100)<rem%100?1:0));
    }
}
