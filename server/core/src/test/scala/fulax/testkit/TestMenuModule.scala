package fulax.testkit

import scala.concurrent.Future

import fulax.FulaxError
import fulax.functions.FulaxModule
import fulax.schema.{TableDef, dsl}
import play.api.libs.json._

/**
 * A miniature menu module used across core tests — shaped like the real
 * Phase 3 modules so the tests double as a usage example.
 */
object TestMenuModule extends FulaxModule {
  import dsl._

  val name = "menu"

  val tables: Seq[TableDef] = Seq(
    table("menu_items")(
      text("item_name"),
      money("price"),
      bool("is_available")
    ).index("is_available")
  )

  val functions = Seq(
    query("listAvailable") { (ctx, _) =>
      JsArray(
        ctx.db
          .query("menu_items")
          .whereEq("isAvailable", JsBoolean(true))
          .orderBy("itemName")
          .collect()
      )
    },
    mutation("add") { (ctx, args) =>
      ctx.db.insert("menu_items", args.as[JsObject])
    },
    mutation("setAvailability") { (ctx, args) =>
      val id        = (args \ "id").as[String]
      val available = (args \ "isAvailable").as[Boolean]
      ctx.db.patch("menu_items", id, Json.obj("isAvailable" -> available))
    },
    mutation("failAfterWrite") { (ctx, args) =>
      ctx.db.insert("menu_items", args.as[JsObject])
      throw FulaxError.Validation("deliberate failure after write")
    },
    action("restock") { (ctx, args) =>
      // Actions compose other functions; this one flips an item available.
      Future.successful(
        ctx.runMutation(
          "menu:setAvailability",
          Json.obj("id" -> (args \ "id").as[String], "isAvailable" -> true)
        )
      )
    }
  )
}
