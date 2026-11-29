package com.ikram.myapp

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.text.NumberFormat
import java.util.Locale

/**
 * Halaman WARAN: saham kejutan berumur pendek. Panel
 * ordernya ditiru dari halaman saham (tab BELI/JUAL,
 * tab Lot/Uang, stepper + geseran, estimasi, tombol
 * Jual/Beli) supaya cara pakainya sama persis; selama
 * fase pra-pesan tombol Beli menjadi Pra-Pesan dan
 * tombol Jual menjadi Batalkan Pra-Pesan. Ada pula
 * umpan aktivitas khusus waran berjalan, grafik, dan
 * hitung mundur fasenya. Mesin pasar tetap berjalan
 * selama halaman ini tampil.
 */
class WaranActivity : AppCompatActivity() {

    private lateinit var tvNama: TextView
    private lateinit var tvFase: TextView
    private lateinit var tvHarga: TextView
    private lateinit var tvUbah: TextView
    private lateinit var grafik: GrafikHargaView
    private lateinit var tvKolam: TextView
    private lateinit var tvPunya: TextView
    private lateinit var tvModeBeli: TextView
    private lateinit var tvModeJual: TextView
    private lateinit var tvModeLot: TextView
    private lateinit var tvModeUang: TextView
    private lateinit var tvJumlah: TextView
    private lateinit var seek: SeekBar
    private lateinit var tvEstimasi: TextView
    private lateinit var btnBeli: MaterialButton
    private lateinit var btnJual: MaterialButton
    private lateinit var tvAktivitas: TextView
    private lateinit var tvHasil: TextView

    private var jumlahLot = 10
    private var modeSisiBeli = true
    private var modeUang = false
    private var sedangGeser = false

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")

    private val mesin = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            val kejadian = DataSaham.prosesDetik(this@WaranActivity, 1.5)
            if (berubah || kejadian != null) {
                DataSaham.simpan(this@WaranActivity)
            }
            if (kejadian != null) {
                Toast.makeText(
                    this@WaranActivity, kejadian, Toast.LENGTH_LONG
                ).show()
            }
            // Render tiap detak: hitung mundur waran harus
            // selalu segar walau tak ada transaksi.
            tampilkan()
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DataSaham.muat(this)
        setContentView(R.layout.activity_waran)

        tvNama = findViewById(R.id.tvWaranNama)
        tvFase = findViewById(R.id.tvWaranFase)
        tvHarga = findViewById(R.id.tvWaranHarga)
        tvUbah = findViewById(R.id.tvWaranUbah)
        grafik = findViewById(R.id.grafikWaran)
        tvKolam = findViewById(R.id.tvWaranKolam)
        tvPunya = findViewById(R.id.tvWaranPunya)
        tvModeBeli = findViewById(R.id.tvWaranModeBeli)
        tvModeJual = findViewById(R.id.tvWaranModeJual)
        tvModeLot = findViewById(R.id.tvWaranModeLot)
        tvModeUang = findViewById(R.id.tvWaranModeUang)
        tvJumlah = findViewById(R.id.tvWaranJumlah)
        seek = findViewById(R.id.seekWaran)
        tvEstimasi = findViewById(R.id.tvWaranEstimasi)
        btnBeli = findViewById(R.id.btnWaranBeli)
        btnJual = findViewById(R.id.btnWaranJual)
        tvAktivitas = findViewById(R.id.tvAktivitasWaran)
        tvHasil = findViewById(R.id.tvWaranHasil)

        findViewById<TextView>(R.id.btnKembaliWaran)
            .setOnClickListener { finish() }
        tvModeBeli.setOnClickListener {
            modeSisiBeli = true
            aturMode()
            perbaruiJumlah()
        }
        tvModeJual.setOnClickListener {
            modeSisiBeli = false
            aturMode()
            perbaruiJumlah()
        }
        tvModeLot.setOnClickListener {
            modeUang = false
            aturMode()
            perbaruiJumlah()
        }
        tvModeUang.setOnClickListener {
            modeUang = true
            aturMode()
            perbaruiJumlah()
        }
        findViewById<MaterialButton>(R.id.btnWaranKurang)
            .setOnClickListener {
                if (jumlahLot > 0) {
                    jumlahLot--
                    perbaruiJumlah()
                }
            }
        findViewById<MaterialButton>(R.id.btnWaranTambah)
            .setOnClickListener {
                if (jumlahLot < kapasitasLot()) {
                    jumlahLot++
                    perbaruiJumlah()
                }
            }
        seek.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    sb: SeekBar?, progress: Int, fromUser: Boolean
                ) {
                    if (!fromUser) return
                    if (modeUang) {
                        val kapUang = kapasitasUang()
                        val hargaLot = hargaAcuan().toLong() * 100L
                        val uang = kapUang * progress / 1000L
                        jumlahLot = if (hargaLot > 0)
                            (uang / hargaLot).toInt() else 0
                    } else {
                        jumlahLot = progress
                    }
                    perbaruiJumlah()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {
                    sedangGeser = true
                }

                override fun onStopTrackingTouch(sb: SeekBar?) {
                    sedangGeser = false
                    perbaruiJumlah()
                }
            }
        )
        btnBeli.setOnClickListener {
            val pesan = if (DataSaham.waranFase ==
                DataSaham.FASE_PRAPESAN
            ) {
                DataSaham.praPesanWaran(this, jumlahLot)
            } else {
                DataSaham.beliWaranPemain(this, jumlahLot)
            }
            Toast.makeText(this, pesan, Toast.LENGTH_LONG).show()
            tampilkan()
        }
        btnJual.setOnClickListener {
            val pesan = if (DataSaham.waranFase ==
                DataSaham.FASE_PRAPESAN
            ) {
                DataSaham.batalPraPesanWaran(this)
            } else {
                DataSaham.jualWaranPemain(this, jumlahLot)
            }
            Toast.makeText(this, pesan, Toast.LENGTH_LONG).show()
            tampilkan()
        }
        aturMode()
        tampilkan()
    }

    override fun onResume() {
        super.onResume()
        handler.post(mesin)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(mesin)
    }

    private fun teksAngka(nilai: Long): String =
        formatAngka.format(nilai)

    private fun rp(nilai: Long): String =
        "Rp " + formatAngka.format(nilai)

    /** Harga yang dipakai panel: harga IPO selama
     *  pra-pesan, harga pasar selama perdagangan. */
    private fun hargaAcuan(): Int =
        if (DataSaham.waranFase == DataSaham.FASE_PRAPESAN)
            DataSaham.waranHargaIpo
        else DataSaham.waranHarga

    /** Meniru kapasitasLot halaman saham: sisi beli
     *  dibatasi saldo, sisi jual dibatasi kepemilikan
     *  (selama pra-pesan: jumlah pra-pesan tercatat). */
    private fun kapasitasLot(): Int {
        val hargaLot = hargaAcuan().toLong() * 100L
        if (hargaLot <= 0) return 0
        val kap = if (modeSisiBeli) {
            DataSaham.saldo / hargaLot
        } else if (DataSaham.waranFase == DataSaham.FASE_PRAPESAN) {
            DataSaham.waranPraLot.toLong()
        } else {
            DataSaham.lotWaran.toLong()
        }
        return kap.toInt().coerceIn(0, 100_000)
    }

    private fun kapasitasUang(): Long {
        val hargaLot = hargaAcuan().toLong() * 100L
        return if (modeSisiBeli) {
            DataSaham.saldo
        } else if (DataSaham.waranFase == DataSaham.FASE_PRAPESAN) {
            DataSaham.waranPraBayar
        } else {
            DataSaham.lotWaran * hargaLot
        }
    }

    /** Warna tab mode, sama seperti halaman saham. */
    private fun aturMode() {
        tvModeBeli.setBackgroundColor(
            Color.parseColor(if (modeSisiBeli) "#16C784" else "#12234A")
        )
        tvModeBeli.setTextColor(
            Color.parseColor(if (modeSisiBeli) "#06281B" else "#8A94A6")
        )
        tvModeJual.setBackgroundColor(
            Color.parseColor(if (!modeSisiBeli) "#EA3943" else "#12234A")
        )
        tvModeJual.setTextColor(
            Color.parseColor(if (!modeSisiBeli) "#FFFFFF" else "#8A94A6")
        )
        tvModeLot.setBackgroundColor(
            Color.parseColor(if (!modeUang) "#2E4A7A" else "#12234A")
        )
        tvModeLot.setTextColor(
            Color.parseColor(if (!modeUang) "#FFFFFF" else "#8A94A6")
        )
        tvModeUang.setBackgroundColor(
            Color.parseColor(if (modeUang) "#2E4A7A" else "#12234A")
        )
        tvModeUang.setTextColor(
            Color.parseColor(if (modeUang) "#FFFFFF" else "#8A94A6")
        )
    }

    /** Sinkron jumlah, geseran & estimasi — meniru
     *  perbaruiJumlahLot halaman saham. */
    private fun perbaruiJumlah() {
        val kapLot = kapasitasLot()
        if (kapLot <= 0) jumlahLot = 0
        else if (jumlahLot > kapLot) jumlahLot = kapLot
        if (jumlahLot < 0) jumlahLot = 0

        if (!sedangGeser) {
            if (modeUang) {
                seek.max = 1000
                val kapUang = kapasitasUang()
                val uang = jumlahLot * hargaAcuan().toLong() * 100L
                seek.progress =
                    if (kapUang > 0) (uang * 1000L / kapUang).toInt()
                    else 0
            } else {
                seek.max = maxOf(1, kapLot)
                seek.progress = jumlahLot
            }
        }

        val nilai = jumlahLot * hargaAcuan().toLong() * 100L
        if (modeUang) {
            tvJumlah.text = rp(nilai)
            tvEstimasi.text = "≈ $jumlahLot lot"
        } else {
            tvJumlah.text = "$jumlahLot lot"
            tvEstimasi.text = "≈ " + rp(nilai)
        }
    }

    /** Sisa waktu fase berjalan sebagai m:ss (1 langkah
     *  pasar = 1,5 detik). */
    private fun sisaWaktu(): String {
        val dtk = (DataSaham.waranSisaLangkah * 1.5).toInt()
        return "%d:%02d".format(dtk / 60, dtk % 60)
    }

    private fun tampilkan() {
        val d = DataSaham
        tvNama.text = "⚡ ${d.waranNama} (${d.waranKode})"
        tvFase.text = if (d.waranFase == DataSaham.FASE_PRAPESAN) {
            "📝 PRA-PESAN IPO — perdagangan dibuka dalam " +
                sisaWaktu() + " • harga IPO " +
                rp(d.waranHargaIpo.toLong())
        } else {
            "⚡ PERDAGANGAN — berakhir dalam " + sisaWaktu() +
                " • IPO " + rp(d.waranHargaIpo.toLong())
        }
        tvHarga.text = rp(d.waranHarga.toLong())
        val ubah = if (d.waranHargaIpo > 0)
            (d.waranHarga - d.waranHargaIpo) * 100.0 /
                d.waranHargaIpo
        else 0.0
        tvUbah.text = (if (ubah >= 0) "▲ +" else "▼ ") +
            "%.2f".format(lokal, ubah) + "% dari harga IPO"
        tvUbah.setTextColor(if (ubah >= 0) hijau else merah)
        grafik.data = d.waranHistori.toList()
        grafik.naik = d.waranHarga >= d.waranHargaIpo
        tvKolam.text = "Float tersisa: " +
            teksAngka(d.waranPoolLot.toLong()) +
            " lot • Kas kolam waran: " + rp(d.waranPoolUang)

        val baris = StringBuilder()
        baris.append("Saldo kamu: ").append(rp(d.saldo))
        if (d.waranPraLot > 0) {
            baris.append("\nPra-pesan: ")
                .append(teksAngka(d.waranPraLot.toLong()))
                .append(" lot (")
                .append(rp(d.waranPraBayar))
                .append(" sudah dibayar) — diisi saat dagang dibuka.")
        }
        if (d.lotWaran > 0) {
            val nilai = d.lotWaran * 100L * d.waranHarga
            val pl = if (d.rataWaran > 0)
                (d.waranHarga - d.rataWaran) * 100.0 / d.rataWaran
            else 0.0
            baris.append("\nKamu memegang: ")
                .append(teksAngka(d.lotWaran.toLong()))
                .append(" lot • rata-rata ")
                .append(rp(d.rataWaran.toLong()))
                .append(" • nilai kini ").append(rp(nilai))
                .append(" (")
                .append(if (pl >= 0) "+" else "")
                .append("%.2f".format(lokal, pl)).append("%)")
        }
        tvPunya.text = baris.toString()

        // Tombol mengikuti fase, seperti fungsi panel saham.
        if (d.waranFase == DataSaham.FASE_PRAPESAN) {
            btnBeli.text = "Pra-Pesan"
            btnJual.text = "Batalkan Pra-Pesan"
            btnJual.isEnabled = d.waranPraLot > 0
        } else {
            btnBeli.text = "Beli"
            btnJual.text = "Jual"
            btnJual.isEnabled = d.lotWaran > 0
        }
        perbaruiJumlah()

        // Umpan aktivitas khusus waran ini, format sama
        // seperti umpan di halaman saham.
        val barisFeed = if (d.aktivitasPasar.isEmpty()) {
            emptyList()
        } else {
            d.aktivitasPasar.split(";").mapNotNull { entri ->
                val b = entri.split("|")
                if (b.size == 6 && b[2] == d.waranKode) {
                    val ikon = if (b[1] == "BELI") "🟢" else "🔴"
                    val harga = b[4].toIntOrNull() ?: 0
                    "$ikon ${b[5]} • ${b[0]} ${b[1]} ${b[3]} lot @ " +
                        teksAngka(harga.toLong())
                } else null
            }
        }
        tvAktivitas.text = if (barisFeed.isEmpty()) {
            "Belum ada transaksi waran ini."
        } else {
            barisFeed.take(30).joinToString("\n")
        }

        tvHasil.text = if (d.waranHasilTerakhir.isEmpty())
            "Belum ada waran yang berakhir."
        else "⌛ Babak lalu: " + d.waranHasilTerakhir
    }
}
