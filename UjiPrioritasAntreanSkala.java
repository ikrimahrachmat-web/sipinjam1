
package service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class UjiPrioritasAntreanSkala {

    private static final int[] UKURAN_DATA = {
        100, 1000, 5000, 10000,
        100000, 1000000
    };

    // Brute Force hanya dijalankan sampai 10.000 data
    private static final int BATAS_BRUTE_FORCE = 10000;

    public static void main(String[] args) {

        System.out.println("==============================================");
        System.out.println(" PENGUJIAN PRIORITAS ANTREAN SIPINJAM");
        System.out.println("==============================================");

        for (int n : UKURAN_DATA) {

            List<PrioritasPeminjamanService.PengajuanAntrean>
                data = bangkitkanData(n);

            System.out.println("\nJumlah data: " + n);

            // Pengujian Brute Force
            if (n <= BATAS_BRUTE_FORCE) {

                long awalBF = System.nanoTime();

                var hasilBF =
                    PrioritasPeminjamanService.pilihTeratas(
                        data,
                        Algoritma.BRUTE_FORCE
                    );

                long waktuBF = System.nanoTime() - awalBF;

                System.out.println("Brute Force:");
                System.out.println("ID terpilih: "
                    + hasilBF.getIdTerpilih());
                System.out.println("Jumlah perbandingan: "
                    + hasilBF.getJumlahPerbandingan());
                System.out.println("Waktu: "
                    + waktuBF / 1_000_000.0 + " ms");

                // Pengujian Greedy
                long awalGreedy = System.nanoTime();

                var hasilGreedy =
                    PrioritasPeminjamanService.pilihTeratas(
                        data,
                        Algoritma.GREEDY
                    );

                long waktuGreedy = System.nanoTime() - awalGreedy;

                System.out.println("Greedy:");
                System.out.println("ID terpilih: "
                    + hasilGreedy.getIdTerpilih());
                System.out.println("Jumlah perbandingan: "
                    + hasilGreedy.getJumlahPerbandingan());
                System.out.println("Waktu: "
                    + waktuGreedy / 1_000_000.0 + " ms");

                boolean sama = hasilBF.getIdTerpilih()
                    .equals(hasilGreedy.getIdTerpilih());

                System.out.println("Hasil kedua algoritma sama: "
                    + sama);

                if (!sama) {
                    throw new IllegalStateException(
                        "Hasil prioritas kedua algoritma berbeda!"
                    );
                }

            } else {

                // Data besar hanya diuji menggunakan Greedy
                long awalGreedy = System.nanoTime();

                var hasilGreedy =
                    PrioritasPeminjamanService.pilihTeratas(
                        data,
                        Algoritma.GREEDY
                    );

                long waktuGreedy = System.nanoTime() - awalGreedy;

                System.out.println("Brute Force: Dilewati karena "
                    + "batas pengujian 10.000 data.");

                System.out.println("Greedy:");
                System.out.println("ID terpilih: "
                    + hasilGreedy.getIdTerpilih());
                System.out.println("Jumlah perbandingan: "
                    + hasilGreedy.getJumlahPerbandingan());
                System.out.println("Waktu: "
                    + waktuGreedy / 1_000_000.0 + " ms");
            }
        }

        System.out.println("\nPengujian prioritas antrean selesai.");
    }

    private static List<PrioritasPeminjamanService.PengajuanAntrean>
    bangkitkanData(int n) {

        List<PrioritasPeminjamanService.PengajuanAntrean>
            data = new ArrayList<>(n);

        LocalDateTime waktuAwal =
            LocalDateTime.of(2026, 1, 1, 8, 0);

        // Kandidat biasa dibuat terlebih dahulu
        for (int i = 1; i < n; i++) {

            data.add(
                new PrioritasPeminjamanService.PengajuanAntrean(
                    i,
                    false,
                    waktuAwal.plusSeconds(i)
                )
            );
        }

        // Kandidat prioritas tertinggi diletakkan terakhir
        data.add(
            new PrioritasPeminjamanService.PengajuanAntrean(
                n,
                true,
                waktuAwal
            )
        );

        return data;
    }
}