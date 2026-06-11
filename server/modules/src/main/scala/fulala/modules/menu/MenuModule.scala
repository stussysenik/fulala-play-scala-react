package fulala.modules.menu

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._
import play.api.libs.json._

object MenuModule extends FulaxModule {
  val name = "menu"

  val tables: Seq[TableDef] = Seq(
    table("menu_categories")(
      text("slug").uniq,
      int8("sort_order")
    ),
    table("menu_items")(
      text("slug").uniq,
      uuid("category_id"),
      bool("is_available"),
      int8("sort_order")
    ).index("category_id")
  )

  val functions = Seq(
    query("listCategories") { (ctx, _) =>
      val cats = ctx.db.query("menu_categories").collect()
      JsArray(cats.sortBy(c => (c \ "sortOrder").asOpt[Int].getOrElse(0)))
    },
    query("listItems") { (ctx, _) =>
      val items = ctx.db.query("menu_items").collect()
      JsArray(items.sortBy(i => (i \ "sortOrder").asOpt[Int].getOrElse(0)))
    },
    query("listByCategory") { (ctx, args) =>
      val categoryId = (args \ "categoryId").as[String]
      val items = ctx.db.query("menu_items").whereEq("categoryId", JsString(categoryId)).collect()
      JsArray(items.sortBy(i => (i \ "sortOrder").asOpt[Int].getOrElse(0)))
    },
    query("getBySlug") { (ctx, args) =>
      val slug = (args \ "slug").as[String]
      ctx.db.query("menu_items").whereEq("slug", JsString(slug)).first() match {
        case Some(item) => item
        case None => JsNull
      }
    },
    mutation("upsertCategory") { (ctx, args) =>
      val id = (args \ "id").asOpt[String]
      val slug = (args \ "slug").as[String]
      val sortOrder = (args \ "sortOrder").asOpt[Int].getOrElse(0)
      val doc = (args \ "doc").asOpt[JsObject].getOrElse(Json.obj())
      
      val data = Json.obj("slug" -> slug, "sortOrder" -> sortOrder) ++ doc
      id match {
        case Some(existingId) => ctx.db.patch("menu_categories", existingId, data)
        case None => ctx.db.insert("menu_categories", data)
      }
    },
    mutation("upsertItem") { (ctx, args) =>
      val id = (args \ "id").asOpt[String]
      val slug = (args \ "slug").as[String]
      val categoryId = (args \ "categoryId").as[String]
      val isAvailable = (args \ "isAvailable").asOpt[Boolean].getOrElse(true)
      val sortOrder = (args \ "sortOrder").asOpt[Int].getOrElse(0)
      val doc = (args \ "doc").asOpt[JsObject].getOrElse(Json.obj())
      
      val data = Json.obj(
        "slug" -> slug, 
        "categoryId" -> categoryId, 
        "isAvailable" -> isAvailable, 
        "sortOrder" -> sortOrder
      ) ++ doc
      
      id match {
        case Some(existingId) => ctx.db.patch("menu_items", existingId, data)
        case None => ctx.db.insert("menu_items", data)
      }
    }
  )
}
