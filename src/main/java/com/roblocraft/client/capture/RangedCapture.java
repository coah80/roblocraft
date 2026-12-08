package com.roblocraft.client.capture;

import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.gear.*;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PhysicsParts;
import com.roblocraft.physics.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class RangedCapture extends GearCapture {
    private boolean moved;
    @Override public boolean forward() { return moved; }
    @Override protected String prefix() { return "ranged-"; }
    @Override public void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        if (ticks == 20) {
            RobloxCamera.INSTANCE.setView(210, 16, 7);
            server(mc, p -> {
                p.serverLevel().getServer().setDifficulty(Difficulty.NORMAL, true);
                Vec3 feet = p.position();
                log("spawn", feet);
                p.teleportTo(feet.x, feet.y, feet.z);
                p.setYRot(0); p.setXRot(0);
                equip(p, GearKind.SUBSPACE_TRIPMINE);
            });
        }
        if (ticks == 40) { mc.player.setYRot(0); mc.player.setYBodyRot(0); shot(mc, "r6-subspace-hold"); }
        if (ticks == 55) shot(mc, "hotbar-subspace");
        if (ticks == 58) mc.setScreen(new com.roblocraft.client.ui.BackpackScreen());
        if (ticks == 62) shot(mc, "backpack-subspace");
        if (ticks == 66) mc.setScreen(null);
        if (ticks == 70) server(mc, p -> {
            Vec3 aim = p.getEyePosition().add(0, -1, 4);
            fire(p, aim);
            log("mine-planted-at", p.position());
        });
        if (ticks == 78) { RobloxCamera.INSTANCE.setView(190, 22, 6); shot(mc, "subspace-planted"); }
        if (ticks == 82) server(mc, p -> p.teleportTo(p.getX(), p.getY(), p.getZ() - 10));
        if (ticks == 150) server(mc, this::logMines);
        if (ticks == 160) { RobloxCamera.INSTANCE.setView(20, 24, 10); shot(mc, "subspace-armed"); }
        if (ticks == 170) server(mc, p -> {
            var mine = nearestMine(p);
            if (mine == null) { log("mine-missing", true); return; }
            var part = PhysicsParts.spawnBox(p.serverLevel(), mine.position().add(2, 1, 0), new Vector3f(.72f, .72f, .72f), new Quaternionf(), Vec3.ZERO, Vec3.ZERO, Material.Plastic, 0xc4281c, 200, false);
            if (part != null) part.addTag("ranged_blast_part");
            Zombie zombie = spawnZombie(p, mine.position().add(.2, 0, .2));
            log("zombie-before-mine", zombie.getHealth());
            int air = air(p, BlockPos.containing(mine.position()), 6);
            log("air-before-blast", air);
        });
        if (ticks == 200) server(mc, p -> {
            var part = blastPart(p);
            log("part-speed-after-blast", part == null || part.body == null ? "gone" : part.body.linearVelocity.length());
            log("part-color", part == null ? "gone" : Integer.toHexString(part.color()));
            var mine = nearestMine(p);
            log("air-after-blast", air(p, mine == null ? p.blockPosition() : BlockPos.containing(mine.position()), 6));
            log("zombies-alive", p.serverLevel().getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(24)).stream().filter(LivingEntity::isAlive).count());
        });
        if (ticks == 210) shot(mc, "subspace-blast");
        if (ticks == 230) server(mc, p -> { equip(p, GearKind.HYPERLASER_GUN); clearMobs(p); });
        if (ticks == 250) { RobloxCamera.INSTANCE.setView(200, 12, 6); shot(mc, "r6-hyperlaser-hold"); }
        if (ticks == 265) server(mc, p -> {
            Zombie zombie = spawnZombie(p, p.position().add(0, 0, 8));
            log("zombie-before-laser", zombie.getHealth());
            fire(p, zombie.getEyePosition());
        });
        if (ticks == 268) shot(mc, "hyperlaser-beam");
        if (ticks == 272) shot(mc, "hyperlaser-dematerialize-a");
        if (ticks == 276) shot(mc, "hyperlaser-dematerialize-b");
        if (ticks == 281) shot(mc, "hyperlaser-dematerialize-c");
        if (ticks == 290) server(mc, p -> {
            var zombies = p.serverLevel().getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(24));
            log("zombie-after-laser", zombies.isEmpty() ? "none" : zombies.getFirst().getHealth() + " alive=" + zombies.getFirst().isAlive());
            var shot = p.serverLevel().getEntitiesOfClass(HyperlaserShotEntity.class, p.getBoundingBox().inflate(40));
            log("laser-shots-left", shot.size());
            if (!shot.isEmpty()) log("laser-speed-blocks", shot.getFirst().motion().length());
        });
        if (ticks == 284) server(mc, p -> {
            var zombies = p.serverLevel().getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(24));
            log("laser-victim-mid", zombies.isEmpty() ? "none" : zombies.getFirst().getHealth() + " alive=" + zombies.getFirst().isAlive());
        });
        if (ticks == 300) shot(mc, "hyperlaser-hit");
        if (ticks == 320) server(mc, p -> { equip(p, GearKind.GRAPPLE_HOOK); p.setYRot(0); p.setXRot(-20); });
        if (ticks == 340) { mc.player.setXRot(-25); RobloxCamera.INSTANCE.setView(160, 20, 9); shot(mc, "r6-grapple-hold"); }
        if (ticks == 355) server(mc, p -> {
            Vec3 before = p.position();
            log("grapple-before", before);
            BlockPos wall = BlockPos.containing(p.getX(), p.getY() + 6, p.getZ() + 10);
            for (int y = 0; y < 4; y++) for (int x = -1; x <= 1; x++) p.serverLevel().setBlockAndUpdate(wall.offset(x, y, 0), Blocks.STONE.defaultBlockState());
            fire(p, Vec3.atCenterOf(wall));
        });
        if (ticks == 365) shot(mc, "grapple-flight");
        if (ticks == 410) server(mc, p -> {
            log("grapple-after", p.position());
            var hooks = p.serverLevel().getEntitiesOfClass(GrappleHookEntity.class, p.getBoundingBox().inflate(40));
            log("hooks", hooks.size());
            if (!hooks.isEmpty()) log("hook-phase", hooks.getFirst().phase());
        });
        if (ticks == 420) shot(mc, "grapple-reel");
        if (ticks == 435) server(mc, p -> GearBehaviors.get(GearKind.GRAPPLE_HOOK).key(p, GearServer.state(p), 67, true));
        if (ticks == 460) shot(mc, "r6-grapple-crouch");
        if (ticks == 470) { UsernameClient.setRig(true); RobloxCamera.INSTANCE.setView(200, 14, 7); }
        if (ticks == 510) shot(mc, "r15-grapple-crouch");
        if (ticks == 525) server(mc, p -> GearBehaviors.get(GearKind.GRAPPLE_HOOK).key(p, GearServer.state(p), 81, true));
        if (ticks == 540) { UsernameClient.setRig(false); shot(mc, "grapple-released"); }
        if (ticks == 565) server(mc, p -> {
            for (int i = 0; i < 3; i++) p.getInventory().setItem(i, new ItemStack(GearServer.ITEMS.get(GearKind.HYPERLASER_GUN)));
            p.getInventory().selected = 0;
            clearMobs(p);
        });
        if (ticks == 566) server(mc, p -> {
            Zombie zombie = spawnZombie(p, p.position().add(0, 0, 8));
            boolean[] ok = new boolean[3];
            for (int slot = 0; slot < 3; slot++) {
                p.getInventory().selected = slot;
                Vec3 aim = zombie.getEyePosition();
                Vec3 eye = p.getEyePosition();
                ok[slot] = GearServer.activate(p, new GearActivatePayload(slot, aim, aim.subtract(eye).normalize(), eye));
            }
            p.getInventory().selected = 0;
            log("triple_hyper_a", ok[0]);
            log("triple_hyper_b", ok[1]);
            log("triple_hyper_c", ok[2]);
        });
        if (ticks == 568) server(mc, p -> {
            var shots = p.serverLevel().getEntitiesOfClass(HyperlaserShotEntity.class, p.getBoundingBox().inflate(40));
            log("triple_hyper_shots", shots.size());
        });
        if (ticks == 582) shot(mc, "triple-hyperlaser");
        if (ticks >= 590) { if (ticks == 590) log("done-ticks", ticks); finish(mc); }
    }
    private static void equip(ServerPlayer player, GearKind kind) {
        player.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(kind)));
        player.getInventory().selected = 0;
    }
    private static void fire(ServerPlayer player, Vec3 aim) {
        Vec3 eye = player.getEyePosition();
        Vec3 dir = aim.subtract(eye);
        if (dir.lengthSqr() < 1e-6) dir = new Vec3(0, 0, 1);
        GearServer.activate(player, new GearActivatePayload(player.getInventory().selected, aim, dir.normalize(), eye));
    }
    private static Zombie spawnZombie(ServerPlayer player, Vec3 at) {
        Zombie zombie = new Zombie(EntityType.ZOMBIE, player.serverLevel());
        zombie.setPos(at.x, at.y, at.z);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        player.serverLevel().addFreshEntity(zombie);
        return zombie;
    }
    private static void clearMobs(ServerPlayer player) {
        var box = player.getBoundingBox().inflate(48);
        var level = player.serverLevel();
        for (var zombie : level.getEntitiesOfClass(Zombie.class, box)) zombie.discard();
        for (var mine : level.getEntitiesOfClass(SubspaceMineEntity.class, box)) mine.discard();
        for (var shot : level.getEntitiesOfClass(HyperlaserShotEntity.class, box)) shot.discard();
        for (var hook : level.getEntitiesOfClass(GrappleHookEntity.class, box)) hook.discard();
        for (var part : level.getEntitiesOfClass(PhysicsPartEntity.class, box)) if (part.getTags().contains("ranged_blast_part")) part.discard();
    }
    private static SubspaceMineEntity nearestMine(ServerPlayer player) {
        SubspaceMineEntity best = null;
        double d = Double.MAX_VALUE;
        for (var mine : player.serverLevel().getEntitiesOfClass(SubspaceMineEntity.class, player.getBoundingBox().inflate(32))) {
            double n = mine.distanceToSqr(player);
            if (n < d) { d = n; best = mine; }
        }
        return best;
    }
    private void logMines(ServerPlayer player) {
        var mines = player.serverLevel().getEntitiesOfClass(SubspaceMineEntity.class, player.getBoundingBox().inflate(32));
        log("mines", mines.size());
        if (!mines.isEmpty()) {
            var mine = mines.getFirst();
            log("mine-armed", mine.armed());
            log("mine-mode", mine.mode());
            log("mine-transparency", mine.transparency());
            log("mine-speed-studs", mine.motion().length() / GearMath.STUD);
        }
    }
    private static PhysicsPartEntity blastPart(ServerPlayer player) {
        for (var part : player.serverLevel().getEntitiesOfClass(PhysicsPartEntity.class, player.getBoundingBox().inflate(32)))
            if (part.getTags().contains("ranged_blast_part")) return part;
        return null;
    }
    private static int air(ServerPlayer player, BlockPos origin, int r) {
        int n = 0;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r)))
            if (player.serverLevel().getBlockState(pos).isAir()) n++;
        return n;
    }
}
