package com.roblocraft.parts;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;

public final class PartPoseSender {
    public static final int BYTES_PER_TICK = Integer.getInteger("roblocraft.parts.budget", 40_000);
    private static final boolean BATCH_EXACT=!Boolean.getBoolean("roblocraft.parts.immediateExact");
    private Runnable activity=()->{};
    void activity(Runnable callback){activity=callback;}
    private static final double[] TIER_DISTANCE = {20, 40, 70, 110};
    private static final int[] TIER_INTERVAL = {1, 2, 3, 5, 8};
    private static final int MOVING_BYTES = 14, REST_BYTES = 42;

    private static final class Stream {
        final ServerPlayer player;
        final Int2IntOpenHashMap lastSent = new Int2IntOpenHashMap();
        boolean v2, checked;
        int checkedAt;
        PhysicsPartEntity[] candidates = new PhysicsPartEntity[256];
        float[] distance = new float[256];
        int candidateCount;
        PartPosePayload.Batch legacy;
        final it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<PhysicsPartEntity> exact=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
        long[] priorityKeys=new long[256];
        int[] priorityOrder=new int[256];
        Stream(ServerPlayer player) { this.player = player; lastSent.defaultReturnValue(Integer.MIN_VALUE); }
    }

    private final ArrayList<Stream> streams = new ArrayList<>();
    private Stream stream(ServerPlayer player) {
        for (int i = 0; i < streams.size(); i++) if (streams.get(i).player == player) return streams.get(i);
        Stream result = new Stream(player);
        streams.add(result);
        return result;
    }

    private static boolean supports(Stream stream, int tick) {
        if (!stream.checked || !stream.v2 && tick - stream.checkedAt > 100) {
            stream.checked = true;
            stream.checkedAt = tick;
            stream.v2 = ServerPlayNetworking.canSend(stream.player, PartPoseStreamPayload.TYPE);
        }
        return stream.v2;
    }

    public void offer(PhysicsPartEntity part, int tick) {
        activity.run();
        var trackers = part.trackingPlayers;
        for (int j = 0; j < trackers.size(); j++) {
            Stream stream = stream(trackers.get(j));
            if (!supports(stream, tick)) {
                if (stream.legacy == null) stream.legacy = PartPosePayload.Batch.acquire();
                stream.legacy.add(part);
                continue;
            }
            var body = part.body;
            if (body.sleeping) {
                stream.exact.put(part.getId(),part);
                continue;
            }
            var player = stream.player;
            var near = body.assemblyBody().position;
            double dx = near.x - player.getX(), dy = near.y - player.getY(), dz = near.z - player.getZ();
            double squared = dx * dx + dy * dy + dz * dz;
            int tier = 0;
            while (tier < TIER_DISTANCE.length && squared > TIER_DISTANCE[tier] * TIER_DISTANCE[tier]) tier++;
            int last = stream.lastSent.get(part.getId());
            if (last != Integer.MIN_VALUE && tick - last < TIER_INTERVAL[tier]) continue;
            if (stream.candidateCount == stream.candidates.length) {
                stream.candidates = java.util.Arrays.copyOf(stream.candidates, stream.candidateCount * 2);
                stream.distance = java.util.Arrays.copyOf(stream.distance, stream.candidateCount * 2);
            }
            stream.candidates[stream.candidateCount] = part;
            stream.distance[stream.candidateCount++] = (float) (squared / (1 + (last == Integer.MIN_VALUE ? 64 : Math.min(64, tick - last))));
        }
    }

    private static PartPoseStreamPayload.Frame restFrame(Stream stream, int tick) {
        var frame = PartPoseStreamPayload.Frame.acquire();
        frame.tick = tick;
        frame.baseX = stream.player.getBlockX();
        frame.baseY = stream.player.getBlockY();
        frame.baseZ = stream.player.getBlockZ();
        return frame;
    }

    public void flush(int tick) {
        for (int i = streams.size() - 1; i >= 0; i--) {
            Stream stream = streams.get(i);
            if (stream.player.hasDisconnected()) {
                if (stream.legacy != null) stream.legacy.release();
                stream.exact.clear();
                streams.remove(i);
                continue;
            }
            send(stream, tick);
        }
    }

    private void send(Stream stream, int tick) {
        var player = stream.player;
        PartSpawnBatch.flush(player);
        if (stream.legacy != null) {
            var batch = stream.legacy;
            stream.legacy = null;
            try { ServerPlayNetworking.send(player, batch.payload); } catch (RuntimeException error) { batch.release(); throw error; }
        }
        int count = stream.candidateCount;
        PartPoseStreamPayload.Frame frame=null;
        int budget=BYTES_PER_TICK;
        int exactAllowance=Math.min(PhysicsLimit.MAX,Math.max(0,budget/REST_BYTES));
        var pending=stream.exact.values().iterator();
        while(pending.hasNext()&&exactAllowance>0){
            var part=pending.next();pending.remove();
            if(part.isRemoved()||part.body==null||!part.trackedBy(player))continue;
            if(frame==null)frame=restFrame(stream,tick);
            var body=part.body;var q=body.orientation;
            frame.addRest(part.getId(),body.position.x,body.position.y,body.position.z,q.x,q.y,q.z,q.w,body.sleeping);
            stream.lastSent.put(part.getId(),tick);exactAllowance--;
        }
        if (count > 0) {
            if (frame == null) frame = restFrame(stream, tick);
            int restBytes = frame.restCount * REST_BYTES;
            int allowed = Math.min(PhysicsLimit.MAX,Math.max(0, (budget - restBytes) / MOVING_BYTES));
            int[] order = null;
            if (count > allowed) order = priority(stream, count);
            int sent=0;
            for (int k = 0; k < count&&sent<allowed; k++) {
                int index = order == null ? k : order[k];
                var part = stream.candidates[index];
                if(stream.lastSent.get(part.getId())==tick||part.isRemoved()||part.body==null||!part.trackedBy(player))continue;
                var body = part.body;
                var q = body.orientation;
                if(frame.restCount*REST_BYTES+frame.movingCount*MOVING_BYTES+MOVING_BYTES>budget)break;
                if (frame.addMoving(part.getId(), body.position.x, body.position.y, body.position.z, q.x, q.y, q.z, q.w)) {stream.lastSent.put(part.getId(), tick);if(!body.sleeping)stream.exact.remove(part.getId());sent++;}
                else {
                    if(frame.restCount*REST_BYTES+frame.movingCount*MOVING_BYTES+REST_BYTES>budget){stream.exact.put(part.getId(),part);continue;}
                    frame.addRest(part.getId(), body.position.x, body.position.y, body.position.z, q.x, q.y, q.z, q.w, false);
                    stream.lastSent.put(part.getId(), tick);
                    sent++;
                }
            }
        }
        java.util.Arrays.fill(stream.candidates, 0, count, null);
        stream.candidateCount = 0;
        if (frame == null) return;
        if (frame.movingCount + frame.restCount == 0) { frame.release(); return; }
        if (tick % 600 == 0 && stream.lastSent.size() > 8192) stream.lastSent.clear();
        frame.sort();
        try { ServerPlayNetworking.send(player, frame.payload); } catch (RuntimeException error) { frame.release(); throw error; }
    }

    private static int[] priority(Stream stream, int count) {
        if(stream.priorityKeys.length<count){int n=Math.max(count,stream.priorityKeys.length*2);stream.priorityKeys=new long[n];stream.priorityOrder=new int[n];}
        long[] keys = stream.priorityKeys;
        for (int i = 0; i < count; i++) keys[i] = (long) Float.floatToIntBits(stream.distance[i]) << 32 | i;
        java.util.Arrays.sort(keys,0,count);
        int[] order = stream.priorityOrder;
        for (int i = 0; i < count; i++) order[i] = (int) keys[i];
        return order;
    }

    public void sendExact(ServerPlayer player, PhysicsPartEntity part, int tick) {
        activity.run();
        Stream stream = stream(player);
        var body = part.body;
        if (body == null) return;
        if (!supports(stream, tick)) {
            var batch = PartPosePayload.Batch.acquire();
            batch.add(part);
            try { ServerPlayNetworking.send(player, batch.payload); } catch (RuntimeException error) { batch.release(); throw error; }
            return;
        }
        if(BATCH_EXACT){stream.exact.put(part.getId(),part);return;}
        PartSpawnBatch.flush(player);
        var frame = restFrame(stream, tick);
        var q = body.orientation;
        frame.addRest(part.getId(), body.position.x, body.position.y, body.position.z, q.x, q.y, q.z, q.w, body.sleeping);
        stream.lastSent.put(part.getId(), tick);
        try { ServerPlayNetworking.send(player, frame.payload); } catch (RuntimeException error) { frame.release(); throw error; }
    }

    public void forget(ServerPlayer player, int id) {
        for (int i = 0; i < streams.size(); i++) if (streams.get(i).player == player) { streams.get(i).lastSent.remove(id);streams.get(i).exact.remove(id); return; }
    }
}
