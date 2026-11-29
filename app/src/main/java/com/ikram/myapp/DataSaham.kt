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
 * Mesin pasar v3 (arus order): harga HANYA bergerak karena
 * transaksi — keramaian beli mendorong harga naik, keramaian
 * jual menekannya turun. Berita tidak menyentuh harga; berita
 * hanya memengaruhi keputusan peserta mau membeli atau
 * menjual, dan arus order itulah yang menggerakkan harga.
 * Momentum kini DIUKUR dari gerak harga yang benar-benar
 * terjadi karena order, bukan lagi penggerak harga.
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
) {
    /** Kolam publik (float pasar) saham ini: sisa lot milik
     *  publik anonim dan kas publik. Inilah lawan transaksi
     *  pemain dan penampung sisa order bot yang tidak menemukan
     *  pasangan antar peserta — keduanya TERBATAS, jadi uang
     *  dan saham benar-benar berputar, tidak dicetak dari
     *  kekosongan. Nilai awal di DataSaham.POOL_AWAL_*. */
    var poolLot: Int = 0

    /** Kas kolam saham ini SEBENARNYA adalah kas kolam
     *  BERSAMA seluruh pasar (DataSaham.kasKolam): satu pot
     *  likuiditas publik untuk semua saham. Properti ini
     *  mendelegasikan ke sana supaya seluruh kode transaksi
     *  tetap membaca "kas kolam" lewat sahamnya, sementara
     *  tidak ada lagi saham yang kasnya kosong sendirian
     *  ketika saham lain kebanjiran — sebab lama BUMI macet:
     *  kasnya terkuras habis oleh penjualan ke kolam sementara
     *  kas BBCA menumpuk tak terpakai. */
    var poolUang: Long
        get() = DataSaham.kasKolam
        set(value) { DataSaham.kasKolam = value }

    /** Sisa tekanan harga (fraksi, pecahan) yang belum cukup
     *  besar untuk menggerakkan harga: ketidakseimbangan order
     *  kecil menumpuk di sini sampai menjadi 1 fraksi penuh,
     *  supaya order kecil pun akhirnya terasa di harga. */
    var sisaTekanan: Double = 0.0

    /** Jejak harga terakhir (maks 240 titik, satu titik per
     *  detak mesin) — bahan grafik garis di halaman saham.
     *  Tersimpan sebagai deretan angka dipisah koma. */
    val historiHarga: MutableList<Int> = mutableListOf()
}

/**
 * Keadaan satu bot pedagang: peserta pasar buatan yang ikut
 * membeli dan menjual saham yang sama dengan pengguna, dengan
 * modal dan gaya berdagang sendiri. Kepemilikan disimpan per
 * indeks saham (0 = BBCA, 1 = BUMI, 2 = SPCX, sejajar DataSaham.semua).
 * Arus order bot ikut mendorong harga — pasar dihuni bersama.
 */
class BotState(
    var nama: String,
    var gaya: Int,
    var saldoAwal: Long,
    var saldo: Long,
    val lot: IntArray = IntArray(3),
    val hargaRata: DoubleArray = DoubleArray(3),
    /** Harga tertinggi yang dicapai saham selama posisi ini
     *  dipegang — bahan trailing stop: untung yang sudah besar
     *  dijaga supaya tidak menguap seluruhnya. */
    val hargaPuncak: DoubleArray = DoubleArray(3),
    /** Langkah istirahat per saham sesudah bertransaksi: bot
     *  tidak boleh langsung membeli/menjual saham yang sama lagi.
     *  Tanpa ini, bot value memanen ayunan harga ARA<->ARB secara
     *  mekanis dan kekayaannya meledak tidak masuk akal. */
    val dingin: IntArray = IntArray(3)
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

    /** Catatan aktivitas pasar: transaksi terbaru SEMUA peserta
     *  (bot + pengguna). Entri dipisah ';', format
     *  NAMA|JENIS|KODE|LOT|HARGA|JAM, terbaru di depan, maks 60.
     *  Ditampilkan sebagai pita aktivitas di halaman saham. */
    var aktivitasPasar: String = ""

    /** Saldo akun resmi aplikasi: "StockNext". BUKAN peserta
     *  pasar — tidak berdagang, tidak masuk peringkat, tidak
     *  punya saham. Isinya hanya bertambah dari biaya admin
     *  penjualan dan hanya dipajang (di halaman Peringkat). */
    var saldoStockNext: Long = 0L

    /** Biaya admin penjualan: 3% dari nilai kotor penjualan,
     *  dipotong dari hasil penjual dan masuk ke akun resmi
     *  StockNext. Berlaku untuk SEMUA penjualan — bot maupun
     *  pemain, tercocokkan antar peserta maupun ke kolam,
     *  sukarela maupun sita paksa. Mengembalikan besar
     *  potongannya. Uangnya berpindah dari penjual, tidak
     *  diciptakan dari ketiadaan. */
    fun potongAdminJual(nilaiKotor: Long): Long {
        if (nilaiKotor <= 0) return 0L
        val admin = nilaiKotor * 3 / 100
        saldoStockNext += admin
        return admin
    }

    /** Riwayat bot GUGUR (bangkrut): entri dipisah ";",
     *  kolom dipisah "|": NAMA|GAYA|MODAL|SISA|RUGI|WAKTU-MS.
     *  Terbaru di depan, maks 100 entri tersimpan. */
    var riwayatGugur: String = ""

    /** Total bot gugur sepanjang masa (tidak ikut terpotong
     *  batas entri di atas). */
    var totalGugur: Int = 0

    /** Total seluruh kerugian semua bot yang pernah gugur. */
    var totalRugiGugur: Long = 0L

    /** Satu catatan bot gugur untuk ditampilkan. */
    data class CatatanGugur(
        val nama: String, val gaya: Int, val modalAwal: Long,
        val sisa: Long, val rugi: Long, val waktu: Long
    )

    /** Daftar catatan gugur, terbaru di depan. */
    fun daftarGugur(): List<CatatanGugur> {
        if (riwayatGugur.isEmpty()) return emptyList()
        return riwayatGugur.split(";").mapNotNull { entri ->
            val k = entri.split("|")
            if (k.size < 6) null else CatatanGugur(
                k[0], k[1].toIntOrNull() ?: 3,
                k[2].toLongOrNull() ?: 0L,
                k[3].toLongOrNull() ?: 0L,
                k[4].toLongOrNull() ?: 0L,
                k[5].toLongOrNull() ?: 0L
            )
        }
    }

    /** Mencatat satu bot yang gugur beserta total
     *  kerugiannya (modal awal dikurangi sisa kekayaannya). */
    private fun catatGugur(b: BotState, sisaKekayaan: Long) {
        val rugi = b.saldoAwal - sisaKekayaan
        val entri = "${b.nama}|${b.gaya}|${b.saldoAwal}|" +
            "$sisaKekayaan|$rugi|${System.currentTimeMillis()}"
        val daftar = if (riwayatGugur.isEmpty()) mutableListOf()
        else riwayatGugur.split(";").toMutableList()
        daftar.add(0, entri)
        while (daftar.size > 100) daftar.removeAt(daftar.size - 1)
        riwayatGugur = daftar.joinToString(";")
        totalGugur++
        totalRugiGugur += rugi
    }

    /** Kabar pasar terakhir tentang bot (bangkrut / pendatang
     *  baru), ditampilkan sekali oleh menu aset lewat
     *  ambilKabarBot(). */
    var kabarBot: String = ""

    /** Lot awal kolam publik per saham (float yang beredar di
     *  tangan publik anonim). */
    fun poolAwalLot(s: SahamState): Int = when (s.kode) {
        "BUMI" -> 600_000
        "SPCX" -> 20_000
        else -> 15_000
    }

    /** Kas kolam BERSAMA seluruh pasar: satu-satunya pot kas
     *  publik, dipakai semua saham (lihat SahamState.poolUang).
     *  Diisi dari gabungan kas awal tiap saham dan dari semua
     *  pembelian ke kolam; terkuras oleh penjualan ke kolam.
     *  Tersimpan dengan kunci "kasKolam"; simpanan lama yang
     *  masih per saham digabungkan sekali saat dimuat. */
    var kasKolam: Long = 0L

    /** Kas awal kolam publik per saham. */
    const val POOL_AWAL_UANG: Long = 12_000_000_000L

    /** Mencatat satu transaksi ke pita aktivitas pasar. */
    fun catatAktivitas(nama: String, jenis: String, kode: String, lot: Int, harga: Int) {
        val jam = SimpleDateFormat("HH:mm:ss", Locale("in", "ID")).format(Date())
        val entri = "$nama|$jenis|$kode|$lot|$harga|$jam"
        val daftar = if (aktivitasPasar.isEmpty()) mutableListOf()
        else aktivitasPasar.split(";").toMutableList()
        daftar.add(0, entri)
        while (daftar.size > 60) daftar.removeAt(daftar.lastIndex)
        aktivitasPasar = daftar.joinToString(";")
    }

    val bbca = SahamState(
        "BBCA", "PT Bank Central Asia Tbk.", 123_270_000_000L,
        9875, 9750, 9750, 9875, 9750, 82_400_000L, 812_000_000_000L
    )
    val bumi = SahamState(
        "BUMI", "PT Bumi Resources Tbk.", 371_320_000_000L,
        150, 146, 146, 150, 146, 512_000_000L, 76_800_000_000L
    )

    /** Saham terbesar di pasar ini — di atas BBCA: harga awal
     *  Rp 25.000, float kolam 20.000 lot. */
    val spcx = SahamState(
        "SPCX", "Space Exploration Technologies Corp.", 150_000_000_000L,
        25000, 24500, 24500, 25000, 24500, 96_000_000L, 2_400_000_000_000L
    )

    val semua: List<SahamState> get() = listOf(bbca, bumi, spcx)

    fun dari(kode: String?): SahamState =
        semua.firstOrNull { it.kode == kode } ?: bbca

    // ===== Bot pedagang & papan peringkat =====
    // Seratus bot berdagang di pasar yang sama dengan pengguna.
    // Sejak rombakan sistem pencocokan, bot bertransaksi SATU
    // SAMA LAIN (uang berpindah antar peserta) dan bot yang
    // bangkrut digantikan pendatang baru — lihat blok
    // pencocokan order di bawah.
    // modal berbeda, gaya berbeda. Pengguna mulai dengan
    // Rp 100 juta — di tengah papan: sepuluh bot lebih kaya,
    // sepuluh lebih miskin. Peringkat dihitung dari kekayaan
    // bersih (tunai + nilai saham; untuk pengguna dikurangi
    // utang bank). Urutan daftar ini TIDAK boleh diubah: indeks
    // bot adalah kunci penyimpanan keadaannya.

    const val GAYA_ACAK = 0
    const val GAYA_MOMENTUM = 1
    const val GAYA_VALUE = 2
    const val GAYA_KONSERVATIF = 3

    fun labelGaya(gaya: Int): String = when (gaya) {
        GAYA_MOMENTUM -> "Pemburu momentum"
        GAYA_VALUE -> "Pemburu murah (value)"
        GAYA_KONSERVATIF -> "Konservatif"
        else -> "Acak / ikut perasaan"
    }

    /** 20 bot inti: tokoh dengan nama dan modal pilihan.
     *  Indeks daftar gabungan (inti + tambahan) adalah kunci
     *  penyimpanan keadaan bot dan TIDAK boleh berubah
     *  urutannya. */
    private val ROSTER_INTI: List<Triple<String, Int, Long>> = listOf(
        Triple("Whale_Andi", GAYA_VALUE, 500_000_000L),
        Triple("BandarSakti", GAYA_MOMENTUM, 350_000_000L),
        Triple("DewaSaham", GAYA_MOMENTUM, 250_000_000L),
        Triple("HodlerLama", GAYA_KONSERVATIF, 200_000_000L),
        Triple("Bu Sari", GAYA_VALUE, 150_000_000L),
        Triple("Scalper_99", GAYA_MOMENTUM, 80_000_000L),
        Triple("Ibu RT", GAYA_KONSERVATIF, 60_000_000L),
        Triple("FOMO_Anak", GAYA_ACAK, 50_000_000L),
        Triple("Pemula123", GAYA_ACAK, 25_000_000L),
        Triple("SultanPasar", GAYA_VALUE, 420_000_000L),
        Triple("TanteLily", GAYA_KONSERVATIF, 300_000_000L),
        Triple("OmBandar", GAYA_MOMENTUM, 180_000_000L),
        Triple("RatuScalping", GAYA_MOMENTUM, 120_000_000L),
        Triple("Pak Haji", GAYA_KONSERVATIF, 110_000_000L),
        Triple("NakMuda", GAYA_ACAK, 90_000_000L),
        Triple("TraderKampung", GAYA_VALUE, 70_000_000L),
        Triple("MissFOMO", GAYA_ACAK, 45_000_000L),
        Triple("BangJago", GAYA_MOMENTUM, 35_000_000L),
        Triple("SiKecil", GAYA_VALUE, 30_000_000L),
        Triple("AnakBaru", GAYA_ACAK, 15_000_000L)
    )

    /** 80 bot tambahan yang dibangkitkan dari pola nama
     *  (10 awalan x 8 akhiran), modal berpola selang-seling
     *  besar-kecil (per 10 bot: 5 di atas Rp 100 juta, 5 di
     *  bawahnya) dan gaya berputar — selalu sama persis di
     *  setiap pemasangan, jadi indeksnya stabil untuk
     *  penyimpanan dan berkas tidak membengkak oleh 100
     *  baris daftar manual. */
    private fun rosterTambahan(): List<Triple<String, Int, Long>> {
        val depan = listOf(
            "Trader", "Bos", "Om", "Tante", "Bang",
            "Mbak", "Pak", "Bu", "Kakek", "Neng"
        )
        val belakang = listOf(
            "Cuan", "Saham", "Pasar", "Untung",
            "Rugi", "Santuy", "Kaya", "Modal"
        )
        val modalPola = longArrayOf(
            480, 45, 250, 80, 130, 25, 320, 60, 170, 35
        )
        val hasil = mutableListOf<Triple<String, Int, Long>>()
        for (b in belakang) {
            for (d in depan) {
                val k = hasil.size
                hasil.add(
                    Triple(
                        d + b,
                        (k * 7 + 3) % 4,
                        modalPola[k % modalPola.size] * 1_000_000L
                    )
                )
            }
        }
        return hasil
    }

    /** Susunan awal 100 bot: 20 inti + 80 tambahan. */
    private val ROSTER_AWAL: List<Triple<String, Int, Long>> =
        ROSTER_INTI + rosterTambahan()

    val bots: List<BotState> = ROSTER_AWAL.map {
        BotState(it.first, it.second, it.third, it.third)
    }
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
            var nilaiSahamSita = 0L
            for (s in semua) {
                if (s.lot > 0) {
                    realizedPl += ((s.harga - s.hargaRata) * s.lot * 100).toLong()
                    nilaiSahamSita += s.lot * 100L * s.harga
                    s.lot = 0
                    s.hargaRata = 0.0
                }
            }
            // Penjualan paksa pun penjualan: hasil sahamnya
            // kena biaya admin 3% ke akun StockNext.
            hasil += nilaiSahamSita - potongAdminJual(nilaiSahamSita)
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

    // (Fase bandar & bias arahnya sudah dihapus: harga
    // tidak lagi digerakkan siklus buatan — lihat gerakkanHarga.)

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
    }

    /** Teks situasi untuk jalur berita di layar: berita
     *  bila ada; selain itu keadaan arus order terakhir —
     *  bukan lagi fase bandar, karena harga kini digerakkan
     *  murni oleh transaksi. */
    fun teksSituasi(s: SahamState): String {
        if (s.sisaBerita > 0 && s.berita.isNotEmpty()) return "📰 " + s.berita
        return when {
            s.momentum >= 1.5 ->
                "Arus beli sedang kuat — keramaian membeli mendorong harga naik."
            s.momentum <= -1.5 ->
                "Arus jual sedang kuat — keramaian menjual menekan harga turun."
            s.momentum >= 0.5 -> "Pembeli lebih ramai daripada penjual."
            s.momentum <= -0.5 -> "Penjual lebih ramai daripada pembeli."
            else -> "Pasar seimbang — arus beli dan jual berimbang."
        }
    }

    /** Warna situasi: 1 = hijau, -1 = merah, 0 = netral. */
    fun warnaSituasi(s: SahamState): Int {
        if (s.sisaBerita > 0 && s.berita.isNotEmpty()) return s.sentimenBerita
        return when {
            s.momentum >= 0.5 -> 1
            s.momentum <= -0.5 -> -1
            else -> 0
        }
    }

    /** Perawatan indikator satu saham untuk satu langkah.
     *  HARGA TIDAK LAGI BERGERAK DI SINI: sejak rombakan arus
     *  order, harga hanya berubah karena transaksi — keramaian
     *  beli mendorongnya naik, keramaian jual menekannya turun
     *  (lihat cocokkanPesanan dan dampakOrderPemain). Fungsi ini
     *  hanya mengurus berita (menghitung mundur masa berlakunya
     *  dan memunculkan berita baru) serta meluruhkan momentum
     *  terukur. Berita pun tidak menyentuh harga: berita hanya
     *  memengaruhi KEPUTUSAN peserta mau membeli atau menjual;
     *  arus order merekalah yang kemudian menggerakkan harga.
     *  Nama fungsi dipertahankan dari versi lama supaya semua
     *  pemanggilnya tidak berubah. Selalu false. */
    fun gerakkanHarga(s: SahamState): Boolean {
        // Berita: hitung mundur, sesekali muncul yang baru.
        if (s.sisaBerita > 0) s.sisaBerita--
        if (s.sisaBerita <= 0) {
            s.berita = ""
            s.sentimenBerita = 0
            s.kuatBerita = 0
            if (Random.nextFloat() < 0.03f) munculkanBerita(s)
        }
        // Momentum terukur meluruh bila tidak ada tekanan
        // order baru yang menggerakkan harga.
        s.momentum *= 0.94
        // Catat titik grafik: satu titik per detak.
        s.historiHarga.add(s.harga)
        while (s.historiHarga.size > 240) s.historiHarga.removeAt(0)
        return false
    }

    // ===== Mesin perdagangan bot =====

    /** Istirahat bot sesudah MEMBELI di satu saham: 45 langkah
     *  (sekitar 1 menit) — singkat, bot harus rajin berputar.
     *  Sesudah MENJUAL istirahatnya lebih lama (ISTIRAHAT_JUAL):
     *  pedagang yang baru keluar tidak langsung masuk lagi di
     *  saham yang sama. Ini juga rem utama melawan panen ayunan
     *  harga: tanpa jeda ini bot value bisa membeli di dasar dan
     *  menjual di puncak yang sama berulang-ulang sampai kaya
     *  tidak masuk akal. */
    private const val ISTIRAHAT_BOT = 25

    /** Bot yang mengambil keputusan penuh per langkah
     *  (bergiliran) — lihat langkahBot. */
    private const val AKTIF_PER_LANGKAH = 30
    private const val ISTIRAHAT_JUAL = 75

    /** Biaya transaksi bot (broker + pajak): 0,25% per sisi,
     *  seperti pedagang sungguhan. */
    private const val FEE_BOT = 0.0025

    /** Peluang seorang bot bertindak pada satu saham dalam satu
     *  langkah (1,5 detik), menurut gayanya. */
    private fun peluangAksiBot(gaya: Int): Double = when (gaya) {
        GAYA_MOMENTUM -> 0.38
        GAYA_ACAK -> 0.34
        GAYA_VALUE -> 0.30
        else -> 0.24 // konservatif: paling pelan, tetap bergerak
    }

    /** Mendorong harga sejumlah fraksi karena arus order, tetap
     *  di dalam pita hari berjalan: ARA +999% dan ARB -80% dari
     *  harga penutupan kemarin (pita sangat lebar atas permintaan
     *  pengguna — harga praktis bebas bergerak mengikuti arus
     *  order, hanya kehancuran total yang dibatasi). True bila
     *  bergerak. */
    private fun dorongHarga(s: SahamState, fraksiLangkah: Int): Boolean {
        val lama = s.harga
        var baru = s.harga + fraksiLangkah * fraksi(s.harga)
        val batasBawah = s.prevClose * 20 / 100
        val batasAtas = s.prevClose * 1099 / 100
        baru = baru.coerceIn(batasBawah, batasAtas)
        val f = fraksi(baru)
        baru = (baru / f) * f
        if (baru == s.harga) return false
        s.harga = baru
        if (s.harga > s.high) s.high = s.harga
        if (s.harga < s.low) s.low = s.harga
        // Momentum DIUKUR dari gerak harga yang baru terjadi
        // karena arus order ini (bukan lagi penggerak harga).
        s.momentum = (s.momentum + (baru - lama) / f * 0.5)
            .coerceIn(-4.5, 4.5)
        return true
    }

    /** Dampak order PEMAIN ke harga: pemain adalah bagian
     *  dari pasar, bukan penonton — belinya ikut mendorong
     *  harga naik, jualnya ikut menekan (tiap 50 lot = 1
     *  fraksi). Dampaknya PECAHAN dan menumpuk di penumpuk
     *  tekanan yang sama dengan arus bot: order kecil di
     *  bawah 50 lot tidak lagi menguap jadi nol — lima kali
     *  beli 10 lot sama kuatnya dengan sekali beli 50 lot.
     *  lotBersih positif = beli, negatif = jual. */
    fun dampakOrderPemain(s: SahamState, lotBersih: Int) {
        if (lotBersih == 0) return
        s.sisaTekanan += lotBersih / 50.0
        terapkanTekanan(s)
    }

    // ===== Pencocokan order: uang berputar antar peserta =====
    // Bot TIDAK lagi bertransaksi melawan pasar hantu yang
    // uangnya tak terbatas. Setiap langkah, niat semua bot pada
    // satu saham dikumpulkan lalu DICOBAKAN satu sama lain:
    // pembeli membayar penjual secara langsung dan saham
    // berpindah tangan — uang berputar di antara peserta,
    // sehingga keuntungan satu peserta adalah uang yang keluar
    // dari peserta lain. Sisa order yang tidak menemukan lawan
    // (kelebihan beli atau kelebihan jual) dilayani kolam publik
    // (float: sisa saham publik + kas publik, terbatas), dan
    // sisa itulah yang menekan harga — ketidakseimbangan pasar
    // menggerakkan harga, bukan keramaian yang tercocokkan.

    /** Satu niat transaksi bot yang belum dieksekusi. */
    private class PesananBot(
        val bot: BotState,
        val beli: Boolean,
        var sisa: Int,
        var terisi: Int = 0
    )

    /** Nama cadangan untuk bot pengganti saat ada bot bangkrut. */
    private val NAMA_CADANGAN = listOf(
        "Juragan88", "Bu Ratna", "Kang Asep", "Mbak Sinta",
        "Pak Bowo", "Neng Geulis", "Om Ferry", "AnakKost",
        "SultanKecil", "Bu Haji", "KakekLegend", "MissCuan",
        "BangTigor", "DaraTrader", "BosKecil", "NyonyaBesar",
        "TraderFajar", "DewaBaru", "PemainBaru", "SiUnyu"
    )

    /** Pembukuan kepemilikan sesudah bot membeli `lot` lot:
     *  harga rata-rata tertimbang, lot, dan harga puncak. Uang
     *  diatur terpisah oleh mesin pencocokan. */
    private fun catatBeliBot(b: BotState, idx: Int, s: SahamState, lot: Int) {
        val dimiliki = b.lot[idx]
        val lembarLama = dimiliki * 100L
        val lembarBaru = lot * 100L
        b.hargaRata[idx] = if (dimiliki == 0) s.harga.toDouble()
        else (b.hargaRata[idx] * lembarLama + s.harga * lembarBaru) /
            (lembarLama + lembarBaru)
        b.lot[idx] += lot
        if (dimiliki == 0) b.hargaPuncak[idx] = s.harga.toDouble()
        else if (s.harga > b.hargaPuncak[idx]) {
            b.hargaPuncak[idx] = s.harga.toDouble()
        }
    }

    /** Pembukuan kepemilikan sesudah bot menjual `lot` lot. */
    private fun catatJualBot(b: BotState, idx: Int, s: SahamState, lot: Int) {
        b.lot[idx] -= lot
        if (b.lot[idx] == 0) {
            b.hargaRata[idx] = 0.0
            b.hargaPuncak[idx] = 0.0
        }
    }

    /** Rasio kekayaan bot terhadap pemimpin pasar (1,0 =
     *  setara pemimpin). Bahan mental mengejar kekayaan. */
    private fun rasioKekayaan(b: BotState, kayaPemimpin: Long): Double =
        if (kayaPemimpin > 0) kekayaanBot(b).toDouble() / kayaPemimpin
        else 1.0

    /** Manajemen risiko satu bot pada satu saham: cut loss,
     *  take profit, trailing stop. Berjalan untuk SEMUA bot di
     *  SEMUA langkah — risiko tidak pernah tidur, walau bot
     *  sedang tidak kebagian giliran berdagang penuh. Null =
     *  tidak ada keadaan yang memaksa keluar. */
    private fun niatRisiko(
        b: BotState, idx: Int, s: SahamState, kayaPemimpin: Long
    ): PesananBot? {
        val dimiliki = b.lot[idx]
        if (dimiliki <= 0 || b.hargaRata[idx] <= 0) return null
        if (s.harga <= 0) return null
        val plPersen =
            (s.harga - b.hargaRata[idx]) * 100.0 / b.hargaRata[idx]
        val rasio = rasioKekayaan(b, kayaPemimpin)
        val geserUntung = when {
            rasio < 0.5 -> 6.0   // mengejar: biarkan untung berlari
            rasio > 0.85 -> -4.0 // di depan: cepat amankan untung
            else -> 0.0
        }
        val ambangRugi = when (b.gaya) {
            GAYA_MOMENTUM -> -6.0
            GAYA_VALUE -> -12.0
            GAYA_KONSERVATIF -> -5.0
            else -> -8.0
        }
        val ambangUntung = (when (b.gaya) {
            GAYA_MOMENTUM -> 10.0
            GAYA_VALUE -> 16.0
            GAYA_KONSERVATIF -> 12.0
            else -> 12.0
        }) + geserUntung
        var bagianKeluar = 0.0
        when {
            // CUT LOSS: luka kecil lebih baik daripada luka
            // besar. Boleh kapan pun, bahkan saat istirahat.
            plPersen <= ambangRugi ->
                bagianKeluar = if (b.gaya == GAYA_VALUE) 0.7 else 1.0
            // Keluar untung biasa menghormati istirahat.
            b.dingin[idx] > 0 -> bagianKeluar = 0.0
            // TAKE PROFIT BESAR: untung dua kali target.
            plPersen >= ambangUntung * 2 -> bagianKeluar = 0.9
            // TAKE PROFIT: untung mencapai target.
            plPersen >= ambangUntung -> bagianKeluar = 0.6
            // TRAILING STOP: dari puncak turun 7% selagi untung.
            b.hargaPuncak[idx] > 0 && plPersen > 6.0 &&
                s.harga <= b.hargaPuncak[idx] * 0.93 ->
                bagianKeluar = 0.6
        }
        if (bagianKeluar <= 0.0) return null
        var lotJual = (dimiliki * bagianKeluar).toInt()
        if (lotJual <= 0) lotJual = 1
        return PesananBot(b, false, minOf(lotJual, dimiliki))
    }

    /** Giliran darurat bot yang tidak aktif langkah ini:
     *  jam istirahatnya tetap berjalan dan manajemen
     *  risikonya tetap diperiksa — hanya keputusan dagang
     *  biasanya yang menunggu giliran. */
    private fun niatDarurat(
        b: BotState, idx: Int, s: SahamState, langkah: Int,
        kayaPemimpin: Long
    ): PesananBot? {
        if (!aktifBot(b)) return null
        if (b.dingin[idx] > 0) {
            b.dingin[idx] = maxOf(0, b.dingin[idx] - langkah)
        }
        return niatRisiko(b, idx, s, kayaPemimpin)
    }

    /** Keputusan penuh satu bot pada satu saham dalam satu
     *  langkah: mengembalikan NIAT transaksinya (belum
     *  dieksekusi — uang dan saham berpindah di
     *  cocokkanPesanan). Null = diam. Hanya dipanggil untuk
     *  bot yang kebagian giliran aktif langkah ini; bot lain
     *  cukup lewat niatDarurat. `langkah` > 1 saat simulasi
     *  mengejar waktu: peluang digabung dan ukuran beli
     *  diperbesar sebatas wajar. Urutan berpikir: manajemen
     *  risiko lebih dulu (niatRisiko), lalu mental mengejar
     *  kekayaan, lalu keputusan biasa menurut gayanya. */
    private fun niatBot(
        b: BotState, idx: Int, s: SahamState, langkah: Int,
        kayaPemimpin: Long
    ): PesananBot? {
        if (!aktifBot(b)) return null
        val dimiliki = b.lot[idx]
        val hargaLot = s.harga.toLong() * 100L
        if (hargaLot <= 0) return null
        val plPersen = if (dimiliki > 0 && b.hargaRata[idx] > 0)
            (s.harga - b.hargaRata[idx]) * 100.0 / b.hargaRata[idx]
        else 0.0

        // --- Mental mengejar kekayaan ---
        val kayaSaya = kekayaanBot(b)
        val rasio = rasioKekayaan(b, kayaPemimpin)
        val faktorBerani = when {
            rasio < 0.5 -> 1.5
            rasio < 0.8 -> 1.2
            else -> 1.0
        }

        // --- 1. Manajemen risiko lebih dulu ---
        niatRisiko(b, idx, s, kayaPemimpin)?.let { return it }

        // --- Masa istirahat & peluang bertindak ---
        if (b.dingin[idx] > 0) {
            b.dingin[idx] = maxOf(0, b.dingin[idx] - langkah)
            if (b.dingin[idx] > 0) return null
        }
        val peluang = 1.0 - (1.0 - peluangAksiBot(b.gaya)).pow(langkah)
        if (Random.nextDouble() >= peluang) return null

        val perubahan = (s.harga - s.prevClose) * 100.0 / s.prevClose

        // --- 2. Keinginan beli/jual menurut gaya berdagang ---
        var skorBeli = 0.0
        var skorJual = 0.0
        when (b.gaya) {
            GAYA_MOMENTUM -> {
                skorBeli = s.momentum * 1.5 + perubahan * 0.4
                skorJual = -s.momentum * 1.5 +
                    (if (plPersen > 12.0) 2.5 else 0.0)
            }
            GAYA_VALUE -> {
                skorBeli = -perubahan * 0.45 + s.momentum * 0.5 +
                    (if (plPersen < -8.0) 2.0 else 0.0)
                skorJual = if (plPersen > 18.0) 3.0 else -1.0
            }
            GAYA_KONSERVATIF -> {
                skorBeli = 0.8 +
                    (if (s.kode == "BBCA" || s.kode == "SPCX") 1.0 else 0.0) -
                    perubahan * 0.3
                skorJual = if (plPersen > 25.0) 2.0 else -1.5
            }
            else -> { // GAYA_ACAK
                skorBeli = Random.nextDouble(-2.0, 3.0)
                skorJual = Random.nextDouble(-2.0, 3.0)
            }
        }

        // BERITA menggerakkan keputusan, bukan harga: sentimen
        // positif menaikkan minat beli dan menahan minat jual
        // semua gaya; negatif sebaliknya. Makin kuat beritanya,
        // makin besar pengaruhnya. Harga baru bergerak sesudah
        // itu, mengikuti arus order yang terbentuk.
        if (s.sisaBerita > 0) {
            skorBeli += s.sentimenBerita * s.kuatBerita * 0.9
            skorJual -= s.sentimenBerita * s.kuatBerita * 0.6
        }

        // FOMO — sifat manusia yang membuat pasar tidak pernah
        // benar-benar membeku: harga yang sedang NAIK justru
        // menarik pembeli baru (takut ketinggalan kereta), dan
        // keramaian langkah sebelumnya menular ke langkah ini.
        // Bot yang terlalu rasional akan berhenti membeli
        // begitu harga naik sedikit — manusia tidak begitu.
        val faktorFomo = when (b.gaya) {
            GAYA_MOMENTUM -> 1.2
            GAYA_ACAK -> 1.0
            GAYA_VALUE -> 0.5
            else -> 0.4 // konservatif ikut juga, lebih malu-malu
        }
        if (s.momentum > 1.0) {
            skorBeli += (s.momentum - 1.0) * faktorFomo
        }
        val arus = arusTerakhir[idx]
        if (arus >= 150) {
            // Langkah lalu ramai membeli: ikut masuk.
            skorBeli += minOf(arus / 300.0, 1.5)
        } else if (arus <= -150) {
            // Langkah lalu ramai menjual: ikut panik.
            skorJual += minOf(-arus / 300.0, 1.5)
        }

        // Posisi sedang untung besar dan tren masih naik: bot
        // berani menambah (pyramiding) untuk mempercepat kaya.
        if (dimiliki > 0 && plPersen >= 8.0 && s.momentum > 1.2) {
            skorBeli += 2.0
        }
        // Uang tunai menganggur menekan bot masuk pasar, dan
        // tekanannya BERTINGKAT: makin besar porsi tunai dari
        // kekayaannya, makin gelisah botnya. Bot tidak
        // dibiarkan menimbun uang diam — uang harus bekerja,
        // di harga tinggi maupun rendah.
        if (kayaSaya > 0) {
            skorBeli += when {
                b.saldo.toDouble() / kayaSaya > 0.90 -> 2.2
                b.saldo.toDouble() / kayaSaya > 0.75 -> 1.6
                b.saldo.toDouble() / kayaSaya > 0.60 -> 0.9
                b.saldo.toDouble() / kayaSaya > 0.45 -> 0.4
                else -> 0.0
            }
        }

        // Pisau jatuh tetap dihindari pemburu murah dan
        // pemburu momentum tetap menunggu tren — tapi tepi
        // pita harian bukan lagi tembok: membeli dekat ARA /
        // menjual dekat ARB hanya dikenai penalti skor besar,
        // jadi FOMO atau berita yang benar-benar kuat masih
        // bisa memaksa transaksi, seperti manusia yang antre
        // di ARA karena yakin besok naik lagi. (Cut loss di
        // niatRisiko tetap di atas semua aturan ini.)
        val dilarangBeli =
            (b.gaya == GAYA_VALUE && s.momentum < -3.5) ||
            (b.gaya == GAYA_MOMENTUM && s.momentum < 0.3)
        if (perubahan >= 990.0) skorBeli -= 3.0
        if (perubahan <= -79.0) skorJual -= 3.0
        if (skorBeli > 1.0 && skorBeli >= skorJual &&
            b.saldo >= hargaLot && !dilarangBeli
        ) {
            val bagian = when (b.gaya) {
                GAYA_MOMENTUM -> 0.35
                GAYA_VALUE -> 0.32
                GAYA_KONSERVATIF -> 0.22
                else -> 0.28
            }
            var lotBeli = (b.saldo * bagian * faktorBerani / hargaLot).toInt()
            if (langkah > 1) lotBeli *= minOf(langkah, 8)
            lotBeli = minOf(
                lotBeli,
                (b.saldo / (hargaLot * (1.0 + FEE_BOT))).toInt()
            )
            if (lotBeli <= 0) return null
            return PesananBot(b, true, lotBeli)
        }

        if (skorJual > 1.0 && dimiliki > 0) {
            val bagianJual = when (b.gaya) {
                GAYA_MOMENTUM -> 0.7
                GAYA_VALUE -> 0.6
                GAYA_KONSERVATIF -> 0.5
                else -> 0.65
            }
            var lotJual = (dimiliki * bagianJual).toInt()
            if (lotJual <= 0) lotJual = 1
            lotJual = minOf(lotJual, dimiliki)
            return PesananBot(b, false, lotJual)
        }
        return null
    }

    /** Menerapkan sisa tekanan harga yang sudah mencapai
     *  ambang (maks 3 fraksi sekali terapan). Tekanan yang
     *  tertahan di tepi pita (ARA/ARB) dibatasi ±6 fraksi
     *  supaya tidak menumpuk selamanya. */
    private fun terapkanTekanan(s: SahamState): Boolean {
        s.sisaTekanan = s.sisaTekanan.coerceIn(-6.0, 6.0)
        val d = s.sisaTekanan.toInt().coerceIn(-3, 3)
        if (d == 0) return false
        if (!dorongHarga(s, d)) return false
        s.sisaTekanan -= d
        return true
    }

    /** Mengeksekusi sekumpulan niat pada satu saham: pembeli
     *  dipasangkan dengan penjual lebih dulu (uang berpindah
     *  langsung antar bot, biaya transaksi masuk kas kolam),
     *  sisanya dilayani kolam publik. Mengembalikan true bila
     *  ada lot yang berpindah atau harga terdorong. */
    private fun cocokkanPesanan(
        idx: Int, s: SahamState, pesanan: List<PesananBot>
    ): Boolean {
        val hargaLot = s.harga.toLong() * 100L
        if (hargaLot <= 0) return false
        val pembeli = pesanan.filter { it.beli }
        val penjual = pesanan.filter { !it.beli }
        var bergerak = false
        var netKolam = 0

        // 1) Pasangkan pembeli dengan penjual, sepasang demi
        //    sepasang, pada harga pasar saat ini.
        var pb = 0
        var pj = 0
        while (pb < pembeli.size && pj < penjual.size) {
            val ordB = pembeli[pb]
            val ordJ = penjual[pj]
            val pindah = minOf(ordB.sisa, ordJ.sisa)
            if (pindah <= 0) {
                if (ordB.sisa <= 0) pb++
                if (ordJ.sisa <= 0) pj++
                continue
            }
            val nilai = hargaLot * pindah
            val feeB = (nilai * FEE_BOT).toLong()
            val feeJ = (nilai * FEE_BOT).toLong()
            ordB.bot.saldo -= nilai + feeB
            val adminJ = potongAdminJual(nilai)
            ordJ.bot.saldo += nilai - feeJ - adminJ
            s.poolUang += feeB + feeJ
            catatBeliBot(ordB.bot, idx, s, pindah)
            catatJualBot(ordJ.bot, idx, s, pindah)
            ordB.sisa -= pindah; ordB.terisi += pindah
            ordJ.sisa -= pindah; ordJ.terisi += pindah
            if (ordB.sisa <= 0) pb++
            if (ordJ.sisa <= 0) pj++
        }

        // 2) Sisa beli dilayani kolam publik (float terbatas),
        //    berjalan per 100 lot: tiap 100 lot yang diambil
        //    dari kolam langsung menekan harga naik, jadi
        //    pengisian berikutnya dalam langkah yang sama
        //    membayar lebih mahal — seperti menggerus antrean
        //    jual sungguhan, bukan harga yang sama rata.
        for (ord in pembeli) {
            while (ord.sisa > 0 && s.poolLot > 0) {
                val hargaKini = s.harga.toLong() * 100L
                val mampu = (ord.bot.saldo /
                    (hargaKini * (1.0 + FEE_BOT))).toInt()
                val isi = minOf(ord.sisa, s.poolLot, 100, mampu)
                if (isi <= 0) break
                val nilai = hargaKini * isi
                val fee = (nilai * FEE_BOT).toLong()
                ord.bot.saldo -= nilai + fee
                s.poolUang += nilai + fee
                s.poolLot -= isi
                catatBeliBot(ord.bot, idx, s, isi)
                ord.sisa -= isi; ord.terisi += isi
                netKolam += isi
                s.sisaTekanan += isi / 100.0
                if (terapkanTekanan(s)) bergerak = true
            }
        }
        // 3) Sisa jual diserap kolam publik (kas terbatas),
        //    juga berjalan per 100 lot: tiap 100 lot yang
        //    dibuang ke kolam menekan harga turun, jadi
        //    pengisian berikutnya menerima lebih murah.
        for (ord in penjual) {
            while (ord.sisa > 0) {
                val hargaKini = s.harga.toLong() * 100L
                val mampu = (s.poolUang / hargaKini).toInt()
                val isi = minOf(ord.sisa, mampu, 100)
                if (isi <= 0) break
                val nilai = hargaKini * isi
                val fee = (nilai * FEE_BOT).toLong()
                val admin = potongAdminJual(nilai)
                ord.bot.saldo += nilai - fee - admin
                s.poolUang -= nilai - fee
                s.poolLot += isi
                catatJualBot(ord.bot, idx, s, isi)
                ord.sisa -= isi; ord.terisi += isi
                netKolam -= isi
                s.sisaTekanan -= isi / 100.0
                if (terapkanTekanan(s)) bergerak = true
            }
        }

        // 4) Pembukuan akhir tiap niat yang terisi: masa
        //    istirahat + catatan pita aktivitas.
        for (ord in pesanan) {
            if (ord.terisi <= 0) continue
            bergerak = true
            if (ord.beli) {
                ord.bot.dingin[idx] = ISTIRAHAT_BOT
                catatAktivitas(ord.bot.nama, "BELI", s.kode, ord.terisi, s.harga)
            } else {
                // Istirahat jual berlaku untuk SEMUA saham
                // (indeks ditulis satu-satu dulu saat saham
                // masih dua; SPCX sempat terlewat).
                for (i in ord.bot.dingin.indices) {
                    ord.bot.dingin[i] =
                        maxOf(ord.bot.dingin[i], ISTIRAHAT_JUAL)
                }
                catatAktivitas(ord.bot.nama, "JUAL", s.kode, ord.terisi, s.harga)
            }
        }

        // 5) Statistik volume & nilai transaksi nyata, lalu
        //    tekanan LATEN dari niat yang tidak terisi (float
        //    atau kas kolam habis): pasar yang kehabisan barang
        //    tetap tertekan naik, pasar yang dibanjiri barang
        //    tetap tertekan turun. (Transaksi yang tercocokkan
        //    antar peserta sendiri tidak menggerakkan harga —
        //    harga bergerak oleh arus yang menyentuh kolam dan
        //    oleh permintaan/penawaran yang tidak tertampung.)
        var totalTerisi = 0
        var laten = 0
        for (ord in pesanan) {
            totalTerisi += ord.terisi
            if (ord.sisa > 0) {
                laten += if (ord.beli) ord.sisa else -ord.sisa
            }
        }
        if (totalTerisi > 0) {
            s.volume += totalTerisi * 100L
            s.value += totalTerisi * 100L * s.harga
        }
        if (laten != 0) {
            s.sisaTekanan += laten / 100.0
            if (terapkanTekanan(s)) bergerak = true
        }
        arusTerakhir[idx] = netKolam
        return bergerak
    }

    /** Menambahkan satu baris kabar pasar (dialog di Aset). */
    private fun tambahKabar(baris: String) {
        kabarBot = if (kabarBot.isEmpty()) baris
        else "$kabarBot\n\n$baris"
    }

    /** Dua urusan akhir langkah:
     *  1) KEMATIAN: bot yang kekayaannya jatuh di bawah batas
     *     hidupnya dinyatakan gugur — saham dan sisa uangnya
     *     disita ke kolam, kegugurannya dicatat di riwayat,
     *     dan SLOTNYA DIKOSONGKAN (tidak lagi berdagang,
     *     tidak tampil di peringkat).
     *  2) PROMOSI STOCKNEXT: bila ada slot kosong dan kas
     *     StockNext (kumpulan biaya admin 3%) sudah mencapai
     *     Rp 10 juta, SELURUH kas dibelanjakan SEKALIGUS untuk
     *     promosi: pendatang masuk ke slot-slot kosong dengan
     *     total modal SEPULUH KALI kas yang dibelanjakan (kas
     *     Rp 100 juta mendatangkan total modal Rp 1 miliar),
     *     dipecah berbobot acak ke semua slot kosong — satu
     *     orang bila slotnya satu. Kas StockNext habis jadi
     *     nol; sembilan per sepuluh modal pendatang adalah
     *     uang luar yang ditarik promosi masuk ke pasar, jadi
     *     inilah satu-satunya pintu uang baru sesudah sistem
     *     lama (pengganti gratis) dimatikan. Di bawah Rp 10
     *     juta kas dibiarkan menumpuk dulu: promosi receh hanya
     *     mendatangkan pedagang lemah yang langsung gugur. */
    private fun periksaBangkrut(): Boolean {
        var ada = false
        for (b in bots) {
            if (!aktifBot(b)) continue
            val ambang = maxOf(7_500_000L, b.saldoAwal / 20)
            val kekayaanAkhir = kekayaanBot(b)
            if (kekayaanAkhir >= ambang) continue
            for ((idx, s) in semua.withIndex()) {
                if (b.lot[idx] > 0) {
                    s.poolLot += b.lot[idx]
                    b.lot[idx] = 0
                }
                b.hargaRata[idx] = 0.0
                b.hargaPuncak[idx] = 0.0
                b.dingin[idx] = 0
            }
            // Sisa uang tunai bot yang bangkrut DISITA ke kolam
            // publik (dibagi rata ke kedua saham) — tidak ada
            // rupiah yang lenyap dari sistem.
            val sisa = b.saldo
            if (sisa > 0) {
                kasKolam += sisa
            }
            // Abadikan kegugurannya di riwayat SEBELUM slotnya
            // dikosongkan.
            catatGugur(b, kekayaanAkhir)
            val namaLama = b.nama
            b.nama = ""
            b.saldo = 0L
            b.saldoAwal = 0L
            tambahKabar(
                "💥 $namaLama bangkrut dan keluar dari pasar. " +
                    "Asetnya disita ke kolam publik; kegugurannya " +
                    "tercatat di Riwayat Bot Gugur. Slotnya kosong " +
                    "sampai StockNext menggelar promosi pengganti."
            )
            ada = true
        }
        val kosong = bots.filter { !aktifBot(it) }
        if (kosong.isNotEmpty() && saldoStockNext >= 10_000_000L) {
            val kas = saldoStockNext
            saldoStockNext = 0L
            val totalDatang = kas * 10
            // Pecah total modal pendatang ke semua slot kosong
            // berbobot acak; orang terakhir menerima sisa
            // pembagiannya agar jumlahnya pas sepuluh kali kas.
            val bobot = kosong.map { Random.nextLong(1, 101) }
            val totalBobot = bobot.sum()
            var tersalurkan = 0L
            val pendatang = mutableListOf<String>()
            kosong.forEachIndexed { i, b ->
                val modal = if (i == kosong.lastIndex) {
                    totalDatang - tersalurkan
                } else {
                    totalDatang * bobot[i] / totalBobot
                }
                tersalurkan += modal
                val terpakai = bots.map { it.nama }.toSet()
                var namaBaru = NAMA_CADANGAN.firstOrNull { it !in terpakai }
                if (namaBaru == null) {
                    do {
                        namaBaru = "Pendatang" + Random.nextInt(100, 1000)
                    } while (namaBaru in terpakai)
                }
                b.nama = namaBaru
                b.gaya = Random.nextInt(4)
                b.saldoAwal = modal
                b.saldo = modal
                pendatang.add("$namaBaru (${rp(modal)})")
            }
            tambahKabar(
                "📣 PROMOSI BESAR StockNext: seluruh kas admin " +
                    "${rp(kas)} dibelanjakan sekaligus — " +
                    "${kosong.size} pendatang masuk dengan total " +
                    "modal ${rp(totalDatang)} (10x kas): " +
                    pendatang.joinToString(", ") + "."
            )
            ada = true
        }
        return ada
    }

    /** Penunjuk giliran bot aktif (lihat langkahBot). */
    private var giliranBot = 0

    /** Arus bersih yang menyentuh kolam pada langkah terakhir
     *  per saham (lot; positif = ramai membeli, negatif =
     *  ramai menjual). Bahan FOMO para bot: keramaian menular.
     *  Hanya ingatan selama aplikasi berjalan, tidak disimpan. */
    private val arusTerakhir = IntArray(3)

    /** Satu langkah perdagangan pasar. KUNCI ANTI-BERAT untuk
     *  100 bot: hanya AKTIF_PER_LANGKAH bot yang mengambil
     *  keputusan penuh pada satu langkah, bergiliran mengitari
     *  seluruh daftar — biaya per langkah tetap sama berapa
     *  pun jumlah botnya. Bot yang tidak aktif tetap diperiksa
     *  manajemen risikonya (niatDarurat), jadi tidak ada bot
     *  yang berdarah tanpa cut loss hanya karena menunggu
     *  giliran. Niat semua bot per saham lalu dicocokkan satu
     *  sama lain (uang berputar antar peserta), dan di akhir
     *  langkah bot yang habis digantikan pendatang baru. */
    fun langkahBot(langkah: Int = 1): Boolean {
        // Kekayaan pemimpin pasar saat ini (bisa pengguna sendiri):
        // patokan mental para bot untuk mengejar atau mengamankan.
        var kayaPemimpin = saldo + totalNilaiSaham() - sisaUtang
        for (b in bots) {
            val k = kekayaanBot(b)
            if (k > kayaPemimpin) kayaPemimpin = k
        }
        val jumlahBot = bots.size
        val aktif = HashSet<Int>()
        for (i in 0 until minOf(AKTIF_PER_LANGKAH, jumlahBot)) {
            aktif.add((giliranBot + i) % jumlahBot)
        }
        giliranBot = (giliranBot + AKTIF_PER_LANGKAH) % jumlahBot
        var adaGerakan = false
        for ((idx, s) in semua.withIndex()) {
            // Catat harga puncak tiap posisi bot yang dipegang.
            for (b in bots) {
                if (b.lot[idx] > 0 && s.harga > b.hargaPuncak[idx]) {
                    b.hargaPuncak[idx] = s.harga.toDouble()
                }
            }
            val pesanan = mutableListOf<PesananBot>()
            for (bi in bots.indices.shuffled()) {
                val niat = if (bi in aktif) {
                    niatBot(bots[bi], idx, s, langkah, kayaPemimpin)
                } else {
                    niatDarurat(bots[bi], idx, s, langkah, kayaPemimpin)
                }
                if (niat != null) pesanan.add(niat)
            }
            if (pesanan.isNotEmpty() &&
                cocokkanPesanan(idx, s, pesanan)
            ) {
                adaGerakan = true
            } else if (pesanan.isEmpty()) {
                // Langkah sepi: ingatan keramaian memudar.
                arusTerakhir[idx] = arusTerakhir[idx] / 2
            }
        }
        if (periksaBangkrut()) adaGerakan = true
        return adaGerakan
    }

    // ===== Papan peringkat =====

    /** Kekayaan bersih satu bot: tunai + nilai saham saat ini. */
    /** Bot aktif = slotnya terisi pedagang (nama tidak
     *  kosong). Slot kosong menunggu dibayari StockNext. */
    private fun aktifBot(b: BotState): Boolean = b.nama.isNotEmpty()

    fun kekayaanBot(b: BotState): Long {
        var total = b.saldo
        for ((idx, s) in semua.withIndex()) {
            total += b.lot[idx] * 100L * s.harga
        }
        return total
    }

    /** Satu baris papan peringkat. */
    class PesertaPeringkat(
        val nama: String,
        val pemain: Boolean,
        val keterangan: String,
        val kekayaan: Long,
        val tunai: Long,
        val nilaiSaham: Long,
        val plBerjalan: Long
    )

    /** Papan peringkat: pengguna + semua bot, terkaya di atas.
     *  Kekayaan pengguna dikurangi utang bank yang masih berjalan,
     *  supaya uang pinjaman tidak menyamar jadi kekayaan. */
    fun peringkat(): List<PesertaPeringkat> {
        val daftar = mutableListOf<PesertaPeringkat>()
        daftar.add(
            PesertaPeringkat(
                "Kamu", true, "Pemain",
                saldo + totalNilaiSaham() - sisaUtang,
                saldo, totalNilaiSaham(), plBerjalan()
            )
        )
        for (b in bots) {
            if (!aktifBot(b)) continue
            var nilai = 0L
            var pl = 0L
            for ((idx, s) in semua.withIndex()) {
                if (b.lot[idx] > 0) {
                    nilai += b.lot[idx] * 100L * s.harga
                    pl += ((s.harga - b.hargaRata[idx]) *
                        b.lot[idx] * 100).toLong()
                }
            }
            daftar.add(
                PesertaPeringkat(
                    b.nama, false, labelGaya(b.gaya),
                    b.saldo + nilai, b.saldo, nilai, pl
                )
            )
        }
        return daftar.sortedByDescending { it.kekayaan }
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
        terakhirAktif = p.getLong("terakhirAktif", 0L)
        laporanPulang = p.getString("laporanPulang", "") ?: ""
        aktivitasPasar = p.getString("aktivitas", "") ?: ""
        kabarBot = p.getString("kabarBot", "") ?: ""
        riwayatGugur = p.getString("gugur", "") ?: ""
        totalGugur = p.getInt("totalGugur", 0)
        totalRugiGugur = p.getLong("totalRugiGugur", 0L)
        saldoStockNext = p.getLong("saldoStockNext", 0L)
        // Kas kolam bersama; simpanan versi lama yang masih
        // per saham digabungkan sekali menjadi pot bersama.
        kasKolam = if (p.contains("kasKolam")) {
            p.getLong("kasKolam", 0L)
        } else {
            semua.sumOf { p.getLong(it.kode + "_poolUang", POOL_AWAL_UANG) }
        }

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
            s.poolLot = p.getInt(k + "poolLot", poolAwalLot(s))
            s.historiHarga.clear()
            val jejak = p.getString(k + "histori", "") ?: ""
            if (jejak.isNotEmpty()) {
                jejak.split(",").mapNotNull { it.toIntOrNull() }
                    .forEach { s.historiHarga.add(it) }
            }
            if (s.historiHarga.isEmpty()) s.historiHarga.add(s.harga)
            s.sisaTekanan = p.getFloat(k + "sisaTekanan", 0f).toDouble()
            s.sisaBerita = p.getInt(k + "sisaBerita", 0)
            s.sentimenBerita = p.getInt(k + "sentimenBerita", 0)
            s.kuatBerita = p.getInt(k + "kuatBerita", 0)
            if (hariBaru && !perluKejar) gulungHari(s)
        }
        for ((i, b) in bots.withIndex()) {
            b.nama = p.getString("bot${i}_nama", b.nama) ?: b.nama
            b.gaya = p.getInt("bot${i}_gaya", b.gaya)
            b.saldoAwal = p.getLong("bot${i}_awal", b.saldoAwal)
            b.saldo = p.getLong("bot${i}_saldo", b.saldoAwal)
            for ((idx, s) in semua.withIndex()) {
                b.lot[idx] = p.getInt("bot${i}_${s.kode}_lot", 0)
                b.hargaRata[idx] =
                    p.getFloat("bot${i}_${s.kode}_rata", 0f).toDouble()
                b.dingin[idx] = p.getInt("bot${i}_${s.kode}_dingin", 0)
                b.hargaPuncak[idx] =
                    p.getFloat("bot${i}_${s.kode}_puncak", 0f).toDouble()
            }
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
        e.putString("tanggal", hariIni)
        // Setiap penyimpanan memperbarui cap waktu: dari sinilah
        // kejarWaktu() nanti tahu sudah berapa lama pengguna pergi.
        terakhirAktif = System.currentTimeMillis()
        e.putLong("terakhirAktif", terakhirAktif)
        e.putString("laporanPulang", laporanPulang)
        e.putString("aktivitas", aktivitasPasar)
        e.putString("gugur", riwayatGugur)
        e.putInt("totalGugur", totalGugur)
        e.putLong("totalRugiGugur", totalRugiGugur)
        e.putLong("saldoStockNext", saldoStockNext)
        e.putString("kabarBot", kabarBot)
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
            e.putInt(k + "poolLot", s.poolLot)
            e.putString(k + "histori", s.historiHarga.joinToString(","))
            e.putFloat(k + "sisaTekanan", s.sisaTekanan.toFloat())
            e.putInt(k + "sisaBerita", s.sisaBerita)
            e.putInt(k + "sentimenBerita", s.sentimenBerita)
            e.putInt(k + "kuatBerita", s.kuatBerita)
        }
        e.putLong("kasKolam", kasKolam)
        for ((i, b) in bots.withIndex()) {
            e.putString("bot${i}_nama", b.nama)
            e.putInt("bot${i}_gaya", b.gaya)
            e.putLong("bot${i}_awal", b.saldoAwal)
            e.putLong("bot${i}_saldo", b.saldo)
            for ((idx, s) in semua.withIndex()) {
                e.putInt("bot${i}_${s.kode}_lot", b.lot[idx])
                e.putFloat(
                    "bot${i}_${s.kode}_rata",
                    b.hargaRata[idx].toFloat()
                )
                e.putInt("bot${i}_${s.kode}_dingin", b.dingin[idx])
                e.putFloat(
                    "bot${i}_${s.kode}_puncak",
                    b.hargaPuncak[idx].toFloat()
                )
            }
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
    //   jadi batas ARA +999% / ARB -80% berlaku per hari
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

    /** Satu langkah versi diperbesar untuk ketiadaan lama:
     *  hanya mengurus berita (peluang muncul digabung untuk
     *  `langkah` langkah) dan peluruhan momentum. Harga tidak
     *  bergerak di sini — selama pengguna pergi, harga
     *  digerakkan arus order bot lewat langkahBot, sama seperti
     *  saat aplikasi terbuka. */
    private fun langkahOffline(s: SahamState, langkah: Int) {
        if (s.sisaBerita > 0) s.sisaBerita -= langkah
        if (s.sisaBerita <= 0) {
            s.berita = ""
            s.sentimenBerita = 0
            s.kuatBerita = 0
            val peluang = 1.0 - (1.0 - 0.03).pow(langkah)
            if (Random.nextDouble() < peluang) munculkanBerita(s)
        }
        s.momentum *= 0.94.pow(langkah)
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
            // Bot ikut bertransaksi selama pengguna pergi.
            langkahBot(langkah)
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

    /** Ambil kabar bot (sekali tampil), lalu kosongkan. */
    fun ambilKabarBot(c: Context): String {
        val isi = kabarBot
        if (isi.isNotEmpty()) {
            kabarBot = ""
            simpan(c)
        }
        return isi
    }

    /** Portofolio dan semua bot kembali ke awal (termasuk
     *  susunan bot asli dan kolam publik); keadaan pasar tidak
     *  diubah. */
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
        kasKolam = POOL_AWAL_UANG * semua.size
        for (s in semua) {
            s.lot = 0
            s.hargaRata = 0.0
            s.poolLot = poolAwalLot(s)
            s.historiHarga.clear()
        }
        for ((i, b) in bots.withIndex()) {
            val awalBot = ROSTER_AWAL[i]
            b.nama = awalBot.first
            b.gaya = awalBot.second
            b.saldoAwal = awalBot.third
            b.saldo = awalBot.third
            b.lot.fill(0)
            b.hargaRata.fill(0.0)
            b.hargaPuncak.fill(0.0)
            b.dingin.fill(0)
        }
        laporanPulang = ""
        aktivitasPasar = ""
        kabarBot = ""
        riwayatGugur = ""
        totalGugur = 0
        totalRugiGugur = 0L
        saldoStockNext = 0L
        simpan(c)
    }
}
