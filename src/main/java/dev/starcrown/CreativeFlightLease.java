package dev.starcrown;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/** One server-side owner for the three in-mod providers of vanilla creative-style flight.
 * Forge 1.20.1 does not expose a provider-aware creative-flight attribute; vanilla exposes a
 * mayfly bit shared with other mods, so retain any independent permission present at acquisition.
 */
final class CreativeFlightLease {
    enum Source { DIVINE_WILL, TWILIGHT, ETERNAL_RETURN;
        int bit(){return 1 << ordinal();}
    }
    private static final String KEY="starcrown_flight_lease", SOURCES="providers", BEFORE="mayfly_before";
    private static final int SOURCES_MASK=(1 << Source.values().length)-1;

    private CreativeFlightLease(){}

    static void update(ServerPlayer player,Source provider,boolean enable){
        var root=player.getPersistentData();
        var abilities=player.getAbilities();
        boolean vanilla=player.isCreative()||player.isSpectator();
        var lease=root.getCompound(KEY);
        int previous=lease.getInt(SOURCES)&SOURCES_MASK;
        boolean before=lease.getBoolean(BEFORE);
        if(!root.contains(KEY,Tag.TAG_COMPOUND)){
            // Older saves held independent snapshots, sometimes nested under another grant.
            // If any legacy snapshot saw false, the true bit was ours, not a new provider.
            var eternal=root.getCompound(EternalReturn.ROOT);
            var divine=root.getCompound(DivineWill.LEASE);
            var twilight=root.getCompound(TwilightCrown.LEASE);
            boolean oldEternal=eternal.getBoolean("granted_flight");
            boolean oldDivine=divine.contains(BEFORE,Tag.TAG_BYTE);
            boolean oldTwilight=twilight.contains(BEFORE,Tag.TAG_BYTE);
            if(oldEternal)previous|=Source.ETERNAL_RETURN.bit();
            if(oldDivine)previous|=Source.DIVINE_WILL.bit();
            if(oldTwilight)previous|=Source.TWILIGHT.bit();
            boolean owner=oldEternal||(oldDivine&&!divine.getBoolean(BEFORE))||(oldTwilight&&!twilight.getBoolean(BEFORE));
            before=abilities.mayfly&&!vanilla&&!owner;
            if(oldEternal)eternal.remove("granted_flight");
            if(oldDivine)divine.remove(BEFORE);
            if(oldTwilight)twilight.remove(BEFORE);
        }
        if(previous==0&&!enable)return;
        // A vanilla or third-party overwrite that actually revoked the bit must not be
        // re-granted after the last lease ends. Reassert only while a live provider needs it.
        if(!vanilla&&!abilities.mayfly)before=false;
        int next=enable?previous|provider.bit():previous&~provider.bit();
        if(next==0)root.remove(KEY);
        else {
            lease.putInt(SOURCES,next);
            lease.putBoolean(BEFORE,before);
            root.put(KEY,lease);
        }
        if(vanilla)return;
        boolean wanted=next!=0||before;
        if(abilities.mayfly==wanted&&(wanted||!abilities.flying))return;
        abilities.mayfly=wanted;
        if(!wanted){
            abilities.flying=false;
            if(provider==Source.ETERNAL_RETURN)player.fallDistance=0;
        }
        // Acquiring permission never sets flying=true; the native double-jump controls it.
        player.onUpdateAbilities();
    }
}
