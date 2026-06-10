<div align="center">

# FULALA Platform — Old School New Soul

### Restaurant platform for [fulala.cz](https://fulala.cz) · fresh noodles, dumplings & snacks in Prague

![Scala](https://img.shields.io/badge/Scala-3-DC322F?style=flat-square&logo=scala&logoColor=white)
![Play](https://img.shields.io/badge/Play-3.0-92D13D?style=flat-square)
![React](https://img.shields.io/badge/React-19-61DAFB?style=flat-square&logo=react&logoColor=black)
![UnoCSS](https://img.shields.io/badge/UnoCSS-Atomic-333?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Hybrid_JSONB-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![semantic-release](https://img.shields.io/badge/semantic--release-conventional_commits-e10079?style=flat-square)

</div>

---

A 1:1 rebuild of **fulala.cz** (public site + admin) and **menu.fulala.cz** (live menu + TV displays + table ordering) as a single Scala/Play + React monolith — replacing Convex with **Fulax**, our own reactive data core. One pair of data, many apps, built mobile-first with native (Expo) support on the roadmap.

## Table of Contents

- [Why This Stack Is the Ultimate Stack](#why-this-stack-is-the-ultimate-stack)
- [Architecture](#architecture)
- [Monorepo Layout](#monorepo-layout)
- [Fulax — The Reactive Data Core](#fulax--the-reactive-data-core)
- [Real-Time by Example: An Order's Life](#real-time-by-example-an-orders-life)
- [The Apps](#the-apps)
- [Payments & Accounting](#payments--accounting)
- [Mom-Proof Admin](#mom-proof-admin)
- [Development](#development)
- [Releases & Commit Convention](#releases--commit-convention)
- [Roadmap](#roadmap)

## Why This Stack Is the Ultimate Stack

This toolset is built so that **anything** — managing menus, creating orders, broadcasting real-time events, accounting, future micro-apps — flows through one typed, reactive pipeline:

1. **Scala 3 + Play 3 (Pekko) — real-time is the default, not a bolt-on.** Play sits on Pekko's actor model and streams: WebSockets, backpressure, and fan-out pub/sub are first-class citizens. An order placed at a table can invalidate the kitchen board, the admin dashboard, and the TV display in the same millisecond — no polling, no glue code, no third-party realtime SaaS.

2. **One data core (Fulax), every feature inherits superpowers.** Like Convex, every read is a *reactive query* and every write is a *transactional mutation*. Build a new feature (school meals, catering, events) and it is automatically live-updating, automatically consistent, automatically subscribable — because those properties live in the core, not in each feature.

3. **End-to-end type safety with a compiler that actually means it.** Scala's type system catches at compile time what TypeScript catches at runtime (or never). Domain rules — order states, payment transitions, VAT categories — are encoded as types. Illegal states are unrepresentable.

4. **Hybrid PostgreSQL: relational discipline + document freedom.** Hot fields (status, sort order, category) are typed columns with real indexes and constraints; the long tail (food modifiers, theme blobs, snapshots) lives in JSONB. We get Convex's schema flexibility *and* SQL's integrity and query power — and we own our data outright.

5. **React + UnoCSS, mobile-first, portable.** One design system, atomic CSS generated on demand (tiny payloads — it matters on a phone scanning a QR code at a table). The `fulax-react` client (`useQuery`/`useMutation`) has zero DOM dependencies, so the same data layer powers a future Expo native app unchanged.

6. **Monolith as a company.** One repo, one deploy, one data pair — but modules are SRP-clean and apps are independent workspaces. Spinning up a new micro-project (a kiosk, a loyalty app, a print builder) is adding a folder, not provisioning infrastructure.

7. **semantic-release: shipping is automated, history is honest.** Every merge to `main` is analyzed from conventional commits → version bumped, CHANGELOG written, GitHub release published. No "version bump" commits, no forgotten release notes, no human error in the release path.

## Architecture

```mermaid
flowchart TD
    subgraph Clients
        P[fulala.cz<br/>public site]
        M[menu.fulala.cz<br/>live menu + TV]
        A[admin<br/>unified dashboard]
        E[Expo app<br/>future]
    end

    P & M & A & E -->|useQuery / useMutation<br/>WebSocket| WS[Play WS endpoint]

    subgraph Server [Play Monolith — Scala 3]
        WS --> FX[Fulax Core<br/>reactive queries · mutations · actions]
        FX --> PS[(Pekko pub/sub<br/>invalidation bus)]
        PS --> FX
        FX --> DOM[Domain Modules<br/>menu · orders · tables · reservations<br/>payments · accounting · content · analytics]
        FX --> CRON[Cron Scheduler]
        FX --> FILES[File Storage]
    end

    DOM --> PG[(PostgreSQL<br/>hot columns + JSONB)]
    DOM --> PAY[PaymentProvider port<br/>Stripe · Comgate · Mock]
```

## Monorepo Layout

```
fulala-play-scala-react/
├── build.sbt                  # sbt multi-module (Scala 3, Play 3)
├── server/
│   ├── core/                  # Fulax: data, realtime, storage, scheduler, auth
│   ├── modules/               # menu, orders, tables, reservations,
│   │                          # payments, accounting, content, analytics
│   └── app/                   # Play app: HTTP routes, WS endpoint, DI wiring
├── web/                       # bun workspaces
│   ├── packages/
│   │   ├── fulax-react/       # Convex-style client: useQuery, useMutation
│   │   ├── ui/                # UnoCSS design system, mobile-first
│   │   └── i18n/              # CZ / EN / 中文
│   └── apps/
│       ├── public/            # fulala.cz
│       ├── menu/              # menu.fulala.cz + TV display routes
│       └── admin/             # one unified admin (mom-proof)
├── docs/                      # specs & design docs
├── openspec/                  # change proposals
├── tasks/                     # todo.md, lessons.md
└── docker-compose.yml         # PostgreSQL
```

## Fulax — The Reactive Data Core

Fulax replicates the Convex programming model on infrastructure we own:

| Convex | Fulax |
|--------|-------|
| `defineSchema` / `defineTable` | Scala schema DSL → Postgres tables (hot columns + JSONB doc) |
| `query` | Pure, subscribable reads — re-run and pushed on invalidation |
| `mutation` | Transactional writes — publish invalidations on commit |
| `action` | Side effects (payment APIs, emails, external calls) |
| `useQuery` / `useMutation` | Identical hooks in `fulax-react` over one WebSocket |
| File storage | Local-disk dev / S3-compatible port in prod |
| Crons | Pekko scheduler (daily snapshots, FX rates, analytics rollups) |
| Auth | Session tokens, bcrypt, roles |

## Real-Time by Example: An Order's Life

1. A customer scans the **QR code** on table 7 → `/order/t7` opens a table session.
2. They build a cart — hand-pulled noodles, bone broth, medium spice — and submit. `useMutation("orders:submit")` runs one transactional mutation.
3. On commit, Fulax publishes invalidations for `orders` → every subscribed query re-runs:
   - the **kitchen/admin order board** shows the ticket instantly,
   - the customer's **order status** page flips to "received",
   - **analytics** counters tick.
4. Payment (Stripe / Comgate / pay-at-counter) confirms via webhook → an `action` marks the order paid → the **accounting ledger** gains a revenue entry with VAT split.
5. The nightly **cron** snapshots the menu and rolls up the day's revenue.

Every arrow above is the same primitive: mutation → invalidation → reactive query. That is why this stack scales from "edit a price" to "run the restaurant".

## The Apps

- **`web/apps/public`** — fulala.cz: home, menu, story, contact, gallery, reservations, table-QR ordering. i18n: CZ / EN / 中文.
- **`web/apps/menu`** — menu.fulala.cz: live menu, `/order` flow with food modifiers (noodle type, broth, spice, frying degree, drink add-ons), multi-tier pricing, EU allergens, and TV display routes (portrait noodles/dumplings/info + seasonal variants).
- **`web/apps/admin`** — one login, everything manageable: menu, categories, orders, tables & floor plans, QR codes, reservations, gallery, media, themes, layouts, events, analytics, accounting.

## Payments & Accounting

- `PaymentProvider` port with three adapters: **Stripe**, **Comgate** (Czech market), and **Mock** (dev default — the full flow works with zero credentials; real keys go in `.env.local`, never in git).
- Accounting module: revenue ledger fed by paid orders, manual expense tracking, Czech VAT breakdown (12% food / 21% standard), daily/weekly/monthly dashboards, CSV export.

## Mom-Proof Admin

- Every menu item has a **functional slug**: `/admin/menu/pork-dumplings` — a bookmarkable, focused editor for exactly one thing.
- Giant availability toggle, inline price editing, autosave with a visible "Saved ✓", and an undo bar after every change. No nested forms, no jargon.

## Development

```bash
docker compose up -d          # PostgreSQL 16
sbt app/run                   # Play API + WS on :9000
bun install                   # workspace deps (run at repo root)
bun run --filter '@fulala/app-public' dev   # or app-menu / app-admin
```

Tests (no Docker needed — Scala tests boot an embedded Postgres):

```bash
sbt test                      # Fulax core + modules + app (ScalaTest)
bun run test:web              # packages + apps (vitest)
bun run typecheck:web         # tsc over the whole web workspace
```

| URL | App |
|-----|-----|
| `localhost:5173` | public (fulala.cz) |
| `localhost:5174` | menu (menu.fulala.cz) |
| `localhost:5175` | admin |

Secrets live in `.env.local` (gitignored). See `.env.example` for the shape.

## Releases & Commit Convention

Releases are fully automated with **semantic-release** on every push to `main`:

- `fix: ...` → patch release
- `feat: ...` → minor release
- `feat!: ...` / `BREAKING CHANGE:` → major release
- `chore|docs|refactor|test: ...` → no release

CI analyzes commits, bumps the version, generates `CHANGELOG.md`, and publishes a GitHub release. Write [conventional commits](https://www.conventionalcommits.org) and shipping takes care of itself.

## Roadmap

1. **Foundation** — Fulax core (data, realtime, auth, storage, crons) + `fulax-react` + design system + i18n
2. **Schema port** — all ~20 tables from both source repos into Fulax schemas + domain modules
3. **Apps in parallel** — public + menu/TV, then unified admin
4. **Payments + accounting** — Stripe/Comgate adapters, ledger, dashboards
5. **Polish** — Playwright e2e, visual verification, performance pass
6. **Native** — Expo app on the same `fulax` client
