# RAG engine and evaluation

## Retrieval strategies
| Strategy | How it works |
|---|---|
| `BM25` | Okapi BM25 (k1 = 1.2, b = 0.75) over title + content, with identifier-aware tokenisation (camelCase, snake_case) |
| `VECTOR` | Cosine similarity. In production this runs on pgvector HNSW, in the benchmark on an exact in-memory index |
| `HYBRID` | Reciprocal Rank Fusion of the top 20 BM25 and top 20 vector results, `score = Σ 1/(60 + rank)` |
| `HYBRID_RERANK` | Fused top 20 reranked. Production uses an LLM listwise judge (no GPU on free hosting); the benchmark uses the `cross-encoder/ms-marco-MiniLM-L-6-v2` cross-encoder |

After retrieval, **context compression** keeps the query-relevant sentences of each chunk. The token reduction is reported per answer.
Sources are fenced as `<source id="n">` blocks, and invalid citation numbers are stripped from model output.

## Offline benchmark (CI)
- **Dataset:** `tests/benchmarks/dataset`. A synthetic engineering handbook with 30 documents and 46 queries (14 keyword,
  24 paraphrase, 8 multi-document). The relevance labels were written with the corpus, before any system was run.
- **Pipeline:** `BenchmarkRunner prepare` writes chunks, `embed.py` computes `all-MiniLM-L6-v2` embeddings and cross-encoder scores,
  then `BenchmarkRunner run` executes the four strategies using the **production Java retrieval code**.
- **Metrics:** document-level Recall@5, Precision@5, MRR, nDCG@10 (binary relevance), plus in-process retrieval latency (P50/P95 over
  5 repeats per query after JIT warm-up). Model inference time is reported separately, as are context tokens before and after compression.
- **Not measured offline:** answer relevancy, faithfulness and citation precision/recall need an LLM, so the live evaluation measures them.
- **Reproduce:** run the `RAG benchmark` workflow (Actions > RAG benchmark > Run workflow), or run the same three commands locally.

Precision@5 is bounded at 0.2–0.4 here because most queries have one or two relevant documents. Read it together with recall and MRR.

## Live evaluation (deployed stack)
`POST /api/eval/runs` replays a stratified sample of the same queries against the demo tenant, where the corpus is seeded,
through pgvector, the configured embedder and the LLM reranker. When `judge=true`, each answer is generated with
`HYBRID_RERANK` and scored by the configured model with a strict JSON schema:
- **faithfulness**: the fraction of claims supported by the cited sources
- **answer relevancy**: how directly the answer addresses the question
- **citation precision / recall**: cited documents compared with labelled relevant documents (computed, not judged)

Results name the judge model and are labelled as LLM-as-judge, not as human ratings.
