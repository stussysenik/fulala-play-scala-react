# FULALA Platform — Design Spec

**Date:** 2026-06-10
**Status:** Approved
**Sources of truth being replicated:**
- `~/Desktop/archive/readme-factory/fulala.cz` (fulala.cz — SvelteKit 2 + Svelte 5 + Convex + Tailwind 4)
- `~/Desktop/fulala-live-menu` (menu.fulala.cz — SvelteKit + Convex)

## Context

Rebuild both fulala.cz properties 1:1 as a single Scala 3 / Play 3 + React monolith, replacing Convex with **Fulax**, an owned reactive data core. One pair of data, many apps (public, menu/TV, admin), company-style monorepo with room for future micro-projects. Mobile-first; Expo native app planned. New scope beyond 1:1: payments at the table, accounting/spend tracking, mom-proof menu editing with functional slugs.

```mermaid
mindmap
  root((FULALA Monolith))
    Fulax Core
      Hybrid store: Postgres hot columns + JSONB
      Reactive queries via WebSocket + Pekko pub/sub
      Queries / Mutations / Actions
      File storage port
      Cron scheduler
      Auth sessions and roles
    Domain Modules
      Menu: items, categories, modifiers, allergens
      Orders and table sessions
      Tables, floor plans, QR codes
      Reservations
      Payments: Stripe + Comgate + Mock
      Accounting: revenue, expenses, VAT
      Content: story, gallery, media, themes
      Analytics
    Web Workspace
      fulax-react: useQuery, useMutation
      ui: UnoCSS mobile-first design system
      i18n: CZ EN 中文
      apps: public, menu+TV, admin
    Future
      Expo native app on same Fulax client
```

## Decisions (user-approved)

1. **Build order:** Foundation first (Fulax core, client, design system), then both apps in parallel.
2. **Data model:** Hybrid — typed Postgres columns for hot/queried fields + JSONB `doc` for the long tail.
3. **Payments:** Both Stripe and Comgate behind one `PaymentProvider` port; `MockProvider` is the dev default. Credentials arrive later via `.env.local`; everything must work credential-free until then.
4. **Realtime:** WebSocket + in-process Pekko pub/sub. Mutations publish invalidations; subscribed queries re-run and push results. Bus is swappable (Postgres LISTEN/NOTIFY or Redis) for multi-node later.
5. **Admin:** One unified admin app replaces the two per-site admins (deliberate deviation from 1:1, for usability).
6. **Releases:** semantic-release with conventional commits on `main`.

## Architecture

### Fulax core (`server/core`)

- **Schema DSL** in Scala mirroring `convex/schema.ts`: a table definition declares hot columns (typed, indexed) and the JSONB document validator. Generates DDL migrations.
- **Function registry:** named `query` / `mutation` / `action` functions (e.g. `menu:listByCategory`), invoked over WS (subscriptions) or HTTP (one-shot).
- **Reactive engine:** subscription registry per connection; mutations commit transactionally then publish table-level invalidations on a Pekko pub/sub bus; affected queries re-run; results pushed over the socket. Deduplication by query+args key.
- **Auth:** `adminUsers` / `adminSessions` port from source — bcrypt, opaque session tokens, roles. Public table-ordering sessions are anonymous (sessionId).
- **Storage:** `FileStore` port — local disk in dev, S3-compatible later. Backs media/gallery/menu images.
- **Scheduler:** registered cron jobs — daily menu snapshots, exchange-rate refresh, analytics aggregation (ports of `crons.ts`).

### Domain modules (`server/modules`)

menu, orders, tables (incl. floor plans + QR codes), reservations, payments, accounting, content (story/gallery/media/settings/themes/layouts/events), analytics. Each module = schemas + functions + tests, SRP-clean, no cross-module imports except via core interfaces.

### Data inventory to port (~20 tables)

From fulala.cz: menuItems, categories, siteSettings, media, storyContent, orders, tables, reservations, qrCodes, galleryItems, floorPlans, adminUsers, adminSessions.
From fulala-live-menu: categories, menuItems (rich modifiers/tiers/allergens — superset wins), displayLayouts, customerOrders, eventPackages, cateringMenus, schoolMeals, menuArchive, syncState, dailySnapshots, siteSettings, themePresets, displayAnalytics, analyticsAggregates (+ exchange rates).
Overlapping tables are merged: the richer shape wins; both apps read the same data pair.

### Web workspace (`web/`)

- `packages/fulax-react`: WS client + `useQuery`/`useMutation`/`useAction` hooks; reconnection with resubscribe; no DOM deps (Expo-ready).
- `packages/ui`: UnoCSS preset, design tokens, mobile-first primitives; TV layouts as dedicated routes.
- `packages/i18n`: CZ / EN / 中文 dictionaries, ported from source.
- `apps/public`, `apps/menu`, `apps/admin`: Vite + React Router SPAs; dev proxy to Play :9000; Play serves built assets in prod.

### Payments & accounting

- Order flow: QR scan → table session → cart (modifiers) → submit → pay (provider or counter) → webhook → paid → ledger entry.
- Accounting: revenue ledger (from paid orders), manual expenses, Czech VAT split (12% food / 21%), period dashboards, CSV export.

### Mom-proof admin

Functional slugs (`/admin/menu/pork-dumplings`), single-purpose editors, giant availability toggle, inline price edit, autosave + visible confirmation + undo bar.

## Error handling

- Mutations are transactional; failures roll back and return typed errors over the protocol.
- WS reconnect: client resubscribes all active queries; server treats subscriptions as idempotent.
- Webhooks are verified (signature) and idempotent (payment intent id unique key).

## Testing

- ScalaTest: Fulax engine (heaviest — invalidation correctness, transactionality, subscription lifecycle), each module.
- Vitest: fulax-react (mock socket), ui.
- Playwright: order→pay e2e, admin menu editing, TV display rendering.
- Visual verification in browser at every milestone.

## Build order

1. Foundation: scaffold (sbt multi-module, bun workspaces, docker Postgres, CI) → Fulax core + tests → fulax-react + ui + i18n
2. Schema port: all tables + domain modules
3. Apps in parallel: public, menu/TV, then unified admin
4. Payments + accounting
5. e2e + polish
6. Expo (future)
