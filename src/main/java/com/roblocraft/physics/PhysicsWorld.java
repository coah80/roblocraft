package com.roblocraft.physics;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class PhysicsWorld {
    public static final int SUBSTEPS = 4, VELOCITY_ITERATIONS = 8, POSITION_ITERATIONS = 3;
    public static final double GRAVITY = 70.632, SLOP = .018, CORRECTION = .7;
    public double gravity = 196.2;
    public void setGravity(double value){gravity=value;storage.gravity=value*KernelConstants.STUD;kernel.gravity=-value;buoyancy.gravity=value;for(var b:bodies)b.wake();}
    private static final int[] FACE_X={0,0,0,0,1,-1}, FACE_Y={1,-1,0,0,0,0}, FACE_Z={0,0,1,-1,0,0};
    private final VoxelSource voxels;
    private final List<RigidBox> bodies = new ArrayList<>();
    private final List<RigidBox> bodyView = Collections.unmodifiableList(bodies);
    private final BodyStorage storage = new BodyStorage();
    private final List<FixedJoint> joints = new ArrayList<>();
    private final Set<FixedJoint> jointSet = Collections.newSetFromMap(new IdentityHashMap<>());
    private final IdentityHashMap<RigidBox, List<FixedJoint>> jointEdges = new IdentityHashMap<>();
    private boolean compoundsDirty, rebuildingCompounds, jointListDirty;
    private int simCount;
    private int jointEditDepth;
    public void beginJointEdit(){jointEditDepth++;}
    public void endJointEdit(){if(jointEditDepth<=0)throw new IllegalStateException("No joint edit in progress");if(--jointEditDepth==0)ensureCompounds();}
    private final List<FixedJointCompound> compounds = new ArrayList<>();
    private final List<Glue> glue = new ArrayList<>();
    public final List<SolverLinks.Link> links = new ArrayList<>();
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet noCollide = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    public int jointRevision;
    private final ArrayList<RigidBox> removals = new ArrayList<>();
    private final IdentityHashMap<RigidBox,SparseRange> sparseRanges = new IdentityHashMap<>();
    private record SparseRange(Bounds bounds,long epoch,int tick,List<VoxelSource.GridCell> cells) {}
    private final LegacyKernel kernel = new LegacyKernel();
    private final ContactGeometry geometry = new ContactGeometry();
    /** Every block cell a body has overlapped, with the shapes it had under the shape stamp it was resolved at. */
    private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();
    private int tickId;
    private double cell = KernelConstants.CELL;
    private static final int FINE_HASH = Integer.getInteger("roblocraft.physics.fineHash", 600);
    private long scanEpoch = VoxelSource.UNKNOWN_EPOCH;
    private boolean lastScan = true, relevel;
    private final Long2ObjectOpenHashMap<RigidBox> terrain = new Long2ObjectOpenHashMap<>();
    private final Long2LongOpenHashMap explosionPairs = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap shapedTouch = new Long2LongOpenHashMap();
    { shapedTouch.defaultReturnValue(Long.MIN_VALUE); }
    private long explosionRevision,copiedExplosionRevision=Long.MIN_VALUE;
    private static final boolean EXPLOSION_COPY=!Boolean.getBoolean("roblocraft.physics.copyExplosionEveryTick");
    /** Per-body world bounds of this step (minX,minY,minZ,maxX,maxY,maxZ), written when the body enters the hash. */
    private double[] aabb = new double[6 * 16];
    private boolean[] fastAt = new boolean[16];
    private int[] liveAt = new int[16];
    private int[] range = new int[6 * 16], rangeTick = new int[16];
    private Cell[][] rangeCells = new Cell[16][];
    private static final int RANGE_CELLS = 64;
    private static final double APART = .05;
    private static final boolean HULLS = !Boolean.getBoolean("roblocraft.physics.boxOnly");
    /** Items a step needs before its geometry is worth handing to the workers. */
    private static final int QUERY_PARALLEL = Integer.getInteger("roblocraft.physics.queryParallel", 512);
    private static final int PARALLEL_ITEMS = Integer.getInteger("roblocraft.physics.parallelItems", 400);
    private static final boolean SHRINK_PAIR_INDEX = Boolean.getBoolean("roblocraft.physics.shrinkPairIndex");
    private final Long2IntOpenHashMap pairIndex = new Long2IntOpenHashMap(16,Float.parseFloat(System.getProperty("roblocraft.physics.pairLoad",".375"))) {
        @Override protected void rehash(int capacity) { if (SHRINK_PAIR_INDEX || capacity > n) super.rehash(capacity); }
    };
    private final ArrayList<Manifold> manifolds = new ArrayList<>();
    private final IntArrayList freeManifolds = new IntArrayList();
    private final Runnable kernelForces = this::kernelForces;
    private static final double FLUID_MARGIN = 32;
    private final PartBuoyancy buoyancy = new PartBuoyancy(this::fluidAt);
    private final Long2ObjectOpenHashMap<FluidEntry> fluidCells = new Long2ObjectOpenHashMap<>();
    private double[] floatForce = new double[6 * 16];
    private int[] floatSlots = new int[16];
    private boolean[] floating = new boolean[16];
    private int floatCount;
    private final IntArrayList liveList = new IntArrayList();
    private final double[] gluePoint = new double[3], glueOther = new double[3];
    private final double[] lo = new double[3], hi = new double[3];
    private int[] head, stamp, awakeStamp;
    private int[] next = new int[256], nodeBody = new int[256], hashLevel = new int[16], simOf = new int[16], seenStamp = new int[16];
    private int[] pairA = new int[256], pairB = new int[256], pairHidden = new int[256];
    private long[] pairKey = new long[256];
    private boolean[] pairTerrain = new boolean[256];
    private int nodes, pairCount, hashGen = 1, seenGen, awakeBodies;
    private int[] mobile = new int[16], placed = new int[16];
    private long[] placedRev = new long[16];
    private byte[] placedSign = new byte[16];
    private long drifts, inserted;
    private byte[] inert = new byte[16];
    private int mobileCount, placedGen = 1;
    private final ArrayList<FixedJointCompound> mobileCompounds = new ArrayList<>();
    private boolean adjBuilt;
    private final PersistentPartGrid persistentGrid=new PersistentPartGrid();
    private long gridRevision;
    private boolean persistentHash;
    private boolean persistentAllowed;
    private static final boolean STATIC_BOUNDS=Boolean.getBoolean("roblocraft.physics.staticBounds");
    private long[] staticRevision=new long[16];
    private byte[] staticMode=new byte[16];
    private double[] staticKeys=new double[16*6];
    private static final boolean INCREMENTAL=!Boolean.getBoolean("roblocraft.physics.noincremental");
    private final int[] levelBodies = new int[KernelConstants.HASH_LEVELS];
    private int[] adjStart = new int[18], adjPair = new int[512], adjFill = new int[17];
    private long worldStep, collisionNanos, velocityNanos, positionNanos, sleepNanos;
    private double milliseconds;
    private long activityVersion;
    public long activityVersion(){return activityVersion;}
    public void changed(){activityVersion++;}
    private final int workers = Math.clamp(Integer.getInteger("roblocraft.physics.workers", PhysicsWorkers.LIMIT), 1, PhysicsWorkers.LIMIT);
    public boolean cosmetic;
    public static final boolean TRACE = Boolean.getBoolean("roblocraft.physics.trace");
    private static final String[] PHASES = {"prep", "hash", "broad", "wake", "setup", "pairs", "voxel", "vel", "impulse", "pos", "joints", "write", "ages", "sample", "sleep", "count", "voxQ", "narrow", "commit"};
    private final long[] phase = new long[PHASES.length];
    private long steps, pairsSeen, contactsSeen, voxelLookups, voxelMisses, voxelShapes, bodiesSeen, awakeSeen, iterationsSeen, callsSeen, separatingSeen, skippedSeen, visitsSeen, uniqueSeen, linksRan;
    private long mark;
    private long sleepCandidates, notRested, sleepBlocked, wakeEvents;
    private void lap(int p) { long now = System.nanoTime(); phase[p] += now - mark; mark = now; }
    /** One line of per-phase milliseconds for the ticks since the last call, then zeroed. */
    public String trace() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < PHASES.length; i++) { sb.append(PHASES[i]).append('=').append(String.format("%.2f", phase[i] / 1e6)).append(' '); phase[i] = 0; }
        sb.append(String.format("steps=%d bodies=%d awake=%d np=%d contacts=%d iters=%d voxLookups=%d voxMiss=%d voxShapes=%d visits=%d unique=%d calls=%d sep=%d skip=%d manifolds=%d", steps, bodiesSeen, awakeSeen, pairsSeen, contactsSeen, iterationsSeen, voxelLookups, voxelMisses, voxelShapes, visitsSeen, uniqueSeen, callsSeen, separatingSeen, skippedSeen, manifolds.size() - freeManifolds.size()));
        sb.append(String.format(" cand=%d notRested=%d blocked=%d wakes=%d linksRan=%d parts=%s mobile=%d compounds=%d/%d glue=%d links=%d lost=%d gapSkips=%d gaps=%d drifts=%d inserted=%d pairSkips=%d pairGaps=%d plans=%d planRuns=%d", sleepCandidates, notRested, sleepBlocked, wakeEvents, linksRan, kernel.partitionStats(), mobileCount, mobileCompounds.size(), compounds.size(), glue.size(), links.size(), kernel.lost, gapSkips, clearUntil.size(), drifts, inserted, pairSkips, pairClear.size(), plans.size(), planRuns));
        sb.append(" busy=").append(busyCount);
        gapSkips = drifts = inserted = pairSkips = planRuns = 0;
        sleepCandidates = notRested = sleepBlocked = wakeEvents = 0;
        visitsSeen = uniqueSeen = callsSeen = separatingSeen = skippedSeen = steps = pairsSeen = contactsSeen = voxelLookups = voxelMisses = voxelShapes = bodiesSeen = awakeSeen = iterationsSeen = linksRan = 0;
        return sb.toString();
    }
    public java.util.function.BiPredicate<RigidBox, RigidBox> pairFilter = (a, b) -> true;
    public volatile int[] groupMasks;

    public static boolean groups(int[] masks, int a, int b) {
        return masks == null || a < 0 || b < 0 || a >= masks.length || b >= masks.length || (masks[a] >>> b & 1) != 0;
    }

    public PhysicsWorld(VoxelSource voxels) { this.voxels = voxels; pairIndex.defaultReturnValue(-1);storage.onActivity=this::changed; }

    public List<RigidBox> bodies() { flushRemovals(); return bodyView; }
    public List<FixedJoint> fixedJoints() { if(jointEditDepth==0)ensureCompounds(); compactJoints(); return Collections.unmodifiableList(joints); }
    public String profile() { return "collision=" + collisionNanos / 1e6 + " velocity=" + velocityNanos / 1e6 + " position=" + positionNanos / 1e6 + " sleep=" + sleepNanos / 1e6; }
    public double milliseconds() { return milliseconds; }
    public void close(){kernel.close();}
    public boolean hasConstraints(){return !joints.isEmpty()||!glue.isEmpty()||!links.isEmpty();}

    public boolean contains(RigidBox b){return b!=null&&b.storage==storage&&!b.removing;}

    public void noCollide(RigidBox a,RigidBox b,boolean on){changed();long k=pairKey(a.id,b.id);if(on)noCollide.add(k);else noCollide.remove(k);}

    public void addLink(SolverLinks.Link l){changed();if(!links.contains(l))links.add(l);wakeEnds(l);}

    public void removeLink(SolverLinks.Link l){changed();links.remove(l);wakeEnds(l);}
    private static void wakeEnds(SolverLinks.Link l){if(l.a!=null)l.a.wake();if(l.b!=null)l.b.wake();}
    public java.util.Set<RigidBox> linkedBodies(){java.util.Set<RigidBox> out=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());for(SolverLinks.Link l:links){if(l.a!=null)out.add(l.a);if(l.b!=null)out.add(l.b);}return out;}
    void adoptTiming(PhysicsWorld other){milliseconds=other.milliseconds;collisionNanos=other.collisionNanos;velocityNanos=other.velocityNanos;positionNanos=other.positionNanos;sleepNanos=other.sleepNanos;worldStep=other.worldStep;}
    void copyExplosionState(PhysicsWorld other){other.worldStep=worldStep;if(EXPLOSION_COPY&&other.copiedExplosionRevision==explosionRevision)return;other.explosionPairs.clear();other.explosionPairs.putAll(explosionPairs);other.copiedExplosionRevision=explosionRevision;}
    public boolean allAsleep() { flushRemovals(); for (int i = 0; i < bodies.size(); i++) if (!bodies.get(i).sleeping) return false; return true; }
    public long sleepingCount() { flushRemovals(); long n = 0; for (int i = 0; i < bodies.size(); i++) if (bodies.get(i).sleeping) n++; return n; }
    int workerCount() { return workers; }

    public void add(RigidBox b) {
        changed();
        b.gapEpoch = gapTop += GAP_RESET;
        b.discardHistory=false;
        flushRemovals();
        bodies.add(b);
        gridRevision++;
        b.solverIndex = bodies.size() - 1;
        storage.ensure(bodies.size());
        b.storage = storage;
        b.owner = this;
        storage.restoreHistory(b);
        if (b.historyCount == 0) storage.refill(b);
        if (b.sleeping) b.terrainRevision = revision(b, .1);
        if (hashLevel.length < bodies.size()) hashLevel = java.util.Arrays.copyOf(hashLevel, bodies.size() * 2);
    }
    void alignIdle(PhysicsWorld other){long count=other.worldStep-worldStep;if(count>0)idleSteps((int)Math.min(Integer.MAX_VALUE,count));}

    public void remove(RigidBox b) {
        changed();
        if (b.storage != storage || b.removing) return;
        if (b.compound != null || !joints.isEmpty() || !glue.isEmpty()) { flushRemovals(); removeNow(b); return; }
        storage.detach(b);
        b.removing = true;
        removals.add(b);
    }
    public void discard(RigidBox b){b.discardHistory=!Boolean.getBoolean("roblocraft.physics.retainDestroyedHistory");remove(b);}

    private void removeNow(RigidBox b) {
        if (b.storage != storage) return;
        freshPlacement();
        breakJoints(b);
        FixedJointCompound old=b.compound;
        if(old!=null){
            rebuildingCompounds=true;
            try{old.detach();compounds.remove(old);}
            finally{rebuildingCompounds=false;}
        }
        glue.removeIf(g -> g.involves(b));
        links.removeIf(l -> l.involves(b));
        if(!noCollide.isEmpty())noCollide.removeIf(k->(int)(k&(0xffffffffL))==b.id||(int)(k>>>32)==b.id);
        sparseRanges.remove(b);
        storage.detach(b);
        storage.removeHistory(b.solverIndex, bodies.size());
        int removed = b.solverIndex;
        bodies.remove(removed);
        gridRevision++;
        b.storage = null; b.owner = null;
        for (int i = removed; i < bodies.size(); i++) bodies.get(i).solverIndex = i;
        if (removed < hashLevel.length - 1) System.arraycopy(hashLevel, removed + 1, hashLevel, removed, bodies.size() - removed);
        for (int k = liveList.size() - 1; k >= 0; k--) { Manifold m = manifolds.get(liveList.getInt(k)); if (m.a == b || m.b == b) retire(m); }
        if (!joints.isEmpty()) dirtyCompounds();
    }

    private void flushRemovals() {
        if (removals.isEmpty()) return;
        gridRevision++;
        int size = bodies.size(), kept = 0;
        for (int i = 0; i < size; i++) {
            RigidBox b = bodies.get(i);
            if (b.removing) continue;
            if (kept != i) { bodies.set(kept, b); storage.moveHistory(i, kept); hashLevel[kept] = hashLevel[i]; }
            b.solverIndex = kept++;
        }
        storage.clearHistory(kept, size);
        for (int i = size - 1; i >= kept; i--) bodies.remove(i);
        for (int k = liveList.size() - 1; k >= 0; k--) { Manifold m = manifolds.get(liveList.getInt(k)); if (m.a.removing || m.b.removing) retire(m); }
        for (int i = 0; i < removals.size(); i++) { RigidBox b = removals.get(i); b.removing = false; b.storage = null; b.owner = null; sparseRanges.remove(b); }
        removals.clear();
    }

    public FixedJoint weld(RigidBox first, RigidBox second) { return weld(first, second, null, null); }

    public FixedJoint weld(RigidBox first, RigidBox second, Vector3d offset, Quaterniond rotation) {
        changed();
        flushRemovals();
        if (first == second || !contains(first) || !contains(second)) throw new IllegalArgumentException("Two admitted bodies required");
        for (FixedJoint j : jointEdges.getOrDefault(first, List.of())) if (j.involves(second)) return j;
        if (offset == null) ensureCompounds();
        FixedJoint joint = offset == null ? new FixedJoint(first, second) : new FixedJoint(first, second, offset, rotation);
        joints.add(joint);
        jointSet.add(joint);
        jointEdges.computeIfAbsent(first, k -> new ArrayList<>()).add(joint);
        jointEdges.computeIfAbsent(second, k -> new ArrayList<>()).add(joint);
        dirtyCompounds();
        if(jointEditDepth==0)ensureCompounds();
        return joint;
    }

    public void removeJoint(FixedJoint joint) { changed();flushRemovals(); if (jointSet.remove(joint)) { jointListDirty=true; jointEdges.get(joint.first).remove(joint); jointEdges.get(joint.second).remove(joint); dirtyCompounds(); } }
    public void retainJoint(FixedJoint joint) { if (joint != null) joint.refs++; }
    public int jointRefs(FixedJoint joint) { return joint == null ? 0 : joint.refs; }
    public void releaseJoint(FixedJoint joint) { if (joint == null) return; if (--joint.refs <= 0) { joint.refs = 0; removeJoint(joint); } }
    public void setJointRelation(FixedJoint joint, Vector3d offset, Quaterniond rotation) {
        if (joint == null || !jointSet.contains(joint)) return;
        ensureCompounds();
        joint.offset.set(offset);
        joint.rotation.set(rotation).normalize();
        FixedJointCompound old = joint.first.compound;
        if (old == null) return;
        changed();
        flushRemovals();
        List<RigidBox> group = new ArrayList<>();
        for (RigidBox m : old.members) group.add(m);
        compounds.remove(old);
        old.detach();
        group.sort(Comparator.comparingInt(part -> part.solverIndex));
        RigidBox root = compoundRoot(group);
        List<RigidBox> placed = new ArrayList<>();
        placed.add(root);
        Set<RigidBox> posed = Collections.newSetFromMap(new IdentityHashMap<>());
        posed.add(root);
        Vector3d off = new Vector3d();
        Quaterniond inverse = new Quaterniond();
        for (int cursor = 0; cursor < placed.size(); cursor++) for (FixedJoint edge : jointEdges.getOrDefault(placed.get(cursor), List.of())) {
            RigidBox current = placed.get(cursor), next = edge.first == current ? edge.second : edge.second == current ? edge.first : null;
            if (next == null || !posed.add(next)) continue;
            if (edge.first == current) { current.orientation.transform(edge.offset, off); next.position.set(current.position).add(off); next.orientation.set(current.orientation).mul(edge.rotation); }
            else { next.orientation.set(current.orientation).mul(inverse.set(edge.rotation).invert()); next.orientation.transform(edge.offset, off); next.position.set(current.position).sub(off); }
            next.refresh();
            placed.add(next);
        }
        compounds.add(new FixedJointCompound(group, storage));
        for (RigidBox m : group) m.wake();
    }
    public boolean hasJoint(FixedJoint joint) { return jointSet.contains(joint); }
    public void breakJoints(RigidBox body) {
        flushRemovals();
        List<FixedJoint> edges = jointEdges.remove(body);
        if (edges != null && !edges.isEmpty()) {
            for (FixedJoint edge : edges) {
                jointSet.remove(edge);
                RigidBox other = edge.first == body ? edge.second : edge.first;
                jointEdges.get(other).remove(edge);
            }
            jointListDirty=true;
            dirtyCompounds();
        }
        glue.removeIf(g -> g.involves(body));
    }
    public void clearJoints() { changed();flushRemovals(); if (!joints.isEmpty()) { joints.clear(); jointSet.clear(); jointEdges.clear(); dirtyCompounds(); } }
    public void dirtyCompounds() { compoundsDirty = true; jointRevision++; changed(); }
    private void compactJoints(){if(jointListDirty){joints.removeIf(edge->!jointSet.contains(edge));jointListDirty=false;}}
    void ensureCompounds(RigidBox body) {
        if (!compoundsDirty || rebuildingCompounds) return;
        flushRemovals();
        List<FixedJoint> edges = jointEdges.get(body);
        if (edges == null || edges.isEmpty()) {
            FixedJointCompound old = body.compound;
            if (old != null) {
                compounds.remove(old);
                rebuildingCompounds = true;
                try { old.detach(); }
                finally { rebuildingCompounds = false; }
            }
            return;
        }
        ensureCompounds();
    }
    public void ensureCompounds() {
        if (!compoundsDirty || rebuildingCompounds) return;
        flushRemovals();
        rebuildingCompounds = true;
        try { compactJoints(); rebuildCompounds(); compoundsDirty = false; }
        finally { rebuildingCompounds = false; }
    }
    public void wake(RigidBox body) { if (TRACE && body.sleeping) wakeEvents++; body.wake(); }
    public void settle(RigidBox body) { body.sleep(); body.terrainRevision = revision(body, .1); }
    public void applyImpulse(RigidBox b, Vector3d impulse, Vector3d point) { wake(b); b.impulse(impulse, point); }
    public void applyImpulse(RigidBox b, double x, double y, double z, double px, double py, double pz) { wake(b); b.impulse(x, y, z, px, py, pz); }
    public void tick() { advance(.05, SUBSTEPS); }
    public void idleTick() { flushRemovals(); ensureCompounds(); collisionNanos = velocityNanos = positionNanos = sleepNanos = 0; milliseconds = 0; }
    public void sleepingTick(){long start=System.nanoTime();flushRemovals();ensureCompounds();collisionNanos=velocityNanos=positionNanos=sleepNanos=0;tickId++;lastScan=false;idleSteps(KernelConstants.WORLD_HZ/20);milliseconds=(System.nanoTime()-start)/1e6;}

    public void advance(double elapsed, int substeps) {
        if (!Double.isFinite(elapsed) || elapsed <= 0 || substeps < 1) throw new IllegalArgumentException("Invalid physics step");
        flushRemovals();
        ensureCompounds();
        long start = System.nanoTime();
        mark = start;
        collisionNanos = velocityNanos = positionNanos = sleepNanos = 0;
        boolean anyFree = false;
        for (int i = 0; i < bodies.size(); i++) if (!bodies.get(i).anchored) { anyFree = true; break; }
        if (!anyFree) { milliseconds = (System.nanoTime() - start) / 1e6; return; }
        long epoch = voxels.changeEpoch();
        boolean scan = epoch == VoxelSource.UNKNOWN_EPOCH || epoch != scanEpoch;
        int total = bodies.size();
        ensure(total);
        if (inert.length < total) { int m = Math.max(total, inert.length * 2); inert = new byte[m]; placed = new int[m]; mobile = new int[m]; placedRev = new long[m]; placedSign = new byte[m]; }
        mobileCount = 0;
        boolean sweep = (tickId & 255) == 255;
        for (int i = 0; i < bodies.size(); i++) {
            RigidBox b = bodies.get(i);
            boolean deferred = b.activationDelay > 0;
            if (b.deferred != deferred) b.deferred = deferred;
            if (deferred) b.activationDelay--;
            boolean shifted = b.anchored && (b.loadX != b.position.x || b.loadY != b.position.y || b.loadZ != b.position.z);
            boolean cached = !scan && (b.sleeping && !b.anchored || b.anchored && !shifted);
            if (!cached) { b.unloaded = !voxels.loaded(b.position.x, b.position.z); b.loadX = b.position.x; b.loadY = b.position.y; b.loadZ = b.position.z; }
            boolean frozen = b.importPending || b.limitFrozen || deferred || b.jointIncomplete || b.scriptJointIncomplete || b.unloaded;
            if (b.frozen != frozen) b.frozen = frozen;
            if (sweep && b.piecesFrom != null && worldStep - b.pieceUsed > PIECE_IDLE) { b.pieces = null; b.piecesFrom = null; b.pieceBounds = b.pieceLoose = null; b.piecePosed = null; b.pieceTree = null; }
            if (b.anchored) {
                inert[i] = (byte) (b.frozen || !b.canCollide ? 2 : 1);
                fastAt[i] = false;
                byte sign = (byte) ((b.frozen ? 1 : 0) | (b.limitFrozen ? 2 : 0) | (b.canCollide ? 4 : 0));
                if (shifted || placedRev[i] != b.poseRevision || placedSign[i] != sign) { placed[i] = 0; placedRev[i] = b.poseRevision; placedSign[i] = sign; }
            } else { inert[i] = 0; placed[i] = 0; mobile[mobileCount++] = i; }
            if (scan && b.sleeping && !b.anchored) {
                long revision = revision(b, .1);
                if (revision != b.terrainRevision) wake(b);
                b.terrainRevision = revision;
            }
        }
        scanEpoch = epoch;
        lastScan = scan;
        mobileCompounds.clear();
        for (int i = 0; i < compounds.size(); i++) { FixedJointCompound compound = compounds.get(i); compound.prepare(); if (!compound.body.anchored) mobileCompounds.add(compound); }
        tickId++;
        if (!explosionPairs.isEmpty()) { var it = explosionPairs.values().iterator(); while (it.hasNext()) if (it.nextLong() <= worldStep + 1) it.remove(); }
        if (TRACE) lap(0);
        int count = Math.max(1, (int) Math.round(elapsed * KernelConstants.WORLD_HZ));
        int awake = 0;
        for (int k = 0; k < mobileCount; k++) if (bodies.get(mobile[k]).invMass() > 0) awake++;
        persistentAllowed=INCREMENTAL&&bodies.size()>=1500&&awake*4<bodies.size();
        stride = 1;
        double wantCell = awake >= FINE_HASH ? KernelConstants.CELL / 2.0 : KernelConstants.CELL;
        if (wantCell != cell) { cell = wantCell; gridRevision++; java.util.Arrays.fill(hashLevel, 0, Math.min(hashLevel.length, bodies.size()), 0); relevel = true; }
        boolean lod = LOD && count == KernelConstants.WORLD_HZ / 20;
        int steps = count;
        if (awake == 0) { idleSteps(count); lodBoost = 0; lodCost = 0; lod = false; }
        else {
            if (lod) { steps = lodSteps(awake); stride = count / steps; }
            kernel.solveWorkers = workers;
            wakeScale = LOD_WAKE_FIXED > 0 && stride > 1 ? LOD_WAKE_FIXED : Math.pow(stride, LOD_WAKE);
            wakeDepth = awake >= FINE_HASH ? BULK_WAKE_DEPTH : KernelConstants.WAKE_DEPTH;
            storage.toleranceScale = LOD_TOLERANCE_FIXED > 0 && stride > 1 ? LOD_TOLERANCE_FIXED : Math.pow(stride, LOD_TOLERANCE);
            for (int i = 0; i < steps; i++) stepWorld();
            stride = 1;
        }
        milliseconds = (System.nanoTime() - start) / 1e6;
        if (lod) throttle(steps);
    }

    public void markExplosion(java.util.Collection<RigidBox> parts) {
        explosionRevision++;
        List<RigidBox> list = new ArrayList<>();
        for (RigidBox b : parts) if (!b.anchored) list.add(b);
        list.sort(Comparator.comparingInt(b -> b.id));
        int batch = Math.max(20, (list.size() + 2) / 3);
        if (list.size() >= 40) for (int i = 0; i < list.size(); i++) list.get(i).activationDelay = Math.max(list.get(i).activationDelay, i / batch);
        int n = list.size();
        double[] box = new double[6 * n];
        for (int i = 0; i < n; i++) { Bounds e = list.get(i).bounds().expand(.012); box[i * 6] = e.minX(); box[i * 6 + 1] = e.minY(); box[i * 6 + 2] = e.minZ(); box[i * 6 + 3] = e.maxX(); box[i * 6 + 4] = e.maxY(); box[i * 6 + 5] = e.maxZ(); }
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (x, y) -> Double.compare(box[x * 6], box[y * 6]));
        for (int oi = 0; oi < n; oi++) {
            int i = order[oi], p = i * 6;
            for (int oj = oi + 1; oj < n; oj++) {
                int j = order[oj], q = j * 6;
                if (box[q] > box[p + 3]) break;
                if (box[p + 4] >= box[q + 1] && box[p + 1] <= box[q + 4] && box[p + 5] >= box[q + 2] && box[p + 2] <= box[q + 5]) {
                    RigidBox a = list.get(i), b = list.get(j);
                    long key = pairKey(a.id, b.id);
                    explosionPairs.put(key, worldStep + 24 + Math.max(a.activationDelay, b.activationDelay) * 12L);
                }
            }
        }
    }

    void join(RigidBox body) { flushRemovals(); AutoJoints.join(this, body, bodies); }
    void glue(RigidBox a, RigidBox b, int faceA) { if (a.solverBody() != b.solverBody()) glue.add(new Glue(a, b, faceA)); }
    boolean glueIntact(RigidBox a, RigidBox b) { for (int i = 0; i < glue.size(); i++) if (glue.get(i).involves(a) && glue.get(i).involves(b) && !glue.get(i).broken) return true; return false; }

    /** Steps with no awake body: a full step would only move the step counter, settle the hash levels and age out the manifolds, so do exactly that. */
    private void idleSteps(int count) {
        ensure(bodies.size());
        boolean persistent=persistentAllowed;
        if(persistent!=persistentHash){persistentHash=persistent;gridRevision++;}
        if(persistentHash&&persistentGrid.begin(bodies.size(),gridRevision))freshPlacement();
        if (lastScan || relevel) for (int i = 0; i < bodies.size(); i++) { RigidBox b = bodies.get(i); if (!b.frozen && b.canCollide) updateLevel(i, b); }
        relevel = false;
        pairCount = 0;
        kernel.begin();
        for (int s = 0; s < count; s++) {
            worldStep++;
            commitAges();
            if (!glue.isEmpty() && worldStep % KernelConstants.SAMPLE_SKIP == 0) glue.removeIf(Glue::broken);
        }
        awakeBodies = 0;
    }

    private static final boolean LOD = !Boolean.getBoolean("roblocraft.physics.nolod");
    private static final int[] LOD_STEPS = {12, 6, 4, 3};
    private static final double LOD_BASE = Double.parseDouble(System.getProperty("roblocraft.physics.lodLoad", "320"));
    private static final double[] LOD_UP = {LOD_BASE, LOD_BASE * 2.5, Double.parseDouble(System.getProperty("roblocraft.physics.lodTop", String.valueOf(LOD_BASE * 5)))};
    private int stride = 1, lodLevel;
    private double wakeScale = 1;
    private int wakeDepth = KernelConstants.WAKE_DEPTH;
    private static final int BULK_WAKE_DEPTH = Integer.getInteger("roblocraft.physics.bulkWakeDepth", KernelConstants.WAKE_DEPTH);
    private static final double LOD_WAKE_FIXED = Double.parseDouble(System.getProperty("roblocraft.physics.lodWakeFixed", "9"));
    private static final double LOD_TOLERANCE_FIXED = Double.parseDouble(System.getProperty("roblocraft.physics.lodToleranceFixed", "9"));
    private static final double LOD_WAKE = Double.parseDouble(System.getProperty("roblocraft.physics.lodWake", "2"));
    private static final double LOD_TOLERANCE = Double.parseDouble(System.getProperty("roblocraft.physics.lodTolerance", "2"));

    private int lodSteps(int awake) {
        double load = awake;
        int level = lodLevel;
        while (level < LOD_UP.length && load > LOD_UP[level]) level++;
        while (level > 0 && load < LOD_UP[level - 1] * .75) level--;
        lodLevel = level;
        return LOD_STEPS[Math.min(LOD_STEPS.length - 1, level + lodBoost)];
    }

    private static final double LOD_BUDGET = Double.parseDouble(System.getProperty("roblocraft.physics.lodBudget", "40"));
    private static final int LOD_HOLD = 20;
    public boolean paced;
    private int lodBoost, lodHold;
    private double lodCost;

    private void throttle(int steps) {
        if (!paced || LOD_BUDGET <= 0) return;
        lodCost += (milliseconds - lodCost) * .2;
        if (lodHold > 0) { lodHold--; return; }
        int index = 0;
        while (index < LOD_STEPS.length - 1 && LOD_STEPS[index] != steps) index++;
        if (LOD_STEPS[index] != steps) return;
        if (lodCost > LOD_BUDGET && index < LOD_STEPS.length - 1) { lodBoost++; lodHold = LOD_HOLD; lodCost *= (double) LOD_STEPS[index + 1] / steps; }
        else if (lodBoost > 0 && index > 0 && lodCost * LOD_STEPS[index - 1] / steps < LOD_BUDGET * .7) { lodBoost--; lodHold = LOD_HOLD; lodCost *= (double) LOD_STEPS[index - 1] / steps; }
    }

    private boolean crossed(int period) { return worldStep / period != (worldStep - stride) / period; }

    private void stepWorld() {
        worldStep += stride;
        long t0 = System.nanoTime();
        if (head == null) { head = new int[KernelConstants.BUCKETS * KernelConstants.HASH_LEVELS]; stamp = new int[head.length]; awakeStamp = new int[head.length]; }
        if (++hashGen == Integer.MAX_VALUE) { java.util.Arrays.fill(stamp, 0); java.util.Arrays.fill(awakeStamp, 0); hashGen = 1; }
        nodes = 0;
        pairCount = 0;
        adjBuilt = false;
        java.util.Arrays.fill(levelBodies, 0);
        kept = 0;
        if (++pointGen == Integer.MAX_VALUE) { java.util.Arrays.fill(pointStamp, 0); pointGen = 1; }
        ensure(bodies.size());
        boolean persistent=persistentAllowed;
        if(persistent!=persistentHash){persistentHash=persistent;gridRevision++;}
        if(persistentHash&&persistentGrid.begin(bodies.size(),gridRevision))freshPlacement();
        simCount = bodies.size();
        java.util.Arrays.fill(simOf, 0, bodies.size(), -1);
        for (int i = 0; i < bodies.size(); i++) {
            if (persistentHash) {
                int at = placed[i];
                if (at == placedGen) { levelBodies[hashLevel[i]]++; continue; }
                if (at == -placedGen) continue;
            }
            RigidBox b = bodies.get(i);
            if (b.frozen && !b.limitFrozen || !b.canCollide) {if(persistentHash){persistentGrid.remove(i);if(inert[i]!=0)placed[i]=-placedGen;}continue;}
            if (!Double.isFinite(b.position.x + b.position.y + b.position.z)) { if (persistentHash) persistentGrid.remove(i); java.util.Arrays.fill(aabb, i * 6, i * 6 + 6, Double.NaN); continue; }
            insert(i, b);
            if (TRACE) inserted++;
            if (persistentHash && inert[i] != 0) placed[i] = placedGen;
        }
        if (TRACE) lap(1);
        queryPhase();
        if (TRACE) lap(2);
        wakeFast();
        wakeMechanisms();
        if (TRACE) lap(3);
        kernel.begin(KernelConstants.WORLD_DT * stride);
        for (int k = 0; k < mobileCount; k++) {
            int i = mobile[k];
            RigidBox b = bodies.get(i);
            if (b.compound != null || b.anchored || b.sleeping || b.frozen) continue;
            simOf[i] = kernel.add(b);
        }
        for (int i = 0; i < mobileCompounds.size(); i++) {
            RigidBox b = mobileCompounds.get(i).body;
            if (b.anchored || b.sleeping || b.frozen) continue;
            int slot = kernel.add(b);
            for (RigidBox member : mobileCompounds.get(i).members) simOf[member.solverIndex] = slot;
        }
        for (int i = 0; i < glue.size(); i++) {
            Glue link = glue.get(i);
            kernel.joint(simOf[link.a.solverBody().solverIndex]);
            kernel.joint(simOf[link.b.solverBody().solverIndex]);
        }
        for (int i = 0; i < links.size(); i++) {
            SolverLinks.Link l = links.get(i);
            if (l.sa != null && l.sa.solverIndex >= 0) kernel.joint(simOf[l.sa.solverIndex]);
            if (l.sb != null && l.sb.solverIndex >= 0) kernel.joint(simOf[l.sb.solverIndex]);
        }
        floaters();
        if (TRACE) lap(4);
        boolean grace = !explosionPairs.isEmpty();
        if (shapedTouch.size() > 8192) { long old = worldStep - 4; shapedTouch.long2LongEntrySet().removeIf(e -> e.getLongValue() < old); }
        int[] masks = groupMasks;
        for (int i = 0; i < pairCount; i++) {
            RigidBox a = bodies.get(pairA[i]), b = bodies.get(pairB[i]);
            RigidBox sa0 = a.solverBody(), sb0 = b.solverBody();
            if (sa0 == sb0) continue;
            int sa = simOf[sa0.solverIndex], sb = simOf[sb0.solverIndex];
            if (sa < 0 && sb < 0) continue;
            if (!a.canCollide || !b.canCollide || !groups(masks, a.collisionGroup, b.collisionGroup)) continue;
            if (grace && !pairTerrain[i] && explosionPairs.get(pairKey[i]) > worldStep) continue;
            if (apart(pairA[i], pairB[i]) && (a.liveManifolds == 0 || b.liveManifolds == 0 || pairIndex.get(pairKey[i]) < 0)) continue;
            if (!pairFilter.test(a, b)) continue;
            if (!noCollide.isEmpty() && noCollide.contains(pairKey[i])) continue;
            if (GAPS && !pairClear.isEmpty() && a.piecesFrom == a.hulls && b.piecesFrom == b.hulls) {
                double until = pairClear.get(pairKey[i]);
                if (until == until) {
                    if (drift(a, b, pairKey[i]) < until) { a.pieceUsed = b.pieceUsed = worldStep; pairSkips++; continue; }
                }
            }
            RigidBox[] pa = pieces(a), pb = pieces(b);
            if (pa == null && pb == null) item(a, b, sa, sb, pairHidden[i], pairKey[i]);
            else {
                int before = itemsSeen;
                pairMoved = GAPS ? drift(a, b, pairKey[i]) : Double.NaN;
                Plan plan = GAPS && !plans.isEmpty() ? plans.get(pairKey[i]) : null;
                if (plan != null && pairMoved < plan.until && plan.flip == a.id > b.id && plan.fromA == a.hulls && plan.fromB == b.hulls) replay(plan, a, b, pairA[i], pairB[i], pa, pb, sa, sb, pairKey[i]);
                else {
                    if (plan != null) plans.remove(pairKey[i]);
                    shapedItems(a, b, pairA[i], pairB[i], pa, pb, sa, sb, pairKey[i]);
                    if (GAPS && !(itemsSeen == before && pairSlack(a, b, pairA[i], pairB[i], pa, pb, pairKey[i]) && pairRoom >= PLAN_NEAR)) plan(a, b, pairA[i], pairB[i], pa, pb, pairKey[i]);
                }
                pairMoved = Double.NaN;
            }
        }
        if (TRACE) lap(5);
        voxelContacts();
        if (TRACE) lap(6);
        narrowphase();
        collisionNanos += System.nanoTime() - t0;
        long t1 = System.nanoTime();
        if (TRACE) { kernel.nsPre = kernel.nsImpulse = kernel.nsPosition = kernel.nsJoints = 0; kernel.iterations = 0; kernel.callsTotal = kernel.callsSeparating = kernel.callsSkipped = 0; }
        countLinks();
        kernel.simulateJoints(kernelForces);
        if (TRACE) { phase[7] += kernel.nsPre; phase[8] += kernel.nsImpulse; phase[9] += kernel.nsPosition; phase[10] += kernel.nsJoints; iterationsSeen += kernel.iterations; callsSeen += kernel.callsTotal; separatingSeen += kernel.callsSeparating; skippedSeen += kernel.callsSkipped; contactsSeen += kernel.contacts; mark = System.nanoTime(); }
        velocityNanos += System.nanoTime() - t1;
        long t2 = System.nanoTime();
        for (int k = 0; k < mobileCount; k++) {
            int i = mobile[k], slot = simOf[i];
            if (slot < 0) continue;
            RigidBox b = bodies.get(i);
            if (b.compound == null) kernel.write(slot, b);
        }
        for (int i = 0; i < mobileCompounds.size(); i++) {
            FixedJointCompound compound = mobileCompounds.get(i);
            int slot = simOf[compound.members[0].solverIndex];
            if (slot >= 0) { kernel.write(slot, compound.body); compound.publish(); }
        }
        if (TRACE) lap(11);
        commitAges();
        if (TRACE) lap(12);
        positionNanos += System.nanoTime() - t2;
        long t3 = System.nanoTime();
        if (crossed(KernelConstants.SAMPLE_SKIP)) sample();
        if (TRACE) lap(13);
        if (crossed(KernelConstants.SLEEP_PERIOD)) sleepPass();
        if (!glue.isEmpty() && crossed(KernelConstants.SAMPLE_SKIP)) glue.removeIf(Glue::broken);
        if (TRACE) lap(14);
        sleepNanos += System.nanoTime() - t3;
        if (TRACE) {
            awakeBodies = 0;
            for (int k = 0; k < mobileCount; k++) { RigidBox b = bodies.get(mobile[k]); if (!b.anchored && !b.sleeping && !b.frozen) awakeBodies++; }
            lap(15); steps++; pairsSeen += pairCount; bodiesSeen += bodies.size(); awakeSeen += awakeBodies; }
    }

    /** True when the two bodies' bounds are more than APART blocks clear of each other, so the narrowphase could not produce a contact. */
    private boolean apart(int i, int j) {
        int p = i * 6, q = j * 6;
        return aabb[p + 3] + APART < aabb[q] || aabb[q + 3] + APART < aabb[p] || aabb[p + 4] + APART < aabb[q + 1] || aabb[q + 4] + APART < aabb[p + 1] || aabb[p + 5] + APART < aabb[q + 2] || aabb[q + 5] + APART < aabb[p + 2];
    }

    /** Narrowphase work of one step, collected in the order the contacts must reach the kernel: body pairs first, then bodies against voxel shapes. */
    private int itemCount, itemsSeen;
    /** Whether this step collects its items for the workers, decided from how many the step before had. */
    private boolean batch;
    private RigidBox[] itemA = new RigidBox[256], itemB = new RigidBox[256];
    private int[] itemSa = new int[256], itemSb = new int[256], itemHidden = new int[256];
    private long[] itemKey = new long[256], itemGroup = new long[256];
    private double[] itemMoved = new double[256], itemFloor = new double[256];
    // Geometry of each item (one slot per item when the step runs on workers, slot 0 otherwise): features to carry over, hit flag, contact points.
    private boolean[] outSwap = new boolean[256];
    private int[] outCount = new int[256], outExisting = new int[256], outF0 = new int[256], outF1 = new int[256], outWitness = new int[256], outAxis = new int[256];
    private double[] outPx = new double[256 * 8], outPy = new double[256 * 8], outPz = new double[256 * 8], outNx = new double[256 * 8], outNy = new double[256 * 8], outNz = new double[256 * 8], outSep = new double[256 * 8];
    private int[] outKind = new int[256 * 8], outP0 = new int[256 * 8], outP1 = new int[256 * 8], outOwner = new int[256 * 8];
    private ContactGeometry[] geometries;
    private final PhysicsWorkers.Chunks narrowJob = (worker, generation, from, to) -> { ContactGeometry g = geometries[worker]; for (int j = from; j < to; j++) narrow(this.narrowBase + j, g, j, generation); };

    private static RigidBox host(RigidBox body) { return body.pieceOf == null ? body : body.pieceOf; }

    private RigidBox[] pieces(RigidBox body) {
        ConvexShape[] shapes = body.hulls;
        if (shapes == null || shapes.length == 0 || body.ball || !HULLS) return null;
        body.pieceUsed = worldStep;
        if (body.piecesFrom != shapes) {
            body.gapEpoch = gapTop += GAP_RESET;
            body.pieces = new RigidBox[shapes.length];
            body.piecesFrom = shapes;
            body.pieceBounds = new double[shapes.length * 6];
            body.pieceLoose = new double[shapes.length * 6];
            body.piecePosed = new boolean[shapes.length];
            body.piecePose[6] = Double.NaN;
            body.pieceTree = null;
        }
        double[] pose = body.piecePose;
        Vector3d at = body.position;
        Quaterniond q = body.orientation;
        if (pose[0] != at.x || pose[1] != at.y || pose[2] != at.z || pose[3] != q.x || pose[4] != q.y || pose[5] != q.z || pose[6] != q.w) {
            pose[0] = at.x; pose[1] = at.y; pose[2] = at.z; pose[3] = q.x; pose[4] = q.y; pose[5] = q.z; pose[6] = q.w;
            if (body.pieceTree != null) body.pieceTree.valid = false;
            java.util.Arrays.fill(body.piecePosed, false);
            Vector3d x = body.axes[0], y = body.axes[1], z = body.axes[2];
            double[] loose = body.pieceLoose;
            for (int i = 0; i < shapes.length; i++) {
                ConvexShape shape = shapes[i];
                double cx = (shape.min[0] + shape.max[0]) * .5, cy = (shape.min[1] + shape.max[1]) * .5, cz = (shape.min[2] + shape.max[2]) * .5;
                double hx = (shape.max[0] - shape.min[0]) * .5, hy = (shape.max[1] - shape.min[1]) * .5, hz = (shape.max[2] - shape.min[2]) * .5;
                double wx = at.x + x.x * cx + y.x * cy + z.x * cz, wy = at.y + x.y * cx + y.y * cy + z.y * cz, wz = at.z + x.z * cx + y.z * cy + z.z * cz;
                double ex = Math.abs(x.x) * hx + Math.abs(y.x) * hy + Math.abs(z.x) * hz + LOOSE, ey = Math.abs(x.y) * hx + Math.abs(y.y) * hy + Math.abs(z.y) * hz + LOOSE, ez = Math.abs(x.z) * hx + Math.abs(y.z) * hy + Math.abs(z.z) * hz + LOOSE;
                int o = i * 6;
                loose[o] = wx - ex; loose[o + 1] = wy - ey; loose[o + 2] = wz - ez; loose[o + 3] = wx + ex; loose[o + 4] = wy + ey; loose[o + 5] = wz + ez;
            }
        }
        return body.pieces;
    }

    private static final double LOOSE = 1e-5;
    private static final int NARROW_BATCH = 16384;
    private int narrowBase;
    private static final int OUT_KEEP = 4096, OUT_PATIENCE = 1200, PIECE_IDLE = KernelConstants.WORLD_HZ * 20;

    private RigidBox piece(RigidBox body, int i) {
        RigidBox piece = body.pieces[i];
        if (body.piecePosed[i]) return piece;
        ConvexShape shape = body.piecesFrom[i];
        if (piece == null) {
            piece = body.pieces[i] = new RigidBox(body.id, new Vector3d(), new Vector3d(Math.max(shape.max[0] - shape.min[0], 1e-3), Math.max(shape.max[1] - shape.min[1], 1e-3), Math.max(shape.max[2] - shape.min[2], 1e-3)), body.material);
            piece.pieceOf = body;
            piece.pieceIndex = i;
            piece.hull = shape;
            piece.hullV = new double[shape.vertexCount * 3];
            piece.hullN = new double[shape.faceCount * 3];
            piece.hullD = new double[shape.faceCount];
        }
        Vector3d at = body.position, x = body.axes[0], y = body.axes[1], z = body.axes[2];
        double s = KernelConstants.STUD;
        double cx = (shape.min[0] + shape.max[0]) * .5, cy = (shape.min[1] + shape.max[1]) * .5, cz = (shape.min[2] + shape.max[2]) * .5;
        piece.position.set(at.x + x.x * cx + y.x * cy + z.x * cz, at.y + x.y * cx + y.y * cy + z.y * cz, at.z + x.z * cx + y.z * cy + z.z * cz);
        piece.orientation.set(body.orientation);
        piece.refresh();
        double lo0 = Double.POSITIVE_INFINITY, lo1 = lo0, lo2 = lo0, hi0 = Double.NEGATIVE_INFINITY, hi1 = hi0, hi2 = hi0;
        double[] v = shape.v, wv = piece.hullV;
        for (int k = 0; k < shape.vertexCount; k++) {
            double lx = v[k * 3], ly = v[k * 3 + 1], lz = v[k * 3 + 2];
            double wx = at.x + x.x * lx + y.x * ly + z.x * lz, wy = at.y + x.y * lx + y.y * ly + z.y * lz, wz = at.z + x.z * lx + y.z * ly + z.z * lz;
            wv[k * 3] = wx / s; wv[k * 3 + 1] = wy / s; wv[k * 3 + 2] = wz / s;
            if (wx < lo0) lo0 = wx; if (wy < lo1) lo1 = wy; if (wz < lo2) lo2 = wz;
            if (wx > hi0) hi0 = wx; if (wy > hi1) hi1 = wy; if (wz > hi2) hi2 = wz;
        }
        double[] bounds = body.pieceBounds;
        int o = i * 6;
        bounds[o] = lo0; bounds[o + 1] = lo1; bounds[o + 2] = lo2; bounds[o + 3] = hi0; bounds[o + 4] = hi1; bounds[o + 5] = hi2;
        double[] n = shape.n, wn = piece.hullN, wd = piece.hullD;
        for (int f = 0; f < shape.faceCount; f++) {
            double lx = n[f * 3], ly = n[f * 3 + 1], lz = n[f * 3 + 2];
            double wx = x.x * lx + y.x * ly + z.x * lz, wy = x.y * lx + y.y * ly + z.y * lz, wz = x.z * lx + y.z * ly + z.z * lz;
            wn[f * 3] = wx; wn[f * 3 + 1] = wy; wn[f * 3 + 2] = wz;
            int p = shape.face[f][0];
            wd[f] = wx * wv[p * 3] + wy * wv[p * 3 + 1] + wz * wv[p * 3 + 2];
        }
        double lx = shape.center[0], ly = shape.center[1], lz = shape.center[2];
        piece.hullC[0] = (at.x + x.x * lx + y.x * ly + z.x * lz) / s; piece.hullC[1] = (at.y + x.y * lx + y.y * ly + z.y * lz) / s; piece.hullC[2] = (at.z + x.z * lx + y.z * ly + z.z * lz) / s;
        piece.friction = body.friction; piece.elasticity = body.elasticity; piece.frictionWeight = body.frictionWeight; piece.elasticityWeight = body.elasticityWeight; piece.physical = body.physical;
        body.piecePosed[i] = true;
        return piece;
    }

    static boolean near(double[] p, int i, double[] q, int j) {
        return !(p[i + 3] + APART < q[j] || q[j + 3] + APART < p[i] || p[i + 4] + APART < q[j + 1] || q[j + 4] + APART < p[i + 1] || p[i + 5] + APART < q[j + 2] || q[j + 5] + APART < p[i + 2]);
    }

    private static final int TREE_PIECES = Integer.getInteger("roblocraft.physics.treePieces", 12);
    private int[] pieceHits = new int[64];

    private static PieceTree tree(RigidBox body, RigidBox[] pieces) {
        if (pieces == null || pieces.length < TREE_PIECES) return null;
        PieceTree t = body.pieceTree;
        if (t == null) t = body.pieceTree = new PieceTree();
        if (!t.valid) t.build(body.pieceLoose, pieces.length);
        return t;
    }

    private static boolean reaches(double[] box, int at, RigidBox other, PieceTree tree, int count) {
        if (tree != null) return tree.touches(box, at);
        double[] loose = other.pieceLoose;
        for (int j = 0; j < count; j++) if (near(box, at, loose, j * 6)) return true;
        return false;
    }

    private int outerHits(PieceTree tree, int other) {
        int n = tree.query(aabb, other * 6);
        if (pieceHits.length < n) pieceHits = new int[Math.max(n, pieceHits.length * 2)];
        System.arraycopy(tree.hits, 0, pieceHits, 0, n);
        return n;
    }

    private static long pieceKey(long key, int i, int j) {
        long z = key + 0x9E3779B97F4A7C15L * ((((long) i + 2) << 21) | (j + 2));
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private void shapedItems(RigidBox a, RigidBox b, int ia, int ib, RigidBox[] pa, RigidBox[] pb, int sa, int sb, long key) {
        int na = pa == null ? 1 : pa.length, nb = pb == null ? 1 : pb.length;
        double[] ab = pa == null ? aabb : a.pieceBounds, bb = pb == null ? aabb : b.pieceBounds;
        int a0 = pa == null ? ia * 6 : 0, b0 = pb == null ? ib * 6 : 0;
        boolean flip = a.id > b.id;
        PieceTree ta = tree(a, pa), tb = tree(b, pb);
        int ni = ta == null ? na : outerHits(ta, ib);
        boolean gaps = GAPS && !clearUntil.isEmpty();
        double moved = pairMoved;
        for (int u = 0; u < ni; u++) {
            int i = ta == null ? u : pieceHits[u];
            int x = a0 + i * 6;
            RigidBox p = a;
            if (pa != null) {
                if (ta == null && !near(a.pieceLoose, x, aabb, ib * 6)) continue;
                if (!a.piecePosed[i] && pb != null && !reaches(a.pieceLoose, x, b, tb, nb)) continue;
                if (gaps && !a.piecePosed[i] && (pb == null ? stillClear(flip ? pieceKey(key, -1, i) : pieceKey(key, i, -1), moved) : allClear(a, i, b, tb, nb, key, flip, moved))) { gapSkips++; continue; }
                p = piece(a, i);
            }
            if (!near(ab, x, aabb, ib * 6)) continue;
            int nj = tb == null ? nb : tb.query(ab, x);
            for (int w = 0; w < nj; w++) {
                int j = tb == null ? w : tb.hits[w];
                int y = b0 + j * 6;
                int ki = pa == null ? -1 : i, kj = pb == null ? -1 : j;
                long pieceKey = flip ? pieceKey(key, kj, ki) : pieceKey(key, ki, kj);
                if (gaps) {
                    double until = clearUntil.get(pieceKey);
                    if (until == until) {
                        if (moved < until) { gapSkips++; continue; }
                    }
                }
                RigidBox r = b;
                if (pb != null) {
                    if (tb == null && !near(ab, x, b.pieceLoose, y)) continue;
                    r = piece(b, j);
                }
                if (!near(ab, x, bb, y)) continue;
                item(p, r, sa, sb, 0, pieceKey, key);
            }
        }
    }

    private static final int PLAN_PAIRS = 4096, PLAN_LIMIT = 100_000, PLAN_STEPS = 4;
    private static final double PLAN_NEAR = Double.parseDouble(System.getProperty("roblocraft.physics.planNear", ".5")), PLAN_FAR = 2;
    private static final class Plan { double until; int[] pairs; boolean flip; ConvexShape[] fromA, fromB; }
    private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Plan> plans = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    private long[] planPairs = new long[128];
    private long planRuns;
    private double pairRoom, pairStep;

    private void replay(Plan plan, RigidBox a, RigidBox b, int ia, int ib, RigidBox[] pa, RigidBox[] pb, int sa, int sb, long key) {
        boolean flip = plan.flip;
        double[] ab = pa == null ? aabb : a.pieceBounds, bb = pb == null ? aabb : b.pieceBounds;
        int a0 = pa == null ? ia * 6 : 0, b0 = pb == null ? ib * 6 : 0;
        double moved = pairMoved;
        double[] la = pa == null ? aabb : a.pieceLoose, lb = pb == null ? aabb : b.pieceLoose;
        int[] pairs = plan.pairs;
        boolean gaps = GAPS && !clearUntil.isEmpty();
        for (int n = 0; n < pairs.length; n += 2) {
            int ki = pairs[n], kj = pairs[n + 1];
            int x = a0 + Math.max(ki, 0) * 6, y = b0 + Math.max(kj, 0) * 6;
            if (!near(la, x, lb, y)) continue;
            long pieceKey = flip ? pieceKey(key, kj, ki) : pieceKey(key, ki, kj);
            if (gaps) {
                double until = clearUntil.get(pieceKey);
                if (until == until && moved < until) { gapSkips++; continue; }
            }
            RigidBox p = ki < 0 ? a : piece(a, ki), r = kj < 0 ? b : piece(b, kj);
            if (!near(ab, x, bb, y)) continue;
            item(p, r, sa, sb, 0, pieceKey, key);
        }
        planRuns++;
    }

    private void plan(RigidBox a, RigidBox b, int ia, int ib, RigidBox[] pa, RigidBox[] pb, long key) {
        double stud = KernelConstants.STUD, near = Math.max(PLAN_NEAR, PLAN_STEPS * pairStep / GAP_SAFE);
        if (near > PLAN_FAR) return;
        double close = near * stud, slack = Math.max(PAIR_REACH, near * 2) * stud;
        int planCount = 0;
        int na = pa == null ? 1 : pa.length, nb = pb == null ? 1 : pb.length;
        PieceTree ta = tree(a, pa), tb = tree(b, pb);
        int ni = na;
        if (ta != null) {
            ni = ta.reach(aabb, ib * 6, slack);
            if (pieceHits.length < ni) pieceHits = new int[Math.max(ni, pieceHits.length * 2)];
            System.arraycopy(ta.hits, 0, pieceHits, 0, ni);
        }
        for (int u = 0; u < ni; u++) {
            int i = ta == null ? u : pieceHits[u];
            double[] p = pa == null ? aabb : a.piecePosed[i] ? a.pieceBounds : a.pieceLoose;
            int x = pa == null ? ia * 6 : i * 6;
            if (gap(p, x, aabb, ib * 6) >= slack) continue;
            int nj = tb == null ? nb : tb.reach(p, x, slack);
            for (int w = 0; w < nj; w++) {
                int j = tb == null ? w : tb.hits[w];
                double[] q = pb == null ? aabb : b.piecePosed[j] ? b.pieceBounds : b.pieceLoose;
                int y = pb == null ? ib * 6 : j * 6;
                double g = gap(p, x, q, y);
                if (g >= slack) continue;
                if (g > close) { slack = g; continue; }
                int ki = pa == null ? -1 : i, kj = pb == null ? -1 : j;
                if (planCount >= PLAN_PAIRS) return;
                if (planCount == planPairs.length) planPairs = java.util.Arrays.copyOf(planPairs, planPairs.length * 2);
                planPairs[planCount++] = (long) ki << 32 | kj & 0xffffffffL;
            }
        }
        if (planCount == 0) return;
        java.util.Arrays.sort(planPairs, 0, planCount);
        Plan plan = new Plan();
        plan.pairs = new int[planCount * 2];
        for (int n = 0; n < planCount; n++) { plan.pairs[n * 2] = (int) (planPairs[n] >> 32); plan.pairs[n * 2 + 1] = (int) planPairs[n]; }
        plan.until = pairMoved + Math.min(slack / stud, GAP_CAP) * GAP_SAFE;
        plan.flip = a.id > b.id;
        plan.fromA = a.hulls;
        plan.fromB = b.hulls;
        if (plans.size() > PLAN_LIMIT) plans.clear();
        plans.put(key, plan);
    }

    private static final boolean GAPS = !Boolean.getBoolean("roblocraft.physics.nogaps");
    private static final double GAP_MIN = .002, GAP_SAFE = .9, GAP_CAP = 4, GAP_RESET = 16, GAP_STEPS = 2;
    private static final int DRIFT_LIMIT = 100_000;
    private static final int GAP_LIMIT = 400_000;
    private final it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap clearUntil = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap(16384, 0.5f);
    { clearUntil.defaultReturnValue(Double.NaN); }
    private double[] outGap = new double[256];
    private long gapSkips;
    private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap driftSlot = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
    { driftSlot.defaultReturnValue(-1); }
    private double[] driftPose = new double[256 * 7], driftSum = new double[256], driftStep = new double[256];
    private long[] driftSeen = new long[256];
    private int[] driftFrame = new int[256];
    private int driftCount;
    private double driftTop, gapTop, pairMoved = Double.NaN, pairFloor = GAP_MIN;

    private double drift(RigidBox a, RigidBox b, long key) {
        if (a.radius < b.radius || a.radius == b.radius && a.id > b.id) { RigidBox swap = a; a = b; b = swap; }
        Quaterniond q = a.orientation, r = b.orientation;
        double dx = b.position.x - a.position.x, dy = b.position.y - a.position.y, dz = b.position.z - a.position.z;
        double qx = -q.x, qy = -q.y, qz = -q.z, qw = q.w;
        double tx = 2 * (qy * dz - qz * dy), ty = 2 * (qz * dx - qx * dz), tz = 2 * (qx * dy - qy * dx);
        double px = dx + qw * tx + (qy * tz - qz * ty), py = dy + qw * ty + (qz * tx - qx * tz), pz = dz + qw * tz + (qx * ty - qy * tx);
        double rx = qw * r.x + qx * r.w + qy * r.z - qz * r.y, ry = qw * r.y - qx * r.z + qy * r.w + qz * r.x;
        double rz = qw * r.z + qx * r.y - qy * r.x + qz * r.w, rw = qw * r.w - qx * r.x - qy * r.y - qz * r.z;
        int s = driftSlot.get(key), o;
        if (s < 0) {
            if (driftCount >= DRIFT_LIMIT) { driftSlot.clear(); driftCount = 0; }
            s = driftCount++;
            if (s >= driftSum.length) { int n = driftSum.length * 2; driftPose = java.util.Arrays.copyOf(driftPose, n * 7); driftSum = java.util.Arrays.copyOf(driftSum, n); driftStep = java.util.Arrays.copyOf(driftStep, n); driftSeen = java.util.Arrays.copyOf(driftSeen, n); driftFrame = java.util.Arrays.copyOf(driftFrame, n); }
            driftSlot.put(key, s);
            driftSum[s] = driftTop += GAP_RESET;
            driftStep[s] = 0;
            o = s * 7;
        } else {
            o = s * 7;
            if (driftSeen[s] != worldStep) {
                double ex = px - driftPose[o], ey = py - driftPose[o + 1], ez = pz - driftPose[o + 2];
                double dot = Math.abs(rx * driftPose[o + 3] + ry * driftPose[o + 4] + rz * driftPose[o + 5] + rw * driftPose[o + 6]);
                double d = (Math.sqrt(ex * ex + ey * ey + ez * ez) + (dot >= 1 ? 0 : 2 * b.radius * Math.sqrt(1 - dot * dot))) / KernelConstants.STUD;
                if (!(d == d) || driftFrame[s] != a.id) d = GAP_RESET;
                driftSum[s] += d;
                driftStep[s] = d;
                if (driftSum[s] > driftTop) driftTop = driftSum[s];
                if (TRACE) drifts++;
            }
        }
        driftPose[o] = px; driftPose[o + 1] = py; driftPose[o + 2] = pz; driftPose[o + 3] = rx; driftPose[o + 4] = ry; driftPose[o + 5] = rz; driftPose[o + 6] = rw;
        driftSeen[s] = worldStep;
        driftFrame[s] = a.id;
        pairStep = driftStep[s];
        pairFloor = Math.max(GAP_MIN, GAP_STEPS * pairStep / GAP_SAFE);
        return driftSum[s] + a.gapEpoch + b.gapEpoch;
    }

    private static final double PAIR_REACH = Double.parseDouble(System.getProperty("roblocraft.physics.pairReach", "3"));
    private final it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap pairClear = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap(4096, 0.5f);
    { pairClear.defaultReturnValue(Double.NaN); }
    private long pairSkips;

    static double gap(double[] p, int i, double[] q, int j) {
        return Math.max(Math.max(q[j] - p[i + 3], p[i] - q[j + 3]), Math.max(Math.max(q[j + 1] - p[i + 4], p[i + 1] - q[j + 4]), Math.max(q[j + 2] - p[i + 5], p[i + 2] - q[j + 5])));
    }

    private boolean pairSlack(RigidBox a, RigidBox b, int ia, int ib, RigidBox[] pa, RigidBox[] pb, long key) {
        double stud = KernelConstants.STUD, slack = PAIR_REACH * stud, moved = pairMoved;
        boolean flip = a.id > b.id;
        int na = pa == null ? 1 : pa.length, nb = pb == null ? 1 : pb.length;
        PieceTree ta = tree(a, pa), tb = tree(b, pb);
        int ni = na;
        if (ta != null) {
            ni = ta.reach(aabb, ib * 6, slack);
            if (pieceHits.length < ni) pieceHits = new int[Math.max(ni, pieceHits.length * 2)];
            System.arraycopy(ta.hits, 0, pieceHits, 0, ni);
        }
        for (int u = 0; u < ni; u++) {
            int i = ta == null ? u : pieceHits[u];
            double[] p = pa == null ? aabb : a.piecePosed[i] ? a.pieceBounds : a.pieceLoose;
            int x = pa == null ? ia * 6 : i * 6;
            if (gap(p, x, aabb, ib * 6) >= slack) continue;
            int nj = tb == null ? nb : tb.reach(p, x, slack);
            for (int w = 0; w < nj; w++) {
                int j = tb == null ? w : tb.hits[w];
                double[] q = pb == null ? aabb : b.piecePosed[j] ? b.pieceBounds : b.pieceLoose;
                int y = pb == null ? ib * 6 : j * 6;
                double g = gap(p, x, q, y);
                if (g >= slack) continue;
                if (g <= APART) {
                    int ki = pa == null ? -1 : i, kj = pb == null ? -1 : j;
                    double until = clearUntil.get(flip ? pieceKey(key, kj, ki) : pieceKey(key, ki, kj));
                    if (!(until == until) || until <= moved) return false;
                    g = (until - moved) * stud;
                    if (g >= slack) continue;
                }
                slack = g;
                if (slack <= pairFloor * stud) return false;
            }
        }
        if (pairClear.size() > GAP_LIMIT) pairClear.clear();
        pairRoom = slack / stud;
        pairClear.put(key, moved + Math.min(pairRoom, GAP_CAP) * GAP_SAFE);
        return true;
    }

    private boolean stillClear(long pieceKey, double moved) {
        double until = clearUntil.get(pieceKey);
        return until == until && moved < until;
    }

    private boolean allClear(RigidBox a, int i, RigidBox b, PieceTree tb, int nb, long key, boolean flip, double moved) {
        double[] loose = a.pieceLoose;
        int x = i * 6;
        if (tb != null) {
            int n = tb.query(loose, x);
            for (int w = 0; w < n; w++) if (!stillClear(flip ? pieceKey(key, tb.hits[w], i) : pieceKey(key, i, tb.hits[w]), moved)) return false;
            return n > 0;
        }
        double[] other = b.pieceLoose;
        boolean any = false;
        for (int j = 0; j < nb; j++) {
            if (!near(loose, x, other, j * 6)) continue;
            any = true;
            if (!stillClear(flip ? pieceKey(key, j, i) : pieceKey(key, i, j), moved)) return false;
        }
        return any;
    }

    private boolean shapedOverlap(RigidBox a, RigidBox b, int ia, int ib) {
        RigidBox[] pa = pieces(a), pb = pieces(b);
        if (pa == null && pb == null) return geometry.overlaps(a, b);
        int na = pa == null ? 1 : pa.length, nb = pb == null ? 1 : pb.length;
        double[] ab = pa == null ? aabb : a.pieceBounds, bb = pb == null ? aabb : b.pieceBounds;
        int a0 = pa == null ? ia * 6 : 0, b0 = pb == null ? ib * 6 : 0;
        PieceTree ta = tree(a, pa), tb = tree(b, pb);
        int ni = ta == null ? na : outerHits(ta, ib);
        for (int u = 0; u < ni; u++) {
            int i = ta == null ? u : pieceHits[u];
            int x = a0 + i * 6;
            RigidBox p = a;
            if (pa != null) {
                if (ta == null && !near(a.pieceLoose, x, aabb, ib * 6)) continue;
                p = piece(a, i);
            }
            if (!near(ab, x, aabb, ib * 6)) continue;
            int nj = tb == null ? nb : tb.query(ab, x);
            for (int w = 0; w < nj; w++) {
                int j = tb == null ? w : tb.hits[w];
                int y = b0 + j * 6;
                RigidBox r = b;
                if (pb != null) {
                    if (tb == null && !near(ab, x, b.pieceLoose, y)) continue;
                    r = piece(b, j);
                }
                if (!near(ab, x, bb, y)) continue;
                if (p.ball || r.ball ? geometry.overlaps(p, r) : geometry.hullOverlaps(p, r)) return true;
            }
        }
        return false;
    }

    private void item(RigidBox a, RigidBox b, int sa, int sb, int hidden, long key) { item(a, b, sa, sb, hidden, key, NO_GROUP); }

    private void item(RigidBox a, RigidBox b, int sa, int sb, int hidden, long key, long group) {
        itemsSeen++;
        if (!batch) {
            // a small step runs each item as it is found, which keeps its bodies in cache; only a step big enough for the workers is collected first
            itemA[0] = a; itemB[0] = b; itemSa[0] = sa; itemSb[0] = sb; itemHidden[0] = hidden; itemKey[0] = key; itemGroup[0] = group; itemMoved[0] = pairMoved; itemFloor[0] = pairFloor;
            narrow(0, geometry, 0, 0);
            commit(0, 0);
            return;
        }
        int i = itemCount++;
        if (i >= itemA.length) {
            int n = itemA.length * 2;
            itemA = java.util.Arrays.copyOf(itemA, n); itemB = java.util.Arrays.copyOf(itemB, n);
            itemSa = java.util.Arrays.copyOf(itemSa, n); itemSb = java.util.Arrays.copyOf(itemSb, n); itemHidden = java.util.Arrays.copyOf(itemHidden, n); itemKey = java.util.Arrays.copyOf(itemKey, n); itemGroup = java.util.Arrays.copyOf(itemGroup, n);
            itemMoved = java.util.Arrays.copyOf(itemMoved, n); itemFloor = java.util.Arrays.copyOf(itemFloor, n);
        }
        itemA[i] = a; itemB[i] = b; itemSa[i] = sa; itemSb[i] = sb; itemHidden[i] = hidden; itemKey[i] = key; itemGroup[i] = group; itemMoved[i] = pairMoved; itemFloor[i] = pairFloor;
    }

    private int outSlack;

    private void ensureOut(int slots) {
        int have = outCount.length;
        if (have >= slots) {
            if (have <= OUT_KEEP || (long) slots * 4 > have) { outSlack = 0; return; }
            if (++outSlack < OUT_PATIENCE) return;
            have = 0;
        }
        outSlack = 0;
        int n = have == 0 ? Math.max(OUT_KEEP, slots * 2) : Math.max(slots, have * 2);
        outSwap = new boolean[n];
        outGap = new double[n];
        outCount = new int[n]; outExisting = new int[n]; outF0 = new int[n]; outF1 = new int[n]; outWitness = new int[n]; outAxis = new int[n];
        outPx = new double[n * 8]; outPy = new double[n * 8]; outPz = new double[n * 8]; outNx = new double[n * 8]; outNy = new double[n * 8]; outNz = new double[n * 8]; outSep = new double[n * 8];
        outKind = new int[n * 8]; outP0 = new int[n * 8]; outP1 = new int[n * 8]; outOwner = new int[n * 8];
    }

    /** Runs the geometry of every collected item, on workers when the step is big enough, then hands the contacts to the kernel in item order. */
    private void narrowphase() {
        if (batch) {
            int n = itemCount;
            if (geometries == null) { geometries = new ContactGeometry[PhysicsWorkers.LIMIT]; geometries[0] = geometry; for (int i = 1; i < geometries.length; i++) geometries[i] = new ContactGeometry(); }
            long t = TRACE ? System.nanoTime() : 0;
            for (int base = 0; base < n; base += NARROW_BATCH) {
                int count = Math.min(NARROW_BATCH, n - base);
                narrowBase = base;
                ensureOut(count);
                PhysicsWorkers.execute(narrowJob, count, workers);
                if (TRACE) { phase[17] += System.nanoTime() - t; t = System.nanoTime(); }
                for (int j = 0; j < count; j++) commit(base + j, j);
                if (TRACE) { phase[18] += System.nanoTime() - t; t = System.nanoTime(); }
            }
            java.util.Arrays.fill(itemA, 0, n, null); java.util.Arrays.fill(itemB, 0, n, null);
            itemCount = 0;
        } else {
            itemA[0] = itemB[0] = null;
        }
        flushGroup();
        if (TRACE) voxelShapes += itemsSeen;
        batch = workers > 1 && itemsSeen >= PARALLEL_ITEMS;
        itemsSeen = 0;
    }

    /** Geometry of one item: reads the pair's cached features, runs the block or ball test, keeps the result in output slot `at`. Touches no shared state, so items can run in any order. */
    private void narrow(int j, ContactGeometry g, int at, int generation) {
        RigidBox a = itemA[j], b = itemB[j];
        int existing = host(a).liveManifolds == 0 || host(b).liveManifolds == 0 ? -1 : pairIndex.get(itemKey[j]);
        Manifold prior = existing >= 0 ? manifolds.get(existing) : null;
        if (prior != null && prior.live) {
            g.feature0 = prior.f0;
            g.feature1 = prior.f1;
            g.witness = prior.witness;
            g.axis = prior.axis;
        } else {
            existing = -1;
            g.feature0 = g.feature1 = -1;
            g.witness = g.axis = 0;
        }
        boolean swap = false;
        g.gap = 0;
        if ((a.hull != null || b.hull != null) && !a.ball && !b.ball) g.hull(a, b);
        else if (a.ball && !b.ball) g.ball(a, b);
        else if (b.ball && !a.ball) { g.ball(b, a); swap = true; }
        else g.block(a, b, itemHidden[j]);
        PhysicsWorkers.publish(generation,narrowPublication,at,existing,swap?1:0,g);
    }
    private final PhysicsWorkers.Publication narrowPublication=(at,existing,swap,data)->publishNarrow(at,existing,swap!=0,(ContactGeometry)data);
    private void publishNarrow(int at,int existing,boolean swap,ContactGeometry g){
        outSwap[at] = swap;
        outExisting[at] = existing;
        outF0[at] = g.feature0; outF1[at] = g.feature1; outWitness[at] = g.witness; outAxis[at] = g.axis;
        outGap[at] = g.gap;
        int n = g.hit && g.count > 0 ? g.count : 0;
        outCount[at] = n;
        int base = at * 8;
        for (int i = 0; i < n; i++) {
            outPx[base + i] = g.px[i]; outPy[base + i] = g.py[i]; outPz[base + i] = g.pz[i];
            outNx[base + i] = g.nx[i]; outNy[base + i] = g.ny[i]; outNz[base + i] = g.nz[i]; outSep[base + i] = g.sep[i];
            outKind[base + i] = g.kind[i]; outP0[base + i] = g.param0[i]; outP1[base + i] = g.param1[i]; outOwner[base + i] = g.owner[i];
        }
    }

    /** Applies one item's geometry: carries the features over, matches contact ages, drops duplicate points and gives the contacts to the kernel. */
    private void commit(int j, int at) {
        RigidBox a = itemA[j], b = itemB[j];
        int sa = itemSa[j], sb = itemSb[j];
        long key = itemKey[j];
        if (outSwap[at]) { int swap = sa; sa = sb; sb = swap; RigidBox tmp = a; a = b; b = tmp; }
        if (itemGroup[j] != NO_GROUP) {
            if (GAPS && outCount[at] == 0 && outExisting[at] < 0 && outGap[at] > itemFloor[j] && itemMoved[j] == itemMoved[j]) {
                if (clearUntil.size() > GAP_LIMIT) clearUntil.clear();
                clearUntil.put(key, itemMoved[j] + Math.min(outGap[at], GAP_CAP) * GAP_SAFE);
            }
            groupCommit(itemGroup[j], at, a, b, sa, sb);
            return;
        }
        flushGroup();
        if (outExisting[at] >= 0) {
            Manifold prior = manifolds.get(outExisting[at]);
            prior.f0 = outF0[at];
            prior.f1 = outF1[at];
            prior.witness = outWitness[at];
            prior.axis = outAxis[at];
        }
        int count = outCount[at];
        if (count == 0) return;
        Manifold manifold = outExisting[at] >= 0 ? manifolds.get(outExisting[at]) : manifold(key, host(a), host(b));
        if (a.pieceOf != null || b.pieceOf != null) {
            RigidBox ha = host(a), hb = host(b);
            if (ha.id >= 0 && hb.id >= 0) shapedTouch.put(pairKey(ha.id, hb.id), worldStep);
        }
        manifold.f0 = outF0[at];
        manifold.f1 = outF1[at];
        manifold.witness = outWitness[at];
        manifold.axis = outAxis[at];
        int base = at * 8, added = 0;
        boolean physical = a.physical || b.physical;
        double friction = physical ? (a.friction * a.frictionWeight + b.friction * b.frictionWeight) / Math.max(a.frictionWeight + b.frictionWeight, 1e-6) : KernelConstants.friction(a.friction, b.friction);
        double spring = physical ? (a.elasticity * a.elasticityWeight + b.elasticity * b.elasticityWeight) / Math.max(a.elasticityWeight + b.elasticityWeight, 1e-6) : KernelConstants.elasticMultiplier(Math.min(a.elasticity, b.elasticity));
        for (int i = 0; i < count && added < 8; i++) {
            int o = base + i;
            if (seenPoint(outPx[o], outPy[o], outPz[o], outNx[o], outNy[o], outNz[o])) continue;
            int years = 0;
            for (int p = 0; p < manifold.n; p++) if (manifold.kind[p] == outKind[o] && manifold.p0[p] == outP0[o] && manifold.p1[p] == outP1[o]) { years = manifold.age[p]; break; }
            manifold.nextKind[added] = outKind[o];
            manifold.next0[added] = outP0[o];
            manifold.next1[added] = outP1[o];
            manifold.nextAge[added] = years;
            int point, plane;
            if (outOwner[o] == 0) { point = sa; plane = sb; }
            else { point = sb; plane = sa; }
            kernel.contact(point, plane, outPx[o], outPy[o], outPz[o], outNx[o], outNy[o], outNz[o], outSep[o], friction, spring, years);
            manifold.kernel[added] = kernel.contacts - 1;
            added++;
        }
        manifold.pending = added;
        manifold.seen = worldStep;
    }

    private static final long NO_GROUP = Long.MIN_VALUE;
    private static final double GROUP_NORMAL = .95, GROUP_REUSE = .15;
    private long groupKey = NO_GROUP;
    private RigidBox groupA, groupB;
    private int groupSa, groupSb, groupCount;
    private double groupFriction, groupSpring;
    private double[] gx = new double[64], gy = new double[64], gz = new double[64], gnx = new double[64], gny = new double[64], gnz = new double[64], gsep = new double[64];
    private int[] gkind = new int[64], gf0 = new int[64], gf1 = new int[64];
    private boolean[] gused = new boolean[64];
    private final int[] groupPick = new int[8];
    private final double[] pickNx = new double[8], pickNy = new double[8], pickNz = new double[8];

    private void groupCommit(long group, int at, RigidBox a, RigidBox b, int sa, int sb) {
        RigidBox ha = host(a), hb = host(b);
        if (group != groupKey || !(ha == groupA && hb == groupB || ha == groupB && hb == groupA)) {
            flushGroup();
            groupKey = group; groupA = ha; groupB = hb; groupSa = sa; groupSb = sb;
            boolean physical = a.physical || b.physical;
            groupFriction = physical ? (a.friction * a.frictionWeight + b.friction * b.frictionWeight) / Math.max(a.frictionWeight + b.frictionWeight, 1e-6) : KernelConstants.friction(a.friction, b.friction);
            groupSpring = physical ? (a.elasticity * a.elasticityWeight + b.elasticity * b.elasticityWeight) / Math.max(a.elasticityWeight + b.elasticityWeight, 1e-6) : KernelConstants.elasticMultiplier(Math.min(a.elasticity, b.elasticity));
        }
        int count = outCount[at];
        if (count == 0) return;
        if (ha.id >= 0 && hb.id >= 0) shapedTouch.put(pairKey(ha.id, hb.id), worldStep);
        RigidBox sideA = ha == groupA ? a : b, sideB = sideA == a ? b : a;
        int base = at * 8;
        for (int i = 0; i < count; i++) {
            int o = base + i;
            boolean forward = host(outOwner[o] == 0 ? a : b) == groupA;
            double sign = forward ? 1 : -1;
            if (groupCount == gx.length) growGroup();
            int g = groupCount++;
            gx[g] = outPx[o]; gy[g] = outPy[o]; gz[g] = outPz[o];
            gnx[g] = outNx[o] * sign; gny[g] = outNy[o] * sign; gnz[g] = outNz[o] * sign;
            gsep[g] = outSep[o]; gkind[g] = outKind[o];
            gf0[g] = (sideA.pieceIndex + 1) * 73856093 ^ (sideB.pieceIndex + 1) * 19349663 ^ outP0[o] * 83492791 ^ (forward ? 0 : 0x5bd1e995);
            gf1[g] = outP1[o];
        }
    }

    private void growGroup() {
        int n = gx.length * 2;
        gx = java.util.Arrays.copyOf(gx, n); gy = java.util.Arrays.copyOf(gy, n); gz = java.util.Arrays.copyOf(gz, n);
        gnx = java.util.Arrays.copyOf(gnx, n); gny = java.util.Arrays.copyOf(gny, n); gnz = java.util.Arrays.copyOf(gnz, n); gsep = java.util.Arrays.copyOf(gsep, n);
        gkind = java.util.Arrays.copyOf(gkind, n); gf0 = java.util.Arrays.copyOf(gf0, n); gf1 = java.util.Arrays.copyOf(gf1, n);
        gused = new boolean[n];
    }

    private void flushGroup() {
        if (groupKey == NO_GROUP) return;
        long key = groupKey;
        int n = groupCount;
        groupKey = NO_GROUP; groupCount = 0;
        RigidBox a = groupA, b = groupB;
        groupA = groupB = null;
        if (n == 0) return;
        int pointSlot = groupSa, planeSlot = groupSb;
        if (pointSlot < 0 && planeSlot >= 0) {
            pointSlot = groupSb; planeSlot = groupSa;
            for (int i = 0; i < n; i++) { gnx[i] = -gnx[i]; gny[i] = -gny[i]; gnz[i] = -gnz[i]; }
        }
        int picked = pickContacts(n, a.anchored && !b.anchored ? b : a);
        Manifold manifold = manifold(key, a, b);
        int added = manifold.seen == worldStep ? manifold.pending : 0;
        Vector3d ox = a.axes[0], oy = a.axes[1], oz = a.axes[2];
        double cx = a.position.x / KernelConstants.STUD, cy = a.position.y / KernelConstants.STUD, cz = a.position.z / KernelConstants.STUD;
        for (int s = 0; s < picked && added < 8; s++) {
            int g = groupPick[s];
            if (seenPoint(gx[g], gy[g], gz[g], gnx[g], gny[g], gnz[g])) continue;
            double rx = gx[g] - cx, ry = gy[g] - cy, rz = gz[g] - cz;
            double lx = rx * ox.x + ry * ox.y + rz * ox.z, ly = rx * oy.x + ry * oy.y + rz * oy.z, lz = rx * oz.x + ry * oz.y + rz * oz.z;
            int years = 0;
            double nearest = GROUP_REUSE * GROUP_REUSE;
            for (int p = 0; p < manifold.n; p++) {
                double dx = manifold.at[p * 3] - lx, dy = manifold.at[p * 3 + 1] - ly, dz = manifold.at[p * 3 + 2] - lz, d = dx * dx + dy * dy + dz * dz;
                if (d < nearest) { nearest = d; years = manifold.age[p]; }
            }
            manifold.nextAt[added * 3] = lx; manifold.nextAt[added * 3 + 1] = ly; manifold.nextAt[added * 3 + 2] = lz;
            manifold.nextKind[added] = gkind[g];
            manifold.next0[added] = gf0[g];
            manifold.next1[added] = gf1[g];
            manifold.nextAge[added] = years;
            kernel.contact(pointSlot, planeSlot, gx[g], gy[g], gz[g], pickNx[s], pickNy[s], pickNz[s], gsep[g], groupFriction, groupSpring, years);
            manifold.kernel[added] = kernel.contacts - 1;
            added++;
        }
        manifold.pending = added;
        manifold.seen = worldStep;
    }

    private int pickContacts(int n, RigidBox frame) {
        java.util.Arrays.fill(gused, 0, n, false);
        int picked = 0;
        while (picked < groupPick.length) {
            int seed = -1;
            for (int i = 0; i < n; i++) if (!gused[i] && (seed < 0 || gsep[i] < gsep[seed])) seed = i;
            if (seed < 0) break;
            double sx = 0, sy = 0, sz = 0;
            for (int i = 0; i < n; i++) if (!gused[i] && clustered(i, seed)) { double w = Math.max(-gsep[i], 1e-4); sx += gnx[i] * w; sy += gny[i] * w; sz += gnz[i] * w; }
            double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl > 1e-12) { sx /= sl; sy /= sl; sz /= sl; } else { sx = gnx[seed]; sy = gny[seed]; sz = gnz[seed]; }
            Vector3d axis = frame.axes[0];
            double least = Double.POSITIVE_INFINITY;
            for (Vector3d candidate : frame.axes) { double d = Math.abs(candidate.x * sx + candidate.y * sy + candidate.z * sz); if (d < least) { least = d; axis = candidate; } }
            double along = axis.x * sx + axis.y * sy + axis.z * sz;
            double ux = axis.x - along * sx, uy = axis.y - along * sy, uz = axis.z - along * sz, ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
            ux /= ul; uy /= ul; uz /= ul;
            double vx = sy * uz - sz * uy, vy = sz * ux - sx * uz, vz = sx * uy - sy * ux;
            int start = picked;
            double shallowest = Double.NEGATIVE_INFINITY;
            for (int corner = 0; corner < 4 && picked < groupPick.length; corner++) {
                double cu = (corner & 1) == 0 ? 1 : -1, cv = (corner & 2) == 0 ? 1 : -1;
                double dx = ux * cu + vx * cv, dy = uy * cu + vy * cv, dz = uz * cu + vz * cv;
                double top = Double.NEGATIVE_INFINITY;
                for (int i = 0; i < n; i++) if (!gused[i] && clustered(i, seed)) top = Math.max(top, gx[i] * dx + gy[i] * dy + gz[i] * dz);
                int best = -1;
                for (int i = 0; i < n; i++) {
                    if (gused[i] || !clustered(i, seed) || gx[i] * dx + gy[i] * dy + gz[i] * dz < top - .02) continue;
                    if (best < 0 || gf0[i] < gf0[best] || gf0[i] == gf0[best] && gf1[i] < gf1[best]) best = i;
                }
                boolean dup = false;
                for (int p = start; p < picked; p++) if (groupPick[p] == best) dup = true;
                if (best >= 0 && !dup) { groupPick[picked++] = best; shallowest = Math.max(shallowest, gsep[best]); }
            }
            boolean seedKept = false;
            for (int p = start; p < picked; p++) if (groupPick[p] == seed) seedKept = true;
            if (!seedKept && picked < groupPick.length && gsep[seed] < shallowest - .02) groupPick[picked++] = seed;
            for (int i = 0; i < n; i++) if (!gused[i] && clustered(i, seed)) gused[i] = true;
            gused[seed] = true;
            for (int p = start; p < picked; p++) { pickNx[p] = sx; pickNy[p] = sy; pickNz[p] = sz; }
        }
        return picked;
    }
    private boolean clustered(int i, int seed) { return gnx[i] * gnx[seed] + gny[i] * gny[seed] + gnz[i] * gnz[seed] > GROUP_NORMAL; }

    private void voxelContacts() {
        int count = Math.min(simCount, aabb.length / 6);
        int[] masks = groupMasks;
        for (int m = 0; m < mobileCount; m++) {
            int i = mobile[m];
            if (i >= count || i >= bodies.size()) break;
            RigidBox body = bodies.get(i);
            if (body.frozen || !body.canCollide || !groups(masks, body.collisionGroup, 0)) continue;
            int index = body.solverBody().solverIndex;
            if (index < 0 || index >= simCount) continue;
            int slot = simOf[index];
            if (slot < 0) continue;
            int at = i * 6;
            lo[0] = aabb[at]; lo[1] = aabb[at + 1]; lo[2] = aabb[at + 2]; hi[0] = aabb[at + 3]; hi[1] = aabb[at + 4]; hi[2] = aabb[at + 5];
            if (Double.isNaN(lo[0] + lo[1] + lo[2] + hi[0] + hi[1] + hi[2])
                || lo[0] > 30_000_000 || hi[0] < -30_000_000 || lo[1] > 30_000_000 || hi[1] < -30_000_000 || lo[2] > 30_000_000 || hi[2] < -30_000_000) continue;
            long xl = (long) Math.floor(hi[0]) - (long) Math.floor(lo[0]) + 1;
            long yl = (long) Math.floor(hi[1]) - (long) Math.floor(lo[1]) + 1;
            long zl = (long) Math.floor(hi[2]) - (long) Math.floor(lo[2]) + 1;
            long spanL = xl * yl * zl;
            if(spanL<0)continue;
            if(spanL>4096){
                Bounds bounds=new Bounds(Math.floor(lo[0]),Math.floor(lo[1]),Math.floor(lo[2]),Math.floor(hi[0]),Math.floor(hi[1]),Math.floor(hi[2]));
                long epoch=voxels.changeEpoch();
                SparseRange cached=sparseRanges.get(body);
                if(cached==null||!cached.bounds.equals(bounds)||cached.epoch!=epoch||epoch==VoxelSource.UNKNOWN_EPOCH&&cached.tick!=tickId){cached=new SparseRange(bounds,epoch,tickId,voxels.solidCells(bounds));sparseRanges.put(body,cached);}
                for(var cell:cached.cells)voxelContactCell(body,slot,voxelBoxes(cell.x(),cell.y(),cell.z()));
                continue;
            }
            int x0 = (int) Math.floor(lo[0]), x1 = (int) Math.floor(hi[0]);
            int y0 = (int) Math.floor(lo[1]), y1 = (int) Math.floor(hi[1]);
            int z0 = (int) Math.floor(lo[2]), z1 = (int) Math.floor(hi[2]);
            int span = (int) spanL;
            // A body keeps overlapping the same cells for most of a tick, so the cells it found at its first step are reused until its range moves.
            Cell[] refs = null;
            if (span <= RANGE_CELLS) {
                int r = i * 6;
                if (rangeTick[i] == tickId && range[r] == x0 && range[r + 1] == x1 && range[r + 2] == y0 && range[r + 3] == y1 && range[r + 4] == z0 && range[r + 5] == z1) refs = rangeCells[i];
                else {
                    if (rangeCells[i] == null || rangeCells[i].length < span) rangeCells[i] = new Cell[Math.max(RANGE_CELLS, span)];
                    refs = rangeCells[i];
                    int k = 0;
                    for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) refs[k++] = voxelBoxes(x, y, z);
                    range[r] = x0; range[r + 1] = x1; range[r + 2] = y0; range[r + 3] = y1; range[r + 4] = z0; range[r + 5] = z1;
                    rangeTick[i] = tickId;
                }
            }
            int ref = 0;
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                Cell cell = refs != null ? refs[ref++] : voxelBoxes(x, y, z);
                voxelContactCell(body,slot,cell);
            }
        }
    }

    private void voxelContactCell(RigidBox body,int slot,Cell cell){
        RigidBox[] parts = pieces(body);
        for (int s = 0; s < cell.shapes.size(); s++) {
            int o = s * 6;
            if (!(hi[0] >= cell.box[o] && lo[0] <= cell.box[o + 3] && hi[1] >= cell.box[o + 1] && lo[1] <= cell.box[o + 4] && hi[2] >= cell.box[o + 2] && lo[2] <= cell.box[o + 5])) continue;
            RigidBox wall = cell.wall[s];
            if (wall == null) wall = cell.wall[s] = wall(cell.key[s], cell.shapes.get(s));
            long key = terrainKey(cell.key[s], body.id);
            if (parts == null) { item(body, wall, slot, -1, 0, key); continue; }
            double[] bounds = body.pieceBounds, loose = body.pieceLoose;
            for (int k = 0; k < parts.length; k++) {
                if (!near(loose, k * 6, cell.box, o)) continue;
                RigidBox part = piece(body, k);
                if (near(bounds, k * 6, cell.box, o)) item(part, wall, slot, -1, 0, pieceKey(key, k, -1), key);
            }
        }
    }

    /** The anchored stand-in body of one voxel shape, kept between ticks and rebuilt when the shape moved. */
    private RigidBox wall(long key, VoxelSource.Voxel voxel) {
        RigidBox wall = terrain.get(key);
        Bounds bounds = voxel.bounds();
        if (wall == null || !same(wall, bounds)) {
            wall = new RigidBox(-1, new Vector3d((bounds.minX() + bounds.maxX()) / 2, (bounds.minY() + bounds.maxY()) / 2, (bounds.minZ() + bounds.maxZ()) / 2), new Vector3d(bounds.maxX() - bounds.minX(), bounds.maxY() - bounds.minY(), bounds.maxZ() - bounds.minZ()), voxel.material());
            wall.anchored = true;
            terrain.put(key, wall);
        }
        return wall;
    }

    /** One block cell's collision shapes: their bounds as a flat array, the key each one's stand-in body is kept under, and that body once a mover needs it. */
    private static final class Cell {
        final int stamp;
        int tick;
        final List<VoxelSource.Voxel> shapes;
        final double[] box;
        final long[] key;
        final RigidBox[] wall;
        Cell(int x, int y, int z, int stamp, List<VoxelSource.Voxel> shapes) {
            this.stamp = stamp;
            this.shapes = shapes;
            int n = shapes.size();
            box = new double[n * 6]; key = new long[n]; wall = new RigidBox[n];
            for (int s = 0; s < n; s++) {
                Bounds b = shapes.get(s).bounds();
                box[s * 6] = b.minX(); box[s * 6 + 1] = b.minY(); box[s * 6 + 2] = b.minZ(); box[s * 6 + 3] = b.maxX(); box[s * 6 + 4] = b.maxY(); box[s * 6 + 5] = b.maxZ();
                key[s] = blockKey(x, y, z) ^ ((long) s * 0x9E3779B97F4A7C15L);
            }
        }
    }

    private static final class FluidEntry {
        int tick;
        VoxelSource.Fluid fluid;
    }

    private VoxelSource.Fluid fluidAt(int x, int y, int z) {
        long key = blockKey(x, y, z);
        FluidEntry entry = fluidCells.get(key);
        if (entry == null) { entry = new FluidEntry(); fluidCells.put(key, entry); }
        else if (entry.tick == tickId) return entry.fluid;
        entry.tick = tickId;
        entry.fluid = voxels.fluid(x, y, z);
        return entry.fluid;
    }

    private void floaters() {
        if (fluidCells.size() > 16384) fluidCells.clear();
        floatCount = 0;
        buoyancy.stride = stride;
        if (floating.length < kernel.bodies) { int n = Math.max(kernel.bodies, floating.length * 2); floating = new boolean[n]; floatSlots = new int[n]; floatForce = new double[n * 6]; }
        java.util.Arrays.fill(floating, 0, kernel.bodies, false);
        for (int k = 0; k < mobileCount; k++) {
            int i = mobile[k];
            if (simOf[i] < 0) continue;
            RigidBox b = bodies.get(i);
            if (b.compound == null) floater(b, simOf[i], b);
        }
        for (int i = 0; i < mobileCompounds.size(); i++) {
            FixedJointCompound compound = mobileCompounds.get(i);
            int slot = simOf[compound.members[0].solverIndex];
            if (slot < 0) continue;
            for (int m = 0; m < compound.members.length; m++) floater(compound.members[m], slot, compound.body);
        }
    }

    private void floater(RigidBox part, int slot, RigidBox solver) {
        if (part.fluidTick != tickId) {
            part.fluidTick = tickId;
            part.writeBounds(lo, hi);
            double margin = Math.min(FLUID_MARGIN, .6 + .06 * part.linearVelocity.length());
            part.fluidNear = voxels.fluidNear(lo[0] - margin, lo[1] - margin, lo[2] - margin, hi[0] + margin, hi[1] + margin, hi[2] + margin) && fluidCellIn(lo[0] - margin, lo[1] - margin, lo[2] - margin, hi[0] + margin, hi[1] + margin, hi[2] + margin);
        }
        if (!part.fluidNear || !buoyancy.apply(part, solver.position)) return;
        int at = slot * 6;
        if (!floating[slot]) {
            floating[slot] = true;
            floatSlots[floatCount++] = slot;
            java.util.Arrays.fill(floatForce, at, at + 6, 0);
            kernel.joint(slot);
        }
        floatForce[at] += buoyancy.fx; floatForce[at + 1] += buoyancy.fy; floatForce[at + 2] += buoyancy.fz;
        floatForce[at + 3] += buoyancy.tx; floatForce[at + 4] += buoyancy.ty; floatForce[at + 5] += buoyancy.tz;
    }

    private boolean fluidCellIn(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int x0 = (int) Math.floor(minX), x1 = (int) Math.floor(maxX), y0 = (int) Math.floor(minY), y1 = (int) Math.floor(maxY), z0 = (int) Math.floor(minZ), z1 = (int) Math.floor(maxZ);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 512) return true;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) if (fluidAt(x, y, z) != null) return true;
        return false;
    }

    private void countLinks() {
        for (int i = 0; i < links.size(); i++) {
            SolverLinks.Link l = links.get(i);
            if (l.outdated()) l.rebind();
            l.stale = l.outdated();
            if (l.stale) continue;
            kernel.countLink(l.sa != null && l.sa.solverIndex < simOf.length ? simOf[l.sa.solverIndex] : -1);
            kernel.countLink(l.sb != null && l.sb.solverIndex < simOf.length ? simOf[l.sb.solverIndex] : -1);
        }
    }

    private void kernelForces() {
        glueForces();
        if (!links.isEmpty()) {
            for (int i = 0; i < links.size(); i++) {
                SolverLinks.Link l = links.get(i);
                if (l.stale) continue;
                int sa = l.sa != null && l.sa.solverIndex < simOf.length ? simOf[l.sa.solverIndex] : -1;
                int sb = l.sb != null && l.sb.solverIndex < simOf.length ? simOf[l.sb.solverIndex] : -1;
                if (sa < 0 && sb < 0) continue;
                kernel.joint(sa);
                kernel.joint(sb);
                l.solve(kernel, sa, sb, kernel.jointDt());
                linksRan++;
            }
        }
        for (int i = 0; i < floatCount; i++) {
            int slot = floatSlots[i], at = slot * 6;
            kernel.forceAtCenter(slot, floatForce[at], floatForce[at + 1], floatForce[at + 2]);
            kernel.torque(slot, floatForce[at + 3], floatForce[at + 4], floatForce[at + 5]);
        }
    }

    private void glueForces() {
        for (int i = 0; i < glue.size(); i++) {
            Glue link = glue.get(i);
            int sa = link.a.solverBody().solverIndex < simOf.length ? simOf[link.a.solverBody().solverIndex] : -1;
            int sb = link.b.solverBody().solverIndex < simOf.length ? simOf[link.b.solverBody().solverIndex] : -1;
            link.forces(kernel, sa, sb, gluePoint);
        }
    }

    private void commitAges() {
        for (int k = liveList.size() - 1; k >= 0; k--) {
            Manifold manifold = manifolds.get(liveList.getInt(k));
            if (manifold.seen != worldStep) { if (manifold.seen < worldStep - 2L * stride) retire(manifold); else { manifold.n = 0; } continue; }
            int n = manifold.pending;
            for (int p = 0; p < n; p++) {
                manifold.kind[p] = manifold.nextKind[p];
                manifold.p0[p] = manifold.next0[p];
                manifold.p1[p] = manifold.next1[p];
                manifold.age[p] = kernel.age(manifold.kernel[p]);
            }
            System.arraycopy(manifold.nextAt, 0, manifold.at, 0, n * 3);
            manifold.n = n;
            manifold.pending = 0;
        }
    }

    private void sample() {
        for (int k = 0; k < mobileCount; k++) {
            int i = mobile[k];
            RigidBox b = bodies.get(i);
            if (b.compound != null || b.anchored || b.sleeping || b.frozen) continue;
            if (simOf[i] >= 0) storage.sample(b);
        }
        for (int i = 0; i < mobileCompounds.size(); i++) {
            RigidBox b = mobileCompounds.get(i).body;
            if (!b.anchored && !b.sleeping && !b.frozen && simOf[mobileCompounds.get(i).members[0].solverIndex] >= 0) storage.sample(b);
        }
    }

    private void freshPlacement() {
        if (++placedGen == Integer.MAX_VALUE) { java.util.Arrays.fill(placed, 0); placedGen = 1; }
    }

    private void live(RigidBox b) {
        int i = b.solverIndex;
        if (i >= 0 && i < liveAt.length && i < bodies.size() && bodies.get(i) == b) liveAt[i] = b.liveManifolds;
    }

    private Set<RigidBox> linkedSet() {
        Set<RigidBox> linked = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < links.size(); i++) {
            SolverLinks.Link l = links.get(i);
            if (l.a != null) linked.add(l.a);
            if (l.b != null) linked.add(l.b);
            if (l.sa != null) linked.add(l.sa);
            if (l.sb != null) linked.add(l.sb);
        }
        return linked;
    }

    private void sleepPass() {
        Set<RigidBox> linked = links.isEmpty() ? null : linkedSet();
        for (int k = 0; k < mobileCount; k++) {
            int i = mobile[k];
            RigidBox b = bodies.get(i);
            if (b.compound != null || b.anchored || b.sleeping || b.frozen || simOf[i] < 0) continue;
            if (linked != null && linked.contains(b)) continue;
            if (TRACE) sleepCandidates++;
            if (!storage.rested(b)) { if (TRACE) notRested++; continue; }
            if (blocked(b)) { if (TRACE) sleepBlocked++; continue; }
            b.sleep();
            b.terrainRevision = revision(b, .1);
        }
        for (int i = 0; i < mobileCompounds.size(); i++) {
            FixedJointCompound compound = mobileCompounds.get(i);
            RigidBox b = compound.body;
            if (b.anchored || b.sleeping || b.frozen) continue;
            if (linked != null && (linked.contains(compound.members[0]) || linked.contains(b))) continue;
            if (simOf[compound.members[0].solverIndex] < 0 || !storage.rested(b) || blocked(compound.members[0])) continue;
            b.sleep();
            compound.publish();
            compound.members[0].terrainRevision = revision(compound.members[0], .1);
        }
        if (linked != null) sleepMechanisms();
    }

    private void wakeMechanisms() {
        boolean again = !links.isEmpty();
        while (again) {
            again = false;
            for (int i = 0; i < links.size(); i++) {
                SolverLinks.Link l = links.get(i);
                if (l.a == null || l.b == null) continue;
                RigidBox a = l.a.solverBody(), b = l.b.solverBody();
                if (a.sleeping == b.sleeping || a.anchored || b.anchored || a.frozen || b.frozen) continue;
                (a.sleeping ? l.a : l.b).wake();
                again = true;
            }
        }
    }

    private final IdentityHashMap<RigidBox, Integer> mechanismIds = new IdentityHashMap<>();
    private final ArrayList<RigidBox> mechanismBodies = new ArrayList<>();
    private int[] mechanismParent = new int[64];
    private boolean[] mechanismBusy = new boolean[64];

    private int mechanismId(RigidBox member) {
        if (member == null || member.solverBody().anchored) return -1;
        Integer known = mechanismIds.get(member.solverBody());
        if (known != null) return known;
        int id = mechanismBodies.size();
        mechanismIds.put(member.solverBody(), id);
        mechanismBodies.add(member);
        if (id == mechanismParent.length) {
            mechanismParent = java.util.Arrays.copyOf(mechanismParent, id * 2);
            mechanismBusy = java.util.Arrays.copyOf(mechanismBusy, id * 2);
        }
        mechanismParent[id] = id;
        mechanismBusy[id] = false;
        return id;
    }

    private int mechanismRoot(int id) {
        while (mechanismParent[id] != id) id = mechanismParent[id] = mechanismParent[mechanismParent[id]];
        return id;
    }

    private void sleepMechanisms() {
        mechanismIds.clear();
        mechanismBodies.clear();
        for (int i = 0; i < links.size(); i++) {
            SolverLinks.Link l = links.get(i);
            int a = mechanismId(l.a), b = mechanismId(l.b);
            if (a < 0 && b < 0) continue;
            int root = mechanismRoot(a >= 0 ? a : b);
            if (a >= 0 && b >= 0) {
                int other = mechanismRoot(b);
                if (other != root) { mechanismParent[other] = root; mechanismBusy[root] |= mechanismBusy[other]; }
            }
            if (!l.sleepable || l.driving()) {
                if (TRACE && !mechanismBusy[root]) busyWhy.put(root, (l.sleepable ? "drive:" : "nosleep:") + l.getClass().getSimpleName());
                mechanismBusy[root] = true;
            }
        }
        for (int i = 0; i < mechanismBodies.size(); i++) {
            int root = mechanismRoot(i);
            if (!mechanismBusy[root] && !mechanismQuiet(mechanismBodies.get(i))) { mechanismBusy[root] = true; if (TRACE) busyWhy.put(root, "restless"); }
        }
        if (TRACE) {
            busyCount.clear();
            for (int i = 0; i < mechanismBodies.size(); i++) {
                int root = mechanismRoot(i);
                if (!mechanismBusy[root] || mechanismBodies.get(i).solverBody().sleeping) continue;
                String why = busyWhy.get(root);
                if (why == null) why = busyWhy.getOrDefault(mechanismRootOf(root), "merged");
                busyCount.merge(why, 1, Integer::sum);
            }
            busyWhy.clear();
        }
        for (int i = 0; i < mechanismBodies.size(); i++) {
            RigidBox member = mechanismBodies.get(i);
            if (mechanismBusy[mechanismRoot(i)] || member.solverBody().sleeping) continue;
            member.sleep();
            RigidBox first = member.compound == null ? member : member.compound.members[0];
            first.terrainRevision = revision(first, .1);
        }
    }

    private final java.util.HashMap<Integer, String> busyWhy = new java.util.HashMap<>();
    private final java.util.TreeMap<String, Integer> busyCount = new java.util.TreeMap<>();
    private int mechanismRootOf(int id) { return mechanismRoot(id); }

    private boolean mechanismQuiet(RigidBox member) {
        RigidBox solver = member.solverBody();
        if (solver.sleeping) return true;
        return !solver.frozen && simOf[representative(member)] >= 0 && storage.rested(solver) && !blocked(member);
    }

    /** SleepStage::isAffecting: only a contact that is touching this step links one body's sleep and wake to another's; a pair that merely shares a hash cell does not. */
    private boolean touching(int ia, int ib) {
        RigidBox a = bodies.get(ia), b = bodies.get(ib);
        if (!a.canCollide || !b.canCollide || !groups(groupMasks, a.collisionGroup, b.collisionGroup) || apart(ia, ib)) return false;
        if (!explosionPairs.isEmpty() && explosionPairs.get(pairKey(a.id, b.id)) > worldStep) return false;
        if (!noCollide.isEmpty() && noCollide.contains(pairKey(a.id, b.id))) return false;
        return pairFilter.test(a, b) && shapedOverlap(a, b, ia, ib);
    }

    /** SleepStage wakes on a contact's STEPPING to CONTACTING transition, so a pair that already carried contacts last step is not a new touch and does not wake a sleeper again. */
    private boolean newTouch(RigidBox a, RigidBox b) {
        if (HULLS && (a.hulls != null && !a.ball || b.hulls != null && !b.ball)) return shapedTouch.get(pairKey(a.id, b.id)) < worldStep - 1;
        int index = pairIndex.get(pairKey(a.id, b.id));
        return index < 0 || manifolds.get(index).n == 0;
    }

    private boolean blocked(RigidBox body) {
        RigidBox solver = body.solverBody();
        buildAdjacency();
        int rep = representative(body);
        for (int k = adjStart[rep]; k < adjStart[rep + 1]; k++) {
            int i = adjPair[k];
            RigidBox a = bodies.get(pairA[i]), b = bodies.get(pairB[i]);
            RigidBox other = a.solverBody() == solver ? b.solverBody() : b.solverBody() == solver ? a.solverBody() : null;
            if (other != null && other.storage != null && !other.sleeping && !other.anchored && storage.restlessNeighbor(other) && touching(pairA[i], pairB[i])) return true;
        }
        return false;
    }

    private int representative(RigidBox body) {
        return body.compound == null ? body.solverIndex : body.compound.members[0].solverIndex;
    }

    private void buildAdjacency() {
        if (adjBuilt) return;
        adjBuilt = true;
        int n = bodies.size();
        if (adjStart.length < n + 2) adjStart = new int[Math.max(n + 2, adjStart.length * 2)];
        if (adjPair.length < pairCount * 2) adjPair = new int[Math.max(pairCount * 2, adjPair.length * 2)];
        java.util.Arrays.fill(adjStart, 0, n + 2, 0);
        for (int i = 0; i < pairCount; i++) {
            int ra = representative(bodies.get(pairA[i])), rb = representative(bodies.get(pairB[i]));
            if (ra == rb) continue;
            adjStart[ra + 1]++;
            adjStart[rb + 1]++;
        }
        for (int i = 0; i < n; i++) adjStart[i + 1] += adjStart[i];
        if (adjFill.length < n + 1) adjFill = new int[Math.max(n + 1, adjFill.length * 2)];
        System.arraycopy(adjStart, 0, adjFill, 0, n);
        for (int i = 0; i < pairCount; i++) {
            int ra = representative(bodies.get(pairA[i])), rb = representative(bodies.get(pairB[i]));
            if (ra == rb) continue;
            adjPair[adjFill[ra]++] = i;
            adjPair[adjFill[rb]++] = i;
        }
    }

    private void wakeFast() {
        boolean any = false;
        int sleepers = 0;
        for (int k = 0; k < mobileCount; k++) { int i = mobile[k]; RigidBox b = bodies.get(i); any |= fastAt[i] = fast(b); if (b.sleeping) sleepers++; }
        if (!any || sleepers == 0) return;
        if (++seenGen == Integer.MAX_VALUE) { java.util.Arrays.fill(seenStamp, 0); seenGen = 1; }
        for (int i = 0; i < pairCount; i++) {
            RigidBox a = bodies.get(pairA[i]), b = bodies.get(pairB[i]);
            if (fastAt[pairA[i]] && b.sleeping) { if (newTouch(a, b) && touching(pairA[i], pairB[i])) wakeChain(b, 0); }
            else if (fastAt[pairB[i]] && a.sleeping) { if (newTouch(a, b) && touching(pairA[i], pairB[i])) wakeChain(a, 0); }
        }
    }

    /** A woken body (and the rest of its compound) may now count as fast, so its cached flag is recomputed. */
    private void refreshFast(RigidBox body) {
        if (body.compound != null) { RigidBox[] members = body.compound.members; for (int i = 0; i < members.length; i++) fastAt[members[i].solverIndex] = fast(members[i]); }
        else fastAt[body.solverIndex] = fast(body);
    }

    private void wakeChain(RigidBox body, int depth) {
        if (depth > wakeDepth || body == null || !body.sleeping || body.anchored) return;
        if (body.solverIndex >= 0 && body.solverIndex < seenStamp.length && seenStamp[body.solverIndex] == seenGen) return;
        if (body.solverIndex >= 0 && body.solverIndex < seenStamp.length) seenStamp[body.solverIndex] = seenGen;
        wake(body);
        refreshFast(body);
        if (depth == wakeDepth) return;
        buildAdjacency();
        RigidBox solver = body.solverBody();
        int rep = representative(body);
        for (int k = adjStart[rep]; k < adjStart[rep + 1]; k++) {
            int i = adjPair[k];
            RigidBox a = bodies.get(pairA[i]), b = bodies.get(pairB[i]);
            if (a.solverBody() == solver) { if (touching(pairA[i], pairB[i])) wakeChain(b, depth + 1); }
            else if (b.solverBody() == solver) { if (touching(pairA[i], pairB[i])) wakeChain(a, depth + 1); }
        }
    }

    private boolean fast(RigidBox b) {
        if (b.anchored || b.sleeping || b.frozen) return false;
        double s = KernelConstants.STUD, r = b.radius / s, limit = KernelConstants.WAKE_SPEED * wakeScale;
        return Math.abs(b.linearVelocity.x / s) > limit || Math.abs(b.linearVelocity.y / s) > limit || Math.abs(b.linearVelocity.z / s) > limit
                || Math.abs(b.angularVelocity.x) * r > limit || Math.abs(b.angularVelocity.y) * r > limit || Math.abs(b.angularVelocity.z) * r > limit;
    }

    /** Re-derives the body's hash level from the bounds left in lo/hi with the hysteresis the broadphase uses (grow at once, shrink after two levels). */
    private void updateLevel(int index, RigidBox body) {
        body.writeBounds(lo, hi);
        double s = KernelConstants.STUD;
        double ex = (hi[0] - lo[0]) / s, ey = (hi[1] - lo[1]) / s, ez = (hi[2] - lo[2]) / s;
        int want = KernelConstants.level(cell, ex, ey, ez, body.anchored || body.sleeping);
        int cur = hashLevel[index];
        if (want > cur || want <= cur - 2) hashLevel[index] = want;
    }

    private void insert(int index, RigidBox body) {
        int keyAt=index*6;byte mode=(byte)((body.sleeping?1:0)|(body.anchored?2:0));
        boolean stationary=STATIC_BOUNDS&&persistentHash&&body.invMass()==0;
        if(stationary&&persistentGrid.contains(index)&&staticRevision[index]==body.poseRevision&&staticMode[index]==mode&&staticKeys[keyAt]==body.position.x&&staticKeys[keyAt+1]==body.position.y&&staticKeys[keyAt+2]==body.position.z&&staticKeys[keyAt+3]==body.halfExtents.x&&staticKeys[keyAt+4]==body.halfExtents.y&&staticKeys[keyAt+5]==body.halfExtents.z){liveAt[index]=body.liveManifolds;levelBodies[hashLevel[index]]++;return;}
        updateLevel(index, body);
        if(stationary){staticRevision[index]=body.poseRevision;staticMode[index]=mode;staticKeys[keyAt]=body.position.x;staticKeys[keyAt+1]=body.position.y;staticKeys[keyAt+2]=body.position.z;staticKeys[keyAt+3]=body.halfExtents.x;staticKeys[keyAt+4]=body.halfExtents.y;staticKeys[keyAt+5]=body.halfExtents.z;}
        liveAt[index] = body.liveManifolds;
        int at = index * 6;
        aabb[at] = lo[0]; aabb[at + 1] = lo[1]; aabb[at + 2] = lo[2]; aabb[at + 3] = hi[0]; aabb[at + 4] = hi[1]; aabb[at + 5] = hi[2];
        double s = KernelConstants.STUD;
        int level = hashLevel[index];
        levelBodies[level]++;
        boolean moves = body.invMass() > 0;
        double size = cell * (1 << level);
        double l0 = lo[0] / s, l1 = lo[1] / s, l2 = lo[2] / s, h0 = hi[0] / s, h1 = hi[1] / s, h2 = hi[2] / s;
        int x0 = (int) Math.floor(l0 / size), x1 = (int) Math.floor(h0 / size);
        int y0 = (int) Math.floor(l1 / size), y1 = (int) Math.floor(h1 / size);
        int z0 = (int) Math.floor(l2 / size), z1 = (int) Math.floor(h2 / size);
        if(persistentHash){persistentGrid.update(index,level,x0,y0,z0,x1,y1,z1,moves);return;}
        int cells = 0;
        for (int x = x0; x <= x1 && cells < KernelConstants.MAX_CELLS; x++)
            for (int y = y0; y <= y1 && cells < KernelConstants.MAX_CELLS; y++)
                for (int z = z0; z <= z1 && cells < KernelConstants.MAX_CELLS; z++) {
                    int bucket = level * KernelConstants.BUCKETS + KernelConstants.hash(x, y, z);
                    int node = nodes++;
                    if (node >= next.length) { int n = next.length * 2; next = java.util.Arrays.copyOf(next, n); nodeBody = java.util.Arrays.copyOf(nodeBody, n); }
                    nodeBody[node] = index;
                    next[node] = stamp[bucket] == hashGen ? head[bucket] : -1;
                    head[bucket] = node;
                    stamp[bucket] = hashGen;
                    if (moves) awakeStamp[bucket] = hashGen;
                    cells++;
                }
    }

    private static final class QueryContext {
        int[] seen = new int[16];
        int token;
        int[] a = new int[256], b = new int[256];
        long[] key = new long[256];
        int count;
    }

    private final QueryContext[] queryContexts = new QueryContext[PhysicsWorkers.LIMIT];
    private int[][] chunkA = new int[0][], chunkB = new int[0][];
    private long[][] chunkKey = new long[0][];
    private int[] chunkCount = new int[0];
    private final PhysicsWorkers.Chunks queryJob = (worker, generation, from, to) -> queryChunk(worker, generation, from, to);
    private final PhysicsWorkers.Publication queryPublication=(chunk,count,ignored,data)->publishQuery(chunk,count,(QueryContext)data);

    private boolean awakeOnlyQueries;
    private static final int AWAKE_ONLY_BODIES = Integer.getInteger("roblocraft.physics.awakeOnlyBodies", 1500);

    private void queryPhase() {
        int n = bodies.size(), chunks = (n + PhysicsWorkers.CHUNK - 1) / PhysicsWorkers.CHUNK;
        int populated = 0;
        for (int level = 0; level < levelBodies.length; level++) if (levelBodies[level] > 0) populated++;
        awakeOnlyQueries = n >= AWAKE_ONLY_BODIES && populated == 1;
        if (chunks > chunkCount.length) {
            int m = Math.max(chunks, chunkCount.length * 2);
            chunkA = java.util.Arrays.copyOf(chunkA, m); chunkB = java.util.Arrays.copyOf(chunkB, m); chunkKey = java.util.Arrays.copyOf(chunkKey, m);
            chunkCount = java.util.Arrays.copyOf(chunkCount, m);
        }
        if (workers > 1 && n >= QUERY_PARALLEL) PhysicsWorkers.execute(queryJob, n, workers);
        else for (int c = 0; c < chunks; c++) queryChunk(0, 0, c * PhysicsWorkers.CHUNK, Math.min(n, c * PhysicsWorkers.CHUNK + PhysicsWorkers.CHUNK));
        int total = 0;
        for (int c = 0; c < chunks; c++) total += chunkCount[c];
        if (total > pairA.length) {
            int m = Math.max(total, pairA.length * 2);
            pairA = java.util.Arrays.copyOf(pairA, m); pairB = java.util.Arrays.copyOf(pairB, m); pairHidden = java.util.Arrays.copyOf(pairHidden, m);
            pairKey = java.util.Arrays.copyOf(pairKey, m); pairTerrain = java.util.Arrays.copyOf(pairTerrain, m);
        }
        int at = pairCount;
        for (int c = 0; c < chunks; c++) {
            int k = chunkCount[c];
            if (k == 0) continue;
            System.arraycopy(chunkA[c], 0, pairA, at, k);
            System.arraycopy(chunkB[c], 0, pairB, at, k);
            System.arraycopy(chunkKey[c], 0, pairKey, at, k);
            at += k;
        }
        java.util.Arrays.fill(pairHidden, pairCount, at, 0);
        java.util.Arrays.fill(pairTerrain, pairCount, at, false);
        pairCount = at;
    }

    private void queryChunk(int worker, int generation, int from, int to) {
        QueryContext ctx = queryContexts[worker];
        if (ctx == null) ctx = queryContexts[worker] = new QueryContext();
        int n = bodies.size();
        if (ctx.seen.length < n) { ctx.seen = new int[Math.max(n, ctx.seen.length * 2)]; ctx.token = 0; }
        ctx.count = 0;
        for (int i = from; i < to; i++) {
            byte kind = inert[i];
            if (kind == 2) continue;
            RigidBox b = null;
            if (kind == 0) { b = bodies.get(i); if (b.frozen || !b.canCollide) continue; }
            query(ctx, i, b);
        }
        PhysicsWorkers.publish(generation,queryPublication,from/PhysicsWorkers.CHUNK,ctx.count,0,ctx);
    }
    private void publishQuery(int c,int k,QueryContext ctx){
        if (k > 0) {
            if (chunkA[c] == null || chunkA[c].length < k) { int m = Math.max(k, 32); chunkA[c] = new int[m]; chunkB[c] = new int[m]; chunkKey[c] = new long[m]; }
            System.arraycopy(ctx.a, 0, chunkA[c], 0, k);
            System.arraycopy(ctx.b, 0, chunkB[c], 0, k);
            System.arraycopy(ctx.key, 0, chunkKey[c], 0, k);
        }
        chunkCount[c] = k;
    }

    private void query(QueryContext ctx, int index, RigidBox body) {
        double s = KernelConstants.STUD;
        int at = index * 6;
        double l0 = aabb[at] / s, l1 = aabb[at + 1] / s, l2 = aabb[at + 2] / s, h0 = aabb[at + 3] / s, h1 = aabb[at + 4] / s, h2 = aabb[at + 5] / s;
        int level = hashLevel[index];
        if ((body == null || body.invMass() == 0) && (awakeOnlyQueries || !awakeNear(l0, l1, l2, h0, h1, h2, level))) return;
        if (body == null) body = bodies.get(index);
        int token = ++ctx.token;
        if (token == Integer.MAX_VALUE) { java.util.Arrays.fill(ctx.seen, 0); token = ctx.token = 1; }
        int[] seen = ctx.seen;
        for (int levelCursor = level; levelCursor < KernelConstants.HASH_LEVELS; levelCursor++) {
            if (levelBodies[levelCursor] == 0) continue;
            double size = cell * (1 << levelCursor);
            int x0 = (int) Math.floor(l0 / size), x1 = (int) Math.floor(h0 / size);
            int y0 = (int) Math.floor(l1 / size), y1 = (int) Math.floor(h1 / size);
            int z0 = (int) Math.floor(l2 / size), z1 = (int) Math.floor(h2 / size);
            int cells = 0;
            for (int x = x0; x <= x1 && cells < KernelConstants.MAX_CELLS; x++) for (int y = y0; y <= y1 && cells < KernelConstants.MAX_CELLS; y++) for (int z = z0; z <= z1 && cells < KernelConstants.MAX_CELLS; z++) {
                cells++;
                int bucket = levelCursor * KernelConstants.BUCKETS + KernelConstants.hash(x, y, z);
                if (!persistentHash&&stamp[bucket] != hashGen) continue;
                for (int node = persistentHash?persistentGrid.head(bucket):head[bucket]; node >= 0; node = persistentHash?persistentGrid.next(node):next[node]) {
                    int other = persistentHash?persistentGrid.body(node):nodeBody[node];
                    if (TRACE && ctx == queryContexts[0]) visitsSeen++;
                    if (other == index || seen[other] == token) continue;
                    if (TRACE && ctx == queryContexts[0]) uniqueSeen++;
                    seen[other] = token;
                    if (hashLevel[other] < level) continue;
                    RigidBox a = body, b = bodies.get(other);
                    if (hashLevel[other] == level && index > other && !(awakeOnlyQueries && b.invMass() == 0)) continue;
                    long key = pairKey(a.id, b.id);
                    if (apart(index, other) && (liveAt[index] == 0 || liveAt[other] == 0 || pairIndex.get(key) < 0)) continue;
                    if (a.invMass() == 0 && b.invMass() == 0) continue;
                    if (a.solverBody() == b.solverBody()) continue;
                    if (ctx.count == ctx.a.length) { int m = ctx.count * 2; ctx.a = java.util.Arrays.copyOf(ctx.a, m); ctx.b = java.util.Arrays.copyOf(ctx.b, m); ctx.key = java.util.Arrays.copyOf(ctx.key, m); }
                    ctx.a[ctx.count] = index; ctx.b[ctx.count] = other; ctx.key[ctx.count] = key; ctx.count++;
                }
            }
        }
    }

    private boolean awakeNear(double l0, double l1, double l2, double h0, double h1, double h2, int level) {
        for (int levelCursor = level; levelCursor < KernelConstants.HASH_LEVELS; levelCursor++) {
            if (levelBodies[levelCursor] == 0) continue;
            double size = cell * (1 << levelCursor);
            int x0 = (int) Math.floor(l0 / size), x1 = (int) Math.floor(h0 / size);
            int y0 = (int) Math.floor(l1 / size), y1 = (int) Math.floor(h1 / size);
            int z0 = (int) Math.floor(l2 / size), z1 = (int) Math.floor(h2 / size);
            int cells = 0;
            for (int x = x0; x <= x1 && cells < KernelConstants.MAX_CELLS; x++) for (int y = y0; y <= y1 && cells < KernelConstants.MAX_CELLS; y++) for (int z = z0; z <= z1 && cells < KernelConstants.MAX_CELLS; z++) {
                cells++;
                if (persistentHash?persistentGrid.awake(levelCursor * KernelConstants.BUCKETS + KernelConstants.hash(x,y,z)):awakeStamp[levelCursor * KernelConstants.BUCKETS + KernelConstants.hash(x, y, z)] == hashGen) return true;
            }
        }
        return false;
    }

    private void addPair(int a, int b, int hidden, long key, boolean terrainPair) {
        int i = pairCount++;
        if (i >= pairA.length) {
            int n = pairA.length * 2;
            pairA = java.util.Arrays.copyOf(pairA, n); pairB = java.util.Arrays.copyOf(pairB, n); pairHidden = java.util.Arrays.copyOf(pairHidden, n);
            pairKey = java.util.Arrays.copyOf(pairKey, n); pairTerrain = java.util.Arrays.copyOf(pairTerrain, n);
        }
        pairA[i] = a; pairB[i] = b; pairHidden[i] = hidden; pairKey[i] = key; pairTerrain[i] = terrainPair;
    }

    private void ensure(int count) {
        if(staticRevision.length<count){int n=Math.max(count,staticRevision.length*2);staticRevision=java.util.Arrays.copyOf(staticRevision,n);staticMode=java.util.Arrays.copyOf(staticMode,n);staticKeys=java.util.Arrays.copyOf(staticKeys,n*6);}
        if (aabb.length < count * 6) aabb = java.util.Arrays.copyOf(aabb, Math.max(count, aabb.length / 6 * 2) * 6);
        if (fastAt.length < count) { freshPlacement(); fastAt = new boolean[Math.max(count, fastAt.length * 2)]; liveAt = new int[fastAt.length]; range = new int[6 * fastAt.length]; rangeTick = new int[fastAt.length]; rangeCells = java.util.Arrays.copyOf(rangeCells, fastAt.length); }
        if (simOf.length < count) { int n = Math.max(count, simOf.length * 2); simOf = java.util.Arrays.copyOf(simOf, n); seenStamp = java.util.Arrays.copyOf(seenStamp, n); hashLevel = java.util.Arrays.copyOf(hashLevel, n); }
    }

    private Manifold manifold(long key, RigidBox a, RigidBox b) {
        int index = pairIndex.get(key);
        if (index >= 0) return manifolds.get(index);
        Manifold manifold;
        if (!freeManifolds.isEmpty()) { index = freeManifolds.removeInt(freeManifolds.size() - 1); manifold = manifolds.get(index); }
        else { manifold = new Manifold(); manifolds.add(manifold); index = manifolds.size() - 1; }
        manifold.live = true; manifold.a = a; manifold.b = b; manifold.n = 0; manifold.key = key; manifold.index = index; a.liveManifolds++; b.liveManifolds++; live(a); live(b);
        manifold.livePosition = liveList.size(); liveList.add(index);
        manifold.f0 = manifold.f1 = -1; manifold.witness = manifold.axis = 0;
        pairIndex.put(key, index);
        return manifold;
    }

    private void retire(Manifold manifold) {
        pairIndex.remove(manifold.key);
        manifold.a.liveManifolds--; manifold.b.liveManifolds--; live(manifold.a); live(manifold.b);
        manifold.live = false; manifold.a = manifold.b = null; manifold.n = manifold.pending = 0;
        int position = manifold.livePosition, last = liveList.removeInt(liveList.size() - 1);
        if (position < liveList.size()) { liveList.set(position, last); manifolds.get(last).livePosition = position; }
        freeManifolds.add(manifold.index);
    }

    /** The cell's shapes. Blocks never change inside one advance(), so the shape stamp is read once per cell per tick instead of once per step. */
    private Cell voxelBoxes(int x, int y, int z) {
        long t = TRACE ? System.nanoTime() : 0;
        long key = blockKey(x, y, z);
        Cell cell = cells.get(key);
        if (TRACE) voxelLookups++;
        if (cell != null && cell.tick == tickId) { if (TRACE) phase[16] += System.nanoTime() - t; return cell; }
        int stamp = voxels.shapeStamp(x, y, z);
        if (cell == null || cell.stamp != stamp) {
            if (TRACE) voxelMisses++;
            cell = new Cell(x, y, z, stamp, voxels.collisionBoxes(x, y, z));
            cells.put(key, cell);
        }
        cell.tick = tickId;
        if (TRACE) phase[16] += System.nanoTime() - t;
        return cell;
    }

    private long revision(RigidBox b, double margin) {
        b.writeBounds(lo, hi);
        return voxels.revision(lo[0] - margin, lo[1] - margin, lo[2] - margin, hi[0] + margin, hi[1] + margin, hi[2] + margin);
    }

    private static boolean same(RigidBox wall, Bounds bounds) {
        return Math.abs(wall.position.x - (bounds.minX() + bounds.maxX()) / 2) < 1e-8 && Math.abs(wall.position.y - (bounds.minY() + bounds.maxY()) / 2) < 1e-8 && Math.abs(wall.position.z - (bounds.minZ() + bounds.maxZ()) / 2) < 1e-8
                && Math.abs(wall.halfExtents.x * 2 - (bounds.maxX() - bounds.minX())) < 1e-8;
    }

    private int kept;
    private double[] ux = new double[128], uy = new double[128], uz = new double[128], unx = new double[128], uny = new double[128], unz = new double[128];
    // Contact points of one world step bucketed in a 0.25 grid, so the within-0.01 duplicate test usually probes one cell instead of every kept point.
    private static final int POINT_BUCKETS = 1 << 16;
    private final int[] pointHead = new int[POINT_BUCKETS], pointStamp = new int[POINT_BUCKETS];
    private int[] pointNext = new int[128];
    private int pointGen;
    private static int pointBucket(int x, int y, int z) { int h = x * 0x9E3779B1 ^ y * 0x85EBCA6B ^ z * 0xC2B2AE35; return (h ^ h >>> 15) & POINT_BUCKETS - 1; }
    private boolean seenPoint(double x, double y, double z, double nx, double ny, double nz) {
        double gx = x * 4, gy = y * 4, gz = z * 4;
        int cx = (int) Math.floor(gx), cy = (int) Math.floor(gy), cz = (int) Math.floor(gz);
        // a point within 0.01 is in the same 0.25 cell or the one next to it on the side the fractional position is within 0.04 of
        int x0 = gx - cx < .04 + 1e-6 ? cx - 1 : cx, x1 = gx - cx > .96 - 1e-6 ? cx + 1 : cx;
        int y0 = gy - cy < .04 + 1e-6 ? cy - 1 : cy, y1 = gy - cy > .96 - 1e-6 ? cy + 1 : cy;
        int z0 = gz - cz < .04 + 1e-6 ? cz - 1 : cz, z1 = gz - cz > .96 - 1e-6 ? cz + 1 : cz;
        for (int ox = x0; ox <= x1; ox++) for (int oy = y0; oy <= y1; oy++) for (int oz = z0; oz <= z1; oz++) {
            int bucket = pointBucket(ox, oy, oz);
            if (pointStamp[bucket] != pointGen) continue;
            for (int i = pointHead[bucket]; i >= 0; i = pointNext[i]) {
                double dx = ux[i] - x, dy = uy[i] - y, dz = uz[i] - z;
                if (dx * dx + dy * dy + dz * dz < 1e-4 && unx[i] * nx + uny[i] * ny + unz[i] * nz > .999) return true;
            }
        }
        if (kept == ux.length) {
            int n = ux.length * 2;
            ux = java.util.Arrays.copyOf(ux, n); uy = java.util.Arrays.copyOf(uy, n); uz = java.util.Arrays.copyOf(uz, n);
            unx = java.util.Arrays.copyOf(unx, n); uny = java.util.Arrays.copyOf(uny, n); unz = java.util.Arrays.copyOf(unz, n);
        }
        if (kept == pointNext.length) pointNext = java.util.Arrays.copyOf(pointNext, kept * 2);
        ux[kept] = x; uy[kept] = y; uz[kept] = z; unx[kept] = nx; uny[kept] = ny; unz[kept] = nz;
        int own = pointBucket(cx, cy, cz);
        pointNext[kept] = pointStamp[own] == pointGen ? pointHead[own] : -1;
        pointHead[own] = kept;
        pointStamp[own] = pointGen;
        kept++;
        return false;
    }

    /** Manifold key of one body against one voxel shape. Mixed rather than XORed, so two bodies and cells whose low bits coincide cannot share a manifold. */
    private static long terrainKey(long shape, int body) {
        long h = (shape + body * 0x9E3779B97F4A7C15L) * 0xC2B2AE3D27D4EB4FL;
        return h ^ h >>> 29;
    }
    private static long pairKey(int a, int b) { int lo = Math.min(a, b), hi = Math.max(a, b); return ((long) lo << 32) ^ (hi & 0xffffffffL); }
    private static long blockKey(int x, int y, int z) { return ((long) x & 0x3ffffff) << 38 | ((long) z & 0x3ffffff) << 12 | ((long) y & 0xfff); }

    private static RigidBox compoundRoot(List<RigidBox> group) {
        RigidBox root = group.getFirst();
        for (int j = 1; j < group.size(); j++) if (rootBefore(group.get(j), root)) root = group.get(j);
        return root;
    }
    private static boolean rootBefore(RigidBox a, RigidBox b) {
        if (a.anchored != b.anchored) return a.anchored;
        if (!a.physical || !b.physical) return false;
        if (a.massless != b.massless) return !a.massless;
        if (a.rootPriority != b.rootPriority) return a.rootPriority > b.rootPriority;
        return largestFace(a) > largestFace(b);
    }
    private static double largestFace(RigidBox b) {
        double x = b.halfExtents.x, y = b.halfExtents.y, z = b.halfExtents.z;
        return Math.max(x * y, Math.max(y * z, x * z));
    }

    private void rebuildCompounds() {
        jointRevision++;
        IdentityHashMap<RigidBox, FixedJointCompound> was = new IdentityHashMap<>();
        for (int i = 0; i < compounds.size(); i++) { FixedJointCompound old = compounds.get(i); for (RigidBox member : old.members) was.put(member, old); old.detach(); }
        compounds.clear();
        Set<RigidBox> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < bodies.size(); i++) {
            RigidBox start = bodies.get(i);
            if (visited.contains(start)) continue;
            List<RigidBox> group = new ArrayList<>();
            group.add(start);
            visited.add(start);
            for (int cursor = 0; cursor < group.size(); cursor++) {
                RigidBox current = group.get(cursor);
                for (FixedJoint edge : jointEdges.getOrDefault(current, List.of())) {
                    RigidBox next = edge.first == current ? edge.second : edge.second == current ? edge.first : null;
                    if (next != null && visited.add(next)) group.add(next);
                }
            }
            FixedJointCompound before = was.get(start);
            boolean same = group.size() == (before == null ? 1 : before.members.length), asleep = same;
            for (RigidBox member : group) if (was.get(member) != before) same = false;
            for (RigidBox member : group) if (!member.sleeping) asleep = false;
            if (!same) for (RigidBox member : group) member.wake();
            if (group.size() < 2) continue;
            group.sort(Comparator.comparingInt(part -> part.solverIndex));
            RigidBox root = compoundRoot(group);
            List<RigidBox> placed = new ArrayList<>();
            placed.add(root);
            Set<RigidBox> posed = Collections.newSetFromMap(new IdentityHashMap<>());
            posed.add(root);
            Vector3d offset = new Vector3d();
            Quaterniond inverse = new Quaterniond();
            for (int cursor = 0; cursor < placed.size(); cursor++) for (FixedJoint edge : jointEdges.getOrDefault(placed.get(cursor), List.of())) {
                RigidBox current = placed.get(cursor), next = edge.first == current ? edge.second : edge.second == current ? edge.first : null;
                if (next == null || !posed.add(next)) continue;
                if (edge.first == current) { current.orientation.transform(edge.offset, offset); next.position.set(current.position).add(offset); next.orientation.set(current.orientation).mul(edge.rotation); }
                else { next.orientation.set(current.orientation).mul(inverse.set(edge.rotation).invert()); next.orientation.transform(edge.offset, offset); next.position.set(current.position).sub(offset); }
                next.refresh();
                placed.add(next);
            }
            FixedJointCompound made = new FixedJointCompound(group, storage);
            compounds.add(made);
            if (same && asleep && !made.body.anchored) { made.body.sleep(); made.publish(); }
        }
    }

    private static final class Manifold {
        RigidBox a, b;
        long key, seen;
        boolean live;
        int n, pending, f0 = -1, f1 = -1, witness, axis, index, livePosition;
        final int[] kind = new int[8], p0 = new int[8], p1 = new int[8], age = new int[8], kernel = new int[8];
        final int[] nextKind = new int[8], next0 = new int[8], next1 = new int[8], nextAge = new int[8];
        final double[] at = new double[24], nextAt = new double[24];
        int nk;
    }

    private static final class Glue {
        final RigidBox a, b;
        final int face;
        final double k, maxForce;
        final double[] ax = new double[4], ay = new double[4], az = new double[4], bx = new double[4], by = new double[4], bz = new double[4];
        boolean broken;

        Glue(RigidBox a, RigidBox b, int face) {
            this.a = a; this.b = b; this.face = face;
            double stud = KernelConstants.STUD;
            double asx = a.halfExtents.x / stud, asy = a.halfExtents.y / stud, asz = a.halfExtents.z / stud;
            double bsx = b.halfExtents.x / stud, bsy = b.halfExtents.y / stud, bsz = b.halfExtents.z / stud;
            corners(face, asx, asy, asz, ax, ay, az);
            for (int i = 0; i < 4; i++) {
                double wx = a.position.x / stud + a.axes[0].x * ax[i] + a.axes[1].x * ay[i] + a.axes[2].x * az[i];
                double wy = a.position.y / stud + a.axes[0].y * ax[i] + a.axes[1].y * ay[i] + a.axes[2].y * az[i];
                double wz = a.position.z / stud + a.axes[0].z * ax[i] + a.axes[1].z * ay[i] + a.axes[2].z * az[i];
                double dx = wx - b.position.x / stud, dy = wy - b.position.y / stud, dz = wz - b.position.z / stud;
                bx[i] = dx * b.axes[0].x + dy * b.axes[0].y + dz * b.axes[0].z;
                by[i] = dx * b.axes[1].x + dy * b.axes[1].y + dz * b.axes[1].z;
                bz[i] = dx * b.axes[2].x + dy * b.axes[2].y + dz * b.axes[2].z;
            }
            k = Math.min(KernelConstants.jointK(asx * 2, asy * 2, asz * 2, a.ball), KernelConstants.jointK(bsx * 2, bsy * 2, bsz * 2, b.ball));
            maxForce = KernelConstants.glueForce(Math.max(asx * 2, asy * 2), Math.max(asz * 2, bsy * 2));
        }

        boolean involves(RigidBox body) { return a == body || b == body || a.solverBody() == body.solverBody() || b.solverBody() == body.solverBody(); }
        boolean broken() { return broken; }

        void forces(LegacyKernel kernel, int sa, int sb, double[] scratch) {
            for (int i = 0; i < 4; i++) {
                locate(kernel, a.solverBody(), sa, ax[i], ay[i], az[i], scratch);
                double a0 = scratch[0], a1 = scratch[1], a2 = scratch[2];
                locate(kernel, b.solverBody(), sb, bx[i], by[i], bz[i], scratch);
                double b0 = scratch[0], b1 = scratch[1], b2 = scratch[2];
                double fx = -k * (b0 - a0), fy = -k * (b1 - a1), fz = -k * (b2 - a2);
                if (sa >= 0) kernel.force(sa, -fx, -fy, -fz, a0, a1, a2);
                if (sb >= 0) kernel.force(sb, fx, fy, fz, b0, b1, b2);
                double nx = FACE_X[face], ny = FACE_Y[face], nz = FACE_Z[face];
                locate(kernel, a.solverBody(), sa, nx, ny, nz, scratch);
                double wx = scratch[0] - (sa >= 0 ? kernelOrigin(kernel, sa, 0) : a.solverBody().position.x / KernelConstants.STUD);
                double wy = scratch[1] - (sa >= 0 ? kernelOrigin(kernel, sa, 1) : a.solverBody().position.y / KernelConstants.STUD);
                double wz = scratch[2] - (sa >= 0 ? kernelOrigin(kernel, sa, 2) : a.solverBody().position.z / KernelConstants.STUD);
                if (-(wx * fx + wy * fy + wz * fz) > maxForce) broken = true;
            }
        }

        private static void locate(LegacyKernel kernel, RigidBox body, int slot, double lx, double ly, double lz, double[] out) {
            if (slot >= 0) { kernel.point(slot, lx, ly, lz, out); return; }
            out[0] = body.position.x / KernelConstants.STUD + body.axes[0].x * lx + body.axes[1].x * ly + body.axes[2].x * lz;
            out[1] = body.position.y / KernelConstants.STUD + body.axes[0].y * lx + body.axes[1].y * ly + body.axes[2].y * lz;
            out[2] = body.position.z / KernelConstants.STUD + body.axes[0].z * lx + body.axes[1].z * ly + body.axes[2].z * lz;
        }

        private static double kernelOrigin(LegacyKernel kernel, int slot, int axis) {
            double[] origin = AXIS;
            kernel.point(slot, 0, 0, 0, origin);
            return origin[axis];
        }

        private static void corners(int face, double hx, double hy, double hz, double[] x, double[] y, double[] z) {
            double s0 = -hx, s1 = hx, t0 = -hy, t1 = hy, u0 = -hz, u1 = hz;
            if (face == 0 || face == 1) {
                double fy = face == 0 ? hy : -hy;
                x[0] = s1; y[0] = fy; z[0] = u1; x[1] = s1; y[1] = fy; z[1] = u0; x[2] = s0; y[2] = fy; z[2] = u0; x[3] = s0; y[3] = fy; z[3] = u1;
            } else if (face == 2 || face == 3) {
                double fz = face == 2 ? hz : -hz;
                x[0] = s1; y[0] = t1; z[0] = fz; x[1] = s1; y[1] = t0; z[1] = fz; x[2] = s0; y[2] = t0; z[2] = fz; x[3] = s0; y[3] = t1; z[3] = fz;
            } else {
                double fx = face == 4 ? hx : -hx;
                x[0] = fx; y[0] = t1; z[0] = u1; x[1] = fx; y[1] = t1; z[1] = u0; x[2] = fx; y[2] = t0; z[2] = u0; x[3] = fx; y[3] = t0; z[3] = u1;
            }
        }
    }
    private static final double[] AXIS = new double[3];
}
