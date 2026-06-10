package fulax.reactive

import java.util.concurrent.atomic.AtomicLong

import org.apache.pekko.actor.typed.scaladsl.Behaviors
import org.apache.pekko.actor.typed.{ActorRef, ActorSystem}
import org.apache.pekko.actor.typed.eventstream.EventStream

/**
 * Production invalidation bus: Pekko's event stream — the same actor system
 * Play already runs on, so publish/deliver costs one in-process message hop.
 *
 * Delivery is asynchronous (actor mailboxes), which is exactly what we want
 * in production: a mutation never waits for subscription re-runs. Tests that
 * need deterministic ordering use [[InProcessInvalidationBus]] instead —
 * both honour the same [[InvalidationBus]] contract.
 */
final class PekkoInvalidationBus(system: ActorSystem[?]) extends InvalidationBus {
  import PekkoInvalidationBus.counter

  def publish(tables: Set[String]): Unit =
    if (tables.nonEmpty) system.eventStream ! EventStream.Publish(PekkoInvalidationBus.Invalidated(tables))

  def subscribe(listener: Set[String] => Unit): () => Unit = {
    val ref: ActorRef[PekkoInvalidationBus.Invalidated] = system.systemActorOf(
      Behaviors.receiveMessage[PekkoInvalidationBus.Invalidated] { msg =>
        listener(msg.tables)
        Behaviors.same
      },
      s"fulax-invalidation-listener-${counter.incrementAndGet()}"
    )
    system.eventStream ! EventStream.Subscribe(ref)
    () => system.eventStream ! EventStream.Unsubscribe(ref)
  }
}

object PekkoInvalidationBus {
  final case class Invalidated(tables: Set[String])

  // Actor names are global per actor system; the counter must be too.
  private val counter = new AtomicLong(0)
}
