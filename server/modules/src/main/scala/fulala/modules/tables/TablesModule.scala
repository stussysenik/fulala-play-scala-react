package fulala.modules.tables

import fulax.functions._
import fulax.schema.TableDef
import fulax.schema.dsl._
import play.api.libs.json._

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
  
  val functions = Seq(
    query("listTables") { (ctx, _) =>
      JsArray(ctx.db.query("tables").collect())
    },
    query("getTableByQr") { (ctx, args) =>
      val code = (args \ "code").as[String]
      ctx.db.query("qr_codes").whereEq("code", JsString(code)).first() match {
        case Some(qr) =>
          val tableId = (qr \ "tableId").as[String]
          ctx.db.query("tables").whereEq("id", JsString(tableId)).first() match {
            case Some(t) => t
            case None => JsNull
          }
        case None => JsNull
      }
    }
  )
}
