package com.example.rtcm;

import java.util.Calendar;

public class GpsTimeConverter {
    private static final long GPS_EPOCH_OFFSET = 315964800000L; // Разница между GPS и Unix epoch
    private static final long MILLIS_IN_WEEK = 7 * 24 * 60 * 60 * 1000L;

    public static GpsTime toGpsTime(Calendar calendar) {
        long unixMillis = calendar.getTimeInMillis();
        long gpsMillis = unixMillis - GPS_EPOCH_OFFSET;

        // Учет високосных секунд (упрощенно - нужно актуализировать)
        gpsMillis += getLeapSeconds(calendar) * 1000L;

        long gpsWeek = gpsMillis / MILLIS_IN_WEEK;
        long tow = gpsMillis % MILLIS_IN_WEEK;

        return new GpsTime((int) gpsWeek, (int) tow);
    }

    private static int getLeapSeconds(Calendar calendar) {
        // Упрощенная реализация - в реальности нужна актуальная таблица високосных секунд
        int year = calendar.get(Calendar.YEAR);
        if (year >= 2017) return 18;
        if (year >= 2015) return 17;
        if (year >= 2012) return 16;
        if (year >= 2009) return 15;
        if (year >= 2006) return 14;
        return 13;
    }

    public static class GpsTime {
        public final int week;
        public final int timeOfWeek; // milliseconds

        public GpsTime(int week, int timeOfWeek) {
            this.week = week;
            this.timeOfWeek = timeOfWeek;
        }
    }
}
