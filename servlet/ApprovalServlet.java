package servlet;

import config.Koneksi;
import service.Algoritma;
import service.PrioritasPeminjamanService;
import service.KonflikRuanganService;
import config.QueueLock;
import config.StatusPeminjamanUpdater;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@WebServlet(name = "ApprovalServlet", urlPatterns = {"/ApprovalServlet"})
public class ApprovalServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.sendRedirect("dashboard-admin.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        if (request.getSession(false) == null
                || request.getSession(false).getAttribute("admin") == null) {
            response.sendRedirect("login-admin.jsp?status=error");
            return;
        }

        String action = request.getParameter("action");
        int id;
        try {
            id = Integer.parseInt(request.getParameter("id"));
            if (id <= 0 || (!"approve".equals(action) && !"reject".equals(action))) {
                redirectToResult(request, response, "invalid");
                return;
            }
        } catch (Exception ex) {
            redirectToResult(request, response, "invalid");
            return;
        }

        String adminUsername = String.valueOf(request.getSession(false).getAttribute("admin"));
        String note = request.getParameter("catatan_admin");
        if (note != null) {
            note = note.trim();
            if (note.length() > 1000) note = note.substring(0, 1000);
            if (note.isEmpty()) note = null;
        }
        // Nilai ini hanya boleh dipasang melalui konfirmasi modal di dashboard;
        // keputusan tetap diverifikasi ulang dari database di bawah lock.
        boolean confirmed = "yes".equals(request.getParameter("confirmation"));
        boolean priorityOverrideRequested = "yes".equals(request.getParameter("priorityOverride"));

        String result = "error";
        try (Connection conn = Koneksi.getConnection()) {
            if (conn == null) {
                redirectToResult(request, response, "error");
                return;
            }
            if (!QueueLock.acquire(conn)) {
                redirectToResult(request, response, "queue_busy");
                return;
            }
            try {
                conn.setAutoCommit(false);
                try {
                    // Sinkronkan status yang berakhir sebelum pemeriksaan konflik persetujuan.
                    StatusPeminjamanUpdater.tandaiYangSudahBerakhir(conn);
                    String targetStatus = null;
                    try (PreparedStatement ps = conn.prepareStatement(
                            "SELECT status FROM peminjaman_ruangan WHERE id_peminjaman = ? FOR UPDATE")) {
                        ps.setInt(1, id);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) targetStatus = rs.getString("status");
                        }
                    }

                    if (targetStatus == null || !"Pending".equals(targetStatus)) {
                        result = "already_processed";
                    } else if (!confirmed) {
                        // Endpoint tidak dapat menjalankan keputusan melalui POST langsung tanpa konfirmasi modal.
                        result = "confirmation_required";
                    } else {
                        PrioritasPeminjamanService.HasilPrioritas hasilPrioritas =
                                // QueueLock sudah menserialisasi seluruh endpoint yang menambah, membatalkan,
                                // atau memutuskan pengajuan. Tidak perlu mengunci setiap baris Pending.
                                PrioritasPeminjamanService.cariTeratas(conn, Algoritma.aktif(), false);
                        int firstPendingId = hasilPrioritas.getIdTerpilih() == null
                                ? -1 : hasilPrioritas.getIdTerpilih();

                        if (firstPendingId == -1) {
                            result = "no_pending";
                        } else {
                            boolean isPriorityTop = id == firstPendingId;
                            if (!isPriorityTop && (!priorityOverrideRequested || note == null || note.isBlank())) {
                                // Keputusan non-teratas hanya boleh diteruskan setelah konfirmasi eksplisit + alasan.
                                result = "priority_confirmation_required";
                            } else if ("approve".equals(action) && KonflikRuanganService.adaBentrokApprovedUntukPeminjaman(conn, id, Algoritma.aktif())) {
                                result = "booking_conflict";
                            } else {
                                String newStatus = "approve".equals(action) ? "Approved" : "Rejected";
                                String updateSql = "UPDATE peminjaman_ruangan SET status = ?, catatan_admin = ?, "
                                        + "id_admin = (SELECT id_admin FROM admin WHERE username = ? LIMIT 1) "
                                        + "WHERE id_peminjaman = ? AND status = 'Pending'";
                                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                                    ps.setString(1, newStatus);
                                    if (note == null) ps.setNull(2, java.sql.Types.VARCHAR); else ps.setString(2, note);
                                    ps.setString(3, adminUsername);
                                    ps.setInt(4, id);
                                    boolean changed = ps.executeUpdate() == 1;
                                    if (!changed) {
                                        result = "already_processed";
                                    } else if (isPriorityTop) {
                                        result = "approve".equals(action) ? "approved" : "rejected";
                                    } else {
                                        result = "approve".equals(action) ? "approved_override" : "rejected_override";
                                    }
                                }
                            }
                        }
                    }
                    conn.commit();
                } catch (Exception ex) {
                    try { conn.rollback(); } catch (SQLException ignored) { }
                    throw ex;
                } finally {
                    try { conn.setAutoCommit(true); } catch (SQLException ignored) { }
                }
            } finally {
                QueueLock.release(conn);
            }
        } catch (Exception ex) {
            getServletContext().log("Gagal memproses keputusan peminjaman.", ex);
            result = "error";
        }
        redirectToResult(request, response, result);
    }

    private void redirectToResult(HttpServletRequest request, HttpServletResponse response,
                                  String result) throws IOException {
        StringBuilder url = new StringBuilder("approval-result.jsp?result=")
                .append(URLEncoder.encode(result, StandardCharsets.UTF_8.name()));
        String[] keys = {"statusFilter", "roomFilter", "sortBy", "createdFrom", "createdTo", "usageFrom", "usageTo"};
        for (String key : keys) {
            String value = request.getParameter(key);
            if (value != null && !value.isEmpty()) {
                url.append('&').append(URLEncoder.encode(key, StandardCharsets.UTF_8.name()))
                   .append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8.name()));
            }
        }
        response.sendRedirect(url.toString());
    }
}
