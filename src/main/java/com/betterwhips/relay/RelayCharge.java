package com.betterwhips.relay;

import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import static com.betterwhips.relay.RelayRules.limit;

final class RelayCharge {
    private static final String KEY="RelayCharge";
    private static final int GRACE=100, STEP=20;
    static void clear(ItemStack stack){
        if(stack!=null&&stack.getTagElement(KEY)!=null)stack.removeTagKey(KEY);
    }
    static float amount(ItemStack stack) {
        CompoundTag tag=stack.getTagElement(KEY);
        return tag==null?0:tag.getFloat("Value");
    }
    static float capacity(ItemStack stack) {
        CompoundTag tag=stack.getTagElement(KEY);
        return tag==null?0:tag.getFloat("Cap");
    }
    static float update(ItemStack stack,float hp,long now,float gain,boolean shielded) {
        float cap=limit(hp),floor=Math.min(cap,hp*.05f);
        CompoundTag tag=stack.getOrCreateTagElement(KEY);
        float old=tag.getFloat("Value");
        long due=tag.getLong("Next");
        float value=Float.isFinite(old)?Math.min(cap,Math.max(0,old)):0;
        if(due==0 && old<=tag.getFloat("Cap")*.1f)value=Math.min(value,floor);
        if(!shielded||value>0)value=Math.max(floor,value);
        if(value>floor && due>0 && now>=due){
            long steps=1+(now-due)/STEP;
            value=Math.max(floor,value-hp*.01f*steps);
            due+=steps*STEP;
        }
        if(gain>0 && !shielded && Float.isFinite(gain)){
            value=Math.min(cap,value+gain);
            due=now+GRACE+STEP;
        }
        if(value<=floor)due=0;
        if(tag.getLong("Next")!=due)tag.putLong("Next",due);
        if(old!=value)tag.putFloat("Value",value);
        if(tag.getFloat("Cap")!=cap)tag.putFloat("Cap",cap);
        return value;
    }
    static float consume(ItemStack stack,float hp,long now) {
        float value=update(stack,hp,now,0,false);
        CompoundTag tag=stack.getOrCreateTagElement(KEY);
        tag.putFloat("Value",0);
        tag.remove("Next");
        return value;
    }
}
