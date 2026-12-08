package com.betterwhips.client;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.network.WhipConfigNetwork;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

public final class WhipConfigClient {
    private static WhipConfigNetwork.State state;
    public static WhipConfigNetwork.State state(){return state;}
    public static void receive(WhipConfigNetwork.State next){state=next;WhipDamageConfig.setRemoteValues(next.values());}
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e){state=null;WhipDamageConfig.setRemoteValues(null);}
}
