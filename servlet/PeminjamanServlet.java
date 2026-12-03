package servlet;

import config.Koneksi;
import config.QueueLock;
import config.StatusPeminjamanUpdater;
import model.PeminjamanRuangan;
import config.JadwalBentrok;
import service.Algoritma;
import service.HasilPencarian;
import service.KonflikRuanganService;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.List;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@WebServlet(name = "PeminjamanServlet", urlPatterns = {"/PeminjamanServlet"})
public class PeminjamanServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if (!"cancel".equals(request.getParameter("action"))) {
            response.sendRedirect("dashboard-mahasiswa.jsp");
            return;
        }
        Integer idMahasiswa = getMahasiswaId(request);
        if (idMahasiswa == null) {
            response.sendRedirect("login-mahasiswa.jsp");
            return;
        }
        int id;
        try {
            id = Integer.parseInt(request.getParameter("id"));
            if (id <= 0) throw new NumberFormatException("ID tidak valid");
        } catch (NumberFormatException ex) {
            redirectStudent(request, response, "error", "ID pengajuan tidak valid.");
            return;
        }

        try (Connection conn = Koneksi.getConnection()) {
            if (conn == null) {
                redirectStudent(request, response, "error", "Koneksi database gagal.");
                return;
            }
            if (!QueueLock.acquire(conn)) {
                redirectStudent(request, response, "error", "Antrean sedang diproses. Silakan coba lagi.");
                return;
            }
            try {
                StatusPeminjamanUpdater.tandaiYangSudahBerakhir(conn);
                String sql = "DELETE FROM peminjaman_ruangan WHERE id_peminjaman = ? "
                        + "AND id_mahasiswa = ? AND status = 'Pending'";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setInt(1, id);
                    ps.setInt(2, idMahasiswa);
                    int changed = ps.executeUpdate();
                    redirectStudent(request, response, changed == 1 ? "cancelled" : "error",
                            changed == 1 ? null : "Pengajuan tidak ditemukan atau sudah diproses.");
                }
            } finally {
                QueueLock.release(conn);
            }
        } catch (Exception ex) {
            getServletContext().log("Gagal membatalkan pengajuan.", ex);
            redirectStudent(request, response, "error", "Gagal membatalkan pengajuan. Silakan coba lagi.");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        Integer idMahasiswa = getMahasiswaId(request);
        if (idMahasiswa == null) {
            response.sendRedirect("login-mahasiswa.jsp");
            return;
        }

        final PeminjamanRuangan pengajuan;
        try {
            pengajuan = new PeminjamanRuangan(
                    idMahasiswa,
                    request.getParameter("id_ruangan"),
                    request.getParameter("kegiatan"),
                    request.getParameter("butuh_komputer"),
                    LocalDate.parse(request.getParameter("tgl_pinjam")),
                    LocalTime.parse(request.getParameter("jam_mulai")),
                    LocalTime.parse(request.getParameter("jam_selesai")));
        } catch (RuntimeException ex) {
            String detail = ex.getMessage() == null
                    ? "Periksa kembali tanggal, jam, dan data peminjaman." : ex.getMessage();
            redirectStudent(request, response, "error", "Data peminjaman tidak valid: " + detail);
            return;
        }

        String idRuangan = pengajuan.getIdRuangan();
        String keperluan = pengajuan.getKeperluan();
        String butuhKomputer = pengajuan.getButuhKomputer();
        String tanggalStr = pengajuan.getTanggal().toString();
        String jamMulaiStr = pengajuan.getJamMulai().toString();
        String jamSelesaiStr = pengajuan.getJamSelesai().toString();
        String namaHari = pengajuan.getTanggal().getDayOfWeek()
                .getDisplayName(TextStyle.FULL, new Locale("id", "ID"));
        String keperluanLower = keperluan.toLowerCase(Locale.ROOT);
        // Hanya frasa yang diminta yang dapat menjadi penanda kelas libur/pengganti.
        boolean izinBypass = keperluanLower.contains("kelas diliburkan")
                || keperluanLower.contains("pengganti");

        try (Connection conn = Koneksi.getConnection()) {
            if (conn == null) {
                redirectStudent(request, response, "error", "Koneksi Database Gagal!");
                return;
            }
            if (!QueueLock.acquire(conn)) {
                redirectStudent(request, response, "error", "Antrean sedang diproses. Silakan kirim pengajuan kembali.");
                return;
            }
            try {
                // Slot dari booking yang sudah selesai tidak lagi dianggap sebagai booking aktif.
                StatusPeminjamanUpdater.tandaiYangSudahBerakhir(conn);
                Algoritma algoritma = Algoritma.aktif();

                // Cek bentrok jadwal tetap; metode GREEDY memakai data berurutan jam mulai.
                if (!izinBypass) {
                    List<KonflikRuanganService.SlotWaktu> jadwalTetap =
                            KonflikRuanganService.ambilKandidatBentrokJadwalTetap(conn, idRuangan,
                                    namaHari, pengajuan.getJamMulai(), pengajuan.getJamSelesai(), 10);
                    HasilPencarian<List<KonflikRuanganService.SlotWaktu>> hasilJadwal =
                            KonflikRuanganService.cariBentrok(jadwalTetap,
                                    pengajuan.getJamMulai(), pengajuan.getJamSelesai(),
                                    KonflikRuanganService.SlotWaktu::getJamMulai,
                                    KonflikRuanganService.SlotWaktu::getJamSelesai, algoritma);
                    if (!hasilJadwal.getHasil().isEmpty()) {
                        KonflikRuanganService.SlotWaktu bentrok = hasilJadwal.getHasil().get(0);
                        String pesan = "Bentrok dengan jadwal kuliah tetap: " + bentrok.getDeskripsi() + " ("
                                + namaHari + " " + JadwalBentrok.formatTime(bentrok.getJamMulai()) + "-"
                                + JadwalBentrok.formatTime(bentrok.getJamSelesai()) + " WIB). "
                                + "Jika kelas libur atau diganti, cantumkan kata 'Kelas Diliburkan' "
                                + "atau 'Pengganti' pada nama kegiatan.";
                        redirectStudent(request, response, "error", pesan);
                        return;
                    }
                }

                // Penanda Pengganti/Kelas Diliburkan hanya melewati jadwal kuliah tetap,
                // bukan bentrok dengan peminjaman lain yang sudah disetujui.
                List<KonflikRuanganService.SlotWaktu> bookingDisetujui =
                        KonflikRuanganService.ambilKandidatBentrokPeminjamanDisetujui(conn, idRuangan,
                                java.sql.Date.valueOf(pengajuan.getTanggal()), pengajuan.getJamMulai(),
                                pengajuan.getJamSelesai(), -1, 10);
                HasilPencarian<List<KonflikRuanganService.SlotWaktu>> hasilBooking =
                        KonflikRuanganService.cariBentrok(bookingDisetujui,
                                pengajuan.getJamMulai(), pengajuan.getJamSelesai(),
                                KonflikRuanganService.SlotWaktu::getJamMulai,
                                KonflikRuanganService.SlotWaktu::getJamSelesai, algoritma);
                if (!hasilBooking.getHasil().isEmpty()) {
                    KonflikRuanganService.SlotWaktu bentrok = hasilBooking.getHasil().get(0);
                    String pesan = "Bentrok dengan Peminjaman Disetujui: " + bentrok.getDeskripsi()
                            + " (" + JadwalBentrok.formatTime(bentrok.getJamMulai()) + "-"
                            + JadwalBentrok.formatTime(bentrok.getJamSelesai()) + " WIB).";
                    redirectStudent(request, response, "error", pesan);
                    return;
                }

                String sqlInsert = "INSERT INTO peminjaman_ruangan "
                        + "(id_mahasiswa, id_ruangan, keperluan, butuh_komputer, tanggal, jam_mulai, jam_selesai, status) "
                        + "VALUES (?, ?, ?, ?, ?, TIME(?), TIME(?), 'Pending')";
                try (PreparedStatement ps = conn.prepareStatement(sqlInsert)) {
                    ps.setInt(1, idMahasiswa);
                    ps.setString(2, idRuangan);
                    ps.setString(3, keperluan);
                    ps.setString(4, butuhKomputer);
                    ps.setString(5, tanggalStr);
                    ps.setString(6, jamMulaiStr);
                    ps.setString(7, jamSelesaiStr);
                    ps.executeUpdate();
                }
                redirectStudent(request, response, "success", null);
            } finally {
                QueueLock.release(conn);
            }
        } catch (Exception ex) {
            getServletContext().log("Gagal menyimpan pengajuan peminjaman.", ex);
            redirectStudent(request, response, "error", "Pengajuan belum dapat disimpan. Periksa koneksi database dan data yang dimasukkan.");
        }
    }

    private Integer getMahasiswaId(HttpServletRequest request) {
        if (request.getSession(false) == null) return null;
        Object value = request.getSession(false).getAttribute("id_mahasiswa");
        return value instanceof Integer ? (Integer) value : null;
    }

    private void redirectStudent(HttpServletRequest request, HttpServletResponse response,
                                 String status, String message) throws IOException {
        StringBuilder url = new StringBuilder("dashboard-mahasiswa.jsp?status=")
                .append(URLEncoder.encode(status, StandardCharsets.UTF_8.name()));
        if (message != null && !message.isEmpty()) {
            url.append("&message=").append(URLEncoder.encode(message, StandardCharsets.UTF_8.name()));
        }
        // Cache-buster agar hasil pengajuan baru selalu membaca ulang database.
        url.append("&_refresh=").append(System.currentTimeMillis());
        response.sendRedirect(url.toString());
    }
}
