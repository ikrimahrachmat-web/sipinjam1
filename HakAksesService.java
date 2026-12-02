package service;

/** Aturan akses berdasarkan peran pengguna SIPINJAM. */
public final class HakAksesService {
    private HakAksesService() { }

    public enum Peran {
        MAHASISWA,
        DOSEN,
        ADMIN
    }

    public enum Aksi {
        AJUKAN_PEMINJAMAN,
        LIHAT_STATUS,
        SETUJUI_PEMINJAMAN,
        TOLAK_PEMINJAMAN,
        KELOLA_JADWAL_KULIAH
    }

    public static boolean boleh(Peran peran, Aksi aksi) {
        if (peran == null || aksi == null) return false;
        switch (peran) {
            case MAHASISWA:
            case DOSEN:
                return aksi == Aksi.AJUKAN_PEMINJAMAN || aksi == Aksi.LIHAT_STATUS;
            case ADMIN:
                return aksi == Aksi.LIHAT_STATUS
                        || aksi == Aksi.SETUJUI_PEMINJAMAN
                        || aksi == Aksi.TOLAK_PEMINJAMAN
                        || aksi == Aksi.KELOLA_JADWAL_KULIAH;
            default:
                return false;
        }
    }
}
