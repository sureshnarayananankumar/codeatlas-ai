"""Compute embeddings and cross-encoder rerank scores for the retrieval benchmark.

Inputs : <work>/chunks.json (from `BenchmarkRunner prepare`), tests/benchmarks/dataset/queries.json
Outputs: <work>/embeddings.json, <work>/rerank_scores.json

Models (pinned by name, downloaded from Hugging Face at run time):
  embeddings: sentence-transformers/all-MiniLM-L6-v2 (384 dims)
  reranker  : cross-encoder/ms-marco-MiniLM-L-6-v2
Timing is measured per query on the machine that runs the script (CI runner CPU) and is reported as is.
"""
import json
import platform
import sys
import time

import numpy as np
from sentence_transformers import CrossEncoder, SentenceTransformer

EMBED_MODEL = "sentence-transformers/all-MiniLM-L6-v2"
RERANK_MODEL = "cross-encoder/ms-marco-MiniLM-L-6-v2"


def pct(values, p):
    s = sorted(values)
    k = max(0, min(len(s) - 1, int(np.ceil(p / 100 * len(s))) - 1))
    return round(float(s[k]), 3)


def main(work_dir: str, queries_path: str) -> None:
    chunks = json.load(open(f"{work_dir}/chunks.json"))
    queries = json.load(open(queries_path))
    hw = f"{platform.processor() or platform.machine()} / {platform.system()} / python {platform.python_version()}"

    embedder = SentenceTransformer(EMBED_MODEL, device="cpu")
    chunk_vecs = embedder.encode([c["text"] for c in chunks], normalize_embeddings=True, batch_size=32)
    embedder.encode(["warm up"], normalize_embeddings=True)
    q_vecs, q_times = {}, []
    for q in queries:
        t0 = time.perf_counter()
        v = embedder.encode([q["query"]], normalize_embeddings=True)[0]
        q_times.append((time.perf_counter() - t0) * 1000)
        q_vecs[q["id"]] = [round(float(x), 6) for x in v]
    json.dump({
        "model": EMBED_MODEL,
        "dims": int(chunk_vecs.shape[1]),
        "hardware": hw,
        "queryEmbedP50Ms": pct(q_times, 50),
        "queryEmbedP95Ms": pct(q_times, 95),
        "chunks": {c["id"]: [round(float(x), 6) for x in v] for c, v in zip(chunks, chunk_vecs)},
        "queries": q_vecs,
    }, open(f"{work_dir}/embeddings.json", "w"))

    reranker = CrossEncoder(RERANK_MODEL, device="cpu")
    reranker.predict([("warm", "up")])
    scores, r_times = {}, []
    for q in queries:
        pairs = [(q["query"], c["text"]) for c in chunks]
        t0 = time.perf_counter()
        s = reranker.predict(pairs, batch_size=64)
        # time for scoring a 20-candidate pool, extrapolated linearly from the full pass
        r_times.append((time.perf_counter() - t0) * 1000 * 20 / len(chunks))
        scores[q["id"]] = {c["id"]: round(float(x), 5) for c, x in zip(chunks, s)}
    json.dump({
        "model": RERANK_MODEL,
        "hardware": hw,
        "rerankP50MsPerQuery": pct(r_times, 50),
        "rerankP95MsPerQuery": pct(r_times, 95),
        "note": "per-query time to score a 20-candidate pool, derived from scoring all chunks on CPU",
        "scores": scores,
    }, open(f"{work_dir}/rerank_scores.json", "w"))
    print(f"embedded {len(chunks)} chunks / {len(queries)} queries; wrote {work_dir}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
