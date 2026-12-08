package com.roblocraft.client;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.Roblocraft;
import com.roblocraft.parts.PhysicsPartEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

public final class PhysicsPartRenderer extends EntityRenderer<PhysicsPartEntity> {
    private static final boolean PINNED_BLOCKS=!Boolean.getBoolean("roblocraft.movingParts.noPinnedBlocks");
    private static final boolean BLOCK_LOD=!Boolean.getBoolean("roblocraft.movingParts.noBlockLod");
    private static final boolean FLAT_CACHE=!Boolean.getBoolean("roblocraft.movingParts.noFlatCache");
    private final RenderType[] flatTypes=new RenderType[com.roblocraft.physics.Material.values().length];
    private int flatSignature=-1;
    private RenderType flatType(com.roblocraft.physics.Material material){
        int signature=com.roblocraft.client.lighting.RbxRender.signature();
        if(flatSignature!=signature){java.util.Arrays.fill(flatTypes,null);SPRITE_COLORS.clear();flatSignature=signature;}
        int slot=material.ordinal();var type=flatTypes[slot];if(type==null)flatTypes[slot]=type=com.roblocraft.client.lighting.RbxRender.partType(PLAIN,false,VertexFormat.Mode.QUADS,0);return type;
    }
    private static final java.util.IdentityHashMap<net.minecraft.client.renderer.texture.SpriteContents,float[]> SPRITE_COLORS=new java.util.IdentityHashMap<>();
    private static final ResourceLocation PLAIN = texture("part_plain"),
            STUDS = texture("part_studs"),
            INLETS = texture("part_inlets");

    private static long frameNanos=System.nanoTime();
    private final PoseStack scratchPose=new PoseStack();
    private final org.joml.Vector3d centerScratch=new org.joml.Vector3d();
    private final org.joml.Vector3f sizeScratch=new org.joml.Vector3f();
    private final org.joml.Quaternionf rotationScratch=new org.joml.Quaternionf();
    private final net.minecraft.util.RandomSource blockRandom=net.minecraft.util.RandomSource.create(42);
    private final net.minecraft.core.BlockPos.MutableBlockPos tintPosition=new net.minecraft.core.BlockPos.MutableBlockPos();
    private final net.minecraft.core.BlockPos.MutableBlockPos lightProbe=new net.minecraft.core.BlockPos.MutableBlockPos();
    private final SurfaceLight surfaceLight=new SurfaceLight();
    private final FaceLight faceLight=new FaceLight();
    private final Recorder recorder=new Recorder();
    private final PoseStack bakePose=new PoseStack();
    private static final java.util.Map<PhysicsPartEntity,BuildingVisual> BUILDINGS=new java.util.WeakHashMap<>();
    private static final java.util.Map<String,float[]> FILE_MESHES=new java.util.HashMap<>();
    private static final java.util.Map<String,ResourceLocation> F3X_TEXTURES=new java.util.HashMap<>();
    private record BuildingVisual(int revision,net.minecraft.nbt.CompoundTag tag) {}
    private static float currentReflectance;
    private static boolean currentNeon;
    private static final org.joml.Vector3f VERTEX_SCRATCH=new org.joml.Vector3f(),NORMAL_SCRATCH=new org.joml.Vector3f();
    private static final ResourceLocation[] MATERIAL_TEXTURES=new ResourceLocation[com.roblocraft.physics.Material.values().length];
    static {for(var material:com.roblocraft.physics.Material.values())MATERIAL_TEXTURES[material.ordinal()]=material==com.roblocraft.physics.Material.Plastic||material==com.roblocraft.physics.Material.SmoothPlastic||material==com.roblocraft.physics.Material.Neon||material==com.roblocraft.physics.Material.Glass||!com.roblocraft.f3x.F3xServer.MATERIALS.contains(material)?PLAIN:ResourceLocation.fromNamespaceAndPath("roblocraft","textures/f3x/"+material.name().toLowerCase(java.util.Locale.ROOT)+".png");}
    private static final float[][][] FACE_VERTICES = {
        {{-.5f,.5f,.5f},{.5f,.5f,.5f},{.5f,.5f,-.5f},{-.5f,.5f,-.5f}},
        {{-.5f,-.5f,-.5f},{.5f,-.5f,-.5f},{.5f,-.5f,.5f},{-.5f,-.5f,.5f}},
        {{-.5f,-.5f,.5f},{.5f,-.5f,.5f},{.5f,.5f,.5f},{-.5f,.5f,.5f}},
        {{.5f,-.5f,-.5f},{-.5f,-.5f,-.5f},{-.5f,.5f,-.5f},{.5f,.5f,-.5f}},
        {{.5f,-.5f,.5f},{.5f,-.5f,-.5f},{.5f,.5f,-.5f},{.5f,.5f,.5f}},
        {{-.5f,-.5f,-.5f},{-.5f,-.5f,.5f},{-.5f,.5f,.5f},{-.5f,.5f,-.5f}}
    };

    private static final org.joml.Vector3f[] CUBE_CORNERS=new org.joml.Vector3f[8];
    private static final int[][] CORNER_INDICES=new int[6][4];
    static {for(int i=0;i<8;i++)CUBE_CORNERS[i]=new org.joml.Vector3f();for(int side=0;side<6;side++)for(int i=0;i<4;i++){var point=FACE_VERTICES[side][i];CORNER_INDICES[side][i]=(point[0]>0?1:0)|(point[1]>0?2:0)|(point[2]>0?4:0);}}
    private int openLight(PhysicsPartEntity entity, int packed) {
        var level=entity.level();
        int best=packed, bestSum=LightTexture.sky(packed)+LightTexture.block(packed);
        tintPosition.set(entity.getX(),entity.getY(),entity.getZ());
        for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++) {
            lightProbe.set(tintPosition.getX()+dx,tintPosition.getY()+dy,tintPosition.getZ()+dz);
            if(level.getBlockState(lightProbe).isSolidRender(level, lightProbe))continue;
            int sample=LevelRenderer.getLightColor(level, lightProbe);
            int sum=LightTexture.sky(sample)+LightTexture.block(sample);
            if(sum>bestSum){best=sample;bestSum=sum;}
        }
        return best;
    }

    private static long lightStamp(PhysicsPartEntity entity) {
        long time=entity.level().getGameTime();
        return entity.sleeping()||entity.anchored?(time+entity.getId()*7L)/20:time;
    }

    private static long shadeStamp(PhysicsPartEntity entity) {
        long time=entity.level().getGameTime();
        return entity.sleeping()||entity.anchored?(time+entity.getId()*7L)/100:time;
    }

    private static PartVisual visual(PhysicsPartEntity entity) {
        var visual=(PartVisual)entity.clientVisual;
        if(visual==null){visual=new PartVisual();entity.clientVisual=visual;}
        if(visual.version!=entity.dataVersion)visual.reload(entity);
        resolveMaterial(entity,visual);
        LuauFxClient.tweenVisual(entity,visual);
        return visual;
    }

    private static void resolveMaterial(PhysicsPartEntity entity,PartVisual visual) {
        boolean place=com.roblocraft.luau.client.VisualLighting.placeMaterials();
        int mapsVersion=PartMaterials.version();
        if(visual.resolvedVersion==visual.version&&visual.placeMaterial==place&&visual.mapsVersion==mapsVersion&&frameIndex<visual.resolveAfter)return;
        visual.resolveAfter=frameIndex+RESOLVE_FRAMES+(entity.getId()&15);
        String name=null,variant=null;
        if(place){
            var look=com.roblocraft.luau.client.ClientHost.partAppearance(entity);
            if(look!=null){name=look[0];variant=look[1];}
        }
        String materialName=name==null||name.isEmpty()?visual.material.name():name;
        String variantName=variant==null||variant.isEmpty()?null:variant;
        if(visual.resolvedVersion==visual.version&&visual.placeMaterial==place&&visual.mapsVersion==mapsVersion
            &&java.util.Objects.equals(visual.materialName,materialName)&&java.util.Objects.equals(visual.variant,variantName))return;
        visual.resolvedVersion=visual.version;
        visual.placeMaterial=place;
        visual.mapsVersion=mapsVersion;
        visual.materialName=materialName;
        visual.variant=variantName;
        visual.maps=null;
        if(!visual.placeMaterial)return;
        var service=com.roblocraft.luau.client.ClientHost.materialService();
        if(visual.variant!=null)visual.maps=PartMaterials.variant(visual.variant,service,visual.materialName);
        if(visual.maps==null)visual.maps=PartMaterials.get(visual.materialName,service);
    }

    private void raw(PhysicsPartEntity entity,net.minecraft.core.BlockPos pos) {
        var visual=visual(entity);
        long stamp=lightStamp(entity);
        if(visual.rawStamp==stamp)return;
        int block=super.getBlockLightLevel(entity,pos),sky=super.getSkyLightLevel(entity,pos);
        if(block!=visual.rawBlock||sky!=visual.rawSky)visual.lightDirty=true;
        visual.rawBlock=block;visual.rawSky=sky;visual.rawStamp=stamp;
    }

    @Override
    protected int getBlockLightLevel(PhysicsPartEntity entity,net.minecraft.core.BlockPos pos) {
        raw(entity,pos);return ((PartVisual)entity.clientVisual).rawBlock;
    }

    @Override
    protected int getSkyLightLevel(PhysicsPartEntity entity,net.minecraft.core.BlockPos pos) {
        raw(entity,pos);return ((PartVisual)entity.clientVisual).rawSky;
    }

    private static int shadedLight(PartVisual visual,PhysicsPartEntity entity,int light,long stamp) {
        if(!visual.lightDirty&&!visual.shadeProvisional&&visual.shadeInput==light&&visual.shadeStamp==stamp&&visual.shadeMode==com.roblocraft.client.lighting.RbxRender.current)return visual.shaded;
        com.roblocraft.client.lighting.SunShade.takeDeferred();
        visual.shaded=com.roblocraft.client.lighting.RbxRender.shade(light,entity.level(),entity.getX(),entity.getY(),entity.getZ());
        visual.shadeInput=light;visual.shadeStamp=stamp;visual.shadeMode=com.roblocraft.client.lighting.RbxRender.current;
        visual.shadeProvisional=com.roblocraft.client.lighting.SunShade.takeDeferred();
        visual.lightDirty=false;
        return visual.shaded;
    }

    private static final class SurfaceLight implements net.minecraft.world.level.BlockAndTintGetter {
        private net.minecraft.world.level.BlockAndTintGetter level;
        private int sky, block;
        void prepare(net.minecraft.world.level.BlockAndTintGetter level, int packed) {
            this.level=level;sky=LightTexture.sky(packed);block=LightTexture.block(packed);
        }
        public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos pos){return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();}
        public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos pos){return net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();}
        public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos pos){return null;}
        public int getHeight(){return level.getHeight();}
        public int getMinBuildHeight(){return level.getMinBuildHeight();}
        public float getShade(net.minecraft.core.Direction direction, boolean shade){return level.getShade(direction, shade);}
        public net.minecraft.world.level.lighting.LevelLightEngine getLightEngine(){return level.getLightEngine();}
        public int getBlockTint(net.minecraft.core.BlockPos pos, net.minecraft.world.level.ColorResolver resolver){return level.getBlockTint(pos, resolver);}
        public int getBrightness(net.minecraft.world.level.LightLayer layer, net.minecraft.core.BlockPos pos){return layer==net.minecraft.world.level.LightLayer.SKY?sky:block;}
        public int getRawBrightness(net.minecraft.core.BlockPos pos, int darken){return Math.max(block, sky-darken);}
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(
                Roblocraft.MOD_ID, "textures/entity/" + name + ".png");
    }

    public static void initialize() {
        ClientEntities.initialize();
        AssetNotice.initialize();
        StaticParts.initialize();
        MovingParts.initialize();
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.START.register(context->{frameNanos=System.nanoTime();frameIndex++;drawPartial=context.tickCounter().getGameTimeDeltaPartialTick(true);});
        PartShadows.initialize();
        PartSkylight.initialize();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{PartRenderBatch.INSTANCE.clear();BUILDINGS.clear();});
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.roblocraft.parts.PhysicsParts.TYPE, PhysicsPartRenderer::new);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                com.roblocraft.parts.PartPosePayload.TYPE,
                (payload, context) -> {
                    if (context.client().level != null)
                        for (var pose : payload.poses()) {
                            var entity = context.client().level.getEntity(pose.id());
                            if (entity instanceof PhysicsPartEntity part) part.receive(pose);
                        }
                });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                com.roblocraft.parts.PartPoseStreamPayload.TYPE,
                (payload, context) -> {
                    try{var level=context.client().level;if(level!=null)applyFrame(level,payload.frame());}finally{payload.frame().release();}
                });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                com.roblocraft.parts.PartSpawnPayload.TYPE,(payload,context)->{var listener=context.client().getConnection();if(listener!=null)for(var packet:payload.packets())packet.handle(listener);});
    }

    private static final float[] UNPACKED = new float[4];

    private static void applyFrame(net.minecraft.client.multiplayer.ClientLevel level, com.roblocraft.parts.PartPoseStreamPayload.Frame f) {
        double unit = com.roblocraft.parts.PartPoseStreamPayload.UNIT;
        for (int i = 0; i < f.movingCount; i++) {
            if (!(level.getEntity(f.movingIds[i]) instanceof PhysicsPartEntity part)) continue;
            com.roblocraft.parts.PartPoseStreamPayload.unpackRotation(f.movingRotation[i], UNPACKED);
            part.receive(f.baseX + f.movingX[i] / unit, f.baseY + f.movingY[i] / unit, f.baseZ + f.movingZ[i] / unit, UNPACKED[0], UNPACKED[1], UNPACKED[2], UNPACKED[3], false, f.tick);
        }
        for (int i = 0; i < f.restCount; i++) {
            if (!(level.getEntity(f.restIds[i]) instanceof PhysicsPartEntity part)) continue;
            part.receive(f.restPosition[i * 3], f.restPosition[i * 3 + 1], f.restPosition[i * 3 + 2], f.restRotation[i * 4], f.restRotation[i * 4 + 1], f.restRotation[i * 4 + 2], f.restRotation[i * 4 + 3], f.restFlags[i] != 0, f.tick);
        }
    }

    public PhysicsPartRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = .4f;
        instance=this;
    }

    @Override
    public ResourceLocation getTextureLocation(PhysicsPartEntity entity) {
        return PLAIN;
    }

    @Override
    public void render(
            PhysicsPartEntity entity,
            float yaw,
            float partial,
            PoseStack poses,
            MultiBufferSource buffers,
            int light) {
        long benchStart=MovingParts.rendering()?0:PartsBench.renderBegin();
        long perfStart=PartsPerformanceProbe.ENABLED?System.nanoTime():0;
        long perfBytes=PartsPerformanceProbe.ENABLED?PartsPerformanceProbe.allocated():0;
        PartVisual visual=null;
        float keepSx=0,keepSy=0,keepSz=0,keepR=0,keepG=0,keepB=0,keepTransparency=0;
        boolean keepTranslucent=false,keepNeon=false,keepTypeTranslucent=false,restoreTypes=false;
        com.roblocraft.physics.Material keepMaterial=null,keepTypeMaterial=null;
        int keepTypeSignature=Integer.MIN_VALUE;
        PartMaterials.Maps keepTypeMaps=null;
        RenderType keepTop=null,keepBottom=null,keepSide=null;
        try {
        visual=visual(entity);
        keepSx=visual.sx;keepSy=visual.sy;keepSz=visual.sz;keepR=visual.r;keepG=visual.g;keepB=visual.b;keepTransparency=visual.transparency;
        keepTranslucent=visual.translucent;
        keepMaterial=visual.material;
        keepNeon=visual.neon;
        keepTypeSignature=visual.typeSignature;keepTypeMaterial=visual.typeMaterial;keepTypeTranslucent=visual.typeTranslucent;keepTypeMaps=visual.typeMaps;
        keepTop=visual.top;keepBottom=visual.bottom;keepSide=visual.side;
        currentReflectance=visual.reflectance;currentNeon=visual.neon;
        com.roblocraft.client.lighting.RbxRender.refresh();com.roblocraft.client.lighting.RbxRender.material(visual.material);
        com.roblocraft.client.lighting.RbxRender.materialMaps(visual.placeMaterial&&visual.maps!=null&&visual.maps.ready?visual.maps:null,com.roblocraft.luau.client.VisualLighting.exposure());
        com.roblocraft.client.lighting.RbxRender.linear(visual.placeMaterial);
        // Neon parts are full bright anyway; under a shader pack only the vanilla entity types let the pack make them glow.
        com.roblocraft.client.lighting.RbxRender.vanilla(currentNeon&&com.roblocraft.client.lighting.RbxRender.packGlow());
        long stamp=lightStamp(entity);
        light=shadedLight(visual,entity,light,shadeStamp(entity));
        PoseStack original=poses;
        scratchPose.setIdentity();scratchPose.last().pose().set(poses.last().pose());scratchPose.last().normal().set(poses.last().normal());poses=scratchPose;
        drawPartial=partial;
        entity.interpolate(partial,frameNanos,centerScratch,rotationScratch);
        var look=com.roblocraft.client.ClientParts.of(entity);
        if(look!=null){
            if((look.mask&ClientParts.FADE)!=0&&look.fade>=.99f)return;
            if((look.mask&2)!=0){visual.sx=look.sx;visual.sy=look.sy;visual.sz=look.sz;}
            if((look.mask&4)!=0){visual.r=look.r;visual.g=look.g;visual.b=look.b;}
            if((look.mask&8)!=0)visual.transparency=look.transparency;
            if((look.mask&ClientParts.FADE)!=0)visual.transparency=1-(1-visual.transparency)*(1-look.fade);
            if((look.mask&16)!=0){try{visual.material=com.roblocraft.physics.Material.valueOf(look.material);}catch(IllegalArgumentException ignored){}}
            if((look.mask&16)!=0){visual.materialName=look.material;visual.resolvedVersion=Integer.MIN_VALUE;resolveMaterial(entity,visual);com.roblocraft.client.lighting.RbxRender.materialMaps(visual.placeMaterial&&visual.maps!=null&&visual.maps.ready?visual.maps:null,com.roblocraft.luau.client.VisualLighting.exposure());com.roblocraft.client.lighting.RbxRender.linear(visual.placeMaterial);}
            if((look.mask&(8|16|ClientParts.FADE))!=0){
                visual.translucent=visual.transparency>0||entity.forceField();
                visual.neon=visual.material==com.roblocraft.physics.Material.Neon;
                currentNeon=visual.neon;
                com.roblocraft.client.lighting.RbxRender.material(visual.material);
                com.roblocraft.client.lighting.RbxRender.vanilla(currentNeon&&com.roblocraft.client.lighting.RbxRender.packGlow());
                restoreTypes=visual.material!=keepMaterial||visual.translucent!=keepTranslucent||visual.neon!=keepNeon;
            }
            if((look.mask&1)!=0){centerScratch.set(look.x,look.y,look.z);rotationScratch.set(look.rotation);}
        }
        com.roblocraft.luau.client.NpcClient.attachedPose(entity,centerScratch,rotationScratch);
        double x=net.minecraft.util.Mth.lerp(partial,entity.xo,entity.getX()),y=net.minecraft.util.Mth.lerp(partial,entity.yo,entity.getY()),z=net.minecraft.util.Mth.lerp(partial,entity.zo,entity.getZ());
        poses.translate(centerScratch.x-x,centerScratch.y-y,centerScratch.z-z);
        poses.mulPose(rotationScratch);
        var mode=visual.mode;
        if (mode == PhysicsPartEntity.RenderMode.AVATAR_PART) {
            com.roblocraft.client.lighting.RbxRender.resetMaterial();
            poses.scale(.36f, .36f, .36f);
            var owner=entity.avatarOwner();
            var fetched=owner==null?null:com.roblocraft.luau.client.DescriptionAvatars.definition(owner);
            if(fetched==null&&owner!=null&&!com.roblocraft.luau.client.DescriptionAvatars.described(owner))fetched=com.roblocraft.client.roblox.UsernameClient.definition(owner);
            boolean r15=entity.avatarPart()>=PhysicsPartEntity.R15_PART;
            if(fetched!=null&&fetched.isR15()!=r15)fetched=null;
            var corpse=fetched==null?(r15?com.roblocraft.client.roblox.UsernameClient.classic(true):com.roblocraft.client.avatar.AvatarDefinition.byId(entity.avatarId())):fetched;
            int corpsePart=r15?entity.avatarPart()-PhysicsPartEntity.R15_PART:entity.avatarPart();
            com.roblocraft.client.avatar.AvatarRenderer.renderPart(corpse, corpsePart, poses, buffers, light, 1);
            if(r15)com.roblocraft.client.roblox.AvatarResources.renderClothing(corpse, corpsePart, poses, buffers, light);
            return;
        }
        long dynBefore = com.roblocraft.client.avatar.VertexLighting.debugDynFloats;
        boolean npcMesh = com.roblocraft.luau.client.NpcClient.renderClothing(entity, poses, buffers, light, visual.sx, visual.sy, visual.sz);
        if (!npcMesh) npcMesh = com.roblocraft.luau.client.NpcClient.renderMeshPart(entity, poses, buffers, light);
        if (npcMesh) dynWhy(entity, visual, look, com.roblocraft.client.avatar.VertexLighting.debugDynFloats - dynBefore);
        if (!npcMesh) drawBody(entity,visual,poses,buffers,light,stamp);
        if(visual.named)super.render(entity, yaw, partial, original, buffers, light);
        } finally {if(visual!=null){visual.sx=keepSx;visual.sy=keepSy;visual.sz=keepSz;visual.r=keepR;visual.g=keepG;visual.b=keepB;visual.transparency=keepTransparency;visual.translucent=keepTranslucent;visual.material=keepMaterial;visual.neon=keepNeon;if(restoreTypes){visual.typeSignature=keepTypeSignature;visual.typeMaterial=keepTypeMaterial;visual.typeTranslucent=keepTypeTranslucent;visual.typeMaps=keepTypeMaps;visual.top=keepTop;visual.bottom=keepBottom;visual.side=keepSide;}}PartsBench.renderEnd(benchStart);com.roblocraft.client.lighting.RbxRender.vanilla(false);com.roblocraft.client.lighting.RbxRender.resetMaterial();com.roblocraft.client.lighting.RbxRender.resetMaps();if(PartsPerformanceProbe.ENABLED)PartsPerformanceProbe.rendered(System.nanoTime()-perfStart,PartsPerformanceProbe.allocated()-perfBytes);}
    }

    static final String[] DYN_WHY={"own","look","body","ride","csg","npc","kind","loading","named","surface","reject","moving","wait","pose","tween","meshload","building","connector"};
    static final int[] dynCalls=new int[DYN_WHY.length];
    static final long[] dynFloats=new long[DYN_WHY.length];
    static final String[] dynSample=new String[DYN_WHY.length];
    private void dynWhy(PhysicsPartEntity entity,PartVisual visual,ClientParts.Look look,long floats) {
        int kind,why;
        if(entity.netown.owned||entity.netown.streamed)why=0;
        else if(look!=null&&!look.batched())why=1;
        else if(entity.isPassenger()||!entity.getPassengers().isEmpty())why=3;
        else if((kind=com.roblocraft.luau.client.NpcClient.dynamicKind(entity))!=0)why=kind;
        else if(visual.named)why=8;
        else if(LuauFxClient.tweenPart(entity.getId()))why=14;
        else if(com.roblocraft.luau.client.NpcClient.meshLoading(entity))why=15;
        else if(visual.building)why=16;
        else if(hasConnector(visual))why=17;
        else if(!plainSurface(entity,visual,ClientParts.BATCHED,false))why=9;
        else if(entity.clientMeshReject!=0)why=10;
        else if(entity.bodyOwner()!=null)why=2;
        else if(look!=null&&look.posed())why=13;
        else if(!StaticParts.settled(entity,entity.level().getGameTime()))why=11;
        else why=12;
        if(dynCalls[why]==0)dynSample[why]=com.roblocraft.luau.client.NpcClient.partPath(entity);
        dynCalls[why]++;
        dynFloats[why]+=floats;
    }

    private static int faceOverlay=-1;
    private static final float CONNECTOR_PIN_LENGTH=.5f,CONNECTOR_PIN_RADIUS=.2f,CONNECTOR_FLANGE_LENGTH=.14f,CONNECTOR_FLANGE_RADIUS=.4f,CONNECTOR_PIN_COLOR=1f,CONNECTOR_FLANGE_COLOR=.5f;
    private static final int CONNECTOR_OVERLAY=15<<16;
    private static float shiftU,shiftV;
    private static void shiftFor(PhysicsPartEntity entity,boolean shifted){
        long seed=shifted?entity.getUUID().getLeastSignificantBits():0;
        shiftU=PartMaterials.shiftU(seed);
        shiftV=PartMaterials.shiftV(seed);
    }
    private void drawBody(PhysicsPartEntity entity,PartVisual visual,PoseStack poses,MultiBufferSource buffers,int light,long stamp) {
        var mode=visual.mode;
        shiftU=0;shiftV=0;
        if(mode!=PhysicsPartEntity.RenderMode.BLOCKSTATE&&visual.building&&visual.placeMaterial&&!buildingOf(entity).tag().contains("Mesh")){placeBuilding(entity,visual,poses,buffers,light);return;}
        poses.scale(visual.sx, visual.sy, visual.sz);
        if (mode == PhysicsPartEntity.RenderMode.BLOCKSTATE) {
            poses.translate(-.5, -.5, -.5);
            if(visual.state.getRenderShape()==net.minecraft.world.level.block.RenderShape.MODEL) renderBlock(entity,visual,poses,buffers,light,stamp);
            else Minecraft.getInstance().getBlockRenderer().renderSingleBlock(visual.state,poses,buffers,light,OverlayTexture.NO_OVERLAY);
        } else if(visual.building) {
            renderBuilding(entity,poses,sizeScratch.set(visual.sx,visual.sy,visual.sz),buffers,light);
        } else {
            if(visual.transparency>=1)return;
            for(int i=0;i<8;i++)poses.last().pose().transformPosition((i&1)==0?-.5f:.5f,(i&2)==0?-.5f:.5f,(i&4)==0?-.5f:.5f,CUBE_CORNERS[i]);
            float alpha=1-visual.transparency;
            var material=visual.material;
            if(visual.forceField) {
                float shield=alpha*.16f;
                if(shield<=.003f)return;
                float sx=visual.sx,sy=visual.sy,sz=visual.sz;
                var glow=partBuffer(buffers,com.roblocraft.client.avatar.AvatarRenderType.additive(MATERIAL_TEXTURES[material.ordinal()]));
                face(poses,glow,15728880,.5f,.8f,1f,shield,FACE_VERTICES[0],0,1,0,sx/.72f,sz/.72f,sx/.36f,sz/.36f,true);
                face(poses,glow,15728880,.5f,.8f,1f,shield,FACE_VERTICES[1],0,-1,0,sx/.72f,sz/.72f,sx/.36f,sz/.36f,true);
                face(poses,glow,15728880,.5f,.8f,1f,shield,FACE_VERTICES[2],0,0,1,1,1,sx/.36f,sy/.36f,false);
                face(poses,glow,15728880,.5f,.8f,1f,shield,FACE_VERTICES[3],0,0,-1,1,1,sx/.36f,sy/.36f,false);
                face(poses,glow,15728880,.5f,.8f,1f,shield,FACE_VERTICES[4],1,0,0,1,1,sz/.36f,sy/.36f,false);
                face(poses,glow,15728880,.5f,.8f,1f,shield,FACE_VERTICES[5],-1,0,0,1,1,sz/.36f,sy/.36f,false);
                return;
            }
            if(material==com.roblocraft.physics.Material.Neon)light=15728880;
            float r=visual.r,g=visual.g,b=visual.b,sx=visual.sx,sy=visual.sy,sz=visual.sz;
            selectTypes(visual);
            if(visual.typeMaps!=null&&visual.typeMaps.detail!=null){atlasBox(visual,poses,buffers,light,alpha);return;}
            shiftFor(entity,visual.typeMaps!=null&&visual.typeMaps.shifted);
            if(visual.sides!=null){surfacedBox(visual,poses,buffers,light,alpha);return;}
            boolean plastic=material==com.roblocraft.physics.Material.Plastic;
            var out=partBuffer(buffers,visual.side);
            if(!plastic) {
                face(poses,out,light,r,g,b,alpha,FACE_VERTICES[0],0,1,0,sx/.72f,sz/.72f,sx/.36f,sz/.36f,true);
                face(poses,out,light,r,g,b,alpha,FACE_VERTICES[1],0,-1,0,sx/.72f,sz/.72f,sx/.36f,sz/.36f,true);
            } else {
                face(poses,partBuffer(buffers,visual.top),light,r,g,b,alpha,FACE_VERTICES[0],0,1,0,sx/.72f,sz/.72f,sx/.36f,sz/.36f,true);
                face(poses,partBuffer(buffers,visual.bottom),light,r,g,b,alpha,FACE_VERTICES[1],0,-1,0,sx/.72f,sz/.72f,sx/.36f,sz/.36f,true);
                out=partBuffer(buffers,visual.side);
            }
            face(poses,out,light,r,g,b,alpha,FACE_VERTICES[2],0,0,1,1,1,sx/.36f,sy/.36f,false);
            face(poses,out,light,r,g,b,alpha,FACE_VERTICES[3],0,0,-1,1,1,sx/.36f,sy/.36f,false);
            face(poses,out,light,r,g,b,alpha,FACE_VERTICES[4],1,0,0,1,1,sz/.36f,sy/.36f,false);
            face(poses,out,light,r,g,b,alpha,FACE_VERTICES[5],-1,0,0,1,1,sz/.36f,sy/.36f,false);
        }
    }

    private static volatile PhysicsPartRenderer instance;
    static PhysicsPartRenderer instance(){return instance;}
    private static float drawPartial=1;
    private static int frameIndex;
    private static final int RESOLVE_FRAMES=16;
    static int frameIndex(){return frameIndex;}
    public static void drawPose(PhysicsPartEntity entity,org.joml.Vector3d center,org.joml.Quaternionf rotation){
        entity.interpolate(drawPartial,frameNanos,center,rotation);
        var look=com.roblocraft.client.ClientParts.of(entity);
        if(look!=null&&(look.mask&1)!=0){center.set(look.x,look.y,look.z);rotation.set(look.rotation);}
        com.roblocraft.luau.client.NpcClient.attachedPose(entity,center,rotation);
    }
    public static void limbPose(PhysicsPartEntity entity,org.joml.Vector3d center,org.joml.Quaternionf rotation){
        entity.interpolate(drawPartial,frameNanos,center,rotation);
        var look=com.roblocraft.client.ClientParts.of(entity);
        if(look!=null&&(look.mask&1)!=0){center.set(look.x,look.y,look.z);rotation.set(look.rotation);}
    }
    PartVisual instanceVisual(PhysicsPartEntity entity){return visual(entity);}
    void instanceTypes(PartVisual visual){currentReflectance=visual.reflectance;currentNeon=visual.neon;com.roblocraft.client.lighting.RbxRender.material(visual.material);selectTypes(visual);}
    int instanceLight(PhysicsPartEntity entity){var v=visual(entity);if(v.neon)return 15728880;lightProbe.set(entity.getX(),entity.getY()+entity.getEyeHeight(),entity.getZ());raw(entity,lightProbe);return LightTexture.pack(v.rawBlock,v.rawSky);}
    int instanceShade(PhysicsPartEntity entity,int light){return shadedLight(visual(entity),entity,light,shadeStamp(entity));}
    static long frameStamp(){return frameNanos;}

    boolean staticEligible(PhysicsPartEntity entity) {
        return staticEligible(entity,visual(entity));
    }

    boolean staticEligible(PhysicsPartEntity entity,PartVisual visual) {
        if(entity.hiddenBody()||visual.named||entity.forceField()||com.roblocraft.luau.client.NpcClient.keepDynamic(entity))return false;
        return !visual.translucent&&visual.transparency<=0&&plainSurface(entity,visual,0,true);
    }

    boolean meshEligible(PhysicsPartEntity entity) {
        var visual=visual(entity);
        return !visual.named&&!entity.hiddenBody()&&com.roblocraft.luau.client.NpcClient.instancedMesh(entity)&&plainSurface(entity,visual,ClientParts.BATCHED,false);
    }

    boolean movingEligible(PhysicsPartEntity entity,PartVisual visual) {
        if(entity.hiddenBody()||com.roblocraft.luau.client.NpcClient.keepDynamic(entity))return false;
        return !visual.translucent&&visual.transparency<=0&&plainSurface(entity,visual,ClientParts.COLOR,false);
    }

    boolean captureMesh(PhysicsPartEntity entity,PoseStack poses,MultiBufferSource buffers) {
        var visual=visual(entity);
        try {
            currentReflectance=visual.reflectance;currentNeon=visual.neon;
            com.roblocraft.client.lighting.RbxRender.refresh();com.roblocraft.client.lighting.RbxRender.material(visual.material);
            com.roblocraft.client.lighting.RbxRender.materialMaps(visual.placeMaterial&&visual.maps!=null&&visual.maps.ready?visual.maps:null,com.roblocraft.luau.client.VisualLighting.exposure());
            com.roblocraft.client.lighting.RbxRender.linear(visual.placeMaterial);
            com.roblocraft.client.lighting.RbxRender.vanilla(false);
            if(!com.roblocraft.client.lighting.RbxRender.lit())return false;
            poses.setIdentity();
            return com.roblocraft.luau.client.NpcClient.renderMeshPart(entity,poses,buffers,0);
        } finally {
            com.roblocraft.client.lighting.RbxRender.vanilla(false);com.roblocraft.client.lighting.RbxRender.resetMaterial();com.roblocraft.client.lighting.RbxRender.resetMaps();
        }
    }

    int meshLight(PhysicsPartEntity entity,int raw) {
        var visual=visual(entity);
        visual.lightDirty=true;visual.shadeProvisional=false;
        return shadedLight(visual,entity,raw,0);
    }

    private boolean plainSurface(PhysicsPartEntity entity,PartVisual visual,int looks,boolean allowPlaceShape) {
        if(LuauFxClient.tweenPart(entity.getId()))return false;
        if(com.roblocraft.luau.client.NpcClient.meshLoading(entity))return false;
        var look=ClientParts.of(entity);
        if(look!=null&&(look.mask&~looks)!=0)return false;
        if(visual.building&&(!allowPlaceShape||!visual.placeMaterial||visual.mode==PhysicsPartEntity.RenderMode.BLOCKSTATE||buildingOf(entity).tag().contains("Mesh")))return false;
        if(hasConnector(visual))return false;
        if(visual.mode==PhysicsPartEntity.RenderMode.AVATAR_PART)return false;
        if(visual.neon&&com.roblocraft.client.lighting.RbxRender.packGlow())return false;
        if(StaticParts.nativeMode()&&visual.reflectance>0)return false;
        if(visual.mode==PhysicsPartEntity.RenderMode.BLOCKSTATE) {
            if(visual.state.getRenderShape()!=net.minecraft.world.level.block.RenderShape.MODEL)return false;
            if(ItemBlockRenderTypes.getMovingBlockRenderType(visual.state)==RenderType.translucent())return false;
        }
        return true;
    }

    int rawLight(PhysicsPartEntity entity) {
        if(com.roblocraft.luau.client.VisualLighting.placeMaterials())return 0x00F00000;
        var pos=net.minecraft.core.BlockPos.containing(entity.getLightProbePosition(0));
        var level=entity.level();
        return LightTexture.pack(level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,pos),level.getBrightness(net.minecraft.world.level.LightLayer.SKY,pos));
    }

    boolean buildStatic(PhysicsPartEntity entity,MultiBufferSource buffers,double ox,double oy,double oz) {
        var visual=visual(entity);
        if(!staticEligible(entity,visual))return false;
        try {
            currentReflectance=visual.reflectance;currentNeon=visual.neon;
            com.roblocraft.client.lighting.RbxRender.refresh();com.roblocraft.client.lighting.RbxRender.material(visual.material);
            com.roblocraft.client.lighting.RbxRender.materialMaps(visual.placeMaterial&&visual.maps!=null&&visual.maps.ready?visual.maps:null,com.roblocraft.luau.client.VisualLighting.exposure());
            com.roblocraft.client.lighting.RbxRender.linear(visual.placeMaterial);
            com.roblocraft.client.lighting.RbxRender.vanilla(false);
            if(!com.roblocraft.client.lighting.RbxRender.lit()&&!StaticParts.nativeMode())return false;
            visual.lightDirty=true;visual.shadeProvisional=false;visual.typeSignature=Integer.MIN_VALUE;visual.templateKey=Long.MIN_VALUE;visual.openAt=Long.MIN_VALUE;
            int light=shadedLight(visual,entity,rawLight(entity),0);
            scratchPose.setIdentity();
            var rotation=entity.rotation();
            scratchPose.translate(entity.getX()-ox,entity.getY()-oy,entity.getZ()-oz);
            scratchPose.mulPose(rotation);
            drawBody(entity,visual,scratchPose,buffers,light,0);
            return true;
        } finally {
            com.roblocraft.client.lighting.RbxRender.vanilla(false);com.roblocraft.client.lighting.RbxRender.resetMaterial();com.roblocraft.client.lighting.RbxRender.resetMaps();
        }
    }

    @Override
    public boolean shouldRender(PhysicsPartEntity entity,net.minecraft.client.renderer.culling.Frustum frustum,double x,double y,double z) {
        var look=ClientParts.of(entity);
        if((look==null||look.tintOnly()||look.posed())&&com.roblocraft.client.avatar.VertexLighting.shadowPass()&&com.roblocraft.luau.client.VisualLighting.placeMaterials())return false;
        if(entity.hiddenBody()||com.roblocraft.luau.client.NpcClient.meshMissing(entity))return false;
        if(look!=null&&look.posed()&&look.batched()&&entity.clientFlow!=null&&StaticParts.meshMode()&&!entity.netown.owned&&!entity.netown.streamed)return false;
        if(look!=null&&!look.tintOnly()){
            if(!look.batched()||entity.clientStatic!=null)StaticParts.demote(entity);
            if(!look.posed())return true;
            if(com.roblocraft.client.avatar.VertexLighting.shadowPass()&&com.roblocraft.luau.client.VisualLighting.placeMaterials())return false;
            double dx=look.x-x,dy=look.y-y,dz=look.z-z;
            if(!entity.shouldRenderAtSqrDistance(dx*dx+dy*dy+dz*dz))return false;
            var size=entity.size();
            double wx=Math.max(size.x,look.sx),wy=Math.max(size.y,look.sy),wz=Math.max(size.z,look.sz);
            double reach=Math.sqrt(wx*wx+wy*wy+wz*wz)*.5+.5;
            return frustum.isVisible(new net.minecraft.world.phys.AABB(look.x-reach,look.y-reach,look.z-reach,look.x+reach,look.y+reach,look.z+reach));
        }
        if(look!=null&&entity.clientStatic!=null&&!(entity.clientStatic instanceof MeshInstances.Entry))StaticParts.demote(entity);
        if(com.roblocraft.client.avatar.VertexLighting.shadowPass()&&com.roblocraft.luau.client.VisualLighting.placeMaterials())return false;
        if(MovingParts.owns(entity))return false;
        if(entity.clientFlow!=null&&StaticParts.meshMode()&&!entity.netown.owned&&!entity.netown.streamed)return false;
        if(entity.clientStatic!=null&&StaticParts.drawing())return false;
        return super.shouldRender(entity,frustum,x,y,z);
    }

    private void selectTypes(PartVisual visual) {
        int signature=com.roblocraft.client.lighting.RbxRender.signature();
        var maps=visual.placeMaterial&&visual.maps!=null&&visual.maps.ready?visual.maps:null;
        if(visual.typeSignature==signature&&visual.typeMaterial==visual.material&&visual.typeTranslucent==visual.translucent&&visual.typeMaps==maps&&visual.typeFaces==visual.faces)return;
        visual.typeFaces=visual.faces;
        visual.typeSignature=signature;
        visual.typeMaterial=visual.material;
        visual.typeTranslucent=visual.translucent;
        visual.typeMaps=maps;
        var material=visual.material;
        var main=maps!=null?maps.color:visual.placeMaterial&&!PartMaterials.local(visual.materialName)?PLAIN:MATERIAL_TEXTURES[material.ordinal()];
        boolean plastic=material==com.roblocraft.physics.Material.Plastic;
        visual.sides=null;
        visual.side=renderType(main,visual);
        if(maps!=null&&maps.detail!=null){visual.top=visual.side;visual.bottom=visual.side;return;}
        boolean surfaced=visual.faces>=0&&maps==null&&plastic;
        if(!surfaced){
            boolean studded=plastic&&visual.faces<0;
            visual.top=renderType(studded?STUDS:main,visual);
            visual.bottom=renderType(studded?INLETS:main,visual);
            return;
        }
        visual.top=renderType(surfaceTexture(visual.faces&15,main),visual);
        visual.bottom=renderType(surfaceTexture(visual.faces>>4&15,main),visual);
        if(visual.faces>>>8==0&&(plastic||(visual.faces&255)==0))return;
        visual.sides=new RenderType[6];
        for(int i=0;i<6;i++)visual.sides[i]=renderType(surfaceTexture(visual.faces>>(i*4)&15,main),visual);
    }

    private static ResourceLocation surfaceTexture(int code,ResourceLocation main){
        return switch(code){
            case 1->STUDS;
            case 2->INLETS;
            case 3->f3xTexture("surface_weld");
            case 4->f3xTexture("surface_glue");
            case 5->f3xTexture("surface_universal");
            default->main;
        };
    }

    boolean facedInstance(PartVisual visual){instanceTypes(visual);return visual.sides!=null;}

    private static boolean hasConnector(PartVisual visual){
        if(visual.faces<0)return false;
        for(int i=0;i<6;i++){int code=visual.faces>>(i*4)&15;if(code>=6&&code<=8)return true;}
        return false;
    }

    private void atlasBox(PartVisual visual,PoseStack poses,MultiBufferSource buffers,int light,float alpha){
        var out=partBuffer(buffers,visual.side);
        for(int i=0;i<6;i++){
            int code=visual.faces>=0?visual.faces>>(i*4)&15:i==0?1:i==1?2:0;
            float wide=(i<4?visual.sx:visual.sz)/.36f,high=(i<2?visual.sz:visual.sy)/.36f;
            float nx=i==4?1:i==5?-1:0,ny=i==0?1:i==1?-1:0,nz=i==2?1:i==3?-1:0;
            faceOverlay=PartMaterials.atlasOverlay(code);
            face(poses,out,light,visual.r,visual.g,visual.b,alpha,FACE_VERTICES[i],nx,ny,nz,1,1,wide,high,false);
            if(code>=6&&code<=8)connector(visual,poses,out,light,alpha,nx,ny,nz,code>6);
        }
        faceOverlay=-1;
    }

    private static void connector(PartVisual visual,PoseStack poses,VertexConsumer out,int light,float alpha,float nx,float ny,float nz,boolean flange){
        float half=(Math.abs(nx)*visual.sx+Math.abs(ny)*visual.sy+Math.abs(nz)*visual.sz)/.72f;
        poses.pushPose();
        poses.scale(.36f/visual.sx,.36f/visual.sy,.36f/visual.sz);
        poses.translate(nx*half,ny*half,nz*half);
        poses.mulPose(new org.joml.Quaternionf().rotationTo(1,0,0,nx,ny,nz));
        connectorPiece(poses,out,light,alpha,CONNECTOR_PIN_LENGTH,CONNECTOR_PIN_RADIUS,CONNECTOR_PIN_COLOR,CONNECTOR_PIN_COLOR,0);
        if(flange)connectorPiece(poses,out,light,alpha,CONNECTOR_FLANGE_LENGTH,CONNECTOR_FLANGE_RADIUS,CONNECTOR_FLANGE_COLOR,CONNECTOR_FLANGE_COLOR,CONNECTOR_FLANGE_COLOR);
        poses.popPose();
    }

    private static void connectorPiece(PoseStack poses,VertexConsumer out,int light,float alpha,float length,float radius,float r,float g,float b){
        var mesh=PlaceShapes.mesh("Cylinder",length,radius*2,radius*2,0);
        float[] quads=mesh.quads;
        poses.pushPose();
        poses.translate(length/2,0,0);
        var pose=poses.last();
        for(int at=0;at<quads.length&&at<mesh.sides.length*PlaceShapes.FLOATS_PER_QUAD;at+=8){
            pose.pose().transformPosition(quads[at],quads[at+1],quads[at+2],VERTEX_SCRATCH);
            pose.transformNormal(quads[at+5],quads[at+6],quads[at+7],NORMAL_SCRATCH);
            lit(out,r,g,b,alpha,light).setUv(quads[at+3],quads[at+4]).setOverlay(CONNECTOR_OVERLAY).setLight(light).setNormal(NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);
        }
        poses.popPose();
    }

    private void surfacedBox(PartVisual visual,PoseStack poses,MultiBufferSource buffers,int light,float alpha){
        float r=visual.r,g=visual.g,b=visual.b;
        for(int i=0;i<6;i++){
            int code=visual.faces>>(i*4)&15;
            boolean tiled=code>=1&&code<=5;
            float wide=(i<4?visual.sx:visual.sz)/.36f,high=(i<2?visual.sz:visual.sy)/.36f;
            float nx=i==4?1:i==5?-1:0,ny=i==0?1:i==1?-1:0,nz=i==2?1:i==3?-1:0;
            face(poses,partBuffer(buffers,visual.sides[i]),light,r,g,b,alpha,FACE_VERTICES[i],nx,ny,nz,tiled?wide/2:1,tiled?high/2:1,wide,high,tiled);
            if(code>=6&&code<=8){
                var out=partBuffer(buffers,renderType(f3xTexture(code==6?"surface_hinge":code==7?"surface_motor":"surface_steppingmotor"),visual));
                float cr=code==6?1:code==7?.8f:.35f,cg=code==6?.8f:code==7?.35f:.65f;
                for(var connector:com.roblocraft.f3x.F3xGeometry.connectorFaces(i))projectedFace(poses,out,connector,light,cr,cg,.1f,alpha,1,1,0);
            }
        }
    }

    private void renderBlock(PhysicsPartEntity entity,PartVisual visual,PoseStack poses,MultiBufferSource buffers,int light,long stamp) {
        var state=visual.state;
        long key=net.minecraft.core.BlockPos.asLong(net.minecraft.util.Mth.floor(entity.getX()),net.minecraft.util.Mth.floor(entity.getY()),net.minecraft.util.Mth.floor(entity.getZ()));
        boolean pinned=MovingParts.rendering()&&PINNED_BLOCKS&&ClientEntities.parts().size()>800&&entity.clientMoving();
        if(visual.templateGeneration!=com.roblocraft.client.lighting.RbxRender.generation||visual.templateKey==Long.MIN_VALUE||!pinned&&visual.templateKey!=key||visual.templateState!=state){bake(entity,visual,state,key);visual.templateGeneration=com.roblocraft.client.lighting.RbxRender.generation;}
        int packed;
        if(visual.openAt==stamp&&visual.openKey==key&&visual.openInput==light)packed=visual.open;
        else{packed=openLight(entity,light);visual.open=packed;visual.openAt=stamp;visual.openKey=key;visual.openInput=light;}
        boolean shaders=com.roblocraft.client.avatar.VertexLighting.shaderPackInUse();
        boolean far=BLOCK_LOD&&MovingParts.rendering()&&!shaders&&visual.paint<0&&entity.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition())>48*48;
        var out=far?com.roblocraft.client.lighting.RbxRender.buffer(buffers,FLAT_CACHE?flatType(visual.material):com.roblocraft.client.lighting.RbxRender.partType(PLAIN,false,VertexFormat.Mode.QUADS,0)):blockBuffer(buffers,visual,shaders);
        faceLight.prepare(out,entity.level(),packed,shaders||com.roblocraft.client.lighting.RbxRender.lit());
        poses.translate(visual.ox,visual.oy,visual.oz);
        faceLight.shades(poses.last());
        var quads=visual.quads;var tint=visual.tint;
        int paint=visual.paint;
        if(paint>=0){float pr=(paint>>16&255)/255f,pg=(paint>>8&255)/255f,pb=(paint&255)/255f;for(int i=0,n=visual.quadCount;i<n;i++)faceLight.replay(poses.last(),quads[i],pr,pg,pb);}
        else for(int i=0,n=visual.quadCount;i<n;i++){if(far)faceLight.replayFlat(poses.last(),quads[i],tint[i*3],tint[i*3+1],tint[i*3+2]);else faceLight.replay(poses.last(),quads[i],tint[i*3],tint[i*3+1],tint[i*3+2]);}
    }

    private static float[] spriteColor(net.minecraft.client.renderer.block.model.BakedQuad quad){
        var contents=quad.getSprite().contents();var cached=SPRITE_COLORS.get(contents);if(cached!=null)return cached;
        var image=((com.roblocraft.mixin.client.SpriteContentsAccess)contents).roblocraft$originalImage();
        long r=0,g=0,b=0,count=0;
        for(int y=0;y<Math.min(contents.height(),image.getHeight());y++)for(int x=0;x<Math.min(contents.width(),image.getWidth());x++){int pixel=image.getPixelRGBA(x,y);if((pixel>>>24)<16)continue;r+=pixel&255;g+=pixel>>>8&255;b+=pixel>>>16&255;count++;}
        float scale=count==0?0:1f/(count*255f);cached=new float[]{r*scale,g*scale,b*scale};SPRITE_COLORS.put(contents,cached);return cached;
    }

    private void bake(PhysicsPartEntity entity,PartVisual visual,net.minecraft.world.level.block.state.BlockState state,long key) {
        tintPosition.set(entity.getX(),entity.getY(),entity.getZ());
        surfaceLight.prepare(entity.level(),0);
        recorder.count=0;
        bakePose.setIdentity();
        net.minecraft.client.renderer.block.ModelBlockRenderer.clearCache();
        Minecraft.getInstance().getBlockRenderer().renderBatched(state,tintPosition,surfaceLight,bakePose,recorder,false,blockRandom);
        var offset=bakePose.last().pose();
        visual.setTemplate(java.util.Arrays.copyOf(recorder.quads,recorder.count),java.util.Arrays.copyOf(recorder.tint,recorder.count*3),recorder.count,offset.m30(),offset.m31(),offset.m32());
        visual.moving=ItemBlockRenderTypes.getMovingBlockRenderType(state);
        visual.templateKey=key;visual.templateState=state;visual.openAt=Long.MIN_VALUE;
    }

    private static final class Recorder implements VertexConsumer {
        net.minecraft.client.renderer.block.model.BakedQuad[] quads=new net.minecraft.client.renderer.block.model.BakedQuad[24];
        float[] tint=new float[72];
        int count;
        public VertexConsumer addVertex(float x,float y,float z){return this;}
        public VertexConsumer setColor(int r,int g,int b,int a){return this;}
        public VertexConsumer setUv(float u,float v){return this;}
        public VertexConsumer setUv1(int u,int v){return this;}
        public VertexConsumer setUv2(int u,int v){return this;}
        public VertexConsumer setNormal(float x,float y,float z){return this;}
        public void putBulkData(PoseStack.Pose pose,net.minecraft.client.renderer.block.model.BakedQuad quad,float[] brightness,float r,float g,float b,float a,int[] lights,int overlay,boolean readColor){
            if(count==quads.length){quads=java.util.Arrays.copyOf(quads,count*2);tint=java.util.Arrays.copyOf(tint,count*6);}
            quads[count]=quad;tint[count*3]=r;tint[count*3+1]=g;tint[count*3+2]=b;count++;
        }
    }

    private static VertexConsumer paintedBuffer(MultiBufferSource buffers,PartVisual visual) {
        var texture=PaintTintAtlas.texture();
        boolean translucent=visual.moving==RenderType.translucent();
        if(com.roblocraft.client.lighting.RbxRender.lit())return com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.blockType(texture,translucent,VertexFormat.Mode.QUADS,0));
        return PartRenderBatch.INSTANCE.getBuffer(buffers,translucent?com.roblocraft.client.avatar.AvatarRenderType.translucent(texture):com.roblocraft.client.avatar.AvatarRenderType.cutout(texture));
    }

    private static VertexConsumer blockBuffer(MultiBufferSource buffers,PartVisual visual,boolean shaders) {
        if(visual.paint>=0)return paintedBuffer(buffers,visual);
        var moving=visual.moving;
        if(!com.roblocraft.client.lighting.RbxRender.lit())return PartRenderBatch.INSTANCE.getBuffer(buffers,blockLayer(moving,shaders));
        selectBlockType(visual);
        return com.roblocraft.client.lighting.RbxRender.buffer(buffers,visual.side);
    }

    private static void selectBlockType(PartVisual visual) {
        int signature=com.roblocraft.client.lighting.RbxRender.signature();
        if(visual.typeSignature==signature)return;
        visual.typeSignature=signature;
        visual.side=com.roblocraft.client.lighting.RbxRender.blockType(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS,visual.moving==RenderType.translucent(),VertexFormat.Mode.QUADS,0);
    }

    private static RenderType blockLayer(RenderType moving, boolean shaders) {
        if(!shaders)return moving;
        var atlas=net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS;
        if(moving==RenderType.translucent())return RenderType.entityTranslucentCull(atlas);
        if(moving==RenderType.solid())return RenderType.entitySolid(atlas);
        return RenderType.entityCutout(atlas);
    }

    private static final net.minecraft.core.Direction[] DIRECTIONS=net.minecraft.core.Direction.values();

    private static final class FaceLight {
        private VertexConsumer out;
        private net.minecraft.world.level.BlockAndTintGetter level;
        private boolean shaders;
        private final float[] directionShade=new float[6],directionNormal=new float[18];
        private int light,overlay;
        void prepare(VertexConsumer out, net.minecraft.world.level.BlockAndTintGetter level, int packed, boolean shaders) {
            this.out=out;this.level=level;this.shaders=shaders;
            light=packed;
        }
        void shades(PoseStack.Pose pose) {
            for(int i=0;i<6;i++) {
                var normal=DIRECTIONS[i].getNormal();
                pose.transformNormal(normal.getX(),normal.getY(),normal.getZ(),NORMAL_SCRATCH);
                directionNormal[i*3]=NORMAL_SCRATCH.x;directionNormal[i*3+1]=NORMAL_SCRATCH.y;directionNormal[i*3+2]=NORMAL_SCRATCH.z;
                if(shaders){directionShade[i]=1;continue;}
                float ax=Math.abs(NORMAL_SCRATCH.x),ay=Math.abs(NORMAL_SCRATCH.y),az=Math.abs(NORMAL_SCRATCH.z);
                var facing=ay>=ax&&ay>=az?(NORMAL_SCRATCH.y>0?net.minecraft.core.Direction.UP:net.minecraft.core.Direction.DOWN):az>=ax?(NORMAL_SCRATCH.z>0?net.minecraft.core.Direction.SOUTH:net.minecraft.core.Direction.NORTH):NORMAL_SCRATCH.x>0?net.minecraft.core.Direction.EAST:net.minecraft.core.Direction.WEST;
                directionShade[i]=level.getShade(facing,true);
            }
            overlay=com.roblocraft.client.lighting.RbxRender.lit()?0:OverlayTexture.NO_OVERLAY;
        }
        void replay(PoseStack.Pose pose,net.minecraft.client.renderer.block.model.BakedQuad quad,float tr,float tg,float tb) {
            int[] data=quad.getVertices();
            int side=quad.getDirection().get3DDataValue();
            float value=!shaders&&quad.isShade()?directionShade[side]:1;
            float nx=directionNormal[side*3],ny=directionNormal[side*3+1],nz=directionNormal[side*3+2];
            var matrix=pose.pose();
            float fr=value*tr,fg=value*tg,fb=value*tb;
            for(int vertex=0,n=data.length/8;vertex<n;vertex++) {
                int at=vertex*8,packed=data[at+3];
                matrix.transformPosition(Float.intBitsToFloat(data[at]),Float.intBitsToFloat(data[at+1]),Float.intBitsToFloat(data[at+2]),VERTEX_SCRATCH);
                int color=0xFF000000|(int)((packed&255)*fr)<<16|(int)((packed>>8&255)*fg)<<8|(int)((packed>>16&255)*fb);
                out.addVertex(VERTEX_SCRATCH.x,VERTEX_SCRATCH.y,VERTEX_SCRATCH.z,color,Float.intBitsToFloat(data[at+4]),Float.intBitsToFloat(data[at+5]),overlay,light,nx,ny,nz);
            }
        }
        void replayFlat(PoseStack.Pose pose,net.minecraft.client.renderer.block.model.BakedQuad quad,float tr,float tg,float tb){
            var color=spriteColor(quad);int[] data=quad.getVertices();int side=quad.getDirection().get3DDataValue();float shade=!shaders&&quad.isShade()?directionShade[side]:1;
            for(int at=0;at<data.length;at+=8){pose.pose().transformPosition(Float.intBitsToFloat(data[at]),Float.intBitsToFloat(data[at+1]),Float.intBitsToFloat(data[at+2]),VERTEX_SCRATCH);out.addVertex(VERTEX_SCRATCH.x,VERTEX_SCRATCH.y,VERTEX_SCRATCH.z).setColor(color[0]*tr*shade,color[1]*tg*shade,color[2]*tb*shade,1).setUv(.5f,.5f).setUv1(0,0).setUv2(light&65535,light>>>16).setNormal(directionNormal[side*3],directionNormal[side*3+1],directionNormal[side*3+2]);}
        }
    }

    private static VertexConsumer partBuffer(MultiBufferSource buffers,RenderType type) {
        if(com.roblocraft.client.lighting.RbxRender.lit())return com.roblocraft.client.lighting.RbxRender.buffer(buffers,type);
        VertexConsumer out=PartRenderBatch.INSTANCE.getBuffer(buffers,type);
        if(currentReflectance>0&&com.roblocraft.client.lighting.RbxRender.current!=com.roblocraft.client.lighting.RbxRender.Mode.SHADOW)out=com.roblocraft.client.avatar.VertexLighting.reflective(out,PartRenderBatch.INSTANCE.getBuffer(buffers,com.roblocraft.client.avatar.AvatarRenderType.translucent(com.roblocraft.client.avatar.VertexLighting.ENVIRONMENT)),currentReflectance);
        return out;
    }

    private static RenderType decal(ResourceLocation texture) {
        return com.roblocraft.client.lighting.RbxRender.lit()?com.roblocraft.client.lighting.RbxRender.blockType(texture,true,VertexFormat.Mode.QUADS,currentReflectance):com.roblocraft.client.avatar.AvatarRenderType.translucent(texture);
    }

    private static RenderType renderType(ResourceLocation texture,PartVisual visual) {
        if(com.roblocraft.client.lighting.RbxRender.lit())return com.roblocraft.client.lighting.RbxRender.blockType(texture,visual.translucent,VertexFormat.Mode.QUADS,visual.reflectance);
        return visual.translucent?com.roblocraft.client.avatar.AvatarRenderType.translucent(texture):com.roblocraft.client.avatar.AvatarRenderType.cutout(texture);
    }

    private static RenderType renderType(ResourceLocation texture,PhysicsPartEntity entity) {
        if(com.roblocraft.client.lighting.RbxRender.lit())return com.roblocraft.client.lighting.RbxRender.blockType(texture,entity.transparency()>0||entity.forceField(),VertexFormat.Mode.QUADS,currentReflectance);
        return entity.transparency()>0||entity.forceField()?com.roblocraft.client.avatar.AvatarRenderType.translucent(texture):com.roblocraft.client.avatar.AvatarRenderType.cutout(texture);
    }

    private static ResourceLocation f3xTexture(String name) {
        return F3X_TEXTURES.computeIfAbsent(name,k->ResourceLocation.fromNamespaceAndPath("roblocraft","textures/f3x/"+k+".png"));
    }

    private static BuildingVisual buildingOf(PhysicsPartEntity entity) {
        BuildingVisual visual=BUILDINGS.get(entity);
        if(visual==null||visual.revision()!=entity.buildingRevision()){
            visual=new BuildingVisual(entity.buildingRevision(),entity.building());BUILDINGS.put(entity,visual);
        }
        return visual;
    }

    private static void placeBuilding(PhysicsPartEntity entity,PartVisual visual,PoseStack poses,MultiBufferSource buffers,int light) {
        if(visual.transparency>=1)return;
        var material=visual.material;
        if(material==com.roblocraft.physics.Material.Neon)light=15728880;
        String shape=entity.buildingShape();
        var maps=visual.maps!=null&&visual.maps.ready?visual.maps:null;
        boolean atlas=maps!=null&&maps.detail!=null;
        boolean surfaced=atlas&&(shape.equals("Ball")||shape.equals("Cylinder"));
        var main=maps!=null?maps.color:!PartMaterials.local(visual.materialName)?PLAIN:MATERIAL_TEXTURES[material.ordinal()];
        shiftFor(entity,maps!=null&&maps.shifted);
        var tag=buildingOf(entity).tag();
        int faces=tag.getInt("Faces");
        float alpha=1-visual.transparency;
        var mesh=PlaceShapes.mesh(shape,visual.sx/.36f,visual.sy/.36f,visual.sz/.36f,tag.getInt("TrussStyle"));
        float[] quads=mesh.quads;
        poses.scale(.36f,.36f,.36f);
        var pose=poses.last();
        VertexConsumer out=partBuffer(buffers,renderType(main,visual));
        for(int i=0,at=0;i<mesh.sides.length;i++){
            int overlay=surfaced?PartMaterials.atlasOverlay(faces>>(mesh.sides[i]*4)&15):com.roblocraft.client.lighting.RbxRender.overlay();
            for(int corner=0;corner<4;corner++,at+=8){
                pose.pose().transformPosition(quads[at],quads[at+1],quads[at+2],VERTEX_SCRATCH);
                pose.transformNormal(quads[at+5],quads[at+6],quads[at+7],NORMAL_SCRATCH);
                lit(out,visual.r,visual.g,visual.b,alpha,light).setUv(quads[at+3]+shiftU,quads[at+4]+shiftV).setOverlay(overlay).setLight(light).setNormal(NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);
            }
        }
    }

    private static void renderBuilding(PhysicsPartEntity entity,PoseStack poses,org.joml.Vector3f size,MultiBufferSource buffers,int light) {
        if(entity.transparency()>=1)return;
        var tag=buildingOf(entity).tag();var mesh=tag.getCompound("Mesh");
        var material=entity.material;
        if(material==com.roblocraft.physics.Material.Neon)light=15728880;
        float alpha=(1-entity.transparency())*(material==com.roblocraft.physics.Material.Glass?.45f:1);
        int color=entity.color();
        float r=(color>>16&255)/255f,g=(color>>8&255)/255f,b=(color&255)/255f;
        String shape=entity.buildingShape();
        boolean hasMesh=tag.contains("Mesh");
        if(hasMesh) {
            poses.pushPose();
            poses.translate(com.roblocraft.f3x.F3xProperties.value(mesh,"OffsetX",0)*.36/size.x,com.roblocraft.f3x.F3xProperties.value(mesh,"OffsetY",0)*.36/size.y,com.roblocraft.f3x.F3xProperties.value(mesh,"OffsetZ",0)*.36/size.z);
            poses.scale((float)com.roblocraft.f3x.F3xProperties.value(mesh,"ScaleX",1),(float)com.roblocraft.f3x.F3xProperties.value(mesh,"ScaleY",1),(float)com.roblocraft.f3x.F3xProperties.value(mesh,"ScaleZ",1));
            int tint=mesh.contains("Color")?mesh.getInt("Color"):0xffffff;
            r*=(tint>>16&255)/255f;g*=(tint>>8&255)/255f;b*=(tint&255)/255f;
            shape=mesh.getString("Kind");
        }
        if(shape.equals("FileMesh")||shape.equals("Head")) {
            boolean file=shape.equals("FileMesh");
            float[] data=fileMesh(file?mesh.getString("Asset"):"head",!file);
            if(file)poses.scale(.36f/size.x,.36f/size.y,.36f/size.z);
            var out=partBuffer(buffers,renderType(MATERIAL_TEXTURES[material.ordinal()],entity));
            for(int at=0;at<data.length;at+=24)for(int corner=0;corner<4;corner++){
                int i=at+Math.min(corner,2)*8;
                poses.last().pose().transformPosition(data[i],data[i+1],data[i+2],VERTEX_SCRATCH);
                poses.last().transformNormal(data[i+5],data[i+6],data[i+7],NORMAL_SCRATCH);
                lit(out,r,g,b,alpha,light).setUv(data[i+3],data[i+4]).setOverlay(com.roblocraft.client.lighting.RbxRender.overlay()).setLight(light).setNormal(NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);
            }
            meshOverlays(entity,poses,tag.getCompound("Textures"),data,file,size,buffers,light,alpha);
        } else {
            var surfaces=tag.getCompound("Surfaces");var textures=tag.getCompound("Textures");
            for(var geometry:com.roblocraft.f3x.F3xGeometry.faces(shape)) {
                int side=geometry.side();String key=Integer.toString(side);
                ResourceLocation texture=MATERIAL_TEXTURES[material.ordinal()];
                String surface=surfaces.getString(key);
                if(surface.isEmpty())surface=!hasMesh&&material==com.roblocraft.physics.Material.Plastic?(side==0?"Studs":side==1?"Inlets":"Smooth"):"Smooth";
                boolean tiled=surface.equals("Studs")||surface.equals("Inlets")||surface.equals("Weld")||surface.equals("Glue")||surface.equals("Universal");
                if(texture==PLAIN&&(surface.equals("Smooth")||surface.equals("SmoothNoOutlines")))texture=f3xTexture("surface_"+surface.toLowerCase(java.util.Locale.ROOT));
                if(tiled)texture=f3xTexture("surface_"+surface.toLowerCase(java.util.Locale.ROOT));
                float width=(side<2?size.x:side<4?size.x:size.z)/.36f;
                float height=(side<2?size.z:size.y)/.36f;
                projectedFace(poses,partBuffer(buffers,renderType(texture,entity)),geometry,light,r,g,b,alpha,tiled?width/2:1,tiled?height/2:1,0);
                var overlay=textures.getCompound(key);
                if(!overlay.isEmpty()) {
                    boolean repeat=overlay.getString("Kind").equals("Texture");
                    float u=repeat?width/(float)com.roblocraft.f3x.F3xProperties.value(overlay,"U",2):1;
                    float v=repeat?height/(float)com.roblocraft.f3x.F3xProperties.value(overlay,"V",2):1;
                    projectedFace(poses,partBuffer(buffers,decal(f3xTexture("texture_"+overlay.getString("Asset")))),geometry,light,1,1,1,alpha*(1-(float)com.roblocraft.f3x.F3xProperties.value(overlay,"Transparency",0)),u,v,.001f);
                } else if(entity.buildingShape().equals("Spawn")&&side==0&&!hasMesh) {
                    projectedFace(poses,partBuffer(buffers,decal(f3xTexture("texture_spawn"))),geometry,light,1,1,1,alpha,1,1,.001f);
                }
            }
            if(!hasMesh)for(int side=0;side<6;side++) {
                String surface=surfaces.getString(Integer.toString(side));
                if(surface.equals("Hinge")||surface.equals("Motor")||surface.equals("SteppingMotor")) {
                    var out=partBuffer(buffers,renderType(f3xTexture("surface_"+surface.toLowerCase(java.util.Locale.ROOT)),entity));
                    float cr=surface.equals("Hinge")?1:surface.equals("Motor")?.8f:.35f;
                    float cg=surface.equals("Hinge")?.8f:surface.equals("Motor")?.35f:.65f;
                    for(var connector:com.roblocraft.f3x.F3xGeometry.connectorFaces(side))projectedFace(poses,out,connector,light,cr,cg,.1f,alpha,1,1,0);
                }
            }
        }
        if(hasMesh)poses.popPose();
    }

    private static void meshOverlays(PhysicsPartEntity entity,PoseStack poses,net.minecraft.nbt.CompoundTag textures,float[] data,boolean file,org.joml.Vector3f size,MultiBufferSource buffers,int light,float alpha) {
        if(textures.isEmpty())return;
        for(int at=0;at<data.length;at+=24) {
            float nx=data[at+5]+data[at+13]+data[at+21],ny=data[at+6]+data[at+14]+data[at+22],nz=data[at+7]+data[at+15]+data[at+23];
            int side=Math.abs(ny)>=Math.max(Math.abs(nx),Math.abs(nz))?(ny>=0?0:1):Math.abs(nz)>=Math.abs(nx)?(nz>=0?2:3):(nx>=0?4:5);
            var overlay=textures.getCompound(Integer.toString(side));if(overlay.isEmpty())continue;
            boolean tiled=overlay.getString("Kind").equals("Texture");
            float u=tiled?(side<4?size.x:size.z)/.36f/(float)com.roblocraft.f3x.F3xProperties.value(overlay,"U",2):1;
            float v=tiled?(side<2?size.z:size.y)/.36f/(float)com.roblocraft.f3x.F3xProperties.value(overlay,"V",2):1;
            var out=partBuffer(buffers,decal(f3xTexture("texture_"+overlay.getString("Asset"))));
            float opacity=alpha*(1-(float)com.roblocraft.f3x.F3xProperties.value(overlay,"Transparency",0));
            for(int corner=0;corner<4;corner++) {
                int i=at+Math.min(corner,2)*8;
                float x=file?data[i]*.36f/size.x:data[i],y=file?data[i+1]*.36f/size.y:data[i+1],z=file?data[i+2]*.36f/size.z:data[i+2];
                float s=side<4?x+.5f:side==4?.5f-z:z+.5f,t=side==0?z+.5f:side==1?.5f-z:.5f-y;
                if(side==3)s=.5f-x;
                poses.last().pose().transformPosition(data[i]+data[i+5]*.001f,data[i+1]+data[i+6]*.001f,data[i+2]+data[i+7]*.001f,VERTEX_SCRATCH);
                poses.last().transformNormal(data[i+5],data[i+6],data[i+7],NORMAL_SCRATCH);
                lit(out,1,1,1,opacity,light).setUv(s*u,t*v).setOverlay(com.roblocraft.client.lighting.RbxRender.overlay()).setLight(light).setNormal(NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);
            }
        }
    }

    private static void projectedFace(PoseStack poses,VertexConsumer out,com.roblocraft.f3x.F3xGeometry.Face face,int light,float r,float g,float b,float alpha,float u,float v,float offset) {
        int side=face.side();
        for(int i=0;i<4;i++) {
            float[] p=face.points()[i];
            float s=side<4?p[0]+.5f:side==4?.5f-p[2]:p[2]+.5f;
            float t=side==0?p[2]+.5f:side==1?.5f-p[2]:.5f-p[1];
            if(side==3)s=.5f-p[0];
            poses.last().pose().transformPosition(p[0]+face.nx()*offset,p[1]+face.ny()*offset,p[2]+face.nz()*offset,VERTEX_SCRATCH);
            poses.last().transformNormal(face.nx(),face.ny(),face.nz(),NORMAL_SCRATCH);
            lit(out,r,g,b,alpha,light).setUv(s*u,t*v).setOverlay(com.roblocraft.client.lighting.RbxRender.overlay()).setLight(light).setNormal(NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);
        }
    }

    private static float[] fileMesh(String asset,boolean normalized) {
        String key=asset+(normalized?"/normalized":"");
        return FILE_MESHES.computeIfAbsent(key,k->{
            if(!com.roblocraft.f3x.F3xProperties.FILE_MESHES.contains(asset))throw new IllegalArgumentException("Unshipped mesh");
            try(var stream=PhysicsPartRenderer.class.getResourceAsStream("/assets/roblocraft/meshes/f3x/"+asset+".mesh")) {
                if(stream==null)throw new java.io.IOException("Missing shipped mesh "+asset);
                var decoded=com.roblocraft.roblox.RbxMesh.parse(stream.readNBytes(8*1024*1024+1));
                float[][] vertices=decoded.vertices();
                org.joml.Vector3f min=new org.joml.Vector3f(Float.POSITIVE_INFINITY),max=new org.joml.Vector3f(Float.NEGATIVE_INFINITY);
                for(float[] vertex:vertices){for(float n:vertex)if(!Float.isFinite(n))throw new java.io.IOException("Invalid mesh coordinate");min.min(new org.joml.Vector3f(vertex[0],vertex[1],vertex[2]));max.max(new org.joml.Vector3f(vertex[0],vertex[1],vertex[2]));}
                var extent=new org.joml.Vector3f(max).sub(min);var center=new org.joml.Vector3f(min).add(max).mul(.5f);
                float[] data=new float[decoded.faces().length*24];int at=0;
                for(int[] face:decoded.faces())for(int index:face){float[] p=vertices[index];
                    for(int axis=0;axis<3;axis++)data[at++]=normalized?(p[axis]-center.get(axis))/Math.max(.001f,extent.get(axis)):p[axis];
                    data[at++]=p[6];data[at++]=p[7];
                    var n=new org.joml.Vector3f(p[3],p[4],p[5]);
                    if(normalized)n.mul(extent);
                    if(n.lengthSquared()<1e-12f){float[] a=vertices[face[0]],b=vertices[face[1]],c=vertices[face[2]];n.set(b[0]-a[0],b[1]-a[1],b[2]-a[2]).cross(c[0]-a[0],c[1]-a[1],c[2]-a[2]);if(normalized)n.mul(extent);}
                    if(n.lengthSquared()<1e-12f)n.set(0,1,0);else n.normalize();
                    data[at++]=n.x;data[at++]=n.y;data[at++]=n.z;
                }
                return data;
            }catch(java.io.IOException e){throw new IllegalStateException("Cannot decode shipped mesh "+asset,e);}
        });
    }

    private static VertexConsumer lit(VertexConsumer out,float r,float g,float b,float alpha,int light) {
        com.roblocraft.client.avatar.VertexLighting.transformed(out,VERTEX_SCRATCH,NORMAL_SCRATCH,r,g,b,alpha,light,currentNeon);
        return out;
    }

    private static void face(
            PoseStack poses,
            VertexConsumer out,
            int light,
            float r,
            float g,
            float b,
            float alpha,
            float[][] points,
            float nx,
            float ny,
            float nz,
            float u,
            float v,
            float studsWide,
            float studsHigh,
            boolean tiled) {
        boolean shaded=com.roblocraft.client.lighting.RbxRender.materialShaded();
        if(shaded){u=studsWide/8f;v=studsHigh/8f;}
        int overlay=faceOverlay>=0?faceOverlay:com.roblocraft.client.lighting.RbxRender.lit()?com.roblocraft.client.lighting.RbxRender.brickOverlay(studsWide,studsHigh,tiled):OverlayTexture.NO_OVERLAY;
        poses.last().transformNormal(nx,ny,nz,NORMAL_SCRATCH);
        poses.last().pose().transformPosition(nx*.5f,ny*.5f,nz*.5f,VERTEX_SCRATCH);
        int baked=com.roblocraft.client.avatar.VertexLighting.faceColor(VERTEX_SCRATCH,NORMAL_SCRATCH,r,g,b,alpha,light,currentNeon,ny>0?0:ny<0?1:nz>0?2:nz<0?3:nx>0?4:5);
        for (int i = 0; i < 4; i++) {
            int side=ny>0?0:ny<0?1:nz>0?2:nz<0?3:nx>0?4:5;
            VERTEX_SCRATCH.set(CUBE_CORNERS[CORNER_INDICES[side][i]]);
            float tu=i==1||i==2?u:0,tv=i<2?v:0;
            if(shaded&&ny!=0){tu=u-tu;tv=v-tv;}
            if(shaded){tu+=shiftU;tv+=shiftV;}
            if(currentReflectance==0){out.addVertex(VERTEX_SCRATCH.x,VERTEX_SCRATCH.y,VERTEX_SCRATCH.z,baked,tu,tv,overlay,light,NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);continue;}
            lit(out,r,g,b,alpha,light)
                    .setUv(tu,tv)
                    .setOverlay(overlay)
                    .setLight(light)
                    .setNormal(NORMAL_SCRATCH.x,NORMAL_SCRATCH.y,NORMAL_SCRATCH.z);
        }
    }
}

