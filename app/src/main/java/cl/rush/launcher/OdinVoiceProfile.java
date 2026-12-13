package cl.rush.launcher;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Explicitly enrolled local biometric embedding; no PCM is persisted. */
final class OdinVoiceProfile {
    private static final String ALIAS="rush_odin_voice_id_v1",KEY="embedding_v1";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("rush_odin_voice_id",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static boolean exists(Context c){return !prefs(c).getString(KEY,"").isEmpty();}
    static boolean hiFi(Context c){return c.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getBoolean("hiFi",true);}
    private static SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        java.security.Key k=ks.getKey(ALIAS,null);if(k instanceof SecretKey)return (SecretKey)k;
        if(!create)throw new IllegalStateException("no key");
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    static boolean save(Context c,float[] vec){
        float[] n=OdinVoiceIdentity.normalize(vec);if(n==null)return false;
        byte[] plain=ByteBuffer.allocate(4+n.length*4).putInt(n.length).array();
        try{
            ByteBuffer b=ByteBuffer.wrap(plain);b.position(4);for(float v:n)b.putFloat(v);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
            byte[] iv=cipher.getIV(),enc=cipher.doFinal(plain);if(iv.length!=12)return false;
            byte[] blob=ByteBuffer.allocate(iv.length+enc.length).put(iv).put(enc).array();
            return prefs(c).edit().putString(KEY,Base64.encodeToString(blob,Base64.NO_WRAP)).putBoolean("enabled",true).commit();
        }catch(Exception e){return false;}finally{java.util.Arrays.fill(plain,(byte)0);java.util.Arrays.fill(n,0);}
    }
    static float[] load(Context c){
        byte[] plain=null;
        try{
            byte[] blob=Base64.decode(prefs(c).getString(KEY,""),Base64.NO_WRAP);if(blob.length<32||blob.length>17000)return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,blob,0,12));
            plain=cipher.doFinal(blob,12,blob.length-12);ByteBuffer b=ByteBuffer.wrap(plain);int n=b.getInt();if(n<2||n>4096||b.remaining()!=n*4)return null;
            float[] a=new float[n];try{for(int i=0;i<n;i++)a[i]=b.getFloat();return OdinVoiceIdentity.normalize(a);}finally{java.util.Arrays.fill(a,0);}
        }catch(Exception e){return null;}finally{if(plain!=null)java.util.Arrays.fill(plain,(byte)0);}
    }
    static boolean setEnabled(Context c,boolean value){if(value){float[] v=load(c);if(v==null)return false;java.util.Arrays.fill(v,0);}return prefs(c).edit().putBoolean("enabled",value).commit();}
    static boolean erase(Context c){try{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(ALIAS);}catch(Exception ignored){}return prefs(c).edit().clear().commit();}
}