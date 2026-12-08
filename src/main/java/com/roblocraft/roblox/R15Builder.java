package com.roblocraft.roblox;

import com.google.gson.*;
import com.roblocraft.client.avatar.AnimationSets;
import com.roblocraft.client.avatar.R15Rig;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import org.joml.Matrix4f;

/** Builds the R15 flavor of an avatar: body parts, colors, scales, classic clothing, face, accessories, animation package and emotes. */
final class R15Builder {
    private static final int[][] BODY_PARTS={
        {27,R15Rig.UPPER_TORSO,R15Rig.LOWER_TORSO},{28,R15Rig.RIGHT_UPPER_ARM,R15Rig.RIGHT_LOWER_ARM,R15Rig.RIGHT_HAND},{29,R15Rig.LEFT_UPPER_ARM,R15Rig.LEFT_LOWER_ARM,R15Rig.LEFT_HAND},
        {30,R15Rig.LEFT_UPPER_LEG,R15Rig.LEFT_LOWER_LEG,R15Rig.LEFT_FOOT},{31,R15Rig.RIGHT_UPPER_LEG,R15Rig.RIGHT_LOWER_LEG,R15Rig.RIGHT_FOOT}};
    private static final long DEFAULT_HEAD_MESH=123480233606534L,DEFAULT_HEAD_TEXTURE=111092388570647L;
    private static final long[] DEFAULT_CAGE_IDS=new long[15];
    private static final float[][] DEFAULT_CAGE_SIZE=new float[15][],DEFAULT_CAGE_POS=new float[15][],DEFAULT_CAGE_IMPORT=new float[15][];
    static {
        DEFAULT_CAGE_IDS[R15Rig.HEAD]=76523574292282L;DEFAULT_CAGE_SIZE[R15Rig.HEAD]=new float[]{1.196195f,1.202944f,1.197909f};DEFAULT_CAGE_POS[R15Rig.HEAD]=new float[]{-0.000004f,0.035324f,0.012235f};DEFAULT_CAGE_IMPORT[R15Rig.HEAD]=new float[]{0,-2.572373f,-0.01223f};
        DEFAULT_CAGE_IMPORT[R15Rig.UPPER_TORSO]=new float[]{0,-1.173606f,0.007993f};DEFAULT_CAGE_IMPORT[R15Rig.LOWER_TORSO]=new float[]{0,-0.179309f,0.006253f};
        DEFAULT_CAGE_IMPORT[R15Rig.RIGHT_UPPER_ARM]=new float[]{-1.504211f,-1.498669f,0.006253f};DEFAULT_CAGE_IMPORT[R15Rig.LEFT_UPPER_ARM]=new float[]{1.504203f,-1.498669f,0.006253f};
        DEFAULT_CAGE_IMPORT[R15Rig.RIGHT_LOWER_ARM]=new float[]{-1.504213f,-0.513621f,0.006253f};DEFAULT_CAGE_IMPORT[R15Rig.LEFT_LOWER_ARM]=new float[]{1.504213f,-0.513621f,0.006253f};
        DEFAULT_CAGE_IMPORT[R15Rig.RIGHT_HAND]=new float[]{-1.50421f,-0.13281f,0.006253f};DEFAULT_CAGE_IMPORT[R15Rig.LEFT_HAND]=new float[]{1.50421f,-0.13281f,0.006253f};
        DEFAULT_CAGE_IMPORT[R15Rig.RIGHT_UPPER_LEG]=new float[]{-0.500648f,0.377009f,0.006253f};DEFAULT_CAGE_IMPORT[R15Rig.LEFT_UPPER_LEG]=new float[]{0.500648f,0.377009f,0.006253f};
        DEFAULT_CAGE_IMPORT[R15Rig.RIGHT_LOWER_LEG]=new float[]{-0.5013f,1.289986f,0.006253f};DEFAULT_CAGE_IMPORT[R15Rig.LEFT_LOWER_LEG]=new float[]{0.5013f,1.289986f,0.006253f};
        DEFAULT_CAGE_IMPORT[R15Rig.RIGHT_FOOT]=new float[]{-0.501303f,1.884177f,0.006253f};DEFAULT_CAGE_IMPORT[R15Rig.LEFT_FOOT]=new float[]{0.501303f,1.884176f,0.006253f};
        DEFAULT_CAGE_IDS[R15Rig.UPPER_TORSO]=7430071117L;DEFAULT_CAGE_SIZE[R15Rig.UPPER_TORSO]=new float[]{2,1.6f,1};DEFAULT_CAGE_POS[R15Rig.UPPER_TORSO]=new float[]{0,-0.022911f,-0.008243f};
        DEFAULT_CAGE_IDS[R15Rig.LOWER_TORSO]=7430071134L;DEFAULT_CAGE_SIZE[R15Rig.LOWER_TORSO]=new float[]{2,0.400101f,1};DEFAULT_CAGE_POS[R15Rig.LOWER_TORSO]=new float[]{0,-0.017158f,-0.006503f};
        DEFAULT_CAGE_IDS[R15Rig.RIGHT_UPPER_ARM]=7430071148L;DEFAULT_CAGE_SIZE[R15Rig.RIGHT_UPPER_ARM]=new float[]{1,1.168699f,1};DEFAULT_CAGE_POS[R15Rig.RIGHT_UPPER_ARM]=new float[]{0.004211f,0.133502f,-0.006003f};
        DEFAULT_CAGE_IDS[R15Rig.LEFT_UPPER_ARM]=7430071112L;DEFAULT_CAGE_SIZE[R15Rig.LEFT_UPPER_ARM]=new float[]{1,1.168699f,1};DEFAULT_CAGE_POS[R15Rig.LEFT_UPPER_ARM]=new float[]{-0.004203f,0.133502f,-0.006004f};
        DEFAULT_CAGE_IDS[R15Rig.RIGHT_LOWER_ARM]=7430071157L;DEFAULT_CAGE_SIZE[R15Rig.RIGHT_LOWER_ARM]=new float[]{1,1.051899f,1};DEFAULT_CAGE_POS[R15Rig.RIGHT_LOWER_ARM]=new float[]{0.004213f,-0.258846f,-0.006003f};
        DEFAULT_CAGE_IDS[R15Rig.LEFT_LOWER_ARM]=7430071121L;DEFAULT_CAGE_SIZE[R15Rig.LEFT_LOWER_ARM]=new float[]{1,1.051899f,1};DEFAULT_CAGE_POS[R15Rig.LEFT_LOWER_ARM]=new float[]{-0.004213f,-0.258846f,-0.006003f};
        DEFAULT_CAGE_IDS[R15Rig.RIGHT_HAND]=7430071147L;DEFAULT_CAGE_SIZE[R15Rig.RIGHT_HAND]=new float[]{1,0.3001f,1};DEFAULT_CAGE_POS[R15Rig.RIGHT_HAND]=new float[]{0.00421f,-0.013656f,-0.006003f};
        DEFAULT_CAGE_IDS[R15Rig.LEFT_HAND]=7430071100L;DEFAULT_CAGE_SIZE[R15Rig.LEFT_HAND]=new float[]{1,0.3001f,1};DEFAULT_CAGE_POS[R15Rig.LEFT_HAND]=new float[]{-0.00421f,-0.013656f,-0.006003f};
        DEFAULT_CAGE_IDS[R15Rig.RIGHT_UPPER_LEG]=7430071161L;DEFAULT_CAGE_SIZE[R15Rig.RIGHT_UPPER_LEG]=new float[]{1,1.2166f,0.999899f};DEFAULT_CAGE_POS[R15Rig.RIGHT_UPPER_LEG]=new float[]{0.000648f,0.047274f,-0.006453f};
        DEFAULT_CAGE_IDS[R15Rig.LEFT_UPPER_LEG]=7430071131L;DEFAULT_CAGE_SIZE[R15Rig.LEFT_UPPER_LEG]=new float[]{1,1.2166f,0.999899f};DEFAULT_CAGE_POS[R15Rig.LEFT_UPPER_LEG]=new float[]{-0.000648f,0.047274f,-0.006453f};
        DEFAULT_CAGE_IDS[R15Rig.RIGHT_LOWER_LEG]=7430071172L;DEFAULT_CAGE_SIZE[R15Rig.RIGHT_LOWER_LEG]=new float[]{1,1.1931f,1};DEFAULT_CAGE_POS[R15Rig.RIGHT_LOWER_LEG]=new float[]{0.0013f,-0.085553f,-0.006503f};
        DEFAULT_CAGE_IDS[R15Rig.LEFT_LOWER_LEG]=7430071153L;DEFAULT_CAGE_SIZE[R15Rig.LEFT_LOWER_LEG]=new float[]{1,1.1931f,1};DEFAULT_CAGE_POS[R15Rig.LEFT_LOWER_LEG]=new float[]{-0.0013f,-0.085553f,-0.006503f};
        DEFAULT_CAGE_IDS[R15Rig.RIGHT_FOOT]=7430071175L;DEFAULT_CAGE_SIZE[R15Rig.RIGHT_FOOT]=new float[]{1,0.299999f,1};DEFAULT_CAGE_POS[R15Rig.RIGHT_FOOT]=new float[]{0.001303f,-0.030694f,-0.006503f};
        DEFAULT_CAGE_IDS[R15Rig.LEFT_FOOT]=7430071146L;DEFAULT_CAGE_SIZE[R15Rig.LEFT_FOOT]=new float[]{1,0.299999f,1};DEFAULT_CAGE_POS[R15Rig.LEFT_FOOT]=new float[]{-0.001303f,-0.030693f,-0.006503f};
    }
    private static float[] at(float[] t){return new float[]{t[0],t[1],t[2],1,0,0,0,1,0,0,0,1};}
    /** Hats, hair, face, neck, shoulder, front, back, waist, eyebrow, eyelash and shoe accessories. */
    private static final Set<Integer> ACCESSORY_TYPES=Set.of(8,41,42,43,44,45,46,47,70,71,76,77);
    private static final Set<Integer> PACKAGE_TYPES=Set.of(48,50,51,52,53,54,55);
    /** MoodAnimation: the animation a dynamic head plays as its idle face. */
    private static final int MOOD_TYPE=78;
    /** Layered clothing that wraps several body parts (t-shirt, shirt, pants, jacket, sweater, shorts, skirt): deformed from its cage onto the body cage, see LayeredClothing. */
    private static final Set<Integer> LAYERED_TYPES=Set.of(64,65,66,67,68,69,72);
    private static final String[] COLOR_NAMES={"headColorId","torsoColorId","rightArmColorId","leftArmColorId","rightLegColorId","leftLegColorId"};
    /** Which body color each R15 part takes: head, torso, right arm, left arm, right leg, left leg. */
    private static final int[] COLOR_OF={0,1,2,3,4,5,1,2,2,3,3,4,4,5,5};
    private static final Map<Integer,RbxMesh> DEFAULT_MESHES=new HashMap<>();

    private static final class Part {
        RbxMesh mesh;float[] size,initial;BufferedImage texture;Map<String,float[]> attachments;
        long cage;Object hsr;float[] cageOrigin,importOrigin;String scaleType;BuiltAvatar.Surface surface=BuiltAvatar.Surface.NONE;boolean composed;
    }
    private static final class Head {
        RbxMesh mesh;String scaleType;double[] scale=AvatarPipeline.ONE,offset=AvatarPipeline.ZERO;BufferedImage texture;Map<String,float[]> attachments=new LinkedHashMap<>();FacsRig face;BuiltAvatar.Surface surface=BuiltAvatar.Surface.NONE;long cage;Object hsr;float[] cageOrigin,importOrigin;boolean part,composed;
    }

    private static synchronized RbxMesh defaultMesh(int part) throws IOException {
        var mesh=DEFAULT_MESHES.get(part);if(mesh!=null)return mesh;
        try(var in=R15Builder.class.getResourceAsStream("/assets/roblocraft/avatar/r15/"+R15Rig.NAMES[part]+".mesh")){mesh=RbxMesh.parse(Objects.requireNonNull(in,R15Rig.NAMES[part]).readAllBytes());DEFAULT_MESHES.put(part,mesh);return mesh;}
    }
    /** The classic R15 look used before an avatar loads: default meshes, classic yellow/blue/green colors, default face. */
    static BuiltAvatar classic() throws IOException {
        var scales=new JsonObject();var avatar=new JsonObject();avatar.add("assets",new JsonArray());var body=new JsonObject();
        int[] colors={24,23,24,24,119,119};for(int i=0;i<6;i++)body.addProperty(COLOR_NAMES[i],colors[i]);avatar.add("bodyColors",body);avatar.add("scales",scales);
        return build(null,0,avatar);
    }

    static BuiltAvatar build(AvatarPipeline pipeline,long id,JsonObject avatar) throws IOException {
        int successes=0,failures=0;boolean unsupported=false;List<String> skipped=new ArrayList<>();
        int[] colors=AvatarPipeline.bodyColors(avatar);
        var scales=avatar.has("scales")?avatar.getAsJsonObject("scales"):new JsonObject();
        float width=scale(scales,"width"),height=scale(scales,"height"),depth=scale(scales,"depth"),headScale=scale(scales,"head");
        Part[] parts=new Part[R15Rig.PARTS];Head head=null;
        BufferedImage shirt=null,pants=null,graphic=null,face=AvatarPipeline.resourceImage("/assets/roblocraft/textures/avatar/face_default.png");
        record Accessory(int part,RbxMesh mesh,BufferedImage texture,int tint,String attachment,double[] handle,JsonObject meta,double[] offset,double[] meshScale,String handleType,BuiltAvatar.Surface surface,List<AccessoryLook.RawEffect> effects) {}
        long mood=0;List<MakeupTransfer.Layer> makeupLayers=new ArrayList<>();List<Accessory> accessories=new ArrayList<>();Map<String,List<AnimationSets.Entry>> animations=new LinkedHashMap<>();List<LayeredClothing.Item> layered=new ArrayList<>();
        JsonArray assets=avatar.has("assets")?avatar.getAsJsonArray("assets"):new JsonArray();if(assets.size()>128)throw new IOException("Too many avatar assets");
        for(var value:assets){
            var asset=value.getAsJsonObject();int type=asset.getAsJsonObject("assetType").get("id").getAsInt();
            boolean body27=type>=27&&type<=31;
            boolean makeup=asset.getAsJsonObject("assetType").has("name")&&asset.getAsJsonObject("assetType").get("name").getAsString().endsWith("Makeup");
            if(!(makeup||body27||type==17||type==79||type==18||type==11||type==12||type==2||type==MOOD_TYPE||ACCESSORY_TYPES.contains(type)||PACKAGE_TYPES.contains(type)||LAYERED_TYPES.contains(type)))continue;
            String name=asset.has("name")?asset.get("name").getAsString():"asset "+asset.get("id").getAsLong();
            try{
                long assetId=asset.get("id").getAsLong(),assetVersion=asset.has("currentVersionId")?asset.get("currentVersionId").getAsLong():0;
                byte[] data=type==79?pipeline.assetFormat(assetId,assetVersion,"avatar_meshpart_head"):null;
                if(data==null)data=pipeline.asset(assetId,assetVersion);
                var nodes=RbxModel.all(RbxModel.parse(data));boolean used=false;
                if(body27){
                    boolean found=false;
                    for(var group:BODY_PARTS)if(group[0]==type){
                        var folder=nodes.stream().filter(n->n.className.equals("Folder")&&n.parent==null).filter(n->List.of("R15Fixed","R15ArtistIntent","R15").contains(n.name()))
                            .min(Comparator.comparingInt(n->List.of("R15Fixed","R15ArtistIntent","R15").indexOf(n.name()))).orElse(null);
                        if(folder==null)break;
                        for(int i=1;i<group.length;i++){
                            int index=group[i];var node=folder.children.stream().filter(n->n.className.equals("MeshPart")&&n.name().equals(R15Rig.NAMES[index])).findFirst().orElse(null);
                            for(var other:nodes)if(other.className.equals("MeshPart")&&other.name().equals(R15Rig.NAMES[index])&&other.parent!=null&&other.parent.name().equals("R15ArtistIntent")&&other.properties.get("Transparency") instanceof Number t&&t.floatValue()>=.99f)node=other;
                            if(node==null)continue;parts[index]=meshPart(pipeline,node,colors[COLOR_OF[index]]);found=true;
                        }
                    }
                    used=found;if(!found)skipped.add("R6-only body part "+name);
                }else if(type==17||type==79){
                    var parsed=head(pipeline,nodes,colors[0]);if(parsed!=null){head=parsed;used=true;}
                }else if(makeup){
                    int order=asset.has("meta")&&asset.get("meta").isJsonObject()&&asset.getAsJsonObject("meta").has("order")?asset.getAsJsonObject("meta").get("order").getAsInt():0;
                    var read=MakeupTransfer.read(pipeline,nodes,order);makeupLayers.addAll(read);used=!read.isEmpty();
                }else if(type==MOOD_TYPE){
                    for(var node:nodes)if(node.className.equals("Animation")){long animation=AvatarPipeline.id(node.properties.get("AnimationId"));if(animation>0){mood=animation;used=true;break;}}
                }else if(type==18){
                    for(var node:nodes)if(node.className.equals("Decal")){face=pipeline.dependencyImage(node.properties.get("Texture"));used=true;}
                }else if(type==11||type==12||type==2){
                    for(var node:nodes){
                        if(node.className.equals("Shirt")&&type==11){shirt=pipeline.dependencyImage(node.properties.get("ShirtTemplate"));used=true;}
                        else if(node.className.equals("Pants")&&type==12){pants=pipeline.dependencyImage(node.properties.get("PantsTemplate"));used=true;}
                        else if(node.className.equals("ShirtGraphic")){graphic=pipeline.dependencyImage(node.properties.get("Graphic"));used=true;}
                    }
                }else if(PACKAGE_TYPES.contains(type)){
                    for(var node:nodes)if(node.className.equals("StringValue")&&AnimationSets.SLOTS.contains(node.name())){
                        List<AnimationSets.Entry> entries=new ArrayList<>();
                        for(var child:node.children)if(child.className.equals("Animation")){
                            long animation=AvatarPipeline.id(child.properties.get("AnimationId"));if(animation<=0)continue;
                            float weight=1;for(var w:child.children)if(w.name().equals("Weight")&&w.properties.get("Value") instanceof Number n)weight=n.floatValue();
                            entries.add(new AnimationSets.Entry(animation,weight));
                        }
                        if(!entries.isEmpty()){animations.put(node.name(),List.copyOf(entries));used=true;}
                    }
                }else if(LAYERED_TYPES.contains(type)||nodes.stream().anyMatch(n->n.className.equals("WrapLayer"))){
                    var item=layeredItem(pipeline,type,name,nodes,asset.has("meta")&&asset.get("meta").isJsonObject()?asset.getAsJsonObject("meta"):null,skipped);
                    if(item==null){skipped.add("layered clothing "+name+" has no cage");unsupported=true;}else layered.add(item);
                    used=true;
                }else{
                    RbxModel.Node handle=nodes.stream().filter(n->n.name().equals("Handle")).findFirst().orElseThrow(()->new IOException("Accessory has no Handle"));
                    RbxModel.Node special=handle.children.stream().filter(n->n.className.equals("SpecialMesh")).findFirst().orElse(handle);
                    var mesh=pipeline.dependencyMesh(AvatarPipeline.property(special,"MeshId","MeshID"));
                    var look=AccessoryLook.of(pipeline,handle,special);
                    var attachment=handle.children.stream().filter(n->n.className.equals("Attachment")&&AvatarPipeline.knownAttachment(n.name())).findFirst().orElse(null);
                    String attachmentName=attachment==null?"":attachment.name();
                    Object legacy=null;for(var ancestor=handle.parent;ancestor!=null&&legacy==null;ancestor=ancestor.parent)legacy=ancestor.properties.get("AttachmentPoint");
                    double[] cf=attachment==null?AvatarPipeline.tuple(legacy,AvatarPipeline.IDENTITY):AvatarPipeline.tuple(attachment.properties.get("CFrame"),AvatarPipeline.IDENTITY);
                    double[] meshScale=AvatarPipeline.tuple(special.properties.get("Scale"),AvatarPipeline.ONE);
                    if(handle.className.equals("MeshPart")){double[] size=AvatarPipeline.tuple(AvatarPipeline.property(handle,"size","Size"),AvatarPipeline.ONE),initial=AvatarPipeline.tuple(handle.properties.get("InitialSize"),size);meshScale=new double[3];for(int axis=0;axis<3;axis++){if(initial[axis]==0)throw new IOException("Invalid MeshPart size");meshScale[axis]=size[axis]/initial[axis];}}
                    String handleType=null;for(var n:nodes)if(n.className.equals("StringValue")&&n.name().equals("AvatarPartScaleType")&&n.properties.get("Value") instanceof String s)handleType=s;
                    accessories.add(new Accessory(partOf(attachmentName),look.material()?MaterialSkin.projectUv(mesh):mesh,look.texture(),look.tint(),attachmentName,cf,asset.has("meta")&&asset.get("meta").isJsonObject()?asset.getAsJsonObject("meta"):null,AvatarPipeline.tuple(special.properties.get("Offset"),AvatarPipeline.ZERO),meshScale,handleType,look.surface(),AccessoryLook.effects(pipeline,handle)));used=true;
                }
                if(used)successes++;
            }catch(RbxMesh.UnsupportedMeshException e){unsupported=true;failures++;skipped.add("unsupported mesh in "+name);}
            catch(IOException|RuntimeException e){failures++;skipped.add("failed "+name+" (type "+type+", id "+asset.get("id").getAsLong()+"): "+e);}
        }
        if(head==null&&pipeline!=null)try{head=defaultHead(pipeline);}catch(IOException|RuntimeException e){com.roblocraft.Roblocraft.LOGGER.warn("[Avatar] default head unavailable, using the classic head: {}",e.toString());}
        R15Rig.Override[] overrides=new R15Rig.Override[16];
        for(int p=0;p<R15Rig.PARTS;p++)if(parts[p]!=null)overrides[p]=new R15Rig.Override(parts[p].size,parts[p].attachments);
        if(head!=null)overrides[R15Rig.HEAD]=new R15Rig.Override(headSize(head),head.attachments);
        String[] types=new String[16];for(int p=0;p<R15Rig.PARTS;p++)types[p]=p==R15Rig.HEAD?(head==null?null:head.scaleType):parts[p]==null?null:parts[p].scaleType;
        float bodyType=scale(scales,"bodyType",0,1),proportion=scale(scales,"proportion",0,1);
        var layout=R15Rig.layout(overrides,RthroScale.scales(types,bodyType,proportion,width,height,depth,headScale));
        var rest=layout.pose(Map.of(),0);
        List<BuiltAvatar.Piece> pieces=new ArrayList<>();
        {
            Matrix4f local=new Matrix4f().scale(layout.scale[R15Rig.HEAD][0],layout.scale[R15Rig.HEAD][1],layout.scale[R15Rig.HEAD][2]);BufferedImage texture;
            if(head!=null&&head.mesh!=null){local.translate((float)head.offset[0],(float)head.offset[1],(float)head.offset[2]).scale((float)head.scale[0],(float)head.scale[1],(float)head.scale[2]);texture=head.part&&head.composed?head.texture:head.part?tinted(head.texture,colors[0]):head.texture==null?AvatarCompositor.face(AvatarPipeline.white(),colors[0]):AvatarCompositor.face(head.texture,colors[0]);}
            else texture=AvatarCompositor.face(face,colors[0]);
            if(!makeupLayers.isEmpty()){
                if(head!=null&&head.mesh!=null&&head.cage>0)try{texture=MakeupTransfer.apply(texture,head.mesh,pipeline.dependencyMesh(head.cage),cframeMatrix(head.cageOrigin),makeupLayers);}
                catch(IOException|RuntimeException e){skipped.add("makeup could not be projected onto the head: "+e);}
                else skipped.add("makeup needs a head with a cage (dynamic head)");
            }
            pieces.add(new BuiltAvatar.Piece(R15Rig.HEAD,head==null?null:head.mesh,"r6_head",texture,0xffffff,local).withFace(head==null?null:head.face).withSurface(head==null?null:head.surface));
        }
        BufferedImage sheet=R15Composite.sheet(colors,pants,shirt,graphic);
        Matrix4f[] locals=new Matrix4f[R15Rig.PARTS];RbxMesh[] meshes=new RbxMesh[R15Rig.PARTS];
        for(int p=1;p<R15Rig.PARTS;p++){
            meshes[p]=parts[p]!=null?parts[p].mesh:defaultMesh(p);float[] initial=parts[p]!=null?parts[p].initial:R15Rig.defaultInitialSize(p),size=layout.sizes[p];
            locals[p]=new Matrix4f().scale(size[0]/initial[0],size[1]/initial[1],size[2]/initial[2]);
        }
        List<LayeredClothing.Built> built=List.of();LayeredClothing.Fit fit=null;
        if(!layered.isEmpty()){
            var bodies=new LayeredClothing.Body[R15Rig.PARTS];
            for(int p=0;p<R15Rig.PARTS;p++)try{
                var s=layout.sizes[p];
                if(p==R15Rig.HEAD&&head!=null&&head.cage>0)bodies[p]=new LayeredClothing.Body(pipeline.dependencyMesh(head.cage),head.cageOrigin,head.importOrigin,new float[]{layout.scale[p][0]*(float)head.scale[0],layout.scale[p][1]*(float)head.scale[1],layout.scale[p][2]*(float)head.scale[2]},hsr(pipeline,head.hsr,"Head",skipped));
                else if(p!=R15Rig.HEAD&&parts[p]!=null&&parts[p].cage>0){var i=parts[p].initial;bodies[p]=new LayeredClothing.Body(pipeline.dependencyMesh(parts[p].cage),parts[p].cageOrigin,parts[p].importOrigin,new float[]{s[0]/i[0],s[1]/i[1],s[2]/i[2]},hsr(pipeline,parts[p].hsr,R15Rig.NAMES[p],skipped));}
                else{var d=DEFAULT_CAGE_SIZE[p];bodies[p]=new LayeredClothing.Body(pipeline.dependencyMesh(DEFAULT_CAGE_IDS[p]),at(DEFAULT_CAGE_POS[p]),at(DEFAULT_CAGE_IMPORT[p]),new float[]{s[0]/d[0],s[1]/d[1],s[2]/d[2]},null);}
            }catch(IOException|RuntimeException e){skipped.add("body cage of "+R15Rig.NAMES[p]+" unavailable: "+e);}
            fit=LayeredClothing.build(layered,bodies,rest,skipped);built=fit.built();
            com.roblocraft.Roblocraft.LOGGER.info("[Avatar] layered clothing: {} items, {} fitted, notes {}",layered.size(),built.size(),skipped);
        }
        for(int p=1;p<R15Rig.PARTS;p++){
            boolean own=parts[p]!=null&&parts[p].texture!=null;
            BufferedImage texture=!own?sheet:translucent(parts[p].texture)?R15Composite.under(parts[p].texture,sheet,R15Rig.LIMB[p]):parts[p].texture;
            pieces.add(new BuiltAvatar.Piece(p,own?meshes[p]:R15Composite.onto(meshes[p],R15Rig.LIMB[p]),"",texture,0xffffff,locals[p]).withSurface(parts[p]!=null?parts[p].surface:null));
        }
        if(fit!=null){var solved=fit;pieces.replaceAll(piece->solved.apply(piece,rest));}
        pieces.sort(Comparator.comparingInt(BuiltAvatar.Piece::part));
        List<BuiltAvatar.Effect> effects=new ArrayList<>();
        for(var a:accessories){
            float[] f=RthroScale.accessory(a.part(),types[a.part()],a.handleType(),bodyType,proportion,width,height,depth,headScale);
            pieces.add(new BuiltAvatar.Piece(a.part(),a.mesh(),"",a.texture(),a.tint(),accessoryLocal(layout,a.part(),a.attachment(),a.handle(),a.meta(),a.offset(),a.meshScale(),f)).withSurface(a.surface()));
            if(!a.effects().isEmpty()){var frame=accessoryFrame(layout,a.part(),a.attachment(),a.handle(),a.meta(),f);for(var e:a.effects())effects.add(new BuiltAvatar.Effect(a.part(),AccessoryLook.frame(frame,e.cframe()),e.kind(),e.props(),e.texture()));}
        }
        for(var b:built)pieces.add(new BuiltAvatar.Piece(BuiltAvatar.SKINNED,b.result().mesh(),"",b.item().texture(),b.item().tint(),new Matrix4f(),b.result().weights()).withSurface(b.item().surface()));
        IdentityHashMap<BufferedImage,Boolean> seen=new IdentityHashMap<>();long gpuBytes=0;
        for(var piece:pieces){if(seen.put(piece.texture(),true)==null)gpuBytes+=(long)piece.texture().getWidth()*piece.texture().getHeight()*4;gpuBytes+=piece.mesh()==null?0:(long)piece.mesh().faces().length*108;if(gpuBytes>256L*1024*1024)throw new IOException("Avatar resource budget exceeds 256 MB");}
        List<R15Data.Emote> emotes=new ArrayList<>();
        if(avatar.has("emotes"))for(var e:avatar.getAsJsonArray("emotes")){var o=e.getAsJsonObject();emotes.add(new R15Data.Emote(o.get("position").getAsInt(),o.get("assetId").getAsLong(),o.get("assetName").getAsString()));}
        emotes.sort(Comparator.comparingInt(R15Data.Emote::slot));
        var data=new R15Data(layout,Collections.unmodifiableMap(animations),List.copyOf(emotes),List.copyOf(skipped),mood);
        return new BuiltAvatar(id,AvatarCache.hash(avatar),successes==0?"BASIC":failures==0?"FULL":"PARTIAL",unsupported,List.copyOf(pieces),data,List.copyOf(effects));
    }
    private static boolean translucent(BufferedImage image){for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)if(image.getRGB(x,y)>>>24<255)return true;return false;}
    private static float scale(JsonObject scales,String name){return scales.has(name)?Math.clamp(scales.get(name).getAsFloat(),.3f,2f):1;}
    private static float scale(JsonObject scales,String name,float low,float high){return scales.has(name)?Math.clamp(scales.get(name).getAsFloat(),low,high):low;}
    private static BufferedImage tinted(BufferedImage texture,int color){
        if(texture==null)return AvatarCompositor.face(AvatarPipeline.white(),color);
        var out=new BufferedImage(texture.getWidth(),texture.getHeight(),BufferedImage.TYPE_INT_ARGB);float r=(color>>16&255)/255f,g=(color>>8&255)/255f,b=(color&255)/255f;
        for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++){
            int p=texture.getRGB(x,y);float a=(p>>>24)/255f,tr=1+((p>>16&255)/255f-1)*a,tg=1+((p>>8&255)/255f-1)*a,tb=1+((p&255)/255f-1)*a;
            out.setRGB(x,y,0xff000000|Math.round(r*tr*255)<<16|Math.round(g*tg*255)<<8|Math.round(b*tb*255));
        }
        return out;
    }
    private static Matrix4f cframeMatrix(float[] cf){return R15Rig.cframe(cf==null?new float[]{0,0,0,1,0,0,0,1,0,0,0,1}:cf);}
    private static float[] cframe(Object value){double[] cf=AvatarPipeline.tuple(value,AvatarPipeline.IDENTITY);float[] out=new float[12];for(int i=0;i<12;i++)out[i]=(float)cf[i];return out;}

    private static Part meshPart(AvatarPipeline pipeline,RbxModel.Node node,int limbColor) throws IOException {
        var part=new Part();part.mesh=pipeline.dependencyMesh(AvatarPipeline.property(node,"MeshId","MeshID"));
        double[] size=AvatarPipeline.tuple(AvatarPipeline.property(node,"size","Size"),AvatarPipeline.ONE),initial=AvatarPipeline.tuple(node.properties.get("InitialSize"),size);
        part.size=new float[]{(float)size[0],(float)size[1],(float)size[2]};part.initial=new float[]{(float)initial[0],(float)initial[1],(float)initial[2]};
        for(int i=0;i<3;i++)if(part.initial[i]<=0)throw new IOException("Invalid MeshPart size");
        for(var child:node.children)if(child.className.equals("SurfaceAppearance")){
            var maps=Pbr.read(pipeline,child);
            if(maps.any()){var baked=Pbr.bake(maps,limbColor);part.texture=baked.color();part.composed=true;part.surface=new BuiltAvatar.Surface(0,0,false,baked.gloss(),baked.metalness(),baked.glow(),baked.normal(),baked.specular());if(part.surface.plain())part.surface=BuiltAvatar.Surface.NONE;}
            break;
        }
        if(part.texture==null)part.texture=pipeline.optionalImage(AvatarPipeline.property(node,"TextureID","TextureId"));
        float transparency=node.properties.get("Transparency") instanceof Number n?Math.clamp(n.floatValue(),0,1):0,reflectance=node.properties.get("Reflectance") instanceof Number n?Math.clamp(n.floatValue(),0,1):0;
        if(transparency>0||reflectance>0){var look=part.surface;part.surface=new BuiltAvatar.Surface(transparency,reflectance,look.neon(),look.gloss(),look.metalness(),look.glow(),look.normal(),look.specular());}
        part.attachments=new LinkedHashMap<>();
        for(var child:node.children){
            if(child.className.equals("StringValue")&&child.name().equals("AvatarPartScaleType")&&child.properties.get("Value") instanceof String s)part.scaleType=s;
            if(child.className.equals("Attachment"))part.attachments.put(child.name(),cframe(child.properties.get("CFrame")));
            else if(child.className.equals("WrapTarget")){part.cage=AvatarPipeline.id(child.properties.get("CageMeshId"));part.hsr=child.properties.get("HSRAssetId");part.cageOrigin=cframe(child.properties.get("CageOrigin"));part.importOrigin=cframe(child.properties.get("ImportOrigin"));}
        }
        return part;
    }
    private static HsrData hsr(AvatarPipeline pipeline,Object id,String name,List<String> skipped){
        if(AvatarPipeline.id(id)<=0)return null;
        try{return pipeline.hsr(id);}catch(IOException|RuntimeException e){skipped.add("hidden surface data of "+name+" unavailable: "+e);return null;}
    }
    private static LayeredClothing.Item layeredItem(AvatarPipeline pipeline,int type,String name,List<RbxModel.Node> nodes,JsonObject meta,List<String> skipped) throws IOException {
        var handle=nodes.stream().filter(n->n.name().equals("Handle")&&n.className.equals("MeshPart")).findFirst().orElse(null);if(handle==null)return null;
        var wrap=handle.children.stream().filter(n->n.className.equals("WrapLayer")).findFirst().orElse(null);if(wrap==null)return null;
        boolean referenced=AvatarPipeline.id(wrap.properties.get("ReferenceMeshId"))>0;if(AvatarPipeline.id(wrap.properties.get("CageMeshId"))<=0)return null;
        var mesh=pipeline.dependencyMesh(AvatarPipeline.property(handle,"MeshId","MeshID"));
        var look=AccessoryLook.of(pipeline,handle,null);
        var attachment=handle.children.stream().filter(n->n.className.equals("Attachment")&&AvatarPipeline.knownAttachment(n.name())).findFirst().orElse(null);
        String attachmentName=attachment==null?"":attachment.name();
        double[] size=AvatarPipeline.tuple(AvatarPipeline.property(handle,"size","Size"),AvatarPipeline.ONE),initial=AvatarPipeline.tuple(handle.properties.get("InitialSize"),size);
        float[] meshScale=new float[3];for(int axis=0;axis<3;axis++){if(initial[axis]==0)throw new IOException("Invalid MeshPart size");meshScale[axis]=(float)(size[axis]/initial[axis]);}
        var cage=pipeline.dependencyMesh(wrap.properties.get("CageMeshId"));
        var reference=referenced?pipeline.dependencyMesh(wrap.properties.get("ReferenceMeshId")):cage;
        int order=meta!=null&&meta.has("order")?meta.get("order").getAsInt():wrap.properties.get("Order") instanceof Number n?n.intValue():1;
        float puffiness=meta!=null&&meta.has("puffiness")?meta.get("puffiness").getAsFloat():wrap.properties.get("Puffiness") instanceof Number pn?pn.floatValue():1f;
        return new LayeredClothing.Item(type,name,order,mesh,reference,cage,
            cframe(referenced?wrap.properties.get("ReferenceOrigin"):wrap.properties.get("CageOrigin")),cframe(wrap.properties.get("CageOrigin")),cframe(wrap.properties.get("ImportOrigin")),look.texture(),look.tint(),
            puffiness,wrap.properties.get("ShrinkFactor") instanceof Number sn?sn.floatValue():0f,look.surface(),attachmentName,meshScale,hsr(pipeline,wrap.properties.get("HSRAssetId"),name,skipped));
    }
    private static Head defaultHead(AvatarPipeline pipeline) throws IOException {
        var result=new Head();result.mesh=pipeline.dependencyMesh(DEFAULT_HEAD_MESH);result.texture=pipeline.dependencyImage(DEFAULT_HEAD_TEXTURE);result.face=FacsRig.of(result.mesh);result.part=true;
        result.cage=DEFAULT_CAGE_IDS[R15Rig.HEAD];result.cageOrigin=at(DEFAULT_CAGE_POS[R15Rig.HEAD]);result.importOrigin=at(DEFAULT_CAGE_IMPORT[R15Rig.HEAD]);
        result.attachments.put("FaceCenterAttachment",at(new float[]{0,-.094f,0}));result.attachments.put("FaceFrontAttachment",at(new float[]{0,0,-.6f}));
        result.attachments.put("HairAttachment",at(new float[]{0,.6f,0}));result.attachments.put("HatAttachment",at(new float[]{0,.6f,0}));result.attachments.put("NeckRigAttachment",at(new float[]{0,-.586f,0}));
        return result;
    }
    private static Head head(AvatarPipeline pipeline,List<RbxModel.Node> nodes,int headColor) throws IOException {
        var special=nodes.stream().filter(n->n.className.equals("SpecialMesh")&&AvatarPipeline.id(AvatarPipeline.property(n,"MeshId","MeshID"))>0).findFirst().orElse(null);
        var meshPart=nodes.stream().filter(n->n.className.equals("MeshPart")&&n.name().equals("Head")).findFirst().orElse(null);
        var result=new Head();
        if(special!=null){
            result.mesh=pipeline.dependencyMesh(AvatarPipeline.property(special,"MeshId","MeshID"));result.scale=AvatarPipeline.tuple(special.properties.get("Scale"),AvatarPipeline.ONE);result.offset=AvatarPipeline.tuple(special.properties.get("Offset"),AvatarPipeline.ZERO);
            result.texture=pipeline.optionalImage(AvatarPipeline.property(special,"TextureId","TextureID"));
            for(var child:special.children)if(child.className.equals("Vector3Value")&&child.properties.get("Value") instanceof double[] v)result.attachments.put(child.name(),new float[]{(float)v[0],(float)v[1],(float)v[2],1,0,0,0,1,0,0,0,1});
        }else if(meshPart!=null){
            var part=meshPart(pipeline,meshPart,headColor);result.mesh=part.mesh;result.texture=part.texture;result.surface=part.surface;result.composed=part.composed;result.face=FacsRig.of(part.mesh);result.cage=part.cage;result.hsr=part.hsr;result.cageOrigin=part.cageOrigin;result.importOrigin=part.importOrigin;result.part=true;result.scale=new double[]{part.size[0]/part.initial[0],part.size[1]/part.initial[1],part.size[2]/part.initial[2]};result.attachments.putAll(part.attachments);
        }else return null;
        for(var node:nodes)if(node.className.equals("StringValue")&&node.name().equals("AvatarPartScaleType")&&node.properties.get("Value") instanceof String s)result.scaleType=s;
        for(var node:nodes)if(node.className.equals("Attachment")&&node.parent!=null&&node.parent.name().equals("Head"))result.attachments.putIfAbsent(node.name(),cframe(node.properties.get("CFrame")));
        return result;
    }
    private static float[] headSize(Head head){
        if(head.mesh==null)return R15Rig.defaultSize(R15Rig.HEAD);
        float[] min={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE},max={-Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE};
        for(var v:head.mesh.vertices())for(int i=0;i<3;i++){min[i]=Math.min(min[i],v[i]);max[i]=Math.max(max[i],v[i]);}
        return new float[]{(max[0]-min[0])*(float)head.scale[0],(max[1]-min[1])*(float)head.scale[1],(max[2]-min[2])*(float)head.scale[2]};
    }
    /** Where an accessory attachment name lives on the R15 rig. */
    static int partOf(String name){
        if(name.startsWith("RightShoulder"))return R15Rig.RIGHT_UPPER_ARM;if(name.startsWith("LeftShoulder"))return R15Rig.LEFT_UPPER_ARM;
        if(name.startsWith("RightGrip"))return R15Rig.RIGHT_HAND;if(name.startsWith("LeftGrip"))return R15Rig.LEFT_HAND;
        if(name.startsWith("RightFoot"))return R15Rig.RIGHT_FOOT;if(name.startsWith("LeftFoot"))return R15Rig.LEFT_FOOT;
        if(name.startsWith("Waist"))return R15Rig.LOWER_TORSO;
        if(name.startsWith("Body")||name.endsWith("CollarAttachment")||name.equals("NeckAttachment"))return R15Rig.UPPER_TORSO;
        return R15Rig.HEAD;
    }
    /** Accessory handle -> part frame: the handle's attachment is welded onto the rig attachment of the same name. */
    static Matrix4f accessoryLocal(R15Rig.Layout layout,int part,String attachment,double[] handle,JsonObject meta,double[] offset,double[] meshScale,float[] f){
        return accessoryFrame(layout,part,attachment,handle,meta,f).translate((float)offset[0],(float)offset[1],(float)offset[2]).scale((float)meshScale[0],(float)meshScale[1],(float)meshScale[2]);
    }
    /** Handle space to part space: the handle attachment is welded onto the rig attachment of the same name, then the avatar scale. Lights and emitters sit in this frame. */
    static Matrix4f accessoryFrame(R15Rig.Layout layout,int part,String attachment,double[] handle,JsonObject meta,float[] f){
        Matrix4f result=attachment.isEmpty()?null:layout.attachment(part,attachment);
        if(result==null)result=new Matrix4f().translation(0,layout.sizes[part][1]/2,0);
        if(meta!=null&&!meta.isJsonNull()){float[] p=xyz(meta,"position",0),r=xyz(meta,"rotation",0),s=xyz(meta,"scale",1);result.translate(p[0],p[1],p[2]).rotateXYZ((float)Math.toRadians(r[0]),(float)Math.toRadians(r[1]),(float)Math.toRadians(r[2])).scale(s[0],s[1],s[2]);}
        double[] scaled=handle.clone();scaled[0]*=f[0];scaled[1]*=f[1];scaled[2]*=f[2];
        return result.mul(AvatarPipeline.cframe(scaled).invert()).scale(f[0],f[1],f[2]);
    }
    private static float[] xyz(JsonObject meta,String name,float fallback){float[] values={fallback,fallback,fallback};if(meta.has(name)&&meta.get(name).isJsonObject()){var o=meta.getAsJsonObject(name);String[] axes={"X","Y","Z"};for(int i=0;i<3;i++)if(o.has(axes[i]))values[i]=o.get(axes[i]).getAsFloat();}return values;}
}
