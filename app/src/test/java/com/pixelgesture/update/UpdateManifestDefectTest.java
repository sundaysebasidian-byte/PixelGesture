package com.pixelgesture.update;
import java.util.Properties;
import org.junit.Test;
import static org.junit.Assert.*;

/** Same test compiles against the original and corrected claimed closed manifest schema. */
public final class UpdateManifestDefectTest {
    @Test public void otherwiseValidFeedWithUnexpectedFieldIsRejected() {
        Properties p=new Properties();
        p.setProperty("schema","1");p.setProperty("package","com.pixelgesture.next");
        p.setProperty("version","0.7.0");p.setProperty("versionCode","8");p.setProperty("size","111631");
        p.setProperty("sha256","9829eeb6a61b70ced3a817b9923c39f67dc6838338f1d4cffaf52da39b204676");
        p.setProperty("unexpected","ignored in old claimed closed schema");
        assertThrows(IllegalArgumentException.class,()->UpdateRelease.parse(p,"com.pixelgesture.next"));
    }
}
