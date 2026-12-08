package com.roblocraft.roblox;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.joml.Matrix4f;

public final class AvatarPipeline {
    public record Identity(long id,String name,String displayName) {}
    private final AvatarHttp http;
    private final AvatarCache cache;
    private final String key;
    private int successes,failures;
    private boolean unsupported;
    private static volatile String extraAssetsOverride,bodyColorsOverride;
    public static void setExtraAssetsOverride(String value){extraAssetsOverride=value==null||value.isBlank()?null:value;}
    public static void setBodyColorsOverride(String value){bodyColorsOverride=value==null||value.isBlank()?null:value;}
    private static final String[] COLOR_NAMES={"headColorId","torsoColorId","rightArmColorId","leftArmColorId","rightLegColorId","leftLegColorId"};
    public AvatarPipeline(AvatarHttp http,AvatarCache cache,String key){this.http=http;this.cache=cache;this.key=key;}
    public Identity resolve(String username) throws IOException {
        var body=new JsonObject();var names=new JsonArray();names.add(username);body.add("usernames",names);body.addProperty("excludeBannedUsers",false);
        var response=json(http.request(URI.create("https://users.roblox.com/v1/usernames/users"),"POST",body.toString(),""));
        var data=response.getAsJsonArray("data");if(data==null||data.isEmpty())throw new IOException("User not found");
        var user=data.get(0).getAsJsonObject();return new Identity(user.get("id").getAsLong(),user.get("name").getAsString(),user.get("displayName").getAsString());
    }
    public static JsonObject outfitMetadata(JsonObject details) {
        if(!details.has("bodyColor3s")&&!details.has("scale"))return details;
        var out=details.deepCopy();
        if(out.has("scale")&&!out.has("scales"))out.add("scales",out.remove("scale"));
        if(out.has("bodyColor3s")&&out.get("bodyColor3s").isJsonObject()){
            var hex=out.getAsJsonObject("bodyColor3s");var rgb=new JsonObject();String[] keys={"headColor3","torsoColor3","rightArmColor3","leftArmColor3","rightLegColor3","leftLegColor3"};
            for(int i=0;i<keys.length;i++)if(hex.has(keys[i]))try{rgb.addProperty(COLOR_NAMES[i],Integer.parseInt(hex.get(keys[i]).getAsString().replace("#",""),16));}catch(NumberFormatException ignored){}
            out.add("bodyColorsRgb",rgb);out.remove("bodyColor3s");
        }
        return out;
    }
    public BuiltAvatar loadOutfit(long user,long outfit,boolean r15) throws IOException {
        return buildDescription(user,outfitMetadata(json(http.request(URI.create("https://avatar.roblox.com/v3/outfits/"+outfit+"/details"),"GET",null,""))),r15);
    }
    public BuiltAvatar load(long id) throws IOException {return load(id,false);}
    /** Loads the avatar built for the chosen rig: the existing R6 build, or the R15 build with body parts, layout, animation package and emotes. */
    public BuiltAvatar load(long id,boolean r15) throws IOException {
        long now=System.currentTimeMillis();String pinned=extraAssetsOverride;boolean fresh=pinned!=null&&!pinned.isBlank();var cached=fresh?null:cache.cached(id,!key.isEmpty(),AvatarCache.TTL,now,r15);if(cached!=null)return cached;
        try {var metadata=applyBodyColors(withExtraAssets(json(http.request(URI.create("https://avatar.roblox.com/v1/users/"+id+"/avatar"),"GET",null,"")),pinned),bodyColorsOverride);var built=r15?R15Builder.build(this,id,metadata):build(id,metadata);if(!fresh)cache.save(built,!key.isEmpty(),now);return built;}
        catch(IOException|RuntimeException e){if(!fresh){var stale=cache.cached(id,!key.isEmpty(),AvatarCache.STALE,now,r15);if(stale!=null)return stale;}if(e instanceof IOException io)throw io;throw new IOException("Invalid avatar response");}
    }
    /** Development aid: ROBLOCRAFT_EXTRA_ASSETS="id:assetTypeId,..." adds assets to every loaded avatar, so an item nobody is seen wearing can still be drawn. Unset in normal play. */
    private static JsonObject withExtraAssets(JsonObject metadata,String override) {
        String extra=System.getenv("ROBLOCRAFT_EXTRA_ASSETS");
        if((extra==null||extra.isBlank())&&(override==null||override.isBlank()))return metadata;
        var assets=metadata.has("assets")?metadata.getAsJsonArray("assets"):new JsonArray();
        if(extra!=null&&!extra.isBlank())appendExtraAssets(assets,extra.replace(';',','),false);
        if(override!=null&&!override.isBlank())appendExtraAssets(assets,override.replace(';',','),true);
        metadata.add("assets",assets);return metadata;
    }
    private static JsonObject applyBodyColors(JsonObject metadata,String colors){
        if(colors==null||colors.isBlank())return metadata;
        var body=metadata.has("bodyColors")&&metadata.get("bodyColors").isJsonObject()?metadata.getAsJsonObject("bodyColors"):new JsonObject();
        String[] ids=colors.split(",");
        for(int i=0;i<COLOR_NAMES.length&&i<ids.length;i++)try{body.addProperty(COLOR_NAMES[i],Integer.parseInt(ids[i].trim()));}catch(NumberFormatException ignored){}
        metadata.add("bodyColors",body);return metadata;
    }
    private static void appendExtraAssets(JsonArray assets,String extra,boolean replaceSlots) {
        var additions=new ArrayList<JsonObject>();var replace=new HashSet<Integer>();
        for(String entry:extra.split(",")){
            String[] parts=entry.trim().split(":");if(parts.length!=2)continue;
            try{
                long assetId=Long.parseLong(parts[0].trim());int typeId=Integer.parseInt(parts[1].trim());
                if(replaceSlots&&replaces(typeId))replace.add(typeId);
                var asset=new JsonObject();asset.addProperty("id",assetId);asset.addProperty("name","extra "+assetId);var type=new JsonObject();type.addProperty("id",typeId);type.addProperty("name",typeId==88?"FaceMakeup":typeId==89?"LipMakeup":typeId==90?"EyeMakeup":"Extra");asset.add("assetType",type);asset.addProperty("currentVersionId",0);additions.add(asset);
            }catch(NumberFormatException ignored){}
        }
        if(!replace.isEmpty())for(int i=assets.size()-1;i>=0;i--){
            var element=assets.get(i);if(!element.isJsonObject()||!element.getAsJsonObject().has("assetType"))continue;
            var type=element.getAsJsonObject().get("assetType");if(!type.isJsonObject()||!type.getAsJsonObject().has("id"))continue;
            if(replace.contains(type.getAsJsonObject().get("id").getAsInt()))assets.remove(i);
        }
        for(var asset:additions)assets.add(asset);
    }
    private static boolean replaces(int type){return type>=27&&type<=31||type==48||type>=50&&type<=55;}
    /**
     * A parsed animation asset, cached on disk like every other asset. Animation packages and emotes deliver an Animation
     * object that points at the KeyframeSequence or CurveAnimation asset, so follow up to two such references.
     */
    public com.roblocraft.client.avatar.RigClip animation(long id) throws IOException {
        long current=id;
        for(int hop=0;hop<3;hop++){
            byte[] data=asset(current,0);var nodes=RbxModel.all(RbxModel.parse(data));
            if(nodes.stream().anyMatch(n->n.className.equals("KeyframeSequence")||n.className.equals("CurveAnimation")))return com.roblocraft.client.avatar.RigClip.parse(data,"anim-"+id);
            var wrapper=nodes.stream().filter(n->n.className.equals("Animation")).findFirst().orElseThrow(()->new IOException("Not an animation clip"));
            current=id(wrapper.properties.get("AnimationId"));if(current<=0)throw new IOException("Not an animation clip");
        }
        throw new IOException("Not an animation clip");
    }
    public byte[] model(long id) throws IOException {return asset(id,0);}
    /** The default R15 body, shown before an avatar loads or when no username is set. */
    public static BuiltAvatar classicR15() throws IOException {return R15Builder.classic();}
    public BuiltAvatar buildDescription(long id, JsonObject metadata, boolean r15) throws IOException {
        return r15 ? R15Builder.build(this, id, metadata) : build(id, metadata);
    }
    public Map<Integer,String> clothingTemplates(JsonObject avatar) {
        var out=new java.util.HashMap<Integer,String>();
        if(!avatar.has("assets"))return out;
        for(var value:avatar.getAsJsonArray("assets")){
            var asset=value.getAsJsonObject();int type=asset.getAsJsonObject("assetType").get("id").getAsInt();
            String property=type==11?"ShirtTemplate":type==12?"PantsTemplate":type==2?"Graphic":null;
            if(property==null)continue;
            try{for(var node:RbxModel.all(RbxModel.parse(asset(asset.get("id").getAsLong(),asset.has("currentVersionId")?asset.get("currentVersionId").getAsLong():0))))if(id(node.properties.get(property))>0)out.put(type,String.valueOf(node.properties.get(property)));}
            catch(IOException|RuntimeException ignored){}
        }
        return out;
    }
    static int[] bodyColors(JsonObject avatar) {
        int[] colors = new int[6];
        JsonObject ids = avatar.has("bodyColors") ? avatar.getAsJsonObject("bodyColors") : new JsonObject();
        JsonObject rgb = avatar.has("bodyColorsRgb") ? avatar.getAsJsonObject("bodyColorsRgb") : new JsonObject();
        for (int i = 0; i < colors.length; i++) colors[i] = rgb.has(COLOR_NAMES[i]) ? rgb.get(COLOR_NAMES[i]).getAsInt() : BrickColors.rgb(ids.has(COLOR_NAMES[i]) ? ids.get(COLOR_NAMES[i]).getAsInt() : 194);
        return colors;
    }
    public BuiltAvatar build(long id,JsonObject avatar) throws IOException {
        successes=0;failures=0;unsupported=false;
        int[] colors=bodyColors(avatar);
        RbxMesh[] meshes=new RbxMesh[6];BufferedImage[] bases=new BufferedImage[6],overlays=new BufferedImage[6];
        BufferedImage shirt=null,pants=null,graphic=null,face=resourceImage("/assets/roblocraft/textures/avatar/face_default.png");
        List<BuiltAvatar.Piece> accessories=new ArrayList<>();List<BuiltAvatar.Effect> effects=new ArrayList<>();Matrix4f headScale=new Matrix4f();BufferedImage headTexture=null;
        JsonArray assets=avatar.getAsJsonArray("assets");if(assets==null)assets=new JsonArray();if(assets.size()>128)throw new IOException("Too many avatar assets");
        for(var value:assets) {
            var asset=value.getAsJsonObject();int type=asset.getAsJsonObject("assetType").get("id").getAsInt();
            if(!Set.of(2,8,11,12,17,18,27,28,29,30,31,41,42,43,44,45,46,47,79).contains(type))continue;
            try {
                byte[] data=asset(asset.get("id").getAsLong(),asset.has("currentVersionId")?asset.get("currentVersionId").getAsLong():0);
                List<RbxModel.Node> roots=RbxModel.parse(data),nodes=RbxModel.all(roots);
                boolean used=false;
                for(var node:nodes) {
                    if(node.className.equals("Shirt")){shirt=dependencyImage(node.properties.get("ShirtTemplate"));used=true;}
                    else if(node.className.equals("Pants")){pants=dependencyImage(node.properties.get("PantsTemplate"));used=true;}
                    else if(node.className.equals("ShirtGraphic")){graphic=dependencyImage(node.properties.get("Graphic"));used=true;}
                    else if(type==18&&node.className.equals("Decal")){face=dependencyImage(node.properties.get("Texture"));used=true;}
                    else if(node.className.equals("CharacterMesh")&&r6(node)) {
                        int part=number(node.properties.get("BodyPart"));if(part<1||part>5)continue;
                        RbxMesh mesh=dependencyMesh(node.properties.get("MeshId"));BufferedImage base=optionalImage(node.properties.get("BaseTextureId")),overlay=optionalImage(node.properties.get("OverlayTextureId"));
                        int index=switch(part){case 2->3;case 3->2;case 4->5;case 5->4;default->1;};meshes[index]=mesh;bases[index]=base;overlays[index]=overlay;used=true;
                    }
                }
                if(type==8||type>=41&&type<=47) {
                    RbxModel.Node handle=nodes.stream().filter(n->n.name().equals("Handle")).findFirst().orElseThrow(()->new IOException("Accessory has no Handle"));
                    RbxModel.Node special=handle.children.stream().filter(n->n.className.equals("SpecialMesh")).findFirst().orElse(handle);
                    var mesh=dependencyMesh(property(special,"MeshId","MeshID"));var look=AccessoryLook.of(this,handle,special);
                    var attachment=handle.children.stream().filter(n->n.className.equals("Attachment")&&knownAttachment(n.name())).findFirst().orElse(null);
                    String attachmentName=attachment==null?"":attachment.name();int part=attachmentPart(attachmentName);
                    Object legacy=null;for(var ancestor=handle.parent;ancestor!=null&&legacy==null;ancestor=ancestor.parent)legacy=ancestor.properties.get("AttachmentPoint");
                    double[] cf=attachment==null?tuple(legacy,IDENTITY):tuple(attachment.properties.get("CFrame"),IDENTITY);
                    double[] meshScale=tuple(special.properties.get("Scale"),ONE);
                    if(handle.className.equals("MeshPart")){double[] size=tuple(handle.properties.get("Size"),ONE),initial=tuple(handle.properties.get("InitialSize"),size);meshScale=new double[3];for(int axis=0;axis<3;axis++){if(initial[axis]==0)throw new IOException("Invalid MeshPart size");meshScale[axis]=size[axis]/initial[axis];}}
                    String handleType=null;for(var n:nodes)if(n.className.equals("StringValue")&&n.name().equals("AvatarPartScaleType")&&n.properties.get("Value") instanceof String s)handleType=s;
                    float[] handleScale=part==0?RthroScale.r6Head(handleType):new float[]{1,1,1};
                    Matrix4f local=attachment(attachmentName,cf,asset.has("meta")?asset.getAsJsonObject("meta"):null,tuple(special.properties.get("Offset"),ZERO),meshScale,handleScale);
                    accessories.add(new BuiltAvatar.Piece(part,look.material()?MaterialSkin.projectUv(mesh):mesh,"",look.texture(),look.tint(),local).withSurface(look.surface()));used=true;
                    var raw=AccessoryLook.effects(this,handle);
                    if(!raw.isEmpty()){var frame=attachmentFrame(attachmentName,cf,asset.has("meta")?asset.getAsJsonObject("meta"):null,handleScale);for(var e:raw)effects.add(new BuiltAvatar.Effect(part,AccessoryLook.frame(frame,e.cframe()),e.kind(),e.props(),e.texture()));}
                } else if(type==17||type==79) {
                    // Dynamic heads are shown on R6 bodies too, with the face baked into their texture.
                    var special=nodes.stream().filter(n->n.className.equals("SpecialMesh")).findFirst().orElse(null);
                    if(special!=null&&id(property(special,"MeshId","MeshID"))>0){meshes[0]=dependencyMesh(property(special,"MeshId","MeshID"));if(type==79)headTexture=optionalImage(property(special,"TextureId","TextureID"));var scale=tuple(special.properties.get("Scale"),ONE);var offset=tuple(special.properties.get("Offset"),ZERO);headScale.translation((float)offset[0],(float)offset[1],(float)offset[2]).scale((float)scale[0],(float)scale[1],(float)scale[2]);used=true;}
                }
                if(used)successes++;
            } catch(RbxMesh.UnsupportedMeshException e) {unsupported=true;failures++;System.getLogger("Roblocraft").log(System.Logger.Level.INFO,"Skipping unsupported accessory mesh");}
            catch(IOException|RuntimeException e){failures++;com.roblocraft.Roblocraft.LOGGER.info("Avatar asset {} (type {}) failed: {}",asset.get("id").getAsLong(),type,e.toString());}
        }
        List<BuiltAvatar.Piece> pieces=new ArrayList<>();
        pieces.add(new BuiltAvatar.Piece(0,meshes[0],"r6_head",AvatarCompositor.face(headTexture!=null?headTexture:face==null?resourceImage("/assets/roblocraft/textures/avatar/face_default.png"):face,colors[0]),0xffffff,headScale));
        BufferedImage atlas=AvatarCompositor.atlas(colors,null,pants,shirt,graphic,null);
        String[] stock={"","torso","rightarm","leftarm","rightleg","leftleg"};
        for(int i=1;i<6;i++) {
            if(meshes[i]==null)try(var in=AvatarPipeline.class.getResourceAsStream("/assets/roblocraft/avatar/"+stock[i]+"_stock.mesh")){meshes[i]=RbxMesh.parse(Objects.requireNonNull(in).readAllBytes());}
            BufferedImage texture=bases[i]==null&&overlays[i]==null?atlas:AvatarCompositor.atlas(colors,bases[i],pants,shirt,graphic,overlays[i]);
            pieces.add(new BuiltAvatar.Piece(i,meshes[i],"",texture,0xffffff,new Matrix4f()));
        }
        pieces.addAll(accessories);
        long gpuBytes=0;for(var piece:pieces){gpuBytes+=(long)piece.texture().getWidth()*piece.texture().getHeight()*4+(piece.mesh()==null?0:(long)piece.mesh().faces().length*108);if(gpuBytes>256L*1024*1024)throw new IOException("Avatar resource budget exceeds 256 MB");}
        return new BuiltAvatar(id,AvatarCache.hash(avatar),successes==0?"BASIC":failures==0?"FULL":"PARTIAL",unsupported,List.copyOf(pieces),null,List.copyOf(effects));
    }
    private static boolean r6(RbxModel.Node n) {for(var p=n.parent;p!=null;p=p.parent){if(p.name().startsWith("R15"))return false;}return true;}
    byte[] asset(long id,long version) throws IOException {
        Path path=cache.asset(id,version);if(Files.isRegularFile(path)&&Files.size(path)<=AvatarHttp.MAX_BYTES)return Files.readAllBytes(path);
        URI url=URI.create(key.isEmpty()?"https://assetdelivery.roblox.com/v1/asset/?id="+id:"https://apis.roblox.com/asset-delivery-api/v1/assetId/"+id);
        byte[] data=http.request(url,"GET",null,key);cache.write(path,data);return data;
    }
    /** An asset in an alternative delivery format. Only the keyed Open Cloud route supports it; without a key (or when Roblox has no such format for the asset) this returns null so callers keep the plain asset. */
    byte[] assetFormat(long id,long version,String format) throws IOException {
        if(key.isEmpty())return null;
        Path path=cache.asset(id,version,format);if(Files.isRegularFile(path)&&Files.size(path)<=AvatarHttp.MAX_BYTES)return Files.readAllBytes(path);
        if(Files.isRegularFile(path.resolveSibling(path.getFileName()+".none")))return null;
        try{byte[] data=http.request(URI.create("https://apis.roblox.com/asset-delivery-api/v1/assetId/"+id),"GET",null,key,Map.of("Roblox-AssetFormat",format));cache.write(path,data);return data;}
        catch(AvatarHttp.HttpError e){if(e.status==400||e.status==404||e.status==500){cache.write(path.resolveSibling(path.getFileName()+".none"),new byte[0]);return null;}throw e;}
    }
    HsrData hsr(Object value) throws IOException {
        long id=id(value);Path path=cache.asset(id,0);if(Files.isRegularFile(path)&&Files.size(path)<=AvatarHttp.MAX_BYTES)return HsrData.parse(Files.readAllBytes(path));
        byte[] data;
        try{data=http.request(URI.create("https://assetdelivery.roblox.com/v1/asset/?id="+id),"GET",null,"");cache.write(path,data);}
        catch(IOException e){if(key.isEmpty())throw e;data=asset(id,0);}
        return HsrData.parse(data);
    }
    RbxMesh dependencyMesh(Object value) throws IOException {long id=id(value);if(id<=0)throw new IOException("Missing mesh id");return RbxMesh.parse(asset(id,0));}
    BufferedImage dependencyImage(Object value) throws IOException {long id=id(value);if(id<=0)throw new IOException("Missing image id");return image(asset(id,0));}
    BufferedImage optionalImage(Object value) throws IOException {return id(value)<=0?null:dependencyImage(value);}
    public static BufferedImage image(byte[] data) throws IOException {
        if(data.length>AvatarHttp.MAX_BYTES)throw new IOException("Image exceeds 8 MB");
        if(data.length>=4&&data[0]=='D'&&data[1]=='D'&&data[2]=='S'&&data[3]==' ')return DdsImage.parse(data);
        try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var readers=ImageIO.getImageReaders(in);if(!readers.hasNext())throw new IOException("Unsupported image");var reader=readers.next();
            try{reader.setInput(in);int w=reader.getWidth(0),h=reader.getHeight(0);if(w<=0||h<=0||w>4096||h>4096||(long)w*h>16777216)throw new IOException("Image dimensions exceed limit");return raw(reader.read(0));}finally{reader.dispose();}
        }
    }
    private static BufferedImage raw(BufferedImage image){
        if(image.getColorModel().getColorSpace().getType()!=java.awt.color.ColorSpace.TYPE_GRAY)return image;
        var raster=image.getRaster();int bands=raster.getNumBands(),shift=raster.getSampleModel().getSampleSize(0)>8?8:0;
        var out=new BufferedImage(image.getWidth(),image.getHeight(),BufferedImage.TYPE_INT_ARGB);int[] px=new int[bands];
        for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++){raster.getPixel(x,y,px);int g=px[0]>>shift,a=bands>1?px[1]>>shift:255;out.setRGB(x,y,a<<24|g<<16|g<<8|g);}
        return out;
    }
    public static BufferedImage resourceImage(String path) throws IOException {try(var in=AvatarPipeline.class.getResourceAsStream(path)){return image(Objects.requireNonNull(in,path).readAllBytes());}}
    static BufferedImage white(){var image=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);image.setRGB(0,0,-1);return image;}
    private static JsonObject json(byte[] b) throws IOException {try{return JsonParser.parseString(new String(b,StandardCharsets.UTF_8)).getAsJsonObject();}catch(RuntimeException e){throw new IOException("Invalid Roblox JSON");}}
    static Object property(RbxModel.Node n,String a,String b){return n.properties.getOrDefault(a,n.properties.get(b));}
    public static long id(Object value) {return ContentIds.id(value);}
    static int number(Object value){return value instanceof Number n?n.intValue():0;}
    static final double[] ZERO={0,0,0},ONE={1,1,1},IDENTITY={0,0,0,1,0,0,0,1,0,0,0,1};
    static double[] tuple(Object value,double[] fallback){return value instanceof double[] a?a:fallback;}
    public static Matrix4f cframe(double[] cf){Matrix4f m=new Matrix4f();for(int r=0;r<3;r++)for(int c=0;c<3;c++)m.set(c,r,(float)cf[3+r*3+c]);return m.setTranslation((float)cf[0],(float)cf[1],(float)cf[2]).assume(0);}
    public static int attachmentPart(String name){if(name.startsWith("RightShoulder")||name.startsWith("RightGrip"))return 2;if(name.startsWith("LeftShoulder")||name.startsWith("LeftGrip"))return 3;if(name.startsWith("RightFoot"))return 4;if(name.startsWith("LeftFoot"))return 5;if(name.startsWith("Body")||name.startsWith("Waist")||name.endsWith("CollarAttachment")||name.equals("NeckAttachment"))return 1;return 0;}
    /** The Handle's part color (Color3uint8), white when absent. */
    static int partColor(RbxModel.Node handle){return handle.properties.get("Color3uint8") instanceof double[] c&&c.length>=3?(int)c[0]<<16|(int)c[1]<<8|(int)c[2]:0xffffff;}
    /** Multiplies a color by a VertexColor (floats 0-1, white by default). */
    static int multiply(int color,Object vertexColor){
        if(!(vertexColor instanceof double[] v)||v.length<3)return color;
        int r=(int)Math.round((color>>16&255)*Math.clamp(v[0],0,1)),g=(int)Math.round((color>>8&255)*Math.clamp(v[1],0,1)),b=(int)Math.round((color&255)*Math.clamp(v[2],0,1));return r<<16|g<<8|b;
    }
    static boolean knownAttachment(String name){return Set.of("HatAttachment","HairAttachment","FaceFrontAttachment","FaceCenterAttachment","NeckAttachment","BodyFrontAttachment","BodyBackAttachment","LeftCollarAttachment","RightCollarAttachment","WaistFrontAttachment","WaistBackAttachment","WaistCenterAttachment","RightGripAttachment","LeftGripAttachment","RightFootAttachment","LeftFootAttachment","RightShoulderAttachment","LeftShoulderAttachment").contains(name);}
    public static Matrix4f attachment(String name,double[] handle,JsonObject meta,double[] offset,double[] scale) {return attachment(name,handle,meta,offset,scale,new float[]{1,1,1});}
    /** With the handle scale of {@code GetAccessoryHandleScale} ({@code f}): it scales the handle and its attachment point, as in the R15 build. */
    static Matrix4f attachment(String name,double[] handle,JsonObject meta,double[] offset,double[] scale,float[] f) {
        return attachmentFrame(name,handle,meta,f).translate((float)offset[0],(float)offset[1],(float)offset[2]).scale((float)scale[0],(float)scale[1],(float)scale[2]);
    }
    /** Handle space to part space for an R6 accessory (rig attachment point, adjustment, inverse handle attachment). */
    static Matrix4f attachmentFrame(String name,double[] handle,JsonObject meta) {return attachmentFrame(name,handle,meta,new float[]{1,1,1});}
    static Matrix4f attachmentFrame(String name,double[] handle,JsonObject meta,float[] f) {
        float[] pos=switch(name){case "HatAttachment","HairAttachment"->new float[]{0,.6f,0};case "FaceFrontAttachment"->new float[]{0,0,-.6f};case "NeckAttachment"->new float[]{0,1,0};case "BodyFrontAttachment"->new float[]{0,0,-.5f};case "BodyBackAttachment"->new float[]{0,0,.5f};case "LeftCollarAttachment"->new float[]{-1,1,0};case "RightCollarAttachment"->new float[]{1,1,0};case "WaistFrontAttachment"->new float[]{0,-1,-.5f};case "WaistBackAttachment"->new float[]{0,-1,.5f};case "WaistCenterAttachment","RightGripAttachment","LeftGripAttachment","RightFootAttachment","LeftFootAttachment"->new float[]{0,-1,0};case "RightShoulderAttachment","LeftShoulderAttachment"->new float[]{0,1,0};case "FaceCenterAttachment"->new float[]{0,0,0};default->new float[]{0,.5f,0};};
        Matrix4f result=new Matrix4f().translation(pos[0],pos[1],pos[2]);
        if(meta!=null&&!meta.isJsonNull()){float[] p=xyz(meta,"position",0),r=xyz(meta,"rotation",0),s=xyz(meta,"scale",1);result.translate(p[0],p[1],p[2]).rotateXYZ((float)Math.toRadians(r[0]),(float)Math.toRadians(r[1]),(float)Math.toRadians(r[2])).scale(s[0],s[1],s[2]);}
        double[] scaled=handle.clone();scaled[0]*=f[0];scaled[1]*=f[1];scaled[2]*=f[2];
        return result.mul(cframe(scaled).invert()).scale(f[0],f[1],f[2]);
    }
    private static float[] xyz(JsonObject meta,String name,float fallback){float[] values={fallback,fallback,fallback};if(meta.has(name)&&meta.get(name).isJsonObject()){var o=meta.getAsJsonObject(name);String[] axes={"X","Y","Z"};for(int i=0;i<3;i++)if(o.has(axes[i]))values[i]=o.get(axes[i]).getAsFloat();}return values;}
}
