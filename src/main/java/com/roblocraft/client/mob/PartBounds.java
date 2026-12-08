package com.roblocraft.client.mob;

import com.roblocraft.physics.Bounds;
import net.minecraft.client.model.geom.ModelPart;
import java.util.List;

public final class PartBounds {
    public static Bounds of(List<ModelPart.Cube> cubes){if(cubes.isEmpty())return null;double x=Double.POSITIVE_INFINITY,y=x,z=x,a=Double.NEGATIVE_INFINITY,c=a,d=a;for(var cube:cubes){x=Math.min(x,cube.minX);y=Math.min(y,cube.minY);z=Math.min(z,cube.minZ);a=Math.max(a,cube.maxX);c=Math.max(c,cube.maxY);d=Math.max(d,cube.maxZ);}return new Bounds(x/16,y/16,z/16,a/16,c/16,d/16);}
}
