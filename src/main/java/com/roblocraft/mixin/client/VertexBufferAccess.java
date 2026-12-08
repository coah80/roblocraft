package com.roblocraft.mixin.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(VertexBuffer.class)
public interface VertexBufferAccess {
    @Accessor("vertexBufferId") int roblocraft$vertexBufferId();
}
