package service;

/**
 * Hasil eksekusi algoritma beserta metrik sederhana untuk perbandingan.
 */
public final class HasilPencarian<T> {
    private final T hasil;
    private final int jumlahData;
    private final int jumlahDiperiksa;
    private final long durasiNanos;
    private final Algoritma algoritma;

    public HasilPencarian(T hasil, int jumlahData, int jumlahDiperiksa,
            long durasiNanos, Algoritma algoritma) {
        this.hasil = hasil;
        this.jumlahData = jumlahData;
        this.jumlahDiperiksa = jumlahDiperiksa;
        this.durasiNanos = durasiNanos;
        this.algoritma = algoritma;
    }

    public T getHasil() {
        return hasil;
    }

    public int getJumlahData() {
        return jumlahData;
    }

    public int getJumlahDiperiksa() {
        return jumlahDiperiksa;
    }

    public long getDurasiNanos() {
        return durasiNanos;
    }

    public double getDurasiMillis() {
        return durasiNanos / 1_000_000.0;
    }

    public Algoritma getAlgoritma() {
        return algoritma;
    }
}