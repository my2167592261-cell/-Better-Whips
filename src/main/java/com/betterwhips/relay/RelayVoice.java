package com.betterwhips.relay;

import net.minecraft.world.item.ItemStack;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

final class RelayVoice {
    private static final String TAG="RelayLastVoice";
    private static final Map<String,Integer> COUNTS=Map.ofEntries(
        Map.entry("attackchampion",12),
        Map.entry("attackminion",14),
        Map.entry("basicattack",3),
        Map.entry("death",2),
        Map.entry("kill",10),
        Map.entry("move",28),
        Map.entry("movefirst",3),
        Map.entry("movelong",10),
        Map.entry("q",4),
        Map.entry("r",4),
        Map.entry("respawn",3),
        Map.entry("w",7));
    private static final Set<String> SPOKEN=Set.of(
        "vo_attackchampion_0","vo_attackchampion_1","vo_attackchampion_2","vo_attackchampion_3","vo_attackchampion_4",
        "vo_attackchampion_5","vo_attackchampion_6","vo_attackchampion_7","vo_attackchampion_8","vo_attackchampion_9",
        "vo_attackchampion_10","vo_attackchampion_11","vo_attackminion_0","vo_attackminion_1","vo_attackminion_2",
        "vo_attackminion_3","vo_attackminion_4","vo_attackminion_5","vo_attackminion_6","vo_attackminion_7",
        "vo_attackminion_8","vo_attackminion_9","vo_attackminion_10","vo_attackminion_11","vo_attackminion_12",
        "vo_attackminion_13","vo_death_0","vo_kill_0","vo_kill_1","vo_kill_2",
        "vo_kill_3","vo_kill_4","vo_kill_5","vo_kill_6","vo_kill_7",
        "vo_kill_8","vo_kill_9","vo_move_0","vo_move_1","vo_move_2",
        "vo_move_3","vo_move_4","vo_move_5","vo_move_6","vo_move_7",
        "vo_move_8","vo_move_9","vo_move_10","vo_move_11","vo_move_12",
        "vo_move_13","vo_move_14","vo_move_15","vo_move_16","vo_move_17",
        "vo_move_18","vo_move_19","vo_move_20","vo_move_21","vo_move_22",
        "vo_move_23","vo_move_24","vo_move_25","vo_move_26","vo_move_27",
        "vo_movefirst_0","vo_movefirst_1","vo_movefirst_2","vo_movelong_0","vo_movelong_1",
        "vo_movelong_2","vo_movelong_3","vo_movelong_4","vo_movelong_5","vo_movelong_6",
        "vo_movelong_7","vo_movelong_8","vo_movelong_9","vo_r_0","vo_r_1",
        "vo_r_3","vo_respawn_0","vo_respawn_1","vo_respawn_2","vo_w_1",
        "vo_w_2","vo_w_3","vo_w_6");
    static void register(Consumer<String> register){
        COUNTS.forEach((group,count)->{
            for(int i=0;i<count;i++)register.accept("vo_"+group+"_"+i);
        });
    }
    static String select(String group,ItemStack stack){
        Integer count=COUNTS.get(group);
        if(count==null)throw new IllegalArgumentException("Unknown voice group: "+group);
        String clip="vo_"+group+"_"+ThreadLocalRandom.current().nextInt(count);
        if(stack!=null&&stack.getItem() instanceof RelayItem&&SPOKEN.contains(clip))
            stack.getOrCreateTag().putString(TAG,clip);
        return clip;
    }
    static String last(ItemStack stack){
        var tag=stack.getTag();
        String clip=tag==null?"":tag.getString(TAG);
        return SPOKEN.contains(clip)?clip:null;
    }
}
