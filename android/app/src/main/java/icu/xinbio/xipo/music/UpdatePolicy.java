package icu.xinbio.xipo.music;
public final class UpdatePolicy {
    public static boolean newer(long installed,long candidate){return installed>0&&candidate>installed;}
    public static boolean resume(long offset,long total,String range){
        return offset>0 && offset<total && ("bytes "+offset+"-"+(total-1)+"/"+total).equals(range);
    }
}
