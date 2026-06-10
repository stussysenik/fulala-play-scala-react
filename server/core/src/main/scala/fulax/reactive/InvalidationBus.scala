package fulax.reactive

import java.util.concurrent.CopyOnWriteArrayList
import scala.jdk.CollectionConverters._

/**
 * The seam between "data changed" and "who cares".
 *
 * Mutations publish the set of tables they wrote AFTER their transaction
 * commits; the subscription engine listens and re-runs affected queries.
 *
 * It is a trait on purpose: today's implementation is in-process (one JVM,
 * one restaurant — plenty), but multi-node later only requires swapping in a
 * Postgres LISTEN/NOTIFY or Redis implementation. Nothing upstream changes.
 */
trait InvalidationBus {
  def publish(tables: Set[String]): Unit

  /** Registers a listener; returns its unsubscribe handle. */
  def subscribe(listener: Set[String] => Unit): () => Unit
}

/**
 * In-process bus. Listener errors are isolated — one broken subscriber must
 * never stop invalidations from reaching the others.
 */
final class InProcessInvalidationBus extends InvalidationBus {
  private val listeners = new CopyOnWriteArrayList[Set[String] => Unit]()

  def publish(tables: Set[String]): Unit =
    if (tables.nonEmpty) {
      listeners.asScala.foreach { l =>
        try l(tables)
        catch { case scala.util.control.NonFatal(_) => () }
      }
    }

  def subscribe(listener: Set[String] => Unit): () => Unit = {
    listeners.add(listener)
    () => { listeners.remove(listener); () }
  }
}
