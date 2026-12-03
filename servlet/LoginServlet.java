package servlet;

import config.Koneksi;
import model.Admin;
import model.Mahasiswa;
import java.io.IOException;
import java.net.URLEncoder;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

@WebServlet(name = "LoginServlet", urlPatterns = {"/LoginServlet"})
public class LoginServlet extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        
        String userType = request.getParameter("user_type");
        HttpSession session = request.getSession();

        try (Connection conn = Koneksi.getConnection()) {
            if (conn == null) {
                response.sendRedirect("login-" + userType + ".jsp?status=error&message=" + URLEncoder.encode("Koneksi Database Gagal!", "UTF-8"));
                return;
            }

            if ("admin".equals(userType)) {
                // LOGIN ADMIN
                String username = request.getParameter("username");
                String pass = request.getParameter("password");

                String sql = "SELECT * FROM ADMIN WHERE username = ? AND password = ?";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, username);
                    ps.setString(2, pass);
                    ResultSet rs = ps.executeQuery();

                    if (rs.next()) {
                        // Admin adalah subclass Pengguna; objek disimpan di session.
                        Admin akunAdmin = new Admin(rs.getInt("id_admin"), rs.getString("username"));
                        session.setAttribute("pengguna", akunAdmin);
                        // Atribut lama dipertahankan agar dashboard tetap kompatibel.
                        session.setAttribute("admin", akunAdmin.getUsername());
                        response.sendRedirect("dashboard-admin.jsp");
                    } else {
                        response.sendRedirect("login-admin.jsp?status=error&message=" + URLEncoder.encode("Username atau Password Admin salah!", "UTF-8"));
                    }
                }
            } else {
                // LOGIN MAHASISWA
                String nim = request.getParameter("nim");
                String pass = request.getParameter("password");

                String sql = "SELECT * FROM MAHASISWA WHERE nim = ? AND password = ?";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, nim);
                    ps.setString(2, pass);
                    ResultSet rs = ps.executeQuery();

                    if (rs.next()) {
                        // Mahasiswa mewarisi identitas umum dari kelas Pengguna.
                        Mahasiswa akunMahasiswa = new Mahasiswa(
                                rs.getInt("id_mahasiswa"),
                                rs.getString("nim"),
                                rs.getString("nama"),
                                null, // Password tidak disimpan ke objek session setelah autentikasi.
                                rs.getInt("id_kelas"));
                        session.setAttribute("pengguna", akunMahasiswa);
                        // Atribut lama dipertahankan agar JSP yang ada tetap kompatibel.
                        session.setAttribute("id_mahasiswa", akunMahasiswa.getIdMahasiswa());
                        session.setAttribute("nim", akunMahasiswa.getNim());
                        session.setAttribute("nama", akunMahasiswa.getNama());
                        response.sendRedirect("dashboard-mahasiswa.jsp");
                    } else {
                        response.sendRedirect("login-mahasiswa.jsp?status=error&message=" + URLEncoder.encode("NIM atau Password Mahasiswa salah!", "UTF-8"));
                    }
                }
            }
        } catch (Exception e) {
            String target = ("admin".equals(userType)) ? "login-admin.jsp" : "login-mahasiswa.jsp";
            response.sendRedirect(target + "?status=error&message=" + URLEncoder.encode("Error: " + e.getMessage(), "UTF-8"));
        }
    }
}