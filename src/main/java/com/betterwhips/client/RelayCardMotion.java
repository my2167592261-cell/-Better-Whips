package com.betterwhips.client;

final class RelayCardMotion {
    private Object screen, target;
    private long start;
    private boolean seen;
    private boolean gains,from,switched;
    private double change=-1;
    private int page,pages=1;
    record Swap(boolean purple,double noise,int phase,boolean skipIntro){}
    Swap swap(double age,boolean shift,boolean motion){
        if(!motion||age==0){
            gains=from=shift;change=-1;switched=shift||!motion;
        }else if(gains!=shift){
            from=display(age);
            gains=shift;change=age;switched=true;page=0;pages=1;
        }
        double progress=change<0?1:Math.max(0,Math.min(1,(age-change)/.24));
        return new Swap(display(age),progress>=1?0:Math.sin(progress*Math.PI),
                (int)(progress*13),switched);
    }
    private boolean display(double age){return change>=0&&age-change<.105?from:gains;}
    boolean scroll(Object screen,double direction){
        if(this.screen!=screen||!gains||pages<=1||direction==0)return false;
        page=Math.floorMod(page+(direction<0?1:-1),pages);return true;
    }
    int page(){return page;}
    void pages(int count){pages=count;page=Math.floorMod(page,count);}

    double hover(Object screen,Object target,long now){
        if(this.screen!=screen||this.target!=target){
            this.screen=screen;
            this.target=target;
            start=now;page=0;pages=1;change=-1;switched=gains=from=false;
        }
        seen=true;
        return Math.max(0,now-start)*1e-9;
    }

    void endFrame(){
        if(!seen){screen=null;target=null;}
        seen=false;
    }

    private static double ease(double fraction){
        double t=Math.max(0,Math.min(1,fraction));
        return t*t*(3-2*t);
    }
    record Reveal(double header,int letters,double body){}
    static Reveal reveal(double age,int glyphs){
        double typing=Math.min(.5,Math.max(.19,glyphs*.014));
        int count=(int)Math.floor(glyphs*Math.min(1,Math.max(0,(age-.125)/typing)));
        return new Reveal(ease(age/.125),count,ease((age-.125-typing-.095)/.235));
    }
}
