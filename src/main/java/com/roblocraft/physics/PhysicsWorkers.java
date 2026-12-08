package com.roblocraft.physics;

import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Worker pool that splits a range of independent items into chunks the threads claim as they become free.
 * The dispatching thread takes chunks too and, if a worker that claimed one is slow to finish (a preempted thread on a busy machine), runs that chunk itself after a short wait,
 * so a stalled worker costs at most that wait. Chunks must be idempotent: a reclaimed chunk can be computed twice.
 */
final class PhysicsWorkers {
    /** Runs items [from,to) as worker `worker` of dispatch `generation`; it must stop writing results once {@link #current} says the dispatch is over. */
    interface Chunks { void run(int worker, int generation, int from, int to); }
    interface Publication { void run(int first,int second,int third,Object data); }
    static final int LIMIT=Math.max(1,Math.min(6,Runtime.getRuntime().availableProcessors()-1));
    static final int CHUNK=16,MAX_ITEMS=(1<<20)-CHUNK;
    /** How long the dispatcher waits for a worker's chunk before running it itself. */
    private static final long RECLAIM_NANOS=100_000;
    private static final Object DISPATCH=new Object(),WAKE=new Object();
    private static final Object PUBLISH=new Object();
    static void publish(int observed,Publication publication,int first,int second,int third,Object data){
        if(observed==0){publication.run(first,second,third,data);return;}
        synchronized(PUBLISH){if(live==observed)publication.run(first,second,third,data);}
    }
    /** Generation (24 bits), item count (20 bits) and next unclaimed item (20 bits) in one word, so a claim is valid only against the dispatch it was read from and a late worker can never take a chunk of a later one. */
    private static final AtomicLong CLAIM=new AtomicLong();
    /** Per chunk, the generation that finished it. */
    private static AtomicIntegerArray ready=new AtomicIntegerArray(256);
    private static Chunks work;
    private static int generation;
    private static volatile int live;
    private static volatile int limit=1;
    static {
        for(int i=1;i<LIMIT;i++){
            final int worker=i;
            Thread thread=new Thread(()->loop(worker),"Roblocraft-physics-"+worker);
            thread.setDaemon(true);thread.start();
        }
    }
    private static void loop(int worker){
        int observed=0;
        for(;;){
            synchronized(WAKE){
                while(generation==observed)try{WAKE.wait();}catch(InterruptedException ignored){}
                observed=generation;
            }
            if(worker<limit)while(claim(worker,observed));
        }
    }
    /** True while dispatch `observed` is the one in progress. */
    static boolean current(int observed){return live==observed;}
    /** Takes the next unclaimed chunk of dispatch `observed` and runs it; false once the dispatch has none left. */
    private static boolean claim(int worker,int observed){
        long tag=observed&0xFFFFFFL;
        for(;;){
            long state=CLAIM.get();
            if(state>>>40!=tag)return false;
            Chunks job=work;
            int from=(int)(state&0xFFFFF),count=(int)(state>>>20&0xFFFFF);
            if(from>=count)return false;
            if(!CLAIM.compareAndSet(state,state+CHUNK))continue;
            try{job.run(worker,observed,from,Math.min(count,from+CHUNK));ready.set(from/CHUNK,observed);}catch(Throwable error){/* never reported done, so the dispatcher runs the chunk itself */}
            return true;
        }
    }
    /** Runs job over [0,count) in chunks on up to `workers` threads, the caller included, and returns once every chunk is done. */
    static void execute(Chunks job,int count,int workers){
        synchronized(DISPATCH){
            int chunks=(count+CHUNK-1)/CHUNK;
            if(ready.length()<chunks)ready=new AtomicIntegerArray(Math.max(chunks,ready.length()*2));
            work=job;limit=workers;
            int observed;
            synchronized(PUBLISH){synchronized(WAKE){observed=++generation;live=observed;CLAIM.set((observed&0xFFFFFFL)<<40|(long)count<<20);WAKE.notifyAll();}}
            try{
            while(claim(0,observed));
            long deadline=System.nanoTime()+RECLAIM_NANOS;
            for(int c=0;c<chunks;c++)
                while(ready.get(c)!=observed){
                    if(System.nanoTime()>deadline){job.run(0,observed,c*CHUNK,Math.min(count,c*CHUNK+CHUNK));ready.set(c,observed);break;}
                    Thread.onSpinWait();
                }
            }finally{synchronized(PUBLISH){live=0;work=null;}}
        }
    }
}
