package com.roblocraft.client.avatar;

import java.util.*;

/** Animation slots (idle, walk, run, ...) as weighted lists of animation asset ids, with Roblox's default R15 set as fallback. */
public final class AnimationSets {
    public record Entry(long id,float weight) {}
    /** Resolves animation asset ids to parsed clips; returns null while a clip is not available (yet). */
    public interface ClipSource {
        RigClip clip(long id);
        /** True once an asset can never be played (denied, missing, or an R6 animation), so slots should fall back to the defaults. */
        default boolean failed(long id){return false;}
    }
    /** The slots an equipped animation package may fill. */
    public static final List<String> SLOTS=List.of("idle","walk","run","jump","fall","climb","swim","swimidle","sit");
    /** Emotes that /e plays; value is whether the emote loops until the player moves. */
    public static final Map<String,Boolean> CHAT_EMOTES=Map.of("wave",false,"point",false,"dance",true,"dance2",true,"dance3",true,"laugh",false,"cheer",false);
    public static final Map<String,List<Entry>> DEFAULTS=defaults();
    /** The default table of Roblox's R15 Animate script (humanoidAnimateR15.lua). */
    private static Map<String,List<Entry>> defaults(){
        Map<String,List<Entry>> m=new LinkedHashMap<>();
        m.put("idle",List.of(new Entry(507766666L,1),new Entry(507766951L,1),new Entry(507766388L,9)));
        m.put("walk",List.of(new Entry(507777826L,10)));
        m.put("run",List.of(new Entry(507767714L,10)));
        m.put("swim",List.of(new Entry(507784897L,10)));
        m.put("swimidle",List.of(new Entry(507785072L,10)));
        m.put("jump",List.of(new Entry(507765000L,10)));
        m.put("fall",List.of(new Entry(507767968L,10)));
        m.put("climb",List.of(new Entry(507765644L,10)));
        m.put("sit",List.of(new Entry(2506281703L,10)));
        m.put("toolnone",List.of(new Entry(507768375L,10)));
        m.put("toolslash",List.of(new Entry(522635514L,10)));
        m.put("toollunge",List.of(new Entry(522638767L,10)));
        m.put("wave",List.of(new Entry(507770239L,10)));
        m.put("point",List.of(new Entry(507770453L,10)));
        m.put("dance",List.of(new Entry(507771019L,10),new Entry(507771955L,10),new Entry(507772104L,10)));
        m.put("dance2",List.of(new Entry(507776043L,10),new Entry(507776720L,10),new Entry(507776879L,10)));
        m.put("dance3",List.of(new Entry(507777268L,10),new Entry(507777451L,10),new Entry(507777623L,10)));
        m.put("laugh",List.of(new Entry(507770818L,10)));
        m.put("cheer",List.of(new Entry(507770677L,10)));
        return Collections.unmodifiableMap(m);
    }
    /** The equipped package's entries for a slot, or Roblox's default animation when the avatar does not own that slot. */
    public static List<Entry> resolve(Map<String,List<Entry>> owned,String slot){
        var own=owned==null?null:owned.get(slot);
        return own!=null&&!own.isEmpty()?own:DEFAULTS.getOrDefault(slot,List.of());
    }
    /** Like {@link #resolve} but skips animations that failed to load, falling back to the defaults when none of the owned ones work. */
    public static List<Entry> usable(Map<String,List<Entry>> owned,String slot,ClipSource clips){
        var own=owned==null?null:owned.get(slot);
        if(own!=null){var ok=own.stream().filter(e->!clips.failed(e.id())).toList();if(!ok.isEmpty())return ok;}
        return DEFAULTS.getOrDefault(slot,List.of()).stream().filter(e->!clips.failed(e.id())).toList();
    }
    /** Weighted pick as in Animate's rollAnimation. */
    public static Entry roll(List<Entry> entries,Random random){
        if(entries.isEmpty())return null;
        float total=0;for(var e:entries)total+=Math.max(0,e.weight());
        if(total<=0)return entries.getFirst();
        float roll=random.nextFloat()*total;
        for(var e:entries){roll-=Math.max(0,e.weight());if(roll<0)return e;}
        return entries.getLast();
    }
}
