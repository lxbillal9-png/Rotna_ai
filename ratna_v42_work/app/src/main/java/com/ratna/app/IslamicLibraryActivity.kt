package com.ratna.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * ইসলামিক লাইব্রেরি — বিদ্যমান Ratna theme (RTheme + VaultBg) ব্যবহার করে আলাদা স্ক্রিন।
 * কুরআন bundle (অফলাইন), হাদিস/তাফসির download pack, তিলাওয়াত stream/download,
 * বাংলা অর্থ ও হাদিস ফোনের TTS-এ। যা নেই তা স্পষ্টভাবে "নেই/incomplete" লেখা থাকে।
 */
class IslamicLibraryActivity : AppCompatActivity() {

    private lateinit var pal: RTheme.Palette
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var playerBar: LinearLayout
    private lateinit var playerTitle: TextView
    private lateinit var playBtn: TextView

    private enum class Page { HOME, QURAN, READER, HADITH, HADITH_ITEMS, BOOKS, BOOK_READER, TAFSIR, AUDIO, SEARCH, BOOKMARKS, RECENT, SOURCES }
    private var page: Page = Page.HOME
    private var curSurah: Int = 1
    private var curCollection: String = "bukhari"
    private var readerShown: Int = 50
    private var hadithShown: Int = 50
    private var busy: Boolean = false
    private var curBook: String = "adhkar"
    private var bookShown: Int = 30
    private var searchQuery: String = ""
    private val dlViews = HashMap<String, TextView>()
    private val dlLastStatus = HashMap<String, IslamicDownloads.Status>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        pal = RTheme.current(this)
        buildUi()
        IslamicAudio.listener = { _, _, err ->
            if (err != null) toast(err)
            refreshPlayer()
        }
        IslamicDownloads.listener = { st ->
            runOnUiThread {
                dlViews[st.pack]?.text = downloadStatusText(st.pack)
                val prev = dlLastStatus.put(st.pack, st.status)
                if (prev != st.status && st.status != IslamicDownloads.Status.RUNNING) {
                    if (st.message.isNotBlank()) toast(st.message)
                    render()
                }
            }
        }
        IslamicDb.ensureBundled(this) { ok ->
            runOnUiThread {
                if (!ok && !IslamicDb.quranReady(this)) toast("কুরআনের ডেটা তৈরি হয়নি — অ্যাপ আবার খুলুন")
                render()
            }
        }
        handleIntent(intent)
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        render()
    }

    override fun onDestroy() {
        if (IslamicAudio.listener != null) IslamicAudio.listener = null
        IslamicDownloads.listener = null
        super.onDestroy()
    }

    @Deprecated("deprecated")
    override fun onBackPressed() {
        if (page != Page.HOME) { page = Page.HOME; render() }
        else super.onBackPressed()
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val surah = i.getIntExtra("surah", 0)
        val ayah = i.getIntExtra("ayah", 0)
        val coll = i.getStringExtra("collection")
        i.getStringExtra("query")?.let { searchQuery = it }
        when (i.getStringExtra("page")) {
            "quran" -> page = Page.QURAN
            "reader" -> { if (surah in 1..114) curSurah = surah; page = Page.READER }
            "hadith" -> { if (coll != null) curCollection = coll; page = Page.HADITH_ITEMS }
            "tafsir" -> page = Page.TAFSIR
            "audio" -> page = Page.AUDIO
            "search" -> page = Page.SEARCH
            "books" -> page = Page.BOOKS
            "book_reader" -> { i.getStringExtra("book")?.let { curBook = it }; page = Page.BOOK_READER }
        }
        if (i.getBooleanExtra("autoplay", false) && surah in 1..114) {
            IslamicAudio.playSurah(this, surah, if (ayah > 0) ayah else 1)
        }
    }

    // ---------------- কাঠামো ----------------
    private fun buildUi() {
        val root = FrameLayout(this)
        root.addView(SettingsActivity.VaultBg(this), FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            col.setPadding(b.left, b.top, b.right, b.bottom)
            ins
        }
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10),
                Ui.dp(this@IslamicLibraryActivity, 18), Ui.dp(this@IslamicLibraryActivity, 8))
        }
        val back = IconView(this).apply {
            kind = IconView.Kind.BACK
            setOnClickListener { onBackPressed() }
        }
        head.addView(back, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(Ui.text(this, "◆ ইসলামিক লাইব্রেরি", 22f, pal.gold, true))
        tcol.addView(Ui.text(this, "কুরআন • হাদিস • তাফসির • তিলাওয়াত", 12f, RTheme.alpha(Color.WHITE, 0.6f)))
        head.addView(tcol)
        col.addView(head)

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@IslamicLibraryActivity, 16), 0, Ui.dp(this@IslamicLibraryActivity, 16),
                Ui.dp(this@IslamicLibraryActivity, 24))
        }
        scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER; addView(body) }
        col.addView(scroll, Ui.lp(Ui.MATCH, 0, 1f))

        playerBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.BLACK, 0.55f), 0,
                RTheme.alpha(pal.accent, 0.4f))
            setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 8),
                Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10))
        }
        playerTitle = Ui.text(this, "তিলাওয়াত বন্ধ আছে", 13f, Color.WHITE, true)
        playerBar.addView(playerTitle)
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        controls.addView(smallBtn("⏮ আগের") { IslamicAudio.previous(this) })
        playBtn = smallBtn("▶ চালাও") { IslamicAudio.toggle(this); refreshPlayer() }
        controls.addView(playBtn)
        controls.addView(smallBtn("⏭ পরের") { IslamicAudio.next(this) })
        controls.addView(smallBtn("↺ আবার") { IslamicAudio.replay(this) })
        controls.addView(smallBtn("⏹ বন্ধ") { IslamicAudio.stop(this); refreshPlayer() })
        playerBar.addView(controls)
        col.addView(playerBar)
        setContentView(root)
        refreshPlayer()
    }

    private fun refreshPlayer() {
        if (!::playerTitle.isInitialized) return
        val t = IslamicAudio.current
        playerTitle.text = if (t == null) "তিলাওয়াত বন্ধ আছে — ক্বারি: ${IslamicAudio.qariName()}"
        else "সূরা ${IslamicCore.SURAH_BN[t.surah - 1]} ${t.surah}:${t.ayah} • ক্বারি: ${IslamicAudio.qariName()} • গতি ${IslamicAudio.speed}×"
        playBtn.text = if (IslamicAudio.playing) "⏸ থামাও" else "▶ চালাও"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------- ছোট UI অংশ ----------------
    private fun section(title: String) {
        body.addView(Ui.text(this, "◆  $title", 13f, pal.accent, true).apply {
            letterSpacing = 0.08f
            setPadding(Ui.dp(this@IslamicLibraryActivity, 6), Ui.dp(this@IslamicLibraryActivity, 18), 0,
                Ui.dp(this@IslamicLibraryActivity, 8))
        })
    }

    private fun card(build: LinearLayout.() -> Unit): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.WHITE, 0.055f), 20,
                RTheme.alpha(pal.accent, 0.28f))
            setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10),
                Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10))
        }
        c.build()
        body.addView(c, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@IslamicLibraryActivity, 8) })
        return c
    }

    private fun LinearLayout.row(title: String, sub: String? = null, onClick: (() -> Unit)? = null) {
        val r = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 4), Ui.dp(context, 9), Ui.dp(context, 4), Ui.dp(context, 9))
            if (onClick != null) setOnClickListener { onClick() }
        }
        r.addView(Ui.text(context, title, 15.5f, Color.WHITE))
        if (sub != null) r.addView(Ui.text(context, sub, 12f, RTheme.alpha(Color.WHITE, 0.55f)))
        addView(r)
    }

    private fun smallBtn(label: String, onClick: () -> Unit): TextView =
        Ui.text(this, label, 13f, Color.WHITE, true, Gravity.CENTER).apply {
            background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(pal.accent, 0.22f), 14,
                RTheme.alpha(pal.accent, 0.6f))
            setPadding(Ui.dp(this@IslamicLibraryActivity, 12), Ui.dp(this@IslamicLibraryActivity, 8),
                Ui.dp(this@IslamicLibraryActivity, 12), Ui.dp(this@IslamicLibraryActivity, 8))
            setOnClickListener { Ui.bounce(it); onClick() }
            layoutParams = Ui.lp(Ui.WRAP, Ui.WRAP).apply {
                marginEnd = Ui.dp(this@IslamicLibraryActivity, 8)
                topMargin = Ui.dp(this@IslamicLibraryActivity, 6)
            }
        }

    private fun btnRow(vararg btns: TextView) {
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        btns.forEach { r.addView(it) }
        body.addView(r)
    }

    private fun note(s: String) {
        body.addView(Ui.text(this, s, 12.5f, RTheme.alpha(Color.WHITE, 0.65f)).apply {
            setPadding(Ui.dp(this@IslamicLibraryActivity, 6), Ui.dp(this@IslamicLibraryActivity, 8),
                Ui.dp(this@IslamicLibraryActivity, 6), 0)
        })
    }

    // ---------------- download pack UI (V41) ----------------
    private fun downloadStatusText(pack: String): String {
        val st = IslamicDownloads.state(pack) ?: return ""
        val size = if (st.totalBytes > 0)
            " • ${st.doneBytes / (1024 * 1024)}MB/${st.totalBytes / (1024 * 1024)}MB" else ""
        val units = if (st.totalUnits > 1) " • ${st.doneUnits}/${st.totalUnits}" else ""
        return when (st.status) {
            IslamicDownloads.Status.RUNNING -> "⬇ ডাউনলোড হচ্ছে ${st.percent}%$size$units"
            IslamicDownloads.Status.PAUSED -> "⏸ থামানো আছে ${st.percent}%$size$units — Resume চাপলে বাকিটা নামবে"
            IslamicDownloads.Status.FAILED -> "⚠ ${st.message}"
            IslamicDownloads.Status.CANCELLED -> "ডাউনলোড বাতিল করা হয়েছে"
            IslamicDownloads.Status.DONE -> "✓ ${st.message}"
            IslamicDownloads.Status.IDLE -> ""
        }
    }

    /** pack-এর অবস্থা অনুযায়ী Download/Pause/Resume/Cancel/Retry বোতাম */
    private fun downloadControls(pack: String, label: String) {
        val st = IslamicDownloads.state(pack)
        if (st != null && st.status != IslamicDownloads.Status.IDLE) {
            val tv = Ui.text(this, downloadStatusText(pack), 12.5f, pal.gold).apply {
                setPadding(Ui.dp(this@IslamicLibraryActivity, 6), Ui.dp(this@IslamicLibraryActivity, 6),
                    Ui.dp(this@IslamicLibraryActivity, 6), 0)
            }
            dlViews[pack] = tv
            body.addView(tv)
        }
        when (st?.status) {
            IslamicDownloads.Status.RUNNING -> btnRow(
                smallBtn("⏸ Pause") { IslamicDownloads.pause(pack) },
                smallBtn("✕ Cancel") { IslamicDownloads.cancel(this, pack) }
            )
            IslamicDownloads.Status.PAUSED -> btnRow(
                smallBtn("▶ Resume") { IslamicDownloads.resume(this, pack); render() },
                smallBtn("✕ Cancel") { IslamicDownloads.cancel(this, pack); render() }
            )
            IslamicDownloads.Status.FAILED, IslamicDownloads.Status.CANCELLED -> btnRow(
                smallBtn("↻ Retry ডাউনলোড") { startDownload(pack) }
            )
            else -> btnRow(smallBtn("⬇ $label ডাউনলোড") { startDownload(pack) })
        }
    }

    private fun startDownload(pack: String, force: Boolean = false) {
        if (!Net.online(this)) { toast("ইন্টারনেট নেই — ডাউনলোড পরে করুন"); return }
        val problem = IslamicDownloads.start(this, pack, force)
        if (problem != null) {
            if (problem.contains("স্টোরেজ কম") && !force) {
                AlertDialog.Builder(this)
                    .setTitle("স্টোরেজ সতর্কবার্তা")
                    .setMessage(problem)
                    .setPositiveButton("তবু ডাউনলোড করুন") { _, _ -> startDownload(pack, force = true) }
                    .setNegativeButton("বাতিল", null)
                    .show()
            } else toast(problem)
            return
        }
        render()
    }

    // ---------------- পাতা বাছাই ----------------
    private fun render() {
        if (!::body.isInitialized) return
        dlViews.clear()
        body.removeAllViews()
        scroll.scrollTo(0, 0)
        when (page) {
            Page.HOME -> renderHome()
            Page.QURAN -> renderQuran()
            Page.READER -> renderReader()
            Page.HADITH -> renderHadithCollections()
            Page.HADITH_ITEMS -> renderHadithItems()
            Page.BOOKS -> renderBooks()
            Page.BOOK_READER -> renderBookReader()
            Page.TAFSIR -> renderTafsir()
            Page.AUDIO -> renderAudio()
            Page.SEARCH -> renderSearch()
            Page.BOOKMARKS -> renderMarks(true)
            Page.RECENT -> renderMarks(false)
            Page.SOURCES -> renderSources()
        }
        refreshPlayer()
    }

    private fun go(p: Page) { page = p; render() }

    private fun renderHome() {
        val ready = IslamicDb.quranReady(this)
        section("আল-কুরআন")
        card {
            row("কুরআন পড়ুন", if (ready) "114 সূরা • 6236 আয়াত • 30 জুয — আরবি + বাংলা অর্থ, অফলাইন"
                else "ডেটা তৈরি হচ্ছে… একটু অপেক্ষা করুন") { go(Page.QURAN) }
            row("চালিয়ে পড়ুন (Continue Reading)", "শেষ যেখানে পড়ছিলেন") { go(Page.RECENT) }
        }
        section("হাদিস ও বই")
        card {
            row("হাদিস সংকলন", "বুখারি, মুসলিম, আবু দাউদ, তিরমিজি, নাসাই, ইবনে মাজাহ, মুয়াত্তা, মিশকাত, রিয়াদুস সালিহিন, আদাবুল মুফরাদ + নববী/কুদসি (bundle)") {
                go(Page.HADITH)
            }
            row("তাফসির", "বাংলা তাফসির ইবনে কাসির, আহসানুল বায়ান, আল-মুখতাসার + আরবি ইবনে কাসির/তাবারি download pack") {
                go(Page.TAFSIR)
            }
            row("ইসলামিক বইয়ের তালিকা", "ধ্রুপদি বই — কোনটা অ্যাপে আছে, কোনটা শুধু অনলাইন সূত্র, স্পষ্ট লেখা") {
                go(Page.BOOKS)
            }
        }
        section("অডিও ও খোঁজা")
        card {
            row("তিলাওয়াত (Audio Library)", "ক্বারি বাছাই, গতি, সূরা ডাউনলোড করে অফলাইন শোনা") { go(Page.AUDIO) }
            row("সার্চ", "বাংলা/আরবি শব্দ, সূরা:আয়াত (যেমন 2:255), হাদিস নম্বর") { go(Page.SEARCH) }
            row("বুকমার্ক", "সংরক্ষিত আয়াত ও হাদিস") { go(Page.BOOKMARKS) }
            row("সাম্প্রতিক পড়া", "Recently Read") { go(Page.RECENT) }
            row("উৎস ও লাইসেন্স", "কোন পাঠ কোথা থেকে, কী শর্তে") { go(Page.SOURCES) }
        }
        note("সৎ তথ্য: কুরআন ও ছোট দুটি হাদিস সংকলন অ্যাপেই আছে (অফলাইন)। বড় হাদিস সংকলন (মিশকাত/রিয়াদুস সালিহিন/আদাবুল মুফরাদসহ), " +
            "তাফসির ও কিছু আরবি বই একবার ডাউনলোড করলে অফলাইনে চলবে; যেগুলোর বাংলা অনুবাদ নেই সেখানে 'বাংলা অনুবাদ: Not Available' স্পষ্ট লেখা আছে। " +
            "যে বইয়ের পূর্ণ পাঠ অ্যাপে নেই, বইয়ের তালিকায় 'Online Only' লেখা আছে।")
    }

    private fun renderQuran() {
        section("জুয অনুযায়ী")
        card {
            row("30 জুযের শুরু থেকে পড়ুন", "জুয নম্বর বেছে নিন (পরের পর্দায় সূরা খুলবে)") {
                val names: Array<CharSequence> = (1..30).map { "জুয $it" as CharSequence }.toTypedArray()
                AlertDialog.Builder(this@IslamicLibraryActivity)
                    .setTitle("জুয বাছুন")
                    .setItems(names) { _, which ->
                        IslamicDb.io.execute {
                            val a = IslamicDb.juzStart(this@IslamicLibraryActivity, which + 1)
                            runOnUiThread {
                                if (a != null) { curSurah = a.surah; readerShown = a.ayah + 50; go(Page.READER) }
                                else toast("কুরআনের ডেটা এখনো তৈরি হয়নি")
                            }
                        }
                    }.show()
            }
        }
        section("114 সূরা")
        card {
            for (s in 1..114) {
                val rev = if (IslamicCore.SURAH_REVELATION[s - 1] == "Meccan") "মাক্কি" else "মাদানি"
                row("$s. সূরা ${IslamicCore.SURAH_BN[s - 1]}  ${IslamicCore.SURAH_AR[s - 1]}",
                    "${IslamicCore.SURAH_EN[s - 1]} • ${IslamicCore.ayahCount(s)} আয়াত • $rev") {
                    curSurah = s; readerShown = 50; go(Page.READER)
                }
            }
        }
    }

    private fun renderReader() {
        val s = curSurah
        section("সূরা ${IslamicCore.SURAH_BN[s - 1]} ($s) — ${IslamicCore.ayahCount(s)} আয়াত")
        btnRow(
            smallBtn("▶ পুরো সূরা তিলাওয়াত") { IslamicAudio.playSurah(this, s) },
            smallBtn("⬇ অডিও ডাউনলোড") { downloadSurahAudio(s) },
            smallBtn("অর্থ শোনো (TTS)") { speakMeaning(s, 1) }
        )
        note("আরবি: Uthmani পাঠ (AlQuran Cloud) • বাংলা অর্থ: মুহিউদ্দীন খান। তিলাওয়াত: ${IslamicAudio.qariName()} (আসল রেকর্ডিং)।")
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(holder)
        holder.addView(Ui.text(this, "লোড হচ্ছে…", 14f, RTheme.alpha(Color.WHITE, 0.6f)))
        IslamicDb.io.execute {
            val ayahs = IslamicDb.ayahsOfSurah(this, s)
            runOnUiThread {
                if (page != Page.READER || curSurah != s) return@runOnUiThread
                holder.removeAllViews()
                if (ayahs.isEmpty()) {
                    holder.addView(Ui.text(this, "কুরআনের ডেটা এখনো তৈরি হয়নি — একটু পরে আবার খুলুন।",
                        14f, Color.WHITE))
                    return@runOnUiThread
                }
                IslamicDb.touchRecent(this, "surah", s.toString(),
                    "সূরা ${IslamicCore.SURAH_BN[s - 1]} ($s)")
                val show = ayahs.take(readerShown)
                for (a in show) holder.addView(ayahCard(a))
                if (ayahs.size > show.size) {
                    val more = smallBtn("আরো আয়াত দেখাও (${show.size}/${ayahs.size})") {
                        readerShown += 60; render()
                    }
                    holder.addView(more)
                }
            }
        }
    }

    private fun ayahCard(a: IslamicDb.Ayah): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.WHITE, 0.055f), 18,
                RTheme.alpha(pal.accent, 0.22f))
            setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10),
                Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10))
            layoutParams = Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@IslamicLibraryActivity, 8) }
        }
        c.addView(Ui.text(this, "${a.titleBn} • জুয ${a.juz}", 12f, pal.accent2, true))
        c.addView(Ui.text(this, a.arabic, 21f, Color.WHITE).apply {
            gravity = Gravity.END
            setPadding(0, Ui.dp(this@IslamicLibraryActivity, 6), 0, Ui.dp(this@IslamicLibraryActivity, 6))
        })
        c.addView(Ui.text(this, a.bengali, 15f, RTheme.alpha(Color.WHITE, 0.9f)))
        val btns = LinearLayout(this)
        btns.addView(smallBtn("▶ তিলাওয়াত") {
            IslamicAudio.playSurah(this, a.surah, a.ayah)
            IslamicDb.touchRecent(this, "ayah", a.ref, a.titleBn)
        })
        btns.addView(smallBtn("অর্থ শোনো") { speakMeaning(a.surah, a.ayah) })
        val bm = smallBtn(if (IslamicDb.isBookmarked(this, "ayah", a.ref)) "★ বুকমার্ক আছে" else "☆ বুকমার্ক") {
            val added = IslamicDb.toggleBookmark(this, "ayah", a.ref, a.titleBn)
            toast(if (added) "বুকমার্ক যোগ হয়েছে" else "বুকমার্ক সরানো হয়েছে")
            render()
        }
        btns.addView(bm)
        btns.addView(smallBtn("তাফসির") { showTafsir(a) })
        c.addView(btns)
        return c
    }

    private fun speakMeaning(surah: Int, ayah: Int) {
        IslamicDb.io.execute {
            val a = IslamicDb.ayah(this, surah, ayah)
            runOnUiThread {
                if (a == null) { toast("আয়াত পাওয়া যায়নি"); return@runOnUiThread }
                IslamicDb.touchRecent(this, "ayah", a.ref, a.titleBn)
                RegionalTts.speak(this, "${a.titleBn}। অর্থ: ${a.bengali}",
                    { msg -> runOnUiThread { toast(msg) } })
            }
        }
    }

    private fun showTafsir(a: IslamicDb.Ayah) {
        IslamicDb.io.execute {
            val found = IslamicCore.TAFSIR_ID.indices.mapNotNull { i ->
                IslamicDb.tafsir(this, IslamicCore.TAFSIR_ID[i], a.surah, a.ayah)
                    ?.let { IslamicCore.TAFSIR_BN[i] to it }
            }
            runOnUiThread {
                if (found.isEmpty()) {
                    AlertDialog.Builder(this)
                        .setTitle("তাফসির — ${a.titleBn}")
                        .setMessage("এই আয়াতের তাফসির এখনো ডাউনলোড করা নেই। তাফসির পাতা থেকে বাংলা তাফসির ইবনে কাসিরসহ " +
                            "যেকোনো pack ডাউনলোড করুন — তারপর অফলাইনে পড়া যাবে।")
                        .setPositiveButton("তাফসির পাতা") { _, _ -> go(Page.TAFSIR) }
                        .setNegativeButton("বন্ধ", null).show()
                } else {
                    val msg = found.joinToString("\n\n") { (name, text) -> "$name:\n$text" }
                    AlertDialog.Builder(this)
                        .setTitle("তাফসির — ${a.titleBn}")
                        .setMessage(msg)
                        .setPositiveButton("বন্ধ", null).show()
                }
            }
        }
    }

    private fun downloadSurahAudio(surah: Int) {
        if (busy) { toast("আগের ডাউনলোড চলছে…"); return }
        busy = true
        toast("সূরা ${IslamicCore.SURAH_BN[surah - 1]}-এর অডিও ডাউনলোড হচ্ছে…")
        IslamicDb.io.execute {
            val ok = IslamicAudio.downloadSurah(this, surah)
            val total = IslamicCore.ayahCount(surah)
            runOnUiThread {
                busy = false
                toast("ডাউনলোড: $ok/$total আয়াতের অডিও" +
                    if (ok == total) " — এখন অফলাইনেও বাজবে" else " (বাকিগুলো ইন্টারনেটে বাজবে)")
            }
        }
    }

    // ---------------- হাদিস ----------------
    private fun renderHadithCollections() {
        section("হাদিস সংকলন")
        note("বুখারি–মুয়াত্তা: fawazahmed0/hadith-api (Unlicense), আরবি+বাংলা; বাংলা অনুবাদকের নাম dataset-এ নেই। " +
            "মিশকাত/রিয়াদুস সালিহিন/আদাবুল মুফরাদ: OpenITI corpus (CC BY-NC-SA 4.0) থেকে শুধু আরবি মূল পাঠ — " +
            "বাংলা অনুবাদ: Not Available। সংখ্যা গুনে যাচাই করা; কিছু entry-তে পাঠ খালি থাকলে খালি বলেই দেখানো হয়। " +
            "গুরুত্বপূর্ণ হাদিস sunnah.com-এ মিলিয়ে নেওয়ার পরামর্শ থাকে।")
        for (i in IslamicCore.COLL_ID.indices) {
            val id = IslamicCore.COLL_ID[i]
            val count = IslamicDb.hadithCount(this, id)
            val status = when {
                IslamicCore.COLL_BUNDLED[i] && count > 0 -> "অ্যাপে আছে (bundle) • $count entry"
                count > 0 -> "ডাউনলোড করা আছে • $count entry • অফলাইন"
                else -> "ডাউনলোড করা নেই • মোট ${IslamicCore.COLL_COUNT[i]} entry"
            }
            val lang = if (IslamicCore.COLL_HAS_BN[i]) "আরবি + বাংলা" else "শুধু আরবি (বাংলা অনুবাদ: Not Available)"
            val grades = if (IslamicCore.COLL_HAS_GRADES[i]) "grading আছে" else "grading dataset-এ নেই (অজানা)"
            card {
                row("${IslamicCore.COLL_BN[i]} (${IslamicCore.COLL_EN[i]})", "$status • $lang • $grades") {
                    curCollection = id; hadithShown = 50; go(Page.HADITH_ITEMS)
                }
                if (IslamicCore.COLL_NOTE[i].isNotBlank()) {
                    row("⚠ ${IslamicCore.COLL_NOTE[i]}")
                }
            }
            if (count == 0 || IslamicDownloads.isActive(id)) {
                downloadControls(id, IslamicCore.COLL_BN[i])
            }
        }
    }

    private fun renderHadithItems() {
        val idx = IslamicCore.collIndex(curCollection)
        val name = if (idx >= 0) IslamicCore.COLL_BN[idx] else curCollection
        section(name)
        val count = IslamicDb.hadithCount(this, curCollection)
        if (count == 0) {
            note("এই সংকলন এখনো ডাউনলোড করা নেই, তাই পাঠ দেখানো যাচ্ছে না (ভুয়া পাঠ দেওয়া হয় না)।" +
                if (idx >= 0 && !IslamicCore.COLL_HAS_BN[idx]) " বাংলা অনুবাদ: Not Available — আরবি মূল পাঠই নামবে।" else "")
            downloadControls(curCollection, name)
            return
        }
        note("মোট $count entry ডাউনলোড/bundle করা আছে। নম্বর ধরে খুঁজতে সার্চ ব্যবহার করুন।")
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(holder)
        holder.addView(Ui.text(this, "লোড হচ্ছে…", 14f, RTheme.alpha(Color.WHITE, 0.6f)))
        val coll = curCollection
        val showN = hadithShown
        IslamicDb.io.execute {
            val items = IslamicDb.hadithList(this, coll, showN, 0)
            runOnUiThread {
                if (page != Page.HADITH_ITEMS || curCollection != coll) return@runOnUiThread
                holder.removeAllViews()
                for (h in items) holder.addView(hadithCard(h))
                if (count > items.size) {
                    holder.addView(smallBtn("আরো দেখাও (${items.size}/$count)") {
                        hadithShown += 50; render()
                    })
                }
            }
        }
    }

    private fun hadithCard(h: IslamicDb.Hadith): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.WHITE, 0.055f), 18,
                RTheme.alpha(pal.accent, 0.22f))
            setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10),
                Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10))
            layoutParams = Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@IslamicLibraryActivity, 8) }
        }
        val gradeTxt = if (h.grades.isBlank()) IslamicCore.gradeLabelBn(h.grades)
            else "${IslamicCore.gradeLabelBn(h.grades)} — ${h.grades}"
        c.addView(Ui.text(this, "${h.titleBn}" + if (h.bookName.isNotBlank()) " • অধ্যায়: ${h.bookName}" else "",
            12.5f, pal.accent2, true))
        c.addView(Ui.text(this, "মান (grading): $gradeTxt", 12f, pal.gold))
        if (h.arabic.isNotBlank()) c.addView(Ui.text(this, h.arabic, 18f, Color.WHITE).apply {
            gravity = Gravity.END
            setPadding(0, Ui.dp(this@IslamicLibraryActivity, 6), 0, Ui.dp(this@IslamicLibraryActivity, 6))
        }) else c.addView(Ui.text(this, "(আরবি পাঠ dataset-এ খালি)", 13f, RTheme.alpha(Color.WHITE, 0.5f)))
        if (h.bengali.isNotBlank()) c.addView(Ui.text(this, h.bengali, 15f, RTheme.alpha(Color.WHITE, 0.9f)))
        else c.addView(Ui.text(this, "বাংলা অনুবাদ: Not Available", 13f, RTheme.alpha(Color.WHITE, 0.5f)))
        val btns = LinearLayout(this)
        btns.addView(smallBtn("বাংলা শোনো (TTS)") {
            IslamicDb.touchRecent(this, "hadith", h.ref, h.titleBn)
            val text = if (h.bengali.isNotBlank()) h.bengali else "এই হাদিসের বাংলা অনুবাদ Not Available।"
            RegionalTts.speak(this, "${h.titleBn}। $text", { msg -> runOnUiThread { toast(msg) } })
        })
        btns.addView(smallBtn(if (IslamicDb.isBookmarked(this, "hadith", h.ref)) "★ বুকমার্ক আছে" else "☆ বুকমার্ক") {
            val added = IslamicDb.toggleBookmark(this, "hadith", h.ref, h.titleBn)
            toast(if (added) "বুকমার্ক যোগ হয়েছে" else "বুকমার্ক সরানো হয়েছে")
            render()
        })
        c.addView(btns)
        return c
    }

    // ---------------- তাফসির / বই ----------------
    private fun renderTafsir() {
        section("তাফসির (download pack)")
        note("প্রতি আয়াতের তাফসির; ডাউনলোডের পর আয়াতের কার্ডে 'তাফসির' বোতামে অফলাইনে পড়া যায়। " +
            "বাংলা/আরবি ইবনে কাসির ও তাবারি: spa5k/tafsir_api (MIT repo; মূল উৎস QUL/quran.com, " +
            "অনুবাদক/প্রকাশকের কৃতিত্বসহ, ব্যক্তিগত/অবাণিজ্যিক ব্যবহার)। মুয়াসসার/জালালাইন/কুরতুবি: AlQuran Cloud। " +
            "প্রতিটি pack-এ 6236 আয়াতের তাফসির যাচাই করা (বড় pack-এর আকার দেখে নিন)।")
        for (i in IslamicCore.TAFSIR_ID.indices) {
            val ed = IslamicCore.TAFSIR_ID[i]
            val n = IslamicDb.tafsirCount(this, ed)
            val pack = "tafsir:$ed"
            card {
                row(IslamicCore.TAFSIR_BN[i],
                    if (n > 0) "ডাউনলোড করা আছে • $n আয়াতের তাফসির • অফলাইন" +
                        if (n < IslamicCore.TAFSIR_EXPECTED) " • ⚠ অসম্পূর্ণ" else ""
                    else "ডাউনলোড করা নেই • প্রায় ${IslamicCore.TAFSIR_MB[i]}MB")
            }
            if (n == 0 || IslamicDownloads.isActive(pack)) {
                downloadControls(pack, "তাফসির")
            }
        }
        section("যা নেওয়া হয়নি (স্পষ্টভাবে)")
        card {
            row("তাফসির ফাতহুল মাজিদ (বাংলা)",
                "dataset-এ মাত্র 204 আয়াতের entry পাওয়া গেছে (অসম্পূর্ণ) বলে pack দেওয়া হয়নি — সম্পূর্ণ বলে দাবি করা হয় না।")
        }
    }

    private fun renderBooks() {
        section("ইসলামিক বইয়ের লাইব্রেরি — সত্য অবস্থা")
        note("যে বইয়ের যাচাই করা পাঠ download pack হিসেবে আছে, সেটা নামালে অফলাইনে পড়া যাবে (আরবি মূল পাঠ; বাংলা অনুবাদ: Not Available)। " +
            "যার পূর্ণ পাঠ অ্যাপে নেই, সেখানে 'Online Only' স্পষ্ট লেখা — কোনোটাকেই সম্পূর্ণ আছে বলা হয় না।")
        var lastCat = ""
        for (i in IslamicCore.BOOK_TITLE.indices) {
            if (IslamicCore.BOOK_CAT[i] != lastCat) {
                lastCat = IslamicCore.BOOK_CAT[i]
                section(lastCat)
            }
            val status = IslamicCore.BOOK_STATUS[i]
            val statusText = when {
                status.startsWith("hadith:") -> {
                    val coll = status.removePrefix("hadith:")
                    val count = IslamicDb.hadithCount(this, coll)
                    if (count > 0) "অ্যাপে ডাউনলোড করা আছে ($count entry) • আরবি মূল পাঠ"
                    else "Download pack (আরবি মূল পাঠ) — হাদিস পাতা থেকে নামান"
                }
                status.startsWith("book:") -> {
                    val bookId = status.removePrefix("book:")
                    val count = IslamicDb.bookChapterCount(this, bookId)
                    if (count > 0) "ডাউনলোড করা আছে ($count অধ্যায়) • অফলাইন • আরবি মূল পাঠ"
                    else "Download pack (আরবি মূল পাঠ, OpenITI CC BY-NC-SA 4.0)"
                }
                else -> "Online Only — পূর্ণ পাঠ অ্যাপে নেই"
            }
            card {
                row(IslamicCore.BOOK_TITLE[i], "${IslamicCore.BOOK_AUTHOR[i]} • $statusText") {
                    when {
                        status.startsWith("hadith:") -> {
                            curCollection = status.removePrefix("hadith:")
                            hadithShown = 50; go(Page.HADITH_ITEMS)
                        }
                        status.startsWith("book:") -> {
                            curBook = status.removePrefix("book:")
                            bookShown = 30; go(Page.BOOK_READER)
                        }
                        IslamicCore.BOOK_URL[i].isNotBlank() -> {
                            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(IslamicCore.BOOK_URL[i]))) }
                            catch (_: Exception) { toast("লিংক খোলা গেল না") }
                        }
                    }
                }
            }
            if (status.startsWith("book:")) {
                val bookId = status.removePrefix("book:")
                val pack = "book:$bookId"
                if (IslamicDb.bookChapterCount(this, bookId) == 0 || IslamicDownloads.isActive(pack)) {
                    downloadControls(pack, IslamicCore.BOOK_TITLE[i])
                }
            }
        }
    }

    private fun renderBookReader() {
        val idx = IslamicCore.bookPackIndex(curBook)
        val title = if (idx >= 0) IslamicCore.BOOK_PACK_BN[idx] else curBook
        section(title)
        val count = IslamicDb.bookChapterCount(this, curBook)
        if (count == 0) {
            note("এই বই এখনো ডাউনলোড করা নেই। আরবি মূল পাঠ (OpenITI, CC BY-NC-SA 4.0); বাংলা অনুবাদ: Not Available।")
            downloadControls("book:$curBook", title)
            return
        }
        note("মোট $count অধ্যায় ডাউনলোড করা আছে • অফলাইন • আরবি মূল পাঠ (বাংলা অনুবাদ: Not Available)")
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(holder)
        holder.addView(Ui.text(this, "লোড হচ্ছে…", 14f, RTheme.alpha(Color.WHITE, 0.6f)))
        val book = curBook
        val showN = bookShown
        IslamicDb.io.execute {
            val chapters = IslamicDb.bookChapters(this, book, showN)
            runOnUiThread {
                if (page != Page.BOOK_READER || curBook != book) return@runOnUiThread
                holder.removeAllViews()
                for ((chTitle, chText) in chapters) {
                    val c = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.WHITE, 0.055f), 18,
                            RTheme.alpha(pal.accent, 0.22f))
                        setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10),
                            Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10))
                        layoutParams = Ui.lp(Ui.MATCH, Ui.WRAP).apply {
                            topMargin = Ui.dp(this@IslamicLibraryActivity, 8)
                        }
                    }
                    c.addView(Ui.text(this, chTitle, 14f, pal.accent2, true))
                    c.addView(Ui.text(this, chText, 16f, Color.WHITE).apply {
                        gravity = Gravity.END
                        setPadding(0, Ui.dp(this@IslamicLibraryActivity, 6), 0,
                            Ui.dp(this@IslamicLibraryActivity, 6))
                    })
                    holder.addView(c)
                }
                if (count > chapters.size) {
                    holder.addView(smallBtn("আরো অধ্যায় দেখাও (${chapters.size}/$count)") {
                        bookShown += 30; render()
                    })
                }
            }
        }
    }

    // ---------------- অডিও / সার্চ / বুকমার্ক ----------------
    private fun renderAudio() {
        section("ক্বারি বাছুন (আসল রেকর্ডিং)")
        card {
            for (i in IslamicCore.QARI_ID.indices) {
                val sel = IslamicAudio.qariId == IslamicCore.QARI_ID[i]
                row((if (sel) "✓ " else "") + IslamicCore.QARI_BN[i],
                    "Islamic Network CDN • ব্যক্তিগত/শিক্ষামূলক ব্যবহার") {
                    IslamicAudio.qariId = IslamicCore.QARI_ID[i]
                    toast("ক্বারি: ${IslamicCore.QARI_BN[i]}")
                    render()
                }
            }
        }
        section("গতি (playback speed)")
        btnRow(*listOf(0.75f, 1.0f, 1.25f, 1.5f).map { sp ->
            smallBtn("${sp}×") { IslamicAudio.setSpeed(this, sp); refreshPlayer() }
        }.toTypedArray())
        section("অফলাইন অডিও")
        note("এই ক্বারির ডাউনলোড করা আয়াত: ${IslamicAudio.downloadedCount(this)}টি। " +
            "সূরার পাতা থেকে 'অডিও ডাউনলোড' চাপলে সেই সূরা অফলাইনে বাজবে। ডাউনলোড না করা আয়াত ইন্টারনেটে stream হয়।")
        btnRow(smallBtn("সূরা বেছে তিলাওয়াত") { go(Page.QURAN) },
            smallBtn("⏹ সব বন্ধ") { IslamicAudio.stop(this); refreshPlayer() })
        section("বাংলা অর্থ ও হাদিস শোনা")
        note("বাংলা অর্থ/হাদিস ফোনের নিজস্ব TTS কণ্ঠে পড়া হয় (আয়াত/হাদিস কার্ডে 'অর্থ শোনো'/'বাংলা শোনো')। " +
            "এটি কোনো ক্বারির কণ্ঠ নয় এবং কণ্ঠ-অনুকরণও নয়। বাংলা তিলাওয়াত-অনুবাদের যাচাই করা অডিও edition পাওয়া যায়নি।")
    }

    private fun renderSearch() {
        section("সার্চ (অফলাইন)")
        val input = EditText(this).apply {
            hint = "শব্দ, অথবা 2:255, অথবা সূরার নাম…"
            setHintTextColor(RTheme.alpha(Color.WHITE, 0.4f))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.WHITE, 0.07f), 16,
                RTheme.alpha(pal.accent, 0.4f))
            setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 12),
                Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 12))
        }
        if (searchQuery.isNotBlank()) input.setText(searchQuery)
        body.addView(input, Ui.lp(Ui.MATCH, Ui.WRAP))
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val searchBtn = smallBtn("খুঁজো") {
            val q = input.text.toString().trim()
            if (q.isEmpty()) return@smallBtn
            results.removeAllViews()
            results.addView(Ui.text(this, "খোঁজা হচ্ছে…", 14f, RTheme.alpha(Color.WHITE, 0.6f)))
            IslamicDb.io.execute {
                val ayahs = IslamicDb.searchAyahs(this, q, 30)
                val hadiths = IslamicDb.searchHadith(this, q, null, 30)
                runOnUiThread {
                    results.removeAllViews()
                    if (ayahs.isEmpty() && hadiths.isEmpty()) {
                        results.addView(Ui.text(this,
                            "কিছু পাওয়া যায়নি। হাদিস সংকলন ডাউনলোড করা না থাকলে হাদিসে খোঁজা যাবে না।",
                            14f, Color.WHITE))
                    }
                    if (ayahs.isNotEmpty()) {
                        results.addView(Ui.text(this, "কুরআন (${ayahs.size})", 14f, pal.accent, true))
                        ayahs.forEach { results.addView(ayahCard(it)) }
                    }
                    if (hadiths.isNotEmpty()) {
                        results.addView(Ui.text(this, "হাদিস (${hadiths.size})", 14f, pal.accent, true))
                        hadiths.forEach { results.addView(hadithCard(it)) }
                    }
                }
            }
        }
        btnRow(searchBtn)
        body.addView(results)
        if (searchQuery.isNotBlank()) {
            val q = searchQuery
            searchQuery = ""
            input.post { if (q.isNotBlank()) searchBtn.performClick() }
        }
        note("উদাহরণ: 'নামাজ', 'ধৈর্য', '2:255', 'আয়াতুল কুরসি' (সূরা বাকারা), আরবি শব্দও চলবে।")
    }

    private fun renderMarks(bookmarks: Boolean) {
        section(if (bookmarks) "বুকমার্ক" else "সাম্প্রতিক পড়া / চালিয়ে পড়ুন")
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(holder)
        IslamicDb.io.execute {
            val marks = if (bookmarks) IslamicDb.bookmarks(this) else IslamicDb.recent(this)
            runOnUiThread {
                holder.removeAllViews()
                if (marks.isEmpty()) {
                    holder.addView(Ui.text(this,
                        if (bookmarks) "এখনো বুকমার্ক নেই। আয়াত/হাদিস কার্ডে ☆ বুকমার্ক চাপুন।"
                        else "এখনো কিছু পড়া হয়নি।",
                        14f, Color.WHITE))
                    return@runOnUiThread
                }
                val c = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.rounded(this@IslamicLibraryActivity, RTheme.alpha(Color.WHITE, 0.055f), 20,
                        RTheme.alpha(pal.accent, 0.28f))
                    setPadding(Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10),
                        Ui.dp(this@IslamicLibraryActivity, 14), Ui.dp(this@IslamicLibraryActivity, 10))
                }
                for (m in marks) {
                    c.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(Ui.dp(this@IslamicLibraryActivity, 4), Ui.dp(this@IslamicLibraryActivity, 9),
                            Ui.dp(this@IslamicLibraryActivity, 4), Ui.dp(this@IslamicLibraryActivity, 9))
                        addView(Ui.text(this@IslamicLibraryActivity, m.title, 15.5f, Color.WHITE))
                        addView(Ui.text(this@IslamicLibraryActivity, m.ref, 12f, RTheme.alpha(Color.WHITE, 0.55f)))
                        setOnClickListener { openMark(m) }
                    })
                }
                holder.addView(c)
            }
        }
    }

    private fun openMark(m: IslamicDb.Mark) {
        when (m.kind) {
            "surah" -> { curSurah = m.ref.toIntOrNull() ?: 1; readerShown = 50; go(Page.READER) }
            "ayah" -> {
                val p = m.ref.split(":")
                curSurah = p.getOrNull(0)?.toIntOrNull() ?: 1
                readerShown = (p.getOrNull(1)?.toIntOrNull() ?: 1) + 50
                go(Page.READER)
            }
            "hadith" -> {
                curCollection = m.ref.substringBefore(":")
                hadithShown = 50
                go(Page.HADITH_ITEMS)
            }
        }
    }

    private fun renderSources() {
        section("উৎস ও লাইসেন্স")
        card {
            row("কুরআন আরবি (Uthmani) + বাংলা অর্থ (মুহিউদ্দীন খান)",
                "AlQuran Cloud (api.alquran.cloud) থেকে যাচাই করে bundle: 114 সূরা, 6236 আয়াত। শর্ত: পাঠ অপরিবর্তিত, অনুবাদকের নামসহ কৃতিত্ব। Tanzil পাঠ CC BY 3.0 (verbatim, tanzil.net-এর লিংকসহ)।")
            row("হাদিস dataset",
                "বুখারি–মুয়াত্তা: fawazahmed0/hadith-api (GitHub, Unlicense/public domain); বাংলা অনুবাদকের নাম dataset-এ নেই। " +
                "মিশকাত (6234 entry), রিয়াদুস সালিহিন (1895 entry), আদাবুল মুফরাদ (1338 entry): OpenITI corpus " +
                "(CC BY-NC-SA 4.0 — কৃতিত্বসহ, অবাণিজ্যিক, একই শর্তে ভাগ) থেকে শুধু আরবি মূল পাঠ; বাংলা অনুবাদ: Not Available। " +
                "মিশকাত ও আদাবুল মুফরাদে আলবানির grading আছে; রিয়াদে grading নেই (অজানা)।")
            row("তিলাওয়াত অডিও",
                "Islamic Network CDN (cdn.islamic.network)। শর্ত অনুযায়ী ব্যক্তিগত/শিক্ষামূলক ব্যবহার; কপিরাইট ক্বারিদের, বাণিজ্যিক পণ্যে তারা সরাতে বলতে পারেন।")
            row("তাফসির",
                "বাংলা ইবনে কাসির (তাওহীদ পাবলিকেশন্স), আহসানুল বায়ান (বায়ান ফাউন্ডেশন), আল-মুখতাসার, আবু বকর যাকারিয়া এবং " +
                "আরবি ইবনে কাসির/তাবারি: spa5k/tafsir_api (MIT repo; মূল উৎস QUL/quran.com, ব্যক্তিগত/অবাণিজ্যিক ব্যবহার, কৃতিত্বসহ), " +
                "প্রতিটিতে 6236 আয়াত যাচাই করা। মুয়াসসার/জালালাইন/কুরতুবি: AlQuran Cloud। ফাতহুল মাজিদ (বাংলা) অসম্পূর্ণ (204 entry) বলে নেওয়া হয়নি।")
            row("আরবি বই (আকিদা/ফিকহ/দোয়া)",
                "আল-আকিদা আল-ওয়াসিতিয়্যা, মিনহাজুত তালিবিন, আল-আযকার: OpenITI corpus (CC BY-NC-SA 4.0), শুধু আরবি মূল পাঠ।")
            row("যা নেই / Online Only",
                "সিরাত, সাহাবিদের জীবনী, ইতিহাস ও অন্য ধ্রুপদি বইয়ের পূর্ণ পাঠ অ্যাপে নেই — বইয়ের তালিকায় 'Online Only' লেখা আছে। " +
                "মিশকাত/রিয়াদ/আদাবুল মুফরাদের বাংলা অনুবাদ: Not Available।")
        }
        btnRow(smallBtn("tanzil.net") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://tanzil.net"))) } catch (_: Exception) { }
        }, smallBtn("alquran.cloud শর্ত") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://alquran.cloud/terms-and-conditions"))) } catch (_: Exception) { }
        })
    }
}
