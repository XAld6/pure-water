package com.water.pure.data;

import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Mimics commit() changing in-memory preferences even when the disk write fails. */
final class TestPreferences implements SharedPreferences {
    private static final Object REMOVE = new Object();
    private final Map<String, Object> memory = new HashMap<>();
    private Map<String, Object> disk = new HashMap<>();
    volatile boolean failCommits;

    TestPreferences reopen() {
        TestPreferences reopened = new TestPreferences();
        reopened.memory.putAll(disk);
        reopened.disk.putAll(disk);
        return reopened;
    }

    @Override public Map<String, ?> getAll() { return new HashMap<>(memory); }
    @Override public String getString(String key, String defValue) { return (String) memory.getOrDefault(key, defValue); }
    @Override @SuppressWarnings("unchecked")
    public Set<String> getStringSet(String key, Set<String> defValues) {
        return (Set<String>) memory.getOrDefault(key, defValues);
    }
    @Override public int getInt(String key, int defValue) { return (int) memory.getOrDefault(key, defValue); }
    @Override public long getLong(String key, long defValue) { return (long) memory.getOrDefault(key, defValue); }
    @Override public float getFloat(String key, float defValue) { return (float) memory.getOrDefault(key, defValue); }
    @Override public boolean getBoolean(String key, boolean defValue) { return (boolean) memory.getOrDefault(key, defValue); }
    @Override public boolean contains(String key) { return memory.containsKey(key); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}

    @Override public Editor edit() {
        return new Editor() {
            private final Map<String, Object> changes = new HashMap<>();
            private boolean clear;

            private Editor put(String key, Object value) {
                changes.put(key, value == null ? REMOVE : value);
                return this;
            }

            @Override public Editor putString(String key, String value) { return put(key, value); }
            @Override public Editor putStringSet(String key, Set<String> values) {
                return put(key, values == null ? null : new HashSet<>(values));
            }
            @Override public Editor putInt(String key, int value) { return put(key, value); }
            @Override public Editor putLong(String key, long value) { return put(key, value); }
            @Override public Editor putFloat(String key, float value) { return put(key, value); }
            @Override public Editor putBoolean(String key, boolean value) { return put(key, value); }
            @Override public Editor remove(String key) { return put(key, null); }
            @Override public Editor clear() { clear = true; return this; }

            @Override public boolean commit() {
                if (clear) memory.clear();
                changes.forEach((key, value) -> {
                    if (value == REMOVE) memory.remove(key);
                    else memory.put(key, value);
                });
                if (failCommits) return false;
                disk = new HashMap<>(memory);
                return true;
            }

            @Override public void apply() { commit(); }
        };
    }
}
