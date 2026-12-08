package com.roblocraft.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;

class UiMathTest {
    @Test void healthSamplesAndClamps(){for(double value:new double[]{-1,Double.NaN,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY})assertEquals(0xFF1C00,UiMath.healthColor(value));assertEquals(0xFF1C00,UiMath.healthColor(.1));assertEquals(0xFAEB00,UiMath.healthColor(.5));assertEquals(0x1BFC6B,UiMath.healthColor(.8));assertEquals(0x1BFC6B,UiMath.healthColor(1));assertEquals(0xEC8C08,UiMath.healthColor(.3));}
    @Test void namesUseFlooredLuaHash(){assertEquals(0xDA8541,UiMath.nameColor("Roblox"));assertEquals(0x6B327C,UiMath.nameColor("Builderman"));assertEquals(0xFD2943,UiMath.nameColor(""));assertEquals(0xD7C59A,UiMath.nameColor("azzz"));}
    @Test void damageExpandsRatherThanAlphaTween(){assertEquals(1,UiMath.damageScale(0));assertEquals(15.25,UiMath.damageScale(5));assertEquals(20,UiMath.damageScale(10));assertEquals(.75,UiMath.damageAlpha(0,1));assertTrue(UiMath.damageAlpha(.5,1)<.11);assertEquals(0,UiMath.damageAlpha(10,1));assertEquals(0,UiMath.damageAlpha(0,0));}
    @Test void scoresSeparateKillsDeathsAndPlayers(){var s=new LeaderStats();var a=UUID.randomUUID();var b=UUID.randomUUID();s.killed(a);s.killed(a);s.died(a);s.died(b);s.killed(null);assertEquals(new LeaderStats.Score(2,1,0),s.get(a));assertEquals(new LeaderStats.Score(0,1,0),s.get(b));s.level(a,7);s.killed(a);assertEquals(7,s.get(a).level());s.clear();assertEquals(new LeaderStats.Score(0,0,0),s.get(a));}
    @Test void bubblesUseLengthAndOwnership(){assertEquals(8,UiMath.bubbleLifetime(0,true));assertEquals(15,UiMath.bubbleLifetime(100,true));assertEquals(16,UiMath.bubbleLifetime(38,false),.1);}
}
