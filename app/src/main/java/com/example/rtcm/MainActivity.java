package com.example.rtcm;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.text.method.ScrollingMovementMethod;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.orekit.data.DataProvidersManager;
import org.orekit.data.DirectoryCrawler;

public class MainActivity extends AppCompatActivity {

        private Button Parse;
        private Button RTCM;
        private Button Valid;
        private TextView Declaration;
    private static final int PICK_FILE_REQUEST = 1;
    private List<RinexObservationParser.Epoch> epochs; // сюда сохраним результат парсинга

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Инициализация UI элементов
        Parse = findViewById(R.id.button);
        Declaration = findViewById(R.id.textView);
        RTCM = findViewById(R.id.button2);
        Valid = findViewById(R.id.button3);

        Declaration.setMovementMethod(new ScrollingMovementMethod());
        Declaration.setTextIsSelectable(true);
        Parse.setOnClickListener(v -> ChooseFileAndParse());
        RTCM.setOnClickListener(v -> BuildRTCM());
        Valid.setOnClickListener(v -> testAndValidateRtcm());

    }


    public void ChooseFileAndParse() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*"); // можно указать "application/octet-stream"
        startActivityForResult(intent, PICK_FILE_REQUEST);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Log.d("RINEX", "onActivityResult вызван");

        if (requestCode == PICK_FILE_REQUEST && resultCode == RESULT_OK) {
            Uri uri = data.getData();
            try {
                // сконвертируем Uri в File (через cache-копию)
                File tempFile = new File(getCacheDir(), "test.obs");
                try (InputStream in = getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(tempFile)) {
                    byte[] buffer = new byte[4096];
                    int len;
                    while ((len = in.read(buffer)) > 0) {
                        out.write(buffer, 0, len);
                    }
                }

                if (uri == null) Log.d("RINEX", "Uri равен null");
                else Log.d("RINEX", "Uri: " + uri.toString());

                // Вызов нового парсера
                RinexObservationParser parser = new RinexObservationParser();
                epochs = parser.parseRinexFile(tempFile.getAbsolutePath());

                // Вывод первых 3 эпох в логи
                for (int i = 0; i < Math.min(3, epochs.size()); i++) {
                    RinexObservationParser.Epoch epoch = epochs.get(i);

                    // время в миллисекундах → в читаемую дату
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
                    sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    String formattedTime = sdf.format(new java.util.Date(epoch.getTimeMillis()));

                    Log.d("RINEX", "Эпоха: " + formattedTime);

                    for (RinexObservationParser.Observation obs : epoch.getObservations()) {
                        double[] v = obs.getValues();
                        Log.d("RINEX",
                                obs.getSatelliteId() +
                                        " C1=" + v[0] +
                                        " L1=" + v[1] +
                                        " D1=" + v[2] +
                                        " S1=" + v[3] +
                                        " C2=" + v[4] +
                                        " L2=" + v[5] +
                                        " D2=" + v[6] +
                                        " S2=" + v[7]);
                    }
                }

                // Всего эпох
                Log.d("RINEX", "Total epochs: " + epochs.size());

            } catch (Exception e) {
                Log.e("RINEX", "Ошибка при парсинге RINEX", e);
                if (Declaration != null) {
                    Declaration.setText("Ошибка: " + e.getMessage());
                }
            }
        }
    }

    // Вспомогательный метод для имени файла


    public void BuildRTCM() {
        if (epochs == null || epochs.isEmpty()) {
            Log.e("RTCM_TEST", "Нет данных для построения RTCM");
            return;
        }

        try {
            File outFile = new File(getCacheDir(), "standard_rtcm.bin");
            FileOutputStream fos = new FileOutputStream(outFile);

            int totalMessages = 0;
            int totalBytes = 0;

            for (int i = 0; i < epochs.size(); i++) {
                RinexObservationParser.Epoch epoch = epochs.get(i);

                // Группируем по системам
                Map<String, List<RinexObservationParser.Observation>> bySystem =
                        groupObservationsBySystem(epoch.getObservations());

                for (Map.Entry<String, List<RinexObservationParser.Observation>> entry : bySystem.entrySet()) {
                    String system = entry.getKey();
                    List<RinexObservationParser.Observation> systemObs = entry.getValue();

                    if (!systemObs.isEmpty()) {
                        RinexObservationParser.Epoch systemEpoch = new RinexObservationParser.Epoch(
                                epoch.getTime(), systemObs, system
                        );

                        // Генерация стандартного RTCM
                        byte[] rtcm = RtcmBuilder.buildMSM7(systemEpoch, system);

                        if (rtcm != null && rtcm.length > 0) {
                            fos.write(rtcm);
                            totalMessages++;
                            totalBytes += rtcm.length;

                            Log.d("RTCM_TEST", String.format(
                                    "Эпоха %d, система %s: %d спутников -> %d байт",
                                    i, system, systemObs.size(), rtcm.length
                            ));
                        }
                    }
                }
            }

            fos.close();

            Log.d("RTCM_TEST", "Создано стандартных RTCM сообщений: " + totalMessages);
            Log.d("RTCM_TEST", "Общий размер: " + totalBytes + " байт");
            Log.d("RTCM_TEST", "Файл: " + outFile.getAbsolutePath());

        } catch (Exception e) {
            Log.e("RTCM_TEST", "Ошибка построения RTCM", e);
        }
    }

    private Map<String, List<RinexObservationParser.Observation>> groupObservationsBySystem(
            List<RinexObservationParser.Observation> observations) {

        Map<String, List<RinexObservationParser.Observation>> result = new HashMap<>();

        for (RinexObservationParser.Observation obs : observations) {
            String system = getSatelliteSystem(obs.getSatelliteId());
            if (!result.containsKey(system)) {
                result.put(system, new ArrayList<>());
            }
            result.get(system).add(obs);
        }

        return result;
    }

    private String getSatelliteSystem(String satelliteId) {
        if (satelliteId == null || satelliteId.length() < 1) return "U";

        char systemChar = satelliteId.charAt(0);
        switch (systemChar) {
            case 'G': return "GPS";
            case 'R': return "GLONASS";
            case 'E': return "Galileo";
            case 'C': return "BeiDou";
            case 'J': return "QZSS";
            case 'I': return "IRNSS";
            case 'S': return "SBAS";
            default: return "U";
        }
    }

    public void testAndValidateRtcm() {
        try {
            File rtcmFile = new File(getCacheDir(), "standard_rtcm.bin");
            if (!rtcmFile.exists()) {
                Declaration.setText("Сначала создайте RTCM файл (кнопка Build RTCM)");
                return;
            }

            byte[] allData = readFile(rtcmFile);

            StringBuilder message = new StringBuilder();
            message.append("📊 Анализ RTCM файла:\n");
            message.append("Общий размер файла: ").append(allData.length).append(" байт\n\n");

            // Разбиваем на отдельные RTCM сообщения
            List<byte[]> rtcmMessages = splitRtcmMessages(allData);
            message.append("Найдено сообщений: ").append(rtcmMessages.size()).append("\n\n");

            int validCount = 0;
            int invalidCount = 0;

            // Проверяем первые 5 сообщений (для примера)
            for (int i = 0; i < Math.min(5, rtcmMessages.size()); i++) {
                byte[] rtcmData = rtcmMessages.get(i);
                SimpleRtcmValidator.ValidationResult result = SimpleRtcmValidator.validate(rtcmData);

                message.append("Сообщение ").append(i + 1).append(":\n");
                message.append("  Размер: ").append(rtcmData.length).append(" байт\n");
                message.append("  Тип: ").append(result.messageTypeName).append("\n");

                if (result.isValid) {
                    message.append("  ✅ Валидно\n");
                    validCount++;
                } else {
                    message.append("  ❌ Ошибки: ").append(String.join(", ", result.errors)).append("\n");
                    invalidCount++;
                }
                message.append("\n");
            }

            message.append("Итого: ").append(validCount).append(" валидных, ")
                    .append(invalidCount).append(" невалидных из ").append(rtcmMessages.size()).append(" сообщений");

            Declaration.setText(message.toString());
            Log.d("RTCM_TEST", message.toString());

        } catch (Exception e) {
            String error = "Ошибка тестирования: " + e.getMessage();
            Declaration.setText(error);
            Log.e("RTCM_TEST", error, e);
        }
    }

    /**
     * Разбивает байтовый массив на отдельные RTCM сообщения
     */
    private List<byte[]> splitRtcmMessages(byte[] allData) {
        List<byte[]> messages = new ArrayList<>();
        int position = 0;

        while (position < allData.length) {
            // Ищем начало сообщения (0xD3)
            while (position < allData.length && allData[position] != (byte) 0xD3) {
                position++;
            }

            if (position >= allData.length - 5) break;

            // Извлекаем длину из заголовка
            int declaredLength = ((allData[position + 1] & 0x03) << 8) | (allData[position + 2] & 0xFF);
            int messageLength = declaredLength + 6; // +3 байта заголовка +3 байта CRC

            // Проверяем, что сообщение полностью помещается в данные
            if (position + messageLength <= allData.length) {
                byte[] message = Arrays.copyOfRange(allData, position, position + messageLength);
                messages.add(message);
                position += messageLength;
            } else {
                // Сообщение неполное, пропускаем
                position++;
            }
        }

        return messages;
    }

    private void analyzeRtcmStructure(byte[] rtcmData) {
        StringBuilder analysis = new StringBuilder("\n\n🔍 Детальный анализ структуры:\n");

        analysis.append("Полный размер: ").append(rtcmData.length).append(" байт\n");

        // Заголовок
        analysis.append("Заголовок: ");
        for (int i = 0; i < Math.min(3, rtcmData.length); i++) {
            analysis.append(String.format("%02X ", rtcmData[i]));
        }
        analysis.append("\n");

        // Длина из заголовка
        int declaredLength = ((rtcmData[1] & 0x03) << 8) | (rtcmData[2] & 0xFF);
        analysis.append("Длина из заголовка: ").append(declaredLength).append(" байт\n");

        // Тип сообщения
        if (rtcmData.length >= 5) {
            int messageType = ((rtcmData[3] & 0xFF) << 4) | ((rtcmData[4] & 0xF0) >> 4);
            analysis.append("Тип сообщения: ").append(messageType).append(" (").append(getMessageTypeName(messageType)).append(")\n");
        }

        // Первые 20 байт payload
        analysis.append("Payload (первые 20 байт): ");
        int payloadStart = 3;
        int payloadEnd = Math.min(payloadStart + 20, rtcmData.length - 3);
        for (int i = payloadStart; i < payloadEnd; i++) {
            analysis.append(String.format("%02X ", rtcmData[i]));
            if ((i - payloadStart + 1) % 8 == 0) analysis.append(" ");
        }
        analysis.append("\n");

        // CRC
        if (rtcmData.length >= 6) {
            analysis.append("CRC: ");
            for (int i = rtcmData.length - 3; i < rtcmData.length; i++) {
                analysis.append(String.format("%02X ", rtcmData[i]));
            }
            analysis.append("\n");
        }

        Log.d("RTCM_ANALYSIS", analysis.toString());

        // Добавляем анализ к основному сообщению
        String currentText = Declaration.getText().toString();
        Declaration.setText(currentText + analysis.toString());
    }

    private String getMessageTypeName(int messageType) {
        // Упрощенная версия для быстрого отображения
        switch (messageType) {
            case 1077: return "GPS MSM7";
            case 1087: return "GLONASS MSM7";
            case 1097: return "Galileo MSM7";
            case 1127: return "BeiDou MSM7";
            default: return "Unknown (" + messageType + ")";
        }
    }

    private byte[] readFile(File file) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        byte[] data = new byte[(int) file.length()];
        fis.read(data);
        fis.close();
        return data;
    }

}
