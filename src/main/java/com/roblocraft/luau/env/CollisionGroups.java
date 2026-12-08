package com.roblocraft.luau.env;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;

public final class CollisionGroups {
    public static final int MAX=32;
    static final String DATA="CollisionGroupData";
    static final String MORE=" More info: https://devforum.roblox.com/t/updates-to-collision-groups/1990215";
    static final ClassDesc.Property DATA_PROPERTY=new ClassDesc.Property(DATA,"string",(e,s)->e.collisionGroups.wire(),(e,s,v)->{if(v instanceof String w)e.collisionGroups.fromWire(e,w);},null,false,true);
    final String[] names=new String[MAX];
    final int[] masks=new int[MAX];
    final HashMap<String,Integer> ids=new HashMap<>();
    final HashSet<String> warned=new HashSet<>();
    boolean touches,fromData;
    int touchEvents;
    public volatile int[] published;

    CollisionGroups(){reset();}

    void reset(){Arrays.fill(names,null);Arrays.fill(masks,0);ids.clear();names[0]="Default";masks[0]=-1;ids.put("Default",0);published=masks.clone();}

    public static int characterGroup(RbxEnv env,Instance character){
        Instance root=character==null?null:character.findFirstChild("HumanoidRootPart",false);
        return root instanceof BasePart p?env.collisionGroups.id(p.collisionGroup):0;
    }

    public int id(String name){Integer i=name==null?null:ids.get(name);return i==null?-1:i;}
    public static boolean collide(int[] masks,int a,int b){return masks==null||a<0||b<0||a>=MAX||b>=MAX||(masks[a]>>>b&1)!=0;}
    boolean collide(String a,String b){return collide(masks,id(a),id(b));}
    public boolean touchesUseGroups(){return touchEvents==2||touchEvents!=1&&touches;}

    int add(String name){
        for(int i=1;i<MAX;i++)if(names[i]==null){
            names[i]=name;masks[i]=-1;ids.put(name,i);
            for(int j=0;j<MAX;j++)if(names[j]!=null)masks[j]|=1<<i;
            return i;
        }
        return -1;
    }

    void remove(String name){
        Integer i=ids.remove(name);if(i==null)return;
        names[i]=null;masks[i]=0;
        for(int j=0;j<MAX;j++)if(names[j]!=null)masks[j]|=1<<i;
    }

    void changed(RbxEnv e){
        published=masks.clone();
        e.host.collisionGroupsChanged();
        if(e.replica!=null&&!e.applying&&e.game!=null&&e.game.workspace!=null)e.replica.changed(e.game.workspace,DATA);
    }

    byte[] encode(){
        var out=new java.io.ByteArrayOutputStream();
        out.write(1);out.write(ids.size());
        for(int i=0;i<MAX;i++){
            if(names[i]==null)continue;
            byte[] n=names[i].getBytes(StandardCharsets.UTF_8);int len=Math.min(255,n.length),m=masks[i];
            out.write(i);out.write(4);out.write(m);out.write(m>>8);out.write(m>>16);out.write(m>>24);out.write(len);out.write(n,0,len);
        }
        return out.toByteArray();
    }

    boolean load(byte[] d){
        String[] n=new String[MAX];int[] m=new int[MAX];
        try{
            if(d.length<2||d[0]!=1)return false;
            int count=d[1]&255,p=2;
            for(int k=0;k<count;k++){
                int id=d[p++]&255;p++;
                int mask=(d[p]&255)|(d[p+1]&255)<<8|(d[p+2]&255)<<16|(d[p+3]&255)<<24;p+=4;
                int len=d[p++]&255;
                if(p+len>d.length)return false;
                String name=new String(d,p,len,StandardCharsets.UTF_8);p+=len;
                if(id>=MAX||name.isEmpty())continue;
                n[id]=name;m[id]=mask;
            }
        }catch(ArrayIndexOutOfBoundsException ex){return false;}
        if(n[0]==null){n[0]="Default";m[0]=-1;}
        Arrays.fill(names,null);Arrays.fill(masks,0);ids.clear();
        for(int i=0;i<MAX;i++)if(n[i]!=null&&!ids.containsKey(n[i])){names[i]=n[i];masks[i]=m[i];ids.put(n[i],i);}
        published=masks.clone();
        return true;
    }

    String wire(){return (char)(touches?1:0)+""+(char)touchEvents+new String(encode(),StandardCharsets.ISO_8859_1);}

    void fromWire(RbxEnv e,String w){
        if(w.length()<2)return;
        touches=w.charAt(0)==1;touchEvents=w.charAt(1);
        if(load(w.substring(2).getBytes(StandardCharsets.ISO_8859_1)))e.host.collisionGroupsChanged();
    }

    static void server(RbxEnv e,Args a){if(e.client)throw a.fail("This API can only be used on the server!");}

    static void deprecated(RbxEnv e,String method,String instead){
        if(e.collisionGroups.warned.add(method))e.output.warn(method+" is deprecated"+(instead==null?".":", please use "+instead+" instead.")+MORE,e.currentScript());
    }

    static void notDefault(Args a,String name){if(name.equals("Default"))throw a.fail("Can not use/change the Default collision group.");}

    int register(RbxEnv e,Args a,String name,boolean strict){
        notDefault(a,name);
        if(name.isEmpty())throw a.fail("Collision group requires a valid name.");
        Integer existing=ids.get(name);
        if(existing!=null){if(strict)throw a.fail("Could not register collision group, the name already exists.");return existing;}
        int id=add(name);
        if(id<0)throw a.fail("Cannot register more than 32 collision groups in this world.");
        changed(e);
        return id;
    }

    void unregister(RbxEnv e,Args a,String name){
        notDefault(a,name);
        if(!ids.containsKey(name))return;
        remove(name);changed(e);
    }

    void rename(RbxEnv e,Args a,String from,String to){
        notDefault(a,from);notDefault(a,to);
        if(from.isEmpty()||to.isEmpty())throw a.fail("Collision group requires a valid name.");
        Integer i=ids.get(from);
        if(i==null||ids.containsKey(to))return;
        ids.remove(from);names[i]=to;ids.put(to,i);changed(e);
    }

    void setCollidable(RbxEnv e,Args a,String x,String y,boolean on){
        Integer i=ids.get(x),j=ids.get(y);
        if(i==null||j==null)throw a.fail("Both collision groups must be registered.");
        if(on){masks[i]|=1<<j;masks[j]|=1<<i;}else{masks[i]&=~(1<<j);masks[j]&=~(1<<i);}
        changed(e);
    }

    static int list(RbxEnv e,Args a,boolean withId){
        var L=a.L;var g=e.collisionGroups;
        L.lua_createtable(g.ids.size(),0);
        int n=1;
        for(int i=0;i<MAX;i++){
            if(g.names[i]==null)continue;
            L.lua_createtable(0,withId?3:2);
            if(withId){L.lua_pushnumber(i);L.lua_setfield(-2,"id");}
            L.lua_pushnumber(g.masks[i]);L.lua_setfield(-2,"mask");
            L.lua_pushstring(g.names[i]);L.lua_setfield(-2,"name");
            L.lua_rawseti(-2,n++);
        }
        return 1;
    }

    static void assign(BasePart p,String name){if(!name.equals(p.collisionGroup))p.set("CollisionGroup",()->p.collisionGroup=name);}

    boolean legacy(String text){
        String[] n=new String[MAX];int[] m=new int[MAX];
        for(String entry:text.split("\\\\")){
            String[] f=entry.split("\\^");
            if(f.length<3||f[0].isEmpty())continue;
            try{int id=Integer.parseInt(f[1].trim());if(id>=0&&id<MAX){n[id]=f[0];m[id]=(int)Long.parseLong(f[2].trim());}}catch(NumberFormatException ignored){}
        }
        if(n[0]==null)return false;
        Arrays.fill(names,null);Arrays.fill(masks,0);ids.clear();
        for(int i=0;i<MAX;i++)if(n[i]!=null&&!ids.containsKey(n[i])){names[i]=n[i];masks[i]=m[i];ids.put(n[i],i);}
        published=masks.clone();
        return true;
    }

    static void file(RbxEnv e,Instance workspace,String name,Object raw){
        var g=e.collisionGroups;
        switch(name){
            case DATA->{if(raw instanceof String s&&g.load(s.getBytes(StandardCharsets.ISO_8859_1))){g.fromData=true;g.changed(e);}}
            case "CollisionGroups"->{if(!g.fromData&&raw instanceof String s&&g.legacy(s))g.changed(e);}
            case "TouchesUseCollisionGroups"->{if(raw instanceof Boolean b){g.touches=b;g.changed(e);}}
            case "TouchEventsUseCollisionGroups"->{if(raw instanceof Number n){g.touchEvents=n.intValue();g.changed(e);}}
            default->{}
        }
    }

    static void modern(ClassDesc c){
        c.method("RegisterCollisionGroup",(e,s,a)->{String n=a.string(1);server(e,a);if(n.length()>100)throw a.fail("Collision group name length cannot exceed 100 chars");e.collisionGroups.register(e,a,n,false);return 0;})
        .method("UnregisterCollisionGroup",(e,s,a)->{server(e,a);e.collisionGroups.unregister(e,a,a.string(1));return 0;})
        .method("RenameCollisionGroup",(e,s,a)->{server(e,a);e.collisionGroups.rename(e,a,a.string(1),a.string(2));return 0;})
        .method("CollisionGroupSetCollidable",(e,s,a)->{server(e,a);e.collisionGroups.setCollidable(e,a,a.string(1),a.string(2),a.bool(3,false));return 0;})
        .method("CollisionGroupsAreCollidable",(e,s,a)->a.push(e.collisionGroups.collide(a.string(1),a.string(2))))
        .method("IsCollisionGroupRegistered",(e,s,a)->a.push(e.collisionGroups.ids.containsKey(a.string(1))))
        .method("GetRegisteredCollisionGroups",(e,s,a)->list(e,a,false))
        .method("GetMaxCollisionGroups",(e,s,a)->a.push((double)MAX));
    }

    static void register(RbxEnv env){
        modern(env.cls("WorldRoot"));
        var c=env.cls("PhysicsService");
        modern(c);
        c.method("CreateCollisionGroup",(e,s,a)->{deprecated(e,"CreateCollisionGroup","RegisterCollisionGroup");server(e,a);return a.push((double)e.collisionGroups.register(e,a,a.string(1),true));})
        .method("RemoveCollisionGroup",(e,s,a)->{deprecated(e,"RemoveCollisionGroup","UnregisterCollisionGroup");server(e,a);e.collisionGroups.unregister(e,a,a.string(1));return 0;})
        .method("GetCollisionGroups",(e,s,a)->{deprecated(e,"GetCollisionGroups","GetRegisteredCollisionGroups");return list(e,a,true);})
        .method("GetCollisionGroupId",(e,s,a)->{deprecated(e,"GetCollisionGroupId",null);int id=e.collisionGroups.id(a.string(1));if(id<0)throw a.fail("Collision group not found.");return a.push((double)id);})
        .method("GetCollisionGroupName",(e,s,a)->{deprecated(e,"GetCollisionGroupName",null);double id=a.number(1);if(id<0||id>=MAX)throw a.fail("The Collision group Id must be between 0 and 32");String n=e.collisionGroups.names[(int)id];return a.push(n==null?"":n);})
        .method("SetPartCollisionGroup",(e,s,a)->{deprecated(e,"SetPartCollisionGroup","BasePart.CollisionGroup");if(!(Instance.from(a.get(1)) instanceof BasePart p))throw a.fail("Parameter 1 must be BasePart in SetPartCollisionGroup.");assign(p,a.string(2));return 0;})
        .method("CollisionGroupContainsPart",(e,s,a)->{deprecated(e,"CollisionGroupContainsPart","BasePart.CollisionGroup");String n=a.string(1);if(!(Instance.from(a.get(2)) instanceof BasePart p))throw a.fail("Parameter 2 must be BasePart in CollisionGroupContainsPart.");return a.push(n.equals(p.collisionGroup));});
    }
}
