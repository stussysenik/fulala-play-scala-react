package fulala.modules.content

import fulax.functions.FulaxModule
import fulax.schema.TableDef
import fulax.schema.dsl._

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
  val functions = Seq.empty
}
