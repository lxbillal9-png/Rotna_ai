package com.ratna.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Banglish (রোমান-হরফে বাংলা) শব্দভান্ডার — শুধু ডেটা + লোডার, কোনো Android নির্ভরতা নেই।
 * প্রতিটি লাইন: "বাংলা রূপ | ট্যাগ,ট্যাগ | বানান১,বানান২,..."  (বানান ছোট হাতের ইংরেজি বা বাংলা হরফে)
 * নতুন শব্দ/বানান যোগ করতে শুধু এই তালিকায় লাইন বাড়ান।
 */
final class BanglishLexicon {
    private BanglishLexicon() {}

    static final class Entry {
        final String bn;
        final Set<String> tags;
        final String id;
        Entry(String bn, Set<String> tags, String id) { this.bn = bn; this.tags = tags; this.id = id; }
        boolean has(String t) { return tags.contains(t); }
        /** "APP:WhatsApp" → "WhatsApp"; না থাকলে null */
        String param(String prefix) {
            for (String t : tags) if (t.startsWith(prefix + ":")) return t.substring(prefix.length() + 1);
            return null;
        }
    }

    static final String[] ENTRIES = {
        // ---------- সর্বনাম ----------
        "আমি|P1,NOFUZZY|ami,aami,amii,ammi,আমি,i",
        "আমার|P1O,NOFUZZY|amar,amr,amaar,aamar,amaro,আমার,my,mine",
        "আমাকে|P1K,NOFUZZY|amake,amaake,amay,amakey,amk,আমাকে,আমায়,me",
        "আমাদের|P1O,NOFUZZY|amader,aamader,আমাদের,our",
        "তুমি|P2,NOFUZZY|tumi,tomi,tmi,tumii,tui,apni,apne,তুমি,তুই,আপনি,you",
        "তোমার|P2O,NOFUZZY|tomar,tumar,tmr,tomaar,tor,apnar,apner,তোমার,তোর,আপনার,your",
        "তোমাকে|P2K,NOFUZZY|tomake,tomay,tumake,toke,apnake,তোমাকে,তোমায়,তোকে,আপনাকে",
        "সে|P3,NOFUZZY|se,shey,সে,she,he",
        "তার|P3O,NOFUZZY|tar,তার,his,her",
        "ওই|DEM_FAR,NOFUZZY|oi,oy,ooi,oyi,ঐ,ওই,that,those",
        "এই|DEM_NEAR,NOFUZZY|ei,ey,এই,this,these",
        "ওটা|DEM_FAR,NOFUZZY|ota,otaa,ওটা",
        "এটা|DEM_NEAR,NOFUZZY|eta,etaa,এটা",
        "রত্না|VOC,NOFUZZY|ratna,rotna,rotno,ratno,রত্না,রত্ন,ratna,ratnaa,ratnah",

        // ---------- বিভক্তি / অনুসর্গ ----------
        "কে|K,WHO,NOFUZZY|ke,k,kei,কে,কেই",
        "এর|R,NOFUZZY|er,eer,r,এর,র,ের",
        "এ|E,NOFUZZY|e,te,ye,এ,তে,য়,য়ে",
        "টা|TA,NOFUZZY|ta,taa,ti,tah,টা,টি,টাকে",
        "টায়|CLOCK,NOFUZZY|tay,tae,টায়,টার",
        "গুলো|TA,NOFUZZY|gulo,guli,gula,গুলো,গুলি,khana,khani,খানা",
        "জন্য|FOR,NOFUZZY|jonno,jonyo,jonne,jnno,jonnyo,জন্য,for",
        "সাথে|WITH,NOFUZZY|sathe,sate,shathe,songe,sange,সাথে,সঙ্গে,সংগে,with",
        "থেকে|FROM,NOFUZZY|theke,thake,থেকে,from",
        "পরে|AFTER,NOFUZZY|pore,por,porey,পরে,পর,after,later",
        "আগে|BEFORE,NOFUZZY|age,আগে,before",
        "এখন|NOW,NOFUZZY|ekhon,akhon,ekhn,ekhoni,এখন,এখনই,now",
        "আর|CONJ,NOFUZZY|ar,ebong,abar,আর,এবং,and",
        "বা|CONJ,NOFUZZY|ba,অথবা,or",
        "ও|CONJ,NOFUZZY|o,ও",
        "তো|PART,NOFUZZY|to,তো",
        "ই|PART,NOFUZZY|ই",
        "না|NEG,NO,NOFUZZY|na,naa,nah,nai,noy,না,নাই,নয়,no,nope,dont,don,not",
        "যে|JE,NOFUZZY|je,jeno,bole,যে,যেন,বলে",
        "যদি|IF,NOFUZZY|jodi,jodii,যদি,if",

        // ---------- নির্দেশ-নরম করা / সম্ভাষণ ----------
        "দয়া করে|PLEASE,NOFUZZY|please,plz,pls,doya,dayakore,দয়া,প্লিজ,প্লীজ",
        "ঠিক|OKAY,NOFUZZY|thik,theek,thikache,thikase,ঠিক",
        "হ্যাঁ|YES,NOFUZZY|ha,haa,hya,hyan,han,ji,jii,হ্যাঁ,হ্যা,হাঁ,হা,জি,yes,yeah,yep,ok,okay,sure,confirm,proceed,korun",
        "বাতিল|CANCEL,NO,NOFUZZY|batil,batilkoro,cancel,বাতিল,thamo,thamun,থামো,থামুন,stop,থাক,thak",
        "হ্যালো|GREET,NOFUZZY|hello,hallo,hi,hey,helo,হ্যালো,হাই,হেই",
        "সালাম|GREET,SALAM,NOFUZZY|salam,assalamualaikum,assalamu,aslamualaikum,আসসালামু,সালাম,ওয়ালাইকুম",
        "ধন্যবাদ|THANKS,NOFUZZY|dhonnobad,dhonyobad,dhanyabad,thanks,thank,thx,ধন্যবাদ,শুকরিয়া,shukriya",
        "ভালো|GOOD,NOFUZZY|bhalo,valo,bhalo,ভালো,good,fine,great",
        "খবর|NEWS,NOFUZZY|khobor,khabar,খবর,news",

        // ---------- প্রশ্নবাচক ----------
        "কী|Q_WHAT,NOFUZZY|ki,kii,কি,কী,what,whats",
        "কেমন|Q_HOW,NOFUZZY|kemon,kemn,kmn,kmon,kemun,kamon,কেমন,how",
        "কত|Q_HOWMUCH,NOFUZZY|koto,kto,kotto,কত,much",
        "কয়টা|Q_COUNT,NOFUZZY|koyta,koita,kota,koyta,কয়টা,কটা,কয়টি",
        "কখন|Q_WHEN,NOFUZZY|kokhon,kokhn,kobe,kobey,কখন,কবে,when",
        "কোথায়|Q_WHERE,NOFUZZY|kothay,kothai,kothae,কোথায়,কোথায়,where",
        "কেন|Q_WHY,NOFUZZY|keno,kno,কেন,why",
        "কোন|Q_WHICH,NOFUZZY|kon,konta,কোন,কোনটা,which",
        "কীভাবে|Q_HOWTO,NOFUZZY|kivabe,kibhabe,kibabe,কীভাবে,কিভাবে,how,howto",
        "কার|Q_WHOSE,NOFUZZY|kar,কার",

        // ---------- ক্রিয়া: খোলা / বন্ধ / চালু ----------
        "খোলো|V_OPEN,IMP|kholo,kholun,khulo,khulun,khol,kholen,kholu,খোলো,খুলো,খোল,খুলুন,খোলেন,open,launch,opn,kholio",
        "খুলতে|V_OPEN,INF|kholte,khulte,kholbo,kholben,খুলতে,খুলবো,খুলবেন",
        "খুলে|V_OPEN,CONV|khule,kholey,khuley,খুলে",
        "বন্ধ|V_CLOSE|bondho,bondo,bandho,bondh,bonddho,bando,bonda,বন্ধ,close,exit,quit,kill,bonnd",
        "চালু|V_START|chalu,calu,chaalu,chalu,চালু,start,chalun,চালান,chalan",
        "চালাও|V_START,V_PLAY,IMP|chalao,chalaw,chalaao,চালাও,চালিয়ে",
        "জ্বালাও|V_ON,IMP|jalao,jalan,jalaw,jalaao,জ্বালাও,জ্বালান,জালাও",
        "নিভাও|V_OFF,IMP|nibhao,nivao,nibhan,nibhaw,নিভাও,নিভান",
        "থামাও|V_STOP,IMP|thamao,thamaw,থামাও,pause,বিরতি",
        "অন|ON_EN,NOFUZZY|on,অন",
        "অফ|OFF_EN,NOFUZZY|off,অফ",

        // ---------- ক্রিয়া: কল / মেসেজ / চ্যাট ----------
        "কল|V_CALL|call,kol,kall,ring,dial,dail,কল,রিং",
        "ফোন|N_PHONE|phone,fon,fone,foun,mobile,mobail,handset,ফোন,মোবাইল",
        "মেসেজ|N_MSG|message,massage,msg,mesej,mesage,meseg,messeg,text,sms,মেসেজ,এসএমএস,বার্তা",
        "পাঠাও|V_SEND,IMP|pathao,pathan,pathaw,pathiye,পাঠাও,পাঠান,পাঠিয়ে,send,pathaben",
        "চ্যাট|N_CHAT|chat,chaat,chyat,inbox,চ্যাট,কথোপকথন",
        "ভিডিও|N_VIDEO|video,vidio,vedio,ভিডিও",
        "গান|N_SONG|gaan,gan,gaan,song,songs,music,mujik,nat,naat,গান,মিউজিক,গানটা",
        "ছবি|N_PHOTO|chobi,photo,pic,picture,ছবি,ফটো",
        "বাজাও|V_PLAY,IMP|bajao,bajaw,bajan,বাজাও,বাজান,play,pley,প্লে",
        "দেখাও|V_SHOW,IMP|dekhao,dekhan,dekhaw,dekho,dekhun,দেখাও,দেখান,দেখো,দেখুন,show,dekhabo,dekhaben",
        "বলো|V_TELL,IMP|bolo,bolun,bol,bolen,বলো,বলুন,বল,say,tell,speak,bolish",
        "বলতে|V_TELL,INF|bolte,bolbo,bolben,বলতে",
        "কথা|N_TALK|kotha,katha,kothaa,কথা,talk,কথাগুলো",
        "বুঝতে|V_UNDERSTAND|bujhte,bujhbe,bujho,bujhi,bujhchi,bujhecho,bojhte,bujte,bujhe,bujhen,bujhchen,bujhi,বুঝতে,বুঝি,বুঝো,বুঝে,বুঝেছো,understand,follow",
        "জানো|V_KNOW|jano,jani,janen,jante,জানো,জানি,জানেন,জানতে,know",
        "পারো|V_CAN|parcho,parchho,parso,paro,parben,parbe,paren,parchen,pari,parle,পারো,পারছো,পারবে,পারেন,পারি,পারলে,can,could,able",
        "চাই|V_WANT|chai,chaichi,chacchi,chaii,চাই,চাচ্ছি,want,need,dorkar,দরকার",
        "আছো|V_BE|acho,achho,aacho,aso,asho,achen,ache,achhe,ase,আছো,আছেন,আছে,আছি",
        "আসতে|V_COME|ashte,asbo,asbe,asben,asha,আসতে,আসবো,আসবে",
        "আস্তে|ADV_SLOW|aste,asthe,আস্তে,slow,slowly,dhire,dhire,ধীরে,ধীরে ধীরে",
        "জোরে|ADV_LOUD|jore,jorey,জোরে,louder,loudly",
        "তাড়াতাড়ি|ADV_FAST|taratari,joldi,jaldi,druto,তাড়াতাড়ি,জলদি,দ্রুত,quick,quickly,fast",

        // ---------- লঘু ক্রিয়া (করো / দাও) ----------
        "করো|LV_DO,IMP|koro,kor,korun,koren,korio,করো,করুন,কর,করেন,do,make",
        "করে|LV_DO,CONV|kore,korey,করে",
        "করতে|LV_DO,INF|korte,করতে",
        "করছো|LV_DO,PROG|korcho,korchho,korchi,korchen,korsho,korsi,করছো,করছি,করছেন",
        "করবো|LV_DO,FUT|korbo,korbe,korben,করবো,করব,করবে,করবেন",
        "করেছি|LV_DO,PAST|korechi,korechho,korlam,korlo,করেছি,করেছো,করলাম,করেছেন",
        "দাও|LV_GIVE,IMP|dao,dau,daw,deo,din,dan,dew,দাও,দিন,দেন,দিও",
        "দিয়ে|LV_GIVE,CONV|diye,diyey,দিয়ে",
        "দিতে|LV_GIVE,INF|dite,দিতে",
        "দিবে|LV_GIVE,POLITE|dibe,diben,দিবে,দিবেন,দেবে,দেবেন",
        "রাখো|V_KEEP,IMP|rakho,rakhun,rakh,rakhio,রাখো,রাখুন,রাখ",
        "মনে|N_MIND|mone,mon,মনে,মন",
        "করিয়ে|V_CAUSE|koriye,koriyei,করিয়ে",
        "লেখো|V_WRITE,IMP|lekho,likho,likhe,lekhun,likhun,add,jog,লেখো,লিখো,লিখে,লিখুন,write",
        "খোঁজো|V_FIND,IMP|khuj,khujo,khujun,khoj,khujben,খোঁজো,খুঁজো,খুঁজুন,search,find,serch",
        "বাড়াও|V_INC,IMP|barao,baran,baraw,bere,বাড়াও,বাড়ান,বাড়িয়ে,increase,raise,upore,up",
        "কমাও|V_DEC,IMP|komao,koman,komaw,komiye,কমাও,কমান,কমিয়ে,decrease,reduce,lower,down",
        "বেশি|MORE|besi,beshi,বেশি,more,full,পুরো,puro,max,maximum",
        "কম|LESS|kom,কম,less,min,minimum",
        "মিউট|MUTE|mute,মিউট,nirob,নীরব,silent",

        // ---------- ফোনের জিনিস ----------
        "ব্যাটারি|N_BATTERY|battery,batary,batari,byatari,bettary,batri,batry,ব্যাটারি,ব্যাটারী",
        "চার্জ|N_CHARGE|charge,charj,chaarj,charging,চার্জ",
        "টর্চ|N_TORCH|torch,tourch,torc,tarch,tortch,flashlight,flashlite,flash,টর্চ,ফ্ল্যাশলাইট",
        "ভলিউম|N_VOLUME|volume,volum,volumn,vollum,awaj,awaz,abaj,sound,ভলিউম,আওয়াজ,শব্দ,shobdo",
        "ব্রাইটনেস|N_BRIGHT|brightness,bright,brightnes,ব্রাইটনেস,উজ্জ্বলতা",
        "ওয়াইফাই|N_WIFI|wifi,waifai,wi-fi,ওয়াইফাই",
        "ব্লুটুথ|N_BT|bluetooth,blutooth,bluetuth,ব্লুটুথ",
        "সময়|N_TIME|shomoy,somoy,somoi,time,সময়",
        "তারিখ|N_DATE|tarikh,tarik,tarikh,date,তারিখ",
        "বার|N_DAY|bar,baar,বার,day",
        "বাজে|V_RINGTIME|baje,baaje,বাজে",
        "অবস্থা|N_STATUS|obostha,abostha,status,অবস্থা",
        "অ্যালার্ম|N_ALARM|alarm,alaram,alarm,আলার্ম,অ্যালার্ম",
        "টাইমার|N_TIMER|timer,taimar,টাইমার",
        "রিমাইন্ডার|N_REMINDER|reminder,rimainder,remainder,rimaindar,rimaynder,rimind,remind,রিমাইন্ডার,রিমাইন্ড",
        "নোট|N_NOTE|note,notes,nots,নোট,নোটস",
        "টাস্ক|N_TASK|task,tasks,todo,টাস্ক,করণীয়",
        "অ্যাপ|N_APP|app,ap,apps,application,অ্যাপ,এপ,এপস",
        "নাম|N_NAME|nam,naam,name,নাম",
        "নম্বর|N_NUMBER|number,nombor,nomber,nambar,নম্বর,নাম্বার",
        "কন্টাক্ট|N_CONTACT|contact,kontakt,contacts,কন্টাক্ট",
        "আবহাওয়া|N_WEATHER|abohawa,obohawa,abhawa,weather,আবহাওয়া",
        "সেটিংস|N_SETTINGS|setting,settings,seting,সেটিং,সেটিংস",

        // ---------- সময় ----------
        "আজ|TODAY,NOFUZZY|aj,aaj,ajke,আজ,আজকে,today",
        "কাল|TOMORROW,NOFUZZY|kal,kalke,কাল,কালকে,আগামীকাল,tomorrow",
        "পরশু|DAYAFTER,NOFUZZY|porshu,porsu,পরশু",
        "সকাল|PERIOD:সকাল,NOFUZZY|shokal,sokal,sakal,shokale,sokale,সকাল,সকালে,morning",
        "ভোর|PERIOD:ভোর,NOFUZZY|bhor,bhore,ভোর,ভোরে",
        "দুপুর|PERIOD:দুপুর,NOFUZZY|dupur,dupure,duporey,দুপুর,দুপুরে,noon",
        "বিকেল|PERIOD:বিকেল,NOFUZZY|bikel,bikal,bikele,বিকেল,বিকাল,বিকেলে,afternoon",
        "সন্ধ্যা|PERIOD:সন্ধ্যা,NOFUZZY|sondha,shondha,sondhay,সন্ধ্যা,সন্ধ্যায়,evening",
        "রাত|PERIOD:রাত,NOFUZZY|rat,raat,raate,রাত,রাতে,night",
        "মিনিট|UNIT,NOFUZZY|minute,minit,min,mins,minutes,মিনিট",
        "ঘণ্টা|UNIT,NOFUZZY|ghonta,ghanta,ghontaa,hour,hours,hr,hrs,ঘণ্টা,ঘন্টা",
        "সেকেন্ড|UNIT,NOFUZZY|second,sec,seconds,secs,সেকেন্ড",
        "সাড়ে|SADE,NOFUZZY|sade,shade,sare,সাড়ে",
        "আধা|NUM:0.5,NOFUZZY|adha,aadha,আধা",
        "দেড়|NUM:1.5,NOFUZZY|ded,der,দেড়",
        "এক|NUM:1,NOFUZZY|ek,এক,one",
        "দুই|NUM:2,NOFUZZY|dui,dwi,দুই,two",
        "তিন|NUM:3,NOFUZZY|tin,তিন,three",
        "চার|NUM:4,NOFUZZY|char,চার,four",
        "পাঁচ|NUM:5,NOFUZZY|pach,panch,পাঁচ,five",
        "ছয়|NUM:6,NOFUZZY|choy,chhoy,ছয়,six",
        "সাত|NUM:7,NOFUZZY|sat,সাত,seven",
        "আট|NUM:8,NOFUZZY|aat,ath,আট,eight",
        "নয়|NUM:9,NOFUZZY|নয়,nine",
        "দশ|NUM:10,NOFUZZY|dosh,dos,দশ,ten",
        "একটা|ONE,NOFUZZY|ekta,akta,ekti,aktaa,একটা,একটি",
        "একটু|LITTLE,NOFUZZY|ektu,aktu,ektuu,একটু,little,bit",
        "বড়|ADJ_REL,NOFUZZY|boro,boro,বড়,বড়ো",
        "ছোট|ADJ_REL,NOFUZZY|choto,chhoto,ছোট,ছোটো",
        "মেজো|ADJ_REL,NOFUZZY|mejo,meja,মেজো,মেজ",
        "সেজো|ADJ_REL,NOFUZZY|sejo,seja,সেজো,সেজ",

        // ---------- আত্মীয় (কন্টাক্টের নাম হিসেবে প্রায়ই) ----------
        "বাবা|REL:baba,NOFUZZY|baba,abbu,abba,abbo,dad,daddy,papa,pita,father,বাবা,আব্বু,আব্বা,বাপ",
        "মা|REL:ma,NOFUZZY|ma,maa,mom,mum,mummy,mommy,ammu,amma,mother,মা,আম্মু,আম্মা",
        "ভাই|REL:bhai,NOFUZZY|bhai,vai,bhaiya,bhaiyya,vaiya,brother,ভাই,ভাইয়া",
        "আপু|REL:apu,NOFUZZY|apu,apa,apy,sister,আপু,আপা",
        "দিদি|REL:didi,NOFUZZY|didi,didi,দিদি",
        "দাদা|REL:dada,NOFUZZY|dada,দাদা",
        "কাকা|REL:kaka,NOFUZZY|kaka,কাকা,কাকু,kaku",
        "চাচা|REL:chacha,NOFUZZY|chacha,চাচা,চাচু,chachu",
        "মামা|REL:mama,NOFUZZY|mama,মামা,মামু,mamu",
        "খালা|REL:khala,NOFUZZY|khala,খালা,খালামণি",
        "ফুফু|REL:fufu,NOFUZZY|fufu,fupu,phupu,ফুফু,ফুপু",
        "দাদু|REL:dadu,NOFUZZY|dadu,dadabhai,দাদু,দাদাভাই",
        "নানা|REL:nana,NOFUZZY|nana,nanu,নানা,নানু",
        "নানি|REL:nani,NOFUZZY|nani,নানি",
        "দাদি|REL:dadi,NOFUZZY|dadi,দাদি",
        "ভাবি|REL:bhabi,NOFUZZY|bhabi,vabi,bhabhi,ভাবি",

        // ---------- অ্যাপ (ক্যানোনিক্যাল নাম অক্ষত থাকে) ----------
        "WhatsApp|APP:WhatsApp,NOFUZZY|whatsapp,whatsap,watsapp,whatsaap,hotsapp,hoatsapp,whatsap,whatsaapp,wattsapp,হোয়াটসঅ্যাপ,হোয়াটসএপ,হোয়াটসআপ,ওয়াটসঅ্যাপ,হোয়াটস্অ্যাপ",
        "Facebook|APP:Facebook,NOFUZZY|facebook,fb,fesbuk,facebuk,fesbook,facebok,fecebook,fasebook,ফেসবুক,ফেইসবুক",
        "Messenger|APP:Messenger,NOFUZZY|messenger,masenger,messanger,mesenger,মেসেঞ্জার,মেসেনজার",
        "IMO|APP:IMO,NOFUZZY|imo,eemo,aimo,ইমো,আইমো",
        "YouTube|APP:YouTube,NOFUZZY|youtube,utube,ytube,iutube,yutub,youtub,ইউটিউব,ইউটিউভ",
        "Instagram|APP:Instagram,NOFUZZY|instagram,insta,instagrm,ইনস্টাগ্রাম,ইনস্টা,ইন্সটাগ্রাম",
        "TikTok|APP:TikTok,NOFUZZY|tiktok,titok,টিকটক",
        "Telegram|APP:Telegram,NOFUZZY|telegram,telegrm,টেলিগ্রাম",
        "Gmail|APP:Gmail,NOFUZZY|gmail,jimail,জিমেইল,জিমেল",
        "Chrome|APP:Chrome,NOFUZZY|chrome,crome,ক্রোম",
        "Camera|APP:Camera,NOFUZZY|camera,cemera,kamera,ক্যামেরা",
        "Gallery|APP:Gallery,NOFUZZY|gallery,galary,গ্যালারি,গ্যালারী",
        "Maps|APP:Maps,NOFUZZY|maps,map,ম্যাপ,ম্যাপস",
        "Spotify|APP:Spotify,NOFUZZY|spotify,স্পটিফাই",
        "Netflix|APP:Netflix,NOFUZZY|netflix,নেটফ্লিক্স",
        "Zoom|APP:Zoom,NOFUZZY|zoom,জুম",
        "bKash|APP:bKash,NOFUZZY|bkash,bikash,bikas,বিকাশ",
        "Nagad|APP:Nagad,NOFUZZY|nagad,নগদ",
        "Snapchat|APP:Snapchat,NOFUZZY|snapchat,স্ন্যাপচ্যাট",
        "Play Store|APP:Play Store,NOFUZZY|playstore,প্লেস্টোর",

        // ---------- ইংরেজি ফাংশন-শব্দ (বাদ যাবে, নাম ভেবে ভুল হবে না) ----------
        "|IGN,NOFUZZY|the,a,an,is,are,am,was,of,it,its,in,at,so,then,just,some,any,umm,uh,ah",
    };

    // ---------- লোড ----------
    static final Map<String, List<Entry>> EXACT = new HashMap<String, List<Entry>>();
    static final Map<String, List<Entry>> BY_KEY = new HashMap<String, List<Entry>>();
    static final List<Entry> ALL = new ArrayList<Entry>();
    /** ফাজি-যোগ্য (NOFUZZY নয়) এন্ট্রির (key, entry) জোড়া */
    static final List<Object[]> FUZZ = new ArrayList<Object[]>();
    static final Map<String, String> APP_BY_VARIANT = new HashMap<String, String>();

    static {
        for (String line : ENTRIES) {
            String[] p = line.split("\\|", -1);
            if (p.length < 3) continue;
            Set<String> tags = new LinkedHashSet<String>(Arrays.asList(p[1].split(",")));
            tags.remove("");
            Entry e = new Entry(p[0], tags, p[0] + "#" + ALL.size());
            ALL.add(e);
            for (String v : p[2].split(",")) {
                v = java.text.Normalizer.normalize(v.trim(), java.text.Normalizer.Form.NFC);
                if (v.isEmpty()) continue;
                put(EXACT, v.toLowerCase(java.util.Locale.ROOT), e);
                if (isLatin(v)) {
                    String k = BanglishCore.key(v);
                    if (k.length() > 0) {
                        put(BY_KEY, k, e);
                        if (!e.has("NOFUZZY")) FUZZ.add(new Object[] { k, e });
                    }
                }
                String app = e.param("APP");
                if (app != null) APP_BY_VARIANT.put(v.toLowerCase(java.util.Locale.ROOT), app);
            }
        }
    }

    private static void put(Map<String, List<Entry>> m, String k, Entry e) {
        List<Entry> l = m.get(k);
        if (l == null) { l = new ArrayList<Entry>(); m.put(k, l); }
        if (!l.contains(e)) l.add(e);
    }

    static boolean isLatin(String s) {
        boolean any = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0980 && c <= 0x09FF) return false;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) any = true;
        }
        return any;
    }

    /** আত্মীয়-শব্দের সমার্থক (কন্টাক্টের নাম খুঁজতে) */
    static final Map<String, String[]> REL_SYNONYMS = new HashMap<String, String[]>();
    static {
        REL_SYNONYMS.put("baba", new String[] { "baba", "abbu", "abba", "abbo", "dad", "daddy", "papa", "pita", "father", "বাবা", "আব্বু", "আব্বা", "বাপ" });
        REL_SYNONYMS.put("ma", new String[] { "ma", "maa", "mom", "mum", "mummy", "mommy", "ammu", "amma", "mother", "মা", "আম্মু", "আম্মা" });
        REL_SYNONYMS.put("bhai", new String[] { "bhai", "vai", "bhaiya", "vaiya", "brother", "ভাই", "ভাইয়া" });
        REL_SYNONYMS.put("apu", new String[] { "apu", "apa", "sister", "আপু", "আপা" });
        REL_SYNONYMS.put("didi", new String[] { "didi", "দিদি" });
        REL_SYNONYMS.put("dada", new String[] { "dada", "দাদা" });
        REL_SYNONYMS.put("kaka", new String[] { "kaka", "kaku", "কাকা", "কাকু" });
        REL_SYNONYMS.put("chacha", new String[] { "chacha", "chachu", "চাচা", "চাচু" });
        REL_SYNONYMS.put("mama", new String[] { "mama", "mamu", "মামা", "মামু" });
        REL_SYNONYMS.put("khala", new String[] { "khala", "খালা", "খালামণি" });
        REL_SYNONYMS.put("fufu", new String[] { "fufu", "fupu", "phupu", "ফুফু", "ফুপু" });
        REL_SYNONYMS.put("dadu", new String[] { "dadu", "দাদু" });
        REL_SYNONYMS.put("nana", new String[] { "nana", "nanu", "নানা", "নানু" });
        REL_SYNONYMS.put("nani", new String[] { "nani", "নানি" });
        REL_SYNONYMS.put("dadi", new String[] { "dadi", "দাদি" });
        REL_SYNONYMS.put("bhabi", new String[] { "bhabi", "vabi", "bhabhi", "ভাবি" });
    }
}
