package com.roblocraft.client.avatar;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public record ObjMesh(float[] vertices) {
    private static final Map<String,ObjMesh> CACHE=new HashMap<>();
    public static ObjMesh get(String name) {return CACHE.computeIfAbsent(name,ObjMesh::load);}
    private static ObjMesh load(String name) {
        try(var input=ObjMesh.class.getResourceAsStream("/assets/roblocraft/"+(name.startsWith("gear/")?name:"avatar/"+name)+".obj")) {
            return parse(new InputStreamReader(Objects.requireNonNull(input,name),StandardCharsets.UTF_8));
        }catch(IOException e) {throw new UncheckedIOException(e);}
    }
    public static ObjMesh parse(Reader input) throws IOException {
        List<float[]> positions=new ArrayList<>(),uvs=new ArrayList<>(),normals=new ArrayList<>();List<Float> data=new ArrayList<>();
        try(BufferedReader reader=new BufferedReader(input)) {
            for(String line;(line=reader.readLine())!=null;) {
                String[] s=line.trim().split("\\s+");
                switch(s[0]) {
                    case "v"->positions.add(new float[]{Float.parseFloat(s[1]),Float.parseFloat(s[2]),Float.parseFloat(s[3])});
                    case "vt"->uvs.add(new float[]{Float.parseFloat(s[1]),1-Float.parseFloat(s[2])});
                    case "vn"->normals.add(new float[]{Float.parseFloat(s[1]),Float.parseFloat(s[2]),Float.parseFloat(s[3])});
                    case "f"->{for(int i=2;i<s.length-1;i++) for(String token:new String[]{s[1],s[i],s[i+1]}) {
                        String[] indices=token.split("/",-1);float[] p=positions.get(index(indices[0],positions.size()));
                        float[] uv=indices.length>1&&!indices[1].isEmpty()?uvs.get(index(indices[1],uvs.size())):new float[2];
                        float[] n=indices.length>2&&!indices[2].isEmpty()?normals.get(index(indices[2],normals.size())):new float[]{0,1,0};
                        for(float value:p) data.add(value);for(float value:uv)data.add(value);for(float value:n)data.add(value);
                    }}
                    default->{}
                }
            }
        }
        float[] vertices=new float[data.size()];for(int i=0;i<vertices.length;i++)vertices[i]=data.get(i);
        Map<String,org.joml.Vector3f> generated=new HashMap<>();
        for(int i=0;i<vertices.length;i+=24) {
            var a=new org.joml.Vector3f(vertices[i],vertices[i+1],vertices[i+2]);
            var b=new org.joml.Vector3f(vertices[i+8],vertices[i+9],vertices[i+10]);
            var c=new org.joml.Vector3f(vertices[i+16],vertices[i+17],vertices[i+18]);
            var normal=b.sub(a).cross(c.sub(a));
            for(int j=i;j<i+24;j+=8)if(zeroNormal(vertices,j))generated.computeIfAbsent(positionKey(vertices,j),k->new org.joml.Vector3f()).add(normal);
        }
        for(int i=0;i<vertices.length;i+=8)if(zeroNormal(vertices,i)) {
            var normal=new org.joml.Vector3f(generated.get(positionKey(vertices,i)));
            if(normal.lengthSquared()<1e-12f)normal.set(0,1,0);else normal.normalize();
            vertices[i+5]=normal.x;vertices[i+6]=normal.y;vertices[i+7]=normal.z;
        }
        return new ObjMesh(vertices);
    }
    private static boolean zeroNormal(float[] v,int i){return v[i+5]*v[i+5]+v[i+6]*v[i+6]+v[i+7]*v[i+7]<1e-12f;}
    private static String positionKey(float[] v,int i){return v[i]+":"+v[i+1]+":"+v[i+2];}
    private static int index(String value,int length) {int i=Integer.parseInt(value);return i>0?i-1:length+i;}
}
