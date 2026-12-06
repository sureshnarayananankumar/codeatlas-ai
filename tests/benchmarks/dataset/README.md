# Retrieval benchmark dataset

Synthetic engineering-handbook corpus for a fictional company ("Orbit" / "Nimbus"). No real or private data.

- `corpus.json` — 30 documents (operations, security, developer API, data, AI, organisation).
- `queries.json` — 46 queries with hand-labelled relevant document ids, grouped by type:
  - `keyword` (14): exact identifiers, commands and error codes — favours lexical search.
  - `paraphrase` (24): wording differs from the source — favours semantic search.
  - `multi-doc` (8): need two documents.

Relevance labels were written together with the corpus, before any system was run against it, and are
not tuned to any strategy. Because most queries have one relevant document, **Precision@5 is bounded at
0.2–0.4**; read it together with Recall@5, MRR and nDCG@10.
