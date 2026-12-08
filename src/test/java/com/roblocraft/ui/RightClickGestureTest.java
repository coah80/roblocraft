package com.roblocraft.ui;

import com.roblocraft.client.camera.RightClickGesture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.roblocraft.client.camera.RightClickGesture.State.*;

class RightClickGestureTest {
    @Test void tapIncludesFourPixelsAndExcludes250ms() {
        var g=new RightClickGesture();g.press(300,200,0);
        assertTrue(g.release(304,200,249_999_999));
        g.press(300,200,0);assertFalse(g.release(304,200,250_000_000));
    }
    @Test void dragExcludesFourPixels() {
        var g=new RightClickGesture();g.press(300,200,0);
        assertEquals(PENDING,g.update(304,200,1));
        assertEquals(ORBIT,g.update(304.001,200,2));
        assertFalse(g.release(300,200,3));
    }
    @Test void radialThresholdAndReturnDoNotUndoOrbit() {
        var g=new RightClickGesture();g.press(0,0,0);
        assertEquals(ORBIT,g.update(3,3,1));
        assertEquals(ORBIT,g.update(0,0,300_000_000));
    }
    @Test void holdDecisionSurvivesMovement() {
        var g=new RightClickGesture();g.press(0,0,0);
        assertEquals(PENDING,g.update(0,0,249_999_999));
        assertEquals(HOLD,g.update(0,0,250_000_000));
        assertEquals(HOLD,g.update(50,50,260_000_000));
        assertFalse(g.release(50,50,270_000_000));
        assertEquals(IDLE,g.state());
    }
    @Test void cancellationDoesNotTap() {
        var g=new RightClickGesture();g.press(0,0,0);g.cancel();
        assertFalse(g.release(0,0,1));
    }
}
