package fulala.modules.accounting

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

object AccountingModule extends FulaxModule {
  val name = "accounting"
  val tables: Seq[TableDef] = Seq(
    table("ledger_entries")(
      text("entry_type"),
      money("amount"),
      text("currency"),
      timestamptz("recorded_at")
    ).index("recorded_at"),
    table("expenses")(
      text("category"),
      money("amount"),
      timestamptz("incurred_at")
    )
  )
  val functions = Seq.empty
}
