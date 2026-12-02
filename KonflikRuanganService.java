package service;

import config.JadwalBentrok;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Service deteksi bentrok waktu untuk jadwal kuliah dan peminjaman yang telah
 * disetujui. Semua interval menggunakan aturan setengah terbuka [mulai, selesai).
 *
 * Mode GREEDY mensyaratkan data masukan sudah berurutan menaik berdasarkan jam
 * mulai. Loader kandidat interval pada kelas ini dan JadwalBentrok memenuhi
 * prasyarat tersebut melalui ORDER BY SQL. Jalur web membatasi data di SQL sebelum
 * dibaca Java; loader penuh di bawah dipertahankan khusus untuk benchmark.
 */
public final class KonflikRuanganService {
    private KonflikRuanganService() { }

    public static final class SlotWaktu {
        private final int id;
        private final String deskripsi;
        private final LocalTime jamMulai;
        private final LocalTime jamSelesai;

        public SlotWaktu(int id, String deskripsi, LocalTime jamMulai, LocalTime jamSelesai) {
            this.id = id;
            this.deskripsi = deskripsi;
            this.jamMulai = jamMulai;
            this.jamSelesai = jamSelesai;
        }
        public int getId() { return id; }
        public String getDeskripsi() { return deskripsi; }
        public LocalTime getJamMulai() { return jamMulai; }
        public LocalTime getJamSelesai() { return jamSelesai; }
    }

    /**
     * Mencari semua jadwal kuliah tetap yang bentrok dengan rentang permintaan.
     * Daftar masukan harus sudah dibatasi ke ruangan/hari relevan dan diurutkan
     * menurut jam mulai; loader JadwalBentrok.ambilUntukRuanganHari() memenuhinya.
     */
    public static HasilPencarian<List<JadwalBentrok.JadwalTetap>> cariBentrokJadwalTetap(
            List<JadwalBentrok.JadwalTetap> semua, String idRuangan, Date tanggal,
            Time jamMulai, Time jamSelesai, Algoritma algoritma) {
        if (semua == null || semua.isEmpty() || idRuangan == null || tanggal == null
                || jamMulai == null || jamSelesai == null
                || !jamMulai.toLocalTime().isBefore(jamSelesai.toLocalTime())) {
            return new HasilPencarian<>(Collections.emptyList(), 0, 0, 0L,
                    algoritma == null ? Algoritma.aktif() : algoritma);
        }

        String hari = JadwalBentrok.namaHari(tanggal.toLocalDate().getDayOfWeek());
        List<JadwalBentrok.JadwalTetap> kandidat = new ArrayList<>();
        for (JadwalBentrok.JadwalTetap jadwal : semua) {
            if (jadwal != null && jadwal.getJamMulai() != null && jadwal.getJamSelesai() != null
                    && idRuangan.equalsIgnoreCase(jadwal.getIdRuangan())
                    && hari.equalsIgnoreCase(jadwal.getHari())) {
                kandidat.add(jadwal);
            }
        }
        return cariBentrok(kandidat, jamMulai.toLocalTime(), jamSelesai.toLocalTime(),
                JadwalBentrok.JadwalTetap::getJamMulai,
                JadwalBentrok.JadwalTetap::getJamSelesai,
                algoritma == null ? Algoritma.aktif() : algoritma);
    }

    /**
     * Pembacaan penuh slot satu ruangan/hari untuk benchmark terkontrol saja.
     * Jalur web harus memakai ambilKandidatBentrokJadwalTetap().
     */
    public static List<SlotWaktu> ambilJadwalTetap(Connection conn, String idRuangan,
            String namaHari) throws SQLException {
        if (conn == null || idRuangan == null || namaHari == null) return Collections.emptyList();
        String sql = "SELECT id_jadwal, mata_kuliah, jam_mulai, jam_selesai "
                + "FROM jadwal_kuliah WHERE id_ruangan = ? AND LOWER(hari) = LOWER(?) "
                + "ORDER BY jam_mulai ASC, id_jadwal ASC";
        List<SlotWaktu> slots = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, idRuangan);
            ps.setString(2, namaHari);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Time mulai = rs.getTime("jam_mulai");
                    Time selesai = rs.getTime("jam_selesai");
                    if (mulai != null && selesai != null) {
                        slots.add(new SlotWaktu(rs.getInt("id_jadwal"),
                                rs.getString("mata_kuliah"), mulai.toLocalTime(), selesai.toLocalTime()));
                    }
                }
            }
        }
        return slots;
    }

    /**
     * Mengambil maksimal sejumlah jadwal tetap yang mungkin overlap dengan interval.
     * Query memfilter room/day/time di MySQL sehingga produksi tidak memuat 1 juta slot
     * ke Java. Hasil tetap berurutan berdasarkan jam mulai untuk prasyarat GREEDY.
     */
    public static List<SlotWaktu> ambilKandidatBentrokJadwalTetap(Connection conn,
            String idRuangan, String namaHari, LocalTime mulaiPermintaan,
            LocalTime selesaiPermintaan, int batasHasil) throws SQLException {
        if (conn == null || idRuangan == null || namaHari == null
                || mulaiPermintaan == null || selesaiPermintaan == null
                || !mulaiPermintaan.isBefore(selesaiPermintaan)) return Collections.emptyList();
        int limit = Math.max(1, Math.min(batasHasil, 50));
        String sql = "SELECT id_jadwal, mata_kuliah, jam_mulai, jam_selesai "
                + "FROM jadwal_kuliah WHERE id_ruangan = ? AND hari = ? "
                + "AND jam_mulai < ? AND jam_selesai > ? "
                + "ORDER BY jam_mulai ASC, id_jadwal ASC LIMIT ?";
        List<SlotWaktu> slots = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, idRuangan);
            ps.setString(2, namaHari);
            ps.setTime(3, Time.valueOf(selesaiPermintaan));
            ps.setTime(4, Time.valueOf(mulaiPermintaan));
            ps.setInt(5, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Time mulai = rs.getTime("jam_mulai");
                    Time selesai = rs.getTime("jam_selesai");
                    if (mulai != null && selesai != null) {
                        slots.add(new SlotWaktu(rs.getInt("id_jadwal"),
                                rs.getString("mata_kuliah"), mulai.toLocalTime(), selesai.toLocalTime()));
                    }
                }
            }
        }
        return slots;
    }

    /**
     * Mengambil maksimal kandidat peminjaman Approved yang benar-benar mungkin overlap.
     * Pembatasan terjadi di SQL, bukan setelah jutaan baris dimuat ke ArrayList.
     */
    public static List<SlotWaktu> ambilKandidatBentrokPeminjamanDisetujui(Connection conn,
            String idRuangan, Date tanggal, LocalTime mulaiPermintaan,
            LocalTime selesaiPermintaan, int kecualiId, int batasHasil) throws SQLException {
        if (conn == null || idRuangan == null || tanggal == null
                || mulaiPermintaan == null || selesaiPermintaan == null
                || !mulaiPermintaan.isBefore(selesaiPermintaan)) return Collections.emptyList();
        int limit = Math.max(1, Math.min(batasHasil, 50));
        String sql = "SELECT id_peminjaman, keperluan, jam_mulai, jam_selesai "
                + "FROM peminjaman_ruangan WHERE id_ruangan = ? AND tanggal = ? "
                + "AND status = 'Approved' AND id_peminjaman <> ? "
                + "AND jam_mulai < ? AND jam_selesai > ? "
                + "ORDER BY jam_mulai ASC, id_peminjaman ASC LIMIT ?";
        List<SlotWaktu> slots = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, idRuangan);
            ps.setDate(2, tanggal);
            ps.setInt(3, kecualiId);
            ps.setTime(4, Time.valueOf(selesaiPermintaan));
            ps.setTime(5, Time.valueOf(mulaiPermintaan));
            ps.setInt(6, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Time mulai = rs.getTime("jam_mulai");
                    Time selesai = rs.getTime("jam_selesai");
                    if (mulai != null && selesai != null) {
                        slots.add(new SlotWaktu(rs.getInt("id_peminjaman"),
                                rs.getString("keperluan"), mulai.toLocalTime(), selesai.toLocalTime()));
                    }
                }
            }
        }
        return slots;
    }

    /**
     * Pembacaan penuh booking Approved untuk benchmark terkontrol saja.
     * Jalur web harus memakai ambilKandidatBentrokPeminjamanDisetujui().
     */
    public static List<SlotWaktu> ambilPeminjamanDisetujui(Connection conn, String idRuangan,
            Date tanggal, int kecualiId) throws SQLException {
        if (conn == null || idRuangan == null || tanggal == null) return Collections.emptyList();
        String sql = "SELECT id_peminjaman, keperluan, jam_mulai, jam_selesai "
                + "FROM peminjaman_ruangan WHERE id_ruangan = ? AND tanggal = ? "
                + "AND status = 'Approved' AND id_peminjaman <> ? "
                + "ORDER BY jam_mulai ASC, id_peminjaman ASC";
        List<SlotWaktu> slots = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, idRuangan);
            ps.setDate(2, tanggal);
            ps.setInt(3, kecualiId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Time mulai = rs.getTime("jam_mulai");
                    Time selesai = rs.getTime("jam_selesai");
                    if (mulai != null && selesai != null) {
                        slots.add(new SlotWaktu(rs.getInt("id_peminjaman"),
                                rs.getString("keperluan"), mulai.toLocalTime(), selesai.toLocalTime()));
                    }
                }
            }
        }
        return slots;
    }

    /**
     * Brute force memeriksa seluruh interval. Greedy memeriksa interval paling
     * awal lebih dahulu dan berhenti saat jam mulai kandidat >= jam selesai
     * permintaan, karena interval sesudahnya tidak mungkin lagi beririsan.
     *
     * Untuk GREEDY, slots wajib sudah terurut menaik berdasarkan jam mulai.
     */
    public static <T> HasilPencarian<List<T>> cariBentrok(List<T> slots,
            LocalTime mulaiPermintaan, LocalTime selesaiPermintaan,
            Function<T, LocalTime> ambilMulai, Function<T, LocalTime> ambilSelesai,
            Algoritma algoritma) {
        Algoritma mode = algoritma == null ? Algoritma.aktif() : algoritma;
        if (slots == null || slots.isEmpty() || mulaiPermintaan == null || selesaiPermintaan == null
                || !mulaiPermintaan.isBefore(selesaiPermintaan)) {
            return new HasilPencarian<>(Collections.emptyList(), slots == null ? 0 : slots.size(),
                    0, 0L, mode);
        }

        long mulaiNanos = System.nanoTime();
        List<T> bentrok = new ArrayList<>();
        int diperiksa = 0;
        for (T slot : slots) {
            if (slot == null) continue;
            LocalTime mulaiSlot = ambilMulai.apply(slot);
            LocalTime selesaiSlot = ambilSelesai.apply(slot);
            if (mode == Algoritma.GREEDY) {
                if (mulaiSlot == null) continue;
                if (!mulaiSlot.isBefore(selesaiPermintaan)) break;
            }
            diperiksa++;
            if (mulaiSlot != null && selesaiSlot != null
                    && mulaiPermintaan.isBefore(selesaiSlot)
                    && selesaiPermintaan.isAfter(mulaiSlot)) {
                bentrok.add(slot);
            }
        }
        long durasi = System.nanoTime() - mulaiNanos;
        return new HasilPencarian<>(Collections.unmodifiableList(bentrok), slots.size(),
                diperiksa, durasi, mode);
    }

    /** Memeriksa apakah booking tertentu bertabrakan dengan booking Approved lain. */
    public static boolean adaBentrokApprovedUntukPeminjaman(Connection conn, int idPeminjaman,
            Algoritma algoritma) throws SQLException {
        if (conn == null) return false;
        String sql = "SELECT id_ruangan, tanggal, jam_mulai, jam_selesai "
                + "FROM peminjaman_ruangan WHERE id_peminjaman = ?";
        String idRuangan;
        Date tanggal;
        Time mulai;
        Time selesai;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, idPeminjaman);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                idRuangan = rs.getString("id_ruangan");
                tanggal = rs.getDate("tanggal");
                mulai = rs.getTime("jam_mulai");
                selesai = rs.getTime("jam_selesai");
            }
        }
        if (tanggal == null || mulai == null || selesai == null) return false;
        List<SlotWaktu> approved = ambilKandidatBentrokPeminjamanDisetujui(
                conn, idRuangan, tanggal, mulai.toLocalTime(), selesai.toLocalTime(), idPeminjaman, 10);
        HasilPencarian<List<SlotWaktu>> hasil = cariBentrok(approved,
                mulai.toLocalTime(), selesai.toLocalTime(), SlotWaktu::getJamMulai,
                SlotWaktu::getJamSelesai, algoritma);
        return !hasil.getHasil().isEmpty();
    }
}
