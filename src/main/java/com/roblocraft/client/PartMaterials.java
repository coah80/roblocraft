package com.roblocraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Visuals;
import com.roblocraft.roblox.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

public final class PartMaterials {
    public static final int CURRENT = 1, PRE2022 = 2, VARIANT = 3, TERRAIN = 4;
    private static final Set<String> NO_COLOR_MAP=Set.of("c:DiamondPlate","c:Foil");
    private static final float MAX_ANISOTROPY=16f;
    private static final long PLASTIC_DETAIL_CURRENT=9475422736L,PLASTIC_DETAIL_PRE2022=7546645118L;
    private static final float PLASTIC_ROUGHNESS=.089f+.911f*153f/255f,BUILTIN_DETAIL_TILE=3f;
    private static final Maps[] PLASTIC=new Maps[2];
    private static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath("roblocraft","textures/avatar/white.png");
    private record Ids(long pack,long color,long normal,long roughness,long metalness) {}
    private static final Map<String,Ids> CURRENT_SET=new HashMap<>(),PRE2022_SET=new HashMap<>(),TERRAIN_SET=new HashMap<>(),TERRAIN_PRE_SET=new HashMap<>();
    static {
        current("Asphalt",9930003180L,9930003046L,9429449876L,9429450346L,0);
        current("Basalt",9920482224L,9920482056L,9438412214L,9438412457L,0);
        current("Brick",9920482992L,9920482813L,9438453152L,9438453413L,0);
        current("Cardboard",14108654559L,14108651729L,14108654002L,14108654299L,0);
        current("Carpet",14108663921L,14108662587L,14108663154L,14108663726L,0);
        current("CeramicTiles",17429458668L,17429425079L,17429425915L,17429426861L,17429426100L);
        current("ClayRoofTiles",18147685875L,18147681935L,18147683410L,18147684855L,0);
        current("Cobblestone",9919719550L,9919718991L,9438457162L,9438457470L,0);
        current("Concrete",9920484334L,9920484153L,9466554006L,9466554186L,0);
        current("CorrodedMetal",9920589512L,9920589327L,9439548484L,9439556441L,9439548749L);
        current("CrackedLava",9920485426L,9920484943L,9438508790L,9438509046L,0);
        current("DiamondPlate",10237721036L,10237720195L,9438583222L,9438583558L,9438583347L);
        current("Fabric",9920517963L,9920517696L,9873280412L,9873282563L,0);
        current("Foil",9873266399L,9466552117L,9424786192L,9424786620L,9424786272L);
        current("Glacier",9920518995L,9920518732L,9438812958L,9438851286L,0);
        current("Glass",9873284556L,9438868521L,7547304785L,7547304892L,0);
        current("Granite",9920550720L,9920550238L,9438882935L,9438883109L,0);
        current("Grass",9920552044L,9920551868L,9438955773L,9438955997L,0);
        current("Ground",9920554695L,9920554482L,9439043558L,9439043765L,0);
        current("Ice",9920556429L,9920555943L,9467301039L,9467301203L,0);
        current("LeafyGrass",9920558145L,9920557906L,9439080781L,9439080950L,0);
        current("Leather",14108671010L,14108670073L,14108670486L,14108670748L,0);
        current("Limestone",9920561624L,9920561437L,9439415191L,9439415495L,0);
        current("Marble",9873292869L,9439430596L,9439431240L,9439431383L,0);
        current("Metal",9920574966L,9920574687L,9873295432L,9873318890L,9873318201L);
        current("Mud",9920578676L,9920578473L,9439509827L,9439510012L,0);
        current("Pavement",9920580094L,9920579943L,9439519281L,9439519532L,0);
        current("Pebble",9920581197L,9920581082L,9439528644L,9439537267L,0);
        current("Plaster",14108672569L,14108671255L,14108671870L,14108672378L,0);
        current("Rock",10129366149L,9920587470L,9439538417L,9439545859L,0);
        current("RoofShingles",91579661064923L,119722544879522L,77534750680073L,129397260312247L,0);
        current("Rubber",14108675388L,14108673018L,14108674698L,14108675142L,14108674894L);
        current("Salt",9920590478L,9920590225L,9439565809L,9439566688L,0);
        current("Sand",9920591862L,9920591683L,9439577084L,9439577327L,0);
        current("Sandstone",9920596353L,9920596120L,9439596530L,9439596711L,0);
        current("Slate",9920600052L,9920599782L,9439612514L,9439612733L,0);
        current("Snow",9920620451L,9920620284L,9439632006L,9439632145L,0);
        current("Wood",9920625499L,9920625290L,9439641376L,9439648605L,0);
        current("WoodPlanks",9920626896L,9920626778L,9439650689L,9439658127L,0);
        pre2022("Brick",7546650097L,7546648254L,7546649654L,7546650017L,0);
        pre2022("Cobblestone",7546652947L,7546651802L,7546652689L,7546652892L,0);
        pre2022("Concrete",7546653951L,7546653328L,7546653707L,7546653868L,0);
        pre2022("CorrodedMetal",7547184629L,7547183598L,7547181182L,7547184588L,7547184321L);
        pre2022("DiamondPlate",7547162198L,7546654401L,7546654536L,7547162137L,7547162002L);
        pre2022("Fabric",7547101130L,7547100606L,7547100915L,7547101072L,0);
        pre2022("Foil",7546645012L,7546644642L,7546644903L,7546644963L,7546644642L);
        pre2022("Glass",7547304948L,7547304577L,7547304785L,7547304892L,0);
        pre2022("Granite",7547164710L,7547164400L,7546654648L,7547164660L,0);
        pre2022("Grass",7547169285L,7547167347L,7547168653L,7547169207L,0);
        pre2022("Ice",7547171356L,7546644642L,7547171198L,7547171276L,0);
        pre2022("Marble",7547177270L,7547174345L,7547176060L,7547177213L,0);
        pre2022("Metal",7547288171L,7547178395L,7547287997L,7547179082L,7547288112L);
        pre2022("Pebble",7547291361L,7547291174L,7546645052L,7547291306L,0);
        pre2022("Sand",7547295153L,7547294684L,7547294810L,7547295087L,0);
        pre2022("Slate",7547298114L,7547297050L,7547297808L,7547298051L,0);
        pre2022("Wood",7547303225L,7547190453L,7547190548L,7547303147L,7547190619L);
        pre2022("WoodPlanks",7547332968L,7547301709L,7547188159L,7547332869L,7547188891L);
        pre2022("Snow",9439632387L,9439631732L,9439632006L,9439632145L,0);
        pre2022("Sandstone",9873521380L,9873521081L,9439596530L,9439596711L,0);
        pre2022("Mud",9873319819L,9873319638L,9439509827L,9439510012L,0);
        pre2022("Limestone",9873289812L,9873289710L,9439415191L,9439415495L,0);
        pre2022("Basalt",9873270487L,9873270356L,9438412214L,9438412457L,0);
        pre2022("Ground",9439044431L,9439043136L,9439043558L,9439043765L,0);
        pre2022("LeafyGrass",9873288083L,9873287985L,9439080781L,9439080950L,0);
        pre2022("Rock",9873515198L,9873515064L,9439538417L,9439545859L,9439545671L);
        pre2022("Pavement",9873322398L,9873322261L,9439519281L,9439519532L,0);
        pre2022("Glacier",9438851661L,9438811092L,9438812958L,9438851286L,0);
        pre2022("CrackedLava",9438582231L,9438508402L,9438508790L,9438509046L,0);
        pre2022("Salt",9439566986L,9439557976L,9439565809L,9439566688L,0);
        pre2022("Asphalt",9873267379L,9873267247L,9429449876L,9429450346L,0);
        terrain("Grass","Top",9920552044L);terrain("Grass","Side",9932815429L);terrain("Grass","Bottom",9933024903L);
        terrain("Slate","Top",9920600052L);terrain("Slate","Side",9920614301L);terrain("Slate","Bottom",9920600052L);
        terrain("Concrete","Top",9920484334L);terrain("Concrete","Side",9920484334L);terrain("Concrete","Bottom",9920484334L);
        terrain("Brick","Top",9920482992L);terrain("Brick","Side",9920482992L);terrain("Brick","Bottom",9920482992L);
        terrain("Sand","Top",9920591862L);terrain("Sand","Side",9920592389L);terrain("Sand","Bottom",9920591862L);
        terrain("WoodPlanks","Top",9920626896L);terrain("WoodPlanks","Side",9920626896L);terrain("WoodPlanks","Bottom",9920626896L);
        terrain("Rock","Top",10129366149L);terrain("Rock","Side",10129366149L);terrain("Rock","Bottom",10129366149L);
        terrain("Glacier","Top",9920518995L);terrain("Glacier","Side",9920520478L);terrain("Glacier","Bottom",9920521186L);
        terrain("Snow","Top",9920620451L);terrain("Snow","Side",9920621070L);terrain("Snow","Bottom",9920620451L);
        terrain("Sandstone","Top",9920596353L);terrain("Sandstone","Side",9920628394L);terrain("Sandstone","Bottom",9920596353L);
        terrain("Mud","Top",9920578676L);terrain("Mud","Side",9920578676L);terrain("Mud","Bottom",9920578676L);
        terrain("Basalt","Top",9920482224L);terrain("Basalt","Side",9920482224L);terrain("Basalt","Bottom",9920482224L);
        terrain("Ground","Top",9920554695L);terrain("Ground","Side",9920554695L);terrain("Ground","Bottom",9920554695L);
        terrain("CrackedLava","Top",9920485426L);terrain("CrackedLava","Side",9920485426L);terrain("CrackedLava","Bottom",9920485426L);
        terrain("Asphalt","Top",9930003180L);terrain("Asphalt","Side",9930005889L);terrain("Asphalt","Bottom",9930003180L);
        terrain("Cobblestone","Top",9919719550L);terrain("Cobblestone","Side",9919719550L);terrain("Cobblestone","Bottom",9919719550L);
        terrain("Ice","Top",9920556429L);terrain("Ice","Side",9920556887L);terrain("Ice","Bottom",9920556429L);
        terrain("LeafyGrass","Top",9920558145L);terrain("LeafyGrass","Side",9933025110L);terrain("LeafyGrass","Bottom",9933025110L);
        terrain("Salt","Top",9920590478L);terrain("Salt","Side",9920590955L);terrain("Salt","Bottom",9920590478L);
        terrain("Limestone","Top",9920561624L);terrain("Limestone","Side",9920562806L);terrain("Limestone","Bottom",9920561624L);
        terrain("Pavement","Top",9920580094L);terrain("Pavement","Side",9920580503L);terrain("Pavement","Bottom",9920580094L);
        terrainPre("Asphalt",7547349715L,7547350415L,7551984908L);
        terrainPre("Basalt",7551975939L,7547348152L,7551977581L);
        terrainPre("Brick",7547631333L,7547633037L,7546657679L);
        terrainPre("Cobblestone",7551992689L,7547351364L,7547351553L);
        terrainPre("Concrete",7547196561L,7547337919L,7547197958L);
        terrainPre("CrackedLava",7551980711L,7547320674L,7551982079L);
        terrainPre("Glacier",7547646888L,7551930815L,7551932698L);
        terrainPre("Grass",7547307376L,7547336606L,7547308019L);
        terrainPre("Ground",7547348623L,7547348887L,7547349016L);
        terrainPre("Ice",7547352634L,7547651999L,7547652934L);
        terrainPre("LeafyGrass",7546663659L,7546664288L,7546664614L);
        terrainPre("Limestone",7547206319L,7547670319L,7547671387L);
        terrainPre("Mud",7551972606L,7552022188L,7552023936L);
        terrainPre("Pavement",7547678151L,7547207799L,7547207869L);
        terrainPre("Rock",7546659890L,7546660701L,7547643804L);
        terrainPre("Salt",7546666647L,7547660879L,7547661939L);
        terrainPre("Sand",7547635114L,7547311493L,7546658153L);
        terrainPre("Sandstone",7547202858L,7547204511L,7551954003L);
        terrainPre("Slate",7547309616L,7546656859L,7547626537L);
        terrainPre("Snow",7547315875L,7547201338L,7547316776L);
        terrainPre("WoodPlanks",7547637836L,7547639230L,7547640511L);
    }
    private static void current(String name,long pack,long color,long normal,long roughness,long metalness){CURRENT_SET.put(name,new Ids(pack,color,normal,roughness,metalness));}
    private static void pre2022(String name,long pack,long color,long normal,long roughness,long metalness){PRE2022_SET.put(name,new Ids(pack,color,normal,roughness,metalness));}
    private static void terrain(String name,String face,long pack){TERRAIN_SET.put(name+":"+face,new Ids(pack,0,0,0,0));}
    private static void terrainPre(String name,long color,long normal,long roughness){TERRAIN_PRE_SET.put(name+":Top",new Ids(0,color,normal,roughness,0));}

    public static final class Maps {
        public final String key;
        public ResourceLocation color;
        public ResourceLocation surface;
        public ResourceLocation detail;
        public float detailTile=1;
        public boolean organic,shifted;
        public float farTile,farReach=1;
        public float uvScale=1;
        public int surfaceMode;
        public float[] tint={1,1,1},glowColor={0,0,0};
        public boolean colorMapped(){return color!=WHITE;}
        public boolean colorGain(){return color!=WHITE&&!packed;}
        volatile boolean packed;
        public ResourceLocation glow;
        public boolean lenient;
        volatile boolean retired;
        long glowId;
        boolean patterned;
        public float roughness;
        public float metalness;
        public int width;
        public int cap = 1024;
        public volatile boolean ready;
        public volatile boolean failed;
        public String failure;
        long bytes;
        Maps(String key){this.key=key;}
    }

    private static final Map<String,Maps> SETS=new LinkedHashMap<>(32,.75f,true);
    private static final Map<String,String> FAILURES=new LinkedHashMap<>();
    private static final java.util.Set<String> LOCAL=java.util.Set.of("Plastic","SmoothPlastic","Neon","ForceField","Water","Air");
    private static final java.util.Set<String> ORGANIC=java.util.Set.of("Asphalt","Basalt","Concrete","CorrodedMetal","Glacier","Grass","Ground","Ice","LeafyGrass","Limestone","Mud","Rock","Sand","Sandstone","Slate","Snow","Wood");
    private static final java.util.Set<String> SHIFTED=java.util.Set.of("Cobblestone","CrackedLava","DiamondPlate","Fabric","Foil","Granite","Leather","Marble","Metal","Pavement","Pebble","Plaster","Salt");
    private static ResourceLocation noise;
    private static boolean noiseRequested;
    private static final float SHIFT_RANGE=100f,PART_STUDS_PER_TILE=8f,VARIANT_STUDS_PER_TILE=10f;
    private static AvatarPipeline pipeline;
    private static int serial;
    private static long textureBytes;
    static final int MAX_SETS=96;
    public static final int SURFACE_OVERLAY=1,SURFACE_TRANSPARENCY=2,SURFACE_TINT=3,SURFACE_OPAQUE=4,SURFACE_PART_COLOR=5;
    private static final float DEFAULT_ROUGHNESS=128f/255f,EMISSIVE_SCALE=.88f;
    private static final int MAX_APPEARANCES=512;
    private static final long TILED_BUDGET=768L*1024*1024,APPEARANCE_BUDGET=1024L*1024*1024;
    private static final com.roblocraft.luau.env.types.RbxColor3 NO_TINT=new com.roblocraft.luau.env.types.RbxColor3(1f,1f,1f);
    private static final Map<String,Maps> APPEARANCES=new LinkedHashMap<>(64,.75f,true);
    private record Bound(Maps maps,long tick) {}
    private record Mips(int width,int height,byte[][] levels) {
        long bytes(){long total=0;for(byte[] level:levels)total+=level.length;return total;}
    }
    private static final Map<Instance,Bound> BOUND=new WeakHashMap<>();
    private static long appearanceBytes;
    private static final java.util.concurrent.ThreadPoolExecutor SURFACE_LOADER=new java.util.concurrent.ThreadPoolExecutor(1,1,30,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.LinkedBlockingQueue<>(),r->{Thread t=new Thread(r,"Surface appearance maps");t.setDaemon(true);return t;});

    static AvatarPipeline pipeline(){
        if(pipeline!=null)return pipeline;
        return pipeline=new AvatarPipeline(new AvatarHttp(),new AvatarCache(Minecraft.getInstance().gameDirectory.toPath()),com.roblocraft.client.roblox.UsernameClient.key());
    }

    public static boolean local(String material){return material==null||LOCAL.contains(material);}

    private static String watched="";
    public static void watch(Instance service){
        String key=service==null?"":Visuals.text(service,"_MaterialOverrides")+use2022(service);
        if(key.equals(watched))return;
        watched=key;
        synchronized(PartMaterials.class){version++;}
    }

    public static boolean use2022(Instance service){return service==null||Visuals.bool(service,"Use2022Materials",true);}

    public static Maps get(String material,Instance materialService){
        boolean plastic="Plastic".equals(material);
        if(material==null||!plastic&&local(material))return null;
        if(materialService!=null){
            String override=Visuals.overrides(materialService).get(material);
            if(override!=null&&!override.isEmpty()){Maps maps=variant(override,materialService,material);if(maps!=null)return maps;}
        }
        boolean current=use2022(materialService);
        if(plastic)return plastic(current);
        Ids ids=current?CURRENT_SET.get(material):PRE2022_SET.get(material);
        if(ids==null)ids=CURRENT_SET.get(material);
        if(ids==null)return null;
        Maps maps=request((current?"c:":"p:")+material,ids.color(),ids.normal(),ids.roughness(),ids.metalness(),ids.pack(),0,0);
        return current?pattern(maps,material):maps;
    }

    public static float shiftU(long seed){return (seed&0xffff)/65536f*SHIFT_RANGE;}

    public static float shiftV(long seed){return (seed>>>16&0xffff)/65536f*SHIFT_RANGE;}

    private static Maps pattern(Maps maps,String material){
        if(maps==null||maps.patterned)return maps;
        maps.patterned=true;
        maps.organic=ORGANIC.contains(material);
        maps.shifted=maps.organic||SHIFTED.contains(material);
        switch(material){
            case "Cobblestone","Salt","Fabric"->{maps.farTile=.6f;maps.farReach=150f;}
            case "Foil"->{maps.farTile=.25f;maps.farReach=225f;}
            default->{}
        }
        return maps;
    }

    public static ResourceLocation noise(){
        synchronized(PartMaterials.class){
            if(noise!=null||noiseRequested)return noise;
            noiseRequested=true;
        }
        try{
            com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(()->{
                try{
                    BufferedImage image=AvatarPipeline.image(LuauFxClient.assets().builtinTexture("noise.dds"));
                    Minecraft.getInstance().execute(()->{
                        ResourceLocation name=register(image,"noise");
                        synchronized(PartMaterials.class){noise=name;version++;}
                    });
                }catch(Exception ex){
                    com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material","noise",ex));
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException ex){
            synchronized(PartMaterials.class){noiseRequested=false;}
        }
        return null;
    }

    public static Maps variant(String name,Instance materialService,String material){
        if(name==null||name.isEmpty()||materialService==null)return null;
        for(Instance i:materialService.children()){
            if(!i.isA("MaterialVariant")||!i.name().equals(name))continue;
            if(material!=null&&!material.equals(Visuals.text(i,"BaseMaterial")))continue;
            long pack=id(Visuals.text(i,"TexturePack")),color=id(Visuals.text(i,"ColorMap")),normal=id(Visuals.text(i,"NormalMap")),roughness=id(Visuals.text(i,"RoughnessMap")),metalness=id(Visuals.text(i,"MetalnessMap"));
            boolean organic="Organic".equals(Visuals.text(i,"MaterialPattern"));
            float studs=(float)Visuals.number(i,"StudsPerTile",VARIANT_STUDS_PER_TILE);
            if(studs<=0)studs=VARIANT_STUDS_PER_TILE;
            Maps maps=request("v"+pack+":"+color+":"+normal+":"+roughness+":"+metalness+":"+studs+":"+organic,color,normal,roughness,metalness,pack,DEFAULT_ROUGHNESS,0);
            if(maps!=null){maps.organic=organic;maps.uvScale=PART_STUDS_PER_TILE/studs;}
            return maps;
        }
        return null;
    }

    public static Maps appearance(Instance node){
        if(node==null)return null;
        long tick=(System.nanoTime()+(System.identityHashCode(node)&0xfffffffL))>>>28;
        synchronized(PartMaterials.class){
            Bound bound=BOUND.get(node);
            if(bound==null||bound.tick()!=tick){bound=new Bound(bind(node),tick);BOUND.put(node,bound);}
            Maps maps=bound.maps();
            return maps!=null&&maps.ready?maps:null;
        }
    }

    private static String mapRef(Instance node,String name){
        String content=Visuals.text(node,name+"Content");
        return content.isEmpty()?Visuals.text(node,name):content;
    }

    private static Maps bind(Instance node){
        long pack=id(mapRef(node,"TexturePack")),color=id(mapRef(node,"ColorMap")),normal=id(mapRef(node,"NormalMap")),rough=id(mapRef(node,"RoughnessMap")),metal=id(mapRef(node,"MetalnessMap")),glow=id(mapRef(node,"EmissiveMask"));
        int mode=switch(Visuals.text(node,"AlphaMode")){case "Transparency"->SURFACE_TRANSPARENCY;case "TintMask"->SURFACE_TINT;case "Opaque"->SURFACE_OPAQUE;default->SURFACE_OVERLAY;};
        var tint=Visuals.color(node,"Color",NO_TINT);
        var glowTint=Visuals.color(node,"EmissiveTint",NO_TINT);
        float strength=EMISSIVE_SCALE*(float)Visuals.number(node,"EmissiveStrength",1);
        String key="a"+pack+":"+color+":"+normal+":"+rough+":"+metal+":"+glow+":"+mode+":"+tint.r+":"+tint.g+":"+tint.b+":"+strength+":"+glowTint.r+":"+glowTint.g+":"+glowTint.b;
        Maps existing=APPEARANCES.get(key);
        if(existing!=null)return existing.failed?null:existing;
        while(!APPEARANCES.isEmpty()&&(APPEARANCES.size()>=MAX_APPEARANCES||appearanceBytes>APPEARANCE_BUDGET)){
            var oldest=APPEARANCES.entrySet().iterator().next();
            APPEARANCES.remove(oldest.getKey());
            retire(oldest.getValue());
        }
        Maps created=new Maps(key);
        created.lenient=true;
        created.surfaceMode=mode;
        created.tint=new float[]{tint.r,tint.g,tint.b};
        created.glowColor=new float[]{strength*glowTint.r,strength*glowTint.g,strength*glowTint.b};
        created.glowId=glow;
        created.cap=appearanceBytes>APPEARANCE_BUDGET/2?512:1024;
        APPEARANCES.put(key,created);
        load(created,color,normal,rough,metal,pack,DEFAULT_ROUGHNESS,0);
        return created;
    }

    public static Maps terrain(String material,String face,Instance materialService){
        if(material==null||material.equals("Air")||material.equals("Water"))return null;
        if(materialService!=null){
            String override=Visuals.overrides(materialService).get(material);
            if(override!=null&&!override.isEmpty()){
                Maps maps=variant(override,materialService,material);
                if(maps!=null)return maps;
            }
        }
        if(use2022(materialService)){
            Ids ids=TERRAIN_SET.get(material+":"+face);
            if(ids==null)ids=TERRAIN_SET.get(material+":Top");
            if(ids==null)return null;
            return request("t:"+material+":"+face,0,0,0,0,ids.pack(),0,0);
        }
        Ids ids=TERRAIN_PRE_SET.get(material+":Top");
        if(ids==null)return null;
        return request("tp:"+material,ids.color(),ids.normal(),ids.roughness(),0,0,0,0);
    }

    public record TerrainSource(String key,long pack,long color,long normal,long rough,long metal,float studs,boolean variant,boolean organic){}

    public static TerrainSource terrainSource(String material,String face,Instance service){
        if(service!=null){
            String override=Visuals.overrides(service).get(material);
            if(override!=null&&!override.isEmpty())for(Instance i:service.children()){
                if(!i.isA("MaterialVariant")||!i.name().equals(override)||!material.equals(Visuals.text(i,"BaseMaterial")))continue;
                Instance use=i;
                for(Instance detail:i.children())if(detail.isA("TerrainDetail")&&face.equals(Visuals.text(detail,"Face"))){use=detail;break;}
                long pack=id(Visuals.text(use,"TexturePack")),color=id(Visuals.text(use,"ColorMap")),normal=id(Visuals.text(use,"NormalMap")),rough=id(Visuals.text(use,"RoughnessMap")),metal=id(Visuals.text(use,"MetalnessMap"));
                float studs=(float)Visuals.number(use,"StudsPerTile",VARIANT_STUDS_PER_TILE);
                return new TerrainSource("v"+pack+":"+color+":"+normal+":"+rough+":"+metal,pack,color,normal,rough,metal,studs>0?studs:VARIANT_STUDS_PER_TILE,true,"Organic".equals(Visuals.text(use,"MaterialPattern")));
            }
        }
        if(use2022(service)){
            Ids ids=TERRAIN_SET.get(material+":"+face);
            if(ids==null)ids=TERRAIN_SET.get(material+":Top");
            return ids==null?null:new TerrainSource("t"+ids.pack(),ids.pack(),0,0,0,0,0,false,false);
        }
        Ids ids=TERRAIN_PRE_SET.get(material+":Top");
        return ids==null?null:new TerrainSource("p"+ids.color(),0,ids.color(),ids.normal(),ids.roughness(),0,0,false,false);
    }

    private static int[] boxed(BufferedImage image,int size){
        if(image==null)return null;
        int width=image.getWidth(),height=image.getHeight();
        int[] source=image.getRGB(0,0,width,height,null,0,width),out=new int[size*size];
        for(int y=0;y<size;y++){
            int y0=y*height/size,y1=Math.max(y0+1,(y+1)*height/size);
            for(int x=0;x<size;x++){
                int x0=x*width/size,x1=Math.max(x0+1,(x+1)*width/size);
                int a=0,r=0,g=0,b=0;
                for(int sy=y0;sy<y1;sy++)for(int sx=x0;sx<x1;sx++){
                    int pixel=source[sy*width+sx];
                    a+=pixel>>>24;r+=pixel>>16&255;g+=pixel>>8&255;b+=pixel&255;
                }
                int count=(x1-x0)*(y1-y0),half=count/2;
                out[y*size+x]=(a+half)/count<<24|(r+half)/count<<16|(g+half)/count<<8|(b+half)/count;
            }
        }
        return out;
    }

    private static final int MIP_COLOR=0,MIP_PART=1,MIP_TERRAIN=2;
    private static final int[] PACK_GAMMA=new int[256];
    static{for(int i=0;i<256;i++){double v=i/255.0,l=v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);PACK_GAMMA[i]=(int)Math.round(Math.sqrt(l)*255);}}

    public static byte[][][] terrainLayer(TerrainSource source,int size)throws Exception{
        AvatarPipeline avatar=pipeline();
        long color=source.color(),normal=source.normal(),rough=source.rough(),height=0,emissive=0;
        if(source.pack()>0){
            String xml=new String(avatar.model(source.pack()),java.nio.charset.StandardCharsets.UTF_8);
            long value;
            if((value=tag(xml,"color"))>0)color=value;
            if((value=tag(xml,"normal"))>0)normal=value;
            if((value=tag(xml,"roughness"))>0)rough=value;
            if((value=tag(xml,"height"))>0)height=value;
            if((value=tag(xml,"emissive"))>0)emissive=value;
        }
        BufferedImage colorImage=color>0?AvatarPipeline.image(avatar.model(color)):null,normalImage=normal>0?AvatarPipeline.image(avatar.model(normal)):null,roughImage=rough>0?AvatarPipeline.image(avatar.model(rough)):null,heightImage=height>0?AvatarPipeline.image(avatar.model(height)):null;
        BufferedImage colorOut=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB),surfaceOut=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        int[] normals=new int[size*size];
        int[] colorArea=boxed(colorImage,size),roughArea=boxed(roughImage,size),heightArea=boxed(heightImage,size);
        float[] spread=new float[size*size];
        int[] normalArea=boxedNormals(normalImage,size,spread);
        for(int y=0;y<size;y++)for(int x=0;x<size;x++){
            int at=y*size+x;
            int albedo=colorArea==null?0xffffffff:colorArea[at];
            colorOut.setRGB(x,y,source.variant()?packColor(albedo):albedo);
            int normalPixel=normalArea==null?0x8080:normalArea[at];
            int nx=normalPixel>>8&255,ny=normalPixel&255;
            int r=roughArea==null?128:widenedRough((roughArea[at]>>16&255)/255f,spread[at]);
            normals[at]=nx<<8|ny;
            surfaceOut.setRGB(x,y,(nx<<16)|(ny<<8)|r);
        }
        byte[] derived=heightImage==null?com.roblocraft.client.terrain.NormalHeight.fromNormals(normals,size):null;
        for(int y=0;y<size;y++)for(int x=0;x<size;x++){
            int h=derived!=null?derived[y*size+x]&255:heightArea[y*size+x]>>16&255;
            surfaceOut.setRGB(x,y,h<<24|surfaceOut.getRGB(x,y)&0xffffff);
        }
        int[] emissiveArea=emissive>0?boxed(AvatarPipeline.image(avatar.model(emissive)),size):null;
        byte[][] emissiveLevels=null;
        if(emissiveArea!=null){
            BufferedImage emissiveOut=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<size;y++)for(int x=0;x<size;x++)emissiveOut.setRGB(x,y,0xff000000|emissiveArea[y*size+x]&0xffffff);
            emissiveLevels=mips(emissiveOut,MIP_COLOR).levels();
        }
        return new byte[][][]{mips(colorOut,MIP_COLOR).levels(),mips(surfaceOut,MIP_TERRAIN).levels(),emissiveLevels};
    }

    private static int packColor(int pixel){
        return pixel&0xff000000|PACK_GAMMA[pixel>>16&255]<<16|PACK_GAMMA[pixel>>8&255]<<8|PACK_GAMMA[pixel&255];
    }

    private static int widenedRough(float rough,float spread){
        if(spread<=0)return Math.round(rough*255f);
        return Math.round(Math.min((float)Math.sqrt(Math.sqrt(rough*rough*rough*rough+spread)),1f)*255f);
    }

    private static float normalSpread(double length){
        double r=Math.min(length,.9999);
        return (float)(2*(1-r*r)/(3*r-r*r*r));
    }

    private static final double MIN_NORMAL_BLUE=.25;
    private static int unitNormal(int pixel){
        double nx=(pixel>>16&255)/127.5-1,ny=(pixel>>8&255)/127.5-1,nz=(pixel&255)/127.5-1;
        if(nz<MIN_NORMAL_BLUE)return pixel;
        double real=Math.sqrt(nx*nx+ny*ny+nz*nz);
        return (int)Math.round((nx/real+1)*127.5)<<16|(int)Math.round((ny/real+1)*127.5)<<8|pixel&255;
    }

    private static int[] boxedNormals(BufferedImage image,int size,float[] spread){
        if(image==null)return null;
        int width=image.getWidth(),height=image.getHeight();
        int[] source=image.getRGB(0,0,width,height,null,0,width),out=new int[size*size];
        for(int y=0;y<size;y++){
            int y0=y*height/size,y1=Math.max(y0+1,(y+1)*height/size);
            for(int x=0;x<size;x++){
                int x0=x*width/size,x1=Math.max(x0+1,(x+1)*width/size);
                double mx=0,my=0,mz=0,fx=0,fy=0,fz=0;
                for(int sy=y0;sy<y1;sy++)for(int sx=x0;sx<x1;sx++){
                    int pixel=source[sy*width+sx];
                    double nx=(pixel>>16&255)/127.5-1,ny=(pixel>>8&255)/127.5-1,nz=(pixel&255)/127.5-1,d=nx*nx+ny*ny,px=nx,py=ny;
                    if(d>1){double scale=1/Math.sqrt(d);px*=scale;py*=scale;d=1;}
                    double pz=Math.sqrt(1-d);
                    fx+=px;fy+=py;fz+=pz;
                    if(nz>=MIN_NORMAL_BLUE){double real=Math.sqrt(nx*nx+ny*ny+nz*nz);mx+=nx/real;my+=ny/real;mz+=nz/real;}
                    else{mx+=px;my+=py;mz+=pz;}
                }
                int count=(x1-x0)*(y1-y0);
                mx/=count;my/=count;mz/=count;
                double length=Math.max(Math.sqrt(mx*mx+my*my+mz*mz),.001);
                if(count>1)spread[y*size+x]=normalSpread(Math.max(Math.sqrt(fx*fx+fy*fy+fz*fz)/count,.001));
                out[y*size+x]=(int)Math.round((mx/length+1)*127.5)<<8|(int)Math.round((my/length+1)*127.5);
            }
        }
        return out;
    }

    public static int atlasOverlay(int surfaceCode){
        int row=switch(surfaceCode){case 1->1;case 2->3;case 3,4->2;case 5->4;default->0;};
        return row<<16;
    }

    private static Maps plastic(boolean current){
        synchronized(PartMaterials.class){
            int slot=current?0:1;
            if(PLASTIC[slot]==null){
                PLASTIC[slot]=new Maps(current?"plastic":"plastic-pre2022");
                loadPlastic(PLASTIC[slot],current?PLASTIC_DETAIL_CURRENT:PLASTIC_DETAIL_PRE2022);
            }
            return PLASTIC[slot].ready?PLASTIC[slot]:null;
        }
    }

    private static void loadPlastic(Maps set,long detailPack){
        try{
            com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(()->{
                try{
                    var assets=LuauFxClient.assets();
                    BufferedImage diffuse=AvatarPipeline.image(assets.builtinTexture("plastic/diffuse.dds"));
                    BufferedImage normal=alphaGreen(AvatarPipeline.image(assets.builtinTexture("plastic/normal.dds")));
                    BufferedImage cloud=cloudDetail(detailPack);
                    BufferedImage detail=cloud!=null?cloud:alphaGreen(AvatarPipeline.image(assets.builtinTexture("plastic/normaldetail.dds")));
                    float tile=cloud!=null?1f:BUILTIN_DETAIL_TILE;
                    Minecraft.getInstance().execute(()->uploadPlastic(set,diffuse,normal,detail,tile));
                }catch(Exception ex){
                    synchronized(set){set.failed=true;set.failure=AssetFailures.reason("material",ex);}
                    synchronized(PartMaterials.class){FAILURES.put(set.key,set.failure);}
                    com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material",set.key,ex));
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException ex){
            synchronized(set){set.failed=true;set.failure="Material queue is full";}
        }
    }

    private static BufferedImage cloudDetail(long pack){
        try{
            AvatarPipeline avatar=pipeline();
            long normal=tag(new String(avatar.model(pack),java.nio.charset.StandardCharsets.UTF_8),"normal");
            com.roblocraft.Roblocraft.LOGGER.info("[Material] plastic detail pack {} normal {}",pack,normal);
            return normal>0?AvatarPipeline.image(avatar.model(normal)):null;
        }catch(Exception ex){
            com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material","plastic detail "+pack,ex));
            return null;
        }
    }

    private static BufferedImage alphaGreen(BufferedImage image){
        int w=image.getWidth(),h=image.getHeight();
        BufferedImage out=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int pixel=image.getRGB(x,y);
            out.setRGB(x,y,0xff000000|(pixel>>>24)<<16|(pixel&0xff00)|128);
        }
        return out;
    }

    private static void uploadPlastic(Maps set,BufferedImage diffuse,BufferedImage normal,BufferedImage detail,float tile){
        try{
            ResourceLocation colorName=register(diffuse,"atlas"),surfaceName=register(normal,"atlas"),detailName=register(detail,"atlas");
            synchronized(set){
                set.color=colorName;
                set.surface=surfaceName;
                set.detail=detailName;
                set.detailTile=tile;
                set.roughness=PLASTIC_ROUGHNESS;
                set.metalness=0;
                set.width=diffuse.getWidth();
                set.ready=true;
            }
            synchronized(PartMaterials.class){version++;}
            com.roblocraft.Roblocraft.LOGGER.info("[Material] {} atlas {}x{} detail {}x{} tile {}",set.key,diffuse.getWidth(),diffuse.getHeight(),detail.getWidth(),detail.getHeight(),tile);
        }catch(RuntimeException ex){
            synchronized(set){set.failed=true;set.failure="Texture upload failed";}
            synchronized(PartMaterials.class){FAILURES.put(set.key,set.failure);}
            com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material",set.key,ex));
        }
    }

    private static long id(String value){
        if(value==null||value.isBlank())return 0;
        return com.roblocraft.luau.mc.FxAssets.id(value);
    }

    public static synchronized int version(){return version;}
    private static int version;

    private static Maps request(String key,long colorId,long normalId,long roughnessId,long metalnessId,long packId,float roughnessScalar,float metalnessScalar){
        synchronized(PartMaterials.class){
            Maps existing=SETS.get(key);
            if(existing!=null)return existing.failed?null:existing.ready?existing:null;
            while(!SETS.isEmpty()&&(SETS.size()>=MAX_SETS||textureBytes>TILED_BUDGET)){
                var oldest=SETS.entrySet().iterator().next();
                SETS.remove(oldest.getKey());
                retire(oldest.getValue());
            }
            Maps created=new Maps(key);
            created.lenient=key.startsWith("v");
            created.cap=key.startsWith("t:")||key.startsWith("tp:")?512:1024;
            SETS.put(key,created);
            load(created,colorId,normalId,roughnessId,metalnessId,packId,roughnessScalar,metalnessScalar);
            return null;
        }
    }

    private static void retire(Maps set){
        ResourceLocation color=set.color,surface=set.surface,glow=set.glow;
        set.color=null;
        set.surface=null;
        set.glow=null;
        set.ready=false;
        set.retired=true;
        synchronized(PartMaterials.class){release(set);}
        Minecraft mc=client();
        if(mc==null)return;
        mc.execute(()->{
            for(ResourceLocation loc:new ResourceLocation[]{color,surface,glow}){
                if(loc==null||loc==WHITE||mc.getTextureManager().getTexture(loc)==null)continue;
                mc.getTextureManager().register(loc,new DynamicTexture(new NativeImage(1,1,false)));
            }
        });
    }

    private static void release(Maps set){
        if(set.lenient&&set.surfaceMode>0)appearanceBytes-=set.bytes;
        else textureBytes-=set.bytes;
        set.bytes=0;
    }

    private static BufferedImage map(AvatarPipeline avatar,long id,Maps set)throws Exception{
        if(id<=0)return null;
        try{
            return AvatarPipeline.image(avatar.model(id));
        }catch(Exception ex){
            if(!set.lenient)throw ex;
            com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material",set.key+" map "+id,ex));
            return null;
        }
    }

    private static void load(Maps set,long colorId,long normalId,long roughnessId,long metalnessId,long packId,float roughnessScalar,float metalnessScalar){
        try{
            (set.surfaceMode>0?SURFACE_LOADER:com.roblocraft.luau.mc.FxAssets.EXECUTOR).execute(()->{
                try{
                    AvatarPipeline avatar=pipeline();
                    long color=colorId,normal=normalId,rough=roughnessId,metal=metalnessId,glow=set.glowId;
                    if(packId>0){
                        try{
                            String xml=new String(avatar.model(packId),java.nio.charset.StandardCharsets.UTF_8);
                            long packedColor=tag(xml,"color"),packedNormal=tag(xml,"normal"),packedRough=tag(xml,"roughness"),packedMetal=tag(xml,"metalness"),packedGlow=tag(xml,"emissive");
                            if(packedColor>0)color=packedColor;
                            if(packedNormal>0)normal=packedNormal;
                            if(packedRough>0)rough=packedRough;
                            if(packedMetal>0)metal=packedMetal;
                            if(packedGlow>0)glow=packedGlow;
                        }catch(Exception ex){
                            if(!set.lenient)throw ex;
                            com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material",set.key+" pack",ex));
                        }
                    }
                    BufferedImage colorImage=NO_COLOR_MAP.contains(set.key)?null:map(avatar,color,set);
                    BufferedImage normalImage=map(avatar,normal,set),roughImage=map(avatar,rough,set),metalImage=map(avatar,metal,set),glowImage=map(avatar,glow,set);
                    if(!set.lenient&&colorImage==null&&normalImage==null)throw new java.io.IOException("Material has no maps");
                    if(colorImage==null&&set.surfaceMode==SURFACE_OVERLAY)set.surfaceMode=SURFACE_PART_COLOR;
                    int width=1,height=1;
                    for(BufferedImage image:new BufferedImage[]{normalImage,roughImage,metalImage})if(image!=null){width=Math.max(width,Math.min(set.cap,image.getWidth()));height=Math.max(height,Math.min(set.cap,image.getHeight()));}
                    float averageRoughness=roughImage!=null?weighted(roughImage):roughnessScalar;
                    float averageMetalness=metalImage!=null?weighted(metalImage):metalnessScalar;
                    BufferedImage colorOut=colorImage==null?null:resize(colorImage,Math.min(set.cap,colorImage.getWidth()),Math.min(set.cap,colorImage.getHeight()));
                    if(colorOut!=null&&set.lenient&&packId>0){
                        BufferedImage converted=new BufferedImage(colorOut.getWidth(),colorOut.getHeight(),BufferedImage.TYPE_INT_ARGB);
                        for(int y=0;y<colorOut.getHeight();y++)for(int x=0;x<colorOut.getWidth();x++)converted.setRGB(x,y,packColor(colorOut.getRGB(x,y)));
                        colorOut=converted;
                        set.packed=true;
                    }
                    BufferedImage glowOut=glowImage==null?null:resize(glowImage,Math.min(set.cap,glowImage.getWidth()),Math.min(set.cap,glowImage.getHeight()));
                    BufferedImage surfaceOut=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
                    for(int y=0;y<height;y++)for(int x=0;x<width;x++){
                        int normalPixel=normalImage==null?0x00808080:packId>0?unitNormal(sample(normalImage,x,y,width,height)):sample(normalImage,x,y,width,height);
                        int nx=normalPixel>>16&255,ny=normalPixel>>8&255;
                        float length=(float)Math.sqrt((nx/127.5-1)*(nx/127.5-1)+(ny/127.5-1)*(ny/127.5-1));
                        if(length>1){float scale=1/length;nx=(int)Math.round((nx/127.5-1)*scale*127.5+127.5);ny=(int)Math.round((ny/127.5-1)*scale*127.5+127.5);}
                        int r=roughImage==null?Math.round(roughnessScalar*255):sample(roughImage,x,y,width,height)>>16&255;
                        int m=metalImage==null?Math.round(metalnessScalar*255):sample(metalImage,x,y,width,height)>>16&255;
                        surfaceOut.setRGB(x,y,(m<<24)|(nx<<16)|(ny<<8)|r);
                    }
                    Mips colorMips=colorOut==null?null:mips(colorOut,MIP_COLOR),surfaceMips=mips(surfaceOut,MIP_PART),glowMips=glowOut==null?null:mips(glowOut,MIP_COLOR);
                    long bytes=(colorMips==null?0:colorMips.bytes())+surfaceMips.bytes()+(glowMips==null?0:glowMips.bytes());
                    synchronized(PartMaterials.class){
                        if(set.retired)return;
                        set.bytes=bytes;
                        if(set.lenient&&set.surfaceMode>0)appearanceBytes+=bytes;
                        else textureBytes+=bytes;
                    }
                    Minecraft.getInstance().execute(()->upload(set,colorMips,surfaceMips,glowMips,averageRoughness,averageMetalness));
                }catch(Exception ex){
                    synchronized(set){set.failed=true;set.failure=AssetFailures.reason("material",ex);}
                    synchronized(PartMaterials.class){FAILURES.put(set.key,set.failure);}
                    com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material",set.key,ex));
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException ex){
            synchronized(set){set.failed=true;set.failure="Material queue is full";}
        }
    }

    private static long tag(String xml,String name){
        Matcher m=Pattern.compile("<"+name+">(\\d+)</"+name+">").matcher(xml);
        return m.find()?Long.parseLong(m.group(1)):0;
    }

    private static int sample(BufferedImage image,int x,int y,int width,int height){
        return image.getRGB(Math.clamp(x*image.getWidth()/width,0,image.getWidth()-1),Math.clamp(y*image.getHeight()/height,0,image.getHeight()-1));
    }

    private static BufferedImage resize(BufferedImage image,int width,int height){
        if(image.getWidth()==width&&image.getHeight()==height)return image;
        BufferedImage out=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<height;y++)for(int x=0;x<width;x++)out.setRGB(x,y,sample(image,x,y,width,height));
        return out;
    }

    private static float weighted(BufferedImage image){
        long sum=0,count=0;
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
            int pixel=image.getRGB(x,y);
            if((pixel>>>24)<16)continue;
            sum+=pixel>>16&255;
            count++;
        }
        return count==0?0:sum/(count*255f);
    }

    private static void upload(Maps set,Mips color,Mips surface,Mips glow,float roughness,float metalness){
        if(set.retired){
            synchronized(PartMaterials.class){release(set);}
            return;
        }
        try{
            ResourceLocation colorName=color==null?WHITE:register(color,"color"),surfaceName=register(surface,"surface"),glowName=glow==null?null:register(glow,"glow");
            synchronized(set){
                set.color=colorName;
                set.surface=surfaceName;
                set.glow=glowName;
                set.roughness=roughness;
                set.metalness=metalness;
                set.width=color==null?surface.width():color.width();
                set.ready=true;
            }
            if(set.surfaceMode==0)synchronized(PartMaterials.class){version++;}
            com.roblocraft.Roblocraft.LOGGER.info("[Material] {} loaded {}x{} roughness {} metalness {}",set.key,set.width,color==null?surface.height():color.height(),String.format(java.util.Locale.ROOT,"%.3f",roughness),String.format(java.util.Locale.ROOT,"%.3f",metalness));
        }catch(RuntimeException ex){
            synchronized(set){set.failed=true;set.failure="Texture upload failed";}
            synchronized(PartMaterials.class){FAILURES.put(set.key,set.failure);}
            com.roblocraft.Roblocraft.LOGGER.warn(AssetFailures.message("material",set.key,ex));
        }
    }

    public static void anisotropy(){
        if(org.lwjgl.opengl.GL.getCapabilities().GL_EXT_texture_filter_anisotropic)org.lwjgl.opengl.GL11.glTexParameterf(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,Math.min(MAX_ANISOTROPY,org.lwjgl.opengl.GL11.glGetFloat(org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
    }

    private static float[][] halve(float[][] channels,int w,int h,int nw,int nh){
        float[][] next=new float[channels.length][nw*nh];
        for(int y=0;y<nh;y++)for(int x=0;x<nw;x++){
            int i=y*nw+x;
            for(int ch=0;ch<channels.length;ch++){
                float sum=0;
                for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++){
                    int sx=Math.min(x*2+dx,w-1),sy=Math.min(y*2+dy,h-1);
                    sum+=channels[ch][sy*w+sx];
                }
                next[ch][i]=sum/4;
            }
        }
        return next;
    }

    private static Mips mips(BufferedImage image,int kind){
        boolean surface=kind!=MIP_COLOR;
        int w=image.getWidth(),h=image.getHeight();
        List<byte[]> levels=new ArrayList<>();
        float[][] pixels=new float[4][w*h];
        float[][] normals=surface?new float[3][w*h]:null;
        byte[] top=new byte[w*h*4];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){int c=image.getRGB(x,y);int i=y*w+x;pixels[0][i]=c>>16&255;pixels[1][i]=c>>8&255;pixels[2][i]=c&255;pixels[3][i]=c>>>24;top[i*4]=(byte)(c>>16);top[i*4+1]=(byte)(c>>8);top[i*4+2]=(byte)c;top[i*4+3]=(byte)(c>>>24);if(surface){float nx=pixels[0][i]/127.5f-1,ny=pixels[1][i]/127.5f-1;normals[0][i]=nx;normals[1][i]=ny;normals[2][i]=(float)Math.sqrt(Math.max(1-nx*nx-ny*ny,0));}}
        levels.add(top);
        while(w>1||h>1){
            int nw=Math.max(1,w/2),nh=Math.max(1,h/2);
            float[][] next=halve(pixels,w,h,nw,nh);
            float[][] nextNormals=surface?halve(normals,w,h,nw,nh):null;
            byte[] level=new byte[nw*nh*4];
            for(int y=0;y<nh;y++)for(int x=0;x<nw;x++){
                int i=y*nw+x;
                level[i*4+3]=(byte)next[3][i];
                if(!surface){level[i*4]=(byte)next[0][i];level[i*4+1]=(byte)next[1][i];level[i*4+2]=(byte)next[2][i];continue;}
                float mx=nextNormals[0][i],my=nextNormals[1][i],mz=nextNormals[2][i],length=Math.max((float)Math.sqrt(mx*mx+my*my+mz*mz),.001f);
                level[i*4]=(byte)Math.round((mx/length+1)*127.5f);level[i*4+1]=(byte)Math.round((my/length+1)*127.5f);
                if(kind==MIP_TERRAIN){level[i*4+2]=(byte)widenedRough(next[2][i]/255f,normalSpread(length));continue;}
                float rough=.089f+.911f*next[2][i]/255f,widened=(float)Math.sqrt(Math.sqrt(rough*rough*rough*rough+Math.max(1-length,0)/length));
                level[i*4+2]=(byte)Math.round(Math.min((widened-.089f)/.911f,1)*255f);
            }
            levels.add(level);
            pixels=next;normals=nextNormals;w=nw;h=nh;
        }
        return new Mips(image.getWidth(),image.getHeight(),levels.toArray(new byte[0][]));
    }

    private static int uploadMips(Mips mips){
        org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_UNPACK_ROW_LENGTH,0);
        org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_UNPACK_SKIP_ROWS,0);
        org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_UNPACK_SKIP_PIXELS,0);
        org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_UNPACK_ALIGNMENT,4);
        int w=mips.width(),h=mips.height();
        java.nio.ByteBuffer buffer=org.lwjgl.system.MemoryUtil.memAlloc(Math.max(4,w*h*4));
        for(int level=0;level<mips.levels().length;level++){
            buffer.clear();
            buffer.put(mips.levels()[level]).flip();
            org.lwjgl.opengl.GL11.glTexImage2D(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,level,org.lwjgl.opengl.GL11.GL_RGBA8,w,h,0,org.lwjgl.opengl.GL11.GL_RGBA,org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE,buffer);
            w=Math.max(1,w/2);h=Math.max(1,h/2);
        }
        org.lwjgl.system.MemoryUtil.memFree(buffer);
        return mips.levels().length-1;
    }

    private static ResourceLocation register(BufferedImage image,String kind){return register(mips(image,kind.equals("surface")?MIP_PART:MIP_COLOR),kind);}

    private static ResourceLocation register(Mips mips,String kind){
        DynamicTexture texture=new DynamicTexture(new NativeImage(1,1,false));
        ResourceLocation name=ResourceLocation.fromNamespaceAndPath("roblocraft","material/"+setSafe(++serial)+"_"+kind);
        Minecraft.getInstance().getTextureManager().register(name,texture);
        int unit=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
        org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        texture.bind();
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL12.GL_TEXTURE_BASE_LEVEL,0);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LEVEL,16);
        int levels=uploadMips(mips);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LEVEL,levels);
        org.lwjgl.opengl.GL11.glTexParameterf(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LOD,levels);
        texture.setFilter(true,true);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER,org.lwjgl.opengl.GL11.GL_LINEAR_MIPMAP_LINEAR);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER,org.lwjgl.opengl.GL11.GL_LINEAR);
        org.lwjgl.opengl.GL11.glTexParameterf(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL14.GL_TEXTURE_LOD_BIAS,0f);
        anisotropy();
        org.lwjgl.opengl.GL13.glActiveTexture(unit);
        return name;
    }

    private static String setSafe(int value){return Integer.toString(value);}

    private static Minecraft client(){
        try{return Minecraft.getInstance();}catch(Throwable ignored){return null;}
    }

    public static void clear(){
        synchronized(PartMaterials.class){
            for(Maps set:SETS.values())retire(set);
            for(Maps set:APPEARANCES.values())retire(set);
            SETS.clear();
            APPEARANCES.clear();
            BOUND.clear();
            FAILURES.clear();
            textureBytes=0;
            appearanceBytes=0;
        }
    }

    public static String stats(){
        int ready=0,loading=0,failed=0;
        synchronized(PartMaterials.class){
            for(Maps set:SETS.values()){
                if(set.ready)ready++;
                else if(set.failed)failed++;
                else loading++;
            }
            return "appearances="+APPEARANCES.size()+" appearanceBytes="+appearanceBytes+" materials="+SETS.size()+" ready="+ready+" loading="+loading+" failed="+failed+" bytes="+textureBytes+" ["+String.join(",",SETS.keySet())+"]";
        }
    }

    public static Map<String,String> failures(){
        synchronized(PartMaterials.class){return new LinkedHashMap<>(FAILURES);}
    }
}
