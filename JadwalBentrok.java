package config;

import java.time.DayOfWeek;

/** Data jadwal kuliah tetap yang dipakai service deteksi bentrok. */
public final class JadwalBentrok {
    private JadwalBentrok() { }

    public static final class JadwalTetap {
        private final String idRuangan;
        private final String hari;
        private final java.time.LocalTime jamMulai;
        private final java.time.LocalTime jamSelesai;

        public JadwalTetap(String idRuangan, String hari,
                java.time.LocalTime jamMulai, java.time.LocalTime jamSelesai) {
            this.idRuangan = idRuangan;
            this.hari = hari;
            this.jamMulai = jamMulai;
            this.jamSelesai = jamSelesai;
        }

        public String getIdRuangan() { return idRuangan; }
        public String getHari() { return hari; }
        public java.time.LocalTime getJamMulai() { return jamMulai; }
        public java.time.LocalTime getJamSelesai() { return jamSelesai; }
    }

    public static String namaHari(DayOfWeek hari) {
        if (hari == null) return "";
        switch (hari) {
            case MONDAY: return "Senin";
            case TUESDAY: return "Selasa";
            case WEDNESDAY: return "Rabu";
            case THURSDAY: return "Kamis";
            case FRIDAY: return "Jumat";
            case SATURDAY: return "Sabtu";
            case SUNDAY: return "Minggu";
            default: throw new IllegalArgumentException("Hari tidak dikenal: " + hari);
        }
    }
}
