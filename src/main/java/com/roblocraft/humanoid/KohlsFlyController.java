package com.roblocraft.humanoid;

public final class KohlsFlyController {
    private Vector momentum = Vector.ZERO;
    private Vector velocity = Vector.ZERO;
    private boolean active;
    private double yaw, pitch;
    public boolean active() { return active; }
    public void setActive(boolean value) { active = value; }
    public Vector velocity() { return velocity; }
    public double yaw() { return yaw; }
    public double pitch() { return pitch; }
    public void reset() { momentum = velocity = Vector.ZERO; active = false; }
    public Vector step(Vector direction, double cameraYaw, double cameraPitch, boolean up, boolean down, double flyingSpeed) {
        if (!active) return Vector.ZERO;
        Vector right = new Vector(Math.cos(cameraYaw), 0, Math.sin(cameraYaw));
        Vector forward = new Vector(-Math.sin(cameraYaw)*Math.cos(cameraPitch), -Math.sin(cameraPitch), Math.cos(cameraYaw)*Math.cos(cameraPitch));
        Vector cameraUp = new Vector(-Math.sin(cameraYaw)*Math.sin(cameraPitch), Math.cos(cameraPitch), Math.cos(cameraYaw)*Math.sin(cameraPitch));
        Vector move = direction.flat();
        if (move.length() > 1) move = move.normalized();
        momentum = new Vector(clamp(momentum.x()*.95 + move.dot(right)*5),
            clamp(momentum.y()*.95 + (up ? 5 : down ? -5 : 0)),
            clamp(momentum.z()*.95 + move.dot(forward)*5));
        velocity = right.scale(momentum.x()).add(cameraUp.scale(momentum.y())).add(forward.scale(momentum.z())).scale(flyingSpeed/.05);
        double alpha = 1-Math.exp(-RobloxConstants.DT/.035);
        yaw += Math.atan2(Math.sin(cameraYaw-yaw), Math.cos(cameraYaw-yaw))*alpha;
        pitch += (cameraPitch-pitch)*alpha;
        return velocity.scale(RobloxConstants.DT);
    }
    private static double clamp(double value) { return Math.max(-100, Math.min(100, value)); }
}
