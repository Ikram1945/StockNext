package com.ikram.myapp

import android.content.Context
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Keadaan satu saham: pasar + posisi milik pengguna di saham itu.
 *
 * Mesin pasar v2 (bukan lagi acak murni):
 * - momentum: arah gerak yang menetap dan berubah pelan-pelan.
 * - fase bandar: siklus akumulasi -> markup (pump) -> distribusi
 *   -> dump -> netral, masing-masing punya bias arah, lama, dan
 *   tingkat keramaian (volatilitas) sendiri.
 * - berita: kejadian acak (laba, dividen, harga komoditas, rumor)
 *   yang mendorong momentum ke arah sentimennya selama beberapa
 *   saat, lengkap dengan judul yang ditampilkan ke pengguna.
 */
class SahamState(
    val kode: String,
    val nama: String,
    val lembarBeredar: Long,
    var harga: Int,
    var prevClose: Int,
    var open: Int,
    var high: Int,
    var low: Int,
    var volume: Long,
    var value: Long,
    var lot: Int = 0,
    var hargaRata: Double = 0.0,
    // --- mesin pasar v2 ---
    var momentum: Double = 0.0,
    var volatil: Double = 1.0,
    var fase: Int = 0,
    var sisaFase: Int = 30,
    var berita: String = "",
    var sisaBerita: Int = 0,
    var sentimenBerita: Int = 0,
    var kuatBerita: Int = 0
)

object DataSaham {

    private const val PREF = "saham"

    // Fase bandar
    const val FASE_NETRAL = 0
    const val FASE_AKUMULASI = 1
    const val FASE_PUMP = 2
    const val FASE_DISTRIBUSI = 3
    const val FASE_DUMP = 4

    var saldo: Long = 100_000_000L

    /** Untung/rugi yang sudah terkunci dari semua penjualan, selamanya. */
    var realizedPl: Long = 0L

    /** Total uang yang pernah ditambahkan sebagai modal sendiri. */
    var totalTopUp: Long = 0L

    // ===== Pinjaman bank & skor kredit =====
    // Skor kredit (50..1000, awal 700) menentukan limit dan bunga.
    // Bayar angsuran tepat waktu menaikkan skor; gagal bayar
    // menurunkannya; disita menghancurkannya. Satu angsuran jatuh
    // tempo tiap 60 detik waktu aplikasi berjalan. Gagal bayar 2x
    // berturut-turut -> bank menyita semua aset untuk melunasi utang.
    var skorKredit: Int = 700
    var pinjamanAktif: Boolean = false
    var sisaUtang: Long = 0L
    var angsuranPerPeriode: Long = 0L
    var sisaTenor: Int = 0
    var tunggakan: Int = 0
    var detikKeAngsuran: Double = 0.0
    var bungaPinjaman: Double = 0.0

    /** Limit pinjaman menurut skor kredit saat ini. */
    fun limitKredit(): Long = when {
        skorKredit >= 800 -> 200_000_000L
        skorKredit >= 650 -> 100_000_000L
        skorKredit >= 500 -> 50_000_000L
        skorKredit >= 350 -> 25_000_000L
        else -> 10_000_000L
    }

    /** Bunga flat per angsuran menurut skor kredit saat ini. */
    fun bungaPerAngsuran(): Double = when {
        skorKredit >= 800 -> 0.02
        skorKredit >= 650 -> 0.03
        skorKredit >= 500 -> 0.04
        skorKredit >= 350 -> 0.05
        else -> 0.06
    }

    fun labelSkor(): String = when {
        skorKredit >= 800 -> "Sangat Baik"
        skorKredit >= 650 -> "Baik"
        skorKredit >= 500 -> "Cukup"
        skorKredit >= 350 -> "Buruk"
        else -> "Sangat Buruk"
    }

    private val formatAngka = NumberFormat.getIntegerInstance(Locale("in", "ID"))
    private fun rp(v: Long): String = "Rp " + formatAngka.format(v)

    /** Riwayat: entri dipisah ';', format JENIS|KODE|LOT|HARGA|WAKTU. */
    var riwayat: String = ""

    /** Cap waktu (epoch milidetik) keadaan ini terakhir disimpan.
     *  Inilah jantung mekanisme waktu kalender: saat aplikasi
     *  dibuka lagi, selisih waktu sejak cap ini = lamanya pasar
     *  "berjalan tanpa ditonton", dan selisih itu disimulasikan
     *  ulang oleh kejarWaktu() — tanpa server, tanpa internet,
     *  murni dari jam dan kalender HP. */
    var terakhirAktif: Long = 0L

    /** Laporan "selama kamu pergi" hasil kejarWaktu(); ditampilkan
     *  sekali oleh menu aset lewat ambilLaporanPulang(). */
    var laporanPulang: String = ""

    val bbca = SahamState(
        "BBCA", "PT Bank Central Asia Tbk.", 123_270_000_000L,
        9875, 9750, 9750, 9875, 9750, 82_400_000L, 812_000_000_000L
    )
    val bumi = SahamState(
        "BUMI", "PT Bumi Resources Tbk.", 371_320_000_000L,
        150, 146, 146, 150, 146, 512_000_000L, 76_800_000_000L
    )

    val semua: List<SahamState> get() = listOf(bbca, bumi)

    fun dari(kode: String?): SahamState = if (kode == "BUMI") bumi else bbca

    fun totalNilaiSaham(): Long = semua.sumOf { it.lot * 100L * it.harga }

    /** Untung/rugi mengambang dari semua saham yang sedang dipegang. */
    fun plBerjalan(): Long = semua.sumOf {
        if (it.lot > 0) ((it.harga - it.hargaRata) * it.lot * 100).toLong()
        else 0L
    }

    /** Modal yang pernah masuk: modal awal + semua top up. */
    fun totalModal(): Long = 100_000_000L + totalTopUp

    /** Keuntungan bersih seumur hidup = aset bersih (dikurangi
     *  utang bank yang masih berjalan) - total modal sendiri. */
    fun keuntunganSeumurHidup(): Long =
        (saldo + totalNilaiSaham() - sisaUtang) - totalModal()

    // ===== Mesin pinjaman =====

    /** Mengajukan pinjaman: dana cair ke saldo; utang = pokok +
     *  bunga (per angsuran x 6) sesuai skor kredit saat mengajukan. */
    fun ajukanPinjaman(c: Context, nominal: Long): Boolean {
        if (pinjamanAktif) return false
        if (nominal > limitKredit()) return false
        bungaPinjaman = bungaPerAngsuran()
        saldo += nominal
        val total = (nominal * (1.0 + bungaPinjaman * 6)).toLong()
        sisaUtang = total
        angsuranPerPeriode = (total + 5) / 6
        sisaTenor = 6
        tunggakan = 0
        detikKeAngsuran = 0.0
        pinjamanAktif = true
        simpan(c)
        return true
    }

    /** Jam pinjaman berjalan; dipanggil tiap langkah timer (1,5 detik)
     *  dari halaman mana pun yang sedang tampil. Mengembalikan teks
     *  kejadian penting (angsuran terbayar / gagal / sita / lunas). */
    fun prosesDetik(c: Context, detik: Double): String? {
        if (!pinjamanAktif) return null
        detikKeAngsuran += detik
        if (detikKeAngsuran < 60.0) return null
        detikKeAngsuran = 0.0
        return prosesSatuAngsuran(c)
    }

    /** Membayar satu angsuran sekarang juga (tombol manual). */
    fun bayarAngsuranManual(c: Context): String {
        if (!pinjamanAktif) return "Tidak ada pinjaman aktif."
        detikKeAngsuran = 0.0
        return prosesSatuAngsuran(c)
    }

    private fun prosesSatuAngsuran(c: Context): String {
        val bayar = minOf(angsuranPerPeriode, sisaUtang)
        if (saldo >= bayar) {
            saldo -= bayar
            sisaUtang -= bayar
            sisaTenor--
            tunggakan = 0
            skorKredit = minOf(1000, skorKredit + 8)
            if (sisaUtang <= 0L || sisaTenor <= 0) {
                pinjamanAktif = false
                sisaUtang = 0L
                sisaTenor = 0
                angsuranPerPeriode = 0L
                skorKredit = minOf(1000, skorKredit + 40)
                simpan(c)
                return "🏦 Pinjaman bank LUNAS. Skor kredit naik jadi $skorKredit."
            }
            simpan(c)
            return "🏦 Angsuran ${rp(bayar)} terbayar. Sisa tenor $sisaTenor kali."
        }

        // Saldo tidak cukup: tunggakan + denda 5% dari angsuran.
        tunggakan++
        skorKredit = maxOf(50, skorKredit - 60)
        val denda = bayar * 5 / 100
        sisaUtang += denda
        if (tunggakan >= 2) {
            // PENYITAAN: semua saham dijual paksa, saldo diambil bank.
            var hasil = saldo
            for (s in semua) {
                if (s.lot > 0) {
                    realizedPl += ((s.harga - s.hargaRata) * s.lot * 100).toLong()
                    hasil += s.lot * 100L * s.harga
                    s.lot = 0
                    s.hargaRata = 0.0
                }
            }
            saldo = hasil - minOf(hasil, sisaUtang)
            pinjamanAktif = false
            sisaUtang = 0L
            sisaTenor = 0
            tunggakan = 0
            angsuranPerPeriode = 0L
            skorKredit = maxOf(50, skorKredit - 250)
            simpan(c)
            return "⚠️ BANK MENYITA ASETMU! Semua saham dijual paksa " +
                "dan saldo diambil untuk melunasi utang."
        }
        simpan(c)
        return "⚠️ GAGAL membayar angsuran ${rp(bayar)}! Denda ${rp(denda)}. " +
            "Sekali lagi gagal berturut-turut, bank menyita asetmu."
    }

    // ===== Mesin pasar v2 =====

    /** Fraksi harga BEI: besaran langkah harga menurut tingkat harga. */
    fun fraksi(h: Int): Int = when {
        h < 200 -> 1
        h < 500 -> 2
        h < 2000 -> 5
        h < 5000 -> 10
        else -> 25
    }

    /** Bias arah tiap fase bandar, dalam satuan fraksi per langkah. */
    private fun biasFase(fase: Int): Double = when (fase) {
        FASE_AKUMULASI -> 0.8
        FASE_PUMP -> 3.0
        FASE_DISTRIBUSI -> -0.6
        FASE_DUMP -> -3.2
        else -> 0.0
    }

    private fun gantiFase(s: SahamState) {
        val r = Random.nextInt(100)
        when {
            r < 38 -> { s.fase = FASE_NETRAL; s.sisaFase = Random.nextInt(20, 51); s.volatil = 1.0 }
            r < 58 -> { s.fase = FASE_AKUMULASI; s.sisaFase = Random.nextInt(30, 61); s.volatil = 0.7 }
            r < 70 -> { s.fase = FASE_PUMP; s.sisaFase = Random.nextInt(8, 17); s.volatil = 1.6 }
            r < 86 -> { s.fase = FASE_DISTRIBUSI; s.sisaFase = Random.nextInt(25, 46); s.volatil = 1.2 }
            else -> { s.fase = FASE_DUMP; s.sisaFase = Random.nextInt(8, 17); s.volatil = 1.7 }
        }
    }

    private val beritaPasarPos = listOf(
        "IHSG menguat ditopang saham-saham blue chip",
        "Investor asing kembali masuk ke bursa",
        "BI tahan suku bunga, pasar merespons lega",
        "Sentimen global membaik, bursa Asia hijau"
    )
    private val beritaPasarNeg = listOf(
        "Ketidakpastian global menekan bursa",
        "Asing catat jual bersih, IHSG tertekan",
        "Investor wait and see jelang data ekonomi AS"
    )
    private val beritaBbcaPos = listOf(
        "Laba BBCA naik, pertumbuhan kredit tetap sehat",
        "BBCA umumkan dividen besar tahun ini",
        "Analis menaikkan target harga BBCA",
        "Dana asing masuk besar-besaran ke BBCA",
        "Pengguna digital BBCA melonjak, fee based income naik"
    )
    private val beritaBbcaNeg = listOf(
        "Rumor kredit macet menekan saham BBCA",
        "Asing jualan, BBCA tertekan sejak pagi",
        "Suku bunga naik, sektor perbankan tertekan",
        "Laba BBCA di bawah ekspektasi analis"
    )
    private val beritaBumiPos = listOf(
        "Harga batu bara dunia melonjak tajam",
        "BUMI kantongi kontrak ekspor besar",
        "Produksi BUMI naik, beban utang berkurang",
        "Permintaan batu bara India dan Tiongkok meningkat"
    )
    private val beritaBumiNeg = listOf(
        "Harga batu bara dunia anjlok",
        "Pemerintah membatasi ekspor batu bara",
        "BUMI terlilit utang, saham tertekan",
        "Cuaca buruk mengganggu operasional tambang BUMI"
    )

    private fun munculkanBerita(s: SahamState) {
        val positif = Random.nextBoolean()
        s.sentimenBerita = if (positif) 1 else -1
        // Kekuatan 1..3, yang tengah paling sering.
        s.kuatBerita = when (Random.nextInt(10)) {
            in 0..2 -> 1
            in 3..7 -> 2
            else -> 3
        }
        s.sisaBerita = 10 + s.kuatBerita * 4
        val dariPasar = Random.nextFloat() < 0.25f
        s.berita = when {
            dariPasar && positif -> beritaPasarPos.random()
            dariPasar -> beritaPasarNeg.random()
            s.kode == "BUMI" && positif -> beritaBumiPos.random()
            s.kode == "BUMI" -> beritaBumiNeg.random()
            positif -> beritaBbcaPos.random()
            else -> beritaBbcaNeg.random()
        }
        // Berita kuat memberi sentakan awal pada momentum.
        if (s.kuatBerita == 3) s.momentum += s.sentimenBerita * 1.2
    }

    /** Teks situasi untuk jalur berita di layar. */
    fun teksSituasi(s: SahamState): String {
        if (s.sisaBerita > 0 && s.berita.isNotEmpty()) return "📰 " + s.berita
        return when (s.fase) {
            FASE_AKUMULASI ->
                "Bandar terpantau mengakumulasi — harga merangkak pelan."
            FASE_PUMP ->
                "Bandar mengangkat harga (markup) — kenaikan tajam!"
            FASE_DISTRIBUSI ->
                "Bandar mulai distribusi — harga tertahan di puncak."
            FASE_DUMP ->
                "Bandar membuang barang — harga ditekan turun!"
            else -> "Pasar berjalan normal, belum ada katalis."
        }
    }

    /** Warna situasi: 1 = hijau, -1 = merah, 0 = netral. */
    fun warnaSituasi(s: SahamState): Int {
        if (s.sisaBerita > 0 && s.berita.isNotEmpty()) return s.sentimenBerita
        return when (s.fase) {
            FASE_AKUMULASI, FASE_PUMP -> 1
            FASE_DISTRIBUSI, FASE_DUMP -> -1
            else -> 0
        }
    }

    /** Menggerakkan harga satu saham satu langkah. True bila berubah. */
    fun gerakkanHarga(s: SahamState): Boolean {
        // 1) Siklus fase bandar
        if (s.sisaFase > 0) s.sisaFase--
        if (s.sisaFase <= 0) gantiFase(s)

        // 2) Berita: hitung mundur, sesekali muncul yang baru
        if (s.sisaBerita > 0) s.sisaBerita--
        if (s.sisaBerita <= 0) {
            s.berita = ""
            s.sentimenBerita = 0
            s.kuatBerita = 0
            if (Random.nextFloat() < 0.03f) munculkanBerita(s)
        }

        // 3) Momentum bergerak pelan menuju targetnya
        val biasBerita = if (s.sisaBerita > 0)
            s.sentimenBerita * (0.6 + 0.6 * s.kuatBerita) else 0.0
        val target = biasFase(s.fase) + biasBerita
        s.momentum += (target - s.momentum) * 0.12
        // Sentakan bandar yang langka (order besar tiba-tiba)
        if (Random.nextFloat() < 0.015f) {
            s.momentum += Random.nextDouble(-2.5, 2.5)
        }
        s.momentum = s.momentum.coerceIn(-4.5, 4.5)

        // 4) Langkah harga = kebisingan pasar + momentum
        val ramai = if (s.sisaBerita > 0) 1.25 else 1.0
        val bising = Random.nextInt(-3, 4) * s.volatil * ramai
        val langkah = (bising + s.momentum).roundToInt()
        var baru = s.harga + langkah * fraksi(s.harga)

        // Batas ARA/ARB disederhanakan: +/-20% dari prev close.
        val batasBawah = s.prevClose * 80 / 100
        val batasAtas = s.prevClose * 120 / 100
        baru = baru.coerceIn(batasBawah, batasAtas)
        val f = fraksi(baru)
        baru = (baru / f) * f
        if (baru == s.harga) return false
        s.harga = baru

        if (s.harga > s.high) s.high = s.harga
        if (s.harga < s.low) s.low = s.harga

        val tambah = Random.nextLong(20_000L, 180_001L)
        s.volume += tambah
        s.value += tambah * s.harga
        return true
    }

    // ===== Simpan / muat =====

    fun muat(c: Context) {
        val p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        saldo = p.getLong("saldo", 100_000_000L)
        realizedPl = p.getLong("realizedPl", 0L)
        totalTopUp = p.getLong("totalTopUp", 0L)
        skorKredit = p.getInt("skorKredit", 700)
        pinjamanAktif = p.getBoolean("pinjamanAktif", false)
        sisaUtang = p.getLong("sisaUtang", 0L)
        angsuranPerPeriode = p.getLong("angsuranPerPeriode", 0L)
        sisaTenor = p.getInt("sisaTenor", 0)
        tunggakan = p.getInt("tunggakan", 0)
        detikKeAngsuran = p.getFloat("detikKeAngsuran", 0f).toDouble()
        bungaPinjaman = p.getFloat("bungaPinjaman", 0f).toDouble()
        riwayat = p.getString("riwayat", "") ?: ""
        terakhirAktif = p.getLong("terakhirAktif", 0L)
        laporanPulang = p.getString("laporanPulang", "") ?: ""

        val hariIni = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val tersimpan = p.getString("tanggal", hariIni) ?: hariIni
        val hariBaru = tersimpan != hariIni
        // Bila ketiadaan cukup lama, gulungan hari ditangani oleh
        // simulasi kejarWaktu() langkah demi langkah (bisa banyak
        // hari sekaligus), jadi gulungan warisan di bawah dilewati.
        val perluKejar = terakhirAktif > 0L &&
            System.currentTimeMillis() - terakhirAktif >= AMBANG_KEJAR_DETIK * 1000

        for (s in semua) {
            val k = s.kode + "_"
            s.harga = p.getInt(k + "harga", s.harga)
            s.prevClose = p.getInt(k + "prevClose", s.prevClose)
            s.open = p.getInt(k + "open", s.open)
            s.high = p.getInt(k + "high", s.high)
            s.low = p.getInt(k + "low", s.low)
            s.volume = p.getLong(k + "volume", s.volume)
            s.value = p.getLong(k + "value", s.value)
            s.lot = p.getInt(k + "lot", 0)
            s.hargaRata = p.getFloat(k + "hargaRata", 0f).toDouble()
            s.momentum = p.getFloat(k + "momentum", 0f).toDouble()
            s.volatil = p.getFloat(k + "volatil", 1f).toDouble()
            s.fase = p.getInt(k + "fase", FASE_NETRAL)
            s.sisaFase = p.getInt(k + "sisaFase", 30)
            s.berita = p.getString(k + "berita", "") ?: ""
            s.sisaBerita = p.getInt(k + "sisaBerita", 0)
            s.sentimenBerita = p.getInt(k + "sentimenBerita", 0)
            s.kuatBerita = p.getInt(k + "kuatBerita", 0)
            if (hariBaru && !perluKejar) gulungHari(s)
        }
        if (perluKejar) kejarWaktu(c)
    }

    fun simpan(c: Context) {
        val hariIni = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val e = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        e.putLong("saldo", saldo)
        e.putLong("realizedPl", realizedPl)
        e.putLong("totalTopUp", totalTopUp)
        e.putInt("skorKredit", skorKredit)
        e.putBoolean("pinjamanAktif", pinjamanAktif)
        e.putLong("sisaUtang", sisaUtang)
        e.putLong("angsuranPerPeriode", angsuranPerPeriode)
        e.putInt("sisaTenor", sisaTenor)
        e.putInt("tunggakan", tunggakan)
        e.putFloat("detikKeAngsuran", detikKeAngsuran.toFloat())
        e.putFloat("bungaPinjaman", bungaPinjaman.toFloat())
        e.putString("riwayat", riwayat)
        e.putString("tanggal", hariIni)
        // Setiap penyimpanan memperbarui cap waktu: dari sinilah
        // kejarWaktu() nanti tahu sudah berapa lama pengguna pergi.
        terakhirAktif = System.currentTimeMillis()
        e.putLong("terakhirAktif", terakhirAktif)
        e.putString("laporanPulang", laporanPulang)
        for (s in semua) {
            val k = s.kode + "_"
            e.putInt(k + "harga", s.harga)
            e.putInt(k + "prevClose", s.prevClose)
            e.putInt(k + "open", s.open)
            e.putInt(k + "high", s.high)
            e.putInt(k + "low", s.low)
            e.putLong(k + "volume", s.volume)
            e.putLong(k + "value", s.value)
            e.putInt(k + "lot", s.lot)
            e.putFloat(k + "hargaRata", s.hargaRata.toFloat())
            e.putFloat(k + "momentum", s.momentum.toFloat())
            e.putFloat(k + "volatil", s.volatil.toFloat())
            e.putInt(k + "fase", s.fase)
            e.putInt(k + "sisaFase", s.sisaFase)
            e.putString(k + "berita", s.berita)
            e.putInt(k + "sisaBerita", s.sisaBerita)
            e.putInt(k + "sentimenBerita", s.sentimenBerita)
            e.putInt(k + "kuatBerita", s.kuatBerita)
        }
        e.apply()
    }

    // ===== Mekanisme waktu kalender =====
    // Pasar tetap hidup saat aplikasi ditutup, tanpa server dan
    // tanpa internet. Caranya: setiap simpan() mencatat cap waktu.
    // Saat muat() menemukan pengguna sudah pergi cukup lama, masa
    // ketiadaan itu DISIMULASIKAN ULANG memakai mesin pasar yang
    // sama persis seperti saat aplikasi terbuka:
    // - Pergi sampai +/-12 jam: disimulasikan langkah demi langkah
    //   (1 langkah = 1,5 detik) dengan gerakkanHarga() yang asli.
    // - Pergi lebih lama: langkah diperbesar (langkahOffline) —
    //   kebisingan diskala akar langkah mengikuti sifat jalan acak,
    //   peluang fase/berita digabung per langkah — supaya hasilnya
    //   setara tanpa membuat HP menghitung jutaan langkah.
    // - Setiap pergantian TANGGAL kalender di tengah simulasi,
    //   hari digulung: prevClose jadi harga terakhir hari itu,
    //   jadi batas ARA/ARB +/-20% berlaku per hari seperti bursa
    //   sungguhan, dan kenaikan/penurunan bisa menumpuk hari ke hari.
    // - Ketiadaan dibatasi 30 hari; jam HP yang dimundurkan
    //   diabaikan (selisih negatif = tidak ada simulasi).
    // Jam pinjaman bank SENGAJA tidak ikut mekanisme ini: angsuran
    // jatuh tempo tiap 60 detik waktu aplikasi berjalan; kalau ikut
    // waktu kalender, pergi 2 jam berarti 120 angsuran jatuh tempo
    // sekaligus dan penyitaan tidak terhindarkan.

    /** Ambang ketiadaan (detik) sebelum pasar disimulasikan ulang. */
    private const val AMBANG_KEJAR_DETIK = 120L

    /** Batas lama ketiadaan yang disimulasikan: 30 hari. */
    private const val MAKS_KEJAR_DETIK = 30L * 24 * 3600

    /** Langkah persis maksimum per saham sebelum langkah diperbesar. */
    private const val MAKS_LANGKAH_PERSIS = 30_000

    /** Gulung hari satu saham: harga terakhir jadi patokan hari
     *  baru (prevClose/open/high/low), statistik harian dan mesin
     *  pasar direset — sama seperti pergantian hari warisan. */
    private fun gulungHari(s: SahamState) {
        s.prevClose = s.harga
        s.open = s.harga
        s.high = s.harga
        s.low = s.harga
        s.volume = 0L
        s.value = 0L
        s.momentum = 0.0
        s.fase = FASE_NETRAL
        s.sisaFase = 30
        s.berita = ""
        s.sisaBerita = 0
        s.sentimenBerita = 0
        s.kuatBerita = 0
    }

    /** Epoch milidetik tengah malam berikutnya sesudah `dari`. */
    private fun tengahMalamBerikutnya(dari: Long): Long {
        val kal = Calendar.getInstance()
        kal.timeInMillis = dari
        kal.set(Calendar.HOUR_OF_DAY, 0)
        kal.set(Calendar.MINUTE, 0)
        kal.set(Calendar.SECOND, 0)
        kal.set(Calendar.MILLISECOND, 0)
        kal.add(Calendar.DAY_OF_YEAR, 1)
        return kal.timeInMillis
    }

    /** Satu langkah pasar versi diperbesar: mewakili `langkah`
     *  langkah biasa sekaligus, dengan matematika yang setara
     *  gerakkanHarga(). Hanya dipakai untuk ketiadaan sangat lama. */
    private fun langkahOffline(s: SahamState, langkah: Int) {
        // 1) Siklus fase bandar
        if (s.sisaFase > 0) s.sisaFase -= langkah
        if (s.sisaFase <= 0) gantiFase(s)

        // 2) Berita: peluang muncul digabung untuk `langkah` langkah
        if (s.sisaBerita > 0) s.sisaBerita -= langkah
        if (s.sisaBerita <= 0) {
            s.berita = ""
            s.sentimenBerita = 0
            s.kuatBerita = 0
            val peluang = 1.0 - (1.0 - 0.03).pow(langkah)
            if (Random.nextDouble() < peluang) munculkanBerita(s)
        }

        // 3) Momentum meluluh menuju target, seolah dilalui
        //    `langkah` kali; sentakan bandar digabung peluangnya.
        val biasBerita = if (s.sisaBerita > 0)
            s.sentimenBerita * (0.6 + 0.6 * s.kuatBerita) else 0.0
        val target = biasFase(s.fase) + biasBerita
        val luluh = 1.0 - (1.0 - 0.12).pow(langkah)
        s.momentum += (target - s.momentum) * luluh
        val peluangSentak = 1.0 - (1.0 - 0.015).pow(langkah)
        if (Random.nextDouble() < peluangSentak) {
            s.momentum += Random.nextDouble(-2.5, 2.5)
        }
        s.momentum = s.momentum.coerceIn(-4.5, 4.5)

        // 4) Langkah harga: jumlah `langkah` kebisingan seragam
        //    -3..3 (simpangan baku 2 per langkah) didekati sebaran
        //    normal berskala akar langkah, ditambah sumbangan
        //    momentum per langkah.
        val ramai = if (s.sisaBerita > 0) 1.25 else 1.0
        val z = Random.nextDouble() + Random.nextDouble() +
            Random.nextDouble() - 1.5
        val bising = z * 2.0 * 2.0 * sqrt(langkah.toDouble()) *
            s.volatil * ramai
        val total = (bising + s.momentum * langkah).roundToInt()
        var baru = s.harga + total * fraksi(s.harga)

        // Batas ARA/ARB hari berjalan tetap berlaku.
        val batasBawah = s.prevClose * 80 / 100
        val batasAtas = s.prevClose * 120 / 100
        baru = baru.coerceIn(batasBawah, batasAtas)
        val f = fraksi(baru)
        baru = (baru / f) * f
        if (baru == s.harga) return
        s.harga = baru

        if (s.harga > s.high) s.high = s.harga
        if (s.harga < s.low) s.low = s.harga

        val tambah = Random.nextLong(20_000L, 180_001L) * langkah
        s.volume += tambah
        s.value += tambah * s.harga
    }

    /** Mensimulasikan pasar selama pengguna pergi, berdasarkan
     *  cap terakhirAktif. Mengisi laporanPulang dan menyimpan. */
    private fun kejarWaktu(c: Context) {
        val sekarang = System.currentTimeMillis()
        var selisihDetik = (sekarang - terakhirAktif) / 1000
        if (selisihDetik < AMBANG_KEJAR_DETIK) return
        if (selisihDetik > MAKS_KEJAR_DETIK) selisihDetik = MAKS_KEJAR_DETIK

        val hargaAwal = semua.associate { it.kode to it.harga }
        val beritaTerakhir = mutableMapOf<String, String>()

        // 1 langkah mesin = 1,5 detik waktu aplikasi.
        val totalLangkah = (selisihDetik * 2 / 3).toInt()
        val langkah = maxOf(
            1,
            (totalLangkah + MAKS_LANGKAH_PERSIS - 1) / MAKS_LANGKAH_PERSIS
        )
        val jumlahLangkah = totalLangkah / langkah
        val milisPerLangkah = langkah * 1500L

        var jamVirtual = terakhirAktif
        var batasHari = tengahMalamBerikutnya(jamVirtual)

        var i = 0
        while (i < jumlahLangkah) {
            jamVirtual += milisPerLangkah
            if (jamVirtual >= batasHari) {
                // Tanggal kalender berganti di tengah simulasi:
                // gulung hari untuk semua saham lebih dulu.
                for (s in semua) gulungHari(s)
                batasHari = tengahMalamBerikutnya(jamVirtual)
            }
            for (s in semua) {
                val beritaSebelum = s.berita
                if (langkah == 1) gerakkanHarga(s) else langkahOffline(s, langkah)
                if (s.berita.isNotEmpty() && s.berita != beritaSebelum) {
                    beritaTerakhir[s.kode] = s.berita
                }
            }
            i++
        }

        // Susun laporan "selama kamu pergi" untuk pengguna.
        val sb = StringBuilder()
        sb.append("Pasar tetap berjalan selama kamu pergi (")
            .append(durasiTeks(selisihDetik)).append("):")
        for (s in semua) {
            val awal = hargaAwal[s.kode] ?: s.harga
            val persen = if (awal != 0) (s.harga - awal) * 100.0 / awal else 0.0
            val tanda = if (persen > 0) "+" else ""
            sb.append("\n\n• ").append(s.kode).append(": ")
                .append(rp(awal.toLong())).append(" → ")
                .append(rp(s.harga.toLong())).append(" (").append(tanda)
                .append(String.format(Locale("in", "ID"), "%.2f", persen))
                .append("%)")
            val b = beritaTerakhir[s.kode]
            if (b != null) sb.append("\n   📰 ").append(b)
        }
        laporanPulang = sb.toString()
        simpan(c)
    }

    private fun durasiTeks(detik: Long): String {
        val hari = detik / 86400
        val jam = (detik % 86400) / 3600
        val menit = (detik % 3600) / 60
        return when {
            hari > 0 -> "$hari hari $jam jam"
            jam > 0 -> "$jam jam $menit menit"
            else -> "$menit menit"
        }
    }

    /** Ambil laporan "selama kamu pergi" (sekali tampil), lalu
     *  kosongkan supaya tidak muncul dua kali. */
    fun ambilLaporanPulang(c: Context): String {
        val isi = laporanPulang
        if (isi.isNotEmpty()) {
            laporanPulang = ""
            simpan(c)
        }
        return isi
    }

    fun tambahRiwayat(jenis: String, kode: String, lot: Int, harga: Int) {
        val waktu = SimpleDateFormat("dd MMM HH:mm", Locale("in", "ID")).format(Date())
        val entri = "$jenis|$kode|$lot|$harga|$waktu"
        val daftar = if (riwayat.isEmpty()) mutableListOf()
        else riwayat.split(";").toMutableList()
        daftar.add(0, entri)
        while (daftar.size > 50) daftar.removeAt(daftar.lastIndex)
        riwayat = daftar.joinToString(";")
    }

    /** Portofolio kembali ke awal; keadaan pasar tidak diubah. */
    fun reset(c: Context) {
        saldo = 100_000_000L
        realizedPl = 0L
        totalTopUp = 0L
        pinjamanAktif = false
        sisaUtang = 0L
        angsuranPerPeriode = 0L
        sisaTenor = 0
        tunggakan = 0
        detikKeAngsuran = 0.0
        bungaPinjaman = 0.0
        skorKredit = 700
        for (s in semua) {
            s.lot = 0
            s.hargaRata = 0.0
        }
        riwayat = ""
        laporanPulang = ""
        simpan(c)
    }
}
