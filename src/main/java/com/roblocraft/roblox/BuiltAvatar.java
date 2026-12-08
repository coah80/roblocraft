package com.roblocraft.roblox;

import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.util.List;
import org.joml.Matrix4f;

public record BuiltAvatar(long userId,String hash,String tier,boolean unsupported,List<Piece> pieces,R15Data r15,List<Effect> effects) {
    /** Per-vertex skinning of a layered clothing piece: four R15 part indices and weights per mesh vertex; its vertices are in rest rig space and the piece's part is {@link #SKINNED}. */
    public record Weights(int[][] parts,float[][] weights) {}
    /**
     * How a mesh part looks beyond its texture: Roblox Transparency and Reflectance, the Neon material (full bright, boosted color), the PBR gloss (1 - roughness) and
     * metalness of a SurfaceAppearance, an emissive-only texture drawn full bright on top, and LabPBR style normal and specular maps for shader packs.
     */
    public record Surface(float transparency,float reflectance,boolean neon,float gloss,float metalness,BufferedImage glow,BufferedImage normal,BufferedImage specular) {
        public static final Surface NONE=new Surface(0,0,false,0,0,null,null,null);
        public boolean plain(){return transparency<=0&&reflectance<=0&&!neon&&gloss<=0&&metalness<=0&&glow==null&&normal==null&&specular==null;}
    }
    /** A light or particle emitter an accessory carries, attached to a rig part: kind is the Roblox class (PointLight, SpotLight, SurfaceLight, ParticleEmitter, Fire, Smoke, Sparkles) and props its values keyed by property name. */
    public record Effect(int part,Matrix4f local,String kind,JsonObject props,BufferedImage texture) {}
    public static final int SKINNED=-1;
    public record Piece(int part,RbxMesh mesh,String stock,BufferedImage texture,int color,Matrix4f local,Weights skin,FacsRig face,Surface surface) {
        public Piece(int part,RbxMesh mesh,String stock,BufferedImage texture,int color,Matrix4f local,Weights skin) {this(part,mesh,stock,texture,color,local,skin,null,Surface.NONE);}
        public Piece(int part,RbxMesh mesh,String stock,BufferedImage texture,int color,Matrix4f local) {this(part,mesh,stock,texture,color,local,null,null,Surface.NONE);}
        public Piece withSurface(Surface surface) {return new Piece(part,mesh,stock,texture,color,local,skin,face,surface==null?Surface.NONE:surface);}
        public Piece withFace(FacsRig face) {return new Piece(part,mesh,stock,texture,color,local,skin,face,surface);}
        public Piece withMesh(RbxMesh mesh) {return new Piece(part,mesh,stock,texture,color,local,skin,face,surface);}
    }
    public BuiltAvatar(long userId,String hash,String tier,boolean unsupported,List<Piece> pieces,R15Data r15) {this(userId,hash,tier,unsupported,pieces,r15,List.of());}
    public BuiltAvatar(long userId,String hash,String tier,boolean unsupported,List<Piece> pieces) {this(userId,hash,tier,unsupported,pieces,null,List.of());}
    public boolean isR15() {return r15!=null;}
    public String status() {return (tier.equals("FULL")?"Loaded "+(isR15()?"R15":"R6")+" full":tier.equals("BASIC")?"Loaded basic":"Loaded "+(isR15()?"R15":"R6")+" partial")+(unsupported||isR15()&&!r15.skipped().isEmpty()?" - some pieces unsupported":"");}
}
