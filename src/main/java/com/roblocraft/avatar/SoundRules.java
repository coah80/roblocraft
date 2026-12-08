package com.roblocraft.avatar;

public final class SoundRules {
    public static float running(float speed) {return speed/8;}
    public static float climbing(float speed) {return speed/5.5f;}
    public static float landing(float speed) {return Math.clamp((speed-50)/110,0,1);}
    public static float splash(float speed) {return Math.min(1,speed/350);}
    public static float falling(float seconds) {return Math.clamp(seconds-.3f,0,1.2f);}
}
