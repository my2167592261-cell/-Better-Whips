package com.betterwhips.config;

import java.io.*;
import java.util.Properties;

public final class WhipConfigSnapshot {
    public final boolean allowEditing, enchantable, offhand, mixedUse, slow, witherBreakBlocks;
    private final double[] values;
    public WhipConfigSnapshot(boolean allowEditing, boolean enchantable, boolean offhand, boolean mixedUse, boolean slow, boolean witherBreakBlocks, double[] values) {
        var entries = WhipDamageConfig.allEntries();
        if (values.length != entries.size()) throw new IllegalArgumentException("Wrong attribute count");
        this.values = values.clone();
        for (int i=0;i<values.length;i++) if (!entries.get(i).valid(this.values[i])) throw new IllegalArgumentException(entries.get(i).translationKey());
        this.allowEditing=allowEditing; this.enchantable=enchantable; this.offhand=offhand; this.mixedUse=mixedUse; this.slow=slow; this.witherBreakBlocks=witherBreakBlocks;
    }
    public double value(int index) { return values[index]; }
    public double[] values() { return values.clone(); }
    public String encode() {
        StringBuilder out = new StringBuilder("# Better Whips gameplay configuration\nformat=1\nrelayBase13Migrated=true\n");
        out.append("allowInGameConfig=").append(allowEditing).append('\n');
        out.append("whipsEnchantable=").append(enchantable).append('\n');
        out.append("allowOffhandWhips=").append(offhand).append('\n');
        out.append("allowMixedUse=").append(mixedUse).append('\n');
        out.append("slowWhileUsingWhip=").append(slow).append('\n');
        out.append("witherWhipBreakBlocks=").append(witherBreakBlocks).append('\n');
        var entries=WhipDamageConfig.allEntries();
        for(int i=0;i<values.length;i++) out.append(entries.get(i).translationKey()).append('=').append(values[i]).append('\n');
        return out.toString();
    }
    private static String read(Properties p,String key,String fallback,boolean strict) {
        String v=p.getProperty(key); if(v==null && strict) throw new IllegalArgumentException("Missing "+key); return v==null?fallback:v;
    }
    private static boolean bool(Properties p,String key,boolean fallback,boolean strict) {
        String v=read(p,key,Boolean.toString(fallback),strict);
        if(!v.equals("true")&&!v.equals("false")) throw new IllegalArgumentException(key);
        return Boolean.parseBoolean(v);
    }
    public static WhipConfigSnapshot decode(String text,WhipConfigSnapshot fallback,boolean strict) throws IOException {
        if(text.length()>65536) throw new IllegalArgumentException("Config too large");
        Properties p=new Properties(); p.load(new StringReader(text));
        if(!"1".equals(p.getProperty("format"))) throw new IllegalArgumentException("Unknown format");
        var entries=WhipDamageConfig.allEntries(); double[] v=new double[entries.size()];
        for(int i=0;i<v.length;i++) v[i]=Double.parseDouble(read(p,entries.get(i).translationKey(),Double.toString(fallback.value(i)),strict&&!entries.get(i).translationKey().startsWith("config.better_whips.relay.")));
        if(!strict && !p.containsKey("relayBase13Migrated")){
            for(int i=0;i<v.length;i++)
                if(entries.get(i).translationKey().equals("config.better_whips.damage.crimson_relay")&&v[i]==12D)v[i]=13D;
        }
        return new WhipConfigSnapshot(bool(p,"allowInGameConfig",fallback.allowEditing,strict),bool(p,"whipsEnchantable",fallback.enchantable,strict),bool(p,"allowOffhandWhips",fallback.offhand,strict),bool(p,"allowMixedUse",fallback.mixedUse,strict),bool(p,"slowWhileUsingWhip",fallback.slow,strict),bool(p,"witherWhipBreakBlocks",fallback.witherBreakBlocks,false),v);
    }
}
