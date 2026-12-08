package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxColor3;

public final class NpcClasses {
    private NpcClasses() {}

    public static final class MeshPart extends BasePart {
        public String meshId = "";
        public String textureId = "";
        MeshPart(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override protected int memorySize() { return 1152; }
        private String hullData;
        private double hullVolume;
        PartHulls.Set queryHulls;
        String queryHullsOf;
        @Override public double robloxMass() {
            String data = Visuals.text(this, "PhysicalConfigData");
            if (!data.equals(hullData)) { hullData = data; hullVolume = com.roblocraft.luau.mc.CsgCollision.volume(this); }
            if (hullVolume <= 0 || !(Visuals.get(this, "InitialSize") instanceof com.roblocraft.luau.vm.LuaVector v) || v.x <= 0 || v.y <= 0 || v.z <= 0) return super.robloxMass();
            return hullVolume * (sx / v.x) * (sy / v.y) * (sz / v.z) * (customPhys != null ? customPhys : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(material)).density;
        }
        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            MeshPart m = (MeshPart) copy;
            m.meshId = meshId;
            m.textureId = textureId;
        }
    }

    public static final class Clothing extends Instance {
        public String template = "";
        Clothing(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override protected int memorySize() { return 512; }
        @Override protected void copyPropertiesTo(Instance copy) { ((Clothing) copy).template = template; }
    }

    public static final class BodyColors extends Instance {
        public RbxColor3 head = RbxBrickColor.byName("Cool yellow").color;
        public RbxColor3 torso = RbxBrickColor.byName("Dark green").color;
        public RbxColor3 leftArm = RbxBrickColor.byName("Cool yellow").color;
        public RbxColor3 rightArm = RbxBrickColor.byName("Cool yellow").color;
        public RbxColor3 leftLeg = RbxBrickColor.byName("Bright blue").color;
        public RbxColor3 rightLeg = RbxBrickColor.byName("Bright blue").color;
        BodyColors(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override protected int memorySize() { return 640; }
        @Override protected void copyPropertiesTo(Instance copy) {
            BodyColors b = (BodyColors) copy;
            b.head = head; b.torso = torso; b.leftArm = leftArm; b.rightArm = rightArm; b.leftLeg = leftLeg; b.rightLeg = rightLeg;
        }
        public RbxColor3 forPart(String name) {
            return switch (name) {
                case "Head" -> head;
                case "Torso", "UpperTorso", "LowerTorso" -> torso;
                case "Left Arm", "LeftUpperArm", "LeftLowerArm", "LeftHand" -> leftArm;
                case "Right Arm", "RightUpperArm", "RightLowerArm", "RightHand" -> rightArm;
                case "Left Leg", "LeftUpperLeg", "LeftLowerLeg", "LeftFoot" -> leftLeg;
                case "Right Leg", "RightUpperLeg", "RightLowerLeg", "RightFoot" -> rightLeg;
                default -> null;
            };
        }
    }

    static void register(RbxEnv env, ClassDesc inst) {
        ClassDesc base = env.cls("BasePart");
        ClassDesc meshPart = env.register(new ClassDesc("MeshPart", base, true, false, e -> {
            MeshPart part = new MeshPart(e, e.cls("MeshPart"));
            java.util.Arrays.fill(part.surface, (byte) 0);
            return part;
        }));
        meshPart.property("MeshId", "string", (e, s) -> ((MeshPart) s).meshId, (e, s, v) -> { ((MeshPart) s).meshId = (String) v; s.changed("MeshId"); }, Conv.STRING)
            .property("TextureId", "string", (e, s) -> ((MeshPart) s).textureId, (e, s, v) -> { ((MeshPart) s).textureId = (String) v; s.changed("TextureId"); s.changed("TextureID"); }, Conv.STRING)
            .property("MeshSize", "Vector3", (e, s) -> {
                Object v = s.gen.get("MeshSize");
                return v == null ? new com.roblocraft.luau.vm.LuaVector(0f, 0f, 0f) : v;
            }, (e, s, v) -> {
                s.gen.put("MeshSize", v);
                s.changed("MeshSize");
            }, Conv.VECTOR3)
            .property("CollisionFidelity", "CollisionFidelity", (e, s) -> {
                Object v = s.gen.get("CollisionFidelity");
                if (v == null) return com.roblocraft.luau.env.types.RbxEnumItem.get("CollisionFidelity", "Box").toLua();
                return v instanceof com.roblocraft.luau.env.types.RbxEnumItem item ? item.toLua() : v;
            }, (e, s, v) -> {
                s.gen.put("CollisionFidelity", v);
                e.host.partChanged((MeshPart) s, "CollisionFidelity");
                s.changed("CollisionFidelity");
            }, PartClasses.enumConv("CollisionFidelity"))
            .property("CollisionPrecision", "int", (e, s) -> {
                Object v = s.gen.get("CollisionPrecision");
                return v == null ? 0.0 : ApiCompat.single(v);
            }, (e, s, v) -> {
                s.gen.put("CollisionPrecision", v);
                s.changed("CollisionPrecision");
            }, Conv.INT)
            .property("FluidFidelity", "FluidFidelity", (e, s) -> {
                Object v = s.gen.get("FluidFidelity");
                return v == null ? com.roblocraft.luau.env.types.RbxEnumItem.get("FluidFidelity", "Automatic").toLua() : v;
            }, (e, s, v) -> {
                s.gen.put("FluidFidelity", v);
                s.changed("FluidFidelity");
            }, PartClasses.enumConv("FluidFidelity"));
        meshPart.alias("TextureID", "TextureId");
        meshPart.alias("MeshID", "MeshId");
        ClassDesc clothing = env.register(new ClassDesc("Clothing", inst, false, false, null));
        clothing.property("Color3", "Color3", (e, s) -> {
            Object v = s.gen.get("Color3");
            return v == null ? new RbxColor3(1f, 1f, 1f).toLua() : v;
        }, (e, s, v) -> {
            s.gen.put("Color3", v);
            s.changed("Color3");
        }, PartClasses.COLOR3);
        ClassDesc accoutrement = env.register(new ClassDesc("Accoutrement", inst, true, false, e -> new Model(e, e.cls("Accoutrement"))));
        accoutrement.property("AttachmentPoint", "CFrame", (e, s) -> {
            Object v = s.gen.get("AttachmentPoint");
            return v == null ? com.roblocraft.luau.env.types.RbxCFrame.IDENTITY.toLua() : v;
        }, (e, s, v) -> {
            s.gen.put("AttachmentPoint", v);
            s.changed("AttachmentPoint");
        }, PartClasses.CFRAME);
        ClassDesc accessory = env.register(new ClassDesc("Accessory", accoutrement, true, false, e -> new Model(e, e.cls("Accessory"))));
        accessory.property("AccessoryType", "AccessoryType", (e, s) -> com.roblocraft.luau.env.types.RbxEnumItem.get("AccessoryType", "Unknown").toLua(), (e, s, v) -> s.changed("AccessoryType"), PartClasses.enumConv("AccessoryType"));
        env.register(new ClassDesc("Hat", accoutrement, true, false, e -> new Model(e, e.cls("Hat"))));
        ClassDesc shirt = env.register(new ClassDesc("Shirt", clothing, true, false, e -> new Clothing(e, e.cls("Shirt"))));
        shirt.property("ShirtTemplate", "string", (e, s) -> ((Clothing) s).template, (e, s, v) -> { ((Clothing) s).template = (String) v; s.changed("ShirtTemplate"); }, Conv.STRING);
        ClassDesc pants = env.register(new ClassDesc("Pants", clothing, true, false, e -> new Clothing(e, e.cls("Pants"))));
        pants.property("PantsTemplate", "string", (e, s) -> ((Clothing) s).template, (e, s, v) -> { ((Clothing) s).template = (String) v; s.changed("PantsTemplate"); }, Conv.STRING);
        ClassDesc graphic = env.register(new ClassDesc("ShirtGraphic", clothing, true, false, e -> new Clothing(e, e.cls("ShirtGraphic"))));
        graphic.property("Graphic", "string", (e, s) -> ((Clothing) s).template, (e, s, v) -> { ((Clothing) s).template = (String) v; s.changed("Graphic"); }, Conv.STRING);
        ClassDesc colors = env.register(new ClassDesc("BodyColors", inst, true, false, e -> new BodyColors(e, e.cls("BodyColors"))));
        colors.property("HeadColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(((BodyColors) s).head).toLua(), (e, s, v) -> { ((BodyColors) s).head = ((RbxBrickColor) v).color; s.changed("HeadColor"); s.changed("HeadColor3"); }, PartClasses.BRICKCOLOR)
            .property("HeadColor3", "Color3", (e, s) -> ((BodyColors) s).head.toLua(), (e, s, v) -> { ((BodyColors) s).head = (RbxColor3) v; s.changed("HeadColor"); s.changed("HeadColor3"); }, PartClasses.COLOR3)
            .property("TorsoColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(((BodyColors) s).torso).toLua(), (e, s, v) -> { ((BodyColors) s).torso = ((RbxBrickColor) v).color; s.changed("TorsoColor"); s.changed("TorsoColor3"); }, PartClasses.BRICKCOLOR)
            .property("TorsoColor3", "Color3", (e, s) -> ((BodyColors) s).torso.toLua(), (e, s, v) -> { ((BodyColors) s).torso = (RbxColor3) v; s.changed("TorsoColor"); s.changed("TorsoColor3"); }, PartClasses.COLOR3)
            .property("LeftArmColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(((BodyColors) s).leftArm).toLua(), (e, s, v) -> { ((BodyColors) s).leftArm = ((RbxBrickColor) v).color; s.changed("LeftArmColor"); s.changed("LeftArmColor3"); }, PartClasses.BRICKCOLOR)
            .property("LeftArmColor3", "Color3", (e, s) -> ((BodyColors) s).leftArm.toLua(), (e, s, v) -> { ((BodyColors) s).leftArm = (RbxColor3) v; s.changed("LeftArmColor"); s.changed("LeftArmColor3"); }, PartClasses.COLOR3)
            .property("RightArmColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(((BodyColors) s).rightArm).toLua(), (e, s, v) -> { ((BodyColors) s).rightArm = ((RbxBrickColor) v).color; s.changed("RightArmColor"); s.changed("RightArmColor3"); }, PartClasses.BRICKCOLOR)
            .property("RightArmColor3", "Color3", (e, s) -> ((BodyColors) s).rightArm.toLua(), (e, s, v) -> { ((BodyColors) s).rightArm = (RbxColor3) v; s.changed("RightArmColor"); s.changed("RightArmColor3"); }, PartClasses.COLOR3)
            .property("LeftLegColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(((BodyColors) s).leftLeg).toLua(), (e, s, v) -> { ((BodyColors) s).leftLeg = ((RbxBrickColor) v).color; s.changed("LeftLegColor"); s.changed("LeftLegColor3"); }, PartClasses.BRICKCOLOR)
            .property("LeftLegColor3", "Color3", (e, s) -> ((BodyColors) s).leftLeg.toLua(), (e, s, v) -> { ((BodyColors) s).leftLeg = (RbxColor3) v; s.changed("LeftLegColor"); s.changed("LeftLegColor3"); }, PartClasses.COLOR3)
            .property("RightLegColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(((BodyColors) s).rightLeg).toLua(), (e, s, v) -> { ((BodyColors) s).rightLeg = ((RbxBrickColor) v).color; s.changed("RightLegColor"); s.changed("RightLegColor3"); }, PartClasses.BRICKCOLOR)
            .property("RightLegColor3", "Color3", (e, s) -> ((BodyColors) s).rightLeg.toLua(), (e, s, v) -> { ((BodyColors) s).rightLeg = (RbxColor3) v; s.changed("RightLegColor"); s.changed("RightLegColor3"); }, PartClasses.COLOR3);
        ClassDesc characterMesh = env.register(new ClassDesc("CharacterMesh", inst, true, false, e -> new FxInstance(e, e.cls("CharacterMesh"))));
        for (String n : new String[] {"MeshId", "BaseTextureId", "OverlayTextureId"})
            characterMesh.property(n, "int64", (e, s) -> {
                Object v = ((FxInstance) s).value(n);
                return v == null ? 0.0 : ApiCompat.single(v);
            }, (e, s, v) -> ((FxInstance) s).set(n, v), Conv.INT64);
        characterMesh.property("TextureId", "string", (e, s) -> { Object v = ((FxInstance) s).value("TextureId"); return v == null ? "" : v; }, (e, s, v) -> ((FxInstance) s).set("TextureId", v), Conv.STRING);
    }

    public static final String WRAP_STATE = "_WrapState";

    static void registerWrap(RbxEnv env) {
        for (String name : new String[] {"WrapTarget", "WrapLayer"}) {
            ClassDesc c = env.cls(name);
            if (c != null) c.members.put(WRAP_STATE, new ClassDesc.Property(WRAP_STATE, "string", (e, s) -> wrapState(e, s), (e, s, v) -> s.gen.put(WRAP_STATE, v), Conv.STRING, false, true));
        }
    }

    public static String wrapState(RbxEnv env, Instance wrap) {
        if (wrap.gen.get(WRAP_STATE) instanceof String sent) return sent;
        StringBuilder b = new StringBuilder();
        for (String name : new String[] {"CageMeshId", "ReferenceMeshId", "HSRAssetId"}) b.append(wrap.gen.get(name) instanceof String text ? text : "").append('|');
        for (String name : new String[] {"CageOrigin", "ReferenceOrigin", "ImportOrigin"}) {
            var f = genFrame(env, wrap, name);
            if (f != null) b.append(f.x).append(',').append(f.y).append(',').append(f.z).append(',').append(f.r00).append(',').append(f.r01).append(',').append(f.r02).append(',').append(f.r10).append(',').append(f.r11).append(',').append(f.r12).append(',').append(f.r20).append(',').append(f.r21).append(',').append(f.r22);
            b.append('|');
        }
        return b.toString();
    }

    public static void ensureAccessories(RbxEnv env, Instance model) {
        if (model == null) return;
        for (Instance child : model.children()) {
            if (!child.className().equals("Accessory") && !child.className().equals("Hat")) continue;
            Instance handle = child.findFirstChild("Handle", false);
            if (!(handle instanceof BasePart hp)) continue;
            if (fitLayered(env, model, child, hp)) continue;
            boolean welded = false;
            java.util.ArrayList<Instance> inner = new java.util.ArrayList<>();
            child.descendants(inner);
            for (Instance i : inner) if (i instanceof Joints.Joint j && (j.part1 == hp || j.part0 == hp)) welded = true;
            if (welded) continue;
            BasePart rigPart = attachmentPart(model, hp);
            if (rigPart == null) rigPart = NpcRig.part(model, "Head");
            if (rigPart == null) continue;
            Instance att = attachmentOf(hp);
            com.roblocraft.luau.env.types.RbxCFrame c1 = att != null ? attachmentFrame(env, att) : com.roblocraft.luau.env.types.RbxCFrame.IDENTITY;
            Instance rigAtt = att != null ? attachmentNamed(rigPart, att.name()) : null;
            com.roblocraft.luau.env.types.RbxCFrame c0 = rigAtt != null ? attachmentFrame(env, rigAtt)
                : new com.roblocraft.luau.env.types.RbxCFrame(0, rigPart.sy / 2, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1);
            Joints.Joint weld = (Joints.Joint) env.create("Weld");
            weld.setName("AccessoryWeld");
            weld.part0 = rigPart;
            weld.part1 = hp;
            weld.c0 = c0;
            weld.c1 = c1;
            weld.setParent(child);
            if (!env.client) {
                hp.set("CanCollide", () -> hp.canCollide = false);
                if (hp.findFirstChild("OriginalSize", false) == null) {
                    Instance original = env.create("Vector3Value");
                    original.setName("OriginalSize");
                    if (original.cls.member("Value") instanceof ClassDesc.Property value) MetaFile.assign(env, original, value, new com.roblocraft.luau.vm.LuaVector(hp.sx, hp.sy, hp.sz));
                    original.setParent(hp);
                }
            }
        }
    }

    private static boolean fitLayered(RbxEnv env, Instance model, Instance accessory, BasePart hp) {
        Instance wrap = childOfClass(hp, "WrapLayer");
        if (wrap == null) return false;
        Instance att = attachmentOf(hp);
        BasePart rigPart = att == null ? null : attachmentPart(model, hp);
        Instance rigAtt = rigPart == null ? null : attachmentNamed(rigPart, att.name());
        Instance target = rigPart == null ? null : childOfClass(rigPart, "WrapTarget");
        if (!(att instanceof FxInstance handleAtt) || rigAtt == null || target == null) return false;
        var targetCage = genFrame(env, target, "CageOrigin");
        var targetImport = genFrame(env, target, "ImportOrigin");
        var layerImport = genFrame(env, wrap, "ImportOrigin");
        var layerCage = genFrame(env, wrap, "CageOrigin");
        if (targetCage == null || targetImport == null || layerImport == null || layerCage == null) return false;
        var rest = targetCage.mul(targetImport).mul(layerImport.inverse()).mul(layerCage.inverse());
        var bodyFrame = attachmentFrame(env, rigAtt);
        var handleFrame = rest.inverse().mul(bodyFrame);
        if (!BasePart.finite(handleFrame)) return false;
        Joints.Joint keep = null;
        java.util.ArrayList<Instance> inner = new java.util.ArrayList<>();
        accessory.descendants(inner);
        for (Instance i : inner) {
            if (!(i instanceof Joints.Joint j) || j.part0 != hp && j.part1 != hp) continue;
            if (keep == null && j.part0 == rigPart && j.part1 == hp && j.name().equals("AccessoryWeld") && j.c0.equals(bodyFrame) && j.c1.equals(handleFrame)) keep = j;
            else i.destroy();
        }
        if (!handleAtt.frame.equals(handleFrame)) FxClasses.frame(handleAtt, handleFrame);
        if (keep != null) return true;
        hp.setCFrameInternal(rigPart.cframe.mul(bodyFrame).mul(handleFrame.inverse()), true);
        Joints.Joint weld = (Joints.Joint) env.create("Weld");
        weld.setName("AccessoryWeld");
        weld.part0 = rigPart;
        weld.part1 = hp;
        weld.c0 = bodyFrame;
        weld.c1 = handleFrame;
        weld.setParent(hp);
        if (!env.client) hp.set("CanCollide", () -> hp.canCollide = false);
        return true;
    }

    private static Instance childOfClass(Instance parent, String className) {
        for (Instance c : parent.children()) if (c.className().equals(className)) return c;
        return null;
    }

    public static com.roblocraft.luau.env.types.RbxCFrame genFrame(RbxEnv env, Instance instance, String name) {
        Object v = instance.cls.member(name) instanceof ClassDesc.Property p && p.getter != null ? p.getter.get(env, instance) : null;
        return v instanceof com.roblocraft.luau.env.types.RbxCFrame c ? c : v == null ? null : com.roblocraft.luau.env.types.RbxCFrame.from(v);
    }

    private static Instance attachmentOf(BasePart part) {
        for (Instance c : part.children()) if (c.className().equals("Attachment")) return c;
        return null;
    }

    private static Instance attachmentNamed(BasePart part, String name) {
        for (Instance c : part.children()) if (c.className().equals("Attachment") && c.name().equals(name)) return c;
        return null;
    }

    private static BasePart attachmentPart(Instance model, BasePart handle) {
        Instance att = attachmentOf(handle);
        if (att == null) return null;
        java.util.ArrayList<Instance> all = new java.util.ArrayList<>();
        model.descendants(all);
        for (Instance i : all) if (i instanceof BasePart b && !(b.parent() != null && b.parent().isA("Accoutrement")) && attachmentNamed(b, att.name()) != null) return b;
        return null;
    }

    private static com.roblocraft.luau.env.types.RbxCFrame attachmentFrame(RbxEnv env, Instance attachment) {
        return attachment instanceof FxInstance fx ? fx.frame : com.roblocraft.luau.env.types.RbxCFrame.IDENTITY;
    }

    public static BodyColors bodyColors(Instance model) {
        if (model == null) return null;
        for (Instance c : model.children()) if (c instanceof BodyColors b) return b;
        return null;
    }

    public static void applyBodyColors(Instance model) {
        BodyColors colors = bodyColors(model);
        if (colors == null || !(model instanceof Model)) return;
        java.util.ArrayList<Instance> all = new java.util.ArrayList<>();
        model.descendants(all);
        for (Instance i : all) {
            if (!(i instanceof BasePart p)) continue;
            RbxColor3 c = colors.forPart(p.name());
            if (c == null) continue;
            if (p.color.r != c.r || p.color.g != c.g || p.color.b != c.b) {
                p.color = c;
                p.env.host.partChanged(p, "Color");
                p.changed("Color");
                p.changed("BrickColor");
            }
        }
    }
}
