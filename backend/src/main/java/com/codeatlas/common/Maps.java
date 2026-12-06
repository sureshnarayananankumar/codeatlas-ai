package com.codeatlas.common;

import java.util.LinkedHashMap;
import java.util.Map;

/** Ordered map literal that tolerates null values (unlike Map.of) and any number of entries. */
public final class Maps {

    private Maps() {
    }

    public static Map<String, Object> of(Object... kv) {
        if (kv.length % 2 != 0) throw new IllegalArgumentException("Key/value pairs expected");
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            Object v = kv[i + 1];
            if (v instanceof java.util.UUID || v instanceof java.time.Instant) v = v.toString();
            m.put(String.valueOf(kv[i]), v);
        }
        return m;
    }
}
