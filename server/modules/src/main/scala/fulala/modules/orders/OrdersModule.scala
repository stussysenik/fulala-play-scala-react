package fulala.modules.orders

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

object OrdersModule extends FulaxModule {
  val name = "orders"
  val tables: Seq[TableDef] = Seq(
    table("customer_orders")(
      uuid("table_session_id").optional,
      text("status"),
      money("total_price")
    ).index("table_session_id"),
    table("table_sessions")(
      uuid("table_id"),
      text("status")
    ).index("table_id")
  )
  val functions = Seq.empty
}
