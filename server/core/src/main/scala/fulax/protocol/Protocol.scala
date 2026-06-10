package fulax.protocol

import fulax.FulaxError
import play.api.libs.json._

/**
 * The Fulax wire protocol (version 1) — what travels over /fulax/ws.
 * The TypeScript twin lives in web/packages/fulax-react.
 *
 * Design notes:
 *  - `subId` is chosen by the CLIENT so reconnect+resubscribe is trivial:
 *    after a reconnect the client replays its subscribe messages and the
 *    server treats them as idempotent.
 *  - mutations/actions over the socket are request/response, correlated by
 *    a client-chosen `requestId`.
 */
object Protocol {

  val Version = 1

  // ---- client → server ----------------------------------------------------

  sealed trait ClientMessage
  final case class Subscribe(subId: String, fn: String, args: JsObject) extends ClientMessage
  final case class Unsubscribe(subId: String)                           extends ClientMessage
  final case class Mutation(requestId: String, fn: String, args: JsObject) extends ClientMessage
  final case class Action(requestId: String, fn: String, args: JsObject)   extends ClientMessage
  case object Ping                                                          extends ClientMessage

  // ---- server → client ----------------------------------------------------

  sealed trait ServerMessage
  /** New (or initial) value for a subscription. */
  final case class Data(subId: String, value: JsValue)                       extends ServerMessage
  final case class SubError(subId: String, code: String, message: String)    extends ServerMessage
  final case class Result(requestId: String, value: JsValue)                 extends ServerMessage
  final case class CallError(requestId: String, code: String, message: String) extends ServerMessage
  case object Pong                                                           extends ServerMessage

  def errorOf(requestId: String, e: Throwable): CallError = e match {
    case fe: FulaxError => CallError(requestId, fe.code, fe.getMessage)
    case other          => CallError(requestId, "INTERNAL", Option(other.getMessage).getOrElse("internal error"))
  }

  def subErrorOf(subId: String, e: Throwable): SubError = e match {
    case fe: FulaxError => SubError(subId, fe.code, fe.getMessage)
    case other          => SubError(subId, "INTERNAL", Option(other.getMessage).getOrElse("internal error"))
  }

  // ---- JSON codecs ---------------------------------------------------------

  def readClient(json: JsValue): Either[String, ClientMessage] =
    (json \ "type").asOpt[String] match {
      case Some("subscribe") =>
        for {
          subId <- str(json, "subId")
          fn    <- str(json, "fn")
        } yield Subscribe(subId, fn, obj(json, "args"))
      case Some("unsubscribe") => str(json, "subId").map(Unsubscribe.apply)
      case Some("mutation") =>
        for {
          requestId <- str(json, "requestId")
          fn        <- str(json, "fn")
        } yield Mutation(requestId, fn, obj(json, "args"))
      case Some("action") =>
        for {
          requestId <- str(json, "requestId")
          fn        <- str(json, "fn")
        } yield Action(requestId, fn, obj(json, "args"))
      case Some("ping") => Right(Ping)
      case other        => Left(s"Unknown client message type: ${other.getOrElse("<missing>")}")
    }

  def writeServer(msg: ServerMessage): JsObject = msg match {
    case Data(subId, value) => Json.obj("type" -> "data", "subId" -> subId, "value" -> value)
    case SubError(subId, code, message) =>
      Json.obj("type" -> "subError", "subId" -> subId, "code" -> code, "message" -> message)
    case Result(requestId, value) => Json.obj("type" -> "result", "requestId" -> requestId, "value" -> value)
    case CallError(requestId, code, message) =>
      Json.obj("type" -> "error", "requestId" -> requestId, "code" -> code, "message" -> message)
    case Pong => Json.obj("type" -> "pong")
  }

  private def str(json: JsValue, field: String): Either[String, String] =
    (json \ field).asOpt[String].toRight(s"Missing string field '$field'")
  private def obj(json: JsValue, field: String): JsObject =
    (json \ field).asOpt[JsObject].getOrElse(Json.obj())
}
