package com.ikram.myapp

import android.content.SharedPreferences
import kotlin.random.Random

/**
 * SIMULASI PERUSAHAAN (menu Perusahaan — fitur baru,
 * perintah pengguna 2026-12-03).
 *
 * Empat perusahaan — satu untuk tiap saham di pasar —
 * menjalankan usaha sungguhan di dalam simulasi: mereka
 * MEMPRODUKSI barang, MENGIMPOR untuk menambal stok,
 * MENJUAL ke pasar domestik, dan MENGEKSPOR ke luar
 * negeri. Setiap siklus bisnis (100 langkah pasar) tiap
 * perusahaan melewati satu putaran penuh:
 * permintaan bergerak → produksi → impor → penjualan
 * domestik → ekspor → biaya operasional → laba/rugi.
 *
 * PENTING: ini SISTEM TERTUTUP SENDIRI. Kas perusahaan
 * bukan uang pasar — tidak diambil dari kolam saham,
 * saldo pemain, atau kas StockNext, dan laba perusahaan
 * tidak mengalir ke mana-mana di pasar. Karena itu audit
 * konservasi uang pasar (yang selalu tepat nol) tidak
 * terganggu sama sekali. Perusahaan berjalan mengikuti
 * langkah pasar (termasuk saat pengejaran waktu offline,
 * dalam langkah besar yang sama), jadi membuka menu ini
 * sesudah pergi lama menampilkan perusahaan yang ikut
 * "hidup" selama itu — dalam resolusi kasar, sama seperti
 * pasarnya.
 */
class PerusahaanState(
    val kodeSaham: String,
    val nama: String,
    val sektor: String,
    val satuan: String,
    val kasAwal: Long,
    val kapasitas: Long,
    val biayaProduksi: Long,
    val hargaImpor: Long,
    val hargaJual: Long,
    val hargaEkspor: Long,
    val biayaOperasional: Long,
    val dasarPermintaanDomestik: Long,
    val dasarPermintaanEkspor: Long
) {
    var kas: Long = kasAwal
    var stok: Long = 0L
    var permintaanDomestik: Long = dasarPermintaanDomestik
    var permintaanEkspor: Long = dasarPermintaanEkspor
    var produksiTerakhir: Long = 0L
    var imporTerakhir: Long = 0L
    var jualTerakhir: Long = 0L
    var eksporTerakhir: Long = 0L
    var labaTerakhir: Long = 0L
    var labaTotal: Long = 0L
    var siklus: Long = 0L
}

object PerusahaanSim {

    /** Satu siklus bisnis perusahaan = 100 langkah pasar. */
    private const val LANGKAH_SIKLUS = 100

    /** Maksimum baris catatan kejadian perusahaan. */
    private const val MAKS_CATATAN = 40

    val daftar: List<PerusahaanState> = listOf(
        PerusahaanState(
            kodeSaham = "BBCA",
            nama = "PT Cakra Niaga Konsumen",
            sektor = "Barang Konsumsi",
            satuan = "karton",
            kasAwal = 60_000_000_000L,
            kapasitas = 105_000L,
            biayaProduksi = 38_000L,
            hargaImpor = 33_000L,
            hargaJual = 55_000L,
            hargaEkspor = 64_000L,
            biayaOperasional = 900_000_000L,
            dasarPermintaanDomestik = 70_000L,
            dasarPermintaanEkspor = 25_000L
        ),
        PerusahaanState(
            kodeSaham = "BUMI",
            nama = "PT Bumi Sumber Energi",
            sektor = "Tambang Batu Bara",
            satuan = "ton",
            kasAwal = 90_000_000_000L,
            kapasitas = 60_000L,
            biayaProduksi = 430_000L,
            hargaImpor = 390_000L,
            hargaJual = 760_000L,
            hargaEkspor = 940_000L,
            biayaOperasional = 4_500_000_000L,
            dasarPermintaanDomestik = 22_000L,
            dasarPermintaanEkspor = 30_000L
        ),
        PerusahaanState(
            kodeSaham = "SPCX",
            nama = "PT Antariksa Teknologi",
            sektor = "Teknologi Antariksa",
            satuan = "modul",
            kasAwal = 400_000_000_000L,
            kapasitas = 600L,
            biayaProduksi = 750_000_000L,
            hargaImpor = 640_000_000L,
            hargaJual = 1_250_000_000L,
            hargaEkspor = 1_600_000_000L,
            biayaOperasional = 45_000_000_000L,
            dasarPermintaanDomestik = 300L,
            dasarPermintaanEkspor = 220L
        ),
        PerusahaanState(
            kodeSaham = "SNXT",
            nama = "PT StockNext Niaga",
            sektor = "Perdagangan Umum",
            satuan = "paket",
            kasAwal = 40_000_000_000L,
            kapasitas = 35_000L,
            biayaProduksi = 118_000L,
            hargaImpor = 102_000L,
            hargaJual = 172_000L,
            hargaEkspor = 198_000L,
            biayaOperasional = 700_000_000L,
            dasarPermintaanDomestik = 20_000L,
            dasarPermintaanEkspor = 9_000L
        )
    )

    /** Sisa langkah menuju siklus bisnis berikutnya. */
    private var sisaLangkah = 0

    /** Catatan kejadian perusahaan, terbaru di depan. */
    private val catatanList = mutableListOf<String>()

    fun catatan(): List<String> = catatanList.toList()

    fun totalKas(): Long = daftar.sumOf { it.kas }

    fun totalLaba(): Long = daftar.sumOf { it.labaTotal }

    /** Ikut berjalan bersama langkah pasar. Langkah besar
     *  (pengejaran offline) menjalankan banyak siklus
     *  sekaligus — murah, hanya aritmetika per perusahaan. */
    fun langkah(langkah: Int) {
        if (langkah <= 0) return
        sisaLangkah += langkah
        while (sisaLangkah >= LANGKAH_SIKLUS) {
            sisaLangkah -= LANGKAH_SIKLUS
            for (p in daftar) jalankanSiklus(p)
        }
    }

    /** Satu putaran usaha satu perusahaan. */
    private fun jalankanSiklus(p: PerusahaanState) {
        // Permintaan pasar bergerak (jalan acak terbatas).
        p.permintaanDomestik = geserPermintaan(
            p.permintaanDomestik, p.dasarPermintaanDomestik
        )
        p.permintaanEkspor = geserPermintaan(
            p.permintaanEkspor, p.dasarPermintaanEkspor
        )
        // Kadang pasar luar negeri melonjak untuk siklus ini.
        var permintaanEkspor = p.permintaanEkspor
        val lonjakan = Random.nextDouble() < 0.03
        if (lonjakan) {
            permintaanEkspor *= 2
            tambahCatatan(
                "🌏 ${p.nama}: lonjakan permintaan ekspor!"
            )
        }

        // 1) PRODUKSI — dibatasi kapasitas dan kas yang ada.
        val targetProduksi =
            (p.kapasitas * (0.75 + Random.nextDouble(0.5))).toLong()
        val mampuProduksi =
            if (p.biayaProduksi > 0) maxOf(0L, p.kas) / p.biayaProduksi
            else targetProduksi
        val produksi = minOf(targetProduksi, mampuProduksi)
        val biayaProduksi = produksi * p.biayaProduksi
        p.kas -= biayaProduksi
        p.stok += produksi
        if (produksi == 0L && targetProduksi > 0L) {
            tambahCatatan(
                "🏭 ${p.nama}: produksi berhenti — kas tidak cukup."
            )
        }

        // 2) IMPOR — menambal separuh kekurangan stok
        //    terhadap permintaan, bila kas mencukupi.
        var impor = 0L
        val kebutuhan = p.permintaanDomestik + permintaanEkspor
        if (p.stok < kebutuhan) {
            val targetImpor = (kebutuhan - p.stok) / 2
            val mampuImpor =
                if (p.hargaImpor > 0) maxOf(0L, p.kas) / p.hargaImpor
                else 0L
            impor = minOf(targetImpor, mampuImpor)
            p.kas -= impor * p.hargaImpor
            p.stok += impor
        }

        // 3) PENJUALAN domestik.
        val jual = minOf(
            p.stok,
            (p.permintaanDomestik * (0.8 + Random.nextDouble(0.4))).toLong()
        )
        p.stok -= jual
        p.kas += jual * p.hargaJual
        if (p.stok == 0L && jual < p.permintaanDomestik) {
            tambahCatatan(
                "📦 ${p.nama}: stok habis, permintaan " +
                    "domestik tidak terpenuhi."
            )
        }

        // 4) EKSPOR dari sisa stok.
        val ekspor = minOf(
            p.stok,
            (permintaanEkspor * (0.8 + Random.nextDouble(0.4))).toLong()
        )
        p.stok -= ekspor
        p.kas += ekspor * p.hargaEkspor
        if (ekspor > 0L && ekspor >= permintaanEkspor * 9 / 10) {
            tambahCatatan(
                "🚢 ${p.nama}: ekspor besar — hampir seluruh " +
                    "permintaan luar negeri terpenuhi."
            )
        }

        // 5) Biaya operasional tetap (gaji, sewa, logistik).
        p.kas -= p.biayaOperasional

        // Laba siklus ini dan kumulatifnya.
        val pendapatan =
            jual * p.hargaJual + ekspor * p.hargaEkspor
        val pengeluaran =
            biayaProduksi + impor * p.hargaImpor + p.biayaOperasional
        p.labaTerakhir = pendapatan - pengeluaran
        p.labaTotal += p.labaTerakhir
        p.produksiTerakhir = produksi
        p.imporTerakhir = impor
        p.jualTerakhir = jual
        p.eksporTerakhir = ekspor
        p.siklus++

        // Kas minus = utang operasional; terlalu dalam →
        // restrukturisasi oleh pemegang saham (dicatat
        // terbuka di catatan, bukan uang gaib diam-diam).
        if (p.kas < 0L) {
            tambahCatatan(
                "⚠️ ${p.nama}: kas minus — menanggung utang " +
                    "operasional."
            )
            if (p.kas < -p.kasAwal / 5) {
                p.kas = p.kasAwal / 4
                tambahCatatan(
                    "🔧 ${p.nama}: restrukturisasi — pemegang " +
                        "saham memulihkan kas perusahaan."
                )
            }
        }
    }

    /** Jalan acak permintaan: ±8% per siklus, terikat
     *  antara 20% dan 250% dari permintaan dasarnya. */
    private fun geserPermintaan(nilai: Long, dasar: Long): Long {
        val faktor = 0.92 + Random.nextDouble(0.16)
        val baru = (nilai * faktor).toLong()
        return baru.coerceIn(
            maxOf(1L, dasar / 5),
            maxOf(2L, dasar * 5 / 2)
        )
    }

    private fun tambahCatatan(teks: String) {
        catatanList.add(0, teks)
        while (catatanList.size > MAKS_CATATAN) {
            catatanList.removeAt(catatanList.size - 1)
        }
    }

    // ===== Penyimpanan (kunci prs* di prefs "saham") =====

    fun muat(p: SharedPreferences) {
        if (!p.contains("prs0_kas")) {
            reset()
            return
        }
        for ((i, s) in daftar.withIndex()) {
            s.kas = p.getLong("prs${i}_kas", s.kasAwal)
            s.stok = p.getLong("prs${i}_stok", 0L)
            s.permintaanDomestik = p.getLong(
                "prs${i}_permDom", s.dasarPermintaanDomestik
            )
            s.permintaanEkspor = p.getLong(
                "prs${i}_permEks", s.dasarPermintaanEkspor
            )
            s.produksiTerakhir = p.getLong("prs${i}_prod", 0L)
            s.imporTerakhir = p.getLong("prs${i}_impor", 0L)
            s.jualTerakhir = p.getLong("prs${i}_jual", 0L)
            s.eksporTerakhir = p.getLong("prs${i}_ekspor", 0L)
            s.labaTerakhir = p.getLong("prs${i}_laba", 0L)
            s.labaTotal = p.getLong("prs${i}_labaTotal", 0L)
            s.siklus = p.getLong("prs${i}_siklus", 0L)
        }
        sisaLangkah = p.getInt("prs_sisaLangkah", 0)
        catatanList.clear()
        val mentah = p.getString("prs_catatan", "") ?: ""
        if (mentah.isNotEmpty()) {
            catatanList.addAll(mentah.split("\n"))
        }
    }

    fun simpan(e: SharedPreferences.Editor) {
        for ((i, s) in daftar.withIndex()) {
            e.putLong("prs${i}_kas", s.kas)
            e.putLong("prs${i}_stok", s.stok)
            e.putLong("prs${i}_permDom", s.permintaanDomestik)
            e.putLong("prs${i}_permEks", s.permintaanEkspor)
            e.putLong("prs${i}_prod", s.produksiTerakhir)
            e.putLong("prs${i}_impor", s.imporTerakhir)
            e.putLong("prs${i}_jual", s.jualTerakhir)
            e.putLong("prs${i}_ekspor", s.eksporTerakhir)
            e.putLong("prs${i}_laba", s.labaTerakhir)
            e.putLong("prs${i}_labaTotal", s.labaTotal)
            e.putLong("prs${i}_siklus", s.siklus)
        }
        e.putInt("prs_sisaLangkah", sisaLangkah)
        e.putString("prs_catatan", catatanList.joinToString("\n"))
    }

    /** Kembali ke keadaan awal (dipanggil dari reset pasar). */
    fun reset() {
        for (s in daftar) {
            s.kas = s.kasAwal
            s.stok = 0L
            s.permintaanDomestik = s.dasarPermintaanDomestik
            s.permintaanEkspor = s.dasarPermintaanEkspor
            s.produksiTerakhir = 0L
            s.imporTerakhir = 0L
            s.jualTerakhir = 0L
            s.eksporTerakhir = 0L
            s.labaTerakhir = 0L
            s.labaTotal = 0L
            s.siklus = 0L
        }
        sisaLangkah = 0
        catatanList.clear()
    }
}
