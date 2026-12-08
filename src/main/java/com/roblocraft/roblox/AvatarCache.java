package com.roblocraft.roblox;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.joml.Matrix4f;

public final class AvatarCache {
    public static final long TTL=6*60*60*1000L,STALE=24*60*60*1000L;
    public final Path root;
    public AvatarCache(Path gameDir) {root=gameDir.resolve("roblocraft-cache").toAbsolutePath().normalize();}
    public static String hash(JsonElement value) {try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical(value).toString().getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private static JsonElement canonical(JsonElement e) {if(e.isJsonObject()){var o=new JsonObject();e.getAsJsonObject().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(v->o.add(v.getKey(),canonical(v.getValue())));return o;}if(e.isJsonArray()){var a=new JsonArray();e.getAsJsonArray().forEach(v->a.add(canonical(v)));return a;}return e;}
    public Path asset(long id,long version) {if(id<=0||version<0)throw new IllegalArgumentException("Invalid asset id");return root.resolve("assets").resolve(id+"-"+version+".bin");}
    /** An asset in a delivery format other than the default (for example avatar_meshpart_head), cached next to the plain one. */
    public Path asset(long id,long version,String format) {if(id<=0||version<0||!format.matches("[a-z_]{1,40}"))throw new IllegalArgumentException("Invalid asset id");return root.resolve("assets").resolve(id+"-"+version+"-"+format+".bin");}
    public void write(Path path,byte[] bytes) throws IOException {Files.createDirectories(path.getParent());Path temp=Files.createTempFile(path.getParent(),"avatar-",".tmp");try{Files.write(temp,bytes);Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}}
    public BuiltAvatar cached(long id,boolean keyed,long maxAge,long now) {return cached(id,keyed,maxAge,now,false);}
    /** Bumped when the build output changes for the same Roblox data (parser and body part fixes), so avatars built by older code are rebuilt instead of served from disk. */
    private static final String BUILD="-b26";
    private static String folderName(String hash,boolean r15){return (r15?hash+"-r15":hash)+BUILD;}
    public BuiltAvatar cached(long id,boolean keyed,long maxAge,long now,boolean r15) {
        Path latest=root.resolve("avatars/"+id+"/"+(r15?"latest-r15"+BUILD+".json":"latest"+BUILD+".json"));
        try {
            if(!Files.isRegularFile(latest)||Files.size(latest)>AvatarHttp.MAX_BYTES)return null;
            JsonObject index=JsonParser.parseString(Files.readString(latest)).getAsJsonObject();long age=now-index.get("fetched").getAsLong();
            if(age<0||age>maxAge||index.get("keyed").getAsBoolean()!=keyed)return null;
            String hash=index.get("hash").getAsString();if(!hash.matches("[a-f0-9]{64}"))return null;
            Path folder=latest.getParent().resolve(folderName(hash,r15));if(Files.size(folder.resolve("avatar.json"))>AvatarHttp.MAX_BYTES)return null;var metadata=JsonParser.parseString(Files.readString(folder.resolve("avatar.json"))).getAsJsonObject();
            List<BuiltAvatar.Piece> pieces=new ArrayList<>();List<BufferedImage> images=new ArrayList<>();
            for(JsonElement value:metadata.getAsJsonArray("pieces")) {
                var o=value.getAsJsonObject();int n=pieces.size();if(n>=128)return null;RbxMesh mesh=null;
                if(o.get("mesh").getAsBoolean())try(var in=new DataInputStream(Files.newInputStream(folder.resolve(n+".meshdata")))) {int nv=in.readInt(),nf=in.readInt();if(nv<0||nv>200000||nf<0||nf>400000)return null;float[][] v=new float[nv][9];int[][] f=new int[nf][3];for(var row:v)for(int j=0;j<9;j++)row[j]=in.readFloat();for(var row:f)for(int j=0;j<3;j++){row[j]=in.readInt();if(row[j]<0||row[j]>=nv)return null;}mesh=new RbxMesh(v,f);}
                float[] matrix=new float[16];var a=o.getAsJsonArray("matrix");for(int j=0;j<16;j++)matrix[j]=a.get(j).getAsFloat();
                BufferedImage texture;
                if(o.has("tex")){int shared=o.get("tex").getAsInt();if(shared<0||shared>=images.size())return null;texture=images.get(shared);}
                else{Path png=folder.resolve(n+".png");if(Files.size(png)>AvatarHttp.MAX_BYTES)return null;texture=AvatarPipeline.image(Files.readAllBytes(png));}
                images.add(texture);
                BuiltAvatar.Weights skin=null;
                if(o.has("skin")&&mesh!=null)try(var in=new DataInputStream(Files.newInputStream(folder.resolve(n+".skin")))) {int[][] parts=new int[mesh.vertices().length][4];float[][] weights=new float[parts.length][4];for(int i=0;i<parts.length;i++)for(int k=0;k<4;k++){parts[i][k]=in.readInt();weights[i][k]=in.readFloat();if(parts[i][k]<0||parts[i][k]>=15)return null;}skin=new BuiltAvatar.Weights(parts,weights);}
                FacsRig face=null;
                if(o.has("face")&&mesh!=null)try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(folder.resolve(n+".face"))))){face=FacsRig.read(in);if(face.vertexJoints.length!=mesh.vertices().length)return null;}
                BuiltAvatar.Surface surface=BuiltAvatar.Surface.NONE;
                if(o.has("surface")){var q=o.getAsJsonObject("surface");surface=new BuiltAvatar.Surface(q.get("transparency").getAsFloat(),q.get("reflectance").getAsFloat(),q.get("neon").getAsBoolean(),q.get("gloss").getAsFloat(),q.get("metalness").getAsFloat(),optionalPng(folder,n+".glow.png",q,"glow"),optionalPng(folder,n+".normal.png",q,"normal"),optionalPng(folder,n+".specular.png",q,"specular"));}
                pieces.add(new BuiltAvatar.Piece(o.get("part").getAsInt(),mesh,o.get("stock").getAsString(),texture,o.get("color").getAsInt(),new Matrix4f().set(matrix),skin,face,surface));
            }
            List<BuiltAvatar.Effect> effects=new ArrayList<>();
            if(metadata.has("effects"))for(JsonElement value:metadata.getAsJsonArray("effects")){
                var e=value.getAsJsonObject();float[] matrix=new float[16];var a=e.getAsJsonArray("matrix");for(int j=0;j<16;j++)matrix[j]=a.get(j).getAsFloat();
                effects.add(new BuiltAvatar.Effect(e.get("part").getAsInt(),new Matrix4f().set(matrix),e.get("kind").getAsString(),e.getAsJsonObject("props"),optionalPng(folder,"fx"+effects.size()+".png",e,"texture")));
            }
            return new BuiltAvatar(id,hash,metadata.get("tier").getAsString(),metadata.get("unsupported").getAsBoolean(),List.copyOf(pieces),metadata.has("r15")?R15Data.fromJson(metadata.getAsJsonObject("r15")):null,List.copyOf(effects));
        }catch(IOException|RuntimeException e){return null;}
    }
    public void save(BuiltAvatar avatar,boolean keyed,long now) throws IOException {
        boolean r15=avatar.isR15();Path folder=root.resolve("avatars/"+avatar.userId()+"/"+folderName(avatar.hash(),r15));Files.createDirectories(folder);
        var metadata=new JsonObject();metadata.addProperty("tier",avatar.tier());metadata.addProperty("unsupported",avatar.unsupported());var pieces=new JsonArray();
        if(r15)metadata.add("r15",avatar.r15().toJson());
        var written=new IdentityHashMap<BufferedImage,Integer>();
        for(int n=0;n<avatar.pieces().size();n++) {
            var p=avatar.pieces().get(n);var o=new JsonObject();o.addProperty("part",p.part());o.addProperty("stock",p.stock());o.addProperty("color",p.color());o.addProperty("mesh",p.mesh()!=null);var m=new JsonArray();for(float v:p.local().get(new float[16]))m.add(v);o.add("matrix",m);pieces.add(o);
            var shared=written.get(p.texture());
            if(shared!=null&&r15)o.addProperty("tex",shared);
            else{written.put(p.texture(),n);var png=new ByteArrayOutputStream();ImageIO.write(p.texture(),"PNG",png);write(folder.resolve(n+".png"),png.toByteArray());}
            if(p.mesh()!=null){var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){out.writeInt(p.mesh().vertices().length);out.writeInt(p.mesh().faces().length);for(var row:p.mesh().vertices())for(float v:row)out.writeFloat(v);for(var row:p.mesh().faces())for(int v:row)out.writeInt(v);}write(folder.resolve(n+".meshdata"),bytes.toByteArray());}
            if(p.face()!=null&&p.mesh()!=null){o.addProperty("face",true);var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){p.face().write(out);}write(folder.resolve(n+".face"),bytes.toByteArray());}
            if(!p.surface().plain()){
                var q=new JsonObject();var f=p.surface();q.addProperty("transparency",f.transparency());q.addProperty("reflectance",f.reflectance());q.addProperty("neon",f.neon());q.addProperty("gloss",f.gloss());q.addProperty("metalness",f.metalness());
                writePng(folder,n+".glow.png",q,"glow",f.glow());writePng(folder,n+".normal.png",q,"normal",f.normal());writePng(folder,n+".specular.png",q,"specular",f.specular());o.add("surface",q);
            }
            if(p.skin()!=null){o.addProperty("skin",true);var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){for(int i=0;i<p.skin().parts().length;i++)for(int k=0;k<4;k++){out.writeInt(p.skin().parts()[i][k]);out.writeFloat(p.skin().weights()[i][k]);}}write(folder.resolve(n+".skin"),bytes.toByteArray());}
        }
        metadata.add("pieces",pieces);
        var effects=new JsonArray();
        for(var e:avatar.effects()){var o=new JsonObject();o.addProperty("part",e.part());var m=new JsonArray();for(float v:e.local().get(new float[16]))m.add(v);o.add("matrix",m);o.addProperty("kind",e.kind());o.add("props",e.props());writePng(folder,"fx"+effects.size()+".png",o,"texture",e.texture());effects.add(o);}
        metadata.add("effects",effects);
        write(folder.resolve("avatar.json"),metadata.toString().getBytes(StandardCharsets.UTF_8));
        var latest=new JsonObject();latest.addProperty("hash",avatar.hash());latest.addProperty("fetched",now);latest.addProperty("keyed",keyed);write(folder.getParent().resolve(r15?"latest-r15"+BUILD+".json":"latest"+BUILD+".json"),latest.toString().getBytes(StandardCharsets.UTF_8));
    }
    private void writePng(Path folder,String name,JsonObject owner,String key,BufferedImage image) throws IOException {
        if(image==null)return;var png=new ByteArrayOutputStream();ImageIO.write(image,"PNG",png);write(folder.resolve(name),png.toByteArray());owner.addProperty(key,name);
    }
    private static BufferedImage optionalPng(Path folder,String name,JsonObject owner,String key) throws IOException {
        if(!owner.has(key)||owner.get(key).isJsonNull())return null;Path png=folder.resolve(name);if(Files.size(png)>AvatarHttp.MAX_BYTES)throw new IOException("Cached image too large");return AvatarPipeline.image(Files.readAllBytes(png));
    }
    public void clear() throws IOException {
        if(!root.getFileName().toString().equals("roblocraft-cache"))throw new IOException("Invalid cache root");
        if(!Files.exists(root,LinkOption.NOFOLLOW_LINKS))return;
        try(var stream=Files.walk(root)){for(Path path:stream.sorted(Comparator.reverseOrder()).toList()){if(!path.toAbsolutePath().normalize().startsWith(root))throw new IOException("Invalid cache path");Files.delete(path);}}
    }
}
