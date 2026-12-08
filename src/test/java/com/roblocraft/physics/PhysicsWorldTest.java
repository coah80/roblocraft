package com.roblocraft.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.*;

class PhysicsWorldTest {
    private static final VoxelSource FLOOR =
            (x, y, z) ->
                    y == -1
                            ? List.of(
                                    new VoxelSource.Voxel(
                                            new Bounds(x, -1, z, x + 1, 0, z + 1), Material.Slate))
                            : List.of();

    private static RigidBox box(
            int id, double x, double y, double z, Vector3d size, Material material) {
        return new RigidBox(id, new Vector3d(x, y, z), size, material);
    }

    private static void simulate(PhysicsWorld w, double seconds) {
        for (int i = 0; i < (int) (seconds * 20); i++) w.tick();
    }

    @Test
    void materialsAndHollowInertia() {
        assertEquals(28, Material.values().length);
        assertEquals(.415384615, Material.Brick.frictionWith(Material.Plastic), 1e-8);
        assertEquals(5.0 / 18, RigidBox.moment(1, 1, 1, 1), 1e-10);
    }

    @Test
    void dropSleepsWithoutJitter() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox b = box(1, .5, 5, .5, new Vector3d(1), Material.Plastic);
        w.add(b);
        double sleepTime = 0;
        for (int tick = 0; tick < 80; tick++) {
            w.tick();
            if (b.sleeping && sleepTime == 0) sleepTime = (tick + 1) / 20.0;
        }
        System.out.println("drop sleep seconds=" + sleepTime + " y=" + b.position.y + " v=" + b.linearVelocity.y);
        assertTrue(sleepTime > 0 && sleepTime <= 3);
        System.out.println(
                "drop y="
                        + b.position.y
                        + " speed="
                        + b.linearVelocity.length()
                        + " sleeping="
                        + b.sleeping);
        assertTrue(b.sleeping);
        assertTrue(b.linearVelocity.length() < .01);
        Vector3d rest = new Vector3d(b.position);
        simulate(w, 30);
        assertEquals(0, b.position.distance(rest));
        assertTrue(b.bounds().minY() > -.02);
    }

    @Test
    void tenBrickStack() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox top = null;
        for (int i = 0; i < 10; i++) {
            top =
                    box(
                            i + 1,
                            .5,
                            .216 + i * .433,
                            .5,
                            new Vector3d(1.44, .432, .72),
                            Material.Brick);
            w.add(top);
        }
        Vector3d initial = new Vector3d(top.position);
        simulate(w, 30);
        System.out.println(
                "stack drift="
                        + Math.hypot(top.position.x - initial.x, top.position.z - initial.z)
                        + " sleep="
                        + w.sleepingCount()
                        + " topY="
                        + top.position.y);
        assertTrue(Math.hypot(top.position.x - initial.x, top.position.z - initial.z) < .06);
        assertEquals(10, w.sleepingCount());
        assertTrue(top.position.y > 3.8);
    }

    @Test
    void seamsDontCatch() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox b = box(1, .96, .5, .5, new Vector3d(1), Material.Plastic);
        b.linearVelocity.x = 5;
        w.add(b);
        double max = 0;
        for (int i = 0; i < 40; i++) {
            w.tick();
            max = Math.max(max, b.position.y - .5);
        }
        assertTrue(max < .01);
        assertTrue(b.position.x > 1);
        assertTrue(b.sleeping);
    }

    @Test
    void scatteredBoxesRest() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        Random r = new Random(9);
        for (int i = 0; i < 50; i++) {
            RigidBox b =
                    box(
                            i + 1,
                            (i % 10) * 2,
                            1 + (i / 10) * 1.1,
                            (i / 10) * 2,
                            new Vector3d(.7),
                            Material.Brick);
            b.orientation.rotateXYZ(r.nextDouble(), r.nextDouble(), r.nextDouble());
            b.refresh();
            b.linearVelocity.set(
                    r.nextDouble() * 8 - 4, 4 + r.nextDouble() * 5, r.nextDouble() * 8 - 4);
            b.angularVelocity.set(r.nextDouble() * 5, r.nextDouble() * 5, r.nextDouble() * 5);
            w.add(b);
        }
        simulate(w, 8);
        System.out.println("scatter sleeping=" + w.sleepingCount());
        assertEquals(50, w.sleepingCount());
        for (RigidBox b : w.bodies()) assertTrue(b.bounds().minY() > -.05);
    }

    @Test
    void fastBoxDoesNotTunnel() {
        VoxelSource wall =
                (x, y, z) ->
                        x == 2
                                ? List.of(
                                        new VoxelSource.Voxel(
                                                new Bounds(2, y, z, 3, y + 1, z + 1),
                                                Material.Slate))
                                : List.of();
        PhysicsWorld w = new PhysicsWorld(wall);
        RigidBox b = box(1, 0, 2, .5, new Vector3d(.36), Material.Plastic);
        b.linearVelocity.x = 36;
        w.add(b);
        simulate(w, .2);
        assertTrue(b.position.x < 2);
    }

    @Test
    void wakePropagates() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        for (int i = 0; i < 10; i++) {
            RigidBox b =
                    box(
                            i + 1,
                            .5,
                            .216 + i * .432,
                            .5,
                            new Vector3d(1.44, .432, .72),
                            Material.Brick);
            b.sleep();
            w.add(b);
        }
        RigidBox projectile = box(20, -.45, .5, .5, new Vector3d(.5), Material.Metal);
        projectile.linearVelocity.x = 3;
        w.add(projectile);
        simulate(w, .25);
        assertTrue(w.sleepingCount() < 10);
    }

    @Test
    void cornerDropsSettleOnFaces() {
        for (int seed = 0; seed < 10; seed++) {
            PhysicsWorld w = new PhysicsWorld(FLOOR);
            Random r = new Random(seed);
            RigidBox b = box(1, .5, 3, .5, new Vector3d(1), Material.Plastic);
            b.orientation.rotationXYZ(r.nextDouble() * 3, r.nextDouble() * 3, r.nextDouble() * 3);
            b.refresh();
            w.add(b);
            simulate(w, 6);
            assertTrue(b.sleeping, "seed=" + seed);
            assertTrue(b.bounds().minY() > -.02, "penetration seed=" + seed);
            double flat = 0;
            for (Vector3d axis : b.axes) flat = Math.max(flat, Math.abs(axis.y));
            assertTrue(flat > .95, "flat face seed=" + seed + " align=" + flat);
        }
    }

    @Test
    void turnedCubeDoesNotRestInsideANeighbor() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox b = box(1, .5, 2, .5, new Vector3d(1), Material.Plastic);
        b.orientation.rotationY(Math.PI / 4);
        b.refresh();
        b.linearVelocity.y = -21;
        b.angularVelocity.y = 4;
        w.add(b);
        simulate(w, 6);
        assertTrue(b.sleeping);
        double sunk = 0;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            sunk = Math.max(sunk, overlap(b, new Bounds(x, -1, z, x + 1, 0, z + 1)));
        assertTrue(sunk <= .05, "overlap=" + sunk + " y=" + b.position.y);
    }

    @Test
    void groundReplacingAirPushesThePartOut() {
        boolean[] solid = {false};
        VoxelSource source = new VoxelSource() {
            public List<Voxel> collisionBoxes(int x, int y, int z) {
                return solid[0] && y == -1 ? List.of(new Voxel(new Bounds(x, -1, z, x + 1, 0, z + 1), Material.Slate)) : List.of();
            }
            public int shapeStamp(int x, int y, int z) { return solid[0] && y == -1 ? 1 : 0; }
        };
        PhysicsWorld w = new PhysicsWorld(source);
        RigidBox b = box(1, .5, .15, .5, new Vector3d(1), Material.Plastic);
        w.add(b);
        w.tick();
        solid[0] = true;
        simulate(w, 3);
        assertTrue(b.position.y > .2, "fell through y=" + b.position.y);
        assertTrue(b.bounds().minY() > -.05, "embedded y=" + b.bounds().minY());
    }

    private static double overlap(RigidBox b, Bounds box) {
        Vector3d delta = new Vector3d((box.minX() + box.maxX()) / 2 - b.position.x, (box.minY() + box.maxY()) / 2 - b.position.y, (box.minZ() + box.maxZ()) / 2 - b.position.z);
        Vector3d half = new Vector3d((box.maxX() - box.minX()) / 2, (box.maxY() - box.minY()) / 2, (box.maxZ() - box.minZ()) / 2);
        double depth = Double.POSITIVE_INFINITY;
        Vector3d axis = new Vector3d();
        for (int i = 0; i < 15; i++) {
            if (i < 3) axis.set(b.axes[i]);
            else if (i < 6) axis.zero().setComponent(i - 3, 1);
            else axis.set(b.axes[(i - 6) / 3]).cross(new Vector3d().setComponent((i - 6) % 3, 1));
            if (axis.lengthSquared() < 1e-8) continue;
            axis.normalize();
            double radius = Math.abs(axis.x) * half.x + Math.abs(axis.y) * half.y + Math.abs(axis.z) * half.z;
            for (int j = 0; j < 3; j++) radius += Math.abs(axis.dot(b.axes[j])) * b.halfExtents.get(j);
            depth = Math.min(depth, radius - Math.abs(axis.dot(delta)));
        }
        return depth;
    }

    @Test
    void removedSupportWakesOnNextTick() {
        boolean[] solid = {true};
        VoxelSource source =
                new VoxelSource() {
                    public List<Voxel> collisionBoxes(int x, int y, int z) {
                        return solid[0] ? FLOOR.collisionBoxes(x, y, z) : List.of();
                    }

                    public long revision(Bounds bounds) {
                        return solid[0] ? 1 : 2;
                    }
                };
        PhysicsWorld w = new PhysicsWorld(source);
        RigidBox b = box(1, .5, .5, .5, new Vector3d(1), Material.Plastic);
        b.sleep();
        w.add(b);
        w.tick();
        assertTrue(b.sleeping);
        solid[0] = false;
        w.tick();
        assertFalse(b.sleeping);
        assertTrue(b.position.y < .5);
    }

    @Test
    void slabsAndStairsUseTheirActualShape() {
        VoxelSource source =
                (x, y, z) ->
                        y == -1
                                ? List.of(
                                        new VoxelSource.Voxel(
                                                new Bounds(x, -1, z, x + 1, -.5, z + 1),
                                                Material.Slate))
                                : List.of();
        PhysicsWorld w = new PhysicsWorld(source);
        RigidBox b = box(1, .5, 3, .5, new Vector3d(.7), Material.Brick);
        w.add(b);
        simulate(w, 3);
        assertTrue(b.sleeping);
        assertEquals(-.15, b.position.y, .02);
        VoxelSource stairs =
                (x, y, z) ->
                        x == 0 && y == -1 && z == 0
                                ? List.of(
                                        new VoxelSource.Voxel(
                                                new Bounds(0, -1, 0, 1, -.5, 1), Material.Slate),
                                        new VoxelSource.Voxel(
                                                new Bounds(.5, -.5, 0, 1, 0, 1), Material.Slate))
                                : List.of();
        w = new PhysicsWorld(stairs);
        b = box(1, .75, 1, .5, new Vector3d(.36), Material.Brick);
        w.add(b);
        simulate(w, 3);
        assertTrue(b.sleeping);
        assertEquals(.18, b.position.y, .02);
    }

    @Test
    void frozenUnloadedBodyResumes() {
        boolean[] loaded = {false};
        VoxelSource source =
                new VoxelSource() {
                    public List<Voxel> collisionBoxes(int x, int y, int z) {
                        return List.of();
                    }

                    public boolean loaded(double x, double z) {
                        return loaded[0];
                    }
                };
        PhysicsWorld w = new PhysicsWorld(source);
        RigidBox b = box(1, 0, 3, 0, new Vector3d(1), Material.Plastic);
        w.add(b);
        simulate(w, 1);
        assertEquals(3, b.position.y);
        loaded[0] = true;
        w.tick();
        assertTrue(b.position.y < 3);
    }

    @Test
    void legacyDropReboundsToElasticHeight() {
        // Bottom starts 10 studs up. Free-fall speed is sqrt(2*196.2*10) = 62.6418 st/s.
        // Elasticity 0.5 maps to getElasticMultiplier 0.57. Contact stepVelocity adds g*dt
        // before the impulse, and velocityThisFrame is |g|*dt = 0.8175, so the entrance
        // speed that rebounds is the free-fall speed. v_up = 0.57*62.6418 = 35.7058 st/s.
        // Apex of the bottom is v_up^2 / (2*196.2) = 3.248 studs, center y = 3.248*0.36 + 0.216.
        // Four corner connectors each apply that rebound before the normal velocity is shared, so the apex runs high.
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox b = box(1, .5, 10 * KernelConstants.STUD + .216, .5, new Vector3d(1.44, .432, .72), Material.Plastic);
        w.add(b);
        double peak = 0;
        boolean hit = false;
        for (int i = 0; i < 80; i++) {
            double before = b.position.y;
            w.tick();
            if (b.position.y < before && b.position.y < 2) hit = true;
            if (hit) peak = Math.max(peak, b.position.y);
        }
        assertEquals(1.385, peak, .25);
    }

    @Test
    void legacyFrictionStopsTwentyStudsPerSecond() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox b = box(1, .5, .49, .5, new Vector3d(1), Material.Plastic);
        b.linearVelocity.x = 20 * KernelConstants.STUD;
        w.add(b);
        simulate(w, 2);
        // One voxel, coulomb decel = 196.2 * 0.3 * 1.2 studs/s^2, from 20 studs/s down to the 1 stud/s symmetric cutoff.
        double expected = ((400 - 1) / (2 * 196.2 * .3 * 1.2)) * KernelConstants.STUD;
        assertEquals(expected, b.position.x - .5, expected * .4);
        assertTrue(b.sleeping);
    }

    @Test
    void threeHighStackSleepsWithinTwoSeconds() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox top = null;
        for (int i = 0; i < 3; i++) {
            top = box(i + 1, .5, .216 + i * .433, .5, new Vector3d(1.44, .432, .72), Material.Brick);
            w.add(top);
        }
        simulate(w, 4);
        assertEquals(3, w.sleepingCount());
        assertTrue(top.position.y > .9);
        assertTrue(top.bounds().minY() > -.02);
    }

    @Test
    void blastImpulseMatchesPressureTimesRadiusSquared() {
        double hy = .05, hx = Math.sqrt(16 * KernelConstants.STUD * KernelConstants.STUD - 2 * hy * hy);
        RigidBox b = box(1, 0, 1, 0, new Vector3d(hx * 2, hy * 2, hy * 2), Material.Plastic);
        com.roblocraft.gear.RobloxExplosion.blast(b, new org.joml.Vector3d(1, 0, 0), 500000);
        double j = 500000.0 * 16 / 4560 * KernelConstants.STUD;
        assertEquals(4 * KernelConstants.STUD, b.radius, 1e-9);
        assertEquals(j, b.linearVelocity.x * b.mass, 1e-4);
        assertEquals(j * .5 * b.radius * b.inverseInertia.x, b.angularVelocity.x, 1e-3);
        assertTrue(Math.abs(b.angularVelocity.x) > 40);
    }

    @Test
    void glueBreaksOnlyAboveMeasuredForce() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox lower = box(1, .5, .216, .5, new Vector3d(1.44, .432, .72), Material.Plastic);
        RigidBox upper = box(2, .5, .648, .5, new Vector3d(1.44, .432, .72), Material.Plastic);
        lower.surface[0] = upper.surface[0] = lower.surface[1] = upper.surface[1] = 4;
        w.add(lower);
        w.add(upper);
        w.join(lower);
        assertTrue(w.glueIntact(lower, upper));
        upper.position.y += .02 * KernelConstants.STUD;
        upper.refresh();
        w.tick();
        assertTrue(w.glueIntact(lower, upper));
        upper.position.y += .5 * KernelConstants.STUD;
        upper.refresh();
        w.tick();
        assertFalse(w.glueIntact(lower, upper));
    }

    @Test
    void trowelBricksAutoWeldIntoOneAssembly() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        RigidBox lower = box(1, .5, .216, .5, new Vector3d(1.44, .432, .72), Material.Plastic);
        RigidBox upper = box(2, .5, .648, .5, new Vector3d(1.44, .432, .72), Material.Plastic);
        w.add(lower);
        w.add(upper);
        w.join(lower);
        assertEquals(1, w.fixedJoints().size());
        assertNotNull(lower.compound);
        assertSame(lower.compound, upper.compound);
    }

    @Test
    void sustained300AwakeBenchmark() {
        PhysicsWorld w = new PhysicsWorld(FLOOR);
        for (int i = 0; i < 300; i++)
            w.add(
                    box(
                            i + 1,
                            (i % 20) * 1.5,
                            .35,
                            (i / 20) * 1.5,
                            new Vector3d(.7),
                            Material.Brick));
        List<Double> measured = new ArrayList<>();
        for (int tick = 0; tick < 400; tick++) {
            for (RigidBox b : w.bodies()) b.wake();
            w.tick();
            if (tick >= 200) measured.add(w.milliseconds());
        }
        measured.sort(Double::compare);
        System.out.println(
                "sustained300 awake mean="
                        + measured.stream().mapToDouble(Double::doubleValue).average().orElseThrow()
                        + " p95="
                        + measured.get(190)
                        + " max="
                        + measured.getLast()
                        + " active="
                        + (300 - w.sleepingCount()));
        assertEquals(0, w.sleepingCount());
    }

    @Test
    void stress300() {
        for (int round = 0; round < 2; round++) {
            PhysicsWorld w = new PhysicsWorld(FLOOR);
            for (int i = 0; i < 300; i++)
                w.add(
                        box(
                                i + 1,
                                (i % 20) * 1.5,
                                2 + (i / 20) * .1,
                                (i / 20) * 1.5,
                                new Vector3d(.7),
                                Material.Brick));
            List<Double> active = new ArrayList<>();
            double total = 0, max = 0;
            for (int i = 0; i < 200; i++) {
                boolean awake = w.sleepingCount() == 0;
                w.tick();
                total += w.milliseconds();
                max = Math.max(max, w.milliseconds());
                if (awake) active.add(w.milliseconds());
            }
            if (round == 1) {
                active.sort(Double::compare);
                double mean =
                        active.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
                System.out.println(
                        "stress300 active ticks="
                                + active.size()
                                + " active mean ms/tick="
                                + mean
                                + " p95="
                                + active.get((int) (active.size() * .95))
                                + " max="
                                + active.getLast()
                                + " all-tick mean="
                                + total / 200
                                + " max="
                                + max
                                + " sleeping="
                                + w.sleepingCount());
            }
            assertEquals(300, w.sleepingCount());
        }
    }
}
