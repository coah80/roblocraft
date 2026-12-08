package com.roblocraft.physics;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

final class SolverTeam {
    interface Task { void run(int part, int worker); }

    private static final boolean BUSY_WAIT=Boolean.getBoolean("roblocraft.physics.solverBusyWait");
    private static final boolean STATIC_ASSIGNMENT=BUSY_WAIT||Boolean.getBoolean("roblocraft.physics.solverStaticAssignment");
    private static final long SPIN_NANOS = 300_000;
    private final int size;
    private final Thread[] threads;
    private volatile int generation;
    private volatile Task task;
    private volatile int parts;
    private volatile Throwable failure;
    private volatile Thread waiter;
    private volatile boolean stopped;
    private final AtomicInteger pending = new AtomicInteger();
    private final AtomicLong claims=new AtomicLong();

    SolverTeam(int size) {
        this.size = size;
        threads = new Thread[size];
        for (int w = 1; w < size; w++) {
            final int worker = w;
            Thread thread = new Thread(() -> loop(worker), "Roblocraft-solver-" + w);
            thread.setDaemon(true);
            threads[w] = thread;
            thread.start();
        }
    }

    private void loop(int worker) {
        int seen = 0;
        while(!stopped) {
            long deadline = System.nanoTime() + SPIN_NANOS;
            while (generation == seen) {
                if(stopped)return;
                if (System.nanoTime() > deadline) LockSupport.park(this);
                else Thread.onSpinWait();
            }
            seen = generation;
            if(!STATIC_ASSIGNMENT){work(seen,worker);continue;}
            try {
                Task job = task;
                int n = parts;
                for (int p = worker; p < n; p += size) job.run(p, worker);
            } catch (Throwable error) {
                failure = error;
            }
            if(pending.decrementAndGet()==0&&!BUSY_WAIT)LockSupport.unpark(waiter);
        }
    }
    void close(){stopped=true;for(int w=1;w<size;w++)LockSupport.unpark(threads[w]);}

    private void work(int observed,int worker){
        for(;;){
            long state=claims.get();
            if((int)(state>>>32)!=observed)return;
            int part=(int)state&65535,count=(int)(state>>>16)&65535;
            if(part>=count)return;
            Task job=task;
            if(!claims.compareAndSet(state,state+1))continue;
            try{job.run(part,worker);}catch(Throwable error){failure=error;}
            if(pending.decrementAndGet()==0&&!BUSY_WAIT)LockSupport.unpark(waiter);
        }
    }

    void run(int count, Task job) {
        if (size == 1) {
            for (int p = 0; p < count; p++) job.run(p, 0);
            return;
        }
        task = job;
        parts = count;
        failure = null;
        waiter=Thread.currentThread();
        pending.set(STATIC_ASSIGNMENT?size-1:count);
        int observed=generation+1;
        if(!STATIC_ASSIGNMENT)claims.set((long)observed<<32|(long)count<<16);
        generation=observed;
        for (int w = 1; w < size; w++) LockSupport.unpark(threads[w]);
        if(STATIC_ASSIGNMENT)for (int p = 0; p < count; p += size) job.run(p, 0);
        else work(observed,0);
        long deadline=System.nanoTime()+2_000_000;
        while (pending.get() > 0) {
            if(BUSY_WAIT||System.nanoTime()<deadline)Thread.onSpinWait();
            else LockSupport.parkNanos(this,100_000);
        }
        waiter=null;
        Throwable error = failure;
        if (error != null) throw new IllegalStateException("Solver worker failed", error);
    }
}
