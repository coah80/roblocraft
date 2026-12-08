package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

public final class Tweens {
    final RbxEnv env;
    final Set<Tween> active = Collections.newSetFromMap(new IdentityHashMap<>());

    Tweens(RbxEnv env) { this.env = env; }

    void step() {
        for (Tween t : new ArrayList<>(active)) t.step(env.scheduler.frameDt());
    }

    void roots(Collection<Object> out) {
        for (Tween t : active) out.add(t.userdata(env));
    }
    public boolean controls(Instance instance){for(Tween t:active)if(t.target==instance)return true;return false;}
    public void eachTarget(java.util.function.Consumer<Instance> f){for(Tween t:active)if(t.target!=null)f.accept(t.target);}

    static void register(RbxEnv env) {
        ClassDesc base = env.register(new ClassDesc("TweenBase", env.cls("Instance"), false, false, null));
        base.readonly("PlaybackState", "PlaybackState", (e, s) -> RbxEnumItem.get("PlaybackState", ((Tween) s).state).toLua())
            .method("Play", (e, s, a) -> { ((Tween) s).play(); return 0; })
            .method("Pause", (e, s, a) -> { ((Tween) s).pause(); return 0; })
            .method("Cancel", (e, s, a) -> { ((Tween) s).cancel(); return 0; })
            .event("Completed", s -> s.event("Completed"));
        ClassDesc tween = env.register(new ClassDesc("Tween", base, true, false, e -> new Tween(e)));
        tween.readonly("Instance", "Instance", (e, s) -> Classes.ud(e, ((Tween) s).target))
            .readonly("TweenInfo", "TweenInfo", (e, s) -> ((Tween) s).info.toLua());
        env.cls("TweenService").method("Create", (e, s, a) -> {
            a.need(3);
            Instance target = a.instance(1);
            RbxTweenInfo info = RbxTweenInfo.from(a.required(2));
            if (info == null) throw a.fail("Unable to cast %s to TweenInfo", RbxEnv.typeName(a.L, a.get(2)));
            if (!(a.required(3) instanceof LuaTable table)) throw a.fail("Unable to cast %s to Dictionary", RbxEnv.typeName(a.L, a.get(3)));
            if (e.tweens.active.size() >= 4096) throw a.fail("Too many active tweens");
            LinkedHashMap<ClassDesc.Property, Object> goals = new LinkedHashMap<>();
            for (int i = 0; i < table.nkey.length; i++) {
                if (table.nval[i] == null) continue;
                String key = String.valueOf(table.nkey[i]);
                Object member = target.cls.member(key);
                if (!(member instanceof ClassDesc.Property p)) throw a.fail("TweenService:Create no property named '%s' for object '%s'", key, target.className());
                if (p.setter == null) throw a.fail("TweenService:Create property named '%s' is read only", key);
                Object start = p.getter.get(e, target), goal = table.nval[i];
                if (start instanceof String) throw a.fail("TweenService:Create property named '%s' on object '%s' is not a data type that can be tweened", key, target.name());
                if (!compatible(start, goal)) throw a.fail("TweenService:Create property named '%s' cannot be tweened due to type mismatch (property is a '%s', but given type is '%s')", key, tweenType(a, start), tweenType(a, goal));
                goals.put(p, goal);
            }
            Tween t = new Tween(e);
            t.target = target;
            t.info = info;
            t.goals.putAll(goals);
            e.L.global.charge(goals.size()*192L);
            return a.pushInstance(t);
        }).method("GetValue", (e, s, a) -> {
            a.need(3);
            String style = RbxEnumItem.coerce(a.L, "EasingStyle", a.required(2), "easingStyle").name;
            if (style.equals("Spring") || style.equals("Bezier")) throw a.fail("TweenService:GetValue does not support Enum.EasingStyle.Spring or Enum.EasingStyle.Bezier");
            return a.push(value(a.number(1), style, RbxEnumItem.coerce(a.L, "EasingDirection", a.required(3), "easingDirection").name));
        })
            .method("SmoothDamp", Tweens::smoothDamp);
    }

    private static String tweenType(Args a, Object v) {
        return v instanceof Double ? "double" : RbxEnv.typeName(a.L, v);
    }

    static boolean compatible(Object a, Object b) {
        if (a instanceof Double) return b instanceof Double;
        if (a instanceof Boolean) return b instanceof Boolean;
        if (a instanceof LuaVector) return b instanceof LuaVector;
        if (a instanceof Userdata x && b instanceof Userdata y && x.tag == y.tag){if(x.data instanceof RbxEnumItem c&&y.data instanceof RbxEnumItem d)return c.enumName.equals(d.enumName);return x.data instanceof RbxCFrame || x.data instanceof RbxColor3
            || x.data instanceof RbxVector2 || x.data instanceof RbxUDim || x.data instanceof RbxUDim2 || x.data instanceof RbxRect || x.data instanceof RbxNumberRange || x.data instanceof RbxEnumItem;
        }
        return false;
    }

    static float lerp(float a, float b, double t) { return (float) (a + (b - a) * t); }
    static RbxUDim dim(RbxUDim a, RbxUDim b, double t) { return new RbxUDim(lerp(a.scale, b.scale, t), Math.round(lerp(a.offset, b.offset, t))); }

    static Object interpolate(Object a, Object b, double t) {
        if (a instanceof Double x && b instanceof Double y) return x + (y - x) * t;
        if (a instanceof LuaVector x && b instanceof LuaVector y) return new LuaVector(lerp(x.x,y.x,t),lerp(x.y,y.y,t),lerp(x.z,y.z,t));
        if (a instanceof Userdata x && b instanceof Userdata y) {
            if (x.data instanceof RbxCFrame c && y.data instanceof RbxCFrame d) return c.lerp(d,(float)t).toLua();
            if (x.data instanceof RbxColor3 c && y.data instanceof RbxColor3 d) return new RbxColor3(lerp(c.r,d.r,t),lerp(c.g,d.g,t),lerp(c.b,d.b,t)).toLua();
            if (x.data instanceof RbxVector2 c && y.data instanceof RbxVector2 d) return new RbxVector2(lerp(c.x,d.x,t),lerp(c.y,d.y,t)).toLua();
            if (x.data instanceof RbxUDim c && y.data instanceof RbxUDim d) return dim(c,d,t).toLua();
            if (x.data instanceof RbxUDim2 c && y.data instanceof RbxUDim2 d) return new RbxUDim2(dim(c.x,d.x,t),dim(c.y,d.y,t)).toLua();
            if (x.data instanceof RbxRect c && y.data instanceof RbxRect d) return new RbxRect(lerp(c.min.x,d.min.x,t),lerp(c.min.y,d.min.y,t),lerp(c.max.x,d.max.x,t),lerp(c.max.y,d.max.y,t)).toLua();
            if (x.data instanceof RbxNumberRange c && y.data instanceof RbxNumberRange d) return new RbxNumberRange(lerp(c.min,d.min,t),lerp(c.max,d.max,t)).toLua();
        }
        return t >= 1 ? b : a;
    }

    public static double value(double alpha, String style, String direction) {
        double t = Math.clamp(alpha, 0, 1);
        if (direction.equals("Out")) return 1 - curve(1-t, style);
        if (direction.equals("InOut")) {
            return t < .5 ? curve(t*2,style)/2 : 1-curve((1-t)*2,style)/2;
        }
        return curve(t,style);
    }

    static double curve(double t, String style) {
        return switch(style) {
            case "Sine" -> 1-Math.cos(t*Math.PI/2);
            case "Back" -> t*t*((1.70158+1)*t-1.70158);
            case "Quad" -> t*t;
            case "Cubic" -> t*t*t;
            case "Quart" -> t*t*t*t;
            case "Quint" -> t*t*t*t*t;
            case "Exponential" -> t == 0 ? 0 : Math.pow(2,10*t-10);
            case "Circular" -> 1-Math.sqrt(1-t*t);
            case "Elastic" -> t == 0 || t == 1 ? t : -Math.pow(2,10*t-10)*Math.sin(6.5*Math.PI*(1-t)-Math.PI/2);
            case "Bounce" -> 1-bounce(1-t);
            default -> t;
        };
    }

    static double bounce(double t) {
        double n=7.5625,d=2.75;
        if(t<1/d)return n*t*t;
        if(t<2/d){t-=1.5/d;return n*t*t+.75;}
        if(t<2.5/d){t-=2.25/d;return n*t*t+.9375;}
        t-=2.625/d;return n*t*t+.984375;
    }

    static double[] damp(double c,double target,double v,double smooth,double max,double dt) {
        double omega=2/Math.max(.0001,smooth), x=omega*dt, exp=1/(1+x+.48*x*x+.235*x*x*x);
        double change=Math.clamp(c-target,-max*smooth,max*smooth), original=target;
        target=c-change;
        double temp=(v+omega*change)*dt, velocity=(v-omega*temp)*exp, result=target+(change+temp)*exp;
        if((original-c>0)==(result>original)){result=original;velocity=0;}
        return new double[]{result,velocity};
    }

    static int smoothDamp(RbxEnv e, Instance s, Args a) {
        Object c=a.required(1),t=a.required(2),v=a.required(3);
        double smooth=Math.max(.0001,a.number(4)),max=a.optNumber(5,Double.POSITIVE_INFINITY),dt=Math.max(0,a.optNumber(6,Scheduler.SUBFRAME));
        if(c instanceof Double x && t instanceof Double y && v instanceof Double z){double[] r=damp(x,y,z,smooth,max,dt);a.push(r[0]);a.push(r[1]);return 2;}
        if(c instanceof LuaVector x && t instanceof LuaVector y && v instanceof LuaVector z){
            double[] rx=damp(x.x,y.x,z.x,smooth,max,dt),ry=damp(x.y,y.y,z.y,smooth,max,dt),rz=damp(x.z,y.z,z.z,smooth,max,dt);
            a.push(new LuaVector((float)rx[0],(float)ry[0],(float)rz[0]));a.push(new LuaVector((float)rx[1],(float)ry[1],(float)rz[1]));return 2;
        }
        throw a.fail("Unsupported type for SmoothDamp");
    }

    static final class Tween extends Instance {
        Instance target;
        RbxTweenInfo info=RbxTweenInfo.defaults();
        final LinkedHashMap<ClassDesc.Property,Object> goals=new LinkedHashMap<>(),starts=new LinkedHashMap<>();
        String state="Begin";
        double clock;

        Tween(RbxEnv env){super(env,env.cls("Tween"));}
        @Override protected int memorySize(){return 1024+(goals==null?0:goals.size()*192);}
        void state(String next){if(state.equals(next))return;state=next;changed("PlaybackState");}
        void play(){
            if(state.equals("Playing")||state.equals("Delayed")||destroyed||target==null)return;
            if(env.tweens.active.size()>=4096&&!env.tweens.active.contains(this))throw env.error("Too many active tweens");
            for(Tween other:new ArrayList<>(env.tweens.active))if(other!=this&&other.target==target&&!Collections.disjoint(other.goals.keySet(),goals.keySet()))other.cancel();
            if(!state.equals("Paused")){clock=0;starts.clear();for(var p:goals.keySet())starts.put(p,p.getter.get(env,target));}
            env.tweens.active.add(this);
            state(clock<Math.max(0,info.delayTime)?"Delayed":"Playing");
        }
        void pause(){if(!state.equals("Playing"))return;state("Paused");env.tweens.active.remove(this);}
        void cancel(){if(state.equals("Cancelled"))return;env.tweens.active.remove(this);clock=0;state("Cancelled");event("Completed").fire(RbxEnumItem.get("PlaybackState","Cancelled").toLua());}
        void step(double dt){
            if(target==null){cancel();return;}
            clock+=dt;
            double time=Math.max(0,info.time),delay=Math.max(0,info.delayTime),duration=time*(info.reverses?2:1),cycle=duration+delay;
            int repeats=info.repeatCount;
            double total=repeats<0?Double.POSITIVE_INFINITY:cycle*(repeats+1);
            boolean done=clock>=total-1e-8;
            double local=done?duration:cycle<=0?duration:clock%cycle-delay;
            if(!done&&cycle>0&&clock>delay&&Math.abs(clock/cycle-Math.rint(clock/cycle))<1e-7)local=duration;
            if(local<0){state("Delayed");return;}
            state("Playing");
            double alpha=time<=0?1:Math.min(1,local/time);
            if(info.reverses&&local>time)alpha=time<=0?0:Math.max(0,1-(local-time)/time);
            if(done)alpha=info.reverses?0:1;
            double eased=value(alpha,info.easingStyle.name,info.easingDirection.name);
            for(var en:new ArrayList<>(goals.entrySet())){
                var p=en.getKey();Object start=starts.get(p);Object raw=interpolate(start,en.getValue(),start instanceof Boolean||RbxEnumItem.from(start)!=null?alpha:eased);
                Object converted=p.converter==null?raw:p.converter.convert(env,p.name,raw);
                p.setter.set(env,target,converted);
            }
            if(done&&!destroyed){env.tweens.active.remove(this);state("Completed");event("Completed").fire(RbxEnumItem.get("PlaybackState","Completed").toLua());}
        }
        @Override protected void onDestroyed(){env.tweens.active.remove(this);}
        @Override protected void copyPropertiesTo(Instance i){Tween t=(Tween)i;t.target=target;t.info=info;t.goals.putAll(goals);}
        @Override protected void traceExtra(java.util.function.Consumer<Object> m){if(target!=null)m.accept(target.userdata(env));goals.values().forEach(m);starts.values().forEach(m);}
    }
}
