package fulala.modules.analytics

import fulax.functions._
import fulax.schema.TableDef
import fulax.schema.dsl._
import play.api.libs.json._

object AnalyticsModule extends FulaxModule {
  val name = "analytics"
  
  val tables: Seq[TableDef] = Seq(
    table("display_analytics")(text("display_id"), timestamptz("recorded_at")),
    table("analytics_aggregates")(text("metric_name"), timestamptz("period_start")),
    table("daily_snapshots")(timestamptz("date").uniq),
    table("fx_rates")(text("base_currency"), text("target_currency"), timestamptz("recorded_at"))
  )
  
  val functions = Seq(
    query("getDailySnapshots") { (ctx, _) =>
      JsArray(ctx.db.query("daily_snapshots").collect())
    },
    query("getFxRates") { (ctx, _) =>
      JsArray(ctx.db.query("fx_rates").collect())
    }
  )
}
