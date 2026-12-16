package cl.rush.launcher;

import java.net.URLEncoder;

/** Provider-facing request options; never send an unsupported Spanish language code. */
final class HomeSearchPolicy {
    static boolean valid(String s){return s!=null&&s.trim().length()>=3&&s.length()<=100;}
    static String photonUrl(String query){
        try{return "https://photon.komoot.io/api/?q="+URLEncoder.encode(query,"UTF-8")+"&limit=10&lang=default&countrycode=CL";}
        catch(java.io.UnsupportedEncodingException e){throw new AssertionError(e);}
    }
}
