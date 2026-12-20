package cl.rush.launcher;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/** Independent, immutable OSM index. No wait for raster extraction or HTTPS. */
final class OfflineDestinationIndex {
    static final String ASSET="chile_destinations.db";
    private final Context context;
    private final File file;
    private volatile boolean ready;
    private volatile boolean closed;
    OfflineDestinationIndex(Context c){context=c.getApplicationContext();file=new File(context.getFilesDir(),"chile_destinations_1126.db");}
    boolean ready(){return ready;}
    void close(){closed=true;ready=false;}
    synchronized void warmUp(){
        if(ready||closed)return;
        File part=new File(file.getPath()+".part");
        try{
            if(!file.exists()){
                try(InputStream in=context.getAssets().open(ASSET);FileOutputStream out=new FileOutputStream(part)){
                    byte[] buffer=new byte[65536];int count;
                    while((count=in.read(buffer))!=-1){if(closed)return;out.write(buffer,0,count);}
                    out.getFD().sync();
                }
                if(!part.renameTo(file))throw new IOException("Index activation failed");
            }
            try(SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                Cursor cur=db.rawQuery("SELECT id FROM destinations LIMIT 1",null)){
                if(!cur.moveToFirst())throw new IOException("Empty index");
            }
            if(!closed)ready=true;
        }catch(Exception e){if(file.exists())file.delete();}finally{if(part.exists())part.delete();}
    }
    JSONArray search(String q,double lat,double lon,BooleanSupplier current){
        JSONArray result=new JSONArray();
        if(!ready||closed||!current.getAsBoolean())return result;
        String match=OfflineDestinationQuery.match(q);
        if(match.isEmpty())return result;
        String normalized=SearchAddressPolicy.norm(q);
        boolean near=OfflinePlaceRank.chile(lat,lon);
        String sql=OfflineDestinationQuery.sql(near);
        ArrayList<String> args=new ArrayList<>();
        args.add(match);args.add(normalized);args.add(normalized+"%");
        if(near){args.add(Double.toString(lat));args.add(Double.toString(lat));args.add(Double.toString(lon));args.add(Double.toString(lon));}
        try(SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            Cursor c=db.rawQuery(sql,args.toArray(new String[0]))){
            while(c.moveToNext()&&current.getAsBoolean()){
                JSONObject r=new JSONObject();
                String name=c.getString(2),street=c.getString(3),number=c.getString(4),locality=c.getString(5),nearCity=c.getString(6),precision=c.getString(7);
                r.put("lat",c.getDouble(0));r.put("lon",c.getDouble(1));r.put("name",name);r.put("street",street);r.put("houseNumber",number);
                r.put("locality",locality);r.put("precision",precision);r.put("source","OSM offline");
                r.put("detail",(street.isEmpty()?"":street+" "+number+" · ")+(locality.isEmpty()?(nearCity.isEmpty()?"":"Cerca de "+nearCity+" · "):locality+" · ")+("area".equals(precision)||"interpolated".equals(precision)?"Punto aproximado del área":"Punto cartográfico OSM"));
                result.put(r);
            }
        }catch(Exception ignored){}
        return result;
    }
}
