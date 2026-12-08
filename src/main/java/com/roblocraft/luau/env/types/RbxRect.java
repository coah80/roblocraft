package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxRect {
    public final RbxVector2 min,max;
    static final Meta.Type<RbxRect> TYPE=new Meta.Type<>("Rect",RbxTypes.TAG_RECT,RbxRect.class);
    public RbxRect(float x0,float y0,float x1,float y1){min=new RbxVector2(x0,y0);max=new RbxVector2(x1,y1);}
    public RbxRect(RbxVector2 min,RbxVector2 max){this(min.x,min.y,max.x,max.y);}
    public static RbxRect from(Object value){return TYPE.from(value);}
    public static RbxRect check(LuaState L,int index){return TYPE.check(L,index);}
    public Object toLua(){return TYPE.wrap(this);}
    public void push(LuaState L){TYPE.push(L,this);}
    @Override public boolean equals(Object o){return o instanceof RbxRect r&&min.equals(r.min)&&max.equals(r.max);}
    @Override public int hashCode(){return min.hashCode()*31+max.hashCode();}
    @Override public String toString(){return min+", "+max;}
    static {
        TYPE.props("Min","Max","Width","Height");TYPE.tostring(RbxRect::toString);TYPE.meta("__eq",Meta.eqFn(TYPE));
        TYPE.getter((L,r,key)->{switch(key){case "Min"->r.min.push(L);case "Max"->r.max.push(L);case "Width"->L.lua_pushnumber(r.max.x-r.min.x);case "Height"->L.lua_pushnumber(r.max.y-r.min.y);default->{return false;}}return true;});
    }
    private static RbxRect ordered(float x0,float y0,float x1,float y1){return new RbxRect(Math.min(x0,x1),Math.min(y0,y1),Math.max(x0,x1),Math.max(y0,y1));}
    static void open(LuaState L){TYPE.install(L);L.lua_createtable(0,1);Meta.reg(L,"new",l->{int n=l.lua_gettop();if(n==0){new RbxRect(0,0,0,0).push(l);return 1;}if(n==2){RbxVector2 a=RbxVector2.check(l,1),b=RbxVector2.check(l,2);ordered(a.x,a.y,b.x,b.y).push(l);return 1;}if(n!=4)l.luaL_errorPlain("Invalid number of arguments: %d",n);ordered(Meta.loose(l,1),Meta.loose(l,2),Meta.loose(l,3),Meta.loose(l,4)).push(l);return 1;});Meta.global(L,"Rect");}
}
