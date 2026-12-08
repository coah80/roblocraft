package com.roblocraft.roblox;

import com.google.gson.*;
import org.joml.Matrix4f;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.*;

public class AvatarPipelineTest {
    @TempDir Path temp;
    private final Path avatar=Path.of("build/synthetic-avatar");
    @Test void brickColorsUseCompleteEngineTable() {assertEquals(209,BrickColors.size());assertEquals(0xcc8e69,BrickColors.rgb(18));assertEquals(0xf5cd30,BrickColors.rgb(24));assertEquals(0x0d69ac,BrickColors.rgb(23));assertEquals(0xa4bd47,BrickColors.rgb(119));assertNotEquals(0,BrickColors.rgb(99999));}
    @Test void generatedTemplatesCompositeAndOverlayInOrder() throws Exception {
        int[] colors={0xf5cd30,0x0d69ac,0xf5cd30,0xf5cd30,0xa4bd47,0xa4bd47};
        var blue=AvatarFixture.template(0xff336699);
        var red=AvatarFixture.template(0xffff0000);
        var atlas=AvatarCompositor.atlas(colors,null,blue,red,null,null);
        assertEquals(1024,atlas.getWidth());assertEquals(512,atlas.getHeight());
        assertTrue(java.util.stream.IntStream.range(0,1024*512).anyMatch(i->atlas.getRGB(i%1024,i/1024)==0xffff0000));
        var overlay=new BufferedImage(1024,512,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<512;y++)for(int x=0;x<1024;x++)overlay.setRGB(x,y,0xff00ff00);
        var result=AvatarCompositor.atlas(colors,null,blue,red,null,overlay);
        assertEquals(0xff00ff00,result.getRGB(100,100));
    }
    @Test void syntheticAttachmentKeepsHandlePivotAndScale() {
        var transform=AvatarPipeline.attachment("HatAttachment",new double[]{0,.2,0,1,0,0,0,1,0,0,0,1},null,new double[]{0,0,0},new double[]{2,2,2});
        var pivot=transform.transformPosition(new org.joml.Vector3f(0,.1f,0));
        assertEquals(.6,pivot.y,1e-6);assertEquals(2,transform.getScale(new org.joml.Vector3f()).x,1e-6);
    }
    @Test void pipelineFetchesRealFixturesAndFallsBackPerAsset() throws Exception {
        try(var fixture=new AvatarFixture(avatar)) {
            var pipeline=new AvatarPipeline(new AvatarHttp(fixture.uri()),new AvatarCache(temp),"");
            var identity=pipeline.resolve("FixtureUser");assertEquals(1001,identity.id());assertEquals("FixtureUser",identity.name());
            var built=pipeline.load(identity.id());assertEquals("FULL",built.tier());assertFalse(built.unsupported());assertEquals(7,built.pieces().size());
            fixture.clothingDenied=true;new AvatarCache(temp).clear();var partial=pipeline.load(identity.id());assertEquals("PARTIAL",partial.tier());
            fixture.allDenied=true;new AvatarCache(temp).clear();var basic=pipeline.load(identity.id());assertEquals("BASIC",basic.tier());assertEquals(6,basic.pieces().size());
        }
    }
    @Test void cacheIsVersionedCanonicalFreshAndStaleOnError() throws Exception {
        assertEquals(AvatarCache.hash(JsonParser.parseString("{\"a\":1,\"b\":2}")),AvatarCache.hash(JsonParser.parseString("{\"b\":2,\"a\":1}")));
        var cache=new AvatarCache(temp);assertNotEquals(cache.asset(1,1),cache.asset(1,2));
        try(var fixture=new AvatarFixture(avatar)){var pipeline=new AvatarPipeline(new AvatarHttp(fixture.uri()),cache,"");var built=pipeline.load(156);int calls=fixture.avatarRequests.get();assertEquals(built.hash(),pipeline.load(156).hash());assertEquals(calls,fixture.avatarRequests.get());cache.save(built,false,System.currentTimeMillis()-AvatarCache.TTL-1000);fixture.avatarDown=true;assertEquals(built.hash(),pipeline.load(156).hash());cache.save(built,false,System.currentTimeMillis()-AvatarCache.STALE-1000);assertThrows(IOException.class,()->pipeline.load(156));cache.clear();assertFalse(Files.exists(cache.root));}
    }
    @Test void secretIsOnlySentToOpenCloudAndNeverCdnOrPublicApis() throws Exception {
        try(var fixture=new AvatarFixture(avatar)){fixture.keyRedirect=true;new AvatarPipeline(new AvatarHttp(fixture.uri()),new AvatarCache(temp),"fixture-secret").load(1001);assertTrue(fixture.keyRequests.get()>0);assertEquals("",fixture.cdnKey);}
        assertThrows(IOException.class,()->new AvatarHttp().request(URI.create("https://example.com/secret"),"GET",null,"fixture-secret"));
    }
    @Test void keyProbeMakesOneRequestAndReportsAuthenticationOrScope() throws Exception {
        try(var fixture=new AvatarFixture(avatar)){
            var http=new AvatarHttp(fixture.uri());assertEquals("OK",http.testKey("synthetic-key"));assertEquals(1,fixture.keyRequests.get());
            fixture.probeStatus=401;assertTrue(http.testKey("synthetic-key").startsWith("Invalid key"));assertEquals(2,fixture.keyRequests.get());
            fixture.probeStatus=403;fixture.probeMessage="Missing scope";assertEquals("Missing scope: legacy-asset:manage",http.testKey("synthetic-key"));assertEquals(3,fixture.keyRequests.get());
            fixture.probeStatus=200;fixture.probeMessage="{\"errors\":[{\"code\":401,\"message\":\"Invalid authentication\"}]}";assertTrue(http.testKey("synthetic-key").startsWith("Invalid key"));assertEquals(4,fixture.keyRequests.get());
        }
    }
    @Test void rateBackoffHonorsSecondsDatesAndLimits() {
        assertEquals(10250,AvatarHttp.backoff("10",0,0,250));assertEquals(1000,AvatarHttp.backoff(null,0,0,0));assertEquals(8000,AvatarHttp.backoff("garbage",3,0,0));assertEquals(10000,AvatarHttp.backoff("Thu, 01 Jan 1970 00:00:10 GMT",0,0,0));
    }
    @Test void malformedImagesAndOversizedResponsesAreRejected() {assertThrows(IOException.class,()->AvatarPipeline.image(new byte[]{1,2,3}));assertThrows(IOException.class,()->AvatarHttp.bounded(new ByteArrayInputStream(new byte[AvatarHttp.MAX_BYTES+1])));}
    private static double[] array(JsonArray a){double[] out=new double[a.size()];for(int i=0;i<out.length;i++)out[i]=a.get(i).getAsDouble();return out;}
}
