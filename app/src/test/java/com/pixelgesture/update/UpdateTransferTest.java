package com.pixelgesture.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import org.junit.Test;
import static org.junit.Assert.*;

public final class UpdateTransferTest {
    private static final class Clock {
        long nanos;
        void advance(long millis) { nanos += millis*1_000_000L; }
    }
    private static final class Connection extends HttpURLConnection {
        final Clock clock;
        final int code;
        final byte[] bytes;
        String location;
        long contentLength=-1, headerMillis, readMillis, disconnectMillis;
        int chunk=1, calls, disconnected;
        boolean zeroProgress;
        Connection(Clock c,int status,byte[] data) throws Exception {
            super(new URL("https://github.com/example"));clock=c;code=status;bytes=data;
        }
        @Override public void connect() {}
        @Override public boolean usingProxy(){return false;}
        @Override public void disconnect(){disconnected++;clock.advance(disconnectMillis);}
        @Override public int getResponseCode(){clock.advance(headerMillis);return code;}
        @Override public long getContentLengthLong(){return contentLength;}
        @Override public String getHeaderField(String key){return "Location".equals(key)?location:null;}
        @Override public InputStream getInputStream(){
            return new InputStream(){
                int at;
                @Override public int read(){throw new AssertionError("bulk only");}
                @Override public int read(byte[] b,int offset,int length){
                    calls++;clock.advance(readMillis);
                    if(zeroProgress)return 0;
                    if(at==bytes.length)return -1;
                    int n=Math.min(Math.min(length,chunk),bytes.length-at);
                    System.arraycopy(bytes,at,b,offset,n);at+=n;return n;
                }
            };
        }
    }
    private static final class Context {
        final Clock c=new Clock();
        final Deque<Connection> queue=new ArrayDeque<>();
        int opens;
        final UpdateTransfer transfer=new UpdateTransfer(url->{opens++;return queue.remove();},()->c.nanos);
        Connection add(int status,byte[] body) throws Exception {
            Connection x=new Connection(c,status,body);queue.add(x);return x;
        }
        Connection redirect(String to,long header) throws Exception {
            Connection x=add(302,new byte[0]);x.location=to;x.headerMillis=header;return x;
        }
        long run(ByteArrayOutputStream out,long limit,MessageDigest digest,long millis) throws IOException {
            return transfer.copy("https://github.com/example",out,limit,digest,millis);
        }
    }

    @Test public void exactBytesDigestAndTimeoutsAcrossAllowedRedirect() throws Exception {
        Context x=new Context();Connection a=x.redirect("https://release-assets.githubusercontent.com/exact",100);
        byte[] body="verified content".getBytes(StandardCharsets.US_ASCII);
        Connection b=x.add(200,body);b.chunk=4;b.headerMillis=100;b.readMillis=20;b.contentLength=body.length;
        MessageDigest d=MessageDigest.getInstance("SHA-256");ByteArrayOutputStream out=new ByteArrayOutputStream();
        assertEquals(body.length,x.run(out,body.length,d,1000));
        assertArrayEquals(body,out.toByteArray());assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(body),d.digest());
        assertEquals(2,x.opens);assertEquals(1,a.disconnected);assertEquals(1,b.disconnected);
        assertEquals(1000,a.getConnectTimeout());assertEquals(900,b.getConnectTimeout());assertEquals(900,b.getReadTimeout());
        assertFalse(a.getInstanceFollowRedirects());assertFalse(b.getInstanceFollowRedirects());
    }

    @Test public void redirectChainSharesOneBudgetAndNeverOpensNextHop() throws Exception {
        Context x=new Context();Connection a=x.redirect("https://github.com/b",400);
        Connection b=x.redirect("https://github.com/c",400);
        Connection c=x.redirect("https://github.com/d",300);
        x.add(200,new byte[]{1});
        assertThrows(IOException.class,()->x.run(new ByteArrayOutputStream(),100,null,1000));
        assertEquals(3,x.opens);assertEquals(200,c.getConnectTimeout());
        assertEquals(1,a.disconnected);assertEquals(1,b.disconnected);assertEquals(1,c.disconnected);
        assertEquals(1,x.queue.size());
    }

    @Test public void slowTrickleCannotRenewDeadlineAndNoLateChunkAccepted() throws Exception {
        Context x=new Context();Connection a=x.add(200,new byte[]{1,2,3,4,5,6,7,8});a.readMillis=250;
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        assertThrows(IOException.class,()->x.run(out,100,null,1000));
        assertArrayEquals(new byte[]{1,2,3},out.toByteArray());assertEquals(4,a.calls);assertEquals(1,a.disconnected);
        System.out.println("ACTUAL_TRICKLE_3_BYTES_ACCEPTED_BEFORE_DEADLINE_4TH_REJECTED");
    }

    @Test public void delayedEofOrDisconnectNeverReturnsSuccessfulResult() throws Exception {
        Context x=new Context();Connection a=x.add(200,new byte[]{7});a.readMillis=550;
        assertThrows(IOException.class,()->x.run(new ByteArrayOutputStream(),100,null,1000));assertEquals(2,a.calls);
        Context y=new Context();Connection b=y.add(200,new byte[]{7});b.readMillis=100;b.disconnectMillis=900;
        assertThrows(IOException.class,()->y.run(new ByteArrayOutputStream(),100,null,1000));assertEquals(1,b.disconnected);
    }

    @Test public void sizeOriginStalledAndInterruptedStillFailClosed() throws Exception {
        Context x=new Context();Connection a=x.add(200,new byte[]{1});a.contentLength=101;
        assertThrows(IOException.class,()->x.run(new ByteArrayOutputStream(),100,null,1000));assertEquals(0,a.calls);
        Context y=new Context();Connection b=y.add(200,new byte[]{1,2,3});b.chunk=3;
        assertThrows(IOException.class,()->y.run(new ByteArrayOutputStream(),2,null,1000));
        Context z=new Context();Connection c=z.add(200,new byte[]{1});c.zeroProgress=true;
        assertThrows(IOException.class,()->z.run(new ByteArrayOutputStream(),100,null,1000));assertEquals(1,c.calls);
        Context bad=new Context();bad.redirect("https://example.invalid/evil",1);
        assertThrows(IOException.class,()->bad.run(new ByteArrayOutputStream(),100,null,1000));assertEquals(1,bad.opens);
        Context q=new Context();q.add(200,new byte[]{1});
        Thread.currentThread().interrupt();
        try{assertThrows(IOException.class,()->q.run(new ByteArrayOutputStream(),100,null,1000));assertEquals(0,q.opens);}
        finally{Thread.interrupted();}
    }

    @Test public void redirectCountRemainsExactlyBounded() throws Exception {
        Context x=new Context();for(int i=0;i<6;i++)x.redirect("https://github.com/"+i,1);
        assertThrows(IOException.class,()->x.run(new ByteArrayOutputStream(),100,null,1000));
        assertEquals(5,x.opens);assertEquals(1,x.queue.size());
    }

    @Test public void actualCurrentFeedFormatPlusStrictDuplicateUnknownAndMissingFailures() throws Exception {
        String wire="schema=1\npackage=com.pixelgesture.next\nversion=0.7.0\nversionCode=8\nsize=111631\nsha256=9829eeb6a61b70ced3a817b9923c39f67dc6838338f1d4cffaf52da39b204676\n";
        UpdateRelease r=UpdateRelease.parseManifest(wire.getBytes(StandardCharsets.US_ASCII),"com.pixelgesture.next");
        assertEquals(8,r.versionCode);assertEquals(111631,r.size);
        for(String malformed:Arrays.asList(wire+"versionCode=9\n",wire+"x=1\n",wire.replace("schema=1\n",""),wire+"version\\u0043ode=9\n"))
            assertThrows(IllegalArgumentException.class,()->UpdateRelease.parseManifest(malformed.getBytes(StandardCharsets.US_ASCII),"com.pixelgesture.next"));
        assertThrows(IOException.class,()->UpdateRelease.parseManifest(new byte[4097],"com.pixelgesture.next"));
    }
}
