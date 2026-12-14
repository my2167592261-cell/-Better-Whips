package com.betterwhips.relay;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.config.RelayOption;
import static com.betterwhips.config.RelayOption.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;

public final class RelayLore {
    private RelayLore(){}
    public static Component text(String key,Object... args){return Component.translatable("card.better_whips."+key,args);}
    private static String num(double n){return WhipDamageConfig.format(n);}
    private static String pct(RelayOption key){return num(key.n())+"%";}
    public static Component stats(){
        return summary(WhipDamageConfig.relayDamage(),WhipDamageConfig.relaySpeed(),FORCE.n());
    }
    public static Component summary(double hit,double speed,double kb){
        return line("stats",num(hit),num(speed),num(kb));
    }
    public static Component voice(ItemStack stack){
        String id=RelayVoice.last(stack);
        return Component.translatable("tooltip.better_whips.relay.voice."+(id==null?"empty":id));
    }
    public static Component key(int i){
        if(i==1)return text("key1");
        RelayOption opt=switch(i){case 0->DURATION;case 2->Q_TIME;case 3->W_TIME;default->R_TIME;};
        return text("key"+i,num(opt.ticks()/20.));
    }

    private static Component line(String key,String... numbers){
        String value=text(key,(Object[])numbers).getString();
        var out=Component.empty();
        int color=0xd7dce7;
        for(int start=0;start<value.length();){
            int token=value.indexOf('{',start);
            if(token<0)token=value.length();
            int end=value.indexOf('}',token);
            if(end<0)token=value.length();
            if(token>start){
                int rgb=color;
                out.append(Component.literal(value.substring(start,token)).withStyle(style->style.withColor(rgb)));
            }
            if(end<0)break;
            color=switch(value.substring(token+1,end)){
                case "hit","move" -> 0xffffff;
                case "melee" -> 0xffbf76;
                case "magic" -> 0xce9aff;
                case "heal" -> 0x63ec96;
                case "shield" -> 0x64e8f5;
                case "steal" -> 0xf1a7ff;
                default -> 0xd7dce7;
            };
            start=end+1;
        }
        return out;
    }
    public static Component body(int i){return body(i,null);}
    public static Component body(int i,RelayPower p){
        return switch(i){
            case 0 -> line("line0",num(HITS.n()),pct(MOVE),pct(CURRENT),pct(EXTRA));
            case 1 -> line("line1",num(p==null?WhipDamageConfig.relayDamage():p.normal()),pct(MAGIC));
            case 2 -> line("line2",num(p==null?SMASH.n():p.smash(2)),pct(ARCANE),
                    num(p==null?SMASH.n()*MULTI.n():p.smash(1)),num(MULTI.n()));
            case 3 -> line("line3",pct(DEALT),pct(TAKEN),pct(CAP),num(LIFE.ticks()/20.),num(RelayRules.recast()/20.),pct(HEALING));
            default -> line("line4",num(RANGE.n()),pct(STEAL),num(KEEP.n()));
        };
    }
    public static String meter(ItemStack stack){
        if(CAP.n()==0)return text("disabled").getString();
        if(RelayCharge.capacity(stack)<=0)return text("idle").getString();
        return String.format(Locale.ROOT,"%.2f / %.2f",RelayCharge.amount(stack),RelayCharge.capacity(stack));
    }
    public static float fraction(ItemStack stack){
        float cap=RelayCharge.capacity(stack);
        return cap>0?Math.min(1,Math.max(0,RelayCharge.amount(stack)/cap)):0;
    }
}
