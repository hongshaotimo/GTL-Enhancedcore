"""Original timing, mechanics and resonances. All accents are printed into the spatial loop."""
from studio import Mix, band, master


def cycles(m, events, swing=.04):
    step = m.seconds/events
    for i in range(events):
        yield i, (i+.2 + m.rng.uniform(-swing,swing))*step, step, m.rng.uniform(-1.9,.9)


def hits(m, pattern, count, pitch):
    # A moving component has its own attack, mass, return stroke and soft variations in travel.
    for i,t,d,v in cycles(m,count,.018):
        p = pitch*m.rng.uniform(.963,1.037)
        if pattern in ('press','punch','bend','hammer','forge'):
            heavy = pattern in ('hammer','forge','press')
            down = min(1.45,d*.28)
            t -= d*.115
            m.sweep(t,down,103*p,250*p,v-3,.57,1.4)
            m.event('tooth',t-.045,v-4,1.15*p,120,3800)
            t += down
            m.strike(t,93*p if heavy else 171*p,v+6,.148/p,'case')
            m.event('anvil' if heavy else 'grip',t-.03,v+3,.88*p,65,4000)
            if pattern == 'forge':
                m.event('gate',t-.07,v,.77*p,93,2600)
                m.sweep(t,.87,820*p,84*p,v-2,.81)
                m.event('sand',t+.04,v-6,1.47*p,860,5500)
            if pattern in ('hammer','forge','bend'):
                m.strike(t+.016,325*p,v-1,.30/p,'steel')
                m.event('ring',t+.019,v-5,1.04*p,370,4700)
            m.event('vent',t+min(.5,.14*d),v-6,.70*p,185,4500)
            m.sweep(t+.28*d,d*.19,237*p,90*p,v-3,.61)
            m.event('grip',t+.44*d-.26/p,v-4,1.07*p,103,2750)
        elif pattern == 'stamp':
            m.event('relay',t-.35,v-6,1.35*p)
            for j in range(2+i%3):
                mt=t+j*.18
                m.strike(mt,232*p, v+1-j,.052,'steel')
                m.event('tooth',mt-.15/p,v-j,1.37*p,180,5100)
            m.event('vent',t+.8,v-8,1.42*p)
        elif pattern == 'draw':
            # Pinch rollers, a series of dies at increasing tension, then take-up spool.
            m.strike(t,161*p,v+3,.063,'case')
            m.event('tooth',t-.06,v+1,1.46*p,109,2820)
            m.draw_wire(t+.06,.51*d,(671+42*(i%3))*p,v+1.5)
            for j in range(1+i%3):
                m.strike(t+d*.51+j*.086,378*p+78*j,v-2-j,.061,'steel')
            m.event('grip',t+.48*d,v-2,1.46*p,175,3500)
            m.stepper(t+.58*d,.29*d,152*p,v-1,29+6*(i%3))
        elif pattern in ('cutter','turn','wire','pull','saw'):
            m.sweep(t,d*.52,142*p,550*p,v-3,.74)
            m.sweep(t+d*.21,d*.51,1120*p,375*p,v-6,.86,.6)
            if pattern in ('cutter','saw'):
                m.event('shard',t+.52*d,v-5,.86*p)
                m.strike(t+.59*d,525*p,v-3,.094,'steel')
                m.event('brake',t+.63*d,v-5,1.8*p,110,4100)
            if pattern in ('wire','pull'):
                m.event('tiny',t+.42*d,v-3,1.53*p,133,6300)
                m.event('tooth',t+.66*d,v-3,1.36*p,154,3800)
            if pattern=='turn':
                m.event('servo',t+.31*d,v-7,1.5*p)
        elif pattern == 'reel':
            m.event('bubble',t,v+2,.89*p,155,4950)
            m.stepper(t+.47,1.38,213*p,v-.5,60+8*i)
            for j in range(13):
                m.strike(t+.56+.102*j,297*p,v-4+.25*j,.028,'steel')
            m.event('bubble',t+1.73,v+1,1.42*p,130,4820)
            m.event('tooth',t+2.13,v-4,1.35*p)
            m.sweep(t+2.48,.74,348*p,87*p,v-3,.65)
        elif pattern == 'vacuum':
            m.sweep(t,.43*d,146*p,605*p,v+2,.77)
            m.sweep(t+.24*d,.47*d,563*p,82*p,v+1,.83)
            m.event('vent',t+.72,v-2,.93*p,190,3270)
            for j in range(i%3+1):
                m.event('tooth',t+.38*d+.114*j,v-3+j,1.27*p+.074*j,135,3560)
                m.strike(t+.4*d+.11*j,173*p,v+1-j,.047,'case')
        elif pattern == 'pcb':
            # Index the board. Fetch and place parts in short runs at different pad spacing.
            m.stepper(t-.32,.51,207*p,v-1.5,27)
            m.event('grip',t+.14,v-3,1.61*p,140,2960)
            for j in range(3+i%2):
                at=t+.31+.284*j
                m.stepper(at,.128,p*(392-35*j),v-2,11+j)
                m.strike(at+.123,469*p+21*j,v-1,.025,'steel')
                m.strike(at+.174,192*p,v,.035,'case')
            m.stepper(t+1.59,.61,264*p,v-.5,41)
            m.event('vent',t+1.99,v-7,1.64*p,364,4280)
        elif pattern in ('arm','relay','printer','board','line'):
            # Unequal workpiece sizes: the head makes multiple short moves then changes lanes.
            m.sweep(t,d*.22,270*p,422*p,v-6,.39)
            m.event('servo' if pattern=='arm' else 'relay',t-.05,v-3,p*1.52,106,4600)
            for j in range(1+i%3):
                mt=t+d*(.22+.107*j)
                m.event('tiny',mt,v-2,p*(1.4+.15*j),166,5300)
                m.strike(mt+.044,265*p+j*49,v-4,.024,'case')
            if pattern in ('printer','board'):
                m.stepper(t+.55*d,d*.18,325*p,v-1,25+3*(i%4))
                m.event('shard',t+.48*d,v-7,p*1.36)
            if pattern in ('arm','line'):
                m.event('grip',t+.45*d,v-2,p*1.12)
                m.event('vent',t+.57*d,v-7,p*1.32,180,4400)
        elif pattern in ('crush','wash','screen','drill','chew'):
            if pattern in ('crush','drill','chew'):
                m.event('chip',t,v+1,.72*p)
                m.strike(t+.1,105*p,v+3,.15,'rock')
                m.sweep(t-.36,.61,196*p,65*p,v-.7,.77)
            if pattern in ('screen','wash'):
                m.event('sand',t,v-3,p)
                m.event('bubble' if pattern=='wash' else 'tiny',t+.3*d,v-5,p*1.3)
            for j in range(4+i%7):
                mt = t+m.rng.uniform(.11,.57)*d
                m.strike(mt,m.rng.uniform(166,663)*p,v-m.rng.uniform(2,12),m.rng.uniform(.013,.052),'rock')
        elif pattern in ('valve','quench','flow','tank','bubbles'):
            if pattern in ('valve','quench'):
                m.event('vent',t,v-4,.81*p,184,4200)
                m.event('tooth',t-.15,v-2,1.22*p,130,2850)
                m.sweep(t-.1,d*.35,114*p,665*p,v-4,.89)
            if pattern in ('flow','tank','bubbles'):
                m.event('bubble',t,v-2,1.06*p,125,3850)
                for j in range(3+i%5):
                    z=m.rng.uniform(118,467)*p
                    m.sweep(t+m.rng.uniform(0,d*.5),m.rng.uniform(.035,.12),z,1.75*z,v-m.rng.uniform(3,13),.3,2)
            if pattern in ('flow','quench'):
                m.event('knock',t+.42*d,v-6,1.06*p)
            if pattern == 'tank':
                m.strike(t+.43*d,165*p,v-8,.23,'case')
        elif pattern in ('burn','melt','flame','vent'):
            m.sweep(t-.12,.62*d,65*p,189*p,v-.4,.85,.8)
            if pattern in ('vent','flame'):
                m.event('vent',t+.26*d,v-5,.59*p,215,3680)
            if pattern in ('burn','melt'):
                m.event('sand' if pattern=='burn' else 'bubble',t+.32*d,v-3,.73*p,148,5030)
                for j in range(5):
                    m.strike(t+m.rng.uniform(.13,.92)*d,m.rng.uniform(211,778)*p,v-m.rng.uniform(6,14),.025,'rock')
        elif pattern in ('steam','rack','feed','engine'):
            m.event('vent' if pattern=='steam' else 'grip',t,v-4,p,111,4200)
            m.strike(t+.025,130*p,v+1,.071,'case')
            if pattern=='rack':
                m.event('bolt',t+.23*d,v-3,p,184,4400)
                m.sweep(t+.34*d,.3*d,142*p,87*p,v-1,.77)
            if pattern=='feed':
                m.event('relay',t+.28*d,v-4,1.7*p)
            if pattern=='engine':
                for j in range(2):
                    m.strike(t+.18*(1+j),78*p,v+1,.058,'case')
            m.event('tooth',t+d*.46,v-6,p*1.64,165,3250)
        elif pattern in ('scanner','laser','arc','etch','spark'):
            m.sweep(t,.25*d,293*p,862*p,v-4,.48,1.26)
            m.event('shard',t+.16*d,v-3,p*1.18)
            m.sweep(t+.43*d,.18*d,898*p,337*p,v-6,.39)
            if pattern in ('arc','spark'):
                m.strike(t+.19*d,168*p,v+1,.064,'case')
                m.event('vent',t+.19*d,v-5,1.66*p,480,6500)
            if pattern in ('etch','laser','scanner'):
                m.event('tiny',t+.51*d,v-4,1.52*p)
                m.event('relay',t+.59*d,v-4,1.18*p)
        elif pattern in ('field','ion','swirl','wind','lift'):
            m.sweep(t,.62*d,73*p,216*p,v-2,.73,.72)
            m.sweep(t+d*.36,.57*d,206*p,77*p,v-1,.85)
            if pattern in ('ion','lift'):
                m.event('hiss',t+.24*d,v-9,.80*p,180,3150)
                m.event('shard',t+.40*d,v-6,.8*p)
            if pattern == 'swirl':
                m.event('glint',t+.39*d,v-8,.92*p)
            if pattern == 'wind':
                m.event('vent',t+.44*d,v-10,.59*p,170,2150)
        elif pattern in ('collider','impact','detonate','fusion','pulse','singularity'):
            build = .39*d
            m.sweep(t,build,93*p,376*p,v+1,.67,1.2)
            m.sweep(t+build*.39,build*.66,204*p,601*p,v-4,.76,2.4)
            t += build
            if pattern in ('impact','detonate','singularity'):
                m.strike(t,78*p,v+6,.184,'case')
                m.event('gate' if pattern in ('impact','detonate') else 'anvil',t-.048,v+2,.81*p,65,2150)
            if pattern=='collider':
                # Two accelerated bunches, a very short contact and the wake in the vacuum tube.
                m.flyby(t-.98,.82,255*p,v+1,.44,.25)
                m.flyby(t-.11,1.05,338*p,v+4,.61,.37)
                m.strike(t,82*p,v+8,.21,'case')
                m.event('pulse' if i%2==0 else 'corona',t-.22,v+2,.96*p,132,4430)
                m.event('shard',t+.084,v-4,.88*p)
            if pattern in ('singularity','impact'):
                m.event('grip',t+.14*d,v-3,.74*p)
            if pattern in ('fusion','pulse'):
                m.event('hiss' if i%2==0 else 'shard',t-.18,v-7,.71*p,219,3200)
            m.sweep(t-.09,d*.39,202*p,48*p,v+1,.59,1.7)
        elif pattern in ('orbit','astral','chamber','vortex','gate','clock','halo'):
            if pattern in ('gate','clock','chamber'):
                m.event('bolt' if pattern=='gate' else 'relay',t,v-3,.75*p,153,3890)
                m.strike(t+.37,193*p,v-5,.26,'steel')
            if pattern in ('astral','orbit','clock','halo'):
                m.event('glint',t+.28*d,v-10,1.27*p,155,2950)
                m.event('star' if pattern in ('astral','clock') else 'gulf',t+.33*d,v-9,.88*p,162,2680)
                f=m.rng.uniform(450,740)*p
                m.strike(t+.29*d,f,v-9,.425,'glass')
            if pattern == 'orbit':
                m.flyby(t+.41*d,.63*d,144*p,v+1,.31,.18)
            if pattern == 'astral':
                m.flyby(t+.31*d,.57*d,281*p,v,.34,.15)
                m.sweep(t+.24*d,d*.54,583*p,174*p,v-5,.52,.96)
            if pattern in ('vortex','gate'):
                m.event('rush' if i%2==0 else 'passby',t+.17*d,v-9,.65*p,98,1870)
            m.sweep(t,.64*d,69*p,167*p,v-1,.71,.9)
            m.sweep(t+.46*d,.51*d,201*p,55*p,v-1,.49)
        elif pattern == 'ladle':
            m.sweep(t,.28*d,64*p,258*p,v-.5,.53)
            m.event('tooth',t+.14*d,v-1,.77*p,110,2600)
            m.strike(t+.22*d,121*p,v+2,.22,'case')
            m.sweep(t+.25*d,.48*d,189*p,485*p,v+1,.99,.69)
            m.event('bubble',t+.4*d,v-3,.84*p)
            m.event('sand',t+.51*d,v-5,.64*p,152,4710)
            m.event('vent',t+.67*d,v-5,.76*p,250,4750)
            m.sweep(t+.74*d,.2*d,207*p,80*p,v-2,.49)
        elif pattern == 'ring_field':
            m.sweep(t,d*.7,85*p,293*p,v,.60,.82)
            m.sweep(t+.36*d,d*.62,312*p,83*p,v-.5,.73,.91)
            m.event('shard',t+.42*d,v-7,1.44*p)
            m.event('passby',t+.22*d,v-11,.77*p,102,2800)
        elif pattern == 'wheel':
            m.sweep(t,.51*d,88*p,251*p,v-.5,.54,.81)
            for j in range(3):
                m.strike(t+.23*d+j*.091,136*p+j*17,v+2-j,.11,'case')
                m.event('tooth',t+.25*d+j*.091,v-5,1.39*p,96,3430)
            m.event('bolt',t+.41*d,v-4,.91*p,134,3600)
            m.sweep(t+.55*d,.38*d,226*p,78*p,v-3,.69)
        elif pattern == 'die_cycle':
            # The steel contact comes from the moving ram in game, never from an independent metronome.
            m.sweep(t,d*.59,87*p,164*p,v-2,.70)
            m.sweep(t+d*.51,d*.47,199*p,102*p,v-3,.67)
            m.event('relay',t+.68*d,v-9,1.32*p,130,2900)
        elif pattern == 'none':
            return
        else:
            raise ValueError(pattern)


def render(voice):
    name,duration,material,action,count,body,drive,hz,pitch,room,hi,air=voice
    m=Mix(name,duration)
    for layer in body:
        key,level,speed,lo,lp,*rest=layer
        if key in ('carriage','plotter','pins'):
            level -= 5 if key=='carriage' else 2.5
            lp=min(lp,4560 if material=='precision' else 3750)
        if key=='frost' and material in ('orbital','stellar'):
            level -= 4
            lp=min(lp,3670)
        m.layer(key,level,speed,lo,lp,*rest)
    if drive:
        m.drive(hz,-7 if drive!='glass' else -10,drive,.61 if drive in ('field','glass') else .35)
    m.air(*air)
    hits(m,action,count,pitch)
    if material=='precision':
        m.x -= .35*band(m.x,2200,10700,True)
    # Separate fine, steam, industrial and cosmic headroom. Keep clicks behind speech and BGM.
    target = {'precision':-24.,'industrial':-22.2,'thermal':-22.9,'fluid':-23.4,
              'power':-23.,'orbital':-23.1,'stellar':-22.6,'steam':-23.}[material]
    return master(m.x,hi,target,room), sorted(m.sources)
