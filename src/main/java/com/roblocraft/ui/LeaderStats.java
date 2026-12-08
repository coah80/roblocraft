package com.roblocraft.ui;

import java.util.*;

public final class LeaderStats {
    public record Score(int kos,int wos,int level) {}
    private final Map<UUID,Score> scores=new HashMap<>();
    public Score get(UUID id){return scores.getOrDefault(id,new Score(0,0,0));}
    public void killed(UUID id){if(id!=null){var s=get(id);scores.put(id,new Score(s.kos()+1,s.wos(),s.level()));}}
    public void died(UUID id){var s=get(id);scores.put(id,new Score(s.kos(),s.wos()+1,s.level()));}
    public void set(UUID id,int kos,int wos){scores.put(id,new Score(kos,wos,get(id).level()));}
    public void level(UUID id,int level){var s=get(id);scores.put(id,new Score(s.kos(),s.wos(),level));}
    public void clear(){scores.clear();}
}
