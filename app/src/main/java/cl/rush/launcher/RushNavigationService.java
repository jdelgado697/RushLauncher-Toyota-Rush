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
import java.lang.ref.WeakReference;

/** Location foreground lease; existing activity owns listeners and route engine. */
public final class RushNavigationService extends Service {
    private static final String CHANNEL="rush_navigation_active";
    private static final String STOP="cl.rush.launcher.STOP_NAV_CONTINUITY";
    private static final int ID=8040;
    private static WeakReference<MainActivity> owner=new WeakReference<>(null);
    private MainActivity leasedOwner;
    private static long generation=0;
    private long leasedGeneration=-1;
    static void start(MainActivity a){
        owner=new WeakReference<>(a);long token=++generation;
        try{a.startForegroundService(new Intent(a,RushNavigationService.class).putExtra("lease",token));}
        catch(RuntimeException e){owner.clear();++generation;throw e;}
    }
    static void stop(MainActivity a){
        if(owner.get()==a){++generation;owner.clear();a.stopService(new Intent(a,RushNavigationService.class));}
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        MainActivity a=owner.get();
        if(intent!=null&&STOP.equals(intent.getAction())){
            if(intent.getLongExtra("lease",-1)!=generation)return START_NOT_STICKY;
            ++generation;owner.clear();if(a!=null)a.navigationServiceStopped();stopForeground(true);stopSelf();return START_NOT_STICKY;
        }
        long token=intent==null?-1:intent.getLongExtra("lease",-1);
        if(token!=generation){if(a==null)stopSelf(startId);return START_NOT_STICKY;}
        if(a==null||!a.navigationSessionRequested()){stopSelf(startId);return START_NOT_STICKY;}
        leasedOwner=a;leasedGeneration=token;
        try {
            NotificationManager manager=(NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
            if(manager==null)throw new IllegalStateException("No notification manager");
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Rush · navegación activa",NotificationManager.IMPORTANCE_LOW));
            Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent content=PendingIntent.getActivity(this,ID,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,RushNavigationService.class).setAction(STOP).putExtra("lease",token),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Rush · GPS de navegación activo").setContentText("Continuidad de ubicación durante la ruta")
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(content)
                .addAction(new Notification.Action.Builder(null,"Detener continuidad",stop).build()).build();
            if(Build.VERSION.SDK_INT>=29)startForeground(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(ID,n);
            a.navigationServiceStarted();
        } catch(RuntimeException e){++generation;owner.clear();a.navigationServiceStopped();stopSelf();}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){MainActivity a=owner.get();if(a!=null&&a==leasedOwner&&generation==leasedGeneration){++generation;owner.clear();a.navigationServiceStopped();}leasedOwner=null;stopForeground(true);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
