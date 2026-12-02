
package service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public class UjiDeteksiBentrokSkala {

    private static final int[] UKURAN_DATA = {
        100, 1000, 10000, 100000, 1000000
    };

    public static void main(String[] args) {

        System.out.println("==============================================");
        System.out.println(" PENGUJIAN DETEKSI BENTROK RUANGAN SIPINJAM");
        System.out.println("==============================================");

        for (int n : UKURAN_DATA) {

            List<KonflikRuanganService.SlotWaktu> data =
                    bangkitkanData(n);

            LocalTime mulai = LocalTime.of(6, 0, 30);
            LocalTime selesai = LocalTime.of(6, 0, 31);

            // Pastikan data telah diurutkan berdasarkan jam mulai
            data.sort((a, b) ->
                a.getJamMulai().compareTo(b.getJamMulai())
            );

            // Brute Force
            long awalBF = System.nanoTime();

            HasilPencarian<List<KonflikRuanganService.SlotWaktu>>
                    hasilBF = KonflikRuanganService.cariBentrok(
                        data,
                        mulai,
                        selesai,
                        KonflikRuanganService.SlotWaktu::getJamMulai,
                        KonflikRuanganService.SlotWaktu::getJamSelesai,
                        Algoritma.BRUTE_FORCE
                    );

            long waktuBF = System.nanoTime() - awalBF;

            // Greedy
            long awalGreedy = System.nanoTime();

            HasilPencarian<List<KonflikRuanganService.SlotWaktu>>
                    hasilGreedy = KonflikRuanganService.cariBentrok(
                        data,
                        mulai,
                        selesai,
                        KonflikRuanganService.SlotWaktu::getJamMulai,
                        KonflikRuanganService.SlotWaktu::getJamSelesai,
                        Algoritma.GREEDY
                    );

            long waktuGreedy = System.nanoTime() - awalGreedy;

            boolean hasilSama =
                ambilID(hasilBF.getHasil()).equals(
                    ambilID(hasilGreedy.getHasil())
                );

            System.out.println("\nJumlah data: " + n);

            System.out.println("Brute Force:");
            System.out.println("Jumlah diperiksa: "
                + hasilBF.getJumlahDiperiksa());
            System.out.println("Jumlah bentrok ditemukan: "
                + hasilBF.getHasil().size());
            System.out.println("Waktu: "
                + waktuBF / 1_000_000.0 + " ms");

            System.out.println("Greedy:");
            System.out.println("Jumlah diperiksa: "
                + hasilGreedy.getJumlahDiperiksa());
            System.out.println("Jumlah bentrok ditemukan: "
                + hasilGreedy.getHasil().size());
            System.out.println("Waktu: "
                + waktuGreedy / 1_000_000.0 + " ms");

            System.out.println("Hasil kedua algoritma sama: "
                + hasilSama);

            if (!hasilSama) {
                throw new IllegalStateException(
                    "Hasil kedua algoritma berbeda!"
                );
            }
        }

        System.out.println("\nPengujian deteksi bentrok selesai.");
    }

    private static List<KonflikRuanganService.SlotWaktu>
    bangkitkanData(int n) {

        List<KonflikRuanganService.SlotWaktu> data =
                new ArrayList<>(n);

        LocalTime awal = LocalTime.of(6, 0);

        for (int i = 0; i < n; i++) {

            LocalTime mulai =
                awal.plusNanos(i * 50_000_000L);

            LocalTime selesai =
                mulai.plusNanos(25_000_000L);

            data.add(
                new KonflikRuanganService.SlotWaktu(
                    i + 1,
                    "Slot " + (i + 1),
                    mulai,
                    selesai
                )
            );
        }

        return data;
    }

    private static List<Integer> ambilID(
        List<KonflikRuanganService.SlotWaktu> data) {

        List<Integer> hasil = new ArrayList<>();

        for (var slot : data) {
            hasil.add(slot.getId());
        }

        return hasil;
    }
}
