package com.roblocraft.roblox;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class AvatarFixture implements AutoCloseable {
    private final HttpServer server;
    private final ExecutorService executor=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"Roblocraft-fixture-http");t.setDaemon(true);return t;});
    private final java.util.Map<Long,byte[]> assets=new java.util.HashMap<>();
    public volatile boolean clothingDenied,allDenied,avatarDown,keyRedirect;
    public volatile String cdnKey="";
    public volatile int probeStatus=200;
    public volatile String probeMessage="";
    public final AtomicInteger requests=new AtomicInteger(),avatarRequests=new AtomicInteger(),keyRequests=new AtomicInteger();
    public AvatarFixture(Path avatar) throws IOException {
        generateAssets();server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(executor);
        server.createContext("/",exchange->{
            requests.incrementAndGet();String path=exchange.getRequestURI().getPath();int status=200;byte[] bytes;
            try {
                if(path.equals("/users.roblox.com/v1/usernames/users")) {
                    String name=JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("usernames").get(0).getAsString();
                    if(name.equalsIgnoreCase("FixtureUser"))bytes="{\"data\":[{\"id\":1001,\"name\":\"FixtureUser\",\"displayName\":\"coah\"}]}".getBytes(StandardCharsets.UTF_8);
                    else if(name.equalsIgnoreCase("builderman"))bytes="{\"data\":[{\"id\":156,\"name\":\"builderman\",\"displayName\":\"builderman\"}]}".getBytes(StandardCharsets.UTF_8);
                    else if(name.equalsIgnoreCase("FixtureR15"))bytes="{\"data\":[{\"id\":2001,\"name\":\"FixtureR15\",\"displayName\":\"coah\"}]}".getBytes(StandardCharsets.UTF_8);
                    else if(name.equalsIgnoreCase("FixtureMany"))bytes="{\"data\":[{\"id\":3001,\"name\":\"FixtureMany\",\"displayName\":\"many\"}]}".getBytes(StandardCharsets.UTF_8);
                    else bytes="{\"data\":[]}".getBytes(StandardCharsets.UTF_8);
                } else if(path.startsWith("/avatar.roblox.com/")) {
                    avatarRequests.incrementAndGet();if(avatarDown){status=503;bytes=new byte[0];}
                    else if(path.contains("/156/"))bytes="{\"playerAvatarType\":\"R6\",\"bodyColors\":{\"headColorId\":24,\"torsoColorId\":23,\"rightArmColorId\":24,\"leftArmColorId\":24,\"rightLegColorId\":119,\"leftLegColorId\":119},\"assets\":[]}".getBytes(StandardCharsets.UTF_8);
                    else if(path.contains("/2001/"))bytes=r15Metadata().toString().getBytes(StandardCharsets.UTF_8);
                    else if(path.contains("/3001/"))bytes=manyMetadata().toString().getBytes(StandardCharsets.UTF_8);
                    else bytes=metadata().toString().getBytes(StandardCharsets.UTF_8);
                } else if(path.startsWith("/thumbnails.roblox.com/"))bytes=thumbnails(path,exchange.getRequestURI().getQuery()).getBytes(StandardCharsets.UTF_8);
                else if(path.startsWith("/tr.rbxcdn.com/fixture/"))bytes=picture(path);
                else if(path.startsWith("/economy.roblox.com/v2/assets/"))bytes=details(Long.parseLong(path.split("/")[4])).toString().getBytes(StandardCharsets.UTF_8);
                else if(path.startsWith("/catalog.roblox.com/v1/favorites/assets/"))bytes=Long.toString(1000+Long.parseLong(path.split("/")[5])*37).getBytes(StandardCharsets.UTF_8);
                else {
                    long id=0;String query=exchange.getRequestURI().getQuery();if(query!=null&&query.startsWith("id="))id=Long.parseLong(query.substring(3));else id=Long.parseLong(path.substring(path.lastIndexOf('/')+1));
                    if(path.startsWith("/apis.roblox.com/")){keyRequests.incrementAndGet();if(id==12224218){bytes=probeMessage.getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(probeStatus,bytes.length==0?-1:bytes.length);if(bytes.length>0)exchange.getResponseBody().write(bytes);exchange.close();return;}if(keyRedirect){bytes=("{\"location\":\"https://fts.rbxcdn.com/"+id+"\"}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();return;}}
                    if(path.startsWith("/fts.rbxcdn.com/"))cdnKey=Objects.requireNonNullElse(exchange.getRequestHeaders().getFirst("x-api-key"),"");
                    if(allDenied||clothingDenied&&(id==101||id==102)){status=401;bytes=new byte[0];}
                    else {bytes=assets.get(id);if(bytes==null){status=404;bytes=new byte[0];}}
                }
            }catch(Exception e){status=500;bytes=new byte[0];}
            exchange.sendResponseHeaders(status,bytes.length==0?-1:bytes.length);if(bytes.length>0)exchange.getResponseBody().write(bytes);exchange.close();
        });server.start();
    }
    public URI uri(){return URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/");}
    public static JsonObject metadata() {
        return JsonParser.parseString("{\"playerAvatarType\":\"R6\",\"bodyColors\":{\"headColorId\":24,\"torsoColorId\":23,\"rightArmColorId\":24,\"leftArmColorId\":24,\"rightLegColorId\":119,\"leftLegColorId\":119},\"assets\":[{\"id\":101,\"assetType\":{\"id\":11}},{\"id\":102,\"assetType\":{\"id\":12}},{\"id\":103,\"assetType\":{\"id\":8}}]}").getAsJsonObject();
    }
    /** A scaled R15 avatar: custom right arm, idle animation package, hat, classic clothing and two equipped emotes. */
    public static JsonObject r15Metadata() {
        return JsonParser.parseString("{\"playerAvatarType\":\"R15\",\"scales\":{\"height\":1.05,\"width\":0.9,\"depth\":1,\"head\":1,\"proportion\":0,\"bodyType\":0},\"bodyColors\":{\"headColorId\":24,\"torsoColorId\":23,\"rightArmColorId\":24,\"leftArmColorId\":24,\"rightLegColorId\":119,\"leftLegColorId\":119},\"assets\":[{\"id\":101,\"assetType\":{\"id\":11}},{\"id\":102,\"assetType\":{\"id\":12}},{\"id\":103,\"assetType\":{\"id\":8}},{\"id\":311,\"name\":\"Fixture Arm\",\"assetType\":{\"id\":28}},{\"id\":312,\"name\":\"Fixture Idle\",\"assetType\":{\"id\":51}}],\"emotes\":[{\"assetId\":401,\"assetName\":\"Fixture Bow\",\"position\":1},{\"assetId\":402,\"assetName\":\"Fixture Wave\",\"position\":3}]}").getAsJsonObject();
    }
    /** Thirteen items of every kind the inspect menu knows (some without a name, the economy details name them), two emotes. */
    public static JsonObject manyMetadata() {
        var o=JsonParser.parseString("{\"playerAvatarType\":\"R6\",\"bodyColors\":{\"headColorId\":24,\"torsoColorId\":23,\"rightArmColorId\":24,\"leftArmColorId\":24,\"rightLegColorId\":119,\"leftLegColorId\":119},\"assets\":[]}").getAsJsonObject();
        int[] types={8,41,42,43,46,2,11,12,17,18,51,53,64};var assets=new JsonArray();
        for(int i=0;i<types.length;i++){var asset=new JsonObject();asset.addProperty("id",501+i);if(i%3!=2)asset.addProperty("name",i==0?"Fixture Hat With A Very Long Name To Check Truncation":"Fixture "+typeName(types[i]));var type=new JsonObject();type.addProperty("id",types[i]);asset.add("assetType",type);assets.add(asset);}
        o.add("assets",assets);var emotes=new JsonArray();for(int i=0;i<2;i++){var emote=new JsonObject();emote.addProperty("assetId",401+i);emote.addProperty("assetName",i==0?"Fixture Bow":"Fixture Wave");emote.addProperty("position",i+1);emotes.add(emote);}o.add("emotes",emotes);return o;
    }
    private static String typeName(int type){return switch(type){case 8->"Hat";case 41->"Hair";case 42->"Face Accessory";case 43->"Neck";case 46->"Back";case 2->"T-Shirt";case 11->"Shirt";case 12->"Pants";case 17->"Head";case 18->"Face";case 51->"Idle";case 53->"Run";default->"Layered Jacket";};}
    /** economy.roblox.com/v2/assets/{id}/details of the fixture items. */
    public static JsonObject details(long id) {
        var o=new JsonObject();String name=switch((int)id){case 101->"Fixture Shirt";case 102->"Fixture Pants";case 103->"Fixture Hat";case 311->"Fixture Arm";case 312->"Fixture Idle";case 401->"Fixture Bow";case 402->"Fixture Wave";default->"Fixture Item "+id;};
        o.addProperty("AssetId",id);o.addProperty("Name",name);o.addProperty("Description",name+" is not a real item. It exists so the inspect menu has a description to wrap across several lines: the fixture avatar wears it, the economy endpoint answers for it, and nothing here costs Robux.\nSecond paragraph of the description.");
        var creator=new JsonObject();creator.addProperty("Name",id==103?"coah":"Roblox");creator.addProperty("HasVerifiedBadge",id!=103);o.add("Creator",creator);
        o.addProperty("AssetTypeId",id==103?8:id==101?11:id==102?12:id>=401&&id<=402?61:id==312?51:id==311?28:8);o.addProperty("IsLimited",id==103);o.addProperty("IsLimitedUnique",false);return o;
    }
    private static String thumbnails(String path,String query) {
        boolean user=path.endsWith("avatar-headshot");String ids="";for(String pair:query.split("&"))if(pair.startsWith(user?"userIds=":"assetIds="))ids=pair.substring(pair.indexOf('=')+1);
        String size="150";for(String pair:query.split("&"))if(pair.startsWith("size="))size=pair.substring(5,pair.indexOf('x'));
        var data=new JsonArray();for(String id:ids.split(",")){var entry=new JsonObject();entry.addProperty("targetId",Long.parseLong(id));entry.addProperty("state","Completed");entry.addProperty("imageUrl","https://tr.rbxcdn.com/fixture/"+(user?"user":"asset")+"-"+id+"-"+size+".png");data.add(entry);}
        var o=new JsonObject();o.add("data",data);return o.toString();
    }
    /** A stand-in thumbnail: a hue per id, a head and shoulders for users and a tilted square for assets. */
    private static byte[] picture(String path) throws IOException {
        String[] parts=path.substring(path.lastIndexOf('/')+1,path.length()-4).split("-");boolean user=parts[0].equals("user");long id=Long.parseLong(parts[1]);int size=Integer.parseInt(parts[2]);
        var image=new java.awt.image.BufferedImage(size,size,java.awt.image.BufferedImage.TYPE_INT_ARGB);var g=image.createGraphics();g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        var colour=java.awt.Color.getHSBColor((id*37%100)/100f,.55f,.85f);
        if(user){g.setColor(colour);g.fillOval(size/4,size/8,size/2,size/2);g.setColor(new java.awt.Color(0xF5CD30));g.fillRoundRect(size/6,size*5/8,size*2/3,size/2,size/4,size/4);g.setColor(java.awt.Color.BLACK);g.fillOval(size*3/8,size*5/16,size/12,size/12);g.fillOval(size*9/16,size*5/16,size/12,size/12);}
        else{g.setColor(new java.awt.Color(0x393B3D));g.fillRect(0,0,size,size);g.rotate(Math.toRadians(20),size/2.0,size/2.0);g.setColor(colour);g.fillRoundRect(size/5,size/5,size*3/5,size*3/5,size/6,size/6);g.setColor(colour.darker());g.fillRect(size/5,size*13/20,size*3/5,size/10);}
        g.dispose();var out=new ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"PNG",out);return out.toByteArray();
    }
    public static byte[] triangle() {return "version 1.00\n1\n[0,0,0][0,0,-1][0,0,0][2,0,0][0,0,-1][1,0,0][0,2,0][0,0,-1][0,1,0]".getBytes(StandardCharsets.UTF_8);}
    public static java.awt.image.BufferedImage template(int color) {
        var image=new java.awt.image.BufferedImage(585,559,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<559;y++)for(int x=0;x<585;x++)image.setRGB(x,y,color);
        return image;
    }
    private static String attachment(String name,double x,double y,double z){return "<Item class='Attachment'><Properties><string name='Name'>"+name+"</string><CoordinateFrame name='CFrame'><X>"+x+"</X><Y>"+y+"</Y><Z>"+z+"</Z><R00>1</R00><R01>0</R01><R02>0</R02><R10>0</R10><R11>1</R11><R12>0</R12><R20>0</R20><R21>0</R21><R22>1</R22></CoordinateFrame></Properties></Item>";}
    /** A two-keyframe KeyframeSequence rotating one joint about Z from {@code from} to {@code to} radians over a second. */
    private static String keyframes(String name,boolean loop,String part,double from,double to){
        StringBuilder out=new StringBuilder("<Item class='KeyframeSequence'><Properties><string name='Name'>"+name+"</string><bool name='Loop'>"+loop+"</bool><token name='Priority'>2</token></Properties>");
        for(int i=0;i<2;i++){double angle=i==0?from:to;out.append("<Item class='Keyframe'><Properties><float name='Time'>"+i+"</float></Properties><Item class='Pose'><Properties><string name='Name'>"+part+"</string><CoordinateFrame name='CFrame'><X>0</X><Y>0</Y><Z>0</Z><R00>"+Math.cos(angle)+"</R00><R01>"+-Math.sin(angle)+"</R01><R02>0</R02><R10>"+Math.sin(angle)+"</R10><R11>"+Math.cos(angle)+"</R11><R12>0</R12><R20>0</R20><R21>0</R21><R22>1</R22></CoordinateFrame><token name='EasingStyle'>0</token><token name='EasingDirection'>0</token><float name='Weight'>1</float></Properties></Item></Item>");}
        return out.append("</Item>").toString();
    }
    private static byte[] model(String body) {return ("<roblox>"+body+"</roblox>").getBytes(StandardCharsets.UTF_8);}
    private void generateAssets() throws IOException {
        assets.put(101L,model("<Item class='Shirt'><Properties><Content name='ShirtTemplate'><url>rbxassetid://201</url></Content></Properties></Item>"));
        assets.put(102L,model("<Item class='Pants'><Properties><Content name='PantsTemplate'><url>rbxassetid://202</url></Content></Properties></Item>"));
        assets.put(103L,model("<Item class='Accessory'><Item class='Part'><Properties><string name='Name'>Handle</string></Properties><Item class='SpecialMesh'><Properties><Content name='MeshId'><url>rbxassetid://203</url></Content><Content name='TextureId'><url>rbxassetid://204</url></Content></Properties></Item><Item class='Attachment'><Properties><string name='Name'>HatAttachment</string></Properties></Item></Item></Item>"));
        assets.put(203L,triangle());assets.put(205L,triangle());
        assets.put(311L,model("<Item class='Folder'><Properties><string name='Name'>R15Fixed</string></Properties><Item class='MeshPart'><Properties><string name='Name'>RightUpperArm</string><Content name='MeshId'><url>rbxassetid://205</url></Content><Vector3 name='size'><X>1.2</X><Y>1.4</Y><Z>1.2</Z></Vector3><Vector3 name='InitialSize'><X>1.2</X><Y>1.4</Y><Z>1.2</Z></Vector3></Properties>"+attachment("RightShoulderRigAttachment",.3,.6,0)+attachment("RightElbowRigAttachment",0,-.5,0)+"</Item></Item>"));
        assets.put(312L,model("<Item class='Folder'><Properties><string name='Name'>R15Anim</string></Properties><Item class='StringValue'><Properties><string name='Name'>idle</string><string name='Value'></string></Properties><Item class='Animation'><Properties><string name='Name'>Animation1</string><Content name='AnimationId'><url>rbxassetid://313</url></Content></Properties><Item class='NumberValue'><Properties><string name='Name'>Weight</string><double name='Value'>9</double></Properties></Item></Item></Item></Item>"));
        assets.put(313L,model(keyframes("FixtureIdle",true,"RightUpperArm",0,.6)));assets.put(401L,model(keyframes("FixtureBow",false,"UpperTorso",0,.8)));assets.put(403L,model(keyframes("FixtureWave",false,"RightUpperArm",0,2.4)));assets.put(402L,model("<Item class='Animation'><Properties><string name='Name'>FixtureWave</string><Content name='AnimationId'><url>rbxassetid://403</url></Content></Properties></Item>"));
        for(long id:new long[]{201,202,204}) {var out=new ByteArrayOutputStream();javax.imageio.ImageIO.write(template(id==201?0xff336699:id==202?0xff885522:0xffeeeeee),"PNG",out);assets.put(id,out.toByteArray());}
    }
    @Override public void close(){server.stop(0);executor.shutdownNow();}
}
