package fulax.reactive

import scala.collection.mutable
import scala.concurrent.ExecutionContext
import scala.util.{Failure, Success}
import scala.util.control.NonFatal

import fulax.FulaxRuntime
import fulax.auth.Identity
import fulax.protocol.Protocol
import fulax.protocol.Protocol._
import play.api.libs.json.{JsObject, JsValue, Json}

/**
 * The reactive heart of Fulax: keeps every live subscription, listens to the
 * invalidation bus, and pushes fresh query results to exactly the clients
 * whose data changed.
 *
 * The contract, end to end:
 *   1. a client subscribes to (fn, args) → the query runs, its RESULT and
 *      its READ SET (tables it touched) are remembered, the value is pushed;
 *   2. a mutation commits → the bus announces the tables it wrote;
 *   3. every subscription whose read set intersects the written set re-runs —
 *      each distinct (fn, args) pair only ONCE per event, shared across all
 *      connections (the dedup the spec demands);
 *   4. a subscriber is pushed the new value only if it actually changed
 *      (JSON-equality), so no-op writes don't cause client re-renders.
 *
 * Concurrency: all state transitions are serialized through one lock. Query
 * re-runs happen on the publishing thread, post-commit, which makes update
 * ordering deterministic. With in-process pub/sub and restaurant-scale load
 * this is comfortably enough; a multi-node bus would move this onto a
 * dispatcher.
 */
final class SubscriptionEngine(runtime: FulaxRuntime)(using ec: ExecutionContext) {

  private final case class Sub(
      subId: String,
      fn: String,
      args: JsObject,
      var readTables: Set[String],
      var lastValue: JsValue
  ) {
    def key: String = s"$fn|${Json.stringify(args)}"
  }

  private val lock        = new Object
  private val connections = mutable.Map.empty[String, ConnectionState]

  private final class ConnectionState(
      val identity: Option[Identity],
      val push: ServerMessage => Unit
  ) {
    val subs = mutable.Map.empty[String, Sub]
  }

  // The engine lives as long as the runtime; the bus subscription is never torn down.
  runtime.bus.subscribe(onInvalidation)

  /** Number of live subscriptions (test/observability hook). */
  def liveSubscriptions: Int = lock.synchronized(connections.values.map(_.subs.size).sum)

  // ---- connection lifecycle ----------------------------------------------

  def connect(connId: String, identity: Option[Identity], push: ServerMessage => Unit): Unit =
    lock.synchronized {
      connections(connId) = new ConnectionState(identity, push)
    }

  def disconnect(connId: String): Unit =
    lock.synchronized {
      connections.remove(connId)
      ()
    }

  /** Entry point for every message a connection receives. */
  def handle(connId: String, msg: ClientMessage): Unit = msg match {
    case Subscribe(subId, fn, args)    => subscribe(connId, subId, fn, args)
    case Unsubscribe(subId)            => unsubscribe(connId, subId)
    case Mutation(requestId, fn, args) => runCall(connId, requestId, fn, args, isAction = false)
    case Action(requestId, fn, args)   => runCall(connId, requestId, fn, args, isAction = true)
    case Ping                          => withConn(connId)(_.push(Pong))
  }

  // ---- subscriptions -------------------------------------------------------

  private def subscribe(connId: String, subId: String, fn: String, args: JsObject): Unit =
    withConn(connId) { conn =>
      try {
        val result = runtime.runQuery(fn, args, conn.identity)
        lock.synchronized {
          // Re-subscribing the same subId is idempotent by design — it's what
          // a reconnecting client does for every active query.
          conn.subs(subId) = Sub(subId, fn, args, result.readTables, result.value)
        }
        conn.push(Data(subId, result.value))
      } catch {
        case NonFatal(e) => conn.push(Protocol.subErrorOf(subId, e))
      }
    }

  private def unsubscribe(connId: String, subId: String): Unit =
    lock.synchronized {
      connections.get(connId).foreach(_.subs.remove(subId))
    }

  // ---- one-shot calls over the socket --------------------------------------

  private def runCall(connId: String, requestId: String, fn: String, args: JsObject, isAction: Boolean): Unit =
    withConn(connId) { conn =>
      if (isAction) {
        runtime.runAction(fn, args, conn.identity).onComplete {
          case Success(value) => conn.push(Result(requestId, value))
          case Failure(e)     => conn.push(Protocol.errorOf(requestId, e))
        }
      } else {
        try conn.push(Result(requestId, runtime.runMutation(fn, args, conn.identity)))
        catch { case NonFatal(e) => conn.push(Protocol.errorOf(requestId, e)) }
      }
    }

  // ---- invalidation --------------------------------------------------------

  private def onInvalidation(written: Set[String]): Unit = {
    // Snapshot affected subscriptions under the lock, run queries outside it:
    // a slow query must not block subscribe/disconnect.
    val affected = lock.synchronized {
      for {
        (_, conn) <- connections.toVector
        (_, sub)  <- conn.subs.toVector
        if sub.readTables.intersect(written).nonEmpty
      } yield (conn, sub)
    }

    // Dedup: each distinct (fn, args, identity) runs once per event, results
    // shared. Identity is part of the key — queries may be authorization-
    // sensitive, so results are only ever shared between equal callers.
    val fresh = mutable.Map.empty[String, fulax.QueryResult]
    affected.foreach { case (conn, sub) =>
      try {
        val dedupKey = s"${sub.key}|${conn.identity}"
        val result   = fresh.getOrElseUpdate(dedupKey, runtime.runQuery(sub.fn, sub.args, conn.identity))
        val changed = lock.synchronized {
          val isNew = sub.lastValue != result.value
          if (isNew) {
            sub.lastValue = result.value
            sub.readTables = result.readTables // conditional reads may shift the read set
          }
          isNew
        }
        if (changed) conn.push(Data(sub.subId, result.value))
      } catch {
        case NonFatal(e) => conn.push(Protocol.subErrorOf(sub.subId, e))
      }
    }
  }

  private def withConn(connId: String)(f: ConnectionState => Unit): Unit =
    lock.synchronized(connections.get(connId)).foreach(f)
}
