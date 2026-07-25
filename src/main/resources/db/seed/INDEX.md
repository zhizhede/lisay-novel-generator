# db/seed/ scripts index (by execution order)

| # | File                | Key Content                                       | Depends on                       |
|---|---------------------|---------------------------------------------------|----------------------------------|
| 1 | seed-10-provider.sql| 1 default OpenAI-compatible Provider + placeholder guard | init-70-ai-config-tables.sql |
| 2 | seed-20-model.sql   | 3 default Models (2 CHAT + 1 EMBED)               | init-70 + seed-10 (FK provider)  |

## Notes

- seed-10 includes a DO $$ ... $seed_check$ guard that REFUSES to run if api_key still equals `<YOUR_REAL_API_KEY>`. This is intentional (bug-4 fix).
- seed-20 idempotent via ON CONFLICT (model_code) DO NOTHING.