package dev.starcrown;

/**
 * First-person animation only. Key times use client ticks. Position is the
 * winding in camera space. Banking the forearm separately lets it lead the tip.
 */
final class ExcaliburSwing {
    record Pose(float x, float y, float z, float roll, float pitch, float face, float bank, float reach) {
        private Pose difference(Pose previous, float dt) {
            return new Pose((x-previous.x)/dt, (y-previous.y)/dt, (z-previous.z)/dt,
                    (roll-previous.roll)/dt, (pitch-previous.pitch)/dt, (face-previous.face)/dt,
                    (bank-previous.bank)/dt, (reach-previous.reach)/dt);
        }

        private Pose blend(float a, Pose b, float c, Pose d, float e, Pose f, float g) {
            return new Pose(x*a+b.x*c+d.x*e+f.x*g, y*a+b.y*c+d.y*e+f.y*g, z*a+b.z*c+d.z*e+f.z*g,
                    roll*a+b.roll*c+d.roll*e+f.roll*g, pitch*a+b.pitch*c+d.pitch*e+f.pitch*g,
                    face*a+b.face*c+d.face*e+f.face*g, bank*a+b.bank*c+d.bank*e+f.bank*g,
                    reach*a+b.reach*c+d.reach*e+f.reach*g);
        }
    }

    // Keep the broad face close to the right shoulder. Both hand sockets
    // stay below the sight line and the long edge continues above the frame.
    static final Pose REST = new Pose(.138F,-.225F,-.488F,-26,7,-29,0,0);
    private static final Pose STILL = new Pose(0,0,0,0,0,0,0,0);
    private record Key(float time, Pose pose) {
        Key(float t,float x,float y,float z,float roll,float pitch,float face,float bank,float reach) {
            this(t,new Pose(x,y,z,roll,pitch,face,bank,reach));
        }
    }

    // The guard leads out of the lower corner. Let the edge turn into
    // view before the weight settles back onto both hands.
    static final int DRAW_TICKS=14;
    private static final Key[] DRAW = {
            new Key(0,    .461F,-.628F,-.427F,-99,-52,-68, .12F,1),
            new Key(3.6F, .347F,-.381F,-.469F,-61,-38,-55, .27F,.78F),
            new Key(6.8F, .189F,-.189F,-.533F,-30,-16,-47, .16F,.35F),
            new Key(10.3F,.126F,-.204F,-.481F,-23,  6,-25,-.04F,.08F),
            new Key(DRAW_TICKS,REST)
    };
    static Pose draw(float age) { return at(DRAW,age); }

    // Angles are unwrapped about the grip. Key times are in game ticks.
    // A shared hand carrier moves across the frame, then the wrists turn
    // the blade. The recovery passes below the near field of view.
    private static final Key[] OUTWARD = {
            new Key(0,REST),
            new Key(1.3F, .216F,-.295F,-.474F, -64,-14,-47, .31F,.52F),
            new Key(2.9F, .358F,-.359F,-.429F,-114,-26,-71, .74F,.95F),
            new Key(5.4F, .653F,-.321F,-.421F,-137,-13,-80, .94F,1),
            new Key(6.6F, .593F,-.250F,-.411F,-127,-25,-70, .92F,1),
            new Key(7.55F,.313F,-.183F,-.449F,-113,-28,-49, .62F,1),
            new Key(8.30F,.039F,-.126F,-.493F, -90,-23,-28, .30F,1),
            new Key(9.15F,-.217F,-.104F,-.466F,-64,-24,-13,-.11F,1),
            new Key(9.95F,-.485F,-.128F,-.469F,-55,-38,-12,-.32F,1),
            new Key(10.8F,-.709F,-.201F,-.402F,-49,-99,-20,-.42F,1),
            new Key(12.2F,-.864F,-.331F,-.369F,-43,-133,-48,-.49F,1),
            new Key(15.4F,-.814F,-.490F,-.389F,-27,-154,-60,-.45F,1),
            // Raise the foreshortened point first. The hands slow down as
            // the wider face turns out and then settle under the guard.
            new Key(18.5F,-.395F,-.923F,-.426F,-53,-137,-73,-.35F,1),
            new Key(20.5F, .032F,-1.046F,-.454F,-37,-86,-76,-.15F,1),
            new Key(22.1F, .200F,-.742F,-.478F,-18,-58,-75, .06F,1),
            new Key(23.9F, .262F,-.382F,-.501F,-12,-43,-71, .20F,.91F),
            new Key(26.2F, .216F,-.207F,-.513F,-18,-20,-52, .12F,.55F),
            new Key(28.7F, .136F,-.207F,-.481F,-27,  5,-27,-.03F,.12F),
            new Key(30.8F,REST)
    };

    // The reverse stroke is its own take. It starts low, crosses the
    // near left corner and rises through the reticle into a high exit.
    private static final Key[] INWARD = {
            new Key(0,REST),
            new Key(1.15F,.031F,-.327F,-.475F,-102,-31,-59, .24F,.57F),
            new Key(2.6F,-.215F,-.385F,-.432F,-204,-22,-75, .41F,1),
            new Key(4.4F,-.355F,-.336F,-.420F,-232,-20,-77,.35F,1),
            new Key(5.6F,-.307F,-.259F,-.438F,-237,-31,-68,.18F,1),
            new Key(6.65F,-.140F,-.158F,-.452F,-243,-26,-48,-.18F,1),
            new Key(7.5F,.008F,-.108F,-.482F,-250,-19,-30,-.29F,1),
            new Key(8.35F,.233F,-.049F,-.529F,-263,-21,-12,-.38F,1),
            new Key(9.15F,.480F, .018F,-.509F,-275,-31,-11,-.58F,1),
            new Key(10.1F,.719F, .044F,-.397F,-286,-103,-20,-.70F,1),
            new Key(11.8F,.922F, .017F,-.393F,-301,-131,-45,-.79F,1),
            new Key(14.6F,.995F,-.204F,-.421F,-306,-147,-70,-.83F,1),
            new Key(18.1F,.871F,-.521F,-.420F,-312,-148,-76,-.58F,1),
            new Key(20.3F,.722F,-.924F,-.466F,-344,-119,-77,-.42F,1),
            new Key(22.6F,.445F,-.781F,-.494F,-381, -63,-72,-.19F,1),
            new Key(24.6F,.290F,-.394F,-.508F,-398, -36,-61, .09F,.89F),
            new Key(27.1F,.151F,-.205F,-.521F,-398, -11,-42, .11F,.42F),
            new Key(29.2F,.129F,-.209F,-.486F,-386,   6,-27,-.02F,.07F),
            new Key(30.8F,REST.x,REST.y,REST.z,REST.roll-360,REST.pitch,REST.face,0,0)
    };

    // The three paths pass the reticle at tick 7. Each take includes its own
    // wind-up and recovery so an intervening ordinary swing cannot flip it.
    private static final Key[] RISE = {
            new Key(0,REST),
            new Key(2.6F,.393F,-.372F,-.439F,-112,-29,-66,.74F,1),
            new Key(4.8F,.420F,-.333F,-.485F,-130,-47,-61,.83F,1),
            new Key(5.7F,.302F,-.286F,-.518F,-122,-62,-45,.67F,1),
            new Key(6.35F,.149F,-.243F,-.547F, -95,-78,-29,.42F,1),
            new Key(7.0F,-.031F,-.185F,-.579F,  -9,-79,-14,.07F,1),
            new Key(7.65F,-.214F,-.129F,-.548F, 32,-60,-13,-.21F,1),
            new Key(8.6F,-.465F,-.072F,-.482F, 44,-32,-17,-.43F,1),
            new Key(9.8F,-.71F,-.104F,-.422F, 41,-49,-28,-.51F,1),
            new Key(12.4F,-.825F,-.345F,-.402F,  2,-116,-54,-.45F,1),
            new Key(16.3F,-.504F,-.766F,-.428F,-39,-134,-69,-.29F,1),
            new Key(19.7F,.135F,-.568F,-.493F,-40,-49,-49,.02F,.73F),
            new Key(23.5F,REST)
    };
    private static final Key[] LEVEL = {
            new Key(0,REST),
            new Key(2.8F,.443F,-.244F,-.44F,-65,-25,-65,.64F,1),
            new Key(4.8F,.55F,-.211F,-.45F,-77,-34,-57,.84F,1),
            new Key(5.8F,.345F,-.201F,-.511F,-74,-49,-39,.64F,1),
            new Key(6.55F,.141F,-.195F,-.554F,-58,-70,-25,.38F,1),
            new Key(7F,0,-.185F,-.579F,0,-79,-13,.08F,1),
            new Key(7.45F,-.141F,-.179F,-.563F,58,-71,-17,-.17F,1),
            new Key(8.2F,-.361F,-.185F,-.507F,75,-48,-21,-.38F,1),
            new Key(9.5F,-.665F,-.2F,-.43F,78,-34,-37,-.47F,1),
            new Key(12F,-.82F,-.347F,-.41F,61,-97,-55,-.39F,1),
            new Key(16.2F,-.41F,-.697F,-.459F,9,-131,-65,-.28F,1),
            new Key(19.5F,.12F,-.543F,-.48F,-36,-48,-52,.04F,.69F),
            new Key(23.5F,REST)
    };
    private static final Key[] DROP = {
            new Key(0,REST),
            new Key(2.7F,.085F,-.061F,-.446F,-9,-6,-63,.33F,1),
            new Key(4.8F,.032F,.084F,-.473F,-3,-17,-83,.5F,1),
            new Key(5.8F,.016F,-.01F,-.506F,-1,-41,-80,.34F,1),
            new Key(7F,0,-.185F,-.579F,0,-79,-73,.02F,1),
            new Key(8.4F,-.018F,-.381F,-.524F,2,-121,-69,-.25F,1),
            new Key(10.1F,-.041F,-.517F,-.466F,3,-141,-67,-.31F,1),
            new Key(14F,.048F,-.655F,-.422F,-11,-136,-57,-.22F,1),
            new Key(18.3F,.208F,-.491F,-.469F,-32,-46,-48,.06F,.61F),
            new Key(22.3F,REST)
    };
    static Pose mana(ExcaliburEffects.Cut cut,float age) {
        if(cut==ExcaliburEffects.Cut.SWEEP)return at(LEVEL,age);
        if(cut==ExcaliburEffects.Cut.DROP)return at(DROP,age);
        Pose p=at(RISE,age);
        if(cut!=ExcaliburEffects.Cut.BACK || p==REST)return p;
        // Mirror the low pickup and exit only. Both slashes start and settle
        // in the same main-hand stance, with the same two palm sockets.
        float mirror=ExcaliburSwordStroke.ease(age,0,3.7F)*(1-ExcaliburSwordStroke.ease(age,15,20));
        float side=1-2*mirror;
        return new Pose(side*p.x,p.y,p.z,side*p.roll,p.pitch,p.face,side*p.bank,p.reach);
    }

    // Short forward extension and a low horizontal sweep. The luminous edge
    // reaches screen centre at the wave's shared server contact time.
    private static final Key[] LUNGE = {
            new Key(0,REST),
            new Key(1.9F,.285F,-.177F,-.450F,-73,-36,-54,.37F,.48F),
            new Key(4.2F,.115F,-.158F,-.653F,-61,-72,-43,.54F,1),
            new Key(6.5F,.074F,-.131F,-.734F,-49,-77,-40,.28F,1),
            new Key(9.4F,.166F,-.186F,-.624F,-57,-51,-32,.15F,.46F),
            new Key(13,REST)
    };
    // The charging key and the first release key are the same two-handed grip.
    // Swing left to right. The edge crosses the aim direction on tick seven.
    private static final Pose LOW=new Pose(-.032F,-.228F,-.594F,93,-29,-19,-.30F,1);
    private static final Key[] SWEEP = {
            new Key(0,LOW),
            new Key(3.5F,-.082F,-.240F,-.558F,100,-24,-25,-.40F,1),
            new Key(4.9F,-.134F,-.229F,-.553F,103,-39,-35,-.45F,1),
            new Key(6.05F,-.152F,-.199F,-.588F,89,-68,-47,-.33F,1),
            new Key(6.6F,-.078F,-.171F,-.612F,60,-78,-41,-.19F,1),
            new Key(7F,.002F,-.157F,-.620F,0,-84,-34,.04F,1),
            new Key(7.52F,.131F,-.136F,-.588F,-59,-72,-31,.31F,1),
            new Key(8.45F,.298F,-.104F,-.517F,-75,-47,-26,.55F,1),
            new Key(10.3F,.454F,-.122F,-.441F,-76,-23,-30,.62F,1),
            new Key(13.1F,.411F,-.184F,-.442F,-64,-23,-41,.46F,.88F),
            new Key(17.7F,.244F,-.247F,-.503F,-40,-14,-34,.22F,.52F),
            new Key(22,REST)
    };
    static Pose surge(Pose regular,float thrust,float sweep,float charge,float preparation) {
        Pose start=thrust>=0 && thrust<13?at(LUNGE,thrust):regular;
        if(charge>=0) {
            float f=ExcaliburSwordStroke.ease(charge,0,5.5F);
            return start.blend(1-f,LOW,f,STILL,0,STILL,0);
        }
        if(sweep>=0 && sweep<22) {
            var slash=at(SWEEP,sweep);
            float f=ExcaliburSwordStroke.ease(preparation+sweep,0,4.5F);
            return slash.blend(f,start,1-f,STILL,0,STILL,0);
        }
        return start;
    }

    private static final int STRIKE_INTERVAL = 12;
    private static final float TRANSITION = 4;
    private Key[] current = OUTWARD, previous;
    private boolean second;
    private int tick = 32, outgoing;

    void advance(boolean started) {
        if (tick < 32) tick++;
        if (tick >= TRANSITION) previous = null;
        // This clock affects only rendering. The server still owns attacks,
        // cooldowns and effects. Do not queue extra strokes after input stops.
        if (!started || tick < STRIKE_INTERVAL) return;
        previous = tick < 31 ? current : null;
        outgoing = tick;
        current = second ? INWARD : OUTWARD;
        second = !second;
        tick = 0;
    }

    boolean returning() { return current == INWARD; }
    float age(float partial) { return tick + partial; }
    float previousAge(float partial) {
        return previous==null || tick+partial>=TRANSITION ? -1F : outgoing+tick+partial;
    }

    int ticksUntilContact() {
        return Math.max(0,7-tick);
    }

    void reset() {
        tick = 32;
        second = false;
        previous = null;
    }

    Pose sample(float partial) {
        float t = tick + partial;
        var pose = at(current,t);
        if (previous == null || t >= TRANSITION) return pose;
        var from = at(previous,outgoing+t);
        float weight = ExcaliburSwordStroke.ease(t,0,TRANSITION);
        // Keep each take's authored spin and choose a consistent full turn
        // when switching between tracks below the frame.
        if (previous == INWARD && from != REST)
            from = new Pose(from.x,from.y,from.z,from.roll+360,from.pitch,from.face,from.bank,from.reach);
        var result=from.blend(1-weight,pose,weight,STILL,0,STILL,0);
        // Redirect the grip below the frame when the previous strike is
        // still out to the side. Keep position and velocity at both joins.
        float below=1-ExcaliburSwordStroke.ease(outgoing,18,25);
        float dip=below*4*weight*(1-weight);
        return new Pose(result.x,result.y-dip,result.z,result.roll,result.pitch,
                result.face,result.bank,result.reach);
    }

    private static Pose at(Key[] keys,float t) {
        if (t >= keys[keys.length-1].time) return REST;
        int i = 0;
        while (keys[i+1].time <= t) i++;
        float dt = keys[i+1].time - keys[i].time;
        float u = (t-keys[i].time)/dt, b = u*u*(3-2*u);
        return keys[i].pose.blend(1-b,keys[i+1].pose,b,tangent(keys,i),dt*u*(1-u)*(1-u),
                tangent(keys,i+1),dt*u*u*(u-1));
    }

    private static Pose tangent(Key[] keys,int i) {
        if (i == 0 || i == keys.length-1) return STILL;
        return keys[i+1].pose.difference(keys[i-1].pose,keys[i+1].time-keys[i-1].time);
    }
}
