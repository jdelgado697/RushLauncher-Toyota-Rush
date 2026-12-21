package cl.rush.launcher;

import java.nio.*;
import java.nio.file.*;
import java.util.Arrays;
import org.json.*;

public final class RushVehicleImportTest {
    static byte[] mutate(byte[] glb,java.util.function.Consumer<JSONObject> mutation){
        ByteBuffer in=ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN);
        int jl=in.getInt(12);
        JSONObject j=new JSONObject(new String(glb,20,jl,java.nio.charset.StandardCharsets.UTF_8).trim());
        mutation.accept(j);
        byte[] json=j.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int pad=(4-json.length%4)%4,len=json.length+pad;
        byte[] bin=Arrays.copyOfRange(glb,20+jl,glb.length);
        ByteBuffer b=ByteBuffer.allocate(20+len+bin.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(len).putInt(0x4e4f534a).put(json);
        for(int i=0;i<pad;i++)b.put((byte)' ');
        b.put(bin);return b.array();
    }
    static void rejects(byte[] glb,String label)throws Exception{
        try{RushVehicleImport.validate(glb);}catch(Exception expected){return;}
        throw new AssertionError("Accepted invalid "+label);
    }
    public static void main(String[] args)throws Exception{
        byte[] raw=Files.readAllBytes(Path.of("app/src/main/assets/rush_vehicle_3d.glb"));
        RushVehicleImport.validate(raw);
        byte[] toyota=Files.readAllBytes(Path.of("scripts/fixtures/rush_model_fixture.glb"));
        RushVehicleImport.validate(toyota);
        rejects(Arrays.copyOf(raw,100),"truncation");
        rejects(mutate(raw,j->j.getJSONArray("buffers").getJSONObject(0).put("uri","https://example.com/data")),"external resource");
        rejects(mutate(raw,j->j.put("extensionsUsed",new JSONArray().put("KHR_draco_mesh_compression"))),"Draco");
        rejects(mutate(raw,j->j.getJSONArray("nodes").getJSONObject(0).put("children",new JSONArray().put(0))),"node cycle");
        rejects(mutate(raw,j->j.getJSONArray("bufferViews").getJSONObject(0).put("byteLength",Integer.MAX_VALUE)),"buffer out of bounds");
        rejects(mutate(raw,j->j.getJSONArray("accessors").getJSONObject(0).put("count",999999)),"excessive vertex count");
        System.out.println("Rush GLB import validator: valid fixture, imported model fixture, and 6 invalid cases passed.");
    }
}
