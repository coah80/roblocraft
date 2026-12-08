package com.roblocraft.client.camera;

public final class RightClickGesture {
    public enum State { IDLE, PENDING, ORBIT, HOLD }
    private State state = State.IDLE;
    private long pressed;
    private double x, y;
    public State state() { return state; }
    public void press(double x, double y, long now) { this.x=x; this.y=y; pressed=now; state=State.PENDING; }
    public State update(double x, double y, long now) {
        if (state == State.PENDING) {
            if (now-pressed >= 250_000_000L) state=State.HOLD;
            else if (Math.hypot(x-this.x,y-this.y)>4) state=State.ORBIT;
        }
        return state;
    }
    public boolean release(double x, double y, long now) {
        update(x,y,now);
        boolean tap=state==State.PENDING;
        state=State.IDLE;
        return tap;
    }
    public void cancel() { state=State.IDLE; }
}
