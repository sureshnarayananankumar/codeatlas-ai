-- CodeAtlas AI schema (PostgreSQL 15+ with pgvector)
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE organizations (
    id              UUID PRIMARY KEY,
    name            VARCHAR(120) NOT NULL,
    slug            VARCHAR(60)  NOT NULL UNIQUE,
    plan            VARCHAR(30)  NOT NULL DEFAULT 'standard',
    monthly_token_budget BIGINT  NOT NULL DEFAULT 5000000,
    demo            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE users (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    email           VARCHAR(190) NOT NULL UNIQUE,
    display_name    VARCHAR(120) NOT NULL,
    password_hash   VARCHAR(200) NOT NULL,
    role            VARCHAR(20)  NOT NULL,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_logins   INT          NOT NULL DEFAULT 0,
    locked_until    TIMESTAMPTZ,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_tenant ON users(tenant_id);

CREATE TABLE api_tokens (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name            VARCHAR(80)  NOT NULL,
    token_hash      VARCHAR(64)  NOT NULL UNIQUE,
    prefix          VARCHAR(16)  NOT NULL,
    scopes          VARCHAR(200) NOT NULL DEFAULT 'read',
    expires_at      TIMESTAMPTZ,
    last_used_at    TIMESTAMPTZ,
    revoked         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE provider_configs (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    provider        VARCHAR(30)  NOT NULL,
    display_name    VARCHAR(80)  NOT NULL,
    base_url        VARCHAR(300),
    api_key_cipher  TEXT,
    api_key_hint    VARCHAR(20),
    chat_model      VARCHAR(120),
    embedding_model VARCHAR(120),
    region          VARCHAR(40),
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    priority        INT          NOT NULL DEFAULT 100,
    last_health     VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    last_health_at  TIMESTAMPTZ,
    last_health_ms  BIGINT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, provider)
);

CREATE TABLE model_prices (
    id              UUID PRIMARY KEY,
    provider        VARCHAR(30)  NOT NULL,
    model           VARCHAR(120) NOT NULL,
    input_per_million  NUMERIC(12,4) NOT NULL,
    output_per_million NUMERIC(12,4) NOT NULL,
    source          VARCHAR(300),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (provider, model)
);

CREATE TABLE model_usage (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    user_id         UUID,
    provider        VARCHAR(30)  NOT NULL,
    model           VARCHAR(120) NOT NULL,
    operation       VARCHAR(30)  NOT NULL,
    feature         VARCHAR(40)  NOT NULL,
    input_tokens    BIGINT       NOT NULL DEFAULT 0,
    output_tokens   BIGINT       NOT NULL DEFAULT 0,
    cost_usd        NUMERIC(14,8) NOT NULL DEFAULT 0,
    latency_ms      BIGINT       NOT NULL DEFAULT 0,
    success         BOOLEAN      NOT NULL,
    error           VARCHAR(300),
    fallback_from   VARCHAR(30),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_usage_tenant_time ON model_usage(tenant_id, created_at);

CREATE TABLE documents (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    title           VARCHAR(300) NOT NULL,
    source_name     VARCHAR(300) NOT NULL,
    content_type    VARCHAR(30)  NOT NULL,
    kind            VARCHAR(20)  NOT NULL DEFAULT 'doc',
    collection      VARCHAR(80)  NOT NULL DEFAULT 'default',
    repository_id   UUID,
    size_bytes      BIGINT       NOT NULL DEFAULT 0,
    chunk_count     INT          NOT NULL DEFAULT 0,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    error           VARCHAR(500),
    sha256          VARCHAR(64)  NOT NULL,
    created_by      UUID,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, sha256, collection)
);
CREATE INDEX idx_documents_tenant ON documents(tenant_id, collection);

CREATE TABLE document_chunks (
    id              VARCHAR(200) PRIMARY KEY,
    document_id     UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    tenant_id       UUID         NOT NULL,
    position        INT          NOT NULL,
    title           VARCHAR(300) NOT NULL,
    section         VARCHAR(300),
    kind            VARCHAR(10)  NOT NULL,
    content         TEXT         NOT NULL,
    token_count     INT          NOT NULL,
    embedder        VARCHAR(120) NOT NULL,
    embedding       vector(768),
    tsv             tsvector GENERATED ALWAYS AS (to_tsvector('english', title || ' ' || content)) STORED
);
CREATE INDEX idx_chunks_tenant ON document_chunks(tenant_id);
CREATE INDEX idx_chunks_tsv ON document_chunks USING GIN (tsv);
CREATE INDEX idx_chunks_embedding ON document_chunks USING hnsw (embedding vector_cosine_ops);

CREATE TABLE code_repositories (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    full_name       VARCHAR(200) NOT NULL,
    default_branch  VARCHAR(100),
    source          VARCHAR(20)  NOT NULL,
    file_count      INT          NOT NULL DEFAULT 0,
    languages       TEXT,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    error           VARCHAR(500),
    indexed_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, full_name)
);

CREATE TABLE github_connections (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL UNIQUE REFERENCES organizations(id) ON DELETE CASCADE,
    token_cipher    TEXT         NOT NULL,
    token_hint      VARCHAR(20)  NOT NULL,
    login           VARCHAR(100),
    write_enabled   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sample_issues (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    repo            VARCHAR(200) NOT NULL,
    number          INT          NOT NULL,
    title           VARCHAR(300) NOT NULL,
    body            TEXT         NOT NULL,
    state           VARCHAR(20)  NOT NULL DEFAULT 'open',
    labels          VARCHAR(300) NOT NULL DEFAULT '',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, repo, number)
);

CREATE TABLE conversations (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    user_id         UUID         NOT NULL,
    title           VARCHAR(200) NOT NULL,
    provider        VARCHAR(30),
    model           VARCHAR(120),
    use_rag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_conv_user ON conversations(tenant_id, user_id);

CREATE TABLE messages (
    id              UUID PRIMARY KEY,
    conversation_id UUID         NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    role            VARCHAR(20)  NOT NULL,
    content         TEXT         NOT NULL,
    citations       TEXT,
    provider        VARCHAR(30),
    model           VARCHAR(120),
    input_tokens    BIGINT,
    output_tokens   BIGINT,
    latency_ms      BIGINT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_messages_conv ON messages(conversation_id, created_at);

CREATE TABLE agent_runs (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    user_id         UUID         NOT NULL,
    workflow        VARCHAR(40)  NOT NULL,
    goal            VARCHAR(500) NOT NULL,
    inputs          TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    summary         TEXT,
    error           VARCHAR(500),
    total_tokens    BIGINT       NOT NULL DEFAULT 0,
    tool_calls      INT          NOT NULL DEFAULT 0,
    steps           INT          NOT NULL DEFAULT 0,
    idempotency_key VARCHAR(100),
    started_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ,
    duration_ms     BIGINT
);
CREATE INDEX idx_runs_tenant ON agent_runs(tenant_id, started_at DESC);
CREATE UNIQUE INDEX uq_runs_idem ON agent_runs(tenant_id, user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;

CREATE TABLE agent_run_events (
    id              BIGSERIAL PRIMARY KEY,
    run_id          UUID         NOT NULL REFERENCES agent_runs(id) ON DELETE CASCADE,
    seq             BIGINT       NOT NULL,
    type            VARCHAR(30)  NOT NULL,
    agent           VARCHAR(60),
    tool            VARCHAR(60),
    message         TEXT,
    data            TEXT,
    duration_ms     BIGINT,
    at              TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_events_run ON agent_run_events(run_id, seq);

CREATE TABLE approvals (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    run_id          UUID         NOT NULL REFERENCES agent_runs(id) ON DELETE CASCADE,
    agent           VARCHAR(60)  NOT NULL,
    action          VARCHAR(60)  NOT NULL,
    details         TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    decided_by      VARCHAR(190),
    comment         VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at      TIMESTAMPTZ
);
CREATE INDEX idx_approvals_tenant ON approvals(tenant_id, status);

CREATE TABLE mcp_servers (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name            VARCHAR(80)  NOT NULL,
    description     VARCHAR(300),
    transport       VARCHAR(20)  NOT NULL,
    endpoint        VARCHAR(300),
    command         VARCHAR(300),
    tools           TEXT,
    status          VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    builtin         BOOLEAN      NOT NULL DEFAULT FALSE,
    last_checked_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, name)
);

CREATE TABLE eval_runs (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    user_id         UUID,
    kind            VARCHAR(20)  NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    config          TEXT         NOT NULL,
    results         TEXT,
    error           VARCHAR(500),
    started_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ
);

CREATE TABLE audit_logs (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID,
    actor           VARCHAR(190),
    action          VARCHAR(60)  NOT NULL,
    target          VARCHAR(200),
    details         TEXT,
    ip              VARCHAR(64),
    outcome         VARCHAR(20)  NOT NULL DEFAULT 'SUCCESS',
    at              TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_tenant ON audit_logs(tenant_id, at DESC);

CREATE TABLE security_events (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID,
    kind            VARCHAR(40)  NOT NULL,
    score           DOUBLE PRECISION,
    details         TEXT,
    at              TIMESTAMPTZ  NOT NULL DEFAULT now()
);
