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
    private SpotifyAppRemote remote;
    private boolean connecting,closed,foreground;
    private int generation,operation;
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
    private final Runnable backgroundClose=()->{if(!foreground&&!connecting&&!pending.pending(now()))disconnect();};
    RushSpotifyLocal(Activity a,SpotifyConnectClient web,Consumer<String> status){activity=a;this.web=web;this.status=status;}
    boolean enabled(){return activity.getSharedPreferences("rush_startup_v1",0).getBoolean("spotifyLocal",false);}
    private void show(String s){if(!closed)status.accept(s);}
    boolean ready(){return remote!=null&&remote.isConnected();}
    void foreground(boolean value){if(foreground==value)return;foreground=value;h.removeCallbacks(backgroundClose);if(value)pump();else h.postDelayed(backgroundClose,45000);}
    void authorize(){disconnect();connect(true,()->{activity.getSharedPreferences("rush_startup_v1",0).edit().putBoolean("spotifyLocal",true).apply();show("Spotify Local autorizado. No necesita dispositivo Connect.");});}
    void disable(){activity.getSharedPreferences("rush_startup_v1",0).edit().putBoolean("spotifyLocal",false).apply();disconnect();show("Spotify Local desactivado.");}
    void cancelPlayback(){operation++;pending.clear();h.removeCallbacks(reconnect);h.removeCallbacks(manualExpiry);manualInFlight=false;}
    private void submit(boolean automatic,Runnable task){if(closed||!enabled())return;if(pending.offer(task,automatic,now()))pump();}
    private void pump(){if(closed||connecting||!pending.pending(now()))return;if(ready()){Runnable task=pending.take(now());if(task!=null)task.run();return;}if(!foreground){show("Spotify Local pendiente hasta volver a Rush.");return;}connect(false,null);}
    private void failed(String message){connecting=false;authorizing=false;authorizedAction=null;if(timeout!=null)h.removeCallbacks(timeout);generation++;show(message);if(pending.retry(now())){h.removeCallbacks(reconnect);h.postDelayed(reconnect,2500);}else pending.clear();}
    private void connect(boolean auth,Runnable readyAction){
        if(closed)return;
        String id=web.localClientId();
        if(!id.matches("[A-Za-z0-9]{32}")){pending.clear();show("Guarda primero el Client ID en Música.");return;}
        if(ready()){if(readyAction!=null)readyAction.run();else pump();return;}
        if(!foreground){show("Abre Rush para conectar Spotify Local.");return;}
        if(connecting)return;
        if(!SpotifyAppRemote.isSpotifyInstalled(activity)){pending.clear();show("Instala Spotify oficial en Carlinkit.");return;}
        connecting=true;authorizing=auth;authorizedAction=readyAction;int ticket=++generation;show(auth?"Autoriza Rush en Spotify…":"Conectando Spotify Local…");
        timeout=()->{if(ticket==generation&&connecting)failed("Spotify Local sin respuesta. Reintentando si procede.");};
        h.postDelayed(timeout,auth?60000:10000);
        try{
            ConnectionParams params=new ConnectionParams.Builder(id).setRedirectUri(SpotifyConnectClient.REDIRECT_URI).showAuthView(auth).build();
            SpotifyAppRemote.connect(activity,params,new Connector.ConnectionListener(){
                public void onConnected(SpotifyAppRemote result){h.post(()->{
                    if(closed||ticket!=generation){SpotifyAppRemote.disconnect(result);return;}
                    connecting=false;authorizing=false;h.removeCallbacks(timeout);remote=result;Runnable callback=authorizedAction;authorizedAction=null;show("Spotify Local conectado.");if(callback!=null)callback.run();pump();
                });}
                public void onFailure(Throwable error){h.post(()->{
                    if(closed||ticket!=generation)return;failed("Spotify Local: "+error.getClass().getSimpleName()+". Revisa autorización, Client ID y SHA-1.");
                });}
            });
        }catch(RuntimeException ex){failed("No se pudo conectar Spotify Local.");}
    }
    void start(boolean automatic){
        if(!enabled()||(automatic&&(manualInFlight||pending.pending(now())&&!pending.automatic())))return;
        if(!automatic)markManual();
        final int op=++operation;
        submit(automatic,()->{
            if(op!=operation||!ready())return;
            SpotifyAppRemote r=remote;
            r.getPlayerApi().getPlayerState().setResultCallback(state->h.post(()->{
                if(op!=operation||!ready()||remote!=r)return;
                if(automatic&&!state.isPaused){show("Spotify ya reproduce; se conserva la canción.");return;}
                web.localFavorite(uri->h.post(()->{
                    if(op!=operation||!ready()||remote!=r)return;
                    if(uri.isEmpty()){
                        show("Favoritas no disponibles. Intentando continuar última reproducción de Spotify.");
                        r.getPlayerApi().getPlayerState().setResultCallback(latest->h.post(()->{
                            if(op!=operation||remote!=r||!ready())return;
                            if(automatic&&!latest.isPaused){show("Spotify ya reproduce; se conserva la canción.");return;}
                            result(r.getPlayerApi().resume(),"Spotify Local: reanudación solicitada");
                        })).setErrorCallback(e->show("No se pudo verificar reproducción local."));
                        return;
                    }
                    r.getPlayerApi().getPlayerState().setResultCallback(latest->h.post(()->{
                        if(op!=operation||remote!=r||!ready())return;
                        if(automatic&&!latest.isPaused){show("Spotify ya reproduce; se conserva la canción.");return;}
                        r.getPlayerApi().play(uri).setResultCallback(ok->h.post(()->{web.localFavoritePlayed(uri);if(op==operation)show("Spotify Local: favorita aleatoria iniciada.");}))
                            .setErrorCallback(e->h.post(()->show("Spotify Local no pudo reproducir la favorita: "+e.getClass().getSimpleName())));
                    })).setErrorCallback(e->show("No se pudo verificar reproducción local."));
                }));
            })).setErrorCallback(e->show("No se pudo consultar estado de Spotify Local."));
        });
    }
    private void result(CallResult<Empty> call,String message){call.setResultCallback(x->h.post(()->show(message))).setErrorCallback(e->h.post(()->show("Spotify Local rechazó la orden: "+e.getClass().getSimpleName())));}
    void command(String cmd){
        if(!enabled())return;markManual();
        int op=++operation;
        submit(false,()->{
            if(op!=operation||!ready())return;
            switch(cmd){
                case "play":result(remote.getPlayerApi().resume(),"Spotify Local: reproducir");break;
                case "pause":result(remote.getPlayerApi().pause(),"Spotify Local: pausa");break;
                case "next":result(remote.getPlayerApi().skipNext(),"Spotify Local: siguiente");break;
                case "previous":result(remote.getPlayerApi().skipPrevious(),"Spotify Local: anterior");break;
                case "toggle":remote.getPlayerApi().getPlayerState().setResultCallback(s->h.post(()->{if(op==operation&&ready())result(s.isPaused?remote.getPlayerApi().resume():remote.getPlayerApi().pause(),"Spotify Local: control aplicado");})).setErrorCallback(e->show("No se pudo consultar Spotify Local."));break;
            }
        });
    }
    void seek(long millis){if(millis<0||!enabled())return;markManual();int op=++operation;submit(false,()->{if(op==operation&&ready())result(remote.getPlayerApi().seekTo(millis),"Spotify Local: posición ajustada");});}
    void disconnect(){generation++;cancelPlayback();connecting=false;authorizing=false;authorizedAction=null;h.removeCallbacks(backgroundClose);if(timeout!=null)h.removeCallbacks(timeout);SpotifyAppRemote r=remote;remote=null;if(r!=null)try{SpotifyAppRemote.disconnect(r);}catch(RuntimeException ignored){}}
    void close(){closed=true;disconnect();h.removeCallbacksAndMessages(null);}
}