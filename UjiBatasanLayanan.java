package service;

import config.JadwalBentrok;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Uji batasan bisnis yang dapat diverifikasi tanpa menjalankan web atau database. */
public final class UjiBatasanLayanan {
    private UjiBatasanLayanan() { }

    public static void main(String[] args) {
        ujiValidasiBentrok();
        ujiJadwalResmi();
        ujiHakAkses();
        System.out.println("Batasan UI responsif: perlu diverifikasi langsung di browser.");
    }

    private static void ujiValidasiBentrok() {
        List<KonflikRuanganService.SlotWaktu> slots = Arrays.asList(
                slot(1, "08:00", "09:00"),
                slot(2, "09:00", "10:00"),
                slot(3, "10:00", "11:00"));
        List<Integer> bruteForce = cariIdBentrok(slots, Algoritma.BRUTE_FORCE);
        List<Integer> greedy = cariIdBentrok(slots, Algoritma.GREEDY);
        if (!bruteForce.equals(greedy) || !bruteForce.equals(Arrays.asList(1, 2))) {
            throw new IllegalStateException("Validasi bentrok tidak konsisten.");
        }
        System.out.println("Batasan 1, algoritma validasi bentrok (data sintetis): LULUS");
    }

    private static void ujiJadwalResmi() {
        LocalDate tanggal = LocalDate.of(2026, 12, 7);
        List<JadwalBentrok.JadwalTetap> jadwalResmi = Arrays.asList(
                new JadwalBentrok.JadwalTetap("LAB-1", "Senin",
                        LocalTime.of(8, 0), LocalTime.of(9, 0)));
        var bentrok = KonflikRuanganService.cariBentrokJadwalTetap(
                jadwalResmi, "LAB-1", Date.valueOf(tanggal),
                Time.valueOf("08:30:00"), Time.valueOf("09:30:00"), Algoritma.BRUTE_FORCE);
        var tidakBentrok = KonflikRuanganService.cariBentrokJadwalTetap(
                jadwalResmi, "LAB-1", Date.valueOf(tanggal),
                Time.valueOf("09:00:00"), Time.valueOf("10:00:00"), Algoritma.GREEDY);
        if (bentrok.getHasil().isEmpty() || !tidakBentrok.getHasil().isEmpty()) {
            throw new IllegalStateException("Pemeriksaan jadwal kuliah resmi gagal.");
        }
        System.out.println("Batasan 2, deteksi jadwal kuliah contoh (data sintetis): LULUS");
    }

    private static void ujiHakAkses() {
        require(HakAksesService.boleh(HakAksesService.Peran.MAHASISWA,
                HakAksesService.Aksi.AJUKAN_PEMINJAMAN));
        require(HakAksesService.boleh(HakAksesService.Peran.MAHASISWA,
                HakAksesService.Aksi.LIHAT_STATUS));
        require(!HakAksesService.boleh(HakAksesService.Peran.MAHASISWA,
                HakAksesService.Aksi.SETUJUI_PEMINJAMAN));
        require(!HakAksesService.boleh(HakAksesService.Peran.MAHASISWA,
                HakAksesService.Aksi.KELOLA_JADWAL_KULIAH));
        require(HakAksesService.boleh(HakAksesService.Peran.ADMIN,
                HakAksesService.Aksi.SETUJUI_PEMINJAMAN));
        require(HakAksesService.boleh(HakAksesService.Peran.ADMIN,
                HakAksesService.Aksi.TOLAK_PEMINJAMAN));
        require(HakAksesService.boleh(HakAksesService.Peran.ADMIN,
                HakAksesService.Aksi.KELOLA_JADWAL_KULIAH));
        System.out.println("Batasan 4, aturan hak akses pada service: LULUS");
    }

    private static KonflikRuanganService.SlotWaktu slot(int id, String mulai, String selesai) {
        return new KonflikRuanganService.SlotWaktu(id, "Slot " + id,
                LocalTime.parse(mulai), LocalTime.parse(selesai));
    }

    private static List<Integer> cariIdBentrok(
            List<KonflikRuanganService.SlotWaktu> slots, Algoritma algoritma) {
        var hasil = KonflikRuanganService.cariBentrok(slots,
                LocalTime.of(8, 30), LocalTime.of(9, 30),
                KonflikRuanganService.SlotWaktu::getJamMulai,
                KonflikRuanganService.SlotWaktu::getJamSelesai, algoritma);
        List<Integer> ids = new ArrayList<>();
        for (KonflikRuanganService.SlotWaktu item : hasil.getHasil()) {
            ids.add(item.getId());
        }
        return ids;
    }

    private static void require(boolean kondisi) {
        if (!kondisi) throw new IllegalStateException("Uji hak akses gagal.");
    }
}
