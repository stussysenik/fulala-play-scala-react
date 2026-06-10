# FULALA Platform — Build Plan

Spec: `docs/superpowers/specs/2026-06-10-fulala-platform-design.md`

## Phase 0 — Repo & tooling
- [x] Design spec approved
- [x] git init + private GitHub repo
- [x] semantic-release + conventional commits + CI workflow
- [x] sbt multi-module scaffold (server/core, server/modules, server/app)
- [x] bun workspaces scaffold (web/packages, web/apps)
- [x] docker-compose PostgreSQL (tests use embedded Postgres — no Docker needed locally/CI)
- [x] CI: scala tests + web tests on PRs

## Phase 1 — Fulax core
- [x] Schema DSL (hot columns + JSONB doc) + migrations (declarative SchemaSync)
- [x] Function registry: query / mutation / action
- [x] Reactive engine: subscriptions, invalidation bus (Pekko), WS protocol
- [x] Auth: users, sessions, roles (AuthModule: auth:login/me/logout)
- [x] File storage port (local dev)
- [x] Cron scheduler (Every / DailyAt, jobs call mutations)
- [x] ScalaTest coverage on engine (54 tests: invalidation correctness, transactionality, lifecycle)

## Phase 2 — Client foundation
- [ ] fulax-react: WS client, useQuery/useMutation/useAction, reconnect+resubscribe
- [ ] ui package: UnoCSS preset, tokens, mobile-first primitives
- [ ] i18n package: CZ / EN / 中文 (port from source repos)

## Phase 3 — Schema & module port (~20 tables)
- [ ] menu (items incl. modifiers/tiers/allergens, categories)
- [ ] orders + table sessions
- [ ] tables, floor plans, QR codes
- [ ] reservations
- [ ] content: story, gallery, media, settings, themes, layouts, events
- [ ] analytics + snapshots + archive + FX rates

## Phase 4 — Apps (parallel)
- [ ] apps/public — fulala.cz 1:1
- [ ] apps/menu — menu.fulala.cz + TV routes 1:1
- [ ] apps/admin — unified, mom-proof, functional slugs

## Phase 5 — Payments & accounting
- [ ] PaymentProvider port + Mock adapter (dev default)
- [ ] Stripe adapter + webhooks
- [ ] Comgate adapter
- [ ] Accounting: ledger, expenses, VAT split, dashboards, CSV export

## Phase 6 — Verification & polish
- [ ] Playwright e2e: order→pay, admin editing, TV displays
- [ ] Visual verification pass (mobile-first)
- [ ] Performance pass

## Review

### Phases 0–1 (2026-06-10, branch feat/foundation)
- Scaffold: sbt multi-module (core/modules/app), bun workspaces (3 packages + 3 app
  stubs), docker-compose Postgres, CI (scala + web jobs). release.yml moved npm→bun
  because npm can't resolve `workspace:*` deps.
- Fulax core shipped and tested (54 ScalaTests + 6 vitests green):
  hybrid document store (hot columns + JSONB, camelCase⇄snake_case at the SQL
  boundary), declarative idempotent SchemaSync, query/mutation/action registry,
  SubscriptionEngine (read-set tracking, identity-aware dedup, JSON-equality push
  suppression), InvalidationBus (InProcess + Pekko event stream), WS protocol v1 +
  Play edge (/fulax/ws, /fulax/call/:fn), AuthModule (bcrypt + opaque sessions),
  LocalFileStore (traversal-rejecting), CronScheduler (Every/DailyAt; jobs are
  mutations, so cron work is reactive for free).
- Environment notes: no Docker/JDK on PATH on this machine — tests use zonky
  embedded Postgres; JAVA_HOME must point at Homebrew openjdk@21. App boots and
  serves /healthz with the database down (lazy Hikari init, 5s fail-fast).
