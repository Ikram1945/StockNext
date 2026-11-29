package com.ikram.myapp

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Halaman detail + jual beli SATU saham (BBCA atau BUMI, dipilih
 * dari menu aset lewat Intent extra "kode"). TANPA grafik, TANPA
 * library tambahan.
 *
 * - Mesin harga berjalan tiap 1,5 detik (DataSaham.gerakkanHarga).
 * - Semua keadaan disimpan lewat DataSaham: keluar dari aplikasi
 *   tidak mengulang apa pun dari awal.
 * - Belum ada data bursa sungguhan: semua angka simulasi lokal.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var s: SahamState
    private var jumlahLot = 1

    // Mode geseran: sisi (beli dibatasi saldo, jual dibatasi
    // kepemilikan) dan satuan (lot atau uang).
    private var modeSisiBeli = true
    private var modeUang = false
    private var sedangGeser = false
    private lateinit var tvModeBeli: TextView
    private lateinit var tvModeJual: TextView
    private lateinit var tvModeLot: TextView
    private lateinit var tvModeUang: TextView

    // ===== Tampilan =====
    private lateinit var tvKodeSaham: TextView
    private lateinit var tvNamaPerusahaan: TextView
    private lateinit var tvBerita: TextView
    private lateinit var tvKolam: TextView
    private lateinit var grafik: GrafikHargaView
    private lateinit var tvHarga: TextView
    private lateinit var tvPerubahan: TextView
    private lateinit var tvWaktuUpdate: TextView
    private lateinit var tvOpen: TextView
    private lateinit var tvHigh: TextView
    private lateinit var tvLow: TextView
    private lateinit var tvPrevClose: TextView
    private lateinit var tvVolume: TextView
    private lateinit var tvValue: TextView
    private lateinit var tvMarketCap: TextView
    private lateinit var tvSaldo: TextView
    private lateinit var tvKepemilikan: TextView
    private lateinit var tvHargaRata: TextView
    private lateinit var tvUntungRugi: TextView
    private lateinit var tvJumlahLot: TextView
    private lateinit var tvEstimasi: TextView
    private lateinit var seekLot: SeekBar
    private lateinit var btnBeli: MaterialButton
    private lateinit var btnJual: MaterialButton
    private lateinit var tvAktivitas: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val formatJam = SimpleDateFormat("HH:mm:ss", lokal)

    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")

    /** Mesin harga: berjalan terus selama halaman dibuka. */
    private val mesinHarga = object : Runnable {
        override fun run() {
            if (DataSaham.gerakkanHarga(s)) {
                DataSaham.simpan(this@MainActivity)
                perbaruiHarga()
                perbaruiPortofolio()
            }
            // Bot ikut bertransaksi di kedua saham; arus order
            // mereka bisa mendorong harga saham yang sedang dibuka.
            if (DataSaham.langkahBot()) {
                DataSaham.simpan(this@MainActivity)
                perbaruiHarga()
                perbaruiPortofolio()
            }
            // Jam pinjaman bank ikut berjalan di halaman ini.
            val kejadian = DataSaham.prosesDetik(this@MainActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(this@MainActivity, kejadian, Toast.LENGTH_LONG)
                    .show()
                perbaruiPortofolio()
                perbaruiJumlahLot()
            }
            perbaruiSituasi()
            perbaruiAktivitas()
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        DataSaham.muat(this)
        s = DataSaham.dari(intent.getStringExtra("kode"))

        tvKodeSaham = findViewById(R.id.tvKodeSaham)
        tvNamaPerusahaan = findViewById(R.id.tvNamaPerusahaan)
        tvBerita = findViewById(R.id.tvBerita)
        tvKolam = findViewById(R.id.tvKolam)
        grafik = findViewById(R.id.grafikHarga)
        tvHarga = findViewById(R.id.tvHarga)
        tvPerubahan = findViewById(R.id.tvPerubahan)
        tvWaktuUpdate = findViewById(R.id.tvWaktuUpdate)
        tvOpen = findViewById(R.id.tvOpen)
        tvHigh = findViewById(R.id.tvHigh)
        tvLow = findViewById(R.id.tvLow)
        tvPrevClose = findViewById(R.id.tvPrevClose)
        tvVolume = findViewById(R.id.tvVolume)
        tvValue = findViewById(R.id.tvValue)
        tvMarketCap = findViewById(R.id.tvMarketCap)
        tvSaldo = findViewById(R.id.tvSaldo)
        tvKepemilikan = findViewById(R.id.tvKepemilikan)
        tvHargaRata = findViewById(R.id.tvHargaRata)
        tvUntungRugi = findViewById(R.id.tvUntungRugi)
        tvJumlahLot = findViewById(R.id.tvJumlahLot)
        tvEstimasi = findViewById(R.id.tvEstimasi)
        seekLot = findViewById(R.id.seekLot)
        btnBeli = findViewById(R.id.btnBeli)
        btnJual = findViewById(R.id.btnJual)
        tvAktivitas = findViewById(R.id.tvAktivitas)

        // Kotak aktivitas digeser sendiri, tidak berebut dengan
        // geseran halaman.
        val svAktivitas = findViewById<ScrollView>(R.id.svAktivitas)
        svAktivitas.setOnTouchListener { v, _ ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            false
        }

        tvModeBeli = findViewById(R.id.tvModeBeli)
        tvModeJual = findViewById(R.id.tvModeJual)
        tvModeLot = findViewById(R.id.tvModeLot)
        tvModeUang = findViewById(R.id.tvModeUang)
        tvModeBeli.setOnClickListener {
            modeSisiBeli = true
            aturTampilanMode()
            perbaruiJumlahLot()
        }
        tvModeJual.setOnClickListener {
            modeSisiBeli = false
            aturTampilanMode()
            perbaruiJumlahLot()
        }
        tvModeLot.setOnClickListener {
            modeUang = false
            aturTampilanMode()
            perbaruiJumlahLot()
        }
        tvModeUang.setOnClickListener {
            modeUang = true
            aturTampilanMode()
            perbaruiJumlahLot()
        }
        aturTampilanMode()

        seekLot.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                sb: SeekBar?, progress: Int, fromUser: Boolean
            ) {
                if (!fromUser) return
                if (modeUang) {
                    // Geseran = persen dari kapasitas uang sisi ini.
                    val kapUang = kapasitasUang()
                    val hargaLot = s.harga.toLong() * 100L
                    val uang = kapUang * progress / 1000L
                    jumlahLot = if (hargaLot > 0)
                        (uang / hargaLot).toInt() else 0
                } else {
                    jumlahLot = progress
                }
                perbaruiJumlahLot()
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                sedangGeser = true
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                sedangGeser = false
                perbaruiJumlahLot()
            }
        })

        tvKodeSaham.text = s.kode
        tvNamaPerusahaan.text = s.nama

        findViewById<TextView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnMenuAset).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnLotKurang).setOnClickListener {
            if (jumlahLot > 0) {
                jumlahLot--
                perbaruiJumlahLot()
            }
        }
        findViewById<TextView>(R.id.btnLotTambah).setOnClickListener {
            if (jumlahLot < kapasitasLot()) {
                jumlahLot++
                perbaruiJumlahLot()
            }
        }
        btnBeli.setOnClickListener { beli() }
        btnJual.setOnClickListener { jual() }

        tvPrevClose.text = teksAngka(s.prevClose)
        perbaruiHarga()
        perbaruiPortofolio()
        perbaruiJumlahLot()
        perbaruiSituasi()
        perbaruiAktivitas()
        handler.post(mesinHarga)
    }

    /** Jalur situasi: berita yang sedang aktif atau gerakan bandar. */
    private fun perbaruiSituasi() {
        tvBerita.text = DataSaham.teksSituasi(s)
        tvBerita.setTextColor(
            when (DataSaham.warnaSituasi(s)) {
                1 -> hijau
                -1 -> merah
                else -> netral
            }
        )
    }

    /** Pita aktivitas pasar saham ini: transaksi terbaru semua
     *  peserta (bot + kamu) khusus saham yang sedang dibuka,
     *  terbaru di atas, ditampilkan di kotak geser tersendiri. */
    private fun perbaruiAktivitas() {
        if (!::tvAktivitas.isInitialized) return
        val baris = if (DataSaham.aktivitasPasar.isEmpty()) {
            emptyList()
        } else {
            DataSaham.aktivitasPasar.split(";").mapNotNull { entri ->
                val b = entri.split("|")
                if (b.size == 6 && b[2] == s.kode) {
                    val ikon = if (b[1] == "BELI") "🟢" else "🔴"
                    val harga = b[4].toIntOrNull() ?: 0
                    "$ikon ${b[5]} • ${b[0]} ${b[1]} ${b[3]} lot @ " +
                        teksAngka(harga)
                } else null
            }
        }
        tvAktivitas.text = if (baris.isEmpty()) {
            "Belum ada transaksi di saham ini."
        } else {
            baris.take(30).joinToString("\n")
        }
    }

    override fun onResume() {
        super.onResume()
        if (::s.isInitialized && ::tvHarga.isInitialized) {
            DataSaham.muat(this)
            tvPrevClose.text = teksAngka(s.prevClose)
            perbaruiHarga()
            perbaruiPortofolio()
            perbaruiSituasi()
            perbaruiAktivitas()
        }
    }

    override fun onPause() {
        if (::s.isInitialized) DataSaham.simpan(this)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ===== Tampilan harga =====

    private fun perbaruiHarga() {
        tvHarga.text = teksAngka(s.harga)
        grafik.data = s.historiHarga.toList()
        grafik.naik = s.harga >= s.prevClose
        tvKolam.text = "Kolam publik: sisa stok " +
            "${teksAngka(s.poolLot)} lot • kas bersama " +
            teksRp(DataSaham.kasKolam) +
            when {
                s.poolLot <= 0 ->
                    " • STOK KOLAM HABIS — beli hanya tercocokkan dari peserta lain"
                DataSaham.kasKolam <= 0L ->
                    " • KAS KOLAM HABIS — jual hanya tercocokkan ke peserta lain"
                else -> ""
            }

        val selisih = s.harga - s.prevClose
        val persen = selisih * 100.0 / s.prevClose
        val panah = when {
            selisih > 0 -> "▲"
            selisih < 0 -> "▼"
            else -> "•"
        }
        val tanda = if (selisih > 0) "+" else ""
        tvPerubahan.text = "$panah ${teksAngka(abs(selisih))} " +
            "($tanda${String.format(lokal, "%.2f", persen)}%)"
        val warna = when {
            selisih > 0 -> hijau
            selisih < 0 -> merah
            else -> abu
        }
        tvPerubahan.setTextColor(warna)
        tvPerubahan.setBackgroundColor(
            Color.parseColor(
                when {
                    selisih > 0 -> "#0E2E22"
                    selisih < 0 -> "#2E0E14"
                    else -> "#12234A"
                }
            )
        )

        tvWaktuUpdate.text = "Hari ini • ${formatJam.format(Date())} WIB"
        tvOpen.text = teksAngka(s.open)
        tvHigh.text = teksAngka(s.high)
        tvLow.text = teksAngka(s.low)
        tvVolume.text = teksVolume(s.volume)
        tvValue.text = "Rp " + teksRingkas(s.value)
        tvMarketCap.text = "Rp " + teksRingkas(s.harga * s.lembarBeredar)
        perbaruiJumlahLot()
    }

    // ===== Jual beli =====

    private fun beli() {
        if (DataSaham.pasarTutup) {
            Toast.makeText(
                this,
                "🔕 Pasar sedang jam tutup — seluruh saham " +
                    "beristirahat. Order bisa dilakukan lagi " +
                    "saat pasar dibuka.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (jumlahLot <= 0) {
            Toast.makeText(
                this,
                "Jumlah masih 0. Geser dulu untuk mengatur jumlah beli.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        // Pemain membeli dari kolam publik (float): bila float
        // tinggal sedikit, order hanya terisi sebagian.
        if (s.poolLot <= 0) {
            Toast.makeText(
                this,
                "Float publik ${s.kode} habis — tidak ada saham " +
                    "yang beredar untuk dibeli saat ini.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val lotIsi = minOf(jumlahLot, s.poolLot)
        if (lotIsi < jumlahLot) {
            Toast.makeText(
                this,
                "Float publik tinggal ${s.poolLot} lot — order " +
                    "hanya terisi $lotIsi lot.",
                Toast.LENGTH_LONG
            ).show()
        }
        val biaya = s.harga.toLong() * lotIsi * 100L
        if (biaya > DataSaham.saldo) {
            Toast.makeText(
                this,
                "Saldo tidak cukup. Butuh ${teksRp(biaya)}, saldo ${teksRp(DataSaham.saldo)}",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val hargaBeli = s.harga
        prosesOrder {
            val lembarLama = s.lot * 100L
            val lembarBaru = lotIsi * 100L
            s.hargaRata = if (s.lot == 0) hargaBeli.toDouble()
            else (s.hargaRata * lembarLama + hargaBeli * lembarBaru) /
                (lembarLama + lembarBaru)
            s.lot += lotIsi
            s.poolLot -= lotIsi
            s.poolUang += biaya
            DataSaham.saldo -= biaya
            DataSaham.catatAktivitas("Kamu", "BELI", s.kode, lotIsi, hargaBeli)
            DataSaham.dampakOrderPemain(s, lotIsi)
            DataSaham.simpan(this)
            perbaruiPortofolio()
            perbaruiAktivitas()
        }
    }

    private fun jual() {
        if (DataSaham.pasarTutup) {
            Toast.makeText(
                this,
                "🔕 Pasar sedang jam tutup — seluruh saham " +
                    "beristirahat. Order bisa dilakukan lagi " +
                    "saat pasar dibuka.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (jumlahLot <= 0) {
            Toast.makeText(
                this,
                "Jumlah masih 0. Geser dulu untuk mengatur jumlah jual.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (s.lot < jumlahLot) {
            Toast.makeText(
                this,
                "Saham tidak cukup. Kamu punya ${s.lot} lot ${s.kode}",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        // Pemain menjual ke kolam publik: kas publik yang
        // menampung juga terbatas.
        val hargaJual = s.harga
        val hargaLotJual = hargaJual.toLong() * 100L
        val lotIsi = minOf(
            jumlahLot,
            (s.poolUang / hargaLotJual).toInt()
        )
        if (lotIsi <= 0) {
            Toast.makeText(
                this,
                "Kas publik sedang kosong — belum ada yang mampu " +
                    "membeli ${s.kode} saat ini. Coba lagi nanti.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (lotIsi < jumlahLot) {
            Toast.makeText(
                this,
                "Kas publik hanya mampu menampung $lotIsi lot — " +
                    "penjualan terisi sebagian.",
                Toast.LENGTH_LONG
            ).show()
        }
        val hasil = hargaLotJual * lotIsi
        // Biaya admin penjualan dari hasil kotor masuk ke
        // akun resmi StockNext (3%, atau 1% bila total aset
        // pemain di atas Rp 1 miliar); pemain menerima
        // bersihnya.
        val diterima = hasil - DataSaham.potongAdminJual(
            hasil, DataSaham.asetPemain()
        )
        prosesOrder {
            // Untung/rugi penjualan ini terkunci sebagai realized.
            DataSaham.realizedPl +=
                ((hargaJual - s.hargaRata) * lotIsi * 100).toLong()
            s.lot -= lotIsi
            s.poolLot += lotIsi
            s.poolUang -= hasil
            DataSaham.saldo += diterima
            if (s.lot == 0) s.hargaRata = 0.0
            DataSaham.catatAktivitas("Kamu", "JUAL", s.kode, lotIsi, hargaJual)
            DataSaham.dampakOrderPemain(s, -lotIsi)
            DataSaham.simpan(this)
            perbaruiPortofolio()
            perbaruiAktivitas()
        }
    }

    /** Tombol dikunci sebentar seolah order sedang diproses,
     *  supaya tidak tertekan dua kali. */
    private fun prosesOrder(aksi: () -> Unit) {
        btnBeli.isEnabled = false
        btnJual.isEnabled = false
        handler.postDelayed({
            aksi()
            btnBeli.isEnabled = true
            btnJual.isEnabled = true
        }, 500)
    }

    private fun perbaruiPortofolio() {
        tvSaldo.text = teksRp(DataSaham.saldo)
        tvKepemilikan.text = "${s.lot} lot"
        tvHargaRata.text =
            if (s.lot > 0) teksAngka(s.hargaRata.toInt()) else "-"

        val pl = if (s.lot > 0)
            ((s.harga - s.hargaRata) * s.lot * 100).toLong()
        else 0L
        tvUntungRugi.text = when {
            s.lot == 0 -> "Rp 0"
            pl > 0 -> "+ " + teksRp(pl)
            pl < 0 -> "- " + teksRp(abs(pl))
            else -> "Rp 0"
        }
        tvUntungRugi.setTextColor(
            when {
                pl > 0 -> hijau
                pl < 0 -> merah
                else -> abu
            }
        )
    }

    /** Kapasitas lot sisi aktif: beli -> yang mampu dibeli saldo,
     *  jual -> yang dimiliki. */
    private fun kapasitasLot(): Int {
        val hargaLot = s.harga.toLong() * 100L
        if (hargaLot <= 0) return 0
        val kap = if (modeSisiBeli) DataSaham.saldo / hargaLot else s.lot.toLong()
        return kap.toInt().coerceIn(0, 100_000)
    }

    /** Kapasitas uang sisi aktif: beli -> saldo, jual -> nilai pegangan. */
    private fun kapasitasUang(): Long {
        val hargaLot = s.harga.toLong() * 100L
        return if (modeSisiBeli) DataSaham.saldo else s.lot * hargaLot
    }

    private fun aturTampilanMode() {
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

    private fun perbaruiJumlahLot() {
        val kapLot = kapasitasLot()
        if (kapLot <= 0) jumlahLot = 0
        else if (jumlahLot > kapLot) jumlahLot = kapLot
        if (jumlahLot < 0) jumlahLot = 0

        // Sinkronkan posisi geseran (kecuali saat sedang digeser).
        if (!sedangGeser) {
            if (modeUang) {
                seekLot.max = 1000
                val kapUang = kapasitasUang()
                val uang = jumlahLot * s.harga.toLong() * 100L
                seekLot.progress =
                    if (kapUang > 0) (uang * 1000L / kapUang).toInt() else 0
            } else {
                seekLot.max = maxOf(1, kapLot)
                seekLot.progress = jumlahLot
            }
        }

        val nilai = jumlahLot * s.harga.toLong() * 100L
        if (modeUang) {
            tvJumlahLot.text = teksRp(nilai)
            tvEstimasi.text = "≈ $jumlahLot lot"
        } else {
            tvJumlahLot.text = "$jumlahLot lot"
            tvEstimasi.text = "≈ " + teksRp(nilai)
        }
    }

    // ===== Format angka (Indonesia) =====

    private fun teksAngka(v: Int): String = formatAngka.format(v)
    private fun teksAngka(v: Long): String = formatAngka.format(v)
    private fun teksRp(v: Long): String = "Rp " + formatAngka.format(v)

    /** 82.400.000 -> "82,4 jt" */
    private fun teksVolume(lembar: Long): String =
        String.format(lokal, "%.1f jt", lembar / 1_000_000.0)

    /** 812.000.000.000 -> "812 M"; 1.217.000.000.000.000 -> "1.217 T" */
    private fun teksRingkas(v: Long): String = when {
        v >= 1_000_000_000_000L ->
            formatAngka.format(v / 1_000_000_000_000L) + " T"
        v >= 1_000_000_000L ->
            formatAngka.format(v / 1_000_000_000L) + " M"
        v >= 1_000_000L ->
            formatAngka.format(v / 1_000_000L) + " jt"
        else -> formatAngka.format(v)
    }
}
