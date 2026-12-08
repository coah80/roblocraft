package com.roblocraft.gear;

import com.roblocraft.f3x.F3xJoints;
import com.roblocraft.gear.GearGeometry.Box;
import com.roblocraft.gear.GearGeometry.Face;
import com.roblocraft.parts.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** One Grab / Clone / Move drag: LuaDragger.cpp (break-free, whole model) over RunDragger.cpp (snap search, flush, stud grid, R/T), MegaDragger.cpp (unjoin, join). */
public final class GearDragger {
    private static final double STUD=GearMath.STUD,TOL=GearGeometry.TOL,BREAK_FREE=1.5*STUD,CAMERA_CLOSE=6*STUD,REACH=60*STUD;
    private static final Object TERRAIN=new Object();
    private static final class Snap {
        final PhysicsPartEntity part;BlockPos pos;int face;final Vector3d hit=new Vector3d();
        Snap(PhysicsPartEntity part,BlockPos pos,int face,Vector3d hit){this.part=part;this.pos=pos;this.face=face;this.hit.set(hit);}
        Object key(){return part==null?TERRAIN:part;}
    }
    private record Hit(PhysicsPartEntity part,BlockPos pos,int face,Vector3d point,double t){}
    public final ServerPlayer player;public final GearKind kind;public final List<PhysicsPartEntity> parts;public final PhysicsPartEntity mouse;
    private final ServerLevel level;private final boolean[] anchored;private final Vector3d point=new Vector3d(),half=new Vector3d(),pos=new Vector3d();
    private final Quaterniond original=new Quaterniond(),rot=new Quaterniond();
    private final BlockPos block;private final BlockState state;
    public boolean started,snapped;private Snap snap;private double hitPointHeight;
    /** @param grab the world point under the cursor on the mouse part; {@code block}/{@code state} the voxel a Grab converted, so a click that never drags can put it back. */
    public GearDragger(ServerPlayer player,GearKind kind,List<PhysicsPartEntity> parts,PhysicsPartEntity mouse,Vec3 grab,BlockPos block,BlockState state){
        this.player=player;this.level=player.serverLevel();this.kind=kind;this.parts=List.copyOf(parts);this.mouse=mouse;this.block=block;this.state=state;
        anchored=new boolean[parts.size()];
        for(int i=0;i<anchored.length;i++){var p=this.parts.get(i);anchored[i]=p.anchored;p.anchored=true;p.body.anchored=true;p.addTag("roblocraft_drag");p.stopMotion();p.syncBody();}
        pos.set(mouse.body.position);rot.set(mouse.body.orientation);half.set(mouse.body.halfExtents);
        point.set(grab.x-pos.x,grab.y-pos.y,grab.z-pos.z);rot.transformInverse(point);
    }
    /** The Model a part belongs to: a dead character's limbs move together (GrabTool.cpp getTopSelectable3d). */
    public static List<PhysicsPartEntity> model(PhysicsPartEntity part){
        if(part.avatarPart()<0||part.avatarOwner()==null)return List.of(part);
        var model=new ArrayList<PhysicsPartEntity>();
        for(var other:PhysicsParts.manager((ServerLevel)part.level()).parts())
            if(!other.isRemoved()&&other.avatarPart()>=0&&part.avatarOwner().equals(other.avatarOwner())&&other.born==part.born)model.add(other);
        return model.isEmpty()?List.of(part):model;
    }
    private static Vector3d vec(Vec3 v){return new Vector3d(v.x,v.y,v.z);}
    private static Vec3 vec(Vector3d v){return new Vec3(v.x,v.y,v.z);}
    private static Vector3d grid(Vector3d v,double step){return new Vector3d(Math.floor(v.x/step+.5)*step,Math.floor(v.y/step+.5)*step,Math.floor(v.z/step+.5)*step);}

    /** One mouse move. {@code rotation}: 0 none, 1 R (90 degrees about the snap face normal), 2 T (about its x axis). Returns false when the part did not move. */
    public boolean drag(Vec3 origin,Vec3 direction,int rotation){
        Vector3d o=vec(origin),d=vec(direction).normalize();
        if(!started){if(!breakFree(o,d))return false;start();}
        if(parts.size()>1){if(rotation!=0)rotate(rotation);return dragGroup(o,d);}
        boolean moved=snapSingle(o,d);
        if(rotation!=0&&snap!=null){rotate(rotation);moved=snapSingle(o,d);}
        return moved;
    }
    /** LuaDragger::tryStartDragging: the cursor has to leave the grab point by 1.5 studs at its depth, and have something to land on. */
    private boolean breakFree(Vector3d o,Vector3d d){
        if(kind!=GearKind.GRAB)return pick(o,d,parts)!=null;
        Vector3d toPart=new Vector3d(pos).add(rot.transform(new Vector3d(point))).sub(o);
        double movement=new Vector3d(toPart).fma(-toPart.length(),d).length();
        return movement>BREAK_FREE&&pick(o,d,parts)!=null;
    }
    /** MegaDragger::startDragging / RunDragger::init: unjoin from outsiders, remember the rotation to snap from, stand a lying part upright. */
    private void start(){
        started=true;original.set(rot);
        for(var p:parts)PhysicsParts.breakJoints(p);
        if(parts.size()==1&&mouse.buildingShape().equals("Normal")){
            int up=GearGeometry.mostAligned(rot,new Vector3d(0,1,0));
            if(up!=1){rot.identity();commit();}
        }
    }
    private void commit(){
        mouse.body.position.set(pos);mouse.body.orientation.set(rot);mouse.body.refresh();mouse.body.linearVelocity.zero();mouse.body.angularVelocity.zero();mouse.syncBody();mouse.pushPose();
    }

    // --- picking -----------------------------------------------------------------------------------------------------------------
    private double loaded(Vector3d o,Vector3d d,double length){
        double last=0;
        for(double t=0;t<=length;t+=.5){if(!level.hasChunkAt(BlockPos.containing(o.x+d.x*t,o.y+d.y*t,o.z+d.z*t)))return last;last=t;}
        return length;
    }
    private Hit pickTerrain(Vector3d o,Vector3d d){
        double length=loaded(o,d,REACH+o.distance(vec(player.getEyePosition())));if(length<=0)return null;
        var clip=level.clip(new ClipContext(vec(o),vec(new Vector3d(d).mul(length).add(o)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        if(clip.getType()!=HitResult.Type.BLOCK)return null;
        Vector3d point=vec(clip.getLocation());return new Hit(null,clip.getBlockPos(),GearGeometry.faceOf(clip.getDirection()),point,point.distance(o));
    }
    /** MouseCommand::getMousePart: the nearest terrain voxel or part under the ray that is not being dragged, within reach of the player. */
    private Hit pick(Vector3d o,Vector3d d,Collection<PhysicsPartEntity> ignore){
        Hit best=pickTerrain(o,d);double length=loaded(o,d,REACH+o.distance(vec(player.getEyePosition())));
        for(var p:PhysicsParts.manager(level).parts()){
            if(p.body==null||p.isRemoved()||ignore.contains(p))continue;
            Box box=Box.of(p);double t=GearGeometry.ray(o,d,box);
            if(t<0||t>length||best!=null&&t>=best.t())continue;
            Vector3d point=new Vector3d(d).mul(t).add(o);best=new Hit(p,null,GearGeometry.closestFace(box,point),point,t);
        }
        return best==null||best.point().distance(vec(player.getEyePosition()))>REACH+1?null:best;
    }
    private static Snap snapOf(Hit h){return new Snap(h.part(),h.pos(),h.face(),h.point());}

    // --- RunDragger::snap --------------------------------------------------------------------------------------------------------
    private Face frame(Snap s){
        if(s.part==null)return GearGeometry.terrain(s.pos,GearGeometry.direction(s.face));
        return GearGeometry.face(s.part.body.position,s.part.body.orientation,s.part.body.halfExtents,s.face);
    }
    private boolean over(Object key,Box box,double tolerance){
        if(key==TERRAIN)return GearGeometry.blocks(level,box,box.bounds(Math.max(0,-tolerance)+.002),-tolerance);
        return key instanceof PhysicsPartEntity part&&part.body!=null&&!part.isRemoved()&&part.canCollide()&&GearGeometry.overlap(box,Box.of(part),-tolerance);
    }
    private boolean adjacent(Object key){Box b=Box.of(pos,rot,half);return !over(key,b,TOL)&&over(key,b,-TOL);}
    private boolean collides(){return GearGeometry.collides(level,Box.of(pos,rot,half),parts,TOL,true,true,true);}
    private Snap rayHitsPart(Collection<Object> tried,boolean forceAdjacent,Vector3d o,Vector3d d){
        Hit h=pick(o,d,parts);
        if(h==null)return null;
        Object key=h.part()==null?TERRAIN:h.part();
        return tried.contains(key)||forceAdjacent&&!adjacent(key)?null:snapOf(h);
    }
    /** Jumping to a part by collision: among the faces turned towards the camera, the one the ray crosses last. */
    private Snap createSnapSurface(Object key,Collection<Integer> ignore,Vector3d o,Vector3d d){
        if(key==TERRAIN){Hit h=pickTerrain(o,d);return h==null?null:snapOf(h);}
        PhysicsPartEntity part=(PhysicsPartEntity)key;Snap best=null;double distance=0;
        for(int i=0;i<6;i++){
            if(ignore!=null&&ignore.contains(i))continue;
            Face f=GearGeometry.face(part.body.position,part.body.orientation,part.body.halfExtents,i);
            double front=new Vector3d(o).sub(f.c()).dot(f.z()),slope=d.dot(f.z());
            if(front<=0||slope>=-1e-9)continue;
            double t=-front/slope;
            if(t>distance){distance=t;best=new Snap(part,null,i,new Vector3d(d).mul(t).add(o));}
        }
        return best;
    }
    private Snap bestProximate(Collection<Object> tried,boolean colliding,Vector3d o,Vector3d d){
        Box b=Box.of(pos,rot,half);List<Object> keys=new ArrayList<>();
        var near=new ArrayList<PhysicsPartEntity>();
        for(var p:PhysicsParts.manager(level).parts())if(p.body!=null&&!p.isRemoved()&&!parts.contains(p)&&p.getBoundingBox().intersects(b.bounds(TOL+.002)))near.add(p);
        near.sort(Comparator.comparingInt(PhysicsPartEntity::getId));keys.addAll(near);keys.add(TERRAIN);
        Snap answer=null;
        for(Object key:keys){
            if(tried.contains(key)||!(colliding?over(key,b,TOL):adjacent(key)))continue;
            Snap test=createSnapSurface(key,null,o,d);if(test!=null)answer=test;
        }
        return answer;
    }
    private Snap findSnap(Collection<Object> tried,Vector3d o,Vector3d d){
        Snap s=rayHitsPart(tried,true,o,d);if(s!=null)return s;
        s=bestProximate(tried,false,o,d);if(s!=null)return s;
        s=bestProximate(tried,true,o,d);if(s!=null)return s;
        return rayHitsPart(tried,false,o,d);
    }
    private void updateHit(Vector3d o,Vector3d d){
        if(snap.part==null){Hit h=pickTerrain(o,d);if(h!=null){snap=snapOf(h);}return;}
        if(snap.part.isRemoved()||snap.part.body==null){snap=null;return;}
        Face f=frame(snap);double slope=d.dot(f.z());
        if(Math.abs(slope)>1e-9){double t=new Vector3d(f.c()).sub(o).dot(f.z())/slope;if(t>0)snap.hit.set(new Vector3d(d).mul(t).add(o));}
    }
    /** RunDragger::moveDragPart + snapDragPart: turn the nearest face flush onto the snap face, keep the grabbed point under the cursor, then round the face corner onto the stud grid. */
    private void moveDragPart(Vector3d d){
        Face sf=frame(snap);Vector3d n=sf.z(),away=new Vector3d(n).negate();
        int df=GearGeometry.mostAligned(original,away);
        Quaterniond r=new Quaterniond().rotationTo(original.transform(new Vector3d(GearGeometry.NORMAL[df])),away).mul(original);
        Vector3d yd=r.transform(new Vector3d(GearGeometry.frame(GearGeometry.NORMAL[df])[1])),axis=new Vector3d(yd).cross(sf.y());
        if(axis.length()>1e-3){
            double angle=Math.acos(Math.max(-1,Math.min(1,yd.dot(sf.y()))));
            if(angle>Math.PI/4&&angle<3*Math.PI/4)angle-=Math.PI/2;else if(angle>=3*Math.PI/4)angle-=Math.PI;
            if(Math.abs(angle)>=1e-3)r=new Quaterniond().rotationAxis(angle,axis.normalize().x,axis.y,axis.z).mul(r);
        }
        Vector3d grab=r.transform(new Vector3d(point)),normal=r.transform(new Vector3d(GearGeometry.NORMAL[df]));
        double face=Math.abs(GearGeometry.NORMAL[df].x)*half.x+Math.abs(GearGeometry.NORMAL[df].y)*half.y+Math.abs(GearGeometry.NORMAL[df].z)*half.z,slope=normal.dot(d),along=Math.abs(slope)>1e-9?(face-normal.dot(grab))/slope:0;
        Vector3d offset=new Vector3d(grab).fma(along,d);
        if(Math.abs(slope)<=1e-9)offset.set(grab).fma(face-normal.dot(grab),normal);
        Vector3d local=r.transformInverse(new Vector3d(offset));
        local.set(Math.max(-100*half.x,Math.min(100*half.x,local.x)),Math.max(-100*half.y,Math.min(100*half.y,local.y)),Math.max(-100*half.z,Math.min(100*half.z,local.z)));
        r.transform(local);
        Vector3d centre=new Vector3d(snap.hit).sub(local);
        Face mine=GearGeometry.face(centre,r,half,df);
        Vector3d rel=new Vector3d(mine.o()).sub(sf.o());
        double u=rel.dot(sf.x())/STUD,v=rel.dot(sf.y())/STUD,w=rel.dot(n)/STUD;
        centre.fma((Math.floor(u+.5)-u)*STUD,sf.x()).fma((Math.floor(v+.5)-v)*STUD,sf.y()).fma((Math.floor(w+.5)-w)*STUD,n);
        pos.set(centre);rot.set(r);dragFace=df;
    }
    private int dragFace;
    private boolean fallOffEdge(){
        if(snap.part==null)return false;
        return !GearGeometry.facesOverlap(frame(snap),GearGeometry.face(pos,rot,half,dragFace));
    }
    private boolean fallOffPart(Vector3d o,Vector3d d){
        if(snap.part==null)return false;
        List<Integer> tried=new ArrayList<>();
        while(snap!=null&&fallOffEdge()){
            tried.add(snap.face);snap=createSnapSurface(snap.part,tried,o,d);
            if(snap!=null)moveDragPart(d);
        }
        return snap==null;
    }
    private boolean rayHitsCloserPart(Vector3d o,Vector3d d){
        Snap other=rayHitsPart(List.of(),false,o,d);
        return other!=null&&other.key()!=snap.key()&&other.hit.distance(o)<snap.hit.distance(o);
    }
    private boolean snapSingle(Vector3d o,Vector3d d){
        Vector3d lastPos=new Vector3d(pos);Quaterniond lastRot=new Quaterniond(rot);
        List<Object> tried=new ArrayList<>();
        if(snap!=null&&snap.part!=null&&(snap.part.isRemoved()||snap.part.body==null))snap=null;
        if(snap!=null)updateHit(o,d);else snap=findSnap(tried,o,d);
        for(int guard=0;snap!=null&&!tried.contains(snap.key())&&guard<24;guard++){
            tried.add(snap.key());moveDragPart(d);
            boolean failed=fallOffPart(o,d)||collides()||rayHitsCloserPart(o,d)||new Vector3d(pos).add(rot.transform(new Vector3d(point))).distance(o)<CAMERA_CLOSE;
            if(failed){snap=findSnap(tried,o,d);continue;}
            if(!GearRules.allowed(player,BlockPos.containing(vec(pos)))){pos.set(lastPos);rot.set(lastRot);snap=null;snapped=false;return false;}
            commit();snapped=true;return true;
        }
        pos.set(lastPos);rot.set(lastRot);snap=null;snapped=false;return false;
    }
    /** RunDragger::rotatePartAboutSnapFaceAxis: R turns about the snap face's z (its normal), T about its x; the new angle becomes the one every snap starts from. */
    private void rotate(int which){
        if(parts.size()==1){
            if(snap==null)return;
            Face f=frame(snap);Vector3d axis=which==1?f.z():f.x();
            rot.premul(new Quaterniond().rotationAxis(Math.PI/2,axis.x,axis.y,axis.z));original.set(rot);commit();
            return;
        }
        Vector3d centre=new Vector3d();for(var p:parts)centre.add(p.body.position);centre.div(parts.size());
        Quaterniond q=new Quaterniond().rotationAxis(Math.PI/2,which==1?0:0,which==1?1:0,which==1?0:1);
        for(var p:parts){
            p.body.position.set(q.transform(new Vector3d(p.body.position).sub(centre)).add(centre));p.body.orientation.premul(q);p.body.refresh();p.syncBody();p.pushPose();
        }
        pos.set(mouse.body.position);rot.set(mouse.body.orientation);
    }

    // --- LuaDragger::doDrag for a Model -----------------------------------------------------------------------------------------
    private boolean dragGroup(Vector3d o,Vector3d d){
        Hit h=pick(o,d,parts);if(h==null)return false;
        Vector3d bottom=new Vector3d(mouse.body.position).sub(0,hitPointHeight,0),delta=grid(grid(h.point(),STUD).sub(bottom),STUD);
        if(delta.lengthSquared()==0)return false;
        double before=mouse.body.position.y;moveGroup(delta);
        double error=mouse.body.position.y-before-delta.y;if(error!=0)hitPointHeight+=error;
        snapped=true;return true;
    }
    private boolean groupCollides(Vector3d[] at,double lift){
        for(int i=0;i<parts.size();i++)
            if(GearGeometry.collides(level,Box.of(new Vector3d(at[i].x,at[i].y+lift,at[i].z),parts.get(i).body.orientation,parts.get(i).body.halfExtents),parts,TOL,true,true,true))return true;
        return false;
    }
    /** Dragger::safeMoveYDrop: move by the delta, then up until nothing intersects or down until something would. */
    private void moveGroup(Vector3d delta){
        Vector3d moved=grid(delta,.1*STUD);Vector3d[] at=new Vector3d[parts.size()];
        for(int i=0;i<at.length;i++)at[i]=new Vector3d(parts.get(i).body.position).add(moved);
        double step=1.2*STUD,lift=0;
        if(groupCollides(at,0)){
            double lo=0,hi=0;
            for(int i=1;i<=256;i++){lo=hi;hi=i*step;if(!groupCollides(at,hi))break;}
            for(int i=0;i<12;i++){double mid=(lo+hi)/2;if(groupCollides(at,mid))lo=mid;else hi=mid;}
            lift=hi;
        }else{
            double free=0,hit=Double.NaN;
            for(int i=1;i<=128;i++){if(groupCollides(at,-i*step)){hit=-i*step;break;}free=-i*step;}
            if(!Double.isNaN(hit)){double lo=hit,hi=free;for(int i=0;i<12;i++){double mid=(lo+hi)/2;if(groupCollides(at,mid))lo=mid;else hi=mid;}lift=hi;}
        }
        for(int i=0;i<at.length;i++){var b=parts.get(i).body;b.position.set(at[i].x,at[i].y+lift,at[i].z);b.refresh();b.linearVelocity.zero();b.angularVelocity.zero();parts.get(i).syncBody();parts.get(i).pushPose();}
        pos.set(mouse.body.position);
    }

    // --- MegaDragger::finishDragging ---------------------------------------------------------------------------------------------
    /** Lets go. Returns true when the part became a world block again. */
    public boolean finish(){
        for(var p:parts)p.removeTag("roblocraft_drag");
        boolean dropped=started;
        if(!started&&kind==GearKind.GRAB&&block!=null&&state!=null&&!mouse.isRemoved()&&level.getBlockState(block).canBeReplaced()&&level.setBlockAndUpdate(block,state)){mouse.discard();return true;}
        if(dropped&&parts.size()==1&&!mouse.isRemoved()&&placeAsBlock())return true;
        for(int i=0;i<parts.size();i++){
            var p=parts.get(i);if(p.isRemoved())continue;
            p.anchored=anchored[i];p.body.anchored=anchored[i];
            if(dropped&&parts.size()==1)p.stopMotion();
        }
        if(dropped||kind==GearKind.CLONE){
            for(var p:parts)if(!p.isRemoved())joinToOutsiders(p);
        }
        for(var p:parts)if(!p.isRemoved()){p.body.wake();p.syncBody();p.pushPose();}
        return false;
    }
    private void joinToOutsiders(PhysicsPartEntity part){
        var others=new ArrayList<>(F3xJoints.joinable(level,part));others.removeAll(parts);
        if(others.isEmpty())return;
        var all=new ArrayList<PhysicsPartEntity>();all.add(part);all.addAll(others);
        F3xJoints.weld(all,others,part);PhysicsParts.manager(level).refreshJoints();
    }
    private boolean placeAsBlock(){
        var part=mouse;
        if(player.serverLevel()!=part.level()||!GearRules.allowed(player,BlockPos.containing(part.position())))return false;
        var at=BlockPos.containing(part.position());var placed=GearRules.placementState(part.blockState(),part.body.orientation);
        int slot=-1;
        if(placed!=null)for(int i=0;i<player.getInventory().items.size();i++)if(player.getInventory().getItem(i).is(placed.getBlock().asItem())){slot=i;break;}
        if(!GearRules.replace(placed!=null,GearRules.axisAligned(part.body.orientation),snapped,level.getBlockState(at).canBeReplaced(),part.converted,player.isCreative(),slot>=0)||!placed.canSurvive(level,at))return false;
        if(!level.setBlockAndUpdate(at,placed))return false;
        if(!part.converted&&!player.isCreative())player.getInventory().getItem(slot).shrink(1);
        part.discard();return true;
    }
    /** Clone: the copy is inserted where it overlaps the original and is moved up until clear (RootInstance::insertToTree, MOVE_NO_DROP). */
    public static void liftClear(PhysicsPartEntity part){
        var level=(ServerLevel)part.level();
        double lift=GearGeometry.liftClear(level,part.body.position,part.body.orientation,part.body.halfExtents,List.of(part));
        if(lift>0){part.body.position.y+=lift;part.body.refresh();part.syncBody();part.pushPose();}
    }
}
