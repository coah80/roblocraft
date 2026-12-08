package com.roblocraft.client;

import java.util.*;

final class FrameStepStats {
    private record Sample(double[] value, long tick, float partial, String phase) {}
    private final List<Sample> samples = new ArrayList<>();
    private final boolean angles;
    public FrameStepStats(boolean angles){this.angles=angles;}
    public void add(double[] value, long tick, float partial, String phase) {
        samples.add(new Sample(value.clone(), tick, partial, phase));
    }
    public record Result(int frames, int moving, int steps, double median, double maxDelta, int maxFlat, int invalid) {}
    public Result result() {
        List<Double> deltas = new ArrayList<>();
        Map<String,List<Double>> phases=new HashMap<>();
        for (int i=1;i<samples.size();i++) if (samples.get(i).phase.equals(samples.get(i-1).phase)) {
            double d=delta(samples.get(i-1),samples.get(i));deltas.add(d);phases.computeIfAbsent(samples.get(i).phase,k->new ArrayList<>()).add(d);
        }
        Map<String,Double> medians=new HashMap<>();phases.forEach((k,v)->{v.sort(Double::compare);medians.put(k,v.get(v.size()/2));});
        List<Double> sorted = deltas.stream().sorted().toList();
        double median = sorted.isEmpty()?0:sorted.get(sorted.size()/2), max=0;
        int steps=0, flat=0, maxFlat=0, moving=0;
        for (int i=1;i<samples.size();i++) {
            var a=samples.get(i-1);var b=samples.get(i);
            if (!a.phase.equals(b.phase)) { flat=0;continue; }
            double d=delta(a,b);max=Math.max(max,d);
            if(d<=1e-6) { flat++;maxFlat=Math.max(maxFlat,flat); }
            else {
                moving++;
                if(flat>=2 && d>Math.max(angles?.05:.001,3*Math.max(medians.get(b.phase),1e-6)) && (a.tick!=b.tick || b.partial<a.partial) && !continues(i))steps++;
                flat=0;
            }
        }
        int invalid=0;for(var sample:samples)if(Arrays.stream(sample.value).anyMatch(v->!Double.isFinite(v)))invalid++;
        return new Result(samples.size(),moving,steps,median,max,maxFlat,invalid);
    }
    /** Whether the value keeps moving over the rest of sample i's tick. A clip that holds a pose and then moves again also shows flat frames followed by a jump at a tick boundary, but the movement it starts is interpolated across the tick; a tick-quantized value jumps and then sits flat until the next tick. */
    private boolean continues(int i) {
        for(int j=i+1;j<samples.size()&&samples.get(j).phase.equals(samples.get(i).phase)&&samples.get(j).tick==samples.get(i).tick;j++)if(delta(samples.get(j-1),samples.get(j))>1e-6)return true;
        return false;
    }
    private double delta(Sample a,Sample b) {
        double sum=0;for(int j=0;j<a.value.length;j++){double d=b.value[j]-a.value[j];if(angles)d=((d+180)%360+360)%360-180;sum+=d*d;}return Math.sqrt(sum);
    }
}
