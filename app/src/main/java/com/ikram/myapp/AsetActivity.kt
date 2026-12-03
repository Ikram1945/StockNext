package com.ikram.myapp

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * MENU UTAMA (halaman pertama saat aplikasi dibuka): ringkasan
 * aset, daftar saham yang bisa dipilih (BBCA & BUMI), pinjaman
 * bank, peringkat kekayaan, dan reset.
 *
 * Seratus bot ikut bertransaksi di pasar yang sama; arus order
 * mereka ikut menggerakkan harga (DataSaham.langkahBot).
 *
 * Harga kedua saham ikut bergerak di halaman ini juga, supaya
 * menu terasa hidup. Mengetuk baris saham membuka MainActivity
 * untuk saham itu.
 */
class AsetActivity : AppCompatActivity() {

    private lateinit var tvTotalAset: TextView
    private lateinit var tvSaldoAset: TextView
    private lateinit var tvStatusPasar: TextView
    private lateinit var tvNilaiSaham: TextView
    private lateinit var tvPlBerjalan: TextView
    private lateinit var tvPlHidup: TextView
    private lateinit var tvBeritaPasar: TextView
    private lateinit var tvStatusPinjaman: TextView
    private lateinit var btnPinjam: MaterialButton
    private lateinit var btnBayarAngsuran: MaterialButton
    private lateinit var tvHargaBbca: TextView
    private lateinit var tvPerubahanBbca: TextView
    private lateinit var tvPunyaBbca: TextView
    private lateinit var tvHargaBumi: TextView
    private lateinit var tvPerubahanBumi: TextView
    private lateinit var tvPunyaBumi: TextView
    private lateinit var tvKolamBbca: TextView
    private lateinit var tvKolamBumi: TextView
    private lateinit var tvHargaSpcx: TextView
    private lateinit var tvPerubahanSpcx: TextView
    private lateinit var tvPunyaSpcx: TextView
    private lateinit var tvKolamSpcx: TextView
    private lateinit var tvHargaSnxt: TextView
    private lateinit var tvPerubahanSnxt: TextView
    private lateinit var tvPunyaSnxt: TextView
    private lateinit var tvKolamSnxt: TextView
    private lateinit var btnWaran: MaterialButton

    /** Pemuatan awal (termasuk pengejaran waktu offline)
     *  sudah selesai dan tampilan utama sudah terikat.
     *  Selama false, layar memuat yang tampil dan tidak
     *  ada yang boleh menyentuh DataSaham / tampilan. */
    private var sudahMuat = false

    /** Aktivitas sedang tampil di depan (untuk menyalakan
     *  mesin harga hanya pada saat yang benar). */
    private var sedangTampil = false

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")

    /** Harga kedua saham bergerak selama menu utama tampil. */
    private val mesinHarga = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (berubah) {
                DataSaham.simpan(this@AsetActivity)
                tampilkan()
            }
            // Bot bertransaksi; arus order mereka bisa mendorong
            // harga kedua saham.
            if (DataSaham.langkahBot()) {
                DataSaham.simpan(this@AsetActivity)
                tampilkan()
            }
            // Jam pinjaman bank ikut berjalan di menu ini.
            val kejadian = DataSaham.prosesDetik(this@AsetActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(this@AsetActivity, kejadian, Toast.LENGTH_LONG)
                    .show()
                tampilkan()
            } else if (DataSaham.pinjamanAktif) {
                tampilkan() // hitung mundur angsuran tetap segar
            }
            perbaruiBeritaPasar()
            handler.postDelayed(this, 1500)
        }
    }

    /** Jalur berita menu: berita aktif terkuat dari kedua saham. */
    private fun perbaruiBeritaPasar() {
        tvStatusPasar.text = DataSaham.teksStatusPasar()
        tvStatusPasar.setTextColor(
            if (DataSaham.pasarTutup) merah else hijau
        )
        val aktif = DataSaham.semua.firstOrNull {
            it.sisaBerita > 0 && it.berita.isNotEmpty()
        }
        if (aktif != null) {
            tvBeritaPasar.text = "📰 ${aktif.kode}: ${aktif.berita}"
            tvBeritaPasar.setTextColor(
                if (aktif.sentimenBerita > 0) hijau else merah
            )
            return
        }
        val bergerak = DataSaham.semua.firstOrNull {
            it.fase == DataSaham.FASE_PUMP || it.fase == DataSaham.FASE_DUMP
        }
        if (bergerak != null) {
            tvBeritaPasar.text = "${bergerak.kode}: " + DataSaham.teksSituasi(bergerak)
            tvBeritaPasar.setTextColor(
                if (bergerak.fase == DataSaham.FASE_PUMP) hijau else merah
            )
            return
        }
        tvBeritaPasar.text = "Pasar berjalan normal, belum ada katalis."
        tvBeritaPasar.setTextColor(netral)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // LAYAR MEMUAT: muat() — apalagi pengejaran waktu
        // sesudah pergi lama — dulu berjalan di utas utama
        // dan membuat aplikasi tampak membeku/stuck.
        // Sekarang layar ini tampil lebih dulu, pekerjaan
        // beratnya berjalan di utas latar, dan tampilan
        // utama dipasang sesudahnya.
        setContentView(R.layout.activity_memuat)
        val terakhir = getSharedPreferences("saham", MODE_PRIVATE)
            .getLong("terakhirAktif", 0L)
        val pergiMenit = if (terakhir > 0L) {
            (System.currentTimeMillis() - terakhir) / 60_000L
        } else 0L
        findViewById<TextView>(R.id.tvStatusMemuat).text =
            if (pergiMenit >= 120) {
                "Mensimulasikan pasar selama kamu pergi " +
                    "(±${pergiMenit / 60} jam " +
                    "${pergiMenit % 60} menit)…"
            } else if (pergiMenit >= 2) {
                "Mensimulasikan pasar selama kamu pergi " +
                    "(±$pergiMenit menit)…"
            } else {
                "Memuat pasar…"
            }
        Thread {
            DataSaham.muat(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    return@runOnUiThread
                }
                setContentView(R.layout.activity_aset)
                ikatTampilan()
                sudahMuat = true
                tampilkan()
                perbaruiBeritaPasar()
                tampilkanLaporanPulang()
                if (sedangTampil) {
                    handler.removeCallbacks(mesinHarga)
                    handler.post(mesinHarga)
                }
            }
        }.start()
    }

    /** Mengikat semua elemen tampilan utama dan pendengar
     *  ketuknya — dulu langsung di onCreate, sekarang
     *  dipanggil sesudah pemuatan latar selesai. */
    private fun ikatTampilan() {
        tvTotalAset = findViewById(R.id.tvTotalAset)
        tvSaldoAset = findViewById(R.id.tvSaldoAset)
        tvNilaiSaham = findViewById(R.id.tvNilaiSaham)
        tvPlBerjalan = findViewById(R.id.tvPlBerjalan)
        tvPlHidup = findViewById(R.id.tvPlHidup)
        tvBeritaPasar = findViewById(R.id.tvBeritaPasar)
        tvStatusPasar = findViewById(R.id.tvStatusPasar)
        tvStatusPinjaman = findViewById(R.id.tvStatusPinjaman)
        btnPinjam = findViewById(R.id.btnPinjam)
        btnBayarAngsuran = findViewById(R.id.btnBayarAngsuran)
        tvHargaBbca = findViewById(R.id.tvHargaBbca)
        tvPerubahanBbca = findViewById(R.id.tvPerubahanBbca)
        tvPunyaBbca = findViewById(R.id.tvPunyaBbca)
        tvKolamBbca = findViewById(R.id.tvKolamBbca)
        tvKolamBumi = findViewById(R.id.tvKolamBumi)
        tvHargaSpcx = findViewById(R.id.tvHargaSpcx)
        tvPerubahanSpcx = findViewById(R.id.tvPerubahanSpcx)
        tvPunyaSpcx = findViewById(R.id.tvPunyaSpcx)
        tvKolamSpcx = findViewById(R.id.tvKolamSpcx)
        tvHargaSnxt = findViewById(R.id.tvHargaSnxt)
        tvPerubahanSnxt = findViewById(R.id.tvPerubahanSnxt)
        tvPunyaSnxt = findViewById(R.id.tvPunyaSnxt)
        tvKolamSnxt = findViewById(R.id.tvKolamSnxt)
        tvHargaBumi = findViewById(R.id.tvHargaBumi)
        tvPerubahanBumi = findViewById(R.id.tvPerubahanBumi)
        tvPunyaBumi = findViewById(R.id.tvPunyaBumi)

        findViewById<View>(R.id.barisBbca).setOnClickListener { bukaSaham("BBCA") }
        findViewById<View>(R.id.barisBumi).setOnClickListener { bukaSaham("BUMI") }
        findViewById<View>(R.id.barisSpcx).setOnClickListener { bukaSaham("SPCX") }
        findViewById<View>(R.id.barisSnxt).setOnClickListener { bukaSaham("SNXT") }
        btnPinjam.setOnClickListener {
            startActivity(Intent(this, PinjamanActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnPeringkat).setOnClickListener {
            startActivity(Intent(this, PeringkatActivity::class.java))
        }
        btnWaran = findViewById(R.id.btnWaran)
        btnWaran.setOnClickListener {
            startActivity(
                Intent(this, WaranActivity::class.java)
            )
        }
        findViewById<MaterialButton>(R.id.btnGugur).setOnClickListener {
            startActivity(Intent(this, GugurActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnStockNext).setOnClickListener {
            startActivity(Intent(this, StockNextActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnPerusahaan).setOnClickListener {
            startActivity(Intent(this, PerusahaanActivity::class.java))
        }
        btnBayarAngsuran.setOnClickListener {
            val hasil = DataSaham.bayarAngsuranManual(this)
            Toast.makeText(this, hasil, Toast.LENGTH_LONG).show()
            tampilkan()
        }
        findViewById<MaterialButton>(R.id.btnResetAset).setOnClickListener {
            resetAset()
        }
    }

    override fun onResume() {
        super.onResume()
        sedangTampil = true
        // Layar memuat masih bekerja: jangan sentuh apa
        // pun — penyelesaian utas latar yang akan
        // memasang tampilan dan menyalakan mesin harga.
        if (!sudahMuat) return
        DataSaham.muat(this)
        tampilkan()
        perbaruiBeritaPasar()
        handler.removeCallbacks(mesinHarga)
        handler.post(mesinHarga)
    }

    override fun onPause() {
        sedangTampil = false
        handler.removeCallbacks(mesinHarga)
        // Selama pemuatan belum selesai JANGAN menyimpan:
        // keadaan di memori masih kosong/bawaan dan akan
        // menimpa simpanan asli pengguna.
        if (sudahMuat) DataSaham.simpan(this)
        super.onPause()
    }

    private fun bukaSaham(kode: String) {
        val niat = Intent(this, MainActivity::class.java)
        niat.putExtra("kode", kode)
        startActivity(niat)
    }

    private fun tampilkan() {
        // Kartu waran: nama babak berjalan + fase + sisa
        // waktunya, menyegar bersama tampilan menu.
        val sisaDtk = (DataSaham.waranSisaLangkah * 1.5).toInt()
        val mmss = "%d:%02d".format(sisaDtk / 60, sisaDtk % 60)
        btnWaran.text =
            if (DataSaham.waranFase == DataSaham.FASE_PRAPESAN) {
                "⚡ Waran ${DataSaham.waranKode} — pra-pesan " +
                    "IPO dibuka! ($mmss)"
            } else {
                "⚡ Waran ${DataSaham.waranKode} — sedang " +
                    "dagang, berakhir $mmss lagi"
            }
        tvTotalAset.text = teksRp(DataSaham.saldo + DataSaham.totalNilaiSaham())
        tvSaldoAset.text = teksRp(DataSaham.saldo)
        tvNilaiSaham.text = teksRp(DataSaham.totalNilaiSaham())

        val berjalan = DataSaham.plBerjalan()
        tvPlBerjalan.text = teksPl(berjalan)
        tvPlBerjalan.setTextColor(warnaPl(berjalan))

        val hidup = DataSaham.keuntunganSeumurHidup()
        val persenHidup = hidup * 100.0 / DataSaham.totalModal()
        val tandaHidup = if (hidup > 0) "+" else ""
        tvPlHidup.text = teksPl(hidup) +
            " ($tandaHidup${String.format(lokal, "%.2f", persenHidup)}%)"
        tvPlHidup.setTextColor(warnaPl(hidup))

        // Status pinjaman bank
        if (DataSaham.pinjamanAktif) {
            val tempo = maxOf(0, 60 - DataSaham.detikKeAngsuran.toInt())
            tvStatusPinjaman.text =
                "🏦 Utang bank: sisa ${teksRp(DataSaham.sisaUtang)} • " +
                    "angsuran ${teksRp(DataSaham.angsuranPerPeriode)} " +
                    "(${DataSaham.sisaTenor}x lagi, tempo ${tempo} dtk) • " +
                    "tunggakan ${DataSaham.tunggakan}/2"
            tvStatusPinjaman.setTextColor(
                if (DataSaham.tunggakan > 0) merah else netral
            )
        } else {
            tvStatusPinjaman.text =
                "Tidak ada pinjaman aktif. Rekam kredit bersih."
            tvStatusPinjaman.setTextColor(abu)
        }
        btnBayarAngsuran.isEnabled = DataSaham.pinjamanAktif

        tampilkanSaham(DataSaham.bbca, tvHargaBbca, tvPerubahanBbca, tvPunyaBbca, tvKolamBbca)
        tampilkanSaham(DataSaham.bumi, tvHargaBumi, tvPerubahanBumi, tvPunyaBumi, tvKolamBumi)
        tampilkanSaham(DataSaham.spcx, tvHargaSpcx, tvPerubahanSpcx, tvPunyaSpcx, tvKolamSpcx)
        tampilkanSaham(DataSaham.snxt, tvHargaSnxt, tvPerubahanSnxt, tvPunyaSnxt, tvKolamSnxt)
    }

    private fun tampilkanSaham(
        s: SahamState,
        tvHarga: TextView,
        tvPerubahan: TextView,
        tvPunya: TextView,
        tvKolam: TextView
    ) {
        tvHarga.text = formatAngka.format(s.harga)
        val selisih = s.harga - s.prevClose
        val persen = selisih * 100.0 / s.prevClose
        val panah = when {
            selisih > 0 -> "▲"
            selisih < 0 -> "▼"
            else -> "•"
        }
        val tanda = if (selisih > 0) "+" else ""
        tvPerubahan.text = "$panah ${formatAngka.format(abs(selisih))} " +
            "($tanda${String.format(lokal, "%.2f", persen)}%)"
        tvPerubahan.setTextColor(
            when {
                selisih > 0 -> hijau
                selisih < 0 -> merah
                else -> abu
            }
        )
        tvPunya.text = if (s.lot > 0) {
            val pl = ((s.harga - s.hargaRata) * s.lot * 100).toLong()
            val plTeks = when {
                pl > 0 -> "+ " + teksRp(pl)
                pl < 0 -> "- " + teksRp(abs(pl))
                else -> "Rp 0"
            }
            "Dimiliki: ${s.lot} lot • $plTeks"
        } else {
            "Dimiliki: 0 lot"
        }
        // Sisa stok + kas kolam saham ini sendiri:
        // pengguna bisa melihat kolam kosong atau
        // penuh tanpa menebak.
        tvKolam.text = "Sisa stok kolam: ${formatAngka.format(s.poolLot)} lot • " +
            "Kas kolam: ${teksRp(s.poolUang)}" +
            when {
                s.poolLot <= 0 -> " • STOK HABIS"
                s.poolUang <= 0L -> " • KAS HABIS"
                else -> ""
            }
        tvKolam.setTextColor(
            if (s.poolLot <= 0 || s.poolUang <= 0L) merah else abu
        )
    }

    /** Laporan pasar selama pengguna pergi (mekanisme waktu
     *  kalender di DataSaham.kejarWaktu) + kabar bot bangkrut /
     *  pendatang baru, ditampilkan sekali sebagai dialog saat
     *  menu aset dibuka. */
    private fun tampilkanLaporanPulang() {
        val isi = DataSaham.ambilLaporanPulang(this)
        val kabar = DataSaham.ambilKabarBot(this)
        if (isi.isEmpty() && kabar.isEmpty()) return
        val pesan = listOf(isi, kabar)
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
        AlertDialog.Builder(this)
            .setTitle(
                if (isi.isNotEmpty()) "🕒 Selama Kamu Pergi"
                else "🏦 Kabar Pasar"
            )
            .setMessage(pesan)
            .setPositiveButton("Siap", null)
            .show()
    }

    private fun resetAset() {
        AlertDialog.Builder(this)
            .setTitle("Reset Portofolio?")
            .setMessage(
                "Saldo kembali ke Rp 100.000.000, kepemilikan semua " +
                    "saham dikosongkan, dan semua bot kembali ke modal " +
                    "awalnya. Keadaan pasar tidak berubah."
            )
            .setNegativeButton("Batal", null)
            .setPositiveButton("Reset") { _, _ ->
                DataSaham.reset(this)
                tampilkan()
                Toast.makeText(this, "Portofolio direset", Toast.LENGTH_SHORT)
                    .show()
            }
            .show()
    }

    private fun teksRp(v: Long): String = "Rp " + formatAngka.format(v)

    /** "+ Rp 12.500" / "- Rp 3.000" / "Rp 0" */
    private fun teksPl(v: Long): String = when {
        v > 0 -> "+ " + teksRp(v)
        v < 0 -> "- " + teksRp(abs(v))
        else -> "Rp 0"
    }

    private fun warnaPl(v: Long): Int = when {
        v > 0 -> hijau
        v < 0 -> merah
        else -> abu
    }
}
