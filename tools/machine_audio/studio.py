"""Offline sound design for GTLE. Mono spatial loops. Inputs are this project's new foley reels only."""
from functools import lru_cache
from pathlib import Path
import hashlib
import os
import subprocess

import numpy as np
from scipy import signal, ndimage
from scipy.io import wavfile

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / 'art/machine-sound'
ASSETS = ROOT / 'src/main/resources/assets/gtl_enhancedcore'
FFMPEG = os.getenv('FFMPEG', str(ART / 'bin/ffmpeg.exe'))
SR = 24000
TAU = 2*np.pi

# In and out points avoid the transitions on the newly created effects reels.
CUTS = dict(
    ram=('press', .18, 14.65), rollers=('press',15.58,29.77), spindle=('press',45.4,59.76),
    rods=('thermal',.18,14.76), fire=('thermal',15.45,29.74), slag=('thermal',30.67,44.7),
    blades=('thermal',45.57,59.63), pipe=('wet',.32,14.73), acid=('wet',15.54,29.78),
    steam=('wet',30.37,44.55), impeller=('wet',45.37,59.66),
    coil=('field',.44,16.76), beam=('field',17.38,33.63), lens=('field',34.38,50.68),
    tide=('field',51.62,67.71), pins=('precision',.18,14.78), carriage=('precision',18.35,29.65),
    cabinet=('precision',35.56,44.47), plotter=('precision',46.32,59.61),
    turbine=('power',15.64,29.61), rotor=('power',30.86,44.55), borer=('power',45.54,59.89),
    stone=('grit',.22,16.65), grit=('grit',17.72,33.82), weld=('arcs',.43,12.84),
    induction=('arcs',13.22,25.69), frost=('arcs',26.44,38.62), trail=('arcs',41.03,44.44),
    # Event cuts are intentionally short. A blow's body, ring, latch and return are scored separately.
    anvil=('contacts',2.98,3.73), ring=('contacts',3.795,4.62), bolt=('contacts',15.93,17.4),
    gate=('contacts',12.07,13.66), slide=('contacts',13.35,15.29), vent=('contacts',24,24.9),
    servo=('contacts',36.6,38.76), brake=('contacts',39.55,41.49), tooth=('press',1.12,1.64),
    grip=('press',2.53,3.41), relay=('precision',15.84,17.8), tiny=('precision',2.42,3.01),
    rush=('arcs',39.2,42.9), hiss=('arcs',45.33,47.39), passby=('arcs',48.88,51.89),
    pulse=('arcs',39.18,41.47), corona=('arcs',45.56,47.79), haze=('arcs',41.12,44.1),
    star=('field',34.95,37.85), glint=('field',37.88,39.14), gulf=('field',42.06,45.56),
    bubble=('wet',16.44,17.42), knock=('wet',31.03,32.87),
    chip=('grit',2.67,3.47), sand=('grit',20.3,21.3), shard=('arcs',35.04,35.76)
)


def amp(db):
    return 10**(db/20)


def unit(a):
    return a / max(1.e-9, np.sqrt(np.mean(a*a)))


@lru_cache(None)
def reel(name):
    # No source search outside the nine commissioned, non-musical sound effects.
    (source,) = (ART/'sources'/name).glob('*.wav')
    assert source.with_suffix('.dat').is_file()
    rate, data = wavfile.read(source)
    assert rate == SR*2 and data.dtype == np.int16
    return signal.resample_poly(data.mean(1)/32768, 1, 2)


def cut(label):
    name, a, b = CUTS[label]
    return reel(name)[round(a*SR):round(b*SR)]


def band(x, lo, hi, circular=False):
    hi = min(hi, SR*.47)
    sos = signal.butter(2, (lo, hi), fs=SR, output='sos', btype='bandpass')
    if circular:
        pad = SR//4
        return signal.sosfilt(sos, np.r_[x[-pad:],x])[-x.size:]
    return signal.sosfilt(sos, x)


def length(x, n):
    if n == len(x):
        return x
    # Window the ends before changing speed. Avoid circular ringing into the attack.
    m = min(60,len(x)//16)
    x = x.copy()
    x[:m] *= np.linspace(0, 1, m)
    x[-m:] *= np.linspace(1, 0, m)
    return signal.resample(x, n)


def repeat_cut(x, n, rate, rng):
    """Close a bed with an equal-power overlap, choosing whole cycles to fit the master loop."""
    repeats = max(1, int(np.ceil(n*rate/(len(x)*.923))))
    step = int(round(n/repeats))
    overlap = min(round(.79*SR), int(step*.15))
    size = min(len(x), int((step+overlap)*rate))
    start = int(rng.integers(len(x)-size+1))
    src = length(x[start:start+size],step+overlap)
    t = np.linspace(0, np.pi/2, overlap)
    head, tail = src[:overlap], src[-overlap:]
    # Compensate correlated hum, but do not amplify cancelling partials.
    rho = np.clip(np.mean(unit(head)*unit(tail)), -.43, .99)
    join = (head*np.sin(t)+tail*np.cos(t))/np.sqrt(1+rho*np.sin(2*t))
    period = np.r_[join,src[overlap:step]]
    data = np.tile(period, repeats)
    if len(data) != n:
        data = signal.resample(data,n)
    return np.roll(data, int(rng.integers(n)))


def meter(x):
    """Relative K-weighted power, in dB. Un-gated to keep soft spaces between impulses."""
    high = signal.sosfilt(signal.butter(2, 42, 'highpass', fs=SR, output='sos'),x)
    top = signal.sosfilt(signal.butter(1, 1840, 'highpass', fs=SR, output='sos'),high)
    return float(10*np.log10(np.mean((high+.62*top)**2)+1e-16)-.691)


def smooth_peak(x, seconds):
    return ndimage.maximum_filter1d(np.abs(x), size=int(SR*seconds), mode='wrap')


def master(x, hi, target, room):
    # A short, asymmetric reflection from the casing, separate from the game's spatial panner.
    x = band(x, 44, hi, True)
    early = sum(a*np.roll(x, int(SR*s*room)) for a,s in [
        (.137,.0141),(-.094,.0217),(.083,.0293),(.064,.0431),(-.051,.0613),(.039,.0797)])
    x += band(early,109,3620,True)
    x = unit(x)
    # Broadband low shelf cut for machines that would mask their neighbours with sub-bass.
    bass = band(x,29,103,True)
    x -= bass*.30
    x = x*amp(target-meter(x))
    for _ in range(2):
        g = np.minimum(1,.46/np.maximum(.001,smooth_peak(x,.042)))
        x *= ndimage.uniform_filter1d(g,size=int(SR*.025),mode='wrap')
        x *= amp(min(2,target-meter(x)))
    x = .66*np.tanh(x/.66)
    # Put the Vorbis boundary in a low-slope, low-amplitude region off the strongest action.
    quiet = ndimage.uniform_filter1d(x*x,int(.044*SR),mode='wrap')
    near = int(.28*SR)
    where = np.r_[np.arange(near), np.arange(len(x)-near,len(x))]
    i = where[np.argmin((quiet+1.8*x*x+.45*np.diff(x,append=x[0])**2)[where])]
    x = np.roll(x, -i)
    # The overlap is already continuous. This guard covers the first and last Vorbis windows.
    n = 42
    x[:n] *= np.sin(np.linspace(0,np.pi/2,n))**2
    x[-n:] *= np.sin(np.linspace(np.pi/2,0,n))**2
    assert np.isfinite(x).all() and np.max(abs(x)) < .67
    return x.astype('<f4')


class Mix:
    """Record motion as a closed timeline. Extra events wrap across time zero instead of being clipped."""
    def __init__(self, name, duration):
        self.seed = int(hashlib.sha256(('GTL studio / '+name).encode()).hexdigest()[:15],16)
        self.rng = np.random.default_rng(self.seed)
        self.n = round(duration*SR)
        self.seconds = duration
        self.x = np.zeros(self.n)
        self.t = np.arange(self.n)/self.n
        self.sources = set()

    def layer(self, key, db, speed=1, lo=48, hi=8700, swell=0., count=2):
        self.sources.add(key)
        a = repeat_cut(cut(key), self.n, speed, self.rng)
        a = unit(band(a,lo,hi,True))
        p = self.rng.uniform(0,TAU,3)
        # Slow asymmetrical changes of load, with no free-running LFO at the loop boundary.
        movement = (.62*np.sin(TAU*count*self.t+p[0]) + .27*np.sin(TAU*(count+1)*self.t+p[1])
                    +.11*np.cos(TAU*(count*3+2)*self.t+p[2]))
        self.x += a * amp(db + swell*movement)

    def drive(self, hz, db, style, variation=.4):
        """Gear mesh, blade passing, case vibration or field harmonics of a variable-speed motor."""
        self.sources.add('synthesis/'+style)
        p,q,r = self.rng.uniform(0,TAU,3)
        base = TAU*round(hz*self.seconds)*self.t
        wobble = (np.sin(2*TAU*self.t+p)+.37*np.sin(5*TAU*self.t+q)+.10*np.cos(11*TAU*self.t+r))
        phase = base + variation*wobble*(hz/36)
        levels = {
            'drive': ((1,.72),(2,.36),(3,.22),(7,.12),(13,.064)),
            'mesh': ((1,.44),(2,.52),(4,.27),(11,.19),(12,.12),(23,.058)),
            'fan': ((1,.28),(3,.53),(5,.14),(9,.07)),
            'field': ((1,.55),(2,.35),(3,.16),(5,.091)),
            'glass': ((1,.41),(2,.21),(5,.071),(8,.04)),
            'piston': ((1,.29),(2,.34),(3,.43),(4,.32),(6,.24),(8,.11),(13,.08)),
        }[style]
        a = np.zeros(self.n)
        for k,g in levels:
            a += g*np.sin(k*phase+self.rng.uniform(0,TAU))*(.83+.17*np.sin(TAU*k*self.t+q))
        if style in ('glass','field'):
            a += .27*np.sin(phase*2 + TAU*int(self.seconds*.37)*self.t + p + .43*wobble)
            a += .13*np.sin(phase*3 + TAU*int(self.seconds*.12)*self.t + r + .20*wobble)
        a *= 1+.12*wobble
        self.x += amp(db)*unit(band(a,42,4900,True))

    def air(self, freq, q, db, cycles, depth, drift):
        """Non-pitched air flow through a port with a moving resonant band."""
        self.sources.add('synthesis/flow')
        t = self.t
        mov = (1+np.sin(TAU*cycles*t+self.rng.uniform(0,TAU)+.55*np.sin(TAU*t)))*.5
        air = self.rng.normal(size=self.n)
        low = band(air,freq/q,freq*q,True)
        high = band(air,freq*drift/q,freq*drift*q,True)
        self.x += amp(db)*unit(((1-mov)*low+mov*high)*amp(-depth*(1-mov)))

    def _add(self, x, at):
        pos = round(at*SR) % self.n
        n = min(self.n-pos,x.size)
        self.x[pos:pos+n] += x[:n]
        if n < x.size:
            self.x[:x.size-n] += x[n:]

    def event(self, key, at, db, speed=1., lo=63, hi=6700, tail=0.17):
        self.sources.add(key)
        raw = cut(key)
        a = band(length(raw,round(len(raw)/speed)),lo,hi)
        n = min(int(tail*SR),a.size//3)
        a[-n:] *= np.cos(np.linspace(0,np.pi/2,n))**2
        a[:36] *= np.linspace(0,1,36)
        # Match each one-shot by the energy of its loudest 75 ms.
        peak = np.sqrt(ndimage.uniform_filter1d(a*a,int(SR*.075),mode='constant').max())
        self._add(amp(db)*a/max(1.e-8,peak),at)

    def strike(self, at, hz, db, decay, material):
        """Excite damped, inharmonic modes of a plate or a hollow pressure vessel."""
        self.sources.add('synthesis/'+material)
        rng = self.rng
        ratios = {'steel':(1,2.41,4.19,6.83,10.17,15.31),
                  'glass':(1,2.70,4.78,6.42,9.18,14.32),
                  'case':(1,1.38,2.19,3.48,5.70,8.38),
                  'rock':(1,1.74,2.83,3.96,6.08,11.11)}[material]
        t = np.arange(int(SR*min(3.5,decay*6)))/SR
        a = np.zeros_like(t)
        for i,rat in enumerate(ratios):
            f = hz*rat*rng.uniform(.992,1.008)
            if f>8700: break
            tau = decay/(1.+i*.34)
            # Force drops as the die comes to rest; its pitch also settles.
            phi = f*(t+.00072*(1-np.exp(-102*t)))
            a += (1/(1+i*.58))*np.exp(-t/tau)*np.sin(TAU*phi)
        contact = unit(band(rng.normal(size=t.size),hz,3100 if material=='case' else 6800))
        a += (.71 if material=='rock' else .40)*contact*np.exp(-t*125)
        a *= 1.-np.exp(-t*2800)
        a[-90:] *= np.linspace(1,0,90)
        self._add(a*amp(db),at)

    def flyby(self, closest, duration, hz, db, speed, flicker):
        """An accelerating field crossing a listening position. A continuous Doppler bend,
        moving noise bands and asymmetric trailing wake replace a repeated impact sample."""
        self.sources.add('synthesis/flyby')
        t = np.linspace(-1,1,round(SR*duration))
        near = .16+.12*(1-speed)
        r = np.sqrt(t*t+near*near)
        pitch = np.clip(1/(1+speed*t/r),.42,2.36)
        phase = TAU*hz/SR*np.cumsum(pitch)
        env = (near/r)**1.35 * np.cos(t*np.pi/2)**1.3
        whine = np.sin(phase+.71*np.sin(2.07*phase)) + .31*np.sin(3.13*phase)
        noise = self.rng.normal(size=t.size)
        air = sum(g*unit(band(noise,f*.73,f*1.49))*np.exp(-4.6*np.log2(pitch*h/f)**2)
                  for h,g in [(hz*1.6,1.),(hz*6.3,.33)]
                  for f in np.geomspace(h*.60,h*2.16,5))
        flick = 1+flicker*np.sin(phase*.064)*np.sin(.094*phase+.32)
        self._add(amp(db)*env*flick*(.65*whine+.69*air),closest-duration/2)

    def stepper(self, at, duration, hz, db, steps):
        """A work head moves to a pad, brakes and settles. Microsteps drive its frame."""
        self.sources.add('synthesis/stepper')
        t = np.linspace(0,1,round(duration*SR))
        speed = np.minimum(1,np.minimum(t/.21,(1-t)/.14))
        speed = speed*speed*(3-2*speed)
        a = TAU*steps*np.cumsum(speed)/np.sum(speed)
        phase = TAU/SR*np.cumsum(hz*(.57+.56*speed)+6*np.sin(a))
        arm = np.sin(phase)+.44*np.sin(2*phase+.7*np.sin(a))+.21*np.cos(a*4.11)
        brush = band(self.rng.normal(size=t.size),hz*1.8,hz*5.7)
        self._add(amp(db)*speed*(.76*arm+.58*unit(brush)*(.65+.35*np.sin(a))),at)

    def draw_wire(self, at, duration, hz, db):
        """Friction at a drawing die. The wire tightens, chatters briefly, then goes slack."""
        self.sources.add('synthesis/wire')
        n=round(duration*SR)
        t=np.linspace(0,1,n)
        tension=np.interp(t,[0,.21,.67,.86,.91,1],[.67,.83,1.07,1.15,.73,.5])
        flutter=np.sin(66*t+.92*np.sin(9*t))+.42*np.sin(211*t)
        phase=TAU/SR*np.cumsum(hz*tension*(1+.021*flutter))
        rub=unit(band(self.rng.normal(size=n),hz*.76,hz*4.8))
        die=np.sin(phase)+.33*np.sin(phase*2.08)+.13*np.sin(phase*4.33)
        env=np.interp(t,[0,.08,.51,.79,.87,.91,1],[0,.33,.58,.84,1,.17,0])*(.92+.13*flutter)
        self._add(amp(db)*env*(.55*die+.65*rub),at)

    def sweep(self, at, duration, a, b, db, air, shape=1):
        """A traveling pressure wave or short accelerating feed screw. Endpoints are silent."""
        self.sources.add('synthesis/sweep')
        n = round(duration*SR)
        t = np.linspace(0,1,n)
        phase = TAU/SR*np.cumsum(a*(b/a)**(t*t*(3-2*t)))
        env = np.sin(np.pi*t)**shape
        tone = np.sin(phase)+.27*np.sin(phase*2+.65*np.sin(TAU*t))+.14*np.sin(phase*3)
        noise = self.rng.normal(size=n)
        s1 = unit(band(noise,max(40,a*.63),a*2.5))
        s2 = unit(band(noise,max(40,b*.63),b*2.5))
        self._add(env*amp(db)*((1-air)*tone+air*(s1*(1-t)+s2*t)),at)


def encode(x):
    cmd = [FFMPEG, '-nostdin', '-v','error','-f','f32le','-ac','1','-ar',str(SR),'-i','-',
           '-map_metadata','-1','-fflags','+bitexact','-flags:a','+bitexact',
           '-c:a','libvorbis','-q:a','4','-f','ogg','-']
    return subprocess.run(cmd,input=x.tobytes(),capture_output=True,check=True).stdout


def decode(data):
    cmd = [FFMPEG,'-nostdin','-v','error','-i','-','-f','f32le','-']
    return np.frombuffer(subprocess.run(cmd,input=data,capture_output=True,check=True).stdout,'<f4')
