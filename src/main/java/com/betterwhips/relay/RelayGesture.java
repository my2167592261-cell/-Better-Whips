package com.betterwhips.relay;

public final class RelayGesture {
    private boolean attackDown,useDown,attackLock,useLock;
    private int attackQueued=-1,useQueued=-1;
    public void reset(){
        attackDown=useDown=attackLock=useLock=false;
        attackQueued=useQueued=-1;
    }
    public void update(boolean sneak,boolean attack,boolean use){
        if(!attack)attackLock=false;
        else if(!attackDown)attackQueued=sneak?RelayNet.Q:RelayNet.SWING;
        if(!use)useLock=false;
        else if(!useDown)useQueued=sneak?RelayNet.R:RelayNet.W;
        attackDown=attack;
        useDown=use;
    }
    public int attack(boolean sneak){
        if(attackLock)return -1;
        int result=attackQueued>=0?attackQueued:sneak?RelayNet.Q:RelayNet.SWING;
        attackQueued=-1;
        attackLock=result==RelayNet.Q;
        return result;
    }
    public int use(boolean sneak){
        if(useLock)return -1;
        int result=useQueued>=0?useQueued:sneak?RelayNet.R:RelayNet.W;
        useQueued=-1;
        useLock=true;
        return result;
    }
    public boolean repeatAttack(boolean sneak){return attackDown&&!attackLock&&!sneak;}
    public void endTick(){
        if(!attackDown){attackQueued=-1;attackLock=false;}
        if(!useDown){useQueued=-1;useLock=false;}
    }
}
