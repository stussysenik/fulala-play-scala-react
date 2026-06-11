package fulala.modules.orders

import fulax.functions._
import fulax.schema.TableDef
import fulax.schema.dsl._
import play.api.libs.json._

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
  
  val functions = Seq(
    mutation("createOrder") { (ctx, args) =>
      val tableSessionId = (args \ "tableSessionId").asOpt[String]
      val status = (args \ "status").asOpt[String].getOrElse("pending")
      val totalPrice = (args \ "totalPrice").as[BigDecimal]
      val doc = (args \ "doc").asOpt[JsObject].getOrElse(Json.obj())
      
      val data = Json.obj(
        "tableSessionId" -> tableSessionId,
        "status" -> status,
        "totalPrice" -> totalPrice
      ) ++ doc
      ctx.db.insert("customer_orders", data)
    },
    query("listOrders") { (ctx, _) =>
      JsArray(ctx.db.query("customer_orders").collect())
    },
    mutation("updateOrderStatus") { (ctx, args) =>
      val id = (args \ "id").as[String]
      val status = (args \ "status").as[String]
      ctx.db.patch("customer_orders", id, Json.obj("status" -> status))
    },
    query("getSessionOrders") { (ctx, args) =>
      val tableSessionId = (args \ "tableSessionId").as[String]
      val orders = ctx.db.query("customer_orders")
        .whereEq("tableSessionId", JsString(tableSessionId))
        .collect()
      JsArray(orders)
    }
  )
}
