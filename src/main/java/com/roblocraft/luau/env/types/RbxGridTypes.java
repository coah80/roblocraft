package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

final class RbxGridTypes {
    record Vector(short x,short y,short z) {}
    record Vector2(short x,short y) {}
    record Region(Vector min,Vector max) {}
    record Flags(int bits,boolean faces) {}
    static final Meta.Type<Vector> VECTOR=new Meta.Type<>("Vector3int16",42,Vector.class);
    static final Meta.Type<Vector2> VECTOR2=new Meta.Type<>("Vector2int16",47,Vector2.class);
    static final Meta.Type<Region> REGION=new Meta.Type<>("Region3int16",43,Region.class);
    static final Meta.Type<Flags> FACES=new Meta.Type<>("Faces",44,Flags.class),AXES=new Meta.Type<>("Axes",45,Flags.class);
    static final String[] DIRECTIONS={"Right","Top","Back","Left","Bottom","Front"},AXIS={"X","Y","Z"};
    static void open(LuaState l){
        VECTOR.props("X","Y","Z","x","y","z").getter((a,v,k)->{switch(k.toUpperCase()){case "X"->a.lua_pushnumber(v.x);case "Y"->a.lua_pushnumber(v.y);case "Z"->a.lua_pushnumber(v.z);default->{return false;}}return true;}).tostring(v->v.x+", "+v.y+", "+v.z).meta("__eq",Meta.eqFn(VECTOR));
        for(String op:new String[]{"__add","__sub","__mul","__div"})VECTOR.meta(op,a->{Vector x=VECTOR.to(a,1),y=VECTOR.to(a,2);boolean mul=op.equals("__mul");if(op.equals("__add")||op.equals("__sub")){if(x==null)return Meta.arithArg(a,1,"Vector3int16");if(y==null)return Meta.arithArg(a,2,"Vector3int16");int sign=op.equals("__add")?1:-1;VECTOR.push(a,new Vector((short)(x.x+sign*y.x),(short)(x.y+sign*y.y),(short)(x.z+sign*y.z)));}else if(x!=null&&y!=null){VECTOR.push(a,new Vector((short)(mul?x.x*y.x:(double)x.x/y.x),(short)(mul?x.y*y.y:(double)x.y/y.y),(short)(mul?x.z*y.z:(double)x.z/y.z)));}else{double n;if(x!=null)n=a.lua_tonumber(2);else if(y!=null&&mul){x=y;n=a.lua_tonumber(1);}else return Meta.arithError(a,op.substring(2));if(!mul)n=1/n;VECTOR.push(a,new Vector((short)(x.x*n),(short)(x.y*n),(short)(x.z*n)));}return 1;});
        VECTOR.meta("__unm",a->{Vector v=VECTOR.check(a,1);VECTOR.push(a,new Vector((short)-v.x,(short)-v.y,(short)-v.z));return 1;});
        VECTOR.install(l);l.lua_createtable(0,1);Meta.reg(l,"new",a->{VECTOR.push(a,new Vector((short)Meta.loose(a,1),(short)Meta.loose(a,2),(short)Meta.loose(a,3)));return 1;});Meta.global(l,"Vector3int16");
        VECTOR2.props("X","Y","x","y").getter((a,v,k)->{switch(k.toUpperCase()){case "X"->a.lua_pushnumber(v.x);case "Y"->a.lua_pushnumber(v.y);default->{return false;}}return true;}).tostring(v->v.x+", "+v.y).meta("__eq",Meta.eqFn(VECTOR2));
        for(String op:new String[]{"__add","__sub","__mul","__div"})VECTOR2.meta(op,a->{Vector2 x=VECTOR2.to(a,1),y=VECTOR2.to(a,2);boolean mul=op.equals("__mul");if(op.equals("__add")||op.equals("__sub")){if(x==null)return Meta.arithArg(a,1,"Vector2int16");if(y==null)return Meta.arithArg(a,2,"Vector2int16");int sign=op.equals("__add")?1:-1;VECTOR2.push(a,new Vector2((short)(x.x+sign*y.x),(short)(x.y+sign*y.y)));}else if(x!=null&&y!=null){VECTOR2.push(a,new Vector2((short)(mul?x.x*y.x:(double)x.x/y.x),(short)(mul?x.y*y.y:(double)x.y/y.y)));}else{double n;if(x!=null)n=a.lua_tonumber(2);else if(y!=null&&mul){x=y;n=a.lua_tonumber(1);}else return Meta.arithError(a,op.substring(2));if(!mul)n=1/n;VECTOR2.push(a,new Vector2((short)(x.x*n),(short)(x.y*n)));}return 1;});
        VECTOR2.meta("__unm",a->{Vector2 v=VECTOR2.check(a,1);VECTOR2.push(a,new Vector2((short)-v.x,(short)-v.y));return 1;});
        VECTOR2.install(l);l.lua_createtable(0,1);Meta.reg(l,"new",a->{VECTOR2.push(a,new Vector2((short)Meta.loose(a,1),(short)Meta.loose(a,2)));return 1;});Meta.global(l,"Vector2int16");
        REGION.props("Min","Max").getter((a,r,k)->{if(k.equals("Min"))VECTOR.push(a,r.min);else if(k.equals("Max"))VECTOR.push(a,r.max);else return false;return true;}).tostring(r->r.min.x+", "+r.min.y+", "+r.min.z+"; "+r.max.x+", "+r.max.y+", "+r.max.z).meta("__eq",Meta.eqFn(REGION));
        REGION.install(l);l.lua_createtable(0,1);Meta.reg(l,"new",a->{Vector zero=new Vector((short)0,(short)0,(short)0);REGION.push(a,new Region(VECTOR.opt(a,1,zero),VECTOR.opt(a,2,zero)));return 1;});Meta.global(l,"Region3int16");
        flags(l,FACES,true);flags(l,AXES,false);
    }
    static void flags(LuaState l,Meta.Type<Flags> type,boolean faces){
        if(!faces)type.props(DIRECTIONS);
        type.props(faces?DIRECTIONS:AXIS).getter((a,f,k)->{String[] names=faces?DIRECTIONS:AXIS;for(int i=0;i<names.length;i++)if(names[i].equals(k)){a.lua_pushboolean((f.bits&(1<<i))!=0);return true;}if(!faces)for(int i=0;i<DIRECTIONS.length;i++)if(DIRECTIONS[i].equals(k)){a.lua_pushboolean((f.bits&(1<<(i%3)))!=0);return true;}return false;}).tostring(f->{java.util.ArrayList<String> names=new java.util.ArrayList<>();String[] values=faces?DIRECTIONS:AXIS;for(int i=0;i<values.length;i++)if((f.bits&(1<<i))!=0)names.add(values[i]);return String.join(", ",names);}).meta("__eq",Meta.eqFn(type));
        type.install(l);l.lua_createtable(0,1);Meta.reg(l,"new",a->{int bits=0;for(int i=1;i<=a.lua_gettop();i++){RbxEnumItem en=RbxEnumItem.from(a.index2addr(i));if(en==null)continue;if(faces&&!en.enumName.equals("NormalId"))a.luaL_errorPlain("Faces.new expects Enum.NormalId inputs");if(!faces&&!en.enumName.equals("Axis")&&!en.enumName.equals("NormalId"))a.luaL_errorPlain("Axes.new expects Enum.NormalId or Enum.Axis inputs");bits|=1<<(faces?en.value:en.value%3);}type.push(a,new Flags(bits,faces));return 1;});Meta.global(l,faces?"Faces":"Axes");
    }
}
