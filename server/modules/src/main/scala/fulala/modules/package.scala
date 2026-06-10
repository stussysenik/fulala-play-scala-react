/**
 * Domain modules live here: menu, orders, tables, reservations, payments,
 * accounting, content, analytics (ported in Phase 3).
 *
 * Ground rule: a module may import `fulax.*` (the core) but never another
 * module's internals — cross-module needs go through core interfaces. That
 * keeps each module independently testable and deletable.
 */
package fulala

package object modules
