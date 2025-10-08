package com.example.rtcm;

import java.util.ArrayList;
import java.util.List;

public class SimpleRtcmValidator {

    public static ValidationResult validate(byte[] rtcmData) {
        ValidationResult result = new ValidationResult();

        // 1. Проверка префикса
        if (rtcmData[0] != (byte) 0xD3) {
            result.errors.add("Неверный префикс RTCM");
            return result;
        }

        // 2. Проверка длины (более детальная)
        if (rtcmData.length < 3) {
            result.errors.add("Сообщение слишком короткое для определения длины");
            return result;
        }

        int declaredLength = ((rtcmData[1] & 0x03) << 8) | (rtcmData[2] & 0xFF);
        int actualLength = rtcmData.length - 6; // минус 3 байта заголовка и 3 байта CRC

        result.declaredLength = declaredLength;
        result.actualLength = actualLength;

        if (actualLength != declaredLength) {
            result.errors.add(String.format("Несоответствие длины: заявлено %d, фактически %d",
                    declaredLength, actualLength));
        }

        // 3. Проверка CRC
        if (!checkCRC(rtcmData)) {
            result.errors.add("Ошибка CRC");
        }

        // 4. Определение типа сообщения
        if (rtcmData.length >= 5) {
            result.messageType = ((rtcmData[3] & 0xFF) << 4) | ((rtcmData[4] & 0xF0) >> 4);
            result.messageTypeName = getMessageTypeName(result.messageType);
        } else {
            result.errors.add("Сообщение слишком короткое для определения типа");
        }

        result.isValid = result.errors.isEmpty();

        return result;
    }

    private static String getMessageTypeName(int messageType) {
        switch (messageType) {
            case 1071: return "GPS MSM1";
            case 1072: return "GPS MSM2";
            case 1073: return "GPS MSM3";
            case 1074: return "GPS MSM4";
            case 1075: return "GPS MSM5";
            case 1076: return "GPS MSM6";
            case 1077: return "GPS MSM7";

            case 1081: return "GLONASS MSM1";
            case 1082: return "GLONASS MSM2";
            case 1083: return "GLONASS MSM3";
            case 1084: return "GLONASS MSM4";
            case 1085: return "GLONASS MSM5";
            case 1086: return "GLONASS MSM6";
            case 1087: return "GLONASS MSM7";

            case 1091: return "Galileo MSM1";
            case 1092: return "Galileo MSM2";
            case 1093: return "Galileo MSM3";
            case 1094: return "Galileo MSM4";
            case 1095: return "Galileo MSM5";
            case 1096: return "Galileo MSM6";
            case 1097: return "Galileo MSM7";

            case 1121: return "BeiDou MSM1";
            case 1122: return "BeiDou MSM2";
            case 1123: return "BeiDou MSM3";
            case 1124: return "BeiDou MSM4";
            case 1125: return "BeiDou MSM5";
            case 1126: return "BeiDou MSM6";
            case 1127: return "BeiDou MSM7";

            case 1111: return "QZSS MSM1";
            case 1112: return "QZSS MSM2";
            case 1113: return "QZSS MSM3";
            case 1114: return "QZSS MSM4";
            case 1115: return "QZSS MSM5";
            case 1116: return "QZSS MSM6";
            case 1117: return "QZSS MSM7";

            case 1001: return "L1-only GPS";
            case 1002: return "L1&L2 GPS";
            case 1003: return "L1 GLONASS";
            case 1004: return "L1&L2 GLONASS";
            case 1005: return "Station coordinates";
            case 1006: return "Station coordinates + height";

            default:
                if (messageType >= 1000 && messageType < 2000) {
                    return "RTCM " + messageType + " (Unknown)";
                } else {
                    return "Unknown (" + messageType + ")";
                }
        }
    }

    private static boolean checkCRC(byte[] data) {
        // Ваша реализация CRC24Q
        int crc = calculateCrc24q(data, data.length - 3);
        int receivedCrc = ((data[data.length-3] & 0xFF) << 16) |
                ((data[data.length-2] & 0xFF) << 8) |
                (data[data.length-1] & 0xFF);
        return crc == receivedCrc;
    }

    private static int calculateCrc24q(byte[] data, int length) {
        int crc = 0;
        for (int i = 0; i < length; i++) {
            crc ^= ((data[i] & 0xFF) << 16);
            for (int j = 0; j < 8; j++) {
                crc <<= 1;
                if ((crc & 0x1000000) != 0) crc ^= 0x1864CFB;
            }
            crc &= 0xFFFFFF;
        }
        return crc & 0xFFFFFF;
    }

    public static class ValidationResult {
        public boolean isValid = false;
        public int messageType = 0;
        public String messageTypeName = "Unknown";
        public int declaredLength = 0;
        public int actualLength = 0;
        public List<String> errors = new ArrayList<>();
    }
}
