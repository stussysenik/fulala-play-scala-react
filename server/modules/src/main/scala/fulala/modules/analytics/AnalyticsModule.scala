package fulala.modules.analytics

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

object AnalyticsModule extends FulaxModule {
  val name = "analytics"
  val tables: Seq[TableDef] = Seq(
    table("display_analytics")(text("display_id"), timestamptz("recorded_at")),
    table("analytics_aggregates")(text("metric_name"), timestamptz("period_start"))
  )
  val functions = Seq.empty
}
