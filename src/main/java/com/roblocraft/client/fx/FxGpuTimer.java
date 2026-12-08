package com.roblocraft.client.fx;

import org.lwjgl.opengl.*;

public final class FxGpuTimer {
    private static final int[] QUERIES=new int[8];
    private static int slot,frames;
    public static double millis=Double.NaN;
    public static void begin(){
        if(!GL.getCapabilities().OpenGL33&&!GL.getCapabilities().GL_ARB_timer_query)return;
        if(QUERIES[0]==0)for(int i=0;i<QUERIES.length;i++)QUERIES[i]=GL15.glGenQueries();
        int query=QUERIES[slot];
        if(frames>=8&&GL15.glGetQueryObjecti(query,GL15.GL_QUERY_RESULT_AVAILABLE)!=0)millis=(GL.getCapabilities().OpenGL33?GL33C.glGetQueryObjecti64(query,GL15.GL_QUERY_RESULT):ARBTimerQuery.glGetQueryObjecti64(query,GL15.GL_QUERY_RESULT))/1e6;
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED,query);
    }
    public static void end(){
        if(QUERIES[0]==0)return;
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);slot=(slot+1)%QUERIES.length;frames++;
    }
}
