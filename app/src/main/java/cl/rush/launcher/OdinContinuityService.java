package cl.rush.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;

/** Foreground microphone lease for the existing, single activity-owned voice engine.
 * Explicit opt-in only. Never records itself, restarts on boot or runs with screen off. */
public final class OdinContinuityService extends Service {
    private static final String CHANNEL="rush_odin_continuity";
    private static final String STOP="cl.rush.launcher.ODIN_STOP";
    private static final int ID=1109;
    private static WeakReference<MainActivity> owner=new WeakReference<>(null);
    private static long generation;
    private long lease=-1;
    private final Handler guard=new Handler(Looper.getMainLooper());
    private final Runnable checkLease=this::verifyLease;
    private void verifyLease(){
        MainActivity a=owner.get();if(lease!=generation||a==null){stopSelf();return;}
        if(!a.odinContinuityRequested()||!notificationAllowed(this)){++generation;owner.clear();a.odinContinuityEnded(false);stopForeground(true);stopSelf();return;}
        guard.postDelayed(checkLease,2000);
    }
    static boolean notificationAllowed(Context c){
        NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        if(nm==null||!nm.areNotificationsEnabled())return false;
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return false;
        NotificationChannel channel=nm.getNotificationChannel(CHANNEL);
        return channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static void start(MainActivity a){
        if(!notificationAllowed(a))throw new IllegalStateException("notification disabled");
        owner=new WeakReference<>(a);long token=++generation;
        try{a.startForegroundService(new Intent(a,OdinContinuityService.class).putExtra("lease",token));}
        catch(RuntimeException e){owner.clear();++generation;throw e;}
    }
    static void stop(MainActivity a){
        if(owner.get()==a){++generation;owner.clear();a.stopService(new Intent(a,OdinContinuityService.class));}
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        MainActivity a=owner.get();long token=intent==null?-1:intent.getLongExtra("lease",-1);
        if(token!=generation||a==null){if(a==null)stopSelf(startId);return START_NOT_STICKY;}
        if(STOP.equals(intent.getAction())){
            ++generation;owner.clear();a.odinContinuityEnded(true);stopForeground(true);stopSelf();return START_NOT_STICKY;
        }
        if(!a.odinContinuityRequested()||!notificationAllowed(this)){
            ++generation;owner.clear();a.odinContinuityEnded(false);stopSelf(startId);return START_NOT_STICKY;
        }
        try{
            NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Odín · micrófono activo",NotificationManager.IMPORTANCE_LOW));
            Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent content=PendingIntent.getActivity(this,ID,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,OdinContinuityService.class).setAction(STOP).putExtra("lease",token),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Odín · micrófono activo").setContentText("Escucha por voz mientras la pantalla está encendida")
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(content)
                .addAction(new Notification.Action.Builder(null,"Detener Odín",stop).build()).build();
            if(Build.VERSION.SDK_INT>=30)startForeground(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(ID,n);
            lease=token;a.odinContinuityStarted();guard.removeCallbacks(checkLease);guard.postDelayed(checkLease,2000);
        }catch(RuntimeException e){++generation;owner.clear();a.odinContinuityEnded(false);stopSelf();}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){guard.removeCallbacksAndMessages(null);MainActivity a=owner.get();if(a!=null&&lease==generation){++generation;owner.clear();a.odinContinuityEnded(false);}stopForeground(true);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}