import com.android.apksig.ApkVerifier;
import java.io.File;
/** Verifies APK signatures. Args: apk... */
public class Verify {
    public static void main(String[] a) throws Exception {
        for (String p : a) {
            ApkVerifier.Result r = new ApkVerifier.Builder(new File(p)).setMinCheckedPlatformVersion(29).build().verify();
            System.out.println(p + " verified=" + r.isVerified() + " v2=" + r.isVerifiedUsingV2Scheme() + " v3=" + r.isVerifiedUsingV3Scheme() + " errors=" + r.getErrors());
        }
    }
}
