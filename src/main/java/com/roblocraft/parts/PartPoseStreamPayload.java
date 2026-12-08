package com.roblocraft.parts;

import com.roblocraft.Roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;

public record PartPoseStreamPayload(Frame frame) implements CustomPacketPayload {
    public static final int VERSION = 2;
    public static final double UNIT = 1024.0;
    private static final int POSITION_LIMIT = 8_388_607;
    private static final float QUATERNION_RANGE = (float) Math.sqrt(.5);
    public static final Type<PartPoseStreamPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "parts2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PartPoseStreamPayload> CODEC = StreamCodec.of((buf, payload) -> payload.frame.write(buf), buf -> Frame.read(buf).payload);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static final class Frame {
        private static Frame[] free = new Frame[32];
        private static int available;
        public int tick, baseX, baseY, baseZ;
        public int movingCount, restCount;
        public int[] movingIds = new int[256], movingX = new int[256], movingY = new int[256], movingZ = new int[256], movingRotation = new int[256];
        public int[] restIds = new int[16];
        public byte[] restFlags = new byte[16];
        public double[] restPosition = new double[48];
        public float[] restRotation = new float[64];
        private boolean pooled;
        private long[] sortOrder=new long[0];
        public final PartPoseStreamPayload payload = new PartPoseStreamPayload(this);

        public static synchronized Frame acquire() {
            Frame frame = available == 0 ? new Frame() : free[--available];
            free[available] = null;
            frame.pooled = true;
            frame.movingCount = frame.restCount = 0;
            return frame;
        }

        public void release() {
            synchronized (Frame.class) {
                if (!pooled) return;
                pooled = false;
                if (available == free.length) return;
                free[available++] = this;
            }
        }

        public boolean addMoving(int id, double x, double y, double z, double qx, double qy, double qz, double qw) {
            long dx = Math.round((x - baseX) * UNIT), dy = Math.round((y - baseY) * UNIT), dz = Math.round((z - baseZ) * UNIT);
            if (Math.abs(dx) > POSITION_LIMIT || Math.abs(dy) > POSITION_LIMIT || Math.abs(dz) > POSITION_LIMIT) return false;
            if (movingCount == movingIds.length) {
                int capacity = movingCount * 2;
                movingIds = Arrays.copyOf(movingIds, capacity);
                movingX = Arrays.copyOf(movingX, capacity);
                movingY = Arrays.copyOf(movingY, capacity);
                movingZ = Arrays.copyOf(movingZ, capacity);
                movingRotation = Arrays.copyOf(movingRotation, capacity);
            }
            int at = movingCount++;
            movingIds[at] = id;
            movingX[at] = (int) dx;
            movingY[at] = (int) dy;
            movingZ[at] = (int) dz;
            movingRotation[at] = packRotation((float) qx, (float) qy, (float) qz, (float) qw);
            return true;
        }

        public void addRest(int id, double x, double y, double z, double qx, double qy, double qz, double qw, boolean sleeping) {
            if (restCount == restIds.length) {
                int capacity = restCount * 2;
                restIds = Arrays.copyOf(restIds, capacity);
                restFlags = Arrays.copyOf(restFlags, capacity);
                restPosition = Arrays.copyOf(restPosition, capacity * 3);
                restRotation = Arrays.copyOf(restRotation, capacity * 4);
            }
            int at = restCount++;
            restIds[at] = id;
            restFlags[at] = (byte) (sleeping ? 1 : 0);
            restPosition[at * 3] = x;
            restPosition[at * 3 + 1] = y;
            restPosition[at * 3 + 2] = z;
            restRotation[at * 4] = (float) qx;
            restRotation[at * 4 + 1] = (float) qy;
            restRotation[at * 4 + 2] = (float) qz;
            restRotation[at * 4 + 3] = (float) qw;
        }

        public void sort() {
            sortMoving();
            sortRest();
        }

        private void sortMoving() {
            if (movingCount < 2) return;
            boolean sorted = true;
            for (int i = 1; i < movingCount && sorted; i++) sorted = movingIds[i - 1] < movingIds[i];
            if (sorted) return;
            if(sortOrder.length<movingCount)sortOrder=new long[Math.max(movingCount,sortOrder.length*2)];
            long[] order=sortOrder;
            for (int i = 0; i < movingCount; i++) order[i] = (long) movingIds[i] << 32 | i;
            Arrays.sort(order,0,movingCount);
            for (int i = 0; i < movingCount; i++) {
                if((int)order[i]==i)continue;
                int id=movingIds[i],x=movingX[i],y=movingY[i],z=movingZ[i],rotation=movingRotation[i],at=i;
                while((int)order[at]!=i){int from=(int)order[at];movingIds[at]=movingIds[from];movingX[at]=movingX[from];movingY[at]=movingY[from];movingZ[at]=movingZ[from];movingRotation[at]=movingRotation[from];order[at]=at;at=from;}
                movingIds[at]=id;movingX[at]=x;movingY[at]=y;movingZ[at]=z;movingRotation[at]=rotation;order[at]=at;
            }
        }

        private void sortRest() {
            if (restCount < 2) return;
            boolean sorted = true;
            for (int i = 1; i < restCount && sorted; i++) sorted = restIds[i - 1] < restIds[i];
            if (sorted) return;
            if(sortOrder.length<restCount)sortOrder=new long[Math.max(restCount,sortOrder.length*2)];
            long[] order=sortOrder;
            for (int i = 0; i < restCount; i++) order[i] = (long) restIds[i] << 32 | i;
            Arrays.sort(order,0,restCount);
            for (int i = 0; i < restCount; i++) {
                if((int)order[i]==i)continue;
                int id=restIds[i],at=i;byte flag=restFlags[i];
                double x=restPosition[i*3],y=restPosition[i*3+1],z=restPosition[i*3+2];
                float qx=restRotation[i*4],qy=restRotation[i*4+1],qz=restRotation[i*4+2],qw=restRotation[i*4+3];
                while((int)order[at]!=i){int from=(int)order[at];restIds[at]=restIds[from];restFlags[at]=restFlags[from];System.arraycopy(restPosition,from*3,restPosition,at*3,3);System.arraycopy(restRotation,from*4,restRotation,at*4,4);order[at]=at;at=from;}
                restIds[at]=id;restFlags[at]=flag;restPosition[at*3]=x;restPosition[at*3+1]=y;restPosition[at*3+2]=z;restRotation[at*4]=qx;restRotation[at*4+1]=qy;restRotation[at*4+2]=qz;restRotation[at*4+3]=qw;order[at]=at;
            }
        }

        void write(RegistryFriendlyByteBuf buf) {
            try {
                buf.writeByte(VERSION);
                buf.writeVarInt(tick);
                buf.writeInt(baseX);
                buf.writeInt(baseY);
                buf.writeInt(baseZ);
                buf.writeVarInt(movingCount);
                buf.writeVarInt(restCount);
                int previous = 0;
                for (int i = 0; i < movingCount; i++) {
                    buf.writeVarInt(movingIds[i] - previous);
                    previous = movingIds[i];
                    writeTriple(buf, movingX[i]);
                    writeTriple(buf, movingY[i]);
                    writeTriple(buf, movingZ[i]);
                    buf.writeInt(movingRotation[i]);
                }
                previous = 0;
                for (int i = 0; i < restCount; i++) {
                    buf.writeVarInt(restIds[i] - previous);
                    previous = restIds[i];
                    buf.writeByte(restFlags[i]);
                    buf.writeDouble(restPosition[i * 3]);
                    buf.writeDouble(restPosition[i * 3 + 1]);
                    buf.writeDouble(restPosition[i * 3 + 2]);
                    buf.writeFloat(restRotation[i * 4]);
                    buf.writeFloat(restRotation[i * 4 + 1]);
                    buf.writeFloat(restRotation[i * 4 + 2]);
                    buf.writeFloat(restRotation[i * 4 + 3]);
                }
            } finally {
                release();
            }
        }

        static Frame read(RegistryFriendlyByteBuf buf) {
            int version = buf.readUnsignedByte();
            if (version != VERSION) throw new IllegalArgumentException("Unsupported part pose protocol " + version + ", expected " + VERSION);
            Frame frame=acquire();
            try{
            frame.tick = buf.readVarInt();
            frame.baseX = buf.readInt();
            frame.baseY = buf.readInt();
            frame.baseZ = buf.readInt();
            int moving = buf.readVarInt(), rest = buf.readVarInt();
            int limit = PhysicsLimit.MAX + 64;
            if (moving < 0 || rest < 0 || moving > limit || rest > limit) throw new IllegalArgumentException("Invalid part count");
            if(frame.movingIds.length<moving){frame.movingIds=new int[moving];frame.movingX=new int[moving];frame.movingY=new int[moving];frame.movingZ=new int[moving];frame.movingRotation=new int[moving];}
            frame.movingCount = moving;
            int previous = 0;
            for (int i = 0; i < moving; i++) {
                previous += buf.readVarInt();
                frame.movingIds[i] = previous;
                frame.movingX[i] = readTriple(buf);
                frame.movingY[i] = readTriple(buf);
                frame.movingZ[i] = readTriple(buf);
                frame.movingRotation[i] = buf.readInt();
            }
            if(frame.restIds.length<rest){frame.restIds=new int[rest];frame.restFlags=new byte[rest];frame.restPosition=new double[rest*3];frame.restRotation=new float[rest*4];}
            frame.restCount = rest;
            previous = 0;
            for (int i = 0; i < rest; i++) {
                previous += buf.readVarInt();
                frame.restIds[i] = previous;
                frame.restFlags[i] = buf.readByte();
                frame.restPosition[i * 3] = buf.readDouble();
                frame.restPosition[i * 3 + 1] = buf.readDouble();
                frame.restPosition[i * 3 + 2] = buf.readDouble();
                frame.restRotation[i * 4] = buf.readFloat();
                frame.restRotation[i * 4 + 1] = buf.readFloat();
                frame.restRotation[i * 4 + 2] = buf.readFloat();
                frame.restRotation[i * 4 + 3] = buf.readFloat();
            }
            return frame;
            }catch(RuntimeException|Error failure){frame.release();throw failure;}
        }

        private static void writeTriple(RegistryFriendlyByteBuf buf, int value) {
            buf.writeByte(value >> 16);
            buf.writeByte(value >> 8);
            buf.writeByte(value);
        }

        private static int readTriple(RegistryFriendlyByteBuf buf) {
            int high = buf.readByte(), middle = buf.readUnsignedByte(), low = buf.readUnsignedByte();
            return high << 16 | middle << 8 | low;
        }
    }

    public static int packRotation(float x, float y, float z, float w) {
        float length = (float) Math.sqrt(x * x + y * y + z * z + w * w);
        if (!(length > 1e-9f)) return unitPacked();
        x/=length;y/=length;z/=length;w/=length;
        int largest = 0;
        float best=Math.abs(x);
        if(Math.abs(y)>best){largest=1;best=Math.abs(y);}
        if(Math.abs(z)>best){largest=2;best=Math.abs(z);}
        if(Math.abs(w)>best)largest=3;
        float sign=(largest==0?x:largest==1?y:largest==2?z:w)<0?-1:1;
        int packed = largest << 30, shift = 20;
        for (int i = 0; i < 4; i++) {
            if (i == largest) continue;
            float value=i==0?x:i==1?y:i==2?z:w;
            float scaled = Math.clamp(value * sign / QUATERNION_RANGE * .5f + .5f, 0f, 1f);
            packed |= Math.round(scaled * 1023f) << shift;
            shift -= 10;
        }
        return packed;
    }

    private static int unitPacked() {
        return 3 << 30 | 512 << 20 | 512 << 10 | 512;
    }

    public static void unpackRotation(int packed, float[] out) {
        int largest = packed >>> 30;
        float sum = 0;
        int shift = 20;
        for (int i = 0; i < 4; i++) {
            if (i == largest) continue;
            float value = ((packed >> shift & 1023) / 1023f - .5f) * 2f * QUATERNION_RANGE;
            out[i] = value;
            sum += value * value;
            shift -= 10;
        }
        out[largest] = (float) Math.sqrt(Math.max(0f, 1f - sum));
    }
}
