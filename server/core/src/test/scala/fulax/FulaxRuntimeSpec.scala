package fulax

import scala.concurrent.Await
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.duration._

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import play.api.libs.json._

import fulax.reactive.InProcessInvalidationBus
import fulax.schema.SchemaDef
import fulax.testkit.{TestMenuModule, WithDb}

class FulaxRuntimeSpec extends AnyFunSpec with Matchers with WithDb {

  protected val schema: SchemaDef = SchemaDef(TestMenuModule.tables.toVector)

  private lazy val bus = new InProcessInvalidationBus
  private lazy val runtime = {
    val r = new FulaxRuntime(db, Seq(TestMenuModule), bus)
    r.initialize()
    r
  }

  private def addItem(name: String, available: Boolean = true): String = {
    val saved = runtime.runMutation(
      "menu:add",
      Json.obj("itemName" -> name, "price" -> 100, "isAvailable" -> available)
    )
    (saved \ "id").as[String]
  }

  describe("queries") {
    it("run read-only and report their table read set") {
      addItem("Bao", available = true)
      addItem("Hidden bao", available = false)

      val result = runtime.runQuery("menu:listAvailable", Json.obj())
      result.readTables shouldBe Set("menu_items")
      result.value.as[Seq[JsObject]].map(d => (d \ "itemName").as[String]) should contain("Bao")
      result.value.as[Seq[JsObject]].map(d => (d \ "itemName").as[String]) should not contain "Hidden bao"
    }

    it("refuse to run a mutation as a query") {
      a[FulaxError.WrongFunctionKind] should be thrownBy runtime.runQuery("menu:add", Json.obj())
    }

    it("fail typed on unknown refs") {
      a[FulaxError.FunctionNotFound] should be thrownBy runtime.runQuery("menu:nope", Json.obj())
    }
  }

  describe("mutations") {
    it("publish written tables on commit") {
      val seen = scala.collection.mutable.ArrayBuffer.empty[Set[String]]
      val unsubscribe = bus.subscribe(seen += _)
      try {
        addItem("Ramen")
        seen.toList shouldBe List(Set("menu_items"))
      } finally unsubscribe()
    }

    it("publish nothing — and persist nothing — when the mutation throws") {
      val seen = scala.collection.mutable.ArrayBuffer.empty[Set[String]]
      val unsubscribe = bus.subscribe(seen += _)
      try {
        a[FulaxError.Validation] should be thrownBy runtime.runMutation(
          "menu:failAfterWrite",
          Json.obj("itemName" -> "Ghost ramen", "price" -> 1, "isAvailable" -> true)
        )
        seen shouldBe empty
        val names = runtime
          .runQuery("menu:listAvailable", Json.obj())
          .value.as[Seq[JsObject]].map(d => (d \ "itemName").as[String])
        names should not contain "Ghost ramen"
      } finally unsubscribe()
    }
  }

  describe("actions") {
    it("compose mutations (and inherit reactive publication)") {
      val id   = addItem("Sold-out special", available = false)
      val seen = scala.collection.mutable.ArrayBuffer.empty[Set[String]]
      val unsubscribe = bus.subscribe(seen += _)
      try {
        val updated = Await.result(
          runtime.runAction("menu:restock", Json.obj("id" -> id)),
          5.seconds
        )
        (updated \ "isAvailable").as[Boolean] shouldBe true
        seen.toList shouldBe List(Set("menu_items"))
      } finally unsubscribe()
    }
  }

  describe("one-shot call dispatch") {
    it("routes any function kind") {
      Await.result(runtime.call("menu:listAvailable", Json.obj()), 5.seconds)
      val v = Await.result(
        runtime.call("menu:add", Json.obj("itemName" -> "Tea", "price" -> 60, "isAvailable" -> true)),
        5.seconds
      )
      (v \ "itemName").as[String] shouldBe "Tea"
    }
  }
}
