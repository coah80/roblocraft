package com.roblocraft.luau.client;

import com.roblocraft.client.PartMaterials;
import com.roblocraft.luau.env.*;
import com.roblocraft.luau.mc.TerrainMaterials;
import com.roblocraft.client.avatar.VertexLighting;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.core.*;
import net.minecraft.client.renderer.LevelRenderer;

public final class TerrainDetailRender {
    private TerrainDetailRender() {}
    private record Face(BlockPos position,Direction direction,Instance appearance,String material) {}
    private static final ArrayList<Face> FACES=new ArrayList<>();
    private static BlockPos center;
    private static long updated;
    private static Object world;
    private static final int RADIUS=12, MAX_FACES=6144;
    public static void render(WorldRenderContext c) {
        if(ClientHost.env==null||!VisualLighting.placeMaterials()||c.matrixStack()==null||c.consumers()==null||com.roblocraft.client.terrain.TerrainClient.hidesBlocks())return;
        Instance service=ClientHost.env.service("MaterialService");
        Map<String,Instance> variants=new HashMap<>();Map<String,String> overrides=Visuals.overrides(service);
        if(service!=null)for(Instance child:service.children())if(child.isA("MaterialVariant")&&child.name().equals(overrides.get(Visuals.text(child,"BaseMaterial"))))variants.put(Visuals.text(child,"BaseMaterial"),child);
        Instance terrain=terrain();
        BlockPos camera=BlockPos.containing(c.camera().getPosition());long tick=c.world().getGameTime();
        if(world!=c.world()||center==null||center.distManhattan(camera)>4||tick-updated>=10) {
            world=c.world();center=camera;updated=tick;FACES.clear();
            outer:for(int x=-RADIUS;x<=RADIUS;x++)for(int z=-RADIUS;z<=RADIUS;z++)for(int y=-RADIUS;y<=RADIUS;y++) {
                BlockPos p=camera.offset(x,y,z);if(!c.world().hasChunkAt(p))continue;
                var state=c.world().getBlockState(p);if(state.isAir()||!state.isSolidRender(c.world(),p))continue;
                String material=TerrainMaterials.material(state);
                Instance variant=variants.get(material);
                boolean empty=variant==null&&PartMaterials.terrain(material,"Top",service)==null;
                if(empty)continue;
                for(Direction direction:Direction.values()) {
                    BlockPos next=p.relative(direction);if(c.world().getBlockState(next).isSolidRender(c.world(),next))continue;
                    String face=direction==Direction.UP?"Top":direction==Direction.DOWN?"Bottom":"Side";Instance appearance=variant;
                    if(variant!=null)for(Instance detail:variant.children())if(detail.isA("TerrainDetail")&&Visuals.text(detail,"Face").equals(face)){appearance=detail;break;}
                    FACES.add(new Face(p,direction,appearance,material));if(FACES.size()>=MAX_FACES)break outer;
                }
            }
        }
        var cameraPosition=c.camera().getPosition();
        for(Face face:FACES) {
            String side=face.direction==Direction.UP?"Top":face.direction==Direction.DOWN?"Bottom":"Side";
            float tile=8f*.36f;
            float[] cube=SurfaceMaterials.cube(1.002f,1.002f,1.002f,tile);int axis=face.direction.getAxis()==Direction.Axis.X?0:face.direction.getAxis()==Direction.Axis.Y?1:2;
            int start=(axis*2+(face.direction.getAxisDirection()==Direction.AxisDirection.POSITIVE?1:0))*48;
            float[] vertices=Arrays.copyOfRange(cube,start,start+48);
            var poses=c.matrixStack();poses.pushPose();poses.translate(face.position.getX()+.5-cameraPosition.x,face.position.getY()+.5-cameraPosition.y,face.position.getZ()+.5-cameraPosition.z);
            if(face.appearance!=null&&face.appearance.isA("TerrainDetail")&&!face.appearance.destroyed()) {
                SurfaceMaterials.Surface surface=SurfaceMaterials.get(face.appearance,0xffffff);
                if(surface!=null) {
                    float studs=Math.max(.001f,(float)Visuals.number(face.appearance,"StudsPerTile",10)*.36f);
                    float[] scaled=Arrays.copyOfRange(SurfaceMaterials.cube(1.002f,1.002f,1.002f,studs),start,start+48);
                    VertexLighting.mesh(scaled,surface.texture(),poses,c.consumers(),LevelRenderer.getLightColor(c.world(),face.position.relative(face.direction)),1,1,1,1,surface.look());
                    poses.popPose();continue;
                }
            }
            PartMaterials.Maps maps=PartMaterials.terrain(face.material,side,service);
            if(maps==null||!maps.ready||maps.color==null){poses.popPose();continue;}
            int rgb=terrain==null?0xffffff:((Terrain)terrain).colorOf(face.material);
            com.roblocraft.client.lighting.RbxRender.materialMaps(maps,VisualLighting.exposure());
            com.roblocraft.client.lighting.RbxRender.linear(true);
            VertexLighting.mesh(vertices,maps.color,poses,c.consumers(),LevelRenderer.getLightColor(c.world(),face.position.relative(face.direction)),(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,1,null);
            com.roblocraft.client.lighting.RbxRender.resetMaps();
            poses.popPose();
        }
    }
    private static Instance terrain() {
        for(Instance child:ClientHost.env.workspace().children())if(child.isA("Terrain"))return child;
        return null;
    }
}
