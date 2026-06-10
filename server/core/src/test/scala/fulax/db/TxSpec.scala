package fulax.db

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import play.api.libs.json._

import fulax.FulaxError
import fulax.schema.{SchemaDef, dsl}
import fulax.testkit.WithDb

class TxSpec extends AnyFunSpec with Matchers with WithDb {
  import dsl._

  protected val schema: SchemaDef = SchemaDef(
    Vector(
      table("menu_items")(
        text("name"),
        money("price"),
        bool("is_available"),
        uuid("category_id").optional,
        text("slug").uniq
      ).index("is_available"),
      table("categories")(text("name"))
    )
  )

  private def dumpling(slug: String = "pork-dumplings"): JsObject = Json.obj(
    "name"        -> "Pork dumplings",
    "price"       -> 189.50,
    "isAvailable" -> true,
    "slug"        -> slug,
    // long-tail fields with no hot column — these must land in the JSONB doc
    "description" -> Json.obj("cs" -> "Vepřové knedlíčky", "en" -> "Pork dumplings", "zh" -> "猪肉饺子"),
    "allergens"   -> Json.arr(1, 3)
  )

  describe("SchemaSync") {
    it("is idempotent — ensuring twice changes nothing") {
      noException should be thrownBy SchemaSync.ensure(db, schema)
    }
  }

  describe("insert + get") {
    it("splits hot columns from doc fields and merges them back on read") {
      val saved = insert("menu_items", dumpling())
      val id    = (saved \ "id").as[String]

      (saved \ "name").as[String] shouldBe "Pork dumplings"
      (saved \ "price").as[BigDecimal] shouldBe BigDecimal("189.50")
      (saved \ "isAvailable").as[Boolean] shouldBe true
      (saved \ "description" \ "zh").as[String] shouldBe "猪肉饺子"
      (saved \ "createdAt").as[Long] should be > 0L

      val loaded = tx(_.get("menu_items", id))
      loaded shouldBe defined
      loaded.get shouldBe saved
    }

    it("stores hot fields in real columns (visible to raw SQL)") {
      insert("menu_items", dumpling("raw-sql-check"))
      val priceFromSql = db.withTransaction { conn =>
        val st = conn.prepareStatement("SELECT price FROM menu_items WHERE slug = ?")
        st.setString(1, "raw-sql-check")
        val rs = st.executeQuery(); rs.next()
        rs.getBigDecimal(1)
      }
      BigDecimal(priceFromSql) shouldBe BigDecimal("189.50")
    }

    it("enforces unique hot columns") {
      insert("menu_items", dumpling("unique-slug"))
      a[FulaxError.UniqueViolation] should be thrownBy insert("menu_items", dumpling("unique-slug"))
    }

    it("rejects type mismatches with a typed error") {
      a[FulaxError.Validation] should be thrownBy
        insert("menu_items", dumpling("bad-type") + ("price" -> JsString("cheap")))
    }
  }

  describe("patch") {
    it("updates hot columns and merges doc keys without clobbering siblings") {
      val id = (insert("menu_items", dumpling("patch-me")) \ "id").as[String]

      val patched = tx(_.patch("menu_items", id, Json.obj(
        "price"     -> 209.00,
        "allergens" -> Json.arr(1, 3, 7)
      )))

      (patched \ "price").as[BigDecimal] shouldBe BigDecimal("209.00")
      (patched \ "allergens").as[Seq[Int]] shouldBe Seq(1, 3, 7)
      // untouched doc key survives the patch
      (patched \ "description" \ "cs").as[String] shouldBe "Vepřové knedlíčky"
      (patched \ "updatedAt").as[Long] should be >= (patched \ "createdAt").as[Long]
    }

    it("throws DocumentNotFound for a missing id") {
      a[FulaxError.DocumentNotFound] should be thrownBy
        tx(_.patch("menu_items", java.util.UUID.randomUUID().toString, Json.obj("price" -> 1)))
    }
  }

  describe("replace") {
    it("swaps the whole document — absent optional hot columns become NULL, doc is replaced") {
      val id = (insert(
        "menu_items",
        dumpling("replace-me") ++ Json.obj("categoryId" -> java.util.UUID.randomUUID().toString)
      ) \ "id").as[String]

      val replaced = tx(_.replace("menu_items", id, Json.obj(
        "name"        -> "Veggie dumplings",
        "slug"        -> "veggie-dumplings",
        "price"       -> 159.00,
        "isAvailable" -> true,
        "spicy"       -> true
      )))

      (replaced \ "name").as[String] shouldBe "Veggie dumplings"
      (replaced \ "categoryId").as[JsValue] shouldBe JsNull // optional + absent ⇒ NULL
      (replaced \ "spicy").as[Boolean] shouldBe true
      (replaced \ "description").toOption shouldBe empty // old doc fully discarded
    }

    it("rejects a replace that omits a required hot column") {
      val id = (insert("menu_items", dumpling("replace-invalid")) \ "id").as[String]
      a[FulaxError.Validation] should be thrownBy
        tx(_.replace("menu_items", id, Json.obj("name" -> "No price", "slug" -> "no-price")))
    }
  }

  describe("delete") {
    it("removes the document and reports whether it existed") {
      val id = (insert("menu_items", dumpling("delete-me")) \ "id").as[String]
      tx(_.delete("menu_items", id)) shouldBe true
      tx(_.delete("menu_items", id)) shouldBe false
      tx(_.get("menu_items", id)) shouldBe empty
    }
  }

  describe("query builder") {
    it("filters, orders and limits on hot columns") {
      insert("menu_items", dumpling("q-a") ++ Json.obj("price" -> 100, "isAvailable" -> true))
      insert("menu_items", dumpling("q-b") ++ Json.obj("price" -> 300, "isAvailable" -> true))
      insert("menu_items", dumpling("q-c") ++ Json.obj("price" -> 200, "isAvailable" -> false))

      val available = tx(
        _.query("menu_items")
          .whereEq("isAvailable", JsBoolean(true))
          .where("slug", Op.Neq, JsString("unique-slug"))
          .where("price", Op.Gte, JsNumber(100))
          .orderBy("price", ascending = false)
          .collect()
      ).filter(d => (d \ "slug").as[String].startsWith("q-"))

      available.map(d => (d \ "slug").as[String]) shouldBe Vector("q-b", "q-a")
    }

    it("rejects filters on non-hot fields") {
      a[FulaxError.ColumnNotFound] should be thrownBy
        tx(_.query("menu_items").whereEq("description", JsString("x")).collect())
    }

    it("rejects unknown tables") {
      a[FulaxError.TableNotFound] should be thrownBy tx(_.query("nope").collect())
    }
  }

  describe("transactions") {
    it("rolls back everything when the transaction throws") {
      an[RuntimeException] should be thrownBy db.withTransaction { conn =>
        val t = new Tx(conn, schema)
        t.insert("categories", Json.obj("name" -> "Ghost category"))
        throw new RuntimeException("boom")
      }
      val all = tx(_.query("categories").whereEq("name", JsString("Ghost category")).collect())
      all shouldBe empty
    }

    it("blocks writes inside read-only transactions at the database level") {
      an[Exception] should be thrownBy
        readTx(_.insert("categories", Json.obj("name" -> "Sneaky write")))
    }
  }
}
