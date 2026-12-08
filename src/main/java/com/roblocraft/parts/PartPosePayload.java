package com.roblocraft.parts;

import com.roblocraft.Roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

public record PartPosePayload(List<Pose> poses,Batch batch) implements CustomPacketPayload {
    public PartPosePayload(List<Pose> poses){this(poses,null);}
    public static final class Batch {
        private static Batch[] free=new Batch[64];
        private static int available;
        private int count;
        private int[] ids=new int[600];
        private double[] xyz=new double[600*3];
        private float[] rotations=new float[600*4];
        private boolean[] sleeping=new boolean[600];
        private boolean leased;
        public final PartPosePayload payload=new PartPosePayload(List.of(),this);
        public static synchronized Batch acquire(){Batch result=available==0?new Batch():free[--available];if(available<free.length)free[available]=null;result.leased=true;result.count=0;return result;}
        public void add(PhysicsPartEntity part){
            if(count==ids.length){int capacity=ids.length*2;ids=Arrays.copyOf(ids,capacity);xyz=Arrays.copyOf(xyz,capacity*3);rotations=Arrays.copyOf(rotations,capacity*4);sleeping=Arrays.copyOf(sleeping,capacity);}
            var body=part.body;int at=count*3,q=count*4;ids[count]=part.getId();xyz[at]=body.position.x;xyz[at+1]=body.position.y;xyz[at+2]=body.position.z;rotations[q]=(float)body.orientation.x;rotations[q+1]=(float)body.orientation.y;rotations[q+2]=(float)body.orientation.z;rotations[q+3]=(float)body.orientation.w;sleeping[count]=body.sleeping;count++;
        }
        public void release(){synchronized(Batch.class){if(!leased)return;leased=false;if(available==free.length)free=Arrays.copyOf(free,free.length*2);free[available++]=this;}}
        void encode(RegistryFriendlyByteBuf buf){
            try{buf.writeVarInt(count);for(int i=0;i<count;i++){int at=i*3,q=i*4;buf.writeVarInt(ids[i]);buf.writeDouble(xyz[at]);buf.writeDouble(xyz[at+1]);buf.writeDouble(xyz[at+2]);buf.writeFloat(rotations[q]);buf.writeFloat(rotations[q+1]);buf.writeFloat(rotations[q+2]);buf.writeFloat(rotations[q+3]);buf.writeBoolean(sleeping[i]);}}finally{release();}
        }
    }
    public record Pose(
            int id,
            double x,
            double y,
            double z,
            float qx,
            float qy,
            float qz,
            float qw,
            boolean sleeping) {}

    public static final Type<PartPosePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "parts"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PartPosePayload> CODEC =
            StreamCodec.of(
                    (buf, payload) -> {
                        if(payload.batch!=null){payload.batch.encode(buf);return;}
                        buf.writeVarInt(payload.poses.size());
                        for (Pose p : payload.poses) {
                            buf.writeVarInt(p.id);
                            buf.writeDouble(p.x);
                            buf.writeDouble(p.y);
                            buf.writeDouble(p.z);
                            buf.writeFloat(p.qx);
                            buf.writeFloat(p.qy);
                            buf.writeFloat(p.qz);
                            buf.writeFloat(p.qw);
                            buf.writeBoolean(p.sleeping);
                        }
                    },
                    buf -> {
                        int count = buf.readVarInt();
                        if (count < 0 || count > PhysicsLimit.get())
                            throw new IllegalArgumentException("Invalid part count");
                        List<Pose> list = new ArrayList<>();
                        for (int i = 0; i < count; i++)
                            list.add(
                                    new Pose(
                                            buf.readVarInt(),
                                            buf.readDouble(),
                                            buf.readDouble(),
                                            buf.readDouble(),
                                            buf.readFloat(),
                                            buf.readFloat(),
                                            buf.readFloat(),
                                            buf.readFloat(),
                                            buf.readBoolean()));
                        return new PartPosePayload(list);
                    });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
