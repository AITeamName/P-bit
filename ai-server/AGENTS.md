# ai-server — AI working rules

FastAPI scoring server. It judges the format elements of one prompt per request. Only Spring Boot calls this server.
The root `AGENTS.md` also applies. Inside this folder, this file wins on conflict.
Workflow rules (branches, commits, PRs, approvals) live only in the root `AGENTS.md`. This file holds tech rules only.

Reference documents are written in Korean. Section titles below keep the Korean originals so you can search for them as written.

## 1. Stack and commands

- Python 3.12 (`docs/dev/llm/llm-tech-spec.md` > 1. 스택), uv, FastAPI, Pydantic v2, Uvicorn
- Port 8001. Local run: `uv run --directory ai-server uvicorn src.main:app --reload --port 8001`

Pre-commit routine (run from the repository root)

```bash
uv run --directory ai-server ruff check .
uv run --directory ai-server ruff format --check .
uv run --directory ai-server mypy src
uv run --directory ai-server pytest -q
```

## 2. Structure

```
ai-server/
├─ src/
│  ├─ main.py                  ← uvicorn entry point (app = create_app())
│  ├─ app.py                   ← create_app: settings, rubric loading, routers, error handlers, middleware
│  ├─ config.py                ← environment settings (docs/ops/env.md 2절)
│  ├─ middleware.py            ← request ID (X-Request-Id)
│  ├─ auth.py                  ← internal token check (X-Internal-Token)
│  ├─ errors.py                ← error codes, error envelope, exception handlers
│  ├─ dependencies.py          ← shared FastAPI dependencies (loaded rubric, 503 if missing)
│  ├─ routers/                 ← endpoints (interfaces.md 3장)
│  ├─ services/                ← judgment, metrics, rubric loading
│  └─ schemas/                 ← request/response models (the contract)
├─ prompts/rubric/{version}/   ← rubric version = directory name
│  ├─ structure.yaml           ← elements, levels, attribute map
│  └─ ko/                      ← language-specific files
│     ├─ levels.yaml           ← level thresholds
│     ├─ examples.yaml         ← few-shot examples
│     ├─ phrases.yaml          ← sentence templates
│     └─ ambiguity.yaml        ← ambiguity dictionary
└─ tests/                      ← pytest, LLM calls mocked
```

- Rubrics, thresholds, and sentence templates live in `prompts/rubric/{RUBRIC_VERSION}/`. Do not hardcode them (`docs/dev/llm/model-design.md` > 4.1).
- Define request and response models as Pydantic models in `src/schemas/`. These models are the contract in `interfaces.md` 3장.
- Raise contract errors as `ApiError(code)` from `src/errors.py`. Do not build error bodies or status codes by hand (`docs/dev/specs/interfaces.md` > 3.10).

## 3. Rules

### Boundaries (`docs/dev/specs/interfaces.md` > 1.2)

- Never connect to the DB. Judge each request on its own input; keep no state across requests. The only allowed state is the 60-second `Idempotency-Key` response cache (`interfaces.md` > 3.11, 5.2).
- Use `channel` (sidebar or web) for logging only, never to branch judgment.
- Never write `prompt_text` to logs or error responses.

### Contract (`docs/dev/specs/interfaces.md` > 3.8)

- Fields are `snake_case`; enums are lowercase. Spring does the conversion.
- `start`/`end` are Python string indexes (code points).
- An unknown enum value is `400 VALIDATION_ERROR`. Do not replace it with a default.
- Add fields only in a backward-compatible way. To remove a field or change its meaning, update `interfaces.md` first and raise `rubric_version`.

### Rubric (`docs/dev/llm/model-design.md` > 4.1)

- Version = directory. Never edit a deployed version directory. To change it, create a new version directory.
- Raise `RUBRIC_VERSION` when the judgment criteria (`structure` · `levels` · `examples` · `ambiguity`) or the judge model change. Text-only changes that do not affect judgment (`phrases`) get a patch version.

### Judgment (`docs/dev/llm/model-design.md` > 3.1 · 3.2 · 3.3 · 1.10)

- Judge, assemble, and re-judge calls use temperature 0; judge output is forced with `json_schema`.
- One LLM call per prompt for element judgment. Do not split calls per element.
- If `evidence` is not found verbatim in the original text, drop that span and add `SPAN_MISMATCH` to `warnings`.
- If `present: true` has no span, the code sets it back to `false`.
    - When every span of an element is dropped by the rule above, which rule wins is undecided (`model-design.md` > 3.2 keeps `present`, 3.3 sets it to `false`). Ask the user before implementing it.
- `clarity` is decided by the ambiguity detector (code), not the LLM (`model-design.md` > 6장).
- On judgment failure (`degraded: true`), `elements` · fulfillment rate · `level` are `null`. Never make up a level.

### Sentences (`docs/dev/llm/system-design.md` > 1.5, `model-design.md` > 5장)

- Build user-facing sentences only from templates plus injected variables. The LLM never writes them freely.
- Do not use the expressions banned by the copy guardrail. This also applies to `user_message` in error responses.

### Assembly (`docs/dev/llm/model-design.md` > 7장)

- The After prompt must pass `after_set ⊆ before_set ∪ picked_set` and the value match check.
- On violation, regenerate, at most 2 times.

### Config (`docs/ops/env.md` > 2. AI 서버)

- Read models, timeouts, and retries from environment variables (`LLM_MODEL_JUDGE`, `LLM_MODEL_ANSWER`, `LLM_TIMEOUT_*`, `LLM_MAX_RETRY`, `RUBRIC_VERSION`).
- Internal call auth: `X-Internal-Token` = `AI_INTERNAL_TOKEN`. Mismatch returns 401.
- To add a key, follow `docs/ops/env.md` > 8. 새 환경변수를 추가할 때.

## 4. Tests

- Replace LLM calls with mocks so tests run without an API key.
- Mark tests that call the real LLM, and report them separately when stating what was run.
- When judgment logic, the rubric, or the judge model changes, put Before/After measurements in the PR body "측정 결과" (`docs/dev/llm/model-design.md` > 8장).

## 5. Prohibitions

- Do not commit `.env` or API keys.
- Do not create endpoints, fields, or error codes that are not in `interfaces.md`. If needed, update the document first.

## 6. Reference documents

| Work | Read first |
| --- | --- |
| Stack and rationale | `docs/dev/llm/llm-tech-spec.md` |
| Engine layout, call flow, log fields | `docs/dev/llm/system-design.md` |
| Levels, metrics, rubric, judgment, assembly, validation | `docs/dev/llm/model-design.md` |
| Endpoints, schemas, errors, timeouts | `docs/dev/specs/interfaces.md` |
| Environment variables | `docs/ops/env.md` > 2. AI 서버 |
