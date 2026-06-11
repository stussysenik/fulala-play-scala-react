package fulala.modules.payments

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

object PaymentsModule extends FulaxModule {
  val name = "payments"
  val tables: Seq[TableDef] = Seq(
    table("payment_intents")(
      uuid("order_id"),
      text("provider"),
      text("provider_id").uniq,
      text("status")
    ).index("order_id")
  )
  val functions = Seq.empty
}
