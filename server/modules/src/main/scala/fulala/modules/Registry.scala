package fulala.modules

import fulax.functions.FulaxModule

/**
 * The single list the app wires into the Fulax runtime. Phase 3 adds the
 * real modules here (menu, orders, tables, reservations, payments,
 * accounting, content, analytics) — one line each, nothing else to touch.
 */
object Registry {
  val all: Seq[FulaxModule] = Seq(
    fulala.modules.menu.MenuModule,
    fulala.modules.orders.OrdersModule,
    fulala.modules.tables.TablesModule,
    fulala.modules.reservations.ReservationsModule,
    fulala.modules.content.ContentModule,
    fulala.modules.analytics.AnalyticsModule,
    fulala.modules.payments.PaymentsModule,
    fulala.modules.accounting.AccountingModule
  )
}
