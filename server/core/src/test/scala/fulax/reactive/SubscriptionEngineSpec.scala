package fulax.reactive

import scala.collection.mutable
import scala.concurrent.ExecutionContext.Implicits.global

import org.scalatest.concurrent.Eventually
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import play.api.libs.json._

import fulax.FulaxRuntime
import fulax.protocol.Protocol._
import fulax.schema.SchemaDef
import fulax.testkit.{TestMenuModule, WithDb}

class SubscriptionEngineSpec extends AnyFunSpec with Matchers with Eventually with WithDb {

  protected val schema: SchemaDef = SchemaDef(TestMenuModule.tables.toVector)

  private lazy val runtime = {
    val r = new FulaxRuntime(db, Seq(TestMenuModule), new InProcessInvalidationBus)
    r.initialize()
    r
  }
  private lazy val engine = new SubscriptionEngine(runtime)

  /** A fake socket: records every pushed message. */
  private final class Client(val connId: String) {
    val received = mutable.ArrayBuffer.empty[ServerMessage]
    engine.connect(connId, None, received += _)

    def dataFor(subId: String): Vector[JsValue] =
      received.collect { case Data(`subId`, v) => v }.toVector
    def itemNames(subId: String): Vector[Vector[String]] =
      dataFor(subId).map(_.as[Seq[JsObject]].map(d => (d \ "itemName").as[String]).toVector)
  }

  private def addArgs(name: String, available: Boolean = true): JsObject =
    Json.obj("itemName" -> name, "price" -> 100, "isAvailable" -> available)

  describe("subscribe") {
    it("pushes the initial result immediately") {
      val client = new Client("c-initial")
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))
      client.dataFor("s1") should have size 1
      engine.disconnect(client.connId)
    }

    it("pushes a typed subError for a broken subscription") {
      val client = new Client("c-bad")
      engine.handle(client.connId, Subscribe("s1", "menu:doesNotExist", Json.obj()))
      client.received.collect { case e: SubError => e.code } shouldBe Seq("FUNCTION_NOT_FOUND")
      engine.disconnect(client.connId)
    }
  }

  describe("invalidation") {
    it("re-runs affected subscriptions after a mutation and pushes the new value") {
      val client = new Client("c-live")
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))

      engine.handle(client.connId, Mutation("r1", "menu:add", addArgs("Live bao")))

      client.received.collect { case Result("r1", _) => () } should have size 1
      client.itemNames("s1").last should contain("Live bao")
      client.dataFor("s1") should have size 2 // initial + post-mutation
      engine.disconnect(client.connId)
    }

    it("does NOT push when the re-run result is unchanged") {
      val client = new Client("c-noop")
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))
      val before = client.dataFor("s1").size

      // Writes menu_items but only an UNAVAILABLE item — the available list is unchanged.
      engine.handle(client.connId, Mutation("r1", "menu:add", addArgs("Invisible", available = false)))

      client.dataFor("s1") should have size before
      engine.disconnect(client.connId)
    }

    it("updates every connection subscribed to affected data") {
      val a = new Client("c-multi-a")
      val b = new Client("c-multi-b")
      engine.handle(a.connId, Subscribe("sa", "menu:listAvailable", Json.obj()))
      engine.handle(b.connId, Subscribe("sb", "menu:listAvailable", Json.obj()))

      engine.handle(a.connId, Mutation("r1", "menu:add", addArgs("Shared dish")))

      a.itemNames("sa").last should contain("Shared dish")
      b.itemNames("sb").last should contain("Shared dish")
      engine.disconnect(a.connId)
      engine.disconnect(b.connId)
    }
  }

  describe("subscription lifecycle") {
    it("stops pushing after unsubscribe and after disconnect") {
      val client = new Client("c-lifecycle")
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))
      engine.handle(client.connId, Unsubscribe("s1"))
      val sizeAfterUnsub = client.received.size

      engine.handle(client.connId, Mutation("r1", "menu:add", addArgs("After unsub")))
      client.dataFor("s1") should have size 1 // only the initial push survives

      engine.disconnect(client.connId)
      runtime.runMutation("menu:add", addArgs("After disconnect"))
      client.received.size shouldBe sizeAfterUnsub + 1 // just the r1 Result
    }

    it("treats re-subscribing the same subId as idempotent (reconnect behaviour)") {
      val client = new Client("c-resub")
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))
      engine.liveSubscriptions shouldBe 1
      engine.disconnect(client.connId)
    }
  }

  describe("failed mutations over the socket") {
    it("answer with a typed error and trigger no pushes") {
      val client = new Client("c-fail")
      engine.handle(client.connId, Subscribe("s1", "menu:listAvailable", Json.obj()))

      engine.handle(client.connId, Mutation("r1", "menu:failAfterWrite", addArgs("Ghost")))

      client.received.collect { case CallError("r1", code, _) => code } shouldBe Seq("VALIDATION")
      client.dataFor("s1") should have size 1 // rollback ⇒ no invalidation ⇒ no push
      engine.disconnect(client.connId)
    }
  }

  describe("ping") {
    it("answers pong") {
      val client = new Client("c-ping")
      engine.handle(client.connId, Ping)
      client.received should contain(Pong)
      engine.disconnect(client.connId)
    }
  }
}
