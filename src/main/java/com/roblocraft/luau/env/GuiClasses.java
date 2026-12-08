package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

public final class GuiClasses {
    static final Map<String,Map<String,Object>> defaults=new HashMap<>();
    static final Map<ClassDesc,Map<String,Object>> FLAT_DEFAULTS=new WeakHashMap<>();
    static Map<String,Object> flatDefaults(ClassDesc cls){
        Map<String,Object> flat=FLAT_DEFAULTS.get(cls);
        if(flat!=null)return flat;
        ArrayDeque<ClassDesc> chain=new ArrayDeque<>();
        for(ClassDesc c=cls;c!=null;c=c.superclass)chain.push(c);
        flat=new HashMap<>();
        while(!chain.isEmpty()){
            Map<String,Object> m=defaults.get(chain.pop().name);
            if(m!=null)flat.putAll(m);
        }
        FLAT_DEFAULTS.put(cls,flat);
        return flat;
    }
    static final RbxColor3 WHITE=new RbxColor3(1,1,1);
    static final RbxColor3 TEXT_DARK=new RbxColor3(27/255f,42/255f,53/255f);
    static final RbxColor3 BG_GREY=new RbxColor3(163/255f,162/255f,165/255f);
    static final RbxColor3 BORDER_DARK=new RbxColor3(27/255f,42/255f,53/255f);
    static final RbxColor3 PLACEHOLDER=new RbxColor3(.5f,.5f,.5f);

    public static final class GuiInstance extends Instance {
        public final Map<String,Object> values=new LinkedHashMap<>();
        public double absX,absY,absW,absH,absRot;
        public double uiScale=1;
        public double padL,padT,padR,padB;
        public double autoCapW,autoCapH;
        public boolean autoProbe,probeHit;
        public double winW,winH,canW,canH;
        public double maxX,maxY,insetLeft;
        public boolean barV,barH,tableRow;
        public double contentW,contentH;
        public double cellW,cellH,cellCols,cellRows;
        public GuiInstance pageCurrent;
        public double pagePos,pageFrom,pageTo,pageT0,pageDur;
        public Object sortFn;
        public double textW,textH;
        public boolean textFits=true;
        public String contentText="";
        public int textPx;
        public boolean imgLoaded;
        public int imgW,imgH;
        public int revision;
        public boolean laidOut;
        public double wX,wY,wZ,wSX,wSY,wD,wPxStud,wW,wH,wLX,wTY,wCX,wCY;
        public boolean wVisible;
        public final double[] sTL={0,0,0},sU={0,0,0},sV={0,0,0},sN={0,0,0};
        Tweens.Tween sizeTween,posTween;
        public int canvasRev,layoutRev=-1,surfRev=-1;
        public double layoutW=-1,layoutH=-1,surfOx,surfOy,surfOz,surfCW,surfCH,surfMaxDist;
        public RbxCFrame surfFrame;
        final boolean layer,button;
        final Map<String,Object> classDefaults;
        GuiInstance(RbxEnv env,ClassDesc cls){
            super(env,cls);
            layer=cls.isA("LayerCollector");
            button=cls.isA("GuiButton");
            classDefaults=flatDefaults(cls);
        }
        void touchCanvas(){
            for(Instance p=this;p!=null;p=p.parent())if(p instanceof GuiInstance g&&g.layer){g.canvasRev++;return;}
        }
        @Override public void changed(String property,boolean replicate){
            if(GuiLayout.busy&&GuiLayout.OUTPUTS.contains(property))env.guiOutputs=true;else{env.guiDirty=true;env.guiSettling=false;}
            env.guiRevision++;
            touchCanvas();
            super.changed(property,replicate);
        }
        @Override protected int memorySize(){
            return 768+(values==null?0:values.size()*64);
        }
        public Object value(String name){
            if(!values.isEmpty()){
                Object v=values.get(name);
                if(v!=null)return v;
            }
            return classDefaults.get(name);
        }
        public boolean bool(String name){
            return Boolean.TRUE.equals(value(name));
        }
        public double number(String name){
            Object v=value(name);
            return v instanceof Number n?n.doubleValue():0;
        }
        public String text(String name){
            Object v=value(name);
            return v instanceof RbxEnumItem i?i.name:v instanceof String s?s:"";
        }
        public void set(String name,Object v){
            Object old=value(name);
            values.put(name,v);
            if(isA("ScreenGui")){
                if(name.equals("IgnoreGuiInset")){
                    if(Boolean.FALSE.equals(v))set("ScreenInsets",RbxEnumItem.get("ScreenInsets","CoreUISafeInsets"));
                    else if(text("ScreenInsets").equals("CoreUISafeInsets"))set("ScreenInsets",RbxEnumItem.get("ScreenInsets","DeviceSafeInsets"));
                }else if(name.equals("ScreenInsets")){
                    boolean ignore=!text("ScreenInsets").equals("CoreUISafeInsets");
                    if(bool("IgnoreGuiInset")!=ignore){values.put("IgnoreGuiInset",ignore);changed("IgnoreGuiInset");}
                }
            }
            if(Objects.equals(old,v))return;
            revision++;
            changed(name);
        }
        @Override protected void copyPropertiesTo(Instance i){
            GuiInstance g=(GuiInstance)i;
            g.values.putAll(values);
            g.sortFn=sortFn;
            if(isA("Path2D")) EditableAssets.copyPath(this,i);
        }
        @Override protected void remapReferences(Map<Instance,Instance> map){
            for(var en:new ArrayList<>(values.entrySet()))if(en.getValue() instanceof Instance x)values.put(en.getKey(),map.getOrDefault(x,x));
        }
        @Override protected void traceExtra(java.util.function.Consumer<Object> m){
            for(Object v:values.values()){
                if(v instanceof Instance i)m.accept(i.userdata(env));
                else if(v instanceof RbxContent c)c.luaTrace(m);
            }
            if(sortFn!=null)m.accept(sortFn);
            if(pageCurrent!=null)m.accept(pageCurrent.userdata(env));
            if(isA("Path2D")) EditableAssets.tracePath(this,m);
        }
        @Override protected void addedChild(Instance child){env.guiDirty=true;touchCanvas();}
        @Override protected void removedChild(Instance child){env.guiDirty=true;touchCanvas();}
        @Override protected void onWorldChanged(boolean inWorld){env.guiDirty=true;touchCanvas();if(GuiWorld.isWorld(this)){if(inWorld)env.worldGuis.add(this);else env.worldGuis.remove(this);env.guiRevision++;}}
    }

    static GuiInstance make(RbxEnv e,String name){
        return new GuiInstance(e,e.cls(name));
    }
    static GuiInstance g(Instance s){
        return (GuiInstance)s;
    }
    static Object lua(Object v){
        if(v instanceof RbxCFrame x)return x.toLua();if(v instanceof RbxColor3 x)return x.toLua();if(v instanceof RbxVector2 x)return x.toLua();if(v instanceof RbxUDim2 x)return x.toLua();if(v instanceof RbxUDim x)return x.toLua();if(v instanceof RbxRect x)return x.toLua();if(v instanceof RbxFont x)return x.toLua();if(v instanceof RbxEnumItem x)return x.toLua();if(v instanceof RbxColorSequence x)return x.toLua();if(v instanceof RbxNumberSequence x)return x.toLua();if(v instanceof RbxContent x)return x.toLua();return v;
    }
    static void prop(ClassDesc c,String name,String type,Object def,ClassDesc.Converter convert){
        defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>()).put(name,def);
        c.property(name,type,(e,s)->lua(g(s).value(name)),(e,s,v)->g(s).set(name,v),convert);
    }
    static void bool(ClassDesc c,String name,boolean def){
        prop(c,name,"bool",def,Conv.BOOL);
    }
    static void str(ClassDesc c,String name,String def,int limit){
        prop(c,name,"string",def,(e,p,v)->{String s=(String)Conv.STRING.convert(e,p,v);if(s.length()>limit)throw e.error("Unable to assign property %s. Content string is too long",p);return s;});
    }
    static void str(ClassDesc c,String name,String def){
        str(c,name,def,65536);
    }
    static void num(ClassDesc c,String name,double def){
        prop(c,name,"float",def,Conv.FLOAT);
    }
    static void color(ClassDesc c,String name,RbxColor3 def){
        prop(c,name,"Color3",def,PartClasses.COLOR3);
    }
    static void en(ClassDesc c,String name,String type,String def){
        prop(c,name,type,RbxEnumItem.get(type,def),PartClasses.enumConv(type));
    }
    static void udim2(ClassDesc c,String name,RbxUDim2 def){
        prop(c,name,"UDim2",def,(e,p,v)->{RbxUDim2 u=RbxUDim2.from(v);if(u==null)throw Conv.bad(e,p,"UDim2",v);return u;});
    }
    static void udim(ClassDesc c,String name,RbxUDim def){
        prop(c,name,"UDim",def,(e,p,v)->{RbxUDim u=RbxUDim.from(v);if(u==null)throw Conv.bad(e,p,"UDim",v);return u;});
    }
    static void cseq(ClassDesc c,String name,RbxColorSequence def){
        prop(c,name,"ColorSequence",def,(e,p,v)->{
            RbxColorSequence s=RbxColorSequence.from(v);
            if(s!=null)return s;
            RbxColor3 col=RbxColor3.from(v);
            if(col!=null)return new RbxColorSequence(col);
            throw Conv.bad(e,p,"ColorSequence",v);
        });
    }
    static void nseq(ClassDesc c,String name,RbxNumberSequence def){
        prop(c,name,"NumberSequence",def,(e,p,v)->{
            RbxNumberSequence s=RbxNumberSequence.from(v);
            if(s!=null)return s;
            if(v instanceof Double d)return new RbxNumberSequence(d.floatValue());
            throw Conv.bad(e,p,"NumberSequence",v);
        });
    }
    static void vec2(ClassDesc c,String name,RbxVector2 def){
        prop(c,name,"Vector2",def,(e,p,v)->{RbxVector2 u=RbxVector2.from(v);if(u==null)throw Conv.bad(e,p,"Vector2",v);return u;});
    }
    static void rect(ClassDesc c,String name,RbxRect def){
        prop(c,name,"Rect",def,(e,p,v)->{RbxRect u=RbxRect.from(v);if(u==null)throw Conv.bad(e,p,"Rect",v);return u;});
    }
    static void inst(ClassDesc c,String name,String cls){
        prop(c,name,cls,null,Conv.instance(cls));
    }
    static void brickMirror(ClassDesc c,String brickName,String colorName){
        defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>());
        c.property(brickName,"BrickColor",(e,s)->{
            Object v=g(s).value(colorName);
            RbxColor3 col=v instanceof RbxColor3 r?r:WHITE;
            return com.roblocraft.luau.env.types.RbxBrickColor.nearest(col).toLua();
        },(e,s,v)->{
            RbxColor3 col;
            if(v instanceof com.roblocraft.luau.env.types.RbxBrickColor b)col=b.color;
            else {
                com.roblocraft.luau.env.types.RbxBrickColor b=(com.roblocraft.luau.env.types.RbxBrickColor)PartClasses.BRICKCOLOR.convert(e,brickName,v);
                col=b.color;
            }
            g(s).set(colorName,col);
            s.changed(brickName);
        },PartClasses.BRICKCOLOR);
    }
    static void events(ClassDesc c,String... names){
        for(String n:names)c.event(n,s->s.event(n));
    }
    static void inheritDefaults(ClassDesc c){
        Map<String,Object> own=defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>());
        for(ClassDesc p=c.superclass;p!=null;p=p.superclass)defaults.getOrDefault(p.name,Map.of()).forEach(own::putIfAbsent);
    }
    static ClassDesc add(RbxEnv e,String name,String parent,boolean creatable){
        return e.register(new ClassDesc(name,e.cls(parent),creatable,false,x->make(x,name)));
    }

    static RbxFont fontFaceOf(Instance s){
        Object v=g(s).value("FontFace");
        if(v instanceof RbxFont f)return f;
        return GuiFonts.enumFont("Legacy");
    }

    static void storeFont(Instance s,RbxFont f){
        g(s).values.put("FontFace",f);
        g(s).revision++;
        s.changed("FontFace");
        s.changed("Font");
    }

    static RbxFont toFont(Object v){
        RbxFont f=RbxFont.from(v);
        if(f!=null)return f;
        RbxEnumItem i=v instanceof Double d?RbxEnumItem.byValue("Font",d.intValue()):RbxEnumItem.from(v);
        if(i!=null&&"Font".equals(i.enumName))return GuiFonts.enumFont(i.name);
        return null;
    }

    static void textProps(RbxEnv e,ClassDesc c,String textDef){
        defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>()).put("FontFace",GuiFonts.enumFont("Legacy"));
        c.derived("Font","Font",(x,s)->RbxEnumItem.get("Font",GuiFonts.fontToEnum(fontFaceOf(s))).toLua(),(x,s,v)->{
            if(v instanceof RbxFont f)storeFont(s,f);
            else {
                RbxFont f=toFont(v);
                if(f==null)throw Conv.bad(x,"Font","Font",v);
                storeFont(s,f);
            }
        },(x,p,v)->{RbxFont f=toFont(v);if(f==null)throw Conv.bad(x,p,"Font",v);return f;});
        c.property("FontFace","Font",(x,s)->fontFaceOf(s).toLua(),(x,s,v)->{
            if(v instanceof RbxFont f)storeFont(s,f);
            else {
                RbxFont f=toFont(v);
                if(f==null)throw Conv.bad(x,"FontFace","Font",v);
                storeFont(s,f);
            }
        },(x,p,v)->{RbxFont f=toFont(v);if(f==null)throw Conv.bad(x,p,"Font",v);return f;});
        c.property("FontSize","FontSize",(x,s)->RbxEnumItem.get("FontSize",GuiFonts.sizeToFontSize(((Double)g(s).value("TextSize")).floatValue())).toLua(),(x,s,v)->{
            double size;
            RbxEnumItem fi=RbxEnumItem.from(v);
            if(fi!=null&&"FontSize".equals(fi.enumName))size=GuiFonts.fontSizeToSize(fi.name);
            else if(v instanceof Double d){RbxEnumItem token=RbxEnumItem.byValue("FontSize",d.intValue());size=token!=null?GuiFonts.fontSizeToSize(token.name):d;}
            else throw Conv.bad(x,"FontSize","FontSize",v);
            g(s).set("TextSize",(double)(float)size);
            s.changed("FontSize");
        },(x,p,v)->{
            if(RbxEnumItem.from(v)instanceof RbxEnumItem fi&&"FontSize".equals(fi.enumName))return v;
            if(v instanceof Double)return v;
            throw Conv.bad(x,p,"FontSize",v);
        });
        str(c,"Text",textDef,65536);
        brickMirror(c,"TextColor","TextColor3");
        color(c,"TextColor3",TEXT_DARK);
        prop(c,"TextSize","float",8.0,(x,p,v)->Math.clamp((double)(long)(double)(Double)Conv.FLOAT.convert(x,p,v),1.0,100.0));
        num(c,"TextTransparency",0);
        color(c,"TextStrokeColor3",new RbxColor3(0,0,0));
        num(c,"TextStrokeTransparency",1);
        bool(c,"TextScaled",false);
        bool(c,"TextWrapped",false);
        en(c,"TextXAlignment","TextXAlignment","Center");
        en(c,"TextYAlignment","TextYAlignment","Center");
        en(c,"TextTruncate","TextTruncate","None");
        num(c,"LineHeight",1);
        prop(c,"MaxVisibleGraphemes","int",-1.0,Conv.INT);
        bool(c,"RichText",false);
        en(c,"TextDirection","TextDirection","Auto");
        str(c,"OpenTypeFeatures","",256);
        c.alias("TextWrap","TextWrapped");
        c.readonly("TextBounds","Vector2",(x,s)->{
            if(!x.client)return RbxVector2.ZERO.toLua();
            GuiLayout.ensure(x,s);
            return new RbxVector2((float)g(s).textW,(float)g(s).textH).toLua();
        });
        c.readonly("TextFits","bool",(x,s)->{
            if(!x.client)return false;
            GuiLayout.ensure(x,s);
            GuiInstance gi=g(s);
            if(gi.text("Text").isEmpty()||gi.bool("TextScaled"))return true;
            if(gi.absW<=0&&gi.absH<=0)return false;
            return gi.textW<=gi.absW+0.5&&gi.textH<=gi.absH+0.5;
        });
        c.readonly("ContentText","string",(x,s)->{
            if(x.client){
                GuiLayout.ensure(x,s);
                if(!g(s).contentText.isEmpty())return g(s).contentText;
            }
            return g(s).bool("RichText")?com.roblocraft.luau.env.GuiMarkup.plain(g(s).text("Text")):g(s).text("Text");
        });
        if(!c.name.equals("TextBox"))c.readonly("LocalizedText","string",(x,s)->s.parent()==null&&g(s).text("Text").equals(textDef)?"":g(s).text("Text"));
    }

    static void imageProps(RbxEnv e,ClassDesc c){
        str(c,"Image","",65536);
        color(c,"ImageColor3",WHITE);
        num(c,"ImageTransparency",0);
        vec2(c,"ImageRectOffset",RbxVector2.ZERO);
        vec2(c,"ImageRectSize",RbxVector2.ZERO);
        en(c,"ScaleType","ScaleType","Stretch");
        rect(c,"SliceCenter",new RbxRect(0,0,0,0));
        num(c,"SliceScale",1);
        udim2(c,"TileSize",new RbxUDim2(1,0,1,0));
        en(c,"ResampleMode","ResamplerMode","Default");
        prop(c,"ImageContent","Content",RbxContent.none(),(env,name,value)->{
            RbxContent content=RbxContent.from(value);
            if(content!=null)return content;
            if(value instanceof String text){
                if(text.isEmpty())return RbxContent.none();
                return new RbxContent(RbxEnumItem.get("ContentSourceType","Uri"),text,null);
            }
            throw Conv.bad(env,name,"Content",value);
        });
        c.readonly("IsLoaded","bool",(x,s)->x.client&&g(s).imgLoaded);
    }

    public static void register(RbxEnv e){
        ClassDesc inst=e.cls("Instance");
        ClassDesc guiBase=e.register(new ClassDesc("GuiBase",inst,false,false,null));
        ClassDesc guiBase2d=e.register(new ClassDesc("GuiBase2d",guiBase,false,false,null));
        bool(guiBase2d,"AutoLocalize",true);
        prop(guiBase2d,"RootLocalizationTable","Instance",null,Conv.instance(null));
        en(guiBase2d,"SelectionBehaviorDown","SelectionBehavior","Escape");
        en(guiBase2d,"SelectionBehaviorUp","SelectionBehavior","Escape");
        en(guiBase2d,"SelectionBehaviorLeft","SelectionBehavior","Escape");
        en(guiBase2d,"SelectionBehaviorRight","SelectionBehavior","Escape");
        bool(guiBase2d,"SelectionGroup",false);
        guiBase2d.readonly("GuiState","GuiState",(x,s)->RbxEnumItem.get("GuiState","Idle").toLua());
        guiBase2d.readonly("AbsolutePosition","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                return new RbxVector2((float)gi.absX,(float)(gi.absY-GuiWorld.insetOf(gi))).toLua();
            }
            return RbxVector2.ZERO.toLua();
        });
        guiBase2d.readonly("AbsoluteSize","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                if(gi.absW>0||gi.absH>0)return new RbxVector2((float)gi.absW,(float)gi.absH).toLua();
            }
            if(s instanceof GuiInstance gi){
                if(gi.isA("SurfaceGuiBase")){
                    Object cs=gi.value("CanvasSize");
                    return cs instanceof RbxVector2 v?v.toLua():new RbxVector2(800,600).toLua();
                }
                if(gi.isA("LayerCollector")&&!gi.isA("BillboardGui"))return (x.view==null||!gi.inDataModel()?new RbxVector2(800,600):x.view.viewport()).toLua();
            }
            return RbxVector2.ZERO.toLua();
        });
        guiBase2d.readonly("AbsoluteRotation","float",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                return (double)(float)gi.absRot;
            }
            return 0.0;
        });
        ClassDesc layer=e.register(new ClassDesc("LayerCollector",guiBase2d,false,false,null));
        bool(layer,"Enabled",true);
        bool(layer,"ResetOnSpawn",true);
        en(layer,"ZIndexBehavior","ZIndexBehavior","Global");
        layer.method("GetGuiObjectsAtPosition",(x,s,a)->atPosition(x,s,a));
        ClassDesc screen=add(e,"ScreenGui","LayerCollector",true);
        prop(screen,"DisplayOrder","int",0.0,Conv.INT);
        bool(screen,"IgnoreGuiInset",false);
        en(screen,"ScreenInsets","ScreenInsets","CoreUISafeInsets");
        bool(screen,"ClipToDeviceSafeArea",true);
        en(screen,"SafeAreaCompatibility","SafeAreaCompatibility","FullscreenExtension");
        inheritDefaults(screen);
        ClassDesc billboard=add(e,"BillboardGui","LayerCollector",true);
        bool(billboard,"Active",false);
        inst(billboard,"Adornee","Instance");
        bool(billboard,"AlwaysOnTop",false);
        num(billboard,"Brightness",1);
        bool(billboard,"ClipsDescendants",false);
        num(billboard,"DistanceStep",0);
        num(billboard,"DistanceLowerLimit",0);
        num(billboard,"DistanceUpperLimit",-1);
        prop(billboard,"ExtentsOffset","Vector3",new LuaVector(0f,0f,0f),Conv.VECTOR3);
        prop(billboard,"ExtentsOffsetWorldSpace","Vector3",new LuaVector(0f,0f,0f),Conv.VECTOR3);
        num(billboard,"LightInfluence",0);
        num(billboard,"MaxDistance",Double.POSITIVE_INFINITY);
        inst(billboard,"PlayerToHideFrom","Instance");
        udim2(billboard,"Size",RbxUDim2.ZERO);
        vec2(billboard,"SizeOffset",RbxVector2.ZERO);
        prop(billboard,"StudsOffset","Vector3",new LuaVector(0f,0f,0f),Conv.VECTOR3);
        prop(billboard,"StudsOffsetWorldSpace","Vector3",new LuaVector(0f,0f,0f),Conv.VECTOR3);
        billboard.readonly("CurrentDistance","float",(x,s)->x.client&&s instanceof GuiInstance gi?(double)(float)gi.wD:0.0);
        inheritDefaults(billboard);
        ClassDesc surfaceBase=e.register(new ClassDesc("SurfaceGuiBase",layer,false,false,null));
        bool(surfaceBase,"Active",true);
        inst(surfaceBase,"Adornee","Instance");
        en(surfaceBase,"Face","NormalId","Front");
        vec2(surfaceBase,"CanvasSize",new RbxVector2(800,600));
        ClassDesc surface=add(e,"SurfaceGui","SurfaceGuiBase",true);
        bool(surface,"AlwaysOnTop",false);
        num(surface,"Brightness",1);
        vec2(surface,"CanvasSize",new RbxVector2(800,600));
        bool(surface,"ClipsDescendants",false);
        num(surface,"LightInfluence",0);
        num(surface,"MaxDistance",0);
        num(surface,"PixelsPerStud",50);
        en(surface,"Shape","SurfaceGuiShape","Flat");
        en(surface,"SizingMode","SurfaceGuiSizingMode","FixedSize");
        num(surface,"ToolPunchThroughDistance",0);
        num(surface,"ZOffset",0);
        inheritDefaults(surface);
        ClassDesc obj=e.register(new ClassDesc("GuiObject",guiBase2d,false,false,null));
        bool(obj,"Active",false);
        prop(obj,"AnchorPoint","Vector2",RbxVector2.ZERO,(x,p,v)->{RbxVector2 u=RbxVector2.from(v);if(u==null)throw Conv.bad(x,p,"Vector2",v);return new RbxVector2(Math.clamp(u.x,0f,1f),Math.clamp(u.y,0f,1f));});
        en(obj,"AutomaticSize","AutomaticSize","None");
        color(obj,"BackgroundColor3",BG_GREY);
        brickMirror(obj,"BackgroundColor","BackgroundColor3");
        num(obj,"BackgroundTransparency",0);
        color(obj,"BorderColor3",BORDER_DARK);
        brickMirror(obj,"BorderColor","BorderColor3");
        en(obj,"BorderMode","BorderMode","Outline");
        prop(obj,"BorderSizePixel","int",1.0,(x,p,v)->Math.max(0.0,(Double)Conv.INT.convert(x,p,v)));
        bool(obj,"ClipsDescendants",false);
        bool(obj,"Draggable",false);
        bool(obj,"Interactable",true);
        prop(obj,"LayoutOrder","int",0.0,Conv.INT);
        inst(obj,"NextSelectionDown","GuiObject");
        inst(obj,"NextSelectionLeft","GuiObject");
        inst(obj,"NextSelectionRight","GuiObject");
        inst(obj,"NextSelectionUp","GuiObject");
        udim2(obj,"Position",RbxUDim2.ZERO);
        num(obj,"Rotation",0);
        bool(obj,"Selectable",false);
        en(obj,"InputSink","InputSink","None");
        inst(obj,"SelectionImageObject","GuiObject");
        prop(obj,"SelectionOrder","int",0.0,Conv.INT);
        udim2(obj,"Size",RbxUDim2.ZERO);
        en(obj,"SizeConstraint","SizeConstraint","RelativeXY");
        obj.property("Transparency","float",(x,s)->g(s).value("BackgroundTransparency"),(x,s,v)->{
            Object c=Conv.FLOAT.convert(x,"Transparency",v);
            g(s).values.put("BackgroundTransparency",c);
            g(s).revision++;
            s.changed("BackgroundTransparency");
            s.changed("Transparency");
        },Conv.FLOAT);
        bool(obj,"Visible",true);
        prop(obj,"ZIndex","int",1.0,Conv.INT);
        obj.method("TweenPosition",(x,s,a)->tweenOne(x,s,a,"Position"));
        obj.method("TweenSize",(x,s,a)->tweenOne(x,s,a,"Size"));
        obj.method("TweenSizeAndPosition",(x,s,a)->tweenBoth(x,s,a));
        events(obj,"InputBegan","InputChanged","InputEnded","MouseEnter","MouseLeave","MouseMoved","MouseWheelForward","MouseWheelBackward","SelectionGained","SelectionLost","DragBegin","DragStopped");
        ClassDesc label=e.register(new ClassDesc("GuiLabel",obj,false,false,null));
        ClassDesc frame=add(e,"Frame","GuiObject",true);
        en(frame,"Style","FrameStyle","Custom");
        inheritDefaults(frame);
        ClassDesc button=e.register(new ClassDesc("GuiButton",obj,false,false,null));
        bool(button,"Active",true);
        defaults.get("GuiButton").put("Selectable",Boolean.TRUE);
        defaults.get("GuiButton").put("InputSink",RbxEnumItem.get("InputSink","Activate"));
        bool(button,"AutoButtonColor",true);
        bool(button,"Modal",false);
        bool(button,"Selected",false);
        en(button,"Style","ButtonStyle","Custom");
        events(button,"Activated","MouseButton1Click","MouseButton1Down","MouseButton1Up","MouseButton2Click","MouseButton2Down","MouseButton2Up");
        ClassDesc textLabel=add(e,"TextLabel","GuiLabel",true);
        textProps(e,textLabel,"Label");
        inheritDefaults(textLabel);
        ClassDesc textButton=add(e,"TextButton","GuiButton",true);
        textProps(e,textButton,"Button");
        inheritDefaults(textButton);
        ClassDesc textBox=add(e,"TextBox","GuiObject",true);
        textProps(e,textBox,"TextBox");
        bool(textBox,"Active",true);
        defaults.get("TextBox").put("InputSink",RbxEnumItem.get("InputSink","Activate"));
        defaults.get("TextBox").put("Selectable",Boolean.TRUE);
        bool(textBox,"ClearTextOnFocus",true);
        bool(textBox,"MultiLine",false);
        str(textBox,"PlaceholderText","",65536);
        color(textBox,"PlaceholderColor3",PLACEHOLDER);
        bool(textBox,"TextEditable",true);
        prop(textBox,"CursorPosition","int",1.0,Conv.INT);
        prop(textBox,"SelectionStart","int",-1.0,Conv.INT);
        bool(textBox,"ShowNativeInput",true);
        textBox.method("CaptureFocus",(x,s,a)->{focusBox(x,(GuiInstance)s,false,null);return 0;}).method("ReleaseFocus",(x,s,a)->{boolean submitted=false;Object v=a.get(1);if(v instanceof Boolean b)submitted=b;releaseBox(x,submitted,null);return 0;}).method("IsFocused",(x,s,a)->{GuiInstance f=focusedBox(x);a.L.lua_pushboolean(f==s);return 1;});
        events(textBox,"Focused","FocusLost","ReturnPressedFromOnScreenKeyboard");
        inheritDefaults(textBox);
        ClassDesc imageLabel=add(e,"ImageLabel","GuiLabel",true);
        imageProps(e,imageLabel);
        inheritDefaults(imageLabel);
        ClassDesc imageButton=add(e,"ImageButton","GuiButton",true);
        imageProps(e,imageButton);
        str(imageButton,"HoverImage","",65536);
        str(imageButton,"PressedImage","",65536);
        inheritDefaults(imageButton);
        ClassDesc scroll=add(e,"ScrollingFrame","GuiObject",true);
        defaults.computeIfAbsent("ScrollingFrame",k->new LinkedHashMap<>()).put("ClipsDescendants",true);
        scroll.readonly("AbsoluteCanvasSize","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                return new RbxVector2((float)gi.canW,(float)gi.canH).toLua();
            }
            return RbxVector2.ZERO.toLua();
        });
        scroll.readonly("AbsoluteWindowSize","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                return new RbxVector2((float)gi.winW,(float)gi.winH).toLua();
            }
            return RbxVector2.ZERO.toLua();
        });
        en(scroll,"AutomaticCanvasSize","AutomaticSize","None");
        str(scroll,"BottomImage","rbxasset://textures/ui/Scroll/scroll-bottom.png",512);
        defaults.computeIfAbsent(scroll.name,k->new LinkedHashMap<>()).put("CanvasPosition",RbxVector2.ZERO);
        scroll.property("CanvasPosition","Vector2",(x,s)->lua(g(s).value("CanvasPosition")),(x,s,v)->{
            RbxVector2 u=v instanceof RbxVector2 r?r:RbxVector2.from(v);
            if(u==null)throw Conv.bad(x,"CanvasPosition","Vector2",v);
            if(x.client&&s instanceof GuiInstance gi&&x.view!=null){
                GuiLayout.ensure(x,s);
                u=new RbxVector2((float)clampCanvas(gi,true,u.x),(float)clampCanvas(gi,false,u.y));
            } else {
                if(u.x<0||u.y<0)u=new RbxVector2(Math.max(0,u.x),Math.max(0,u.y));
            }
            g(s).set("CanvasPosition",u);
        },(ex,p,v)->{
            RbxVector2 u=RbxVector2.from(v);
            if(u==null)throw Conv.bad(ex,p,"Vector2",v);
            return u;
        });
        udim2(scroll,"CanvasSize",new RbxUDim2(0,0,2,0));
        en(scroll,"ElasticBehavior","ElasticBehavior","WhenScrollable");
        en(scroll,"HorizontalScrollBarInset","ScrollBarInset","None");
        str(scroll,"MidImage","rbxasset://textures/ui/Scroll/scroll-middle.png",512);
        color(scroll,"ScrollBarImageColor3",WHITE);
        num(scroll,"ScrollBarImageTransparency",0);
        prop(scroll,"ScrollBarThickness","int",12.0,Conv.INT);
        en(scroll,"ScrollingDirection","ScrollingDirection","XY");
        bool(scroll,"ScrollingEnabled",true);
        str(scroll,"TopImage","rbxasset://textures/ui/Scroll/scroll-top.png",512);
        en(scroll,"VerticalScrollBarInset","ScrollBarInset","None");
        en(scroll,"VerticalScrollBarPosition","VerticalScrollBarPosition","Right");
        scroll.method("GetScrollVelocity",(x,s,a)->{a.L.pushvalueRaw(RbxVector2.ZERO.toLua());return 1;});
        scroll.method("ScrollToTop",(x,s,a)->{if(s instanceof GuiInstance gi)setCanvas(x,gi,0,0);return 0;}).method("ScrollToTopIfNecessary",(x,s,a)->{if(s instanceof GuiInstance gi)setCanvas(x,gi,0,0);return 0;}).method("ResetScrollVelocity",(x,s,a)->0).method("ClearInertialScrolling",(x,s,a)->0);
        inheritDefaults(scroll);
        ClassDesc viewport=add(e,"ViewportFrame","GuiObject",true);
        color(viewport,"Ambient",new RbxColor3(.784314f,.784314f,.784314f));
        inst(viewport,"CurrentCamera","Camera");
        color(viewport,"ImageColor3",WHITE);
        num(viewport,"ImageTransparency",0);
        color(viewport,"LightColor",new RbxColor3(.54902f,.54902f,.54902f));
        prop(viewport,"LightDirection","Vector3",new LuaVector(-1f,-1f,-1f),Conv.VECTOR3);
        inheritDefaults(viewport);
        ClassDesc canvas=add(e,"CanvasGroup","GuiObject",true);
        color(canvas,"GroupColor3",WHITE);
        num(canvas,"GroupTransparency",0);
        defaults.get("CanvasGroup").put("ClipsDescendants",Boolean.TRUE);
        inheritDefaults(canvas);
        defaults.get("ScrollingFrame").put("Selectable",Boolean.TRUE);
        defaults.get("ScrollingFrame").put("SelectionGroup",Boolean.TRUE);
        ClassDesc uiBase=e.register(new ClassDesc("UIBase",inst,false,false,null));
        e.register(new ClassDesc("UIComponent",uiBase,false,false,null));
        e.register(new ClassDesc("UIConstraint",e.cls("UIComponent"),false,false,null));
        e.register(new ClassDesc("UILayout",e.cls("UIComponent"),false,false,null));
        ClassDesc grid=e.register(new ClassDesc("UIGridStyleLayout",e.cls("UILayout"),false,false,null));
        en(grid,"FillDirection","FillDirection","Horizontal");
        en(grid,"HorizontalAlignment","HorizontalAlignment","Center");
        en(grid,"SortOrder","SortOrder","LayoutOrder");
        en(grid,"VerticalAlignment","VerticalAlignment","Top");
        grid.readonly("AbsoluteContentSize","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                return new RbxVector2((float)gi.contentW,(float)gi.contentH).toLua();
            }
            return RbxVector2.ZERO.toLua();
        });
        grid.method("ApplyLayout",(x,s,a)->{x.guiDirty=true;if(s instanceof GuiInstance gi)gi.touchCanvas();return 0;});
        grid.method("SetCustomSortFunction",(x,s,a)->{
            Object f=a.get(1);
            if(f!=null&&!(f instanceof Closure))throw a.fail("Unable to cast %s to function",RbxEnv.typeName(a.L,f));
            g(s).sortFn=f;
            return 0;
        });
        ClassDesc list=add(e,"UIListLayout","UIGridStyleLayout",true);
        en(list,"HorizontalFlex","UIFlexAlignment","None");
        en(list,"ItemLineAlignment","ItemLineAlignment","Automatic");
        udim(list,"Padding",RbxUDim.ZERO);
        en(list,"VerticalFlex","UIFlexAlignment","None");
        bool(list,"Wraps",false);
        gridDefaults(list,"Vertical","Left","Name","Top");
        ClassDesc gridL=add(e,"UIGridLayout","UIGridStyleLayout",true);
        udim2(gridL,"CellPadding",new RbxUDim2(0,5,0,5));
        udim2(gridL,"CellSize",new RbxUDim2(0,100,0,100));
        prop(gridL,"FillDirectionMaxCells","int",0.0,Conv.INT);
        en(gridL,"StartCorner","StartCorner","TopLeft");
        gridL.readonly("AbsoluteCellCount","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                return new RbxVector2((float)gi.cellCols,(float)gi.cellRows).toLua();
            }
            return RbxVector2.ZERO.toLua();
        });
        gridL.readonly("AbsoluteCellSize","Vector2",(x,s)->{
            if(x.client&&s instanceof GuiInstance gi){
                GuiLayout.ensure(x,s);
                if(gi.cellW>0||gi.cellH>0)return new RbxVector2((float)gi.cellW,(float)gi.cellH).toLua();
            }
            if(s instanceof GuiInstance gi&&gi.value("CellSize") instanceof RbxUDim2 cs)return new RbxVector2(cs.x.offset,cs.y.offset).toLua();
            return RbxVector2.ZERO.toLua();
        });
        gridDefaults(gridL,"Horizontal","Left","Name","Top");
        ClassDesc page=add(e,"UIPageLayout","UIGridStyleLayout",true);
        bool(page,"Animated",true);
        bool(page,"Circular",false);
        en(page,"EasingDirection","EasingDirection","Out");
        en(page,"EasingStyle","EasingStyle","Back");
        bool(page,"GamepadInputEnabled",true);
        udim(page,"Padding",RbxUDim.ZERO);
        bool(page,"ScrollWheelInputEnabled",true);
        bool(page,"TouchInputEnabled",true);
        num(page,"TweenTime",1);
        page.readonly("CurrentPage","GuiObject",(x,s)->{
            if(s instanceof GuiInstance gi){
                if(x.client)GuiLayout.ensure(x,s);
                if(gi.pageCurrent!=null&&!gi.pageCurrent.destroyed())return Classes.ud(x,gi.pageCurrent);
            }
            return null;
        });
        page.method("Next",(x,s,a)->{GuiLayout.pageStep(x,g(s),1);return 0;});
        page.method("Previous",(x,s,a)->{GuiLayout.pageStep(x,g(s),-1);return 0;});
        page.method("JumpTo",(x,s,a)->{GuiLayout.pageJump(x,g(s),a.optInstance(1));return 0;});
        page.method("JumpToIndex",(x,s,a)->{GuiLayout.pageJumpIndex(x,g(s),(int)a.number(1));return 0;});
        events(page,"PageEnter","PageLeave","Stopped");
        gridDefaults(page,"Horizontal","Left","Name","Top");
        ClassDesc table=add(e,"UITableLayout","UIGridStyleLayout",true);
        bool(table,"FillEmptySpaceColumns",false);
        bool(table,"FillEmptySpaceRows",false);
        en(table,"MajorAxis","TableMajorAxis","RowMajor");
        udim2(table,"Padding",RbxUDim2.ZERO);
        gridDefaults(table,"Vertical","Left","Name","Top");
        ClassDesc padding=add(e,"UIPadding","UIComponent",true);
        udim(padding,"PaddingBottom",RbxUDim.ZERO);
        udim(padding,"PaddingLeft",RbxUDim.ZERO);
        udim(padding,"PaddingRight",RbxUDim.ZERO);
        udim(padding,"PaddingTop",RbxUDim.ZERO);
        inheritDefaults(padding);
        ClassDesc corner=add(e,"UICorner","UIComponent",true);
        udim(corner,"BottomLeftRadius",new RbxUDim(0,8));
        udim(corner,"BottomRightRadius",new RbxUDim(0,8));
        udim(corner,"TopLeftRadius",new RbxUDim(0,8));
        udim(corner,"TopRightRadius",new RbxUDim(0,8));
        corner.property("CornerRadius","UDim",(x,s)->lua(g(s).value("TopLeftRadius")),(x,s,v)->{
            RbxUDim u=v instanceof RbxUDim r?r:RbxUDim.from(v);
            if(u==null)throw Conv.bad(x,"CornerRadius","UDim",v);
            g(s).set("TopLeftRadius",u);
            g(s).set("TopRightRadius",u);
            g(s).set("BottomLeftRadius",u);
            g(s).set("BottomRightRadius",u);
            s.changed("CornerRadius");
        },(ex,p,v)->{RbxUDim u=RbxUDim.from(v);if(u==null)throw Conv.bad(ex,p,"UDim",v);return u;});
        inheritDefaults(corner);
        ClassDesc stroke=add(e,"UIStroke","UIComponent",true);
        en(stroke,"ApplyStrokeMode","ApplyStrokeMode","Contextual");
        udim(stroke,"BorderOffset",RbxUDim.ZERO);
        en(stroke,"BorderStrokePosition","BorderStrokePosition","Outer");
        color(stroke,"Color",new RbxColor3(0,0,0));
        bool(stroke,"Enabled",true);
        en(stroke,"LineJoinMode","LineJoinMode","Round");
        en(stroke,"StrokeSizingMode","StrokeSizingMode","FixedSize");
        num(stroke,"Thickness",1);
        num(stroke,"Transparency",0);
        prop(stroke,"ZIndex","int",1.0,Conv.INT);
        inheritDefaults(stroke);
        ClassDesc gradient=add(e,"UIGradient","UIComponent",true);
        cseq(gradient,"Color",new RbxColorSequence(WHITE));
        bool(gradient,"Enabled",true);
        vec2(gradient,"Offset",RbxVector2.ZERO);
        num(gradient,"Rotation",0);
        num(gradient,"Scale",1);
        en(gradient,"TileMode","GradientTileMode","Clamp");
        nseq(gradient,"Transparency",new RbxNumberSequence(0));
        en(gradient,"Type","GradientType","Linear");
        inheritDefaults(gradient);
        ClassDesc aspect=add(e,"UIAspectRatioConstraint","UIConstraint",true);
        prop(aspect,"AspectRatio","float",1.0,(x,p,v)->{double r=(Double)Conv.FLOAT.convert(x,p,v);if(!(r>0))throw x.error("UIAspectRatioConstraint.AspectRatio set to a non-positive value. Value must be a positive.");return r;});
        en(aspect,"AspectType","AspectType","FitWithinMaxSize");
        en(aspect,"DominantAxis","DominantAxis","Width");
        inheritDefaults(aspect);
        ClassDesc sizeC=add(e,"UISizeConstraint","UIConstraint",true);
        vec2(sizeC,"MaxSize",new RbxVector2(Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY));
        vec2(sizeC,"MinSize",RbxVector2.ZERO);
        inheritDefaults(sizeC);
        ClassDesc textC=add(e,"UITextSizeConstraint","UIConstraint",true);
        prop(textC,"MaxTextSize","int",100.0,Conv.INT);
        prop(textC,"MinTextSize","int",1.0,Conv.INT);
        inheritDefaults(textC);
        ClassDesc uiScale=add(e,"UIScale","UIComponent",true);
        prop(uiScale,"Scale","float",1.0,(x,p,v)->Math.max(1.0000000116860974e-07,(Double)Conv.FLOAT.convert(x,p,v)));
        inheritDefaults(uiScale);
        ClassDesc flex=add(e,"UIFlexItem","UIComponent",true);
        en(flex,"FlexMode","UIFlexMode","None");
        num(flex,"GrowRatio",0);
        en(flex,"ItemLineAlignment","ItemLineAlignment","Automatic");
        num(flex,"ShrinkRatio",0);
        inheritDefaults(flex);
    }

    static void gridDefaults(ClassDesc c,String fill,String h,String sort,String v){
        Map<String,Object> d=defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>());
        d.put("FillDirection",RbxEnumItem.get("FillDirection",fill));
        d.put("HorizontalAlignment",RbxEnumItem.get("HorizontalAlignment",h));
        d.put("SortOrder",RbxEnumItem.get("SortOrder",sort));
        d.put("VerticalAlignment",RbxEnumItem.get("VerticalAlignment",v));
        inheritDefaults(c);
    }

    static void services(RbxEnv e){
        ClassDesc svc=e.cls("Instance");
        ClassDesc gui=e.register(new ClassDesc("GuiService",svc,false,true,x->new ServiceInstance(x,x.cls("GuiService"))));
        gui.property("SelectedObject","GuiObject",(x,s)->Classes.ud(x,selected),(x,s,v)->{selected=(Instance)v;s.changed("SelectedObject");},Conv.instance("GuiObject"));
        gui.method("GetGuiInset",(x,s,a)->{a.push(new RbxVector2(0,x.guiInset).toLua());a.push(RbxVector2.ZERO.toLua());return 2;});
        gui.readonly("TopbarInset","Rect",(x,s)->topbarInset(x).toLua());
        gui.readonly("MenuIsOpen","bool",(x,s)->x.view!=null&&x.view.menuOpen());
        gui.readonly("PreferredTransparency","float",(x,s)->x.view==null?1.0:x.view.preferredTransparency());
        gui.method("IsTenFootInterface",(x,s,a)->{a.push(false);return 1;});
        gui.method("GetInsetArea",(x,s,a)->{
            a.need(1);
            if(x.view==null)return a.push(new RbxRect(0,0,800,600).toLua());
            RbxVector2 vp=x.view.viewport();
            RbxEnumItem mode=RbxEnumItem.from(a.get(1));
            boolean core=mode!=null&&mode.name.equals("CoreUISafeInsets");
            return a.push((core?new RbxRect(0,0,vp.x,vp.y-x.guiInset):new RbxRect(0,-x.guiInset,vp.x,vp.y-x.guiInset)).toLua());
        });
        gui.method("GetGameplayPausedNotificationEnabled",(x,s,a)->a.push(!Boolean.FALSE.equals(s.gen.get("PausedNotification"))));
        gui.method("SetGameplayPausedNotificationEnabled",(x,s,a)->{s.gen.put("PausedNotification",a.bool(1,true));return 0;});
        gui.method("GetInspectMenuEnabled",(x,s,a)->a.push(!Boolean.FALSE.equals(s.gen.get("InspectMenu"))));
        gui.method("SetInspectMenuEnabled",(x,s,a)->{s.gen.put("InspectMenu",a.bool(1,true));return 0;});
    }

    public static RbxRect topbarInset(RbxEnv e){
        return e.view==null?new RbxRect(0,0,0,0):e.view.topbarInset(e.guiInset);
    }

    static void syncInsets(RbxEnv e){
        Instance service=e.service("GuiService");
        RbxRect rect=topbarInset(e);
        Object previous=service.gen.put("TopbarInset",rect);
        if(!rect.equals(previous)){e.guiDirty=true;service.changed("TopbarInset",false);}
        boolean open=e.view.menuOpen();
        Object previousOpen=service.gen.put("MenuIsOpen",open);
        if(!Boolean.valueOf(open).equals(previousOpen))service.changed("MenuIsOpen",false);
    }

    static Instance selected;

    public static final class GuiState {
        public final ArrayList<GuiInstance> hovered=new ArrayList<>();
        public GuiInstance press1;
        public GuiInstance press2;
        public boolean pressSink1,pressSink2;
        public GuiInstance lastTarget1,lastTarget2;
        public double lastTime1,lastTime2;
        public int click1,click2;
        public GuiInstance focusedBox;
        public GuiInstance scrollDrag;
        public boolean scrollDragH;
        public double scrollGrabPos;
        public double scrollStartCanvas;
        public GuiInstance dragWin;
        public double dragStartFullX,dragStartFullY;
        public RbxUDim2 dragStartPos;
    }

    static final java.util.WeakHashMap<RbxEnv,GuiState> guiStates=new java.util.WeakHashMap<>();

    static void forget(RbxEnv e){
        synchronized(guiStates){guiStates.remove(e);}
        synchronized(playerProps){playerProps.keySet().removeIf(i->i.env==e);}
    }

    public static GuiState guiState(RbxEnv e){
        synchronized(guiStates){
            GuiState st=guiStates.get(e);
            if(st==null){
                st=new GuiState();
                guiStates.put(e,st);
            }
            return st;
        }
    }

    public static GuiInstance focusedBox(RbxEnv e){
        GuiState st;
        synchronized(guiStates){st=guiStates.get(e);}
        return st==null?null:st.focusedBox;
    }

    static boolean containsIdent(java.util.List<GuiInstance> l,GuiInstance g){
        for(GuiInstance x:l)if(x==g)return true;
        return false;
    }

    static boolean isButtonLike(GuiInstance g){
        return g.isA("GuiButton")||g.isA("TextBox");
    }

    static GuiInstance firstButton(java.util.List<GuiInstance> list){
        for(GuiInstance g:list)if(g.isA("GuiButton"))return g;
        return null;
    }

    static GuiInstance firstButtonLike(java.util.List<GuiInstance> list){
        for(GuiInstance g:list)if(isButtonLike(g))return g;
        return null;
    }

    static boolean sinks(java.util.List<GuiInstance> list){
        for(GuiInstance g:list)if(g.isA("GuiButton")||g.isA("TextBox")||g.bool("Active"))return true;
        return false;
    }

    static void walk(RbxEnv e,java.util.List<GuiInstance> list,InputObject gobj,String name){
        for(GuiInstance g:list){
            fireInput(g,name,inputFor(e,g,gobj));
            if(isButtonLike(g))break;
        }
    }

    public static ArrayList<GuiInstance> underAll(RbxEnv e,double px,double py){
        e.guiCanvas.clear();
        e.guiActiveCanvas=false;
        ArrayList<GuiInstance> out=GuiLayout.under(e,px,py);
        GuiWorld.under(e,px,py,out);
        return out;
    }

    static ArrayList<GuiInstance> atAll(RbxEnv e,double px,double py){
        e.guiCanvas.clear();
        e.guiActiveCanvas=false;
        ArrayList<GuiInstance> out=GuiLayout.at(e,px,py);
        GuiWorld.at(e,px,py,out);
        return out;
    }

    static GuiInstance topAll(RbxEnv e,double px,double py,boolean wheel){
        GuiInstance g=GuiLayout.topInput(e,px,py,wheel);
        return g!=null?g:GuiWorld.topInput(e,px,py,wheel);
    }

    static double[] pointerFor(RbxEnv e,GuiInstance g,double px,double py){
        double[] c=e.guiCanvas.get(g);
        return c!=null?c:new double[]{px,py};
    }

    static InputObject inputFor(RbxEnv e,GuiInstance g,InputObject obj){
        double[] c=e.guiCanvas.get(g);
        if(c==null)return obj;
        InputObject cp=(InputObject)e.create("InputObject");
        cp.key=obj.key;
        cp.kind=obj.kind;
        cp.state=obj.state;
        cp.position=new com.roblocraft.luau.vm.LuaVector((float)c[0],(float)c[1],(float)obj.position.z);
        cp.delta=obj.delta;
        return cp;
    }

    public static double[] canvasXY(RbxEnv e,GuiInstance g,double fx,double fy){
        GuiInstance root=GuiWorld.collectorOf(g);
        if(root!=null&&GuiWorld.isWorld(root)){
            double[] p=GuiWorld.canvasPoint(e,root,fx,fy);
            if(p!=null)return p;
        }
        return new double[]{fx,fy};
    }

    static InputObject inputAt(RbxEnv e,GuiInstance g,InputObject obj,double px,double py){
        double[] c=canvasXY(e,g,px,py);
        InputObject cp=(InputObject)e.create("InputObject");
        cp.key=obj.key;
        cp.kind=obj.kind;
        cp.state=obj.state;
        cp.position=new com.roblocraft.luau.vm.LuaVector((float)c[0],(float)c[1],(float)obj.position.z);
        cp.delta=obj.delta;
        return cp;
    }

    static boolean mouseFree(RbxEnv e){
        return e.view==null||e.view.cursorFree();
    }

    public static boolean hoverHasButton(RbxEnv e){
        GuiState st;
        synchronized(guiStates){st=guiStates.get(e);}
        if(st==null)return false;
        for(GuiInstance g:new ArrayList<>(st.hovered))if(!g.destroyed()&&g.isA("GuiButton"))return true;
        return false;
    }

    public static boolean isHovered(RbxEnv e,GuiInstance g){
        GuiState st;
        synchronized(guiStates){st=guiStates.get(e);}
        if(st==null||g==null)return false;
        return containsIdent(st.hovered,g);
    }

    public static int buttonState(RbxEnv e){
        GuiState st;
        synchronized(guiStates){st=guiStates.get(e);}
        if(st==null)return 0;
        int h=System.identityHashCode(st.press1)*31+System.identityHashCode(st.press2);
        for(int i=0;i<st.hovered.size();i++){GuiInstance g=st.hovered.get(i);if(g.button)h=h*31+System.identityHashCode(g);}
        return h;
    }

    public static boolean isPressed(RbxEnv e,GuiInstance g){
        GuiState st;
        synchronized(guiStates){st=guiStates.get(e);}
        if(st==null||g==null)return false;
        return st.press1==g||st.press2==g;
    }

    private static RbxEnv modalEnv;
    private static int modalRevision;
    private static boolean modalValue;
    private static long modalAt;

    public static boolean hasModal(RbxEnv e){
        if(!e.client||e.view==null||e.localPlayer==null)return false;
        var order=GuiLayout.drawOrder(e);
        long now=System.nanoTime();
        if(modalEnv==e&&modalRevision==e.guiRevision&&now-modalAt<100_000_000L)return modalValue;
        boolean found=false;
        for(GuiInstance g:order)if(g.isA("GuiButton")&&g.bool("Modal")&&GuiLayout.chainVisible(g)){found=true;break;}
        modalEnv=e;modalRevision=e.guiRevision;modalValue=found;modalAt=now;
        return found;
    }

    static double insetX(RbxEnv e,double fx){
        return fx;
    }

    static double insetY(RbxEnv e,double fy){
        return fy-e.guiInset;
    }

    static void fireMouse(GuiInstance g,String name,double ix,double iy){
        double[] c=g.env.guiCanvas.get(g);
        RbxSignal ev=g.eventIfExists(name);
        if(ev!=null)ev.fire(c!=null?c[0]:ix,c!=null?c[1]:iy);
    }

    static void fireMouseAt(RbxEnv e,GuiInstance g,String name,double ix,double iy){
        double[] c=canvasXY(e,g,ix,iy);
        RbxSignal ev=g.eventIfExists(name);
        if(ev!=null)ev.fire(c!=null?c[0]:ix,c!=null?c[1]:iy);
    }

    static void fireInput(GuiInstance g,String name,InputObject obj){
        RbxSignal ev=g.eventIfExists(name);
        if(ev!=null)ev.fire(obj.userdata(g.env));
    }

    static void fireButton(GuiInstance g,String name){
        RbxSignal ev=g.eventIfExists(name);
        if(ev!=null)ev.fire();
    }

    static void fireButton2(GuiInstance g,String name,Object a,Object b){
        RbxSignal ev=g.eventIfExists(name);
        if(ev!=null)ev.fire(a,b);
    }

    public static boolean peekConsume(RbxEnv e,String type,String state,double px,double py){
        if(!e.client||e.view==null||e.localPlayer==null)return false;
        if("Keyboard".equals(type)){
            GuiState st;
            synchronized(guiStates){st=guiStates.get(e);}
            return st!=null&&st.focusedBox!=null&&!st.focusedBox.destroyed();
        }
        if("MouseButton1".equals(type)||"MouseButton2".equals(type)){
            if("Begin".equals(state)){
                if(!mouseFree(e))return false;
                GuiLayout.sync(e);
                ArrayList<GuiInstance> now=underAll(e,px,py);
                if(sinks(now))return true;
                if(e.guiActiveCanvas)return true;
                for(GuiInstance g:now)if(g.isA("ScrollingFrame")&&g.bool("ScrollingEnabled")){
                    boolean[] h=new boolean[1];
                    double[] p=pointerFor(e,g,px,py);
                    if(onThumb(g,p[0],p[1],h))return true;
                    break;
                }
                return false;
            } else if("End".equals(state)){
                GuiState st;
                synchronized(guiStates){st=guiStates.get(e);}
                if(st==null)return false;
                if("MouseButton1".equals(type))return st.pressSink1;
                return st.pressSink2;
            }
            return false;
        }
        if("MouseWheel".equals(type)){
            if(!mouseFree(e))return false;
            GuiLayout.sync(e);
            GuiInstance hit=topAll(e,px,py,true);
            if(hit==null)return false;
            if(!hit.bool("ScrollingEnabled"))return false;
            return canScroll(hit);
        }
        return false;
    }

    static boolean canScroll(GuiInstance g){
        String dir=g.text("ScrollingDirection");
        boolean allowV=!dir.equals("X");
        boolean allowH=!dir.equals("Y");
        if(dir.equals("XY")){allowV=true;allowH=true;}
        if(allowV&&g.maxY>0.5)return true;
        if(allowH&&g.maxX>0.5)return true;
        return false;
    }

    static double clampCanvas(GuiInstance g,boolean horiz,double v){
        double max=horiz?g.maxX:g.maxY;
        if(v<0)return 0;
        if(v>max)return max;
        return v;
    }

    static void setCanvas(RbxEnv e,GuiInstance g,double cx,double cy){
        RbxVector2 cur=(RbxVector2)g.value("CanvasPosition");
        double nx=clampCanvas(g,true,cx);
        double ny=clampCanvas(g,false,cy);
        if(cur.x==((float)nx)&&cur.y==((float)ny))return;
        g.set("CanvasPosition",new RbxVector2((float)nx,(float)ny));
    }

    static double wheelStep(GuiInstance g){
        return Math.max(24,Math.min(96,g.winH*0.2));
    }

    static boolean scrollBy(RbxEnv e,GuiInstance g,double notch){
        String dir=g.text("ScrollingDirection");
        boolean allowV=!dir.equals("X");
        boolean allowH=!dir.equals("Y");
        if(dir.equals("XY")){allowV=true;allowH=true;}
        RbxVector2 cp=(RbxVector2)g.value("CanvasPosition");
        if(allowV&&g.maxY>0.5){
            setCanvas(e,g,cp.x,cp.y+notch*wheelStep(g));
            return true;
        }
        if(allowH&&g.maxX>0.5){
            setCanvas(e,g,cp.x+notch*wheelStep(g),cp.y);
            return true;
        }
        return false;
    }

    static double[] thumbV(GuiInstance g){
        double th=((Double)g.value("ScrollBarThickness"));
        if(!g.barV||g.winH<=0)return null;
        double hh=Math.min(g.winH,Math.max(25,g.winH*g.winH/g.canH));
        double max=Math.max(1,g.maxY);
        RbxVector2 cp=(RbxVector2)g.value("CanvasPosition");
        double yy=g.absY+(g.winH-hh)*Math.clamp(cp.y/max,0,1);
        String pos=g.text("VerticalScrollBarPosition");
        double xx=pos.equals("Left")?g.absX:g.absX+g.absW-th;
        return new double[]{xx,yy,th,hh};
    }

    static double[] thumbH(GuiInstance g){
        double th=((Double)g.value("ScrollBarThickness"));
        if(!g.barH||g.winW<=0)return null;
        double ww=Math.min(g.winW,Math.max(25,g.winW*g.winW/g.canW));
        double max=Math.max(1,g.maxX);
        RbxVector2 cp=(RbxVector2)g.value("CanvasPosition");
        double xx=g.absX+(g.winW-ww)*Math.clamp(cp.x/max,0,1);
        double yy=g.absY+g.absH-th;
        return new double[]{xx,yy,ww,th};
    }

    static boolean onThumb(GuiInstance g,double fx,double fy,boolean[] horizOut){
        double[] v=thumbV(g);
        if(v!=null&&fx>=v[0]&&fy>=v[1]&&fx<v[0]+v[2]&&fy<v[1]+v[3]){
            horizOut[0]=false;
            return true;
        }
        double[] h=thumbH(g);
        if(h!=null&&fx>=h[0]&&fy>=h[1]&&fx<h[0]+h[2]&&fy<h[1]+h[3]){
            horizOut[0]=true;
            return true;
        }
        return false;
    }

    static InputObject guiCopy(RbxEnv e,InputObject obj,double px,double py){
        InputObject c=(InputObject)e.create("InputObject");
        c.key=obj.key;
        c.kind=obj.kind;
        c.state=obj.state;
        c.position=new com.roblocraft.luau.vm.LuaVector((float)px,(float)(py-e.guiInset),(float)obj.position.z);
        c.delta=obj.delta;
        return c;
    }

    public static void guiEvent(RbxEnv e,InputObject obj,double px,double py){
        if(!e.client||e.view==null||e.localPlayer==null)return;
        GuiState st=guiState(e);
        GuiLayout.sync(e);
        double ix=insetX(e,px);
        double iy=insetY(e,py);
        InputObject gobj=guiCopy(e,obj,px,py);
        String type=obj.kind;
        String state=obj.state;
        if("MouseMovement".equals(type)){
            ArrayList<GuiInstance> now=underAll(e,px,py);
            updateHoverSet(e,st,now,ix,iy);
            for(GuiInstance g:now)fireMouse(g,"MouseMoved",ix,iy);
            walk(e,now,gobj,"InputChanged");
            if(st.scrollDrag!=null&&!st.scrollDrag.destroyed()){
                RbxVector2 cp=(RbxVector2)st.scrollDrag.value("CanvasPosition");
                double[] sp=canvasXY(e,st.scrollDrag,px,py);
                if(st.scrollDragH){
                    double[] h=thumbH(st.scrollDrag);
                    if(h!=null){
                        double track=Math.max(1,st.scrollDrag.winW-h[2]);
                        double max=Math.max(1,st.scrollDrag.maxX);
                        double frac=track<=0?0:(sp[0]-st.scrollGrabPos)/track;
                        setCanvas(e,st.scrollDrag,st.scrollStartCanvas+frac*max,cp.y);
                    }
                } else {
                    double[] v=thumbV(st.scrollDrag);
                    if(v!=null){
                        double track=Math.max(1,st.scrollDrag.winH-v[3]);
                        double max=Math.max(1,st.scrollDrag.maxY);
                        double frac=track<=0?0:(sp[1]-st.scrollGrabPos)/track;
                        setCanvas(e,st.scrollDrag,cp.x,st.scrollStartCanvas+frac*max);
                    }
                }
            }
            if(st.dragWin!=null&&!st.dragWin.destroyed()){
                RbxUDim2 start=st.dragStartPos;
                if(start!=null){
                    int ox=(int)Math.round(start.x.offset+(px-st.dragStartFullX));
                    int oy=(int)Math.round(start.y.offset+(py-st.dragStartFullY));
                    RbxUDim2 next=new RbxUDim2(start.x.scale,ox,start.y.scale,oy);
                    if(!next.equals(st.dragWin.value("Position")))st.dragWin.set("Position",next);
                    fireInput(st.dragWin,"InputChanged",inputAt(e,st.dragWin,gobj,px,py));
                }
            }
            if(st.scrollDrag!=null&&!st.scrollDrag.destroyed())fireInput(st.scrollDrag,"InputChanged",inputAt(e,st.scrollDrag,gobj,px,py));
            return;
        }
        if("MouseWheel".equals(type)){
            if(!mouseFree(e))return;
            java.util.ArrayList<GuiInstance> all=atAll(e,px,py);
            GuiInstance any=all.isEmpty()?null:all.get(0);
            if(any!=null)fireInput(any,"InputChanged",inputFor(e,any,gobj));
            if(any!=null){
                if(obj.position.z>0)fireMouse(any,"MouseWheelForward",ix,iy);
                else if(obj.position.z<0)fireMouse(any,"MouseWheelBackward",ix,iy);
            }
            GuiInstance hit=topAll(e,px,py,true);
            if(hit!=null&&hit.bool("ScrollingEnabled")&&canScroll(hit)){
                double notch=obj.position.z>0?-1:1;
                scrollBy(e,hit,notch);
            }
            return;
        }
        if("MouseButton1".equals(type)||"MouseButton2".equals(type)){
            boolean left="MouseButton1".equals(type);
            boolean begin="Begin".equals(state);
            boolean end="End".equals(state);
            if(begin){
                if(!mouseFree(e))return;
                ArrayList<GuiInstance> now=underAll(e,px,py);
                updateHoverSet(e,st,now,ix,iy);
                GuiInstance target=firstButtonLike(now);
                boolean thumb=false;
                GuiInstance scroll=null;
                for(GuiInstance g:now)if(g.isA("ScrollingFrame")&&g.bool("ScrollingEnabled")){scroll=g;break;}
                if(scroll!=null){
                    boolean[] h=new boolean[1];
                    double[] sp=pointerFor(e,scroll,px,py);
                    if(onThumb(scroll,sp[0],sp[1],h)){
                        thumb=true;
                        st.scrollDrag=scroll;
                        st.scrollDragH=h[0];
                        RbxVector2 cp=(RbxVector2)scroll.value("CanvasPosition");
                        if(h[0]){
                            double[] th=thumbH(scroll);
                            st.scrollGrabPos=sp[0];
                            st.scrollStartCanvas=cp.x;
                            if(th!=null)st.scrollGrabPos=sp[0]-Math.clamp(sp[0]-th[0],0,th[2]);
                        } else {
                            double[] th=thumbV(scroll);
                            st.scrollGrabPos=sp[1];
                            st.scrollStartCanvas=cp.y;
                            if(th!=null)st.scrollGrabPos=sp[1]-Math.clamp(sp[1]-th[1],0,th[3]);
                        }
                    }
                }
                walk(e,now,gobj,"InputBegan");
                boolean sink=sinks(now)||e.guiActiveCanvas||thumb;
                GuiInstance btn=firstButton(now);
                if(left){st.press1=btn;st.pressSink1=sink;}
                else{st.press2=btn;st.pressSink2=sink;}
                if(btn!=null){
                    if(left)fireMouse(btn,"MouseButton1Down",ix,iy);
                    else fireMouse(btn,"MouseButton2Down",ix,iy);
                    if(left)e.inputActions.button(btn,true);
                }
                if(target!=null&&target.isA("TextBox")){
                    focusBox(e,target,true,gobj);
                } else {
                    if(st.focusedBox!=null)releaseBox(e,false,gobj);
                }
                if(left){
                    GuiInstance drag=null;
                    for(GuiInstance g:now)if(g.bool("Draggable")&&g.bool("Active")){drag=g;break;}
                    if(drag!=null){
                        st.dragWin=drag;
                        st.dragStartFullX=px;
                        st.dragStartFullY=py;
                        Object pv=drag.value("Position");
                        st.dragStartPos=pv instanceof RbxUDim2 u?u:null;
                        RbxSignal ev=drag.eventIfExists("DragBegin");
                        if(ev!=null&&st.dragStartPos!=null)ev.fire(st.dragStartPos.toLua());
                    }
                }
                return;
            }
            if(end){
                GuiInstance press=left?st.press1:st.press2;
                if(left&&press!=null)e.inputActions.button(press,false);
                ArrayList<GuiInstance> now=underAll(e,px,py);
                updateHoverSet(e,st,now,ix,iy);
                walk(e,now,gobj,"InputEnded");
                GuiInstance up=firstButton(now);
                if(up!=null&&!up.destroyed()){
                    if(left)fireMouse(up,"MouseButton1Up",ix,iy);
                    else fireMouse(up,"MouseButton2Up",ix,iy);
                }
                if(press!=null&&!press.destroyed()&&up==press){
                    double nowT=e.scheduler.gameTime();
                    if(left){
                        if(st.lastTarget1==press&&nowT-st.lastTime1<0.5)st.click1++;
                        else st.click1=1;
                        st.lastTarget1=press;
                        st.lastTime1=nowT;
                        fireButton(press,"MouseButton1Click");
                        if(press.bool("Active"))fireButton2(press,"Activated",gobj.userdata(e),(double)st.click1);
                    } else {
                        if(st.lastTarget2==press&&nowT-st.lastTime2<0.5)st.click2++;
                        else st.click2=1;
                        st.lastTarget2=press;
                        st.lastTime2=nowT;
                        fireButton(press,"MouseButton2Click");
                    }
                }
                if(left){st.press1=null;st.pressSink1=false;}
                else{st.press2=null;st.pressSink2=false;}
                if(st.scrollDrag!=null){
                    st.scrollDrag=null;
                }
                if(left&&st.dragWin!=null){
                    GuiInstance w=st.dragWin;
                    st.dragWin=null;
                    if(!w.destroyed())fireMouse(w,"DragStopped",ix,iy);
                }
                return;
            }
            return;
        }
        if("Keyboard".equals(type)){
            GuiState cur=guiState(e);
            if(cur.focusedBox!=null&&!cur.focusedBox.destroyed()){
                GuiInstance box=cur.focusedBox;
                if("Begin".equals(state)){
                    if("Escape".equals(obj.key)){releaseBox(e,false,gobj);return;}
                    if("Return".equals(obj.key)||"KeypadEnter".equals(obj.key)){
                        boolean multi=box.bool("MultiLine");
                        if(!multi){releaseBox(e,true,gobj);return;}
                        boolean editable=box.bool("TextEditable");
                        fireInput(box,"InputBegan",gobj);
                        if(editable)insertText(box,"\n");
                        return;
                    }
                    fireInput(box,"InputBegan",gobj);
                }
                else if("End".equals(state))fireInput(box,"InputEnded",gobj);
            }
            return;
        }
    }

    static void updateHoverSet(RbxEnv e,GuiState st,ArrayList<GuiInstance> now,double ix,double iy){
        ArrayList<GuiInstance> old=new ArrayList<>(st.hovered);
        for(GuiInstance g:old)if(!containsIdent(now,g)&&!g.destroyed())fireMouse(g,"MouseLeave",ix,iy);
        st.hovered.clear();
        st.hovered.addAll(now);
        for(GuiInstance g:now)if(!containsIdent(old,g)&&!g.destroyed())fireMouse(g,"MouseEnter",ix,iy);
    }

    public static void pollHover(RbxEnv e){
        if(!e.client||e.view==null||e.localPlayer==null)return;
        GuiState st=guiState(e);
        double px=e.input.x;
        double py=e.input.y;
        GuiLayout.sync(e);
        ArrayList<GuiInstance> now=mouseFree(e)?underAll(e,px,py):new ArrayList<>();
        double ix=insetX(e,px);
        double iy=insetY(e,py);
        updateHoverSet(e,st,now,ix,iy);
    }

    static void focusBox(RbxEnv e,GuiInstance box,boolean clear,InputObject cause){
        GuiState st=guiState(e);
        if(st.focusedBox==box&&box!=null&&!box.destroyed())return;
        if(st.focusedBox!=null&&!st.focusedBox.destroyed()&&st.focusedBox!=box){
            releaseBox(e,false,cause);
            st=guiState(e);
        }
        st.focusedBox=box;
        if(box!=null&&!box.destroyed()){
            if(clear&&box.bool("ClearTextOnFocus")){
                Object cur=box.value("Text");
                if(cur instanceof String s&&!s.isEmpty())box.set("Text","");
            }
            Object tp=box.value("Text");
            int len=tp instanceof String s?s.codePointCount(0,s.length()):0;
            box.set("CursorPosition",(double)(len+1));
            box.set("SelectionStart",(double)(-1));
            RbxSignal ev=box.eventIfExists("Focused");
            if(ev!=null)ev.fire();
            Instance uis=e.game.findService("UserInputService");
            if(uis!=null){
                RbxSignal f=uis.eventIfExists("TextBoxFocused");
                if(f!=null)f.fire(box.userdata(e));
            }
        }
    }

    static void releaseBox(RbxEnv e,boolean enterPressed,InputObject cause){
        GuiState st=guiState(e);
        GuiInstance box=st.focusedBox;
        if(box==null)return;
        st.focusedBox=null;
        if(!box.destroyed()){
            RbxSignal ev=box.eventIfExists("FocusLost");
            if(ev!=null)ev.fire(enterPressed,cause);
            Instance uis=e.game.findService("UserInputService");
            if(uis!=null){
                RbxSignal f=uis.eventIfExists("TextBoxFocusReleased");
                if(f!=null)f.fire(box.userdata(e));
            }
        }
    }

    public static String boxText(GuiInstance box){
        Object v=box.value("Text");
        return v instanceof String s?s:"";
    }

    public static int boxLen(GuiInstance box){
        String s=boxText(box);
        return s.codePointCount(0,s.length());
    }

    public static int boxCaret(GuiInstance box){
        Object v=box.value("CursorPosition");
        int c=v instanceof Double d?(int)Math.round(d):1;
        int len=boxLen(box);
        if(c<1)c=1;
        if(c>len+1)c=len+1;
        return c;
    }

    public static int boxAnchor(GuiInstance box){
        Object v=box.value("SelectionStart");
        int a=v instanceof Double d?(int)Math.round(d):-1;
        if(a<-1)a=-1;
        int len=boxLen(box);
        if(a>len+1)a=len+1;
        return a;
    }

    public static void setCaret(GuiInstance box,int caret,int anchor){
        int len=boxLen(box);
        if(caret<1)caret=1;
        if(caret>len+1)caret=len+1;
        if(anchor<-1)anchor=-1;
        if(anchor>len+1)anchor=len+1;
        String s=boxText(box);
        if(utf8(s)){caret=snap(s,caret);if(anchor>=1)anchor=snap(s,anchor);}
        box.set("CursorPosition",(double)caret);
        box.set("SelectionStart",(double)anchor);
    }

    static boolean utf8(String s){
        boolean high=false;
        for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c>0xFF)return false;if(c>=0x80)high=true;}
        if(!high)return false;
        byte[] bytes=s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        try{java.nio.charset.StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes));return true;}
        catch(java.nio.charset.CharacterCodingException e){return false;}
    }

    private static boolean continuation(String s,int i){return i>=0&&i<s.length()&&(s.charAt(i)&0xC0)==0x80;}

    static int snap(String s,int caret){int i=caret-1;while(i>0&&continuation(s,i))i--;return i+1;}

    static int prevChar(String s,int caret){if(!utf8(s))return caret-1;int i=caret-2;while(i>0&&continuation(s,i))i--;return Math.max(1,i+1);}

    static int nextChar(String s,int caret){if(!utf8(s))return caret+1;int i=caret;while(i<s.length()&&continuation(s,i))i++;return i+1;}

    static int cpToChar(String s,int cp){
        if(cp<=0)return 0;
        int len=s.codePointCount(0,s.length());
        if(cp>=len)return s.length();
        return s.offsetByCodePoints(0,cp);
    }

    static boolean hasSel(GuiInstance box){
        int c=boxCaret(box);
        int a=boxAnchor(box);
        return a>=1&&a!=c;
    }

    static int[] selRange(GuiInstance box){
        int c=boxCaret(box);
        int a=boxAnchor(box);
        if(a<1)return null;
        if(a==c)return null;
        return new int[]{Math.min(a,c),Math.max(a,c)};
    }

    static String delRange(String s,int lo,int hi){
        int len=s.codePointCount(0,s.length());
        if(lo<1)lo=1;
        if(hi>len+1)hi=len+1;
        if(lo>=hi)return s;
        int c0=cpToChar(s,lo-1);
        int c1=cpToChar(s,hi-1);
        return s.substring(0,c0)+s.substring(c1);
    }

    public static void insertText(GuiInstance box,String ins){
        if(ins==null||ins.isEmpty())return;
        ins=ModelFiles.vmBytes(ins);
        String s=boxText(box);
        int[] r=selRange(box);
        int at;
        if(r!=null){
            s=delRange(s,r[0],r[1]);
            at=r[0];
        } else at=boxCaret(box);
        int c0=cpToChar(s,at-1);
        String next=s.substring(0,c0)+ins+s.substring(c0);
        box.set("Text",next);
        int insLen=ins.codePointCount(0,ins.length());
        setCaret(box,at+insLen,-1);
    }

    static boolean isSpaceCp(int cp){
        return cp==' '||cp=='\t'||cp=='\n'||cp=='\r';
    }

    public static int wordLeft(String s,int caret){
        int len=s.codePointCount(0,s.length());
        if(caret<=1)return 1;
        int[] cps=s.codePoints().toArray();
        int i=caret-1;
        while(i>0&&isSpaceCp(cps[i-1]))i--;
        while(i>0&&!isSpaceCp(cps[i-1]))i--;
        return i+1;
    }

    public static int wordRight(String s,int caret){
        int len=s.codePointCount(0,s.length());
        if(caret>len)return len+1;
        int[] cps=s.codePoints().toArray();
        int i=caret-1;
        while(i<len&&isSpaceCp(cps[i]))i++;
        while(i<len&&!isSpaceCp(cps[i]))i++;
        return i+1;
    }

    public static void backspace(GuiInstance box,boolean word){
        int[] r=selRange(box);
        String s=boxText(box);
        if(r!=null){
            box.set("Text",delRange(s,r[0],r[1]));
            setCaret(box,r[0],-1);
            return;
        }
        int c=boxCaret(box);
        if(c<=1)return;
        int lo=word?wordLeft(s,c):prevChar(s,c);
        box.set("Text",delRange(s,lo,c));
        setCaret(box,lo,-1);
    }

    public static void deleteForward(GuiInstance box,boolean word){
        int[] r=selRange(box);
        String s=boxText(box);
        if(r!=null){
            box.set("Text",delRange(s,r[0],r[1]));
            setCaret(box,r[0],-1);
            return;
        }
        int c=boxCaret(box);
        int len=boxLen(box);
        if(c>len)return;
        int hi=word?wordRight(s,c):nextChar(s,c);
        box.set("Text",delRange(s,c,hi));
        setCaret(box,c,-1);
    }

    public static void moveCaret(GuiInstance box,int dir,boolean word,boolean select){
        String s=boxText(box);
        int c=boxCaret(box);
        int a=boxAnchor(box);
        int next=c;
        if(dir<0)next=word?wordLeft(s,c):prevChar(s,c);
        else next=word?wordRight(s,c):nextChar(s,c);
        int len=boxLen(box);
        if(next<1)next=1;
        if(next>len+1)next=len+1;
        if(select){
            int anchor=(a>=1)?a:c;
            setCaret(box,next,anchor);
        } else setCaret(box,next,-1);
    }

    public static void homeEnd(GuiInstance box,boolean home,boolean select){
        int c=boxCaret(box);
        int a=boxAnchor(box);
        int len=boxLen(box);
        int next=home?1:len+1;
        if(select){
            int anchor=(a>=1)?a:c;
            setCaret(box,next,anchor);
        } else setCaret(box,next,-1);
    }

    public static void selectAll(GuiInstance box){
        int len=boxLen(box);
        box.set("SelectionStart",1.0);
        box.set("CursorPosition",(double)(len+1));
    }

    static int atPosition(RbxEnv e,Instance s,Args a){
        e.checkInstanceRoom(a.L);
        a.need(2);
        double x=a.number(1);
        double y=a.number(2);
        double fx=x;
        double fy=y+e.guiInset;
        java.util.ArrayList<GuiInstance> found=new java.util.ArrayList<>();
        if(e.client&&e.view!=null&&e.localPlayer!=null){
            GuiLayout.sync(e);
            if(s.isA("LayerCollector")&&s instanceof GuiInstance root){
                if(GuiWorld.isWorld(root)){
                    if(root.bool("Enabled")&&root.wVisible){double[] cv=GuiWorld.canvasPoint(e,root,x,y);if(cv!=null)GuiWorld.canvasAt(e,root,cv[0],cv[1],found);}
                } else if(root.bool("Enabled")){
                    java.util.ArrayList<GuiInstance> ordered=new java.util.ArrayList<>();
                    String behavior=root.text("ZIndexBehavior");
                    if(behavior.equals("Sibling")){
                        GuiLayout.collectSibling(root,ordered);
                    } else {
                        java.util.ArrayList<GuiInstance> all=new java.util.ArrayList<>();
                        java.util.ArrayList<Integer> order=new java.util.ArrayList<>();
                        for(Instance c:new java.util.ArrayList<>(root.children()))if(c instanceof GuiInstance k)GuiLayout.collectDraw(k,all,order);
                        Integer[] idx=new Integer[all.size()];
                        for(int i=0;i<idx.length;i++)idx[i]=i;
                        Arrays.sort(idx,(p,q)->{
                            int d=Double.compare(((Double)all.get(p).value("ZIndex")),((Double)all.get(q).value("ZIndex")));
                            if(d!=0)return d;
                            return Integer.compare(order.get(p),order.get(q));
                        });
                        for(int i:idx)ordered.add(all.get(i));
                    }
                    for(int i=ordered.size()-1;i>=0;i--){
                        GuiInstance g=ordered.get(i);
                        if(!GuiLayout.chainVisible(g))continue;
                        if(GuiLayout.clippedOut(g,fx,fy))continue;
                        if(GuiLayout.contains(g,fx,fy))found.add(g);
                    }
                }
            } else {
                for(GuiInstance g:GuiLayout.at(e,fx,fy))found.add(g);
            }
        }
        a.L.lua_createtable(found.size(),0);
        for(int i=0;i<found.size();i++){
            a.L.pushvalueRaw(found.get(i).userdata(e));
            a.L.lua_rawseti(-2,i+1);
        }
        return 1;
    }

    static final java.util.WeakHashMap<Instance,Map<String,Object>> playerProps=new java.util.WeakHashMap<>();

    static Map<String,Object> propsOf(Instance s){
        return playerProps.computeIfAbsent(s,k->new HashMap<>());
    }

    static void playerGui(RbxEnv e){
        ClassDesc pg=e.cls("PlayerGui");
        pg.property("ScreenOrientation","ScreenOrientation",(x,s)->RbxEnumItem.get("ScreenOrientation",(String)propsOf(s).getOrDefault("ScreenOrientation","LandscapeSensor")).toLua(),(x,s,v)->{propsOf(s).put("ScreenOrientation",((RbxEnumItem)v).name);s.changed("ScreenOrientation");},PartClasses.enumConv("ScreenOrientation"));
        pg.readonly("CurrentScreenOrientation","ScreenOrientation",(x,s)->RbxEnumItem.get("ScreenOrientation","LandscapeLeft").toLua());
        pg.property("SelectionImageObject","GuiObject",(x,s)->Classes.ud(x,(Instance)propsOf(s).get("SelectionImageObject")),(x,s,v)->{propsOf(s).put("SelectionImageObject",v);s.changed("SelectionImageObject");},Conv.instance("GuiObject"));
        pg.method("GetTopbarTransparency",(x,s,a)->{a.push(.5);return 1;});
        pg.method("GetGuiObjectsAtPosition",(x,s,a)->atPosition(x,s,a));
    }

    static final ClassDesc.Converter UDIM2C=(e,p,v)->{
        RbxUDim2 u=RbxUDim2.from(v);
        if(u==null)throw Conv.bad(e,p,"UDim2",v);
        return u;
    };

    static void content(RbxEnv e){
        ClassDesc svc=e.cls("Instance");
        ClassDesc cp=e.register(new ClassDesc("ContentProvider",svc,false,true,x->new ServiceInstance(x,x.cls("ContentProvider"))));
        cp.yielding("PreloadAsync",(x,s,a)->{
            Object raw=a.required(1);
            ArrayList<String> ids=new ArrayList<>();
            if(raw instanceof LuaTable t){
                Object[] kv=new Object[2];
                for(int it=0;(it=t.rawiter(it,kv))>=0;)if(kv[1] instanceof String id&&!id.isEmpty())ids.add(id);
            }
            Object cb=a.get(2);
            if(cb!=null&&!(cb instanceof Closure))throw a.fail("Unable to cast %s to function",RbxEnv.typeName(a.L,cb));
            if(ids.isEmpty())return 0;
            if(a.L.lua_isyieldable()==0)throw a.fail("attempt to yield across metamethod/C-call boundary");
            LuaState T=a.L;
            Script owner=x.currentScript();
            int[] left={ids.size()};
            boolean[] done={false};
            for(String id:ids)x.host.preloadGuiImage(id,loaded->x.post(()->{
                if(done[0])return;
                if(cb instanceof Closure fn)x.scheduler.spawnCall(owner,fn,new Object[]{id,RbxEnumItem.get("AssetFetchStatus",loaded?"Success":"Failure").toLua()});
                if(--left[0]<=0){
                    done[0]=true;
                    x.scheduler.resumeWith(T,new Object[0]);
                }
            }));
            x.addTimer(x.scheduler.gameTime()+60,()->{
                if(done[0])return;
                done[0]=true;
                x.scheduler.resumeWith(T,new Object[0]);
            });
            return T.lua_yield(0);
        });
    }

    static int tweenOne(RbxEnv e,Instance s,Args a,String prop){
        Object raw=a.required(1);
        if(!(raw instanceof com.roblocraft.luau.vm.Userdata u&&u.data instanceof RbxUDim2))throw a.fail("Unable to cast %s to UDim2",RbxEnv.typeName(a.L,raw));
        LinkedHashMap<ClassDesc.Property,Object> goals=new LinkedHashMap<>();
        goals.put((ClassDesc.Property)s.cls.member(prop),((RbxUDim2)u.data).toLua());
        ArrayList<Object> shifted=new ArrayList<>();
        for(int i=2;i<=a.count();i++)shifted.add(a.get(i));
        return tweenShifted(e,s,a,goals,shifted);
    }
    static int tweenBoth(RbxEnv e,Instance s,Args a){
        Object rawSize=a.required(1);
        Object rawPos=a.required(2);
        if(!(rawSize instanceof com.roblocraft.luau.vm.Userdata u1&&u1.data instanceof RbxUDim2))throw a.fail("Unable to cast %s to UDim2",RbxEnv.typeName(a.L,rawSize));
        if(!(rawPos instanceof com.roblocraft.luau.vm.Userdata u2&&u2.data instanceof RbxUDim2))throw a.fail("Unable to cast %s to UDim2",RbxEnv.typeName(a.L,rawPos));
        LinkedHashMap<ClassDesc.Property,Object> goals=new LinkedHashMap<>();
        goals.put((ClassDesc.Property)s.cls.member("Size"),((RbxUDim2)u1.data).toLua());
        goals.put((ClassDesc.Property)s.cls.member("Position"),((RbxUDim2)u2.data).toLua());
        ArrayList<Object> shifted=new ArrayList<>();
        for(int i=3;i<=a.count();i++)shifted.add(a.get(i));
        return tweenShifted(e,s,a,goals,shifted);
    }

    static boolean running(Tweens.Tween t){
        return t!=null&&!t.destroyed()&&(t.state.equals("Playing")||t.state.equals("Delayed"));
    }

    static int tweenShifted(RbxEnv e,Instance s,Args a,LinkedHashMap<ClassDesc.Property,Object> goals,ArrayList<Object> rest){
        Object dir=rest.size()>0?rest.get(0):null;
        Object style=rest.size()>1?rest.get(1):null;
        Object time=rest.size()>2?rest.get(2):null;
        Object override=rest.size()>3?rest.get(3):null;
        Object cb=rest.size()>4?rest.get(4):null;
        RbxEnumItem dirItem=RbxEnumItem.coerce(a.L,"EasingDirection",dir==null?"Out":dir,"easingDirection");
        RbxEnumItem styleItem=RbxEnumItem.coerce(a.L,"EasingStyle",style==null?"Quad":style,"easingStyle");
        double timeVal=1;
        if(time!=null){
            if(time instanceof Double d)timeVal=d;
            else if(time instanceof String str){
                Double d=com.roblocraft.luau.vm.LObject.str2num(str);
                if(d==null)throw a.fail("Unable to cast %s to float",RbxEnv.typeName(a.L,time));
                timeVal=d;
            } else throw a.fail("Unable to cast %s to float",RbxEnv.typeName(a.L,time));
        }
        boolean overrideVal=override!=null&&!com.roblocraft.luau.vm.LObject.isfalse(override);
        if(cb!=null&&!(cb instanceof Closure))throw a.fail("Unable to cast %s to function",RbxEnv.typeName(a.L,cb));
        GuiInstance gi=(GuiInstance)s;
        if(s!=e.game&&!s.isDescendantOf(e.game))throw a.fail("Can only tween objects in the workspace");
        boolean size=goals.keySet().stream().anyMatch(p->p.name.equals("Size"));
        boolean pos=goals.keySet().stream().anyMatch(p->p.name.equals("Position"));
        boolean busy=size&&running(gi.sizeTween)||pos&&running(gi.posTween);
        if(busy&&!overrideVal){
            a.L.lua_pushboolean(false);
            return 1;
        }
        if(size&&running(gi.sizeTween))gi.sizeTween.cancel();
        if(pos&&running(gi.posTween))gi.posTween.cancel();
        if(e.tweens.active.size()>=4096)throw a.fail("Too many active tweens");
        Tweens.Tween t=new Tweens.Tween(e);
        t.target=s;
        t.info=new RbxTweenInfo((float)Math.max(0,timeVal),styleItem,dirItem,0,false,0f);
        t.goals.putAll(goals);
        if(size)gi.sizeTween=t;
        if(pos)gi.posTween=t;
        t.play();
        if(cb instanceof Closure fn){
            Script owner=e.currentScript();
            e.addTimer(e.scheduler.gameTime()+Math.max(0,timeVal)+.15,new Runnable(){
                @Override public void run(){
                    if(t.destroyed())return;
                    if(t.state.equals("Playing")||t.state.equals("Delayed")){
                        e.addTimer(e.scheduler.gameTime()+.1,this);
                        return;
                    }
                    RbxEnumItem status=RbxEnumItem.get("TweenStatus",t.state.equals("Completed")?"Completed":"Canceled");
                    e.scheduler.spawnCall(owner,fn,new Object[]{status.toLua()});
                }
            });
        }
        a.L.lua_pushboolean(true);
        return 1;
    }
}
