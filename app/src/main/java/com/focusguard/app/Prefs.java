package com.focusguard.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Prefs {
    static final int MONTHLY_EARLY_UNLOCK_LIMIT = PolicyRules.MONTHLY_UNLOCK_LIMIT;
    private static final String FILE = "focus_guard_preferences";
    private static final String KEY_SESSION_END = "session_end";
    private static final String KEY_SESSION_START = "session_start";
    private static final String KEY_SESSION_LABEL = "session_label";
    private static final String KEY_UNLOCK_MONTH = "unlock_month";
    private static final String KEY_UNLOCK_USED = "unlock_used";
    private static final String KEY_LIMITS = "limits";
    private static final String KEY_RESET_MINUTE = "limit_reset_minute";
    private static final String KEY_BLOCKED_CYCLES = "blocked_cycles";

    private Prefs() {}

    static final class AppLimit {
        final String packageName;
        final String label;
        final int minutes;

        AppLimit(String packageName, String label, int minutes) {
            this.packageName = packageName;
            this.label = label;
            this.minutes = minutes;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static synchronized void startSession(Context context, long durationMillis, String label) {
        long now = System.currentTimeMillis();
        prefs(context).edit()
                .putLong(KEY_SESSION_START, now)
                .putLong(KEY_SESSION_END, now + durationMillis)
                .putString(KEY_SESSION_LABEL, label == null ? "" : label.trim())
                .apply();
    }

    static synchronized void endSession(Context context) {
        prefs(context).edit()
                .remove(KEY_SESSION_START)
                .remove(KEY_SESSION_END)
                .remove(KEY_SESSION_LABEL)
                .apply();
    }

    static boolean isSessionActive(Context context) {
        long end = getSessionEnd(context);
        if (end <= System.currentTimeMillis()) {
            if (end > 0) endSession(context);
            return false;
        }
        return true;
    }

    static long getSessionEnd(Context context) {
        return prefs(context).getLong(KEY_SESSION_END, 0L);
    }

    static long getSessionStart(Context context) {
        return prefs(context).getLong(KEY_SESSION_START, 0L);
    }

    static String getSessionLabel(Context context) {
        return prefs(context).getString(KEY_SESSION_LABEL, "");
    }

    static synchronized int getUnlocksUsed(Context context) {
        SharedPreferences preferences = prefs(context);
        String currentMonth = monthKey();
        String recordedMonth = preferences.getString(KEY_UNLOCK_MONTH, "");
        if (!currentMonth.equals(recordedMonth)) {
            preferences.edit().putString(KEY_UNLOCK_MONTH, currentMonth).putInt(KEY_UNLOCK_USED, 0).apply();
            return 0;
        }
        return Math.max(0, Math.min(MONTHLY_EARLY_UNLOCK_LIMIT,
                preferences.getInt(KEY_UNLOCK_USED, 0)));
    }

    static int getUnlocksRemaining(Context context) {
        return MONTHLY_EARLY_UNLOCK_LIMIT - getUnlocksUsed(context);
    }

    static synchronized boolean consumeEarlyUnlock(Context context) {
        int used = getUnlocksUsed(context);
        if (!PolicyRules.canConsumeEarlyUnlock(used)) return false;
        prefs(context).edit()
                .putString(KEY_UNLOCK_MONTH, monthKey())
                .putInt(KEY_UNLOCK_USED, used + 1)
                .apply();
        endSession(context);
        return true;
    }

    static synchronized List<AppLimit> getLimits(Context context) {
        List<AppLimit> result = new ArrayList<>();
        String json = prefs(context).getString(KEY_LIMITS, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                String packageName = object.optString("package", "");
                String label = object.optString("label", packageName);
                int minutes = object.optInt("minutes", 0);
                if (!packageName.isEmpty() && minutes > 0) {
                    result.add(new AppLimit(packageName, label, PolicyRules.clampDailyLimit(minutes)));
                }
            }
        } catch (JSONException ignored) {
            // Corrupt local preferences fail open; the next save rewrites valid JSON.
        }
        Collections.sort(result, Comparator.comparing(item -> item.label.toLowerCase(Locale.ROOT)));
        return result;
    }

    static AppLimit findLimit(Context context, String packageName) {
        if (packageName == null) return null;
        for (AppLimit limit : getLimits(context)) {
            if (packageName.equals(limit.packageName)) return limit;
        }
        return null;
    }

    static synchronized void saveLimit(Context context, AppLimit value) {
        List<AppLimit> limits = getLimits(context);
        limits.removeIf(item -> item.packageName.equals(value.packageName));
        limits.add(value);
        writeLimits(context, limits);
        clearBlocked(context, value.packageName);
    }

    static synchronized void removeLimit(Context context, String packageName) {
        List<AppLimit> limits = getLimits(context);
        limits.removeIf(item -> item.packageName.equals(packageName));
        writeLimits(context, limits);
        clearBlocked(context, packageName);
    }

    private static void writeLimits(Context context, List<AppLimit> limits) {
        JSONArray array = new JSONArray();
        for (AppLimit limit : limits) {
            JSONObject object = new JSONObject();
            try {
                object.put("package", limit.packageName);
                object.put("label", limit.label);
                object.put("minutes", limit.minutes);
                array.put(object);
            } catch (JSONException ignored) {
                // JSONObject backed by memory should not fail for these primitive values.
            }
        }
        prefs(context).edit().putString(KEY_LIMITS, array.toString()).apply();
    }

    static int getResetMinuteOfDay(Context context) {
        return LimitCycle.clampResetMinute(
                prefs(context).getInt(KEY_RESET_MINUTE, LimitCycle.DEFAULT_RESET_MINUTE));
    }

    static synchronized void setResetMinuteOfDay(Context context, int minute) {
        prefs(context).edit()
                .putInt(KEY_RESET_MINUTE, LimitCycle.clampResetMinute(minute))
                .apply();
    }

    static synchronized void markBlocked(Context context,
                                         String packageName, String cycleKey) {
        Map<String, String> values = readBlockedCycles(context);
        BlockedCycleRegistry.mark(values, packageName, cycleKey);
        writeBlockedCycles(context, values);
    }

    static synchronized boolean isBlocked(Context context,
                                          String packageName, String cycleKey) {
        return BlockedCycleRegistry.isBlocked(
                readBlockedCycles(context), packageName, cycleKey);
    }

    static synchronized Set<String> blockedPackages(Context context, String cycleKey) {
        return BlockedCycleRegistry.packagesForCycle(readBlockedCycles(context), cycleKey);
    }

    static synchronized void clearBlocked(Context context, String packageName) {
        Map<String, String> values = readBlockedCycles(context);
        BlockedCycleRegistry.clear(values, packageName);
        writeBlockedCycles(context, values);
    }

    static synchronized void retainBlockedCycle(Context context, String cycleKey) {
        Map<String, String> values = readBlockedCycles(context);
        int before = values.size();
        BlockedCycleRegistry.retainCycle(values, cycleKey);
        if (values.size() != before) writeBlockedCycles(context, values);
    }

    private static Map<String, String> readBlockedCycles(Context context) {
        Map<String, String> result = new HashMap<>();
        String json = prefs(context).getString(KEY_BLOCKED_CYCLES, "{}");
        try {
            JSONObject object = new JSONObject(json);
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String packageName = keys.next();
                String cycleKey = object.optString(packageName, "");
                BlockedCycleRegistry.mark(result, packageName, cycleKey);
            }
        } catch (JSONException ignored) {
            // Corrupt block state fails open; the next write replaces it.
        }
        return result;
    }

    private static void writeBlockedCycles(Context context, Map<String, String> values) {
        JSONObject object = new JSONObject();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            try {
                object.put(entry.getKey(), entry.getValue());
            } catch (JSONException ignored) {
                // Package and cycle keys are local strings and should be serializable.
            }
        }
        prefs(context).edit().putString(KEY_BLOCKED_CYCLES, object.toString()).apply();
    }

    static String dayKey() {
        Calendar calendar = Calendar.getInstance();
        return calendar.get(Calendar.YEAR) + "-" + (calendar.get(Calendar.MONTH) + 1)
                + "-" + calendar.get(Calendar.DAY_OF_MONTH);
    }

    private static String monthKey() {
        Calendar calendar = Calendar.getInstance();
        return calendar.get(Calendar.YEAR) + "-" + (calendar.get(Calendar.MONTH) + 1);
    }
}
