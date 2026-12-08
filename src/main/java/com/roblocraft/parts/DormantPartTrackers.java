package com.roblocraft.parts;

import com.roblocraft.mixin.PartTrackedEntityAccess;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.world.entity.Entity;

public final class DormantPartTrackers {
    private static final int REFRESH=40,MINIMUM=800;
    private final ObjectArrayList<Object> active=new ObjectArrayList<>();
    private final ReferenceOpenHashSet<Object> gone=new ReferenceOpenHashSet<>();
    private boolean built;
    private int quiet;
    private long refreshAt;

    public void added(Object tracker){if(built&&tracker!=null)active.add(tracker);}
    public void removed(Object tracker,Entity entity,long tick){
        if(!built||tracker==null)return;
        if(entity instanceof PhysicsPartEntity part&&part.quietBy==this)release(part,tick);
        else gone.add(tracker);
    }
    void wake(PhysicsPartEntity part){
        Object tracker=part.quietTracker;
        release(part,part.level().getGameTime());
        active.add(tracker);
    }
    private void release(PhysicsPartEntity part,long tick){
        ((IdlePartTracker)((PartTrackedEntityAccess)part.quietTracker).roblocraft$serverEntity()).roblocraft$endIdle(tick);
        part.quietBy=null;part.quietTracker=null;quiet--;
    }
    public ObjectCollection<?> filter(ObjectCollection<?> source,long tick){
        if(source.size()<=MINIMUM){if(built)reset(source,tick);return source;}
        if(!gone.isEmpty()){active.removeIf(gone::contains);gone.clear();}
        if(!built||tick>=refreshAt||active.size()+quiet!=source.size())rebuild(source,tick);
        return active;
    }
    private void reset(ObjectCollection<?> source,long tick){
        for(Object candidate:source)if(((PartTrackedEntityAccess)candidate).roblocraft$entity() instanceof PhysicsPartEntity part&&part.quietBy==this)release(part,tick);
        active.clear();gone.clear();built=false;quiet=0;
    }
    private void rebuild(ObjectCollection<?> source,long tick){
        active.clear();gone.clear();quiet=0;
        for(Object candidate:source){
            var access=(PartTrackedEntityAccess)candidate;
            if(access.roblocraft$entity() instanceof PhysicsPartEntity part){
                if(part.quietBy==this&&part.quietTracker==candidate){quiet++;continue;}
                if(calm(part,access,tick)){part.quietBy=this;part.quietTracker=candidate;part.trackingSection=access.roblocraft$section();quiet++;continue;}
            }
            active.add(candidate);
        }
        built=true;refreshAt=tick+REFRESH;
    }
    private static boolean calm(PhysicsPartEntity part,PartTrackedEntityAccess access,long tick){
        if(part.isRemoved()||part.avatarPart()>=0||part.hurtMarked||part.getEntityData().isDirty()||part.isPassenger()||!part.getPassengers().isEmpty())return false;
        var section=access.roblocraft$section();var position=part.blockPosition();
        if(section==null||section.getX()!=(position.getX()>>4)||section.getY()!=(position.getY()>>4)||section.getZ()!=(position.getZ()>>4))return false;
        return ((IdlePartTracker)access.roblocraft$serverEntity()).roblocraft$beginIdle(tick);
    }
}
