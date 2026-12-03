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
     *  kekosongan. Float awal: DataSaham.poolAwalLot;
     *  kas kolamnya mulai dari NOL (lihat poolUang). */
    var poolLot: Int = 0

    /** Kas kolam MILIK SAHAM INI SENDIRI (perintah
     *  pengguna 2026-11-30, menggantikan era kas
     *  bersama): mulai dari NOL, terisi hanya dari
     *  pembelian ke kolam saham ini, dan hanya kas
     *  inilah yang membayar penjualan ke kolam saham
     *  ini — persis seperti kolam waran saat pertama
     *  kali buka. Awal permainan karenanya selalu
     *  fase beli-beli dulu: belum ada kas, belum ada
     *  penjualan ke kolam yang bisa dibayar. */
    var poolUang: Long = 0L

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
    val lot: IntArray = IntArray(4),
    val hargaRata: DoubleArray = DoubleArray(4),
    /** Harga tertinggi yang dicapai saham selama posisi ini
     *  dipegang — bahan trailing stop: untung yang sudah besar
     *  dijaga supaya tidak menguap seluruhnya. */
    val hargaPuncak: DoubleArray = DoubleArray(4),
    /** Langkah istirahat per saham sesudah bertransaksi: bot
     *  tidak boleh langsung membeli/menjual saham yang sama lagi.
     *  Tanpa ini, bot value memanen ayunan harga ARA<->ARB secara
     *  mekanis dan kekayaannya meledak tidak masuk akal. */
    val dingin: IntArray = IntArray(4),
    // ===== Pinjaman dari StockNext (bank para bot) =====
    /** Sisa utang TOTAL ke StockNext (pokok + bunga flat
     *  yang sudah dibebankan di muka, seperti pinjaman
     *  pemain). Nol = tidak punya pinjaman berjalan. */
    var utang: Long = 0L,
    /** Sisa POKOK pinjaman (bagian pokok dari [utang]). */
    var utangPokok: Long = 0L,
    /** Besar angsuran per periode cicilan. */
    var angsuranBot: Long = 0L,
    /** Sisa kali angsuran. */
    var sisaTenorBot: Int = 0,
    /** Langkah tersisa menuju angsuran berikutnya. */
    var tempoBot: Int = 0,
    /** Gagal bayar berturut-turut; 10x = likuidasi paksa. */
    var gagalBot: Int = 0,
    /** Bunga flat per angsuran pinjaman berjalan ini. */
    var bungaBot: Double = 0.0,
    /** Langkah sejak pembelian terakhir bot ini (saham
     *  mana pun, termasuk waran). Bahan GELISAH: makin
     *  lama bot tidak membelanjakan tunainya, makin besar
     *  tekanan batinnya untuk masuk pasar — bot kaya tidak
     *  lagi betah duduk di atas tumpukan uang. */
    var sejakBeli: Int = 0,
    /** Kepemilikan WARAN berjalan (saham kejutan berumur
     *  pendek; hanya satu waran aktif pada satu waktu,
     *  jadi cukup nilai tunggal, bukan larik per saham). */
    var lotWaran: Int = 0,
    /** Jeda sesudah pinjaman selesai (lunas/likuidasi)
     *  sebelum bot boleh meminjam lagi — mencegah bot
     *  hidup dari utang ke utang tanpa henti. */
    var dinginPinjam: Int = 0,
    /** Harga rata-rata waran yang dipegang. */
    var rataWaran: Double = 0.0,
    // ===== Investasi antar bot (bagi hasil) =====
    /** Indeks bot investor yang mendanai bot ini;
     *  -1 = tidak ada. */
    var investorKu: Int = -1,
    /** Pokok dana investor yang masih harus
     *  dikembalikan saat hubungan investasi ditutup. */
    var danaInvestor: Long = 0L,
    /** Patokan kekayaan (tunai + saham - utang
     *  StockNext) saat dana masuk / penetapan terakhir:
     *  laba di atas patokan ini yang dibagi hasilkan. */
    var kayaAwalInvestasi: Long = 0L,
    /** Langkah menuju penetapan bagi hasil berikutnya. */
    var tempoSetel: Int = 0,
    /** Sudah berapa kali penetapan berjalan. */
    var setelKe: Int = 0,
    /** Jeda sesudah hubungan investasi berakhir sebelum
     *  boleh terlibat lagi (sebagai investor/penerima). */
    var dinginInvestasi: Int = 0,
    // ===== Aturan bertahan hidup =====
    /** Langkah berturut-turut yang sudah dijalani di
     *  bawah ambang bangkrut. Gugur hanya sesudah masa
     *  tenggang 300 langkah tanpa pulih — lihat
     *  periksaBangkrut(). */
    var tenggangBangkrut: Int = 0,
    /** Pinjaman berjalan ini sudah pernah direstruk-
     *  turisasi (tenor diperpanjang di gagal ke-5)? */
    var sudahRestruk: Boolean = false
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
    // tempo tiap 60 detik waktu aplikasi berjalan. Gagal bayar 10x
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
    var aktivitasWaran: String = ""

    /** Saldo akun resmi aplikasi: "StockNext". BUKAN peserta
     *  pasar — tidak berdagang, tidak masuk peringkat, tidak
     *  punya saham. Sumber kasnya biaya admin penjualan 3%.
     *  Perannya sekarang BANK PARA BOT: kas ini DIPINJAMKAN
     *  berbunga ke bot yang yakin membeli tapi tunainya
     *  kurang (sistem promosi pendatang bermodal 10x kas
     *  SUDAH DIHAPUS — StockNext tidak lagi menghidupkan
     *  bot; slot bot yang gugur kosong seterusnya). Pokok
     *  dan bunga angsuran mengalir kembali ke kas ini.
     *  Semua perpindahan kas, tidak ada uang ciptaan.
     *  Rinciannya dipajang di halaman StockNext sendiri. */
    var saldoStockNext: Long = 0L

    /** Total bunga pinjaman bot yang sudah diterima
     *  StockNext sepanjang masa (pendapatan banknya). */
    var totalBungaStockNext: Long = 0L

    /** Posisi rumah StockNext di sahamnya sendiri
     *  (SNXT): lot yang dipegang + harga rata-rata
     *  belinya. Kas yang sedang tertanam di sini TIDAK
     *  bisa dipinjamkan — itulah konsekuensi yang
     *  diminta pengguna: kas pinjaman boleh ikut
     *  berdagang, tapi hanya di saham ini. */
    var lotStockNext: Int = 0
    var rataStockNext: Double = 0.0

    /** Dividen saham yang diterima PEMAIN sejak laporan
     *  pulang terakhir; ditampilkan sekali di laporan
     *  "Selama Kamu Pergi" lalu dikosongkan. */
    var dividenPemain: Long = 0L

    /** Catatan pinjaman bot: entri dipisah ";", kolom
     *  dipisah "|": NAMA|JENIS|JUMLAH|JAM. JENIS = PINJAM /
     *  LUNAS / GAGAL / LIKUIDASI. Terbaru di depan, maks 40.
     *  Dipajang di halaman StockNext. */
    var catatanPinjaman: String = ""

    private fun catatPinjaman(nama: String, jenis: String, jumlah: Long) {
        val jam = SimpleDateFormat(
            "HH:mm:ss", Locale("in", "ID")
        ).format(Date())
        val entri = "$nama|$jenis|$jumlah|$jam"
        catatanPinjaman = if (catatanPinjaman.isEmpty()) entri
        else "$entri;$catatanPinjaman"
        val bagian = catatanPinjaman.split(";")
        if (bagian.size > 40) {
            catatanPinjaman = bagian.take(40).joinToString(";")
        }
    }

    /** Satu baris catatan pinjaman untuk halaman StockNext. */
    data class BarisPinjaman(
        val nama: String, val jenis: String,
        val jumlah: Long, val jam: String
    )

    fun daftarCatatanPinjaman(): List<BarisPinjaman> {
        if (catatanPinjaman.isEmpty()) return emptyList()
        return catatanPinjaman.split(";").mapNotNull { e ->
            val k = e.split("|")
            if (k.size < 4) null
            else BarisPinjaman(k[0], k[1], k[2].toLongOrNull() ?: 0L, k[3])
        }
    }

    /** Total piutang StockNext yang sedang beredar. */
    fun totalPiutang(): Long =
        bots.filter { it.utang > 0 }.sumOf { it.utang }

    /** Bot yang sedang meminjam, utang terbesar di depan. */
    fun daftarPeminjam(): List<BotState> =
        bots.filter { aktifBot(it) && it.utang > 0 }
            .sortedByDescending { it.utang }

    /** Biaya admin penjualan, dipotong dari hasil penjual
     *  dan masuk ke akun resmi StockNext. Berlaku untuk
     *  SEMUA penjualan — bot maupun pemain, tercocokkan
     *  antar peserta maupun ke kolam, sukarela maupun
     *  sita paksa. Tarifnya BERJENJANG menurut aset
     *  penjual (aturan pengguna): aset di atas Rp 1
     *  miliar hanya kena 1% — tarif rata 3% terasa
     *  mencekik pada penjualan raksasa — di bawah itu
     *  tetap 3%. Mengembalikan besar potongannya.
     *  Uangnya berpindah dari penjual, tidak diciptakan
     *  dari ketiadaan. */
    fun potongAdminJual(nilaiKotor: Long, asetPenjual: Long = 0L): Long {
        if (nilaiKotor <= 0) return 0L
        val persen = if (asetPenjual > 1_000_000_000L) 1L else 3L
        val admin = nilaiKotor * persen / 100
        saldoStockNext += admin
        return admin
    }

    /** Total aset pemain: tunai + nilai saham berjalan
     *  dikurangi utang bank yang masih berjalan — ukuran
     *  yang sama dengan kekayaan pemain di papan
     *  peringkat. Dipakai tarif admin jual berjenjang. */
    fun asetPemain(): Long = saldo + totalNilaiSaham() - sisaUtang

    /** Fee transaksi satu bot atas nilai tertentu: Maker
     *  bebas fee — mereka tumbal pasar, bukan pencari
     *  untung; fee hanya menggerus modal kutipannya. */
    private fun feeUntuk(b: BotState, nilai: Long): Long =
        if (b.gaya == GAYA_MAKER) 0L else (nilai * FEE_BOT).toLong()

    /** Admin jual satu bot: Maker bebas admin juga. */
    private fun adminUntuk(b: BotState, nilai: Long): Long =
        if (b.gaya == GAYA_MAKER) 0L
        else potongAdminJual(nilai, kekayaanBot(b))

    // ===== StockNext sebagai bank para bot =====

    /** Langkah antar angsuran pinjaman bot. */
    private const val TEMPO_CICILAN_BOT = 40

    /** Bunga flat per angsuran menurut modal awal bot —
     *  bot besar lebih dipercaya, bunganya lebih murah,
     *  meniru jenjang bunga pinjaman pemain. Batas atasnya
     *  5% per angsuran (aturan pengguna): bunga tidak
     *  boleh menekan peminjam sampai mati. */
    private fun bungaKreditBot(b: BotState): Double = when {
        b.saldoAwal >= 400_000_000L -> 0.02
        b.saldoAwal >= 200_000_000L -> 0.03
        b.saldoAwal >= 100_000_000L -> 0.04
        b.saldoAwal >= 50_000_000L -> 0.05
        else -> 0.05
    }

    /** Mencairkan pinjaman dari kas StockNext ke bot yang
     *  hendak membeli tapi tunainya kurang. Utang dicatat
     *  TOTAL di muka (pokok + bunga flat 6 angsuran) persis
     *  seperti pinjaman pemain. Kas StockNext berkurang
     *  sebesar pokok yang cair — perpindahan murni. */
    private fun pinjamKeStockNext(b: BotState, hargaLot: Long) {
        if (saldoStockNext <= 0L) return
        // Pokok (aturan pengguna): ada LIMIT beberapa
        // ratus juta — Rp 300jt — dan tidak pernah lebih
        // dari separuh modal awal peminjam, supaya bot
        // bertahan hidup: bot untung dari modalnya,
        // StockNext untung dari bunganya, tidak ada yang
        // dikubur. Kas StockNext tetap rem praktisnya:
        // kas kurang dari sasaran, cairnya seada kas.
        val target = minOf(b.saldoAwal / 3, 300_000_000L)
        val cair = minOf(target, saldoStockNext)
        if (cair < hargaLot * 2) return // terlalu kecil
        // Tenor PANJANG supaya angsuran MURAH, dan sekarang
        // berlaku untuk SEMUA peminjam (bukan cuma pinjaman
        // kebangkitan): 12 / 24 / 48 / 64 / sampai 120 kali
        // menurut besar pinjaman terhadap modal awal —
        // makin besar pinjamannya, makin panjang napasnya.
        // Bunganya tetap jenjang modal (maks 5% per
        // angsuran) TANPA pengali tenor — tenor panjang
        // tidak lagi dihukum bunga lebih mahal; bayaran
        // per angsuran menyusut karena pokoknya dihampar
        // lebih lama.
        val tenor = when {
            cair <= b.saldoAwal / 12 -> 12
            cair <= b.saldoAwal / 8 -> 24
            cair <= b.saldoAwal / 6 -> 48
            cair <= b.saldoAwal / 4 -> 64
            else -> 120
        }
        val bunga = bungaKreditBot(b)
        saldoStockNext -= cair
        b.saldo += cair
        val total = (cair * (1.0 + bunga * tenor)).toLong()
        b.utang = total
        b.utangPokok = cair
        b.angsuranBot = (total + tenor - 1) / tenor
        b.sisaTenorBot = tenor
        b.tempoBot = TEMPO_CICILAN_BOT
        b.gagalBot = 0
        b.sudahRestruk = false
        b.bungaBot = bunga
        catatPinjaman(b.nama, "PINJAM", cair)
        if (cair >= 50_000_000L) {
            tambahKabar(
                "🏦 StockNext meminjamkan ${rp(cair)} ke " +
                    "${b.nama} untuk modal berdagang (bunga " +
                    "${(bunga * 100).toInt()}% per angsuran, " +
                    "${tenor}x)."
            )
        }
    }

    /** STOCKNEXT IKUT BERDAGANG — hanya di sahamnya
     *  sendiri, SNXT (perintah pengguna). Kas rumah
     *  adalah kas yang sama dengan kas pinjaman: uang
     *  yang tertanam sebagai lot SNXT tidak bisa
     *  dipinjamkan selama tertanam, jadi rumah menjaga
     *  disiplinnya sendiri:
     *  - BELI bertahap menuju posisi paling banyak 30%
     *    dari kekayaan rumah (kas + nilai posisi), maks
     *    5% kas per langkah — 70% kas selalu siaga
     *    untuk pinjaman, subsidi, dan kebangkitan.
     *  - JUAL memanen untung bila harga >= 20% di atas
     *    harga rata-rata belinya, atau menipiskan
     *    posisi yang kegemukan (> 45% kekayaan rumah).
     *  Lawannya kolam publik seperti peserta lain
     *  (arusnya ikut menekan harga), tanpa biaya
     *  transaksi/admin — ini rumah berdagang di
     *  rumahnya sendiri. Semua arusnya perpindahan:
     *  kas StockNext <-> kas kolam. */
    private fun niatStockNext(langkah: Int): Boolean {
        val s = snxt
        val hargaLot = s.harga.toLong() * 100L
        if (hargaLot <= 0L) return false
        val nilaiPosisi = lotStockNext.toLong() * hargaLot
        val totalRumah = saldoStockNext + nilaiPosisi
        if (totalRumah <= 0L) return false
        val skala = minOf(langkah, 8)
        if (lotStockNext > 0 &&
            ((rataStockNext > 0.0 &&
                s.harga >= rataStockNext * 1.20) ||
                nilaiPosisi > totalRumah * 45 / 100)
        ) {
            val mampu = (s.poolUang / hargaLot).toInt()
            val lot = minOf(
                lotStockNext, mampu,
                batasOrder(s) * skala
            )
            if (lot <= 0) return false
            val nilai = hargaLot * lot
            saldoStockNext += nilai
            s.poolUang -= nilai
            s.poolLot += lot
            lotStockNext -= lot
            if (lotStockNext <= 0) rataStockNext = 0.0
            s.sisaTekanan -= lot / kedalaman(s)
            terapkanTekanan(s)
            catatAktivitas(
                "StockNext", "JUAL", s.kode, lot, s.harga
            )
            return true
        }
        val sasaran = totalRumah * 30 / 100
        if (nilaiPosisi < sasaran && saldoStockNext > hargaLot) {
            val lot = minOf(
                ((sasaran - nilaiPosisi) / hargaLot).toInt(),
                (saldoStockNext * 5 / 100 / hargaLot).toInt() *
                    skala,
                batasOrder(s) * skala,
                s.poolLot,
                (saldoStockNext / hargaLot).toInt()
            )
            if (lot <= 0) return false
            val nilai = hargaLot * lot
            rataStockNext = if (lotStockNext > 0) {
                (rataStockNext * lotStockNext +
                    s.harga * lot) / (lotStockNext + lot)
            } else s.harga.toDouble()
            saldoStockNext -= nilai
            s.poolUang += nilai
            s.poolLot -= lot
            lotStockNext += lot
            s.sisaTekanan += lot / kedalaman(s)
            terapkanTekanan(s)
            catatAktivitas(
                "StockNext", "BELI", s.kode, lot, s.harga
            )
            return true
        }
        return false
    }

    /** Jam cicilan bot: berjalan tiap langkah pasar. Bayar
     *  dari saldo; pokok + bunga kembali ke kas StockNext.
     *  Tak mampu bayar: denda 5% dan tunggakan dicatat;
     *  sepuluh kali berturut-turut = LIKUIDASI paksa, meniru
     *  aturan penyitaan pinjaman pemain. */
    /** Menjual SEBAGIAN saham bot ke kolam — dari
     *  kepemilikan terbesar dulu, per 100 lot — sampai
     *  saldonya mencapai target. Dipakai menutup angsuran:
     *  bot yang kaya saham tapi miskin tunai tidak boleh
     *  dinyatakan menunggak hanya karena uangnya sedang
     *  bekerja di pasar; gagal bayar hanya untuk yang
     *  kekayaan totalnya memang tak sanggup. */
    private fun jualUntukCicilan(b: BotState, targetSaldo: Long) {
        val urutan = semua.indices.sortedByDescending {
            b.lot[it] * 100L * semua[it].harga
        }
        for (idx in urutan) {
            val s = semua[idx]
            while (b.lot[idx] > 0 && b.saldo < targetSaldo) {
                val hargaLot = s.harga.toLong() * 100L
                val mampu = (s.poolUang /
                    (hargaLot * (1.0 - FEE_BOT))).toInt()
                val isi = minOf(b.lot[idx], 100, mampu)
                if (isi <= 0) break
                val nilai = hargaLot * isi
                val fee = (nilai * FEE_BOT).toLong()
                val admin = potongAdminJual(nilai, kekayaanBot(b))
                b.saldo += nilai - fee - admin
                s.poolUang -= nilai - fee
                s.poolLot += isi
                b.lot[idx] -= isi
                s.sisaTekanan -= isi / kedalaman(s)
                terapkanTekanan(s)
            }
        }
    }

    private fun prosesCicilanBot(langkah: Int) {
        // MORATORIUM PASAR (aturan bertahan hidup):
        // bila rata-rata perubahan harian ketiga saham
        // jatuh -15% atau lebih dalam, seluruh jam
        // cicilan BERHENTI hari itu — tidak ada angsuran
        // jatuh tempo, tidak ada gagal, tidak ada denda.
        // Menagih di tengah kepanikan memaksa bot menjual
        // ke harga jatuh dan menyeret bot lain ikut mati;
        // tagihannya tidak hilang, hanya menunggu pasar
        // bernapas.
        val rataPerubahan = semua.sumOf {
            (it.harga - it.prevClose).toDouble() /
                maxOf(1, it.prevClose)
        } / semua.size
        if (rataPerubahan <= -0.15) return
        for (b in bots) {
            if (!aktifBot(b) || b.utang <= 0L) continue
            b.tempoBot -= langkah
            if (b.tempoBot > 0) continue
            b.tempoBot = TEMPO_CICILAN_BOT
            val bayar = minOf(b.angsuranBot, b.utang)
            if (b.saldo < bayar) {
                // Tunai kurang: jual sebagian saham dulu
                // untuk menutup angsuran ini.
                jualUntukCicilan(b, bayar)
            }
            if (b.saldo >= bayar) {
                val pokokDibayar = bayar * b.utangPokok / b.utang
                totalBungaStockNext += bayar - pokokDibayar
                b.utangPokok -= pokokDibayar
                b.saldo -= bayar
                saldoStockNext += bayar
                b.utang -= bayar
                b.sisaTenorBot--
                b.gagalBot = 0
                if (b.utang <= 0L || b.sisaTenorBot <= 0) {
                    b.utang = 0L
                    b.utangPokok = 0L
                    b.angsuranBot = 0L
                    b.sisaTenorBot = 0
                    b.dinginPinjam = 300
                    b.sudahRestruk = false
                    catatPinjaman(b.nama, "LUNAS", bayar)
                }
            } else {
                b.gagalBot++
                b.utang += bayar * 5 / 100
                if (b.gagalBot >= 5 && !b.sudahRestruk &&
                    b.sisaTenorBot > 0
                ) {
                    // RESTRUKTURISASI (aturan bertahan
                    // hidup, SEKALI per pinjaman): di
                    // ambang bahaya, sisa tenor diper-
                    // panjang separuhnya dan angsuran
                    // dihitung ulang dari sisa utang —
                    // cicilan mengecil, penghitung gagal
                    // mulai lagi dari nol. Sesudah dipakai
                    // sekali, tangga likuidasi berjalan
                    // normal sampai 10x gagal.
                    b.sudahRestruk = true
                    b.gagalBot = 0
                    b.sisaTenorBot += b.sisaTenorBot / 2
                    b.angsuranBot =
                        (b.utang + b.sisaTenorBot - 1) /
                            b.sisaTenorBot
                    catatPinjaman(
                        b.nama, "RESTRUK", b.angsuranBot
                    )
                    tambahKabar(
                        "🔧 Pinjaman ${b.nama} " +
                            "direstrukturisasi: tenor " +
                            "diperpanjang, angsuran turun " +
                            "menjadi ${rp(b.angsuranBot)}."
                    )
                } else {
                    catatPinjaman(b.nama, "GAGAL", bayar)
                    if (b.gagalBot >= 10) likuidasiBot(b)
                }
            }
        }
    }

    /** Likuidasi paksa peminjam yang gagal bayar 10x
     *  berturut-turut: seluruh sahamnya dibeli paksa oleh
     *  kolam pada harga pasar (sebesar kas kolam yang ada,
     *  kena fee + admin seperti penjualan biasa), hasilnya
     *  ditambah saldo bot dipakai melunasi utang ke
     *  StockNext; sisa utang yang tak tertagih
     *  dihapusbukukan — risiko banknya, tanpa rupiah yang
     *  diciptakan atau dimusnahkan. */
    private fun likuidasiBot(b: BotState) {
        var hasil = b.saldo
        for ((idx, s) in semua.withIndex()) {
            val lot = b.lot[idx]
            if (lot <= 0) continue
            val nilaiKotor = lot * 100L * s.harga
            val dibayar = minOf(nilaiKotor, s.poolUang)
            val fee = (dibayar * FEE_BOT).toLong()
            val admin = potongAdminJual(dibayar, kekayaanBot(b))
            hasil += dibayar - fee - admin
            s.poolUang -= dibayar - fee
            s.poolLot += lot
            b.lot[idx] = 0
            b.hargaRata[idx] = 0.0
            b.hargaPuncak[idx] = 0.0
            // Buangan besar menekan harga seperti jualan
            // biasa, diskalakan kedalaman pasarnya.
            s.sisaTekanan -= lot / kedalaman(s)
            terapkanTekanan(s)
        }
        // Waran yang masih dipegang disita ke float waran.
        if (b.lotWaran > 0) {
            waranPoolLot += b.lotWaran
            b.lotWaran = 0
            b.rataWaran = 0.0
        }
        val utangLama = b.utang
        val terbayar = minOf(hasil, utangLama)
        saldoStockNext += terbayar
        b.saldo = hasil - terbayar
        b.utang = 0L
        b.utangPokok = 0L
        b.angsuranBot = 0L
        b.sisaTenorBot = 0
        b.gagalBot = 0
        b.dinginPinjam = 300
        catatPinjaman(b.nama, "LIKUIDASI", terbayar)
        tambahKabar(
            "⚖️ ${b.nama} gagal membayar cicilan StockNext " +
                "10x berturut-turut — seluruh sahamnya " +
                "dilikuidasi paksa. Utang ${rp(utangLama)}, " +
                "tertagih ${rp(terbayar)}" +
                if (terbayar < utangLama)
                    "; sisanya dihapusbukukan sebagai risiko StockNext."
                else "."
        )
    }

    // ===== WARAN: saham kejutan berumur pendek =====
    // Bukan saham tetap: tiap babak namanya ACAK, umurnya
    // cuma ±11 menit waktu aplikasi — 1 menit pra-pesan
    // ala IPO (pesan dulu di harga IPO, diisi saat dagang
    // dibuka, proporsional bila kelebihan permintaan),
    // lalu 10 menit perdagangan bebas melawan kolam waran
    // sendiri yang DANGKAL (gampang digoyang — memang
    // sifat waran), lalu BERAKHIR: semua kepemilikan
    // diselesaikan tunai pada harga terakhir dari kas
    // kolam waran (bila kasnya kurang, semua pemegang
    // menerima proporsional — risiko kolam kering berlaku
    // seperti pasar utama). Sesudah berakhir, babak baru
    // dengan nama acak lain langsung dimulai.

    const val FASE_PRAPESAN: Int = 0
    const val FASE_DAGANG: Int = 1

    /** 40 langkah x 1,5 detik = 1 menit pra-pesan. */
    private const val LANGKAH_PRAPESAN = 40

    /** 400 langkah x 1,5 detik = 10 menit perdagangan. */
    private const val LANGKAH_DAGANG = 400

    /** Kedalaman kolam waran: sengaja dangkal supaya
     *  harganya liar — 25 lot per satuan tekanan. */
    private const val KEDALAMAN_WARAN = 25.0

    // ===== Jam tutup pasar saham (aturan pengguna) =====
    // Pasar saham berjalan dalam SESI 12 jam, lalu seluruh
    // saham BERISTIRAHAT 1 jam (jam tutup): tidak ada
    // perdagangan saham, harga membeku. Saat pasar dibuka
    // lagi, perhitungan dihitung ulang dari harga terakhir
    // tiap saham — gulungHari menjadikan harga terakhir
    // patokan baru (prevClose), jadi band ARA/ARB sesi
    // berikutnya berpatok ke sana dan perubahan hari
    // kembali 0%. Itu melepaskan kunci pembeli: skor beli
    // gaya VALUE memuat -perubahan x 0,45 dan KONSERVATIF
    // -perubahan x 0,3, jadi saham yang sudah "+578% hari
    // ini" praktis mustahil dibeli kedua gaya berduit itu;
    // patokan baru membuat mereka masuk lagi. Waran TIDAK
    // ikut tutup — instrumen sampingan bersiklus sendiri.
    // 1 langkah = 1,5 detik: 12 jam = 28.800 langkah,
    // 1 jam = 2.400 langkah.
    const val LANGKAH_SESI = 28_800
    const val LANGKAH_TUTUP = 2_400
    var pasarTutup: Boolean = false
    var sisaTutup: Int = 0
    var langkahSesi: Int = 0

    /** Format sisa langkah menjadi teks rentang waktu. */
    private fun teksRentangLangkah(langkah: Int): String {
        val detik = (langkah * 3) / 2
        return when {
            detik >= 3600 -> "±${detik / 3600}j ${(detik % 3600) / 60}m"
            detik >= 60 -> "±${detik / 60} mnt"
            else -> "±$detik dtk"
        }
    }

    /** Teks status sesi pasar untuk UI. */
    fun teksStatusPasar(): String =
        if (pasarTutup) {
            "🔴 Jam tutup — seluruh saham beristirahat, " +
                "buka lagi ${teksRentangLangkah(sisaTutup)}"
        } else {
            "🟢 Pasar buka — jam tutup dalam " +
                teksRentangLangkah(LANGKAH_SESI - langkahSesi)
        }

    var waranFase: Int = FASE_PRAPESAN
    var waranNama: String = ""
    var waranKode: String = ""
    var waranHarga: Int = 0
    var waranHargaIpo: Int = 0
    var waranPoolLot: Int = 0
    var waranPoolUang: Long = 0L
    var waranSisaLangkah: Int = 0
    private var waranTekanan: Double = 0.0
    val waranHistori: MutableList<Int> = mutableListOf()

    /** Pra-pesan pemain pada babak berjalan (lot + rupiah
     *  yang sudah dibayar di muka dari saldo). */
    var waranPraLot: Int = 0
    var waranPraBayar: Long = 0L

    /** Kepemilikan waran pemain. */
    var lotWaran: Int = 0
    var rataWaran: Double = 0.0

    /** Ringkasan babak waran terakhir yang berakhir. */
    var waranHasilTerakhir: String = ""

    /** Pra-pesan bot: indeks bot -> lot yang dipesan.
     *  Dibayar saat pengisian (dibuka perdagangan). */
    private val praPesanBot = mutableMapOf<Int, Int>()

    /** Bot yang pra-pesannya terpangkas alokasi: mereka
     *  mengejar kekurangan itu di awal perdagangan,
     *  seperti kerumunan IPO yang tidak kebagian jatah —
     *  salah satu bahan bakar lonjakan harga pembuka.
     *  Hanya hidup selama babak berjalan (tak disimpan). */
    private val waranKejar = mutableSetOf<Int>()

    private val NAMA_WARAN_AWAL = listOf(
        "Nusa", "Cakra", "Bima", "Satria", "Wira", "Mega",
        "Arka", "Tara", "Gala", "Raya", "Daya", "Kala"
    )
    private val NAMA_WARAN_AKHIR = listOf(
        "Tech", "Daya", "Prima", "Karya", "Labs", "Corp",
        "Digital", "Ventura", "Sinergi", "Mandala"
    )

    /** Memulai babak waran baru: nama & kode acak, harga
     *  IPO acak, float acak, fase pra-pesan. Bot ikut
     *  memesan di muka (±35% bot, 2–8% kasnya). */
    private fun mulaiWaranBaru() {
        val nama = "${NAMA_WARAN_AWAL.random()} " +
            NAMA_WARAN_AKHIR.random()
        waranNama = nama
        waranKode = nama.split(" ")
            .map { it.first() }.joinToString("") +
            Random.nextInt(10, 100)
        waranHargaIpo = listOf(
            50, 100, 150, 200, 250, 500, 750, 1000
        ).random()
        waranHarga = waranHargaIpo
        // Float berbasis NILAI RUPIAH, bukan lot tetap:
        // pra-pesan bot berdenominasi rupiah (persen dari
        // kasnya), jadi float lot tetap membuat rasio
        // langganan runtuh di harga IPO tinggi — uang yang
        // sama hanya membeli sedikit lot, antrean tidak
        // pernah penuh, harga pembuka tidak pernah
        // melesat. Nilainya dikalibrasi ke skala antrean
        // bot yang sebenarnya (terukur: total pra-pesan
        // berkumpul di kisaran puluhan juta) — float
        // Rp 30-90jt membuat antrean kerap penuh di
        // semua harga IPO.
        val nilaiFloat = Random.nextLong(30_000_000L, 90_000_001L)
        waranPoolLot = (nilaiFloat / (waranHargaIpo * 100L))
            .toInt().coerceIn(200, 40_000)
        waranPoolUang = 0L
        waranTekanan = 0.0
        waranFase = FASE_PRAPESAN
        waranSisaLangkah = LANGKAH_PRAPESAN
        waranHistori.clear()
        waranHistori.add(waranHarga)
        waranPraLot = 0
        waranPraBayar = 0L
        praPesanBot.clear()
        waranKejar.clear()
        for ((i, b) in bots.withIndex()) {
            if (!aktifBot(b)) continue
            if (b.gaya == GAYA_MAKER) continue
            if (Random.nextFloat() >= 0.75f) continue
            // Waran itu lauk spekulasi, bukan makanan pokok:
            // pesanan dibatasi maksimal 10% kekayaan bot.
            // Partisipasinya sengaja ramai & ukurannya
            // digedein supaya pra-pesan kerap MEMBLUDAK
            // melewati float — syarat lonjakan IPO.
            val anggaran = minOf(
                (saldoBelanja(b) * Random.nextDouble(0.06, 0.12)).toLong(),
                (kekayaanBot(b) * 0.25).toLong()
            )
            val lot =
                (anggaran / (waranHargaIpo * 100L)).toInt()
            if (lot > 0) praPesanBot[i] = lot
        }
        tambahKabar(
            "📣 IPO WARAN BARU: $waranNama ($waranKode)! " +
                "Harga IPO ${rp(waranHargaIpo.toLong())} — " +
                "pra-pesan dibuka 1 menit, lalu dagang " +
                "10 menit saja sebelum berakhir."
        )
    }

    /** Membuka perdagangan: pra-pesan diisi dari float,
     *  proporsional bila total permintaan melebihinya. */
    private fun bukaPerdaganganWaran() {
        val floatAwal = waranPoolLot
        val totalMinta = waranPraLot + praPesanBot.values.sum()
        val rasio = if (totalMinta > waranPoolLot && totalMinta > 0)
            waranPoolLot.toDouble() / totalMinta else 1.0
        if (waranPraLot > 0) {
            var isi = (waranPraLot * rasio).toInt()
            // Jatah minimum pemain: pra-pesan yang sah tidak
            // pernah dibulatkan pro-rata menjadi nol selama
            // float masih ada — ia sudah membayar di muka.
            if (isi == 0 && waranPoolLot > 0) isi = 1
            val biayaIsi = isi * 100L * waranHargaIpo
            val kembali = waranPraBayar - biayaIsi
            if (kembali > 0L) saldo += kembali
            if (isi > 0) {
                lotWaran = isi
                rataWaran = waranHargaIpo.toDouble()
                waranPoolLot -= isi
                waranPoolUang += biayaIsi
                catatAktivitas(
                    "Kamu", "BELI", waranKode, isi, waranHargaIpo
                )
            }
            waranPraLot = 0
            waranPraBayar = 0L
        }
        waranKejar.clear()
        for ((i, lotMinta) in praPesanBot) {
            val b = bots[i]
            if (!aktifBot(b)) continue
            var isi = (lotMinta * rasio).toInt()
            val mampu = (b.saldo /
                (waranHargaIpo * 100L * (1.0 + FEE_BOT))).toInt()
            isi = minOf(isi, mampu, waranPoolLot)
            if (isi < lotMinta) waranKejar.add(i)
            if (isi <= 0) continue
            val nilai = isi * 100L * waranHargaIpo
            val fee = (nilai * FEE_BOT).toLong()
            b.saldo -= nilai + fee
            waranPoolUang += nilai + fee
            b.lotWaran = isi
            b.rataWaran = waranHargaIpo.toDouble()
            b.sejakBeli = 0
            waranPoolLot -= isi
        }
        praPesanBot.clear()
        // LONJAKAN IPO: pasar membuka DI ATAS harga IPO
        // mengikuti kepenuhan antrean — langganan di atas
        // 70% float sudah mengangkat harga pembuka
        // (antrean nyaris penuh = barang langka); lewat
        // 100% naiknya menanjak sampai tutup +150%.
        // Pengisi tetap membayar harga IPO; keuntungan
        // kertas itu hadiah antrean mereka, persis IPO
        // sungguhan yang diburu.
        var persenNaik = 0.0
        if (floatAwal > 0 && totalMinta > 0) {
            val rasioMinta = totalMinta.toDouble() / floatAwal
            val premium = when {
                rasioMinta > 1.0 -> minOf(
                    (rasioMinta - 1.0) * 0.6, 1.5
                )
                rasioMinta > 0.7 -> (rasioMinta - 0.7) * 0.5
                else -> 0.0
            }
            if (premium > 0.0) {
                waranHarga = waranHargaIpo +
                    (waranHargaIpo * premium).toInt()
                val f = fraksi(waranHarga)
                if (f > 1) waranHarga -= waranHarga % f
                if (waranHarga <= waranHargaIpo) {
                    waranHarga = waranHargaIpo + f
                }
                persenNaik =
                    (waranHarga - waranHargaIpo) * 100.0 /
                        waranHargaIpo
                waranHistori.clear()
                waranHistori.add(waranHargaIpo)
                waranHistori.add(waranHarga)
            }
        }
        waranFase = FASE_DAGANG
        waranSisaLangkah = LANGKAH_DAGANG
        tambahKabar(
            "🔔 Waran $waranKode resmi diperdagangkan di " +
                "${rp(waranHarga.toLong())}!" +
                (if (persenNaik > 0.0)
                    " Pra-pesan membludak — dibuka melonjak " +
                        "+${persenNaik.toInt()}% dari harga IPO!"
                else "") +
                " Berakhir dalam 10 menit — sesudah itu " +
                "semua kepemilikan diselesaikan tunai pada " +
                "harga terakhir."
        )
    }

    /** Jam waran: berjalan tiap langkah pasar. Mengembalikan
     *  true bila ada yang berubah (fase berganti / harga
     *  bergerak) supaya halaman yang tampil menyegarkan. */
    private fun langkahWaran(langkah: Int): Boolean {
        if (waranNama.isEmpty()) {
            mulaiWaranBaru()
            return true
        }
        val hargaSebelum = waranHarga
        waranSisaLangkah -= langkah
        if (waranFase == FASE_PRAPESAN) {
            if (waranSisaLangkah <= 0) {
                bukaPerdaganganWaran()
                return true
            }
            return false
        }
        if (waranSisaLangkah <= 0) {
            selesaikanWaran()
            return true
        }
        waranHistori.add(waranHarga)
        while (waranHistori.size > 240) waranHistori.removeAt(0)
        if (langkah > 1) return waranHarga != hargaSebelum
        val calon = bots.indices
            .filter {
                aktifBot(bots[it]) && bots[it].gaya != GAYA_MAKER
            }
            .shuffled().take(8)
        for (i in calon) aksiWaranBot(i, bots[i])
        return waranHarga != hargaSebelum
    }

    /** Satu keputusan waran satu bot: jual saat untung
     *  besar / rugi / waktu hampir habis; beli mengejar
     *  kenaikan (FOMO), berburu penurunan, atau acak. */
    private fun aksiWaranBot(idx: Int, b: BotState) {
        val hargaLot = waranHarga.toLong() * 100L
        if (hargaLot <= 0L) return
        // Mode kejar: bot yang jatah IPO-nya terpangkas
        // memburu kekurangannya selama ±100 langkah awal
        // perdagangan dan enggan menjual kecuali untung
        // besar / rugi dalam.
        val mengejar = idx in waranKejar &&
            waranSisaLangkah > LANGKAH_DAGANG - 100
        if (b.lotWaran > 0) {
            val pl = if (b.rataWaran > 0)
                (waranHarga - b.rataWaran) * 100.0 / b.rataWaran
            else 0.0
            val mauJual = if (mengejar)
                pl >= 40.0 || pl <= -35.0
            else
                pl >= 25.0 || pl <= -20.0 ||
                    waranSisaLangkah <= 40 ||
                    Random.nextFloat() < 0.10f
            if (mauJual) {
                val lot = if (pl >= 25.0 || waranSisaLangkah <= 40)
                    b.lotWaran
                else maxOf(1, b.lotWaran / 2)
                jualWaranBot(b, lot)
                return
            }
        }
        val ubahIpo =
            (waranHarga - waranHargaIpo) * 100.0 / waranHargaIpo
        var peluang = when {
            ubahIpo > 30.0 -> 0.55f
            ubahIpo > 10.0 -> 0.40f
            ubahIpo < -30.0 -> 0.35f
            else -> 0.18f
        }
        if (mengejar) peluang = minOf(0.85f, peluang * 1.8f)
        if (Random.nextFloat() >= peluang) return
        // Batas eksposur: nilai posisi waran satu bot tidak
        // boleh melewati 10% kekayaannya — waran yang amblas
        // tidak boleh menyeret bot sehat ke kuburan.
        val nilaiPosisi = b.lotWaran * 100L * waranHarga
        val batas = (kekayaanBot(b) * 0.10).toLong()
        if (nilaiPosisi >= batas) return
        val anggaran = minOf(
            (saldoBelanja(b) * Random.nextDouble(0.005, 0.02)).toLong(),
            batas - nilaiPosisi
        )
        val lot = (anggaran / hargaLot).toInt()
        if (lot > 0) beliWaranBot(b, lot)
    }

    /** Tekanan harga waran: kolamnya dangkal, jadi arus
     *  kecil pun mengayun harga beberapa fraksi. */
    private fun terapkanTekananWaran() {
        waranTekanan = waranTekanan.coerceIn(-6.0, 6.0)
        val d = waranTekanan.toInt().coerceIn(-3, 3)
        if (d == 0) return
        val f = fraksi(waranHarga)
        waranHarga = maxOf(f, waranHarga + d * f)
        waranTekanan -= d
    }

    private fun beliWaranBot(b: BotState, lotMinta: Int) {
        var sisa = minOf(lotMinta, waranPoolLot)
        var terisi = 0
        while (sisa > 0) {
            val hargaLot = waranHarga.toLong() * 100L
            val mampu =
                (b.saldo / (hargaLot * (1.0 + FEE_BOT))).toInt()
            val isi = minOf(sisa, 100, mampu)
            if (isi <= 0) break
            val nilai = hargaLot * isi
            val fee = (nilai * FEE_BOT).toLong()
            b.saldo -= nilai + fee
            waranPoolUang += nilai + fee
            waranPoolLot -= isi
            val lama = b.lotWaran
            b.rataWaran = if (lama == 0) waranHarga.toDouble()
            else (b.rataWaran * lama + waranHarga * isi) /
                (lama + isi)
            b.lotWaran += isi
            terisi += isi
            sisa -= isi
            waranTekanan += isi / KEDALAMAN_WARAN
            terapkanTekananWaran()
        }
        if (terisi > 0) {
            b.sejakBeli = 0
            catatAktivitas(
                b.nama, "BELI", waranKode, terisi, waranHarga
            )
        }
    }

    private fun jualWaranBot(b: BotState, lotMinta: Int) {
        var sisa = minOf(lotMinta, b.lotWaran)
        var terisi = 0
        while (sisa > 0) {
            val hargaLot = waranHarga.toLong() * 100L
            var isi = minOf(sisa, 100)
            val nilaiPenuh = hargaLot * isi
            if (nilaiPenuh - (nilaiPenuh * FEE_BOT).toLong() >
                waranPoolUang
            ) {
                isi = (waranPoolUang /
                    (hargaLot * (1.0 - FEE_BOT))).toInt()
                isi = minOf(isi, sisa)
            }
            if (isi <= 0) break
            val nilai = hargaLot * isi
            val fee = (nilai * FEE_BOT).toLong()
            val admin = potongAdminJual(nilai, kekayaanBot(b))
            b.saldo += nilai - fee - admin
            waranPoolUang -= nilai - fee
            waranPoolLot += isi
            b.lotWaran -= isi
            if (b.lotWaran == 0) b.rataWaran = 0.0
            terisi += isi
            sisa -= isi
            waranTekanan -= isi / KEDALAMAN_WARAN
            terapkanTekananWaran()
        }
        if (terisi > 0) {
            catatAktivitas(
                b.nama, "JUAL", waranKode, terisi, waranHarga
            )
        }
    }

    /** Akhir babak: semua kepemilikan diselesaikan tunai
     *  pada harga terakhir dari kas kolam waran; bila kas
     *  kurang dari kewajiban, semua pemegang menerima
     *  proporsional. Sisa debu kolam disapu ke kas kolam
     *  utama. Babak baru langsung dimulai. */
    private fun selesaikanWaran() {
        val hargaAkhir = waranHarga
        val totalLot = lotWaran + bots.sumOf { it.lotWaran }
        val kewajiban = totalLot * 100L * hargaAkhir
        val rasio = if (kewajiban > 0L)
            minOf(1.0, waranPoolUang.toDouble() / kewajiban)
        else 1.0
        var diterimaPemain = 0L
        if (lotWaran > 0) {
            catatAktivitas(
                "Kamu", "JUAL", waranKode, lotWaran, hargaAkhir
            )
            val kotor =
                (lotWaran * 100L * hargaAkhir * rasio).toLong()
            val admin = potongAdminJual(kotor, asetPemain())
            diterimaPemain = kotor - admin
            saldo += diterimaPemain
            waranPoolUang -= kotor
            lotWaran = 0
            rataWaran = 0.0
        }
        for (b in bots) {
            if (b.lotWaran <= 0) continue
            val kotor =
                (b.lotWaran * 100L * hargaAkhir * rasio).toLong()
            val admin = potongAdminJual(kotor, kekayaanBot(b))
            b.saldo += kotor - admin
            waranPoolUang -= kotor
            b.lotWaran = 0
            b.rataWaran = 0.0
        }
        if (waranPoolUang > 0L) {
            sebarKeKolam(waranPoolUang)
            waranPoolUang = 0L
        }
        val catatanRasio = if (rasio < 1.0)
            " Kolam waran hanya sanggup membayar " +
                "${(rasio * 100).toInt()}% dari nilai akhir — " +
                "sisanya hangus bersama kolamnya."
        else ""
        waranHasilTerakhir =
            "$waranNama ($waranKode) berakhir di " +
                rp(hargaAkhir.toLong()) +
                if (diterimaPemain > 0L)
                    " — kamu menerima ${rp(diterimaPemain)}"
                else ""
        tambahKabar(
            "⌛ Waran $waranKode BERAKHIR di harga " +
                "${rp(hargaAkhir.toLong())}. Semua " +
                "kepemilikan diselesaikan tunai pada harga " +
                "terakhir.$catatanRasio"
        )
        mulaiWaranBaru()
    }

    // ===== Transaksi waran PEMAIN (dari halaman Waran) =====

    /** Pemain memesan waran di harga IPO selama pra-pesan:
     *  dibayar di muka dari saldo; pengisian (mungkin
     *  proporsional) terjadi saat perdagangan dibuka, dan
     *  sisa pembayaran yang tak terisi dikembalikan. */
    fun praPesanWaran(c: Context, lot: Int): String {
        if (waranFase != FASE_PRAPESAN)
            return "Pra-pesan sudah ditutup."
        if (lot <= 0) return "Jumlah tidak sah."
        val biaya = lot * 100L * waranHargaIpo
        if (biaya > saldo)
            return "Saldo tidak cukup untuk pra-pesan ini."
        saldo -= biaya
        waranPraLot += lot
        waranPraBayar += biaya
        simpan(c)
        return "Pra-pesan $lot lot $waranKode tercatat " +
            "(${rp(biaya)}). Diisi saat perdagangan dibuka."
    }

    /** Membatalkan seluruh pra-pesan pemain: bayar kembali
     *  penuh. */
    fun batalPraPesanWaran(c: Context): String {
        if (waranPraLot <= 0) return "Tidak ada pra-pesan."
        val kembali = waranPraBayar
        saldo += kembali
        waranPraLot = 0
        waranPraBayar = 0L
        simpan(c)
        return "Pra-pesan dibatalkan; ${rp(kembali)} kembali."
    }

    /** Pemain membeli waran dari kolamnya selama dagang,
     *  berjalan per 100 lot seperti arus bot. */
    fun beliWaranPemain(c: Context, lotMinta: Int): String {
        if (waranFase != FASE_DAGANG)
            return "Perdagangan waran belum dibuka."
        var sisa = minOf(lotMinta, waranPoolLot)
        if (sisa <= 0) return "Stok waran di kolam habis."
        var terisi = 0
        while (sisa > 0) {
            val hargaLot = waranHarga.toLong() * 100L
            val mampu = (saldo / hargaLot).toInt()
            val isi = minOf(sisa, 100, mampu)
            if (isi <= 0) break
            val nilai = hargaLot * isi
            saldo -= nilai
            waranPoolUang += nilai
            waranPoolLot -= isi
            val lama = lotWaran
            rataWaran = if (lama == 0) waranHarga.toDouble()
            else (rataWaran * lama + waranHarga * isi) /
                (lama + isi)
            lotWaran += isi
            terisi += isi
            sisa -= isi
            waranTekanan += isi / KEDALAMAN_WARAN
            terapkanTekananWaran()
        }
        if (terisi > 0) {
            catatAktivitas(
                "Kamu", "BELI", waranKode, terisi, waranHarga
            )
        }
        simpan(c)
        return if (terisi > 0)
            "Membeli $terisi lot $waranKode."
        else "Saldo tidak cukup."
    }

    /** Pemain menjual warannya ke kolam selama dagang;
     *  kena biaya admin 3% seperti penjualan lain. */
    fun jualWaranPemain(c: Context, lotMinta: Int): String {
        if (waranFase != FASE_DAGANG)
            return "Perdagangan waran belum dibuka."
        var sisa = minOf(lotMinta, lotWaran)
        if (sisa <= 0) return "Kamu tidak memegang waran ini."
        var terisi = 0
        var diterima = 0L
        while (sisa > 0) {
            val hargaLot = waranHarga.toLong() * 100L
            var isi = minOf(sisa, 100)
            if (hargaLot * isi > waranPoolUang) {
                isi = (waranPoolUang / hargaLot).toInt()
                isi = minOf(isi, sisa)
            }
            if (isi <= 0) break
            val nilai = hargaLot * isi
            val admin = potongAdminJual(nilai, asetPemain())
            saldo += nilai - admin
            diterima += nilai - admin
            waranPoolUang -= nilai
            waranPoolLot += isi
            lotWaran -= isi
            if (lotWaran == 0) rataWaran = 0.0
            terisi += isi
            sisa -= isi
            waranTekanan -= isi / KEDALAMAN_WARAN
            terapkanTekananWaran()
        }
        if (terisi > 0) {
            catatAktivitas(
                "Kamu", "JUAL", waranKode, terisi, waranHarga
            )
        }
        simpan(c)
        return if (terisi > 0)
            "Menjual $terisi lot $waranKode; diterima " +
                rp(diterima) + " (sesudah admin 3%)."
        else "Kas kolam waran habis; belum bisa menjual."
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

    /** Antrian bot gugur yang menunggu dihidupkan kembali
     *  oleh StockNext, format "nama|gaya|modalAwal" per
     *  entri dipisah ";", yang paling lama mati di depan
     *  (FIFO). Slot kosong sendirian tidak cukup — botnya
     *  harus tercatat di sini supaya identitasnya (nama,
     *  gaya, modal awal) bisa dipulihkan persis. */
    var antrianBangkit: String = ""

    /** Jeda langkah sebelum kebangkitan berikutnya boleh
     *  terjadi — kebangkitan TIDAK PERNAH serentak: satu
     *  bot per jeda, dan kematian baru ikut menundanya
     *  (masa berkabung pasar). */
    var dinginBangkit: Int = 0

    /** Total bot yang pernah dihidupkan kembali. */
    var totalBangkit: Int = 0

    /** Satu identitas bot gugur dalam antrian bangkit. */
    data class CalonBangkit(
        val nama: String, val gaya: Int, val modalAwal: Long
    )

    /** Daftar antrian bangkit, penunggu terlama di depan. */
    fun daftarAntrianBangkit(): List<CalonBangkit> {
        if (antrianBangkit.isEmpty()) return emptyList()
        return antrianBangkit.split(";").mapNotNull { entri ->
            val k = entri.split("|")
            if (k.size < 3) null else CalonBangkit(
                k[0], k[1].toIntOrNull() ?: 3,
                k[2].toLongOrNull() ?: 0L
            )
        }
    }

    /** Memasukkan bot yang baru gugur ke antrian bangkit. */
    private fun catatAntrianBangkit(b: BotState) {
        val entri = "${b.nama}|${b.gaya}|${b.saldoAwal}"
        val daftar = if (antrianBangkit.isEmpty()) mutableListOf()
        else antrianBangkit.split(";").toMutableList()
        daftar.add(entri)
        while (daftar.size > 200) daftar.removeAt(0)
        antrianBangkit = daftar.joinToString(";")
    }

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
        "SNXT" -> 100_000
        else -> 15_000
    }

    // Kas kolam kini PER SAHAM (lihat
    // SahamState.poolUang): tidak ada lagi pot
    // bersama. Dua helper berikut menampung arus
    // lama yang dulu masuk/keluar pot bersama.
    /** Menabur sejumlah kas ke semua kolam saham
     *  secara merata (sisa pembagian ke saham
     *  pertama). Dipakai arus yang dulu masuk pot
     *  bersama: sisa kas bot bangkrut, sapuan
     *  kelebihan kas Maker, dan debu sisa kas waran
     *  sesudah kedaluwarsa. Perpindahan, bukan uang
     *  baru. */
    fun sebarKeKolam(jumlah: Long) {
        if (jumlah <= 0L || semua.isEmpty()) return
        val bagi = jumlah / semua.size
        for (s in semua) s.poolUang += bagi
        semua[0].poolUang += jumlah - bagi * semua.size
    }

    /** Mengambil kas dari kolam-kolam saham, mulai
     *  dari yang paling gemuk, sampai sejumlah yang
     *  diminta atau kolam habis. Mengembalikan jumlah
     *  yang benar-benar terambil. Dipakai tambalan
     *  modal Maker dan migrasi pendanaan bot. */
    fun ambilDariKolam(jumlah: Long): Long {
        var sisa = jumlah
        if (sisa <= 0L) return 0L
        for (s in semua.sortedByDescending { it.poolUang }) {
            if (sisa <= 0L) break
            val ambil = minOf(s.poolUang, sisa)
            s.poolUang -= ambil
            sisa -= ambil
        }
        return jumlah - sisa
    }

    /** Mencatat satu transaksi ke pita aktivitas pasar. */
    fun catatAktivitas(nama: String, jenis: String, kode: String, lot: Int, harga: Int) {
        // Selama pengejaran offline catatan ini DILEWATI:
        // merangkai ulang string umpan pada SETIAP
        // transaksi adalah salah satu pekerjaan terberat
        // saat memuat sesudah pergi lama, dan isinya pun
        // sudah basi begitu pengguna kembali — umpan
        // cukup mulai lagi dari perdagangan langsung.
        if (sedangKejar) return
        val jam = SimpleDateFormat("HH:mm:ss", Locale("in", "ID")).format(Date())
        val entri = "$nama|$jenis|$kode|$lot|$harga|$jam"
        if (kode == waranKode && waranKode.isNotEmpty()) {
            // Umpan waran DIPISAH (kapasitas 120): sejak ada
            // bot Maker, umpan bersama berputar sangat cepat
            // oleh arus saham biasa dan catatan waran
            // tenggelam dalam hitungan detik — halaman
            // waran tampak kosong padahal babaknya berjalan.
            val daftarW = if (aktivitasWaran.isEmpty()) mutableListOf()
            else aktivitasWaran.split(";").toMutableList()
            daftarW.add(0, entri)
            while (daftarW.size > 120) daftarW.removeAt(daftarW.lastIndex)
            aktivitasWaran = daftarW.joinToString(";")
            return
        }
        val daftar = if (aktivitasPasar.isEmpty()) mutableListOf()
        else aktivitasPasar.split(";").toMutableList()
        daftar.add(0, entri)
        // Kapasitas 240 (dulu 60, saat umpan masih dipakai
        // bersama waran): halaman saham tidak lagi tampak
        // "belum ada transaksi" padahal pasarnya berjalan.
        while (daftar.size > 240) daftar.removeAt(daftar.lastIndex)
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

    /** Saham milik StockNext sendiri (perintah
     *  pengguna): satu-satunya saham tempat kas
     *  StockNext ikut berdagang — lihat niatStockNext.
     *  Harga awal Rp 2.500, float kolam 100.000 lot. */
    val snxt = SahamState(
        "SNXT", "StockNext Tbk.", 50_000_000_000L,
        2500, 2450, 2450, 2500, 2450, 20_000_000L, 50_000_000_000L
    )

    val semua: List<SahamState> get() = listOf(bbca, bumi, spcx, snxt)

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
    const val GAYA_MAKER = 4

    fun labelGaya(gaya: Int): String = when (gaya) {
        GAYA_MOMENTUM -> "Pemburu momentum"
        GAYA_VALUE -> "Pemburu murah (value)"
        GAYA_KONSERVATIF -> "Konservatif"
        GAYA_MAKER -> "Market maker (penjaga likuiditas)"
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

    /** 10 bot Maker (indeks 100-109): penjaga likuiditas,
     *  "tumbal pasar" atas perintah pengguna. Mereka
     *  berdagang refleks dua arah supaya saham biasa
     *  selalu punya lawan dan riwayat tidak pernah
     *  kosong. Bukan peserta pasar sungguhan: di luar
     *  peringkat, bebas fee & admin, tidak meminjam,
     *  tidak bangkrut, tidak ikut waran. Modalnya
     *  diambil dari kas kolam (lihat reset & migrasi
     *  di muat) dan keuntungan tunainya disapu kembali
     *  ke kas kolam — mereka tidak boleh jadi kaya. */
    private fun rosterMaker(): List<Triple<String, Int, Long>> {
        // Nama manusiawi atas permintaan pengguna — pola
        // "Maker-01" dst terlalu templat; di umpan mereka
        // harus tampak seperti pedagang biasa. Identitas
        // Maker dikenali dari GAYA, bukan dari nama.
        val nama = listOf(
            "Bang Japar", "Mbak Rini", "Om Dedi", "Tante Maya",
            "Kang Asep", "Mas Bimo", "Neng Salsa", "Bu Guru",
            "Bang Ucok", "Pak RT"
        )
        return nama.map { Triple(it, GAYA_MAKER, 200_000_000L) }
    }

    /** 100 bot dagang lanjutan (indeks 110-209), pola
     *  modal dan gaya sama seperti rosterTambahan, kata
     *  belakang baru supaya namanya tidak bertabrakan
     *  dengan 80 nama sebelumnya. Modal mereka diambil
     *  dari kas kolam seperti Maker (lihat reset & muat):
     *  populasi boleh tumbuh, uang gaib tidak. */
    private fun rosterLanjutan(): List<Triple<String, Int, Long>> {
        val depan = listOf(
            "Trader", "Bos", "Om", "Tante", "Bang",
            "Mbak", "Pak", "Bu", "Kakek", "Neng"
        )
        val belakang = listOf(
            "Panen", "Terbang", "Hijau", "Banteng", "Laris",
            "Melesat", "Tenang", "Berani", "Setia", "Emas"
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

    /** Susunan awal 210 bot: 20 inti + 80 tambahan +
     *  10 Maker + 100 lanjutan (200 bot dagang + 10 Maker). */
    private val ROSTER_AWAL: List<Triple<String, Int, Long>> =
        ROSTER_INTI + rosterTambahan() + rosterMaker() +
            rosterLanjutan()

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
        if (tunggakan >= 10) {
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
            // kena biaya admin jual ke akun StockNext.
            hasil += nilaiSahamSita -
                potongAdminJual(nilaiSahamSita, asetPemain())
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
    private const val ISTIRAHAT_BOT = 12

    /** Bot yang mengambil keputusan penuh per langkah
     *  (bergiliran) — lihat langkahBot. */
    private const val AKTIF_PER_LANGKAH = 60
    private const val ISTIRAHAT_JUAL = 15

    /** Batas peminjam bot BERSAMAAN dari kas StockNext:
     *  paling banyak 60 bot boleh berutang pada satu
     *  waktu (perintah awal pengguna 100, lalu diturunkan
     *  ke 60 pada 2026-11-30 bersama paket aturan
     *  bertahan hidup — pengukuran A/B menunjukkan buku
     *  pinjaman yang jenuh di batas 100 adalah populasi
     *  paling rawan mati, jadi populasi berisikonya
     *  diperkecil dari sumbernya). Bot lain yang ingin
     *  meminjam — termasuk bot bangkit — menunggu sampai
     *  ada peminjam yang melunasi (atau terlikuidasi)
     *  sehingga slotnya bebas. Pinjaman pemain dari bank
     *  tidak termasuk batas ini (sumber uangnya beda). */
    private const val BATAS_PEMINJAM = 60

    /** Plafon kas subsidi modal (sistem HIBAH): bot aktif
     *  yang kasnya di bawah ini ditambal berkala dari
     *  penghasilan StockNext — lihat bagikanSubsidi(). */
    private const val PLAFON_SUBSIDI = 15_000_000L

    /** Biaya transaksi bot (broker + pajak): 0,25% per sisi,
     *  seperti pedagang sungguhan. */
    private const val FEE_BOT = 0.0025

    /** Peluang seorang bot bertindak pada satu saham dalam satu
     *  langkah (1,5 detik), menurut gayanya. */
    private fun peluangAksiBot(gaya: Int): Double = when (gaya) {
        GAYA_MOMENTUM -> 0.55
        GAYA_ACAK -> 0.50
        GAYA_VALUE -> 0.45
        else -> 0.38 // konservatif: paling pelan, tetap bergerak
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
     *  harga naik, jualnya ikut menekan (di BBCA tiap 50
     *  lot = 1 fraksi; di saham berfloat besar dampak per
     *  lot mengecil sebanding kedalaman pasarnya).
     *  Dampaknya PECAHAN dan menumpuk di penumpuk
     *  tekanan yang sama dengan arus bot: order kecil di
     *  bawah 50 lot tidak lagi menguap jadi nol — lima kali
     *  beli 10 lot sama kuatnya dengan sekali beli 50 lot.
     *  lotBersih positif = beli, negatif = jual. */
    fun dampakOrderPemain(s: SahamState, lotBersih: Int) {
        if (lotBersih == 0) return
        s.sisaTekanan += lotBersih / (kedalaman(s) / 2.0)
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

    /** Pembukuan kepemilikan sesudah bot membeli `lot` lot:
     *  harga rata-rata tertimbang, lot, dan harga puncak. Uang
     *  diatur terpisah oleh mesin pencocokan. */
    private fun catatBeliBot(b: BotState, idx: Int, s: SahamState, lot: Int) {
        b.sejakBeli = 0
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
        bi: Int, b: BotState, idx: Int, s: SahamState,
        kayaPemimpin: Long
    ): PesananBot? {
        // BERGILIR (penghematan untuk 210 bot): risiko
        // tiap bot hanya diperiksa tiap 4 langkah,
        // distagger menurut nomor bot, supaya biaya
        // pemeriksaan per langkah turun ±4x. Harga yang
        // dibayar: cut loss / take profit / trailing stop
        // bisa terlambat maksimal 4 langkah (±6 detik
        // waktu aplikasi) — tidak terasa oleh pemain.
        if ((hitungLangkah + bi) % 4 != 0) return null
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
        return PesananBot(b, false, minOf(lotJual, dimiliki, batasOrder(s)))
    }

    /** Giliran darurat bot yang tidak aktif langkah ini:
     *  jam istirahatnya tetap berjalan dan manajemen
     *  risikonya tetap diperiksa — hanya keputusan dagang
     *  biasanya yang menunggu giliran. */
    /** Satu niat bot Maker pada satu saham: refleks dua
     *  arah penjaga likuiditas, tanpa skor dan tanpa
     *  istirahat. Beli selama nilai persediaan di bawah
     *  separuh batas, undi di tengah, jual paksa di
     *  batas. Ukuran order dibatasi nilai (modal/12)
     *  dan total persediaan per saham dibatasi 60%
     *  modal — ia tidak boleh menumpuk posisi atau
     *  menggerakkan harga sendirian. */
    private fun niatMaker(
        b: BotState, idx: Int, s: SahamState
    ): PesananBot? {
        val hargaLot = s.harga.toLong() * 100L
        if (hargaLot <= 0) return null
        val nilaiPunya = b.lot[idx] * hargaLot
        val batasNilai = b.saldoAwal * 3 / 5
        val beli = when {
            b.lot[idx] <= 0 -> true
            nilaiPunya >= batasNilai -> false
            nilaiPunya < batasNilai / 2 -> true
            else -> Random.nextBoolean()
        }
        val lotOrder = maxOf(
            1, ((b.saldoAwal / 12) / hargaLot).toInt()
        )
        if (beli) {
            val ruang = ((batasNilai - nilaiPunya) / hargaLot).toInt()
            // Kemampuan tunai WAJIB ikut membatasi: pencocokan
            // antar peserta tidak memeriksa saldo, jadi order
            // yang lebih besar dari kas akan menggeret saldo
            // ke negatif saat terisi penuh.
            val mampu = (b.saldo / hargaLot).toInt()
            val lot = minOf(lotOrder, ruang, mampu)
            if (lot <= 0) return null
            return PesananBot(b, true, lot)
        }
        if (b.lot[idx] <= 0) return null
        return PesananBot(b, false, minOf(lotOrder, b.lot[idx]))
    }

    private fun niatDarurat(
        bi: Int, b: BotState, idx: Int, s: SahamState,
        langkah: Int, kayaPemimpin: Long
    ): PesananBot? {
        if (!aktifBot(b)) return null
        if (b.dingin[idx] > 0) {
            b.dingin[idx] = maxOf(0, b.dingin[idx] - langkah)
        }
        return niatRisiko(bi, b, idx, s, kayaPemimpin)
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
    /** Cadangan utang: bot yang sedang mencicil ke
     *  StockNext menyisihkan DUA kali angsurannya sebagai
     *  kas terkunci yang TIDAK boleh dibelanjakan — saat
     *  tempo tiba uangnya memang ada, bukan sudah habis
     *  dibelikan saham. Belanja berjalan dari sisanya;
     *  inilah yang membuat gagal bayar langka: cicilan
     *  disisihkan lebih dulu, spekulasi belakangan.
     *  (Penjual paksa jualUntukCicilan tetap menjadi
     *  jaring pengaman terakhir bila cadangan pun kurang.) */
    private fun cadanganUtang(b: BotState): Long =
        // Cadangan 1x angsuran (dulu 2x): cadangan ganda
        // mencekik kas belanja hampir semua bot peminjam
        // dan membuat mereka enggan membeli; satu angsuran
        // tetap terdanai di muka, sisanya ditopang jual
        // paksa penutup cicilan (jualUntukCicilan).
        if (b.utang > 0L) b.angsuranBot else 0L

    /** Tunai yang boleh dibelanjakan bot ini: saldonya
     *  dikurangi cadangan utangnya. */
    private fun saldoBelanja(b: BotState): Long =
        maxOf(0L, b.saldo - cadanganUtang(b))

    /** Jumlah bot yang sedang berutang ke StockNext. */
    private fun peminjamAktif(): Int = bots.count { it.utang > 0L }

    private fun niatBot(
        bi: Int, b: BotState, idx: Int, s: SahamState,
        langkah: Int, kayaPemimpin: Long
    ): PesananBot? {
        if (!aktifBot(b)) return null
        val dimiliki = b.lot[idx]
        val hargaLot = s.harga.toLong() * 100L
        if (hargaLot <= 0) return null
        val plPersen = if (dimiliki > 0 && b.hargaRata[idx] > 0)
            (s.harga - b.hargaRata[idx]) * 100.0 / b.hargaRata[idx]
        else 0.0

        // --- Aturan bertahan hidup ---
        // DALAM TENGGANG bangkrut: bot dilarang membeli
        // sama sekali (blok beli di bawah dilewati) —
        // hanya menjual untuk menambal kas. Ia juga
        // dilarang mengambil PINJAMAN BARU (gerbang
        // !dalamTenggang di kait pinjaman di bawah):
        // meminjamkan ke bot yang kekayaannya sudah di
        // bawah ambang bangkrut terbukti (pengukuran
        // A/B 2026-11-30) justru memindahkan kematiannya
        // dari gugur biasa menjadi likuidasi dan
        // menggembungkan buku pinjaman sampai batasnya. MODE
        // BERTAHAN: kekayaan di bawah 2x ambang bangkrut
        // membuat bot defensif — ambang skor beli naik,
        // GELISAH dimatikan, ukuran order menyusut.
        val ambangSaya = maxOf(7_500_000L, b.saldoAwal / 20)
        val dalamTenggang = b.tenggangBangkrut > 0

        // --- Mental mengejar kekayaan ---
        val kayaSaya = kekayaanBot(b)
        val modeBertahan = kayaSaya < ambangSaya * 2
        val rasio = rasioKekayaan(b, kayaPemimpin)
        val faktorBerani = when {
            rasio < 0.5 -> 1.5
            rasio < 0.8 -> 1.2
            else -> 1.0
        }

        // --- 1. Manajemen risiko lebih dulu ---
        niatRisiko(bi, b, idx, s, kayaPemimpin)?.let { return it }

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
        val ambangArus = kedalaman(s) * 1.5
        if (arus >= ambangArus) {
            // Langkah lalu ramai membeli: ikut masuk.
            skorBeli += minOf(arus / (kedalaman(s) * 3.0), 1.5)
        } else if (arus <= -ambangArus) {
            // Langkah lalu ramai menjual: ikut panik.
            skorJual += minOf(-arus / (kedalaman(s) * 3.0), 1.5)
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

        // GELISAH: tekanan yang tumbuh menurut WAKTU, bukan
        // hanya porsi tunai. Tiap ±60 langkah tanpa membeli
        // apa pun menambah +1,0 skor beli (tutup +4,0) —
        // bot yang lama menganggur akhirnya gelisah dan
        // memaksa masuk, sekaya apa pun dia.
        if (b.sejakBeli > 0 && !modeBertahan) {
            skorBeli += minOf(b.sejakBeli / 60.0, 4.0)
        }

        // Minat spontan: sedikit keberuntungan acak pada
        // skor beli semua gaya — pasar sungguhan selalu
        // punya pembeli iseng; tanpa ini keputusan yang
        // skornya pas-pasan di bawah ambang mati serentak
        // dan pasar membeku beramai-ramai.
        skorBeli += Random.nextDouble(0.0, 0.5)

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
            (b.gaya == GAYA_MOMENTUM && s.momentum < -1.0)
        // Gerbang momentum SENGAJA dilonggarkan (dulu
        // momentum < 0,3): momentum meluruh ke ±0 saat
        // harga datar, jadi gerbang lama mengunci gaya
        // PALING AKTIF ini keluar dari pasar yang sepi —
        // persis saat pasar butuh pembeli, mereka dilarang
        // masuk, dan harga membeku selamanya. Sekarang
        // mereka hanya dilarang saat harga benar-benar
        // sedang jatuh (momentum < -1,0).
        if (perubahan >= 990.0) skorBeli -= 3.0
        if (perubahan <= -79.0) skorJual -= 3.0
        // PINJAMAN STOCKNEXT: bot yang sudah yakin membeli
        // tapi tunainya tak cukup untuk jumlah yang berarti
        // (kurang dari ±25 lot) boleh meminjam dulu dari
        // kas StockNext — sesudah cair, blok beli di bawah
        // berjalan dengan saldo barunya. Pemicunya sengaja
        // longgar supaya peminjam tidak langka.
        if (skorBeli > 0.6 && skorBeli >= skorJual &&
            !dilarangBeli && b.utang <= 0L &&
            b.dinginPinjam <= 0 &&
            b.saldo < hargaLot * 25 &&
            !dalamTenggang &&
            peminjamAktif() < BATAS_PEMINJAM
        ) {
            pinjamKeStockNext(b, hargaLot)
        }

        val ambangBeli = if (modeBertahan) 1.2 else 0.45
        if (!dalamTenggang && skorBeli > ambangBeli &&
            skorBeli >= skorJual &&
            saldoBelanja(b) >= hargaLot && !dilarangBeli
        ) {
            val bagian = when (b.gaya) {
                GAYA_MOMENTUM -> 0.45
                GAYA_VALUE -> 0.40
                GAYA_KONSERVATIF -> 0.30
                else -> 0.38
            }
            val faktorBertahan = if (modeBertahan) 0.4 else 1.0
            var lotBeli = (saldoBelanja(b) * bagian * faktorBerani * faktorBertahan / hargaLot).toInt()
            if (langkah > 1) lotBeli *= minOf(langkah, 8)
            lotBeli = minOf(
                lotBeli,
                (saldoBelanja(b) / (hargaLot * (1.0 + FEE_BOT))).toInt()
            )
            lotBeli = minOf(lotBeli, batasOrder(s))
            if (lotBeli <= 0) return null
            return PesananBot(b, true, lotBeli)
        }

        if (skorJual > 0.6 && dimiliki > 0) {
            val bagianJual = when (b.gaya) {
                GAYA_MOMENTUM -> 0.7
                GAYA_VALUE -> 0.6
                GAYA_KONSERVATIF -> 0.5
                else -> 0.65
            }
            var lotJual = (dimiliki * bagianJual).toInt()
            if (lotJual <= 0) lotJual = 1
            lotJual = minOf(lotJual, dimiliki, batasOrder(s))
            return PesananBot(b, false, lotJual)
        }
        return null
    }

    /** Kedalaman pasar: berapa lot arus kolam yang
     *  dibutuhkan untuk menumpuk SATU satuan tekanan harga.
     *  Dulu rata 100 lot untuk semua saham — padahal float
     *  BUMI 40x float BBCA dengan harga 66x lebih murah,
     *  jadi volume lot BUMI raksasa dan order biasa
     *  melempar harganya ribuan poin (pernah 1.600 -> 64
     *  -> terbang lagi). Sekarang kedalaman sebanding
     *  float awal: BBCA 100 (lantai), BUMI 2.400, SPCX 100 (lantai) — pembagi dilonggarkan 150 -> 250 supaya saham biasa lebih hidup.
     *  Saham berfloat besar memang harus lebih berat
     *  digoyang — di pasar sungguhan pun begitu. */
    /** Batas lot SATU order bot pada satu saham dalam
     *  satu langkah: empat kali kedalaman pasarnya
     *  (BBCA/SPCX ±400 lot, BUMI ±9.600 lot). Bot boleh
     *  masuk/keluar sebesar apa pun — tapi BERTAHAP
     *  lintas langkah, bukan sekali tuang: satu order
     *  raksasa dalam satu langkah menumpuk tekanan
     *  harga jauh melewati wajar dan mencetak harga
     *  aneh, walau eksekusi kolamnya sudah dipotong
     *  per 100 lot. Sisa posisinya menyusul di
     *  langkah-langkah berikutnya lewat niat yang sama. */
    private fun batasOrder(s: SahamState): Int =
        (kedalaman(s) * 4).toInt().coerceAtLeast(50)

    private fun kedalaman(s: SahamState): Double =
        maxOf(100.0, poolAwalLot(s) / 250.0)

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
            val feeB = feeUntuk(ordB.bot, nilai)
            val feeJ = feeUntuk(ordJ.bot, nilai)
            ordB.bot.saldo -= nilai + feeB
            val adminJ = adminUntuk(ordJ.bot, nilai)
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
                    (hargaKini * (1.0 +
                        if (ord.bot.gaya == GAYA_MAKER) 0.0
                        else FEE_BOT))).toInt()
                val isi = minOf(ord.sisa, s.poolLot, 100, mampu)
                if (isi <= 0) break
                val nilai = hargaKini * isi
                val fee = feeUntuk(ord.bot, nilai)
                ord.bot.saldo -= nilai + fee
                s.poolUang += nilai + fee
                s.poolLot -= isi
                catatBeliBot(ord.bot, idx, s, isi)
                ord.sisa -= isi; ord.terisi += isi
                netKolam += isi
                s.sisaTekanan += isi / kedalaman(s)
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
                val fee = feeUntuk(ord.bot, nilai)
                val admin = adminUntuk(ord.bot, nilai)
                ord.bot.saldo += nilai - fee - admin
                s.poolUang -= nilai - fee
                s.poolLot += isi
                catatJualBot(ord.bot, idx, s, isi)
                ord.sisa -= isi; ord.terisi += isi
                netKolam -= isi
                s.sisaTekanan -= isi / kedalaman(s)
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
            s.sisaTekanan += laten / kedalaman(s)
            if (terapkanTekanan(s)) bergerak = true
        }
        arusTerakhir[idx] = netKolam
        return bergerak
    }

    /** Menambahkan satu baris kabar pasar (dialog di Aset). */
    private fun tambahKabar(baris: String) {
        kabarBot = if (kabarBot.isEmpty()) baris
        else "$kabarBot\n\n$baris"
        val bagian = kabarBot.split("\n\n")
        if (bagian.size > 6) {
            kabarBot = bagian.takeLast(6).joinToString("\n\n")
        }
    }

    /** Urusan akhir langkah: KEMATIAN. Bot yang kekayaannya
     *  (dinilai dari pokok utangnya, bukan bunga berjalan)
     *  jatuh di bawah batas hidupnya dinyatakan gugur —
     *  sahamnya disita ke float kolam, sisa uangnya melunasi
     *  utang StockNext lebih dulu baru masuk kas kolam,
     *  kegugurannya dicatat di riwayat, dan SLOTNYA
     *  DIKOSONGKAN seterusnya (tidak lagi berdagang, tidak
     *  tampil di peringkat). Tidak ada promosi dan tidak
     *  ada pendatang pengganti lagi: StockNext sekarang
     *  bank peminjam, bukan pencetak bot. */
    /** KEBANGKITAN BOT: StockNext menghidupkan kembali
     *  SATU bot gugur sebagai peminjam baru — modalnya
     *  adalah pinjaman dari kas StockNext sendiri, bukan
     *  uang cetakan (arusnya perpindahan murni). Syaratnya
     *  berlapis supaya pasar tidak dibanjiri pendatang
     *  serentak:
     *  - ada slot kosong dan antrian gugur tidak kosong,
     *  - jeda sejak kebangkitan/kematian terakhir sudah
     *    lewat — satu bot per jeda, tidak sekaligus,
     *  - kas StockNext menanggung pokoknya TANPA terkuras:
     *    pokok maksimal separuh kas saat ini dan minimal
     *    Rp 5jt supaya kebangkitannya berarti.
     *  Pinjaman kebangkitan bersyarat lunak: tenor sangat
     *  panjang (64 / 120 angsuran) dan bunga hanya 1% per
     *  angsuran, jadi bayaran per angsurannya murah — bot
     *  yang bangkit dari nol diberi napas panjang,
     *  sementara StockNext tetap untung dari bunganya.
     *  Bot bangkitan tercatat sebagai peminjam biasa:
     *  gagal bayar 2x tetap berujung likuidasi. */
    private fun prosesBangkit(): Boolean {
        if (dinginBangkit > 0) return false
        // Kebangkitan adalah pinjaman juga: tunduk pada
        // batas peminjam bersamaan. Slot kosong menunggu
        // sampai ada peminjam yang lunas/terlikuidasi.
        if (peminjamAktif() >= BATAS_PEMINJAM) return false
        val antrian = daftarAntrianBangkit()
        if (antrian.isEmpty()) return false
        val slot = bots.firstOrNull { !aktifBot(it) }
            ?: return false
        val calon = antrian.first()
        val pokok = minOf(calon.modalAwal, saldoStockNext / 2)
        if (pokok < 5_000_000L) return false
        val tenor = if (pokok <= 50_000_000L) 64 else 120
        val bunga = 0.01
        val total = pokok + (pokok * bunga * tenor).toLong()
        saldoStockNext -= pokok
        slot.nama = calon.nama
        slot.gaya = calon.gaya
        slot.saldoAwal = pokok
        slot.saldo = pokok
        slot.lot.fill(0)
        slot.hargaRata.fill(0.0)
        slot.hargaPuncak.fill(0.0)
        slot.dingin.fill(0)
        slot.lotWaran = 0
        slot.rataWaran = 0.0
        slot.sejakBeli = 0
        slot.dinginPinjam = 0
        slot.investorKu = -1
        slot.danaInvestor = 0L
        slot.kayaAwalInvestasi = 0L
        slot.tempoSetel = 0
        slot.setelKe = 0
        slot.dinginInvestasi = 0
        slot.tenggangBangkrut = 0
        slot.sudahRestruk = false
        slot.gagalBot = 0
        slot.tempoBot = 0
        slot.utangPokok = pokok
        slot.bungaBot = bunga
        slot.sisaTenorBot = tenor
        slot.utang = total
        slot.angsuranBot = (total + tenor - 1) / tenor
        antrianBangkit = antrian.drop(1).joinToString(";") {
            "${it.nama}|${it.gaya}|${it.modalAwal}"
        }
        dinginBangkit = 250
        totalBangkit++
        catatPinjaman(calon.nama, "BANGKIT", pokok)
        tambahKabar(
            "♻️ StockNext menghidupkan kembali ${calon.nama} " +
                "dengan pinjaman kebangkitan ${rp(pokok)} — " +
                "tenor $tenor angsuran, bunga 1% per angsuran. " +
                "Ia masuk pasar lagi sebagai peminjam; kas " +
                "StockNext sekarang ${rp(saldoStockNext)}."
        )
        return true
    }

    private fun periksaBangkrut(langkah: Int): Boolean {
        var ada = false
        for (b in bots) {
            if (!aktifBot(b)) continue
            // Maker di luar aturan bangkrut: tumbal pasar
            // yang modalnya dirawat dari kas kolam, bukan
            // peserta yang bisa gugur.
            if (b.gaya == GAYA_MAKER) continue
            // Bot yang sedang meminjam TIDAK digugur oleh
            // aturan umum ini selama pinjamannya berjalan:
            // nasibnya diatur aturan pinjamannya sendiri
            // (gagal bayar 10x = likuidasi oleh StockNext).
            // Tanpa ini, peminjam kecil langsung mati di
            // sini begitu bunga flat dibebankan — padahal
            // uangnya baru saja diputar. Sesudah utangnya
            // lunas atau terlikuidasi, aturan umum berlaku
            // lagi seperti biasa.
            if (b.utang > 0L) {
                b.tenggangBangkrut = 0
                continue
            }
            val ambang = maxOf(7_500_000L, b.saldoAwal / 20)
            val kekayaanAkhir = kekayaanBot(b)
            if (kekayaanAkhir >= ambang) {
                // Pulih: penghitung tenggang dibersihkan.
                b.tenggangBangkrut = 0
                continue
            }
            // MASA TENGGANG BANGKRUT (aturan bertahan
            // hidup): menyentuh ambang SEKALI tidak lagi
            // langsung gugur — banyak "kematian" selama
            // ini hanyalah harga yang nyungsep sesaat dan
            // sita paksa menguncinya di harga dasar. Bot
            // harus bertahan di bawah ambang selama 300
            // langkah berturut-turut; selama tenggang ia
            // dilarang membeli (lihat niatBot) dan hanya
            // boleh menjual untuk menambal kasnya. Pulih
            // ke atas ambang sekali saja, tenggang batal.
            b.tenggangBangkrut += langkah
            if (b.tenggangBangkrut < 300) continue
            for ((idx, s) in semua.withIndex()) {
                if (b.lot[idx] > 0) {
                    s.poolLot += b.lot[idx]
                    b.lot[idx] = 0
                }
                b.hargaRata[idx] = 0.0
                b.hargaPuncak[idx] = 0.0
                b.dingin[idx] = 0
            }
            // Waran yang dipegang ikut disita: lotnya
            // kembali ke float waran babak berjalan.
            if (b.lotWaran > 0) {
                waranPoolLot += b.lotWaran
                b.lotWaran = 0
                b.rataWaran = 0.0
            }
            // Sisa uang tunai bot yang bangkrut DISITA:
            // utangnya ke StockNext dilunasi LEBIH DULU dari
            // tunai sitaan, barulah sisanya masuk kas kolam
            // publik. Utang yang tak tertagih dari sitaan
            // dihapusbukukan — tidak ada rupiah yang lenyap
            // atau tercipta dari sistem.
            val sisa = b.saldo
            if (sisa > 0) {
                val bayarUtang = minOf(sisa, b.utang)
                if (bayarUtang > 0) saldoStockNext += bayarUtang
                sebarKeKolam(sisa - bayarUtang)
            }
            b.utang = 0L
            b.utangPokok = 0L
            b.angsuranBot = 0L
            b.sisaTenorBot = 0
            b.gagalBot = 0
            // Hubungan investasi berakhir bersama
            // kegugurannya: dana investor yang mendanai
            // bot ini hangus (risiko investor — klaimnya
            // junior, tidak ikut antrean sita), dan bot
            // yang SEDANG didanai oleh bot ini kehilangan
            // investornya (dananya yang sudah berpindah
            // menjadi milik mereka; klaimnya gugur).
            if (b.danaInvestor > 0L || b.investorKu >= 0) {
                b.investorKu = -1
                b.danaInvestor = 0L
                b.kayaAwalInvestasi = 0L
                b.tempoSetel = 0
                b.setelKe = 0
            }
            val idxMati = bots.indexOf(b)
            for (o in bots) {
                if (o.investorKu == idxMati && o !== b) {
                    o.investorKu = -1
                    o.danaInvestor = 0L
                    o.kayaAwalInvestasi = 0L
                    o.tempoSetel = 0
                    o.setelKe = 0
                }
            }
            // Abadikan kegugurannya di riwayat SEBELUM slotnya
            // dikosongkan.
            catatGugur(b, kekayaanAkhir)
            catatAntrianBangkit(b)
            // Masa berkabung pasar: kebangkitan berikutnya
            // ditunda dulu — bot yang baru saja gugur tidak
            // hidup lagi di langkah yang sama, dan pasar
            // yang sedang berduka tidak dibanjiri pendatang.
            dinginBangkit = maxOf(dinginBangkit, 100)
            val namaLama = b.nama
            b.nama = ""
            b.saldo = 0L
            b.saldoAwal = 0L
            tambahKabar(
                "💥 $namaLama bangkrut dan keluar dari pasar. " +
                    "Asetnya disita ke kolam publik; kegugurannya " +
                    "tercatat di Riwayat Bot Gugur. Slotnya " +
                    "kosong seterusnya — StockNext tidak lagi " +
                    "mendatangkan pengganti; kasnya sekarang " +
                    "dipinjamkan ke bot yang butuh modal beli."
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
    private val arusTerakhir = IntArray(4)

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
    /** Penghitung panggilan langkahBot untuk penggiliran
     *  pemeriksaan risiko; hidup selama sesi saja. */
    private var hitungLangkah = 0

    fun langkahBot(langkah: Int = 1): Boolean {
        hitungLangkah++
        // --- Jam tutup: sesi 12 jam, istirahat 1 jam ---
        if (pasarTutup) {
            sisaTutup -= langkah
            if (sisaTutup > 0) {
                // Seluruh saham beristirahat: tanpa niat,
                // tanpa pencocokan, harga membeku; jam
                // pinjaman & kebangkitan ikut berhenti.
                // Hanya waran yang tetap berjalan.
                return langkahWaran(langkah)
            }
            // Istirahat selesai: buka lagi dengan patokan
            // dihitung ulang dari harga terakhir tiap saham.
            pasarTutup = false
            sisaTutup = 0
            langkahSesi = 0
            for (s in semua) gulungHari(s)
            arusTerakhir.fill(0)
            tambahKabar(
                "🔔 Pasar dibuka kembali sesudah jam tutup — " +
                    "patokan ARA/ARB dihitung ulang dari harga " +
                    "terakhir tiap saham."
            )
        } else {
            langkahSesi += langkah
            if (langkahSesi >= LANGKAH_SESI) {
                pasarTutup = true
                sisaTutup = LANGKAH_TUTUP
                tambahKabar(
                    "🔕 Jam tutup: seluruh saham beristirahat " +
                        "1 jam. Patokan ARA/ARB akan dihitung " +
                        "ulang dari harga terakhir saat pasar " +
                        "dibuka lagi."
                )
                return langkahWaran(langkah)
            }
        }
        // Kekayaan pemimpin pasar saat ini (bisa pengguna sendiri):
        // patokan mental para bot untuk mengejar atau mengamankan.
        var kayaPemimpin = saldo + totalNilaiSaham() - sisaUtang
        for (b in bots) {
            if (b.gaya == GAYA_MAKER) continue
            val k = kekayaanBot(b)
            if (k > kayaPemimpin) kayaPemimpin = k
        }
        // Perawatan Maker: keuntungan tunai di atas modal
        // DISAPU ke kolam-kolam saham (mereka tidak
        // boleh kaya); modal yang terkuras ditambal
        // dari kolam saham yang paling gemuk
        // seperlunya agar kutipan dua arah tidak
        // berhenti. Semuanya perpindahan — total uang
        // tidak berubah.
        for (b in bots) {
            if (b.gaya != GAYA_MAKER) continue
            if (b.saldo > b.saldoAwal) {
                sebarKeKolam(b.saldo - b.saldoAwal)
                b.saldo = b.saldoAwal
            }
            val nilaiSaham = semua.indices.sumOf {
                b.lot[it] * 100L * semua[it].harga
            }
            if (b.saldo + nilaiSaham < b.saldoAwal / 4) {
                val mau = b.saldoAwal / 2 - b.saldo
                if (mau > 0) {
                    val tambal = ambilDariKolam(mau)
                    if (tambal > 0) b.saldo += tambal
                }
            }
        }
        for (b in bots) if (aktifBot(b)) {
            b.sejakBeli += langkah
            if (b.dinginPinjam > 0) {
                b.dinginPinjam = maxOf(0, b.dinginPinjam - langkah)
            }
        }
        if (dinginBangkit > 0) {
            dinginBangkit = maxOf(0, dinginBangkit - langkah)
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
                val niat = if (bots[bi].gaya == GAYA_MAKER) {
                    niatMaker(bots[bi], idx, s)
                } else if (bi in aktif) {
                    niatBot(bi, bots[bi], idx, s, langkah, kayaPemimpin)
                } else {
                    niatDarurat(bi, bots[bi], idx, s, langkah, kayaPemimpin)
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
        if (niatStockNext(langkah)) adaGerakan = true
        if (langkahWaran(langkah)) adaGerakan = true
        prosesCicilanBot(langkah)
        if (periksaBangkrut(langkah)) adaGerakan = true
        if (prosesBangkit()) adaGerakan = true
        // Subsidi modal berkala (tiap 2.400 langkah) dan
        // mesin investasi antar bot (bagi hasil).
        if (hitungLangkah % 2400 == 0) bagikanSubsidi()
        prosesInvestasi(langkah)
        // Simulasi perusahaan ikut berjalan bersama pasar
        // (sistem tertutupnya sendiri — lihat Perusahaan.kt).
        PerusahaanSim.langkah(langkah)
        return adaGerakan
    }

    // ===== Tiga sistem modal baru (perintah pengguna) =====

    /** SUBSIDI MODAL / HIBAH: dipanggil berkala dari
     *  langkahBot. StockNext mengalirkan 10% kasnya
     *  sebagai modal HIBAH — bukan utang, tanpa cicilan —
     *  ke bot aktif yang kasnya di bawah PLAFON_SUBSIDI,
     *  dimulai dari yang paling tipis. Bot yang sedang
     *  berutang atau sedang didanai investor tidak ikut
     *  (sudah punya saluran modal sendiri); Maker juga
     *  tidak (mereka petugas, bukan pedagang). Sumbernya
     *  penghasilan admin StockNext: transfer, bukan uang
     *  baru. Satu putaran dicatat sebagai satu baris
     *  HIBAH di catatan StockNext. */
    private fun bagikanSubsidi() {
        if (saldoStockNext <= 0L) return
        val calon = bots.filter {
            aktifBot(it) && it.gaya != GAYA_MAKER &&
                it.utang <= 0L && it.danaInvestor <= 0L &&
                it.saldo < PLAFON_SUBSIDI
        }.sortedBy { it.saldo }
        if (calon.isEmpty()) return
        var sisa = saldoStockNext / 10
        var total = 0L
        var penerima = 0
        for (b in calon) {
            if (sisa < 1_000_000L) break
            val tambah = minOf(PLAFON_SUBSIDI - b.saldo, sisa)
            if (tambah < 1_000_000L) continue
            b.saldo += tambah
            sisa -= tambah
            total += tambah
            penerima++
        }
        if (total <= 0L) return
        saldoStockNext -= total
        catatPinjaman("StockNext", "HIBAH", total)
        tambahKabar(
            "🎁 StockNext membagikan subsidi modal " +
                "${rp(total)} ke $penerima bot yang kasnya " +
                "tipis — hibah, bukan utang."
        )
    }

    /** Mesin INVESTASI ANTAR BOT: memajukan jeda dan
     *  tempo penetapan semua hubungan investasi, lalu
     *  sesekali (tiap 100 langkah) mencari pasangan baru. */
    private fun prosesInvestasi(langkah: Int) {
        for (b in bots) {
            if (b.dinginInvestasi > 0) {
                b.dinginInvestasi =
                    maxOf(0, b.dinginInvestasi - langkah)
            }
            if (b.danaInvestor > 0L && b.investorKu >= 0) {
                b.tempoSetel -= langkah
                if (b.tempoSetel <= 0) penetapanInvestasi(b)
            }
        }
        if (hitungLangkah % 100 == 0) cariInvestasiBaru()
    }

    /** Penetapan bagi hasil satu hubungan investasi:
     *  laba penerima di atas patokan dibagi 30% untuk
     *  investor (dari tunai penerima; kurang dari itu
     *  dibayar sebisanya dan sisanya dianggap lunas).
     *  Hubungan ditutup sesudah 6x penetapan, atau lebih
     *  cepat bila penerima merugi separuh pokok — saat
     *  ditutup, pokok dikembalikan sebisa penerima dan
     *  investor menyerap kekurangannya. */
    private fun penetapanInvestasi(b: BotState) {
        val inv = bots.getOrNull(b.investorKu)
        if (inv == null || !aktifBot(inv) || inv === b) {
            // Investor hilang/bangkrut: hubungan bubar.
            // Dana yang sudah berpindah menjadi milik
            // penerima; klaimnya gugur (risiko investor).
            b.investorKu = -1
            b.danaInvestor = 0L
            b.kayaAwalInvestasi = 0L
            b.tempoSetel = 0
            b.setelKe = 0
            return
        }
        val patokan = kekayaanBot(b) + b.danaInvestor
        val delta = patokan - b.kayaAwalInvestasi
        b.setelKe++
        var tutup = b.setelKe >= 6
        if (delta > 0L) {
            val bagi = delta * 30 / 100
            val bayar = minOf(bagi, b.saldo)
            if (bayar > 0L) {
                b.saldo -= bayar
                inv.saldo += bayar
            }
            b.kayaAwalInvestasi = patokan
        } else if (delta <= -b.danaInvestor / 2) {
            tutup = true
        }
        if (tutup) {
            val pokok = b.danaInvestor
            val kembali = minOf(pokok, b.saldo)
            if (kembali > 0L) {
                b.saldo -= kembali
                inv.saldo += kembali
            }
            tambahKabar(
                "🤝 Investasi ${inv.nama} ke ${b.nama} " +
                    "ditutup: pokok ${rp(pokok)}, kembali " +
                    "${rp(kembali)}."
            )
            b.investorKu = -1
            b.danaInvestor = 0L
            b.kayaAwalInvestasi = 0L
            b.tempoSetel = 0
            b.setelKe = 0
            b.dinginInvestasi = 300
            inv.dinginInvestasi = 300
        } else {
            b.tempoSetel = 200
        }
    }

    /** Mencari SATU pasangan investasi baru: penerima =
     *  bot aktif miskin tunai (di bawah Rp 10jt) yang
     *  tidak berutang, tidak sedang didanai, dan belum
     *  sekarat (kekayaannya masih di atas 2x ambang
     *  bangkrut); investor = bot aktif berkas tebal
     *  (tunai minimal Rp 50jt dan minimal separuh
     *  kekayaannya) yang belum mendanai siapa pun.
     *  Dana = 20% tunai investor, maksimal Rp 100jt,
     *  minimal Rp 10jt. Maksimal 30 hubungan berjalan. */
    private fun cariInvestasiBaru() {
        if (bots.count { it.danaInvestor > 0L } >= 30) return
        val penerima = bots.withIndex().firstOrNull { (_, b) ->
            aktifBot(b) && b.gaya != GAYA_MAKER &&
                b.utang <= 0L && b.danaInvestor <= 0L &&
                b.investorKu < 0 && b.dinginInvestasi <= 0 &&
                b.saldo < 10_000_000L &&
                kekayaanBot(b) >
                    maxOf(7_500_000L, b.saldoAwal / 20) * 2
        } ?: return
        val investor = bots.withIndex().firstOrNull { (i, b) ->
            i != penerima.index && aktifBot(b) &&
                b.gaya != GAYA_MAKER && b.dinginInvestasi <= 0 &&
                bots.none { it.investorKu == i } &&
                b.saldo >= 50_000_000L &&
                b.saldo >= kekayaanBot(b) / 2
        } ?: return
        val dana = minOf(investor.value.saldo / 5, 100_000_000L)
        if (dana < 10_000_000L) return
        investor.value.saldo -= dana
        penerima.value.saldo += dana
        penerima.value.investorKu = investor.index
        penerima.value.danaInvestor = dana
        penerima.value.kayaAwalInvestasi =
            kekayaanBot(penerima.value) + dana
        penerima.value.tempoSetel = 200
        penerima.value.setelKe = 0
        tambahKabar(
            "🤝 ${investor.value.nama} menanam modal " +
                "${rp(dana)} ke ${penerima.value.nama} — " +
                "bagi hasil 30% dari laba, pokok kembali " +
                "saat hubungan ditutup."
        )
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
        // Kekayaan BERSIH: dikurangi utang StockNext yang
        // masih berjalan DAN pokok dana investor yang
        // masih harus dikembalikan (seperti kekayaan
        // pemain dikurangi utang banknya) — dana investor
        // tidak membuat bot terlihat kaya semu.
        return total - b.utang - b.danaInvestor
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
            // Maker tidak masuk papan peringkat (perintah
            // pengguna): mereka petugas pasar, bukan peserta.
            if (b.gaya == GAYA_MAKER) continue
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
        aktivitasWaran = p.getString("aktivitasWaran", "") ?: ""
        kabarBot = p.getString("kabarBot", "") ?: ""
        riwayatGugur = p.getString("gugur", "") ?: ""
        totalGugur = p.getInt("totalGugur", 0)
        totalRugiGugur = p.getLong("totalRugiGugur", 0L)
        saldoStockNext = p.getLong("saldoStockNext", 0L)
        totalBungaStockNext = p.getLong("totalBungaStockNext", 0L)
        lotStockNext = p.getInt("lotStockNext", 0)
        rataStockNext = p.getFloat("rataStockNext", 0f).toDouble()
        dividenPemain = p.getLong("dividenPemain", 0L)
        catatanPinjaman = p.getString("catatanPinjaman", "") ?: ""
        waranFase = p.getInt("waranFase", FASE_PRAPESAN)
        pasarTutup = p.getBoolean("pasarTutup", false)
        sisaTutup = p.getInt("sisaTutup", 0)
        langkahSesi = p.getInt("langkahSesi", 0)
        waranNama = p.getString("waranNama", "") ?: ""
        waranKode = p.getString("waranKode", "") ?: ""
        waranHarga = p.getInt("waranHarga", 0)
        waranHargaIpo = p.getInt("waranHargaIpo", 0)
        waranPoolLot = p.getInt("waranPoolLot", 0)
        waranPoolUang = p.getLong("waranPoolUang", 0L)
        waranSisaLangkah = p.getInt("waranSisaLangkah", 0)
        waranTekanan = p.getFloat("waranTekanan", 0f).toDouble()
        waranPraLot = p.getInt("waranPraLot", 0)
        waranPraBayar = p.getLong("waranPraBayar", 0L)
        lotWaran = p.getInt("lotWaran", 0)
        rataWaran = p.getFloat("rataWaran", 0f).toDouble()
        waranHasilTerakhir = p.getString("waranHasil", "") ?: ""
        waranHistori.clear()
        val jejakW = p.getString("waranHistori", "") ?: ""
        if (jejakW.isNotEmpty()) {
            jejakW.split(",").mapNotNull { it.toIntOrNull() }
                .forEach { waranHistori.add(it) }
        }
        praPesanBot.clear()
        val praW = p.getString("waranPraBot", "") ?: ""
        if (praW.isNotEmpty()) {
            for (e in praW.split(";")) {
                val k = e.split(":")
                if (k.size == 2) {
                    val idxB = k[0].toIntOrNull()
                    val lotB = k[1].toIntOrNull()
                    if (idxB != null && lotB != null) {
                        praPesanBot[idxB] = lotB
                    }
                }
            }
        }
        // Migrasi era kas bersama (perintah pengguna
        // 2026-11-30: kas kembali per saham dan mulai
        // dari 0 untuk permainan baru): pot bersama
        // simpanan lama DIBAGI RATA ke kolam semua
        // saham, sekali ini saja, supaya tidak ada
        // rupiah pemain yang menguap. Sesudah simpan
        // pertama versi ini, kunci penanda
        // "kasPerSahamV1" mencegah pembagian ulang.
        if (p.contains("kasKolam") &&
            !p.contains("kasPerSahamV1") && semua.isNotEmpty()
        ) {
            val total = p.getLong("kasKolam", 0L)
            val bagi = total / semua.size
            for (s in semua) s.poolUang = bagi
            semua[0].poolUang += total - bagi * semua.size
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
            s.poolUang = p.getLong(k + "poolUang", 0L)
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
            b.utang = p.getLong("bot${i}_utang", 0L)
            b.utangPokok = p.getLong("bot${i}_utangPokok", 0L)
            b.angsuranBot = p.getLong("bot${i}_angsuranBot", 0L)
            b.sisaTenorBot = p.getInt("bot${i}_sisaTenorBot", 0)
            b.tempoBot = p.getInt("bot${i}_tempoBot", 0)
            b.gagalBot = p.getInt("bot${i}_gagalBot", 0)
            b.bungaBot = p.getFloat("bot${i}_bungaBot", 0f).toDouble()
            b.sejakBeli = p.getInt("bot${i}_sejakBeli", 0)
            b.lotWaran = p.getInt("bot${i}_lotWaran", 0)
            b.dinginPinjam = p.getInt("bot${i}_dinginPinjam", 0)
            b.rataWaran = p.getFloat("bot${i}_rataWaran", 0f).toDouble()
            b.investorKu = p.getInt("bot${i}_investorKu", -1)
            b.danaInvestor = p.getLong("bot${i}_danaInvestor", 0L)
            b.kayaAwalInvestasi = p.getLong("bot${i}_kayaAwalInvestasi", 0L)
            b.tempoSetel = p.getInt("bot${i}_tempoSetel", 0)
            b.setelKe = p.getInt("bot${i}_setelKe", 0)
            b.dinginInvestasi = p.getInt("bot${i}_dinginInvestasi", 0)
            b.tenggangBangkrut = p.getInt("bot${i}_tenggangBangkrut", 0)
            b.sudahRestruk = p.getBoolean("bot${i}_sudahRestruk", false)
            for ((idx, s) in semua.withIndex()) {
                b.lot[idx] = p.getInt("bot${i}_${s.kode}_lot", 0)
                b.hargaRata[idx] =
                    p.getFloat("bot${i}_${s.kode}_rata", 0f).toDouble()
                b.dingin[idx] = p.getInt("bot${i}_${s.kode}_dingin", 0)
                b.hargaPuncak[idx] =
                    p.getFloat("bot${i}_${s.kode}_puncak", 0f).toDouble()
            }
        }
        antrianBangkit = p.getString("antrianBangkit", "") ?: ""
        dinginBangkit = p.getInt("dinginBangkit", 0)
        totalBangkit = p.getInt("totalBangkit", 0)
        // Simpanan lama (lahir sebelum fitur bangkit):
        // slot yang sudah kosong diisi antriannya dari
        // riwayat gugur — penunggu terlama (yang paling
        // dulu gugur) berdiri paling depan.
        if (antrianBangkit.isEmpty() && totalBangkit == 0) {
            val kosong = bots.count { !aktifBot(it) }
            if (kosong > 0) {
                val hidup = bots.filter { aktifBot(it) }
                    .map { it.nama }.toSet()
                val benih = daftarGugur()
                    .filter { it.nama !in hidup }
                    .take(kosong)
                    .reversed()
                if (benih.isNotEmpty()) {
                    antrianBangkit = benih.joinToString(";") {
                        "${it.nama}|${it.gaya}|${it.modalAwal}"
                    }
                }
            }
        }
        // Nama Maker selalu mengikuti daftar terbaru:
        // mereka petugas, bukan tokoh — penggantian nama
        // di daftar langsung berlaku di save lama tanpa
        // reset (nama tersimpan mereka ditimpa).
        for ((i, b) in bots.withIndex()) {
            if (b.gaya == GAYA_MAKER) b.nama = ROSTER_AWAL[i].first
        }
        // Migrasi save lama (sebelum ada Maker): kunci
        // bot100_* belum ada, jadi saldo Maker terisi
        // dari bawaan sebesar modalnya. Ambil modal itu
        // dari kas kolam — transfer, bukan uang baru —
        // persis seperti pendanaan di reset().
        if (!p.contains("bot100_saldo")) {
            for (b in bots) {
                if (b.gaya != GAYA_MAKER) continue
                b.saldo = ambilDariKolam(b.saldoAwal)
            }
        }
        // Migrasi save lama (sebelum bot lanjutan): kunci
        // bot110_* belum ada, jadi saldo 100 bot baru
        // terisi dari bawaan sebesar modalnya. Ambil modal
        // itu dari kas kolam — transfer, bukan uang baru —
        // persis seperti pendanaan Maker dan reset().
        if (!p.contains("bot110_saldo")) {
            for ((i, b) in bots.withIndex()) {
                if (i < 110) continue
                b.saldo = ambilDariKolam(b.saldoAwal)
            }
        }
        // Simulasi perusahaan (menu Perusahaan) memuat
        // SEBELUM pengejaran waktu: ia ikut berjalan di
        // dalam langkahBot selama kejarWaktu, jadi
        // keadaannya harus sudah termuat lebih dulu.
        // Sistem tertutup sendiri; tidak menyentuh uang pasar.
        PerusahaanSim.muat(p)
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
        e.putString("aktivitasWaran", aktivitasWaran)
        e.putString("gugur", riwayatGugur)
        e.putString("antrianBangkit", antrianBangkit)
        e.putInt("dinginBangkit", dinginBangkit)
        e.putInt("totalBangkit", totalBangkit)
        e.putInt("totalGugur", totalGugur)
        e.putLong("totalRugiGugur", totalRugiGugur)
        e.putLong("saldoStockNext", saldoStockNext)
        e.putLong("totalBungaStockNext", totalBungaStockNext)
        e.putInt("lotStockNext", lotStockNext)
        e.putFloat("rataStockNext", rataStockNext.toFloat())
        e.putLong("dividenPemain", dividenPemain)
        e.putString("catatanPinjaman", catatanPinjaman)
        e.putInt("waranFase", waranFase)
        e.putBoolean("pasarTutup", pasarTutup)
        e.putInt("sisaTutup", sisaTutup)
        e.putInt("langkahSesi", langkahSesi)
        e.putString("waranNama", waranNama)
        e.putString("waranKode", waranKode)
        e.putInt("waranHarga", waranHarga)
        e.putInt("waranHargaIpo", waranHargaIpo)
        e.putInt("waranPoolLot", waranPoolLot)
        e.putLong("waranPoolUang", waranPoolUang)
        e.putInt("waranSisaLangkah", waranSisaLangkah)
        e.putFloat("waranTekanan", waranTekanan.toFloat())
        e.putInt("waranPraLot", waranPraLot)
        e.putLong("waranPraBayar", waranPraBayar)
        e.putInt("lotWaran", lotWaran)
        e.putFloat("rataWaran", rataWaran.toFloat())
        e.putString("waranHasil", waranHasilTerakhir)
        e.putString("waranHistori", waranHistori.joinToString(","))
        e.putString(
            "waranPraBot",
            praPesanBot.entries.joinToString(";") {
                "${it.key}:${it.value}"
            }
        )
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
            e.putLong(k + "poolUang", s.poolUang)
            e.putString(k + "histori", s.historiHarga.joinToString(","))
            e.putFloat(k + "sisaTekanan", s.sisaTekanan.toFloat())
            e.putInt(k + "sisaBerita", s.sisaBerita)
            e.putInt(k + "sentimenBerita", s.sentimenBerita)
            e.putInt(k + "kuatBerita", s.kuatBerita)
        }
        e.putBoolean("kasPerSahamV1", true)
        e.remove("kasKolam")
        for ((i, b) in bots.withIndex()) {
            e.putString("bot${i}_nama", b.nama)
            e.putInt("bot${i}_gaya", b.gaya)
            e.putLong("bot${i}_awal", b.saldoAwal)
            e.putLong("bot${i}_saldo", b.saldo)
            e.putLong("bot${i}_utang", b.utang)
            e.putLong("bot${i}_utangPokok", b.utangPokok)
            e.putLong("bot${i}_angsuranBot", b.angsuranBot)
            e.putInt("bot${i}_sisaTenorBot", b.sisaTenorBot)
            e.putInt("bot${i}_tempoBot", b.tempoBot)
            e.putInt("bot${i}_gagalBot", b.gagalBot)
            e.putFloat("bot${i}_bungaBot", b.bungaBot.toFloat())
            e.putInt("bot${i}_sejakBeli", b.sejakBeli)
            e.putInt("bot${i}_lotWaran", b.lotWaran)
            e.putInt("bot${i}_dinginPinjam", b.dinginPinjam)
            e.putFloat("bot${i}_rataWaran", b.rataWaran.toFloat())
            e.putInt("bot${i}_investorKu", b.investorKu)
            e.putLong("bot${i}_danaInvestor", b.danaInvestor)
            e.putLong("bot${i}_kayaAwalInvestasi", b.kayaAwalInvestasi)
            e.putInt("bot${i}_tempoSetel", b.tempoSetel)
            e.putInt("bot${i}_setelKe", b.setelKe)
            e.putInt("bot${i}_dinginInvestasi", b.dinginInvestasi)
            e.putInt("bot${i}_tenggangBangkrut", b.tenggangBangkrut)
            e.putBoolean("bot${i}_sudahRestruk", b.sudahRestruk)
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
        PerusahaanSim.simpan(e)
        e.apply()
    }

    // ===== Mekanisme waktu kalender =====
    // Pasar tetap hidup saat aplikasi ditutup, tanpa server dan
    // tanpa internet. Caranya: setiap simpan() mencatat cap waktu.
    // Saat muat() menemukan pengguna sudah pergi cukup lama, masa
    // ketiadaan itu DISIMULASIKAN ULANG memakai mesin pasar yang
    // sama persis seperti saat aplikasi terbuka:
    // - Ketiadaan disimulasikan MAKSIMUM 12 JAM TERAKHIR
    //   (MAKS_KEJAR_DETIK). Pergi lebih lama dari itu, sisanya
    //   dilewati — pasar dianggap tidur — karena ketiadaan 70 jam
    //   membuat aplikasi FC saat memuat (perintah pengguna
    //   2026-12-03). Di dalam jendela itu langkah diperbesar
    //   (langkahOffline) — kebisingan diskala akar langkah
    //   mengikuti sifat jalan acak, peluang fase/berita digabung
    //   per langkah — supaya hasilnya setara tanpa membuat HP
    //   menghitung jutaan langkah.
    // - Setiap pergantian TANGGAL kalender di tengah simulasi,
    //   hari digulung: prevClose jadi harga terakhir hari itu,
    //   jadi batas ARA +999% / ARB -80% berlaku per hari
    //   sungguhan, dan kenaikan/penurunan bisa menumpuk hari ke hari.
    // - Jam HP yang dimundurkan diabaikan (selisih negatif =
    //   tidak ada simulasi).
    // Jam pinjaman bank SENGAJA tidak ikut mekanisme ini: angsuran
    // jatuh tempo tiap 60 detik waktu aplikasi berjalan; kalau ikut
    // waktu kalender, pergi 2 jam berarti 120 angsuran jatuh tempo
    // sekaligus dan penyitaan tidak terhindarkan.

    /** Ambang ketiadaan (detik) sebelum pasar disimulasikan ulang. */
    private const val AMBANG_KEJAR_DETIK = 120L

    /** Batas lama ketiadaan yang disimulasikan: 12 jam
     *  terakhir (perintah pengguna 2026-12-03, sesudah FC
     *  pada ketiadaan >70 jam). Pergi lebih lama dari ini
     *  tidak menambah simulasi sama sekali. */
    private const val MAKS_KEJAR_DETIK = 12L * 3600

    /** Langkah persis maksimum per saham sebelum langkah diperbesar. */
    // Batas putaran simulasi penuh saat mengejar waktu
    // kalender: 300 putaran. Riwayat: 30.000 → 4.000
    // (membuka aplikasi sesudah berjam-jam offline terasa
    // lag berat) → 1.500 (batas 12 jam) → 300 (perintah
    // pengguna 2026-12-03: putaran offline dikurangi
    // berkali-kali lipat, TIDAK seperti online — simulasi
    // offline memang kasar: yang dijaga hanya arah pasar,
    // gulung hari, dan jam-jam mesin, bukan gerak tiap
    // detiknya). Kasus terburuk sekarang 300 putaran pasar
    // penuh untuk jendela 12 jam (langkah dilipat 96×).
    // Pergi singkat tetap dilayani langkah persis
    // (1 langkah = 1,5 detik) sampai batas ini.
    private const val MAKS_LANGKAH_PERSIS = 300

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
        // Hari baru = hari dividen untuk saham ini.
        bayarDividen(s, semua.indexOf(s))
    }

    /** DIVIDEN (sistem modal baru, perintah pengguna):
     *  tiap gulung hari, pemegang saham ini — bot dan
     *  pemain — menerima dividen tunai 0,2% dari nilai
     *  posisi mereka, dibayar dari kas kolam (uang
     *  perusahaan yang dibagikan ke pemegang saham;
     *  transfer, bukan uang baru). Bila kas kolam tidak
     *  cukup untuk tarif penuh, semua menerima tarif
     *  yang sama lebih kecil secara proporsional —
     *  kas kolam tidak pernah dipaksa negatif. */
    private fun bayarDividen(s: SahamState, idx: Int) {
        if (idx < 0 || s.harga <= 0) return
        val nilaiPerLot = s.harga * 100L
        var totalLot = s.lot
        for (b in bots) if (aktifBot(b)) totalLot += b.lot[idx]
        // Rumah StockNext adalah pemegang saham SNXT
        // juga: lotnya ikut dihitung dan dividennya
        // kembali ke kas StockNext.
        if (s.kode == "SNXT") totalLot += lotStockNext
        if (totalLot <= 0) return
        val seharusnya = totalLot * nilaiPerLot * 2 / 1000
        if (seharusnya <= 0L) return
        val perLot = minOf(seharusnya, s.poolUang) / totalLot
        if (perLot <= 0L) return
        var terbayar = 0L
        if (s.lot > 0) {
            val d = perLot * s.lot
            saldo += d
            dividenPemain += d
            terbayar += d
        }
        for (b in bots) {
            if (!aktifBot(b) || b.lot[idx] <= 0) continue
            val d = perLot * b.lot[idx]
            b.saldo += d
            terbayar += d
        }
        if (s.kode == "SNXT" && lotStockNext > 0) {
            val d = perLot * lotStockNext
            saldoStockNext += d
            terbayar += d
        }
        s.poolUang -= terbayar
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
    /** Sedang di dalam pengejaran waktu offline:
     *  pencatatan umpan aktivitas dilewati (lihat
     *  catatAktivitas) supaya memuat sesudah pergi lama
     *  tidak tenggelam dalam pekerjaan merangkai string
     *  untuk ribuan transaksi yang sudah basi. */
    private var sedangKejar = false

    private fun kejarWaktu(c: Context) {
        val sekarang = System.currentTimeMillis()
        var selisihDetik = (sekarang - terakhirAktif) / 1000
        if (selisihDetik < AMBANG_KEJAR_DETIK) return
        // Ketiadaan asli disimpan untuk laporan; yang
        // disimulasikan dibatasi MAKS_KEJAR_DETIK (12 jam).
        val selisihAsli = selisihDetik
        if (selisihDetik > MAKS_KEJAR_DETIK) selisihDetik = MAKS_KEJAR_DETIK

        val hargaAwal = semua.associate { it.kode to it.harga }
        sedangKejar = true

        // Ketiadaan yang terpotong batas 12 jam: rentang yang
        // dilewati bisa mengandung pergantian tanggal yang
        // tidak akan pernah disimulasikan. Gulung hari SATU
        // kali untuk rentang itu — sama seperti pasar yang
        // dibuka lagi sesudah tutup panjang — supaya dividen
        // dan patokan hari tidak hilang diam-diam. (Di dalam
        // jendela simulasi, pergantian tanggal tetap diurus
        // perulangan di bawah.)
        if (selisihAsli > MAKS_KEJAR_DETIK &&
            tengahMalamBerikutnya(terakhirAktif) <=
            sekarang - selisihDetik * 1000
        ) {
            for (s in semua) gulungHari(s)
        }

        // 1 langkah mesin = 1,5 detik waktu aplikasi.
        val totalLangkah = (selisihDetik * 2 / 3).toInt()
        val langkah = maxOf(
            1,
            (totalLangkah + MAKS_LANGKAH_PERSIS - 1) / MAKS_LANGKAH_PERSIS
        )
        val jumlahLangkah = totalLangkah / langkah
        val milisPerLangkah = langkah * 1500L

        // Simulasi memainkan 12 jam TERAKHIR sebelum sekarang
        // (bukan 12 jam pertama sesudah pergi), jadi jam
        // virtual mulai dari sekarang dikurangi jendela itu.
        var jamVirtual = sekarang - selisihDetik * 1000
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
                if (langkah == 1) gerakkanHarga(s) else langkahOffline(s, langkah)
            }
            // Bot ikut bertransaksi selama pengguna pergi.
            langkahBot(langkah)
            i++
        }

        sedangKejar = false

        // Susun laporan "selama kamu pergi" untuk pengguna.
        // SENGAJA RAMPING (perintah pengguna): satu baris
        // ringkas per saham, tanpa baris berita — dialog
        // pulang yang panjang membuat masuk aplikasi terasa
        // berat; rincian berita tetap ada di halaman saham.
        val sb = StringBuilder()
        if (selisihAsli > MAKS_KEJAR_DETIK) {
            sb.append("Kamu pergi ").append(durasiTeks(selisihAsli))
                .append(" — pasar hanya disimulasikan 12 jam ")
                .append("terakhir (batas maksimum):")
        } else {
            sb.append("Pasar tetap berjalan selama kamu pergi (")
                .append(durasiTeks(selisihDetik)).append("):")
        }
        for (s in semua) {
            val awal = hargaAwal[s.kode] ?: s.harga
            val persen = if (awal != 0) (s.harga - awal) * 100.0 / awal else 0.0
            val tanda = if (persen > 0) "+" else ""
            sb.append("\n• ").append(s.kode).append(": ")
                .append(rp(awal.toLong())).append(" → ")
                .append(rp(s.harga.toLong())).append(" (").append(tanda)
                .append(String.format(Locale("in", "ID"), "%.2f", persen))
                .append("%)")
        }
        if (dividenPemain > 0L) {
            sb.append("\n💰 Dividen saham diterima: ")
                .append(rp(dividenPemain))
            dividenPemain = 0L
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
        PerusahaanSim.reset()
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
            s.poolLot = poolAwalLot(s)
            s.poolUang = 0L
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
            b.utang = 0L
            b.utangPokok = 0L
            b.angsuranBot = 0L
            b.sisaTenorBot = 0
            b.tempoBot = 0
            b.gagalBot = 0
            b.bungaBot = 0.0
            b.sejakBeli = 0
            b.dinginPinjam = 0
            b.lotWaran = 0
            b.rataWaran = 0.0
            b.investorKu = -1
            b.danaInvestor = 0L
            b.kayaAwalInvestasi = 0L
            b.tempoSetel = 0
            b.setelKe = 0
            b.dinginInvestasi = 0
            b.tenggangBangkrut = 0
            b.sudahRestruk = false
        }
        laporanPulang = ""
        aktivitasPasar = ""
        aktivitasWaran = ""
        kabarBot = ""
        riwayatGugur = ""
        totalGugur = 0
        totalRugiGugur = 0L
        antrianBangkit = ""
        dinginBangkit = 0
        pasarTutup = false
        sisaTutup = 0
        langkahSesi = 0
        totalBangkit = 0
        saldoStockNext = 0L
        totalBungaStockNext = 0L
        lotStockNext = 0
        rataStockNext = 0.0
        dividenPemain = 0L
        catatanPinjaman = ""
        lotWaran = 0
        rataWaran = 0.0
        waranHasilTerakhir = ""
        waranNama = ""
        mulaiWaranBaru()
        simpan(c)
    }
}
