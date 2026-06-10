package fulax.reactive

import org.apache.pekko.actor.testkit.typed.scaladsl.ActorTestKit
import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.Eventually
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Millis, Seconds, Span}

class PekkoInvalidationBusSpec
    extends AnyFunSpec
    with Matchers
    with Eventually
    with BeforeAndAfterAll {

  private val testKit = ActorTestKit("fulax-bus-spec")
  override implicit val patienceConfig: PatienceConfig =
    PatienceConfig(timeout = Span(5, Seconds), interval = Span(50, Millis))

  override def afterAll(): Unit = testKit.shutdownTestKit()

  describe("PekkoInvalidationBus") {
    it("delivers published table sets to subscribers (async)") {
      val bus  = new PekkoInvalidationBus(testKit.system)
      val seen = new java.util.concurrent.CopyOnWriteArrayList[Set[String]]()
      bus.subscribe(seen.add(_))

      bus.publish(Set("orders", "tables"))
      eventually(seen.size shouldBe 1)
      seen.get(0) shouldBe Set("orders", "tables")
    }

    it("stops delivering after unsubscribe") {
      val bus  = new PekkoInvalidationBus(testKit.system)
      val seen = new java.util.concurrent.CopyOnWriteArrayList[Set[String]]()
      val unsubscribe = bus.subscribe(seen.add(_))

      bus.publish(Set("a"))
      eventually(seen.size shouldBe 1)

      unsubscribe()
      // Unsubscribe is itself an async message; settle it before publishing again.
      Thread.sleep(100)
      bus.publish(Set("b"))
      Thread.sleep(200)
      seen.size shouldBe 1
    }

    it("drops empty publishes") {
      val bus  = new PekkoInvalidationBus(testKit.system)
      val seen = new java.util.concurrent.CopyOnWriteArrayList[Set[String]]()
      bus.subscribe(seen.add(_))
      bus.publish(Set.empty)
      Thread.sleep(150)
      seen.size shouldBe 0
    }
  }
}
