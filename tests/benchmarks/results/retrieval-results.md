# Retrieval benchmark

Generated: 2026-12-06T07:13:00.212155257Z  
Dataset: 30 documents, 31 chunks, 46 queries (synthetic (tests/benchmarks/dataset), hand-labelled relevance)  
Embedder: sentence-transformers/all-MiniLM-L6-v2  
Reranker: cross-encoder/ms-marco-MiniLM-L-6-v2

| Strategy | Recall@5 | Precision@5 | MRR | nDCG@10 | P50 ms | P95 ms | Ctx tokens (top5) |
|---|---|---|---|---|---|---|---|
| BM25 | 0.8696 | 0.2087 | 0.8095 | 0.8415 | 0.025 | 0.047 | 444.1 |
| VECTOR | 0.9783 | 0.2348 | 0.9212 | 0.9372 | 0.023 | 0.03 | 482.9 |
| HYBRID | 1.0 | 0.2391 | 0.8986 | 0.9227 | 0.062 | 0.092 | 490.8 |
| HYBRID_RERANK | 0.9457 | 0.2261 | 0.9046 | 0.9208 | 0.084 | 0.114 | 490.2 |

In-process retrieval latency over 5 repeats/query after warm-up; excludes model inference, which is reported separately.
