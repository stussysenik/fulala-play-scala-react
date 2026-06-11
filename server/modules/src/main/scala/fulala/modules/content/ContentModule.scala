package fulala.modules.content

import fulax.functions._
import fulax.schema.TableDef
import fulax.schema.dsl._
import play.api.libs.json._

object ContentModule extends FulaxModule {
  val name = "content"
  
  val tables: Seq[TableDef] = Seq(
    table("site_settings")(text("key").uniq),
    table("media")(text("filename").uniq, text("mime_type")),
    table("story_content")(text("slug").uniq),
    table("gallery_items")(int8("sort_order")),
    table("theme_presets")(text("name").uniq),
    table("display_layouts")(text("name").uniq),
    table("event_packages")(text("slug").uniq),
    table("catering_menus")(text("slug").uniq),
    table("school_meals")(text("slug").uniq)
  )
  
  val functions = Seq(
    query("listMedia") { (ctx, _) =>
      JsArray(ctx.db.query("media").collect())
    },
    query("listGallery") { (ctx, _) =>
      val items = ctx.db.query("gallery_items").collect()
      JsArray(items.sortBy(i => (i \ "sortOrder").asOpt[Int].getOrElse(0)))
    },
    query("getSettings") { (ctx, _) =>
      JsArray(ctx.db.query("site_settings").collect())
    },
    mutation("upsertSetting") { (ctx, args) =>
      val key = (args \ "key").as[String]
      val doc = (args \ "doc").asOpt[JsObject].getOrElse(Json.obj())
      val data = Json.obj("key" -> key) ++ doc
      
      ctx.db.query("site_settings").whereEq("key", JsString(key)).first() match {
        case Some(existing) => 
          val id = (existing \ "id").as[String]
          ctx.db.patch("site_settings", id, data)
        case None => 
          ctx.db.insert("site_settings", data)
      }
    },
    query("listStory") { (ctx, _) =>
      JsArray(ctx.db.query("story_content").collect())
    }
  )
}
