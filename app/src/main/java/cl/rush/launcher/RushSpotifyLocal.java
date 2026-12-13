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
    RushSpotifyLocal(Activity a,SpotifyConnectClient web,Consumer<String> status){activity=a;this.web=web;this.status=status;}
    boolean enabled(){return activity.getSharedPreferences("rush_startup_v1",0).getBoolean("spotifyLocal",false);}
    private void show(String s){if(!closed)status.accept(s);}
    boolean ready(){return remote!=null&&remote.isConnected();}
    void foreground(boolean value){foreground=value;if(!value){h.postDelayed(()->{if(!foreground&&!connecting)disconnect();},20000);}}
    void authorize(){connect(true,()->{activity.getSharedPreferences("rush_startup_v1",0).edit().putBoolean("spotifyLocal",true).apply();show("Spotify Local autorizado. No necesita dispositivo Connect.");});}
    void disable(){activity.getSharedPreferences("rush_startup_v1",0).edit().putBoolean("spotifyLocal",false).apply();disconnect();show("Spotify Local desactivado.");}
    void cancelPlayback(){operation++;}
    private void connect(boolean auth,Runnable readyAction){
        if(closed)return;
        String id=web.localClientId();
        if(!id.matches("[A-Za-z0-9]{32}")){show("Guarda primero el Client ID en Música.");return;}
        if(ready()){readyAction.run();return;}
        if(!foreground){show("Abre Rush para conectar Spotify Local.");return;}
        if(connecting){show("Spotify Local conectando; espera el resultado.");return;}
        if(!SpotifyAppRemote.isSpotifyInstalled(activity)){show("Instala Spotify oficial en Carlinkit.");return;}
        connecting=true;int ticket=++generation;show(auth?"Autoriza Rush en Spotify…":"Conectando Spotify Local…");
        timeout=()->{if(ticket==generation&&connecting){disconnect();show("Spotify Local sin respuesta. Abre Spotify y prueba autorizar.");}};
        h.postDelayed(timeout,auth?60000:20000);
        try{
            ConnectionParams params=new ConnectionParams.Builder(id).setRedirectUri(SpotifyConnectClient.REDIRECT_URI).showAuthView(auth).build();
            SpotifyAppRemote.connect(activity,params,new Connector.ConnectionListener(){
                public void onConnected(SpotifyAppRemote result){h.post(()->{
                    if(closed||ticket!=generation){SpotifyAppRemote.disconnect(result);return;}
                    connecting=false;h.removeCallbacks(timeout);remote=result;show("Spotify Local conectado.");readyAction.run();
                });}
                public void onFailure(Throwable error){h.post(()->{
                    if(closed||ticket!=generation)return;connecting=false;h.removeCallbacks(timeout);show("Spotify Local: "+error.getClass().getSimpleName()+". Revisa autorización, Client ID y SHA-1.");
                });}
            });
        }catch(RuntimeException ex){connecting=false;h.removeCallbacks(timeout);show("No se pudo conectar Spotify Local.");}
    }
    void start(boolean automatic){
        if(!enabled())return;
        final int op=++operation;
        connect(false,()->{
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
                        r.getPlayerApi().play(uri).setResultCallback(ok->h.post(()->{web.localFavoritePlayed(uri);show("Spotify Local: favorita aleatoria iniciada.");}))
                            .setErrorCallback(e->h.post(()->show("Spotify Local no pudo reproducir la favorita: "+e.getClass().getSimpleName())));
                    })).setErrorCallback(e->show("No se pudo verificar reproducción local."));
                }));
            })).setErrorCallback(e->show("No se pudo consultar estado de Spotify Local."));
        });
    }
    private void result(CallResult<Empty> call,String message){call.setResultCallback(x->h.post(()->show(message))).setErrorCallback(e->h.post(()->show("Spotify Local rechazó la orden: "+e.getClass().getSimpleName())));}
    void command(String cmd){
        if(!enabled())return;
        int op=++operation;
        connect(false,()->{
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
    void seek(long millis){if(millis<0||!enabled())return;int op=++operation;connect(false,()->{if(op==operation&&ready())result(remote.getPlayerApi().seekTo(millis),"Spotify Local: posición ajustada");});}
    void disconnect(){generation++;operation++;connecting=false;if(timeout!=null)h.removeCallbacks(timeout);SpotifyAppRemote r=remote;remote=null;if(r!=null)try{SpotifyAppRemote.disconnect(r);}catch(RuntimeException ignored){}}
    void close(){closed=true;disconnect();h.removeCallbacksAndMessages(null);}
}