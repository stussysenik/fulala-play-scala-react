package fulala.modules.reservations

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

object ReservationsModule extends FulaxModule {
  val name = "reservations"
  val tables: Seq[TableDef] = Seq(
    table("reservations")(
      text("customer_name"),
      text("customer_phone"),
      timestamptz("reservation_time"),
      int8("party_size"),
      text("status")
    ).index("reservation_time")
  )
  val functions = Seq.empty
}
