# Database

PostgreSQL 16 with the **pgvector** extension.

- Schema: Flyway migrations in [`backend/src/main/resources/db/migration`](../backend/src/main/resources/db/migration), applied automatically at start-up.
- `init/01-extensions.sql`: run by the Docker Compose postgres container on first start.
- ER diagram: [`docs/diagrams/er.svg`](../docs/diagrams/er.svg).

Key choices: `vector(768)` embeddings with an HNSW cosine index, a generated `tsvector` column for full-text fallbacks, and UUID keys.
Every tenant-owned table has a `tenant_id`. JSON payloads such as traces and evaluation results are stored as TEXT and validated in the application.
