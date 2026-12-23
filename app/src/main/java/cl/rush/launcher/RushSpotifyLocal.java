package cl.rush.launcher;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import com.spotify.android.appremote.api.ConnectionParams;
import com.spotify.android.appremote.api.Connector;
import com.spotify.android.appremote.api.SpotifyAppRemote;
import com.spotify.protocol.client.CallResult;
import com.spotify.protocol.types.Empty;
import java.util.function.Consumer;

/** Spotify's official local app connection. No Connect device ID is used. */
final class RushSpotifyLocal {
    private final Activity activity;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final SpotifyConnectClient web;
    private final Consumer<String> status;
    private final Consumer<org.json.JSONObject> metadata;
    private int metadataTicket;
    private String coverTrack="",coverData="";
    private boolean coverPending=false;
    private long coverRetryAt=0;
    private final Runnable metadataPoll=this::pollMetadata;
    private SpotifyAppRemote remote;
    private boolean connecting,closed,foreground;
    private boolean autoStartup,openedForStartup,transferLocal,autoCommandSent;
    private Runnable autoRetry;
    private String lastRememberedTrack="";
    private java.util.function.BooleanSupplier coldOpen;
    private String startupFallback="";
    private long autoDeadline;
    private final Runnable autoExpiry=this::expireAuto;
    private void expireAuto(){if(autoStartup){show("Spotify: no se confirmó el arranque dentro del plazo. Comprueba autorización y conexión.");Runnable retry=retryableAuto();cancelPlayback();if(!foreground)disconnect();if(retry!=null)retry.run();}}
    private Runnable retryableAuto(){return autoStartup&&!autoCommandSent?autoRetry:null;}
    private void rememberTrack(String uri){String track=RushSpotifyBootPolicy.cachedTrack(uri);if(!track.isEmpty()&&!track.equals(lastRememberedTrack)){lastRememberedTrack=track;activity.getSharedPreferences("rush_startup_v1",0).edit().putString("spotifyLastTrack",track).apply();}}
    private boolean autoWindow(){return autoStartup&&now()<autoDeadline;}
    private boolean current(SpotifyAppRemote r,int op){return !closed&&op==operation&&ready()&&remote==r&&(voiceOp!=op||voiceDispatched||now()<voiceDeadline);}
    private void finishAuto(){autoStartup=false;openedForStartup=false;autoCommandSent=false;autoRetry=null;coldOpen=null;h.removeCallbacks(autoExpiry);if(!foreground){h.removeCallbacks(backgroundClose);h.postDelayed(backgroundClose,1000);}}
    private int generation,operation,voiceOp=-1;
    private long voiceDeadline;
    private boolean voiceDispatched;
    private Consumer<String> voiceFeedback;
    private final Runnable voiceExpiry=this::expireVoice;
    private void expireVoice(){
        if(voiceOp==operation&&!voiceDispatched){Consumer<String> reply=voiceFeedback;cancelVoice();if(reply!=null)reply.accept("Spotify: orden de voz vencida; repítela.");}
        else if(voiceOp==operation){finishVoice("Spotify: solicitud enviada, sin confirmación de estado.");}
    }
    void cancelVoice(){if(voiceOp==operation){operation++;pending.clear();h.removeCallbacks(reconnect);manualInFlight=false;h.removeCallbacks(manualExpiry);}voiceOp=-1;voiceFeedback=null;voiceDispatched=false;h.removeCallbacks(voiceExpiry);}
    private void beginVoice(Consumer<String> reply,int op){voiceOp=op;voiceDeadline=now()+8000;voiceDispatched=false;voiceFeedback=reply;h.removeCallbacks(voiceExpiry);h.postDelayed(voiceExpiry,8000);}
    private void finishVoice(String msg){if(voiceOp!=operation)return;Consumer<String> reply=voiceFeedback;cancelVoice();if(reply!=null)reply.accept(msg);}
    private void dispatchedVoice(int op){if(voiceOp==op){voiceDispatched=true;h.removeCallbacks(voiceExpiry);h.postDelayed(voiceExpiry,12000);}}

    private Runnable timeout;
    private boolean authorizing;
    private boolean manualInFlight;
    private final Runnable manualExpiry=this::expireManual;
    private void expireManual(){manualInFlight=false;}
    private void markManual(){manualInFlight=true;h.removeCallbacks(manualExpiry);h.postDelayed(manualExpiry,45000);}
    private Runnable authorizedAction;
    private final RushPendingAction<Runnable> pending=new RushPendingAction<>();
    private long now(){return android.os.SystemClock.elapsedRealtime();}
    private final Runnable reconnect=()->pump();
    private final Runnable backgroundClose=this::closeWhenIdle;
    private void closeWhenIdle(){if(foreground||closed)return;if(autoWindow()||connecting||pending.pending(now())){h.postDelayed(backgroundClose,5000);return;}disconnect();}
    RushSpotifyLocal(Activity a,SpotifyConnectClient web,Consumer<String> status,Consumer<org.json.JSONObject> metadata){activity=a;this.web=web;this.status=status;this.metadata=metadata;}
    boolean enabled(){return activity.getSharedPreferences("rush_startup_v1",0).getBoolean("spotifyLocal",false);}
    private void show(String s){if(!closed)status.accept(s);}
    boolean ready(){return remote!=null&&remote.isConnected();}
    void foreground(boolean value){if(foreground==value)return;foreground=value;h.removeCallbacks(backgroundClose);if(value){pump();if(ready())refreshMetadata();}else{h.removeCallbacks(metadataPoll);metadataTicket++;h.postDelayed(backgroundClose,45000);}}
    void refreshMetadata(){if(closed||!foreground||!enabled())return;if(ready())pollMetadata();else if(!connecting)connect(false,null);}
    private void pollMetadata(){
        h.removeCallbacks(metadataPoll);if(closed||!foreground||!enabled()||!ready())return;
        final SpotifyAppRemote r=remote;final int ticket=++metadataTicket;
        try{r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
            if(closed||!foreground||!enabled()||remote!=r||ticket!=metadataTicket||!r.isConnected())return;
            try{org.json.JSONObject data=new org.json.JSONObject();data.put("hasData",state.track!=null);data.put("playing",state.track!=null&&!state.isPaused);data.put("app","Spotify Local");data.put("source","local");data.put("package","com.spotify.music");data.put("updatedAt",System.currentTimeMillis());data.put("position",Math.max(0L,state.playbackPosition));
                if(state.track!=null){if(!state.isPaused)rememberTrack(state.track.uri);data.put("track",state.track.name);data.put("trackUri",state.track.uri);data.put("duration",Math.max(0L,state.track.duration));data.put("artist",state.track.artist==null?"":state.track.artist.name);
                    String trackUri=state.track.uri==null?"":state.track.uri;
                    if(!trackUri.equals(coverTrack)){coverTrack=trackUri;coverData="";coverPending=false;coverRetryAt=0;}
                    if(!coverData.isEmpty())data.put("cover",coverData);
                    else if(state.track.imageUri!=null&&!coverPending&&now()>=coverRetryAt){
                        coverPending=true;coverRetryAt=now()+15000;
                        try{r.getImagesApi().getImage(state.track.imageUri).setResultCallback(bitmap->h.post(()->{
                            if(closed||remote!=r||!trackUri.equals(coverTrack))return;
                            coverPending=false;coverData=RushSpotifySession.bitmapData(bitmap);
                            if(foreground&&!coverData.isEmpty())pollMetadata();
                        })).setErrorCallback(error->h.post(()->{if(trackUri.equals(coverTrack))coverPending=false;}));}
                        catch(RuntimeException ignored){coverPending=false;}
                    }
                }
                metadata.accept(data);
            }catch(Exception ignored){}
        })).setErrorCallback(error->{});}catch(RuntimeException ignored){}
        h.postDelayed(metadataPoll,5000L);
    }
    void authorize(Runnable after){disconnect();connect(true,()->{activity.getSharedPreferences("rush_startup_v1",0).edit().putBoolean("spotifyLocal",true).apply();show("Spotify Local autorizado. No necesita dispositivo Connect.");if(after!=null)after.run();});}
    void authorize(){authorize(null);}
    void disable(){activity.getSharedPreferences("rush_startup_v1",0).edit().putBoolean("spotifyLocal",false).apply();disconnect();show("Spotify Local desactivado.");}
    void cancelPlayback(){cancelVoice();operation++;pending.clear();h.removeCallbacks(reconnect);h.removeCallbacks(manualExpiry);manualInFlight=false;finishAuto();}
    private void submit(boolean automatic,Runnable task){if(closed||!enabled())return;if(pending.offer(task,automatic,now(),voiceOp==operation?Math.max(1,voiceDeadline-now()):automatic?90000L:45000L))pump();}
    private void pump(){if(closed||connecting||!pending.pending(now()))return;if(ready()){Runnable task=pending.take(now());if(task!=null)task.run();return;}if(!foreground&&!(autoWindow()&&openedForStartup)){show("Spotify Local pendiente hasta volver a Rush.");return;}connect(false,null);}
    private void failed(String message){
        boolean auth=authorizing;connecting=false;authorizing=false;authorizedAction=null;if(timeout!=null)h.removeCallbacks(timeout);generation++;show(message);
        if(!auth&&autoWindow()&&pending.pending(now())&&foreground&&!openedForStartup&&coldOpen!=null){try{openedForStartup=coldOpen.getAsBoolean();}catch(RuntimeException ignored){}if(openedForStartup)show("Spotify: aplicación abierta, esperando reproductor local.");}
        if(pending.retry(now())){h.removeCallbacks(reconnect);h.postDelayed(reconnect,openedForStartup?5000:2500);}else{pending.clear();if(autoStartup){show("Spotify: conexión local no conseguida. Autoriza Spotify Local y verifica internet.");Runnable retry=retryableAuto();finishAuto();if(retry!=null)retry.run();}}
    }
    private void connect(boolean auth,Runnable readyAction){
        if(closed)return;
        String id=web.localClientId();
        if(!id.matches("[A-Za-z0-9]{32}")){pending.clear();finishAuto();show("Guarda primero el Client ID en Música.");return;}
        if(ready()){if(readyAction!=null)readyAction.run();else pump();return;}
        if(!foreground&&(auth||!autoWindow()||!openedForStartup)){show("Abre Rush para conectar Spotify Local.");return;}
        if(connecting)return;
        // Release a disconnected remote before starting a new connection attempt.
        SpotifyAppRemote stale=remote;remote=null;if(stale!=null)try{SpotifyAppRemote.disconnect(stale);}catch(RuntimeException ignored){}
        if(!SpotifyAppRemote.isSpotifyInstalled(activity)){pending.clear();finishAuto();show("Instala Spotify oficial en Carlinkit.");return;}
        connecting=true;authorizing=auth;authorizedAction=readyAction;int ticket=++generation;show(auth?"Autoriza Rush en Spotify…":"Conectando Spotify Local…");
        timeout=()->{if(ticket==generation&&connecting)failed("Spotify Local sin respuesta. Reintentando si procede.");};
        h.postDelayed(timeout,auth?60000:10000);
        try{
            ConnectionParams params=new ConnectionParams.Builder(id).setRedirectUri(SpotifyConnectClient.REDIRECT_URI).showAuthView(auth).build();
            SpotifyAppRemote.connect(activity,params,new Connector.ConnectionListener(){
                public void onConnected(SpotifyAppRemote result){h.post(()->{
                    if(closed||ticket!=generation){SpotifyAppRemote.disconnect(result);return;}
                    connecting=false;authorizing=false;h.removeCallbacks(timeout);remote=result;Runnable callback=authorizedAction;authorizedAction=null;show("Spotify Local conectado.");if(callback!=null)callback.run();pump();if(foreground&&ready())pollMetadata();
                });}
                public void onFailure(Throwable error){h.post(()->{
                    if(closed||ticket!=generation)return;failed("Spotify Local: "+error.getClass().getSimpleName()+". Revisa autorización, Client ID y SHA-1.");
                });}
            });
        }catch(RuntimeException ex){failed("No se pudo conectar Spotify Local.");}
    }
    void startAutomatic(java.util.function.BooleanSupplier open,boolean transfer,String fallback,Runnable onRetry){
        if(!enabled()||manualInFlight||autoWindow()||(pending.pending(now())&&!pending.automatic()))return;
        autoStartup=true;openedForStartup=false;autoCommandSent=false;autoRetry=onRetry;transferLocal=transfer;coldOpen=open;startupFallback=RushSpotifyBootPolicy.fallback(fallback);autoDeadline=now()+90000;
        h.removeCallbacks(autoExpiry);h.postDelayed(autoExpiry,90000);
        show("Spotify: iniciando conexión local automática.");start(true);
    }
    private void stopped(String msg){show(msg);finishAuto();if(voiceOp==operation)finishVoice(msg);}
    private void transientFailure(String msg){Runnable retry=retryableAuto();stopped(msg);if(retry!=null)retry.run();}
    void start(boolean automatic){startInternal(automatic,null);}
    void voiceStart(Consumer<String> reply){startInternal(false,reply);}
    private void startInternal(boolean automatic,Consumer<String> reply){
        if(!enabled()||(automatic&&(manualInFlight||pending.pending(now())&&!pending.automatic())))return;
        if(!automatic){cancelVoice();finishAuto();markManual();}
        final int op=++operation;if(reply!=null)beginVoice(reply,op);
        submit(automatic,()->{
            if(op!=operation||!ready())return;
            SpotifyAppRemote r=remote;
            if(automatic&&autoWindow()&&transferLocal){
                // App Remote normally controls the local Spotify instance without Connect.
                // Only use an explicitly enabled transfer when the player is not already active.
                try{r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
                    if(!current(r,op))return;
                    String track=state.track==null?"":state.track.uri;
                    if(RushSpotifyBootPolicy.playing(state.isPaused,track)){verifyPlayback(r,op,0,track,state.playbackPosition);return;}
                    show("Spotify: solicitando salida del Carlinkit.");
                    try{r.getConnectApi().connectSwitchToLocalDevice().setResultCallback(x->h.post(()->{if(current(r,op))h.postDelayed(()->chooseTrack(r,op,true),1000);}))
                        .setErrorCallback(e->h.post(()->{if(current(r,op)){show("Spotify: transferencia no disponible; intentando reproductor local.");chooseTrack(r,op,true);}}));}
                    catch(RuntimeException e){if(current(r,op))chooseTrack(r,op,true);}
                })).setErrorCallback(error->h.post(()->{if(current(r,op))chooseTrack(r,op,true);}));}
                catch(RuntimeException e){if(current(r,op))chooseTrack(r,op,true);}
            }else chooseTrack(r,op,automatic);
        });
    }
    private void chooseTrack(SpotifyAppRemote r,int op,boolean automatic){
        if(!current(r,op))return;
        r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
            if(!current(r,op))return;
            String track=state.track==null?"":state.track.uri;
            if(automatic&&RushSpotifyBootPolicy.playing(state.isPaused,track)){verifyPlayback(r,op,0,track,state.playbackPosition);return;}
            show("Spotify: buscando canción favorita.");
            final boolean[] selected={false};
            Consumer<String> choose=uri->h.post(()->{
                if(selected[0]||!current(r,op))return;selected[0]=true;
                String value=uri==null?"":uri;
                if(value.isEmpty()){android.content.SharedPreferences prefs=activity.getSharedPreferences("rush_startup_v1",0);value=RushSpotifyBootPolicy.selectFallback(automatic?startupFallback:prefs.getString("spotifyFallback",""),track,prefs.getString("spotifyLastTrack",""));}
                playSelected(r,op,automatic,value);
            });
            h.postDelayed(()->choose.accept(""),voiceOp==op?Math.max(0,Math.min(3500,voiceDeadline-now()-1500)):8000);
            web.localFavorite(choose);
        })).setErrorCallback(e->h.post(()->{if(current(r,op))transientFailure("Spotify: no pudo consultar reproductor local.");}));
    }
    private void playSelected(SpotifyAppRemote r,int op,boolean automatic,String uri){
        if(!current(r,op))return;
        r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
            if(!current(r,op))return;
            String track=state.track==null?"":state.track.uri;
            if(automatic&&RushSpotifyBootPolicy.playing(state.isPaused,track)){verifyPlayback(r,op,0,track,state.playbackPosition);return;}
            if(uri.isEmpty()&&track.isEmpty()){stopped("Spotify: no hay canción anterior ni favoritas accesibles. Configura una playlist de respaldo en Smart Start.");return;}
            show(uri.isEmpty()?"Spotify: reanudando última canción.":"Spotify: solicitando reproducción.");
            if(automatic&&autoStartup)autoCommandSent=true;dispatchedVoice(op);CallResult<Empty> call=uri.isEmpty()?r.getPlayerApi().resume():r.getPlayerApi().play(uri);
            call.setResultCallback(ok->h.post(()->{if(current(r,op)){if(!uri.isEmpty())web.localFavoritePlayed(uri);verifyPlayback(r,op,0,"",-1);}}))
                .setErrorCallback(e->h.post(()->{if(current(r,op))stopped("Spotify rechazó reproducción: "+e.getClass().getSimpleName()+".");}));
        })).setErrorCallback(e->h.post(()->{if(current(r,op))transientFailure("Spotify: estado no disponible antes de reproducir.");}));
    }
    private void verifyPlayback(SpotifyAppRemote r,int op,int attempt,String previous,long position){
        if(!current(r,op))return;
        if(attempt>=6){stopped("Spotify: solicitud enviada, pero no se confirmó avance de canción.");return;}
        h.postDelayed(()->{
            if(!current(r,op))return;
            r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
                if(!current(r,op))return;String uri=state.track==null?"":state.track.uri;
                boolean playing=RushSpotifyBootPolicy.playing(state.isPaused,uri);
                if(playing&&!previous.isEmpty()&&RushSpotifyBootPolicy.progress(previous,position,uri,state.playbackPosition)){
                    rememberTrack(uri);stopped("Spotify: reproducción confirmada por avance de canción.");return;
                }
                verifyPlayback(r,op,attempt+1,playing?uri:"",playing?state.playbackPosition:-1);
            })).setErrorCallback(e->h.post(()->{if(current(r,op))verifyPlayback(r,op,attempt+1,"",-1);}));
        },1500);
    }
    private void result(CallResult<Empty> call,String message){final int op=operation;final SpotifyAppRemote r=remote;call.setResultCallback(x->h.post(()->{if(current(r,op))show(message+" · solicitud aceptada por Spotify");})).setErrorCallback(e->h.post(()->{if(current(r,op))show("Spotify Local rechazó la orden: "+e.getClass().getSimpleName());}));}
    void command(String cmd){
        if(!enabled())return;cancelVoice();finishAuto();markManual();
        int op=++operation;
        submit(false,()->{
            if(op!=operation||!ready())return;
            switch(cmd){
                case "play":result(remote.getPlayerApi().resume(),"Spotify Local: reproducir");break;
                case "pause":result(remote.getPlayerApi().pause(),"Spotify Local: pausa");break;
                case "next":result(remote.getPlayerApi().skipNext(),"Spotify Local: siguiente");break;
                case "previous":result(remote.getPlayerApi().skipPrevious(),"Spotify Local: anterior");break;
                case "toggle":{SpotifyAppRemote r=remote;r.getPlayerApi().getPlayerState().setResultCallback(s->h.post(()->{if(current(r,op))result(s.isPaused?r.getPlayerApi().resume():r.getPlayerApi().pause(),"Spotify Local: control aplicado");})).setErrorCallback(e->h.post(()->{if(current(r,op))show("No se pudo consultar Spotify Local.");}));break;}
            }
        });
    }
    void voiceCommand(String cmd,Consumer<String> reply){
        if(!enabled())return;cancelVoice();finishAuto();markManual();int op=++operation;beginVoice(reply,op);
        submit(false,()->{
            SpotifyAppRemote r=remote;if(!current(r,op))return;
            r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
                if(!current(r,op))return;String before=state.track==null?"":state.track.uri;
                CallResult<Empty> call;
                switch(cmd){case "play":call=r.getPlayerApi().resume();break;case "pause":call=r.getPlayerApi().pause();break;case "next":call=r.getPlayerApi().skipNext();break;case "previous":call=r.getPlayerApi().skipPrevious();break;default:finishVoice("Spotify: orden no admitida.");return;}
                dispatchedVoice(op);
                call.setResultCallback(ok->h.post(()->{if(current(r,op))verifyVoice(r,op,cmd,before,0);})).setErrorCallback(e->h.post(()->{if(current(r,op))finishVoice("Spotify rechazó la orden de voz.");}));
            })).setErrorCallback(e->h.post(()->{if(current(r,op))finishVoice("Spotify: no se pudo consultar el reproductor antes de la orden.");}));
        });
    }
    private void verifyVoice(SpotifyAppRemote r,int op,String cmd,String before,int attempt){
        if(!current(r,op))return;if(attempt>=4){finishVoice("Spotify aceptó la solicitud, pero no se confirmó el cambio.");return;}
        h.postDelayed(()->{
            if(!current(r,op))return;
            r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
                if(!current(r,op))return;String uri=state.track==null?"":state.track.uri;
                boolean confirmed="play".equals(cmd)?!state.isPaused&&!uri.isEmpty():"pause".equals(cmd)?state.isPaused:!before.isEmpty()&&!uri.isEmpty()&&!before.equals(uri);
                if(confirmed)finishVoice("Spotify: estado del reproductor confirmado.");else verifyVoice(r,op,cmd,before,attempt+1);
            })).setErrorCallback(e->h.post(()->{if(current(r,op))verifyVoice(r,op,cmd,before,attempt+1);}));
        },600);
    }
    void seek(long millis){if(millis<0||!enabled())return;cancelVoice();finishAuto();markManual();int op=++operation;submit(false,()->{if(op==operation&&ready())result(remote.getPlayerApi().seekTo(millis),"Spotify Local: posición ajustada");});}
    void disconnect(){generation++;metadataTicket++;coverPending=false;h.removeCallbacks(metadataPoll);cancelPlayback();connecting=false;authorizing=false;authorizedAction=null;h.removeCallbacks(backgroundClose);if(timeout!=null)h.removeCallbacks(timeout);SpotifyAppRemote r=remote;remote=null;if(r!=null)try{SpotifyAppRemote.disconnect(r);}catch(RuntimeException ignored){}}
    void close(){closed=true;disconnect();h.removeCallbacksAndMessages(null);}
}