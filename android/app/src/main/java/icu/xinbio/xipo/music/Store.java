package icu.xinbio.xipo.music;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;

public final class Store {
    public final File cache, offline;
    public static final String PREFIX="https://localhost/_xipo_audio/";
    public static final Pattern HASH=Pattern.compile("[0-9a-f]{64}");
    public Store(File auto, File keep) {
        cache=new File(auto,"xipo-audio-cache");
        offline=new File(keep,"xipo-audio-downloads");
        cache.mkdirs(); offline.mkdirs();
    }
    public static String hash(String s) {
        if(s==null || !HASH.matcher(s).matches()) throw new IllegalArgumentException("invalid_hash");
        return s;
    }
    public static String hex(byte[] bytes) {
        StringBuilder b=new StringBuilder();
        for(byte v:bytes) b.append(Character.forDigit((v>>4)&15,16)).append(Character.forDigit(v&15,16));
        return b.toString();
    }
    public static void verify(File src,String expected,long size) throws Exception {
        if(size<=0 || src.length()!=size) throw new IOException("invalid_size");
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(src)) {
            byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;) md.update(buf,0,n);
        }
        if(!hex(md.digest()).equals(hash(expected))) throw new IOException("digest_mismatch");
    }
    public File find(String h,boolean only) {
        File f=new File(offline,hash(h));
        if(!f.isFile()&&!only) f=new File(cache,h);
        if(!f.isFile()) return null;
        f.setLastModified(System.currentTimeMillis());
        return f;
    }
    public File promote(File f) throws IOException {
        Path src = f.toPath();
        Path dst = new File(offline, f.getName()).toPath();
        try {
            return Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING).toFile();
        } catch (IOException atomicErr) {
            Path tmp = new File(offline, f.getName() + ".promote.tmp").toPath();
            try {
                Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(tmp, dst, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException renameErr) {
                    Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
                }
                Files.deleteIfExists(src);
                return dst.toFile();
            } catch (IOException fallbackErr) {
                Files.deleteIfExists(tmp);
                throw fallbackErr;
            }
        }
    }
    public static File[] list(File dir) {
        File[] files=dir.listFiles(f->f.isFile()&&HASH.matcher(f.getName()).matches());
        return files==null?new File[0]:files;
    }
    public void trim(long max) {
        if(max==0) return;
        File[] files=list(cache);
        long sum=0;
        for(File f:files) sum+=f.length();
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        for(File f:files) {
            if(sum<=max) break;
            long size=f.length();
            if(f.delete()) sum-=size;
        }
    }
    static long[] range(String header,long length) {
        if(header==null) return new long[]{0,length-1};
        Matcher m=Pattern.compile("bytes=([0-9]*)-([0-9]*)",Pattern.CASE_INSENSITIVE).matcher(header.trim());
        if(!m.matches()) throw new IllegalArgumentException();
        String a=m.group(1),b=m.group(2);
        long start=a.isEmpty()?Math.max(0,length-Long.parseLong(b)):Long.parseLong(a);
        long end=a.isEmpty()||b.isEmpty()?length-1:Math.min(length-1,Long.parseLong(b));
        if(start>end) throw new IllegalArgumentException();
        return new long[]{start,end};
    }
    // Chromium may skip the requested offset again after shouldInterceptRequest.
    // The FileChannel is already positioned. Credit only initial skips before any read.
    static InputStream webStream(InputStream body,long positioned) {
        return new FilterInputStream(body==null?new ByteArrayInputStream(new byte[0]):body) {
            long credit=positioned;
            public int available()throws IOException{
                return (int)Math.min(Integer.MAX_VALUE,Math.min(Integer.MAX_VALUE,credit)+in.available());
            }
            public long skip(long n)throws IOException {
                if(n<=0)return 0;
                long done=Math.min(n,credit);
                credit-=done;
                return done+(n>done?in.skip(n-done):0);
            }
            public int read()throws IOException{credit=0;return in.read();}
            public int read(byte[] b,int off,int len)throws IOException{credit=0;return in.read(b,off,len);}
        };
    }
    static InputStream slice(File file,long offset,long count) throws IOException {
        FileInputStream stream=new FileInputStream(file);
        stream.getChannel().position(offset);
        return new FilterInputStream(stream) {
            long remaining=count;
            public int read() throws IOException { if(remaining<=0)return -1; remaining--; return in.read(); }
            public int read(byte[] b,int off,int len)throws IOException {
                if(remaining<=0)return -1;
                int n=in.read(b,off,(int)Math.min(len,remaining));
                if(n>0)remaining-=n;
                return n;
            }
            public long skip(long n)throws IOException {
                long k=in.skip(Math.min(remaining,n)); remaining-=k; return k;
            }
            public int available()throws IOException {return (int)Math.min(remaining,in.available());}
        };
    }
}


