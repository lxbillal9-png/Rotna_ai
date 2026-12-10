import com.ratna.app.voice.SpeakerEngine;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * কম্পিউটারে অ্যাডমিন Voice Profile বানানোর টুল (অ্যাপের ভেতরের একই ইঞ্জিন)।
 * ব্যবহার: README_VOICE_BN.txt দেখুন।   java -cp out EnrollTool admin16k.wav admin_voice_profile.bin
 * ইনপুট: ১৬ kHz, মনো, 16-bit WAV।
 */
public class EnrollTool {
    public static void main(String[] a) throws Exception {
        if (a.length < 2) { System.out.println("ব্যবহার: EnrollTool <input16k.wav> <output.bin>"); return; }
        byte[] b = Files.readAllBytes(Paths.get(a[0]));
        int off = -1;
        for (int i = 12; i + 8 < Math.min(b.length, 4096); i++)
            if (b[i] == 'd' && b[i + 1] == 'a' && b[i + 2] == 't' && b[i + 3] == 'a') { off = i + 8; break; }
        if (off < 0) { System.out.println("WAV পড়া যায়নি"); return; }
        short[] s = new short[(b.length - off) / 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) ((b[off + 2 * i] & 0xff) | (b[off + 2 * i + 1] << 8));
        SpeakerEngine.Model m = SpeakerEngine.enroll(s, s.length);
        Files.write(Paths.get(a[1]), m.toBytes());
        System.out.printf("প্রোফাইল তৈরি: কথা %.1f সেকেন্ড, threshold %.2f, ফাইল %s%n", m.speechSeconds, m.threshold, a[1]);
    }
}
