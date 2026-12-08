package com.roblocraft.roblox;

import com.roblocraft.client.avatar.R15Rig;
import java.awt.image.BufferedImage;
import java.util.*;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class LayeredClothing {
    record Item(int type,String name,int order,RbxMesh mesh,RbxMesh reference,RbxMesh cage,float[] referenceOrigin,float[] cageOrigin,float[] importOrigin,BufferedImage texture,int tint,float puffiness,float shrink,BuiltAvatar.Surface surface,String attachment,float[] meshScale,HsrData hsr) {}
    record Body(RbxMesh cage,float[] origin,float[] importOrigin,float[] scale,HsrData hsr) {}
    record Result(RbxMesh mesh,BuiltAvatar.Weights weights) {}
    record Built(Item item,Result result) {}
    record Fit(List<Built> built,Rbf[] bodies,boolean[][] faces) {
        BuiltAvatar.Piece apply(BuiltAvatar.Piece piece,Matrix4f[] rest){
            int p=piece.part();var mesh=piece.mesh();if(mesh==null||p<0||p>=R15Rig.PARTS)return piece;
            var solution=bodies[p];int[][] kept=keep(mesh.faces(),faces[p]);boolean moved=solution!=null&&solution.centers!=null;
            if(!moved&&kept==mesh.faces())return piece;
            var vertices=mesh.vertices();
            if(moved){
                var place=new Matrix4f(rest[p]).mul(piece.local());var back=new Matrix4f(place).invert();var at=new Vector3f();float[][] out=new float[vertices.length][];
                for(int i=0;i<vertices.length;i++){
                    var v=vertices[i].clone();place.transformPosition(v[0],v[1],v[2],at);var q=solution.eval(new float[]{at.x,at.y,at.z});back.transformPosition(q[0],q[1],q[2],at);v[0]=at.x;v[1]=at.y;v[2]=at.z;out[i]=v;
                }
                vertices=out;
            }
            return piece.withMesh(new RbxMesh(vertices,kept,mesh.skin(),mesh.facs()));
        }
    }

    private static final float UV_MATCH=9.536743e-07f,UV_GRID=341.33334f,WELD=1e-8f,WELD_CELL=5000,FREE=1e-5f,MAX_CAGE_DISTANCE=10,CAGE_DEFORM_LIMIT=15,COVERAGE=.22f,RIGIDITY=.45f,SHRINK_LAPLACIAN=.3f,SHRINK_NORMAL=.2f;
    private static final Map<String,Integer> BONES=new HashMap<>();
    static {for(int i=0;i<R15Rig.PARTS;i++)BONES.put(R15Rig.NAMES[i],i);BONES.put("Root",R15Rig.LOWER_TORSO);BONES.put("HumanoidRootNode",R15Rig.LOWER_TORSO);BONES.put("HumanoidRootPart",R15Rig.LOWER_TORSO);}

    private static Matrix4f cf(float[] c){return R15Rig.cframe(c);}

    private static final class Base {
        final List<float[]> pos=new ArrayList<>();final List<int[]> tris=new ArrayList<>();final List<Integer> owner=new ArrayList<>();final List<int[]> members=new ArrayList<>();final BitSet coverage=new BitSet();final int[][] cageMaps=new int[R15Rig.PARTS][],slices=new int[R15Rig.PARTS][];
        @SuppressWarnings("unchecked") private final List<float[]>[] uvs=new List[64*64];
        private final Map<Long,List<float[]>> welds=new HashMap<>();private int[][] near;
        int find(float u,float v){
            int cx=(int)(u*UV_GRID),cy=(int)(v*UV_GRID);
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++){
                var cell=uvs[((cy+dy&63)<<6)+(cx+dx&63)];if(cell==null)continue;
                for(var e:cell){float du=e[0]-u,dv=e[1]-v;if(du*du+dv*dv<UV_MATCH)return (int)e[2];}
            }
            return -1;
        }
        private static long key(long x,long y,long z){return (x&0x1fffffL)<<42|(y&0x1fffffL)<<21|z&0x1fffffL;}
        private int weld(float[] p){
            long x=(long)Math.floor(p[0]*WELD_CELL),y=(long)Math.floor(p[1]*WELD_CELL),z=(long)Math.floor(p[2]*WELD_CELL);
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
                var cell=welds.get(key(x+dx,y+dy,z+dz));if(cell==null)continue;
                for(var e:cell)if(d2(e,p)<WELD)return (int)e[3];
            }
            return -1;
        }
        void add(int part,Body body,Matrix4f place){
            var vs=body.cage().vertices();int[] map=new int[vs.length];var p=new Vector3f();var s=body.scale();
            float r=COVERAGE*(float)Math.cbrt(s[0]*s[1]*s[2]),inv=1/(r+r);Map<Long,float[]> picks=new HashMap<>();
            for(int i=0;i<vs.length;i++){
                var v=vs[i];int index=find(v[6],v[7]);
                if(index<0){
                    place.transformPosition(v[0]*s[0],v[1]*s[1],v[2]*s[2],p);float[] at={p.x,p.y,p.z};index=weld(at);
                    if(index<0){
                        index=pos.size();pos.add(at);owner.add(part);
                        welds.computeIfAbsent(key((long)Math.floor(at[0]*WELD_CELL),(long)Math.floor(at[1]*WELD_CELL),(long)Math.floor(at[2]*WELD_CELL)),k->new ArrayList<>()).add(new float[]{at[0],at[1],at[2],index});
                        long cell=key((long)Math.floor(at[0]*inv),(long)Math.floor(at[1]*inv),(long)Math.floor(at[2]*inv));var pick=picks.get(cell);
                        if(pick==null||Math.abs(pick[0])>Math.abs(at[0]))picks.put(cell,new float[]{at[0],index});
                    }
                    int cx=(int)(v[6]*UV_GRID),cy=(int)(v[7]*UV_GRID),slot=((cy&63)<<6)+(cx&63);
                    if(uvs[slot]==null)uvs[slot]=new ArrayList<>();uvs[slot].add(new float[]{v[6],v[7],index});
                }
                map[i]=index;
            }
            for(var pick:picks.values())coverage.set((int)pick[1]);
            for(var f:body.cage().faces()){int a=map[f[0]],b=map[f[1]],c=map[f[2]];if(a!=b&&b!=c&&a!=c)tris.add(new int[]{a,b,c});}
            var slice=Arrays.stream(map).distinct().sorted().toArray();members.add(slice);slices[part]=slice;cageMaps[part]=map;
        }
        int[][] neighbours(){
            if(near!=null)return near;
            List<Set<Integer>> sets=new ArrayList<>();for(int i=0;i<pos.size();i++)sets.add(new HashSet<>());
            for(var t:tris)for(int k=0;k<3;k++)for(int m=1;m<3;m++)sets.get(t[k]).add(t[(k+m)%3]);
            near=new int[pos.size()][];for(int i=0;i<near.length;i++)near[i]=sets.get(i).stream().mapToInt(Integer::intValue).toArray();
            return near;
        }
    }

    static int rank(int type){return switch(type){case 66,69->0;case 72->1;case 64->2;case 65->3;case 68->4;case 67->5;default->6;};}

    private static final class Layer {
        final Item item;final Matrix4f place;final float[][] inner,outer;final byte[] state,sample;final boolean[] matched;final int[] innerMap,cageMap;
        float[][] fitted,onBase,puffed;boolean[] above,first,faces;
        Layer(Item item,Matrix4f place,float[][] inner,float[][] outer,byte[] state,byte[] sample,boolean[] matched,int[] innerMap,int[] cageMap){this.item=item;this.place=place;this.inner=inner;this.outer=outer;this.state=state;this.sample=sample;this.matched=matched;this.innerMap=innerMap;this.cageMap=cageMap;}
        boolean[] free(){boolean[] out=new boolean[state.length];for(int v=0;v<out.length;v++)out[v]=state[v]==2;return out;}
    }

    static Fit build(List<Item> items,Body[] bodies,Matrix4f[] rest,List<String> skipped) {
        List<Item> ordered=new ArrayList<>(items);ordered.sort(Comparator.comparingInt(Item::order).thenComparingInt(i->rank(i.type())));
        var base=new Base();
        for(int p=0;p<R15Rig.PARTS;p++){var b=bodies[p];if(b!=null)base.add(p,b,new Matrix4f(rest[p]).mul(cf(b.origin())));}
        float[][] body=base.pos.toArray(new float[0][]);int[][] tris=base.tris.toArray(new int[0][]);
        List<Layer> layers=new ArrayList<>();
        for(var item:ordered)try{layers.add(layer(item,base,bodies,rest));}catch(RuntimeException e){skipped.add("layered clothing "+item.name()+" could not be fitted: "+e);}
        boolean[] shown=prepareHidden(layers,body.length);
        markFirstVisible(layers,body.length);
        var kept=expand(layers,body,tris,skipped);
        rigidity(kept,body,tris);
        puff(kept);
        compressLayers(kept,tris);
        float[][] compressed=compressBody(kept,base,body);
        Rbf[] solutions=new Rbf[R15Rig.PARTS];boolean[][] bodyFaces=new boolean[R15Rig.PARTS][];
        if(!kept.isEmpty()){
            float[][] shrunk=copy(body);shrink(shrunk,tris,shown,-SHRINK_NORMAL);
            for(int i=0;i<kept.size()-1;i++)shrink(kept.get(i).inner,tris,kept.get(i).above,SHRINK_NORMAL);
            for(int p=0;p<R15Rig.PARTS;p++){
                var slice=base.slices[p];if(slice==null)continue;
                List<float[]> from=new ArrayList<>(),to=new ArrayList<>();for(int v:slice){from.add(body[v]);to.add(shrunk[v]);}
                solutions[p]=Rbf.build(from,to);
            }
            cullFaces(kept,bodies,base,bodyFaces,body.length);
        }
        List<Built> out=new ArrayList<>();
        for(int i=0;i<kept.size();i++){var layer=kept.get(i);try{out.add(new Built(layer.item,finish(layer,kept,i,compressed,base)));}catch(RuntimeException e){skipped.add("layered clothing "+layer.item.name()+" could not be fitted: "+e);}}
        return new Fit(out,solutions,bodyFaces);
    }
    private static int[][] keep(int[][] faces,boolean[] shown){
        if(shown==null||shown.length!=faces.length)return faces;
        List<int[]> out=new ArrayList<>(faces.length);for(int f=0;f<faces.length;f++)if(shown[f])out.add(faces[f]);
        return out.toArray(new int[0][]);
    }
    private static boolean[] prepareHidden(List<Layer> layers,int count){
        boolean[] shown=new boolean[count];Arrays.fill(shown,true);
        for(int i=layers.size()-1;i>=0;i--){
            var layer=layers.get(i);if(i<layers.size()-1)layer.above=shown.clone();
            var hsr=layer.item.hsr();if(hsr==null)continue;
            int span=Math.min(hsr.cageVertices,layer.innerMap.length);if(span==0)continue;
            byte[] seen=new byte[count];
            for(int u=0;u<span;u++){int k=layer.innerMap[u];if(k<0)continue;if(!hsr.visible(u)&&layer.state[k]==2){if(seen[k]==0)seen[k]=1;}else seen[k]=2;}
            for(int v=0;v<count;v++)if(seen[v]==1)shown[v]=false;
        }
        return shown;
    }
    private static void markFirstVisible(List<Layer> layers,int count){
        for(var layer:layers)layer.first=new boolean[count];
        for(int v=0;v<count;v++)for(var layer:layers)if(layer.state[v]==2&&(layer.above==null||layer.above[v])){layer.first[v]=true;break;}
    }
    private static void cullFaces(List<Layer> kept,Body[] bodies,Base base,boolean[][] bodyFaces,int count){
        boolean[] shown=new boolean[count];Arrays.fill(shown,true);
        for(int i=kept.size()-1;i>=0;i--){
            var layer=kept.get(i);var hsr=layer.item.hsr();int span=hsr==null?0:Math.min(hsr.cageVertices,layer.innerMap.length);
            if(span>0){
                boolean[] open=new boolean[count],mapped=new boolean[count];
                for(int u=0;u<span;u++){int k=layer.innerMap[u];if(k<0)continue;if(hsr.visible(u)||layer.state[k]!=2)open[k]=true;mapped[k]=true;}
                for(int v=0;v<count;v++)if(mapped[v]&&!open[v])shown[v]=false;
            }
            if(i>0){var below=kept.get(i-1);if(below.item.hsr()!=null)below.faces=below.item.hsr().visibleFaces(shown,below.cageMap);}
            else for(int p=0;p<R15Rig.PARTS;p++)if(bodies[p]!=null&&bodies[p].hsr()!=null)bodyFaces[p]=bodies[p].hsr().visibleFaces(shown,base.cageMaps[p]);
        }
    }
    private static int next(int corner){return corner/3*3+(corner+1)%3;}
    private static int prev(int corner){return corner/3*3+(corner+2)%3;}
    private static void shrink(float[][] pos,int[][] tris,boolean[] shown,float push){
        List<int[]> picked=new ArrayList<>();for(var t:tris)if(!shown[t[0]]||!shown[t[1]]||!shown[t[2]])picked.add(t);
        if(picked.isEmpty())return;
        int corners=picked.size()*3;int[] list=new int[corners];for(int i=0;i<picked.size();i++)for(int j=0;j<3;j++)list[i*3+j]=picked.get(i)[j];
        int[] twin=twins(list);boolean[] done=new boolean[pos.length];
        for(int c=0;c<corners;c++){
            int v=list[c];if(done[v])continue;
            float[] sum=new float[3],normal=new float[3];float[] o=pos[v];int count=1;boolean closed=false;
            int e=next(c);add(sum,pos[list[e]]);
            while(twin[e]!=-1){
                cross(normal,pos[list[e]],pos[list[next(e)]],o);
                int w=next(twin[e]);if(w==c){closed=true;break;}
                e=next(w);add(sum,pos[list[e]]);count++;
            }
            if(!closed){
                e=prev(c);add(sum,pos[list[e]]);
                while(true){
                    count++;if(twin[e]==-1)break;
                    cross(normal,pos[list[prev(e)]],pos[list[e]],o);
                    int w=prev(twin[e]);if(w==c)break;
                    e=prev(w);add(sum,pos[list[e]]);
                }
            }
            done[v]=true;
            float f=1f/count;
            for(int j=0;j<3;j++){o[j]=sum[j]*SHRINK_LAPLACIAN*f+(1-SHRINK_LAPLACIAN)*o[j];normal[j]*=f;}
            float len=(float)Math.sqrt(normal[0]*normal[0]+normal[1]*normal[1]+normal[2]*normal[2]);
            if(len>1e-8f){float scale=1/(float)Math.sqrt(len);for(int j=0;j<3;j++)o[j]+=scale*normal[j]*push;}
        }
    }
    private static void add(float[] sum,float[] p){sum[0]+=p[0];sum[1]+=p[1];sum[2]+=p[2];}
    private static void cross(float[] out,float[] a,float[] b,float[] o){
        float ax=a[0]-o[0],ay=a[1]-o[1],az=a[2]-o[2],bx=b[0]-o[0],by=b[1]-o[1],bz=b[2]-o[2];
        out[0]+=ay*bz-az*by;out[1]+=az*bx-ax*bz;out[2]+=ax*by-ay*bx;
    }
    private static int[] twins(int[] list){
        Map<Long,int[]> edges=new HashMap<>();int[] twin=new int[list.length];Arrays.fill(twin,-1);
        for(int c=0;c<list.length;c++){
            int a=list[next(c)],b=list[prev(c)];long key=(long)Math.min(a,b)<<32|Math.max(a,b);var seen=edges.get(key);
            if(seen==null)edges.put(key,new int[]{c,-1,1});else{seen[2]++;if(seen[1]<0)seen[1]=c;}
        }
        for(var e:edges.values())if(e[2]==2){twin[e[0]]=e[1];twin[e[1]]=e[0];}
        return twin;
    }
    private static Layer layer(Item item,Base base,Body[] bodies,Matrix4f[] rest){
        int part=item.attachment().isEmpty()?R15Rig.UPPER_TORSO:R15Builder.partOf(item.attachment());var target=bodies[part];
        if(target==null)throw new IllegalStateException("no body cage on "+R15Rig.NAMES[part]);
        var place=new Matrix4f(rest[part]).mul(cf(target.origin())).mul(cf(target.importOrigin())).mul(cf(item.importOrigin()).invert()).mul(cf(item.cageOrigin()).invert());
        var toInner=new Matrix4f(place).mul(cf(item.referenceOrigin()));var toOuter=new Matrix4f(place).mul(cf(item.cageOrigin()));
        int n=base.pos.size();float[][] inner=new float[n][3],outer=new float[n][3];byte[] state=new byte[n],sample=new byte[n];boolean[] matched=new boolean[n];var p=new Vector3f();
        for(var v:item.reference().vertices()){int k=base.find(v[6],v[7]);if(k<0||state[k]!=0)continue;toInner.transformPosition(v[0],v[1],v[2],p);inner[k]=new float[]{p.x,p.y,p.z};state[k]=1;matched[k]=true;}
        for(var v:item.cage().vertices()){
            int k=base.find(v[6],v[7]);if(k<0||state[k]!=1)continue;
            toOuter.transformPosition(v[0],v[1],v[2],p);float[] q={p.x,p.y,p.z};float d=d2(inner[k],q);
            if(d!=0&&(d+1)*FREE<d){outer[k]=q;state[k]=2;}
        }
        int[][] near=base.neighbours();
        for(int v=0;v<n;v++){
            if(state[v]==1)state[v]=0;
            else if(state[v]==2)for(int o:near[v])if(state[o]!=2){sample[v]=1;if(matched[o])state[o]=3;}
        }
        for(int v=0;v<n;v++)if(state[v]==2&&sample[v]!=1&&base.coverage.get(v))sample[v]=2;
        return new Layer(item,place,inner,outer,state,sample,matched,baseMap(item.reference(),base),baseMap(item.cage(),base));
    }
    private static int[] baseMap(RbxMesh mesh,Base base){var vs=mesh.vertices();int[] map=new int[vs.length];for(int i=0;i<vs.length;i++)map[i]=base.find(vs[i][6],vs[i][7]);return map;}

    private static List<Layer> expand(List<Layer> layers,float[][] body,int[][] tris,List<String> skipped){
        List<Layer> kept=new ArrayList<>();
        for(var layer:layers){
            Layer prev=kept.isEmpty()?null:kept.get(kept.size()-1);boolean[] free=layer.free();
            if(prev!=null&&tooFar(free,body,prev.fitted)){skipped.add("layered clothing "+layer.item.name()+" dropped: over MaxCageDistance");continue;}
            float[][] target=prev==null?body:prev.fitted,fitted=fit(layer,target,tris,free);
            if(extent(fitted,free)>CAGE_DEFORM_LIMIT){skipped.add("layered clothing "+layer.item.name()+" dropped: over LCCageDeformLimit");continue;}
            layer.fitted=fitted;
            kept.add(layer);
        }
        return kept;
    }
    private static float[][] fit(Layer layer,float[][] target,int[][] tris,boolean[] free){
        float[][] out=linear(layer.inner,target,tris,free,layer.outer);
        for(int v=0;v<out.length;v++)if(!free[v])out[v]=target[v].clone();
        return out;
    }
    private static boolean tooFar(boolean[] free,float[][] body,float[][] fitted){
        float limit=MAX_CAGE_DISTANCE*MAX_CAGE_DISTANCE;
        for(int v=0;v<free.length;v++)if(free[v]&&d2(body[v],fitted[v])>limit)return true;
        return false;
    }
    private static float extent(float[][] fitted,boolean[] free){
        float[] lo={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE},hi={-Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE};boolean any=false;
        for(int v=0;v<fitted.length;v++){
            if(!free[v])continue;any=true;
            for(int j=0;j<3;j++){lo[j]=Math.min(lo[j],fitted[v][j]);hi[j]=Math.max(hi[j],fitted[v][j]);}
        }
        return any?Math.max(hi[0]-lo[0],Math.max(hi[1]-lo[1],hi[2]-lo[2])):0;
    }
    private static float[][] copy(float[][] in){float[][] out=new float[in.length][];for(int i=0;i<in.length;i++)out[i]=in[i].clone();return out;}
    private static boolean same(float[][] a,float[][] b,boolean[] mask){
        for(int v=0;v<a.length;v++)if((mask==null||mask[v])&&(a[v][0]!=b[v][0]||a[v][1]!=b[v][1]||a[v][2]!=b[v][2]))return false;
        return true;
    }

    private static void rigidity(List<Layer> kept,float[][] body,int[][] tris){
        float[][] target=copy(body);
        for(int i=0;i<kept.size();i++){
            var layer=kept.get(i);boolean[] free=layer.free();float[][] below=i==0?body:kept.get(i-1).onBase;
            if(i>0)for(int v=0;v<free.length;v++)if(free[v])for(int j=0;j<3;j++)target[v][j]=RIGIDITY*body[v][j]+(1-RIGIDITY)*below[v][j];
            float[][] out=linear(layer.inner,target,tris,free,layer.outer);
            for(int v=0;v<free.length;v++)if(!free[v])out[v]=below[v].clone();
            layer.onBase=out;
        }
    }
    private static void puff(List<Layer> kept){
        for(var layer:kept){layer.puffed=copy(layer.fitted);for(int v=0;v<layer.first.length;v++)if(layer.first[v])layer.puffed[v]=layer.onBase[v].clone();}
    }

    private static void compressLayers(List<Layer> kept,int[][] tris){
        if(kept.size()<2)return;
        boolean[] mask=new boolean[kept.get(0).state.length];
        for(int i=kept.size()-1;i>=1;i--){
            var upper=kept.get(i);var lower=kept.get(i-1);
            for(int v=0;v<mask.length;v++)if(upper.state[v]==2)mask[v]=true;
            if(!same(upper.fitted,upper.puffed,mask))lower.puffed=linear(upper.fitted,upper.puffed,tris,mask,lower.puffed);
        }
    }

    private static float[][] compressBody(List<Layer> kept,Base base,float[][] body){
        if(kept.isEmpty())return body;
        int n=body.length;var first=kept.get(0);float[][] g0=first.fitted.clone(),g1=first.puffed.clone();byte[] state=first.state.clone();
        for(int i=1;i<kept.size();i++){
            var layer=kept.get(i);boolean allFree=true;
            for(int v=0;v<n;v++)if(state[v]!=2){g0[v]=layer.fitted[v];g1[v]=layer.puffed[v];state[v]=layer.state[v];allFree=false;}
            if(allFree)break;
        }
        if(same(g0,g1,null))return body;
        float[][] sum=new float[n][3];int[] count=new int[n];int[] slot=new int[n];
        for(var list:base.members){
            int m=list.length;Arrays.fill(slot,-1);float[][] a=new float[m][],b=new float[m][],p=new float[m][];boolean[] all=new boolean[m];
            for(int q=0;q<m;q++){int v=list[q];slot[v]=q;a[q]=g0[v];b[q]=g1[v];p[q]=body[v];all[q]=true;}
            List<int[]> sub=new ArrayList<>();
            for(var t:base.tris){int x=slot[t[0]],y=slot[t[1]],z=slot[t[2]];if(x>=0&&y>=0&&z>=0)sub.add(new int[]{x,y,z});}
            float[][] out=linear(a,b,sub.toArray(new int[0][]),all,p);
            for(int q=0;q<m;q++){int v=list[q];for(int j=0;j<3;j++)sum[v][j]+=out[q][j];count[v]++;}
        }
        float[][] result=new float[n][];
        for(int v=0;v<n;v++)result[v]=count[v]>=1?new float[]{sum[v][0]/count[v],sum[v][1]/count[v],sum[v][2]/count[v]}:body[v];
        return result;
    }

    private static Result finish(Layer layer,List<Layer> kept,int index,float[][] compressed,Base base) {
        float[][] target=index==0?compressed:kept.get(index-1).puffed;int n=target.length;
        List<float[]> from=new ArrayList<>(),to=new ArrayList<>();
        for(int v=0;v<n;v++)if(layer.sample[v]!=0&&layer.state[v]!=0){from.add(layer.outer[v]);to.add(layer.puffed[v]);}
        for(int v=0;v<n;v++)if(layer.state[v]!=0){from.add(layer.inner[v]);to.add(target[v]);}
        var rbf=Rbf.build(from,to);
        var mesh=layer.item.mesh();var skin=mesh.skin();var vertices=mesh.vertices();int count=vertices.length;
        int[] bonePart=null;if(skin!=null){bonePart=new int[skin.names().length];for(int i=0;i<bonePart.length;i++)bonePart[i]=BONES.getOrDefault(skin.names()[i],R15Rig.LOWER_TORSO);}
        float[][] out=new float[count][9];int[][] parts=new int[count][4];float[][] weights=new float[count][4];
        var at=new Vector3f();var normal=new Vector3f();var normals=new Matrix3f();layer.place.normal(normals);float[] s=layer.item.meshScale();
        for(int i=0;i<count;i++){
            var v=vertices[i];layer.place.transformPosition(v[0]*s[0],v[1]*s[1],v[2]*s[2],at);float[] placed={at.x,at.y,at.z},moved=rbf.eval(placed);
            float nx=0,ny=0,nz=0;
            if(v[3]*v[3]+v[4]*v[4]+v[5]*v[5]>1e-12f){normal.set(v[3],v[4],v[5]);normals.transform(normal).normalize();nx=normal.x;ny=normal.y;nz=normal.z;}
            out[i]=new float[]{moved[0],moved[1],moved[2],nx,ny,nz,v[6],v[7],0};
            if(skin!=null)for(int k=0;k<4;k++){parts[i][k]=bonePart[skin.bones()[i][k]];weights[i][k]=skin.weights()[i][k];}
            float sum=0;for(float w:weights[i])sum+=w;
            if(sum<1e-4f){autoSkin(placed,layer,base,parts[i],weights[i]);sum=1;}
            for(int k=0;k<4;k++)weights[i][k]/=sum;
        }
        pinSheet(parts,weights,mesh.faces());
        return new Result(new RbxMesh(out,keep(mesh.faces(),layer.faces)),new BuiltAvatar.Weights(parts,weights));
    }

    private static int dominant(int[] parts,float[] weights){int d=0;for(int k=1;k<4;k++)if(weights[k]>weights[d])d=k;return parts[d];}
    private static boolean leftLeg(int p){return p==R15Rig.LEFT_UPPER_LEG||p==R15Rig.LEFT_LOWER_LEG||p==R15Rig.LEFT_FOOT;}
    private static boolean rightLeg(int p){return p==R15Rig.RIGHT_UPPER_LEG||p==R15Rig.RIGHT_LOWER_LEG||p==R15Rig.RIGHT_FOOT;}
    private static void pinSheet(int[][] parts,float[][] weights,int[][] faces){
        int bridge=0;
        for(var f:faces){boolean L=false,R=false;for(int v:f){int d=dominant(parts[v],weights[v]);if(leftLeg(d))L=true;else if(rightLeg(d))R=true;}if(L&&R)bridge++;}
        if(bridge*50<=faces.length)return;
        for(int i=0;i<parts.length;i++){int d=dominant(parts[i],weights[i]);if(!leftLeg(d)&&!rightLeg(d))continue;parts[i][0]=R15Rig.LOWER_TORSO;weights[i][0]=1;for(int k=1;k<4;k++)weights[i][k]=0;}
    }
    private static float d2(float[] a,float[] b){float x=a[0]-b[0],y=a[1]-b[1],z=a[2]-b[2];return x*x+y*y+z*z;}

    private static void autoSkin(float[] p,Layer layer,Base base,int[] outParts,float[] outWeights){
        float[] best=new float[R15Rig.PARTS];Arrays.fill(best,Float.MAX_VALUE);
        for(int v=0;v<layer.inner.length;v++){if(!layer.matched[v])continue;int part=base.owner.get(v);float d=d2(layer.inner[v],p);if(d<best[part])best[part]=d;}
        int a=-1,b=-1;for(int k=0;k<R15Rig.PARTS;k++){if(best[k]==Float.MAX_VALUE)continue;if(a<0||best[k]<best[a]){b=a;a=k;}else if(b<0||best[k]<best[b])b=k;}
        if(a<0){outParts[0]=R15Rig.UPPER_TORSO;outWeights[0]=1;return;}
        outParts[0]=a;outWeights[0]=1;
        if(b>=0&&best[b]<best[a]+.25f){float wa=1/(best[a]+.02f),wb=1/(best[b]+.02f),t=wa+wb;outParts[1]=b;outWeights[0]=wa/t;outWeights[1]=wb/t;}
    }

    static float[][] linear(float[][] A,float[][] B,int[][] tris,boolean[] sel,float[][] P) {
        int n=A.length;List<float[]>[] bindings=new List[n];for(int i=0;i<n;i++)bindings[i]=new ArrayList<>();
        int[] chosen=new int[n];int m=0;for(int i=0;i<n;i++)if(sel[i])chosen[m++]=i;
        for(int a=0;a<m;a++){
            int u=chosen[a];bindings[u].add(new float[]{u,1});
            float r=(float)Math.sqrt(d2(P[u],A[u]));
            if(r>0)for(int b=0;b<m;b++){int w=chosen[b];if(w==u)continue;float d=(float)Math.sqrt(d2(P[u],P[w]));if(d<r)bindings[w].add(new float[]{u,1-d/r});}
        }
        float[][] out=new float[n][3];double[] wsum=new double[n];
        for(var t:tris){
            int a=t[0],b=t[1],c=t[2];if(!sel[a]||!sel[b]||!sel[c])continue;
            double[] fa=frame(A,a,b,c),fb=frame(B,a,b,c);if(fa[9]<1e-4||fb[9]<1e-4)continue;
            double[] rot=new double[9];
            for(int r=0;r<3;r++)for(int s=0;s<3;s++){double sum=0;for(int k=0;k<3;k++)sum+=fb[r*3+k]*fa[s*3+k];rot[r*3+s]=sum;}
            double tw=fb[9];
            for(int v:t)for(var e:bindings[v]){
                int p=(int)e[0];double dx=P[p][0]-A[v][0],dy=P[p][1]-A[v][1],dz=P[p][2]-A[v][2],w=tw*e[1];
                out[p][0]+=(rot[0]*dx+rot[1]*dy+rot[2]*dz+B[v][0])*w;out[p][1]+=(rot[3]*dx+rot[4]*dy+rot[5]*dz+B[v][1])*w;out[p][2]+=(rot[6]*dx+rot[7]*dy+rot[8]*dz+B[v][2])*w;wsum[p]+=w;
            }
        }
        boolean[] done=new boolean[n];
        for(int i=0;i<n;i++){if(wsum[i]>0){for(int j=0;j<3;j++)out[i][j]/=wsum[i];done[i]=true;}else out[i]=P[i].clone();}
        for(int a=0;a<m;a++){
            int p=chosen[a];if(done[p])continue;
            int[] nn={-1,-1,-1};float[] dd={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE};
            for(int b=0;b<m;b++){int q=chosen[b];if(q==p||!done[q])continue;float d=d2(P[p],P[q]);if(d<dd[2]){int j=2;while(j>0&&dd[j-1]>d){dd[j]=dd[j-1];nn[j]=nn[j-1];j--;}dd[j]=d;nn[j]=q;}}
            float[] acc=new float[3];float ws=0;
            for(int j=0;j<3;j++)if(nn[j]>=0){float w=(float)Math.exp(-.5*dd[j]);for(int k=0;k<3;k++)acc[k]+=w*(out[nn[j]][k]-B[nn[j]][k]);ws+=w;}
            for(int k=0;k<3;k++)out[p][k]=B[p][k]+(ws>0?acc[k]/ws:0);
        }
        return out;
    }
    private static double[] frame(float[][] X,int a,int b,int c){
        double e1x=X[b][0]-X[a][0],e1y=X[b][1]-X[a][1],e1z=X[b][2]-X[a][2],e2x=X[c][0]-X[a][0],e2y=X[c][1]-X[a][1],e2z=X[c][2]-X[a][2];
        double nx=e1y*e2z-e1z*e2y,ny=e1z*e2x-e1x*e2z,nz=e1x*e2y-e1y*e2x,area=Math.sqrt(nx*nx+ny*ny+nz*nz);double[] f=new double[10];f[9]=area;if(area<1e-12)return f;
        nx/=area;ny/=area;nz/=area;double tx=e1x+e2x,ty=e1y+e2y,tz=e1z+e2z,tl=Math.sqrt(tx*tx+ty*ty+tz*tz);if(tl<1e-12){f[9]=0;return f;}tx/=tl;ty/=tl;tz/=tl;
        double bx=ny*tz-nz*ty,by=nz*tx-nx*tz,bz=nx*ty-ny*tx;
        f[0]=tx;f[3]=ty;f[6]=tz;f[1]=bx;f[4]=by;f[7]=bz;f[2]=nx;f[5]=ny;f[8]=nz;return f;
    }

    static final class Rbf {
        float[][] centers;double[][] weights;double radius;
        static Rbf build(List<float[]> from,List<float[]> to){
            List<float[]> c=new ArrayList<>(),d=new ArrayList<>();double maxD2=0;
            for(int i=0;i<from.size();i++){
                var p=from.get(i);boolean dup=false;for(var q:c)if(d2(p,q)<1e-8f){dup=true;break;}if(dup)continue;
                c.add(p);var t=to.get(i);float[] disp={t[0]-p[0],t[1]-p[1],t[2]-p[2]};d.add(disp);maxD2=Math.max(maxD2,disp[0]*disp[0]+disp[1]*disp[1]+disp[2]*disp[2]);
            }
            var r=new Rbf();if(c.isEmpty()||maxD2<1e-4)return r;
            int n=c.size();float[] lo={1e9f,1e9f,1e9f},hi={-1e9f,-1e9f,-1e9f};for(var p:c)for(int j=0;j<3;j++){lo[j]=Math.min(lo[j],p[j]);hi[j]=Math.max(hi[j],p[j]);}
            double diag=Math.sqrt(Math.pow(hi[0]-lo[0],2)+Math.pow(hi[1]-lo[1],2)+Math.pow(hi[2]-lo[2],2));if(diag<1e-6)return r;
            double R=5*diag;double[][] a=new double[n][n];
            for(int i=0;i<n;i++){a[i][i]=1;for(int j=0;j<i;j++)a[i][j]=1-Math.sqrt(d2(c.get(i),c.get(j)))/R;}
            for(int j=0;j<n;j++){
                double[] rj=a[j];double s=rj[j];for(int k=0;k<j;k++)s-=rj[k]*rj[k];if(s<=1e-12)return r;double dj=Math.sqrt(s);rj[j]=dj;
                for(int i=j+1;i<n;i++){double[] ri=a[i];double t=ri[j];for(int k=0;k<j;k++)t-=ri[k]*rj[k];ri[j]=t/dj;}
            }
            double[][] w=new double[n][3];for(int i=0;i<n;i++)for(int j=0;j<3;j++)w[i][j]=d.get(i)[j];
            for(int i=0;i<n;i++){double[] ri=a[i];for(int j=0;j<3;j++){double t=w[i][j];for(int k=0;k<i;k++)t-=ri[k]*w[k][j];w[i][j]=t/ri[i];}}
            for(int i=n-1;i>=0;i--)for(int j=0;j<3;j++){double t=w[i][j];for(int k=i+1;k<n;k++)t-=a[k][i]*w[k][j];w[i][j]=t/a[i][i];}
            r.centers=c.toArray(new float[0][]);r.weights=w;r.radius=R;return r;
        }
        float[] eval(float[] p){
            if(centers==null)return p.clone();
            double ax=0,ay=0,az=0,inv=1/radius;
            for(int i=0;i<centers.length;i++){var c=centers[i];double dx=p[0]-c[0],dy=p[1]-c[1],dz=p[2]-c[2],k=1-Math.sqrt(dx*dx+dy*dy+dz*dz)*inv;ax+=weights[i][0]*k;ay+=weights[i][1]*k;az+=weights[i][2]*k;}
            return new float[]{(float)(p[0]+ax),(float)(p[1]+ay),(float)(p[2]+az)};
        }
    }
}
