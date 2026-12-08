package com.roblocraft.netown;

public final class NetOwn {
    private NetOwn() {}
    public static final double STUD = .36;

    public static final int PROTOCOL = 1;

    public static final int OWNER_JOB_TICKS = 2;

    public static final int SWITCH_DELAY_TICKS = 2;

    public static final int SERVER_HOLD_TICKS = 60;
    public static final int HANDOFF_DWELL_TICKS = 20;
    public static final double HANDOFF_MARGIN = 2;
    public static final double MIN_RADIUS = 10 * STUD, MAX_RADIUS_STUDS = 1000;

    public static final double MAX_RADIUS = Math.min(MAX_RADIUS_STUDS * STUD, 160);
    public static final double CLIENT_SLOP = 1.05, SERVER_SLOP = 1.00;

    public static final double PROJECTILE_SPEED = 25 * STUD;

    public static final int RADIUS_ADJUST_TICKS = 20;
    public static final double RADIUS_SHRINK = .7, RADIUS_GROW = 1.05, DUTY_LIMIT = .40, DUTY_LOW = .20, FPS_OK = 40;

    public static final int PACKET_BYTES = 1292;

    public static final double MIN_SIZE = 2, MAX_SIZE = 50, MIN_DISTANCE = 9, MAX_DISTANCE = 1e6, DETAIL_DISTANCE = 400;

    public static final int ADAPT_TICKS = 60;
    public static final double HEALTH_LOW = .5, HEALTH_HIGH = .9;

    public static final int BUFFER_MAX = 8, BUFFER_MIN = 2;
    public static final double DELAY_FACTOR = 1.5, EMA = .1, EMA_FAST = .8, MAX_DELAY = .5, TARGET_DELAY_START = .1;

    public static final double TELEPORT_SPEED = 100 * STUD, TELEPORT_RATIO = 5;

    public static final double MAX_SPEED = 1000 * STUD, MAX_ANGULAR = 200;
    public static final int MAX_ITEMS_PER_PACKET = 128, MAX_PACKETS_PER_SECOND = 30, MAX_ITEMS_PER_SECOND = 1500, MAX_VIOLATIONS = 3, VIOLATION_WINDOW_TICKS = 100;

    public static final double TELEPORT_SLACK = 4, RANGE_SLACK = 16;

    public static final double STAMP_WINDOW_MS = 2000;
}
