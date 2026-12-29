package com.baggute.cheatclient.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class IntSetting extends Setting {
    private int value;
    private final int min;
    private final int max;

    public IntSetting(String name, String description, int value, int min, int max) {
        super(name, description);
        if (min > max) {
            throw new IllegalArgumentException("Invalid bounds for " + name + ": [" + min + ", " + max + "]");
        }
        this.min = min;
        this.max = max;
        set(value);
    }

    public int get() {
        return value;
    }

    public void set(int value) {
        this.value = Math.max(min, Math.min(max, value));
    }

    public int getMin() {
        return min;
    }

    public int getMax() {
        return max;
    }

    @Override
    public Object getValue() {
        return value;
    }

    @Override
    public void setValue(Object value) {
        if (value instanceof Number number) {
            try {
                setClamped(new java.math.BigDecimal(number.toString()));
            } catch (NumberFormatException ignored) {
                // NaN/infinity or a non-decimal Number: keep the current value.
            }
        }
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) return;
        try { setClamped(element.getAsBigDecimal()); } catch (RuntimeException ignored) { }
    }

    /** Clamp in the decimal domain so huge values saturate at min/max instead of wrapping. */
    private void setClamped(java.math.BigDecimal candidate) {
        java.math.BigDecimal lo = java.math.BigDecimal.valueOf(min);
        java.math.BigDecimal hi = java.math.BigDecimal.valueOf(max);
        if (candidate.compareTo(lo) < 0) value = min;
        else if (candidate.compareTo(hi) > 0) value = max;
        else value = candidate.intValue();
    }
}
