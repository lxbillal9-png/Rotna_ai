import com.ratna.app.DailyCore;
public class DailyTest {
    static int pass=0, fail=0;
    static void ok(boolean c, String name){ if(c)pass++; else {fail++; System.out.println("FAIL: "+name);} }
    static void near(double a,double b,double tol,String n){ ok(Math.abs(a-b)<=tol, n+" got="+a+" want~"+b); }
    public static void main(String[] a){
        // নামাজ: ঢাকা ১৭ ডিসেম্বর (পরিচিত মানের কাছাকাছি)
        double[] p = DailyCore.prayerTimes(2026,12,17,23.8103,90.4125,6);
        near(p[0],5.22,0.12,"fajr"); near(p[1],6.57,0.1,"sunrise"); near(p[2],11.91,0.1,"dhuhr");
        near(p[3],15.64,0.15,"asr hanafi"); near(p[4],17.24,0.1,"maghrib"); near(p[5],18.59,0.12,"isha");
        ok(p[0]<p[1]&&p[1]<p[2]&&p[2]<p[3]&&p[3]<p[4]&&p[4]<p[5],"order");
        // সিলেটে ফজর ঢাকার আগে (পূর্বে)
        double[] s = DailyCore.prayerTimes(2026,12,17,24.9045,91.8611,6);
        ok(s[0]<p[0],"sylhet fajr earlier");
        ok(DailyCore.cityOf("আমার শহর সিলেট")!=null,"city bn");
        ok(DailyCore.cityOf("dhaka")!=null,"city en");
        // টাকা
        near(DailyCore.parseAmount("২০০ টাকা"),200,0.01,"amt bn digits");
        near(DailyCore.parseAmount("দুইশো টাকা"),200,0.01,"amt word");
        near(DailyCore.parseAmount("পাঁচশ"),500,0.01,"amt pachsho");
        near(DailyCore.parseAmount("আড়াই হাজার"),2500,0.01,"amt arai hajar");
        near(DailyCore.parseAmount("২ হাজার ৫০০"),2500,0.01,"amt mixed");
        near(DailyCore.parseAmount("এক লাখ"),100000,0.01,"amt lakh");
        DailyCore.Money m1=DailyCore.parseMoney("আজ ২০০ টাকা বাজার করলাম");
        ok(m1!=null&&!m1.income&&m1.amount==200,"expense");
        DailyCore.Money m2=DailyCore.parseMoney("৫০০ টাকা পেলাম");
        ok(m2!=null&&m2.income&&m2.amount==500,"income");
        ok(DailyCore.parseMoney("আজ আবহাওয়া ভালো")==null,"not money");
        ok(DailyCore.parseMoney("২০০ টাকা")==null,"taka alone not money");
        // যত্ন
        ok("ওষুধ".equals(DailyCore.careKind("রাতে ওষুধের কথা মনে করিয়ে দিও")),"care kind");
        ok(DailyCore.careAnswer("ওষুধ খেয়েছি")==1,"care yes");
        ok(DailyCore.careAnswer("ওষুধ খাইনি")==-1,"care no");
        ok(DailyCore.careAnswer("আজ মন ভালো")==0,"care none");
        System.out.println("DailyTest: "+pass+" passed, "+fail+" failed");
        if(fail>0) System.exit(1);
    }
}
