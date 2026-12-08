package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.roblox.RbxModel;
import com.roblocraft.roblox.SmoothGrid;
import java.util.*;

public final class Terrain extends BasePart {
    record Cell(int x,int y,int z) {}
    record Store(ArrayList<byte[]> blobs,long[] cells) {}
    record Plan(ArrayList<byte[]> blobs,ArrayList<SmoothGrid.Reader> readers,long voxels,long[] clearCells,ArrayList<SmoothGrid.Reader> clear,long clearVoxels,long[] columns,String error) {}
    interface CellSink{void cell(int x,int y,int z);}
    static final int STORE_MAGIC=0xFEED7E44;
    static final long IMPORT_SLICE_NANOS=30_000_000L;
    static final int PREFETCH_COLUMNS=8192;
    final HashSet<Cell> edited=new HashSet<>();
    final ArrayList<byte[]> importedBlobs=new ArrayList<>();
    long importedCells;
    final LinkedHashMap<Cell,String> clearPending=new LinkedHashMap<>();
    boolean decoration=true;
    double grassLength=0.7;
    double waterReflectance=1,waterTransparency=0.3,waterWaveSize=0.15,waterWaveSpeed=10;
    public double waterReflectance(){return waterReflectance;}
    public double waterTransparency(){return waterTransparency;}
    public double waterWaveSize(){return waterWaveSize;}
    public double grassLength(){return grassLength;}
    public boolean decoration(){return decoration;}
    public double waterWaveSpeed(){return waterWaveSpeed;}
    public RbxColor3 waterColor(){return waterColor;}
    RbxColor3 waterColor=new RbxColor3(0.0470588244f,0.3294117746f,0.3607843220f);
    final LinkedHashMap<String,Integer> materialColors=new LinkedHashMap<>();
    final ArrayDeque<SmoothGrid.Reader> importReaders=new ArrayDeque<>(),clearReaders=new ArrayDeque<>();
    final SmoothGrid.Voxel voxel=new SmoothGrid.Voxel();
    long[] clearCells;
    int clearAt;
    long importTotal,importDone;
    boolean oldCleared,decoding;
    public final com.roblocraft.terrain.TerrainGrid grid;

    Terrain(RbxEnv e,ClassDesc c){super(e,c);anchored=true;locked=true;boolean clientSide=e.client||e.host.clientSide();grid=clientSide?com.roblocraft.terrain.TerrainGrid.CLIENT:new com.roblocraft.terrain.TerrainGrid();if(!clientSide)com.roblocraft.terrain.TerrainCollision.server(grid);for(int i=0;i<SmoothGrid.COLOR_ORDER.length;i++)materialColors.put(SmoothGrid.COLOR_ORDER[i],SmoothGrid.DEFAULT_RGB[i]);}
    @Override protected void onWorldChanged(boolean inWorld) {}

    int materialColor(String material){
        Integer rgb=materialColors.get(material);
        if(rgb==null)rgb=SmoothGrid.DEFAULT_RGB[Math.max(0,Arrays.asList(SmoothGrid.COLOR_ORDER).indexOf(material))];
        return rgb;
    }

    public int colorOf(String material){return materialColor(material);}

    static final String COLORS="MaterialColorData";
    static final ClassDesc.Property COLORS_PROPERTY=new ClassDesc.Property(COLORS,"string",(e,s)->((Terrain)s).colorsWire(),(e,s,v)->{if(v instanceof String w)((Terrain)s).colorsFromWire(w);},null,false,true);

    void setMaterialColors(int[] rgb){
        for(int i=0;i<rgb.length&&i<SmoothGrid.COLOR_ORDER.length;i++)materialColors.put(SmoothGrid.COLOR_ORDER[i],rgb[i]);
        colorsChanged();
    }

    private void colorsChanged(){if(env.replica!=null&&!env.applying)env.replica.changed(this,COLORS);}

    String colorsWire(){
        StringBuilder wire=new StringBuilder();
        for(String name:SmoothGrid.COLOR_ORDER){if(wire.length()>0)wire.append(',');wire.append(materialColor(name));}
        return wire.toString();
    }

    void colorsFromWire(String wire){
        String[] colors=wire.split(",");
        for(int i=0;i<colors.length&&i<SmoothGrid.COLOR_ORDER.length;i++)materialColors.put(SmoothGrid.COLOR_ORDER[i],Integer.parseInt(colors[i]));
    }

    void step(){
        pumpImport();
        if(!env.client&&grid.hasDirty()&&!importing()&&!decoding)env.host.terrainChunks(grid.encode(grid.drainDirty()));
        if(clearPending.isEmpty())return;
        double now=env.scheduler.gameTime();if(now-env.terrainWindow>=1){env.terrainWindow=now;env.terrainChanges=0;}
        int room=(int)Math.min(32768,65536-env.terrainChanges);if(room<=0)return;
        LinkedHashMap<Cell,String> chunk=new LinkedHashMap<>();var it=clearPending.entrySet().iterator();
        while(it.hasNext()&&chunk.size()<room){var en=it.next();chunk.put(en.getKey(),en.getValue());it.remove();}
        apply(null,chunk);
    }
    @Override protected int memorySize(){int blobs=0;if(importedBlobs!=null)for(byte[] b:importedBlobs)blobs+=b.length;return 1024+(edited==null?0:edited.size()*48)+blobs;}
    void apply(Args a,LinkedHashMap<Cell,String> cells){
        double now=env.scheduler.gameTime();if(now-env.terrainWindow>=1){env.terrainWindow=now;env.terrainChanges=0;}
        int added=0;for(var en:cells.entrySet())if(!en.getValue().equals("Air")&&!edited.contains(en.getKey()))added++;
        if(cells.size()>32768||env.terrainChanges+cells.size()>65536||edited.size()+added>262144)throw a.fail("Terrain operation too large");
        env.terrainChanges+=cells.size();for(var en:cells.entrySet()){Cell c=en.getKey();if(env.host.terrainEdit(c.x,c.y,c.z,en.getValue())){if(en.getValue().equals("Air")){if(edited.remove(c))env.L.global.charge(-48);}else if(edited.add(c))env.L.global.charge(48);if(ud!=null)ud.len=memorySize();}}
    }
    static String material(Args a,int n){return RbxEnumItem.coerce(a.L,"Material",a.required(n),"material").name;}
    void fill(Args a,QueryGeometry.Shape shape,String mat){
        if(TerrainVoxels.active(this)){TerrainVoxels.shape(this,a,"Ball".equals(shape.kind())?com.roblocraft.terrain.TerrainFill.Kind.BALL:"Wedge".equals(shape.kind())?com.roblocraft.terrain.TerrainFill.Kind.WEDGE:com.roblocraft.terrain.TerrainFill.Kind.BLOCK,shape.c(),shape.x(),shape.y(),shape.z(),mat);return;}
        double[] b=shape.bounds();double scale=.36;for(double v:b)if(!Double.isFinite(v)||Math.abs(v*scale)>2.9e7)throw a.fail("Terrain operation too large");if((Math.ceil(b[3]*scale)-Math.floor(b[0]*scale))*(Math.ceil(b[4]*scale)-Math.floor(b[1]*scale))*(Math.ceil(b[5]*scale)-Math.floor(b[2]*scale))>262144)throw a.fail("Terrain operation too large");int x0=(int)Math.floor(b[0]*scale),y0=(int)Math.floor(b[1]*scale),z0=(int)Math.floor(b[2]*scale),x1=(int)Math.ceil(b[3]*scale),y1=(int)Math.ceil(b[4]*scale),z1=(int)Math.ceil(b[5]*scale);
        if((long)(x1-x0)*(y1-y0)*(z1-z0)>262144)throw a.fail("Terrain operation too large");
        LinkedHashMap<Cell,String> cells=new LinkedHashMap<>();
        for(int x=x0;x<x1;x++)for(int y=y0;y<y1;y++)for(int z=z0;z<z1;z++){
            var p=new LuaVector((float)((x+.5)/scale),(float)((y+.5)/scale),(float)((z+.5)/scale));
            if(QueryGeometry.distance(QueryGeometry.point(p),shape).distance()<1e-5){cells.put(new Cell(x,y,z),mat);if(cells.size()>32768)throw a.fail("Terrain operation too large");}
        }
        apply(a,cells);
    }
    static RbxRegion3 region(Args a){RbxRegion3 r=RbxRegion3.check(a.L,a.first);if(a.number(2)!=4)throw a.fail("Resolution must be 4");for(float n:new float[]{r.min().x,r.min().y,r.min().z,r.max().x,r.max().y,r.max().z})if(!Float.isFinite(n)||!Double.isFinite(n*.36)||Math.abs(n*.36)>2.9e7)throw a.fail("Terrain operation too large");else if(n%4!=0)throw a.fail("Region must be aligned to the grid (use Region3:ExpandToGrid)");LuaVector s=r.size();if(s.x<=0||s.y<=0||s.z<=0||(double)s.x*s.y*s.z/64>32768)throw a.fail("Terrain operation too large");return r;}
    static LuaTable table(Object o,Args a){if(o instanceof LuaTable t)return t;throw a.fail("Unable to cast value to Array");}

    static final List<String> CHANNELS=List.of("SolidMaterial","SolidOccupancy","LiquidOccupancy");

    static int[] channelGrid(Args a){
        RbxRegion3 r=RbxRegion3.check(a.L,a.first);
        if(a.number(2)!=4)throw a.fail("Resolution has to be 4");
        LuaVector lo=r.min(),hi=r.max();
        int[] g={(int)Math.floor(lo.x/4),(int)Math.floor(lo.y/4),(int)Math.floor(lo.z/4),(int)Math.ceil(hi.x/4),(int)Math.ceil(hi.y/4),(int)Math.ceil(hi.z/4)};
        for(int v:g)if(Math.abs(v*1.44)>2.9e7)throw a.fail("Terrain operation too large");
        if(g[3]<=g[0]||g[4]<=g[1]||g[5]<=g[2]||(long)(g[3]-g[0])*(g[4]-g[1])*(g[5]-g[2])>32768)throw a.fail("Terrain operation too large");
        return g;
    }

    static String voxelMaterial(RbxEnv env,int vx,int vy,int vz){
        return env.host.terrainMaterial((int)Math.floor((vx*4+2)*.36),(int)Math.floor((vy*4+2)*.36),(int)Math.floor((vz*4+2)*.36));
    }

    static int readChannels(RbxEnv env,Args a,Terrain terrain){
        if(!TerrainVoxels.active(terrain))return readChannels(env,a);
        if(!(a.get(3) instanceof LuaTable ids)||ids.getn()==0)throw a.fail("Argument 3 must be array of channel ids");
        ArrayList<String> want=new ArrayList<>();
        for(int i=1;i<=ids.getn();i++){Object id=ids.getnum(i);if(!(id instanceof String n)||!CHANNELS.contains(n))throw a.fail("Unknown channel id '%s'",id instanceof String n?n:String.valueOf(id));if(!want.contains(n))want.add(n);}
        return TerrainVoxels.readChannels(terrain,a,want);
    }

    static int readChannels(RbxEnv env,Args a){
        int[] g=channelGrid(a);
        if(!(a.get(3) instanceof LuaTable ids)||ids.getn()==0)throw a.fail("Argument 3 must be array of channel ids");
        ArrayList<String> want=new ArrayList<>();
        for(int i=1;i<=ids.getn();i++){Object id=ids.getnum(i);if(!(id instanceof String n)||!CHANNELS.contains(n))throw a.fail("Unknown channel id '%s'",id instanceof String n?n:String.valueOf(id));if(!want.contains(n))want.add(n);}
        int nx=g[3]-g[0],ny=g[4]-g[1],nz=g[5]-g[2];
        LuaTable out=new LuaTable();
        LuaTable[] tabs=new LuaTable[want.size()];
        for(int c=0;c<tabs.length;c++){tabs[c]=new LuaTable();out.setstr(a.L,want.get(c),tabs[c]);}
        for(int i=1;i<=nx;i++){
            LuaTable[] ys=new LuaTable[tabs.length];
            for(int c=0;c<tabs.length;c++){ys[c]=new LuaTable();tabs[c].setnum(a.L,i,ys[c]);}
            for(int j=1;j<=ny;j++){
                LuaTable[] zs=new LuaTable[tabs.length];
                for(int c=0;c<tabs.length;c++){zs[c]=new LuaTable();ys[c].setnum(a.L,j,zs[c]);}
                for(int k=1;k<=nz;k++){
                    String m=voxelMaterial(env,g[0]+i-1,g[1]+j-1,g[2]+k-1);
                    boolean water=m.equals("Water"),air=m.equals("Air");
                    for(int c=0;c<tabs.length;c++)zs[c].setnum(a.L,k,switch(want.get(c)){
                        case "SolidMaterial"->RbxEnumItem.get("Material",water?"Air":m).toLua();
                        case "SolidOccupancy"->air||water?0.0:1.0;
                        default->water?1.0:0.0;
                    });
                }
            }
        }
        out.setstr(a.L,"Size",new LuaVector(nx,ny,nz));
        a.push(out);
        return 1;
    }

    static Object channelValue(LuaTable channel,int i,int j,int k,Args a){
        return channel==null?null:table(table(channel.getnum(i),a).getnum(j),a).getnum(k);
    }

    static void writeChannels(Terrain t,Args a){
        int[] g=channelGrid(a);
        LuaTable channels=table(a.required(3),a);
        Object[] kv=new Object[2];
        for(int it=0;(it=channels.rawiter(it,kv))>=0;)if(!(kv[0] instanceof String n)||!CHANNELS.contains(n)&&!n.equals("Size"))throw a.fail("Unknown channel id '%s'",String.valueOf(kv[0]));
        LuaTable mats=channels.getstr("SolidMaterial") instanceof LuaTable m?m:null,solid=channels.getstr("SolidOccupancy") instanceof LuaTable o?o:null,liquid=channels.getstr("LiquidOccupancy") instanceof LuaTable l?l:null;
        if(TerrainVoxels.active(t)){TerrainVoxels.writeChannels(t,a,mats,solid,liquid);return;}
        LinkedHashMap<Cell,String> cells=new LinkedHashMap<>();
        int nx=g[3]-g[0],ny=g[4]-g[1],nz=g[5]-g[2];
        for(int i=1;i<=nx;i++)for(int j=1;j<=ny;j++)for(int k=1;k<=nz;k++){
            String cur=voxelMaterial(t.env,g[0]+i-1,g[1]+j-1,g[2]+k-1);
            boolean curWater=cur.equals("Water");
            Object m=channelValue(mats,i,j,k,a),so=channelValue(solid,i,j,k,a),lo=channelValue(liquid,i,j,k,a);
            String mat=m!=null?RbxEnumItem.coerce(a.L,"Material",m,"material").name:curWater?"Air":cur;
            double solidOcc=so==null?(cur.equals("Air")||curWater?0:1):occupancy(so,a),liquidOcc=lo==null?(curWater?1:0):occupancy(lo,a);
            String result=solidOcc>0&&!mat.equals("Air")?mat:liquidOcc>0?"Water":"Air";
            double bx=(g[0]+i-1)*4*.36,by=(g[1]+j-1)*4*.36,bz=(g[2]+k-1)*4*.36;
            for(int px=(int)Math.ceil(bx-.5);px+.5<bx+1.44;px++)for(int py=(int)Math.ceil(by-.5);py+.5<by+1.44;py++)for(int pz=(int)Math.ceil(bz-.5);pz+.5<bz+1.44;pz++){cells.put(new Cell(px,py,pz),result);if(cells.size()>32768)throw a.fail("Terrain operation too large");}
        }
        t.apply(a,cells);
    }

    static double occupancy(Object o,Args a){
        if(!(o instanceof Double v)||!Double.isFinite(v)||v<0||v>1)throw a.fail("Occupancy must be between 0 and 1");
        return v;
    }

    boolean importing(){return clearCells!=null&&clearAt<clearCells.length||!clearReaders.isEmpty()||!importReaders.isEmpty();}

    void begin(Plan p){
        if(p.clearCells()!=null){clearCells=p.clearCells();clearAt=0;importTotal+=clearCells.length;}
        clearReaders.addAll(p.clear());importTotal+=p.clearVoxels();
        importReaders.addAll(p.readers());importedBlobs.addAll(p.blobs());importTotal+=p.voxels();
        if(p.columns()!=null&&p.columns().length>0)env.host.terrainPrefetch(p.columns());
        env.terrainBusy=importing();
        if(!env.terrainBusy)importTotal=importDone=0;
    }

    int importPercent(){return importTotal<=0?-1:(int)Math.min(100,importDone*100/importTotal);}

    static long key(int x,int y,int z){return ((x&0x3FFFFFFL)<<38)|((z&0x3FFFFFFL)<<12)|(y&0xFFFL);}

    static void cells(SmoothGrid.Voxel v,CellSink sink){
        double bx=v.x*1.44,by=v.y*1.44,bz=v.z*1.44;
        for(int px=(int)Math.ceil(bx-.5);px+.5<bx+1.44;px++)for(int py=(int)Math.ceil(by-.5);py+.5<by+1.44;py++)for(int pz=(int)Math.ceil(bz-.5);pz+.5<bz+1.44;pz++)sink.cell(px,py,pz);
    }

    static String material(SmoothGrid.Voxel v){
        String mat=v.material>=0&&v.material<SmoothGrid.MATERIALS.length?SmoothGrid.MATERIALS[v.material]:"Air";
        return mat.equals("Air")&&v.water>0?"Water":mat;
    }

    void pumpImport(){
        if(decoding)return;
        boolean writing=importing();
        if(env.host.terrainLightBusy(writing))return;
        if(!writing){
            if(env.terrainBusy){clearCells=null;env.terrainBusy=false;env.terrainImportFinished();importTotal=importDone=0;}
            return;
        }
        long start=System.nanoTime();
        try{
            while(importing()&&System.nanoTime()-start<IMPORT_SLICE_NANOS){
                if(clearCells!=null&&clearAt<clearCells.length){long k=clearCells[clearAt++];env.host.terrainImport((int)(k>>38),(int)(k<<52>>52),(int)(k<<26>>38),"Air");importDone++;}
                else if(!clearReaders.isEmpty()){if(clearReaders.peek().next(voxel)){cells(voxel,(x,y,z)->env.host.terrainImport(x,y,z,"Air"));importDone++;}else clearReaders.poll();}
                else if(importReaders.peek().next(voxel)){grid.set(voxel.x,voxel.y,voxel.z,voxel.material,voxel.occupancy,voxel.water);String mat=material(voxel);cells(voxel,(x,y,z)->{if(env.host.terrainImport(x,y,z,mat))importedCells++;});importDone++;}
                else importReaders.poll();
            }
        }catch(java.io.IOException e){
            env.output.warn("Terrain import failed: "+e.getMessage(),null);
            clearCells=null;clearReaders.clear();importReaders.clear();
        }
    }

    void forgetImported(){
        SmoothGrid.Voxel v=new SmoothGrid.Voxel();
        try{for(byte[] blob:importedBlobs){SmoothGrid.Reader r=new SmoothGrid.Reader(blob);while(r.next(v))cells(v,(x,y,z)->clearPending.put(new Cell(x,y,z),"Air"));}}
        catch(java.io.IOException ignored){}
        importedBlobs.clear();importedCells=0;importReaders.clear();grid.clear();
    }

    static void queue(RbxEnv env){
        if(!env.placeWorld){env.terrainNodes.clear();return;}
        Terrain t=env.game.workspace.terrain;
        if(t.decoding||env.terrainNodes.isEmpty()&&t.oldCleared)return;
        ArrayList<RbxModel.Node> nodes=new ArrayList<>(env.terrainNodes);
        env.terrainNodes.clear();
        boolean readOld=!t.oldCleared;
        t.decoding=true;
        env.terrainBusy=true;
        java.util.concurrent.CompletableFuture.supplyAsync(()->plan(nodes,readOld&&env.terrainStore!=null?readStore(env.terrainStore):null)).whenComplete((p,error)->env.post(()->{
            t.decoding=false;
            if(error!=null||p==null||p.error()!=null){
                env.output.warn("Terrain import failed: "+(error!=null?String.valueOf(error.getMessage()):p!=null?p.error():"decode error"),null);
                env.terrainBusy=false;
                return;
            }
            t.oldCleared=true;
            t.begin(p);
            if(!env.terrainBusy){env.terrainImportFinished();}
        }));
    }

    static Plan plan(ArrayList<RbxModel.Node> nodes,Store old){
        ArrayList<byte[]> blobs=new ArrayList<>();
        ArrayList<SmoothGrid.Reader> readers=new ArrayList<>();
        long voxels=0;
        try{
            for(RbxModel.Node n:nodes){
                if(!(n.properties.get("SmoothGrid") instanceof String s)||s.isEmpty())continue;
                byte[] blob=s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
                voxels+=new SmoothGrid.Reader(blob).count();
                blobs.add(blob);
                readers.add(new SmoothGrid.Reader(blob));
            }
        }catch(java.io.IOException e){return new Plan(null,null,0,null,null,0,null,e.getMessage());}
        ArrayList<SmoothGrid.Reader> clear=new ArrayList<>();
        long clearVoxels=0;
        if(old!=null&&old.blobs()!=null&&!same(old.blobs(),blobs)){
            try{for(byte[] b:old.blobs()){clearVoxels+=new SmoothGrid.Reader(b).count();clear.add(new SmoothGrid.Reader(b));}}
            catch(java.io.IOException e){clear.clear();clearVoxels=0;}
        }
        return new Plan(blobs,readers,voxels,old==null?null:old.cells(),clear,clearVoxels,columns(blobs),null);
    }

    static long[] columns(ArrayList<byte[]> blobs){
        LinkedHashSet<Long> seen=new LinkedHashSet<>();
        SmoothGrid.Voxel v=new SmoothGrid.Voxel();
        long last=Long.MIN_VALUE;
        try{
            for(byte[] blob:blobs){
                SmoothGrid.Reader r=new SmoothGrid.Reader(blob);
                while(r.next(v)&&seen.size()<PREFETCH_COLUMNS){
                    double bx=v.x*1.44,bz=v.z*1.44;
                    int x0=(int)Math.ceil(bx-.5)>>4,x1=((int)Math.ceil(bx+.94)-1)>>4,z0=(int)Math.ceil(bz-.5)>>4,z1=((int)Math.ceil(bz+.94)-1)>>4;
                    for(int cx=x0;cx<=x1;cx++)for(int cz=z0;cz<=z1;cz++){long key=(long)cx<<32|(cz&0xffffffffL);if(key!=last){seen.add(key);last=key;}}
                }
            }
        }catch(java.io.IOException e){return null;}
        long[] out=new long[seen.size()];int i=0;
        for(long key:seen)out[i++]=key;
        return out;
    }

    static boolean same(ArrayList<byte[]> a,ArrayList<byte[]> b){
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(!Arrays.equals(a.get(i),b.get(i)))return false;
        return true;
    }

    static Store readStore(java.nio.file.Path file){
        try{
            byte[] data=java.nio.file.Files.readAllBytes(file);
            if(data.length<4)return null;
            java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            int n=b.getInt();
            if(n==STORE_MAGIC){
                int count=b.getInt();if(count<0||count>256)return null;
                ArrayList<byte[]> blobs=new ArrayList<>();
                for(int i=0;i<count;i++){int len=b.getInt();if(len<0||len>b.remaining())return null;byte[] blob=new byte[len];b.get(blob);blobs.add(blob);}
                return new Store(blobs,null);
            }
            if(n<0||n*12L>b.remaining())return null;
            long[] cells=new long[n];
            for(int i=0;i<n;i++)cells[i]=key(b.getInt(),b.getInt(),b.getInt());
            return new Store(null,cells);
        }catch(java.io.IOException|RuntimeException e){return null;}
    }

    static void writeStore(java.nio.file.Path file,List<byte[]> blobs){
        if(file==null)return;
        try{
            int size=8;for(byte[] blob:blobs)size+=4+blob.length;
            java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            b.putInt(STORE_MAGIC).putInt(blobs.size());
            for(byte[] blob:blobs)b.putInt(blob.length).put(blob);
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Path tmp=file.resolveSibling(file.getFileName()+".tmp");
            java.nio.file.Files.write(tmp,b.array());
            java.nio.file.Files.move(tmp,file,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }catch(java.io.IOException ignored){}
    }

    static void register(RbxEnv e){
        ClassDesc c=e.register(new ClassDesc("Terrain",e.cls("BasePart"),false,false,x->new Terrain(x,x.cls("Terrain"))));
        e.cls("Workspace").readonly("Terrain","Terrain",(x,s)->Classes.ud(x,((Workspace)s).terrain));
        c.readonly("Anchored","bool",(x,s)->true).readonly("Locked","bool",(x,s)->true)
        .property("Decoration","bool",(x,s)->((Terrain)s).decoration,(x,s,v)->((Terrain)s).decoration=(Boolean)v,Conv.BOOL)
        .property("GrassLength","float",(x,s)->((Terrain)s).grassLength,(x,s,v)->((Terrain)s).grassLength=(Double)v,Conv.FLOAT)
        .property("WaterReflectance","float",(x,s)->((Terrain)s).waterReflectance,(x,s,v)->((Terrain)s).waterReflectance=(Double)v,Conv.FLOAT)
        .property("WaterTransparency","float",(x,s)->((Terrain)s).waterTransparency,(x,s,v)->((Terrain)s).waterTransparency=(Double)v,Conv.FLOAT)
        .property("WaterWaveSize","float",(x,s)->((Terrain)s).waterWaveSize,(x,s,v)->((Terrain)s).waterWaveSize=(Double)v,Conv.FLOAT)
        .property("WaterWaveSpeed","float",(x,s)->((Terrain)s).waterWaveSpeed,(x,s,v)->((Terrain)s).waterWaveSpeed=(Double)v,Conv.FLOAT)
        .property("WaterColor","Color3",(x,s)->((Terrain)s).waterColor.toLua(),(x,s,v)->((Terrain)s).waterColor=(RbxColor3)v,PartClasses.COLOR3)
        .method("GetMaterialColor",(x,s,a)->{String m=material(a,1);int rgb=((Terrain)s).materialColor(m);return a.push(new RbxColor3((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f).toLua());})
        .method("SetMaterialColor",(x,s,a)->{String m=material(a,1);RbxColor3 col=RbxColor3.from(a.required(2));if(col==null)throw a.fail("Color3 expected");((Terrain)s).materialColors.put(m,((int)Math.round(col.r*255))<<16|((int)Math.round(col.g*255))<<8|(int)Math.round(col.b*255));((Terrain)s).colorsChanged();return 0;})
        .method("FillBlock",(x,s,a)->{((Terrain)s).fill(a,SpatialQueries.box(a,1),material(a,3));return 0;})
        .method("FillBall",(x,s,a)->{var p=QueryGeometry.point(SpatialQueries.vec(a,1));double r=a.number(2);if(r<0||!Double.isFinite(r))throw a.fail("Invalid radius");((Terrain)s).fill(a,new QueryGeometry.Shape(p.c(),r,r,r,"Ball"),material(a,3));return 0;})
        .method("FillCylinder",(x,s,a)->{RbxCFrame cf=RbxCFrame.check(a.L,a.first);double height=a.number(2),r=a.number(3);if(!BasePart.finite(cf)||!Double.isFinite(height)||!Double.isFinite(r)||height<0||r<0)throw a.fail("Invalid size");if(TerrainVoxels.active((Terrain)s)){TerrainVoxels.shape((Terrain)s,a,com.roblocraft.terrain.TerrainFill.Kind.CYLINDER,cf,r,height/2,r,material(a,4));return 0;}RbxCFrame rot=new RbxCFrame(0,0,0,0,-1,0,1,0,0,0,0,1);((Terrain)s).fill(a,new QueryGeometry.Shape(cf.mul(rot),height/2,r,r,"Cylinder"),material(a,4));return 0;})
        .method("FillWedge",(x,s,a)->{var b=SpatialQueries.box(a,1);((Terrain)s).fill(a,new QueryGeometry.Shape(b.c(),b.x(),b.y(),b.z(),"Wedge"),material(a,3));return 0;})
        .method("FillRegion",(x,s,a)->{if(TerrainVoxels.active((Terrain)s)){TerrainVoxels.fillRegion((Terrain)s,a,RbxRegion3.check(a.L,a.first),material(a,3));return 0;}RbxRegion3 r=region(a);LuaVector sz=r.size();((Terrain)s).fill(a,new QueryGeometry.Shape(r.cframe(),sz.x/2.0,sz.y/2.0,sz.z/2.0,"Block"),material(a,3));return 0;})
        .method("Clear",(x,s,a)->{Terrain t=(Terrain)s;for(Cell p:t.edited)t.clearPending.put(p,"Air");t.forgetImported();t.env.deleteTerrainStore();t.step();return 0;})
        .method("ReadVoxels",(x,s,a)->{if(TerrainVoxels.active((Terrain)s))return TerrainVoxels.read((Terrain)s,a);RbxRegion3 r=region(a);LuaTable mats=new LuaTable(),occ=new LuaTable();int nx=(int)r.size().x/4,ny=(int)r.size().y/4,nz=(int)r.size().z/4;for(int i=1;i<=nx;i++){LuaTable my=new LuaTable(),oy=new LuaTable();mats.setnum(a.L,i,my);occ.setnum(a.L,i,oy);for(int j=1;j<=ny;j++){LuaTable mz=new LuaTable(),oz=new LuaTable();my.setnum(a.L,j,mz);oy.setnum(a.L,j,oz);for(int k=1;k<=nz;k++){String m=x.host.terrainMaterial((int)Math.floor((r.min().x+(i-.5)*4)*.36),(int)Math.floor((r.min().y+(j-.5)*4)*.36),(int)Math.floor((r.min().z+(k-.5)*4)*.36));mz.setnum(a.L,k,RbxEnumItem.get("Material",m).toLua());oz.setnum(a.L,k,m.equals("Air")?0.0:1.0);}}}a.push(mats);a.push(occ);return 2;})
        .method("WriteVoxels",(x,s,a)->{if(TerrainVoxels.active((Terrain)s))return TerrainVoxels.write((Terrain)s,a);RbxRegion3 r=region(a);LuaTable mats=table(a.required(3),a),occ=table(a.required(4),a);LinkedHashMap<Cell,String> cells=new LinkedHashMap<>();int nx=(int)r.size().x/4,ny=(int)r.size().y/4,nz=(int)r.size().z/4;for(int i=1;i<=nx;i++)for(int j=1;j<=ny;j++)for(int k=1;k<=nz;k++){Object m=table(table(mats.getnum(i),a).getnum(j),a).getnum(k),o=table(table(occ.getnum(i),a).getnum(j),a).getnum(k);if(!(o instanceof Double v)||!Double.isFinite(v)||v<0||v>1)throw a.fail("Occupancy must be between 0 and 1");String mat=(Double)o==0?"Air":RbxEnumItem.coerce(a.L,"Material",m,"material").name;double bx=(r.min().x+(i-1)*4)*.36,by=(r.min().y+(j-1)*4)*.36,bz=(r.min().z+(k-1)*4)*.36;for(int px=(int)Math.ceil(bx-.5);px+.5<bx+1.44;px++)for(int py=(int)Math.ceil(by-.5);py+.5<by+1.44;py++)for(int pz=(int)Math.ceil(bz-.5);pz+.5<bz+1.44;pz++){cells.put(new Cell(px,py,pz),mat);if(cells.size()>32768)throw a.fail("Terrain operation too large");}}((Terrain)s).apply(a,cells);return 0;})
        .method("ReadVoxelChannels",(x,s,a)->readChannels(x,a,(Terrain)s))
        .method("ReplaceMaterial",(x,s,a)->{if(TerrainVoxels.active((Terrain)s))TerrainVoxels.replace((Terrain)s,a);return 0;})
        .method("CountCells",(x,s,a)->a.push((double)TerrainVoxels.count((Terrain)s)))
        .method("CopyRegion",(x,s,a)->a.push(TerrainVoxels.copy((Terrain)s,x,a)))
        .method("PasteRegion",(x,s,a)->{TerrainVoxels.paste((Terrain)s,a);return 0;})
        .method("CellCornerToWorld",(x,s,a)->a.push(new LuaVector((float)(a.number(1)*4),(float)(a.number(2)*4),(float)(a.number(3)*4))))
        .method("WorldToCell",(x,s,a)->{LuaVector p=SpatialQueries.vec(a,1);return a.push(new LuaVector((float)Math.floor(p.x/4),(float)Math.floor(p.y/4),(float)Math.floor(p.z/4)));})
        .readonly("MaxExtents","Region3int16",(x,s)->com.roblocraft.luau.env.types.RbxTypes.region16Value(-32000,-32000,-32000,32000,32000,32000))
        .method("WriteVoxelChannels",(x,s,a)->{writeChannels((Terrain)s,a);return 0;})
        .method("CellCenterToWorld",(x,s,a)->a.push(new LuaVector((float)(a.number(1)*4+2),(float)(a.number(2)*4+2),(float)(a.number(3)*4+2))));
        ClassDesc region=e.register(new ClassDesc("TerrainRegion",e.cls("Instance"),true,false,x->new TerrainVoxels.Copy(x,x.cls("TerrainRegion"))));
        region.readonly("SizeInCells","Vector3",(x,s)->new LuaVector(Math.max(1,((TerrainVoxels.Copy)s).nx),Math.max(1,((TerrainVoxels.Copy)s).ny),Math.max(1,((TerrainVoxels.Copy)s).nz))).readonly("IsSmooth","bool",(x,s)->true);
        for(String n:new String[]{"WorldToCellPreferSolid","WorldToCellPreferEmpty"})c.method(n,(x,s,a)->{LuaVector p=SpatialQueries.vec(a,1);int cx=(int)Math.floor(p.x/4),cy=(int)Math.floor(p.y/4),cz=(int)Math.floor(p.z/4);boolean solid=n.equals("WorldToCellPreferSolid");for(int dx=0;dx>=(p.x%4==0?-1:0);dx--)for(int dy=0;dy>=(p.y%4==0?-1:0);dy--)for(int dz=0;dz>=(p.z%4==0?-1:0);dz--){if(TerrainVoxels.active((Terrain)s)){if(TerrainVoxels.solid(((Terrain)s).grid,cx+dx,cy+dy,cz+dz)==solid)return a.push(new LuaVector(cx+dx,cy+dy,cz+dz));continue;}String m=x.host.terrainMaterial((int)Math.floor(((cx+dx)*4+2)*.36),(int)Math.floor(((cy+dy)*4+2)*.36),(int)Math.floor(((cz+dz)*4+2)*.36));if(!m.equals("Air")==solid)return a.push(new LuaVector(cx+dx,cy+dy,cz+dz));}return a.push(new LuaVector(cx,cy,cz));});
    }
}
