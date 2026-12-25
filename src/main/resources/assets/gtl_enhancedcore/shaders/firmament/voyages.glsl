// Procedures are expressed in the same orbital coordinates as the static geometry.
// "base" is transformed into eye space only after these motions (and shadow casting).
void voyage(float i, inout vec3 p, inout vec3 base, inout mat3 orient, inout float scale){
    float t=phaseOfEvent;
    vec3 up=vec3(0.,1.,0.);
    vec3 radial=normalize(vec3(1.,-.113,0.));
    vec3 lateral=normalize(cross(radial,Axis));
    if(Feature==SKY_FREIGHT){
        // The static buttress at azimuth .3 has an outer face at 176 x .69.
        vec3 outboard=radial*cos(.3)+lateral*sin(.3);
        vec3 berth=Dock+.69*(176.*outboard-23.*Axis);
        if(Lineage!=PATH_COMMON)socket(berth,outboard);
        float distanceIn=sq(1.-smoothstep(.0,.513,t));
        float departure=sq(smoothstep(.755,1.,t));
        float angle=.59*distanceIn-.39*departure;
        vec3 facing=-outboard*cos(angle)+normalize(cross(Axis,outboard))*sin(angle);
        orient=basis(facing,Axis)*rotation(vec3(1.,0.,0.),.21*(distanceIn-departure));
        float reach=(.57*smoothstep(.456,.544,t)+.43*seat(t,.56,122.,.67))*(1.-smoothstep(.716,.752,t));
        float latch=settle(122.*(t-.56));
        base=berth+outboard*(86.+577.*distanceIn+264.*departure+2.42*latch);
        base+=Axis*(172.*distanceIn+98.*departure)+lateral*(142.*departure-94.*distanceIn);
        if(i==1.)p.x+=8.66*reach+2.42*latch;
        if(i>=2.){
            float side=i==2.?1.:-1.;
            float separation=1.-smoothstep(.179,.529,t)+departure;
            base+=orient*vec3(-11.-82.*separation,side*(29.+41.*separation),-32.+side*39.);
            orient*=rotation(vec3(0.,1.,0.),side*(.211+.19*separation));
            scale=1.22;
        }
    }else if(Feature==SKY_TRAIN||Feature==SKY_ASSEMBLY){
        float side=variation<.5?1.:-1.;
        float limit=era<5.5?.68:1.033;
        float arrival=.68*t+.32*smoothstep(.375,.625,t);
        float a=side*(Feature==SKY_TRAIN?mix(-limit,limit,arrival):.22);
        if(Feature==SKY_TRAIN){
            // Step along the arc in approximately constant world-space car lengths.
            float da=(3.5-i)*41.*side/length(along(a));
            a+=da*length(along(a))/length(along(a+.5*da));
        }
        vec3 x=normalize(along(a));
        vec3 y=normalize(cross(x,vec3(-.0294,.2846,-1.)));
        vec3 z=cross(x,y);
        orient=mat3(x,y,z);
        base=arch(a)+vec3(0.,99.,143.);
        float gauge=railGauge()/.445;
        if(Feature==SKY_TRAIN){
            base+=orient*vec3(0.,-3.,-37.-14.*gauge);
            if(side<0.)orient=mat3(-x,y,-z);
        }else{
            // Two telescopic links connect the moving module to the fixed crossbeam.
            float lock=seat(t,.70,96.,1.24);
            float cart=.82*smoothstep(.104,.618,t)+.18*lock;
            float recoil=settle(96.*(t-.70));
            vec3 loadPosition=vec3(0.,-91.+66.*cart-2.5*recoil,
                    -126.+70.*smoothstep(.2,.658,t)+15.*lock);
            loadPosition.z+=15.*(1.-gauge);
            if(i==1.)base+=orient*loadPosition;
            if(i==2.){
                vec3 pivot=vec3(0.,-29.,-106.);
                vec3 link=loadPosition-pivot;
                float len=length(link);
                vec3 n=link/max(.01,len);
                base+=orient*pivot;
                orient*=mat3(vec3(1.,0.,0.),vec3(0.,n.z,-n.y),n);
                p.z*=len;
            }
        }
    }else if(Feature==SKY_SERVICE){
        float turnAngle=4.22*t+1.74;
        float retract=(seat(t,.64,82.,.786)-.099*settle(82.*(t-.64)))*(1.-smoothstep(.65,.736,t));
        vec3 outboard=radial*cos(turnAngle)+lateral*sin(turnAngle);
        float approach=smoothstep(.023,.254,t)*(1.-smoothstep(.72,.963,t));
        vec3 point=Dock-Axis*(53.+12.*sin(t*9.))+outboard*12.;
        base=point+outboard*(167.-68.*approach)-Axis*(85.-37.*approach);
        if(Lineage!=PATH_COMMON){
            socket(point,outboard);
            vec3 sweep=cross(outboard,Axis);
            base=point+outboard*(138.-69.*approach)+sweep*(91.*sin(turnAngle))+Axis*(75.*cos(turnAngle));
        }
        base+=outboard*(retract*21.);
        vec3 sightLine=point-base;
        orient=basis(normalize(sightLine),Axis);
        if(i==0.)scale=2.01;
        else{
            p.x*=length(sightLine);
            float arc=approach*(1.-smoothstep(.64,.659,t));
            if(Glow==0)p.yz*=1.75*arc;
            else scale=arc;
        }
    }else if(Feature==SKY_EXPEDITION) {
        float row=floor((i+1.)*.5);
        float side=mod(i,2.)*2.-1.;
        float gather=1.-smoothstep(.013,.372+row*.049,t);
        float burn=max(0.,t-.505-.029*i);
        float jump=burn/(burn+.067);
        vec3 course=normalize(vec3(-1.,.391,-.259));
        orient=basis(course,up)*rotation(vec3(1.,0.,0.),.224*sin(t*5.+i));
        base=Dock+vec3(-248.,154.,56.)+course*(9160.*jump*burn+78.*t);
        if(i>0.){
            base+=orient*vec3(-81.*row-149.*gather,side*(29.+23.*row+84.*gather),side*(35.+17.*row));
            scale=2.19-row*.25;
        }else scale=1.23;
        if(Glow==1&&Mark.x==12.)scale*=1.+1.61*jump;
    }else if(Feature==SKY_VISITOR){
        // A distant scout emerges below the spiral, turns its vanes and recedes.
        vec3 sky=normalize(vec3(.404,.723,-1.));
        vec3 right=normalize(cross(sky,up));
        float unfold=(.46*smoothstep(.16,.449,t)+.54*seat(t,.5,121.,2.19)-.047*settle((t-.5)*121.))
                     *(1.-smoothstep(.69,.894,t));
        float flight=1.-smoothstep(.01,.49,t)-smoothstep(.55,.997,t);
        base=sky*(4680.+2160.*abs(flight))+right*(1125.*flight+637.)-up*(385.+133.*unfold);
        float unfurl=.51*smoothstep(.47,.506,t)-.13*smoothstep(.506,.535,t);
        orient=basis(normalize(-sky+right*(.81*flight+.44)),up)*rotation(vec3(1.,0.,0.),t*3.4+unfurl);
        if(i>0.)orient*=rotation(vec3(1.,0.,0.),TAU*(i-1.)/3.)*rotation(vec3(0.,0.,1.),1.09*(1.-unfold));
        scale=3.39*(1.-.58*abs(flight));
    }
}
