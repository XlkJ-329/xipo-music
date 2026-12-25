package icu.xinbio.xipo.music;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class CatalogSigner {
    private static byte[] bytes(String text){return text.getBytes(StandardCharsets.UTF_8);}
    private static byte[] mac(byte[] key,String message)throws Exception{
        Mac h=Mac.getInstance("HmacSHA256");
        h.init(new SecretKeySpec(key,"HmacSHA256"));
        return h.doFinal(bytes(message));
    }
    public static String sign(String origin,String region,String path,String id,String secret,Instant now)throws Exception{
        if(!origin.matches("https://[a-z0-9.-]+")||!region.matches("[a-z0-9-]+")||
           !path.matches("/[A-Za-z0-9_./-]+")||path.contains("..")||
           !id.matches("[a-zA-Z0-9]{8,128}")||!secret.matches("[a-zA-Z0-9+/=_-]{16,128}"))
            throw new IllegalArgumentException("invalid_config");
        String stamp=DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'",java.util.Locale.ROOT).withZone(ZoneOffset.UTC).format(now);
        String day=stamp.substring(0,8);
        String scope=day+"/"+region+"/s3/aws4_request";
        String query="X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential="+id+"%2F"+scope.replace("/","%2F")
            +"&X-Amz-Date="+stamp+"&X-Amz-Expires=300&X-Amz-SignedHeaders=host";
        String canonical="GET\n"+path+"\n"+query+"\nhost:"+origin.substring(8)+"\n\nhost\nUNSIGNED-PAYLOAD";
        String digest=Store.hex(MessageDigest.getInstance("SHA-256").digest(bytes(canonical)));
        byte[] key=mac(mac(mac(mac(bytes("AWS4"+secret),day),region),"s3"),"aws4_request");
        String signature=Store.hex(mac(key,"AWS4-HMAC-SHA256\n"+stamp+"\n"+scope+"\n"+digest));
        return origin+path+"?"+query+"&X-Amz-Signature="+signature;
    }
}
