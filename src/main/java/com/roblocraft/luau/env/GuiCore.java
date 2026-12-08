package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.Userdata;
import java.util.*;

public final class GuiCore {
    static final Set<String> TYPES=Set.of("Backpack","Chat","EmotesMenu","Health","PlayerList","All","SelfView","Captures","AvatarSwitcher","ExperienceShop");
    static final Set<String> KEYS=Set.of("SendNotification","ChatMakeSystemMessage","TopbarEnabled","ResetButtonCallback","ChatActive","AvatarContextMenuEnabled","PointsNotificationsActive","BadgesNotificationsActive","CoreGuiChatConnections","GetBlockedUserIds","ChatWindowSize","ChatWindowPosition","ChatBarDisabled");

    static String typeName(Object v){
        if(v instanceof RbxEnumItem r)return r.name;
        if(v instanceof Userdata u&&u.data instanceof RbxEnumItem r)return r.name;
        if(v instanceof String s)return s;
        return null;
    }

    static String requiredType(RbxEnv e,Object v){
        String name=typeName(v);
        if(name==null||!TYPES.contains(name))throw e.error("'"+(name==null?"<unknown>":name)+"' is not a valid member of Enum.CoreGuiType");
        return name;
    }

    static String requiredKey(RbxEnv e,String name,boolean set){
        if(!KEYS.contains(name))throw e.error((set?"SetCore":"GetCore")+": "+name+" has not been registered by the CoreScripts");
        return name;
    }

    static void setCoreGuiEnabled(RbxEnv e,Args a){
        a.need(2);
        String type=requiredType(e,a.required(1));
        boolean enabled=a.bool(2,false);
        if(type.equals("All")){
            for(String t:TYPES)if(!t.equals("All")){
                e.coreValues.put("enabled:"+t,enabled);
                e.host.coreGuiEnabled(t,enabled);
            }
            return;
        }
        e.coreValues.put("enabled:"+type,enabled);
        e.host.coreGuiEnabled(type,enabled);
    }

    static boolean enabled(RbxEnv e,String type){
        if(type.equals("All")){
            for(String t:TYPES)if(!t.equals("All")&&!enabled(e,t))return false;
            return true;
        }
        Object v=e.coreValues.get("enabled:"+type);
        return v==null?e.host.coreGuiEnabled(type):(Boolean)v;
    }

    static int getCoreGuiEnabled(RbxEnv e,Args a){
        String type=requiredType(e,a.required(1));
        a.L.lua_pushboolean(enabled(e,type));
        return 1;
    }

    static void setCore(RbxEnv e,Args a){
        String name=requiredKey(e,a.string(1),true);
        Object value=a.get(2);
        if("SendNotification".equals(name)||"ChatMakeSystemMessage".equals(name)){
            e.host.setCore(name,value);
            return;
        }
        if(value!=null)e.coreValues.put(name,value);
        else e.coreValues.remove(name);
        e.host.setCore(name,value);
    }

    static int getCore(RbxEnv e,Args a){
        String name=requiredKey(e,a.string(1),false);
        Object v=e.coreValues.get(name);
        if(v==null&&Set.of("AvatarContextMenuEnabled","PointsNotificationsActive","BadgesNotificationsActive","TopbarEnabled").contains(name))v=Boolean.TRUE;
        if(v==null&&"ChatActive".equals(name))v=Boolean.FALSE;
        a.push(v);
        return 1;
    }

    public static void register(RbxEnv e){
        ClassDesc sg=e.cls("StarterGui");
        sg.property("ResetPlayerGuiOnSpawn","bool",(x,s)->s.gen.getOrDefault("ResetPlayerGuiOnSpawn",true),(x,s,v)->{s.gen.put("ResetPlayerGuiOnSpawn",v);s.changed("ResetPlayerGuiOnSpawn");},Conv.BOOL);
        sg.method("SetCoreGuiEnabled",(x,s,a)->{setCoreGuiEnabled(x,a);return 0;});
        sg.method("GetCoreGuiEnabled",(x,s,a)->getCoreGuiEnabled(x,a));
        sg.method("SetCore",(x,s,a)->{a.need(1);if(x.client)setCore(x,a);return 0;});
        sg.yielding("GetCore",(x,s,a)->{
            a.need(1);
            if(x.client)return getCore(x,a);
            if(a.L.lua_isyieldable()==0)throw a.fail("attempt to yield across metamethod/C-call boundary");
            return a.L.lua_yield(0);
        });
    }
}
