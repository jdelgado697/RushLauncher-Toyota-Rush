package cl.rush.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Spotify Connect control via Spotify's official Web API / OAuth PKCE.
 *
 * No privileged permission services, passwords,
 * client secrets or private media APIs. Tokens never enter WebView JS.
 * Refresh tokens and pending OAuth verifiers are encrypted at rest using
 * Android Keystore AES-GCM. Requires a Spotify developer Client ID and
 * user authorization (Premium for playback controls).
 */
final class SpotifyConnectClient {
    interface Callback {
        void event(String javascript);
        void openBrowser(Uri uri);
    }

    static final String REDIRECT_URI = "rushlauncherobd415://spotify/callback";
    private static final String AUTH = "https://accounts.spotify.com/authorize";
    private static final String TOKEN = "https://accounts.spotify.com/api/token";
    private static final String PLAYER = "https://api.spotify.com/v1/me/player";
    private static final String PREFS = "rush_spotify_connect";
    private static final String KEY_ALIAS = "rush_spotify_tokens_v1";
    private static final String SCOPES = "user-read-playback-state user-read-currently-playing user-modify-playback-state user-top-read";

    private final Activity activity;
    private final Callback callback;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final SecureRandom random = new SecureRandom();

    private volatile boolean active = false;
    private volatile boolean destroyed = false;
    private volatile boolean lastPlaying = false;
    private volatile String accessToken = "";
    private volatile long tokenExpiry = 0L;
    private volatile long waitUntil = 0L;
    private volatile long lastPollAt = 0L;
    private final java.util.concurrent.atomic.AtomicBoolean playbackPollBusy=new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile long startupDeadline=0L;
    private volatile String statusMessage = "Vincula tu cuenta Spotify en Música";
    private final Runnable poller = new Runnable() {
        @Override public void run() {
            if (!active || destroyed) return;
            refreshPlayback(false);
            main.postDelayed(this, 16000L);
        }
    };

    SpotifyConnectClient(Activity activity, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        this.prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private void emit(String event, JSONObject value) {
        if (destroyed) return;
        callback.event("window." + event + "(" + value.toString() + ");");
    }

    private void status(String message) {
        statusMessage = message;
        JSONObject json = new JSONObject();
        try {
            json.put("configured", !prefs.getString("client_id", "").isEmpty());
            json.put("connected", !prefs.getString("refresh_encrypted", "").isEmpty());
            json.put("redirect", REDIRECT_URI);
            json.put("message", statusMessage);
        } catch (Exception ignored) { }
        emit("rushSpotifyConnectState", json);
    }

    void uiReady() {
        status(statusMessage);
    }

    void resume() {
        active = true;
        main.removeCallbacks(poller);
        main.postDelayed(poller, 450L);
    }

    void pause() {
        active = false;
        main.removeCallbacks(poller);
    }

    void destroy() {
        active = false;
        destroyed = true;
        main.removeCallbacks(poller);
        worker.shutdownNow();
    }

    void configure(String candidate) {
        String id = candidate == null ? "" : candidate.trim();
        if (!id.matches("[A-Za-z0-9]{32}")) {
            status("Client ID inválido: debe contener 32 caracteres alfanuméricos");
            return;
        }
        String previous = prefs.getString("client_id", "");
        if (!id.equals(previous)) {
            accessToken = "";
            tokenExpiry = 0;
            prefs.edit().remove("refresh_encrypted").putString("client_id", id).apply();
        }
        status("Client ID guardado. Pulsa Conectar Spotify");
    }

    private String base64Url(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private SecretKey encryptionKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) store.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private String protect(String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey());
        byte[] iv = cipher.getIV();
        byte[] data = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[iv.length + data.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(data, 0, combined, iv.length, data.length);
        return Base64.encodeToString(combined, Base64.NO_WRAP);
    }

    private String unprotect(String value) throws Exception {
        if (value == null || value.isEmpty()) return "";
        byte[] combined = Base64.decode(value, Base64.DEFAULT);
        if (combined.length < 29) throw new SecurityException("Invalid encrypted token");
        byte[] iv = new byte[12];
        System.arraycopy(combined, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(combined, 12, combined.length - 12), StandardCharsets.UTF_8);
    }

    void connect() {
        String clientId = prefs.getString("client_id", "");
        if (!clientId.matches("[A-Za-z0-9]{32}")) {
            status("Primero guarda tu Client ID de Spotify for Developers");
            return;
        }
        try {
            byte[] verifierBytes = new byte[48];
            byte[] stateBytes = new byte[24];
            random.nextBytes(verifierBytes);
            random.nextBytes(stateBytes);
            String verifier = base64Url(verifierBytes);
            String state = base64Url(stateBytes);
            String challenge = base64Url(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            prefs.edit()
                    .putString("pkce_verifier", protect(verifier))
                    .putString("pkce_state", protect(state))
                    .putLong("pkce_time", System.currentTimeMillis())
                    .apply();
            Uri url = Uri.parse(AUTH).buildUpon()
                    .appendQueryParameter("client_id", clientId)
                    .appendQueryParameter("response_type", "code")
                    .appendQueryParameter("redirect_uri", REDIRECT_URI)
                    .appendQueryParameter("scope", SCOPES)
                    .appendQueryParameter("state", state)
                    .appendQueryParameter("code_challenge_method", "S256")
                    .appendQueryParameter("code_challenge", challenge)
                    .build();
            callback.openBrowser(url);
            status("Autoriza Spotify en el navegador; regresarás a Rush Launcher");
        } catch (Exception ex) {
            status("No se pudo iniciar Spotify. Comprueba el navegador y seguridad Android");
        }
    }

    boolean handles(Uri uri) {
        return uri != null && "rushlauncherobd415".equals(uri.getScheme())
                && "spotify".equals(uri.getHost()) && "/callback".equals(uri.getPath());
    }

    void handleRedirect(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (!handles(uri)) return;
        String result = uri.getQueryParameter("error");
        if (result != null) {
            clearPending();
            status("Autorización de Spotify cancelada: " + result);
            return;
        }
        final String code = uri.getQueryParameter("code");
        final String returnedState = uri.getQueryParameter("state");
        try {
            final String expected = unprotect(prefs.getString("pkce_state", ""));
            final String verifier = unprotect(prefs.getString("pkce_verifier", ""));
            long age = System.currentTimeMillis() - prefs.getLong("pkce_time", 0L);
            if (code == null || code.isEmpty() || expected.isEmpty() || verifier.isEmpty()
                    || returnedState == null || !expected.equals(returnedState)
                    || age < 0 || age > 10 * 60 * 1000L) {
                clearPending();
                status("Spotify rechazó la sesión: reintenta la vinculación");
                return;
            }
            clearPending();
            worker.execute(() -> {
                try {
                    String body = "grant_type=authorization_code"
                            + "&client_id=" + enc(prefs.getString("client_id", ""))
                            + "&redirect_uri=" + enc(REDIRECT_URI)
                            + "&code=" + enc(code)
                            + "&code_verifier=" + enc(verifier);
                    ApiResponse response = request("POST", TOKEN, null, body);
                    if (response.code < 200 || response.code >= 300) {
                        status("Spotify rechazó la autorización (HTTP " + response.code + "). Verifica Client ID y Redirect URI");
                        return;
                    }
                    JSONObject token = new JSONObject(response.body);
                    saveTokens(token, false);
                    status("Spotify conectado. Abre Spotify y comienza a reproducir");
                    refreshPlayback(true);
                } catch (Exception ex) {
                    status("No fue posible completar Spotify. Revisa internet y credenciales");
                }
            });
        } catch (Exception ex) {
            clearPending();
            status("No se pudo recuperar la autorización. Reintenta la vinculación");
        }
    }

    private void clearPending() {
        prefs.edit().remove("pkce_verifier").remove("pkce_state").remove("pkce_time").apply();
    }

    private String enc(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    private void saveTokens(JSONObject response, boolean refresh) throws Exception {
        String newToken = response.optString("access_token", "");
        if (newToken.isEmpty()) throw new SecurityException("Missing access token");
        accessToken = newToken;
        tokenExpiry = System.currentTimeMillis() +
                Math.max(60, response.optInt("expires_in", 3600)) * 1000L;
        String newRefresh = response.optString("refresh_token", "");
        if (!newRefresh.isEmpty()) {
            prefs.edit().putString("refresh_encrypted", protect(newRefresh)).apply();
        } else if (!refresh && prefs.getString("refresh_encrypted", "").isEmpty()) {
            throw new SecurityException("Missing refresh token");
        }
    }

    private String token() throws Exception {
        if (!accessToken.isEmpty() && System.currentTimeMillis() + 30000 < tokenExpiry)
            return accessToken;
        String encrypted = prefs.getString("refresh_encrypted", "");
        if (encrypted.isEmpty()) return "";
        String refresh = unprotect(encrypted);
        String body = "grant_type=refresh_token"
                + "&client_id=" + enc(prefs.getString("client_id", ""))
                + "&refresh_token=" + enc(refresh);
        ApiResponse response = request("POST", TOKEN, null, body);
        if (response.code != 200) {
            if (response.code == 400 || response.code == 401) {
                accessToken = "";
                tokenExpiry = 0;
                prefs.edit().remove("refresh_encrypted").apply();
                status("Sesión caducada. Pulsa Conectar Spotify nuevamente");
                return "";
            }
            throw new java.io.IOException("HTTP " + response.code);
        }
        saveTokens(new JSONObject(response.body), true);
        return accessToken;
    }

    private static final class ApiResponse {
        final int code;
        final String body;
        final int retryAfter;
        ApiResponse(int code, String body, int retryAfter) {
            this.code = code;
            this.body = body;
            this.retryAfter = retryAfter;
        }
    }

    private ApiResponse request(String method, String address, String bearer, String form) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(address).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer " + bearer);
            if (form != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", form.startsWith("{")?"application/json":"application/x-www-form-urlencoded");
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(form.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = conn.getResponseCode();
            String retry = conn.getHeaderField("Retry-After");
            int retryAfter = 30;
            try { if (retry != null) retryAfter = Integer.parseInt(retry); }
            catch (NumberFormatException ignored) { }
            String response = "";
            InputStream stream = status < 400 ? conn.getInputStream() : conn.getErrorStream();
            if (stream != null) {
                try (InputStream in = stream;
                     ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    byte[] buff = new byte[2048];
                    int count;
                    while ((count = in.read(buff)) != -1) {
                        bytes.write(buff, 0, count);
                        if (bytes.size() > 1000000) throw new java.io.IOException("Respuesta grande");
                    }
                    response = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                }
            }
            return new ApiResponse(status, response, retryAfter);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private ApiResponse spotifyRequest(String verb, String url) throws Exception {
        return spotifyRequest(verb,url,null);
    }
    private ApiResponse spotifyRequest(String verb, String url,String body) throws Exception {
        return spotifyRequest(verb,url,body,()->true);
    }
    private static void ensureCurrent(java.util.function.BooleanSupplier allowed){if(!allowed.getAsBoolean())throw new java.util.concurrent.CancellationException("expired");}
    private ApiResponse spotifyRequest(String verb,String url,String body,java.util.function.BooleanSupplier allowed)throws Exception{
        ensureCurrent(allowed);String bearer = token();ensureCurrent(allowed);
        if (bearer.isEmpty()) return new ApiResponse(401, "", 0);
        ApiResponse result = request(verb, url, bearer, body);
        if (result.code == 401) {
            accessToken = "";
            ensureCurrent(allowed);bearer = token();ensureCurrent(allowed);
            if (!bearer.isEmpty()) result = request(verb, url, bearer, body);
        }
        if (result.code == 429) {
            waitUntil = System.currentTimeMillis() + Math.max(30, result.retryAfter) * 1000L;
        }
        return result;
    }

    // Startup playback targets only the device explicitly selected by the owner.
    private volatile boolean startupBusy=false;
    private volatile JSONArray knownStartupDevices=new JSONArray();
    private void startupState(String msg,JSONArray devices){
        startupLastStatus=msg;
        JSONObject o=new JSONObject();
        try{
            o.put("message",msg);o.put("selected",prefs.getString("startup_device",""));
            o.put("selectedName",prefs.getString("startup_device_name",""));
            if(devices!=null)o.put("devices",devices);
        }catch(Exception ignored){}
        emit("rushStartupSpotifyState",o);
    }
    void reportAutomaticStartup(String message){startupState(message,null);}
    void startupUiReady(){startupState(!startupLastStatus.isEmpty()?startupLastStatus:prefs.getString("startup_device","").isEmpty()?"Selecciona el dispositivo Spotify del vehículo.":"Destino Spotify: "+prefs.getString("startup_device_name",""),knownStartupDevices);}
    private JSONArray availableStartupDevices() throws Exception{return availableStartupDevices(()->true);}
    private JSONArray availableStartupDevices(java.util.function.BooleanSupplier allowed)throws Exception{
        ApiResponse r=spotifyRequest("GET",PLAYER+"/devices",null,allowed);
        if(r.code!=200)throw new java.io.IOException("Spotify dispositivos HTTP "+r.code);
        JSONArray raw=new JSONObject(r.body).optJSONArray("devices"), result=new JSONArray();
        if(raw!=null)for(int i=0;i<raw.length();i++){
            JSONObject v=raw.optJSONObject(i);
            if(v==null||v.optBoolean("is_restricted")||v.isNull("id"))continue;
            String id=v.optString("id","");
            if(id.isEmpty()||id.length()>256)continue;
            JSONObject device=new JSONObject();device.put("id",id);device.put("name",v.optString("name","Spotify"));result.put(device);
        }
        knownStartupDevices=result;return result;
    }
    void listStartupDevices(){
        if(destroyed)return;
        worker.execute(()->{
            try{startupState("Selecciona únicamente tu Carlinkit o el teléfono conectado al vehículo.",availableStartupDevices());}
            catch(Exception e){startupState("No se pudieron listar dispositivos. Vincula Spotify y abre el reproductor.",null);}
        });
    }
    void selectStartupDevice(String id){
        if(id==null)return;cancelStartup();
        if(id.isEmpty()){prefs.edit().remove("startup_device").remove("startup_device_name").commit();startupUiReady();return;}
        JSONArray list=knownStartupDevices;
        for(int i=0;i<list.length();i++){
            JSONObject v=list.optJSONObject(i);
            if(v!=null&&id.equals(v.optString("id"))){
                boolean saved=prefs.edit().putString("startup_device",id).putString("startup_device_name",v.optString("name")).commit();
                startupState(saved?"Dispositivo guardado.":"No se pudo guardar el dispositivo.",list);return;
            }
        }
        startupState("Actualiza la lista y elige un dispositivo disponible.",null);
    }
    private volatile int startupGeneration=0,voiceFavoriteGeneration=-1;
    private volatile String startupLastStatus="";
    String startupHealth(){return startupBusy?"Consultando Spotify":startupLastStatus.isEmpty()?"Sin prueba de arranque":startupLastStatus;}
    void cancelStartup(){startupGeneration++;startupDeadline=0;voiceFavoriteGeneration=-1;}
    private void beginStartup(boolean automatic){cancelStartup();startupDeadline=android.os.SystemClock.elapsedRealtime()+120000L;int generation=startupGeneration;if(automatic){startupState("Esperando a que Spotify esté disponible…",null);main.postDelayed(()->playRandomTopAtStart(generation,0,true),2500L);}else playRandomTopAtStart(generation,0,false);}
    void playRandomTopAtStart(){beginStartup(false);}
    void voiceFavorite(){cancelVoice();cancelStartup();int generation=startupGeneration;final int ticket=voiceGeneration.get();voiceFavoriteGeneration=generation;startupDeadline=android.os.SystemClock.elapsedRealtime()+8000L;main.postDelayed(()->{if(voiceFavoriteGeneration==generation&&startupGeneration==generation){cancelStartup();emitVoice(ticket,"Spotify: la orden de favoritas venció o no pudo confirmarse.");}},8000L);playRandomTopAtStart(generation,0,false);}
    void playAutomaticStartup(boolean wake){beginStartup(true);}
    private boolean startupCurrent(int generation){return !destroyed&&generation==startupGeneration&&startupDeadline>0&&android.os.SystemClock.elapsedRealtime()<startupDeadline;}
    private void retryStartup(int generation,int attempt,boolean wake,String reason){
        if(!startupCurrent(generation))return;
        if(attempt>=6){startupState(reason+" · reintentos agotados",null);return;}
        long delay=Math.max(4000L*(attempt+1),waitUntil-System.currentTimeMillis());
        if(delay>90000L||android.os.SystemClock.elapsedRealtime()+delay>=startupDeadline){startupState(reason+" · límite temporal, prueba manualmente",null);return;}
        startupState(reason+" · nuevo intento automático",null);
        main.postDelayed(()->playRandomTopAtStart(generation,attempt+1,wake),delay);
    }
    private void playRandomTopAtStart(int generation,int attempt,boolean wake){
        if(!startupCurrent(generation))return;
        if(startupBusy){retryStartup(generation,attempt,wake,"Spotify ocupado");return;}
        String target=prefs.getString("startup_device","");
        if(target.isEmpty()||prefs.getString("refresh_encrypted","").isEmpty()){startupState("Vincula Spotify y selecciona un dispositivo del vehículo.",null);return;}
        if(System.currentTimeMillis()<waitUntil){retryStartup(generation,attempt,wake,"Spotify limitó temporalmente las consultas");return;}
        startupBusy=true;final int voiceTicket=voiceGeneration.get();
        worker.execute(()->{
            boolean sentPlay=false;
            try{
                if(!startupCurrent(generation))return;
                JSONArray devices=availableStartupDevices(()->startupCurrent(generation));boolean present=false;
                for(int i=0;i<devices.length();i++)if(target.equals(devices.getJSONObject(i).optString("id")))present=true;
                if(!present){retryStartup(generation,attempt,wake,"Dispositivo Spotify todavía no disponible");return;}
                if(wake&&!automaticPlaybackAllowed(target,generation,attempt))return;
                ApiResponse r=spotifyRequest("GET","https://api.spotify.com/v1/me/top/tracks?time_range=medium_term&limit=20",null,()->startupCurrent(generation));
                if(r.code==403||r.code==401){startupState("Autoriza nuevamente Spotify para leer tus canciones favoritas (user-top-read).",null);return;}
                if(r.code!=200){if(r.code==429||r.code>=500)retryStartup(generation,attempt,wake,"Favoritos Spotify HTTP "+r.code);else startupState("No se pudieron consultar favoritos (HTTP "+r.code+").",null);return;}
                JSONArray items=new JSONObject(r.body).optJSONArray("items");
                java.util.ArrayList<String> tracks=new java.util.ArrayList<>();
                String previous=prefs.getString("startup_last_track","");
                if(items!=null)for(int i=0;i<items.length();i++){
                    JSONObject item=items.optJSONObject(i);if(item==null||item.optBoolean("is_local")||!item.optBoolean("is_playable",true))continue;
                    String uri=item.optString("uri");
                    if(uri.matches("spotify:track:[A-Za-z0-9]{22}")&&!tracks.contains(uri))tracks.add(uri);
                }
                if(tracks.size()>1)tracks.remove(previous);
                if(tracks.isEmpty()){startupState("Spotify no devolvió canciones favoritas reproducibles.",null);return;}
                java.util.Collections.shuffle(tracks,random);
                JSONObject body=new JSONObject();body.put("uris",new JSONArray(tracks));body.put("position_ms",0);
                // Do not transfer to an unspecified active speaker, and do not retry a successful playback.
                if(wake&&!automaticPlaybackAllowed(target,generation,attempt))return;
                if(!startupCurrent(generation)||!target.equals(prefs.getString("startup_device","")))return;
                sentPlay=true;
                ApiResponse play=spotifyRequest("PUT",PLAYER+"/play?device_id="+enc(target),body.toString(),()->startupCurrent(generation)&&target.equals(prefs.getString("startup_device","")));
                if(play.code==204||play.code==202){
                    if(voiceFavoriteGeneration==generation&&startupCurrent(generation)){voiceFavoriteGeneration=-1;emitVoice(voiceTicket,"Spotify aceptó la solicitud de favoritas; reproducción aún no verificada.");}
                    prefs.edit().putString("startup_last_track",tracks.get(0)).commit();
                    startupState("Spotify aceptó una selección aleatoria de tus favoritas para "+prefs.getString("startup_device_name","el vehículo")+".",null);
                    main.postDelayed(()->refreshPlayback(true),900);
                }else startupState("Spotify no inició la música (HTTP "+play.code+"). Comprueba Premium y el dispositivo elegido.",null);
            }catch(Exception e){if(!sentPlay)retryStartup(generation,attempt,wake,"Spotify sin conexión");else startupState("Resultado de reproducción no confirmado; no se repetirá automáticamente.",null);}
            finally{startupBusy=false;}
        });
    }

    private boolean automaticPlaybackAllowed(String target,int generation,int attempt)throws Exception{
        if(!startupCurrent(generation))return false;
        ApiResponse playing=spotifyRequest("GET",PLAYER);
        if(playing.code==204)return true;
        if(playing.code!=200){retryStartup(generation,attempt,true,"No se pudo verificar reproducción actual");return false;}
        JSONObject state=new JSONObject(playing.body);JSONObject device=state.optJSONObject("device");
        String decision=RushMediaStartup.playbackDecision(state.optBoolean("is_playing"),device==null?"":device.optString("id"),target);
        if("target".equals(decision)){startupState("Spotify ya reproduce en el vehículo; se conserva la canción.",null);return false;}
        if("other".equals(decision)){startupState("Spotify reproduce en otro dispositivo; no se interrumpe.",null);return false;}
        return true;
    }
    void refreshPlayback(boolean userRequested) {
        if (prefs.getString("refresh_encrypted", "").isEmpty()) {
            if (userRequested) status("Conecta Spotify en Ajustes de música");
            return;
        }
        if (System.currentTimeMillis() < waitUntil) {
            if (userRequested) status("Límite temporal de Spotify. Espera antes de actualizar");
            return;
        }
        if (!userRequested && System.currentTimeMillis() - lastPollAt < 14000L) return;
        if(destroyed||!playbackPollBusy.compareAndSet(false,true))return;
        lastPollAt = System.currentTimeMillis();
        worker.execute(() -> {
            try {
                ApiResponse response = spotifyRequest("GET", PLAYER);
                JSONObject state = new JSONObject();
                state.put("connected", true);
                if (response.code == 204 || response.code == 404) {
                    state.put("hasData", false);
                    state.put("message", "Inicia la reproducción en Spotify");
                    emit("rushSpotifyApiPlayback", state);
                    return;
                }
                if (response.code == 403) {
                    status("Spotify requiere Premium y permisos para leer la reproducción");
                    return;
                }
                if (response.code == 429) {
                    status("Spotify limitó las consultas. Se reintentará más tarde");
                    return;
                }
                if (response.code != 200) {
                    status("No se pudo consultar Spotify (HTTP " + response.code + ")");
                    return;
                }
                JSONObject data = new JSONObject(response.body);
                JSONObject item = data.optJSONObject("item");
                if (item == null) {
                    state.put("hasData", false);
                } else {
                    state.put("hasData", true);
                    state.put("track", item.optString("name", "Sin título"));
                    JSONArray artists = item.optJSONArray("artists");
                    String artist = "";
                    if (artists != null) {
                        for (int i = 0; i < artists.length(); i++) {
                            JSONObject a = artists.optJSONObject(i);
                            if (a != null) artist += (artist.isEmpty() ? "" : ", ") + a.optString("name", "");
                        }
                    }
                    if (artist.isEmpty()) artist = item.optString("publisher", "");
                    state.put("artist", artist);
                    state.put("duration", item.optLong("duration_ms", 0));
                    state.put("position", data.optLong("progress_ms", 0));
                    state.put("album", item.optJSONObject("album") == null
                            ? "" : item.optJSONObject("album").optString("name", ""));
                    JSONObject album = item.optJSONObject("album");
                    if (album != null) {
                        JSONArray images = album.optJSONArray("images");
                        JSONObject image = images == null ? null : images.optJSONObject(0);
                        if (image != null) {
                            String cover = image.optString("url", "");
                            if (cover.startsWith("https://i.scdn.co/")
                                    || cover.startsWith("https://mosaic.scdn.co/")) state.put("cover", cover);
                        }
                    }
                }
                lastPlaying = data.optBoolean("is_playing", false);
                state.put("playing", lastPlaying);
                JSONObject device = data.optJSONObject("device");
                state.put("device", device == null ? "" : device.optString("name", ""));
                state.put("source", "api");
                state.put("app", "Spotify");
                state.put("package", "com.spotify.music");
                emit("rushSpotifyApiPlayback", state);
            } catch (Exception ex) {
                status("Error de conexión Spotify. Comprueba internet");
            } finally {playbackPollBusy.set(false);}
        });
    }

    String localClientId(){return prefs.getString("client_id","");}
    void localFavoritePlayed(String uri){if(uri.matches("spotify:track:[A-Za-z0-9]{22}"))prefs.edit().putString("startup_last_track",uri).apply();}
    void localFavorite(java.util.function.Consumer<String> callback){
        if(destroyed||prefs.getString("refresh_encrypted","").isEmpty()){callback.accept("");return;}
        worker.execute(()->{
            String selected="";
            try{
                ApiResponse response=spotifyRequest("GET","https://api.spotify.com/v1/me/top/tracks?time_range=medium_term&limit=20");
                if(response.code==200){
                    JSONArray items=new JSONObject(response.body).optJSONArray("items");java.util.ArrayList<String> tracks=new java.util.ArrayList<>();
                    if(items!=null)for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item==null||item.optBoolean("is_local")||!item.optBoolean("is_playable",true))continue;String uri=item.optString("uri");if(uri.matches("spotify:track:[A-Za-z0-9]{22}")&&!tracks.contains(uri))tracks.add(uri);}
                    if(tracks.size()>1)tracks.remove(prefs.getString("startup_last_track",""));
                    if(!tracks.isEmpty())selected=tracks.get(random.nextInt(tracks.size()));
                }
            }catch(Exception ignored){}
            String value=selected;main.post(()->{if(!destroyed)callback.accept(value);});
        });
    }
    boolean voiceTargetConfigured(){return !prefs.getString("startup_device","").isEmpty()&&!prefs.getString("refresh_encrypted","").isEmpty();}
    private final java.util.concurrent.atomic.AtomicInteger voiceGeneration=new java.util.concurrent.atomic.AtomicInteger();
    void cancelVoice(){voiceGeneration.incrementAndGet();if(voiceFavoriteGeneration==startupGeneration)cancelStartup();}
    private boolean validVoice(int ticket,long deadline){return !destroyed&&voiceGeneration.get()==ticket&&android.os.SystemClock.elapsedRealtime()<deadline;}
    private void emitVoice(int ticket,String message){main.post(()->{if(!destroyed&&voiceGeneration.get()==ticket)emitVoice(message,ticket);});}
    void voiceCommand(String command){
        cancelStartup();final int ticket=voiceGeneration.incrementAndGet();final long deadline=android.os.SystemClock.elapsedRealtime()+8000;
        String device=prefs.getString("startup_device","");
        if(device.isEmpty()||prefs.getString("refresh_encrypted","").isEmpty()){
            emitVoice("Selecciona el dispositivo Spotify del vehículo en Smart Start.");return;
        }
        if(!("play".equals(command)||"pause".equals(command)||"next".equals(command)||"previous".equals(command)))return;
        if(System.currentTimeMillis()<waitUntil){emitVoice("Spotify limitó temporalmente las solicitudes.");return;}
        worker.execute(()->{
            try{
                if(!validVoice(ticket,deadline)){emitVoice(ticket,"Spotify: orden de voz vencida.");return;}if(!device.equals(prefs.getString("startup_device","")))return;
                JSONArray devices=availableStartupDevices(()->validVoice(ticket,deadline));boolean present=false;
                for(int i=0;i<devices.length();i++)if(device.equals(devices.getJSONObject(i).optString("id")))present=true;
                if(!validVoice(ticket,deadline)){emitVoice(ticket,"Spotify: orden de voz vencida.");return;}
                if(!present){emitVoice(ticket,"Dispositivo Spotify del vehículo no disponible.");return;}
                String verb=("next".equals(command)||"previous".equals(command))?"POST":"PUT";
                ApiResponse result=spotifyRequest(verb,PLAYER+"/"+command+"?device_id="+enc(device),null,()->validVoice(ticket,deadline)&&device.equals(prefs.getString("startup_device","")));
                if(result.code==204||result.code==202){emitVoice(ticket,"Spotify aceptó la solicitud; el cambio aún no está verificado.");main.postDelayed(()->refreshPlayback(true),750);}
                else emitVoice(ticket,"Spotify no ejecutó el comando (HTTP "+result.code+").");
            }catch(java.util.concurrent.CancellationException ex){emitVoice(ticket,"Spotify: orden de voz vencida o cancelada.");}catch(Exception ex){emitVoice(ticket,"No se pudo confirmar el comando Spotify.");}
        });
    }
    boolean voiceResultCurrent(int ticket){return !destroyed&&voiceGeneration.get()==ticket;}
    private void emitVoice(String message){emitVoice(message,voiceGeneration.get());}
    private void emitVoice(String message,int ticket){
        JSONObject o=new JSONObject();try{o.put("message",message);o.put("ticket",ticket);}catch(Exception ignored){}
        emit("rushVoiceSpotifyResult",o);
    }
    void command(String command) {
        cancelVoice();cancelStartup();
        if (prefs.getString("refresh_encrypted", "").isEmpty()) {
            status("Primero vincula Spotify para activar los controles");
            return;
        }
        if (System.currentTimeMillis() < waitUntil) {
            status("Spotify limitó las solicitudes. Prueba más tarde");
            return;
        }
        String verb;
        String target;
        switch (command) {
            case "toggle":
                verb = "PUT";
                target = lastPlaying ? "/pause" : "/play";
                break;
            case "next":
                verb = "POST";
                target = "/next";
                break;
            case "previous":
                verb = "POST";
                target = "/previous";
                break;
            default: return;
        }
        worker.execute(() -> {
            try {
                ApiResponse r = spotifyRequest(verb, PLAYER + target);
                if (r.code == 204 || r.code == 202) {
                    lastPollAt = 0;
                    main.postDelayed(() -> refreshPlayback(true), 750);
                } else if (r.code == 403) {
                    status("Spotify Premium es necesario para controlar reproducción");
                } else if (r.code == 404) {
                    status("Abre Spotify en el TBox y activa un dispositivo de reproducción");
                } else {
                    status("Spotify no pudo ejecutar comando (HTTP " + r.code + ")");
                }
            } catch (Exception ex) { status("No se pudo comunicar con Spotify"); }
        });
    }

    void seek(long ms) {
        cancelStartup();
        if (ms < 0 || ms > 86400000L) return;
        if (prefs.getString("refresh_encrypted", "").isEmpty()) return;
        worker.execute(() -> {
            try {
                ApiResponse r = spotifyRequest("PUT", PLAYER + "/seek?position_ms=" + ms);
                if (r.code == 204) {
                    lastPollAt = 0;
                    main.postDelayed(() -> refreshPlayback(true), 700);
                } else status("No se pudo cambiar la posición (HTTP " + r.code + ")");
            } catch (Exception ex) { status("No se pudo avanzar la canción"); }
        });
    }

    void disconnect() {
        cancelStartup();
        accessToken = "";
        tokenExpiry = 0L;
        lastPlaying = false;
        prefs.edit().remove("startup_device").remove("startup_device_name").remove("startup_last_track").commit();
        startupUiReady();
        prefs.edit().remove("refresh_encrypted").remove("pkce_verifier")
                .remove("pkce_state").remove("pkce_time").apply();
        JSONObject empty = new JSONObject();
        try { empty.put("connected", false); empty.put("hasData", false); }
        catch (Exception ignored) { }
        emit("rushSpotifyApiPlayback", empty);
        status("Spotify desconectado; controles multimedia Android siguen disponibles");
    }
}
