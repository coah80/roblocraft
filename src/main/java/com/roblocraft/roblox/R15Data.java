package com.roblocraft.roblox;

import com.google.gson.*;
import com.roblocraft.client.avatar.AnimationSets.Entry;
import com.roblocraft.client.avatar.R15Rig;
import java.util.*;

/** Everything the R15 build keeps besides meshes and textures: rig layout, animation package, equipped emotes, skipped pieces. */
public record R15Data(R15Rig.Layout layout,Map<String,List<Entry>> animations,List<Emote> emotes,List<String> skipped,long mood) {
    public R15Data(R15Rig.Layout layout,Map<String,List<Entry>> animations,List<Emote> emotes,List<String> skipped){this(layout,animations,emotes,skipped,0);}
    public record Emote(int slot,long assetId,String name) {}
    public JsonObject toJson() {
        var o=new JsonObject();o.add("layout",layout.toJson());
        var a=new JsonObject();animations.forEach((slot,list)->{var l=new JsonArray();for(var e:list){var x=new JsonObject();x.addProperty("id",e.id());x.addProperty("weight",e.weight());l.add(x);}a.add(slot,l);});o.add("animations",a);
        var em=new JsonArray();for(var e:emotes){var x=new JsonObject();x.addProperty("slot",e.slot());x.addProperty("assetId",e.assetId());x.addProperty("name",e.name());em.add(x);}o.add("emotes",em);
        var s=new JsonArray();skipped.forEach(s::add);o.add("skipped",s);o.addProperty("mood",mood);return o;
    }
    public static R15Data fromJson(JsonObject o) {
        Map<String,List<Entry>> animations=new LinkedHashMap<>();
        for(var e:o.getAsJsonObject("animations").entrySet()){List<Entry> list=new ArrayList<>();for(var x:e.getValue().getAsJsonArray()){var h=x.getAsJsonObject();list.add(new Entry(h.get("id").getAsLong(),h.get("weight").getAsFloat()));}animations.put(e.getKey(),List.copyOf(list));}
        List<Emote> emotes=new ArrayList<>();for(var x:o.getAsJsonArray("emotes")){var h=x.getAsJsonObject();emotes.add(new Emote(h.get("slot").getAsInt(),h.get("assetId").getAsLong(),h.get("name").getAsString()));}
        List<String> skipped=new ArrayList<>();for(var x:o.getAsJsonArray("skipped"))skipped.add(x.getAsString());
        return new R15Data(R15Rig.Layout.fromJson(o.getAsJsonObject("layout")),Collections.unmodifiableMap(animations),List.copyOf(emotes),List.copyOf(skipped),o.has("mood")?o.get("mood").getAsLong():0);
    }
}
