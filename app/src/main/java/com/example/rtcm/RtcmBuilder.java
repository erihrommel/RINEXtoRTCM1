package com.example.rtcm;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Простейший тестовый генератор RTCM-like сообщений.
 *
 * WARNING: это тестовый формат, он НЕ полностью совместим с официальным RTCM/MSM7.
 * Используется для проверки pipeline: парсинг -> RTCM-пакет -> лог/файл.
 *
 * Формат payload (упрощённый):
 * - 2 bytes : message number (1077)
 * - 2 bytes : referenceStationId
 * - 8 bytes : epochMillis (long)
 * - 1 byte  : satCount
 * - for each satellite:
 *     - 1 byte  : PRN
 *     - 4 bytes : pseudorange (float)
 *     - 4 bytes : carrierPhase (float)
 *     - 4 bytes : doppler (float)
 *     - 2 bytes : snr (unsigned short)
 */

public class RtcmBuilder {
    private static final int CRC24Q_POLY = 0x1864CFB;
    private static final int CRC24Q_INIT = 0;

    public static byte[] buildMSM7(RinexObservationParser.Epoch epoch, String system) {
        BitWriter writer = new BitWriter();

        // Определяем тип сообщения по системе
        int messageType = getMessageType(system, 7); // MSM7

        // Заголовок сообщения
        writeMessageHeader(writer, messageType, epoch);

        // Данные MSM
        writeMSM7Data(writer, epoch, system);

        // Собираем полное сообщение
        return buildRtcmFrame(writer.toByteArray(), messageType);
    }

    private static int getMessageType(String system, int msmType) {
        switch (system) {
            case "GPS": return 1070 + msmType;    // 1077
            case "GLONASS": return 1080 + msmType; // 1087
            case "Galileo": return 1090 + msmType; // 1097
            case "BeiDou": return 1120 + msmType;  // 1127
            case "QZSS": return 1110 + msmType;    // 1117
            default: return 1077; // GPS по умолчанию
        }
    }

    private static void writeMessageHeader(BitWriter writer, int messageType, RinexObservationParser.Epoch epoch) {
        // Номер сообщения (12 бит)
        writer.writeBits(messageType, 12);

        // ID станции (12 бит)
        writer.writeBits(0, 12); // 0 - анонимная станция

        // GPS время (30 бит)
        GpsTimeConverter.GpsTime gpsTime = GpsTimeConverter.toGpsTime(epoch.getTime());
        int tow = gpsTime.timeOfWeek / 1000; // секунды
        writer.writeBits(tow, 30);

        // Флаги (1 бит)
        writer.writeBits(0, 1); // multiple message flag

        // Резерв (3 бита)
        writer.writeBits(0, 3);

        // Маска спутников (1 бит) - 1 = передаем маску
        writer.writeBits(1, 1);

        // Маска сигналов (1 бит) - 1 = передаем маску
        writer.writeBits(1, 1);

        // Количество спутников (6 бит)
        int satCount = epoch.getObservations().size();
        writer.writeBits(satCount, 6);

        // Количество сигналов (5 бит)
        int sigCount = 2; // L1 и L5
        writer.writeBits(sigCount, 5);

        // Маска ячеек (1 бит) - 1 = передаем маску ячеек
        writer.writeBits(1, 1);

        // Резерв (1 бит)
        writer.writeBits(0, 1);
    }

    private static void writeMSM7Data(BitWriter writer, RinexObservationParser.Epoch epoch, String system) {
        List<RinexObservationParser.Observation> observations = epoch.getObservations();

        // 1. Маска спутников (64 бита)
        long satelliteMask = buildSatelliteMask(observations, system);
        writer.writeBits(satelliteMask, 64);

        // 2. Маска сигналов (32 бита)
        long signalMask = buildSignalMask(system);
        writer.writeBits(signalMask, 32);

        // 3. Маска ячеек (satCount * sigCount бит)
        writeCellMask(writer, observations, 2); // 2 сигнала

        // 4. Данные измерений для каждой ячейки
        for (RinexObservationParser.Observation obs : observations) {
            writeSatelliteData(writer, obs, 2); // для 2 сигналов
        }
    }

    private static long buildSatelliteMask(List<RinexObservationParser.Observation> observations, String system) {
        long mask = 0;
        for (RinexObservationParser.Observation obs : observations) {
            int prn = obs.getPrn();
            if (prn > 0 && prn <= 64) {
                mask |= (1L << (prn - 1));
            }
        }
        return mask;
    }

    private static long buildSignalMask(String system) {
        // Для GPS: L1C/A=1, L5=9
        long mask = 0;
        mask |= (1L << 0);  // L1 - signal ID 1
        mask |= (1L << 8);  // L5 - signal ID 9
        return mask;
    }

    private static void writeCellMask(BitWriter writer, List<RinexObservationParser.Observation> observations, int sigCount) {
        // Упрощенно: все ячейки заполнены
        for (int i = 0; i < observations.size() * sigCount; i++) {
            writer.writeBits(1, 1); // все ячейки активны
        }
    }

    private static void writeSatelliteData(BitWriter writer, RinexObservationParser.Observation obs, int sigCount) {
        double[] values = obs.getValues();

        // Для каждого сигнала (L1 и L5)
        for (int sig = 0; sig < sigCount; sig++) {
            // Индексы в массиве values:
            // L1: [0]C1, [1]L1, [2]D1, [3]S1
            // L5: [4]C5, [5]L5, [6]D5, [7]S5
            int baseIndex = sig * 4;

            double pseudorange = values[baseIndex];     // C1 или C5
            double carrierPhase = values[baseIndex + 1]; // L1 или L5
            double doppler = values[baseIndex + 2];     // D1 или D5
            double snr = values[baseIndex + 3];         // S1 или S5

            // Псевдодальность (38 бит)
            writePseudorange(writer, pseudorange);

            // Фаза несущей (32 бита)
            writeCarrierPhase(writer, carrierPhase);

            // Допплер (18 бит)
            writeDoppler(writer, doppler);

            // SNR (10 бит)
            writeSNR(writer, snr);
        }
    }

    private static void writePseudorange(BitWriter writer, double pseudorange) {
        if (Double.isNaN(pseudorange)) {
            writer.writeBits(0, 38);
            return;
        }

        // Масштабирование: 2^-30 м
        long value = (long) (pseudorange * (1L << 30));
        writer.writeBits(value, 38);
    }

    private static void writeCarrierPhase(BitWriter writer, double carrierPhase) {
        if (Double.isNaN(carrierPhase)) {
            writer.writeBits(0, 32);
            return;
        }

        // Масштабирование: 2^-30 циклов
        long value = (long) (carrierPhase * (1L << 30));
        writer.writeBits(value, 32);
    }

    private static void writeDoppler(BitWriter writer, double doppler) {
        if (Double.isNaN(doppler)) {
            writer.writeBits(0, 18);
            return;
        }

        // Масштабирование: 0.0001 Гц
        long value = (long) (doppler / 0.0001);
        writer.writeSignedBits(value, 18);
    }

    private static void writeSNR(BitWriter writer, double snr) {
        if (Double.isNaN(snr)) {
            writer.writeBits(0, 10);
            return;
        }

        // Масштабирование: 0.25 дБ-Гц
        long value = (long) (snr / 0.25);
        writer.writeBits(value, 10);
    }

    private static byte[] buildRtcmFrame(byte[] payload, int messageType) {
        int length = payload.length;

        ByteBuffer frame = ByteBuffer.allocate(3 + length + 3);
        frame.order(ByteOrder.BIG_ENDIAN);

        // Заголовок RTCM
        frame.put((byte) 0xD3);
        frame.put((byte) ((length >> 8) & 0x03));
        frame.put((byte) (length & 0xFF));

        // Полезная нагрузка
        frame.put(payload);

        // CRC
        byte[] dataForCrc = new byte[3 + length];
        System.arraycopy(frame.array(), 0, dataForCrc, 0, 3 + length);
        int crc = crc24q(dataForCrc);

        frame.put((byte) ((crc >> 16) & 0xFF));
        frame.put((byte) ((crc >> 8) & 0xFF));
        frame.put((byte) (crc & 0xFF));

        return frame.array();
    }

    private static int crc24q(byte[] data) {
        int crc = CRC24Q_INIT;
        for (byte b : data) {
            crc ^= ((b & 0xFF) << 16);
            for (int i = 0; i < 8; i++) {
                crc <<= 1;
                if ((crc & 0x1000000) != 0) crc ^= CRC24Q_POLY;
            }
            crc &= 0xFFFFFF;
        }
        return crc & 0xFFFFFF;
    }
}
