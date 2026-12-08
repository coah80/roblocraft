package com.roblocraft.f3x;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

public class F3xGeometryTest {
    @BeforeAll static void boot() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @Test void slopesLeaveTheEmptyHalfOpenAfterRotation() {
        var wedge = slices("Wedge", new Quaterniond());
        assertEquals(-.5, top(wedge, 0, .5), .1);
        assertEquals(.5, top(wedge, 0, -.5), .1);
        assertFalse(contains(wedge, 0, .5, .5));
        var corner = slices("Corner", new Quaterniond());
        assertEquals(-.5, top(corner, .5, -.5), .1);
        assertEquals(-.5, top(corner, -.5, .5), .1);
        assertTrue(contains(corner, -.5, 0, -.5));
        assertFalse(contains(corner, .5, .5, -.5));
        var turned = slices("Wedge", new Quaterniond().rotationY(Math.PI / 2));
        assertEquals(-.5, top(turned, .5, 0), .1);
        assertEquals(.5, top(turned, -.5, 0), .1);
    }

    @Test void curvedPartsAndTrussDoNotFillTheirBoundingBox() {
        var ball = slices("Ball", new Quaterniond());
        assertTrue(contains(ball, 0, 0, 0));
        assertFalse(contains(ball, .85, 0, .85));
        var cylinder = slices("Cylinder", new Quaterniond());
        assertTrue(contains(cylinder, .9, 0, 0));
        assertFalse(contains(cylinder, 0, .85, .85));
        var truss = slices("Truss", new Quaterniond());
        assertFalse(contains(truss, 0, 0, 0));
        assertTrue(contains(truss, .9, 0, .9));
    }

    @Test void shapeRaysPassThroughOpenRegionsToPartsBehind() {
        for (String shape : List.of("Truss", "Wedge", "Corner")) {
            Vec3 start = shape.equals("Truss") ? new Vec3(0, 3, 0) : new Vec3(-3, .6, .6);
            Vec3 end = shape.equals("Truss") ? new Vec3(0, -5, 0) : new Vec3(5, .6, .6);
            Vector3d behind = shape.equals("Truss") ? new Vector3d(0, -3, 0) : new Vector3d(3, 0, 0);
            assertTrue(F3xGeometry.raycast(shape, new Vector3d(), new Vector3d(2), new Quaterniond(), start, end).isEmpty(), shape);
            var hit = F3xGeometry.raycast("Normal", behind, new Vector3d(2), new Quaterniond(), start, end).orElseThrow();
            assertEquals(shape.equals("Truss") ? -2 : 2, shape.equals("Truss") ? hit.position().y : hit.position().x, 1e-9, shape);
        }
    }

    @Test void rotatedWedgeRayRetainsSlopeFaceAndWorldNormal() {
        var hit = F3xGeometry.raycast("Wedge", new Vector3d(), new Vector3d(2, 4, 2),
            new Quaterniond().rotationY(Math.PI/2), new Vec3(0, 3, 0), new Vec3(0, -3, 0)).orElseThrow();
        assertEquals(0, hit.side());
        assertEquals(0, hit.position().length(), 1e-9);
        assertEquals(2/Math.sqrt(5), hit.normal().x, 1e-7);
        assertEquals(1/Math.sqrt(5), hit.normal().y, 1e-7);
        assertEquals(0, hit.normal().z, 1e-7);
    }

    private static List<AABB> slices(String shape, Quaterniond rotation) {
        return F3xGeometry.collisionSlices(shape, new Vector3d(), new Vector3d(2), rotation);
    }

    private static boolean contains(List<AABB> slices, double x, double y, double z) {
        Vec3 p = new Vec3(x, y, z);
        return slices.stream().anyMatch(box -> box.contains(p));
    }

    private static double top(List<AABB> slices, double x, double z) {
        return slices.stream().filter(b -> b.minX <= x && b.maxX >= x && b.minZ <= z && b.maxZ >= z).mapToDouble(b -> b.maxY).max().orElseThrow();
    }
}
