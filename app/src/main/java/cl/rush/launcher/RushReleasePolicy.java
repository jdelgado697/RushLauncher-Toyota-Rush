package cl.rush.launcher;
final class RushReleasePolicy{
 static boolean validTag(String s){return s!=null&&s.matches("v[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}-ota");}
 static int compare(String a,String b){
  if(!validTag(a)||!validTag(b))throw new IllegalArgumentException("tag");
  String[] x=a.substring(1,a.length()-4).split("\\."),y=b.substring(1,b.length()-4).split("\\.");
  for(int i=0;i<3;i++){int c=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(c!=0)return c;}return 0;
 }
}
