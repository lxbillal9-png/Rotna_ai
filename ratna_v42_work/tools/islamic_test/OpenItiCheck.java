import com.ratna.app.IslamicCore;
import java.nio.file.*;
import java.util.*;

/** OpenITI পাঠ ফাইল parse করে entry/খালি/duplicate সংখ্যা ছাপে (dataset যাচাই)।
 *  ব্যবহার: java OpenItiCheck <collection> <file> */
public class OpenItiCheck {
    public static void main(String[] args) throws Exception {
        String coll = args[0];
        String text = Files.readString(Path.of(args[1]));
        if (coll.equals("book")) {
            List<IslamicCore.BookChapter> ch = IslamicCore.parseOpenItiBook(text);
            long chars = ch.stream().mapToLong(c -> c.text.length()).sum();
            System.out.println("book chapters=" + ch.size() + " chars=" + chars
                    + " first=" + (ch.isEmpty() ? "-" : ch.get(0).title));
            return;
        }
        List<IslamicCore.OpenItiEntry> es = IslamicCore.parseOpenItiHadith(text, coll);
        long empty = es.stream().filter(e -> e.arabic.isEmpty()).count();
        long graded = es.stream().filter(e -> !e.grades.isEmpty()).count();
        Set<Double> nums = new HashSet<>();
        long dupNum = 0;
        for (IslamicCore.OpenItiEntry e : es) if (!nums.add(e.number)) dupNum++;
        System.out.println(coll + " entries=" + es.size() + " empty=" + empty + " graded=" + graded
                + " dupDbNumber=" + dupNum
                + " first=" + (es.isEmpty() ? "-" : es.get(0).label + " " + es.get(0).chapter)
                + " last=" + (es.isEmpty() ? "-" : es.get(es.size() - 1).label));
    }
}
