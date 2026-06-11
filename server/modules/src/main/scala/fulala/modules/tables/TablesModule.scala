package fulala.modules.tables

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

object TablesModule extends FulaxModule {
  val name = "tables"
  val tables: Seq[TableDef] = Seq(
    table("tables")(
      text("name").uniq,
      uuid("floor_plan_id").optional
    ),
    table("floor_plans")(
      text("name").uniq
    ),
    table("qr_codes")(
      uuid("table_id").uniq,
      text("code").uniq
    )
  )
  val functions = Seq.empty
}
