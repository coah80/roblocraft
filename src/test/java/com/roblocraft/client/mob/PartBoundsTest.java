package com.roblocraft.client.mob;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import com.roblocraft.physics.Bounds;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PartBoundsTest {
    private ModelPart.Cube cube(float x,float y,float z,float w,float h,float d){return new ModelPart.Cube(0,0,x,y,z,w,h,d,0,0,0,false,64,64,EnumSet.allOf(Direction.class));}
    @Test void unionsCubesAndConvertsModelUnits(){assertEquals(new Bounds(-.5,-1,-.25,1,.5,.75),PartBounds.of(List.of(cube(-8,-16,-4,8,16,4),cube(0,0,0,16,8,12))));}
    @Test void noCubesIsGraceful(){assertNull(PartBounds.of(List.of()));}
    @Test void thinPlanesKeepTheirBounds(){assertEquals(new Bounds(0,0,0,1,1,0),PartBounds.of(List.of(cube(0,0,0,16,16,0))));}
}
