package com.roblocraft.avatar;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

public record AvatarStatePayload(UUID player,int state,float speed,float vertical,float vx,float vz,float yaw,int avatar,String emote,float[] poses,boolean flying,float pitch,float tiltX,float tiltY,float tiltZ,float tiltW,float[] samples) implements CustomPacketPayload {
    /** Floats per humanoid step sample: state type, run, climb and swim speed, head vertical velocity, moving flag. */
    public static final int SAMPLE_STRIDE=6,MAX_SAMPLES=24;
    public AvatarStatePayload(UUID player,int state,float speed,float vertical,float vx,float vz,float yaw,int avatar,String emote,float[] poses,boolean flying,float pitch,float tiltX,float tiltY,float tiltZ,float tiltW) {
        this(player,state,speed,vertical,vx,vz,yaw,avatar,emote,poses,flying,pitch,tiltX,tiltY,tiltZ,tiltW,new float[0]);
    }
    public AvatarStatePayload(UUID player,int state,float speed,float vertical,float vx,float vz,float yaw,int avatar,String emote,float[] poses) {
        this(player,state,speed,vertical,vx,vz,yaw,avatar,emote,poses,false,0,0,0,0,1);
    }
    public AvatarStatePayload(UUID player,int state,float speed,float vertical,float vx,float vz,float yaw,int avatar,String emote,float[] poses,boolean flying,float pitch) {
        this(player,state,speed,vertical,vx,vz,yaw,avatar,emote,poses,flying,pitch,0,0,0,1);
    }
    /** 15 R15 part matrices, the larger of the two rigs. */
    public static final int MAX_POSES=15*16;
    public static final Type<AvatarStatePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"avatar_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf,AvatarStatePayload> CODEC=StreamCodec.of((b,p)->{
        b.writeUUID(p.player);b.writeVarInt(p.state);b.writeFloat(p.speed);b.writeFloat(p.vertical);b.writeFloat(p.vx);b.writeFloat(p.vz);b.writeFloat(p.yaw);b.writeInt(p.avatar);b.writeUtf(p.emote,64);
        b.writeVarInt(p.poses.length);for(float f:p.poses) b.writeFloat(f);
        b.writeBoolean(p.flying);b.writeFloat(p.pitch);b.writeFloat(p.tiltX);b.writeFloat(p.tiltY);b.writeFloat(p.tiltZ);b.writeFloat(p.tiltW);
        b.writeVarInt(p.samples.length);for(float f:p.samples) b.writeFloat(f);
    },b->{
        UUID id=b.readUUID();int state=b.readVarInt();float speed=b.readFloat(),vertical=b.readFloat(),vx=b.readFloat(),vz=b.readFloat(),yaw=b.readFloat();int avatar=b.readInt();String emote=b.readUtf(64);
        int count=b.readVarInt();if(count<0||count>MAX_POSES)throw new IllegalArgumentException("Invalid pose count");float[] poses=new float[count];for(int i=0;i<count;i++)poses[i]=b.readFloat();boolean flying=b.readBoolean();float pitch=b.readFloat(),tx=b.readFloat(),ty=b.readFloat(),tz=b.readFloat(),tw=b.readFloat();
        int sampleCount=b.readVarInt();if(sampleCount<0||sampleCount>MAX_SAMPLES*SAMPLE_STRIDE||sampleCount%SAMPLE_STRIDE!=0)throw new IllegalArgumentException("Invalid sample count");float[] samples=new float[sampleCount];for(int i=0;i<sampleCount;i++)samples[i]=b.readFloat();
        return new AvatarStatePayload(id,state,speed,vertical,vx,vz,yaw,avatar,emote,poses,flying,pitch,tx,ty,tz,tw,samples);
    });
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
