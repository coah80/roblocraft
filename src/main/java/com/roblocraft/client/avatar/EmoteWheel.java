package com.roblocraft.client.avatar;

import com.roblocraft.roblox.R15Data;
import java.util.*;

/** The eight wheel slots of Roblox's emotes menu (CoreScripts/Modules/EmotesMenu): the avatar's equipped emotes, each in the slot it holds in the avatar editor. */
public final class EmoteWheel {
    public static final int SLOTS=8;
    /** One wheel slot; {@code key} is what {@link AvatarClient#emote} plays ("asset:123"), null for an empty slot. */
    public record Slot(int index,String label,String key) {
        public boolean empty(){return key==null;}
        /** Catalog asset id of the emote, 0 when empty. Its thumbnail is the slot picture. */
        public long assetId(){return key==null||!key.startsWith("asset:")?0:Long.parseLong(key.substring(6));}
    }

    /** EmotesPage reducer createCurrentEmotes: slots 1 to 8 of the equipped list, everything else stays empty. The list is shown whatever the rig; the screen refuses to play on R6. */
    public static List<Slot> slots(List<R15Data.Emote> equipped){
        Slot[] slots=new Slot[SLOTS];
        if(equipped!=null)for(var emote:equipped)if(emote.slot()>=1&&emote.slot()<=SLOTS&&emote.assetId()>0)slots[emote.slot()-1]=new Slot(emote.slot()-1,emote.name(),"asset:"+emote.assetId());
        for(int i=0;i<SLOTS;i++)if(slots[i]==null)slots[i]=new Slot(i,"",null);
        return List.of(slots);
    }
}
