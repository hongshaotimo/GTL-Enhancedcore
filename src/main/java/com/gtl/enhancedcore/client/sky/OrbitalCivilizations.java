package com.gtl.enhancedcore.client.sky;

import org.joml.Vector3f;
import static java.lang.Math.*;
import static com.gtl.enhancedcore.client.sky.OrbitalDocks.*;
import static com.gtl.enhancedcore.client.sky.OrbitalDocks.BEACON;
import static com.gtl.enhancedcore.client.sky.SkyCalendar.Kind.*;

/**
 * The three alternatives share a berth and an indexed vertex stream. Part numbers select
 * rigid transforms in civilizations.glsl, never per-frame construction or world entities.
 */
final class OrbitalCivilizations {
    private final OrbitalDocks d;
    private final boolean fine;

    OrbitalCivilizations(OrbitalDocks dock) {
        d = dock;
        fine = dock.quality != 0;
    }

    void bake() {
        for (boolean light : new boolean[] {false, true}) {
            refinery(light);
            d.seal(DISTRICT + SkyLineage.INDUSTRY.ordinal(), VaultFrame.PORT, light);
            foundry(light);
            activity(SMELT, light);
            convoy(light);
            activity(HOMECOMING, light);
            launchDeck(light);
            activity(FOUNDRY, light);
            heliostat(light);
            d.seal(DISTRICT + SkyLineage.SOLAR.ordinal(), VaultFrame.PORT, light);
            mirrors(light);
            activity(CONVERGE, light);
            prominences(light);
            activity(HELIX, light);
            if (!light) {
                collectors();
                activity(CORONATION, false);
            }
            observatory(light);
            d.seal(DISTRICT + SkyLineage.EXPLORATION.ordinal(), VaultFrame.PORT, light);
            for (int i = 0; i < 3; ++i) {
                d.ID = i;
                dart(false, light);
            }
            activity(SURVEY, light);
            for (int i = 0; i < 7; ++i) {
                d.ID = i;
                dart(i == 0, light);
            }
            activity(DEPARTURE, light);
            receivers(light);
            activity(SkyCalendar.Kind.BEACON, light);
        }
    }

    private void activity(SkyCalendar.Kind kind, boolean glow) {
        d.seal(ACTIVITY + kind.ordinal(), kind.stage, glow);
    }

    // Closed, chamfered pressure hull. Profiles run along +X for vessels, +Y for towers.
    private void shell(boolean tower, int m, double... sections) {
        Vector3f[] prev = null;
        for (int k = 0; k < sections.length; k += 3) {
            double h = sections[k], x = sections[k + 1], z = sections[k + 2];
            Vector3f[] row = new Vector3f[8];
            for (int j = 0; j < 8; j++) {
                double a = (j + .5) * PI / 4, u = x * max(-1., min(1., cos(a) * 1.48));
                double w = z * max(-1., min(1., sin(a) * 1.48));
                row[j] = tower ? v(u, h, w) : v(h, u, w);
            }
            if (prev != null)
                for (int j = 0; j < 8; j++) d.face(prev[j], row[j], row[(j+1)%8], prev[(j+1)%8], m);
            if (k == 0 || k + 3 == sections.length)
                for (int j = 1; j < 7; j += 2) d.face(row[0], row[j], row[j+1], row[j+2], m);
            prev = row;
        }
    }

    private void refinery(boolean light) {
        // The open slip and the long keel of the drydock read as one horizontal silhouette.
        if (!light) {
            for (int side : new int[] {-1, 1}) {
                int z = side * 44;
                d.plate(0,-26,z,340,21,19,DARK);
                d.plate(0,-14,z,357,4,22,GOLD);
                d.plate(0,-39,z,311,6,18,TITAN);
                d.plate(-3,-28,z+side*10,318,3,1.5,AMBER);
                for (int j = -6; j <= 6; j++) {
                    double x = 25*j;
                    d.plate(x,-21,z+side*11,20,8,5,j%4==1?GOLD:TITAN);
                    d.beam(v(x-10,-31,z+side*11),v(x+4,-46,z+side*11),1.6,TITAN);
                    if (fine) {
                        d.plate(x,-37,z+side*10,12,3,2,GLASS);
                        // Bolt a shadowed maintenance catwalk to the outer rail. Its
                        // narrow rows of lit bays give the keel a useful scale cue.
                        d.plate(x,-29,z+side*13,21,2.45,4,DARK);
                        d.plate(x+3,-32,z+side*15,14,2.6,2,j%3==0?TITAN:GLASS);
                        d.plate(x,-34,z+side*16,24,1.45,2.8,j%4==0?IVORY:TITAN);
                        d.beam(v(x-10,-21,z+side*13),v(x-6,-38,z+side*17),.9,TITAN);
                        d.beam(v(x+9,-22,z+side*13),v(x+6,-38,z+side*17),1,GOLD);
                    }
                }
                for (int j = 0; j < 3; j++) {
                    int x = side*(103 + j*28), h = 38+j*14;
                    d.plate(x,-44,1,22,21,68,TITAN);
                    d.plate(x,-52,0,23,4,72,GOLD);
                    d.plate(x,-48-h*.5,3,14,h,37,DARK);
                    d.plate(x,-46-h*.5,-16,6,h-10,3,AMBER);
                    d.plate(x,-45-h,3,16,8,41,TITAN);
                    d.plate(x,-51-h,3,12,5,30,DARK);
                    if (fine) {
                        // Recessed radiator throats and copper bands replace flat red caps.
                        for(int k=-1;k<=1;k++) {
                            d.plate(x,-54-h,3+10*k,9,1.35,6,k==0?RED:GOLD);
                            d.plate(x,-44-h+10*(k+2),3,16,2.29,39,k==0?TITAN:GOLD);
                        }
                        d.plate(x-side*8,-42-h*.5,4,3.7,h*.81,21,TITAN);
                        d.plate(x+side*8,-46-h*.5,1,2,h*.69,18,GLASS);
                    }
                    if (fine) for (int s : new int[] {-1,1})
                        d.plate(x+s*5,-51-h*.5,-17,2,h,3,GOLD);
                }
            }
            d.plate(0,-46,0,211,24,77,DARK);
            d.plate(0,-61,0,173,10,56,GOLD);
            d.plate(0,-69,0,159,8,39,TITAN);
            for (int j = -3; j <= 3; j++) {
                d.plate(23*j,-60,-30,19,13,10,DARK);
                d.plate(23*j,-61,-36,15,8,3,j%2==0?AMBER:RED);
                d.plate(23*j,-31,0,16,34,76,TITAN);
                d.plate(23*j,-12,0,13,4,68,AMBER);
            }
            // Stepped undercarriage: service galleries, conduits and buttresses flank a hot central bay.
            d.plate(0,-79,0,84,17,31,DARK);
            d.plate(0,-82,-17,84,4,4,AMBER);
            d.plate(0,-88,0,49,9,23,TITAN);
            for (int side : new int[] {-1,1}) {
                d.beam(v(42*side,-86,-18),v(108*side,-49,-38),3,TITAN);
                d.beam(v(42*side,-86,18),v(108*side,-49,38),3,TITAN);
                d.plate(104*side,-61,-26,112,11,17,DARK);
                d.plate(104*side,-61,-36,107,5,3,GLASS);
                d.plate(104*side,-68,-26,112,3,18,GOLD);
                d.beam(v(51*side,-58,-40),v(166*side,-58,-40),1.13,AMBER);
                if (fine) for (int j=0; j<7; j++) {
                    d.plate((58+j*16)*side,-54,-39,4,22,4,TITAN);
                    d.plate((58+j*16)*side,-50,-42,4,4,3,GOLD);
                }
            }
            // Bridge on the far wall, stepped glazing and three uneven aerials.
            for (int j=0; j<3; j++) {
                int x=24*j-84, h=64-16*j;
                d.plate(x,h*.5,59,20,h+27,29,TITAN);
                d.plate(x,h-4,55,24,11,38,GLASS);
                d.plate(x,h+3,55,25,3,39,GOLD);
                d.plate(x,h+16,54,3,27,3,DARK);
                d.plate(x,h+30,54,2,6,2,RED);
            }
        } else {
            for (int j=0; j<3; j++) d.flare(v(24*j-84,96-16*j,54),11,54,BEACON);
            for (int j=-3; j<=3; j++) d.flare(v(23*j,-60,-38),14,47,BEACON);
        }
        for (int side : new int[] {-1,1}) {
            // Crane bogies. The upper frame slides on the side wall, independently of the jaws.
            d.ID = side<0?1:2;
            int x=side*123;
            if (!light) {
                for (int z : new int[] {-50,50}) {
                    d.plate(x,0,z,31,28,30,TITAN);
                    d.plate(x,3,z-16,26,6,2,GLASS);
                    d.plate(x,12,z,38,6,33,GOLD);
                    d.beam(v(x+side*7,12,z),v(x+side*16,71,z),6,TITAN);
                    d.beam(v(x-side*13,12,z),v(x+side*6,65,z),3,GOLD);
                    d.beam(v(x+side*3,22,z-7),v(x+side*13,67,z-7),1.8,AMBER);
                    d.plate(x+side*12,75,z,24,18,22,DARK);
                    d.plate(x+side*12,80,z-12,20,4,4,AMBER);
                    if (fine) {
                        d.plate(x+side*12,84,z,19,3.6,17,GOLD);
                        d.plate(x+side*11,87,z,13,3.2,15,TITAN);
                        d.plate(x+side*7,92,z+4,1.5,10,2,IVORY);
                        d.beam(v(x+side*16,74,z),v(x-side*17,13,z),1.43,TITAN);
                        for(int j=0;j<4;j++){
                            double y=24+j*11, a=x+side*(j*3-6);
                            d.beam(v(a,y,z-2),v(a+side*15,y+6,z-2),1.2,IVORY);
                            d.beam(v(a,y,z-2),v(a+side*19,y+12,z-2),.73,TITAN);
                        }
                    }
                }
                d.plate(x+side*12,71,0,16,11,105,TITAN);
                d.plate(x+side*12,73,-63,17,2,3,AMBER);
                for (int j=0; j<3; j++) {
                    int dx=x+side*(6+3*j), h=24+j*14;
                    d.beam(v(dx-4,h,-58),v(dx+5,h+4,-58),1.4,GOLD);
                }
                d.plate(x+side*12,80,0,16,6,103,GOLD);
                d.beam(v(x+side*14,80,47),v(x-side*30,106,47),4,TITAN);
                d.beam(v(x-side*30,106,47),v(x-side*42,106,10),3,GOLD);
                d.beam(v(x-side*41,106,11),v(x-side*41,56,11),1,DARK);
                d.plate(x-side*41,55,11,12,9,15,GOLD);
            } else {
                d.flare(v(x+side*12,81,-65),16,94,BEACON);
                d.flare(v(x-side*41,50,11),12,50,BEACON);
            }
            d.ID=side<0?3:4;
            x=side*187;
            if (!light) {
                d.plate(x,-16,0,21,40,111,TITAN);
                d.plate(x,-27,0,24,7,117,GOLD);
                d.plate(x,-1,0,23,5,119,AMBER);
                for (int z : new int[] {-42,42}) {
                    d.plate(x,11,z,16,27,12,DARK);
                    d.plate(x,25,z,14,6,10,RED);
                    d.beam(v(x,-34,z),v(x-side*31,-74,z),4,TITAN);
                }
            } else d.flare(v(x,26,-42),13,61,BEACON);
        }
    }

    private void foundry(boolean light) {
        if (!light) {
            shell(false,GOLD,-85,5,9,-75,13,21,69,13,21,85,7,15);
            for (int j=-3; j<=3; j++) {
                d.plate(21*j,1,0,17,24,45,AMBER);
                d.plate(21*j,0,0,6,27,48,WHITE);
            }
        } else d.flare(O,89,253,BEACON);
        for (int j=0; j<2; j++) {
            d.ID=1+j;
            if (light) {
                d.flare(O,69,164,BEACON);
                d.flare(O,29,125,GLINT);
            } else {
                d.plate(0,20,0,21,28,28,DARK);
                d.plate(0,18,0,22,8,29,GOLD);
                d.plate(0,7,0,12,9,15,RED);
                d.plate(0,1,0,7,6,8,WHITE);
                for (int z : new int[] {-10,10})
                    d.beam(v(0,26,z),v(j==0?-28:28,55,z),3,GOLD);
            }
        }
        if (light) for (int j=0; j<(fine?53:19); j++) {
            d.ID=j+3;
            d.flare(O,3.8,9,BEACON);
        }
    }

    // A cradle-launched ship: split stern, exposed heat exchangers, a deep ventral keel,
    // inset bridge and restrained gold break-lines running into a glazed prow.
    private void launchDeck(boolean light) {
        d.ID = 0;
        if (light) {
            d.flare(v(109,0,0),13,65,BEACON);
            d.flare(v(-32,33,-5),14,58,GLINT);
            d.flare(v(-92,0,0),62,129,CORONA);
        } else {
            shell(false,TITAN,-83,9,18,-63,16,22,32,12,19,64,14,18,94,6,9,109,1,4);
            d.plate(0,-14,0,111,7,16,DARK);
            d.plate(-3,-18,0,85,2,11,GOLD);
            d.plate(-29,15,0,42,6,25,GOLD);
            d.plate(-33,20,0,26,9,16,DARK);
            d.plate(-29,24,0,29,4,19,GLASS);
            d.plate(-33,27,0,24,2,20,TITAN);
            d.plate(-32,30,-5,2,7,2,GOLD);
            d.plate(2,13,0,32,5,12,DARK);
            d.beam(v(17,15,0),v(79,11,0),2.1,GOLD);
        }
        for (int side : new int[] {-1,1}) {
            double z=side*19;
            if (light) {
                d.flare(v(-96,0,z),17,235,EXHAUST);
                d.flare(v(-95,0,z),28,83,BEACON);
                d.flare(v(57,4,z),11,42,BEACON);
                continue;
            }
            d.plate(-65,0,z,52,24,18,DARK);
            d.plate(-82,0,z,13,25,19,GOLD);
            d.plate(-91,0,z,6,20,17,TITAN);
            d.plate(-95,0,z,3,15,13,WHITE);
            d.plate(-4,-2,z,98,15,7,DARK);
            d.plate(1,-3,z+side*4,105,2,2,AMBER);
            d.beam(v(45,-6,z),v(102,-3,side*6),2.4,GOLD);
            d.beam(v(56,5,z),v(98,3,side*7),1.46,GLASS);
            d.beam(v(-52,14,z),v(-84,26,z),2,TITAN);
            d.beam(v(-52,13,z),v(-81,24,z),1,AMBER);
            for (int i=-3;i<=3;i++) {
                int x=i*13;
                d.plate(x,4,z,10,8,12,i%3==0?GOLD:TITAN);
                d.plate(x,5,z+side*6,8,3,2,GLASS);
                d.beam(v(x-3,-11,z),v(x+1,-5,z+side*4),1.8,TITAN);
                if (fine) d.plate(x,-8,z+side*4,3,6,2,AMBER);
            }
        }
    }

    // Each solar kite carries a faceted mirror head at its apex. The luminous core and
    // softer braided strands share both feet and the head, even when viewed edge-on.
    private void prominences(boolean light) {
        int steps = fine ? 80 : 48;
        for (int j=0;j<2;j++) {
            d.ID = j;
            if (light) {
                for (int k=0;k<(fine?3:2);k++) {
                    Vector3f[] path = new Vector3f[steps+1];
                    for (int i=0;i<=steps;i++) {
                        double u=i*PI/steps, rise=sin(u);
                        double braid=(k==0?0:14)*sin(2*u)*rise;
                        double a=9*u+(k-1)*PI;
                        path[i]=v(23+195*rise*rise+braid*cos(a),
                                101*rise-119*sin(2*u)+braid*sin(a),
                                59*sin(2*u)*rise+braid*cos(a));
                    }
                    d.filament(path,k==0?24:9,k*.5f);
                }
                d.flare(v(218,101,0),29,83,GLINT);
                d.flare(v(23,0,0),66,178,CORONA);
            } else {
                d.plate(218,101,0,12,17,12,GOLD);
                d.plate(218,101,0,13,9,13,WHITE);
                for (int side : new int[] {-1,1}) {
                    blade(new Vector3f[]{v(217,101,0),v(209,101+13*side,0),v(188,101+30*side,0)},
                            new double[]{4,9,.74},IVORY,AMBER);
                    d.beam(v(224,102,0),v(191,101+30*side,0),1.65,GOLD);
                }
            }
        }
    }

    // A five-element interferometer. Each receiver passes through a matching cut in
    // the echo pattern; opposite faces catch the two colours of the returning pulse.
    private void receivers(boolean light) {
        for (int j=0;j<5;j++) {
            d.ID=j;
            if (light) {
                d.flare(v(0,0,-8),33,111,CORONA);
                d.flare(v(-17,0,-2),12,56,GLINT);
                continue;
            }
            shell(false,IVORY,-19,1,1,-4,8,8,7,6,6,23,.65,.65);
            shell(false,BLUE,-6,8,8,0,10,10,4,8,8);
            for (int side : new int[]{-1,1}) {
                d.beam(v(0,5*side,0),v(9,24*side,-4),2.4,TITAN);
                d.beam(v(9,24*side,-4),v(21,34*side,-11),1.35,BLUE);
                d.beam(v(1,5*side,-3),v(10,22*side,-7),1.44,IVORY);
                if (fine) d.beam(v(-7,0,-3),v(5,17*side,-4),1.,GOLD);
            }
        }
    }

    // Industrial finale. The carrier has four feet at x=±69, z=±18. At rest their
    // soles sit at y=-10, exactly on top of the existing seven cross-beams.
    private void convoy(boolean light) {
        d.ID = 0;
        if (!light) {
            shell(false,TITAN, -99,10,17, -83,17,21, -54,17,22, 50,17,22,
                    74,15,20, 94,10,14, 103,8,11);
            d.plate(-48,18,0,67,7,31,DARK);
            d.plate(-48,22,0,53,3,25,GOLD);
            d.plate(-45,27,0,35,8,23,TITAN);
            d.plate(-42,32,0,39,4,26,GLASS);
            d.plate(-43,35,0,43,2,28,IVORY);
            d.plate(-32,39,4,3,7,4,GOLD);
            d.plate(-32,43,4,1.5,2,2,RED);
            d.plate(17,18,0,56,4,13,DARK);
            d.plate(23,20,0,35,2,9,GOLD);
            d.plate(93,5,0,14,3,29,GLASS);
            d.plate(105,-2,0,6,5,21,DARK);
            d.plate(108,-2,0,1,2,15,AMBER);
            d.plate(-3,-16,0,143,6,19,DARK);
            d.plate(5,-20,0,106,2,9,GOLD);
            for (int sign : new int[]{-1,1}) {
                int z=sign*20;
                // Pressure bays, steel rub strip, narrow recessed service lights.
                d.plate(-3,-3,z,152,12,7,DARK);
                d.plate(-1,-8,sign*23,142,2,4,GOLD);
                d.plate(11,10,sign*21,127,3,3,GLASS);
                d.beam(v(61,11,z),v(99,5,sign*11),1.6,IVORY);
                d.plate(-86,-1,sign*14,25,23,18,TITAN);
                d.plate(-97,-1,sign*14,10,18,16,GOLD);
                d.plate(-103,-1,sign*14,4,15,15,DARK);
                d.plate(-105,-1,sign*14,2,11,11,AMBER);
                for (int k=-3;k<=3;k++) {
                    int x=k*17;
                    d.plate(x,2,sign*23,15,11,4,(k==-2||k==2)?IVORY:TITAN);
                    d.plate(x,-5,sign*24,13,1.35,3,AMBER);
                    if (fine) {
                        d.plate(x,6,sign*25,12,2,1,GOLD);
                        d.plate(x+4,1,sign*25,1,6,1,DARK);
                        d.beam(v(x-7,11,sign*20),v(x-4,18,sign*12),1.1,TITAN);
                    }
                }
                for (int x : new int[]{-69,69}) {
                    d.plate(x,-4,sign*21,13,21,10,DARK);
                    d.plate(x,-1,sign*25,12,9,2,GOLD);
                    d.plate(x,-16,sign*18,9,12,8,TITAN);
                    d.plate(x,-22,sign*18,12,4,11,GOLD);
                    if (fine) d.plate(x,-20,sign*22,12,1,3,AMBER);
                }
            }
        } else {
            for (int side : new int[]{-1,1}) {
                d.flare(v(-106,-1,side*14),19,69,BEACON);
                d.flare(v(-106,-1,side*14),10,93,EXHAUST);
                d.flare(v(97,6,side*13),5,23,GLINT);
            }
            d.flare(v(-32,44,4),5,28,BEACON);
        }
        // Six close tugs and a distant lane of ships that stays well above the dock.
        for (int j=1; j<=(fine ? 15 : 13); j++) {
            if (j>6 && j<11) continue;
            d.ID=j;
            if (light) {
                d.flare(v(-42,0,0),12,54,BEACON);
                d.flare(v(-42,0,0),7,83,EXHAUST);
                continue;
            }
            shell(false,TITAN,-42,7,10,-27,11,13,26,10,13,42,5,8);
            d.plate(-39,0,0,9,17,26,DARK);
            d.plate(-44,0,0,3,13,22,AMBER);
            d.plate(8,10,0,29,6,14,GLASS);
            if (j<=6) for(int side : new int[]{-1,1}) {
                d.plate(-6,1,side*13,48,7,5,DARK);
                d.plate(-5,1,side*16,42,2,2,AMBER);
            }
        }
        // Four capture shoes, sliding inboard from the two sill rails. Jets and
        // short incandescent fragments are depth-tested in the same local frame.
        for (int k=0;k<4;k++) {
            d.ID=7+k;
            int s=k%2==0?-1:1, x=k<2?-69:69;
            if (light) {
                d.flare(v(x,12,26*s),19,68,BEACON);
                d.flare(v(x,16,36*s),1,1,15);
                for(int n=0;n<(fine?18:7);n++) d.flare(v(x,15,30*s),1,1,16);
            } else {
                d.plate(x,1,33*s,14,22,10,TITAN);
                d.plate(x,12,30*s,13,9,8,GOLD);
                d.plate(x,18,34*s,17,3,9,DARK);
                d.plate(x,14,36*s,10,3,3,AMBER);
                d.plate(x,-6,42*s,17,8,21,DARK);
                d.beam(v(x,-5,49*s),v(x,13,36*s),2.7,TITAN);
            }
        }
    }

    // A single strip is reused for the articulated collectors and the sails of the explorers.
    // The spine and both bevels have separate normals. Keep endpoints finite even for a needle tip.
    private void blade(Vector3f[] spine, double[] widths, int body, int lip) {
        Vector3f prevL=null, prevR=null, prevC=null;
        for (int i=0; i<spine.length; i++) {
            Vector3f p=spine[i], l=off(p,Z,-widths[i]), r=off(p,Z,widths[i]), c=off(p,Y,widths[i]*.44);
            if (i>0) {
                d.face(prevL,prevC,c,l,body);
                d.face(prevC,prevR,r,c,body);
                d.face(prevR,prevL,l,r,body==IVORY?TITAN:body);
                if (fine || i>1) d.beam(prevL,l,max(.52,min(widths[i]*.136,1.44)),lip);
                if (fine) d.beam(prevR,r,.74,GOLD);
            }
            prevL=l; prevR=r; prevC=c;
        }
    }

    private void heliostat(boolean light) {
        // A faceted sun held between the two halves of the ivory needle.
        if (!light) {
            shell(true,IVORY,-176,1,1,-102,14,14,-74,26,26,-57,28,28,-23,9,9);
            shell(true,GOLD,-155,6,6,-102,10,10,-97,19,19,-91,19,19);
            shell(true,DARK,-81,25,25,-74,31,31,-51,31,31,-46,21,21);
            shell(true,GOLD,-70,32,32,-66,36,36,-59,36,36,-56,32,32);
            shell(true,WHITE,-57,31,31,-53,33,33,-50,30,30);
            shell(true,AMBER,-49,26,26,-40,24,24,-25,12,12);
            shell(true,WHITE,-41,2,2,57,2,2);
            shell(true,WHITE,-17,4,4,-9,15,15,0,18,18,10,15,15,17,4,4);
            shell(true,GOLD,31,10,10,57,19,19,64,17,17,98,9,9,147,1,1);
            shell(true,IVORY,67,19,19,88,16,16,123,5,5);
            shell(true,AMBER,49,18,18,52,22,22,57,22,22,60,19,19);
            for (int i=0; i<8; i++) {
                double a=i*PI/4;
                Vector3f r=v(cos(a),0,sin(a));
                d.beam(off(v(0,-137,0),r,9),off(v(0,-75,0),r,30),1.7,GOLD);
                d.beam(off(v(0,-119,0),r,11),off(v(0,-80,0),r,24),1,AMBER);
                if (fine) d.beam(off(v(0,61,0),r,21),off(v(0,110,0),r,11),1.5,GOLD);
            }
        } else {
            d.flare(v(0,0,-17),151,283,CORONA);
            d.flare(v(0,0,-18),72,246,GLINT);
            d.flare(v(0,-175,0),19,91,BEACON);
            d.flare(v(0,147,0),32,124,CORONA);
            d.flare(v(0,-52,-28),33,154,BEACON);
        }
        for (int j=0; j<20; j++) {
            d.ID=j+1;
            if (j<12) {
                if (!light) {
                    blade(new Vector3f[]{v(17,-48,0),v(49,-55,0),v(89,-41,0),v(128,-7,0),v(154,39,0),v(164,73,0)},
                            new double[]{4,10,17,14,6,.56}, j%2==0?IVORY:GOLD, AMBER);
                    d.beam(v(22,-60,0),v(83,-49,0),3.1,GOLD);
                    d.beam(v(50,-56,0),v(90,-43,0),2.53,TITAN);
                    d.beam(v(90,-43,0),v(130,-9,0),2.32,TITAN);
                    d.beam(v(130,-9,0),v(154,36,0),1.37,AMBER);
                    for (int side : new int[]{-1,1}) {
                        d.beam(v(57,-55,6*side),v(89,-43,9*side),.96,AMBER);
                        d.beam(v(89,-43,9*side),v(130,-8,6*side),1.33,AMBER);
                        d.beam(v(130,-8,6*side),v(156,47,2*side),1.33,GOLD);
                    }
                    d.beam(v(47,-51,0),v(86,-30,0),2.4,WHITE);
                    d.beam(v(87,-30,0),v(127,1,0),2.2,AMBER);
                    d.beam(v(127,1,0),v(155,45,0),1.7,GOLD);
                    if (fine) {
                        // Glazing and ribs follow the underside of each petal, so the
                        // collector catches the key light in sections as it tracks.
                        for (int k=0; k<5; k++) {
                            double x=91+7.4*k, y=-41+.87*(x-89), w=15.9-.64*k;
                            d.beam(v(x,y-2,-w),v(x,y-2,w),.94,k==2?IVORY:GOLD);
                            d.beam(v(x,y-2.76,-w*.69),v(x+4.8,y+1.33,-w*.62),.77,k%2==0?DARK:GLASS);
                            d.beam(v(x,y-2.76,w*.69),v(x+4.8,y+1.33,w*.62),.77,TITAN);
                        }
                        for(int k=-1;k<=1;k+=2) {
                            d.beam(v(94,-40,13*k),v(127,-11,11*k),.61,IVORY);
                            d.beam(v(128,-11,11*k),v(153,35,4*k),.84,OrbitalDocks.SAIL);
                            d.beam(v(113,-12,12*k),v(154,42,5*k),.51,GOLD);
                        }
                        for (int k=0; k<5; k++) {
                            double x=89+k*7, y=-31+k*5.94;
                            d.beam(v(x,y,-2),v(x+3,y-2,-13+k),.84,GOLD);
                        }
                    }
                } else d.flare(v(164,73,0),18,64,j%2==0?GLINT:BEACON);
            } else {
                if (!light) {
                    blade(new Vector3f[]{v(12,72,0),v(45,73,0),v(78,47,0),v(110,-8,0)},
                            new double[]{4,12,8,.55},GOLD,WHITE);
                    d.beam(v(22,61,0),v(69,49,0),2.6,IVORY);
                    d.beam(v(69,49,0),v(98,11,0),1.6,AMBER);
                } else d.flare(v(110,-8,0),13,67,GLINT);
            }
        }
        for (int j=0; j<2; j++) {
            d.ID=21+j;
            if (light) d.flare(v(0,45+j*13,0),18,60,CORONA);
            else band(45+j*13,1.6,1.7,0,0,360, fine?48:32,GOLD,AMBER);
        }
    }

    // Orbits in the XY plane. Material changes follow the actual segment boundaries at all distances.
    private void band(double radius, double w, double depth, double z, double from, double to,
            int count, int armour, int trim) {
        Vector3f[] prev=null;
        for (int i=0; i<=count; i++) {
            double a=toRadians(from+(to-from)*i/count);
            Vector3f r=v(cos(a),sin(a),0);
            Vector3f[] row= {off(v(0,0,z-depth),r,radius+w),off(v(0,0,z-depth),r,radius-w),
                    off(v(0,0,z+depth),r,radius-w),off(v(0,0,z+depth),r,radius+w)};
            if (prev!=null)
                for (int k=0; k<4; k++) d.face(prev[k],row[k],row[(k+1)%4],prev[(k+1)%4],k==1?trim:armour);
            if (i==0 || i==count) if (to-from<359) d.face(row[0],row[1],row[2],row[3],armour);
            prev=row;
        }
    }

    private void mirrors(boolean light) {
        for (int j=0; j<6; j++) {
            d.ID=j;
            if (light) {
                d.flare(v(202,0,0),31,96,CORONA);
                d.flare(v(11,0,0),71,127,BEACON);
            } else {
                d.beam(v(9,0,0),v(197,0,0),1.12,WHITE);
                d.plate(202,0,0,9,18,9,GOLD);
                for (int i : new int[] {-1,1}) {
                    d.face(v(195,0,0),v(210,16,i*24),v(199,1,i*40),v(202,-14,i*19),IVORY);
                    d.beam(v(199,1,i*40),v(210,16,i*24),1.42,GOLD);
                    d.beam(v(196,0,0),v(210,16,i*24),1.65,AMBER);
                }
            }
        }
    }

    // One opaque indexed batch at astronomical distance. Each section contains a
    // rail truck, a counterweight and an independently hinged bank of mirrors.
    // Local +X points away from the star. Distances subtend milliradians at origin.
    private void collectors() {
        for (int j=0; j<32; j++) {
            // Two asymmetric openings reveal the far face and leave room for the plume.
            d.ID=2*j;
            // A continuous double tension rail bridges the gaps between drive stations.
            for (int s : new int[]{-1,1}) {
                d.plate(19,0,11*s,3.1,38.4,2.3,TITAN);
                d.plate(17,0,11*s,1.35,35,1.25,GOLD);
                d.beam(v(20,17*s,11*s),v(8,11*s,0),1.2,DARK);
                if (fine) d.beam(v(18,17*s,11*s),v(18,0,-11*s),.75,GOLD);
            }
            if (j==4 || j==5 || j==21 || j==22 || j==23) {
                d.plate(19,0,0,3,2,24,DARK);
                if (j==5 || j==22) {
                    d.plate(18,0,0,16,19,13,TITAN);
                    d.plate(28,0,0,6,12,17,GOLD);
                    d.plate(32,0,0,4,9,10,DARK);
                    d.plate(19,0,0,6,9,34,GOLD);
                    d.plate(18,0,-21,4,5,14,AMBER);
                }
                continue;
            }
            boolean trunnion=j%4==0 || j==6 || j==20;
            d.plate(3,0,0,14,34,8,DARK);
            d.plate(11,0,-1,3,35,9,GOLD);
            d.plate(4,0,-5,7,31,2,TITAN);
            d.plate(-4,0,0,2,33,5,AMBER);
            d.plate(-1,0,3,12,8,13,TITAN);
            if (fine) {
                d.plate(4,0,-6.3,1.4,27,1,GLASS);
                d.plate(0,0,7,13,5,4,GOLD);
                d.plate(15,0,-1,3,34,4,TITAN);
                for (int s : new int[]{-1,1}) {
                    d.beam(v(9,s*16,0),v(16,s*9,0),1.2,DARK);
                    d.plate(8,s*10,0,3,3,15,IVORY);
                }
            }
            if (trunnion) {
                d.plate(17,0,0,22,18,16,TITAN);
                d.plate(24,0,0,11,14,19,GOLD);
                d.plate(30,0,0,3,13,11,DARK);
                d.plate(12,0,-10,10,19,6,DARK);
                d.plate(12,0,-13,6,16,2,GLASS);
                d.plate(16,0,11,15,5,7,DARK);
                d.plate(26,0,13,14,4,4,AMBER);
                if (j%8==0 || j==20) {
                    for (int s : new int[]{-1,1}) {
                        d.beam(v(24,s*7,8),v(41,0,4),1.3,TITAN);
                        d.beam(v(28,s*6,-7),v(41,0,4),1.6,GOLD);
                    }
                    d.plate(39,0,4,6,7,9,TITAN);
                    d.plate(49,0,4,17,2,2,AMBER);
                }
            }
            // Paired leaves rotate about the same hinge as the recessed bronze spine.
            d.ID=2*j+1;
            double l=trunnion?54:j%2==0?42:35;
            d.plate(-l*.5,0,0,l,2.4,4,GOLD);
            for (int s : new int[]{-1,1}) {
                double y=s*6.8;
                d.plate(-l*.51,y,0,l*.93,10.7,1.9,OrbitalDocks.SAIL);
                d.plate(-l*.51,y+s*5.1,0,l*.96,1.15,2.8,TITAN);
                d.plate(-l*.99,y,0,1.46,11,2.7,IVORY);
                if (fine) {
                    d.plate(-l*.49,y,0,1.14,10.8,2.6,GOLD);
                    d.beam(v(-2,0,0),v(-l*.87,y+s*4.6,1.7),.57,TITAN);
                }
            }
        }
    }

    private void observatory(boolean light) {
        // A thick, tapered crescent, two offset blade tips and a fine counter-rotating interferometer.
        // Keep the line of sight through the centre clear for the actual jump.
        int count=fine?42:30;
        for (int j=0; j<count; j++) {
            double t=(j+.5)/count, angle=toRadians(41+259*t), u=sin(PI*t);
            Vector3f r=v(cos(angle),sin(angle),0), s=v(-sin(angle),cos(angle),0);
            double w=2.2+20*pow(u,1.8), z=25*sin(2*PI*t);
            double half=146*sin(toRadians(129.5/count));
            Vector3f c=off(v(0,0,z),r,127+w*.67);
            if (light) {
                if (j==0 || j==count-1 || (j+2)%9==0)
                    d.flare(off(c,Z,-w),18,87,j%2==0?CORONA:GLINT);
                continue;
            }
            d.box(c,mul(r,w),mul(s,half),mul(Z,2+w*.59),j%5==2?TITAN:DARK);
            d.box(off(c,Z,-3-w*.56),mul(r,.78*w),mul(s,half*.97),mul(Z,2.6),
                    j%6==1?GLASS:j%5==0?TITAN:IVORY);
            d.box(off(c,r,-w),mul(r,1.55),mul(s,half*.96),mul(Z,1+w*.59),BLUE);
            if(fine && u>.26){
                Vector3f cap=off(c,Z,-6.43-w*.56);
                d.box(off(cap,r,-.547*w),mul(r,w*.108),mul(s,half*.92),mul(Z,1.17),j%7==0?WHITE:TITAN);
                d.box(off(cap,r,.49*w),mul(r,w*.24),mul(s,half*.72),mul(Z,2.64),j%4==1?GLASS:OrbitalDocks.SAIL);
                d.box(off(off(cap,r,.45*w),Z,-3),mul(r,.14*w),mul(s,half*.54),mul(Z,.69),j%5==0?GOLD:TITAN);
                d.box(off(off(cap,r,.21*w),s,.78*half),mul(r,.57*w),mul(s,.68),mul(Z,2),IVORY);
                if(j%3==0){
                    Vector3f lens=off(off(cap,r,-w*.23),Z,-4.31);
                    d.box(lens,mul(r,w*.24),mul(s,half*.61),mul(Z,5.4),TITAN);
                    d.box(off(lens,Z,-5.7),mul(r,w*.17),mul(s,half*.5),mul(Z,.73),GLASS);
                }
            }
            if (u>.45 && j%3==1) {
                Vector3f fin=off(c,r,w+2);
                d.beam(fin,off(off(fin,r,15*u),s,29),3.1,TITAN);
                d.beam(off(fin,r,2),off(off(fin,r,15*u),s,66),1.42,IVORY);
                d.box(off(fin,Z,-2),mul(s,half*.64),mul(r,6),mul(Z,21),TITAN);
                d.box(off(fin,Z,-24),mul(s,half*.51),mul(r,4),Z,BLUE);
            }
        }
        if (!light) {
            band(111,1.64,2,6,27,313,count,TITAN,WHITE);
            band(106,.97,2,6,38,302,count,BLUE,IVORY);
            d.plate(-154,0,-21,22,47,33,TITAN);
            d.plate(-154,0,-40,16,37,8,GLASS);
            d.plate(-161,0,-45,4,24,6,BLUE);
            for (int side : new int[] {-1,1}) {
                d.beam(v(-169,0,-25),v(-177,side*87,-46),3.6,IVORY);
                d.beam(v(-164,side*14,-23),v(-181,side*134,-57),1.56,BLUE);
                d.beam(v(-143,side*15,-28),v(-133,side*65,-22),2,TITAN);
            }
        } else {
            d.flare(v(-161,0,-47),51,167,CORONA);
            d.flare(v(-181,134,-57),21,87,GLINT);
            d.flare(v(-181,-134,-57),21,87,GLINT);
        }
        d.ID=1;
        if (!light) {
            band(91,3.6,3,0,-62,137,count,TITAN,BLUE);
            band(95,.85,2,0,-67,144,count,IVORY,BLUE);
            for (int j=0; j<6; j++) {
                double a=toRadians(-58+j*38);
                Vector3f r=v(cos(a),sin(a),0), s=v(-sin(a),cos(a),0);
                d.box(mul(r,91),mul(r,7),mul(s,j%2==0?9:5),mul(Z,7),IVORY);
                d.box(mul(r,83),mul(r,2),mul(s,4),mul(Z,7),WHITE);
            }
        } else d.flare(v(43,-81,0),21,87,GLINT);
        d.ID=2;
        if (!light) {
            band(77,.94,2,0,9,224,count,BLUE,IVORY);
            shell(true,IVORY,-37,1,1,-6,11,11,0,10,10,36,1,1);
            shell(true,BLUE,-9,10,10,0,13,13,8,9,9);
        } else d.flare(v(0,0,-9),39,147,CORONA);
    }

    private void dart(boolean flag, boolean light) {
        if (light) {
            d.flare(v(-31,0,0),12,67,CORONA);
            d.flare(v(-30,0,0),6.6,flag?139:112,EXHAUST);
            if (flag) for(int side : new int[] {-1,1}) {
                d.flare(v(-40,3,side*14),7,41,GLINT);
                d.flare(v(-40,3,side*14),4,114,EXHAUST);
            }
            return;
        }
        shell(false,IVORY,-29,3,4,-18,6,9,12,4,7,47,.47,.83);
        if (flag) {
            // Raised bridge, dark radiator roots and a plated ventral keel make
            // the last ship identifiable in silhouette as well as by engine count.
            d.plate(-3,-4,0,37,4,9,DARK);
            d.plate(-8,-7,0,19,2,6,TITAN);
            d.plate(8,-6,0,14,1,2,BLUE);
            d.plate(-11,5,0,13,5,11,TITAN);
            d.plate(-12,8,0,12,2,8,GLASS);
            d.plate(-14,10,0,10,1,7,IVORY);
            d.plate(-13,13,1,2,7,1.3,GOLD);
        }
        d.plate(-28,0,0,9,8,11,TITAN);
        d.plate(-33,0,0,3,6,8,BLUE);
        d.plate(-4,5,0,18,3,6,GLASS);
        for (int side : new int[] {-1,1}) {
            double z=side*(flag?1:.68);
            blade(new Vector3f[]{v(-39,3,30*z),v(-15,0,16*z),v(9,0,8*z),v(24,0,3*z)},
                    new double[]{.51,8,6,1},IVORY,BLUE);
            if (!flag) continue;
            d.plate(-26,2,15*z,21,7,7,DARK);
            d.plate(-34,2,15*z,7,9,9,TITAN);
            d.plate(-39,2,15*z,3,6,6,BLUE);
            d.beam(v(-21,-1,z*20),v(25,0,z*5),1.46,GOLD);
            d.beam(v(-38,3,z*27),v(-14,1,z*16),1.78,TITAN);
            if (fine) for(int k=0;k<5;k++) {
                d.plate(-27+4*k,5,z*(14-k),2,3,7,IVORY);
                d.plate(-28+4*k,-2,z*(15-k),1.1,2,7,TITAN);
            }
            d.beam(v(-37,4,z*14),v(18,1,z*7),3,TITAN);
            d.beam(v(-39,5,z*14),v(17,2,z*7),1.36,BLUE);
            d.beam(v(-21,5,z*5),v(-33,19,z*9),1.7,IVORY);
            d.beam(v(-41,3,z*14),v(-36,3,z*14),2.25,WHITE);
        }
    }
}
