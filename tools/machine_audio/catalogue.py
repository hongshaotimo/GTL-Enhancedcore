"""Mechanical score. Keys are machine paths or active recipe paths, after voltage removal.

Each line specifies the movement, cycle count, casing pitch, shaft or field frequency,
and foley stems with their level in dB, playback ratio, and cutoff frequencies.
The first name owns the render. Aliases are machines using the same mechanism.
"""
from studio import CUTS

SCORES = {}
ALIASES = {}
TEXT = {}
TAGS = {}
RANGES = {}
SHAPES = {
    # enclosure, bandwidth, port frequency, port Q factor, port level, motion depth, port sweep
    'steam':      (.77, 6550,  370, 2.17, -11, 11, 2.5),
    'industrial': (.82, 7230,  162, 1.91, -10,  7, 2.2),
    'precision':  (.53, 8300,  413, 1.63, -13,  9, 2.1),
    'fluid':      (.70, 7600,  237, 1.95, -11,  6, 2.4),
    'thermal':    (1.2, 6360,  123, 2.20,  -6,  6, 3.1),
    'power':      (1.3, 6510,  171, 1.65,  -8,  6, 2.3),
    'orbital':    (1.7, 7050,  204, 1.54, -10, 10, 3.6),
    'stellar':    (2.1, 5270,  107, 1.84,  -7, 11, 3.5),
}


def score(keys, mat, subtitle, seconds, action, cycles, scale, motor, hz, *layers,
          room=None, flow=None, cutoff=None, reach=0):
    name, *aliases = keys.split()
    assert name not in SCORES and name not in ALIASES
    space, hi, port, q, level, depth, sweep = SHAPES[mat]
    air = (port*scale,q,level,max(1,cycles//2),depth,sweep) if flow is None else flow
    stems=[]
    for j,layer in enumerate(layers):
        sound,db,speed,*filters = layer
        assert sound in CUTS
        lo,lp = filters or (51 if not j else 89, hi)
        stems.append((sound, db, speed, lo, lp, 2.85 if j==0 else 4.1, cycles+j))
    SCORES[name]=(name,seconds,mat,action,cycles,stems,motor,hz,scale,room or space,cutoff or hi,air)
    TAGS[name]=subtitle
    RANGES[name]=reach
    for other in aliases:
        assert other not in SCORES and other not in ALIASES
        ALIASES[other]=name


def caption(code, zh, en):
    TEXT[code]=(zh, en)
    return code


S,I,P,W,H,E,O,X = SHAPES
piston=caption('piston','蒸汽活塞往复','Steam pistons cycle')
kettle=caption('boiler','锅炉沸腾','Boiler boils')
mill=caption('mill','轧辊牵引','Rollers draw metal')
press=caption('press','压头落下','Press cycles')
hammer=caption('hammer','锻锤敲击','Forge hammer strikes')
tool=caption('tool','刀具切削','Machine tools cut')
crush=caption('crush','矿石破碎','Ore cracks')
screen=caption('screen','碎料过筛','Gravel rattles')
mine=caption('mine','钻头掘进','Drill bites into rock')
line=caption('line','装配线送料','Assembly line feeds parts')
arm=caption('arm','机械臂装配','Robot arm assembles')
board=caption('board','电路贴装','Components click into place')
scan=caption('scan','扫描头移动','Scanner traverses')
data=caption('data','计算阵列运转','Processors work')
beam=caption('beam','激光扫过','Laser sweeps')
rotor=caption('rotor','转子加速','Rotor whirs')
arc=caption('arc','电弧劈啪','Arc crackles')
flux=caption('flux','线圈振动','Coils hum')
bubbles=caption('bubbles','反应液冒泡','Reaction bubbles')
water=caption('water','流体循环','Fluid circulates')
cool=caption('cool','冷却液喷淋','Coolant sprays')
vent=caption('vent','管路排气','Valve vents')
stir=caption('stir','叶轮搅动','Impeller churns')
hot=caption('hot','炉火轰鸣','Furnace roars')
pour=caption('pour','熔液流动','Molten metal flows')
engine=caption('engine','引擎运转','Engine rumbles')
turbine=caption('turbine','涡轮转动','Turbine spins')
plasma=caption('plasma','等离子体涌动','Plasma surges')
reactor=caption('reactor','反应堆脉动','Reactor pulses')
shock=caption('shock','压缩室震动','Compression chamber thuds')
fusion=caption('fusion','聚变环共振','Fusion ring resonates')
orbit=caption('orbit','星环转动','Orbital rings turn')
light=caption('light','光学阵列聚焦','Optics focus')
space=caption('space','引力场震动','Gravity field ripples')
particle=caption('particle','粒子束掠过','Particle beam races past')
transit=caption('transit','空间通道开启','Spatial conduit hums')
field=caption('field','力场脉动','Field pulses')
lift=caption('lift','升降机牵引','Elevator motor pulls')
cloud=caption('cloud','气流汇聚','Air currents converge')
ice=caption('ice','晶体凝结','Crystals form')
catch=caption('catch','卷线器收线','Fishing reel winds in')
vacuum=caption('vacuum','物品吸入收集器','Collector pulls items in')
pumping=caption('pump','水泵抽送','Pump draws liquid')
resonate=caption('resonate','晶体谐振','Crystal resonates')

# Early works. The low and high-pressure models share the engine, with separate gearing in game.
score('steam_boiler steam_liquid_boiler',S,kettle,12.5,'valve',3,.92,'drive',54,('steam',0,.82),('acid',-4,.64),('pipe',-9,1.31))
score('steam_solar_boiler',S,kettle,13.7,'bubbles',4,1.07,'',0,('acid',-1,.78),('steam',-3,.96),('cabinet',-11,.77))
score('steam_solid_boiler',S,kettle,14.5,'burn',4,.93,'',0,('fire',-1,1.18),('acid',-3,.8),('steam',-6,1.1),('frost',-8,.73))
score('steam_furnace steam_oven',S,hot,12.7,'vent',3,.91,'drive',58,('fire',0,1.2),('steam',-4,.92),('rods',-7,.83))
score('steam_alloy_smelter steam_foundry',S,pour,13.2,'melt',4,.97,'piston',34,('slag',0,.86),('steam',-6,.83),('rods',-7,.8))
score('steam_forge_hammer steam_piston_hammer',S,hammer,11.8,'hammer',5,1.09,'piston',28,('rods',-3,.96),('steam',-5,.89))
score('steam_compressor steam_pressor',S,press,12.6,'punch',4,1.04,'piston',23,('pipe',-1,1.1),('steam',-4,.94),('rods',-7,.86))
score('steam_macerator steam_grinder large_steam_macerator',S,crush,12.1,'crush',6,.89,'piston',29,('rods',-1,1.09),('grit',-3,.72),('steam',-6,.93))
score('steam_rock_crusher',S,crush,11.6,'chew',4,1.01,'mesh',42,('stone',0,.81),('rods',-4,.87),('steam',-7,.64))
score('steam_extractor',S,piston,12.9,'steam',4,.94,'piston',31,('pipe',0,.8),('rods',-4,.87),('steam',-6,.9))
score('steam_miner',S,mine,13.4,'drill',4,.96,'piston',33,('borer',0,.73),('rods',-1,1.07),('steam',-7,.88))
score('steam_mixer large_steam_mixer',S,stir,13.6,'flow',4,.81,'piston',22,('impeller',0,.97),('rods',-4,.67),('steam',-6,.75))
score('steam_ore_washer large_steam_ore_washer',S,water,11.5,'wash',4,.94,'drive',58,('pipe',0,.94),('grit',-6,.9),('steam',-4,.72))
score('steam_bath large_steam_bath',S,bubbles,12.6,'valve',3,1.14,'',0,('acid',0,1.13),('impeller',-4,.68),('steam',-5,1.3))
score('large_steam_centrifuge large_steam_thermal_centrifuge',S,rotor,13.3,'steam',3,.84,'fan',47,('rotor',0,.91),('rods',-5,1.26),('steam',-6,.82))
score('large_steam_circuit_assembler',S,board,13.9,'board',5,.94,'mesh',51,('rods',-2,1.23),('pins',-5,.79),('steam',-7,.93))
score('industrial_steam_platform',S,piston,16,'rack',5,.83,'piston',24,('rods',0,.76),('steam',-3,.74),('rollers',-5,.83))
score('large_boiler',S,kettle,14.4,'valve',3,.7,'drive',49,('fire',0,.81),('acid',-5,.61),('steam',-3,.78))
score('dimensionally_transcendent_steam_boiler',S,kettle,17.8,'vent',3,.69,'field',61,('steam',0,.65),('tide',-3,1.38),('slag',-6,.85),reach=58)
score('dimensionally_transcendent_steam_oven',S,hot,16.2,'flame',4,.81,'field',77,('fire',0,.76),('steam',-4,.64),('induction',-7,.85))
score('primitive_void_ore',S,mine,13.5,'drill',3,.78,'drive',53,('stone',0,.81),('pipe',-5,.78),('steam',-7,1.07))

# Forge, rolling mill, tooling and ores.
score('motor',I,rotor,11.4,'wind',2,1.02,'drive',63,('rotor',0,1.24),('carriage',-6,1.5))
score('fisher',W,catch,14.8,'reel',3,1.11,'mesh',52,('pipe',-6,1.21),('acid',-2,1.12,162,4180),('rotor',-6,1.16))
score('item_collector',I,vacuum,12.4,'vacuum',4,1.07,'fan',53,('blades',-3,1.37),('pipe',-4,.94),('cabinet',-8,1.02,94,1420))
score('block_breaker',I,crush,11.7,'drill',5,1.11,'mesh',52,('borer',-3,1.16),('grit',-3,.91),('rods',-4,1.04))
score('pump',W,pumping,12.6,'flow',5,.91,'drive',51,('pipe',-3,1.28),('impeller',-1,.96),('acid',-6,1.26))
score('primitive_pump',W,pumping,13.8,'bubbles',7,.85,'',0,('pipe',-2,.81),('acid',-1,.77),('rods',-8,.86))
score('primitive_magic_energy',O,resonate,13.3,'halo',3,.79,'glass',124,('lens',-9,1.18),('coil',-3,1.04),('frost',-9,.79))
score('wireless_charging_station',E,flux,11.9,'field',4,1.08,'field',83,('induction',-3,.96),('turbine',-2,1.28),('coil',-6,1.54))
score('bender',I,press,10.4,'bend',4,1.22,'drive',75,('rollers',-1,.86),('pipe',-7,.69))
score('compressor',I,press,11.4,'punch',4,.98,'piston',31,('rotor',0,.72),('pipe',-4,1.36))
score('forming_press',I,press,12.6,'press',5,1.12,'drive',54,('rollers',-3,.93),('carriage',-6,.94))
score('forge_hammer',I,hammer,11.1,'hammer',5,1.13,'mesh',44,('rods',-4,.91),('pipe',-7,1.16))
score('large_material_press',I,press,14.8,'press',4,.79,'piston',22,('rollers',-1,.65),('steam',-8,.87))
score('mega_presser',I,press,16,'die_cycle',4,.76,'drive',44,('pipe',-3,.8),('turbine',-5,.89),('rollers',-7,.78),reach=46)
score('wiremill',I,mill,12.2,'wire',5,1.17,'mesh',69,('rollers',0,.97),('carriage',-4,1.16),('pins',-9,.69))
score('large_wiremill',I,mill,12.6,'pull',5,.94,'mesh',59,('rollers',0,.95),('rods',-6,1.52),('spindle',-9,.73))
score('mega_wiremill',I,mill,16.4,'draw',6,.87,'mesh',41,('rollers',-3,.82,60,2710),('rods',-6,1.37),('spindle',-10,.88),('carriage',-10,.94),reach=48)
score('lathe',I,tool,11.3,'turn',4,1.06,'mesh',83,('spindle',-3,.83),('rotor',-1,1.31),('carriage',-5,1.18))
score('cutter',I,tool,10.6,'cutter',4,1.14,'mesh',74,('spindle',-3,1.21),('rollers',-2,1.1))
score('large_cutter',I,tool,13.6,'saw',4,.83,'mesh',45,('spindle',-4,.77),('rollers',0,.75),('carriage',-9,1.15))
score('extruder',I,press,12.8,'pull',4,.91,'drive',57,('rollers',-2,.67),('pipe',-4,1.28),('steam',-7,1.1))
score('field_extruder_factory',I,press,14,'pull',5,.85,'field',56,('rollers',0,.71),('coil',-4,1.04),('carriage',-6,.67))
score('plasma_machine_tool',I,tool,13.8,'turn',5,.89,'mesh',58,('spindle',-4,.96),('weld',-5,1.09),('coil',-3,1.25))
score('canner',I,line,11.2,'stamp',5,1.21,'mesh',64,('carriage',0,1.53),('pipe',-6,1.03))
score('mega_canner',I,line,13.1,'rack',6,.96,'piston',34,('pins',-5,.72),('impeller',-4,1.31),('rollers',-4,.88))
score('packer',I,line,11.6,'feed',5,1.15,'drive',74,('carriage',-2,1.19),('rollers',-5,.89),('cabinet',-8,.88))
score('large_packer',I,line,14.2,'rack',4,.94,'mesh',58,('rollers',-2,.85),('pins',-6,.65),('cabinet',-8,1.28))
score('disassembly',I,tool,12.1,'arm',4,1.16,'mesh',47,('plotter',-4,.75),('carriage',-2,1.07),('grit',-11,.64))
score('large_recycler',I,crush,12.8,'chew',4,1.13,'mesh',46,('rollers',0,.8),('grit',-2,.91),('stone',-4,1.32))
score('macerator',I,crush,11.3,'crush',6,.85,'mesh',49,('grit',-2,.76),('stone',-3,.88),('rollers',-1,.86))
score('rock_breaker rock_crusher',I,crush,13.2,'chew',5,.95,'piston',32,('stone',0,.87),('rods',-3,.74),('borer',-2,1.04))
score('large_maceration_tower',I,crush,14.5,'crush',5,.8,'drive',44,('rollers',-2,.76),('stone',-2,.68),('slag',-2,.78))
score('large_rock_crusher',I,crush,14.2,'drill',6,.83,'piston',27,('stone',-1,.76),('rods',-4,.86),('borer',0,.9))
score('sifter large_sifting_funnel',I,screen,11.2,'screen',5,1.19,'mesh',63,('grit',0,1.06),('rods',-4,1.38),('carriage',-8,1.29))
score('isa_mill',I,crush,13.8,'wash',6,.93,'mesh',52,('grit',-2,1.24),('rollers',0,1.41),('impeller',-5,.73))
score('miner',I,mine,11.7,'drill',5,1.16,'drive',71,('borer',0,1.08),('grit',-4,.81),('spindle',-7,.84))
score('large_miner bedrock_drilling_rig',I,mine,14.6,'drill',4,.78,'piston',24,('borer',0,.71),('rods',-4,.78),('stone',-2,.68))
score('digital_miner',I,mine,12.8,'scanner',4,.98,'mesh',74,('grit',-3,.94),('plotter',-5,1.19),('borer',-1,1.2))
score('void_miner advanced_infinite_driller',I,mine,14.7,'drill',4,.89,'field',68,('coil',0,.87),('grit',-4,.76),('spindle',-6,.69))
score('large_void_miner random_ore void_constrained_mining_field',I,mine,16,'swirl',4,.73,'field',50,('borer',0,.83),('induction',-4,.73),('stone',-4,.76))
score('tectonic_fault_generator titan_crip_earthbore',I,mine,18.5,'detonate',3,.72,'piston',20,('borer',0,.63),('stone',-1,.61),('tide',-4,.96),('rods',-6,.68),reach=69)
score('integrated_ore_processor',I,screen,13.2,'crush',4,.99,'mesh',53,('rollers',-1,.76),('grit',-3,.96),('pipe',-4,.81))
score('advanced_integrated_ore_processor',I,screen,14.9,'wash',5,1.04,'drive',79,('impeller',-3,1.01),('rollers',0,.89),('grit',-4,.83))
score('basic_ore_processing_plant',I,crush,13.2,'chew',4,.94,'piston',31,('rods',-2,.83),('grit',-1,.73),('steam',-6,.81))
score('me_ore_processing_center',I,screen,13.7,'screen',5,1.08,'mesh',59,('cabinet',-2,.93),('grit',-4,.91),('rotor',0,1.08),('pins',-10,.94))
score('space_ore_processor',I,screen,15.2,'swirl',3,.93,'field',68,('coil',-1,.8),('grit',-6,.71),('impeller',-3,.86))
score('slaughterhouse',I,tool,12.4,'saw',4,.91,'drive',54,('rollers',0,.83),('spindle',-7,.76),('pipe',-3,.96))


# Precision, assembly lines, laser positioning, computation.
score('assembler',P,arm,11.4,'arm',4,1.13,'drive',77,('carriage',-4,1.07,126,2740),('pins',-8,.87),('rotor',-3,.98),('rollers',-4,.96))
score('large_assembler assembler_module',P,arm,14.1,'arm',5,.96,'mesh',55,('rollers',-2,.85),('plotter',-4,.87),('cabinet',-8,1.14))
score('precision_assembler',P,arm,12.6,'board',5,1.12,'mesh',65,('carriage',0,1.47),('pins',-6,1.09),('rotor',-5,1.36))
score('circuit_assembler',P,board,11.1,'board',5,1.21,'drive',86,('cabinet',-6,1.14,126,1640),('pins',-7,1.09),('carriage',-5,.89,126,2680),('rotor',-3,1.21))
score('large_circuit_assembler',P,board,13.4,'board',6,1.07,'mesh',63,('plotter',-2,.92),('pins',-5,.88),('rotor',-2,.94))
score('circuit_assembly_line',P,board,14.8,'line',6,1.08,'mesh',58,('pins',-5,.86),('carriage',-1,1.5),('rollers',-3,1.2))
score('pcb_factory',P,board,14.6,'pcb',5,.96,'drive',73,('plotter',-7,1.09,126,2950),('acid',-14,.97,132,1420),('pins',-9,1.21),('rotor',-4,1.03),reach=38)
score('component_assembly_line',P,line,14.2,'stamp',6,.92,'mesh',46,('rollers',0,.96),('carriage',-4,1.13),('pins',-5,.83))
score('assembly_line',P,line,13.5,'line',5,.94,'mesh',56,('carriage',-2,1.14),('rollers',0,.91),('rods',-6,1.37))
score('advanced_assembly_line',P,line,15.6,'arm',6,.89,'mesh',65,('plotter',-2,.84),('pins',-4,1.15),('rollers',0,.89),('pipe',-6,.96),reach=44)
score('suprachronal_assembly_line',P,line,17.2,'line',6,.88,'field',70,('induction',-4,.87),('pins',-4,1.36),('rollers',0,.91),('carriage',-5,.71),reach=58)
score('circuit_resonatic_assemble',P,board,13.7,'board',5,1.02,'glass',142,('coil',-2,.87),('plotter',-4,1.37),('pins',-5,.78))
score('laser_engraver',P,beam,11.7,'laser',5,1.16,'drive',115,('carriage',-1,1.53),('weld',-9,1.27,840,6300),('cabinet',-4,1.05))
score('large_engraving_laser',P,beam,13.4,'laser',4,.95,'field',97,('plotter',-2,1.1),('weld',-6,.81,341,6020),('rotor',-2,1.11))
score('precision_laser_engraver engraving_laser_plant',P,beam,14.7,'etch',5,1.04,'glass',130,('carriage',-3,1.32),('induction',-4,.94),('frost',-6,1.12),('rotor',-3,1.05))
score('dimensional_focus_engraving_array',O,beam,15.8,'etch',4,.93,'glass',110,('lens',-7,.83),('carriage',-3,.92),('coil',0,.78),('frost',-7,.91))
score('photon_matrix_etch lucid_etchdreamer',O,light,17.7,'astral',4,1.14,'glass',137,('frost',-4,1.03),('lens',-8,1.36),('cabinet',0,.86),('induction',-3,.97))
score('scanner',P,scan,10.6,'scanner',3,1.2,'drive',98,('carriage',0,1.31),('cabinet',-5,1.18))
score('research_station',P,scan,13.4,'relay',4,1.1,'drive',81,('cabinet',0,1.07),('carriage',-4,.89),('rotor',-2,1.25))
score('world_data_scanner',P,scan,15.4,'scanner',3,.91,'field',72,('coil',0,.91),('cabinet',-4,.99),('pins',-7,.77))
score('molecular_assembler molecular_assembler_matrix',P,board,13.2,'printer',6,1.24,'field',91,('pins',-3,1.31),('induction',-3,1.11),('rotor',-1,1.41))
score('computation high_performance_computation_array network_switch data_bank create_computation creative_computation_provider',P,data,13.7,'relay',3,1.11,'fan',47,('cabinet',0,1.28),('rotor',-1,.86),('pins',-12,1.47))
score('super_computation overlimit_crafting_storage transfinite_computation_array',P,data,14.7,'scanner',4,.92,'field',87,('cabinet',-1,1.46),('rotor',-2,1.23),('induction',-4,1.26),('pins',-9,1.46))
score('causality_terminal',O,data,18.3,'clock',4,.86,'glass',143,('cabinet',-1,.87),('tide',-3,1.3),('pins',-7,.76),('carriage',-4,.83),reach=55)
score('cleanroom air_scrubber',P,vent,13.8,'wind',2,1.12,'fan',61,('blades',0,1.37),('cabinet',-5,1.09),('steam',-9,.98))
score('magic_manufacturer',O,light,15.2,'halo',3,1.14,'glass',142,('cabinet',0,.92),('frost',-6,.91),('lens',-8,.92))
score('nightmare_crafting dimension_focus_infinity_crafting_array',O,field,17.5,'chamber',4,.86,'glass',124,('tide',-3,1.28),('induction',0,.85),('pins',-5,.9))
score('sps_crafting',P,arm,13.1,'arm',4,.98,'mesh',62,('plotter',-2,1.33),('induction',-2,.97),('rollers',-4,.85))
score('advanced_sps_crafting',O,arm,14.4,'board',5,1.03,'field',91,('coil',0,1.15),('plotter',-3,.93),('pins',-6,.86))
score('dragon_egg_copier',O,field,15.2,'pulse',4,1.04,'field',62,('induction',-1,.77),('frost',-5,.83),('cabinet',-2,1.02))
score('claim_replacement_terminal',P,arm,11.8,'relay',5,.95,'drive',83,('carriage',0,1.23),('plotter',-2,.86),('pins',-6,1.14))

# Wet side and separation. Pumps, steam, drops and the pipe wall are different layers.
score('chemical_bath',W,water,11.8,'bubbles',5,1.16,'',0,('acid',-2,.94),('pipe',-3,1.21),('steam',-5,1.04))
score('chemical_reactor',W,bubbles,13.2,'tank',4,.96,'drive',51,('acid',0,.79),('pipe',-2,.78),('impeller',-6,1.14))
score('large_chemical_reactor',W,bubbles,14.1,'flow',4,.82,'drive',46,('acid',-3,.69),('pipe',-1,.88),('steam',-6,.92),('rotor',-4,.86))
score('chemical_plant',W,bubbles,15.5,'valve',4,.84,'drive',54,('impeller',0,1.26),('pipe',-4,.81),('acid',-3,.78),('steam',-7,.8))
score('large_chemical_plant',W,bubbles,15.9,'flow',5,.76,'piston',26,('pipe',0,.71),('acid',-3,.72),('steam',-4,.77),('blades',-4,.97))
score('dimensionally_transcendent_chemical_plant',W,bubbles,17.6,'tank',5,.74,'field',63,('impeller',-3,.71),('coil',0,.78),('acid',-3,.86),('induction',-5,.93))
score('chemical_distort distort',W,field,14.7,'swirl',4,.86,'field',77,('acid',-2,.9),('induction',-4,1.13),('impeller',-1,.91))
score('exotic_chemical_complex',W,bubbles,16.8,'ion',4,.82,'field',72,('coil',-1,1.13),('pipe',-3,.69),('acid',-3,.88),('steam',-8,.82))
score('petrochemical_plant',W,vent,15.1,'valve',4,.73,'drive',51,('steam',-3,.69),('pipe',-3,.89),('fire',0,1.09))
score('cracker large_cracker',W,vent,12.9,'flame',4,.91,'drive',62,('pipe',0,.98),('steam',-4,1.26),('weld',-7,.79))
score('distillery',W,water,12.6,'flow',3,1.13,'',0,('steam',-2,1.09),('acid',-3,1.17),('pipe',-3,.93))
score('distillation_tower large_distillery',W,water,14.3,'valve',3,.87,'drive',59,('steam',-3,.83),('acid',-6,1.06),('pipe',0,1.23))
score('mega_distillery',W,water,16.7,'flow',4,.77,'fan',37,('pipe',-1,.84),('steam',-3,.76),('blades',0,.76),('impeller',-6,.91))
score('wood_distillation',W,vent,14.4,'vent',4,.87,'',0,('steam',-2,.86),('frost',-5,.72),('fire',-2,1.03),('pipe',-4,.92))
score('autoclave large_autoclave',W,vent,14.7,'valve',3,.93,'drive',56,('steam',0,.94),('acid',-7,1.18),('pipe',-3,.72))
score('brewer brewery large_brewer',W,bubbles,12.7,'bubbles',4,1.17,'',0,('acid',0,1.21),('impeller',-3,1.12),('cabinet',-8,.74))
score('fermenter',W,bubbles,13.6,'tank',4,.89,'',0,('acid',0,.76),('pipe',-4,1.11),('cabinet',-6,.83))
score('incubator large_incubator',W,bubbles,14.5,'bubbles',3,1.3,'fan',33,('acid',-4,1.43),('cabinet',-1,1.04),('pipe',-2,1.19))
score('huge_incubator',W,bubbles,16.4,'tank',4,.96,'fan',29,('acid',-3,.83),('impeller',0,.94),('blades',-4,.92))
score('greenhouse large_greenhouse garden_of_hermes',W,water,16.1,'flow',3,1.16,'fan',36,('steam',-4,1.21),('cabinet',-1,.86),('pipe',-5,.81),('acid',-8,1.25))
score('biological_simulation biosphere_iii',W,water,16.9,'bubbles',4,.93,'glass',101,('pipe',-3,.77),('acid',-6,.84),('cabinet',0,.78),('impeller',-6,1.21))
score('fishing_ground',W,water,14.6,'flow',4,1.12,'',0,('pipe',0,1.31),('impeller',-3,.91),('steam',-8,1.02))
score('mixer',W,stir,11.5,'tank',5,1.03,'drive',53,('impeller',0,1.22),('rollers',-4,1.1),('pipe',-6,1.31))
score('large_mixer',W,stir,14.1,'flow',5,.87,'mesh',39,('impeller',0,.79),('rods',-6,.78),('acid',-6,.86))
score('dimensionally_transcendent_mixer',W,stir,16.3,'swirl',4,.72,'field',54,('impeller',-2,.69),('coil',0,.9),('acid',-4,1.08))
score('extractor large_extractor',W,water,11.8,'valve',4,1.13,'drive',74,('pipe',0,1.29),('rotor',-2,1.05),('acid',-7,.96))
score('mega_extractor',W,water,13.8,'pull',4,.87,'drive',48,('pipe',0,.92),('rollers',-4,.76),('acid',-5,.72))
score('ore_washer large_chemical_bath',W,water,12.9,'wash',5,1.08,'mesh',51,('impeller',0,1.34),('grit',-4,.93),('pipe',-2,1.14))
score('flotating_beneficiation mineral_liberation_flotation',W,bubbles,14.5,'wash',4,.92,'fan',39,('acid',0,1.17),('grit',-6,.86),('impeller',-3,1.11))
score('digestion_treatment',W,bubbles,13.4,'tank',3,.77,'',0,('acid',0,.64),('steam',-4,.69),('slag',-5,.75))
score('dissolution_treatment',W,bubbles,13.2,'bubbles',5,1.09,'',0,('acid',0,1.29),('frost',-5,.83),('pipe',-2,1.25))
score('hydrothermal_leaching_complex',W,bubbles,15.5,'quench',4,.85,'drive',47,('pipe',-2,.88),('acid',-4,.72),('steam',-4,.93),('fire',-3,.97))
score('evaporation evaporation_plant',W,vent,14.5,'vent',3,1.1,'',0,('steam',0,1.3),('acid',-5,1.21),('blades',-3,1.14))
score('desulfurizer',W,vent,12.2,'flow',3,.95,'drive',54,('pipe',0,1.2),('steam',-3,.85),('grit',-7,.96))
score('electrolyzer large_electrolyzer',W,arc,13.5,'spark',5,1.13,'field',97,('acid',-2,1.24),('frost',-6,1.3),('weld',-7,1.1,671,5750),('coil',-3,.93))
score('centrifuge large_centrifuge',W,rotor,13.6,'wind',3,1.17,'fan',54,('rotor',0,1.33),('spindle',-7,1.1),('pipe',-6,1.26))
score('thermal_centrifuge',W,rotor,12.7,'vent',3,1.08,'fan',67,('rotor',0,1.22),('steam',-5,.98),('fire',-3,1.18))
score('rare_earth_centrifugal advanced_rare_earth_centrifugal',W,rotor,14.3,'swirl',4,.91,'fan',43,('turbine',0,1.3),('acid',-7,.9),('grit',-7,.71))
score('lanthanide_refining platinum_refining',W,bubbles,16.9,'flow',4,.86,'mesh',49,('acid',-4,.81),('rotor',-2,.85),('frost',-7,.88),('pipe',-3,1.08))
score('fluid_drilling_rig drilling_module',W,mine,13.2,'tank',5,.92,'piston',26,('pipe',-1,1.38),('borer',0,.97),('rods',-5,1.22))
score('void_fluid_drilling_rig',W,mine,15.2,'field',3,.86,'field',55,('pipe',-2,.87),('borer',0,.89),('induction',-4,.76))
score('gas_collector',W,vent,12.1,'wind',4,1.1,'fan',52,('blades',0,1.38),('steam',-4,1.06),('rotor',-2,1.17))
score('large_gas_collector',W,cloud,14.8,'valve',3,.87,'fan',36,('blades',0,.83),('steam',-5,.81),('turbine',-2,1.15))


# Heat, vacuum and energy conversion.
score('coke_oven charcoal_pile_igniter',H,hot,14.5,'burn',4,1.15,'',0,('fire',-1,1.19),('frost',-4,.82),('grit',-9,.63))
score('primitive_blast_furnace',H,hot,13.9,'flame',3,1.11,'',0,('fire',0,1.12),('frost',-4,.91),('steam',-6,.84))
score('lava_furnace',H,pour,13.7,'melt',4,.86,'',0,('slag',-2,.68),('acid',-2,.69),('fire',-3,.86))
score('electric_furnace large_furnace',H,hot,12.4,'burn',4,1.04,'fan',46,('fire',0,1.19),('blades',-4,1.25),('frost',-8,1.14))
score('alloy_smelter multi_smelter',H,pour,13,'melt',4,1.18,'drive',70,('slag',-2,1.12),('fire',0,.95),('impeller',-6,.88))
score('electric_blast_furnace',H,hot,14.8,'flame',4,.91,'drive',54,('fire',0,.95),('turbine',-3,1.02),('slag',-4,.91),('frost',-8,1.11))
score('blaze_blast_furnace',H,hot,14.4,'burn',5,1.06,'fan',42,('slag',-4,1.09),('fire',0,1.36),('weld',-6,1.08))
score('mega_blast_furnace',H,hot,17.1,'burn',4,.75,'fan',23,('fire',0,.81),('turbine',-4,.69),('slag',-2,.77),('steam',-7,.8),reach=48)
score('alloy_blast_smelter',H,pour,14.3,'melt',4,.84,'piston',29,('slag',0,.71),('fire',-3,.87),('impeller',-6,1.23),('frost',-7,.89))
score('mega_alloy_blast_smelter',H,pour,16.8,'ladle',3,.79,'mesh',44,('slag',-1,.83),('fire',0,.94),('rollers',-4,.72),('acid',-6,.72),reach=49)
score('super_blast_smelter',H,pour,16.2,'melt',5,.84,'field',58,('coil',-3,1.09),('fire',-1,.79),('slag',-3,.96),('acid',-6,.71))
score('arc_furnace large_arc_smelter',H,arc,12.7,'arc',5,1.13,'field',92,('weld',-3,.99),('fire',-2,1.17),('coil',-1,1.23))
score('pyrolyse_oven large_pyrolyse_oven',H,hot,14.9,'burn',3,.91,'',0,('fire',-1,.82),('frost',-6,.75),('steam',-5,.87))
score('inferno_cleft_smelting_vault',H,hot,16.9,'detonate',3,.76,'drive',45,('fire',0,.74),('slag',-1,.87),('weld',-6,.85),('tide',-4,.95),reach=56)
score('dimensionally_transcendent_dirt_forge',H,hot,15.7,'forge',3,.88,'piston',32,('fire',0,.98),('grit',-3,.7),('rods',-4,.83))
score('fluid_heater',H,water,11.9,'bubbles',5,1.14,'drive',74,('acid',-2,1.21),('pipe',0,.93),('fire',-4,1.27))
score('mega_fluid_heater',H,water,14.6,'flow',5,.91,'mesh',53,('impeller',0,1.18),('fire',-2,1.08),('steam',-6,.84),('rods',-7,1.35))
score('fluid_solidifier large_solidifier',H,cool,12.9,'quench',4,1.06,'drive',68,('pipe',-2,1.08),('carriage',-4,1.1),('steam',-3,.88))
score('dehydrator',H,vent,12.3,'vent',3,1.11,'fan',57,('blades',-1,1.04),('fire',-4,1.29),('steam',-3,.87))
score('vacuum_drying advanced_vacuum_drying_furnace',H,vent,14.6,'valve',3,.85,'fan',46,('turbine',0,1.21),('pipe',-4,1.18),('induction',-4,.88))
score('heat_exchanger',H,water,13.8,'flow',5,.92,'piston',28,('pipe',-2,1.15),('steam',-3,.91),('fire',-3,1.09))
score('vacuum_freezer cold_ice_freezer',H,cool,13.6,'quench',3,.98,'fan',61,('turbine',0,.94),('frost',-4,1.11),('steam',-6,1.07))
score('mega_vacuum_freezer',H,cool,15.7,'wind',4,.84,'fan',43,('blades',0,.74),('frost',-3,.83),('pipe',-6,1.19),('turbine',-3,1.02))
score('cooling_tower',W,cool,16.3,'flow',4,.86,'fan',28,('blades',0,.84),('steam',-3,1.27),('acid',-6,1.24),('impeller',-4,1.32),reach=46)
score('plasma_condenser',H,cool,14.8,'quench',4,.9,'field',78,('coil',-2,.78),('steam',-3,.78),('frost',-5,1.06),('induction',-5,1.23))
score('antientropy_condensation',O,ice,16.2,'halo',3,.91,'glass',131,('tide',-3,1.04),('steam',-5,.83),('frost',-3,1.19),('rotor',-2,1.12))
score('crystalline_infinity leyline_crystallize',O,ice,17.1,'clock',4,1.03,'glass',151,('frost',-2,1.14),('pipe',-3,.96),('coil',-2,.92),('lens',-7,1.26))
score('combustion_generator combustion large_combustion_engine',E,engine,12.3,'engine',7,.91,'piston',26,('rods',0,1.37),('fire',-3,1.2),('borer',-4,.87))
score('extreme_combustion_engine',E,engine,14.1,'engine',9,.79,'piston',31,('rods',0,1.59),('turbine',-2,.86),('slag',-5,.82))
score('semi_fluid_generator semi_fluid',E,engine,12.9,'engine',6,.88,'piston',22,('rods',-1,.96),('pipe',-3,1.26),('fire',-4,.94))
score('steam_turbine steam_large_turbine',E,turbine,13.7,'vent',3,.91,'fan',39,('turbine',0,.92),('steam',-3,.89),('rotor',-5,.81))
score('steam_mega_turbine supercritical_steam_turbine supercritical_mega_steam_turbine',E,turbine,16.4,'wind',4,.81,'fan',32,('turbine',0,.79),('steam',-4,.67),('rotor',-4,1.23),('blades',-3,.87))
score('gas_turbine gas_large_turbine gas_mega_turbine',E,turbine,12.7,'wind',3,1.16,'fan',55,('turbine',0,1.22),('fire',-3,1.28),('spindle',-8,.93))
score('plasma_generator plasma_large_turbine plasma_mega_turbine',E,turbine,14.9,'ion',3,.83,'field',73,('turbine',0,1.14),('induction',-5,.97),('coil',-3,1.24))
score('rocket_engine rocket_large_turbine rocket_mega_turbine',E,engine,14.6,'flame',4,.91,'fan',42,('turbine',0,1.13),('slag',-2,1.37),('fire',-1,.88),('steam',-5,.91))
score('chemical_energy_devourer',E,engine,17.4,'pulse',4,.75,'piston',25,('fire',-1,.85),('coil',-3,1.11),('pipe',-2,.8),('rods',-6,1.07))
score('electromagnetic_separator large_electromagnet',E,flux,13.7,'field',4,1.08,'field',85,('induction',-2,1.11),('grit',-6,.93),('rollers',0,.93))
score('polarizer',E,flux,12.8,'pulse',4,1.14,'field',101,('coil',0,1.43),('induction',-3,.96),('cabinet',-5,1.25))
score('superconducting_electromagnetism',E,flux,15.9,'pulse',3,.83,'field',61,('coil',0,.82),('induction',-3,.93),('frost',-7,.97))
score('lightning_processor planetary_ionisation_convergence_tower',E,arc,15.2,'arc',5,.96,'field',64,('weld',-4,1.23),('induction',-2,.92),('coil',0,.94),('steam',-7,1.28))
score('wireless_charger active_transformer generator_array power_substation',E,flux,12.3,'field',4,1.19,'field',100,('coil',0,1.24),('cabinet',-4,1.04),('frost',-9,1.19))
score('end_crystal_resonator crystal_resonator',O,resonate,13.4,'halo',3,1.21,'glass',155,('frost',-3,1.34),('coil',-1,1.18),('lens',-9,1.24))
score('fission_reactor',E,reactor,14.3,'pulse',4,.92,'drive',55,('pipe',0,.9),('turbine',-3,.85),('induction',-5,1.26),('frost',-7,1.14))
score('high_flux_breeder_reactor',E,reactor,15.9,'ion',4,.81,'field',68,('pipe',-3,.77),('coil',0,.88),('turbine',-3,.8),('weld',-8,1.04))
score('naquadah_reactor',E,reactor,12.8,'pulse',4,.96,'field',75,('coil',0,1.16),('slag',-4,.86),('induction',-3,.94))
score('large_naquadah_reactor',E,reactor,16.5,'pulse',4,.75,'field',52,('tide',0,1.17),('turbine',-4,1.14),('weld',-6,.82))
score('hyper_reactor',E,reactor,14.9,'ion',4,.95,'field',71,('fire',0,1.21),('induction',-5,1.24),('beam',-3,1.05))
score('advanced_hyper_reactor',E,reactor,16.6,'fusion',4,.78,'field',54,('coil',0,.76),('beam',-4,.83),('turbine',-3,.79),('weld',-8,.77))
score('extreme_reaction extreme_reactor',E,reactor,17.9,'pulse',4,.73,'field',57,('tide',-1,.91),('induction',-3,.75),('fire',-2,.86),('beam',-6,.92),reach=55)
score('annihilate_generator',X,reactor,17.2,'detonate',3,.72,'field',54,('tide',0,.99),('beam',-3,.87),('weld',-7,.97),('fire',-4,.75))
score('fuel_refining atomic_energy_excitation',E,reactor,15.7,'ion',4,.86,'drive',59,('coil',0,1.06),('pipe',-3,.89),('steam',-6,.72),('induction',-5,.97))
score('decay_hastener',E,reactor,13.2,'spark',4,.88,'field',87,('coil',0,.71),('frost',-4,1.24),('cabinet',-7,.94))


# Heavy presses and the end game. Long-form envelopes leave more space between events.
score('implosion_compressor',I,shock,13.5,'impact',3,.84,'piston',24,('pipe',-2,.86),('rods',-5,.79),('rotor',0,.88))
score('electric_implosion_compressor',E,shock,15.7,'detonate',4,.83,'field',58,('induction',-4,.85),('coil',0,.96),('rollers',-5,.72))
score('gravitation_shockburst',X,shock,17.6,'impact',3,.69,'field',51,('tide',0,.79),('beam',-3,.73),('induction',-6,.66),reach=58)
score('infinity_singularity infinity_singularity_compressor',X,shock,20,'die_cycle',2,.69,'field',49,('tide',0,1.03),('coil',-4,.78),('impeller',-6,.67),('induction',-4,.75),reach=68)
score('mass_fabricator',E,field,13.6,'pulse',4,1.11,'field',89,('coil',0,1.12),('carriage',-5,.92),('induction',-4,1.32))
score('a_mass_fabricator',X,field,16.7,'fusion',4,.78,'field',58,('coil',0,.72),('tide',-3,1.12),('beam',-5,.94),('frost',-8,.92))
score('matter_fabricator',E,field,13.1,'spark',4,.95,'field',84,('coil',0,1.04),('plotter',-4,.93),('weld',-7,.89))
score('block_conversion block_conversion_room',P,field,13.3,'arm',4,.98,'field',96,('induction',-1,.91),('carriage',-3,.91),('rollers',-3,1.17))
score('large_block_conversion_room',O,field,15.6,'pulse',4,.81,'field',63,('coil',0,.81),('induction',-3,.89),('plotter',-5,.84))
score('transmutation_block_conversion subatomic_transmutatioon_core',O,particle,16.4,'ion',4,.93,'field',81,('coil',0,.93),('beam',-4,1.23),('frost',-7,.94))
score('em_resonance_conversion_field atomic_transmutation_core',O,particle,17.4,'ring_field',4,.84,'field',61,('induction',-3,.79),('beam',-3,.89),('rotor',-1,.93))
score('aggregation_device',O,field,16.5,'swirl',4,.87,'field',77,('induction',-3,.81),('coil',0,.94),('frost',-6,1.22))
score('draconic_collapse_core',X,space,19.1,'vortex',3,.78,'field',48,('tide',0,.83),('fire',-4,.74),('lens',-8,.73),('beam',-6,.78),reach=65)
score('create_aggregation',X,field,18.5,'halo',4,.84,'glass',107,('coil',-1,.76),('tide',-1,.84),('lens',-6,1.14),('frost',-7,.82))
score('neutron_activator',O,particle,13.6,'ion',4,1.1,'field',84,('induction',-1,1.08),('coil',-1,.87),('frost',-3,1.23))
score('advanced_neutron_activator',O,particle,16.9,'swirl',4,.82,'field',61,('beam',-3,.86),('rotor',0,.71),('induction',-3,.83),('frost',-7,.93))
score('neutron_control_factory',O,particle,17.4,'chamber',4,.86,'field',72,('coil',0,.91),('beam',-4,1.19),('rods',-6,1.42),('carriage',-4,.89),reach=51)
score('neutron_compressor',O,shock,14.9,'impact',4,.93,'field',79,('coil',0,.87),('induction',-3,.94),('impeller',-6,.81))
score('super_particle_collider',X,particle,18,'collider',4,.86,'field',71,('beam',-3,.9),('turbine',-5,1.22),('frost',-10,.99),('coil',-6,1.17),reach=67)
score('qft',O,field,15.6,'ring_field',4,.92,'field',66,('coil',0,.86),('lens',-6,.79),('frost',-5,1.29))
score('apocalyptic_quantum_warp_matrix',X,space,17.6,'vortex',3,.8,'field',59,('induction',-4,.74),('beam',-3,.89),('tide',0,.92))
score('apocalyptic_torsion_quantum_matrix',X,space,18.1,'singularity',3,.79,'field',50,('tide',0,.69),('impeller',-4,.81),('beam',-4,.73),('weld',-7,.76))
score('voidflux_reaction quantum_syphon_matrix',X,space,17.5,'swirl',4,.77,'field',57,('tide',-1,.88),('acid',-6,.72),('beam',-4,.81),('pipe',-3,.9))
score('fusion_reactor fusion_reactor_series',E,fusion,16,'ring_field',3,.91,'field',64,('coil',0,1.09),('turbine',-4,1.12),('induction',-5,.84),reach=47)
score('compressed_fusion_reactor compressed_fusion_reactor_series',E,fusion,15.2,'ring_field',5,1.07,'field',81,('coil',0,1.19),('beam',-4,1.05),('frost',-6,1.07),('induction',-6,1.22),reach=51)
score('stellar_confinement_fusion_reactor',X,fusion,19.8,'fusion',3,.73,'field',56,('tide',-1,1.13),('coil',-1,.86),('beam',-5,.94),('fire',-5,.83),reach=71)
score('stellar_forge',X,plasma,18,'fusion',2,.79,'field',55,('fire',0,.75),('slag',-4,.83),('coil',-2,1.07),('induction',-7,.79),reach=51)
score('ultimate_material_forge star_ultimate_material_forge_factory',X,hammer,18,'forge',6,.75,'piston',28,('fire',0,.81),('rods',-5,.89),('slag',-3,.81),('coil',-4,.85),reach=69)
score('dimensionally_transcendent_plasma_forge',X,plasma,17.3,'pulse',4,.86,'field',65,('fire',-1,.91),('coil',-2,.95),('weld',-5,1.1),('beam',-5,1.14))
score('forge_of_the_antichrist',X,hammer,19.2,'forge',4,.69,'field',52,('fire',-2,.72),('tide',0,.93),('weld',-6,.83),('slag',-4,.89),reach=70)
score('stellar_lgnition fuxi_bagua_heaven_forging_furnace',X,plasma,19.6,'halo',4,.81,'field',53,('fire',-1,.86),('slag',-3,.77),('tide',-3,.82),('lens',-8,.77),reach=70)
score('helioflare_power_forge',X,plasma,17.2,'flame',4,.81,'field',61,('coil',-2,.8),('slag',0,.79),('weld',-4,.87))
score('chaotic_alchemy heliofluix_melting_core',X,pour,16.4,'ladle',3,.86,'field',55,('coil',-3,.76),('slag',0,.89),('acid',-6,.86),('impeller',-4,.73))
score('molecular_deconstruction',O,particle,15.4,'etch',4,.81,'glass',117,('frost',-4,1.3),('beam',-2,.81),('induction',-1,.68))
score('matter_exotic heliofusion_exoticizer',X,fusion,17.3,'ring_field',4,.84,'field',57,('coil',0,.89),('frost',-5,1.18),('fire',-3,.98))
score('heliothermal_plasma_fabricator',X,plasma,16.8,'collider',3,.86,'field',64,('fire',-2,.93),('turbine',0,1.29),('beam',-4,.88),('weld',-7,1.11))
score('nano_forge nano_core nano_forge_1',P,arm,13.2,'board',5,1.09,'mesh',72,('pins',-4,1.2),('carriage',-2,1.08),('rotor',-2,1.13))
score('nano_forge_2',P,arm,13.8,'line',6,1.02,'mesh',66,('plotter',-3,1.17),('pins',-5,.83),('carriage',-4,1.26),('rotor',0,.92))
score('nano_forge_3',O,arm,15.5,'printer',6,.96,'field',79,('coil',0,1.14),('pins',-4,1.12),('carriage',-4,.94),('induction',-5,1.13))
score('nano_forge_series',O,arm,16.4,'wheel',5,.89,'field',67,('coil',0,.91),('pins',-6,1.14),('carriage',-3,.83),('beam',-5,1.12),reach=48)
score('universal_joint_factory',I,line,15.6,'wheel',5,.87,'mesh',47,('rollers',-1,.87),('pins',-5,.96),('rods',-3,1.11),('carriage',-5,.78),reach=58)
score('superconducting_fusion_assembler',O,arm,16.2,'arm',5,.91,'field',70,('coil',0,1.08),('induction',-3,.84),('pins',-5,1.27),('rollers',-6,.96))
score('magnetorheological_convergence_core',E,flux,14.3,'field',4,.96,'field',74,('coil',-1,.92),('pipe',-3,1.04),('acid',-5,.84))
score('catalytic_cascade_array',O,field,16.2,'pulse',4,.83,'field',60,('pipe',-3,.91),('acid',-4,.76),('induction',-2,.83))
score('recursive_reverse_array',O,field,17.4,'wheel',4,.77,'field',67,('rollers',0,.74),('beam',-3,.92),('coil',-4,1.22))


# Astronomy, spatial work and the orbital programme.
score('fragment_world_collection fragment_world_collection_machine',O,space,15.3,'swirl',4,1.01,'glass',113,('impeller',-3,.82),('grit',-6,.83),('coil',-1,.93))
score('large_fragment_world_collection_machine',X,space,18.3,'vortex',3,.76,'field',53,('tide',0,.94),('grit',-5,.68),('induction',-3,.83),('beam',-7,.84),reach=59)
score('star_core_stripper',X,plasma,19.4,'ion',4,.76,'field',56,('fire',-2,.91),('tide',-1,.81),('beam',-4,.81),('grit',-7,.73),reach=70)
score('element_copying macro_atomic_resonant_fragment_stripper',O,light,15.6,'orbit',4,.94,'glass',122,('induction',-3,1.06),('frost',-4,.97),('coil',-2,.9))
score('space_elevator',O,lift,16.7,'lift',3,.87,'mesh',56,('rollers',-1,.91),('turbine',-1,1.04),('rods',-6,1.19),('cabinet',-6,.85))
score('space_elevator_mkii',O,lift,17.8,'lift',4,.78,'field',67,('coil',0,.91),('rollers',-3,.84),('induction',-5,.96),('rods',-7,1.31),reach=55)
score('miner_module resource_collection nebula_reaper',O,mine,16.3,'drill',4,.81,'drive',53,('borer',-2,.78),('grit',-5,.73),('beam',-3,.91),('tide',-3,1.08))
score('space_probe_surface_reception',O,scan,15.2,'scanner',3,.88,'glass',127,('cabinet',0,.85),('carriage',-4,.79),('coil',-2,.96),('frost',-7,.84))
score('space_cosmic_probe_receivers',O,scan,17.3,'orbit',4,.97,'glass',148,('beam',-4,.91),('carriage',-4,1.11),('tide',-3,1.3),('cabinet',-3,1.04))
score('inter_stellar subspace_corridor_hub_industrial_array',O,transit,17.9,'vortex',4,.84,'field',65,('turbine',0,1.15),('induction',-3,.98),('tide',-2,1.13),reach=61)
score('subspace_corridor_nexus_industrial_array',X,transit,18.8,'gate',4,.83,'field',58,('tide',-2,.96),('beam',-3,1.12),('coil',-2,1.07),('turbine',-4,.87),reach=64)
score('astral_convergence_nexus',X,orbit,18.4,'orbit',4,.86,'glass',116,('lens',-8,.93),('beam',-3,.83),('coil',-1,.77),('rollers',-4,.97),reach=63)
score('dyson_sphere',X,orbit,19.3,'halo',3,.82,'field',51,('tide',0,1.27),('lens',-8,.71),('fire',-4,1.01),('induction',-5,.87),reach=66)
score('brilliant_stars stellar_vortex_space_station',X,orbit,20.8,'orbit',4,.78,'field',51,('tide',-1,.86),('rotor',-4,.81),('lens',-11,.68,123,2010),('frost',-15,.74),reach=76)
score('cosmos_simulation eye_of_harmony',X,space,21.4,'halo',3,.68,'glass',99,('tide',0,.69),('lens',-6,.73),('coil',-3,.79),('beam',-6,.74),reach=76)
score('compressed_astral_array arcanic_astrograph',O,light,24,'astral',4,.92,'glass',136,('lens',-8,.86,108,2710),('haze',-9,.55,142,2160),('tide',-2,1.44),('coil',-5,.97),reach=68)
score('arcanic_astral_injection arcanic_armillary',O,orbit,18.2,'clock',4,.82,'glass',116,('rollers',-3,.64),('tide',-1,1.15),('lens',-7,.8),('cabinet',-4,.94),reach=64)
score('genesis_engine heart_of_the_cosmos',X,space,18.7,'pulse',4,.72,'field',54,('tide',0,.87),('beam',-3,.83),('lens',-8,.83),('pipe',-6,.71),reach=68)
score('heart_of_the_universe',X,space,20.8,'halo',4,.75,'field',49,('tide',-1,.84),('beam',-5,.92),('lens',-6,.71),('coil',-4,.71),reach=74)
score('evolution_of_primordial primordial_evolution_nexus',X,light,18.9,'orbit',4,.76,'glass',107,('lens',-6,.73),('tide',-2,.76),('coil',-2,.82),('acid',-7,.78))
score('exotic_proliferation dragon_field_proliferation_core',X,field,17.8,'gate',4,.81,'field',65,('tide',-2,.92),('coil',-2,.79),('beam',-3,.92),('frost',-8,1.21))
score('chaos_weave taixu_turbid_array',X,space,19.2,'vortex',4,.76,'glass',108,('impeller',-3,.68),('tide',-1,.77),('lens',-6,.73),('beam',-7,.83))
score('time_space_distortion',O,space,16.8,'orbit',4,.88,'field',69,('coil',-2,.92),('induction',-4,.81),('tide',-1,.97),('lens',-7,.82))
score('spacetime_stasis',X,space,18.7,'clock',3,.81,'glass',113,('tide',0,.83),('frost',-3,.78),('cabinet',-4,.69))
score('supratemporal_boosting world_accelerator',O,field,14.1,'clock',5,1.08,'glass',129,('pins',-6,.67),('carriage',-3,.93),('coil',0,1.03))
score('skeleton_shift_rift_engine',O,transit,16.3,'vortex',4,.91,'drive',64,('rollers',-3,.82),('induction',-3,1.24),('tide',-1,1.36))
score('door_of_create',X,transit,20.5,'gate',3,.69,'field',49,('tide',0,.71),('coil',-3,.94),('lens',-7,.91),('rollers',-5,.83),reach=72)
score('space_scaling_instrument arcane_cache_vault',O,field,16.1,'chamber',4,.88,'glass',127,('coil',0,1.03),('lens',-7,1.16),('carriage',-3,.83))
score('weather_control weather_anchor anchor_clear anchor_thunder anchor_day anchor_night anchor_rain',O,cloud,16.5,'wind',3,.91,'fan',41,('blades',0,.83),('frost',-7,.77),('coil',-3,.84),('steam',-7,.86))
score('simulation_machine',P,data,14.6,'relay',4,.95,'drive',68,('cabinet',0,.91),('pins',-7,.84),('carriage',-4,1.28),('blades',-3,1.04))
score('gravity_normalizer',O,field,11.4,'field',2,.91,'field',68,('coil',0,.91),('cabinet',-5,.92),('induction',-5,.84))
score('gate_rotor',I,mill,8.6,'wheel',3,.84,'mesh',42,('rollers',0,.93),('rods',-3,1.1),('carriage',-5,.83))
score('wormhole',X,transit,14.1,'swirl',3,.91,'field',66,('tide',-1,1.21),('impeller',-4,.72),('frost',-6,.82),('steam',-7,.91))


# User-facing auxiliary machinery. Keep the supplied machine timing, not its audio.
EXTERNAL = {
    'gravity_normalizer': ('ad_astra/sounds/gravity/idle_1.ogg',3.5),
    'gravity_two': ('ad_astra/sounds/gravity/idle_2.ogg',3.5),
    'gravity_three': ('ad_astra/sounds/gravity/idle_3.ogg',3.5),
    'gate_rotor': ('sgjourney/sounds/milky_way_ring_spin.ogg',12.460416666666667),
    'gate_crystal': ('sgjourney/sounds/pegasus_ring_spin.ogg',5.722291666666667),
    'gate_compact': ('sgjourney/sounds/tollan_ring_spin.ogg',5.721416666666666),
    'gate_old': ('sgjourney/sounds/universe_ring_spin.ogg',6.946916666666667),
    'wormhole': ('sgjourney/sounds/wormhole_idle.ogg',5.318833333333333),
}
score('gravity_two',O,field,3.5,'field',1,.95,'field',73,('coil',0,.97),('induction',-2,.8))
score('gravity_three',O,field,3.5,'field',1,.93,'field',69,('coil',0,1.12),('rotor',-5,.9),('cabinet',-4,1.04))
score('gate_crystal',O,orbit,5.7,'swirl',2,1.13,'glass',128,('induction',-2,1.04),('turbine',-2,1.3),('frost',-7,1.31))
score('gate_compact',O,orbit,5.7,'field',2,1.08,'field',99,('rollers',-2,1.12),('rotor',-1,.87),('frost',-6,1.12))
score('gate_old',O,mill,6.9,'wheel',2,.88,'mesh',55,('rollers',0,.87),('rods',-4,1.3),('coil',-6,.71))
for name,(file,seconds) in EXTERNAL.items():
    fields = list(SCORES[name])
    fields[1] = seconds
    if file.startswith('ad_astra/'):
        fields[4]=1
    SCORES[name]=tuple(fields)



# A larger model has its own mechanism, load rhythm and enclosure, even when its recipe
# backend is shared with a small machine. Keep just the electrical tiers in one family.
def plant(key, *args, **kwargs):
    ALIASES.pop(key, None)
    score(key, *args, **kwargs)


# Steam hall. Hammers bottom out under load. Presses hold at pressure for the die.
plant('steam_piston_hammer',S,hammer,14.4,'hammer',4,.76,'piston',22,('rods',-5,.78),('steam',-3,.94),('rollers',-4,.78),room=1.08)
plant('steam_pressor',S,press,13.8,'press',5,.81,'drive',39,('pipe',-1,1.19),('rods',-4,.73),('steam',-6,.86))
plant('steam_foundry',S,pour,15.2,'ladle',4,.84,'piston',30,('fire',-1,.81),('slag',-2,.87),('steam',-7,.85))
plant('steam_oven',S,hot,14.1,'burn',5,.77,'fan',34,('fire',-2,1.12),('steam',-8,.67),('blades',-2,1.08))
plant('steam_grinder',S,crush,13.4,'chew',5,.91,'piston',27,('rods',-4,.86),('stone',-2,.82),('steam',-5,1.07))
plant('large_steam_macerator',S,crush,15.5,'crush',8,.69,'mesh',43,('grit',-2,.71),('stone',-4,.81),('steam',-7,.85),('rollers',-2,.93))
plant('large_steam_bath',S,bubbles,13.9,'tank',5,.79,'drive',33,('acid',-1,.78),('pipe',-4,.96),('steam',-5,.81))
plant('large_steam_mixer',S,stir,14.4,'wash',5,.71,'piston',25,('impeller',-2,.81),('steam',-5,.75),('acid',-2,.88))
plant('large_steam_ore_washer',S,water,15.3,'flow',7,.83,'mesh',42,('pipe',-2,.89),('grit',-4,1.07),('acid',-3,.74),('steam',-6,.83))
plant('large_steam_thermal_centrifuge',S,rotor,14.8,'vent',5,.82,'fan',39,('rotor',-1,1.21),('steam',-4,.9),('slag',-3,.76))
plant('bronze_large_boiler',S,kettle,12.1,'bubbles',5,1.03,'',0,('acid',-1,.9),('fire',-3,.86),('pipe',-5,1.01))
plant('steel_large_boiler',S,kettle,13.5,'valve',4,.87,'piston',26,('pipe',-2,.74),('fire',-2,1.12),('steam',-6,.97))
plant('titanium_large_boiler',S,kettle,14.3,'flame',6,.93,'fan',36,('blades',-2,1.34),('pipe',-3,1.15),('steam',-4,.68))
plant('tungstensteel_large_boiler',S,kettle,15.2,'vent',5,.7,'drive',38,('turbine',-2,.77),('fire',-2,.68),('steam',-6,1.07),('slag',-4,.93))

# Distinct gas, plasma, rocket and steam turbine banks. No common rotor recording at a fixed rate.
plant('gas_large_turbine',E,rotor,13.7,'wind',4,1.22,'fan',53,('turbine',-1,1.19),('blades',-3,.95),('pipe',-7,1.08))
plant('gas_mega_turbine',E,rotor,16.4,'engine',6,.87,'mesh',51,('borer',-4,.93),('turbine',-1,.86),('steam',-7,.69),reach=49)
plant('steam_large_turbine',E,rotor,14.7,'steam',6,.83,'drive',45,('rotor',-2,1.3),('steam',-4,1.02),('pipe',-4,.75))
plant('supercritical_steam_turbine',E,rotor,14.4,'valve',5,1.13,'fan',63,('blades',-3,1.58),('steam',-6,1.14),('impeller',-1,1.26))
plant('supercritical_mega_steam_turbine',E,rotor,17.6,'vent',6,.92,'mesh',42,('turbine',-1,1.11),('steam',-6,1.19),('rods',-6,1.33),('blades',-3,.71),reach=53)
plant('rocket_large_turbine',E,engine,13.4,'burn',5,1.24,'mesh',75,('fire',-3,1.13),('blades',-2,1.57),('pipe',-3,.91))
plant('rocket_mega_turbine',E,engine,16.8,'flame',4,.84,'fan',47,('turbine',-2,.83),('fire',-1,.88),('haze',-7,.69),('steam',-9,.92),reach=52)
plant('plasma_large_turbine',E,plasma,13.1,'ion',4,1.16,'field',97,('rotor',-1,1.43),('coil',-2,1.06),('weld',-10,.81))
plant('plasma_mega_turbine',E,plasma,16.5,'ring_field',5,.94,'field',68,('turbine',-1,.79),('beam',-2,.94),('blades',-4,.92),('induction',-6,1.27),reach=54)
plant('large_combustion_engine',E,engine,14.7,'engine',9,.75,'piston',23,('rods',-2,.78),('borer',-2,1.06),('fire',-6,.71))
plant('large_semi_fluid_generator',E,engine,13.6,'engine',7,.81,'piston',33,('rods',-3,1.1),('impeller',-1,.87),('pipe',-3,1.13))
plant('active_transformer',E,flux,12.8,'field',2,.84,'field',50,('coil',-1,1.19),('cabinet',-5,.71,116,1940),('induction',-6,.88))
plant('generator_array',E,engine,13.9,'engine',8,.92,'piston',41,('turbine',-1,1.24),('induction',-3,1.09),('rods',-5,1.38))
plant('power_substation',E,flux,15.9,'pulse',3,.76,'field',60,('coil',-1,.82),('blades',-4,.86),('weld',-12,.64))

# Rolling, separation and ore dressing.
plant('large_extruder',I,press,14.9,'pull',5,.74,'mesh',39,('ram',-5,.81),('rollers',-1,.72),('rods',-4,.94))
plant('large_solidifier',I,pour,14.1,'stamp',6,.81,'drive',42,('slag',-3,.74),('rollers',-3,1.14),('pipe',-4,.87))
plant('large_extractor',I,piston,13.9,'punch',6,.86,'piston',34,('pipe',-1,.83),('rods',-2,.86),('rollers',-5,1.19))
plant('large_sifting_funnel',I,screen,13.6,'screen',9,.93,'drive',54,('grit',-2,.84),('stone',-6,1.17),('rollers',-3,.91))
plant('large_electromagnet',E,flux,13.8,'field',5,.94,'field',71,('coil',-1,.93),('rollers',-4,.74),('grit',-7,1.2))
plant('large_centrifuge',I,rotor,15.6,'wind',3,.85,'mesh',44,('rotor',-1,.81),('borer',-3,1.05),('rollers',-5,.9))
plant('advanced_rare_earth_centrifugal',E,rotor,16,'scanner',4,.89,'field',75,('rotor',-2,1.42),('grit',-8,.87),('induction',-3,.98))
plant('mineral_liberation_flotation_complex',W,water,16.4,'wash',6,.83,'mesh',41,('pipe',-2,.92),('grit',-3,.95),('acid',-2,1.26),('impeller',-5,.84),reach=51)
plant('platinum_refining_matrix',W,bubbles,16.1,'tank',6,.91,'field',83,('acid',-2,.82),('impeller',-4,1.2),('coil',-3,1.06))
plant('advanced_infinite_driller',X,mine,16.2,'drill',5,.75,'mesh',41,('borer',-2,.86),('grit',-4,.81),('tide',-3,.78),('beam',-7,1.14),reach=60)
plant('bedrock_drilling_rig',I,mine,14.6,'chew',6,.78,'piston',27,('borer',-2,.74),('stone',-2,.83),('rollers',-4,.84))
plant('void_constrained_mining_field',X,field,17.8,'vortex',4,.78,'field',59,('beam',-2,.91),('stone',-5,.66),('tide',-1,.88),('grit',-7,.82),reach=63)
plant('nebula_reaper',X,mine,18.4,'orbit',4,.96,'field',78,('haze',-5,.83),('tide',-2,1.22),('borer',-3,.84),('coil',-6,.88),reach=66)
plant('holy_separator',O,screen,16.1,'wheel',5,.88,'glass',113,('induction',-2,.81),('rollers',-3,.86),('grit',-6,.74),('lens',-8,.89))
plant('quantum_mass_spectrum_array',O,particle,17.6,'collider',4,1.11,'field',95,('induction',-1,1.06),('beam',-3,1.24),('rotor',-4,1.2),('haze',-7,.6),reach=58)
plant('macro_atomic_resonant_fragment_stripper',X,particle,18.5,'singularity',4,.84,'field',68,('beam',-1,.91),('grit',-7,.82),('turbine',-4,.76),('induction',-4,1.17),reach=68)


# Heat treatment and process columns.
plant('multi_smelter',H,hot,13.9,'melt',5,.94,'fan',49,('fire',-2,.94),('rollers',-3,1.06),('slag',-4,.97))
plant('large_arc_smelter',H,arc,14.6,'arc',5,.83,'field',63,('fire',-1,.81),('weld',-5,.74),('coil',-3,.76),('slag',-5,.73))
plant('advanced_multi_smelter',H,pour,14.7,'ladle',5,.93,'drive',57,('fire',-3,1.2),('slag',-1,.91),('coil',-5,1.18))
plant('large_furnace',H,hot,15.2,'flame',4,.8,'fan',31,('fire',-1,.79),('turbine',-4,.84),('rods',-4,.82))
plant('charcoal_pile_igniter',H,hot,11.4,'burn',3,1.08,'',0,('fire',-2,1.08),('frost',-8,.73),('grit',-4,.67))
plant('large_pyrolyse_oven',H,hot,16.1,'burn',6,.78,'fan',35,('fire',-1,.78),('pipe',-4,.82),('steam',-6,.88),('rollers',-4,.86))
plant('large_autoclave',W,vent,15.6,'valve',4,.75,'drive',45,('pipe',-1,.84),('steam',-4,.81),('acid',-4,.87))
plant('large_chemical_bath',W,bubbles,14.6,'tank',6,.79,'mesh',41,('acid',-1,.82),('rollers',-3,.76),('impeller',-3,1.14))
plant('large_brewer',W,bubbles,13.3,'bubbles',4,.88,'drive',45,('acid',-1,1.12),('impeller',-2,.78),('pipe',-6,.89))
plant('large_cracker',H,vent,15.1,'quench',5,.78,'fan',42,('steam',-6,.77),('pipe',-1,.71),('fire',-2,.95),('impeller',-4,1.21))
plant('large_distillery',W,water,14.5,'flow',5,.92,'fan',46,('acid',-3,.97),('pipe',-2,1.07),('steam',-6,.68))
plant('large_electrolyzer',W,arc,14.2,'spark',6,.92,'field',62,('acid',-2,1.16),('coil',-1,.94),('weld',-9,.83))
plant('advanced_vacuum_drying_furnace',H,vent,14.8,'vent',4,.82,'mesh',57,('impeller',-1,.89),('steam',-6,1.11),('blades',-4,1.26),('pipe',-4,.94))
plant('hadron_catalytic_refinery',O,bubbles,18.7,'ion',4,1.03,'field',102,('acid',-4,1.24),('beam',-2,1.16),('impeller',-2,.9),('coil',-5,1.36),reach=61)
plant('cold_ice_freezer',W,ice,12.4,'quench',4,1.18,'fan',58,('steam',-7,1.4),('pipe',-2,1.21),('frost',-6,1.24),('rotor',-3,1.27))
plant('heliophase_leyline_crystallizer',X,ice,17.8,'orbit',3,.93,'glass',104,('frost',-7,.86),('tide',-2,.87),('lens',-6,1.1),('induction',-4,.96),reach=65)
plant('air_scrubber',I,cloud,10.7,'wind',3,1.18,'fan',59,('blades',-2,1.22),('cabinet',-7,.93,95,2130),('pipe',-5,1.28))
plant('large_greenhouse',W,cool,15.2,'flow',5,.93,'fan',33,('acid',-2,1.17),('blades',-3,.82),('steam',-7,1.2))
plant('large_incubator',W,bubbles,14.8,'bubbles',5,.91,'drive',55,('impeller',-1,.94),('cabinet',-8,.89,108,1850),('acid',-4,1.04))
plant('garden_of_hermes',O,cloud,17.6,'wind',4,1.12,'glass',135,('blades',-2,.69),('pipe',-2,1.34),('lens',-8,1.09),('acid',-6,1.28),reach=56)
plant('biosphere_iii',O,water,18.1,'flow',4,.84,'field',74,('impeller',-2,.79),('tide',-1,1.13),('blades',-5,.93),('acid',-5,.87),reach=63)

# Computer rooms and machinery with a moving optical core.
plant('create_computation',X,data,17.2,'chamber',4,.84,'field',65,('coil',-2,1.15),('tide',-2,.83),('rotor',-4,1.25),('pins',-8,1.07),reach=55)
plant('creative_computation_provider',P,data,12.8,'scanner',3,1.09,'fan',46,('rotor',-2,1.26),('coil',-4,1.27),('pins',-8,.89))
plant('high_performance_computation_array',P,data,15.3,'relay',5,.98,'fan',53,('blades',-1,1.05),('cabinet',-7,1.13,113,2110),('rotor',-4,1.37))
plant('network_switch',P,data,11.7,'board',4,1.19,'drive',94,('cabinet',-6,.88,144,2380),('pins',-6,1.11),('rotor',-2,1.51))
plant('overlimit_crafting_storage',O,data,15.8,'printer',5,1.05,'field',95,('induction',-2,1.18),('pins',-7,1.14),('rotor',-3,.91),('lens',-8,.83))
plant('arcane_cache_vault',O,data,16.7,'astral',3,.97,'glass',143,('lens',-6,1.09),('tide',-1,1.12),('pins',-7,.89),('coil',-5,1.13),reach=47)
plant('weather_anchor',O,cloud,17.7,'field',3,.81,'fan',39,('blades',-1,1.28),('coil',-2,.75),('haze',-6,.91),reach=51)
plant('world_accelerator',E,field,12.2,'pulse',4,1.17,'field',118,('coil',-2,1.35),('rotor',-1,1.47),('induction',-6,1.14))
plant('planetary_ionisation_convergence_tower',X,arc,18.7,'ion',4,1.08,'field',86,('coil',-2,1.04),('haze',-4,.87),('weld',-8,.91),('turbine',-2,.87),reach=67)

# Multi-purpose plants. The common chassis has its own rhythm independent of the process.
plant('assemble_plant',P,line,14.1,'line',6,1.03,'mesh',62,('pins',-6,1.06),('rollers',-1,1.23),('plotter',-4,1.18))
plant('assembling_plus',P,arm,15.4,'arm',7,1.14,'field',83,('induction',-3,1.19),('rollers',-1,.93),('pins',-4,1.06),('plotter',-6,1.31))
plant('mage_assembler',P,line,15.7,'rack',5,.84,'mesh',52,('rollers',-2,.76),('pipe',-3,.88),('carriage',-4,1.08),('rods',-4,.93))
plant('assembler_module',P,arm,13.4,'arm',6,1.07,'drive',85,('rotor',-1,1.25),('pins',-4,1.12),('rollers',-4,1.21))
plant('suprachronal_assembly_line_module',O,line,17.7,'printer',6,1.08,'field',102,('beam',-3,1.13),('pins',-4,1.36),('plotter',-6,.72),('rollers',-4,.83),reach=48)
plant('processing_plant',I,tool,14.2,'turn',6,.88,'mesh',46,('spindle',-1,.87),('rods',-4,.93),('rollers',-4,.82))
plant('processing_plus',I,line,14.7,'rack',7,.94,'drive',58,('spindle',-4,1.18),('rollers',-1,.81),('induction',-3,.94))
plant('mixed_plant',W,stir,13.1,'flow',5,.91,'drive',52,('pipe',-1,.84),('impeller',-2,1.13),('acid',-6,1.17))
plant('mixing_plus',W,stir,14.5,'tank',6,1.09,'field',78,('impeller',-1,1.27),('acid',-3,1.14),('induction',-3,1.26))
plant('separated_plant',I,rotor,13.6,'wind',4,.86,'mesh',52,('rotor',-1,.81),('rollers',-4,1.06),('grit',-6,.87))
plant('separating_plus',E,rotor,15.7,'wheel',5,.91,'field',85,('turbine',-2,.82),('coil',-1,.94),('impeller',-5,1.02))
plant('nexus_satellite_factory_mk1',O,tool,16.3,'turn',6,.93,'mesh',55,('spindle',-2,.82),('tide',-1,1.09),('rods',-6,1.02),reach=48)
plant('nexus_satellite_factory_mk2',O,screen,16.1,'wheel',5,1.07,'field',89,('tide',-2,.82),('grit',-5,.82),('induction',-3,1.06),('rotor',-3,1.27),reach=49)
plant('nexus_satellite_factory_mk3',O,water,17.4,'flow',5,.86,'field',69,('pipe',-2,.89),('beam',-2,.91),('tide',-4,1.21),('acid',-5,1.18),reach=51)
plant('nexus_satellite_factory_mk4',O,line,16.9,'arm',6,.87,'field',71,('rollers',-1,.85),('tide',-2,.84),('pins',-5,1.18),('beam',-5,.86),reach=54)


# Resolve these by controller too. A client can start hearing a plant between the
# "formed" packet and the first synchronization of its selected recipe.
CONTROLLERS = {
    'atomic_energy_excitation_plant':'fuel_refining',
    'digestion_tank':'digestion_treatment',
    'dissolving_tank':'dissolution_treatment',
    'flotation_cell_regulator':'flotating_beneficiation',
    'vacuum_drying_furnace':'vacuum_drying',
    'lanthanide_refining_hub':'lanthanide_refining',
    'antientropy_condensation_center':'antientropy_condensation',
    'biological_simulation_laboratory':'biological_simulation',
    'space_infinity_integrated_ore_processor':'space_ore_processor',
    'spacetime_stasis_device':'spacetime_stasis',
    'suprachronal_assembly_resonatic_circuit_assembly_module':'circuit_resonatic_assemble',
    'supratemporal_boosting_engine':'supratemporal_boosting',
    'time_space_distorter':'time_space_distortion',
}
for family,voice in CONTROLLERS.items():
    assert voice in SCORES and family not in ALIASES and family not in SCORES
    ALIASES[family]=voice
