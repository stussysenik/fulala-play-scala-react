/**
 * Design tokens — the single source the UnoCSS preset reads from.
 * Values are placeholders until Phase 2 ports the real palette/typography
 * from the source sites; the SHAPE is the contract apps build against.
 */
export const tokens = {
  /** Mobile-first breakpoints (min-width, px). TV layouts get routes, not a breakpoint. */
  breakpoints: { sm: 640, md: 768, lg: 1024, xl: 1280 },
  /** Spacing scale in px; consumed as rem by the preset. */
  spacing: [0, 4, 8, 12, 16, 24, 32, 48, 64],
} as const;

export type Tokens = typeof tokens;
