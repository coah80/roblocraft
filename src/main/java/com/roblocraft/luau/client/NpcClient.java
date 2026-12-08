package com.roblocraft.luau.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.ClientParts;
import com.roblocraft.client.LuauFxClient;
import com.roblocraft.roblox.AvatarPipeline;
import com.roblocraft.client.avatar.AnimationTracks;
import com.roblocraft.client.avatar.ObjMesh;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.avatar.RigClip;
import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.ui.TextLayout;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.Humanoid;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Joints;
import com.roblocraft.luau.env.NpcClasses;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.roblox.AvatarCache;
import com.roblocraft.roblox.RbxMesh;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class NpcClient {
    static final double STUD = 0.36;
    static final HashMap<String, float[]> MESHES = new HashMap<>();
    static final HashMap<String, RbxMesh> SKIN_MESHES = new HashMap<>();
    public static List<JsonObject> localTracks(java.util.UUID player) {
        var env=ClientHost.env;var mc=Minecraft.getInstance();
        if(env==null||mc.player==null||!mc.player.getUUID().equals(player))return List.of();
        ArrayList<JsonObject> out=new ArrayList<>();
        for(var track:env.fx.tracks)if(track.isA("AnimationTrack")&&track.animator!=null&&track.animator.parent() instanceof Humanoid h&&h.player==env.localPlayer&&(track.playing||track.stopping)) {
            JsonObject s=new JsonObject(),p=new JsonObject();s.addProperty("id",-track.fxId);s.addProperty("asset",track.animation==null?0:com.roblocraft.luau.mc.FxAssets.id(track.animation.text("AnimationId")));
            if(track.embeddedClip!=null)s.add("embedded",new com.google.gson.Gson().toJsonTree(track.embeddedClip.raw()));
            p.addProperty("IsPlaying",track.playing);p.addProperty("TimePosition",track.time);p.addProperty("WeightCurrent",track.weight);Object priority=track.value("Priority");p.addProperty("Priority",priority instanceof com.roblocraft.luau.env.types.RbxEnumItem i?i.value:1000);s.add("props",p);out.add(s);
        }
        return out;
    }
    static final HashSet<String> MESH_PENDING = new HashSet<>();
    static final HashMap<Integer, AnimationTracks> ANIMATORS = new HashMap<>();
    static final HashMap<Integer, Long> ANIMATOR_CLOCK = new HashMap<>();
    static final java.util.WeakHashMap<Instance, Look> LOOKS = new java.util.WeakHashMap<>();
    static final HashMap<String, org.joml.Matrix4f> NO_REST = new HashMap<>();
    static final HashMap<Integer, Long> POSED = new HashMap<>();
    static final HashMap<String, float[]> MESH_BOUNDS = new HashMap<>();
    static final HashMap<Integer, HashMap<Integer, JsonObject>> NPC_TRACKS = new HashMap<>();
    static final HashMap<Integer, Integer> TRACK_ROOT = new HashMap<>();
    static final HashMap<Instance, String> SIGS = new HashMap<>();
    static long sigFrame = -1;
    static AvatarPipeline pipeline;
    static com.roblocraft.luau.mc.FxAssets meshAssets;

    private NpcClient() {}

    private static final float[] UNIT_BOX = unitBox();
    private static final float SLOPE = (float) Math.sqrt(.5);
    private static final float[] UNIT_WEDGE = {
        -.5f, -.5f, -.5f, 0, 0, 0, -1, 0,  .5f, -.5f, -.5f, 1, 0, 0, -1, 0,  .5f, -.5f, .5f, 1, 1, 0, -1, 0,
        -.5f, -.5f, -.5f, 0, 0, 0, -1, 0,  .5f, -.5f, .5f, 1, 1, 0, -1, 0,  -.5f, -.5f, .5f, 0, 1, 0, -1, 0,
        -.5f, -.5f, .5f, 0, 0, 0, 0, 1,  .5f, -.5f, .5f, 1, 0, 0, 0, 1,  .5f, .5f, .5f, 1, 1, 0, 0, 1,
        -.5f, -.5f, .5f, 0, 0, 0, 0, 1,  .5f, .5f, .5f, 1, 1, 0, 0, 1,  -.5f, .5f, .5f, 0, 1, 0, 0, 1,
        .5f, -.5f, -.5f, 0, 0, 0, SLOPE, -SLOPE,  -.5f, -.5f, -.5f, 1, 0, 0, SLOPE, -SLOPE,  -.5f, .5f, .5f, 1, 1, 0, SLOPE, -SLOPE,
        .5f, -.5f, -.5f, 0, 0, 0, SLOPE, -SLOPE,  -.5f, .5f, .5f, 1, 1, 0, SLOPE, -SLOPE,  .5f, .5f, .5f, 0, 1, 0, SLOPE, -SLOPE,
        .5f, -.5f, -.5f, 0, 0, 1, 0, 0,  .5f, .5f, .5f, 1, 1, 1, 0, 0,  .5f, -.5f, .5f, 1, 0, 1, 0, 0,
        -.5f, -.5f, -.5f, 0, 0, -1, 0, 0,  -.5f, -.5f, .5f, 1, 0, -1, 0, 0,  -.5f, .5f, .5f, 1, 1, -1, 0, 0,
    };
    private static final int[] UNTEXTURED_FILE_MESH = {102, 0};

    public static final class MeshInfo {
        public String meshId = "";
        public String textureId = "";
        public float sx = 1, sy = 1, sz = 1, ox, oy, oz;
        public float vr = 1, vg = 1, vb = 1;
        public String type = "FileMesh";
    }

    static final class Look {
        String signature = "";
        ResourceLocation atlas;
        ResourceLocation face;
        HashMap<String, float[]> r15 = new HashMap<>();
        HashMap<String, float[]> r15Bounds = new HashMap<>();
        boolean building;
        boolean failed;
    }

    static final String[] R6_NAMES = {"Head", "Torso", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
    static final float[][] R6_DEFAULTS = {{2, 1, 1}, {2, 2, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}};
    static final HashMap<String, String[]> R15_GROUPS = new HashMap<>();

    static {
        R15_GROUPS.put("UpperTorso", new String[] {"torso", "UpperTorso", "LowerTorso"});
        R15_GROUPS.put("LowerTorso", new String[] {"torso", "UpperTorso", "LowerTorso"});
        R15_GROUPS.put("RightUpperArm", new String[] {"rightarm", "RightUpperArm", "RightLowerArm", "RightHand"});
        R15_GROUPS.put("RightLowerArm", new String[] {"rightarm", "RightUpperArm", "RightLowerArm", "RightHand"});
        R15_GROUPS.put("RightHand", new String[] {"rightarm", "RightUpperArm", "RightLowerArm", "RightHand"});
        R15_GROUPS.put("LeftUpperArm", new String[] {"leftarm", "LeftUpperArm", "LeftLowerArm", "LeftHand"});
        R15_GROUPS.put("LeftLowerArm", new String[] {"leftarm", "LeftUpperArm", "LeftLowerArm", "LeftHand"});
        R15_GROUPS.put("LeftHand", new String[] {"leftarm", "LeftUpperArm", "LeftLowerArm", "LeftHand"});
        R15_GROUPS.put("RightUpperLeg", new String[] {"rightleg", "RightUpperLeg", "RightLowerLeg", "RightFoot"});
        R15_GROUPS.put("RightLowerLeg", new String[] {"rightleg", "RightUpperLeg", "RightLowerLeg", "RightFoot"});
        R15_GROUPS.put("RightFoot", new String[] {"rightleg", "RightUpperLeg", "RightLowerLeg", "RightFoot"});
        R15_GROUPS.put("LeftUpperLeg", new String[] {"leftleg", "LeftUpperLeg", "LeftLowerLeg", "LeftFoot"});
        R15_GROUPS.put("LeftLowerLeg", new String[] {"leftleg", "LeftUpperLeg", "LeftLowerLeg", "LeftFoot"});
        R15_GROUPS.put("LeftFoot", new String[] {"leftleg", "LeftUpperLeg", "LeftLowerLeg", "LeftFoot"});
    }

    public static boolean customShape(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null || ClientHost.env == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        if (part == null) return false;
        MeshInfo info = meshFor(part);
        return info != null && !"Brick".equals(info.type) && !"Torso".equals(info.type);
    }
    private static int meshEpoch;

    public static boolean meshMissing(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (entity.clientMeshEpoch == meshEpoch && entity.clientMeshVersion == entity.dataVersion) return entity.clientMeshMissing;
        entity.clientMeshEpoch = meshEpoch;
        entity.clientMeshVersion = entity.dataVersion;
        boolean missing = false;
        BasePart part = ClientHost.host == null ? null : ClientHost.host.partFor(entity);
        if (part != null && !(part instanceof com.roblocraft.luau.env.CsgPart)) {
            MeshInfo info = meshFor(part);
            if (info != null && info.meshId != null && (info.type == null || info.type.equals("FileMesh"))) {
                float[] known = MESHES.get(com.roblocraft.roblox.ContentPaths.normalize(info.meshId));
                missing = known != null && known.length == 0;
            }
        }
        return entity.clientMeshMissing = missing;
    }

    public static boolean meshLoading(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null || ClientHost.env == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        if (part == null || part instanceof com.roblocraft.luau.env.CsgPart) return false;
        MeshInfo info = meshFor(part);
        if (info == null || info.meshId == null) return false;
        String type = info.type == null ? "FileMesh" : info.type;
        if (!type.equals("FileMesh")) return false;
        String key = com.roblocraft.roblox.ContentPaths.normalize(info.meshId);
        if (com.roblocraft.luau.mc.FxAssets.id(key) <= 0 && !(key.startsWith("rbxasset://fonts/") && key.endsWith(".mesh"))) return false;
        return !MESHES.containsKey(key);
    }
    public static boolean keepDynamic(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        if (part == null) return false;
        return npcPart(part) || meshFor(part) != null;
    }

    private static boolean boned(Instance node) {
        for (Instance child : node.children()) if (child instanceof com.roblocraft.luau.env.FxInstance fx && fx.isA("Bone") || boned(child)) return true;
        return false;
    }

    private static final float[] UNIT_BOUNDS = {1, 1, 1};

    private static boolean deformed(BasePart part) {
        return boned(part);
    }

    public static boolean isSkinnedWrap(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        return part != null && WrapFit.skinned(part);
    }

    public static int skinVersion(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null) return -1;
        BasePart part = ClientHost.host.partFor(entity);
        return part == null ? -1 : WrapFit.skinVersion(part);
    }

    public static float[] refreshSkinnedWrap(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null) return null;
        BasePart part = ClientHost.host.partFor(entity);
        if (!(part instanceof NpcClasses.MeshPart mp)) return null;
        String id = mp.meshId == null ? "" : com.roblocraft.roblox.ContentPaths.normalize(mp.meshId);
        return WrapFit.vertices(part, MESH_BOUNDS.getOrDefault(id, UNIT_BOUNDS));
    }

    public static int dynamicKind(com.roblocraft.parts.PhysicsPartEntity entity) {
        BasePart part = ClientHost.host == null ? null : ClientHost.host.partFor(entity);
        if (part == null) return 6;
        if (part instanceof com.roblocraft.luau.env.CsgPart) return 4;
        if (npcPart(part)) return 5;
        MeshInfo info = meshFor(part);
        if (info == null || "Editable".equals(info.type) || "Material".equals(info.type)) return 6;
        if (info.meshId != null && SKIN_MESHES.containsKey(com.roblocraft.roblox.ContentPaths.normalize(info.meshId)) && deformed(part)) return 6;
        return instancedMesh(entity) ? 0 : 7;
    }

    public static boolean instancedMesh(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null || !VisualLighting.placeMaterials()) return false;
        BasePart part = ClientHost.host.partFor(entity);
        if (part == null || part instanceof com.roblocraft.luau.env.CsgPart || part.localFade > 0.001f) return false;
        if (npcPart(part)) {
            if (DescriptionAvatars.overrides(part)) return false;
            if (deformed(part)) return false;
            Look look = lookFor(part);
            if (look != null && !look.failed) {
                int r6 = r6Index(part.name());
                if (r6 == 0) {
                    if (look.building || look.face != null) return false;
                } else if (r6 < 0) {
                    boolean ownTex = part instanceof NpcClasses.MeshPart mp && (mp.textureId != null && !mp.textureId.isBlank() || SurfaceMaterials.surfaceAppearance(part) != null);
                    if (!ownTex && (look.building || look.r15.containsKey(part.name()))) return false;
                }
            }
        }
        MeshInfo info = meshFor(part);
        if (info == null || "Editable".equals(info.type) || "Material".equals(info.type)) return false;
        if (info.meshId == null) return true;
        String key = com.roblocraft.roblox.ContentPaths.normalize(info.meshId);
        if (deformed(part)) return false;
        boolean file = info.type == null || info.type.equals("FileMesh");
        float[] known = file ? MESHES.get(key) : null;
        if (known != null) return known.length > 0;
        return !file || com.roblocraft.luau.mc.FxAssets.id(key) <= 0 && !(key.startsWith("rbxasset://fonts/") && key.endsWith(".mesh"));
    }

    public static boolean meshPending;
    public static boolean tintKnown, tintFixed;
    public static float tintR, tintG, tintB;

    public static String partPath(com.roblocraft.parts.PhysicsPartEntity entity) {
        BasePart part = ClientHost.host == null ? null : ClientHost.host.partFor(entity);
        return part == null ? "none" : part.className() + ":" + part.fullName();
    }

    public static int partRgb(com.roblocraft.parts.PhysicsPartEntity entity) {
        BasePart part = ClientHost.host == null ? null : ClientHost.host.partFor(entity);
        return part == null ? -1 : part.color.toRgbInt() & 0xffffff;
    }

    public static int meshKey(com.roblocraft.parts.PhysicsPartEntity entity) {
        meshPending = false;
        BasePart part = ClientHost.host == null ? null : ClientHost.host.partFor(entity);
        MeshInfo info = meshFor(part);
        if (info == null) return 1;
        int h = java.util.Objects.hash(info.meshId, info.textureId, info.type, part.material, com.roblocraft.luau.env.Visuals.text(part, "MaterialVariant"), com.roblocraft.luau.env.Visuals.bool(part, "DoubleSided", false));
        h = 31 * h + Float.hashCode(info.sx) + 3 * Float.hashCode(info.sy) + 5 * Float.hashCode(info.sz);
        h = 31 * h + Float.hashCode(info.ox) + 3 * Float.hashCode(info.oy) + 5 * Float.hashCode(info.oz);
        h = 31 * h + Float.hashCode(info.vr) + 3 * Float.hashCode(info.vg) + 5 * Float.hashCode(info.vb);
        h = 31 * h + Double.hashCode(part.sx) + 3 * Double.hashCode(part.sy) + 5 * Double.hashCode(part.sz);
        h = 31 * h + Double.hashCode(part.transparency);
        float[] wrapBody = WrapFit.bodyVertices(part);
        if (wrapBody != null) h = 31 * h + System.identityHashCode(wrapBody);
        else if (WrapFit.skinned(part)) h = 31 * h + 17;
        Instance node = part instanceof NpcClasses.MeshPart ? SurfaceMaterials.surfaceAppearance(part) : null;
        if (node != null) {
            var maps = com.roblocraft.client.PartMaterials.appearance(node);
            meshPending = maps == null;
            h = 31 * h + (maps == null ? 7 : System.identityHashCode(maps));
        } else if (info.textureId != null && !info.textureId.isBlank()) {
            var texture = LuauFxClient.texture(info.textureId);
            meshPending = texture == null;
            h = 31 * h + java.util.Objects.hashCode(texture);
        }
        return h == 0 || h == 1 ? 2 : h;
    }

    public static boolean characterPart(com.roblocraft.parts.PhysicsPartEntity entity) {
        if (ClientHost.host == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        return part != null && npcPart(part);
    }

    static boolean npcPart(BasePart part) {
        if (part.env.npcParents.isEmpty()) return false;
        for (Instance a = part.parent(); a != null; a = a.parent()) if (part.env.npcParents.containsKey(a)) return true;
        return false;
    }

    public static final class ShadowShape {
        public boolean casts;
        public String shape;
        public float[] vertices;
        public int stride;
        public float ox, oy, oz, sx, sy, sz, sizeX, sizeY, sizeZ;
        public ResourceLocation texture;
        public boolean holes;
    }
    public static boolean shadowFocus(double[] out) {
        if (ClientHost.env == null) return false;
        var camera = ClientHost.env.currentCamera();
        if (camera == null || camera.focus == null) return false;
        out[0] = camera.focus.x * STUD; out[1] = camera.focus.y * STUD; out[2] = camera.focus.z * STUD;
        return true;
    }
    public static boolean hasCharacterParts() {
        if (ClientHost.env == null) return false;
        for (var player : ClientHost.env.players().players()) if (player.character != null) return true;
        return false;
    }
    public static void characterParts(java.util.function.Consumer<BasePart> out) {
        if (ClientHost.env == null) return;
        for (var player : ClientHost.env.players().players()) {
            Instance model = player.character;
            if (model == null) continue;
            for (Instance child : model.children()) if (child instanceof BasePart part && part.transparency <= .748f && com.roblocraft.luau.env.Visuals.bool(part, "CastShadow", true)) out.accept(part);
        }
    }
    public static void shadowShape(PhysicsPartEntity entity, float bx, float by, float bz, boolean load, ShadowShape out) {
        out.casts = true; out.shape = "Normal"; out.vertices = null; out.stride = 0; out.texture = null; out.holes = false;
        out.ox = out.oy = out.oz = 0; out.sx = out.sizeX = bx; out.sy = out.sizeY = by; out.sz = out.sizeZ = bz;
        if (entity.hiddenBody() || meshMissing(entity)) { out.casts = false; return; }
        BasePart part = ClientHost.host == null ? null : ClientHost.host.partFor(entity);
        if (part == null) return;
        if (!com.roblocraft.luau.env.Visuals.bool(part, "CastShadow", true) || WrapFit.fitted(part)) { out.casts = false; return; }
        if (part instanceof com.roblocraft.luau.env.CsgPart csg) {
            if (csg.geometry == null) return;
            float[] scale = csg.drawScale(csg.bounds()), center = csg.shapeCenter();
            out.vertices = CsgRender.positions(csg); out.stride = 3;
            if (center != null) { out.ox = -.36f * center[0]; out.oy = -.36f * center[1]; out.oz = -.36f * center[2]; }
            out.sx = .36f * scale[0]; out.sy = .36f * scale[1]; out.sz = .36f * scale[2];
            return;
        }
        MeshInfo info = meshFor(part);
        if (info != null && !info.type.equals("Material") && !info.type.equals("Editable")) {
            float ox = (float) (info.ox * STUD), oy = (float) (info.oy * STUD), oz = (float) (info.oz * STUD);
            if (texturedBox(part, info)) { out.vertices = UNIT_BOX; out.stride = 8; out.texture = LuauFxClient.texture(info.textureId); out.ox = ox; out.oy = oy; out.oz = oz; out.sx = (float) (STUD * info.sx); out.sy = (float) (STUD * info.sy); out.sz = (float) (STUD * info.sz); return; }
            switch (info.type) {
                case "Brick", "Torso" -> { out.ox = ox; out.oy = oy; out.oz = oz; out.sx = bx * info.sx; out.sy = by * info.sy; out.sz = bz * info.sz; return; }
                case "Wedge" -> { out.shape = "RbxWedge"; out.ox = ox; out.oy = oy; out.oz = oz; out.sx = bx * info.sx; out.sy = by * info.sy; out.sz = bz * info.sz; return; }
                case "Sphere" -> { out.shape = "Ball"; out.ox = ox; out.oy = oy; out.oz = oz; scaled(out, part, info, 1, 1, 1); return; }
                case "Cylinder" -> { out.vertices = cylinderX(); out.stride = 8; out.ox = ox; out.oy = oy; out.oz = oz; scaled(out, part, info, 1, 1, 1); return; }
                case "CylinderY" -> { out.vertices = cylinder(); out.stride = 8; out.ox = ox; out.oy = oy; out.oz = oz; scaled(out, part, info, 1, 1, 1); return; }
                case "Head" -> { out.vertices = ObjMesh.get("r6_head").vertices(); out.stride = 8; out.ox = ox; out.oy = oy; out.oz = oz; scaled(out, part, info, 1.198f, 1.202f, 1.198f); return; }
                default -> {
                    info.meshId = com.roblocraft.roblox.ContentPaths.normalize(info.meshId);
                    float[] vertices = load ? meshVertices(info, part) : MESHES.get(info.meshId);
                    if (vertices == null || vertices.length == 0) return;
                    out.vertices = vertices; out.stride = 8; out.ox = ox; out.oy = oy; out.oz = oz;
                    boolean placeLit = com.roblocraft.luau.client.VisualLighting.placeMaterials();
                    Instance surfaceNode = placeLit && part instanceof NpcClasses.MeshPart ? SurfaceMaterials.surfaceAppearance(part) : null;
                    if (surfaceNode != null) {
                        var surfaceMaps = com.roblocraft.client.PartMaterials.appearance(surfaceNode);
                        if (surfaceMaps != null && surfaceMaps.surfaceMode == com.roblocraft.client.PartMaterials.SURFACE_TRANSPARENCY) { out.texture = surfaceMaps.color; out.holes = true; }
                    } else if (info.textureId != null && !info.textureId.isBlank() && placeLit) out.texture = LuauFxClient.texture(info.textureId);
                    if (part instanceof NpcClasses.MeshPart) {
                        float[] bounds = MESH_BOUNDS.getOrDefault(info.meshId, new float[] {1, 1, 1});
                        scaled(out, part, info, Math.max(1e-6f, bounds[0]), Math.max(1e-6f, bounds[1]), Math.max(1e-6f, bounds[2]));
                    } else { out.sx = (float) (STUD * info.sx); out.sy = (float) (STUD * info.sy); out.sz = (float) (STUD * info.sz); }
                    return;
                }
            }
        }
        if (part.className().equals("TrussPart")) {
            out.vertices = com.roblocraft.client.PlaceShapes.mesh("RbxTruss", bx / (float) STUD, by / (float) STUD, bz / (float) STUD, entity.building().getInt("TrussStyle")).triangles();
            out.stride = 3; out.sx = out.sy = out.sz = (float) STUD;
            return;
        }
        out.shape = switch (part.shape) {
            case "Ball" -> "Ball";
            case "Cylinder" -> "Cylinder";
            case "Wedge" -> "RbxWedge";
            case "CornerWedge" -> "RbxCorner";
            default -> "Normal";
        };
        if (out.shape.equals("Ball")) out.sx = out.sy = out.sz = Math.min(bx, Math.min(by, bz));
        else if (out.shape.equals("Cylinder")) out.sy = out.sz = Math.min(by, bz);
    }
    private static void scaled(ShadowShape out, BasePart part, MeshInfo info, float dx, float dy, float dz) {
        out.sx = (float) (STUD * part.sx * info.sx / dx); out.sy = (float) (STUD * part.sy * info.sy / dy); out.sz = (float) (STUD * part.sz * info.sz / dz);
    }

    public static MeshInfo meshFor(BasePart part) {
        if (part == null) return null;
        if (part instanceof com.roblocraft.luau.env.CsgPart) { MeshInfo info = new MeshInfo(); info.type = "CSG"; return info; }
        if (part instanceof NpcClasses.MeshPart mp) {
            MeshInfo info = new MeshInfo();
            info.meshId = mp.meshId;
            info.textureId = mp.textureId;
            if (com.roblocraft.luau.env.EditableAssets.meshStream(part) != null) {
                info.type = "Editable";
                return info;
            }
            info.type = "FileMesh";
            if(info.meshId==null||info.meshId.isBlank()){if(SurfaceMaterials.appearance(part)==null||com.roblocraft.luau.client.VisualLighting.placeMaterials())return null;info.type="Material";}
            return info;
        }
        for (Instance c : part.children()) {
            if (c instanceof Joints.Mesh m) {
                MeshInfo info = new MeshInfo();
                info.meshId = m.meshId2();
                info.textureId = m.textureId2();
                info.type = m.meshType2();
                var s = m.scale2();
                var o = m.offset2();
                var v = m.vertexColor2();
                info.sx = s.x; info.sy = s.y; info.sz = s.z;
                info.ox = o.x; info.oy = o.y; info.oz = o.z;
                info.vr = v.x; info.vg = v.y; info.vb = v.z;
                return info;
            }
        }
        if (!com.roblocraft.luau.client.VisualLighting.placeMaterials() && SurfaceMaterials.appearance(part) != null) { MeshInfo info = new MeshInfo(); info.type = "Material"; return info; }
        return null;
    }


    public static boolean renderMeshPart(PhysicsPartEntity entity, PoseStack poses, MultiBufferSource buffers, int light) {
        if (ClientHost.host == null || ClientHost.env == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        if (part instanceof com.roblocraft.luau.env.CsgPart csg) return CsgRender.draw(csg,poses,buffers,light);
        MeshInfo info = meshFor(part);
        if (info == null) return false;
        boolean place = com.roblocraft.luau.client.VisualLighting.placeMaterials();
        Instance appearanceNode = place && part instanceof NpcClasses.MeshPart ? SurfaceMaterials.surfaceAppearance(part) : null;
        if (appearanceNode != null) { info.textureId = null; com.roblocraft.client.lighting.RbxRender.resetMaterial(); }
        boolean textured = info.textureId != null && !info.textureId.isBlank();
        boolean special = !(part instanceof NpcClasses.MeshPart);
        if (texturedBox(part, info)) info.type = "TexturedBox";
        if (info.type.equals("Brick") || info.type.equals("Torso")) {
            poses.translate(info.ox * STUD, info.oy * STUD, info.oz * STUD);
            poses.scale(info.sx, info.sy, info.sz);
            return false;
        }
        if (info.type.equals("CylinderY")) return renderLegacyCylinder(info, part, poses, buffers, light);
        if (info.type.equals("Editable")) return renderEditable(info, part, poses, buffers, light);
        float[] vertices = meshVertices(info, part);
        if(part instanceof NpcClasses.MeshPart){float[] deformed=SkinRender.deform(part,SKIN_MESHES.get(info.meshId),MESH_BOUNDS.getOrDefault(info.meshId,new float[]{1,1,1}));if(deformed!=null)vertices=deformed;else if(vertices!=null&&vertices.length>0){float[] fitted=WrapFit.vertices(part,MESH_BOUNDS.getOrDefault(info.meshId,new float[]{1,1,1}));if(fitted!=null)vertices=fitted;}}
        if (vertices == null || vertices.length == 0) return false;
        float[] bounds = part instanceof NpcClasses.MeshPart ? MESH_BOUNDS.getOrDefault(info.meshId, new float[] {1, 1, 1}) : null;
        ResourceLocation texture = info.textureId == null || info.textureId.isBlank() ? null : LuauFxClient.texture(info.textureId);
        if (texture == null) texture = LuauFxClient.texture("rbxassetid://0");
        if (texture == null) texture = ResourceLocation.fromNamespaceAndPath("roblocraft", "textures/avatar/white.png");
        float r = 1, g = 1, b = 1;
        if (part != null) { r = part.color.r * info.vr; g = part.color.g * info.vg; b = part.color.b * info.vb; }
        float alpha = part == null ? 1 : (float) (1 - part.transparency) * (1 - part.localFade);
        if (alpha <= 0.01f) return true;
        poses.pushPose();
        poses.translate(info.ox * STUD, info.oy * STUD, info.oz * STUD);
        if (part != null && info.type.equals("Head")) poses.scale((float) (STUD * part.sx * info.sx / 1.198), (float) (STUD * part.sy * info.sy / 1.202), (float) (STUD * part.sz * info.sz / 1.198));
        else if (bounds != null) poses.scale((float) (STUD * part.sx * info.sx / Math.max(1e-6f, bounds[0])), (float) (STUD * part.sy * info.sy / Math.max(1e-6f, bounds[1])), (float) (STUD * part.sz * info.sz / Math.max(1e-6f, bounds[2])));
        else if (part != null && (info.type.equals("Sphere") || info.type.equals("Cylinder") || info.type.equals("Wedge"))) poses.scale((float) (STUD * part.sx * info.sx), (float) (STUD * part.sy * info.sy), (float) (STUD * part.sz * info.sz));
        else poses.scale((float) (STUD * info.sx), (float) (STUD * info.sy), (float) (STUD * info.sz));
        SurfaceMaterials.Surface surface = place ? null : SurfaceMaterials.get(part);
        com.roblocraft.client.PartMaterials.Maps appearanceMaps=com.roblocraft.client.PartMaterials.appearance(appearanceNode);
        boolean flat=place&&surface==null&&part!=null&&appearanceMaps==null&&(appearanceNode!=null||textured||special&&(info.type.equals("FileMesh")||info.type.equals("TexturedBox")));
        if(flat&&textured){r=info.vr;g=info.vg;b=info.vb;}
        tintKnown=true;tintFixed=surface!=null||flat&&textured;tintR=info.vr;tintG=info.vg;tintB=info.vb;
        com.roblocraft.client.PartMaterials.Maps maps=appearanceMaps;
        if(maps==null&&surface==null&&part!=null&&place&&!flat){
            var service=ClientHost.materialService();
            String variant=com.roblocraft.luau.env.Visuals.text(part,"MaterialVariant");
            maps=variant.isEmpty()?com.roblocraft.client.PartMaterials.get(part.material,service):com.roblocraft.client.PartMaterials.variant(variant,service,part.material);
            if(maps==null||!maps.ready)maps=com.roblocraft.client.PartMaterials.get(part.material,service);
        }
        boolean shaded=maps!=null&&maps.ready&&maps.color!=null;
        if(shaded)texture=maps.color;
        float[] drawn=shaded&&appearanceMaps==null?VertexLighting.meshSink!=null?tileRule(vertices,bounds,part,info,maps.shifted?System.identityHashCode(part):0):materialUv(vertices,bounds,part,info,maps.shifted?System.identityHashCode(part):0):vertices;
        com.roblocraft.client.lighting.RbxRender.materialMaps(shaded?maps:null,com.roblocraft.luau.client.VisualLighting.exposure());
        com.roblocraft.client.lighting.RbxRender.linear(com.roblocraft.luau.client.VisualLighting.placeMaterials());
        com.roblocraft.client.lighting.RbxRender.glass(part!=null&&appearanceNode==null&&"Glass".equals(part.material));
        if(flat){int[] bytes=textured?com.roblocraft.client.MaterialTable.bytes(part.material,com.roblocraft.client.PartMaterials.use2022(ClientHost.materialService())):UNTEXTURED_FILE_MESH;com.roblocraft.client.lighting.RbxRender.flatMaterial(bytes[0],bytes[1],textured&&alpha>=.999f);}
        VertexLighting.cullBack=place&&(info.type.equals("FileMesh")||info.type.equals("TexturedBox"))&&!com.roblocraft.luau.env.Visuals.bool(part,"DoubleSided",false);
        try{
            if(surface!=null)VertexLighting.mesh(vertices,surface.texture(),poses,buffers,light,1,1,1,alpha,surface.look());
            else if(appearanceMaps!=null)VertexLighting.surfaceMesh(drawn,texture,poses,buffers,light,r,g,b,alpha,appearanceMaps.surfaceMode==com.roblocraft.client.PartMaterials.SURFACE_TRANSPARENCY||alpha<.999f);
            else if(flat&&textured&&alpha>=.999f)VertexLighting.opaqueMesh(drawn,texture,poses,buffers,light,r,g,b);
            else VertexLighting.mesh(drawn, texture, poses, buffers, light, r, g, b, alpha);
        }finally{VertexLighting.cullBack=false;}
        com.roblocraft.client.lighting.RbxRender.resetMaps();
        poses.popPose();
        return true;
    }

    private static float[] tileRule(float[] vertices,float[] bounds,com.roblocraft.luau.env.BasePart part,MeshInfo info,long seed) {
        boolean usable=bounds!=null||info.type.equals("Sphere")||info.type.equals("Cylinder")||info.type.equals("Wedge");
        float half=bounds!=null?1/16f:0;
        com.roblocraft.client.MeshInstances.tiles(usable,(float)part.sx*half,(float)part.sy*half,(float)part.sz*half,com.roblocraft.client.PartMaterials.shiftU(seed),com.roblocraft.client.PartMaterials.shiftV(seed));
        return vertices;
    }

    private static float[] materialUv(float[] vertices,float[] bounds,com.roblocraft.luau.env.BasePart part,MeshInfo info,long seed) {
        float[] out=vertices.clone();
        float shiftU=com.roblocraft.client.PartMaterials.shiftU(seed),shiftV=com.roblocraft.client.PartMaterials.shiftV(seed);
        float bx=bounds==null?1:bounds[0],by=bounds==null?1:bounds[1],bz=bounds==null?1:bounds[2];
        float mx=part!=null?(float)part.sx/(8f*Math.max(1e-6f,bx))*(float)info.sx:(float)(8*0.36f*info.sx);
        float my=part!=null?(float)part.sy/(8f*Math.max(1e-6f,by))*(float)info.sy:(float)(8*0.36f*info.sy);
        float mz=part!=null?(float)part.sz/(8f*Math.max(1e-6f,bz))*(float)info.sz:(float)(8*0.36f*info.sz);
        float ox=bounds!=null&&part!=null?(float)part.sx*.5f:0,oy=bounds!=null&&part!=null?(float)part.sy*.5f:0,oz=bounds!=null&&part!=null?(float)part.sz*.5f:0;
        for(int triangle=0;triangle+23<out.length;triangle+=24){
            float nx=vertices[triangle+5]+vertices[triangle+13]+vertices[triangle+21],ny=vertices[triangle+6]+vertices[triangle+14]+vertices[triangle+22],nz=vertices[triangle+7]+vertices[triangle+15]+vertices[triangle+23];
            float ax=Math.abs(nx),ay=Math.abs(ny),az=Math.abs(nz);
            for(int at=triangle;at<triangle+24;at+=8){
                float x=vertices[at]*mx-(bounds!=null?ox/8f:0),y=vertices[at+1]*my-(bounds!=null?oy/8f:0),z=vertices[at+2]*mz-(bounds!=null?oz/8f:0);
                float u,v;
                if(ay>=ax&&ay>=az){u=-x;v=ny>=0?-z:z;}
                else if(az>=ax){u=nz>=0?x:-x;v=-y;}
                else {u=nx>=0?-z:z;v=-y;}
                out[at+3]=u+shiftU;out[at+4]=v+shiftV;
            }
        }
        return out;
    }

    static boolean renderEditable(MeshInfo info, BasePart part, PoseStack poses, MultiBufferSource buffers, int light) {
        float[] vertices = com.roblocraft.luau.env.EditableAssets.meshStream(part);
        if (vertices == null || vertices.length < 12 || part == null || !com.roblocraft.luau.env.EditableAssets.finiteStream(vertices)) return false;
        float[] bounds = com.roblocraft.luau.env.EditableAssets.meshBounds(part);
        if (bounds == null) bounds = new float[] {1, 1, 1};
        ResourceLocation texture = info.textureId == null || info.textureId.isBlank() ? null : LuauFxClient.texture(info.textureId);
        if (texture == null) texture = LuauFxClient.texture("rbxassetid://0");
        if (texture == null) texture = ResourceLocation.fromNamespaceAndPath("roblocraft", "textures/avatar/white.png");
        boolean flat = com.roblocraft.luau.client.VisualLighting.placeMaterials() && info.textureId != null && !info.textureId.isBlank();
        float r = flat ? info.vr : part.color.r * info.vr, g = flat ? info.vg : part.color.g * info.vg, b = flat ? info.vb : part.color.b * info.vb;
        float alpha = (float) (1 - part.transparency) * (1 - part.localFade);
        if (alpha <= 0.01f) return true;
        if (flat) {
            int[] bytes = com.roblocraft.client.MaterialTable.bytes(part.material, com.roblocraft.client.PartMaterials.use2022(ClientHost.materialService()));
            com.roblocraft.client.lighting.RbxRender.materialMaps(null, com.roblocraft.luau.client.VisualLighting.exposure());
            com.roblocraft.client.lighting.RbxRender.flatMaterial(bytes[0], bytes[1], alpha >= .999f);
        }
        poses.pushPose();
        poses.translate(info.ox * STUD, info.oy * STUD, info.oz * STUD);
        poses.scale((float) (STUD * part.sx * info.sx / Math.max(1e-4f, bounds[0])), (float) (STUD * part.sy * info.sy / Math.max(1e-4f, bounds[1])), (float) (STUD * part.sz * info.sz / Math.max(1e-4f, bounds[2])));
        com.roblocraft.client.lighting.RbxRender.refresh();
        var out = com.roblocraft.client.lighting.RbxRender.lit()
            ? com.roblocraft.client.lighting.RbxRender.buffer(buffers, com.roblocraft.client.lighting.RbxRender.partType(texture, flat ? alpha < .999f : com.roblocraft.client.avatar.AvatarRenderType.blend(texture, alpha), com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES, 0))
            : com.roblocraft.client.PartRenderBatch.INSTANCE.getBuffer(buffers, com.roblocraft.client.avatar.AvatarRenderType.smooth(texture, alpha, VertexLighting.cullBack));
        var pose = poses.last();
        for (int at = 0; at + 12 <= vertices.length; at += 12)
            VertexLighting.vertex(out, pose, vertices[at], vertices[at + 1], vertices[at + 2], vertices[at + 3], vertices[at + 4], vertices[at + 5], vertices[at + 6], vertices[at + 7], vertices[at + 8] * r, vertices[at + 9] * g, vertices[at + 10] * b, vertices[at + 11] * alpha, light, false);
        poses.popPose();
        if (flat) com.roblocraft.client.lighting.RbxRender.resetMaps();
        return true;
    }

    static synchronized AvatarPipeline assets() {
        if (pipeline == null) pipeline = new AvatarPipeline(new AvatarHttp(), new AvatarCache(new File(Minecraft.getInstance().gameDirectory, "roblocraft").toPath()), UsernameClient.key());
        return pipeline;
    }

    static float[] meshVertices(MeshInfo info, BasePart part) {
        info.meshId=com.roblocraft.roblox.ContentPaths.normalize(info.meshId);
        String type = info.type == null ? "FileMesh" : info.type;
        if(type.equals("TexturedBox"))return UNIT_BOX;
        if(type.equals("Wedge"))return UNIT_WEDGE;
        if(type.equals("Material"))return SurfaceMaterials.cube(part.sx,part.sy,part.sz,Math.max(.001f,(float)com.roblocraft.luau.env.Visuals.number(SurfaceMaterials.appearance(part),"StudsPerTile",10)));
        if (type.equals("Sphere")) return sphere();
        if (type.equals("Cylinder")) return cylinderX();
        if (type.equals("Head")) return ObjMesh.get("r6_head").vertices();
        long id = com.roblocraft.luau.mc.FxAssets.id(info.meshId);
        boolean builtin=info.meshId.startsWith("rbxasset://fonts/")&&info.meshId.endsWith(".mesh");
        if (id <= 0&&!builtin) return null;
        float[] cached = MESHES.get(info.meshId);
        if (cached != null) return cached;
        if (!MESH_PENDING.add(info.meshId)) return null;
        final long assetId = id;
        final String key = info.meshId;
        Thread.ofVirtual().start(() -> {
            try {
                if (pipeline == null) pipeline = new AvatarPipeline(new AvatarHttp(), new AvatarCache(new File(Minecraft.getInstance().gameDirectory, "roblocraft").toPath()), UsernameClient.key());
                if(meshAssets==null)meshAssets=new com.roblocraft.luau.mc.FxAssets(Minecraft.getInstance().gameDirectory.toPath());
                RbxMesh parsed = RbxMesh.parse(builtin?meshAssets.mesh(key).join():pipeline.model(assetId));
                float[] vertices = buildMesh(parsed);
                float[] bounds = meshBounds(parsed);
                Minecraft.getInstance().execute(() -> { meshEpoch++; MESHES.put(key, vertices); MESH_BOUNDS.put(key, bounds);if(parsed.skin()!=null){if(SKIN_MESHES.size()>=128)SKIN_MESHES.remove(SKIN_MESHES.keySet().iterator().next());SKIN_MESHES.put(key,parsed);} MESH_PENDING.remove(key); });
            } catch (Exception e) {
                com.roblocraft.Roblocraft.LOGGER.warn(com.roblocraft.roblox.AssetFailures.message("mesh",key,e));
                Minecraft.getInstance().execute(() -> { meshEpoch++; MESHES.put(key, new float[0]); MESH_BOUNDS.put(key, new float[] {1, 1, 1}); MESH_PENDING.remove(key); });
            }
        });
        return null;
    }

    static float[] meshBounds(RbxMesh mesh) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (float[] v : mesh.vertices()) {
            minX = Math.min(minX, v[0]); maxX = Math.max(maxX, v[0]);
            minY = Math.min(minY, v[1]); maxY = Math.max(maxY, v[1]);
            minZ = Math.min(minZ, v[2]); maxZ = Math.max(maxZ, v[2]);
        }
        if (minX > maxX) return new float[] {1, 1, 1};
        return new float[] {Math.max(1e-6f, maxX - minX), Math.max(1e-6f, maxY - minY), Math.max(1e-6f, maxZ - minZ)};
    }

    static float[] sphere() {
        ArrayList<Float> out = new ArrayList<>();
        int latSteps = 12, lonSteps = 16;
        for (int i = 0; i < latSteps; i++) {
            double t0 = Math.PI * i / latSteps, t1 = Math.PI * (i + 1) / latSteps;
            for (int j = 0; j < lonSteps; j++) {
                double p0 = 2 * Math.PI * j / lonSteps, p1 = 2 * Math.PI * (j + 1) / lonSteps;
                float[][] quad = {sph(t0, p0), sph(t1, p0), sph(t1, p1), sph(t0, p1)};
                int[] tri = {0, 1, 2, 0, 2, 3};
                for (int k = 0; k < 6; k++) {
                    float[] v = quad[tri[k]];
                    out.add(v[0] * .5f); out.add(v[1] * .5f); out.add(v[2] * .5f);
                    out.add(0f); out.add(0f);
                    out.add(v[0]); out.add(v[1]); out.add(v[2]);
                }
            }
        }
        float[] result = new float[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        return result;
    }

    static float[] sph(double theta, double phi) {
        return new float[] {(float) (Math.sin(theta) * Math.cos(phi)), (float) Math.cos(theta), (float) (Math.sin(theta) * Math.sin(phi))};
    }

    private static float[] cylinderVertices, cylinderXVertices;

    private static float[] unitBox() {
        float[] out = SurfaceMaterials.cube(1, 1, 1, 1);
        for (int at = 0; at < out.length; at += 8) {
            float x = out[at], y = out[at + 1], z = out[at + 2], nx = out[at + 5], ny = out[at + 6], nz = out[at + 7];
            out[at + 3] = nx != 0 ? .5f + z * nx : ny != 0 ? .5f + x * ny : .5f + x * nz;
            out[at + 4] = nx != 0 ? .5f + y : ny != 0 ? .5f + z : .5f - y;
        }
        return out;
    }

    static float[] cylinderX() {
        if (cylinderXVertices != null) return cylinderXVertices;
        float[] out = cylinder().clone();
        for (int at = 0; at < out.length; at += 8) {
            float x = out[at], y = out[at + 1], nx = out[at + 5], ny = out[at + 6];
            out[at] = y; out[at + 1] = -x; out[at + 5] = ny; out[at + 6] = -nx;
        }
        return cylinderXVertices = out;
    }

    private static boolean texturedBox(BasePart part, MeshInfo info) {
        return com.roblocraft.luau.client.VisualLighting.placeMaterials() && !(part instanceof NpcClasses.MeshPart) && info.textureId != null && !info.textureId.isBlank() && !info.type.equals("FileMesh") && !info.type.equals("Material");
    }

    static float[] cylinder() {
        if (cylinderVertices != null) return cylinderVertices;
        ArrayList<Float> out = new ArrayList<>();
        int steps = 16;
        for (int j = 0; j < steps; j++) {
            double p0 = 2 * Math.PI * j / steps, p1 = 2 * Math.PI * (j + 1) / steps;
            float c0 = (float) Math.cos(p0) * .5f, s0 = (float) Math.sin(p0) * .5f, c1 = (float) Math.cos(p1) * .5f, s1 = (float) Math.sin(p1) * .5f;
            float[][] quad = {{c0, -.5f, s0}, {c1, -.5f, s1}, {c1, .5f, s1}, {c0, .5f, s0}};
            int[] tri = {0, 1, 2, 0, 2, 3};
            for (int k = 0; k < 6; k++) {
                float[] v = quad[tri[k]];
                out.add(v[0]); out.add(v[1]); out.add(v[2]);
                out.add(0f); out.add(0f);
                out.add(v[0] * 2); out.add(0f); out.add(v[2] * 2);
            }
            float[][] top = {{0, .5f, 0}, {c0, .5f, s0}, {c1, .5f, s1}};
            float[][] bottom = {{0, -.5f, 0}, {c1, -.5f, s1}, {c0, -.5f, s0}};
            for (float[] v : top) { out.add(v[0]); out.add(v[1]); out.add(v[2]); out.add(0f); out.add(0f); out.add(0f); out.add(1f); out.add(0f); }
            for (float[] v : bottom) { out.add(v[0]); out.add(v[1]); out.add(v[2]); out.add(0f); out.add(0f); out.add(0f); out.add(-1f); out.add(0f); }
        }
        float[] result = new float[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        cylinderVertices = result;
        return result;
    }

    static boolean renderLegacyCylinder(MeshInfo info, BasePart part, PoseStack poses, MultiBufferSource buffers, int light) {
        float[] vertices = cylinder();
        float alpha = part == null ? 1 : (float) (1 - part.transparency) * (1 - part.localFade);
        if (alpha <= 0.01f) return true;
        ResourceLocation texture = info.textureId == null || info.textureId.isBlank() ? null : LuauFxClient.texture(info.textureId);
        if (texture == null) texture = LuauFxClient.texture("rbxassetid://0");
        if (texture == null) texture = ResourceLocation.fromNamespaceAndPath("roblocraft", "textures/avatar/white.png");
        float r = 1, g = 1, b = 1;
        if (part != null) { r = part.color.r * info.vr; g = part.color.g * info.vg; b = part.color.b * info.vb; }
        tintKnown = part != null; tintFixed = false; tintR = info.vr; tintG = info.vg; tintB = info.vb;
        poses.pushPose();
        poses.translate(info.ox * STUD, info.oy * STUD, info.oz * STUD);
        if (part != null) poses.scale((float) (STUD * part.sx * info.sx), (float) (STUD * part.sy * info.sy), (float) (STUD * part.sz * info.sz));
        else poses.scale((float) (STUD * info.sx), (float) (STUD * info.sy), (float) (STUD * info.sz));
        VertexLighting.mesh(vertices, texture, poses, buffers, light, r, g, b, alpha);
        poses.popPose();
        return true;
    }

    public static boolean renderClothing(PhysicsPartEntity entity, PoseStack poses, MultiBufferSource buffers, int light, float sx, float sy, float sz) {
        if (ClientHost.host == null || ClientHost.env == null) return false;
        BasePart part = ClientHost.host.partFor(entity);
        if (part == null || part.parent() == null || !npcPart(part)) return false;
        if (DescriptionAvatars.render(part, poses, buffers, light)) return true;
        if (DescriptionAvatars.loading(part)) return false;
        Look look = lookFor(part);
        if (look == null || look.building) return false;
        if (look.failed) return false;
        String name = part.name();
        float alpha = (float) (1 - part.transparency) * (1 - part.localFade);
        if (alpha <= 0.01f) return true;
        int index = r6Index(name);
        MeshInfo info = meshFor(part);
        if (index == 0) {
            if (look.face == null || info == null || !"Head".equals(info.type)) return false;
            poses.pushPose();
            poses.scale((float) (STUD * part.sx * info.sx / 1.198), (float) (STUD * part.sy * info.sy / 1.202), (float) (STUD * part.sz * info.sz / 1.198));
            VertexLighting.mesh(ObjMesh.get("r6_head").vertices(), look.face, poses, buffers, light, 1, 1, 1, alpha);
            poses.popPose();
            return true;
        }
        if (index > 0) {
            if (look.atlas == null || info != null) return false;
            float[] def = R6_DEFAULTS[index];
            poses.pushPose();
            poses.scale((float) (STUD * part.sx / def[0]), (float) (STUD * part.sy / def[1]), (float) (STUD * part.sz / def[2]));
            VertexLighting.mesh(ObjMesh.get("classic_" + index).vertices(), look.atlas, poses, buffers, light, 1, 1, 1, alpha);
            poses.popPose();
            return true;
        }
        float[] vertices = look.r15.get(name);
        if (vertices == null || vertices.length == 0) return false;
        if (part instanceof NpcClasses.MeshPart mesh && mesh.textureId != null && !mesh.textureId.isBlank()) return false;
        float[] bounds = look.r15Bounds.get(name);
        poses.pushPose();
        poses.scale((float) (STUD * part.sx / bounds[0]), (float) (STUD * part.sy / bounds[1]), (float) (STUD * part.sz / bounds[2]));
        VertexLighting.mesh(vertices, look.atlas, poses, buffers, light, 1, 1, 1, alpha);
        poses.popPose();
        return true;
    }

    static int r6Index(String name) {
        for (int i = 0; i < R6_NAMES.length; i++) if (R6_NAMES[i].equals(name)) return i;
        return -1;
    }

    static Look lookFor(BasePart part) {
        Instance model = part.parent();
        if (model == null) return null;
        String shirt = templateOf(model, "Shirt", "ShirtTemplate");
        String pants = templateOf(model, "Pants", "PantsTemplate");
        String graphic = templateOf(model, "ShirtGraphic", "Graphic");
        NpcClasses.BodyColors colors = NpcClasses.bodyColors(model);
        String face = faceTexture(model);
        if (shirt == null && pants == null && graphic == null && colors == null && face == null) return null;
        if (part.name().equals("Head") && face == null && shirt == null && pants == null && colors == null) return null;
        long frame = ClientHost.frameSeq;
        if (sigFrame != frame) { sigFrame = frame; SIGS.clear(); }
        String sig = SIGS.computeIfAbsent(model, m -> signature(m, shirt, pants, graphic, face, colors));
        Look look = LOOKS.get(model);
        if (look != null && look.signature.equals(sig)) return look;
        if (look == null) { look = new Look(); LOOKS.put(model, look); }
        look.signature = sig;
        look.failed = false;
        look.building = true;
        int[] rgb = colorsOf(model, colors);
        ArrayList<R15Group> r15Input = snapshotR15(model);
        final Look building = look;
        final String fShirt = shirt, fPants = pants, fGraphic = graphic, fFace = face;
        final int[] fRgb = rgb;
        Thread.ofVirtual().start(() -> {
            try {
                if (pipeline == null) pipeline = new AvatarPipeline(new AvatarHttp(), new AvatarCache(new File(Minecraft.getInstance().gameDirectory, "roblocraft").toPath()), UsernameClient.key());
                java.awt.image.BufferedImage shirtImage = imageFor(fShirt);
                java.awt.image.BufferedImage pantsImage = imageFor(fPants);
                java.awt.image.BufferedImage graphicImage = imageFor(fGraphic);
                java.awt.image.BufferedImage faceImage = imageFor(fFace);
                java.awt.image.BufferedImage atlas = r15Input.isEmpty() ? com.roblocraft.roblox.AvatarCompositor.atlas(fRgb, null, pantsImage, shirtImage, graphicImage, null) : com.roblocraft.roblox.R15Composite.sheet(fRgb, pantsImage, shirtImage, graphicImage);
                java.awt.image.BufferedImage faceBaked = faceImage == null ? null : com.roblocraft.roblox.AvatarCompositor.face(faceImage, fRgb[0]);
                HashMap<String, float[]> r15 = new HashMap<>(), r15Bounds = new HashMap<>();
                buildR15(r15Input, r15, r15Bounds);
                Minecraft.getInstance().execute(() -> {
                    if (!building.signature.equals(sig)) return;
                    release(building.atlas);
                    release(building.face);
                    building.atlas = upload(atlas, "npc-atlas");
                    building.face = faceBaked == null ? null : upload(faceBaked, "npc-face");
                    building.r15.clear();
                    building.r15.putAll(r15);
                    building.r15Bounds.clear();
                    building.r15Bounds.putAll(r15Bounds);
                    building.building = false;
                });
            } catch (Exception e) {
                Minecraft.getInstance().execute(() -> {
                    if (!building.signature.equals(sig)) return;
                    building.building = false;
                    building.failed = true;
                });
            }
        });
        return look;
    }

    static void release(ResourceLocation location) {
        if (location != null) Minecraft.getInstance().getTextureManager().release(location);
    }

    static String signature(Instance model, String shirt, String pants, String graphic, String face, NpcClasses.BodyColors colors) {
        StringBuilder sig = new StringBuilder();
        sig.append(shirt).append('|').append(pants).append('|').append(graphic).append('|').append(face);
        for (int c : colorsOf(model, colors)) sig.append('|').append(c);
        java.util.ArrayList<Instance> all = new java.util.ArrayList<>();
        model.descendants(all);
        for (Instance i : all) if (i instanceof BasePart b && R15_GROUPS.containsKey(b.name())) {
            MeshInfo info = meshFor(b);
            sig.append('|').append(b.name()).append('=').append(info == null ? "" : info.meshId);
        }
        return sig.toString();
    }

    static String templateOf(Instance model, String className, String property) {
        for (Instance child : model.children()) if (child.isA(className) && child instanceof NpcClasses.Clothing c && c.template != null && !c.template.isBlank()) return c.template;
        return null;
    }

    static String faceTexture(Instance model) {
        Instance head = model.findFirstChild("Head", false);
        if (head == null) return null;
        for (Instance c : head.children()) {
            if (!c.className().equals("Decal") || !c.name().equalsIgnoreCase("face")) continue;
            if (c instanceof com.roblocraft.luau.env.FxInstance fx) {
                Object v = fx.value("Texture");
                if (v != null && !String.valueOf(v).isBlank()) return String.valueOf(v);
            }
        }
        return null;
    }

    static int[] colorsOf(Instance model, NpcClasses.BodyColors colors) {
        int[] out = new int[6];
        String[] order = {"Head", "Torso", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
        String[] rthro = {"Head", "UpperTorso", "RightUpperArm", "LeftUpperArm", "RightUpperLeg", "LeftUpperLeg"};
        for (int i = 0; i < 6; i++) {
            if (colors != null) {
                var brick = colors.forPart(order[i]);
                if (brick != null) { out[i] = brick.toRgbInt(); continue; }
            }
            Instance part = model.findFirstChild(order[i], false);
            if (part == null) part = model.findFirstChild(rthro[i], false);
            if (part instanceof BasePart b) out[i] = b.color.toRgbInt();
            else out[i] = 0xa3a2a5;
        }
        return out;
    }

    static java.awt.image.BufferedImage imageFor(String content) {
        if (content == null || content.isBlank()) return null;
        long id = com.roblocraft.luau.mc.FxAssets.id(content);
        if (id <= 0) return null;
        try {
            return imageFollow(id, 0);
        } catch (Exception e) {
            return null;
        }
    }

    static java.awt.image.BufferedImage imageFollow(long id, int depth) throws Exception {
        byte[] data = pipeline.model(id);
        if (data.length > 2 && (data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b) {
            try (var gz = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(data))) {
                data = gz.readAllBytes();
            }
        }
        try {
            return AvatarPipeline.image(data);
        } catch (Exception e) {
            if (depth >= 4) throw e;
            for (var node : com.roblocraft.roblox.RbxModel.all(com.roblocraft.roblox.RbxModel.parse(data))) {
                for (String key : new String[] {"Texture", "ShirtTemplate", "PantsTemplate", "Graphic", "TextureId", "TextureID"}) {
                    Object v = node.properties.get(key);
                    long next = com.roblocraft.luau.mc.FxAssets.id(v == null ? null : String.valueOf(v));
                    if (next > 0 && next != id) {
                        try { return imageFollow(next, depth + 1); } catch (Exception ignored) {}
                    }
                }
            }
            throw e;
        }
    }

    static ResourceLocation upload(java.awt.image.BufferedImage image, String kind) {
        var nativeImage = new com.mojang.blaze3d.platform.NativeImage(image.getWidth(), image.getHeight(), false);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int argb = image.getRGB(x, y);
            nativeImage.setPixelRGBA(x, y, (argb & 0xff00ff00) | (argb >> 16 & 255) | (argb & 255) << 16);
        }
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath("roblocraft", kind + "/" + (locationCounter++));
        Minecraft.getInstance().getTextureManager().register(location, new net.minecraft.client.renderer.texture.DynamicTexture(nativeImage));
        return location;
    }

    static int locationCounter;

    static final class R15Group {
        final String name;
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Long> meshIds = new ArrayList<>();
        R15Group(String name) { this.name = name; }
    }

    static ArrayList<R15Group> snapshotR15(Instance model) {
        ArrayList<R15Group> groups = new ArrayList<>();
        java.util.ArrayList<Instance> all = new java.util.ArrayList<>();
        model.descendants(all);
        HashMap<String, BasePart> byName = new HashMap<>();
        for (Instance i : all) if (i instanceof BasePart b) byName.put(b.name(), b);
        BasePart root = null;
        for (Instance i : all) if (i instanceof Humanoid h) root = h.rootPart();
        if (root == null) return groups;
        HashSet<String> done = new HashSet<>();
        for (String first : new ArrayList<>(R15_GROUPS.keySet())) {
            String[] group = R15_GROUPS.get(first);
            if (!done.add(group[0])) continue;
            R15Group g = new R15Group(group[0]);
            boolean complete = true;
            for (int i = 1; i < group.length; i++) {
                BasePart part = byName.get(group[i]);
                MeshInfo info = part == null ? null : meshFor(part);
                long meshId = info == null ? 0 : com.roblocraft.luau.mc.FxAssets.id(info.meshId);
                if (part == null || meshId <= 0) { complete = false; break; }
                g.names.add(group[i]);
                g.meshIds.add(meshId);
            }
            if (complete) groups.add(g);
        }
        return groups;
    }

    static void buildR15(ArrayList<R15Group> groups, HashMap<String, float[]> out, HashMap<String, float[]> bounds) {
        try {
            for (R15Group g : groups) for (int i = 0; i < g.names.size(); i++) {
                RbxMesh mesh = RbxMesh.parse(pipeline.model(g.meshIds.get(i)));
                out.put(g.names.get(i), buildMesh(com.roblocraft.roblox.R15Composite.onto(mesh, g.name)));
                bounds.put(g.names.get(i), meshBounds(mesh));
            }
        } catch (Exception ignored) {}
    }

    static float[] buildMesh(RbxMesh mesh) {
        int count = 0;
        for (int[] face : mesh.faces()) count += Math.max(0, face.length - 2) * 3;
        float[] out = new float[count * 8];
        int at = 0;
        for (int[] face : mesh.faces()) {
            for (int i = 1; i + 1 < face.length; i++) {
                int[] tri = {face[0], face[i], face[i + 1]};
                for (int k = 0; k < 3; k++) {
                    float[] v = mesh.vertices()[tri[k]];
                    out[at++] = v[0]; out[at++] = v[1]; out[at++] = v[2];
                    out[at++] = v[6]; out[at++] = v[7];
                    out[at++] = v[3]; out[at++] = v[4]; out[at++] = v[5];
                }
            }
        }
        return out;
    }

    public static void acceptTrack(int id, JsonObject state, JsonObject props) {
        Integer old = TRACK_ROOT.remove(id);
        if (old != null) {
            var list = NPC_TRACKS.get(old);
            if (list != null) list.remove(id);
        }
        int root = state.has("npcRoot") ? state.get("npcRoot").getAsInt() : -1;
        if (root < 0) return;
        NPC_TRACKS.computeIfAbsent(root, k -> new HashMap<>()).put(id, state);
        TRACK_ROOT.put(id, root);
    }

    public static void forgetTrack(int id) {
        Integer old = TRACK_ROOT.remove(id);
        if (old == null) return;
        var list = NPC_TRACKS.get(old);
        if (list != null) list.remove(id);
    }

    public static List<JsonObject> trackStates(int root) {
        var list = NPC_TRACKS.get(root);
        return list == null ? List.of() : new ArrayList<>(list.values());
    }

    public static void clearTracks() {
        NPC_TRACKS.clear();
        TRACK_ROOT.clear();
    }

    public static void attachedPose(PhysicsPartEntity entity, org.joml.Vector3d center, Quaternionf rotation) {
        BasePart part = entity.clientPart;
        if (part == null || part.replicatedEntity != entity.getId() || part.destroyed()) return;
        Instance holder = part.parent();
        if (holder == null || !holder.className().equals("Accessory")) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Instance child : part.children()) {
            if (!(child instanceof Joints.Link link) || link instanceof Joints.Motor6D || link.part0() == null || link.part1() == null) continue;
            BasePart base = link.part0() == part ? link.part1() : link.part1() == part ? link.part0() : null;
            RbxCFrame rest = link.restOffset();
            if (base == null || rest == null || base.replicatedEntity == 0 || !(level.getEntity(base.replicatedEntity) instanceof PhysicsPartEntity limb) || limb.isRemoved()) continue;
            com.roblocraft.client.PhysicsPartRenderer.limbPose(limb, center, rotation);
            RbxCFrame frame = base.fromBody(RbxCFrame.fromQuaternion(0, 0, 0, rotation.x, rotation.y, rotation.z, rotation.w));
            frame = link.part0() == base ? frame.mul(rest) : frame.mul(rest.inverse());
            float[] shift = part.shapeCenter();
            if (shift != null) frame = frame.mul(new RbxCFrame(shift[0], shift[1], shift[2]));
            center.add(frame.x * STUD, frame.y * STUD, frame.z * STUD);
            float[] q = frame.quaternion();
            rotation.set(q[0], q[1], q[2], q[3]);
            return;
        }
    }

    public static void poseNpcs(float partial) {
        if (ClientHost.env == null || ClientHost.host == null || ClientHost.env.npcs.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        HashSet<Integer> live = new HashSet<>();
        HashSet<Integer> seenRoots = new HashSet<>();
        for (Humanoid h : new ArrayList<>(ClientHost.env.npcs)) {
            boolean body = h.player != null && com.roblocraft.luau.env.Players.customBody(h.parent());
            if (h.player != null && !body || h.parent() == null || h.destroyed()) continue;
            boolean own = body && h.player == ClientHost.env.localPlayer;
            BasePart rootPart = h.rootPart();
            if (rootPart == null || rootPart.replicatedEntity == 0) continue;
            int rootId = rootPart.replicatedEntity;
            if (!seenRoots.add(rootId)) continue;
            if (!(mc.level.getEntity(rootId) instanceof PhysicsPartEntity rootEntity)) continue;
            var states = LuauFxClient.npcStates(rootId);
            if (own) { states = new ArrayList<>(states); states.addAll(localTracks(mc.player.getUUID())); }
            AnimationTracks animator = ANIMATORS.computeIfAbsent(rootId, k -> new AnimationTracks());
            animator.syncNpc(states);
            long now = System.nanoTime();
            Long last = ANIMATOR_CLOCK.put(rootId, now);
            float dt = last == null ? 0 : Math.min(0.1f, (now - last) / 1e9f);
            animator.advance(dt, null);
            var blended = animator.blend();
            Vec3 center = rootEntity.getPosition(partial);
            Quaternionf rotation = rootEntity.interpolatedRotation(partial);
            RbxCFrame rootFrame = own ? rootPart.cframe : frame(center.x / STUD, center.y / STUD, center.z / STUD, rotation);
            HashMap<BasePart, RbxCFrame> worlds = new HashMap<>();
            worlds.put(rootPart, rootFrame);
            java.util.ArrayList<Instance> modelAll = new java.util.ArrayList<>();
            rootPart.parent().descendants(modelAll);
            ArrayList<Joints.Link> links = new ArrayList<>();
            for (Instance mi : modelAll) if (mi instanceof Joints.Link link && link.part0() != null && link.part1() != null) links.add(link);
            boolean progressed = true;
            int guard = 0;
            while (progressed && guard++ < 16) {
                progressed = false;
                for (Joints.Link link : links) {
                    RbxCFrame world0 = worlds.get(link.part0()), world1 = worlds.get(link.part1());
                    if ((world0 == null) == (world1 == null)) continue;
                    if (link instanceof Joints.Motor6D joint) {
                        R6Rig.Pose pose = blended.get(joint.part1().name());
                        RbxCFrame transform = pose == null ? RbxCFrame.IDENTITY : frame(pose.offset().x, pose.offset().y, pose.offset().z, pose.rotation());
                        if (world0 != null) worlds.put(joint.part1(), world0.mul(joint.c0Frame()).mul(transform).mul(joint.c1Frame().inverse()));
                        else worlds.put(joint.part0(), world1.mul(joint.c1Frame()).mul(transform.inverse()).mul(joint.c0Frame().inverse()));
                    } else {
                        RbxCFrame rest = link.restOffset();
                        if (rest == null) continue;
                        if (world0 != null) worlds.put(link.part1(), world0.mul(rest));
                        else worlds.put(link.part0(), world1.mul(rest.inverse()));
                    }
                    progressed = true;
                }
            }
            for (var entry : worlds.entrySet()) {
                BasePart limb = entry.getKey();
                if (limb == rootPart && !own) continue;
                if (limb.replicatedEntity == 0) continue;
                if (!(mc.level.getEntity(limb.replicatedEntity) instanceof PhysicsPartEntity limbEntity)) continue;
                float[] shapeCenter = limb.shapeCenter();
                RbxCFrame cf = shapeCenter == null ? entry.getValue() : entry.getValue().mul(new RbxCFrame(shapeCenter[0], shapeCenter[1], shapeCenter[2]));
                ClientParts.Look look = new ClientParts.Look();
                look.mask = 1;
                look.x = cf.x * STUD;
                look.y = cf.y * STUD;
                look.z = cf.z * STUD;
                float[] q = cf.quaternion();
                look.rotation = new Quaternionf(q[0], q[1], q[2], q[3]);
                ClientParts.put(limb.replicatedEntity, look);
                if (limbEntity.position().distanceToSqr(look.x, look.y, look.z) > 1e-6) limbEntity.setPos(look.x, look.y, look.z);
                live.add(limb.replicatedEntity);
                POSED.put(limb.replicatedEntity, System.nanoTime());
            }
        }
        for (Integer id : new ArrayList<>(ANIMATORS.keySet())) if (!seenRoots.contains(id)) { ANIMATORS.remove(id); ANIMATOR_CLOCK.remove(id); }
        for (Integer id : new ArrayList<>(POSED.keySet())) {
            if (live.contains(id)) continue;
            if (System.nanoTime() - POSED.get(id) > 500_000_000L) {
                ClientParts.put(id, null);
                POSED.remove(id);
            }
        }
    }

    static RbxCFrame frame(double x, double y, double z, Quaternionf q) {
        float xx = q.x * q.x, yy = q.y * q.y, zz = q.z * q.z, xy = q.x * q.y, xz = q.x * q.z, yz = q.y * q.z, wx = q.w * q.x, wy = q.w * q.y, wz = q.w * q.z;
        return new RbxCFrame((float) x, (float) y, (float) z,
            1 - 2 * (yy + zz), 2 * (xy - wz), 2 * (xz + wy),
            2 * (xy + wz), 1 - 2 * (xx + zz), 2 * (yz - wx),
            2 * (xz - wy), 2 * (yz + wx), 1 - 2 * (xx + yy));
    }

    public static void renderNametags(GuiGraphics graphics) {
        if (ClientHost.env == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (Humanoid h : new ArrayList<>(ClientHost.env.npcs)) {
            if (h.player != null || h.parent() == null || h.destroyed()) continue;
            if (h.displayDistanceType.equals("None")) continue;
            BasePart head = rootHead(h);
            if (head == null || head.replicatedEntity == 0) continue;
            if (!(mc.level.getEntity(head.replicatedEntity) instanceof PhysicsPartEntity headEntity)) continue;
            Vec3 headPos = headEntity.getPosition(0).add(0, headEntity.size().y / 2 + 0.35, 0);
            double distanceStuds = mc.player.position().distanceTo(headPos) / STUD;
            String name = h.displayName == null || h.displayName.isBlank() ? h.parent().name() : h.displayName;
            boolean showName = h.displayDistanceType.equals("All") || distanceStuds <= h.nameDisplayDistance;
            boolean showHealth = !h.healthDisplayType.equals("AlwaysOff") && distanceStuds <= h.healthDisplayDistance
                && (h.healthDisplayType.equals("AlwaysOn") || h.health < h.maxHealth);
            if (!showName && !showHealth) continue;
            var point = com.roblocraft.client.ui.WorldProjection.project(headPos);
            if (point == null) continue;
            int x = Math.round(point.x()), y = Math.round(point.y());
            if (showName) {
                int nameWidth = UiDraw.width(name, 14, true);
                UiDraw.stroked(graphics, name, x - nameWidth / 2, y - 18, nameWidth, 16, 14, 0xFFFFFFFF, 0xB3000000, true, TextLayout.XAlign.LEFT, TextLayout.YAlign.TOP);
            }
            if (showHealth) {
                int w = 52;
                int bx = x - w / 2, by = y - 4;
                UiDraw.fill(graphics, bx - 1, by - 1, bx + w + 1, by + 5, 0xB3000000);
                double frac = h.maxHealth <= 0 ? 0 : Mth.clamp(h.health / h.maxHealth, 0, 1);
                int color = frac > 0.5 ? 0xFF3DD13D : frac > 0.25 ? 0xFFF2C230 : 0xFFE5484D;
                UiDraw.fill(graphics, bx, by, bx + (int) (w * frac), by + 4, color);
            }
        }
    }

    static BasePart rootHead(Humanoid h) {
        Instance parent = h.parent();
        if (parent == null) return null;
        Instance head = parent.findFirstChild("Head", false);
        return head instanceof BasePart b ? b : h.rootPart();
    }
}

