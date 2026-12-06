package com.codeatlas.common;

import com.codeatlas.engine.json.Json;

import java.util.List;
import java.util.Map;

/** Helpers for JSON stored in TEXT columns. */
public final class Jsons {

    private Jsons() {
    }

    public static String write(Object o) {
        return o == null ? null : Json.write(o);
    }

    public static Object read(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return Json.parse(s);
        } catch (RuntimeException e) {
            return s;
        }
    }

    public static Map<String, Object> readMap(String s) {
        Object o = read(s);
        return o instanceof Map<?, ?> ? Json.obj(o) : Map.of();
    }

    public static List<Object> readList(String s) {
        Object o = read(s);
        return o instanceof List<?> ? Json.arr(o) : List.of();
    }
}
