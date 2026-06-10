package controllers

import java.util.UUID
import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

import org.apache.pekko.actor.{Actor, ActorRef, ActorSystem, Props}
import org.apache.pekko.stream.Materializer
import play.api.libs.json.{JsObject, JsValue, Json}
import play.api.libs.streams.ActorFlow
import play.api.mvc._

import fulax.{FulaxError, FulaxRuntime}
import fulax.protocol.Protocol
import fulax.reactive.SubscriptionEngine

/**
 * The Fulax edge: one WebSocket for reactive subscriptions, one HTTP route
 * for one-shot calls. Both delegate everything to the core — this file owns
 * only transport concerns (framing, status codes, connection lifecycle).
 */
@Singleton
class FulaxController @Inject() (
    cc: ControllerComponents,
    runtime: FulaxRuntime,
    engine: SubscriptionEngine
)(using system: ActorSystem, mat: Materializer, ec: ExecutionContext)
    extends AbstractController(cc) {

  /** POST /fulax/call/:fn — one-shot query/mutation/action over HTTP. */
  def call(fn: String): Action[JsValue] = Action.async(parse.json) { request =>
    val args = request.body.asOpt[JsObject].getOrElse(Json.obj())
    runtime
      .call(fn, args)
      .map(value => Ok(Json.obj("value" -> value)))
      .recover {
        case e: FulaxError.FunctionNotFound => NotFound(errorJson(e))
        case e: FulaxError                  => BadRequest(errorJson(e))
      }
  }

  /** GET /fulax/ws — the reactive subscription socket. */
  def ws: WebSocket = WebSocket.accept[JsValue, JsValue] { _ =>
    ActorFlow.actorRef { out =>
      Props(new FulaxSocketActor(out, engine))
    }
  }

  private def errorJson(e: FulaxError): JsObject =
    Json.obj("code" -> e.code, "message" -> e.getMessage)
}

/**
 * One actor per socket. Pushes from the engine (any thread) are forwarded
 * to `out` — actor sends are thread-safe, which is exactly the guarantee
 * the engine's push callback needs.
 */
private class FulaxSocketActor(out: ActorRef, engine: SubscriptionEngine) extends Actor {
  private val connId = UUID.randomUUID().toString

  override def preStart(): Unit =
    engine.connect(connId, identity = None, push = msg => out ! Protocol.writeServer(msg))

  override def postStop(): Unit =
    engine.disconnect(connId)

  def receive: Receive = { case json: JsValue =>
    Protocol.readClient(json) match {
      case Right(msg) => engine.handle(connId, msg)
      case Left(err)  => out ! Json.obj("type" -> "protocolError", "message" -> err)
    }
  }
}
