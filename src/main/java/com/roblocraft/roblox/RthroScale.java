package com.roblocraft.roblox;

import com.roblocraft.client.avatar.R15Rig;

/**
 * Roblox's body type and proportion scaling, from the engine's own tables (research/modern-avatar-re.md section 4): a part's factor is
 * {@code 1 + bodyType * (lerp(A, B, proportion) - 1)} with the table pair chosen by its AvatarPartScaleType, divided by the pair's value at the
 * scale the asset was authored at (Rthro Normal parts are authored at bodyType 1, proportion 0; Slender parts at 1, 1), so an Rthro part shows its authored size at
 * bodyType 1 and grows toward R15 proportions as bodyType falls to 0. Width, height, depth and head scales multiply on top.
 */
final class RthroScale {
    private static final String[] ORDER={"Head","UpperTorso","LowerTorso","LeftUpperArm","LeftLowerArm","LeftHand","RightUpperArm","RightLowerArm","RightHand","LeftUpperLeg","LeftLowerLeg","LeftFoot","RightUpperLeg","RightLowerLeg","RightFoot"};
    private static final float[][] CLASSIC_A={{.9420f,.9420f,.9420f},{1.0330f,1.3090f,1.1400f},{1.0330f,1.3090f,1.1400f},{1.1290f,1.3420f,1.1320f},{1.1290f,1.3420f,1.1320f},{1.0660f,1.1740f,1.2310f},{1.1290f,1.3420f,1.1320f},{1.1290f,1.3420f,1.1320f},{1.0660f,1.1740f,1.2310f},{1.0230f,1.5060f,1.0230f},{1.0230f,1.5060f,1.0230f},{1.0790f,1.2670f,1.1290f},{1.0230f,1.5060f,1.0230f},{1.0230f,1.5060f,1.0230f},{1.0790f,1.2670f,1.1290f}};
    private static final float[][] CLASSIC_B={{.8963f,.9420f,.8963f},{.9053f,1.2042f,1.0133f},{.9857f,1.0046f,1.0133f},{1.0036f,1.2079f,1.0062f},{1.0036f,1.2079f,1.0062f},{.9476f,1.1740f,1.0942f},{1.0036f,1.2079f,1.0062f},{1.0036f,1.2079f,1.0062f},{.9476f,1.1740f,1.0942f},{.9761f,1.4009f,.9093f},{.9761f,1.3005f,.9093f},{1.0296f,1.1333f,1.0036f},{.9761f,1.4009f,.9093f},{.9761f,1.3005f,.9093f},{1.0296f,1.1333f,1.0036f}};
    private static final float[][] PROP_A={{.6250f,.6250f,.6250f},{.9862f,1.2285f,1.0823f},{.9862f,1.2285f,1.0823f},{.8921f,1.4684f,1.0331f},{.8921f,1.4684f,1.0331f},{.7194f,1.0341f,.8326f},{.8921f,1.4684f,1.0331f},{.8921f,1.4684f,1.0331f},{.7194f,1.0341f,.8326f},{1.0225f,1.2285f,.9470f},{1.0225f,1.2285f,.9470f},{.7123f,1.0493f,1.0741f},{1.0225f,1.2285f,.9470f},{1.0225f,1.2285f,.9470f},{.7123f,1.0493f,1.0741f}};
    private static final float[][] PROP_B={{.5947f,.6250f,.5947f},{.8643f,1.1302f,.9620f},{.9410f,.9428f,.9620f},{.7929f,1.3217f,.9183f},{.7929f,1.3217f,.9183f},{.6395f,1.0341f,.7401f},{.7929f,1.3217f,.9183f},{.7929f,1.3217f,.9183f},{.6395f,1.0341f,.7401f},{.9757f,1.1428f,.8418f},{.9757f,1.0609f,.8418f},{.6796f,.9386f,.9548f},{.9757f,1.1428f,.8418f},{.9757f,1.0609f,.8418f},{.6796f,.9386f,.9548f}};

    /** One scale vector per R15Rig part (and the root); {@code types} holds each part's AvatarPartScaleType, null meaning Classic. */
    static float[][] scales(String[] types,float bodyType,float proportion,float width,float height,float depth,float head) {
        float[][] out=new float[16][];
        for(int p=0;p<16;p++){
            int row=p<R15Rig.PARTS?row(R15Rig.NAMES[p]):-1;
            if(row<0){out[p]=new float[]{width,height,depth};continue;}
            float[] f=factor(types[p],row,bodyType,proportion);
            out[p]=p==R15Rig.HEAD?new float[]{f[0]*head,f[1]*head,f[2]*head}:new float[]{f[0]*width,f[1]*height,f[2]*depth};
        }
        return out;
    }
    /** The table factor of one part: the blend at the humanoid's body type and proportion, over the blend the asset was authored at. */
    private static float[] factor(String type,int row,float bodyType,float proportion) {
        boolean rthro="ProportionsNormal".equals(type)||"ProportionsSlender".equals(type);
        float[] a=rthro?PROP_A[row]:CLASSIC_A[row],b=rthro?PROP_B[row]:CLASSIC_B[row];
        float[] f=new float[3];
        for(int k=0;k<3;k++){float blend=a[k]+(b[k]-a[k])*proportion;f[k]=1+bodyType*(blend-1);}
        if("ProportionsNormal".equals(type))for(int k=0;k<3;k++)f[k]/=a[k];
        else if("ProportionsSlender".equals(type))for(int k=0;k<3;k++)f[k]/=b[k];
        return f;
    }
    /**
     * Humanoid:GetAccessoryHandleScale: the body or head scale times the handle's own relative basis (the part's table value at the scale the handle was authored at: an Rthro Normal handle
     * is divided by the Normal table, a Slender one by the Slender table, a Classic one by 1) times the body part's table factor at the humanoid's body type and proportion (no authoring normalisation).
     * The basis call is {@code FUN_144f141f0(part, 0, 0, type, type)}, whose divisor test {@code param_6 != 1 && (divisor = 1, param_6 == 2)} leaves the Normal table value in place for type 1.
     */
    static float[] accessory(int part,String partType,String handleType,float bodyType,float proportion,float width,float height,float depth,float head) {
        int row=row(R15Rig.NAMES[part]);float[] base=part==R15Rig.HEAD?new float[]{head,head,head}:new float[]{width,height,depth};
        if(row<0)return base;
        boolean rthro="ProportionsNormal".equals(partType)||"ProportionsSlender".equals(partType);
        float[] a=rthro?PROP_A[row]:CLASSIC_A[row],b=rthro?PROP_B[row]:CLASSIC_B[row];float[] out=new float[3];
        for(int k=0;k<3;k++){
            float blend=a[k]+(b[k]-a[k])*proportion,table=1+bodyType*(blend-1),basis=basis(handleType,row,k);
            out[k]=base[k]*basis*table;
        }
        return out;
    }
    private static float basis(String handleType,int row,int axis){return "ProportionsSlender".equals(handleType)?1/PROP_B[row][axis]:"ProportionsNormal".equals(handleType)?1/PROP_A[row][axis]:1;}
    /** An R6 accessory's handle scale on the head: R6 parts are Classic at body type 0 (table factor 1), so only the handle's own basis applies; every other R6 part is not in the tables. */
    static float[] r6Head(String handleType){return new float[]{basis(handleType,0,0),basis(handleType,0,1),basis(handleType,0,2)};}
    private static int row(String name){for(int i=0;i<ORDER.length;i++)if(ORDER[i].equals(name))return i;return -1;}
}
