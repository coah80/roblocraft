package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;

public final class ToolClasses {
    public static final int EQUIP = 1, UNEQUIP = 2, ACTIVATE = 3, DEACTIVATE = 4, DROP = 5, SLASH = 6, LUNGE = 7, INPUT = 8;
    private ToolClasses() {}

    static void register(RbxEnv env) {
        ClassDesc b = env.register(new ClassDesc("BackpackItem", env.cls("Model"), false, false, null));
        b.property("TextureId", "string", (e,s)->((BackpackItem)s).textureId, (e,s,v)-> {
            if (((BackpackItem)s).textureId.equals(v)) return;
            ((BackpackItem)s).textureId=(String)v; s.changed("TextureId");
        }, Conv.STRING);
        ClassDesc t = env.register(new ClassDesc("Tool", b, true, false, e -> new Tool(e,e.cls("Tool"))));
        for (String n : new String[]{"CanBeDropped","Enabled","ManualActivationOnly","RequiresHandle"})
            t.property(n,"bool",(e,s)->get((Tool)s,n),(e,s,v)->set((Tool)s,n,(Boolean)v),Conv.BOOL);
        t.property("ToolTip","string",(e,s)->((Tool)s).toolTip,(e,s,v)-> {
            if (((Tool)s).toolTip.equals(v)) return;
            ((Tool)s).toolTip=(String)v; s.changed("ToolTip");
        },Conv.STRING).property("Grip","CFrame",(e,s)->((Tool)s).grip.toLua(),(e,s,v)->((Tool)s).setGrip((RbxCFrame)v),PartClasses.CFRAME);
        for (String n : new String[]{"GripPos","GripForward","GripRight","GripUp"}) t.property(n,"Vector3",(e,s)->vector(((Tool)s).grip,n),(e,s,v)-> {
            Tool tool=(Tool)s; RbxCFrame c=tool.grip; LuaVector a=(LuaVector)v;
            if(n.equals("GripPos")){tool.setGrip(c.withPosition(a.x,a.y,a.z));return;}
            var g=new com.roblocraft.gear.impl.ToolGrip(c.r00,c.r10,c.r20,c.r01,c.r11,c.r21,c.r02,c.r12,c.r22,c.x,c.y,c.z);
            switch(n){case "GripRight"->g.right(a.x,a.y,a.z);case "GripUp"->g.up(a.x,a.y,a.z);default->g.forward(a.x,a.y,a.z);}
            var m=g.matrix();tool.setGrip(new RbxCFrame(m.m30(),m.m31(),m.m32(),m.m00(),m.m10(),m.m20(),m.m01(),m.m11(),m.m21(),m.m02(),m.m12(),m.m22()));
        },Conv.VECTOR3);
        t.method("Activate",(e,s,a)->{((Tool)s).activate(false);return 0;})
            .method("Deactivate",(e,s,a)->{((Tool)s).deactivate(true);return 0;});
        for(String n:new String[]{"Activated","Deactivated","Equipped","Unequipped"})t.event(n,s->s.event(n));
        t.alias("activate","Activate").alias("deactivate","Deactivate");
        ClassDesc h=env.register(new ClassDesc("HopperBin",b,true,false,e->new HopperBin(e,e.cls("HopperBin"))));
        h.property("Active","bool",(e,s)->((HopperBin)s).active,(e,s,v)->{HopperBin bin=(HopperBin)s;if(e.applying&&bin.owner()==null)bin.active=(Boolean)v;else bin.select((Boolean)v);},Conv.BOOL)
            .property("BinType","BinType",(e,s)->EnumBridge.item(e,"BinType",((HopperBin)s).binType),(e,s,v)-> {
                HopperBin bin=(HopperBin)s;if(bin.binType.equals(v))return;
                if(bin.active)bin.select(false);bin.binType=(String)v;s.changed("BinType");
            },(e,p,v)->EnumBridge.name(e,"BinType",p,v));
        for(String n:new String[]{"Selected","Deselected","ReplicatedSelectedChanged"})h.event(n,s->s.event(n));
        env.cls("Humanoid").method("EquipTool",(e,s,a)-> {
            Instance i=a.instance(1);
            if(!(i instanceof Tool tool))return 0;
            if(s.parent instanceof Model m)tool.setParent(m);
            return 0;
        }).method("UnequipTools",(e,s,a)-> {
            if(s.parent instanceof Model m) {
                if (m.characterPlayer != null) BackpackItem.unequip(m.characterPlayer,null);
                else for (Instance c : new java.util.ArrayList<>(m.children())) if (c instanceof Tool held) held.setParent(e.workspace());
            }
            return 0;
        });
        env.cls("Player").readonly("Backpack","Backpack",(e,s)->Classes.ud(e,s.findFirstChild("Backpack",false)));
    }

    static boolean get(Tool t,String n){return switch(n){case "CanBeDropped"->t.canBeDropped;case "Enabled"->t.enabled;case "ManualActivationOnly"->t.manualActivationOnly;default->t.requiresHandle;};}
    static void set(Tool t,String n,boolean v){if(get(t,n)==v)return;switch(n){case "CanBeDropped"->t.canBeDropped=v;case "Enabled"->t.enabled=v;case "ManualActivationOnly"->t.manualActivationOnly=v;default->t.requiresHandle=v;}t.changed(n);}
    static LuaVector vector(RbxCFrame c,String n){return switch(n){case "GripPos"->c.position();case "GripRight"->c.rightVector();case "GripUp"->c.upVector();default->c.lookVector();};}

    public static ArrayList<BackpackItem> inventory(Player p) {
        ArrayList<BackpackItem> out=new ArrayList<>();if(p==null)return out;
        Instance bag=p.findFirstChild("Backpack",false);
        if(bag instanceof Bag container)for(BackpackItem b:container.items){if(out.size()>=65)break;if(!b.destroyed())out.add(b);}
        if(p.character!=null)for(Instance i:p.character.children)if(i instanceof BackpackItem b&&!b.destroyed())out.add(b);
        if(p.env.client)for(BackpackItem b:out)if(b.netId==0){b.netId=p.env.localToolId--;p.env.byNet.put(b.netId,b);}
        if(out.size()>64){if(!p.toolLimitWarned){p.toolLimitWarned=true;p.env.output.warn("Backpack tool limit (64) reached; extra tools are not shown",null);}out.subList(64,out.size()).clear();}
        return out;
    }

    public static void step(RbxEnv env) {
        for(Player p:env.players().players()) {
            for(BackpackItem b:inventory(p)) {
                if(b instanceof HopperBin h&&h.active&&h.equippedPlayer==null){h.active=false;h.select(true);}
                if(!(b instanceof Tool t)||!t.equipped())continue;
                if(t.requiresHandle&&t.handle()==null){t.setParent(p.findFirstChild("Backpack",false));continue;}
                env.host.toolFrame(t,p);
                Instance a=t.findFirstChild("toolanim",false);
                if(a instanceof ValueInstance v&&v.value instanceof String name) {
                    if(name.equals("Slash")||name.equals("Lunge"))env.host.toolAnimation(t,p,name);a.setParent(null);
                }
            }
        }
        if(!env.worldTools.isEmpty()){
            ArrayList<Player> pls=new ArrayList<>();
            for(Player p:env.players().players()) {
                if(env.client&&p!=env.localPlayer)continue;
                if(p.character==null||p.humanoid()==null||p.humanoid().health<=0||inventory(p).size()>=64)continue;
                pls.add(p);
            }
            for(Tool t:new ArrayList<>(env.worldTools))if(!t.destroyed()&&t.owner()==null&&!t.equipped()&&t.parent()==env.workspace()&&env.scheduler.gameTime>=t.pickupAfter) {
                if(env.client&&t.netId>=0)continue;
                BasePart h=t.handle();if(h==null||!h.canTouch)continue;
                double hx=h.cframe.x,hy=h.cframe.y,hz=h.cframe.z,hr=Math.sqrt(h.sx*h.sx+h.sy*h.sy+h.sz*h.sz)*.5+.1;
                for(Player p:pls) {
                    ArrayList<Instance> limbs=new ArrayList<>(p.character.children);
                    boolean touch=false;for(Instance l:limbs)if(l instanceof BasePart part){
                        double dx=part.cframe.x-hx,dy=part.cframe.y-hy,dz=part.cframe.z-hz,lr=Math.sqrt(part.sx*part.sx+part.sy*part.sy+part.sz*part.sz)*.5;
                        if(dx*dx+dy*dy+dz*dz>(hr+lr)*(hr+lr))continue;
                        if(TouchTracker.obbOverlap(h,part,.05)){touch=true;break;}
                    }
                    if(touch){t.setParent(p.findFirstChild("Backpack",false));break;}
                }
            }
        }
    }
}
