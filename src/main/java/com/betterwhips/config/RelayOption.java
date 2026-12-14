package com.betterwhips.config;

import java.util.Locale;
import net.minecraftforge.common.ForgeConfigSpec;

public enum RelayOption {
    MAGIC(40,0,1000,0),
    FORCE(1,0,10,0),
    HITS(3,1,50,1),
    CURRENT(5,0,100,1),
    EXTRA(30,0,1000,1),
    MOVE(10,0,300,1),
    DURATION(4,0.05,3600,1),
    SMASH(34,0,1000000,2),
    MULTI(2,0,100,2),
    ARCANE(70,0,1000,2),
    Q_TIME(4,0,3600,2),
    CAP(50,0,500,3),
    DEALT(10,0,1000,3),
    TAKEN(50,0,1000,3),
    LIFE(4,0.1,600,3),
    HEALING(50,0,100,3),
    DELAY(0.5,0,600,3),
    W_TIME(8,0,3600,3),
    RANGE(24,1,96,4),
    STEAL(10,0,99,4),
    KEEP(10,0,3600,4),
    R_TIME(120,0,86400,4);

    final double base,min,max;
    public final int tab;
    ForgeConfigSpec.DoubleValue entry;
    RelayOption(double base,double min,double max,int tab){
        this.base=base;this.min=min;this.max=max;this.tab=tab;
    }
    String path(){return name().toLowerCase(Locale.ROOT);}
    public String key(){return "config.better_whips.relay."+path();}
    public double n(){
        double x=WhipDamageConfig.relay(this);
        return this==HITS?Math.round(x):x;
    }
    public float fraction(){return (float)(n()/100.0);}
    public int ticks(){return (int)Math.round(n()*20);}
    public static int page(String key){
        for(var option:values())if(option.key().equals(key))return option.tab;
        return 0;
    }
}
