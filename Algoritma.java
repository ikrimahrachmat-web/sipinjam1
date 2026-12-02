package service;

/** Pilihan algoritma yang dapat digunakan oleh service aplikasi. */
public enum Algoritma {
    BRUTE_FORCE,
    GREEDY;

    public static Algoritma aktif() {
        String nilai = System.getProperty("sipinjamruang.algorithm", "GREEDY");
        try {
            return Algoritma.valueOf(nilai.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return GREEDY;
        }
    }
}
