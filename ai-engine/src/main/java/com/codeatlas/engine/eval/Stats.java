package com.codeatlas.engine.eval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Stats {

    private Stats() {
    }

    /** Nearest-rank percentile (p in 0..100). */
    public static double percentile(List<Double> values, double p) {
        if (values.isEmpty()) return 0;
        List<Double> s = new ArrayList<>(values);
        Collections.sort(s);
        int rank = (int) Math.ceil(p / 100.0 * s.size());
        return s.get(Math.max(0, Math.min(s.size() - 1, rank - 1)));
    }

    public static double mean(List<Double> values) {
        return values.isEmpty() ? 0 : values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    public static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }
}
