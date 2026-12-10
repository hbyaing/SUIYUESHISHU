package dev.starcrown;

import java.math.BigDecimal;
import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

/** Gameplay authority lives on the logical server; item-bound fuel, character-bound seeds/turns. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
public final class EternalReturn {
    public static final int CAP=33_550_336, RELEASE_TICKS=35*20, REBIRTH_COST=10_000;
    static final String RELEASE_UNTIL="divine_release_until";
    private static final String RELEASE_WAVE="divine_release_last_wave", FLOOR_CREDIT="resonant_seed_floor";
    private static final int RELEASE_WAVE_INTERVAL=20, SEED_CAP=12, RESONANT_FLOOR=6;
    private static final String CURSE_DUE="bodyfire_next", SCARS="recursion_count", HEALTH_GAIN="recursion_health_applied";
    // One fuel is 0.00001 percentage points, or 0.0000001 of a hit.
    private static final int KINDLING_PERCENT_SCALE=5;
    private static final double KINDLING_PER_UNIT_RATE=Math.pow(10,KINDLING_PERCENT_SCALE+2);
    public static final double INNATE_BONUS=0.20,INNATE_KNOCKBACK_RESISTANCE=0.20;
    /** Native Curios head slot (「首饰」), not the vanilla helmet or offhand. */
    public static final String SLOT="head";
    static final String ROOT="starcrown_eternal_return";
    private static final String FUEL="EternalKindling", AWAKENED="EternalAwakened";
    private static final UUID ATTACK_SPEED=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d62"),
            KNOCKBACK=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d63"),
            INNATE_SPEED_ID=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d64"),
            INNATE_RESISTANCE_ID=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d65"),
            INNATE_TOUGHNESS_ID=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d66"),
            INNATE_ARMOR_ID=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d67");
    private static ResourceLocation id(String path){return new ResourceLocation(StarcrownDoll.ID,path);}
    static final TagKey<DamageType> MAGIC=TagKey.create(Registries.DAMAGE_TYPE,id("eternal_magic_or_true"));
    static final ResourceKey<DamageType> EMBERS=ResourceKey.create(Registries.DAMAGE_TYPE,id("eternal_embers"));
    static final ResourceKey<DamageType> SKYFIRE=ResourceKey.create(Registries.DAMAGE_TYPE,id("eternal_skyfire"));
    static final ResourceKey<DamageType> BODYFIRE=ResourceKey.create(Registries.DAMAGE_TYPE,id("eternal_bodyfire"));
    private static final Set<ServerPlayer> REBIRTHING=Collections.newSetFromMap(new IdentityHashMap<>());

    public static CompoundTag data(Player p){
        var persistent=p.getPersistentData();if(!persistent.contains(ROOT))persistent.put(ROOT,new CompoundTag());
        var d=persistent.getCompound(ROOT);
        if(!p.level().isClientSide && d.getInt("schema")<3){
            if(!d.contains("recursions"))d.putInt("recursions",Math.min(CAP,Math.max(0,d.getInt("memory"))));
            d.putInt("seeds",Math.max(0,Math.min(12,d.getInt("seeds"))));
            // Historical turns were earned without dying: do not turn them into free HP or scars.
            for(String old:new String[]{"savior_until","finale_ready","nearby_friends","seen_v2"})d.remove(old);
            d.putInt("schema",3);
        }
        return d;
    }
    public static long now(ServerPlayer p){return p.server.overworld().getGameTime();}
    static boolean functionalSlot(SlotContext context) {
        return SLOT.equals(context.identifier()) && !context.cosmetic()
                && context.entity() instanceof Player player && !player.isSpectator();
    }
    public static ItemStack equipped(Player player){
        if(player.isSpectator())return ItemStack.EMPTY;
        return CuriosApi.getCuriosInventory(player).resolve().flatMap(h->h.getStacksHandler(SLOT))
                .map(h->{
                    var slots=h.getStacks();
                    for(int index=0;index<slots.getSlots();index++){
                        var stack=slots.getStackInSlot(index);
                        if(stack.is(StarcrownDoll.ETERNAL_RETURN.get()))return stack;
                    }
                    return ItemStack.EMPTY;
                }).orElse(ItemStack.EMPTY);
    }
    static boolean bookWorn(Player p){
        if(p.isSpectator())return false;
        return CuriosApi.getCuriosInventory(p).resolve().map(h->{
            for(var handler:h.getCurios().values()){
                var slots=handler.getStacks(); // Never the cosmetic stacks.
                for(int index=0;index<slots.getSlots();index++)if(slots.getStackInSlot(index).is(KindlingValues.BOOKS))return true;
            }
            return false;
        }).orElse(false);
    }
    public static boolean resonant(Player p){return !equipped(p).isEmpty()&&bookWorn(p);}
    // The historical offering discount and the old ring's book tint are independent of the new curses.
    static boolean bookPresent(Player p){
        for(var s:p.getInventory().items)if(s.is(KindlingValues.BOOKS))return true;
        return p.getOffhandItem().is(KindlingValues.BOOKS)||bookWorn(p);
    }
    private static int clampKindling(int fuel){return Math.max(0,Math.min(CAP,fuel));}
    public static int kindling(ItemStack s){return s.hasTag()?clampKindling(s.getTag().getInt(FUEL)):0;}
    public static boolean awakened(ItemStack s){return s.hasTag()&&s.getTag().getBoolean(AWAKENED);}
    /** Presentation only: max fuel opens the wings without entering the Savior state. */
    public static boolean showsWings(ItemStack relic,boolean unbound){
        return relic.is(StarcrownDoll.ETERNAL_RETURN.get()) && (unbound||kindling(relic)>=CAP);
    }
    public static void setKindling(ItemStack s,int value){int v=clampKindling(value);
        s.getOrCreateTag().putInt(FUEL,v);if(v==CAP)s.getOrCreateTag().putBoolean(AWAKENED,true);}
    public static double kindlingBonusRate(int fuel){return clampKindling(fuel)/KINDLING_PER_UNIT_RATE;}
    /** Exact five fractional percent digits, even for one fuel, independent of locale. */
    public static String kindlingBonusPercent(int fuel){
        return BigDecimal.valueOf(clampKindling(fuel),KINDLING_PERCENT_SCALE).toPlainString()+"%";
    }
    private static int earnedSeeds(CompoundTag d){return Math.min(SEED_CAP,Math.max(0,d.getInt("seeds")));}
    private static int floorCredit(CompoundTag d){
        return d.contains(FLOOR_CREDIT) ? Math.max(0,Math.min(RESONANT_FLOOR,d.getInt(FLOOR_CREDIT)))
                : Math.max(0,RESONANT_FLOOR-earnedSeeds(d));
    }
    // Record the virtual part on entering strict resonance. It never becomes real earned seeds.
    private static void updateSeedFloor(CompoundTag d,boolean resonant){
        if(!resonant)d.remove(FLOOR_CREDIT);
        else if(!d.contains(FLOOR_CREDIT))d.putInt(FLOOR_CREDIT,floorCredit(d));
    }
    public static int seeds(Player p){return seeds(p,p.isAlive()&&!p.isRemoved()&&resonant(p));}
    static int seeds(Player p,boolean resonant){
        var d=data(p);int earned=earnedSeeds(d);
        return resonant?Math.min(SEED_CAP,Math.max(RESONANT_FLOOR,earned+floorCredit(d))):earned;
    }
    /** Rendering predicate only. Never set the actual entity fire flag or alter the fire timer. */
    public static boolean showBodyfire(Player p){
        return p.isAlive()&&!p.isRemoved()&&!p.isCreative()&&!p.isSpectator()
                &&!equipped(p).isEmpty()&&!bookWorn(p);
    }
    public static int turns(Player p){return Math.min(CAP,Math.max(0,data(p).getInt("recursions")));}
    public static String scarBonusPercent(long n){
        return BigDecimal.valueOf(Math.max(0,n),6).multiply(BigDecimal.valueOf(2)).toPlainString()+"%";
    }
    static void setTurns(Player p,long value){data(p).putInt("recursions",(int)Math.min(CAP,Math.max(0,value)));}
    public static long scars(Player p){return Math.max(0,data(p).getLong(SCARS));}
    public static double vulnerability(long count){return 1+Math.max(0,count)*0.00000002d;}
    public static boolean active(ServerPlayer p){return p.isAlive()&&!equipped(p).isEmpty()&&data(p).getLong(RELEASE_UNTIL)>now(p);}
    public static double skyfireDamage(double attack,double maxHealth,int fuel){
        return (attack*3.5+maxHealth*.25)*(1+kindlingBonusRate(fuel));
    }
    private static final String DAMAGE_REMAINDER="seed_damage_remainder", HIT_REMAINDER="seed_hit_remainder";
    private static boolean canEarnCombatSeeds(ServerPlayer p){
        return !equipped(p).isEmpty() && seeds(p)<12;
    }
    /** Respect the explicit caster first. Some mods expose only a traceable projectile. Never infer a nearby owner. */
    public static ServerPlayer combatOwner(DamageSource source){
        Entity owner=source.getEntity();
        if(owner==null)owner=source.getDirectEntity();
        for(int i=0; i<8 && owner!=null; i++){
            if(owner instanceof ServerPlayer player)return player;
            if(!(owner instanceof TraceableEntity trace))return null;
            Entity next=trace.getOwner();
            if(next==owner)return null;
            owner=next;
        }
        return null;
    }
    // Only the native health-write path invokes this, after damage has actually changed HP.
    // Direct health costs, absorption, cancelled hits and the overkill portion are not damage dealt.
    public static void onCombatHealthLost(LivingEntity victim,DamageSource source,double hpLost){
        if(!(victim.level() instanceof ServerLevel) || !Double.isFinite(hpLost) || hpLost<=0
                || source.is(DamageTypes.GENERIC_KILL))return;
        var pOwner=combatOwner(source);
        if(pOwner!=null && pOwner.level()==victim.level() && pOwner.isAlive()
                && foeType(pOwner,victim) && canEarnCombatSeeds(pOwner)){
            var d=data(pOwner);double saved=d.getDouble(DAMAGE_REMAINDER);
            double total=(saved>=0 && saved<50 ? saved:0)+hpLost;
            int earned=(int)Math.min(12,Math.floor(total/50));
            d.putDouble(DAMAGE_REMAINDER,total%50);
            if(earned>0)awardCombatSeeds(pOwner,earned);
        }
        if(victim instanceof ServerPlayer p && canEarnCombatSeeds(p)){
            var d=data(p);int saved=d.getInt(HIT_REMAINDER);
            int next=(saved>=0 && saved<5 ? saved:0)+1;
            d.putInt(HIT_REMAINDER,next%5);
            if(next==5)awardCombatSeeds(p,1);
        }
    }
    private static void awardCombatSeeds(ServerPlayer p,int count){
        var d=data(p);boolean activeBook=resonant(p);
        updateSeedFloor(d,activeBook);
        int gain=Math.min(count,SEED_CAP-seeds(p,activeBook));
        if(gain<=0)return;
        d.putInt("seeds",earnedSeeds(d)+gain);
        updateAttributes(p);EternalReturnNetwork.sync(p);
    }
    public static int burn(Player p,ItemStack halo,ItemStack offering){return burn(p,halo,offering,1);}
    public static int burn(Player p,ItemStack halo,ItemStack o,int requested){
        if(!(p instanceof ServerPlayer sp)||!halo.is(StarcrownDoll.ETERNAL_RETURN.get())||o.isEmpty()
                ||o.is(StarcrownDoll.ETERNAL_RETURN.get())||requested<=0)return 0;
        int n=Math.min(requested,o.getCount()),fuel=kindling(halo);
        var offering=KindlingValues.offering(o,bookPresent(p),n);
        if(!offering.accepted())return 0;
        int gain=Math.min(CAP-fuel,offering.kindling());
        o.shrink(n);setKindling(halo,fuel+gain);p.getInventory().setChanged();
        msg(sp,"offering",n,gain);updateAttributes(sp);EternalReturnNetwork.sync(sp);return gain;
    }
    private static void msg(Player p,String key,Object... args){p.displayClientMessage(Component.translatable("er.starcrowndoll."+key,args),true);}
    static void modifier(ServerPlayer p,Attribute type,UUID id,double amount,AttributeModifier.Operation op){
        var attr=p.getAttribute(type);if(attr==null)return;var old=attr.getModifier(id);
        if(old!=null && old.getAmount()==amount && old.getOperation()==op)return;
        if(old!=null)attr.removeModifier(id);
        if(amount!=0)attr.addTransientModifier(new AttributeModifier(id,"Eternal Return",amount,op));
    }
    public static float armorForDamage(LivingEntity target,float vanilla){
        if(!(target instanceof ServerPlayer p))return vanilla;
        var armor=p.getAttribute(Attributes.ARMOR);
        if(armor==null||armor.getModifier(INNATE_ARMOR_ID)==null)return vanilla;
        double exact=armor.getValue();
        // Do not override another mod's custom armour input or a stack just removed from its slot.
        return vanilla==Math.floor(exact)&&exact!=vanilla&&!equipped(p).isEmpty()?(float)exact:vanilla;
    }
    private static void flight(ServerPlayer p,boolean worn){
        CreativeFlightLease.update(p,CreativeFlightLease.Source.ETERNAL_RETURN,worn&&p.isAlive()&&!p.isRemoved());
    }
    public static void updateAttributes(ServerPlayer p){
        var s=equipped(p);boolean worn=!s.isEmpty()&&p.isAlive()&&!p.isRemoved(), book=worn&&bookWorn(p);
        flight(p,worn);
        EternalResonance.update(p,worn,book);
        updateSeedFloor(data(p),book);
        // The resonance floor pays towards the skill only; preserve the old earned-seed attack speed.
        modifier(p,Attributes.ATTACK_SPEED,ATTACK_SPEED,worn?earnedSeeds(data(p))*.01:0,AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(p,Attributes.KNOCKBACK_RESISTANCE,KNOCKBACK,worn&&active(p)?1:0,AttributeModifier.Operation.ADDITION);
        modifier(p,Attributes.MOVEMENT_SPEED,INNATE_SPEED_ID,worn?INNATE_BONUS:0,AttributeModifier.Operation.MULTIPLY_TOTAL);
        // Vanilla knockback resistance is a clamped 0–1 fraction, so add 20 percentage points.
        modifier(p,Attributes.KNOCKBACK_RESISTANCE,INNATE_RESISTANCE_ID,worn?INNATE_KNOCKBACK_RESISTANCE:0,AttributeModifier.Operation.ADDITION);
        modifier(p,Attributes.ARMOR,INNATE_ARMOR_ID,worn?INNATE_BONUS:0,AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(p,Attributes.ARMOR_TOUGHNESS,INNATE_TOUGHNESS_ID,worn?INNATE_BONUS:0,AttributeModifier.Operation.MULTIPLY_TOTAL);
    }
    static boolean foe(ServerPlayer p,LivingEntity e){return e.isAlive()&&foeType(p,e);}
    // Also valid immediately after a lethal hit, when the target is already at zero HP.
    private static boolean foeType(ServerPlayer p,LivingEntity e){return !e.isInvulnerable()&&e!=p&&!e.isSpectator()
            &&!TwilightCrown.ally(p,e)&&(e instanceof Player other?!other.isCreative()&&p.canHarmPlayer(other):TwilightCrown.hostile(p,e));}

    @SubscribeEvent public static void curioChanged(top.theillusivec4.curios.api.event.CurioChangeEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;
        boolean head=SLOT.equals(event.getIdentifier());
        boolean haloChanged=head&&(event.getFrom().is(StarcrownDoll.ETERNAL_RETURN.get())
                !=event.getTo().is(StarcrownDoll.ETERNAL_RETURN.get()));
        boolean bookChanged=event.getFrom().is(KindlingValues.BOOKS)!=event.getTo().is(KindlingValues.BOOKS);
        if(!haloChanged&&!bookChanged)return;
        if(haloChanged&&equipped(p).isEmpty()){clearTransient(p);data(p).remove("was_worn");}
        updateAttributes(p);EternalReturnNetwork.sync(p);
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p))return;
        var s=equipped(p);boolean worn=!s.isEmpty()&&p.isAlive()&&!p.isRemoved();long t=now(p);var d=data(p);
        flight(p,worn);
        if(p.isAlive())refreshScars(p);
        if(!worn){
            if(d.getBoolean("was_worn")||d.contains(RELEASE_UNTIL)||d.contains(CURSE_DUE)||d.contains(FLOOR_CREDIT)){
                clearTransient(p);d.remove("was_worn");updateAttributes(p);EternalReturnNetwork.sync(p);
            } else if(t%20==0&&p.getInventory().items.stream().anyMatch(a->a.is(StarcrownDoll.ETERNAL_RETURN.get())))
                EternalReturnNetwork.sync(p);
            return;
        }
        boolean book=bookWorn(p);
        boolean updated=!d.getBoolean("was_worn")||book!=d.getBoolean("worn_book");
        d.putBoolean("was_worn",true);d.putBoolean("worn_book",book);
        if(d.contains(RELEASE_UNTIL)&&d.getLong(RELEASE_UNTIL)<=t){
            d.remove(RELEASE_UNTIL);d.remove(RELEASE_WAVE);updated=true;
        }
        if(updated||t%10==0){updateAttributes(p);EternalReturnNetwork.sync(p);}
        tickSkyfire(p,s,d,t);
        EternalResonance.tickShield(p,book,t);
        if(!d.contains(CURSE_DUE))d.putLong(CURSE_DUE,t+20);
        if(t>=d.getLong(CURSE_DUE)){
            d.putLong(CURSE_DUE,t+20);
            if(book)EternalResonance.warm(p,t);
            else if(!p.isCreative()){
                // Make this actual HP loss; shields, armour, Resistance and healing amp don't intercept it.
                p.setHealth(Math.max(0,p.getHealth()-1));
                if(p.getHealth()<=0)p.die(damageSource(p.serverLevel(),BODYFIRE,null,null));
            }
        }
    }

    static DamageSource damageSource(ServerLevel level,ResourceKey<DamageType> key,Entity direct,Entity owner){
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key),direct,owner);
    }
    // Same post-armour/post-absorption final stage for ordinary damage, and an independent persistent scar factor.
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void damage(LivingDamageEvent e){
        if(e.getAmount()<=0||e.getEntity().level().isClientSide||!legitimate(e.getSource()))return;
        var source=e.getSource();double amount=e.getAmount();
        var attacker=combatOwner(source);
        if(!source.is(EMBERS)&&!source.is(SKYFIRE)&&!source.is(BODYFIRE)&&attacker!=null&&attacker.level()==e.getEntity().level()
                &&e.getEntity()!=attacker&&!TwilightCrown.ally(attacker,e.getEntity())){
            var s=equipped(attacker);
            if(!s.isEmpty())amount*= (1+INNATE_BONUS)*(1+kindlingBonusRate(kindling(s)));
        }
        if(e.getEntity() instanceof ServerPlayer p){
            var s=equipped(p);
            if(!s.isEmpty())amount/=1+kindlingBonusRate(kindling(s));
            amount*=vulnerability(scars(p));
        }
        e.setAmount((float)Math.min(Float.MAX_VALUE,amount));
    }
    @SubscribeEvent public static void knockback(LivingKnockBackEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&active(p))e.setCanceled(true);
    }
    public static void action(ServerPlayer p){
        if(!p.isAlive()||p.isSpectator())return;var s=equipped(p);if(s.isEmpty())return;var d=data(p);
        if(active(p)){msg(p,"already_active");return;}
        boolean book=bookWorn(p);
        int available=seeds(p,book);
        if(available<SEED_CAP){msg(p,"not_ready",available);return;}
        d.putInt("seeds",0);
        if(book)d.putInt(FLOOR_CREDIT,RESONANT_FLOOR);else d.remove(FLOOR_CREDIT);
        d.putLong(RELEASE_UNTIL,now(p)+RELEASE_TICKS);d.putInt(RELEASE_WAVE,0);
        dropSkyfire(p,s);
        updateAttributes(p);msg(p,"transform");EternalReturnNetwork.sync(p);
    }
    private static void tickSkyfire(ServerPlayer p,ItemStack relic,CompoundTag d,long t){
        // No implicit restart for an old saved transformation, no double wave or catches after a gap.
        if(!d.contains(RELEASE_WAVE)||!d.contains(RELEASE_UNTIL))return;
        long end=d.getLong(RELEASE_UNTIL);
        if(t>=end)return;
        long elapsed=RELEASE_TICKS-(end-t);
        if(elapsed<RELEASE_WAVE_INTERVAL||elapsed%RELEASE_WAVE_INTERVAL!=0)return;
        int wave=(int)(elapsed/RELEASE_WAVE_INTERVAL);
        if(wave<=d.getInt(RELEASE_WAVE))return;
        d.putInt(RELEASE_WAVE,wave);
        dropSkyfire(p,relic);
    }
    private static void dropSkyfire(ServerPlayer p,ItemStack s){
        double x=p.getX(), y=p.getY(), z=p.getZ(), radius=16;
        var area=new AABB(x-radius,y-radius,z-radius,x+radius,y+radius,z+radius);
        double damage=skyfireDamage(p.getAttributeValue(Attributes.ATTACK_DAMAGE),p.getMaxHealth(),kindling(s));
        for(var target:p.serverLevel().getEntitiesOfClass(LivingEntity.class,area,e->!(e instanceof Player)&&foe(p,e)
                &&Math.abs(e.getX()-x)<=radius&&Math.abs(e.getY()-y)<=radius&&Math.abs(e.getZ()-z)<=radius))
            p.serverLevel().addFreshEntity(new SkyfireProjectileEntity(p.serverLevel(),p,target,damage));
    }
    // Logout/death never rolls back another mod's state or awards a free turn.
    private static void clearTransient(ServerPlayer p){
        var d=data(p);d.remove(RELEASE_UNTIL);d.remove(RELEASE_WAVE);d.remove(CURSE_DUE);d.remove("worn_book");
        EternalResonance.removeShield(p);
    }
    static boolean legitimate(DamageSource source){
        return !source.is(DamageTypes.GENERIC_KILL)&&!source.is(DamageTypes.FELL_OUT_OF_WORLD)
                &&(!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)||source.is(MAGIC));
    }
    private static boolean canRebirth(ServerPlayer p,DamageSource source){
        return !p.isRemoved()&&!p.isCreative()&&!p.isSpectator()&&legitimate(source)&&kindling(equipped(p))>=REBIRTH_COST;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void totem(LivingUseTotemEvent e){
        // An eligible automatic rebirth uses its own fuel and never consumes the carried totem.
        // If fuel is insufficient the ordinary vanilla/other-mod death flow remains available.
        if(e.getEntity() instanceof ServerPlayer p && canRebirth(p,e.getSource()))e.setCanceled(true);
    }
    private static void refreshScars(ServerPlayer p){
        long n=scars(p);
        if(n<=0)return;
        var effect=DivineEffects.SAMSARA_VULNERABILITY.get();
        var current=p.getEffect(effect);
        int shown=(int)Math.min(126,n-1); // Client packet amplifier is a byte; the real count is a long.
        if(current==null||current.getAmplifier()!=shown||!current.isInfiniteDuration())
            p.forceAddEffect(new net.minecraft.world.effect.MobEffectInstance(effect,-1,shown,false,false,true),null);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void cleanse(MobEffectEvent.Remove e){
        if(e.getEntity() instanceof ServerPlayer p&&p.isAlive()&&e.getEffect()==DivineEffects.SAMSARA_VULNERABILITY.get()&&scars(p)>0)
            e.setCanceled(true);
    }
    static double baseHealthCap(){return ((RangedAttribute)Attributes.MAX_HEALTH).getMaxValue();}
    private static boolean rebirth(ServerPlayer p,DamageSource cause){
        if(!canRebirth(p,cause)||!REBIRTHING.add(p))return false;
        try{
            var relic=equipped(p);var d=data(p);var max=p.getAttribute(Attributes.MAX_HEALTH);
            if(max==null)return false;
            setKindling(relic,kindling(relic)-REBIRTH_COST);
            long n=scars(p);d.putLong(SCARS,n==Long.MAX_VALUE?n:n+1);
            setTurns(p,(long)turns(p)+1);
            double before=max.getBaseValue(), after=Math.min(baseHealthCap(),before+2);
            if(after>before){max.setBaseValue(after);d.putDouble(HEALTH_GAIN,d.getDouble(HEALTH_GAIN)+after-before);}
            p.setHealth(p.getMaxHealth());p.deathTime=0;p.fallDistance=0;
            refreshScars(p);
            p.getInventory().setChanged();p.containerMenu.broadcastChanges();
            msg(p,"rewound");EternalReturnNetwork.rewind(p);EternalReturnNetwork.sync(p);
            return true;
        } finally {REBIRTHING.remove(p);}
    }
    // Legacy integration points. The old curse no longer locks other mods' rescues or natural healing.
    public static boolean causalLocked(LivingEntity e){return false;}
    public static boolean noNaturalHealing(Player p){return false;}
    @SubscribeEvent(priority=EventPriority.LOW) public static void clone(PlayerEvent.Clone e){
        var original=e.getOriginal();var root=original.getPersistentData();
        if(root.contains(ROOT)){
            var d=root.getCompound(ROOT).copy();
            for(String k:new String[]{RELEASE_UNTIL,RELEASE_WAVE,CURSE_DUE,"was_worn","worn_book","granted_flight"})d.remove(k);
            EternalResonance.clearTag(d);
            e.getEntity().getPersistentData().put(ROOT,d);
            var old=original.getAttribute(Attributes.MAX_HEALTH);var target=e.getEntity().getAttribute(Attributes.MAX_HEALTH);
            double gained=d.getDouble(HEALTH_GAIN);
            // Vanilla persists the base attribute to disk, but can create a new instance on death.
            // If an integration already copied the old base, do not apply the same increment again.
            if(gained>0&&old!=null&&target!=null&&target.getBaseValue()!=old.getBaseValue())
                target.setBaseValue(Math.min(baseHealthCap(),target.getBaseValue()+gained));
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(LivingDeathEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        if(rebirth(p,e.getSource())){e.setCanceled(true);return;}
        clearTransient(p);flight(p,false);
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof ServerPlayer p){
            updateAttributes(p);refreshScars(p);EternalReturnNetwork.forget(p);EternalReturnNetwork.sync(p);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p){flight(p,false);clearTransient(p);EternalReturnNetwork.forget(p);}
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){
        if(e.getEntity() instanceof ServerPlayer p){updateAttributes(p);refreshScars(p);EternalReturnNetwork.forget(p);EternalReturnNetwork.sync(p);}
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer p){updateAttributes(p);EternalReturnNetwork.sync(p);}
    }
}
