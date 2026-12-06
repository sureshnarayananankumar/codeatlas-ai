package com.codeatlas.engine.eval;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Standard IR metrics with binary relevance, computed at the document level
 * ({@code retrieved} is a ranked list of doc ids, duplicates removed by the caller).
 */
public final class RetrievalMetrics {

    private RetrievalMetrics() {
    }

    public static double recallAtK(List<String> retrieved, Collection<String> relevant, int k) {
        if (relevant.isEmpty()) return 0;
        Set<String> top = new HashSet<>(retrieved.subList(0, Math.min(k, retrieved.size())));
        long hit = relevant.stream().filter(top::contains).count();
        return (double) hit / relevant.size();
    }

    public static double precisionAtK(List<String> retrieved, Collection<String> relevant, int k) {
        if (k <= 0) return 0;
        int hit = 0;
        for (int i = 0; i < Math.min(k, retrieved.size()); i++) {
            if (relevant.contains(retrieved.get(i))) hit++;
        }
        return (double) hit / k;
    }

    public static double reciprocalRank(List<String> retrieved, Collection<String> relevant) {
        for (int i = 0; i < retrieved.size(); i++) {
            if (relevant.contains(retrieved.get(i))) return 1.0 / (i + 1);
        }
        return 0;
    }

    public static double ndcgAtK(List<String> retrieved, Collection<String> relevant, int k) {
        double dcg = 0;
        for (int i = 0; i < Math.min(k, retrieved.size()); i++) {
            if (relevant.contains(retrieved.get(i))) dcg += 1.0 / log2(i + 2);
        }
        double idcg = 0;
        for (int i = 0; i < Math.min(k, relevant.size()); i++) idcg += 1.0 / log2(i + 2);
        return idcg == 0 ? 0 : dcg / idcg;
    }

    /** Fraction of cited sources that are relevant. */
    public static double citationPrecision(Collection<String> citedDocs, Collection<String> relevant) {
        if (citedDocs.isEmpty()) return 0;
        return (double) citedDocs.stream().filter(relevant::contains).count() / citedDocs.size();
    }

    /** Fraction of relevant sources that were cited. */
    public static double citationRecall(Collection<String> citedDocs, Collection<String> relevant) {
        if (relevant.isEmpty()) return 0;
        return (double) relevant.stream().filter(citedDocs::contains).count() / relevant.size();
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }
}
