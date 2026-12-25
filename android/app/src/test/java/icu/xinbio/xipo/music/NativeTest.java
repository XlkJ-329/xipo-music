package icu.xinbio.xipo.music;
import org.junit.*;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;
import java.time.Instant;
public class NativeTest {
    @Rule public org.junit.rules.TemporaryFolder tmp=new org.junit.rules.TemporaryFolder();
    private Store store;
    private String hash="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private File file;
    @Before public void prepare()throws Exception{
        store=new Store(tmp.newFolder(),tmp.newFolder());
        file=new File(store.cache,hash);
        Files.write(file.toPath(),new byte[]{97,98,99});
    }
    @Test public void partialContent206()throws Exception{
        assertArrayEquals(new long[]{1,1},Store.range("bytes=1-1",3));
        try(InputStream in=Store.slice(file,1,1)){
            assertEquals(98,in.read());
            assertEquals(-1,in.read());
        }
    }
    @Test public void chromiumSkip()throws Exception{
        try(InputStream in=Store.webStream(Store.slice(file,1,1),1)){
            assertEquals(2,in.available());
            assertEquals(1,in.skip(1));
            assertEquals(98,in.read());
            assertEquals(-1,in.read());
        }
    }
    @Test public void suffixAndOpen(){
        assertArrayEquals(new long[]{1,2},Store.range("bytes=-2",3));
        assertArrayEquals(new long[]{1,2},Store.range("bytes=1-",3));
        assertArrayEquals(new long[]{0,2},Store.range("bytes=0-9",3));
    }
    @Test public void invalidRanges(){
        for(String x:new String[]{"bytes=-0","bytes=3-","bytes=2-1","bytes=0-1,2-2","bytes=-"})
            assertThrows(IllegalArgumentException.class,()->Store.range(x,3));
    }
    @Test public void eviction()throws Exception{
        File other=new File(store.cache,"0".repeat(64));
        Files.write(other.toPath(),new byte[]{1});
        assertTrue(file.setLastModified(1000));
        store.trim(0);assertTrue(file.exists());
        store.trim(3);assertFalse(file.exists());assertTrue(other.exists());
    }
    @Test public void promotion()throws Exception{
        assertNull(store.find(hash,true));
        File saved=store.promote(file);
        store.trim(1);
        assertFalse(file.exists());assertEquals(saved,store.find(hash,true));
        Store.verify(saved,hash,3);
    }
    @Test public void rejectTraversal(){assertThrows(IllegalArgumentException.class,()->store.find("../",false));}
    @Test public void integrity()throws Exception{
        Store.verify(file,hash,3);
        assertThrows(IOException.class,()->Store.verify(file,"0".repeat(64),3));
        assertThrows(IOException.class,()->Store.verify(file,hash,4));
    }
    @Test public void version(){
        assertTrue(UpdatePolicy.newer(1,2));
        assertFalse(UpdatePolicy.newer(2,2));assertFalse(UpdatePolicy.newer(2,1));
    }
    @Test public void resume(){
        assertTrue(UpdatePolicy.resume(1,3,"bytes 1-2/3"));
        assertFalse(UpdatePolicy.resume(1,3,"bytes 0-2/3"));
    }
    @Test public void signingVector()throws Exception{
        String url=CatalogSigner.sign("https://example.org","test-1","/library.json","EXAMPLE1","0".repeat(20),Instant.parse("2026-02-03T04:05:06Z"));
        assertTrue(url.contains("X-Amz-Expires=300&"));
        assertTrue(url.endsWith("ff1445a0a75a92fea24a33dfcae0d70a887b6195210807c85a9fed5a1ae5b799"));
    }
    @Test public void invalidInputs(){
        for(String p:new String[]{"/../bad","/bad?a","/bad#x","//x y"})
            assertThrows(IllegalArgumentException.class,()->CatalogSigner.sign("https://example.org","test-1",p,"EXAMPLE1","0".repeat(20),Instant.EPOCH));
        assertThrows(IllegalArgumentException.class,()->CatalogSigner.sign("http://example.org","test-1","/x","id","bad",Instant.EPOCH));
    }
}

