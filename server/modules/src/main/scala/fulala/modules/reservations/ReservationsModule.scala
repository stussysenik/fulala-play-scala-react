package fulala.modules.reservations

import fulax.functions._
import fulax.schema.TableDef
import fulax.schema.dsl._
import play.api.libs.json._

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
  
  val functions = Seq(
    mutation("createReservation") { (ctx, args) =>
      val customerName = (args \ "customerName").as[String]
      val customerPhone = (args \ "customerPhone").as[String]
      val reservationTime = (args \ "reservationTime").as[Long]
      val partySize = (args \ "partySize").as[Int]
      val status = (args \ "status").asOpt[String].getOrElse("confirmed")
      val doc = (args \ "doc").asOpt[JsObject].getOrElse(Json.obj())
      
      val data = Json.obj(
        "customerName" -> customerName,
        "customerPhone" -> customerPhone,
        "reservationTime" -> reservationTime,
        "partySize" -> partySize,
        "status" -> status
      ) ++ doc
      ctx.db.insert("reservations", data)
    },
    query("listReservations") { (ctx, _) =>
      JsArray(ctx.db.query("reservations").collect())
    }
  )
}
