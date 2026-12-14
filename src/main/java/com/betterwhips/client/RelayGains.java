package com.betterwhips.client;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.relay.RelayLore;
import com.betterwhips.relay.RelayNet.Stolen;
import com.betterwhips.relay.RelayPower;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import static com.betterwhips.client.RelayCard.label;

final class RelayGains {
    private static final int WHITE=0xfff3f3ff,DIM=0xffaeb7cc,PURPLE=0xffdaa7ff,ORANGE=0xffffbf76;
    private static final int LIMIT=10;
    record Entry(String name,String source,String value,int color){}
    private final List<Entry> entries=new ArrayList<>();
    private final List<FormattedCharSequence> note;
    private final RelayPower power;
    private final boolean held,active;
    private final String target,state;
    private final double taken;
    private final int page,first,end,calc,foot;
    final int pages,height;
    private static String t(String key,Object... values){return RelayLore.text(key,values).getString();}
    private static String n(double d){
        if(Math.abs(d)<1e-7)return "0";
        if(Math.abs(d)<.001)return String.format(Locale.ROOT,"%.3g",d);
        return WhipDamageConfig.format(d);
    }
    private static String delta(double d){return (d>0.0000001?"+":"")+n(d);}
    private static String time(int ticks){
        int secs=(int)Math.ceil(ticks/20.);
        return String.format(Locale.ROOT,"%d:%02d",secs/60,secs%60);
    }
    private static int tint(String key){
        if(key.contains("movement_speed")||key.contains("attack_speed"))return 0xffffffff;
        if(key.contains("magic")||key.contains("spell"))return PURPLE;
        if(key.contains("health")||key.contains("heal"))return 0xff63ec96;
        if(key.contains("attack_damage"))return ORANGE;
        if(key.contains("armor")||key.contains("resistance"))return 0xff64e8f5;
        return WHITE;
    }
    private void add(ResourceLocation id,double value){
        var attr=ForgeRegistries.ATTRIBUTES.getValue(id);
        String key=attr==null?id.toString():attr.getDescriptionId();
        String name=Component.translatable(key).getString();
        if(name.equals(key))name=id.getPath().replace('_',' ');
        String src=id.getNamespace().equals("minecraft")?t("native"):id.getNamespace();
        entries.add(new Entry(name,src,delta(value),tint(id.getPath())));
    }
    RelayGains(Font font,RelayPower power,boolean held,Stolen gains,int remaining,int requested){
        this.power=power;this.held=held;
        active=gains!=null&&gains.active();
        if(gains!=null){
            target=t("target",gains.target().getString());
            state=(active?"":t("paused")+"  ")+(remaining==-1?t("live"):t("retained",time(remaining)));
            gains.gains().forEach(this::add);
            if(gains.magic()>0)entries.add(new Entry(t("magicRes"),t("native"),delta(gains.magic()*100)+"%",PURPLE));
            entries.sort(Comparator.comparing((Entry e)->!e.source.equals(t("native"))).thenComparing(Entry::source).thenComparing(Entry::name));
        }else{target=t("none");state="";}
        taken=active&&held?gains.gains().getOrDefault(new ResourceLocation("minecraft","generic.attack_damage"),0.):0;
        pages=Math.max(1,(entries.size()+LIMIT-1)/LIMIT);
        page=Math.floorMod(requested,pages);
        first=page*LIMIT;end=Math.min(entries.size(),first+LIMIT);
        calc=106+14*Math.max(3,Math.min(LIMIT,entries.size()));
        note=font.split(RelayLore.text("hint"),252);
        foot=calc+93+note.size()*10+(conditional()?15:0);
        height=foot+36;
    }
    private boolean conditional(){return power.undead()!=0||power.arthropod()!=0||power.sweep()!=0;}
    private static void right(GuiGraphics g,Font f,String s,int x,int y,int color,int w){
        label(g,f,s,x-Math.min(w,f.width(s)),y,color,w,1);
    }
    private void tile(GuiGraphics g,Font f,int x,String name,String value,int tint){
        int y=calc+16;
        g.fill(x,y,x+60,y+30,0xff21192f);
        g.fill(x,y,x+1,y+30,tint);
        label(g,f,t(name),x+5,y+4,DIM,51,1);
        label(g,f,value,x+5,y+16,tint,51,1.12f);
    }
    void draw(GuiGraphics g,Font f){
        label(g,f,t("panel"),16,56,PURPLE,120,1.13f);
        right(g,f,state,268,57,active?0xff87f6d5:DIM,125);
        label(g,f,target,16,71,WHITE,entries.isEmpty()?252:182,1);
        if(!entries.isEmpty())right(g,f,(page+1)+" / "+pages,268,71,DIM,64);
        g.fill(14,84,270,85,0xff764785);
        label(g,f,t("attr"),17,88,DIM,116,1);
        label(g,f,t("type"),137,88,DIM,62,1);
        right(g,f,t(active?"delta":"pending"),267,88,DIM,64);
        if(entries.isEmpty()){
            label(g,f,t("empty"),18,113,DIM,244,1);
        }
        for(int i=first;i<end;i++){
            var e=entries.get(i);
            int y=100+(i-first)*14;
            if((i&1)==0)g.fill(14,y,270,y+14,0xff191629);
            g.fill(14,y+2,16,y+12,e.color);
            label(g,f,e.name,20,y+2,e.color,112,1);
            label(g,f,e.source,137,y+2,DIM,62,1);
            right(g,f,e.value,266,y+2,active?e.color:DIM,62);
        }
        g.fill(14,calc-4,270,calc-3,0xff764785);
        label(g,f,t("calc"),16,calc+1,ORANGE,102,1);
        right(g,f,t(held?"on":"off"),268,calc+1,held?WHITE:DIM,148);
        tile(g,f,16,"base",n(power.base()),ORANGE);
        tile(g,f,80,"loot",delta(taken),PURPLE);
        tile(g,f,144,"other",delta(power.attack()-power.base()-taken),WHITE);
        tile(g,f,208,"ench",delta(power.enchant()),0xff97e3ff);
        String[] names={"normal","multi","single"};
        float[] values={power.normal(),power.smash(2),power.smash(1)};
        for(int i=0;i<3;i++){
            int x=16+i*86;
            label(g,f,t(names[i]),x,calc+52,WHITE,80,1);
            label(g,f,n(values[i]),x,calc+64,ORANGE,80,1.32f);
        }
        int y=calc+81;
        if(conditional()){
            String line="";
            if(power.undead()!=0)line+=t("undead")+" "+delta(power.undead())+"    ";
            if(power.arthropod()!=0)line+=t("arthropod")+" "+delta(power.arthropod())+"    ";
            if(power.sweep()!=0)line+=t("sweep")+" "+delta(power.sweep());
            label(g,f,line,16,y,ORANGE,252,1);y+=15;
        }
        for(var line:note){g.drawString(f,line,16,y,DIM,false);y+=10;}
        g.fill(14,foot-4,270,foot-3,0xff693c86);
        label(g,f,t("back"),16,foot+3,PURPLE,127,1);
        right(g,f,pages>1?t("pages",page+1,pages):t("ctrl"),268,foot+3,DIM,120);
    }
}
