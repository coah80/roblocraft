package com.roblocraft.roblox;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class ParserTest {
    @Test void syntheticTextMeshHasIndependentCoordinatesNormalsAndUvs() throws Exception {
        var mesh=RbxMesh.parse(AvatarFixture.triangle());
        assertEquals(3,mesh.vertices().length);assertEquals(1,mesh.faces().length);
        assertArrayEquals(new int[]{0,1,2},mesh.faces()[0]);
        assertEquals(1,mesh.vertices()[1][0]);assertEquals(1,mesh.vertices()[2][1]);
        assertEquals(-1,mesh.vertices()[0][5]);assertEquals(1,mesh.vertices()[0][7]);
    }

    @Test void syntheticBinaryMeshVersionsKeepLodZeroAndUvConvention() throws Exception {
        for(String version:List.of("2.00","3.00","3.01","4.00","4.01","5.00","6.00","7.00")){
            var out=new ByteArrayOutputStream();out.write(("version "+version+"\n").getBytes(StandardCharsets.US_ASCII));
            int stride=version.startsWith("2")||version.startsWith("3")?36:40;
            ByteBuffer data=ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
            if(version.startsWith("2"))data.putShort((short)12).put((byte)stride).put((byte)12).putInt(3).putInt(2);
            else if(version.startsWith("3"))data.putShort((short)16).put((byte)stride).put((byte)12).putShort((short)4).putShort((short)3).putInt(3).putInt(2);
            else if(version.startsWith("4")||version.startsWith("5")){
                data.putShort((short)(version.startsWith("5")?32:24)).putShort((short)0).putInt(3).putInt(2).putShort((short)3).putShort((short)1).putInt(0).putShort((short)0).put((byte)0).put((byte)0);
                if(version.startsWith("5"))data.putLong(0);
            }else data.put("COREMESH".getBytes(StandardCharsets.US_ASCII)).putInt(1).putInt(4+3*stride+4+24).putInt(3);
            for(int vertex=0;vertex<3;vertex++){for(float value:new float[]{vertex+1,2,3,0,1,0,.25f,.75f,99})data.putFloat(value);if(stride==40)data.putInt(0);}
            if(version.startsWith("4")||version.startsWith("5"))data.put(new byte[24]);
            if(version.startsWith("6")||version.startsWith("7"))data.putInt(2);
            for(int value:new int[]{0,1,2,2,1,0})data.putInt(value);
            if(!version.startsWith("2")){
                if(version.startsWith("6")||version.startsWith("7"))data.put(new byte[]{'L','O','D','S',0,0,0,0}).putInt(1).putInt(19).putShort((short)0).put((byte)0).putInt(3);
                data.putInt(0).putInt(1).putInt(2);
            }
            out.write(Arrays.copyOf(data.array(),data.position()));var mesh=RbxMesh.parse(out.toByteArray());
            assertEquals(3,mesh.vertices().length,version);assertEquals(version.startsWith("2")?2:1,mesh.faces().length,version);
            assertEquals(1,mesh.vertices()[0][0],1e-6,version);assertEquals(.75,mesh.vertices()[0][7],1e-6,version);assertEquals(0,mesh.vertices()[0][8],1e-6,version);
        }
    }

    @Test void secureXmlAndTupleApi() throws Exception {
        String xml = "<roblox><Item class='Part'><Properties><string name='Name'>Handle&#1;</string><Vector3 name='Size'><X>1</X><Y>2</Y><Z>3</Z></Vector3><int64 name='Id'>9223372036854775807</int64><Color3uint8 name='Color'>16744448</Color3uint8><PhysicalProperties name='Physics'><CustomPhysics>false</CustomPhysics></PhysicalProperties></Properties><Item class='Attachment'><Properties><string name='Name'>HatAttachment</string></Properties></Item></Item></roblox>";
        var roots = RbxModel.parse(xml.getBytes(StandardCharsets.UTF_8));
        assertEquals("Handle", roots.getFirst().name()); assertEquals(2, RbxModel.all(roots).size());
        assertArrayEquals(new double[]{1,2,3}, (double[]) roots.getFirst().properties.get("Size"));
        assertEquals(Long.MAX_VALUE, roots.getFirst().properties.get("Id"));
        assertArrayEquals(new double[]{255,128,0}, (double[]) roots.getFirst().properties.get("Color"));
        assertNull(roots.getFirst().properties.get("Physics"));
        assertThrows(IOException.class, () -> RbxModel.parse("<!DOCTYPE roblox [<!ENTITY x SYSTEM 'file:///C:/Windows/win.ini'>]><roblox>&x;</roblox>".getBytes(StandardCharsets.UTF_8)));
    }

    @Test void rejectsTruncationLimitsAndDraco() throws Exception {
        assertThrows(IOException.class, () -> RbxModel.parse(new byte[8 * 1024 * 1024 + 1]));
        assertThrows(IOException.class, () -> RbxMesh.parse(new byte[8 * 1024 * 1024 + 1]));
        for (int size = 0; size < 32; size++) {
            byte[] data = Arrays.copyOf("<roblox!".getBytes(StandardCharsets.US_ASCII), size);
            assertThrows(IOException.class, () -> RbxModel.parse(data));
        }
        byte[] prefix = "version 6.00\nCOREMESH".getBytes(StandardCharsets.US_ASCII);
        ByteBuffer draco = ByteBuffer.allocate(prefix.length + 8).order(ByteOrder.LITTLE_ENDIAN);
        draco.put(prefix).putInt(2).putInt(0);
        assertThrows(IOException.class, () -> RbxMesh.parse(draco.array()));
        byte[] bombStream = new byte[]{'D','R','A','C','O',2,2,1,0,0,0,(byte)0xff,(byte)0xff,(byte)0xff,0x7f,1};
        ByteBuffer bombMesh = ByteBuffer.allocate(prefix.length + 12 + bombStream.length).order(ByteOrder.LITTLE_ENDIAN);
        bombMesh.put(prefix).putInt(2).putInt(4+bombStream.length).putInt(bombStream.length).put(bombStream);
        assertThrows(IOException.class, () -> RbxMesh.parse(bombMesh.array()));
        byte[] badMesh = "version 2.00\n".getBytes(StandardCharsets.US_ASCII);
        ByteBuffer oversized = ByteBuffer.allocate(badMesh.length + 12).order(ByteOrder.LITTLE_ENDIAN);
        oversized.put(badMesh).putShort((short)12).put((byte)36).put((byte)12).putInt(200001).putInt(0);
        assertThrows(IOException.class, () -> RbxMesh.parse(oversized.array()));
    }

    @Test void rejectsInvalidChunksAndParentCycles() throws Exception {
        byte[] header = modelHeader(1, 2);
        ByteArrayOutputStream inst = new ByteArrayOutputStream();
        inst.write(little(0)); inst.write(little(4)); inst.write("Part".getBytes(StandardCharsets.US_ASCII));
        inst.write(0); inst.write(little(2)); inst.write(new byte[]{0,0,0,0,0,0,0,2});
        ByteArrayOutputStream prnt = new ByteArrayOutputStream();
        prnt.write(0); prnt.write(little(2));
        prnt.write(new byte[]{0,0,0,0,0,0,0,2});
        prnt.write(new byte[]{0,0,0,0,0,0,2,1});
        ByteArrayOutputStream cycle = new ByteArrayOutputStream(); cycle.write(header);
        cycle.write(chunk("INST", inst.toByteArray(), 0, inst.size()));
        cycle.write(chunk("PRNT", prnt.toByteArray(), 0, prnt.size()));
        assertThrows(IOException.class, () -> RbxModel.parse(cycle.toByteArray()));
        ByteArrayOutputStream corrupt = new ByteArrayOutputStream(); corrupt.write(header);
        corrupt.write(chunk("META", new byte[]{0,0,0}, 3, 4));
        assertThrows(IOException.class, () -> RbxModel.parse(corrupt.toByteArray()));
        ByteArrayOutputStream bomb = new ByteArrayOutputStream(); bomb.write(header);
        bomb.write(chunk("META", new byte[0], 1, 32 * 1024 * 1024 + 1));
        assertThrows(IOException.class, () -> RbxModel.parse(bomb.toByteArray()));
        assertThrows(IOException.class, () -> RbxModel.parse(modelHeader(1, 100001)));
    }

    @Test void binaryAndXmlContentDecodeZigzagSourceTypes() throws Exception {
        byte[] header = modelHeader(1, 2);
        ByteArrayOutputStream inst = new ByteArrayOutputStream();
        inst.write(little(0)); inst.write(little(8)); inst.write("MeshPart".getBytes(StandardCharsets.US_ASCII));
        inst.write(0); inst.write(little(2)); inst.write(new byte[]{0,0,0,0,0,0,0,2});
        ByteArrayOutputStream prop = new ByteArrayOutputStream();
        prop.write(little(0)); prop.write(little(11)); prop.write("MeshContent".getBytes(StandardCharsets.US_ASCII));
        prop.write(34);
        prop.write(new byte[]{0,0,0,0,0,0,2,0});
        prop.write(little(1));
        String uri = "rbxassetid://123456";
        prop.write(little(uri.length())); prop.write(uri.getBytes(StandardCharsets.US_ASCII));
        prop.write(little(0));
        prop.write(little(0));
        ByteArrayOutputStream end = new ByteArrayOutputStream();
        end.write("</roblox>".getBytes(StandardCharsets.US_ASCII));
        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        bin.write(header);
        bin.write(chunk("INST", inst.toByteArray(), 0, inst.size()));
        bin.write(chunk("PROP", prop.toByteArray(), 0, prop.size()));
        bin.write(chunk("END\0", end.toByteArray(), 0, end.size()));
        var roots = RbxModel.parse(bin.toByteArray());
        assertEquals(2, roots.size());
        assertEquals(uri, roots.get(0).properties.get("MeshContent"));
        assertEquals("", roots.get(1).properties.get("MeshContent"));
        String xml = "<roblox><Item class='MeshPart'><Properties><Content name='MeshContent'><uri>rbxassetid://789</uri></Content></Properties></Item></roblox>";
        var xmlRoots = RbxModel.parse(xml.getBytes(StandardCharsets.UTF_8));
        assertEquals("rbxassetid://789", xmlRoots.getFirst().properties.get("MeshContent"));
    }

    private static byte[] little(int value) { return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array(); }
    private static byte[] modelHeader(int types, int nodes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{60,114,111,98,108,111,120,33,(byte)137,(byte)255,13,10,26,10,0,0});
        out.write(little(types)); out.write(little(nodes)); out.write(new byte[8]); return out.toByteArray();
    }
    private static byte[] chunk(String kind, byte[] payload, int compressed, int expanded) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); out.write(kind.getBytes(StandardCharsets.US_ASCII));
        out.write(little(compressed)); out.write(little(expanded)); out.write(little(0)); out.write(payload); return out.toByteArray();
    }
}
