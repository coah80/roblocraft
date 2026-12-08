package com.roblocraft.roblox.relay;

/** Hard limits of the avatar relay. Everything a client sends or receives is checked against these before anything is allocated or drawn. */
public final class RelayLimits {
    private RelayLimits() {}

    /** Bytes of one transfer chunk. A serverbound custom payload may carry 32767 bytes in total, so a chunk plus its header stays below that. */
    public static final int CHUNK = 30_000;
    /** A whole bundle on the wire (compressed). Real avatars with PBR maps are 1 to 11 MB. */
    public static final int MAX_WIRE = 32 * 1024 * 1024;
    /** A whole bundle after inflating; the inflater is cut off here, so a small file cannot expand into memory. */
    public static final int MAX_RAW = 96 * 1024 * 1024;
    public static final int MAX_CHUNKS = (MAX_WIRE + CHUNK - 1) / CHUNK;
    public static final int MIN_WIRE = 16;

    public static final int MAX_PIECES = 160;
    public static final int MAX_IMAGES = 64;
    public static final int MAX_EFFECTS = 32;
    public static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    public static final int MAX_IMAGE_SIDE = 4096;
    public static final long MAX_IMAGE_PIXELS = 16_777_216L;
    /** Pixels over every image of one bundle (4 bytes each once decoded). */
    public static final long MAX_TOTAL_PIXELS = 48_000_000L;
    public static final int MAX_MESH_VERTICES = 200_000;
    public static final int MAX_MESH_FACES = 400_000;
    public static final int MAX_TOTAL_VERTICES = 800_000;
    public static final int MAX_TOTAL_FACES = 1_600_000;
    /** Largest distance from a piece's origin that any of its vertices may reach after its matrix, in studs. An avatar is a dozen studs tall; this stops a bundle from drawing a wall across everybody's view. */
    public static final float MAX_EXTENT = 24f;
    public static final float MAX_MATRIX = 256f;
    public static final int MAX_R15_JSON = 256 * 1024;
    public static final int MAX_PROPS = 128;
    public static final int MAX_PROP_ARRAY = 64;

    /** Server: bundles that can be in flight from uploaders at once, and how long an upload may stall before it is dropped. */
    public static final int MAX_ACTIVE_UPLOADS = 4;
    public static final long UPLOAD_STALL_NANOS = 20_000_000_000L;
    public static final long UPLOAD_GAP_NANOS = 1_000_000_000L;
    /** Server: chunks accepted from one player per tick (a legitimate client sends at most {@link #UPLOAD_CHUNKS_PER_TICK}). */
    public static final int UPLOAD_CHUNKS_PER_TICK = 8;
    public static final int MAX_UPLOAD_CHUNKS_PER_TICK = 16;
    public static final int DOWNLOAD_CHUNKS_PER_TICK = 4;
    public static final int MAX_DOWNLOADS_PER_PLAYER = 3;
    /** Server: bytes one player may upload or download per hour. */
    public static final long UPLOAD_BYTES_PER_HOUR = 128L * 1024 * 1024;
    public static final long DOWNLOAD_BYTES_PER_HOUR = 512L * 1024 * 1024;
    public static final int THIRD_PARTY_KEYS_PER_PLAYER = 16;
    /** Server: a player whose uploads were rejected this many times is refused uploads for {@link #STRIKE_BAN_NANOS}. */
    public static final int STRIKES = 3;
    public static final long STRIKE_BAN_NANOS = 10L * 60 * 1_000_000_000L;
    /** A stored bundle older than this can be replaced by any accepted upload, not only a richer one. */
    public static final long REPLACE_AFTER_MILLIS = 6L * 60 * 60 * 1000;

    public static final int CLIP_MAX_WIRE = 2 * 1024 * 1024;
    public static final int CLIP_MAX_RAW = 12 * 1024 * 1024;
    public static final int MAX_CLIP_SECONDS = 600;
    public static final int MAX_CLIP_NAME = 64;
    public static final int MAX_CLIP_JOINTS = 64;
    public static final int MAX_CLIP_FACE = 64;
    public static final int MAX_CLIP_TRACK_KEYS = 30_000;
    public static final int MAX_CLIP_KEYS = 300_000;
    public static final float MAX_CLIP_OFFSET = 64f;
    public static final float MAX_CLIP_ANGLE = 1000f;
    public static final float MAX_CLIP_VALUE = 100f;
    public static final float MAX_CLIP_TANGENT = 100_000f;
    public static final float MAX_CLIP_WEIGHT = 8f;
    public static final int MAX_STORED_CLIPS = 8192;
    public static final int CLIP_UPLOADS_PER_HOUR = 240;
    public static final int WANTS_PER_TICK = 8;
    public static final int WANTS_PER_HOUR = 2048;
    public static final int MAX_PENDING_WANTS = 256;
    public static final long WANT_BROADCAST_NANOS = 20_000_000_000L;
    public static final int MAX_WANT_COOLDOWNS = 4096;
    public static final long CLIP_WAIT_NANOS = 30_000_000_000L;
    public static final long CLIP_RETRY_NANOS = 60_000_000_000L;
    public static final int MAX_HELD_CLIPS = 256;
    public static final int MAX_CLIENT_WANTS = 256;

    public static int chunks(int size) { return (size + CHUNK - 1) / CHUNK; }
}
