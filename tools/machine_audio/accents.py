"""Short movements driven by the press clocks, independent of the continuously running motors."""
import numpy as np
from studio import Mix, amp, SR, band, meter

# Offsets are in seconds relative to travel reaching the corresponding mechanical stop.
ACCENTS = {
    'stroke': ('press', 1.78), 'lock': ('press', 1.12), 'unload': ('vent', 1.55),
    'crush': ('shock', 2.8), 'intake': ('press', 1.19), 'return': ('lift', 1.57),
}


def action(name):
    m=Mix(name,ACCENTS[name][1])
    if name=='stroke':
        m.strike(.032,96,7,.153,'case')
        m.event('anvil',.008,4,.88,58,2850)
        m.strike(.049,301,1,.228,'steel')
        m.event('grip',.082,-2,.93,134,3500)
        m.event('vent',.38,-5,.74,240,3810)
        m.sweep(.51,.87,212,84,-2,.54)
        m.event('tooth',1.13,-5,1.24,154,3420)
    if name=='lock':
        m.strike(.026,175,4,.08,'steel')
        m.event('tooth',.005,2,1.11,96,3610)
        m.strike(.129,124,5,.10,'case')
        m.sweep(.09,.39,217,78,1,.69)
    if name=='intake':
        m.sweep(.03,.68,67,259,1,.72)
        m.event('tooth',.008,0,.89,100,3470)
        m.event('grip',.32,1,1.24,110,2330)
        m.strike(.61,106,3,.085,'case')
    if name=='unload':
        m.strike(.028,133,2,.09,'case')
        m.event('vent',.096,0,.73,167,3990)
        m.sweep(.024,1.4,178,65,1,.79)
        m.sweep(.38,.89,314,152,-5,.55)
    if name=='crush':
        m.strike(.031,73,7,.33,'case')
        m.event('anvil',.009,3,.72,48,2030)
        m.event('gate',.015,1,.75,69,2410)
        m.strike(.11,138,3,.39,'steel')
        m.sweep(.043,1.84,135,43,1,.46)
        m.event('shard',.37,-7,.67)
        m.sweep(.21,1.89,412,113,-6,.81)
    if name=='return':
        m.event('servo',.014,-1,1.57,155,3740)
        m.sweep(.04,1.21,260,74,0,.44)
        m.event('tooth',.98,-3,1.04)
    # These cues have no periodic boundary or look-ahead bounce.
    x=band(m.x,48,6250)
    x[:75]*=np.linspace(0,1,75)
    end=int(.22*SR)
    x[-end:]*=np.linspace(1,0,end)**2
    x *= min(amp(-21.-meter(x)),.64/np.max(abs(x)))
    return x.astype('<f4'),sorted(m.sources)
