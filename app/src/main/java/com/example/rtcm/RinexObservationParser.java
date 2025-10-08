package com.example.rtcm;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

public class RinexObservationParser {

    public static class Observation {
        private String satelliteId;
        private double[] values; // 8 значений: C1, L1, D1, S1, C2, L2, D2, S2

        public Observation(String satelliteId, double[] values) {
            this.satelliteId = satelliteId;
            this.values = values;
        }

        public String getSatelliteId() {
            return satelliteId;
        }

        public double[] getValues() {
            return values;
        }

        public double getValue(int index) {
            if (index >= 0 && index < values.length) {
                return values[index];
            }
            return Double.NaN;
        }

        /**
         * Возвращает числовой PRN, извлечённый из satelliteId.
         * Примеры: "G12" -> 12, "R05" -> 5, "12" -> 12.
         * Если парсинг невозможен, возвращает -1.
         */
        public int getPrn() {
            if (satelliteId == null) return -1;
            // убираем все не-цифры и парсим оставшиеся цифры
            String digits = satelliteId.replaceAll("\\D+", "");
            if (digits.isEmpty()) return -1;
            try {
                return Integer.parseInt(digits);
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        /**
         * Возвращает символ системы (первый символ satelliteId) или '?' если отсутствует.
         * Пример: "G12" -> 'G'
         */
        public char getSystem() {
            if (satelliteId == null || satelliteId.isEmpty()) return '?';
            return satelliteId.charAt(0);
        }
    }

    public static class Epoch {
        private Calendar time;
        private List<Observation> observations;
        private String satelliteSystem; // Новое поле для указания системы

        // Конструктор для парсера (без системы)
        public Epoch(Calendar time) {
            this.time = time;
            this.observations = new ArrayList<>();
            this.satelliteSystem = "Mixed";
        }

        // Конструктор для группировки по системам
        public Epoch(Calendar time, List<Observation> observations, String satelliteSystem) {
            this.time = time;
            this.observations = new ArrayList<>(observations);
            this.satelliteSystem = satelliteSystem;
        }

        // Восстанавливаем метод addObservation!
        public void addObservation(Observation obs) {
            observations.add(obs);
        }

        // Геттеры
        public Calendar getTime() { return time; }
        public List<Observation> getObservations() { return observations; }
        public String getSatelliteSystem() { return satelliteSystem; }

        public long getTimeMillis() {
            return time.getTimeInMillis();
        }
    }

    public List<Epoch> parseRinexFile(String filename) throws IOException {
        List<Epoch> epochs = new ArrayList<>();
        Epoch currentEpoch = null;

        try (BufferedReader br = new BufferedReader(new FileReader(filename))) {
            String line;
            boolean headerEnd = false;

            while ((line = br.readLine()) != null) {
                if (!headerEnd) {
                    if (line.contains("END OF HEADER")) {
                        headerEnd = true;
                    }
                    continue;
                }

                // Строка эпохи
                if (line.startsWith(">")) {
                    currentEpoch = parseEpochHeader(line);
                    if (currentEpoch != null) {
                        epochs.add(currentEpoch);
                    }
                }
                // Строка наблюдений для спутника
                else if (currentEpoch != null && !line.trim().isEmpty()) {
                    Observation obs = parseObservationBlock(line, br);
                    if (obs != null) {
                        currentEpoch.addObservation(obs);
                    }
                }
            }
        }

        return epochs;
    }

    private Epoch parseEpochHeader(String line) {
        try {
            String[] parts = line.trim().split("\\s+");
            int year = Integer.parseInt(parts[1]);
            int month = Integer.parseInt(parts[2]);
            int day = Integer.parseInt(parts[3]);
            int hour = Integer.parseInt(parts[4]);
            int minute = Integer.parseInt(parts[5]);
            double seconds = Double.parseDouble(parts[6]);

            int second = (int) seconds;
            int milli = (int) ((seconds - second) * 1000);

            Calendar cal = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
            cal.set(year, month - 1, day, hour, minute, second);
            cal.set(Calendar.MILLISECOND, milli);

            // Используем правильный конструктор с Calendar
            return new Epoch(cal);
        } catch (Exception e) {
            System.err.println("Error parsing epoch header: " + line);
            return null;
        }
    }

    private Observation parseObservationBlock(String firstLine, BufferedReader br) throws IOException {
        try {
            if (firstLine.length() < 3) return null;

            String satelliteId = firstLine.substring(0, 3).trim();
            if (satelliteId.isEmpty()) return null;

            // Сбор строк, пока не соберём минимум 8 наблюдений
            StringBuilder block = new StringBuilder(firstLine);
            while (block.length() < 3 + 16 * 8) {
                String nextLine = br.readLine();
                if (nextLine == null || nextLine.trim().isEmpty()) break;
                block.append(nextLine);
            }

            double[] values = new double[8];
            for (int i = 0; i < 8; i++) {
                int start = 3 + i * 16;
                if (start >= block.length()) {
                    values[i] = Double.NaN;
                    continue;
                }
                int end = Math.min(start + 14, block.length());
                String valueStr = block.substring(start, end).trim();
                if (valueStr.isEmpty()) {
                    values[i] = Double.NaN;
                } else {
                    try {
                        values[i] = Double.parseDouble(valueStr);
                    } catch (NumberFormatException e) {
                        values[i] = Double.NaN;
                    }
                }
            }

            return new Observation(satelliteId, values);
        } catch (Exception e) {
            System.err.println("Error parsing observation block: " + firstLine);
            return null;
        }
    }

    // Пример использования
    public static void main(String[] args) {
        RinexObservationParser parser = new RinexObservationParser();

        try {
            List<Epoch> epochs = parser.parseRinexFile("test.txt");

            for (Epoch epoch : epochs) {
                System.out.println("Epoch (ms): " + epoch.getTimeMillis());
                for (Observation obs : epoch.getObservations()) {
                    double[] v = obs.getValues();
                    System.out.printf("  %s: ", obs.getSatelliteId());
                    for (int i = 0; i < v.length; i++) {
                        System.out.printf("%14.3f ", v[i]);
                    }
                    System.out.println();
                }
                System.out.println();
            }

            System.out.println("Total epochs: " + epochs.size());

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}