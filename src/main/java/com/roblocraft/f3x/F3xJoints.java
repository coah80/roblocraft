package com.roblocraft.f3x;

import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PhysicsParts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

public final class F3xJoints {
    private F3xJoints(){}
    private static Quaterniond rotation(PhysicsPartEntity part){return part.body==null?new Quaterniond(part.rotation()):new Quaterniond(part.body.orientation);}
    public static ListTag links(PhysicsPartEntity part){return part.building().getList("Welds",Tag.TAG_COMPOUND);}

    public static List<PhysicsPartEntity> related(ServerLevel level,List<PhysicsPartEntity> selected){
        Map<UUID,PhysicsPartEntity> union=new LinkedHashMap<>();
        for(var p:selected)union.put(p.getUUID(),p);
        var queue=new ArrayList<>(union.values());
        for(int cursor=0;cursor<queue.size();cursor++){
            PhysicsPartEntity p=queue.get(cursor);ListTag edges=links(p);
            for(int i=0;i<edges.size();i++){
                CompoundTag edge=edges.getCompound(i);if(!edge.hasUUID("Peer"))throw new IllegalArgumentException("Invalid weld endpoint");
                UUID peer=edge.getUUID("Peer");if(union.containsKey(peer))continue;
                if(!(level.getEntity(peer) instanceof PhysicsPartEntity other)||other.isRemoved())throw new IllegalArgumentException("Weld partner is unloaded or missing");
                union.put(peer,other);queue.add(other);
            }
            for(var other:PhysicsParts.manager(level).parts())if(!union.containsKey(other.getUUID())&&linked(other,p.getUUID())){union.put(other.getUUID(),other);queue.add(other);}
            if(union.size()>512)throw new IllegalArgumentException("Weld assembly exceeds transaction limit");
        }
        return new ArrayList<>(union.values());
    }

    public static boolean linked(PhysicsPartEntity part,UUID peer){
        ListTag edges=links(part);for(int i=0;i<edges.size();i++){CompoundTag edge=edges.getCompound(i);if(edge.hasUUID("Peer")&&edge.getUUID("Peer").equals(peer))return true;}return false;
    }

    public static void weld(List<PhysicsPartEntity> copies,PhysicsPartEntity focus){weld(copies,copies,focus);}

    public static void weld(List<PhysicsPartEntity> copies,List<PhysicsPartEntity> selected,PhysicsPartEntity focus){
        Map<UUID,PhysicsPartEntity> byId=index(copies);PhysicsPartEntity target=byId.get(focus.getUUID());
        if(target==null)throw new IllegalArgumentException("Focus copy is missing");
        for(var chosen:selected){var part=byId.get(chosen.getUUID());if(part==null)throw new IllegalArgumentException("Selected copy is missing");if(part!=target){connect(target,part);connect(part,target);}}
    }

    private static void connect(PhysicsPartEntity from,PhysicsPartEntity to){
        CompoundTag building=from.building().copy();ListTag edges=building.getList("Welds",Tag.TAG_COMPOUND).copy();
        for(int i=edges.size()-1;i>=0;i--){CompoundTag old=edges.getCompound(i);if(old.hasUUID("Peer")&&old.getUUID("Peer").equals(to.getUUID()))edges.remove(i);}
        Quaterniond q=rotation(from);Vector3d delta=new Vector3d(to.getX()-from.getX(),to.getY()-from.getY(),to.getZ()-from.getZ());
        q.transformInverse(delta).div(.36);Quaterniond relative=new Quaterniond(q).invert().mul(rotation(to)).normalize();
        CompoundTag edge=new CompoundTag();edge.putUUID("Peer",to.getUUID());edge.putDouble("X",delta.x);edge.putDouble("Y",delta.y);edge.putDouble("Z",delta.z);
        edge.putDouble("QX",relative.x);edge.putDouble("QY",relative.y);edge.putDouble("QZ",relative.z);edge.putDouble("QW",relative.w);
        edges.add(edge);building.put("Welds",edges);from.setBuilding(building);
    }

    public static void remove(List<PhysicsPartEntity> copies){remove(copies,copies);}

    public static void remove(List<PhysicsPartEntity> copies,List<PhysicsPartEntity> selected){
        Map<UUID,PhysicsPartEntity> byId=index(copies);Set<UUID> removed=new HashSet<>();for(var p:selected)removed.add(p.getUUID());
        for(UUID id:removed){var p=byId.get(id);if(p==null)throw new IllegalArgumentException("Selected copy is missing");ListTag edges=links(p);for(int i=0;i<edges.size();i++){CompoundTag e=edges.getCompound(i);if(e.hasUUID("Peer")&&!byId.containsKey(e.getUUID("Peer")))throw new IllegalArgumentException("Weld partner copy is missing");}}
        for(var p:copies){
            CompoundTag building=p.building().copy();ListTag edges=building.getList("Welds",Tag.TAG_COMPOUND).copy();
            for(int i=edges.size()-1;i>=0;i--){CompoundTag e=edges.getCompound(i);if(removed.contains(p.getUUID())||e.hasUUID("Peer")&&removed.contains(e.getUUID("Peer")))edges.remove(i);}
            if(edges.isEmpty())building.remove("Welds");else building.put("Welds",edges);p.setBuilding(building);
        }
    }

    public static void rebase(List<PhysicsPartEntity> copies){
        Map<UUID,PhysicsPartEntity> byId=index(copies);
        for(var p:copies){ListTag edges=links(p);for(int i=0;i<edges.size();i++){var edge=edges.getCompound(i);if(edge.hasUUID("Peer")){var peer=byId.get(edge.getUUID("Peer"));if(peer==null)throw new IllegalArgumentException("Weld partner copy is missing");connect(p,peer);}}}
    }

    public static void remapClones(List<PhysicsPartEntity> copies,Map<UUID,UUID> oldToNew){
        for(var p:copies){CompoundTag building=p.building().copy();ListTag edges=building.getList("Welds",Tag.TAG_COMPOUND).copy();
            for(int i=edges.size()-1;i>=0;i--){var edge=edges.getCompound(i);UUID replacement=edge.hasUUID("Peer")?oldToNew.get(edge.getUUID("Peer")):null;if(replacement==null)edges.remove(i);else edge.putUUID("Peer",replacement);}
            if(edges.isEmpty())building.remove("Welds");else building.put("Welds",edges);p.setBuilding(building);
        }
    }

    public static void disconnect(PhysicsPartEntity part,UUID peer){
        CompoundTag building=part.building().copy();ListTag edges=building.getList("Welds",Tag.TAG_COMPOUND).copy();
        for(int i=edges.size()-1;i>=0;i--){CompoundTag e=edges.getCompound(i);if(e.hasUUID("Peer")&&e.getUUID("Peer").equals(peer))edges.remove(i);}
        if(edges.isEmpty())building.remove("Welds");else building.put("Welds",edges);part.setBuilding(building);
    }

    private static Map<UUID,PhysicsPartEntity> index(List<PhysicsPartEntity> copies){Map<UUID,PhysicsPartEntity> result=new LinkedHashMap<>();for(var p:copies)if(result.put(p.getUUID(),p)!=null)throw new IllegalArgumentException("Duplicate weld copy");return result;}

    public static List<PhysicsPartEntity> touching(ServerLevel level,PhysicsPartEntity part){
        var result=new LinkedHashSet<PhysicsPartEntity>();CompoundTag surfaces=part.building().getCompound("Surfaces");
        for(int face=0;face<6;face++){String kind=surfaces.getString(Integer.toString(face));if(kind.equals("Weld")||kind.equals("Glue"))result.addAll(touching(level,part,face));}
        return new ArrayList<>(result);
    }

    public static List<PhysicsPartEntity> touching(ServerLevel level,PhysicsPartEntity part,int face){
        if(face<0||face>5)throw new IllegalArgumentException("Invalid weld face");
        var result=new ArrayList<PhysicsPartEntity>();List<F3xGeometry.Face> source=F3xGeometry.faces(part.buildingShape());
        for(var other:PhysicsParts.manager(level).parts())if(!other.getUUID().equals(part.getUUID())&&!other.isRemoved()&&other.avatarPart()<0&&!other.getTags().contains("roblocraft_drag")&&!other.getTags().contains("roblocraft_grab")&&part.getBoundingBox().inflate(.018).intersects(other.getBoundingBox())){
            boolean contact=false;
            for(var surface:source)if(surface.side()==face){
                Vector3d[] vertices=vertices(part,surface);Vector3d normal=normal(part,surface);
                for(var opposite:F3xGeometry.faces(other.buildingShape())){
                    Vector3d otherNormal=normal(other,opposite);if(normal.dot(otherNormal)>-.9999)continue;
                    if(faceTouches(vertices,normal,vertices(other,opposite))){contact=true;break;}
                }
                if(contact)break;
            }
            if(contact)result.add(other);
        }
        return result;
    }

    private static Vector3d normal(PhysicsPartEntity part,F3xGeometry.Face face){
        var size=part.size();return rotation(part).transform(new Vector3d(face.nx()/size.x,face.ny()/size.y,face.nz()/size.z)).normalize();
    }
    private static Vector3d[] vertices(PhysicsPartEntity part,F3xGeometry.Face face){
        Vector3d[] vertices=new Vector3d[face.points().length];var size=part.size();Quaterniond q=rotation(part);
        for(int i=0;i<vertices.length;i++){float[] p=face.points()[i];vertices[i]=q.transform(new Vector3d(p[0]*size.x,p[1]*size.y,p[2]*size.z)).add(part.getX(),part.getY(),part.getZ());}
        return vertices;
    }
    private static boolean faceTouches(Vector3d[] a,Vector3d normal,Vector3d[] b){
        for(int i=0;i<b.length;i++)if(Math.abs(new Vector3d(b[i]).sub(a[0]).dot(normal))>.018)return false;
        for(int side=0;side<2;side++){
            Vector3d[] polygon=side==0?a:b;
            for(int i=0;i<polygon.length;i++){
                Vector3d tangent=new Vector3d(polygon[(i+1)%polygon.length]).sub(polygon[i]).cross(normal);if(tangent.lengthSquared()<1e-20)continue;tangent.normalize();
                double amin=Double.POSITIVE_INFINITY,amax=Double.NEGATIVE_INFINITY,bmin=amin,bmax=amax;
                for(int j=0;j<a.length;j++){double value=tangent.dot(a[j]);amin=Math.min(amin,value);amax=Math.max(amax,value);}
                for(int j=0;j<b.length;j++){double value=tangent.dot(b[j]);bmin=Math.min(bmin,value);bmax=Math.max(bmax,value);}
                if(Math.min(amax,bmax)-Math.max(amin,bmin)<=1e-6)return false;
            }
        }
        return true;
    }

    /** The surface a face carries: the F3X Surfaces tag, else a Plastic brick's Studs on top and Inlets below, Smooth everywhere else. */
    public static String surface(PhysicsPartEntity part,int side){
        CompoundTag building=part.building();String kind=building.getCompound("Surfaces").getString(Integer.toString(side));
        if(!kind.isEmpty())return kind;
        return part.material==com.roblocraft.physics.Material.Plastic&&!building.contains("Mesh")&&!part.buildingShape().equals("FileMesh")&&!part.buildingShape().equals("Head")?(side==0?"Studs":side==1?"Inlets":"Smooth"):"Smooth";
    }

    /** Which pairs of touching surfaces make a joint: Studs and Inlets clutch, Weld and Universal weld, Glue sticks to anything. */
    public static boolean joins(String a,String b){
        boolean weld=a.equals("Weld")&&(b.equals("Weld")||b.equals("Universal"))||b.equals("Weld")&&a.equals("Universal")||a.equals("Universal")&&b.equals("Universal");
        return a.equals("Glue")||b.equals("Glue")||a.equals("Studs")&&b.equals("Inlets")||a.equals("Inlets")&&b.equals("Studs")||weld;
    }

    /** DragUtilities::joinToOutsiders candidates: parts whose touching face carries a surface that joins this part's face. */
    public static List<PhysicsPartEntity> joinable(ServerLevel level,PhysicsPartEntity part){
        var result=new ArrayList<PhysicsPartEntity>();List<F3xGeometry.Face> source=F3xGeometry.faces(part.buildingShape());
        for(var other:PhysicsParts.manager(level).parts()){
            if(other==part||other.isRemoved()||other.avatarPart()>=0||other.getTags().contains("roblocraft_drag")||!part.getBoundingBox().inflate(.018).intersects(other.getBoundingBox()))continue;
            boolean contact=false;
            for(var surface:source){
                String kind=surface(part,surface.side());Vector3d[] vertices=vertices(part,surface);Vector3d normal=normal(part,surface);
                for(var opposite:F3xGeometry.faces(other.buildingShape())){
                    if(normal.dot(normal(other,opposite))>-.9999||!joins(kind,surface(other,opposite.side())))continue;
                    if(faceTouches(vertices,normal,vertices(other,opposite))){contact=true;break;}
                }
                if(contact)break;
            }
            if(contact)result.add(other);
        }
        return result;
    }
}
