package service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Memilih satu pengajuan Pending yang harus diproses lebih dahulu.
 * Urutan prioritas: butuh komputer (Ya), created_at paling awal (NULL terakhir),
 * kemudian id_peminjaman terkecil.
 */
public final class PrioritasPeminjamanService {
    private PrioritasPeminjamanService() { }

    /**
     * SQL untuk tiap tingkat prioritas produksi. Indeks yang tersedia adalah
     * (status, butuh_komputer, created_at, id_peminjaman), sehingga setiap
     * pencarian dapat berhenti pada kandidat pertama tanpa memuat antrean penuh.
     */
    private static final String[] SQL_PRIORITAS_BERTINGKAT = {
        "SELECT p.id_peminjaman FROM peminjaman_ruangan p "
      + "WHERE p.status = 'Pending' AND p.butuh_komputer = 'Ya' "
      + "AND p.created_at IS NOT NULL "
      + "ORDER BY p.created_at ASC, p.id_peminjaman ASC LIMIT 1",

        "SELECT p.id_peminjaman FROM peminjaman_ruangan p "
      + "WHERE p.status = 'Pending' AND p.butuh_komputer = 'Ya' "
      + "AND p.created_at IS NULL "
      + "ORDER BY p.id_peminjaman ASC LIMIT 1",

        "SELECT p.id_peminjaman FROM peminjaman_ruangan p "
      + "WHERE p.status = 'Pending' AND p.butuh_komputer = 'Tidak' "
      + "AND p.created_at IS NOT NULL "
      + "ORDER BY p.created_at ASC, p.id_peminjaman ASC LIMIT 1",

        "SELECT p.id_peminjaman FROM peminjaman_ruangan p "
      + "WHERE p.status = 'Pending' AND p.butuh_komputer = 'Tidak' "
      + "AND p.created_at IS NULL "
      + "ORDER BY p.id_peminjaman ASC LIMIT 1"
    };

    /**
     * Mengambil ID pengajuan prioritas teratas untuk jalur produksi.
     * Urutan pencarian: komputer Ya sebelum Tidak; di tiap kategori,
     * created_at non-NULL paling awal sebelum nilai NULL; ID terkecil menjadi
     * tie-break. Mengembalikan null bila tidak ada pengajuan Pending.
     * Maksimal empat pencarian terarah, dan biasanya berhenti pada pencarian pertama.
     */
    public static Integer cariIdTeratasProduksi(Connection conn) throws SQLException {
        if (conn == null) return null;
        for (String sql : SQL_PRIORITAS_BERTINGKAT) {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt("id_peminjaman");
            }
        }
        return null;
    }

    public static final class PengajuanAntrean {
        private final int id;
        private final boolean butuhKomputer;
        private final LocalDateTime dibuatPada;

        public PengajuanAntrean(int id, boolean butuhKomputer, LocalDateTime dibuatPada) {
            this.id = id;
            this.butuhKomputer = butuhKomputer;
            this.dibuatPada = dibuatPada;
        }
        public int getId() { return id; }
        public boolean isButuhKomputer() { return butuhKomputer; }
        public LocalDateTime getDibuatPada() { return dibuatPada; }
    }

    public static final class HasilPrioritas {
        private final Integer idTerpilih;
        private final int jumlahPengajuan;
        private final long jumlahPerbandingan;
        private final long durasiNanos;
        private final Algoritma algoritma;

        private HasilPrioritas(Integer idTerpilih, int jumlahPengajuan,
                long jumlahPerbandingan, long durasiNanos, Algoritma algoritma) {
            this.idTerpilih = idTerpilih;
            this.jumlahPengajuan = jumlahPengajuan;
            this.jumlahPerbandingan = jumlahPerbandingan;
            this.durasiNanos = durasiNanos;
            this.algoritma = algoritma;
        }
        public Integer getIdTerpilih() { return idTerpilih; }
        public int getJumlahPengajuan() { return jumlahPengajuan; }
        public long getJumlahPerbandingan() { return jumlahPerbandingan; }
        public long getDurasiNanos() { return durasiNanos; }
        public double getDurasiMillis() { return durasiNanos / 1_000_000.0; }
        public Algoritma getAlgoritma() { return algoritma; }
    }

    /**
     * Membaca snapshot antrean. Gunakan kunci baris saat dipanggil dari proses
     * persetujuan; dashboard hanya membaca sehingga tidak memerlukan FOR UPDATE.
     */
    public static List<PengajuanAntrean> ambilAntrean(Connection conn, boolean kunciBaris)
            throws SQLException {
        if (conn == null) return Collections.emptyList();
        String sql = "SELECT id_peminjaman, butuh_komputer, created_at "
                + "FROM peminjaman_ruangan WHERE status = 'Pending' "
                + "ORDER BY id_peminjaman ASC" + (kunciBaris ? " FOR UPDATE" : "");
        List<PengajuanAntrean> antrean = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp timestamp = rs.getTimestamp("created_at");
                antrean.add(new PengajuanAntrean(rs.getInt("id_peminjaman"),
                        "Ya".equalsIgnoreCase(rs.getString("butuh_komputer")),
                        timestamp == null ? null : timestamp.toLocalDateTime()));
            }
        }
        return antrean;
    }

    public static HasilPrioritas cariTeratas(Connection conn, Algoritma algoritma,
            boolean kunciBaris) throws SQLException {
        List<PengajuanAntrean> antrean = ambilAntrean(conn, kunciBaris);
        return pilihTeratas(antrean, algoritma);
    }

    /**
     * Menjalankan algoritma pilihan pada snapshot data yang sama. Metode ini
     * juga dapat dipakai untuk benchmark tanpa mengakses database.
     */
    public static HasilPrioritas pilihTeratas(List<PengajuanAntrean> antrean,
            Algoritma algoritma) {
        Algoritma mode = algoritma == null ? Algoritma.aktif() : algoritma;
        List<PengajuanAntrean> data = antrean == null
                ? Collections.emptyList() : antrean;
        long mulaiNanos = System.nanoTime();
        long perbandingan = 0;
        PengajuanAntrean terpilih = null;

        if (mode == Algoritma.BRUTE_FORCE) {
            // Exhaustive pairwise check: kandidat menang hanya jika tidak ada
            // pengajuan lain yang mempunyai prioritas lebih tinggi.
            for (PengajuanAntrean kandidat : data) {
                boolean dikalahkan = false;
                for (PengajuanAntrean pembanding : data) {
                    if (kandidat == pembanding) continue;
                    perbandingan++;
                    if (bandingkan(pembanding, kandidat) < 0) {
                        dikalahkan = true;
                        break;
                    }
                }
                if (!dikalahkan) {
                    terpilih = kandidat;
                    break;
                }
            }
        } else {
            // Greedy: simpan kandidat terbaik sementara dalam satu kali lintasan.
            for (PengajuanAntrean kandidat : data) {
                if (terpilih == null) {
                    terpilih = kandidat;
                } else {
                    perbandingan++;
                    if (bandingkan(kandidat, terpilih) < 0) terpilih = kandidat;
                }
            }
        }

        long durasi = System.nanoTime() - mulaiNanos;
        return new HasilPrioritas(terpilih == null ? null : terpilih.getId(),
                data.size(), perbandingan, durasi, mode);
    }

    /**
     * Nilai negatif berarti a lebih diprioritaskan daripada b.
     * ID menjadi tie-break terakhir sehingga urutan total selalu deterministik.
     */
    private static int bandingkan(PengajuanAntrean a, PengajuanAntrean b) {
        if (a.butuhKomputer != b.butuhKomputer) {
            return a.butuhKomputer ? -1 : 1;
        }
        if (a.dibuatPada == null && b.dibuatPada != null) return 1;
        if (a.dibuatPada != null && b.dibuatPada == null) return -1;
        if (a.dibuatPada != null) {
            int waktu = a.dibuatPada.compareTo(b.dibuatPada);
            if (waktu != 0) return waktu;
        }
        return Integer.compare(a.id, b.id);
    }
}
