package com.roblocraft.physics;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhysicsAllocationTest {
    @Test void warmedThousandBodyStepAllocatesLessThanOneKilobyte() {
        ThreadMXBean bean=(ThreadMXBean)ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported(),"Allocation accounting required");
        bean.setThreadAllocatedMemoryEnabled(true);
        PhysicsWorld world=PhysicsEvidence.awakeScene(1000);
        for(int i=0;i<400;i++){PhysicsEvidence.forceAwake(world);world.tick();}
        long caller=Thread.currentThread().threadId();
        long[] ids=java.util.Arrays.stream(bean.getAllThreadIds()).filter(id->{var info=bean.getThreadInfo(id);return id==caller||info!=null&&info.getThreadName().startsWith("Roblocraft-physics-");}).toArray();
        long before=allocated(bean,ids);
        int steps=200;
        for(int i=0;i<steps;i++){PhysicsEvidence.forceAwake(world);world.tick();}
        long bytes=allocated(bean,ids)-before;
        System.out.println("ALLOCATION bodies=1000 steps="+steps+" bytesPerStep="+bytes/(double)steps);
        assertTrue(bytes<1024L*steps,"Steady-state core allocation bytes/step="+bytes/(double)steps);
    }
    private static long allocated(ThreadMXBean bean,long[] ids){long total=0;for(int i=0;i<ids.length;i++)total+=bean.getThreadAllocatedBytes(ids[i]);return total;}
}
