package com.roblocraft.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.roblocraft.mixin.client.BufferSourceAccess;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import java.util.IdentityHashMap;

public final class PartRenderBatch {
    public static final PartRenderBatch INSTANCE=new PartRenderBatch();
    private final IdentityHashMap<RenderType,ByteBufferBuilder> storage=new IdentityHashMap<>();
    private final IdentityHashMap<RenderType,Boolean> used=new IdentityHashMap<>();
    private final IdentityHashMap<BufferSourceAccess,Boolean> owners=new IdentityHashMap<>();
    public VertexConsumer getBuffer(MultiBufferSource buffers,RenderType type) {
        if(buffers.getClass()==MultiBufferSource.BufferSource.class&&buffers instanceof BufferSourceAccess source) {
            var fixed=source.roblocraft$fixedBuffers();
            if(!fixed.isEmpty()&&!fixed.containsKey(type)) {
                ByteBufferBuilder bytes=storage.computeIfAbsent(type,k->new ByteBufferBuilder(262144));
                fixed.put(type,bytes);owners.put(source,Boolean.TRUE);
            }
        }
        return buffers.getBuffer(type);
    }
    public void track(RenderType type){if(PartsPerformanceProbe.ENABLED)used.put(type,Boolean.TRUE);}
    public boolean contains(RenderType type){return used.containsKey(type);}
    void clear() {
        for(var owner:owners.keySet())for(var entry:storage.entrySet())owner.roblocraft$fixedBuffers().remove(entry.getKey(),entry.getValue());
        for(var bytes:storage.values())bytes.close();storage.clear();owners.clear();used.clear();
    }
}
