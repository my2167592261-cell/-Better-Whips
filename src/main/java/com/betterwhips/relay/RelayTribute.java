package com.betterwhips.relay;

import net.minecraft.nbt.CompoundTag;
import com.betterwhips.registry.ModEffects;
import com.betterwhips.network.ForgePacketBridge;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import static com.betterwhips.config.RelayOption.*;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;

public final class RelayTribute {
    private static final UUID LOSS=UUID.fromString("b58fa87a-7381-4422-9969-81b28b09ad02");
    private static final UUID GAIN=UUID.fromString("985b577c-a66d-4b2d-b34d-6faec7335cc7");
    private static final String KEY="better_whips:realm_spoils";
    private static final Map<ServerPlayer,RelayTribute> REWARDS=new IdentityHashMap<>();
    private static final Map<LivingEntity,RelayTribute> BENEFICIARIES=new IdentityHashMap<>();
    private static final Set<LivingEntity> DRAINED=Collections.newSetFromMap(new IdentityHashMap<>());
    private final ServerPlayer owner;
    private LivingEntity victim;
    private final List<Row> rows=new ArrayList<>();
    private final double originalMax;
    private double magicGain;
    private long expiry;
    private final Component targetName;
    private boolean enabled,announced;
    private Map<ResourceLocation,Double> lastGains=Map.of();
    private long lastSend,lastCheck;
    private double lastMagic;
    private boolean lastEnabled;
    private void indicator(){
        long now=now(owner);
        int duration=victim==null?(int)Math.min(Integer.MAX_VALUE,Math.max(0,expiry-now)):-1;
        if(!announced||lastEnabled!=enabled||now-lastCheck>=5){
            lastCheck=now;
            Map<ResourceLocation,Double> values=new LinkedHashMap<>();
            for(var row:rows){
                if(!(row.amount>0))continue;
                double value=enabled?row.effective():row.amount;
                if(!Double.isFinite(value)||value<=1e-12)continue;
                var id=ForgeRegistries.ATTRIBUTES.getKey(row.to.getAttribute());
                if(id!=null)values.put(id,value);
            }
            if(!announced||lastEnabled!=enabled||now-lastSend>=200||lastMagic!=magicGain||!values.equals(lastGains)){
                ForgePacketBridge.sendToPlayer(owner,new RelayNet.Stolen(targetName,enabled,duration,magicGain,values));
                lastGains=values;lastSend=now;lastEnabled=enabled;lastMagic=magicGain;
                announced=true;
            }
        }
        RelayStatus.mark(owner,ModEffects.TRIBUTE.get(),victim==null?duration:RelayDomain.remaining(owner));
    }

    private static final class Row {
        final AttributeInstance to;
        AttributeInstance from;
        double amount;
        Row(AttributeInstance to,AttributeInstance from,double amount){
            this.to=to;this.from=from;this.amount=amount;
        }
        void update(){
            if(from!=null){

                double raw=from.getBaseValue();
                for(var m:from.getModifiers(ADDITION))raw+=m.getAmount();
                raw*=factor(from);
                var a=from.getAttribute();
                double original=a.sanitizeValue(raw);
                double desired=a.sanitizeValue(original*(1-(STEAL.n()/100.)));
                boolean valid=Double.isFinite(raw)&&raw>0&&original>desired&&desired>=0;
                set(from,LOSS,valid?desired/raw-1:0,MULTIPLY_TOTAL);
                amount=valid?Math.max(0,original-from.getValue()):0;
            }
            double scale=factor(to);
            set(to,GAIN,amount>0&&scale>0?amount/scale:0,ADDITION);
        }

        double effective(){
            if(to.getModifier(GAIN)==null)return 0;
            double base=to.getBaseValue();
            for(var m:to.getModifiers(ADDITION))if(!GAIN.equals(m.getId()))base+=m.getAmount();
            double raw=base;
            for(var m:to.getModifiers(MULTIPLY_BASE))raw+=base*m.getAmount();
            for(var m:to.getModifiers(MULTIPLY_TOTAL))raw*=1+m.getAmount();
            return Math.max(0,to.getValue()-to.getAttribute().sanitizeValue(raw));
        }
        static double factor(AttributeInstance attr){
            double k=1;
            for(var m:attr.getModifiers(MULTIPLY_BASE))k+=m.getAmount();
            for(var m:attr.getModifiers(MULTIPLY_TOTAL))if(!LOSS.equals(m.getId()))k*=1+m.getAmount();
            return k;
        }
        static void set(AttributeInstance attr,UUID id,double v,AttributeModifier.Operation op){
            if(!Double.isFinite(v))v=0;
            var old=attr.getModifier(id);
            if(old!=null){
                if(Math.abs(old.getAmount()-v)<1.e-12&&v!=0)return;
                attr.removeModifier(id);
            }
            if(v!=0)attr.addTransientModifier(new AttributeModifier(id,"Relay tribute",v,op));
        }
    }
    RelayTribute(ServerPlayer p,LivingEntity target){
        owner=p;victim=target;originalMax=target.getMaxHealth();targetName=target.getName().copy();
        for(Attribute a:ForgeRegistries.ATTRIBUTES.getValues()){
            if(!p.getAttributes().hasAttribute(a)||!target.getAttributes().hasAttribute(a))continue;
            ResourceLocation key=ForgeRegistries.ATTRIBUTES.getKey(a);
            if(key==null||key.getNamespace().equals("forge")&&
                    (key.getPath().equals("entity_gravity")||key.getPath().equals("nametag_distance")))continue;
            rows.add(new Row(p.getAttribute(a),target.getAttribute(a),0));
        }

        update();
    }
    private RelayTribute(ServerPlayer p,CompoundTag tag){
        owner=p;originalMax=0;
        Component name=null;
        try{if(tag.contains("target"))name=Component.Serializer.fromJson(tag.getString("target"));}catch(RuntimeException ignored){}
        targetName=name==null?Component.translatable("relay.better_whips.unknown"):name;
        expiry=tag.getLong("until");
        magicGain=tag.getDouble("magic");
        CompoundTag stats=tag.getCompound("gains");
        for(String key:stats.getAllKeys()){
            ResourceLocation id=ResourceLocation.tryParse(key);
            Attribute a=id==null?null:ForgeRegistries.ATTRIBUTES.getValue(id);
            if(a!=null&&p.getAttributes().hasAttribute(a))rows.add(new Row(p.getAttribute(a),null,stats.getDouble(key)));
        }

        REWARDS.put(p,this);
        update();
    }
    private static void rescale(LivingEntity e,float oldMax){
        if(e==null||oldMax<=0||e.getHealth()<=0||e.getMaxHealth()==oldMax)return;
        e.setHealth(Math.max(.001f,e.getHealth()*(e.getMaxHealth()/oldMax)));
    }
    void update(){
        float own=owner.getMaxHealth(),other=victim==null?0:victim.getMaxHealth();
        boolean holding=RelayItem.held(owner)&&!owner.isSpectator();
        if(holding){
            if(!enabled){
                BENEFICIARIES.put(owner,this);
                if(victim!=null)DRAINED.add(victim);
            }
            for(var row:rows)row.update();
        }else if(enabled){
            BENEFICIARIES.remove(owner,this);
            DRAINED.remove(victim);
            for(var row:rows){
                row.to.removeModifier(GAIN);
                if(row.from!=null)row.from.removeModifier(LOSS);
            }
        }
        enabled=holding;
        rescale(owner,own);
        rescale(victim,other);
        if(victim!=null)magicGain=(STEAL.n()/100.)*vanillaMagic(victim);
        indicator();
    }
    private static long now(ServerPlayer p){return p.serverLevel().getServer().overworld().getGameTime();}
    void finish(boolean won){
        float max=victim.getMaxHealth();
        for(var row:rows){
            row.from.removeModifier(LOSS);
            row.from=null;
        }
        rescale(victim,max);
        DRAINED.remove(victim);
        victim=null;
        if(!won||KEEP.n()==0){release();return;}
        expiry=now(owner)+(long)Math.ceil(originalMax*KEEP.n()*20);
        CompoundTag tag=new CompoundTag(),stats=new CompoundTag();
        for(var row:rows)if(row.amount>0){
            var key=ForgeRegistries.ATTRIBUTES.getKey(row.to.getAttribute());
            if(key!=null)stats.putDouble(key.toString(),row.amount);
        }
        tag.putString("target",Component.Serializer.toJson(targetName));
        tag.put("gains",stats);
        tag.putLong("until",expiry);
        tag.putDouble("magic",magicGain);
        owner.getPersistentData().put(KEY,tag);
        REWARDS.put(owner,this);
        announced=false;update();
    }
    private void release(){
        if(announced&&!owner.isRemoved())
            ForgePacketBridge.sendToPlayer(owner,new RelayNet.Stolen(Component.empty(),false,0,0,Map.of()));
        RelayStatus.mark(owner,ModEffects.TRIBUTE.get(),0);
        float max=owner.getMaxHealth();
        for(var row:rows)row.to.removeModifier(GAIN);
        rescale(owner,max);
        BENEFICIARIES.remove(owner,this);
    }
    static void detach(ServerPlayer owner){
        var reward=REWARDS.remove(owner);
        if(reward!=null)reward.release();
    }
    static void reset(ServerPlayer owner){
        detach(owner);
        owner.getPersistentData().remove(KEY);
    }
    static void join(ServerPlayer p){
        if(REWARDS.containsKey(p))return;
        if(!p.getPersistentData().contains(KEY)){
            RelayStatus.mark(p,ModEffects.TRIBUTE.get(),0);
            RelayStatus.mark(p,ModEffects.BARRIER.get(),0);
            return;
        }
        var data=p.getPersistentData().getCompound(KEY);
        if(data.getLong("until")<=now(p)||!p.isAlive())reset(p);
        else new RelayTribute(p,data);
    }
    static void tick(){
        if(!REWARDS.isEmpty())for(var p:List.copyOf(REWARDS.keySet())){
            RelayTribute r=REWARDS.get(p);
            if(!p.isAlive()||now(p)>=r.expiry)reset(p);
            else if(p.isRemoved())detach(p);
            else r.update();
        }
    }
    static void stop(){for(var p:List.copyOf(REWARDS.keySet()))detach(p);}

    private static double vanillaMagic(LivingEntity e){
        var resistance=e.getEffect(MobEffects.DAMAGE_RESISTANCE);
        double incoming=resistance==null?1:Math.max(0,1-.20*(1+resistance.getAmplifier()));
        int epf=EnchantmentHelper.getDamageProtection(e.getArmorSlots(),e.damageSources().magic());
        return 1-incoming*CombatRules.getDamageAfterMagicAbsorb(1,epf)*(e instanceof Witch?.15:1);
    }
    public static float magic(LivingEntity e,DamageSource src,float before,float after){
        if(e.level().isClientSide||before<=0||src.is(DamageTypeTags.BYPASSES_EFFECTS)
                ||!(src.is(DamageTypes.MAGIC)||src.is(DamageTypes.INDIRECT_MAGIC)||src.is(DamageTypeTags.WITCH_RESISTANT_TO)))return after;
        var benefit=BENEFICIARIES.get(e);
        if(benefit!=null&&RelayItem.held(e))after=Math.max(0,after-(float)(before*benefit.magicGain));
        if(DRAINED.contains(e)&&before>after&&src.getEntity()!=e)after+=(float)((before-after)*(STEAL.n()/100.));
        return after;
    }
}
