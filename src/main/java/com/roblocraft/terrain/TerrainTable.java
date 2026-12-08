package com.roblocraft.terrain;

public final class TerrainTable {
    public static final int SOFT=0,HARD=1,HARDSOFT=2,NONE=0,SHIFT=1,CUBIFY=2,QUANTIZE=3,BARREL=4;
    public record Face(float tiling,float detiling,float rotation){}
    public record Entry(int type,boolean cube,int deform,float value,int baseColor,Face top,Face side,Face bottom){
        public Face face(int band){return band==0?top:band==1?side:bottom;}
    }
    private static final Entry AIR=new Entry(SOFT,false,NONE,0,0,f(1,1),f(1,1),f(1,1));
    private TerrainTable(){}
    private static Face f(float tiling,float detiling){return new Face(tiling,detiling,0);}
    private static Face f(float tiling,float detiling,float rotation){return new Face(tiling,detiling,rotation);}
    private static Entry all(int type,boolean cube,int deform,float value,int color,Face face){return new Entry(type,cube,deform,value,color,face,face,face);}
    private static Entry two(int type,int deform,float value,int color,Face top,Face side){return new Entry(type,false,deform,value,color,top,side,top);}
    private static Entry three(int deform,float value,int color,Face top,Face side,Face bottom){return new Entry(SOFT,false,deform,value,color,top,side,bottom);}

    private static final Entry[] CURRENT={
        AIR,AIR,
        three(NONE,0,0xB9CA57,f(.5f,3.717f,.5f),f(.5f,5),f(.5f,2.222f)),
        three(NONE,0,0x71736F,f(.5f,1.292f),f(.5f,2.222f),f(.5f,2.222f)),
        all(HARD,false,QUANTIZE,1,0x9D9E98,f(.5f,3.134f)),
        all(HARD,true,CUBIFY,1,0x8A6149,f(.5f,1)),
        two(SOFT,NONE,0,0xECDFB8,f(.5f,3.793f),f(.5f,10)),
        all(HARD,true,CUBIFY,1,0xAC8A60,f(.5f,1)),
        all(HARDSOFT,false,SHIFT,.299f,0x939495,f(.5f,1.73f)),
        three(NONE,0,0xD8E2F0,f(.5f,6),f(.5f,6),f(.5f,6)),
        two(SOFT,NONE,0,0xFFFFFF,f(.5f,2.73f),f(.5f,3)),
        two(SOFT,NONE,0,0xAB8260,f(.5f,7.222f),f(.5f,2.222f)),
        all(SOFT,false,NONE,0,0xADA27F,f(.5f,1.3f)),
        all(HARDSOFT,false,NONE,0,0x56595E,f(.5f,1)),
        all(SOFT,false,NONE,0,0xDFCF96,f(.5f,2.79f)),
        all(SOFT,false,NONE,0,0xBA3400,f(.5f,2)),
        two(SOFT,NONE,0,0x57595E,f(.5f,2.898f),f(.5f,2.898f)),
        all(HARDSOFT,false,NONE,0,0xA7A27C,f(.5f,1)),
        two(SOFT,SHIFT,.149f,0xD8E2F0,f(.5f,3.78f),f(.5f,8)),
        three(NONE,0,0xC1DD5D,f(.5f,3.793f),f(.5f,3.71f),f(.5f,3.71f)),
        two(SOFT,NONE,0,0xDDD8D3,f(.5f,2),f(.5f,5)),
        two(SOFT,NONE,0,0xCEBD9F,f(.5f,6),f(.5f,6)),
        two(HARDSOFT,QUANTIZE,.25f,0xC8C8BE,f(.5f,1),f(.5f,6))
    };
    private static final Entry[] PRE2022={
        AIR,AIR,
        three(NONE,0,0x6A7F3F,f(.25f,4,1),f(.2f,5),f(.45f,2.2219f)),
        all(SOFT,false,SHIFT,.1f,0x3F7F6B,f(.55f,1.818f)),
        two(HARD,QUANTIZE,.5f,0x7F663F,f(.5f,1.25f),f(.4f,2.5f)),
        all(HARD,true,CUBIFY,1,0x8A563E,f(.8f,5)),
        two(SOFT,NONE,0,0x8F7E5F,f(.25f,4),f(.25f,1.818f)),
        all(HARD,true,CUBIFY,1,0x8B6D4F,f(.8f,2)),
        all(HARDSOFT,false,SHIFT,.2998f,0x666C6F,f(.55f,1.818f,.5f)),
        three(NONE,0,0x65B0EA,f(.23f,1.818f),f(.2f,1.1108f),f(.23f,1.6653f)),
        all(SOFT,false,NONE,0,0xC3C7DA,f(.2998f,3.33555703802f)),
        three(NONE,0,0x895A47,f(.5f,1.429592f,.5f),f(.2998f,2),f(.45f,3.333f)),
        all(SOFT,false,NONE,0,0x3A2E24,f(.2998f,10)),
        all(HARDSOFT,false,SHIFT,.2f,0x1E1E25,f(.55f,1.818f)),
        all(SOFT,false,NONE,0,0x665C3B,f(.2998f,3.333f,.5f)),
        all(SOFT,false,SHIFT,.1f,0xE89C4A,f(.28f,3.333f,.5f)),
        two(SOFT,NONE,0,0x737B6B,f(.25f,4.3478f),f(.2f,1.1108f)),
        two(HARDSOFT,QUANTIZE,.1499f,0x847B5A,f(.23f,4),f(.2f,1.1108f)),
        two(SOFT,SHIFT,.1499f,0x81C2E0,f(.25f,4,.1f),f(.25f,4)),
        two(SOFT,NONE,0,0x73844A,f(.25f,3.0299f,1),f(.25f,4)),
        two(SOFT,NONE,0,0xC6BDB5,f(.23f,1.818f),f(.2f,1.1108f)),
        two(SOFT,NONE,0,0xCEAD94,f(.25f,1.818f,.1f),f(.25f,2)),
        two(HARDSOFT,QUANTIZE,.25f,0x94948C,f(.46f,4),f(.46f,4))
    };

    private static final float[] VARIANT_BLEND={0,1,.1f};
    private static final float[][] BLEND_CURRENT={
        {},{},
        {.032f,.308f,.603f,.196f,.419f,.611f,.467f,.552f,.93f},
        {0,.484f,1,.398f,.738f,.75f,.446f,.792f,.532f},
        {.121f,.403f,.583f},
        {.133f,.621f,.263f},
        {-.297f,.798f,.72f,.377f,.744f,.528f},
        {.456f,.579f,.06f},
        {-.096f,.297f,.518f},
        {-.079f,.409f,.802f,.314f,.595f,.629f,.319f,.829f,.662f},
        {-.452f,.6f,1,.382f,.542f,.954f},
        {.366f,.6f,.625f,.212f,.839f,.768f},
        {.121f,.787f,.494f},
        {.25f,.516f,.347f},
        {.105f,.644f,.706f},
        {.552f,.839f,.3f},
        {.6f,1.059f,.422f,-.004f,.286f,.444f},
        {.532f,.978f,.233f},
        {.33f,.552f,.93f,-.016f,.532f,.542f},
        {.01f,.18f,.883f,.302f,.579f,.611f,.302f,.579f,.611f},
        {0,.808f,.394f,.85f,.915f,.837f},
        {.048f,.419f,.785f,.345f,.712f,.523f},
        {.532f,.696f,.504f,.345f,.712f,.523f}
    };
    private static final float[][] BLEND_PRE2022={
        {},{},
        {.0829f,1,.435f,.067f,.933f,.1998f,.05f,1.3329f,.5399f},
        {.25f,1,.12f},
        {-.05f,1,.0552f,-.05f,.9498f,.1602f},
        {.1668f,.767f,.1397f},
        {.017f,1.0499f,.3552f,.1668f,.9829f,.3947f},
        {.15f,.883f,.0001f},
        {.05f,.4f,.0798f},
        {.2669f,.967f,.3552f,.1168f,.833f,.165f,.4499f,1.1f,.3197f},
        {-.067f,.8999f,.4649f},
        {.067f,1.2f,.2849f,.05f,.6169f,.225f,-.0829f,1.1f,.4199f},
        {.1668f,.933f,.3149f},
        {.1f,1.0326f,.0402f},
        {.2669f,.933f,.195f},
        {-.067f,.85f,.2148f},
        {.3f,1.0326f,.24f,-.017f,.967f,.1096f},
        {.133f,1.167f,.2597f,-.1f,.5669f,.1998f},
        {},
        {.017f,.767f,.2898f,.133f,.75f,.1902f},
        {.1668f,1,.3251f,-.067f,.9168f,.2597f},
        {.1668f,.9168f,.3498f,0,.967f,.135f},
        {.2169f,.9829f,.12f,-.133f,1.067f,.1152f}
    };

    public static float[] variantBlend(){return VARIANT_BLEND;}
    public static float[] blend(int material,int band,boolean current){
        float[][] table=current?BLEND_CURRENT:BLEND_PRE2022;
        float[] row=material>=0&&material<table.length?table[material]:VARIANT_BLEND;
        if(row.length==0)return VARIANT_BLEND;
        int slot=row.length==3?0:row.length==6&&band==2?0:band;
        return new float[]{row[slot*3],row[slot*3+1],row[slot*3+2]};
    }

    public static Entry[] table(boolean current){return current?CURRENT:PRE2022;}
    public static Entry entry(int material,boolean current){
        Entry[] table=table(current);
        return material>=0&&material<table.length?table[material]:AIR;
    }
}
